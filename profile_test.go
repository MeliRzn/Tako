package main

import (
	"bytes"
	"encoding/json"
	"image"
	"image/png"
	"net/http/httptest"
	"testing"
)

func TestMobileProfile(t *testing.T) {
	t.Chdir(t.TempDir())
	t.Setenv("S3_ENDPOINT", "")
	t.Setenv("DATABASE_URL", "")
	h := routes(storage())
	call := func(token, method, path, body string, status int, out any) {
		t.Helper()
		r := httptest.NewRequest(method, path, bytes.NewBufferString(body))
		r.Header.Set("Authorization", "Bearer "+token)
		w := httptest.NewRecorder()
		h.ServeHTTP(w, r)
		if w.Code != status {
			t.Fatalf("%s %s: %d", method, path, w.Code)
		}
		if out != nil {
			if err := json.Unmarshal(w.Body.Bytes(), out); err != nil {
				t.Fatal(err)
			}
		}
	}
	type session struct {
		Token string
		User  guest
	}
	var a, b session
	call("", "POST", "/v1/register", `{"name":"Lia","handle":"lia","password":"senha-exemplo"}`, 201, &a)
	call("", "POST", "/v1/register", `{"name":"Ana","handle":"ana","password":"senha-exemplo"}`, 201, &b)
	call(a.Token, "PATCH", "/v1/me", `{"bio":"🎶","status":"Oi","accent":"#6044dd"}`, 200, nil)
	call(a.Token, "PATCH", "/v1/me", `{"username":"ana","bio":"alterada"}`, 409, nil)
	var user guest
	call(a.Token, "PATCH", "/v1/me", `{"username":"Lia_2"}`, 200, &user)
	if user.Name != "Lia" || user.Handle != "lia_2" || user.ID != a.User.ID || user.Bio != "🎶" || user.CreatedAt == nil {
		t.Fatal(user)
	}
	var buf bytes.Buffer
	if err := png.Encode(&buf, image.NewRGBA(image.Rect(0, 0, 20, 20))); err != nil {
		t.Fatal(err)
	}
	var g group
	call(a.Token, "POST", "/v1/communities", `{"name":"Teste"}`, 201, &g)
	path := "/v1/communities/" + g.ID + "/icon"
	call(b.Token, "PUT", path, buf.String(), 403, nil)
	call(a.Token, "PUT", path, buf.String(), 200, &g)
	call(b.Token, "GET", g.Icon, "", 404, nil)
	call(a.Token, "GET", g.Icon, "", 200, nil)
	call(a.Token, "DELETE", path, "", 200, nil)
	call(a.Token, "GET", g.Icon, "", 404, nil)
	for _, kind := range []string{"avatar", "banner"} {
		path := "/v1/me/" + kind
		call(a.Token, "PUT", path, "no", 415, nil)
		call(a.Token, "PUT", path, buf.String(), 200, &user)
		url := *picture(&user, kind)
		call("", "GET", url, "", 401, nil)
		call(b.Token, "GET", url, "", 200, nil)
		call(a.Token, "DELETE", path, "", 200, nil)
		call(a.Token, "GET", url, "", 404, nil)
	}
	h = routes(storage())
	call("", "POST", "/v1/login", `{"handle":"lia","password":"senha-exemplo"}`, 401, nil)
	var updated session
	call("", "POST", "/v1/login", `{"handle":"lia_2","password":"senha-exemplo"}`, 201, &updated)
	if updated.User.ID != a.User.ID || updated.User.Status != "Oi" || updated.User.Banner != "" {
		t.Fatal("perfil após reinício")
	}
}
