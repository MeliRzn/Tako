package main

import (
	"bytes"
	"crypto"
	"crypto/rand"
	"crypto/rsa"
	"crypto/sha256"
	"crypto/x509"
	"encoding/base64"
	"encoding/json"
	"encoding/pem"
	"errors"
	"fmt"
	"io"
	"log"
	"net/http"
	"net/url"
	"os"
	"strconv"
	"strings"
	"sync"
	"time"
)

var workers = make(chan struct{}, 16)

func dispatch(task func() error) {
	select {
	case workers <- struct{}{}:
		go func() {
			defer func() { <-workers }()
			if task() != nil {
				failedDeliveries.Add(1)
			}
		}()
	default:
		failedDeliveries.Add(1)
	}
}
func (s *server) registerPush(r *http.Request, token string) (int, any) {
	id := s.sessions[bearer(r)].Device
	d := s.Devices[id]
	if r.Method == "DELETE" {
		token = ""
	} else {
		if !s.pushConfigured {
			return 503, "FCM não configurado"
		}
		if len(token) < 20 || len(token) > 4096 {
			return 400, "Registro inválido"
		}
		for k, v := range s.Devices {
			if v.Push == token && k != id {
				v.Push = ""
				s.Devices[k] = v
			}
		}
	}
	d.Push = token
	s.Devices[id] = d
	return 200, true
}
func (s *server) deliver() {
	for _, n := range s.pending {
		for id, d := range s.Devices {
			if d.User == n.Recipient && d.Push != "" && time.Now().Before(d.Until) {
				dispatch(func() error { return s.sendToDevice(id, d.Push, n) })
			}
		}
	}
	s.pending = nil
}
func webhook(cid string, m message) {
	endpoint, secret := os.Getenv("BOT_URL"), os.Getenv("BOT_SECRET")
	if endpoint == "" || secret == "" || cid != os.Getenv("BOT_CHANNEL") {
		return
	}
	raw, _ := json.Marshal(object{"type": "message.created", "channel": cid, "message": m})
	dispatch(func() error {
		req, err := http.NewRequest("POST", endpoint, bytes.NewReader(raw))
		if err != nil {
			return err
		}
		req.Header.Set("Content-Type", "application/json")
		req.Header.Set("X-Tako-Signature", fmt.Sprintf("sha256=%x", mac([]byte(secret), string(raw))))
		return deliverHTTP(req)
	})
}
func deliverHTTP(req *http.Request) error {
	res, err := outbound.Do(req)
	if err != nil {
		return err
	}
	defer res.Body.Close()
	if res.StatusCode/100 != 2 {
		return errors.New("entrega recusada")
	}
	return nil
}

var firebase struct {
	sync.Mutex
	project, access string
	until           time.Time
}

func firebaseAccess() (string, string, error) {
	firebase.Lock()
	defer firebase.Unlock()
	now := time.Now()
	if now.Before(firebase.until) {
		return firebase.project, firebase.access, nil
	}
	account, private, err := readFCMAccount()
	if err != nil {
		return "", "", err
	}
	const endpoint = "https://oauth2.googleapis.com/token"
	claim := object{"iss": account.Email, "scope": "https://www.googleapis.com/auth/firebase.messaging", "aud": endpoint, "iat": now.Unix(), "exp": now.Add(time.Hour).Unix()}
	part := segment(object{"alg": "RS256", "typ": "JWT"}) + "." + segment(claim)
	hash := sha256.Sum256([]byte(part))
	sig, err := rsa.SignPKCS1v15(rand.Reader, private, crypto.SHA256, hash[:])
	if err != nil {
		return "", "", err
	}
	form := url.Values{"grant_type": {"urn:ietf:params:oauth:grant-type:jwt-bearer"}, "assertion": {part + "." + base64.RawURLEncoding.EncodeToString(sig)}}
	res, err := outbound.Post(endpoint, "application/x-www-form-urlencoded", strings.NewReader(form.Encode()))
	if err != nil {
		return "", "", err
	}
	defer res.Body.Close()
	var grant struct {
		Access  string `json:"access_token"`
		Seconds int    `json:"expires_in"`
	}
	if res.StatusCode != 200 || json.NewDecoder(res.Body).Decode(&grant) != nil || grant.Access == "" {
		return "", "", errors.New("FCM OAuth")
	}
	firebase.project = account.Project
	firebase.access = grant.Access
	firebase.until = now.Add(time.Duration(grant.Seconds-60) * time.Second)
	return account.Project, grant.Access, nil
}
func push(token string, n notice) error {
	project, access, err := firebaseAccess()
	if err != nil {
		return err
	}
	payload := pushPayload(token, n)
	b, _ := json.Marshal(object{"message": payload})
	req, err := http.NewRequest("POST", "https://fcm.googleapis.com/v1/projects/"+url.PathEscape(project)+"/messages:send", bytes.NewReader(b))
	if err != nil {
		return err
	}
	req.Header.Set("Content-Type", "application/json")
	req.Header.Set("Authorization", "Bearer "+access)
	res, err := outbound.Do(req)
	if err != nil {
		return err
	}
	defer res.Body.Close()
	if res.StatusCode/100 == 2 {
		return nil
	}
	var failure struct {
		Error struct {
			Details []struct {
				Code string `json:"errorCode"`
			} `json:"details"`
		} `json:"error"`
	}
	_ = json.NewDecoder(io.LimitReader(res.Body, 32768)).Decode(&failure)
	for _, detail := range failure.Error.Details {
		if detail.Code == "UNREGISTERED" {
			return errExpiredRegistration
		}
	}
	log.Printf("FCM: envio recusado HTTP %d", res.StatusCode)
	return errors.New("FCM rejected")
}

