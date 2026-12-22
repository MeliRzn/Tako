package main

import (
	"bytes"
	"crypto/rand"
	"image"
	"image/jpeg"
	"image/png"
	"io"
	"net/http"
	"net/url"
	"os"
	"path/filepath"
	"regexp"
	"strings"
	"unicode/utf8"
)

func (s *server) profileRoutes(m *router) {
	m.HandleFunc("PATCH /v1/me", s.editProfile)
	m.HandleFunc("GET /v1/communities/{group}/icon", func(w http.ResponseWriter, r *http.Request) { s.getPicture(w, r, "icon") })
	for _, method := range []string{"PUT", "DELETE"} {
		m.HandleFunc(method+" /v1/communities/{group}/icon", func(w http.ResponseWriter, r *http.Request) { s.changePicture(w, r, "icon") })
	}
	for _, kind := range []string{"avatar", "banner"} {
		m.HandleFunc("GET /v1/users/{user}/"+kind, func(w http.ResponseWriter, r *http.Request) { s.getPicture(w, r, kind) })
		for _, method := range []string{"PUT", "DELETE"} {
			m.HandleFunc(method+" /v1/me/"+kind, func(w http.ResponseWriter, r *http.Request) { s.changePicture(w, r, kind) })
		}
	}
}

var accentRE = regexp.MustCompile(`^#[a-fA-F0-9]{6}$`)

func (s *server) editProfile(w http.ResponseWriter, r *http.Request) {
	var fields map[string]*string
	if !decode(w, r, &fields) {
		return
	}
	s.Lock()
	status, body := s.patchProfile(s.user(bearer(r)), fields)
	s.Unlock()
	if status != 200 {
		fail(w, status, body.(string))
		return
	}
	reply(w, status, body)
}
func (s *server) patchProfile(old guest, fields map[string]*string) (int, any) {
	if old.ID == "" {
		return 401, "Sessão inválida"
	}
	if !s.limit("profile:"+old.ID, 30) {
		return 429, "Aguarde um minuto"
	}
	if len(fields) == 0 {
		return 400, "Nenhuma alteração"
	}
	u := old
	for key, ptr := range fields {
		v := ""
		if ptr != nil {
			v = strings.TrimSpace(*ptr)
		}
		switch key {
		case "name":
			u.Name = v
		case "handle", "username":
			_, a := fields["handle"]
			if _, b := fields["username"]; a && b {
				return 400, "Use handle ou username, não ambos"
			}
			u.Handle = strings.ToLower(v)
		case "bio":
			u.Bio = v
		case "status":
			u.Status = v
		case "pronouns":
			u.Pronouns = v
		case "accent":
			u.Accent = v
		case "website":
			if v != "" {
				link, err := url.Parse(v)
				if err != nil || link.Scheme != "https" || link.Hostname() == "" || link.User != nil || len(v) > 512 {
					return 400, "Informe um link HTTPS válido"
				}
			}
			u.Website = v
		case "avatar", "banner":
			p := picture(&u, key)
			if *p != v && (strings.HasPrefix(*p, "/v1/") || strings.HasPrefix(v, "/v1/")) {
				return 400, "Use PUT ou DELETE /v1/me/" + key
			}
			*p = v
		default:
			return 400, "Campo de perfil desconhecido"
		}
	}
	if !valid(u.Name, 32) || utf8.RuneCountInString(u.Bio) > 500 || utf8.RuneCountInString(u.Status) > 120 || utf8.RuneCountInString(u.Pronouns) > 40 || len(u.Banner) > 256 || len(u.Avatar) > 256 || u.Accent != "" && !accentRE.MatchString(u.Accent) {
		return 400, "Revise os limites do perfil e a cor #RRGGBB"
	}
	changed := old.Handle != u.Handle
	if changed {
		if old.Handle == "" {
			return 403, "Convidados não possuem username"
		}
		if !handleRE.MatchString(u.Handle) {
			return 400, "Username inválido"
		}
		if _, used := s.Accounts[u.Handle]; used {
			return 409, "Username ocupado"
		}
		s.Accounts[u.Handle] = s.Accounts[old.Handle]
		delete(s.Accounts, old.Handle)
	}
	s.Profiles[u.ID] = u
	if !s.persist() {
		s.Profiles[u.ID] = old
		if changed {
			s.Accounts[old.Handle] = s.Accounts[u.Handle]
			delete(s.Accounts, u.Handle)
		}
		return 503, "Falha ao salvar"
	}
	return 200, u
}

func picture(u *guest, kind string) *string {
	if kind == "avatar" || kind == "icon" {
		return &u.Avatar
	}
	return &u.Banner
}
func picturePrefix(user, kind string) string { return "/v1/users/" + user + "/" + kind + "?v=" }
func iconPrefix(gid string) string           { return "/v1/communities/" + gid + "/icon?v=" }
func (s *server) storedPicture(url, prefix, owner string) (string, attachment, bool) {
	id, ok := strings.CutPrefix(url, prefix)
	a, exists := s.Uploads[id]
	return id, a, ok && exists && a.Owner == owner && a.Channel == ""
}
func (s *server) getPicture(w http.ResponseWriter, r *http.Request, kind string) {
	s.Lock()
	viewer := s.user(bearer(r))
	target := s.Profiles[r.PathValue("user")]
	var id string
	var a attachment
	var ok bool
	if kind == "icon" {
		if g := s.Groups[r.PathValue("group")]; g != nil && g.Roles[viewer.ID] != "" {
			id, a, ok = s.storedPicture(g.Icon, iconPrefix(g.ID), g.ID)
		}
	} else if !s.blocked(viewer.ID, target.ID) {
		id, a, ok = s.storedPicture(*picture(&target, kind), picturePrefix(target.ID, kind), target.ID)
	}
	s.Unlock()
	if viewer.ID == "" {
		fail(w, 401, "Sessão inválida")
		return
	}
	if !ok || r.URL.Query().Has("v") && r.URL.Query().Get("v") != id {
		fail(w, 404, "Imagem indisponível")
		return
	}
	w.Header().Set("Content-Type", a.Type)
	w.Header().Set("X-Content-Type-Options", "nosniff")
	w.Header().Set("Cache-Control", "private, no-store")
	if a.Cloud {
		serveMedia(w, r, id)
	} else {
		http.ServeFile(w, r, filepath.Join("uploads", id))
	}
}

