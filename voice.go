package main

import (
	"bytes"
	"mime"
	"net/http"
)

type voiceNote struct {
	Duration int    `json:"duration_ms"`
	Type     string `json:"type"`
	Size     int    `json:"size"`
}

// Recognize common recorder containers. Duration is supplied by the mobile app.
func mediaType(raw []byte, header string) string {
	kind := http.DetectContentType(raw)
	claimed, _, _ := mime.ParseMediaType(header)
	prefix := raw[:min(len(raw), 4096)]
	switch {
	case bytes.HasPrefix(raw, []byte("OggS")) && (bytes.Contains(prefix, []byte("OpusHead")) || bytes.Contains(prefix, []byte("vorbis"))):
		return "audio/ogg"
	case len(raw) > 12 && string(raw[4:8]) == "ftyp" && (string(raw[8:12]) == "M4A " || kind == "video/mp4" && (claimed == "audio/mp4" || claimed == "audio/x-m4a")):
		return "audio/mp4"
	case kind == "video/webm" && claimed == "audio/webm" && bytes.Contains(prefix, []byte("A_OPUS")):
		return "audio/webm"
	case len(raw) >= 7 && raw[0] == 0xff && raw[1]&0xf6 == 0xf0:
		return "audio/aac"
	}
	return kind
}
