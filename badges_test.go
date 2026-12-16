package main

import (
	"image/png"
	"net/http/httptest"
	"testing"
)

func TestBadgeIcons(t *testing.T) {
	h := api()
	u := guest{Founder: true, Followers: 100000}
	u.refreshBadges()
	if u.FounderIcon != founderBadge || u.VerifiedIcon != verifiedBadge {
		t.Fatal(u)
	}
	for _, path := range []string{u.FounderIcon, u.VerifiedIcon} {
		w := httptest.NewRecorder()
		h.ServeHTTP(w, httptest.NewRequest("GET", path, nil))
		img, err := png.Decode(w.Body)
		if err != nil || img.Bounds().Dx() != 256 || img.Bounds().Dy() != 256 {
			t.Fatal(path, err)
		}
		if _, _, _, a := img.At(0, 0).RGBA(); a != 0 {
			t.Fatal("opaque background")
		}
	}
	u.Followers--
	u.refreshBadges()
	if u.VerifiedIcon != "" || u.FounderIcon == "" {
		t.Fatal(u)
	}
}
