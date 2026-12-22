package api

import (
	"bytes"
	"context"
	"encoding/json"
	"net/http"
	"net/http/httptest"
	"os"
	"testing"
	"time"

	"github.com/MeliRzn/Tako/backend/internal/store"
)

func TestNormalizeAndValidationHelpers(t *testing.T) {
	if !validEmail("person@example.com") { t.Fatal("expected ordinary email to be valid") }
	for _, input := range []string{"", "person@", "not-an-email", "A <person@example.com>", string(bytes.Repeat([]byte("a"), 250))} {
		if validEmail(input) { t.Errorf("expected invalid email %q to be rejected", input) }
	}
	if len(tokenHash("sample")) != 32 { t.Fatal("refresh token hash should be SHA-256") }
	first, err := randomToken()
	if err != nil { t.Fatal(err) }
	second, err := randomToken()
	if err != nil { t.Fatal(err) }
	if first == second || len(first) < 40 { t.Fatal("refresh tokens should be unpredictable and sufficiently long") }
}

func TestAuthLifecycleAgainstPostgres(t *testing.T) {
	databaseURL := os.Getenv("TAKO_TEST_DATABASE_URL")
	if databaseURL == "" { t.Skip("set TAKO_TEST_DATABASE_URL to run the PostgreSQL integration test") }
	ctx, cancel := context.WithTimeout(context.Background(), 20*time.Second)
	defer cancel()
	db, err := store.Open(ctx, databaseURL)
	if err != nil { t.Fatal(err) }
	defer db.Pool.Close()
	if err := db.Migrate(ctx); err != nil { t.Fatal(err) }
	if _, err := db.Pool.Exec(ctx, `TRUNCATE sessions, users CASCADE`); err != nil { t.Fatal(err) }

	secret := []byte("ci-only-test-secret-with-at-least-32-bytes")
	handler := NewHandler(db, secret)
	register := doJSON(t, handler, http.MethodPost, "/v1/auth/register", map[string]string{
		"email": "person@example.test", "username": "Member_01", "password": "a long test phrase 123",
	})
	if register.Code != http.StatusCreated { t.Fatalf("register: got %d: %s", register.Code, register.Body.String()) }
	var initial authResponse
	if err := json.Unmarshal(register.Body.Bytes(), &initial); err != nil { t.Fatal(err) }
	if initial.AccessToken == "" || initial.RefreshToken == "" || initial.User.ID == "" { t.Fatal("registration did not return account and session credentials") }

	duplicate := doJSON(t, handler, http.MethodPost, "/v1/auth/register", map[string]string{
		"email": "PERSON@example.test", "username": "another_name", "password": "a long test phrase 123",
	})
	if duplicate.Code != http.StatusConflict { t.Fatalf("duplicate email: got %d", duplicate.Code) }

	login := doJSON(t, handler, http.MethodPost, "/v1/auth/login", map[string]string{
		"identifier": "member_01", "password": "a long test phrase 123",
	})
	if login.Code != http.StatusOK { t.Fatalf("login by username: got %d: %s", login.Code, login.Body.String()) }
	var loggedIn authResponse
	if err := json.Unmarshal(login.Body.Bytes(), &loggedIn); err != nil { t.Fatal(err) }

	me := httptest.NewRequest(http.MethodGet, "/v1/me", nil)
	me.Header.Set("Authorization", "Bearer "+loggedIn.AccessToken)
	meResponse := httptest.NewRecorder()
	handler.ServeHTTP(meResponse, me)
	if meResponse.Code != http.StatusOK { t.Fatalf("GET /me: got %d: %s", meResponse.Code, meResponse.Body.String()) }

	refresh := doJSON(t, handler, http.MethodPost, "/v1/auth/refresh", map[string]string{"refresh_token": loggedIn.RefreshToken})
	if refresh.Code != http.StatusOK { t.Fatalf("refresh: got %d: %s", refresh.Code, refresh.Body.String()) }
	var renewed authResponse
	if err := json.Unmarshal(refresh.Body.Bytes(), &renewed); err != nil { t.Fatal(err) }
	if renewed.RefreshToken == loggedIn.RefreshToken { t.Fatal("refresh token was not rotated") }
	oldRefresh := doJSON(t, handler, http.MethodPost, "/v1/auth/refresh", map[string]string{"refresh_token": loggedIn.RefreshToken})
	if oldRefresh.Code != http.StatusUnauthorized { t.Fatalf("reused refresh token: got %d", oldRefresh.Code) }

	logout := httptest.NewRequest(http.MethodPost, "/v1/auth/logout", nil)
	logout.Header.Set("Authorization", "Bearer "+renewed.AccessToken)
	logoutResponse := httptest.NewRecorder()
	handler.ServeHTTP(logoutResponse, logout)
	if logoutResponse.Code != http.StatusNoContent { t.Fatalf("logout: got %d: %s", logoutResponse.Code, logoutResponse.Body.String()) }
	meAfterLogout := httptest.NewRequest(http.MethodGet, "/v1/me", nil)
	meAfterLogout.Header.Set("Authorization", "Bearer "+renewed.AccessToken)
	meAfterLogoutResponse := httptest.NewRecorder()
	handler.ServeHTTP(meAfterLogoutResponse, meAfterLogout)
	if meAfterLogoutResponse.Code != http.StatusUnauthorized { t.Fatalf("revoked session still authenticated: got %d", meAfterLogoutResponse.Code) }
}

func doJSON(t *testing.T, handler http.Handler, method, path string, body any) *httptest.ResponseRecorder {
	t.Helper()
	encoded, err := json.Marshal(body)
	if err != nil { t.Fatal(err) }
	request := httptest.NewRequest(method, path, bytes.NewReader(encoded))
	request.Header.Set("Content-Type", "application/json")
	response := httptest.NewRecorder()
	handler.ServeHTTP(response, request)
	return response
}
