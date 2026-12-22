package main

import (
	"crypto/rand"
	"net/http"
	"strconv"
	"strings"
	"time"
)

type record struct {
	Actor  string    `json:"actor"`
	Group  string    `json:"community"`
	Target string    `json:"target"`
	Action string    `json:"action"`
	At     time.Time `json:"at"`
}

func (s *server) blocked(a, b string) bool { return s.Blocks[a+b] || s.Blocks[b+a] }
func (s *server) extraRoutes(m *router) {
	for _, pattern := range directoryRoutes {
		m.HandleFunc(pattern, s.handle)
	}
	for _, route := range []string{"POST groups", "GET admin/stats", "GET admin/reports", "DELETE admin/reports/{report}", "PUT push", "DELETE push", "POST communities/{group}/roles", "GET notifications", "DELETE notifications/{notice}", "PUT channels/{id}/mute", "DELETE channels/{id}/mute", "GET pulse", "GET blocks", "PUT blocks/{user}", "DELETE blocks/{user}", "GET inbox", "POST channels/{id}/read", "GET channels/{id}/search", "GET communities/{group}/audit", "GET communities/{group}/reports", "POST communities/{group}/reports/{user}", "POST communities/{group}/kick/{user}", "PUT communities/{group}/bans/{user}", "DELETE communities/{group}/bans/{user}", "POST communities/{group}/transfer/{user}", "DELETE communities/{group}/membership"} {
		method, path, _ := strings.Cut(route, " ")
		m.HandleFunc(method+" /v1/"+path, s.handle)
	}
	for _, route := range []string{"GET /thread", "PUT /vote", "DELETE /vote", "PUT /close", "PATCH ", "DELETE ", "PUT /pin", "DELETE /pin", "PUT /star", "DELETE /star"} {
		method, suffix, _ := strings.Cut(route, " ")
		m.HandleFunc(method+" /v1/channels/{id}/messages/{number}"+suffix, s.handle)
	}
	m.HandleFunc("POST /v1/channels/{id}/files", s.files)
	m.HandleFunc("GET /v1/files/{file}", s.files)
	m.HandleFunc("GET /health", func(w http.ResponseWriter, r *http.Request) { reply(w, 200, object{"status": "up"}) })
}
func (s *server) extra(r *http.Request, u guest, in input) (int, any) {
	id, other, cid := u.ID, r.PathValue("user"), r.PathValue("id")
	switch r.Pattern {
	case "GET /v1/admin/stats", "GET /v1/admin/reports", "DELETE /v1/admin/reports/{report}":
		if !admin(id) || u.Handle == "" {
			return 403, "Sem permissão"
		}
		if r.Method == "DELETE" {
			key := r.PathValue("report")
			v, ok := s.Reports[key]
			if !ok {
				return 404, "Denúncia inexistente"
			}
			s.Audit[rand.Text()] = record{id, v.Group, v.Target, "report:resolved", time.Now().UTC()}
			delete(s.Reports, key)
			return 200, true
		}
		if strings.HasSuffix(r.Pattern, "stats") {
			return 200, s.stats()
		}
		return 200, s.Reports
	case "PUT /v1/push", "DELETE /v1/push":
		return s.registerPush(r, in.Token)
	case "GET /v1/notifications", "DELETE /v1/notifications/{notice}":
		return s.notifications(r, id)
	case "POST /v1/groups":
		return s.createGroupDM(id, in)
	case "GET /v1/pulse":
		counts := map[string]int{}
		cutoff := time.Now().Add(-15 * time.Minute)
		for channel, h := range s.History {
			if !s.allowed(channel, id) {
				continue
			}
			for i := len(h) - 1; i >= 0 && h[i].Sent.After(cutoff); i-- {
				if !h[i].Deleted {
					counts[channel]++
				}
			}
		}
		return 200, counts
	case "GET /v1/blocks":
		list := []string{}
		for k := range s.Blocks {
			if strings.HasPrefix(k, id) {
				list = append(list, k[len(id):])
			}
		}
		return 200, list
	case "PUT /v1/blocks/{user}":
		if id == other {
			return 400, "Usuário inválido"
		}
		s.setFollow(id, other, false)
		s.setFollow(other, id, false)
		s.Blocks[id+other] = true
		delete(s.Requests, id+other)
		delete(s.Requests, other+id)
		return 200, true
	case "DELETE /v1/blocks/{user}":
		delete(s.Blocks, id+other)
		return 200, true
	case "GET /v1/inbox":
		list := map[string]int{}
		for channel, h := range s.History {
			if !s.allowed(channel, id) {
				continue
			}
			for _, m := range h {
				if m.ID > s.Reads[id+channel] && !m.Deleted && m.Author.ID != id {
					list[channel]++
				}
			}
		}
		return 200, list
	}
	if r.PathValue("group") != "" && !strings.HasSuffix(r.Pattern, "/invites") && !strings.Contains(r.Pattern, "/roles/") {
		return s.moderate(r, id, other, in)
	}
	if cid == "" {
		return 0, nil
	}
	if !s.allowed(cid, id) {
		return 404, "Canal inexistente"
	}
	history := s.History[cid]
	key := id + cid
	switch r.Pattern {
	case "PUT /v1/channels/{id}/mute":
		s.Mutes[key] = true
		return 200, true
	case "DELETE /v1/channels/{id}/mute":
		delete(s.Mutes, key)
		return 200, true
	case "POST /v1/channels/{id}/read":
		if in.Through < 0 || in.Through > len(history) {
			return 400, "Cursor inválido"
		}
		s.Reads[key] = max(s.Reads[key], in.Through)
		for k, n := range s.Notices {
			if n.Recipient == id && n.Channel == cid && n.Message <= in.Through {
				delete(s.Notices, k)
			}
		}
		return 200, s.Reads[key]
	case "GET /v1/channels/{id}/search":
		q := r.URL.Query()
		needle := strings.ToLower(q.Get("q"))
		list := []message{}
		for i := len(history) - 1; i >= 0 && len(list) < 100; i-- {
			m := history[i]
			if m.Deleted || q.Get("pinned") == "1" && !m.Pinned || q.Get("starred") == "1" && !s.Stars[key+":"+strconv.Itoa(m.ID)] || !strings.Contains(strings.ToLower(m.Text), needle) {
				continue
			}
			list = append(list, m)
		}
		return 200, list
	}
	if r.PathValue("number") == "" || r.Method == "POST" {
		return 0, nil
	}
	n, err := strconv.Atoi(r.PathValue("number"))
	if err != nil || n < 1 || n > len(history) || history[n-1].Deleted {
		return 404, "Mensagem inexistente"
	}
	m := &history[n-1]
	if strings.HasSuffix(r.Pattern, "/thread") {
		return thread(history, n, r)
	}
	if strings.HasSuffix(r.Pattern, "/vote") || strings.HasSuffix(r.Pattern, "/close") {
		return vote(m, id, r, in.Choice)
	}
	owner := m.Author.ID == id
	g := s.Groups[s.Rooms[cid].Group]
	mod := g != nil && (manager(g.base(g.Roles[id])) || g.base(g.Roles[id]) == "moderator")
	switch {
	case strings.HasSuffix(r.Pattern, "/star"):
		key += ":" + strconv.Itoa(n)
		if r.Method == "DELETE" {
			delete(s.Stars, key)
		} else {
			s.Stars[key] = true
		}
		return 200, true
	case strings.HasSuffix(r.Pattern, "/pin"):
		if !mod && len(s.Rooms[cid].Pair) == 0 {
			return 403, "Sem permissão"
		}
		m.Pinned = r.Method == "PUT"
	case r.Method == "PATCH":
		if m.Poll != nil {
			return 409, "Pergunta de enquete não pode ser editada"
		}
		if !owner {
			return 403, "Sem permissão"
		}
		text := strings.TrimSpace(in.Text)
		if !valid(text, 2000) {
			return 400, "Texto inválido"
		}
		now := time.Now().UTC()
		m.Text = text
		m.Edited = &now
	case r.Method == "DELETE":
		if !owner && !mod {
			return 403, "Sem permissão"
		}
		*m = message{ID: n, Deleted: true, Sent: m.Sent}
	}
	return 200, *m
}
func (s *server) moderate(r *http.Request, id, other string, in input) (int, any) {
	g := s.Groups[r.PathValue("group")]
	if g == nil || g.Roles[id] == "" {
		return 404, "Comunidade inexistente"
	}
	role := g.base(g.Roles[id])
	mod := manager(role) || role == "moderator"
	now := time.Now().UTC()
	switch r.Pattern {
	case "POST /v1/communities/{group}/roles":
		if role != "owner" {
			return 403, "Sem permissão"
		}
		name := strings.TrimSpace(in.Name)
		if !valid(name, 32) || ranks[in.Base] == 0 || in.Base == "owner" || len(in.Color) != 7 || in.Color[0] != '#' || strings.Trim(in.Color[1:], "0123456789abcdefABCDEF") != "" {
			return 400, "Cargo inválido"
		}
		if g.Custom == nil {
			g.Custom = map[string]customRole{}
		}
		key := rand.Text()
		g.Custom[key] = customRole{name, in.Base, in.Color}
		s.Audit[rand.Text()] = record{id, g.ID, key, "role:create", now}
		return 201, object{"id": key, "role": g.Custom[key]}
	case "GET /v1/communities/{group}/audit", "GET /v1/communities/{group}/reports":
		if !mod {
			return 403, "Sem permissão"
		}
		src := s.Audit
		if strings.HasSuffix(r.Pattern, "reports") {
			src = s.Reports
		}
		list := []record{}
		for _, v := range src {
			if v.Group == g.ID {
				list = append(list, v)
			}
		}
		return 200, list
	case "POST /v1/communities/{group}/reports/{user}":
		reason := strings.TrimSpace(in.Reason)
		if !valid(reason, 500) || g.Roles[other] == "" || other == id {
			return 400, "Denúncia inválida"
		}
		s.Reports[rand.Text()] = record{id, g.ID, other, reason, now}
		return 201, true
	case "DELETE /v1/communities/{group}/membership":
		if role == "owner" {
			return 409, "Transfira a comunidade primeiro"
		}
		delete(g.Roles, id)
	case "POST /v1/communities/{group}/transfer/{user}":
		if role != "owner" || other == id || g.Roles[other] == "" {
			return 403, "Sem permissão"
		}
		g.Roles[id] = "admin"
		g.Roles[other] = "owner"
	case "DELETE /v1/communities/{group}/bans/{user}":
		if !manager(role) {
			return 403, "Sem permissão"
		}
		delete(s.Bans, g.ID+other)
	default:
		rank := ranks
		if !mod || g.Roles[other] == "" || rank[role] <= rank[g.base(g.Roles[other])] {
			return 403, "Sem permissão"
		}
		delete(g.Roles, other)
		if r.Method == "PUT" {
			s.Bans[g.ID+other] = true
		}
	}
	s.Audit[rand.Text()] = record{id, g.ID, other, r.Pattern, now}
	return 200, true
}
