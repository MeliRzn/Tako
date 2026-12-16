package main

import (
	"encoding/json"
	"net/http/httptest"
	"strings"
	"testing"
)

func TestContract(t *testing.T) {
	m := api().(*router)
	var contract struct{ Paths map[string]map[string]any }
	raw, err := documentation.ReadFile("docs/openapi.json")
	if err != nil {
		t.Fatal(err)
	}
	if err = json.Unmarshal(raw, &contract); err != nil {
		t.Fatal(err)
	}
	for path, ops := range contract.Paths {
		for method := range ops {
			pattern := strings.ToUpper(method) + " " + path
			if !m.registered[pattern] {
				t.Errorf("unknown %s", pattern)
			}
			delete(m.registered, pattern)
		}
	}
	for pattern := range m.registered {
		if pattern != "GET /client.mjs" && pattern != "GET /call" {
			t.Error("undocumented", pattern)
		}
	}
}
func TestDiscussions(t *testing.T) {
	h := api()
	call := func(token, method, path, body string, status int) string {
		t.Helper()
		r := httptest.NewRequest(method, "/v1/"+path, strings.NewReader(body))
		r.Header.Set("Authorization", "Bearer "+token)
		w := httptest.NewRecorder()
		h.ServeHTTP(w, r)
		if w.Code != status {
			t.Fatalf("%s %s: %d %s", method, path, w.Code, w.Body.String())
		}
		return w.Body.String()
	}
	type session struct {
		Token string
		User  guest
	}
	join := func() session {
		var v session
		json.Unmarshal([]byte(call("", "POST", "guests", `{"name":"Kai"}`, 201)), &v)
		return v
	}
	a, b, c, d := join(), join(), join(), join()
	for _, other := range []session{b, c} {
		call(a.Token, "POST", "friends/"+other.User.ID, "", 200)
		call(other.Token, "POST", "friends/"+a.User.ID, "", 200)
	}
	var group room
	json.Unmarshal([]byte(call(a.Token, "POST", "groups", `{"name":"Time","participants":["`+b.User.ID+`","`+c.User.ID+`"]}`, 201)), &group)
	base := "channels/" + group.ID + "/messages"
	call(d.Token, "GET", base, "", 404)
	call(a.Token, "POST", base, `{"text":"Hora?","options":["15h","16h"]}`, 201)
	call(b.Token, "PUT", base+"/1/vote", `{"choice":0}`, 200)
	call(c.Token, "PUT", base+"/1/close", "", 403)
	call(a.Token, "PUT", base+"/1/close", "", 200)
	call(b.Token, "DELETE", base+"/1/vote", "", 409)
	call(c.Token, "POST", base, `{"text":"Oi","reply_to":1}`, 201)
	call(a.Token, "POST", base, `{"text":"outra"}`, 201)
	call(b.Token, "POST", base, `{"text":"sim","reply_to":2}`, 201)
	var page []message
	err := json.Unmarshal([]byte(call(a.Token, "GET", base+"/1/thread?after=1", "", 200)), &page)
	if err != nil || len(page) != 2 || page[1].ID != 4 {
		t.Fatal("thread", err)
	}
	call(a.Token, "POST", "dm/"+b.User.ID, "", 201)
}
