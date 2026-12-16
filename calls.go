package main

import (
	"crypto/rand"
	"encoding/json"
	"net/http"
	"sort"
	"time"
)

type call struct {
	ID       string     `json:"id"`
	Channel  string     `json:"channel"`
	Caller   string     `json:"caller"`
	Callee   string     `json:"callee"`
	Kind     string     `json:"kind"`
	State    string     `json:"state"`
	Created  time.Time  `json:"created_at"`
	Expires  time.Time  `json:"expires_at"`
	Accepted *time.Time `json:"accepted_at,omitempty"`
	Ended    *time.Time `json:"ended_at,omitempty"`
}

func (c call) includes(id string) bool { return id == c.Caller || id == c.Callee }
func (c call) current(now time.Time) call {
	if c.Ended == nil && !now.Before(c.Expires) {
		if c.State == "ringing" {
			c.State = "missed"
		} else {
			c.State = "ended"
		}
		end := c.Expires
		c.Ended = &end
	}
	return c
}
func (s *server) callsRoutes(m *router) {
	if s.Calls == nil {
		s.Calls = map[string]call{}
	}
	for _, pattern := range []string{"GET /v1/conversations", "GET /v1/calls", "GET /v1/calls/{call}", "POST /v1/dms/{id}/calls", "POST /v1/calls/{call}/accept", "POST /v1/calls/{call}/decline", "POST /v1/calls/{call}/end"} {
		m.HandleFunc(pattern, s.handle)
	}
	m.HandleFunc("GET /v1/events", s.live)
	m.HandleFunc("POST /v1/calls/{call}/meeting", s.meeting)
	for _, v := range s.Calls {
		if v.current(time.Now()).Ended == nil {
			s.scheduleCall(v)
		}
	}
}
func (s *server) scheduleCall(c call) {
	time.AfterFunc(time.Until(c.Expires), func() {
		s.Lock()
		defer s.Unlock()
		v := s.Calls[c.ID]
		if v.Ended != nil || !v.Expires.Equal(c.Expires) {
			return
		}
		next := v.current(time.Now().UTC())
		if next.Ended == nil {
			return
		}
		s.Calls[v.ID] = next
		if !s.persist() {
			s.Calls[v.ID] = v
		}
		s.callEvent(next)
	})
}
func (s *server) personal(user, kind string, data any) {
	b, _ := json.Marshal(object{"type": kind, "data": data})
	for p := range s.peers {
		if p.room == "" && p.id == user && s.user(p.token).ID == user {
			select {
			case p.out <- b:
			default:
				p.conn.Close()
			}
		}
	}
}
func (s *server) callEvent(c call) {
	for _, id := range []string{c.Caller, c.Callee} {
		if s.allowed(c.Channel, id) {
			s.personal(id, "call", c)
		}
	}
}
func (s *server) dmEvent(cid, kind string, data any) {
	for _, id := range s.Rooms[cid].Pair {
		if s.allowed(cid, id) {
			s.personal(id, kind, data)
		}
	}
}
func (s *server) callAction(r *http.Request, id string, in input) (int, any) {
	now := time.Now().UTC()
	switch r.Pattern {
	case "GET /v1/conversations":
		return 200, s.conversations(id)
	case "GET /v1/calls":
		list := []call{}
		for _, v := range s.Calls {
			if v.includes(id) && s.allowed(v.Channel, id) {
				v = v.current(now)
				if r.URL.Query().Get("active") != "1" || v.Ended == nil {
					list = append(list, v)
				}
			}
		}
		sort.Slice(list, func(i, j int) bool { return list[i].Created.After(list[j].Created) })
		return 200, list[:min(100, len(list))]
	case "POST /v1/dms/{id}/calls":
		cid := r.PathValue("id")
		if !s.allowed(cid, id) || len(s.Rooms[cid].Pair) != 2 {
			return 404, "DM individual inexistente"
		}
		if in.Kind != "audio" && in.Kind != "video" {
			return 400, "Escolha audio ou video"
		}
		pair := s.Rooms[cid].Pair
		other := pair[0]
		if other == id {
			other = pair[1]
		}
		if !s.Requests[id+other] || !s.Requests[other+id] {
			return 403, "Amizade necessária"
		}
		if !s.limit("calls:"+id, 6) {
			return 429, "Aguarde um minuto"
		}
		for _, v := range s.Calls {
			if (v.includes(id) || v.includes(other)) && v.current(now).Ended == nil {
				return 409, "Participante ocupado"
			}
		}
		c := call{ID: rand.Text(), Caller: id, Callee: other, Channel: cid, Kind: in.Kind, State: "ringing", Created: now, Expires: now.Add(45 * time.Second)}
		s.Calls[c.ID] = c
		if !s.Mutes[other+cid] {
			s.pending = append(s.pending, notice{ID: c.ID, Recipient: other, From: id, Channel: cid, Kind: "incoming_call", At: now})
		}
		return 201, c
	}
	key := r.PathValue("call")
	if key == "" {
		return 0, nil
	}
	c, ok := s.Calls[key]
	if !ok || !c.includes(id) || !s.allowed(c.Channel, id) {
		return 404, "Ligação inexistente"
	}
	c = c.current(now)
	if r.Method == "GET" || r.Method == "HEAD" {
		return 200, c
	}
	if c.Ended != nil {
		return 409, "Ligação finalizada"
	}
	switch r.Pattern {
	case "POST /v1/calls/{call}/accept", "POST /v1/calls/{call}/decline":
		if c.Callee != id {
			return 403, "Apenas quem recebeu pode atender ou recusar"
		}
		if c.State != "ringing" {
			return 409, "Já atendida"
		}
		if r.Pattern == "POST /v1/calls/{call}/accept" {
			c.State = "active"
			c.Accepted = &now
			c.Expires = now.Add(4 * time.Hour)
		} else {
			c.State = "declined"
			c.Ended = &now
		}
	case "POST /v1/calls/{call}/end":
		if c.State == "ringing" {
			if id != c.Caller {
				return 403, "Use decline"
			}
			c.State = "cancelled"
		} else {
			c.State = "ended"
		}
		c.Ended = &now
	default:
		return 404, "Operação inexistente"
	}
	s.Calls[key] = c
	return 200, c
}

type conversation struct {
	Room   *room          `json:"channel"`
	People []guest        `json:"members"`
	Last   *message       `json:"last_message"`
	Unread int            `json:"unread"`
	Read   map[string]int `json:"read_through"`
	Muted  bool           `json:"muted"`
}

func (s *server) conversations(id string) []conversation {
	list := []conversation{}
	for cid, r := range s.Rooms {
		if len(r.Pair) == 0 || !s.allowed(cid, id) {
			continue
		}
		row := conversation{Room: r, Read: map[string]int{}, Muted: s.Mutes[id+cid]}
		for _, uid := range r.Pair {
			row.People = append(row.People, s.Profiles[uid])
			row.Read[uid] = s.Reads[uid+cid]
		}
		h := s.History[cid]
		for i := len(h) - 1; i >= 0; i-- {
			if h[i].Deleted {
				continue
			}
			if row.Last == nil {
				row.Last = &h[i]
			}
			if h[i].ID <= row.Read[id] {
				break
			}
			if h[i].Author.ID != id {
				row.Unread++
			}
		}
		list = append(list, row)
	}
	sort.Slice(list, func(i, j int) bool {
		a, b := list[i].Last, list[j].Last
		if a == nil && b == nil {
			return list[i].Room.ID < list[j].Room.ID
		}
		return a != nil && (b == nil || a.Sent.After(b.Sent))
	})
	return list
}
