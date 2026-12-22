package main

import (
	"crypto/pbkdf2"
	"crypto/rand"
	"crypto/sha256"
	"crypto/subtle"
	"log"
	"maps"
	"net/http"
	"strings"
	"time"
)

type device struct {
	Push                 string
	User, Label, Refresh string
	Until                time.Time
}
type authInput struct {
	Name, Handle, Email, Password, Code, OTP, Device string
	Refresh                                          string `json:"refresh_token"`
}
type object = map[string]any
type delivery struct{ to, subject, code string }

func (s *server) byEmail(email string) string {
	if email != "" {
		for h, c := range s.Accounts {
			if c.Email == email {
				return h
			}
		}
	}
	return ""
}
func (s *server) access(w http.ResponseWriter, r *http.Request) {
	w.Header().Set("Cache-Control", "no-store")
	var in authInput
	if r.Method == "POST" && !decode(w, r, &in) {
		return
	}
	op := strings.TrimPrefix(r.URL.Path, "/v1/")
	if r.PathValue("device") != "" {
		op = "revoke"
	}
	in.Name = strings.TrimSpace(in.Name)
	in.Email = strings.ToLower(strings.TrimSpace(in.Email))
	in.Handle = strings.ToLower(strings.TrimSpace(in.Handle))
	if len(in.Device) > 100 || len(in.Email) > 254 || len(in.Handle) > 64 {
		fail(w, 400, "Campos inválidos")
		return
	}
	s.Lock()
	if !s.limit("ip:"+clientIP(r), 60) {
		s.Unlock()
		fail(w, 429, "Aguarde um minuto")
		return
	}
	u := s.user(bearer(r))
	h := in.Handle
	switch op {
	case "register", "guests", "refresh":
	case "login", "verify", "resend", "forgot", "reset":
		if in.Email != "" {
			h = s.byEmail(in.Email)
		}
	default:
		if u.ID == "" || u.Handle == "" && op != "session" {
			s.Unlock()
			fail(w, 401, "Conta necessária")
			return
		}
		h = u.Handle
	}
	c := s.Accounts[h]
	key := h
	if key == "" {
		key = in.Email
	}
	if r.Method == "POST" && op != "refresh" && op != "guests" && !s.limit(op+":"+key, 8) {
		s.Unlock()
		fail(w, 429, "Aguarde um minuto")
		return
	}
	if op == "login" || op == "register" || op == "reset" || op == "email" || op == "2fa/setup" || op == "2fa/disable" {
		if len(in.Password) < 10 || len(in.Password) > 256 || ((op == "register" || op == "reset") && strings.TrimSpace(in.Password) == "") {
			s.Unlock()
			fail(w, 400, "Senha inválida")
			return
		}
		salt := c.Salt
		if op == "register" || op == "reset" || salt == "" {
			salt = rand.Text()
		}
		s.Unlock()
		select {
		case s.kdf <- struct{}{}:
		default:
			fail(w, 429, "Tente novamente")
			return
		}
		hash, err := pbkdf2.Key(sha256.New, in.Password, []byte(salt), 600000, 32)
		<-s.kdf
		if err != nil {
			fail(w, 500, "Erro interno")
			return
		}
		s.Lock()
		current := s.Accounts[h]
		if current.Salt != c.Salt || current.Email != c.Email || u.ID != s.user(bearer(r)).ID {
			s.Unlock()
			fail(w, 409, "Repita a operação")
			return
		}
		c = current
		if op == "register" || op == "reset" {
			c.Salt = salt
			c.Hash = hash
		} else if c.ID == "" || subtle.ConstantTimeCompare(hash, c.Hash) != 1 {
			s.Unlock()
			fail(w, 401, "Credenciais inválidas")
			return
		}
	}
	var before *state
	var sessions map[string]session
	if r.Method == "POST" || r.Method == "DELETE" {
		// Account operations never modify chat history. Snapshot only the maps they write.
		snapshot := *s.state
		snapshot.Accounts = maps.Clone(s.Accounts)
		snapshot.Profiles = maps.Clone(s.Profiles)
		snapshot.Devices = maps.Clone(s.Devices)
		before = &snapshot
		sessions = maps.Clone(s.sessions)
	}
	var msg delivery
	status, body := s.accountOp(op, h, c, u, in, r, &msg)
	pendingLogin := op == "login" && status == http.StatusForbidden && msg.to != ""
	if before != nil && (status < 400 || pendingLogin) {
		if !s.persist() {
			s.state = before
			s.sessions = sessions
			status, body = 503, "Falha ao salvar"
		} else {
			for p := range s.peers {
				if s.user(p.token).ID == "" {
					p.conn.Close()
				}
			}
		}
	}
	send := s.send
	s.Unlock()
	if status >= 400 && !(op == "login" && status == http.StatusForbidden) {
		fail(w, status, body.(string))
		return
	}
	if msg.to != "" {
		go func() {
			if err := send(msg.to, msg.subject, msg.code); err != nil {
				failedDeliveries.Add(1)
				logSMTPFailure(err)
			} else {
				log.Printf("SMTP: mensagem aceita pelo servidor (%s)", msg.subject)
			}
		}()
	}
	reply(w, status, body)
}
func (s *server) accountOp(op, h string, c credential, u guest, in authInput, r *http.Request, msg *delivery) (int, any) {
	now := time.Now()
	token := bearer(r)
	cur := s.sessions[token].Device
	pushToken := ""
	ok := object{"ok": true}
	accepted := object{"accepted": true}
	invalid := "Código inválido ou expirado"
	switch op {
	case "guests", "register":
		if !valid(in.Name, 32) {
			return 400, "Nome inválido"
		}
		created := now.UTC()
		u = guest{ID: rand.Text(), Name: in.Name, CreatedAt: &created}
		if op == "register" {
			if !handleRE.MatchString(h) {
				return 400, "Handle inválido"
			}
			if c.ID != "" || s.byEmail(in.Email) != "" {
				return 409, "Conta já cadastrada"
			}
			if in.Email != "" {
				if !address(in.Email) {
					return 400, "E-mail inválido"
				}
				if s.send == nil {
					return 503, "SMTP não configurado"
				}
				c.RequireVerification = true
				c.Email = in.Email
				c.Verify, msg.code = newTicket()
				msg.to, msg.subject = c.Email, "Verificar conta"
			}
			u.Handle = h
			c.ID = u.ID
			s.Accounts[h] = c
		}
		s.Profiles[u.ID] = u
		if msg.to != "" {
			return 202, object{"verification_required": true}
		}
	case "login":
		if !c.Verified && (c.RequireVerification || in.Email != "") {
			if s.send == nil {
				return 503, "SMTP não configurado"
			}
			// Keep the original signup link usable even if the automatic resend fails.
			wait := c.LoginVerify.Until.Add(time.Minute - ticketLifetime).Sub(now)
			queued := wait <= 0
			if queued {
				c.LoginVerify, msg.code = newTicket()
				msg.to, msg.subject = c.Email, "Verificar conta"
				s.Accounts[h] = c
				wait = time.Minute
			}
			return http.StatusForbidden, object{"error": "Confirme o e-mail", "verification_required": true, "resend_queued": queued, "retry_after": int((wait + time.Second - 1) / time.Second)}
		}
		if c.Secret != "" && in.OTP == "" {
			return 401, "OTP necessário"
		}
		if !c.factor(in.OTP) {
			return 401, invalid
		}
		s.Accounts[h] = c
		u = s.Profiles[c.ID]
	case "email":
		if s.send == nil {
			return 503, "SMTP não configurado"
		}
		if !address(in.Email) {
			return 400, "E-mail inválido"
		}
		if c.Verified || (s.byEmail(in.Email) != "" && s.byEmail(in.Email) != h) {
			return 409, "E-mail já associado"
		}
		if !c.factor(in.OTP) {
			return 401, invalid
		}
		c.Email = in.Email
		c.LoginVerify = ticket{}
		c.Verify, msg.code = newTicket()
		msg.to, msg.subject = c.Email, "Verificar conta"
		s.Accounts[h] = c
		return 202, accepted
	case "verify":
		if in.Email == "" || (!c.Verify.valid(in.Code) && !c.LoginVerify.valid(in.Code)) {
			return 400, invalid
		}
		c.Verified = true
		c.LoginVerify = ticket{}
		c.Verify = ticket{}
		s.Accounts[h] = c
		return 200, ok
	case "forgot", "resend":
		if s.send == nil {
			return 503, "SMTP não configurado"
		}
		if in.Email != "" && c.Email == in.Email {
			if op == "forgot" && c.Verified {
				c.Reset, msg.code = newTicket()
				msg.to, msg.subject = c.Email, "Redefinir senha"
			} else if op == "resend" && !c.Verified {
				c.LoginVerify = ticket{}
				c.Verify, msg.code = newTicket()
				msg.to, msg.subject = c.Email, "Verificar conta"
			}
			s.Accounts[h] = c
		}
		return 202, accepted
	case "reset":
		if in.Email == "" || !c.Verified || !c.Reset.valid(in.Code) || !c.factor(in.OTP) {
			return 400, invalid
		}
		c.Reset = ticket{}
		s.Accounts[h] = c
		s.revoke(c.ID, "")
		return 200, ok
	case "security":
		return 200, object{"admin": admin(c.ID), "email": c.Email, "verified": c.Verified, "two_factor": c.Secret != ""}
	case "2fa/setup":
		if c.Secret != "" {
			return 409, "2FA já ativo"
		}
		c.Pending = secret()
		c.PendingUntil = now.Add(10 * time.Minute)
		s.Accounts[h] = c
		return 200, object{"secret": c.Pending, "uri": "otpauth://totp/Tako:" + h + "?issuer=Tako&secret=" + c.Pending}
	case "2fa/enable":
		if c.Pending == "" || now.After(c.PendingUntil) {
			return 400, invalid
		}
		c.Secret = c.Pending
		c.Pending = ""
		if !c.factor(in.OTP) {
			return 400, invalid
		}
		codes := make([]string, 8)
		for i := range codes {
			codes[i] = rand.Text()
			c.Backup = append(c.Backup, digest(codes[i]))
		}
		s.Accounts[h] = c
		s.revoke(u.ID, "")
		return 200, object{"recovery_codes": codes}
	case "2fa/disable":
		if c.Secret == "" || !c.factor(in.OTP) {
			return 400, invalid
		}
		c.Secret = ""
		c.LastStep = 0
		c.Backup = nil
		s.Accounts[h] = c
		s.revoke(u.ID, "")
		return 200, ok
	case "devices":
		list := []object{}
		for id, d := range s.Devices {
			if d.User == u.ID && now.Before(d.Until) {
				list = append(list, object{"id": id, "device": d.Label, "expires_at": d.Until, "current": cur == id})
			}
		}
		return 200, list
	case "session", "revoke":
		if op == "revoke" {
			cur = r.PathValue("device")
			if s.Devices[cur].User != u.ID {
				return 404, "Dispositivo inexistente"
			}
		}
		s.revoke(u.ID, cur)
		return 200, ok
	case "refresh":
		cur = ""
		hash := digest(in.Refresh)
		for id, d := range s.Devices {
			if d.Refresh == hash && now.Before(d.Until) {
				cur = id
				u = s.Profiles[d.User]
				in.Device = d.Label
				pushToken = d.Push
				break
			}
		}
		if cur == "" {
			return 401, "Renovação inválida"
		}
		s.revoke(u.ID, cur)
	default:
		return 404, "Operação inexistente"
	}
	if op != "refresh" {
		cur = rand.Text()
	}
	for id, d := range s.Devices {
		if now.After(d.Until) {
			delete(s.Devices, id)
		}
	}
	for k, v := range s.sessions {
		if now.After(v.Until) {
			delete(s.sessions, k)
		}
	}
	access, refresh := rand.Text(), rand.Text()
	until := now.Add(24 * time.Hour)
	s.sessions[access] = session{Device: cur, ID: u.ID, Until: until}
	s.Devices[cur] = device{pushToken, u.ID, in.Device, digest(refresh), now.Add(30 * 24 * time.Hour)}
	return 201, object{"token": access, "refresh_token": refresh, "expires_at": until, "device_id": cur, "user": u}
}
func (s *server) revoke(user, id string) {
	for k, d := range s.Devices {
		if d.User == user && (id == "" || k == id) {
			delete(s.Devices, k)
		}
	}
	for k, v := range s.sessions {
		if v.ID == user && (id == "" || v.Device == id) {
			delete(s.sessions, k)
		}
	}
}
