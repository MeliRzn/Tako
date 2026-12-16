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
	"net/http"
	"net/url"
	"os"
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
		if os.Getenv("FCM_CREDENTIALS") == "" {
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
		for _, d := range s.Devices {
			if d.User == n.Recipient && d.Push != "" && time.Now().Before(d.Until) {
				dispatch(func() error { return push(d.Push, n) })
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
	var account struct {
		Project string `json:"project_id"`
		Email   string `json:"client_email"`
		Key     string `json:"private_key"`
	}
	b, err := os.ReadFile(os.Getenv("FCM_CREDENTIALS"))
	if err != nil {
		return "", "", err
	}
	if err = json.Unmarshal(b, &account); err != nil {
		return "", "", err
	}
	block, _ := pem.Decode([]byte(account.Key))
	if block == nil {
		return "", "", errors.New("FCM key")
	}
	key, err := x509.ParsePKCS8PrivateKey(block.Bytes)
	if err != nil {
		return "", "", err
	}
	private, ok := key.(*rsa.PrivateKey)
	if !ok {
		return "", "", errors.New("FCM RSA")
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
	payload := object{"token": token, "notification": object{"title": "Tako", "body": "Você tem uma nova notificação"}, "data": object{"notice": n.ID, "kind": n.Kind}}
	if n.Kind == "incoming_call" {
		payload["notification"] = object{"title": "Tako", "body": "Ligação recebida"}
		payload["data"] = object{"kind": n.Kind, "call": n.ID, "channel": n.Channel}
		payload["android"] = object{"priority": "high", "ttl": "45s"}
	}
	b, _ := json.Marshal(object{"message": payload})
	req, err := http.NewRequest("POST", "https://fcm.googleapis.com/v1/projects/"+url.PathEscape(project)+"/messages:send", bytes.NewReader(b))
	if err != nil {
		return err
	}
	req.Header.Set("Content-Type", "application/json")
	req.Header.Set("Authorization", "Bearer "+access)
	return deliverHTTP(req)
}