type fcmAccount struct {
	Project string `json:"project_id"`
	Email   string `json:"client_email"`
	Key     string `json:"private_key"`
}

func readFCMAccount() (fcmAccount, *rsa.PrivateKey, error) {
	var account fcmAccount

	b, err := os.ReadFile(os.Getenv("FCM_CREDENTIALS"))
	if err != nil {
		return account, nil, err
	}
	if err = json.Unmarshal(b, &account); err != nil {
		return account, nil, err
	}
	block, _ := pem.Decode([]byte(account.Key))
	if block == nil {
		return account, nil, errors.New("FCM key")
	}
	key, err := x509.ParsePKCS8PrivateKey(block.Bytes)
	if err != nil {
		return account, nil, err
	}
	private, ok := key.(*rsa.PrivateKey)
	if !ok {
		return account, nil, errors.New("FCM RSA")
	}
	if account.Project == "" || account.Email == "" {
		return account, nil, errors.New("FCM fields")
	}
	return account, private, nil
}

func pushPayload(token string, n notice) object {
	channel := "tako_system"
	data := object{"notice": n.ID, "kind": n.Kind}
	body := "Você tem uma nova notificação"
	switch n.Kind {
	case "dm", "reply", "mention":
		channel = "tako_messages"
		data["channel"] = n.Channel
		data["message"] = strconv.Itoa(n.Message)
	case "friend_request", "friend_accepted", "follow":
		channel = "tako_social"
	case "test":
		body = "Notificações do Tako ativadas!"
	case "incoming_call":
		return object{"token": token, "data": object{"kind": n.Kind, "call": n.ID, "channel": n.Channel}, "android": object{"priority": "high", "ttl": "45s"}, "apns": object{"headers": object{"apns-expiration": strconv.FormatInt(n.At.Add(45*time.Second).Unix(), 10)}, "payload": object{"aps": object{"alert": object{"title": "Tako", "body": "Ligação recebida"}, "sound": "default"}}}}
	}
	return object{"token": token, "notification": object{"title": "Tako", "body": body}, "data": data, "android": object{"notification": object{"channel_id": channel}}}
}

var errExpiredRegistration = errors.New("FCM unregistered")

func (s *server) sendToDevice(id, token string, n notice) error {
	err := push(token, n)
	if errors.Is(err, errExpiredRegistration) {
		s.Lock()
		defer s.Unlock()
		if d, ok := s.Devices[id]; ok && d.Push == token {
			d.Push = ""
			s.Devices[id] = d
			if !s.persist() {
				d.Push = token
				s.Devices[id] = d
			}
		}
	}
	return err
}
func (s *server) pushRoutes(m *router) {
	if os.Getenv("FCM_CREDENTIALS") != "" {
		_, _, err := readFCMAccount()
		s.pushConfigured = err == nil
		if err != nil {
			log.Print("FCM: arquivo de serviço inválido ou sem acesso")
		} else {
			log.Print("FCM: configuração local válida; entrega ainda não testada")
		}
	}
	m.HandleFunc("GET /v1/push", s.checkPush)
	m.HandleFunc("POST /v1/push/test", s.checkPush)
}
func (s *server) checkPush(w http.ResponseWriter, r *http.Request) {
	w.Header().Set("Cache-Control", "no-store")
	s.Lock()
	token := bearer(r)
	u := s.user(token)
	id := s.sessions[token].Device
	registration := s.Devices[id].Push
	test := r.Method == "POST"
	allowed := u.ID != "" && (!test || s.limit("push-test:"+u.ID, 3))
	s.Unlock()
	if u.ID == "" {
		fail(w, 401, "Sessão inválida")
		return
	}
	if !test {
		reply(w, 200, object{"configured": s.pushConfigured, "registered": registration != ""})
		return
	}
	if !allowed {
		fail(w, 429, "Aguarde um minuto")
		return
	}
	if !s.pushConfigured {
		fail(w, 503, "FCM não configurado")
		return
	}
	if registration == "" {
		fail(w, 409, "Registre o dispositivo primeiro")
		return
	}
	err := s.sendToDevice(id, registration, notice{ID: rand.Text(), Kind: "test", At: time.Now()})
	if err != nil {
		failedDeliveries.Add(1)
		if errors.Is(err, errExpiredRegistration) {
			fail(w, 410, "Atualize o registro FCM")
			return
		}
		fail(w, 502, "Não foi possível enviar ao Firebase")
		return
	}
	reply(w, 200, object{"accepted": true})
}
