package main

import (
	"bufio"
	"context"
	"crypto/hmac"
	"crypto/sha256"
	"encoding/base64"
	"encoding/json"
	"fmt"
	"log"
	"net"
	"net/http"
	"os"
	"strconv"
	"strings"
	"sync/atomic"
	"time"
)

var outbound = &http.Client{Timeout: 12 * time.Second, CheckRedirect: func(*http.Request, []*http.Request) error { return http.ErrUseLastResponse }}

func mac(key []byte, text string) []byte {
	m := hmac.New(sha256.New, key)
	m.Write([]byte(text))
	return m.Sum(nil)
}
func segment(value any) string {
	raw, _ := json.Marshal(value)
	return base64.RawURLEncoding.EncodeToString(raw)
}
func (s *server) meeting(w http.ResponseWriter, r *http.Request) {
	id := r.PathValue("id")
	s.Lock()
	u := s.user(bearer(r))
	allowed := s.allowed(id, u.ID)
	if key := r.PathValue("call"); key != "" {
		c := s.Calls[key].current(time.Now())
		allowed = c.State == "active" && c.includes(u.ID) && s.allowed(c.Channel, u.ID)
		id = "call-" + key
	}
	s.Unlock()
	if u.ID == "" {
		fail(w, 401, "Sessão inválida")
		return
	}
	if !allowed {
		fail(w, 404, "Canal inexistente")
		return
	}
	url, key, secret := os.Getenv("LIVEKIT_URL"), os.Getenv("LIVEKIT_KEY"), os.Getenv("LIVEKIT_SECRET")
	if url == "" || key == "" || len(secret) < 32 {
		fail(w, 503, "LiveKit não configurado")
		return
	}
	now := time.Now()
	expires := now.Add(5 * time.Minute)
	payload := object{"iss": key, "sub": u.ID, "name": u.Name, "nbf": now.Unix() - 5, "exp": expires.Unix(), "video": object{"roomJoin": true, "room": id, "canPublish": true, "canSubscribe": true}}
	jwt := segment(object{"alg": "HS256", "typ": "JWT"}) + "." + segment(payload)
	jwt += "." + base64.RawURLEncoding.EncodeToString(mac([]byte(secret), jwt))
	w.Header().Set("Cache-Control", "no-store")
	reply(w, 200, object{"url": url, "token": jwt, "room": id, "expires_at": expires})
}

// One atomic, expiring counter per direct client address. No user input in Lua.
func redisAllow(ctx context.Context, addr, ip string) (bool, error) {
	ctx, cancel := context.WithTimeout(ctx, time.Second)
	defer cancel()
	var dial net.Dialer
	c, err := dial.DialContext(ctx, "tcp", addr)
	if err != nil {
		return false, err
	}
	defer c.Close()
	deadline, _ := ctx.Deadline()
	c.SetDeadline(deadline)
	args := []string{"EVAL", `local n=redis.call('INCR',KEYS[1]); if n==1 then redis.call('EXPIRE',KEYS[1],60) end; return n`, "1", "tako:ip:" + digest(ip)}
	var cmd strings.Builder
	fmt.Fprintf(&cmd, "*%d\r\n", len(args))
	for _, a := range args {
		fmt.Fprintf(&cmd, "$%d\r\n%s\r\n", len(a), a)
	}
	if _, err = fmt.Fprint(c, cmd.String()); err != nil {
		return false, err
	}
	v, err := bufio.NewReader(c).ReadString('\n')
	if err != nil || !strings.HasPrefix(v, ":") {
		return false, fmt.Errorf("redis indisponível")
	}
	n, err := strconv.Atoi(strings.TrimSpace(v[1:]))
	return n <= 600, err
}

var requests, failedDeliveries atomic.Uint64

// Only accept a single value overwritten by our own reverse proxy.
func clientIP(r *http.Request) string {
	peer := remote(r.RemoteAddr)
	trusted := net.ParseIP(os.Getenv("TRUSTED_PROXY_IP"))
	if trusted != nil && trusted.Equal(net.ParseIP(peer)) && len(r.Header.Values("X-Real-IP")) == 1 {
		if ip := net.ParseIP(r.Header.Get("X-Real-IP")); ip != nil {
			return ip.String()
		}
	}
	return peer
}
func gateway(next http.Handler) http.Handler {
	fallback := &server{limits: map[string]bucket{}}
	var retryAt atomic.Int64
	addr := os.Getenv("REDIS_ADDR")
	return http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		if strings.HasPrefix(r.URL.Path, "/v1/") {
			requests.Add(1)
			start := time.Now()
			defer func() {
				if elapsed := time.Since(start); elapsed >= 750*time.Millisecond && r.Pattern != "" && !strings.HasSuffix(r.Pattern, "/live") && !strings.HasSuffix(r.Pattern, "/events") && r.URL.Query().Get("wait") != "1" {
					log.Printf("API lenta: %s %dms", r.Pattern, elapsed.Milliseconds())
				}
			}()
			if addr != "" {
				ip := clientIP(r)
				now := time.Now().Unix()
				local := now < retryAt.Load()
				var ok bool
				if !local {
					var err error
					ok, err = redisAllow(r.Context(), addr, ip)
					if err != nil {
						if r.Context().Err() != nil {
							return
						}
						local = true
						if retryAt.Swap(now+10) <= now {
							log.Print("Redis indisponível; limite local ativo por 10 s")
						}
					}
				}
				if local {
					fallback.Lock()
					ok = fallback.limit(ip, 600)
					fallback.Unlock()
				}
				if !ok {
					fail(w, 429, "Aguarde um minuto")
					return
				}
			}
		}
		next.ServeHTTP(w, r)
	})
}
func (s *server) stats() map[string]uint64 {
	v := map[string]uint64{"messages": 0, "accounts": uint64(len(s.Accounts)), "channels": uint64(len(s.Rooms)), "communities": uint64(len(s.Groups)), "connections": uint64(len(s.peers)), "reports": uint64(len(s.Reports)), "requests_total": requests.Load(), "delivery_errors_total": failedDeliveries.Load()}
	for _, h := range s.History {
		v["messages"] += uint64(len(h))
	}
	return v
}
func (s *server) metrics(w http.ResponseWriter, r *http.Request) {
	s.Lock()
	stats := s.stats()
	s.Unlock()
	w.Header().Set("Content-Type", "text/plain; version=0.0.4")
	for k, v := range stats {
		fmt.Fprintf(w, "tako_%s %d\n", k, v)
	}
}
func admin(id string) bool {
	if id == "" {
		return false
	}
	for _, v := range strings.Split(os.Getenv("TAKO_ADMINS"), ",") {
		if strings.TrimSpace(v) == id {
			return true
		}
	}
	return false
}
