package main

import (
	"encoding/json"
	"github.com/gorilla/websocket"
	"net/http/httptest"
	"os"
	"strings"
	"testing"
	"time"
)

func TestChat(t *testing.T) {
	h := api()
	token := ""
	call := func(method, path, body string, status int, out any) {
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
	call("GET", "channels", "", 401, nil)
	var session struct{ Token string }
	call("POST", "guests", `{"name":"Lia"}`, 201, &session)
	token = session.Token
	var c room
	call("POST", "channels", `{"name":"Arena","mood":"jogo"}`, 201, &c)
	path := "channels/" + c.ID + "/messages"
	call("POST", path, `{"text":" "}`, 400, nil)
	call("POST", path, `{"text":"Oi"}`, 201, nil)
	var msgs []message
	call("GET", path+"?after=0&wait=1", "", 200, &msgs)
	if len(msgs) != 1 || msgs[0].Author.Name != "Lia" || msgs[0].Text != "Oi" {
		t.Fatal(msgs)
	}
	call("GET", path+"?after=1", "", 200, &msgs)
	if len(msgs) != 0 {
		t.Fatal(msgs)
	}
}
func TestSocial(t *testing.T) {
	var snapshot []byte
	h := routes(fresh(), func(b []byte) error { snapshot = b; return nil })
	type result struct {
		Token, ID, Code string
		User            guest
	}
	call := func(token, method, path, body string, status int) result {
		t.Helper()
		r := httptest.NewRequest(method, "/v1/"+path, strings.NewReader(body))
		r.Header.Set("Authorization", "Bearer "+token)
		w := httptest.NewRecorder()
		h.ServeHTTP(w, r)
		if w.Code != status {
			t.Fatalf("%s: %d %s", path, w.Code, w.Body.String())
		}
		var v result
		if w.Body.String()[0] == '{' && !strings.Contains(path, "messages") {
			if err := json.Unmarshal(w.Body.Bytes(), &v); err != nil {
				t.Fatal(err)
			}
		}
		return v
	}
	const account = `{"name":"Ana","handle":"ana","password":"exemplo-12345"}`
	a := call("", "POST", "register", account, 201)
	b := call("", "POST", "guests", `{"name":"B"}`, 201)
	c := call("", "POST", "guests", `{"name":"C"}`, 201)
	call(a.Token, "POST", "friends/"+b.User.ID, "", 200)
	call(a.Token, "POST", "dm/"+b.User.ID, "", 403)
	call(b.Token, "POST", "friends/"+a.User.ID, "", 200)
	dm := call(a.Token, "POST", "dm/"+b.User.ID, "", 201)
	path := "channels/" + dm.ID + "/messages"
	call(c.Token, "GET", path, "", 404)
	call(b.Token, "POST", path, `{"sticker":"wave"}`, 201)
	call(a.Token, "POST", path+"/1/reactions", `{"emoji":"🧡"}`, 200)
	g := call(a.Token, "POST", "communities", `{"name":"G"}`, 201)
	inv := call(a.Token, "POST", "communities/"+g.ID+"/invites", "", 201)
	call(b.Token, "POST", "join/"+inv.Code, "", 200)
	call(c.Token, "POST", "join/"+inv.Code, "", 404)
	body := `{"name":"X","mood":"jogo","community":"` + g.ID + `"}`
	call(b.Token, "POST", "channels", body, 403)
	call(a.Token, "PUT", "communities/"+g.ID+"/roles/"+b.User.ID, `{"role":"admin"}`, 200)
	ch := call(b.Token, "POST", "channels", body, 201)
	call(c.Token, "GET", "channels/"+ch.ID+"/messages", "", 404)
	ts := httptest.NewServer(h)
	defer ts.Close()
	ws, _, err := websocket.DefaultDialer.Dial("ws"+strings.TrimPrefix(ts.URL, "http")+"/v1/channels/"+dm.ID+"/live", nil)
	if err != nil {
		t.Fatal(err)
	}
	defer ws.Close()
	ws.SetReadDeadline(time.Now().Add(2 * time.Second))
	ws.WriteJSON(map[string]string{"token": a.Token})
	var event struct{ Type string }
	if ws.ReadJSON(&event) != nil || event.Type != "presence" {
		t.Fatal(event)
	}
	call(b.Token, "POST", path, `{"text":"Oi"}`, 201)
	if ws.ReadJSON(&event) != nil || event.Type != "message" {
		t.Fatal(event)
	}
	var data state
	if err := json.Unmarshal(snapshot, &data); err != nil {
		t.Fatal(err)
	}
	h = routes(&data, nil)
	call(a.Token, "GET", path, "", 401)
	a = call("", "POST", "login", account, 201)
	call(a.Token, "GET", path, "", 200)
	call(a.Token, "DELETE", "session", "", 200)
	call(a.Token, "GET", "me", "", 401)
}
func TestPostgres(t *testing.T) {
	url := os.Getenv("TAKO_TEST_DATABASE_URL")
	if url == "" {
		t.Skip("Requires isolated Postgres")
	}
	t.Setenv("DATABASE_URL", url)
	data, save := storage()
	_, stale := storage()
	data.Rooms["teste"] = &room{ID: "teste", Name: "Teste"}
	raw, _ := json.Marshal(data)
	if err := save(raw); err != nil {
		t.Fatal(err)
	}
	if stale(raw) == nil {
		t.Fatal("stale write")
	}
	loaded, _ := storage()
	if loaded.Rooms["teste"] == nil {
		t.Fatal("missing room")
	}
}

func TestAccountLifecycle(t *testing.T) {
	t.Chdir(t.TempDir())
	t.Setenv("DATABASE_URL", "")
	h := routes(storage())
	type response struct {
		Token string
		User  guest
	}
	request := func(method, path, body, token string, want int) response {
		t.Helper()
		r := httptest.NewRequest(method, "/v1/"+path, strings.NewReader(body))
		if token != "" {
			r.Header.Set("Authorization", "Bearer "+token)
		}
		w := httptest.NewRecorder()
		h.ServeHTTP(w, r)
		if w.Code != want {
			t.Fatalf("%s: got %d, want %d", path, w.Code, want)
		}
		var result response
		if err := json.Unmarshal(w.Body.Bytes(), &result); err != nil {
			t.Fatal(err)
		}
		if want >= 400 && result.Token != "" {
			t.Fatal("unexpected session")
		}
		return result
	}
	const create = `{"name":"Lia","handle":"Lia_1","password":"teste valido 123"}`
	const login = `{"handle":" lia_1 ","password":"teste valido 123"}`
	request("POST", "register", `{"name":"Lia","handle":"lia_1","password":"          "}`, "", 400)
	a := request("POST", "register", create, "", 201)
	if a.Token == "" || a.User.ID == "" || a.User.Handle != "lia_1" {
		t.Fatal("invalid account")
	}
	request("GET", "me", "", a.Token, 200)
	request("POST", "register", strings.Replace(create, "Lia_1", "lia_1", 1), "", 409)
	request("POST", "login", strings.Replace(login, "123", "456", 1), "", 401)
	h = routes(storage())
	request("GET", "me", "", a.Token, 401)
	b := request("POST", "login", login, "", 201)
	if b.User.ID != a.User.ID || b.Token == "" || b.Token == a.Token {
		t.Fatal("invalid login")
	}
	request("GET", "me", "", b.Token, 200)
}
