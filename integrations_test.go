package main

import (
	"crypto/rand"
	"crypto/rsa"
	"crypto/x509"
	"encoding/base64"
	"encoding/json"
	"encoding/pem"
	"fmt"
	"io"
	"net/http"
	"net/http/httptest"
	"os"
	"strings"
	"testing"
	"time"
)

func TestServices(t *testing.T) {
	t.Setenv("TAKO_ADMINS", "")
	t.Setenv("FCM_CREDENTIALS", "local-test")
	t.Setenv("LIVEKIT_URL", "wss://example.org")
	t.Setenv("LIVEKIT_KEY", "test")
	t.Setenv("LIVEKIT_SECRET", strings.Repeat("x", 32))
	t.Setenv("BOT_CHANNEL", "geral")
	t.Setenv("BOT_SECRET", "test")
	sent := make(chan bool, 1)
	mock := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		body, _ := io.ReadAll(r.Body)
		if r.URL.Path == "/hook" {
			sent <- r.Header.Get("X-Tako-Signature") == fmt.Sprintf("sha256=%x", mac([]byte("test"), string(body)))
			return
		}
		if !strings.HasPrefix(r.Header.Get("Authorization"), "AWS4-HMAC-SHA256 ") || !strings.HasPrefix(r.URL.Path, "/media/") || r.Header.Get("x-amz-content-sha256") != digest(string(body)) {
			w.WriteHeader(400)
			return
		}
		if r.Method == "GET" {
			io.WriteString(w, "%PDF-1.4")
		}
	}))
	defer mock.Close()
	t.Setenv("BOT_URL", mock.URL+"/hook")
	t.Setenv("S3_ENDPOINT", mock.URL)
	t.Setenv("S3_BUCKET", "media")
	t.Setenv("S3_ACCESS_KEY", "test")
	t.Setenv("S3_SECRET_KEY", "test")
	h := api().(*router)
	token := ""
	call := func(method, path, body string, status int) string {
		t.Helper()
		r := httptest.NewRequest(method, "/v1/"+path, strings.NewReader(body))
		r.Header.Set("Authorization", "Bearer "+token)
		w := httptest.NewRecorder()
		h.ServeHTTP(w, r)
		if w.Code != status {
			t.Fatalf("%s: %d %s", path, w.Code, w.Body.String())
		}
		return w.Body.String()
	}
	type result struct {
		Token, ID string
		User      guest
	}
	parse := func(raw string) result {
		t.Helper()
		var out result
		if err := json.Unmarshal([]byte(raw), &out); err != nil {
			t.Fatal(err)
		}
		return out
	}
	a := parse(call("POST", "register", `{"name":"Test","handle":"teste","password":"exemplo-local"}`, 201))
	token = a.Token
	call("GET", "admin/stats", "", 403)
	t.Setenv("TAKO_ADMINS", a.User.ID)
	call("GET", "admin/stats", "", 200)
	call("PUT", "push", `{"token":"123456789012345678901234"}`, 503)
	call("DELETE", "push", "", 200)
	group := parse(call("POST", "communities", `{"name":"Azul"}`, 201))
	role := parse(call("POST", "communities/"+group.ID+"/roles", `{"name":"Guia","base":"moderator","color":"#ff00aa"}`, 201))
	call("POST", "channels", `{"name":"Staff","mood":"foco","community":"`+group.ID+`","minimum":"`+role.ID+`"}`, 201)
	call("POST", "channels/missing/meeting", "", 404)
	grant := parse(call("POST", "channels/geral/meeting", "", 200))
	parts := strings.Split(grant.Token, ".")
	payload, _ := base64.RawURLEncoding.DecodeString(parts[1])
	if !strings.Contains(string(payload), `"room":"geral"`) || !strings.Contains(string(payload), a.User.ID) {
		t.Fatal("LiveKit grant")
	}
	file := parse(call("POST", "channels/geral/files", "%PDF-1.4", 201))
	if call("GET", "files/"+file.ID, "", 200) != "%PDF-1.4" {
		t.Fatal("download")
	}
	call("POST", "channels/geral/messages", `{"text":"oi"}`, 201)
	select {
	case ok := <-sent:
		if !ok {
			t.Fatal("signature")
		}
	case <-time.After(2 * time.Second):
		t.Fatal("missing hook")
	}
	w := httptest.NewRecorder()
	h.metrics(w, httptest.NewRequest("GET", "/metrics", nil))
	if !strings.Contains(w.Body.String(), "tako_accounts 1") {
		t.Fatal("metrics")
	}
}
func TestRedisWindow(t *testing.T) {
	addr := os.Getenv("TAKO_TEST_REDIS")
	if addr == "" {
		t.Skip("isolated Redis required")
	}
	ip := rand.Text()
	for n := 1; n <= 601; n++ {
		ok, err := redisAllow(t.Context(), addr, ip)
		if err != nil || ok != (n <= 600) {
			t.Fatal(n, err)
		}
	}
}

