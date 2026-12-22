package main

import (
	"bytes"
	"embed"
	"net/http"
	"time"
)

//go:embed badges/*.png
var badgeFiles embed.FS

const founderBadge = "/v1/badges/founder.png"
const verifiedBadge = "/v1/badges/verified.png"

func (u *guest) refreshBadges() {
	u.Verified = u.Followers >= verificationTarget
	u.FounderIcon, u.VerifiedIcon = "", ""
	if u.Founder {
		u.FounderIcon = founderBadge
	}
	if u.Verified {
		u.VerifiedIcon = verifiedBadge
	}
}
func badgeRoutes(m *router) {
	for path, name := range map[string]string{founderBadge: "dono", verifiedBadge: "influencia"} {
		data, err := badgeFiles.ReadFile("badges/" + name + ".png")
		if err != nil {
			panic(err)
		}
		etag := `"` + digest(string(data)) + `"`
		m.HandleFunc("GET "+path, func(w http.ResponseWriter, r *http.Request) {
			w.Header().Set("Content-Type", "image/png")
			w.Header().Set("Cache-Control", "public, max-age=86400")
			w.Header().Set("ETag", etag)
			http.ServeContent(w, r, name+".png", time.Time{}, bytes.NewReader(data))
		})
	}
}
