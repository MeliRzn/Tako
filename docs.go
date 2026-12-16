package main

import (
	"embed"
	"io/fs"
	"net/http"
)

//go:embed docs/*
var documentation embed.FS

type router struct {
	*http.ServeMux
	metrics    http.HandlerFunc
	registered map[string]bool
}

func (m *router) HandleFunc(pattern string, fn http.HandlerFunc) {
	m.registered[pattern] = true
	m.ServeMux.HandleFunc(pattern, fn)
}
func (m *router) docs() {
	files, _ := fs.Sub(documentation, "docs")
	m.Handle("GET /docs/", http.StripPrefix("/docs/", http.FileServerFS(files)))
}
