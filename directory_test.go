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
	for _, typ := range []string{"forum", "voice", "bad"} {
		want := 201
		if typ == "bad" {
			want = 400
		}
		raw := call(a, "POST", "channels", `{"name":"Canal","mood":"ok","type":"`+typ+`","community":"`+strings.TrimPrefix(g, "communities/")+`"}`, want)
		if want == 400 {
			continue
		}
		if field(raw, "type") != typ {
			t.Fatal(raw)
		}
		path := "channels/" + field(raw, "id")
		if typ == "voice" {
			call(b, "POST", path+"/meeting", "", 404)
			continue
		}
		call(a, "POST", path+"/messages", `{"text":"raiz"}`, 201)
		call(a, "POST", path+"/messages", `{"text":"filho","reply_to":1}`, 201)
		call(b, "GET", path+"/topics", "", 404)
		if topics := call(a, "GET", path+"/topics", "", 200); !strings.Contains(topics, "raiz") || strings.Contains(topics, "filho") {
			t.Fatal(topics)
		}
	}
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
