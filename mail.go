package main

import (
	"crypto/tls"
	"fmt"
	"net"
	"net/mail"
	"net/smtp"
	"os"
	"strings"
	"time"
)

type mailer func(to, subject, code string) error

func address(s string) bool {
	a, err := mail.ParseAddress(s)
	return err == nil && a.Address == s && len(s) <= 254 && !strings.ContainsAny(s, "\r\n")
}
func configuredMail() mailer {
	addr, from := os.Getenv("SMTP_ADDR"), os.Getenv("SMTP_FROM")
	host, _, err := net.SplitHostPort(addr)
	if err != nil || !address(from) {
		return nil
	}
	user, password := os.Getenv("SMTP_USER"), os.Getenv("SMTP_PASSWORD")
	return func(to, subject, code string) error {
		conn, err := net.DialTimeout("tcp", addr, 5*time.Second)
		if err != nil {
			return err
		}
		defer conn.Close()
		conn.SetDeadline(time.Now().Add(12 * time.Second))
		c, err := smtp.NewClient(conn, host)
		if err != nil {
			return err
		}
		defer c.Close()
		if err = c.StartTLS(&tls.Config{ServerName: host, MinVersion: tls.VersionTLS12}); err != nil {
			return err
		}
		if user != "" {
			if err = c.Auth(smtp.PlainAuth("", user, password, host)); err != nil {
				return err
			}
		}
		if err = c.Mail(from); err != nil {
			return err
		}
		if err = c.Rcpt(to); err != nil {
			return err
		}
		w, err := c.Data()
		if err != nil {
			return err
		}
		if _, err = fmt.Fprintf(w, "From: %s\r\nTo: %s\r\nSubject: Tako - %s\r\n\r\nCodigo valido por 20 minutos: %s\r\nNao compartilhe este codigo.\r\n", from, to, subject, code); err != nil {
			return err
		}
		return w.Close()
	}
}
