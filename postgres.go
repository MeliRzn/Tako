package main

import (
	"bytes"
	"context"
	"database/sql"
	"encoding/json"
	"fmt"
	"time"
)

// Fixed identifiers only. Payloads retain the wire encoding of legacy records.
var tables = map[string]string{"Follows": "follows", "Calls": "calls", "Notices": "notifications", "Mutes": "mutes", "Profiles": "profiles", "Accounts": "credentials", "Devices": "devices", "Rooms": "channels", "Groups": "communities", "Invites": "invitations", "Requests": "friendships", "Blocks": "blocks", "Reads": "read_cursors", "Stars": "favorites", "Bans": "bans", "Reports": "reports", "Audit": "audit_log", "Uploads": "attachments"}

type rowKey struct {
	table, id string
	n         int
}
type records map[rowKey]json.RawMessage

func splitRows(b []byte) (records, error) {
	var fields map[string]json.RawMessage
	if err := json.Unmarshal(b, &fields); err != nil {
		return nil, err
	}
	out := records{}
	for field, raw := range fields {
		var items map[string]json.RawMessage
		if err := json.Unmarshal(raw, &items); err != nil {
			return nil, err
		}
		if field == "History" {
			for channel, v := range items {
				var messages []json.RawMessage
				if err := json.Unmarshal(v, &messages); err != nil {
					return nil, err
				}
				for i, m := range messages {
					out[rowKey{"messages", channel, i + 1}] = m
				}
			}
			continue
		}
		table, ok := tables[field]
		if !ok {
			return nil, fmt.Errorf("missing table for %s", field)
		}
		for id, v := range items {
			out[rowKey{table, id, 0}] = v
		}
	}
	return out, nil
}
func flush(tx *sql.Tx, old, next records) error {
	for k, v := range next {
		if bytes.Equal(old[k], v) {
			continue
		}
		if k.table == "messages" {
			sealed, err := protect(v, messageLabel(k.id, k.n))
			if err != nil {
				return err
			}
			v = sealed
		}
		_, err := tx.Exec(`INSERT INTO tako_`+k.table+` (id,seq,payload) VALUES ($1,$2,$3) ON CONFLICT(id,seq) DO UPDATE SET payload=excluded.payload`, k.id, k.n, []byte(v))
		if err != nil {
			return err
		}
	}
	for k := range old {
		if _, ok := next[k]; !ok {
			if _, err := tx.Exec(`DELETE FROM tako_`+k.table+` WHERE id=$1 AND seq=$2`, k.id, k.n); err != nil {
				return err
			}
		}
	}
	return nil
}
func loadRows(tx *sql.Tx) (*state, error) {
	fields := map[string]any{}
	for field, table := range tables {
		items := map[string]json.RawMessage{}
		rows, err := tx.Query(`SELECT id,payload FROM tako_` + table)
		if err != nil {
			return nil, err
		}
		for rows.Next() {
			var id string
			var b []byte
			if err = rows.Scan(&id, &b); err != nil {
				rows.Close()
				return nil, err
			}
			items[id] = b
		}
		if err = rows.Err(); err != nil {
			return nil, err
		}
		fields[field] = items
	}
	history := map[string][]json.RawMessage{}
	migrate := records{}
	aead, err := dataCipher()
	if err != nil {
		return nil, err
	}
	rows, err := tx.Query(`SELECT id,seq,payload FROM tako_messages ORDER BY id,seq`)
	if err != nil {
		return nil, err
	}
	defer rows.Close()
	for rows.Next() {
		var id string
		var n int
		var b []byte
		if err = rows.Scan(&id, &n, &b); err != nil {
			return nil, err
		}
		if n != len(history[id])+1 {
			return nil, fmt.Errorf("message gap in %s", id)
		}
		plain, e := reveal(b, messageLabel(id, n))
		if e != nil {
			return nil, e
		}
		if aead != nil && len(plain) == len(b) {
			migrate[rowKey{"messages", id, n}] = plain
		}
		history[id] = append(history[id], plain)
	}
	if err = rows.Err(); err != nil {
		return nil, err
	}
	if err = flush(tx, nil, migrate); err != nil {
		return nil, err
	}
	fields["History"] = history
	b, err := json.Marshal(fields)
	if err != nil {
		return nil, err
	}
	var data state
	err = json.Unmarshal(b, &data)
	return &data, err
}
func postgres(db *sql.DB) (*state, func([]byte) error, error) {
	tx, err := db.Begin()
	if err != nil {
		return nil, nil, err
	}
	defer tx.Rollback()
	_, err = tx.Exec(`CREATE TABLE IF NOT EXISTS tako_state (id integer PRIMARY KEY,rev bigint NOT NULL,body bytea); ALTER TABLE tako_state ADD COLUMN IF NOT EXISTS schema_version integer NOT NULL DEFAULT 0; ALTER TABLE tako_state ADD COLUMN IF NOT EXISTS key_check bytea; INSERT INTO tako_state(id,rev) VALUES(1,0) ON CONFLICT DO NOTHING`)
	if err != nil {
		return nil, nil, err
	}
	var rev int64
	var version int
	var legacy, check []byte
	if err = tx.QueryRow(`SELECT rev,schema_version,body,key_check FROM tako_state WHERE id=1 FOR UPDATE`).Scan(&rev, &version, &legacy, &check); err != nil {
		return nil, nil, err
	}
	if check != nil {
		value, e := reveal(check, "key-check")
		if e != nil || string(value) != "tako" {
			return nil, nil, fmt.Errorf("TAKO_DATA_KEY ausente ou incorreta")
		}
	} else if a, e := dataCipher(); e != nil {
		return nil, nil, e
	} else if a != nil {
		check, e = protect([]byte("tako"), "key-check")
		if e != nil {
			return nil, nil, e
		}
		if e = tx.QueryRow(`UPDATE tako_state SET key_check=$1, rev=rev+1 WHERE id=1 RETURNING rev`, check).Scan(&rev); e != nil {
			return nil, nil, e
		}
	}
	if version > 1 {
		return nil, nil, fmt.Errorf("unsupported schema %d", version)
	}
	for _, table := range tables {
		if _, err = tx.Exec(`CREATE TABLE IF NOT EXISTS tako_` + table + `(id text NOT NULL,seq integer NOT NULL CHECK(seq=0),payload bytea NOT NULL,PRIMARY KEY(id,seq))`); err != nil {
			return nil, nil, err
		}
	}
	if _, err = tx.Exec(`CREATE UNIQUE INDEX IF NOT EXISTS tako_channel_id ON tako_channels(id); CREATE TABLE IF NOT EXISTS tako_messages(id text REFERENCES tako_channels(id) DEFERRABLE INITIALLY DEFERRED,seq integer CHECK(seq>0),payload bytea NOT NULL,PRIMARY KEY(id,seq))`); err != nil {
		return nil, nil, err
	}
	if version == 0 {
		data := fresh()
		if legacy != nil {
			if err = json.Unmarshal(legacy, data); err != nil {
				return nil, nil, err
			}
		}
		b, _ := json.Marshal(data)
		initial, err := splitRows(b)
		if err != nil {
			return nil, nil, err
		}
		if err = flush(tx, nil, initial); err != nil {
			return nil, nil, err
		}
		if _, err = tx.Exec(`UPDATE tako_state SET body=NULL,schema_version=1,rev=rev+1 WHERE id=1`); err != nil {
			return nil, nil, err
		}
		rev++
	}
	data, err := loadRows(tx)
	if err != nil {
		return nil, nil, err
	}
	b, _ := json.Marshal(data)
	old, err := splitRows(b)
	if err != nil {
		return nil, nil, err
	}
	if err = tx.Commit(); err != nil {
		return nil, nil, err
	}
	save := func(b []byte) error {
		next, err := splitRows(b)
		if err != nil {
			return err
		}
		ctx, cancel := context.WithTimeout(context.Background(), 10*time.Second)
		defer cancel()
		tx, err := db.BeginTx(ctx, nil)
		if err != nil {
			return err
		}
		defer tx.Rollback()
		var updated int64
		if err = tx.QueryRow(`UPDATE tako_state SET rev=rev+1 WHERE id=1 AND rev=$1 RETURNING rev`, rev).Scan(&updated); err != nil {
			return err
		}
		if err = flush(tx, old, next); err != nil {
			return err
		}
		if err = tx.Commit(); err != nil {
			return err
		}
		rev, old = updated, next
		return nil
	}
	return data, save, nil
}
