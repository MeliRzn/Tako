package main

import (
	"crypto/rand"
	"net/http"
	"sort"
	"strconv"
	"strings"
	"time"
)

var directoryRoutes = []string{
	"GET /v1/users/search", "GET /v1/friends/{user}", "GET /v1/dms", "DELETE /v1/notifications", "GET /v1/me/mutes",
	"GET /v1/communities/{group}", "PATCH /v1/communities/{group}", "GET /v1/communities/{group}/members", "GET /v1/communities/{group}/channels", "GET /v1/communities/{group}/invites", "DELETE /v1/communities/{group}/invites/{code}", "GET /v1/communities/{group}/bans",
	"GET /v1/channels/{id}/topics", "GET /v1/channels/{id}", "PATCH /v1/channels/{id}", "GET /v1/channels/{id}/messages/{number}", "GET /v1/channels/{id}/online", "GET /v1/channels/{id}/read",
}

// Runs under the same lock and persistence transaction as social writes.
func (s *server) directory(r *http.Request, id string, in input) (int, any) {
	switch r.Pattern {
	case "GET /v1/users/search":
		q := strings.ToLower(strings.TrimSpace(r.URL.Query().Get("q")))
		if len(q) < 3 || len(q) > 24 {
			return 400, "Informe de 3 a 24 caracteres do handle"
		}
		keys := []string{}
		for h, c := range s.Accounts {
			if strings.HasPrefix(h, q) && c.ID != id && !s.blocked(id, c.ID) && (!c.RequireVerification || c.Verified) {
				keys = append(keys, h)
			}
		}
		sort.Strings(keys)
		list := []guest{}
		for _, h := range keys[:min(25, len(keys))] {
			list = append(list, s.Profiles[s.Accounts[h].ID])
		}
		return 200, list
	case "GET /v1/friends/{user}":
		other := r.PathValue("user")
		if s.blocked(id, other) {
			return 404, "Contato indisponível"
		}
		a, b := s.Requests[id+other], s.Requests[other+id]
		status := "none"
		switch {
		case a && b:
			status = "friends"
		case a:
			status = "outgoing"
		case b:
			status = "incoming"
		}
		return 200, object{"status": status}
	case "DELETE /v1/notifications":
		for k, n := range s.Notices {
			if n.Recipient == id {
				delete(s.Notices, k)
			}
		}
		return 200, true
	case "GET /v1/me/mutes":
		list := []string{}
		for k := range s.Rooms {
			if s.Mutes[id+k] && s.allowed(k, id) {
				list = append(list, k)
			}
		}
		sort.Strings(list)
		return 200, list
	case "GET /v1/dms", "GET /v1/communities/{group}/channels":
		gid := r.PathValue("group")
		if gid != "" && (s.Groups[gid] == nil || s.Groups[gid].Roles[id] == "") {
			return 404, "Comunidade inexistente"
		}
		list := []*room{}
		for k, c := range s.Rooms {
			if c.Group == gid && (gid != "" || len(c.Pair) > 0) && s.allowed(k, id) {
				list = append(list, c)
			}
		}
		return 200, list
	case "GET /v1/communities/{group}", "PATCH /v1/communities/{group}", "GET /v1/communities/{group}/members", "GET /v1/communities/{group}/invites", "DELETE /v1/communities/{group}/invites/{code}", "GET /v1/communities/{group}/bans":
		g := s.Groups[r.PathValue("group")]
		if g == nil || g.Roles[id] == "" {
			return 404, "Comunidade inexistente"
		}
		switch r.Pattern {
		case "GET /v1/communities/{group}":
			return 200, g
		case "GET /v1/communities/{group}/members":
			list := []guest{}
			for k := range g.Roles {
				if !s.blocked(k, id) {
					list = append(list, s.Profiles[k])
				}
			}
			return 200, list
		}
		if !manager(g.base(g.Roles[id])) {
			return 403, "Sem permissão"
		}
		switch r.Pattern {
		case "PATCH /v1/communities/{group}":
			name := strings.TrimSpace(in.Name)
			if !valid(name, 48) {
				return 400, "Nome inválido"
			}
			g.Name = name
			s.Audit[rand.Text()] = record{id, g.ID, g.ID, "rename", time.Now().UTC()}
			return 200, g
		case "GET /v1/communities/{group}/invites":
			list := []string{}
			for code, gid := range s.Invites {
				if gid == g.ID {
					list = append(list, code)
				}
			}
			return 200, list
		case "DELETE /v1/communities/{group}/invites/{code}":
			code := r.PathValue("code")
			if s.Invites[code] != g.ID {
				return 404, "Convite inexistente"
			}
			delete(s.Invites, code)
			return 200, true
		case "GET /v1/communities/{group}/bans":
			list := []string{}
			for k := range s.Bans {
				if strings.HasPrefix(k, g.ID) {
					list = append(list, k[len(g.ID):])
				}
			}
			return 200, list
		}
	case "GET /v1/channels/{id}/topics", "GET /v1/channels/{id}", "PATCH /v1/channels/{id}", "GET /v1/channels/{id}/messages/{number}", "GET /v1/channels/{id}/online", "GET /v1/channels/{id}/read":
		cid := r.PathValue("id")
		if !s.allowed(cid, id) {
			return 404, "Canal inexistente"
		}
		c := s.Rooms[cid]
		switch r.Pattern {
		case "GET /v1/channels/{id}/topics":
			if c.Type != "forum" {
				return 400, "Não é um fórum"
			}
			after := 0
			if r.URL.Query().Has("after") {
				n, err := strconv.Atoi(r.URL.Query().Get("after"))
				if err != nil || n < 0 || n > len(s.History[cid]) {
					return 400, "Cursor inválido"
				}
				after = n
			}
			topics := []message{}
			for _, m := range s.History[cid][after:] {
				if m.Reply == 0 && !m.Deleted {
					topics = append(topics, m)
					if len(topics) == 50 {
						break
					}
				}
			}
			return 200, topics
		case "GET /v1/channels/{id}":
			return 200, c
		case "PATCH /v1/channels/{id}":
			g := s.Groups[c.Group]
			if g == nil || !manager(g.base(g.Roles[id])) {
				return 403, "Sem permissão"
			}
			name, mood := strings.TrimSpace(in.Name), strings.TrimSpace(in.Mood)
			if !valid(name, 48) || !valid(mood, 20) || len(in.Category) > 64 {
				return 400, "Canal inválido"
			}
			if in.Minimum != "" || !c.access(g, in) {
				return 400, "Revise as permissões"
			}
			c.Name, c.Mood, c.Category = name, mood, in.Category
			s.Audit[rand.Text()] = record{id, g.ID, cid, "channel:update", time.Now().UTC()}
			return 200, c
		case "GET /v1/channels/{id}/messages/{number}":
			n, err := strconv.Atoi(r.PathValue("number"))
			if err != nil || n < 1 || n > len(s.History[cid]) {
				return 404, "Mensagem inexistente"
			}
			return 200, s.History[cid][n-1]
		case "GET /v1/channels/{id}/online":
			online := map[string]bool{}
			for p := range s.peers {
				if p.room == cid && s.allowed(cid, p.id) && s.user(p.token).ID != "" {
					online[p.id] = true
				}
			}
			return 200, online
		case "GET /v1/channels/{id}/read":
			return 200, s.Reads[id+cid]
		}
	}
	return 0, nil
}
