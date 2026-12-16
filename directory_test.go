package main

import (
	"encoding/json"
	"net/http/httptest"
	"strings"
	"testing"
)

func TestDirectory(t *testing.T) {
	h := api()
	call := func(token, verb, path, body string, want int) string {
		t.Helper()
		r := httptest.NewRequest(verb, "/v1/"+path, strings.NewReader(body))
		r.Header.Set("Authorization", "Bearer "+token)
		w := httptest.NewRecorder()
		h.ServeHTTP(w, r)
		if w.Code != want {
			t.Fatalf("%s %s: %d %s", verb, path, w.Code, w.Body.String())
		}
		return strings.TrimSpace(w.Body.String())
	}
	field := func(raw, key string) string {
		var v map[string]any
		if err := json.Unmarshal([]byte(raw), &v); err != nil {
			t.Fatal(err)
		}
		return v[key].(string)
	}
	a := field(call("", "POST", "guests", `{"name":"A"}`, 201), "token")
	b := field(call("", "POST", "register", `{"name":"B","handle":"bia","password":"exemplo-1234"}`, 201), "token")
	if !strings.Contains(call(a, "GET", "users/search?q=BIA", "", 200), `"handle":"bia"`) {
		t.Fatal("search")
	}
	g := "communities/" + field(call(a, "POST", "communities", `{"name":"Space"}`, 201), "id")
	code := field(call(a, "POST", g+"/invites", "", 201), "code")
	call(b, "GET", g+"/members", "", 404)
	call(b, "DELETE", g+"/invites/"+code, "", 404)
	call(a, "DELETE", g+"/invites/"+code, "", 200)
	call(b, "POST", "join/"+code, "", 404)
	call(a, "POST", "channels/geral/messages", `{"text":"teste"}`, 201)
	call(b, "GET", "channels/geral/messages/1", "", 200)
	call(b, "POST", "channels/geral/read", `{"through":1}`, 200)
	if call(b, "GET", "channels/geral/read", "", 200) != "1" || call(a, "GET", "channels/geral/read", "", 200) != "0" {
		t.Fatal("read cursor")
	}
}
