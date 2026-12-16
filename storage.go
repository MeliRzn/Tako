package main

import (
	"database/sql"
	"encoding/json"
	_ "github.com/lib/pq"
	"log"
	"os"
)

func storage() (*state, func([]byte) error) {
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
			if err := os.WriteFile(path+".tmp", b, 0600); err != nil {
				return err
			}
			return os.Rename(path+".tmp", path)
		}
	}
	if raw != nil {
		if err := json.Unmarshal(raw, data); err != nil {
			log.Fatal(err)
		}
	}
	return data, save
}
