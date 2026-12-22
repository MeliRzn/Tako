package main

import (
	"crypto/hmac"
	"crypto/rand"
	"crypto/sha1"
	"crypto/sha256"
	"crypto/subtle"
	"encoding/base32"
	"encoding/binary"
	"encoding/hex"
	"fmt"
	"net"
	"time"
)

const ticketLifetime = 20 * time.Minute

type ticket struct {
	Hash  string
	Until time.Time
}

func digest(v string) string { x := sha256.Sum256([]byte(v)); return hex.EncodeToString(x[:]) }
func newTicket() (ticket, string) {
	v := rand.Text()
	return ticket{digest(v), time.Now().Add(ticketLifetime)}, v
}
func (t ticket) valid(v string) bool { return time.Now().Before(t.Until) && t.Hash == digest(v) }
func secret() string                 { var b [20]byte; rand.Read(b[:]); return base32.StdEncoding.EncodeToString(b[:]) }

// RFC 6238, SHA-1, six digits, 30-second steps.
func otp(key string, step int64) string {
	raw, err := base32.StdEncoding.DecodeString(key)
	if err != nil || len(raw) == 0 {
		return "invalid"
	}
	mac := hmac.New(sha1.New, raw)
	mac.Write(binary.BigEndian.AppendUint64(nil, uint64(step)))
	sum := mac.Sum(nil)
	n := binary.BigEndian.Uint32(sum[sum[len(sum)-1]&15:]) & 0x7fffffff
	return fmt.Sprintf("%06d", n%1000000)
}
func (c *credential) factor(code string) bool {
	if c.Secret == "" {
		return true
	}
	now := time.Now().Unix() / 30
	for step := now - 1; step <= now+1; step++ {
		if step > c.LastStep && subtle.ConstantTimeCompare([]byte(otp(c.Secret, step)), []byte(code)) == 1 {
			c.LastStep = step
			return true
		}
	}
	for i, h := range c.Backup {
		if h == digest(code) {
			c.Backup = append(append([]string{}, c.Backup[:i]...), c.Backup[i+1:]...)
			return true
		}
	}
	return false
}

type bucket struct {
	count int
	end   time.Time
}

func (s *server) limit(key string, max int) bool {
	now := time.Now()
	if len(s.limits) >= 10000 {
		for k, b := range s.limits {
			if now.After(b.end) {
				delete(s.limits, k)
			}
		}
		if len(s.limits) >= 10000 {
			return false
		}
	}
	b := s.limits[key]
	if now.After(b.end) {
		b = bucket{0, now.Add(time.Minute)}
	}
	b.count++
	s.limits[key] = b
	return b.count <= max
}
func remote(addr string) string {
	host, _, err := net.SplitHostPort(addr)
	if err != nil {
		return addr
	}
	return host
}
