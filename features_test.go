package main

import (
	"database/sql"
	"encoding/json"
	"net/http/httptest"
	"os"
	"strings"
	"testing"
)

func TestSpace(t *testing.T) {
	t.Chdir(t.TempDir())
	t.Setenv("DATABASE_URL", "")
	h := routes(storage())
	call := func(token, method, path, body string, status int) string {
		t.Helper()
		r := httptest.NewRequest(method, "/v1/"+path, strings.NewReader(body))
		r.Header.Set("Authorization", "Bearer "+token)
		w := httptest.NewRecorder()
		h.ServeHTTP(w, r)
		if w.Code != status {
			t.Fatalf("%s %s: got %d %s", method, path, w.Code, w.Body.String())
		}
		return w.Body.String()
	}
	type result struct {
		Token, ID, Code string
		User            guest
	}
	parse := func(raw string) result {
		var v result
		if err := json.Unmarshal([]byte(raw), &v); err != nil {
			t.Fatal(err)
		}
		return v
	}
	a := parse(call("", "POST", "guests", `{"name":"Ana"}`, 201))
	b := parse(call("", "POST", "guests", `{"name":"Bia"}`, 201))
	group := parse(call(a.Token, "POST", "communities", `{"name":"Casa"}`, 201)).ID
	g := "communities/" + group
	invite := func() string { return parse(call(a.Token, "POST", g+"/invites", "", 201)).Code }
	call(b.Token, "POST", "join/"+invite(), "", 200)
	create := func(role string) string {
		return "channels/" + parse(call(a.Token, "POST", "channels", `{"community":"`+group+`","minimum":"`+role+`","name":"Chat","mood":"jogo"}`, 201)).ID
	}
	personal := parse(call(a.Token, "POST", "channels", `{"name":"Só eu","mood":"ok"}`, 201)).ID
	call(b.Token, "GET", "channels/"+personal, "", 404)
	secret := parse(call(a.Token, "POST", "channels", `{"community":"`+group+`","name":"Restrito","mood":"ok","private":true}`, 201)).ID
	if strings.Contains(call(b.Token, "GET", "channels", "", 200), secret) {
		t.Fatal("private channel listed")
	}
	call(b.Token, "POST", "channels/"+secret+"/meeting", "", 404)
	call(a.Token, "PATCH", "channels/"+secret, `{"name":"Restrito","mood":"ok","private":true,"allowed_users":["`+b.User.ID+`"]}`, 200)
	call(b.Token, "GET", "channels/"+secret, "", 200)
	call(a.Token, "PATCH", "channels/"+secret, `{"name":"Restrito","mood":"ok","private":true}`, 200)
	call(b.Token, "GET", "channels/"+secret+"/messages", "", 404)
	staff := create("moderator")
	call(b.Token, "GET", staff+"/messages", "", 404)
	channel := create("member")
	m := channel + "/messages"
	file := parse(call(a.Token, "POST", channel+"/files", "%PDF-1.5\n", 201))
	call(b.Token, "GET", "files/"+file.ID, "", 200)
	call(a.Token, "POST", m, `{"attachment":"`+file.ID+`"}`, 201)
	call(b.Token, "PATCH", m+"/1", `{"text":"x"}`, 403)
	call(a.Token, "PATCH", m+"/1", `{"text":"nova"}`, 200)
	call(a.Token, "PUT", m+"/1/pin", "", 200)
	call(b.Token, "PUT", m+"/1/star", "", 200)
	if !strings.Contains(call(b.Token, "GET", channel+"/search?q=NOVA&starred=1&pinned=1", "", 200), "nova") {
		t.Fatal("search")
	}
	if call(b.Token, "GET", "inbox", "", 200) == "{}\n" {
		t.Fatal("missing unread")
	}
	call(b.Token, "POST", channel+"/read", `{"through":1}`, 200)
	if call(b.Token, "GET", "inbox", "", 200) != "{}\n" {
		t.Fatal("unread")
	}
	call(b.Token, "POST", m, `{"reply_to":1,"text":"sim"}`, 201)
	if !strings.Contains(call(a.Token, "GET", "notifications", "", 200), "reply") {
		t.Fatal("missing notification")
	}
	call(a.Token, "DELETE", m+"/2", "", 200)
	call(b.Token, "POST", g+"/reports/"+a.User.ID, `{"reason":"spam"}`, 201)
	call(b.Token, "GET", g+"/reports", "", 403)
	call(a.Token, "GET", g+"/reports", "", 200)
	call(a.Token, "PUT", g+"/bans/"+b.User.ID, "", 200)
	call(b.Token, "GET", "files/"+file.ID, "", 404)
	call(b.Token, "POST", "join/"+invite(), "", 403)
	call(a.Token, "PUT", "blocks/"+b.User.ID, "", 200)
	call(b.Token, "POST", "friends/"+a.User.ID, "", 403)
	loaded, _ := storage()
	hist := loaded.History[strings.TrimPrefix(channel, "channels/")]
	if len(hist) != 2 || !hist[1].Deleted || hist[0].Text != "nova" {
		t.Fatal("history after restart")
	}
}
func TestLegacyMigration(t *testing.T) {
	t.Setenv("TAKO_DATA_KEY", "")
	url := os.Getenv("TAKO_TEST_DATABASE_URL")
	if url == "" {
		t.Skip("Requires isolated Postgres")
	}
	db, err := sql.Open("postgres", url)
	if err != nil {
		t.Fatal(err)
	}
	defer db.Close()
	db.SetMaxOpenConns(1)
	if _, err = db.Exec(`CREATE SCHEMA tako_migration_test; SET search_path=tako_migration_test; CREATE TABLE tako_state(id integer PRIMARY KEY,rev bigint NOT NULL,body bytea)`); err != nil {
		t.Fatal(err)
	}
	defer db.Exec(`DROP SCHEMA tako_migration_test CASCADE`)
	legacy := fresh()
	legacy.History["geral"] = []message{{ID: 1, Text: "antes"}}
	b, _ := json.Marshal(legacy)
	if _, err = db.Exec(`INSERT INTO tako_state VALUES(1,10,$1)`, b); err != nil {
		t.Fatal(err)
	}
	data, save, err := postgres(db)
	if err != nil {
		t.Fatal(err)
	}
	if data.History["geral"][0].Text != "antes" {
		t.Fatal("migration")
	}
	data.History["geral"] = append(data.History["geral"], message{ID: 2, Text: "depois"})
	b, _ = json.Marshal(data)
	if err = save(b); err != nil {
		t.Fatal(err)
	}
	again, _, err := postgres(db)
	if err != nil || len(again.History["geral"]) != 2 {
		t.Fatal("reload", err)
	}
	t.Setenv("TAKO_DATA_KEY", strings.Repeat("ab", 32))
	if _, _, err = postgres(db); err != nil {
		t.Fatal(err)
	}
	var encrypted []byte
	if err = db.QueryRow(`SELECT payload FROM tako_messages WHERE id='geral' AND seq=1`).Scan(&encrypted); err != nil || !strings.HasPrefix(string(encrypted), marker) {
		t.Fatal("encrypted migration", err)
	}
	restored, _, err := postgres(db)
	if err != nil || restored.History["geral"][0].Text != "antes" {
		t.Fatal("decrypt", err)
	}
	t.Setenv("TAKO_DATA_KEY", strings.Repeat("cd", 32))
	if _, _, err = postgres(db); err == nil {
		t.Fatal("wrong key accepted")
	}
}
