package main

import (
	"crypto/rand"
	"encoding/json"
	"net/http"
	"slices"
	"strconv"
	"strings"
	"time"
)

var ranks = map[string]int{"owner": 4, "admin": 3, "moderator": 2, "member": 1}

type room struct {
	Owner        string   `json:"owner,omitempty"`
	Private      bool     `json:"private,omitempty"`
	AllowedRoles []string `json:"allowed_roles,omitempty"`
	AllowedUsers []string `json:"allowed_users,omitempty"`
	Type         string   `json:"type,omitempty"`
	Category     string   `json:"category,omitempty"`
	Minimum      string   `json:"minimum,omitempty"`
	ID           string   `json:"id"`
	Name         string   `json:"name"`
	Mood         string   `json:"mood"`
	Group        string   `json:"community,omitempty"`
	Pair         []string `json:"participants,omitempty"`
}
type customRole struct {
	Name  string `json:"name"`
	Base  string `json:"base"`
	Color string `json:"color"`
}

func (g *group) base(role string) string {
	if v, ok := g.Custom[role]; ok {
		return v.Base
	}
	return role
}

type group struct {
	Icon   string                `json:"icon,omitempty"`
	Custom map[string]customRole `json:"custom,omitempty"`
	ID     string                `json:"id"`
	Name   string                `json:"name"`
	Roles  map[string]string     `json:"roles"`
}
type message struct {
	Voice      *voiceNote          `json:"voice,omitempty"`
	Poll       *poll               `json:"poll,omitempty"`
	Edited     *time.Time          `json:"edited_at,omitempty"`
	Deleted    bool                `json:"deleted,omitempty"`
	Pinned     bool                `json:"pinned,omitempty"`
	Reply      int                 `json:"reply_to,omitempty"`
	Attachment string              `json:"attachment,omitempty"`
	ID         int                 `json:"id"`
	Author     guest               `json:"author"`
	Text       string              `json:"text"`
	Sent       time.Time           `json:"sent_at"`
	Sticker    string              `json:"sticker,omitempty"`
	Reactions  map[string][]string `json:"reactions,omitempty"`
}

func (s *server) allowed(id, user string) bool {
	c := s.Rooms[id]
	if c == nil || user == "" {
		return false
	}
	if c.Group != "" {
		g := s.Groups[c.Group]
		if g == nil {
			return false
		}
		role := g.Roles[user]
		level := ranks[g.base(role)]
		if level == 0 {
			return false
		}
		if c.Private {
			return manager(g.base(role)) || slices.Contains(c.AllowedRoles, role) || slices.Contains(c.AllowedUsers, user)
		}
		return c.Minimum == "" || ranks[g.base(c.Minimum)] > 0 && level >= ranks[g.base(c.Minimum)]
	}
	if len(c.Pair) == 0 {
		return id == "geral" || c.Owner == user
	}
	if !slices.Contains(c.Pair, user) {
		return false
	}
	for _, peer := range c.Pair {
		if s.blocked(user, peer) {
			return false
		}
	}
	return true
}

type input struct {
	Private                                                                                                               *bool    `json:"private"`
	AllowedRoles                                                                                                          []string `json:"allowed_roles"`
	AllowedUsers                                                                                                          []string `json:"allowed_users"`
	Type                                                                                                                  string
	Duration                                                                                                              int `json:"duration_ms"`
	Kind                                                                                                                  string
	Base, Color, Token                                                                                                    string
	Participants, Options                                                                                                 []string
	Choice                                                                                                                *int
	Category, Minimum, Banner, Status, Name, Mood, Community, Role, Text, Sticker, Emoji, Bio, Avatar, Reason, Attachment string
	Reply                                                                                                                 int `json:"reply_to"`
	Through                                                                                                               int
}

