package main

import (
	"bytes"
	"encoding/json"
	"net/http/httptest"
	"os"
	"path/filepath"
	"strings"
	"testing"
)

func TestFollowersVoiceAndStorage(t *testing.T) {
	t.Chdir(t.TempDir())
	t.Setenv("DATABASE_URL", "")
	t.Setenv("S3_ENDPOINT", "")
	t.Setenv("TAKO_DATA_KEY", strings.Repeat("ab", 32))
	h := routes(storage())
	req := func(token, method, path, body string, status int, out any) string {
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
		return w.Body.String()
	}
	type login struct {
		Token string
		User  guest
	}
	var a, b, c login
	for i, u := range []*login{&a, &b, &c} {
		req("", "POST", "register", `{"handle":"`+[]string{"ana", "bia", "lia"}[i]+`","name":"Teste","password":"exemplo-1234"}`, 201, u)
	}
	base := "users/" + b.User.ID
	for range 2 {
		req(a.Token, "PUT", base+"/follow", "", 200, nil)
	}
	var user guest
	req(b.Token, "GET", "me", "", 200, &user)
	if user.Followers != 1 || user.Verified {
		t.Fatal(user)
	}
	req(a.Token, "POST", "dm/"+b.User.ID, "", 403, nil)
	req(a.Token, "POST", "friends/"+b.User.ID, "", 200, nil)
	req(b.Token, "POST", "friends/"+a.User.ID, "", 200, nil)
	var dm room
	req(a.Token, "POST", "dm/"+b.User.ID, "", 201, &dm)
	path := "channels/" + dm.ID
	var file struct{ ID string }
	sample := "OggS\x00OpusHead-sample"
	req(a.Token, "POST", path+"/files", sample, 201, &file)
	var msg message
	req(a.Token, "POST", path+"/messages", `{"kind":"voice","attachment":"`+file.ID+`","duration_ms":4200,"text":"mensagem privada"}`, 201, &msg)
	if msg.Voice == nil || msg.Voice.Duration != 4200 {
		t.Fatal(msg)
	}
	req(c.Token, "GET", "files/"+file.ID, "", 404, nil)
	if req(b.Token, "GET", "files/"+file.ID, "", 200, nil) != sample {
		t.Fatal("audio")
	}
	for _, p := range []string{"tako.json", filepath.Join("uploads", file.ID)} {
		data, err := os.ReadFile(p)
		if err != nil || !bytes.HasPrefix(data, []byte(marker)) || bytes.Contains(data, []byte(sample)) || bytes.Contains(data, []byte("mensagem privada")) {
			t.Fatal(p)
		}
	}
	req(b.Token, "PUT", "blocks/"+a.User.ID, "", 200, nil)
	data, _ := storage()
	if len(data.Follows) != 0 || data.History[dm.ID][0].Voice.Duration != 4200 {
		t.Fatal("restart")
	}
}
func TestBadges(t *testing.T) {
	t.Setenv("TAKO_FOUNDERS", "a")
	s := server{state: fresh()}
	s.Profiles["a"] = guest{ID: "a", Handle: "ana"}
	s.Profiles["b"] = guest{ID: "b", Handle: "bia"}
	s.Notices = map[string]notice{}
	s.Follows = map[string]follow{}
	s.Profiles["a"] = guest{ID: "a", Handle: "ana", Followers: 99999}
	s.setFollow("b", "a", true)
	if !s.Profiles["a"].Verified {
		t.Fatal("100k")
	}
	s.setFollow("b", "a", false)
	if s.Profiles["a"].Verified {
		t.Fatal("below threshold")
	}
	routes(s.state, nil)
	if !s.Profiles["a"].Founder || s.Profiles["b"].Founder {
		t.Fatal("founder")
	}
}
