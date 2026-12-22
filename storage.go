package main

import (
	"database/sql"
	"encoding/json"
	_ "github.com/lib/pq"
	"log"
	"os"
)

func storage() (*state, func([]byte) error) {
	if _, err := dataCipher(); err != nil {
		log.Fatal(err)
	}
	data := fresh()
	var raw []byte
	var save func([]byte) error
	if url := os.Getenv("DATABASE_URL"); url != "" {
		db, err := sql.Open("postgres", url)
		if err != nil {
			log.Fatal(err)
		}
		data, save, err = postgres(db)
		if err != nil {
			log.Fatal(err)
		}
		return data, save
	} else {
		const path = "tako.json"
		var err error
		raw, err = os.ReadFile(path)
		if err != nil && !os.IsNotExist(err) {
			log.Fatal(err)
		}
		save = func(b []byte) error {
			b, err := protect(b, "state")
			if err != nil {
				return err
			}
			if err := os.WriteFile(path+".tmp", b, 0600); err != nil {
				return err
			}
			return os.Rename(path+".tmp", path)
		}
	}
	if raw != nil {
		plain, err := reveal(raw, "state")
		if err != nil {
			log.Fatal(err)
		}
		if err := json.Unmarshal(plain, data); err != nil {
			log.Fatal(err)
		}
		if os.Getenv("TAKO_DATA_KEY") != "" && len(plain) == len(raw) {
			if err = save(plain); err != nil {
				log.Fatal(err)
			}
		}
	}
	return data, save
}
