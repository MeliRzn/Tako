package main

import (
	"crypto/tls"
	"crypto/x509"
	"errors"
	"log"
	"net"
	"net/mail"
	"net/smtp"
	"net/textproto"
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
	host, port, err := net.SplitHostPort(addr)
	if err != nil || !address(from) {
		return nil
	}
	user, password := os.Getenv("SMTP_USER"), os.Getenv("SMTP_PASSWORD")
	return func(to, subject, code string) (err error) {
		stage := "template"
		defer func() {
			if err != nil {
				err = &smtpFailure{stage, err}
			}
		}()
		raw, err := emailMessage(os.Getenv("PUBLIC_URL"), from, to, subject, code)
		if err != nil {
			return err
		}
		stage = "conexao"
		conn, err := net.DialTimeout("tcp", addr, 5*time.Second)
		if err != nil {
			return err
		}
		defer conn.Close()
		conn.SetDeadline(time.Now().Add(12 * time.Second))
		config := &tls.Config{ServerName: host, MinVersion: tls.VersionTLS12}
		if port == "465" {
			stage = "TLS"
			secure := tls.Client(conn, config)
			if err = secure.Handshake(); err != nil {
				return err
			}
			conn = secure
		}
		stage = "saudacao"
		c, err := smtp.NewClient(conn, host)
		if err != nil {
			return err
		}
		defer c.Close()
		if port != "465" {
			stage = "STARTTLS"
			if err = c.StartTLS(config); err != nil {
				return err
			}
		}
		if user != "" {
			stage = "autenticacao"
			if err = c.Auth(smtp.PlainAuth("", user, password, host)); err != nil {
				return err
			}
		}
		stage = "remetente"
		if err = c.Mail(from); err != nil {
			return err
		}
		stage = "destinatario"
		if err = c.Rcpt(to); err != nil {
			return err
		}
		stage = "dados"
		w, err := c.Data()
		if err != nil {
			return err
		}
		if _, err = w.Write(raw); err != nil {
			return err
		}
		stage = "aceite"
		return w.Close()
	}
}

type smtpFailure struct {
	stage string
	error
}

// Never log SMTP replies verbatim: they can contain recipient or account data.
func logSMTPFailure(err error) {
	stage := "envio"
	var failure *smtpFailure
	if errors.As(err, &failure) {
		stage = failure.stage
		err = failure.error
	}
	var reply *textproto.Error
	var timeout net.Error
	var dns *net.DNSError
	var cert x509.HostnameError
	var tlsErr *tls.CertificateVerificationError
	switch {
	case errors.As(err, &reply):
		log.Printf("SMTP: falha etapa=%s codigo=%d", stage, reply.Code)
	case errors.As(err, &dns):
		log.Printf("SMTP: falha etapa=%s DNS", stage)
	case errors.As(err, &cert) || errors.As(err, &tlsErr):
		log.Printf("SMTP: falha etapa=%s certificado TLS", stage)
	case errors.As(err, &timeout) && timeout.Timeout():
		log.Printf("SMTP: falha etapa=%s timeout", stage)
	default:
		log.Printf("SMTP: falha etapa=%s tipo=%T", stage, err)
	}
}
