package main

import (
	"encoding/json"
	"github.com/gorilla/websocket"
	"net/http"
	"time"
)

type peer struct {
	conn            *websocket.Conn
	id, room, token string
	out             chan []byte
}

// Called with server locked. Slow consumers reconnect and fetch history.
func (s *server) emit(room, kind string, data any, to string) {
	b, _ := json.Marshal(map[string]any{"type": kind, "data": data})
	for p := range s.peers {
		if p.room == room && s.allowed(room, p.id) && (to == "" || to == p.id) && s.user(p.token).ID != "" {
			select {
			case p.out <- b:
			default:
				p.conn.Close()
			}
		}
	}
}
func (s *server) presence(room string) {
	if room == "" {
		return
	}
	online := map[string]bool{}
	for p := range s.peers {
		if p.room == room && s.allowed(room, p.id) && s.user(p.token).ID != "" {
			online[p.id] = true
		}
	}
	s.emit(room, "presence", online, "")
}
func (s *server) live(w http.ResponseWriter, r *http.Request) {
	up := websocket.Upgrader{}
	c, err := up.Upgrade(w, r, nil)
	if err != nil {
		return
	}
	defer c.Close()
	c.SetReadLimit(65536)
	c.SetReadDeadline(time.Now().Add(8 * time.Second))
	var auth struct{ Token string }
	if c.ReadJSON(&auth) != nil {
		return
	}
	p := &peer{conn: c, room: r.PathValue("id"), token: auth.Token, out: make(chan []byte, 64)}
	s.Lock()
	p.id = s.user(p.token).ID
	if p.id == "" || p.room != "" && !s.allowed(p.room, p.id) {
		s.Unlock()
		return
	}
	until := s.sessions[p.token].Until
	s.peers[p] = true
	if p.room == "" {
		p.out <- []byte(`{"type":"ready"}`)
	}
	s.presence(p.room)
	s.Unlock()
	defer func() { s.Lock(); delete(s.peers, p); close(p.out); s.presence(p.room); s.Unlock() }()
	go func() {
		defer c.Close()
		tick := time.NewTicker(25 * time.Second)
		defer tick.Stop()
		for {
			select {
			case b, ok := <-p.out:
				if !ok {
					return
				}
				c.SetWriteDeadline(time.Now().Add(5 * time.Second))
				if c.WriteMessage(websocket.TextMessage, b) != nil {
					return
				}
			case <-tick.C:
				if c.WriteControl(websocket.PingMessage, nil, time.Now().Add(5*time.Second)) != nil {
					return
				}
			}
		}
	}()
	reset := func(string) error {
		deadline := time.Now().Add(time.Minute)
		if until.Before(deadline) {
			deadline = until
		}
		return c.SetReadDeadline(deadline)
	}
	reset("")
	c.SetPongHandler(reset)
	for {
		var e struct {
			Type, To string
			Data     json.RawMessage
		}
		if c.ReadJSON(&e) != nil {
			return
		}
		s.Lock()
		if s.user(p.token).ID == "" || p.room == "" || !s.allowed(p.room, p.id) {
			s.Unlock()
			return
		}
		switch e.Type {
		case "typing":
			s.emit(p.room, "typing", p.id, "")
		case "signal":
			if e.To != "" && e.To != p.id && !s.blocked(p.id, e.To) {
				s.emit(p.room, "signal", map[string]any{"from": p.id, "payload": e.Data}, e.To)
			}
		}
		s.Unlock()
	}
}
