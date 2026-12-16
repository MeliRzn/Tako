package main

import (
	"context"
	"errors"
	"log/slog"
	"net/http"
	"os"
	"os/signal"
	"strings"
	"syscall"
	"time"

	"github.com/MeliRzn/Tako/backend/internal/api"
	"github.com/MeliRzn/Tako/backend/internal/store"
)

func main() {
	logger := slog.New(slog.NewJSONHandler(os.Stdout, nil))
	databaseURL := strings.TrimSpace(os.Getenv("DATABASE_URL"))
	jwtSecret := []byte(os.Getenv("JWT_SECRET"))
	if databaseURL == "" || len(jwtSecret) < 32 {
		logger.Error("DATABASE_URL and JWT_SECRET (at least 32 bytes) are required")
		os.Exit(1)
	}
	port := strings.TrimSpace(os.Getenv("PORT"))
	if port == "" { port = "8080" }

	startupCtx, cancel := context.WithTimeout(context.Background(), 15*time.Second)
	defer cancel()
	database, err := store.Open(startupCtx, databaseURL)
	if err != nil { logger.Error("database startup failed", "error", err); os.Exit(1) }
	defer database.Pool.Close()
	if err := database.Migrate(startupCtx); err != nil { logger.Error("database migration failed", "error", err); os.Exit(1) }

	server := &http.Server{
		Addr:              ":" + port,
		Handler:           api.NewHandler(database, jwtSecret),
		ReadHeaderTimeout: 5 * time.Second,
		ReadTimeout:       15 * time.Second,
		WriteTimeout:      20 * time.Second,
		IdleTimeout:       60 * time.Second,
	}
	stopCtx, stop := signal.NotifyContext(context.Background(), syscall.SIGINT, syscall.SIGTERM)
	defer stop()
	go func() {
		<-stopCtx.Done()
		shutdownCtx, shutdownCancel := context.WithTimeout(context.Background(), 10*time.Second)
		defer shutdownCancel()
		if err := server.Shutdown(shutdownCtx); err != nil { logger.Error("graceful shutdown failed", "error", err) }
	}()
	logger.Info("TAKO API listening", "address", server.Addr)
	if err := server.ListenAndServe(); err != nil && !errors.Is(err, http.ErrServerClosed) { logger.Error("server failed", "error", err); os.Exit(1) }
}
