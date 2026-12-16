package main

import (
	"encoding/base32"
	"encoding/json"
	"net/http/httptest"
	"strings"
	"testing"
	"time"
)

func TestAuthentication(t *testing.T) {
	inbox := make(chan string, 8)
	send := func(to, subject, code string) error { inbox <- code; return nil }
	receive := func() string {
		select {
		case code := <-inbox:
			return code
		case <-time.After(time.Second):
			t.Fatal("email missing")
			return ""
		}
	}
	var snapshot []byte
	save := func(b []byte) error { snapshot = b; return nil }
	h := routesWithMail(fresh(), save, send)
	type result struct {
		Token, Secret string
		Queued        bool     `json:"resend_queued"`
		Pending       bool     `json:"verification_required"`
		Wait          int      `json:"retry_after"`
		Refresh       string   `json:"refresh_token"`
		ID            string   `json:"device_id"`
		Codes         []string `json:"recovery_codes"`
	}
	call := func(method, path, token string, in object, status int) result {
		t.Helper()
		raw, _ := json.Marshal(in)
		r := httptest.NewRequest(method, "/v1/"+path, strings.NewReader(string(raw)))
		r.Header.Set("Authorization", "Bearer "+token)
		w := httptest.NewRecorder()
		h.ServeHTTP(w, r)
		if w.Code != status {
			t.Fatalf("%s got %d want %d", path, w.Code, status)
		}
		var res result
		if w.Body.Bytes()[0] == '{' {
			if err := json.Unmarshal(w.Body.Bytes(), &res); err != nil {
				t.Fatal(err)
			}
		}
		return res
	}
	const email = "lia@example.org"
	const pass = "teste-local-123"
	login := object{"email": email, "password": pass, "device": "Tablet"}
	call("POST", "register", "", object{"name": "Lia", "handle": "lia", "email": "LIA@example.org", "password": pass}, 202)
	code := receive()
	call("POST", "login", "", object{"email": email, "password": "senha-incorreta"}, 401)
	first := call("POST", "login", "", login, 403)
	if !first.Pending || !first.Queued || first.Wait != 60 || first.Token != "" {
		t.Fatal("missing automatic resend")
	}
	newCode := receive()
	if code == newCode {
		t.Fatal("duplicate code")
	}
	second := call("POST", "login", "", object{"handle": "lia", "password": pass}, 403)
	if second.Queued || !second.Pending || second.Wait <= 0 {
		t.Fatal("missing cooldown")
	}
	call("POST", "verify", "", object{"email": email, "code": newCode}, 200)
	call("POST", "verify", "", object{"email": email, "code": newCode}, 400)
	call("POST", "verify", "", object{"email": email, "code": code}, 400)
	a := call("POST", "login", "", login, 201)
	var data state
	if err := json.Unmarshal(snapshot, &data); err != nil {
		t.Fatal(err)
	}
	h = routesWithMail(&data, save, send)
	b := call("POST", "refresh", "", object{"refresh_token": a.Refresh}, 201)
	call("POST", "refresh", "", object{"refresh_token": a.Refresh}, 401)
	call("GET", "devices", b.Token, nil, 200)
	d := call("POST", "login", "", login, 201)
	call("DELETE", "devices/"+d.ID, b.Token, nil, 200)
	call("GET", "me", d.Token, nil, 401)
	setup := call("POST", "2fa/setup", b.Token, object{"password": pass}, 200)
	enabled := call("POST", "2fa/enable", b.Token, object{"otp": otp(setup.Secret, time.Now().Unix()/30)}, 200)
	if len(enabled.Codes) != 8 {
		t.Fatal("backup codes")
	}
	call("GET", "me", b.Token, nil, 401)
	call("POST", "login", "", login, 401)
	login["otp"] = enabled.Codes[0]
	a = call("POST", "login", "", login, 201)
	call("POST", "login", "", login, 401)
	call("POST", "forgot", "", object{"email": email}, 202)
	reset := object{"email": email, "code": receive(), "password": "nova-senha-123", "otp": enabled.Codes[1]}
	call("POST", "reset", "", reset, 200)
	call("POST", "reset", "", reset, 400)
	call("GET", "me", a.Token, nil, 401)
	login["otp"] = enabled.Codes[2]
	call("POST", "login", "", login, 401)
	login["password"] = reset["password"]
	a = call("POST", "login", "", login, 201)
	call("POST", "2fa/disable", a.Token, object{"password": login["password"], "otp": enabled.Codes[3]}, 200)
}
func TestFactorAndLimits(t *testing.T) {
	if otp(base32.StdEncoding.EncodeToString([]byte("12345678901234567890")), 1) != "287082" {
		t.Fatal("RFC 6238")
	}
	h := api()
	for i := 1; i <= 61; i++ {
		r := httptest.NewRequest("POST", "/v1/login", strings.NewReader(`{"handle":"test"}`))
		w := httptest.NewRecorder()
		h.ServeHTTP(w, r)
		if i == 9 && w.Code != 429 {
			t.Fatal("account limit")
		}
	}
	w := httptest.NewRecorder()
	h.ServeHTTP(w, httptest.NewRequest("POST", "/v1/guests", strings.NewReader(`{"name":"Ana"}`)))
	if w.Code != 429 {
		t.Fatal("ip limit")
	}
}