var pictureSlots = make(chan struct{}, 2)

func preparePicture(w http.ResponseWriter, r *http.Request, kind string) (string, attachment, bool) {
	select {
	case pictureSlots <- struct{}{}:
		defer func() { <-pictureSlots }()
	default:
		fail(w, 429, "Tente novamente")
		return "", attachment{}, false
	}
	limit := int64(8 << 20)
	if kind == "avatar" || kind == "icon" {
		limit = 4 << 20
	}
	raw, err := io.ReadAll(http.MaxBytesReader(w, r.Body, limit))
	if err != nil {
		fail(w, 413, "Imagem muito grande")
		return "", attachment{}, false
	}
	cfg, format, err := image.DecodeConfig(bytes.NewReader(raw))
	if err != nil || (format != "jpeg" && format != "png") {
		fail(w, 415, "Envie JPEG ou PNG")
		return "", attachment{}, false
	}
	if cfg.Width > 4096 || cfg.Height > 4096 || cfg.Width*cfg.Height > 8000000 {
		fail(w, 413, "Máximo 4096 por lado e 8 megapixels")
		return "", attachment{}, false
	}
	pic, _, err := image.Decode(bytes.NewReader(raw))
	if err != nil {
		fail(w, 400, "Imagem corrompida")
		return "", attachment{}, false
	}
	var clean bytes.Buffer
	if format == "png" {
		err = png.Encode(&clean, pic)
	} else {
		err = jpeg.Encode(&clean, pic, &jpeg.Options{Quality: 90})
	}
	if err != nil || int64(clean.Len()) > limit {
		fail(w, 413, "Reduza a imagem")
		return "", attachment{}, false
	}
	id := rand.Text()
	a := attachment{Cloud: os.Getenv("S3_ENDPOINT") != "", Size: clean.Len(), Type: "image/" + format}
	path := filepath.Join("uploads", id)
	if saveMedia(r.Context(), a.Cloud, path, id, clean.Bytes()) != nil {
		cleanupMedia(a.Cloud, path, id)
		fail(w, 503, "Falha ao armazenar imagem")
		return "", attachment{}, false
	}
	return id, a, true
}
func (s *server) changePicture(w http.ResponseWriter, r *http.Request, kind string) {
	token := bearer(r)
	s.Lock()
	user := s.user(token)
	gid := r.PathValue("group")
	canEdit := func() bool {
		g := s.Groups[gid]
		return kind != "icon" || g != nil && manager(g.base(g.Roles[user.ID]))
	}
	if user.ID != "" && !canEdit() {
		s.Unlock()
		fail(w, 403, "Sem permissão")
		return
	}
	ok := user.ID != "" && s.limit("picture:"+user.ID, 10) && s.limit("upload:all", 60)
	s.Unlock()
	if user.ID == "" {
		fail(w, 401, "Sessão inválida")
		return
	}
	if !ok {
		fail(w, 429, "Aguarde um minuto")
		return
	}
	var id string
	var a attachment
	if r.Method == "PUT" {
		id, a, ok = preparePicture(w, r, kind)
		if !ok {
			return
		}
	}
	saved := false
	defer func() {
		if !saved && id != "" {
			cleanupMedia(a.Cloud, filepath.Join("uploads", id), id)
		}
	}()
	s.Lock()
	old := s.user(token)
	if old.ID != user.ID {
		s.Unlock()
		fail(w, 401, "Sessão inválida")
		return
	}
	if !canEdit() {
		s.Unlock()
		fail(w, 403, "Sem permissão")
		return
	}
	u := old
	var dest *string
	var prefix string
	if kind == "icon" {
		dest = &s.Groups[gid].Icon
		prefix = iconPrefix(gid)
		a.Owner = gid
	} else {
		dest = picture(&u, kind)
		prefix = picturePrefix(u.ID, kind)
		a.Owner = u.ID
	}
	original := *dest
	prev, asset, exists := s.storedPicture(original, prefix, a.Owner)
	*dest = ""
	if id != "" {
		s.Uploads[id] = a
		*dest = prefix + id
	}
	if exists {
		delete(s.Uploads, prev)
	}
	if kind != "icon" {
		s.Profiles[u.ID] = u
	}
	if !s.persist() {
		*dest = original
		if kind != "icon" {
			s.Profiles[u.ID] = old
		}
		delete(s.Uploads, id)
		if exists {
			s.Uploads[prev] = asset
		}
		s.Unlock()
		fail(w, 503, "Falha ao salvar perfil")
		return
	}
	saved = true
	var result any = u
	if kind == "icon" {
		result = object{"icon": *dest}
	}
	s.Unlock()
	reply(w, 200, result)
	if exists {
		cleanupMedia(asset.Cloud, filepath.Join("uploads", prev), prev)
	}
}
