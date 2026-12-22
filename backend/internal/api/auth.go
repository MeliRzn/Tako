package api

import (
	"context"
	"crypto/rand"
	"crypto/sha256"
	"encoding/base64"
	"encoding/json"
	"errors"
	"fmt"
	"io"
	"net/http"
	"net/mail"
	"regexp"
	"strings"
	"time"
	"unicode/utf8"

	"github.com/golang-jwt/jwt/v5"
	"github.com/jackc/pgx/v5"
	"github.com/MeliRzn/Tako/backend/internal/store"
	"golang.org/x/crypto/bcrypt"
)

const accessTokenTTL = 15 * time.Minute
const refreshTokenTTL = 30 * 24 * time.Hour

var usernamePattern = regexp.MustCompile(`^[A-Za-z0-9_]{3,32}$`)

type AuthService struct {
	Store     *store.Postgres
	JWTSecret []byte
}

type registerRequest struct {
	Email    string `json:"email"`
	Username string `json:"username"`
	Password string `json:"password"`
}

type loginRequest struct {
	Identifier string `json:"identifier"`
	Password   string `json:"password"`
}

type refreshRequest struct {
	RefreshToken string `json:"refresh_token"`
}

type publicUser struct {
	ID            string    `json:"id"`
	Email         string    `json:"email"`
	Username      string    `json:"username"`
	EmailVerified bool      `json:"email_verified"`
	CreatedAt     time.Time `json:"created_at"`
}

type authResponse struct {
	AccessToken  string     `json:"access_token"`
	RefreshToken string     `json:"refresh_token"`
	TokenType    string     `json:"token_type"`
	ExpiresIn    int64      `json:"expires_in"`
	User         publicUser `json:"user"`
}

type accessClaims struct {
	SessionID string `json:"sid"`
	jwt.RegisteredClaims
}

type contextKey string
const authenticatedUserKey contextKey = "authenticated_user"

type authenticatedUser struct { UserID, SessionID string }

func (a *AuthService) Register(w http.ResponseWriter, r *http.Request) {
	var input registerRequest
	if !decodeJSON(w, r, &input) { return }
	email := strings.TrimSpace(input.Email)
	username := strings.TrimSpace(input.Username)
	if !validEmail(email) {
		writeError(w, http.StatusBadRequest, "invalid_email", "Informe um e-mail válido.")
		return
	}
	if !usernamePattern.MatchString(username) {
		writeError(w, http.StatusBadRequest, "invalid_username", "O nome de usuário deve ter 3 a 32 caracteres: letras, números ou _. ")
		return
	}
	if !utf8.ValidString(input.Password) || len(input.Password) < 10 || len(input.Password) > 72 {
		writeError(w, http.StatusBadRequest, "invalid_password", "A senha deve ter entre 10 e 72 bytes.")
		return
	}

	hash, err := bcrypt.GenerateFromPassword([]byte(input.Password), bcrypt.DefaultCost)
	if err != nil { writeError(w, http.StatusInternalServerError, "internal_error", "Não foi possível concluir o cadastro."); return }
	id, err := newUUID()
	if err != nil { writeError(w, http.StatusInternalServerError, "internal_error", "Não foi possível concluir o cadastro."); return }
	normalizedEmail := strings.ToLower(email)
	normalizedUsername := strings.ToLower(username)
	user := store.User{ID: id, Email: email, EmailNormalized: normalizedEmail, Username: username, UsernameNormalized: normalizedUsername, PasswordHash: string(hash)}
	if err := a.Store.CreateUser(r.Context(), user); err != nil {
		if store.IsUniqueViolation(err) { writeError(w, http.StatusConflict, "account_exists", "Esse e-mail ou nome de usuário já está em uso."); return }
		writeError(w, http.StatusInternalServerError, "internal_error", "Não foi possível concluir o cadastro.")
		return
	}
	a.issueInitialSession(w, r, user, http.StatusCreated)
}

