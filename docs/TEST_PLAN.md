# Integrated team test plan

Follow the ordered commands and manual scenarios in the root README. Record each result as PASS/FAIL with date, device, server version and evidence.

## Required scenarios
- Account registration: new account succeeds; duplicate username rejected.
- Authentication: correct password succeeds; incorrect password rejected; password hash stored, not plaintext.
- Private chat: only recipient gets message; test Arabic, emoji, punctuation, spaces and actual newline.
- Group chat: creator and selected members see group; all members receive group message; non-member does not.
- Persistence: restart server; account/group/history still exist; pending unacknowledged message replays.
- De-duplication: retry same sender/client ID and confirm no second saved message.
- Reconnect: disconnect/reconnect one client while others continue.
- Concurrency: multiple clients send simultaneously.
- Metrics: dashboard loads and counters update.
- Protocol module: Maven tests, JS tests, and Java↔JS custom-binary interop pass.

## Do not overstate
The current JSON and custom-binary protocol module is not connected to the live WebSocket/TCP command server. The standalone codec tests do not demonstrate live protocol negotiation. End-to-end phone tests must be performed by the team before final submission.
