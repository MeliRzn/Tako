package main

import (
	"bytes"
	"crypto/rand"
	"io"
	"net/http"
	"os"
	"path/filepath"
	"strings"
	"time"
)

type attachment struct {
	Encrypted bool   `json:"encrypted,omitempty"`
	Cloud     bool   `json:"cloud,omitempty"`
	Owner     string `json:"owner"`
	Channel   string `json:"channel"`
	Type      string `json:"type"`
	Size      int    `json:"size"`
}

func (s *server) files(w http.ResponseWriter, r *http.Request) {
	dir := "uploads"
	token := bearer(r)
	cid := r.PathValue("id")
	s.Lock()
	u := s.user(token)
	if u.ID == "" {
		s.Unlock()
		fail(w, 401, "Sessão inválida")
		return
	}
	if r.Method != "POST" {
		id := r.PathValue("file")
		a, ok := s.Uploads[id]
		if !ok || !s.allowed(a.Channel, u.ID) {
			s.Unlock()
			fail(w, 404, "Arquivo inexistente")
			return
		}
		s.Unlock()
		if a.Encrypted {
			data, err := readPrivateFile(id, a)
			if err != nil {
				fail(w, 503, "Anexo indisponível")
				return
			}
			w.Header().Set("Cache-Control", "private, no-store")
			w.Header().Set("Content-Disposition", "attachment")
			w.Header().Set("X-Content-Type-Options", "nosniff")
			w.Header().Set("Content-Type", a.Type)
			http.ServeContent(w, r, id, time.Time{}, bytes.NewReader(data))
			return
		}
		w.Header().Set("Content-Disposition", "attachment")
		w.Header().Set("X-Content-Type-Options", "nosniff")
		w.Header().Set("Cache-Control", "private, no-store")
		w.Header().Set("Content-Type", a.Type)
		if a.Cloud {
			serveMedia(w, r, id)
		} else {
			http.ServeFile(w, r, filepath.Join(dir, id))
		}
		return
	}
	if !s.allowed(cid, u.ID) {
		s.Unlock()
		fail(w, 404, "Canal inexistente")
		return
	}
	if !s.limit("upload:"+u.ID, 10) || !s.limit("upload:all", 60) {
		s.Unlock()
		fail(w, 429, "Aguarde um minuto")
		return
	}
	encrypt := len(s.Rooms[cid].Pair) > 0 && os.Getenv("TAKO_DATA_KEY") != ""
	s.Unlock()
	raw, err := io.ReadAll(http.MaxBytesReader(w, r.Body, 8<<20))
	if err != nil || len(raw) == 0 {
		fail(w, 413, "Envie de 1 byte a 8 MiB")
		return
	}
	kind := mediaType(raw, r.Header.Get("Content-Type"))
	if !strings.HasPrefix(kind, "audio/") && !strings.HasPrefix(kind, "video/") && !strings.HasPrefix(kind, "image/") && kind != "application/pdf" {
		fail(w, 415, "Formato não suportado")
		return
	}
	id := rand.Text()
	path := filepath.Join(dir, id)
	cloud := os.Getenv("S3_ENDPOINT") != ""
	size := len(raw)
	if encrypt {
		raw, err = protect(raw, "file:"+id)
		if err != nil {
			fail(w, 503, "Falha no armazenamento")
			return
		}
	}
	if saveMedia(r.Context(), cloud, path, id, raw) != nil {
		cleanupMedia(cloud, path, id)
		fail(w, 503, "Falha no armazenamento")
		return
	}
	s.Lock()
	if s.user(token).ID != u.ID || !s.allowed(cid, u.ID) {
		s.Unlock()
		cleanupMedia(cloud, path, id)
		fail(w, 403, "Sem permissão")
		return
	}
	a := attachment{encrypt, cloud, u.ID, cid, kind, size}
	s.Uploads[id] = a
	if !s.persist() {
		delete(s.Uploads, id)
		s.Unlock()
		cleanupMedia(cloud, path, id)
		fail(w, 503, "Falha no armazenamento")
		return
	}
	s.Unlock()
	reply(w, 201, object{"id": id, "file": a})
}