func (a *AuthService) Login(w http.ResponseWriter, r *http.Request) {
	var input loginRequest
	if !decodeJSON(w, r, &input) { return }
	identifier := strings.ToLower(strings.TrimSpace(input.Identifier))
	if identifier == "" || len(identifier) > 254 || input.Password == "" {
		writeError(w, http.StatusUnauthorized, "invalid_credentials", "E-mail/nome de usuário ou senha inválidos.")
		return
	}
	user, err := a.Store.FindUserByIdentifier(r.Context(), identifier)
	if err != nil || bcrypt.CompareHashAndPassword([]byte(user.PasswordHash), []byte(input.Password)) != nil {
		writeError(w, http.StatusUnauthorized, "invalid_credentials", "E-mail/nome de usuário ou senha inválidos.")
		return
	}
	a.issueInitialSession(w, r, user, http.StatusOK)
}

func (a *AuthService) Refresh(w http.ResponseWriter, r *http.Request) {
	var input refreshRequest
	if !decodeJSON(w, r, &input) { return }
	if len(input.RefreshToken) < 40 || len(input.RefreshToken) > 128 {
		writeError(w, http.StatusUnauthorized, "invalid_refresh_token", "A sessão expirou. Entre novamente.")
		return
	}
	nextToken, err := randomToken()
	if err != nil { writeError(w, http.StatusInternalServerError, "internal_error", "Não foi possível renovar a sessão."); return }
	session, err := a.Store.RotateSession(r.Context(), tokenHash(input.RefreshToken), tokenHash(nextToken), time.Now().Add(refreshTokenTTL))
	if err != nil {
		writeError(w, http.StatusUnauthorized, "invalid_refresh_token", "A sessão expirou. Entre novamente.")
		return
	}
	access, err := a.signAccessToken(session.UserID, session.ID)
	if err != nil { writeError(w, http.StatusInternalServerError, "internal_error", "Não foi possível renovar a sessão."); return }
	writeJSON(w, http.StatusOK, authResponse{AccessToken: access, RefreshToken: nextToken, TokenType: "Bearer", ExpiresIn: int64(accessTokenTTL.Seconds()), User: publicUser{ID: session.UserID, Email: session.Email, Username: session.Username}})
}

func (a *AuthService) Logout(w http.ResponseWriter, r *http.Request) {
	user, ok := r.Context().Value(authenticatedUserKey).(authenticatedUser)
	if !ok { writeError(w, http.StatusUnauthorized, "unauthorized", "Autenticação necessária."); return }
	if err := a.Store.RevokeSession(r.Context(), user.SessionID); err != nil { writeError(w, http.StatusInternalServerError, "internal_error", "Não foi possível encerrar a sessão."); return }
	w.WriteHeader(http.StatusNoContent)
}

func (a *AuthService) Me(w http.ResponseWriter, r *http.Request) {
	identity, ok := r.Context().Value(authenticatedUserKey).(authenticatedUser)
	if !ok { writeError(w, http.StatusUnauthorized, "unauthorized", "Autenticação necessária."); return }
	user, err := a.Store.FindUserByID(r.Context(), identity.UserID)
	if errors.Is(err, pgx.ErrNoRows) { writeError(w, http.StatusUnauthorized, "account_unavailable", "Essa conta não está mais disponível."); return }
	if err != nil { writeError(w, http.StatusInternalServerError, "internal_error", "Não foi possível carregar a conta."); return }
	writeJSON(w, http.StatusOK, publicUser{ID: user.ID, Email: user.Email, Username: user.Username, CreatedAt: user.CreatedAt})
}

func (a *AuthService) issueInitialSession(w http.ResponseWriter, r *http.Request, user store.User, status int) {
	sessionID, err := newUUID()
	if err != nil { writeError(w, http.StatusInternalServerError, "internal_error", "Não foi possível iniciar a sessão."); return }
	refresh, err := randomToken()
	if err != nil { writeError(w, http.StatusInternalServerError, "internal_error", "Não foi possível iniciar a sessão."); return }
	expiresAt := time.Now().Add(refreshTokenTTL)
	if err := a.Store.CreateSession(r.Context(), sessionID, user.ID, tokenHash(refresh), expiresAt); err != nil { writeError(w, http.StatusInternalServerError, "internal_error", "Não foi possível iniciar a sessão."); return }
	access, err := a.signAccessToken(user.ID, sessionID)
	if err != nil { _ = a.Store.RevokeSession(r.Context(), sessionID); writeError(w, http.StatusInternalServerError, "internal_error", "Não foi possível iniciar a sessão."); return }
	writeJSON(w, status, authResponse{AccessToken: access, RefreshToken: refresh, TokenType: "Bearer", ExpiresIn: int64(accessTokenTTL.Seconds()), User: publicUser{ID: user.ID, Email: user.Email, Username: user.Username}})
}