func (s *server) handle(w http.ResponseWriter, r *http.Request) {
	var in input
	if r.ContentLength != 0 && r.Method != "GET" && !decode(w, r, &in) {
		return
	}
	s.Lock()
	u := s.user(bearer(r))
	if u.ID == "" {
		s.Unlock()
		fail(w, 401, "Sessão inválida")
		return
	}
	write := r.Method != "GET" && r.Method != "HEAD"
	if write && !s.limit("social:"+u.ID, 120) {
		s.Unlock()
		fail(w, 429, "Aguarde um minuto")
		return
	}
	var before []byte
	if write && s.save != nil {
		before, _ = json.Marshal(s.state)
	}
	s.pending = nil
	code, value := s.apply(r, u, in)
	if code >= 400 {
		s.Unlock()
		fail(w, code, value.(string))
		return
	}
	var stopped []call
	if r.Pattern == "PUT /v1/blocks/{user}" {
		now := time.Now().UTC()
		for key, c := range s.Calls {
			if c.includes(u.ID) && c.includes(r.PathValue("user")) && c.current(now).Ended == nil {
				c.State = "ended"
				c.Ended = &now
				s.Calls[key] = c
				stopped = append(stopped, c)
			}
		}
	}
	if write && !s.persist() {
		var old state
		json.Unmarshal(before, &old)
		s.state = &old
		s.Unlock()
		fail(w, 503, "Falha ao salvar")
		return
	}
	if write {
		s.deliver()
		for _, c := range stopped {
			s.personal(c.Caller, "call", c)
			s.personal(c.Callee, "call", c)
		}
		if c, ok := value.(call); ok {
			s.callEvent(c)
			if c.Ended == nil {
				s.scheduleCall(c)
			}
		}
		if r.Pattern == "POST /v1/channels/{id}/read" {
			cid := r.PathValue("id")
			s.dmEvent(cid, "dm.read", object{"channel": cid, "user": u.ID, "through": value})
		}
		for p := range s.peers {
			if p.room != "" && !s.allowed(p.room, p.id) {
				p.conn.Close()
			}
		}
	}
	if msg, ok := value.(message); write && ok {
		id := r.PathValue("id")
		if ch := s.changed[id]; ch != nil {
			close(ch)
			delete(s.changed, id)
		}
		s.emit(id, "message", msg, "")
		s.dmEvent(id, "dm.message", object{"channel": id, "message": msg})
		if code == 201 && id == "geral" && s.Rooms[id].Group == "" && len(s.Rooms[id].Pair) == 0 {
			webhook(id, msg)
		}
	}
	raw, _ := json.Marshal(value)
	s.Unlock()
	reply(w, code, json.RawMessage(raw))
}
func (s *server) apply(r *http.Request, u guest, in input) (int, any) {
	id := u.ID
	other := r.PathValue("user")
	target := s.Profiles[other]
	name := strings.TrimSpace(in.Name)
	g := s.Groups[r.PathValue("group")]
	cid := r.PathValue("id")
	if other != "" && target.ID == "" {
		return 404, "Usuário inexistente"
	}
	if other != "" && s.blocked(id, other) && (r.Pattern == "POST /v1/friends/{user}" || r.Pattern == "GET /v1/users/{user}") {
		return 403, "Contato indisponível"
	}
	if strings.HasPrefix(r.Pattern, "GET /v1/users/{user}/") || strings.HasSuffix(r.Pattern, "/follow") || r.Pattern == "DELETE /v1/me/followers/{user}" {
		return s.followAction(r, u, target)
	}
	if code, result := s.callAction(r, id, in); code != 0 {
		return code, result
	}
	if code, result := s.directory(r, id, in); code != 0 {
		return code, result
	}
	if code, result := s.extra(r, u, in); code != 0 {
		return code, result
	}
	switch r.Pattern {
	case "GET /v1/me":
		return 200, u
	case "GET /v1/users/{user}":
		return 200, target
	case "GET /v1/friends":
		list := map[string][]guest{"friends": {}, "incoming": {}, "outgoing": {}}
		for k, v := range s.Profiles {
			a, b := s.Requests[id+k], s.Requests[k+id]
			switch {
			case a && b:
				list["friends"] = append(list["friends"], v)
			case a:
				list["outgoing"] = append(list["outgoing"], v)
			case b:
				list["incoming"] = append(list["incoming"], v)
			}
		}
		return 200, list
	case "POST /v1/friends/{user}":
		if other == id {
			return 400, "Usuário inválido"
		}
		if !s.Requests[id+other] {
			kind := "friend_request"
			if s.Requests[other+id] {
				kind = "friend_accepted"
			}
			s.notify(other, id, kind, "", 0)
		}
		s.Requests[id+other] = true
		return 200, map[string]bool{"friends": s.Requests[other+id]}
	case "DELETE /v1/friends/{user}":
		delete(s.Requests, id+other)
		delete(s.Requests, other+id)
		return 200, true
	case "POST /v1/dm/{user}":
		if !s.Requests[id+other] || !s.Requests[other+id] {
			return 403, "Amizade necessária"
		}
		for _, c := range s.Rooms {
			if len(c.Pair) == 2 && slices.Contains(c.Pair, id) && slices.Contains(c.Pair, other) {
				return 200, c
			}
		}
		c := &room{ID: rand.Text(), Name: "DM", Pair: []string{id, other}}
		s.Rooms[c.ID] = c
		return 201, c
	case "GET /v1/communities":
		list := []*group{}
		for _, v := range s.Groups {
			if v.Roles[id] != "" {
				list = append(list, v)
			}
		}
		return 200, list
	case "POST /v1/communities":
		if !valid(name, 48) {
			return 400, "Nome inválido"
		}
		g = &group{ID: rand.Text(), Name: name, Roles: map[string]string{id: "owner"}}
		s.Groups[g.ID] = g
		return 201, g
	case "POST /v1/communities/{group}/invites":
		if g == nil || !manager(g.base(g.Roles[id])) {
			return 403, "Sem permissão"
		}
		code := rand.Text()
		s.Invites[code] = g.ID
		return 201, map[string]string{"code": code}
	case "POST /v1/join/{code}":
		code := r.PathValue("code")
		g = s.Groups[s.Invites[code]]
		if g == nil {
			return 404, "Convite inválido"
		}
		if s.Bans[g.ID+id] {
			return 403, "Banido"
		}
		if g.Roles[id] == "" {
			g.Roles[id] = "member"
			delete(s.Invites, code)
		}
		return 200, g
	case "PUT /v1/communities/{group}/roles/{user}":
		if g == nil || g.Roles[id] != "owner" || other == id || g.Roles[other] == "" {
			return 403, "Sem permissão"
		}
		if _, custom := g.Custom[in.Role]; !custom && in.Role != "admin" && in.Role != "member" && in.Role != "moderator" {
			return 400, "Cargo inválido"
		}
		g.Roles[other] = in.Role
		s.Audit[rand.Text()] = record{id, g.ID, other, "role:" + in.Role, time.Now().UTC()}
		return 200, g
	case "GET /v1/channels":
		list := []*room{}
		for k, c := range s.Rooms {
			if s.allowed(k, id) {
				list = append(list, c)
			}
		}
		return 200, list
	case "POST /v1/channels":
		mood := strings.TrimSpace(in.Mood)
		if !valid(name, 48) || !valid(mood, 20) {
			return 400, "Nome ou clima inválido"
		}
		if in.Community != "" {
			g = s.Groups[in.Community]
			if g == nil || !manager(g.base(g.Roles[id])) {
				return 403, "Sem permissão"
			}
		}
		if len(in.Category) > 64 || in.Minimum != "" && (in.Community == "" || ranks[g.base(in.Minimum)] == 0 || ranks[g.base(in.Minimum)] > ranks[g.base(g.Roles[id])]) {
			return 400, "Categoria ou permissão inválida"
		}
		if in.Type == "" {
			in.Type = "text"
		}
		if in.Type != "text" && (in.Community == "" || (in.Type != "voice" && in.Type != "forum")) {
			return 400, "Tipo de canal inválido"
		}
		c := &room{Type: in.Type, Category: in.Category, Minimum: in.Minimum, ID: rand.Text(), Name: name, Mood: mood, Group: in.Community}
		if in.Community == "" {
			c.Owner = id
			c.Private = true
			if in.AllowedRoles != nil || in.AllowedUsers != nil {
				return 400, "Informe a comunidade"
			}
		} else if !c.access(g, in) {
			return 400, "Revise a privacidade e os membros"
		}
		s.Rooms[c.ID] = c
		return 201, c
	}
	if !s.allowed(cid, id) {
		return 404, "Canal inexistente"
	}
	history := s.History[cid]
	if r.PathValue("number") != "" {
		n, err := strconv.Atoi(r.PathValue("number"))
		if err != nil || n < 1 || n > len(history) || !valid(in.Emoji, 16) {
			return 400, "Reação inválida"
		}
		m := &history[n-1]
		if m.Deleted {
			return 404, "Mensagem removida"
		}
		if m.Reactions == nil {
			m.Reactions = map[string][]string{}
		}
		a := m.Reactions[in.Emoji]
		if i := slices.Index(a, id); i >= 0 {
			a = slices.Delete(a, i, i+1)
		} else {
			a = append(a, id)
		}
		if len(a) == 0 {
			delete(m.Reactions, in.Emoji)
		} else {
			m.Reactions[in.Emoji] = a
		}
		return 200, *m
	}
	text := strings.TrimSpace(in.Text)
	if !valid(text, 2000) && text != "" || text == "" && in.Sticker == "" && in.Attachment == "" || len(in.Sticker) > 64 {
		return 400, "Mensagem inválida"
	}
	if in.Reply < 0 || in.Reply > len(history) || in.Reply > 0 && history[in.Reply-1].Deleted {
		return 400, "Resposta inválida"
	}
	if in.Attachment != "" {
		a := s.Uploads[in.Attachment]
		if a.Owner != id || a.Channel != cid {
			return 403, "Anexo inválido"
		}
	}
	var voice *voiceNote
	if in.Kind != "" || in.Duration != 0 {
		a := s.Uploads[in.Attachment]
		if in.Kind != "voice" || in.Duration < 1 || in.Duration > 600000 || !strings.HasPrefix(a.Type, "audio/") || in.Options != nil || in.Sticker != "" {
			return 400, "Áudio inválido ou duração acima de 10 minutos"
		}
		voice = &voiceNote{in.Duration, a.Type, a.Size}
	}
	var survey *poll
	if in.Options != nil {
		if text == "" || len(in.Options) < 2 || len(in.Options) > 10 {
			return 400, "Informe a pergunta e 2 a 10 opções"
		}
		seen := map[string]bool{}
		for i, opt := range in.Options {
			opt = strings.TrimSpace(opt)
			key := strings.ToLower(opt)
			if !valid(opt, 80) || seen[key] {
				return 400, "Opção inválida ou repetida"
			}
			seen[key] = true
			in.Options[i] = opt
		}
		survey = &poll{Options: in.Options, Votes: map[string]int{}}
	}
	m := message{Voice: voice, Poll: survey, Reply: in.Reply, Attachment: in.Attachment, ID: len(history) + 1, Author: u, Text: text, Sticker: in.Sticker, Sent: time.Now().UTC()}
	s.History[cid] = append(history, m)
	s.messageNotices(cid, m)
	return 201, m
}
func manager(role string) bool { return role == "owner" || role == "admin" }

// A lista explícita substitui o mínimo hierárquico, nunca o amplia implicitamente.
func (c *room) access(g *group, in input) bool {
	if in.Private == nil {
		return in.AllowedRoles == nil && in.AllowedUsers == nil
	}
	if in.Minimum != "" || !*in.Private && (len(in.AllowedRoles) > 0 || len(in.AllowedUsers) > 0) {
		return false
	}
	for _, role := range in.AllowedRoles {
		if ranks[g.base(role)] == 0 {
			return false
		}
	}
	for _, user := range in.AllowedUsers {
		if g.Roles[user] == "" {
			return false
		}
	}
	c.Private = *in.Private
	c.Minimum = ""
	c.AllowedRoles = in.AllowedRoles
	c.AllowedUsers = in.AllowedUsers
	return true
}
