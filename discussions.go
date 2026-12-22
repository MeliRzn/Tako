package main

import (
	"crypto/rand"
	"net/http"
	"strconv"
	"strings"
)

type poll struct {
	Options []string       `json:"options"`
	Votes   map[string]int `json:"votes"`
	Closed  bool           `json:"closed"`
}

func vote(m *message, id string, r *http.Request, choice *int) (int, any) {
	p := m.Poll
	if p == nil {
		return 404, "Enquete inexistente"
	}
	if strings.HasSuffix(r.Pattern, "/close") {
		if m.Author.ID != id {
			return 403, "Apenas o autor pode encerrar"
		}
		p.Closed = true
		return 200, *m
	}
	if p.Closed {
		return 409, "Enquete encerrada"
	}
	if r.Method == "DELETE" {
		delete(p.Votes, id)
	} else {
		if choice == nil || *choice < 0 || *choice >= len(p.Options) {
			return 400, "Escolha inválida"
		}
		p.Votes[id] = *choice
	}
	return 200, *m
}
func thread(history []message, root int, r *http.Request) (int, any) {
	after := 0
	if r.URL.Query().Has("after") {
		n, err := strconv.Atoi(r.URL.Query().Get("after"))
		if err != nil || n < 0 || n > len(history) {
			return 400, "Cursor inválido"
		}
		after = n
	}
	branch := map[int]bool{root: true}
	page := []message{}
	for _, m := range history[root-1:] {
		if m.ID != root && !branch[m.Reply] {
			continue
		}
		branch[m.ID] = true
		if m.ID > after {
			page = append(page, m)
		}
		if len(page) == 100 {
			break
		}
	}
	return 200, page
}
func (s *server) createGroupDM(id string, in input) (int, any) {
	name := strings.TrimSpace(in.Name)
	if !valid(name, 48) || len(in.Participants) < 2 || len(in.Participants) > 9 {
		return 400, "Informe nome e 2 a 9 amigos"
	}
	members := []string{id}
	for _, other := range in.Participants {
		if !s.Requests[id+other] || !s.Requests[other+id] {
			return 403, "Amizade necessária"
		}
		for _, member := range members {
			if member == other || s.blocked(member, other) {
				return 403, "Grupo indisponível"
			}
		}
		members = append(members, other)
	}
	c := &room{ID: rand.Text(), Name: name, Pair: members}
	s.Rooms[c.ID] = c
	return 201, c
}