func (a *AuthService) signAccessToken(userID, sessionID string) (string, error) {
	now := time.Now()
	claims := accessClaims{SessionID: sessionID, RegisteredClaims: jwt.RegisteredClaims{Subject: userID, IssuedAt: jwt.NewNumericDate(now), ExpiresAt: jwt.NewNumericDate(now.Add(accessTokenTTL)), Issuer: "tako-api"}}
	return jwt.NewWithClaims(jwt.SigningMethodHS256, claims).SignedString(a.JWTSecret)
}

func (a *AuthService) Authenticate(next http.Handler) http.Handler {
	return http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		parts := strings.SplitN(r.Header.Get("Authorization"), " ", 2)
		if len(parts) != 2 || !strings.EqualFold(parts[0], "Bearer") { writeError(w, http.StatusUnauthorized, "unauthorized", "Autenticação necessária."); return }
		claims := &accessClaims{}
		token, err := jwt.ParseWithClaims(parts[1], claims, func(token *jwt.Token) (any, error) {
			if token.Method != jwt.SigningMethodHS256 { return nil, errors.New("unexpected token signing method") }
			return a.JWTSecret, nil
		}, jwt.WithIssuer("tako-api"), jwt.WithExpirationRequired())
		if err != nil || !token.Valid || claims.Subject == "" || claims.SessionID == "" { writeError(w, http.StatusUnauthorized, "invalid_token", "A sessão expirou. Entre novamente."); return }
		if err := a.Store.CheckSession(r.Context(), claims.SessionID, claims.Subject); err != nil { writeError(w, http.StatusUnauthorized, "invalid_token", "A sessão foi encerrada ou expirou."); return }
		ctx := context.WithValue(r.Context(), authenticatedUserKey, authenticatedUser{UserID: claims.Subject, SessionID: claims.SessionID})
		next.ServeHTTP(w, r.WithContext(ctx))
	})
}

func decodeJSON(w http.ResponseWriter, r *http.Request, dst any) bool {
	if r.ContentLength > 16*1024 { writeError(w, http.StatusRequestEntityTooLarge, "request_too_large", "Requisição muito grande."); return false }
	r.Body = http.MaxBytesReader(w, r.Body, 16*1024)
	decoder := json.NewDecoder(r.Body)
	decoder.DisallowUnknownFields()
	if err := decoder.Decode(dst); err != nil { writeError(w, http.StatusBadRequest, "invalid_json", "Dados de requisição inválidos."); return false }
	if err := decoder.Decode(&struct{}{}); !errors.Is(err, io.EOF) { writeError(w, http.StatusBadRequest, "invalid_json", "Envie apenas um objeto JSON."); return false }
	return true
}

func validEmail(value string) bool {
	if len(value) > 254 { return false }
	address, err := mail.ParseAddress(value)
	return err == nil && address.Address == value && strings.Contains(value, "@")
}

func randomToken() (string, error) {
	bytes := make([]byte, 32)
	if _, err := rand.Read(bytes); err != nil { return "", err }
	return base64.RawURLEncoding.EncodeToString(bytes), nil
}

func tokenHash(token string) []byte { sum := sha256.Sum256([]byte(token)); return sum[:] }

func newUUID() (string, error) {
	var id [16]byte
	if _, err := rand.Read(id[:]); err != nil { return "", err }
	id[6] = (id[6] & 0x0f) | 0x40
	id[8] = (id[8] & 0x3f) | 0x80
	return fmt.Sprintf("%08x-%04x-%04x-%04x-%012x", id[0:4], id[4:6], id[6:8], id[8:10], id[10:16]), nil
}

func writeJSON(w http.ResponseWriter, status int, value any) {
	w.Header().Set("Content-Type", "application/json; charset=utf-8")
	w.Header().Set("Cache-Control", "no-store")
	w.WriteHeader(status)
	_ = json.NewEncoder(w).Encode(value)
}

type errorResponse struct { Error apiError `json:"error"` }
type apiError struct { Code string `json:"code"`; Message string `json:"message"` }
func writeError(w http.ResponseWriter, status int, code, message string) { writeJSON(w, status, errorResponse{Error: apiError{Code: code, Message: message}}) }

var _ = pgx.ErrNoRows
