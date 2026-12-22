package main

import (
	"bytes"
	"context"
	"crypto/aes"
	"crypto/cipher"
	"encoding/hex"
	"errors"
	"fmt"
	"io"
	"os"
	"path/filepath"
)

const marker = "TAKO:GCM:1:"

func dataCipher() (cipher.AEAD, error) {
	s := os.Getenv("TAKO_DATA_KEY")
	if s == "" {
		return nil, nil
	}
	key, err := hex.DecodeString(s)
	if err != nil || len(key) != 32 {
		return nil, errors.New("TAKO_DATA_KEY deve conter 64 dígitos hexadecimais")
	}
	block, err := aes.NewCipher(key)
	if err != nil {
		return nil, err
	}
	return cipher.NewGCMWithRandomNonce(block)
}
func protect(raw []byte, label string) ([]byte, error) {
	a, err := dataCipher()
	if err != nil || a == nil {
		return raw, err
	}
	return a.Seal([]byte(marker), nil, raw, []byte(label)), nil
}
func reveal(raw []byte, label string) ([]byte, error) {
	if !bytes.HasPrefix(raw, []byte(marker)) {
		return raw, nil
	}
	a, err := dataCipher()
	if err != nil {
		return nil, err
	}
	if a == nil {
		return nil, errors.New("TAKO_DATA_KEY ausente para dados criptografados")
	}
	return a.Open(nil, nil, raw[len(marker):], []byte(label))
}
func messageLabel(channel string, n int) string { return fmt.Sprintf("message:%s:%d", channel, n) }
func readPrivateFile(id string, a attachment) ([]byte, error) {
	var b []byte
	var err error
	if a.Cloud {
		res, e := objectRequest(context.Background(), "GET", id, nil)
		if e != nil {
			return nil, e
		}
		defer res.Body.Close()
		b, err = io.ReadAll(io.LimitReader(res.Body, 9<<20))
	} else {
		b, err = os.ReadFile(filepath.Join("uploads", id))
	}
	if err != nil {
		return nil, err
	}
	if !bytes.HasPrefix(b, []byte(marker)) {
		return nil, errors.New("arquivo inválido")
	}
	return reveal(b, "file:"+id)
}
