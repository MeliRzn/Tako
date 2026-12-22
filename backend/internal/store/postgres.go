package store

import (
	"context"
	"embed"
	"errors"
	"fmt"
	"strings"
	"time"

	"github.com/jackc/pgx/v5/pgconn"
	"github.com/jackc/pgx/v5/pgxpool"
)

//go:embed migrations/*.sql
var migrationFiles embed.FS

type User struct {
	ID                 string
	Email              string
	EmailNormalized    string
	Username           string
	UsernameNormalized string
	PasswordHash       string
	CreatedAt          time.Time
}

type Session struct {
	ID        string
	UserID    string
	Email     string
	Username  string
	ExpiresAt time.Time
}

type Postgres struct{ Pool *pgxpool.Pool }

func Open(ctx context.Context, databaseURL string) (*Postgres, error) {
	config, err := pgxpool.ParseConfig(databaseURL)
	if err != nil { return nil, fmt.Errorf("parse database URL: %w", err) }
	config.MaxConns = 20
	config.MinConns = 2
	config.MaxConnLifetime = 30 * time.Minute
	pool, err := pgxpool.NewWithConfig(ctx, config)
	if err != nil { return nil, fmt.Errorf("create PostgreSQL pool: %w", err) }
	if err := pool.Ping(ctx); err != nil { pool.Close(); return nil, fmt.Errorf("connect to PostgreSQL: %w", err) }
	return &Postgres{Pool: pool}, nil
}

func (p *Postgres) Migrate(ctx context.Context) error {
	if _, err := p.Pool.Exec(ctx, `CREATE TABLE IF NOT EXISTS schema_migrations (version TEXT PRIMARY KEY, applied_at TIMESTAMPTZ NOT NULL DEFAULT NOW())`); err != nil {
		return fmt.Errorf("create migration ledger: %w", err)
	}
	const version = "001_initial"
	var applied bool
	if err := p.Pool.QueryRow(ctx, `SELECT EXISTS(SELECT 1 FROM schema_migrations WHERE version = $1)`, version).Scan(&applied); err != nil { return err }
	if applied { return nil }
	sql, err := migrationFiles.ReadFile("migrations/001_initial.sql")
	if err != nil { return err }
	tx, err := p.Pool.Begin(ctx)
	if err != nil { return err }
	defer tx.Rollback(ctx)
	for _, statement := range strings.Split(string(sql), ";") {
		statement = strings.TrimSpace(statement)
		if statement == "" { continue }
		if _, err = tx.Exec(ctx, statement); err != nil { return fmt.Errorf("apply %s: %w", version, err) }
	}
	if _, err = tx.Exec(ctx, `INSERT INTO schema_migrations(version) VALUES($1)`, version); err != nil { return err }
	return tx.Commit(ctx)
}

func (p *Postgres) CreateUser(ctx context.Context, user User) error {
	_, err := p.Pool.Exec(ctx, `INSERT INTO users (id,email,email_normalized,username,username_normalized,password_hash) VALUES ($1,$2,$3,$4,$5,$6)`, user.ID, user.Email, user.EmailNormalized, user.Username, user.UsernameNormalized, user.PasswordHash)
	return err
}

func (p *Postgres) FindUserByIdentifier(ctx context.Context, identifier string) (User, error) {
	var user User
	err := p.Pool.QueryRow(ctx, `SELECT id::text,email,email_normalized,username,username_normalized,password_hash,created_at FROM users WHERE email_normalized=$1 OR username_normalized=$1`, identifier).
		Scan(&user.ID, &user.Email, &user.EmailNormalized, &user.Username, &user.UsernameNormalized, &user.PasswordHash, &user.CreatedAt)
	return user, err
}

func (p *Postgres) FindUserByID(ctx context.Context, id string) (User, error) {
	var user User
	err := p.Pool.QueryRow(ctx, `SELECT id::text,email,email_normalized,username,username_normalized,password_hash,created_at FROM users WHERE id=$1`, id).
		Scan(&user.ID, &user.Email, &user.EmailNormalized, &user.Username, &user.UsernameNormalized, &user.PasswordHash, &user.CreatedAt)
	return user, err
}

func (p *Postgres) CreateSession(ctx context.Context, id, userID string, refreshHash []byte, expiresAt time.Time) error {
	_, err := p.Pool.Exec(ctx, `INSERT INTO sessions(id,user_id,refresh_token_hash,expires_at) VALUES($1,$2,$3,$4)`, id, userID, refreshHash, expiresAt)
	return err
}

func (p *Postgres) RotateSession(ctx context.Context, refreshHash, nextHash []byte, nextExpiry time.Time) (Session, error) {
	tx, err := p.Pool.Begin(ctx)
	if err != nil { return Session{}, err }
	defer tx.Rollback(ctx)
	var session Session
	err = tx.QueryRow(ctx, `SELECT s.id::text,s.user_id::text,u.email,u.username,s.expires_at FROM sessions s JOIN users u ON u.id=s.user_id WHERE s.refresh_token_hash=$1 AND s.revoked_at IS NULL AND s.expires_at>NOW() FOR UPDATE OF s`, refreshHash).
		Scan(&session.ID, &session.UserID, &session.Email, &session.Username, &session.ExpiresAt)
	if err != nil { return Session{}, err }
	_, err = tx.Exec(ctx, `UPDATE sessions SET refresh_token_hash=$1,expires_at=$2 WHERE id=$3`, nextHash, nextExpiry, session.ID)
	if err != nil { return Session{}, err }
	if err = tx.Commit(ctx); err != nil { return Session{}, err }
	session.ExpiresAt = nextExpiry
	return session, nil
}

func (p *Postgres) RevokeSession(ctx context.Context, sessionID string) error {
	_, err := p.Pool.Exec(ctx, `UPDATE sessions SET revoked_at=NOW() WHERE id=$1 AND revoked_at IS NULL`, sessionID)
	return err
}

func (p *Postgres) CheckSession(ctx context.Context, sessionID, userID string) error {
	var valid bool
	err := p.Pool.QueryRow(ctx, `SELECT EXISTS(SELECT 1 FROM sessions WHERE id=$1 AND user_id=$2 AND revoked_at IS NULL AND expires_at>NOW())`, sessionID, userID).Scan(&valid)
	if err != nil { return err }
	if !valid { return fmt.Errorf("session is not active") }
	return nil
}

func IsUniqueViolation(err error) bool {
	var pgErr *pgconn.PgError
	return errors.As(err, &pgErr) && pgErr.Code == "23505"
}
