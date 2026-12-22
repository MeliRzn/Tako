package main

import (
	_ "embed"
	"encoding/json"
	"io"
	"log"
	"net/http"
	"os"
	"regexp"
	"strconv"
	"strings"
	"sync"
	"time"
	"unicode/utf8"
)

//go:embed call.html
var demo []byte

//go:embed client.mjs
var clientJS []byte

type guest struct {
	FounderIcon  string     `json:"founder_icon,omitempty"`
	VerifiedIcon string     `json:"verified_icon,omitempty"`
	Followers    int        `json:"followers_count"`
	Following    int        `json:"following_count"`
	Verified     bool       `json:"verified"`
	Founder      bool       `json:"founder"`
	CreatedAt    *time.Time `json:"created_at,omitempty"`
	Pronouns     string     `json:"pronouns,omitempty"`
	Accent       string     `json:"accent,omitempty"`
	Website      string     `json:"website,omitempty"`
	Banner       string     `json:"banner,omitempty"`
	Status       string     `json:"status,omitempty"`
	ID           string     `json:"id"`
	Name         string     `json:"name"`
	Handle       string     `json:"handle,omitempty"`
	Bio          string     `json:"bio,omitempty"`
	Avatar       string     `json:"avatar,omitempty"`
}
type credential struct {
	ID, Salt                      string
	Email, Secret, Pending        string
	Verified, RequireVerification bool
	PendingUntil                  time.Time
	LastStep                      int64
	Backup                        []string
	Verify, Reset, LoginVerify    ticket
	Hash                          []byte
}
type session struct {
	Device string
	ID     string
	Until  time.Time
}
type server struct {
	pushConfigured bool
	pending        []notice
	sync.Mutex
	limits map[string]bucket
	send   mailer
	*state
	save     func([]byte) error
	peers    map[*peer]bool
	changed  map[string]chan struct{}
	sessions map[string]session
	kdf      chan struct{}
}
type state struct {
	Follows             map[string]follow
	Calls               map[string]call
	Notices             map[string]notice
	Mutes               map[string]bool
	Blocks, Stars, Bans map[string]bool
	Reads               map[string]int
	Reports, Audit      map[string]record
	Uploads             map[string]attachment
	Devices             map[string]device
	Profiles            map[string]guest
	Accounts            map[string]credential
	Rooms               map[string]*room
	History             map[string][]message
	Groups              map[string]*group
	Invites             map[string]string
	Requests            map[string]bool
}

func fresh() *state {
	return &state{Profiles: map[string]guest{}, Accounts: map[string]credential{}, Rooms: map[string]*room{"geral": {ID: "geral", Name: "Geral", Mood: "resenha"}}, History: map[string][]message{}, Groups: map[string]*group{}, Invites: map[string]string{}, Requests: map[string]bool{}}
}
func reply(w http.ResponseWriter, status int, v any) {
	w.Header().Set("Content-Type", "application/json")
	w.WriteHeader(status)
	json.NewEncoder(w).Encode(v)
}
func fail(w http.ResponseWriter, status int, msg string) {
	if status == 429 {
		w.Header().Set("Retry-After", "60")
	}
	if status == 429 || status >= 500 {
		log.Printf("HTTP %d: %s", status, msg)
	}
	reply(w, status, map[string]string{"error": msg})
}
func decode(w http.ResponseWriter, r *http.Request, v any) bool {
	b := http.MaxBytesReader(w, r.Body, 16384)
	raw, err := io.ReadAll(b)
	if err != nil || json.Unmarshal(raw, v) != nil {
		fail(w, 400, "JSON inválido")
		return false
	}
	return true
}
func valid(s string, max int) bool { return s != "" && utf8.RuneCountInString(s) <= max }
func api() http.Handler            { return routes(fresh(), nil) }
func routes(data *state, save func([]byte) error) http.Handler {
	return routesWithMail(data, save, configuredMail())
}
func routesWithMail(data *state, save func([]byte) error, send mailer) http.Handler {
	for _, c := range data.Rooms {
		if c != nil && c.Type == "" && len(c.Pair) == 0 {
			c.Type = "text"
		}
	}
	if data.Notices == nil {
		data.Notices = map[string]notice{}
	}
	if data.Mutes == nil {
		data.Mutes = map[string]bool{}
	}
	if data.Blocks == nil {
		data.Blocks = map[string]bool{}
	}
	if data.Stars == nil {
		data.Stars = map[string]bool{}
	}
	if data.Bans == nil {
		data.Bans = map[string]bool{}
	}
	if data.Reads == nil {
		data.Reads = map[string]int{}
	}
	if data.Reports == nil {
		data.Reports = map[string]record{}
	}
	if data.Audit == nil {
		data.Audit = map[string]record{}
	}
	if data.Uploads == nil {
		data.Uploads = map[string]attachment{}
	}
	if data.Devices == nil {
		data.Devices = map[string]device{}
	}
	s := &server{limits: map[string]bucket{}, send: send, state: data, save: save, peers: map[*peer]bool{}, sessions: map[string]session{}, changed: map[string]chan struct{}{}, kdf: make(chan struct{}, 4)}
	m := &router{ServeMux: http.NewServeMux(), registered: map[string]bool{}}
	m.docs()
	s.profileRoutes(m)
	m.HandleFunc("GET /confirmar-email", accountPage)
	m.HandleFunc("GET /esqueci-senha", accountPage)
	m.HandleFunc("GET /redefinir-senha", accountPage)
	s.extraRoutes(m)
	s.pushRoutes(m)
	s.followRoutes(m)
	badgeRoutes(m)
	s.callsRoutes(m)
	m.HandleFunc("POST /v1/channels/{id}/meeting", s.meeting)
	m.metrics = s.metrics

	m.HandleFunc("GET /client.mjs", func(w http.ResponseWriter, r *http.Request) {
		w.Header().Set("Content-Type", "text/javascript; charset=utf-8")
		w.Write(clientJS)
	})
	m.HandleFunc("GET /call", func(w http.ResponseWriter, r *http.Request) {
		w.Header().Set("Content-Type", "text/html; charset=utf-8")
		w.Write(demo)
	})
	for _, path := range []string{"guests", "register", "login", "refresh", "email", "verify", "resend", "forgot", "reset", "2fa/setup", "2fa/enable", "2fa/disable"} {
		m.HandleFunc("POST /v1/"+path, s.access)
	}
	for _, pattern := range []string{"GET /v1/security", "GET /v1/devices", "DELETE /v1/devices/{device}", "DELETE /v1/session"} {
		m.HandleFunc(pattern, s.access)
	}
	m.HandleFunc("GET /v1/channels/{id}/live", s.live)
	m.HandleFunc("GET /v1/channels/{id}/messages", s.read)
	for _, path := range []string{"GET me", "GET users/{user}", "GET friends", "POST friends/{user}", "DELETE friends/{user}", "POST dm/{user}", "GET communities", "POST communities", "POST communities/{group}/invites", "POST join/{code}", "PUT communities/{group}/roles/{user}", "GET channels", "POST channels", "POST channels/{id}/messages", "POST channels/{id}/messages/{number}/reactions"} {
		method, p, _ := strings.Cut(path, " ")
		m.HandleFunc(method+" /v1/"+p, s.handle)
	}
	return m
}

