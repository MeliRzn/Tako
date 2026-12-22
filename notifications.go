package main

import (
	"crypto/rand"
	"net/http"
	"sort"
	"strings"
	"time"
)

type notice struct {
	ID        string    `json:"id"`
	Recipient string    `json:"recipient"`
	Kind      string    `json:"kind"`
	From      string    `json:"from"`
	Channel   string    `json:"channel,omitempty"`
	Message   int       `json:"message,omitempty"`
	At        time.Time `json:"at"`
}

func (s *server) notify(to, from, kind, cid string, n int) {
	if to == from || s.blocked(to, from) || s.Mutes[to+cid] {
		return
	}
	id := rand.Text()
	s.Notices[id] = notice{id, to, kind, from, cid, n, time.Now().UTC()}
	s.pending = append(s.pending, s.Notices[id])
}
func (s *server) messageNotices(cid string, m message) {
	targets := map[string]string{}
	for _, other := range s.Rooms[cid].Pair {
		targets[other] = "dm"
	}
	if m.Reply != 0 {
		targets[s.History[cid][m.Reply-1].Author.ID] = "reply"
	}
	for _, word := range strings.Fields(m.Text) {
		if strings.HasPrefix(word, "@") {
			name := strings.ToLower(strings.Trim(word[1:], ",.!?:;"))
			if c, ok := s.Accounts[name]; ok {
				targets[c.ID] = "mention"
			}
		}
	}
	for to, kind := range targets {
		if s.allowed(cid, to) {
			s.notify(to, m.Author.ID, kind, cid, m.ID)
		}
	}
}
func (s *server) notifications(r *http.Request, id string) (int, any) {
	if key := r.PathValue("notice"); key != "" {
		if s.Notices[key].Recipient != id {
			return 404, "Notificação inexistente"
		}
		delete(s.Notices, key)
		return 200, true
	}
	list := []notice{}
	for _, n := range s.Notices {
		if n.Recipient != id || s.blocked(id, n.From) {
			continue
		}
		if n.Channel != "" && (!s.allowed(n.Channel, id) || s.History[n.Channel][n.Message-1].Deleted) {
			continue
		}
		list = append(list, n)
	}
	sort.Slice(list, func(i, j int) bool { return list[i].At.After(list[j].At) })
	return 200, list[:min(len(list), 100)]
}
