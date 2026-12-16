package main

import (
	"encoding/json"
	"github.com/gorilla/websocket"
	"net/http/httptest"
	"strings"
	"testing"
	"time"
)

func TestMobileCalls(t *testing.T) {
	h := api()
	ts := httptest.NewServer(h)
	defer ts.Close()
	request := func(token, method, path, body string, status int, out any) {
		t.Helper()
		r := httptest.NewRequest(method, "/v1/"+path, strings.NewReader(body))
		r.Header.Set("Authorization", "Bearer "+token)
		w := httptest.NewRecorder()
		h.ServeHTTP(w, r)
		if w.Code != status {
			t.Fatalf("%s: %d %s", path, w.Code, w.Body.String())
		}
		if out != nil {
			if err := json.Unmarshal(w.Body.Bytes(), out); err != nil {
				t.Fatal(err)
			}
		}
	}
	type login struct {
		Token string
		User  guest
	}
	var a, b, d login
	for _, u := range []*login{&a, &b, &d} {
		request("", "POST", "guests", `{"name":"Teste"}`, 201, u)
	}
	request(a.Token, "POST", "friends/"+b.User.ID, "", 200, nil)
	request(b.Token, "POST", "friends/"+a.User.ID, "", 200, nil)
	var dm room
	request(a.Token, "POST", "dm/"+b.User.ID, "", 201, &dm)
	ws, _, err := websocket.DefaultDialer.Dial("ws"+strings.TrimPrefix(ts.URL, "http")+"/v1/events", nil)
	if err != nil {
		t.Fatal(err)
	}
	defer ws.Close()
	ws.SetReadDeadline(time.Now().Add(5 * time.Second))
	ws.WriteJSON(object{"token": b.Token})
	event := func(kind, state string) {
		t.Helper()
		var e struct {
			Type string
			Data struct{ State string }
		}
		if err := ws.ReadJSON(&e); err != nil || e.Type != kind || e.Data.State != state {
			t.Fatal(e, err)
		}
	}
	event("ready", "")
	request(a.Token, "POST", "channels/"+dm.ID+"/messages", `{"text":"Oi"}`, 201, nil)
	event("dm.message", "")
	var list []conversation
	request(b.Token, "GET", "conversations", "", 200, &list)
	if len(list) != 1 || list[0].Unread != 1 || list[0].Last.Text != "Oi" {
		t.Fatal(list)
	}
	request(b.Token, "POST", "channels/"+dm.ID+"/read", `{"through":1}`, 200, nil)
	event("dm.read", "")
	request(d.Token, "GET", "conversations", "", 200, &list)
	if len(list) != 0 {
		t.Fatal("private chat leaked")
	}
	path := "dms/" + dm.ID + "/calls"
	var v call
	request(a.Token, "POST", path, `{"kind":"video"}`, 201, &v)
	event("call", "ringing")
	if v.current(v.Expires).State != "missed" {
		t.Fatal("timeout")
	}
	p := "calls/" + v.ID
	request(d.Token, "GET", p, "", 404, nil)
	request(a.Token, "POST", p+"/accept", "", 403, nil)
	request(a.Token, "POST", path, `{"kind":"audio"}`, 409, nil)
	request(b.Token, "POST", p+"/accept", "", 200, nil)
	event("call", "active")
	request(b.Token, "POST", p+"/decline", "", 409, nil)
	request(a.Token, "POST", p+"/end", "", 200, nil)
	event("call", "ended")
	request(a.Token, "POST", path, `{"kind":"audio"}`, 201, &v)
	event("call", "ringing")
	request(b.Token, "POST", "calls/"+v.ID+"/decline", "", 200, nil)
	event("call", "declined")
	request(b.Token, "PUT", "blocks/"+a.User.ID, "", 200, nil)
	request(a.Token, "POST", path, `{"kind":"audio"}`, 404, nil)
}