var handleRE = regexp.MustCompile(`^[a-z0-9_]{3,24}$`)

func bearer(r *http.Request) string {
	t, ok := strings.CutPrefix(r.Header.Get("Authorization"), "Bearer ")
	if !ok {
		return ""
	}
	return t
}
func (s *server) user(token string) guest {
	v := s.sessions[token]
	if time.Now().After(v.Until) {
		return guest{}
	}
	return s.Profiles[v.ID]
}
func (s *server) persist() bool {
	if s.save == nil {
		return true
	}
	b, err := json.Marshal(s.state)
	return err == nil && s.save(b) == nil
}
func (s *server) read(w http.ResponseWriter, r *http.Request) {
	id := r.PathValue("id")
	q := r.URL.Query()
	after := 0
	if q.Has("after") {
		n, err := strconv.Atoi(q.Get("after"))
		if err != nil || n < 0 {
			fail(w, 400, "Cursor inválido")
			return
		}
		after = n
	}
	for wait := q.Get("wait") == "1"; ; wait = false {
		s.Lock()
		u := s.user(bearer(r))
		if u.ID == "" {
			s.Unlock()
			fail(w, 401, "Sessão inválida")
			return
		}
		if !s.allowed(id, u.ID) {
			s.Unlock()
			fail(w, 404, "Canal inexistente")
			return
		}
		history := s.History[id]
		if after > len(history) {
			s.Unlock()
			fail(w, 400, "Cursor inválido")
			return
		}
		if !wait || after < len(history) {
			page := append([]message{}, history[after:][:min(100, len(history)-after)]...)
			b, _ := json.Marshal(page)
			s.Unlock()
			reply(w, 200, json.RawMessage(b))
			return
		}
		if s.changed[id] == nil {
			s.changed[id] = make(chan struct{})
		}
		ch := s.changed[id]
		s.Unlock()
		select {
		case <-r.Context().Done():
			return
		case <-ch:
		case <-time.After(20 * time.Second):
		}
	}
}
func listenAddr() string {
	for _, key := range []string{"SERVER_PORT", "PORT"} {
		if value := strings.TrimSpace(os.Getenv(key)); value != "" {
			port, err := strconv.ParseUint(value, 10, 16)
			if err != nil || port == 0 {
				log.Fatalf("%s deve ser uma porta entre 1 e 65535", key)
			}
			return "0.0.0.0:" + value
		}
	}
	return "0.0.0.0:8080"
}
func main() {
	addr := listenAddr()
	data, save := storage()
	app := routes(data, save)
	if addr := os.Getenv("METRICS_ADDR"); addr != "" {
		metrics := http.NewServeMux()
		metrics.HandleFunc("GET /metrics", app.(*router).metrics)
		go func() { log.Fatal(http.ListenAndServe(addr, metrics)) }()
	}
	srv := http.Server{Addr: addr, Handler: gateway(app), ReadTimeout: 10 * time.Second, WriteTimeout: 35 * time.Second, IdleTimeout: 60 * time.Second}
	log.Printf("Tako API: %s", addr)
	log.Fatal(srv.ListenAndServe())
}
