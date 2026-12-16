package main

import (
	"bytes"
	"html"
	"io"
	"mime"
	"mime/multipart"
	"net/http"
	"net/http/httptest"
	"net/mail"
	"strings"
	"testing"
)

func TestMailPages(t *testing.T) {
	h := api()
	for subject, path := range map[string]string{"Verificar conta": "/confirmar-email", "Redefinir senha": "/redefinir-senha"} {
		raw, err := emailMessage("https://example.org", "app@example.org", "a+b@example.org", subject, "ABC234")
		if err != nil {
			t.Fatal(err)
		}
		msg, err := mail.ReadMessage(bytes.NewReader(raw))
		if err != nil {
			t.Fatal(err)
		}
		kind, args, err := mime.ParseMediaType(msg.Header.Get("Content-Type"))
		if err != nil || kind != "multipart/alternative" {
			t.Fatal(kind, err)
		}
		reader := multipart.NewReader(msg.Body, args["boundary"])
		for _, typ := range []string{"text/plain", "text/html"} {
			part, err := reader.NextPart()
			if err != nil || !strings.HasPrefix(part.Header.Get("Content-Type"), typ) {
				t.Fatal(typ, err)
			}
			content, err := io.ReadAll(part)
			if err != nil || !strings.Contains(html.UnescapeString(string(content)), "https://example.org"+path+"#code=ABC234&email=a%2Bb%40example.org") {
				t.Fatal(string(content), err)
			}
		}
		w := httptest.NewRecorder()
		h.ServeHTTP(w, httptest.NewRequest("GET", path, nil))
		if w.Code != 200 || w.Header().Get("Cache-Control") != "no-store" || !strings.Contains(w.Body.String(), "<form") {
			t.Fatal(path)
		}
	}
}
func TestProxyAndRedisFallback(t *testing.T) {
	t.Setenv("TRUSTED_PROXY_IP", "192.0.2.1")
	r := httptest.NewRequest("GET", "/v1/me", nil)
	r.RemoteAddr = "192.0.2.2:55"
	r.Header.Set("X-Real-IP", "203.0.113.2")
	if clientIP(r) != "192.0.2.2" {
		t.Fatal("untrusted proxy")
	}
	r.RemoteAddr = "192.0.2.1:55"
	if clientIP(r) != "203.0.113.2" {
		t.Fatal("trusted proxy")
	}
	t.Setenv("REDIS_ADDR", "invalid")
	h := gateway(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) { w.WriteHeader(204) }))
	for i := 1; i <= 601; i++ {
		w := httptest.NewRecorder()
		h.ServeHTTP(w, r)
		if i <= 600 && w.Code != 204 || i == 601 && w.Code != 429 {
			t.Fatal(i, w.Code)
		}
	}
	r.Header.Set("X-Real-IP", "203.0.113.3")
	w := httptest.NewRecorder()
	h.ServeHTTP(w, r)
	if w.Code != 204 {
		t.Fatal("shared limit")
	}
}
