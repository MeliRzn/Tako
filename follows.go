package main

import (
	"net/http"
	"os"
	"sort"
	"strconv"
	"strings"
)

const verificationTarget = 100000

type follow struct{ From, To string }

func (s *server) followRoutes(m *router) {
	if s.Follows == nil {
		s.Follows = map[string]follow{}
	}
	for id, u := range s.Profiles {
		u.Followers = 0
		u.Following = 0
		u.Founder = false
		u.Verified = false
		s.Profiles[id] = u
	}
	for _, edge := range s.Follows {
		a, b := s.Profiles[edge.From], s.Profiles[edge.To]
		a.Following++
		b.Followers++
		s.Profiles[a.ID] = a
		s.Profiles[b.ID] = b
	}
	for id, u := range s.Profiles {
		u.Verified = u.Followers >= verificationTarget
		s.Profiles[id] = u
	}
	for _, id := range strings.Split(os.Getenv("TAKO_FOUNDERS"), ",") {
		id = strings.TrimSpace(id)
		if u, ok := s.Profiles[id]; ok && u.Handle != "" {
			u.Founder = true
			s.Profiles[id] = u
		}
	}
	for _, p := range []string{"PUT /v1/users/{user}/follow", "DELETE /v1/users/{user}/follow", "GET /v1/users/{user}/followers", "GET /v1/users/{user}/following", "GET /v1/users/{user}/relationship", "DELETE /v1/me/followers/{user}"} {
		m.HandleFunc(p, s.handle)
	}
}
func (s *server) setFollow(from, to string, on bool) {
	key := from + ":" + to
	_, exists := s.Follows[key]
	if exists == on {
		return
	}
	a, b := s.Profiles[from], s.Profiles[to]
	if on {
		s.Follows[key] = follow{from, to}
		a.Following++
		b.Followers++
		s.notify(to, from, "follow", "", 0)
	} else {
		delete(s.Follows, key)
		a.Following--
		b.Followers--
	}
	b.Verified = b.Followers >= verificationTarget
	s.Profiles[from] = a
	s.Profiles[to] = b
}
func (s *server) relationship(a, b string) object {
	_, out := s.Follows[a+":"+b]
	_, in := s.Follows[b+":"+a]
	return object{"following": out, "follows_you": in, "friends": s.Requests[a+b] && s.Requests[b+a]}
}
func (s *server) followAction(r *http.Request, u, target guest) (int, any) {
	id, other := u.ID, target.ID
	if s.blocked(id, other) {
		return 404, "Perfil indisponível"
	}
	switch r.Pattern {
	case "GET /v1/users/{user}/relationship":
		return 200, s.relationship(id, other)
	case "GET /v1/users/{user}/followers", "GET /v1/users/{user}/following":
		q := r.URL.Query()
		offset := 0
		if q.Has("offset") {
			n, err := strconv.Atoi(q.Get("offset"))
			if err != nil || n < 0 {
				return 400, "Offset inválido"
			}
			offset = n
		}
		keys := []string{}
		for _, e := range s.Follows {
			a, b := e.From, e.To
			if strings.HasSuffix(r.Pattern, "followers") {
				a, b = b, a
			}
			if a == other && !s.blocked(id, b) {
				keys = append(keys, b)
			}
		}
		sort.Strings(keys)
		list := []guest{}
		for _, key := range keys[min(offset, len(keys)):] {
			list = append(list, s.Profiles[key])
			if len(list) == 50 {
				break
			}
		}
		return 200, list
	}
	if id == other || u.Handle == "" || target.Handle == "" {
		return 403, "Escolha outra conta cadastrada"
	}
	if r.Pattern == "DELETE /v1/me/followers/{user}" {
		s.setFollow(other, id, false)
	} else {
		s.setFollow(id, other, r.Method == "PUT")
	}
	return 200, s.relationship(id, other)
}
