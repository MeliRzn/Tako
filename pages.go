package main

import (
	"bytes"
	"embed"
	"fmt"
	"html/template"
	"mime"
	"mime/multipart"
	"mime/quotedprintable"
	"net/http"
	"net/textproto"
	"net/url"
	"strings"
	"time"
)

//go:embed templates/*.html
var views embed.FS
var emailView = template.Must(template.ParseFS(views, "templates/email.html"))

func accountPage(w http.ResponseWriter, r *http.Request) {
	w.Header().Set("Content-Type", "text/html; charset=utf-8")
	w.Header().Set("Cache-Control", "no-store")
	w.Header().Set("Referrer-Policy", "no-referrer")
	w.Header().Set("Content-Security-Policy", "default-src 'none'; style-src 'unsafe-inline'; script-src 'unsafe-inline'; connect-src 'self'; frame-ancestors 'none'; base-uri 'none'; form-action 'none'")
	page, _ := views.ReadFile("templates/account.html")
	w.Write(page)
}
func emailMessage(origin, from, to, subject, code string) ([]byte, error) {
	title, intro, button, path := "Confirme seu e-mail", "Confirme este endereço para usar sua conta no Tako.", "Confirmar e-mail", "/confirmar-email"
	if subject == "Redefinir senha" {
		title, intro, button, path = "Redefina sua senha", "Recebemos uma solicitação para trocar sua senha no Tako.", "Redefinir senha", "/redefinir-senha"
	}
	link := ""
	if origin != "" {
		u, err := url.Parse(origin)
		if err != nil || u.Scheme != "https" || u.Host == "" || u.User != nil || u.RawQuery != "" || u.Fragment != "" || strings.Trim(u.Path, "/") != "" {
			return nil, fmt.Errorf("PUBLIC_URL inválida")
		}
		link = strings.TrimRight(origin, "/") + path + "#" + url.Values{"email": {to}, "code": {code}}.Encode()
	}
	var html, raw bytes.Buffer
	if err := emailView.Execute(&html, map[string]string{"Title": title, "Intro": intro, "Button": button, "Link": link, "Code": code}); err != nil {
		return nil, err
	}
	multi := multipart.NewWriter(&raw)
	fmt.Fprintf(&raw, "From: Tako <%s>\r\nTo: %s\r\nDate: %s\r\nSubject: %s\r\nMIME-Version: 1.0\r\nContent-Type: multipart/alternative; boundary=\"%s\"\r\n\r\n", from, to, time.Now().Format(time.RFC1123Z), mime.QEncoding.Encode("utf-8", "Tako · "+title), multi.Boundary())
	text := fmt.Sprintf("%s\n\n%s\n%s\n\nCódigo: %s\nValidade: 20 minutos. Não compartilhe este código. Se não solicitou, ignore esta mensagem.", title, intro, link, code)
	for _, part := range []struct{ kind, body string }{{"text/plain", text}, {"text/html", html.String()}} {
		p, err := multi.CreatePart(textproto.MIMEHeader{"Content-Type": {part.kind + "; charset=utf-8"}, "Content-Transfer-Encoding": {"quoted-printable"}})
		if err != nil {
			return nil, err
		}
		enc := quotedprintable.NewWriter(p)
		if _, err = enc.Write([]byte(part.body)); err != nil {
			return nil, err
		}
		if err = enc.Close(); err != nil {
			return nil, err
		}
	}
	if err := multi.Close(); err != nil {
		return nil, err
	}
	return raw.Bytes(), nil
}
