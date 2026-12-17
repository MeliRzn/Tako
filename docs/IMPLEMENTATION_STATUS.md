# Android implementation status

Updated against backend commit `a273d32` and the Android branch's current changes.

## Implemented / verified in code

- Native TAKO login and registration remain the authentication authority; no Firebase Authentication was introduced.
- Refresh token/session storage remains encrypted using Android Keystore.
- Private inbox uses `GET /v1/conversations`; server channels use selected community's scoped channels route.
- Channel creation/edit supports text, forum, voice, private flag, authorized user IDs, authorized role IDs, and public-conversion confirmation.
- Global admin UI visibility derives only from `GET /v1/security.admin`; the admin view reads the live stats/report endpoints and resolves reports only via the documented delete operation.
- LiveKit channel voice connection uses the URL/token returned by the backend; no LiveKit API key/secret is bundled.
- User model preserves founder, public verified, icons, counts, avatar/banner and profile metadata. Email confirmation is represented separately and is not inferred from public verified.
- New shared identity component renders founder and influence seals independently, uses public badge URLs/fallbacks, preserves image aspect/transparency, and supports explanatory bottom sheets.
- Profile refresh is requested at login, session restoration and own-profile entry. Partial profile merges preserve fields not present in a response.

## Not complete

- Full WhatsApp-inspired redesign of all screens, separate activity/calls destinations, settings subsections, wallpaper/theme/DataStore, and visual screenshots.
- Full contact/profile directory caching and updating old message authors in every surface.
- Identity component adoption on every surface enumerated in the request (some profile, community member, notification, forum, and call surfaces still need integration).
- Full feature parity for forum threads, media/audio, message context actions, reactions, polls, call handling, persistent call service, PiP and screen sharing.
- Community photo selection/crop/upload/retry and rendering at every server entry point.
- Cancellation of all already-posted notifications when a user loses channel access.
- Real-device WebRTC validation.
- Three-account A/B/C permission scenarios: no authorized test accounts were provided.
- Full audit/integration of all 122 OpenAPI operations.

## Build evidence

The latest workflow run is recorded by the GitHub Actions run linked in the conversation. Debug and Go backend checks passed before this update. Workflow run `50106728512` passed after the badge tests and Release assembly were added. Debug unit tests, `lintDebug`, `assembleDebug`, and `assembleRelease` all ran in that job; backend Go/PostgreSQL tests also passed. The workflow emits a debug APK artifact. Release assembly on this feature branch is unsigned (stable signed release remains restricted to `main` and configured signing secrets).
