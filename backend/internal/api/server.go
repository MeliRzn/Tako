package api

import (
	"context"
	"encoding/json"
	"net/http"
	"time"

	"github.com/MeliRzn/Tako/backend/internal/store"
)

func NewHandler(database *store.Postgres, jwtSecret []byte) http.Handler {
	auth := &AuthService{Store: database, JWTSecret: jwtSecret}
	mux := http.NewServeMux()
	mux.HandleFunc("GET /healthz", func(w http.ResponseWriter, r *http.Request) {
		ctx, cancel := context.WithTimeout(r.Context(), 2*time.Second)
		defer cancel()
		if err := database.Pool.Ping(ctx); err != nil {
			writeError(w, http.StatusServiceUnavailable, "database_unavailable", "Serviço temporariamente indisponível.")
			return
		}
		w.Header().Set("Content-Type", "application/json; charset=utf-8")
		_ = json.NewEncoder(w).Encode(map[string]string{"status": "ok"})
	})
	mux.HandleFunc("POST /v1/auth/register", auth.Register)
	mux.HandleFunc("POST /v1/auth/login", auth.Login)
	mux.HandleFunc("POST /v1/auth/refresh", auth.Refresh)
	mux.Handle("POST /v1/auth/logout", auth.Authenticate(http.HandlerFunc(auth.Logout)))
	mux.Handle("GET /v1/me", auth.Authenticate(http.HandlerFunc(auth.Me)))
	return securityHeaders(mux)
}

func securityHeaders(next http.Handler) http.Handler {
	return http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		w.Header().Set("X-Content-Type-Options", "nosniff")
		w.Header().Set("Referrer-Policy", "no-referrer")
		w.Header().Set("X-Frame-Options", "DENY")
		next.ServeHTTP(w, r)
	})
}
