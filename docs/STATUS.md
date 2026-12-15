# Project status (accurate as of this version)

## Implemented and tested (automated, against the live server)
- Registration + login with PBKDF2 password hashes; wrong password and duplicate username rejected.
- Private chat over raw TCP (Protocol A) and WebSocket (Protocol B); exact text incl. multiline, Arabic, emoji, quotes, braces, backslashes.
- Offline delivery on reconnect, persistence in SQLite, history on a second device, duplicate suppression (retry with same clientId), delivered/read receipts.
- Group chat with fan-out to every member (online or offline) and membership checks.
- Dashboard with live metrics + QR code; phone page served by the Java server (no Python).
- Silent-client detection (60 s idle timeout), abrupt close does not disturb other clients.

## Honest limitations / not done
- **Protocol A and B share one command language.** They differ in transport, handshake and framing, not in message syntax. If the TA expects two different message *formats*, the team must add one (e.g. JSON over WebSocket) and explain it. The `src/main/java/protocol` JSON/binary codecs and `web/protocol.js` are tested on their own but are **not connected** to the live server — do not present them as a live protocol.
- The performance table in README.md must be filled with numbers measured on the real Wi-Fi (`Benchmark`).
- The 3-page PDF (README print), GitHub repo with commits from all four members, and physical copy for the TA are team tasks.
- Phones must be on the same Wi-Fi/hotspot; some university Wi-Fi networks isolate devices and will not work.
- Passwords are sent over plain `ws://` (no TLS) — acceptable for a LAN demo, state it as a limitation.
- Hand-written WebSocket code covers the browser case (handshake, masked frames, fragments, ping/close); it does not validate every RFC 6455 corner case.
- Two devices cannot be logged in to the same account at once (the older one is signed out).
- Group membership is fixed at creation; no add/remove/leave.