type localTransport func(*http.Request) (*http.Response, error)

func (f localTransport) RoundTrip(r *http.Request) (*http.Response, error) { return f(r) }
func TestPushProvider(t *testing.T) {
	key, err := rsa.GenerateKey(rand.Reader, 2048)
	if err != nil {
		t.Fatal(err)
	}
	der, err := x509.MarshalPKCS8PrivateKey(key)
	if err != nil {
		t.Fatal(err)
	}
	creds, _ := json.Marshal(object{"private_key": string(pem.EncodeToMemory(&pem.Block{Type: "PRIVATE KEY", Bytes: der})), "project_id": "local-test", "client_email": "test@example.org"})
	path := t.TempDir() + "/service.json"
	if err = os.WriteFile(path, creds, 0600); err != nil {
		t.Fatal(err)
	}
	t.Setenv("FCM_CREDENTIALS", path)
	old := outbound
	defer func() { outbound = old; firebase.until = time.Time{} }()
	expired := false
	sent := false
	outbound = &http.Client{Transport: localTransport(func(r *http.Request) (*http.Response, error) {
		body := "{}"
		switch r.URL.Host {
		case "oauth2.googleapis.com":
			if err := r.ParseForm(); err != nil || strings.Count(r.Form.Get("assertion"), ".") != 2 {
				t.Error("OAuth request")
			}
			body = `{"access_token":"local","expires_in":3600}`
		case "fcm.googleapis.com":
			if expired {
				return &http.Response{StatusCode: 404, Body: io.NopCloser(strings.NewReader(`{"error":{"details":[{"errorCode":"UNREGISTERED"}]}}`))}, nil
			}
			raw, _ := io.ReadAll(r.Body)
			sent = r.Header.Get("Authorization") == "Bearer local" && strings.Contains(string(raw), `"notice":"n1"`)
		default:
			t.Error("unexpected endpoint")
		}
		return &http.Response{StatusCode: 200, Body: io.NopCloser(strings.NewReader(body))}, nil
	})}
	if err = push("registration", notice{ID: "n1", Kind: "reply"}); err != nil || !sent {
		t.Fatal("push", err)
	}

	h := api()
	token := ""
	request := func(method, path, raw string, want int) string {
		t.Helper()
		r := httptest.NewRequest(method, "/v1/"+path, strings.NewReader(raw))
		r.Header.Set("Authorization", "Bearer "+token)
		w := httptest.NewRecorder()
		h.ServeHTTP(w, r)
		if w.Code != want {
			t.Fatalf("%s got %d want %d", path, w.Code, want)
		}
		return w.Body.String()
	}
	request("POST", "push/test", "", 401)
	var session struct{ Token string }
	json.Unmarshal([]byte(request("POST", "guests", `{"name":"Lia"}`, 201)), &session)
	token = session.Token
	request("POST", "push/test", "", 409)
	request("PUT", "push", `{"token":"test-registration-12345"}`, 200)
	if status := request("GET", "push", "", 200); !strings.Contains(status, `"registered":true`) || strings.Contains(status, "test-registration") {
		t.Fatal("push status")
	}
	request("POST", "push/test", "", 200)
	expired = true
	request("POST", "push/test", "", 410)
	if !strings.Contains(request("GET", "push", "", 200), `"registered":false`) {
		t.Fatal("stale registration")
	}
	request("POST", "push/test", "", 429)
}
func TestAndroidPushPayloads(t *testing.T) {
	call := pushPayload("registration", notice{ID: "call1", Kind: "incoming_call", Channel: "dm", At: time.Now()})
	if call["notification"] != nil || call["data"].(object)["call"] != "call1" || call["android"].(object)["ttl"] != "45s" {
		t.Fatal(call)
	}
	dm := pushPayload("registration", notice{ID: "n", Kind: "dm", Channel: "chat", Message: 42})
	data := dm["data"].(object)
	if data["message"] != "42" || data["channel"] != "chat" {
		t.Fatal(dm)
	}
}
