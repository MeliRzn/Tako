# TAKO Android API coverage (snapshot: `a273d32`)

OpenAPI declares **122 HTTP operations across 96 paths**. This snapshot records the app integration actually present in this branch; existence of a client method is not counted as user-facing completion unless a UI calls it.

| Feature | Contract / UI state |
|---|---|
| Session, login, refresh, logout | Implemented via native auth API; tokens encrypted in Android Keystore. Fresh `/v1/me` is now requested after login and restore. |
| Public user profile fields and badges | Parsing/model and reusable badge UI being added in this change; independent `founder`/`verified`; official relative badge URLs resolved from API origin. |
| Conversations and private groups | `/v1/conversations` drives inbox; server channel list is not used as a global inbox source. |
| Communities | `/v1/communities` for memberships; channels fetched from `/v1/communities/{group}/channels` only for selected server. |
| Community channel create/edit | `POST /v1/channels`, `PATCH /v1/channels/{id}`; private user/role allowlists and make-public confirmation. |
| Global administration | `/v1/security` is the sole authority; stats/reports and resolve action use documented endpoints. |
| Voice channels | LiveKit Android SDK and server-minted meeting credentials; client polls channel access and disconnects on 403/404. |
| Community icon/photo | API methods exist; current profile picture UX/rendering and upload retry are not yet complete. |
| Forums/topics/threads | API methods exist; full forum/thread UX and author profile normalization remain incomplete. |
| Private DM calling, PiP, screen share, persistent foreground call service | Incomplete. |
| Remaining routes | Not fully audited or integrated. See `IMPLEMENTATION_STATUS.md`. |

## Privacy properties covered here

- The client no longer calls `GET /v1/channels` for a global channel/conversation list.
- Community channel refreshes are scoped to the selected community and repeat periodically. 403/404 clears its visible channel list.
- Conversations are derived only from `/v1/conversations`; the backend remains authoritative for membership.
- A selected channel's details are revalidated periodically while the channel socket is active. A 403/404 clears selected message state and ends the socket effect; voice rooms also revalidate and disconnect.
- Composable screen state is cleared on account-token changes. No local Room database or persistent message cache is used.
- Private-channel creation sends either private allowlists or `minimum`, never both. Editing private access uses `PATCH`; public conversion asks for confirmation.

## Test status

Unit tests cover independent badge booleans, preserving known fields across partial JSON, and URL resolution. The GitHub workflow runs debug unit tests, lint, Debug and Release assembly, plus backend Go/PostgreSQL tests. No authorized three-account test credentials were supplied, so cross-account end-to-end permission tests remain unexecuted.
