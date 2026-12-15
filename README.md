# CSEN 503 — Real-Time Client–Server Messaging System

**Run it:** `.\run-server.bat` (Windows) or `./run-server.sh` (macOS/Linux) → dashboard + QR code open at `http://localhost:8080` → scan the QR with a phone on the same Wi-Fi. Full steps and test checklist: `docs/CHECKLIST.md`.

## 1. Architecture (layer by layer)
- **Link/Network:** laptop (server) and phones join one Wi-Fi/hotspot. The server listens on all interfaces (`0.0.0.0`), detects the LAN IPv4 (ranking Wi-Fi above virtual adapters) and shows it as links and a QR code.
- **Transport:** Java `ServerSocket` on **TCP 5000** (Protocol A) and **TCP 5001** (Protocol B). One acceptor thread per port; every accepted socket gets its own pooled thread, so a slow client never blocks others. `TCP_NODELAY` on; 60 s idle timeout detects phones that silently lost the network.
- **Application:** `Connection` interface hides TCP vs WebSocket; `ClientHandler` parses commands; `MessageRouter` routes, stores and ACKs; `Database` (SQLite) persists; `ServerStats` + `StatsHttpServer` (port 8080) show live metrics; `WebHttpServer` (port 8000) serves the phone page.
- **Client:** mobile web UI (`index.html`, `app.js`, `real-server.js`): separate chat log per user/group, automatic reconnect (1.5 s), heartbeat `PING` every 15 s.

## 2. Application-layer protocols
**Protocol A — line-based text commands over raw TCP (port 5000)**
- Framing: one message = one UTF-8 line ending in `\n`; fields separated by one space.
- Encoding: free text (message body, group name, members) is Base64URL (UTF-8, no padding), so spaces, quotes, braces, Arabic, emoji and real line breaks arrive exactly as typed and can never split a line.
- Client→server: `REGISTER user pass gender`, `LOGIN user pass`, `MSG clientId target b64text` (target = username or `G:group`), `GROUP b64name b64members`, `ACK id`, `READ id`, `LIST`, `HISTORY`, `PING`, `LOGOUT`.
- Server→client: `WELCOME`, `OK LOGIN`, `USERS`, `PRESENCE`, `MSG id b64from ts P|G b64to b64text`, `SENT clientId serverId`, `DELIVERED id`, `READ id`, `GROUP`, `HISTORY… / HISTORY_END`, `PONG`, `ERR code`.
- Rules: log in first (else `ERR NOT_LOGGED_IN`); `clientId` unique per sender (a retry returns the same `SENT`, never a 2nd copy); a second login of the same user replaces the first.

**Protocol B — the same commands inside WebSocket (RFC 6455) frames (port 5001)**
- Setup: HTTP `Upgrade` handshake; server answers `101` with `Sec-WebSocket-Accept = Base64(SHA-1(key + fixed GUID))`.
- Framing: one WebSocket text frame = one message (no `\n` needed). Header = FIN bit, opcode (1 text, 8 close, 9 ping, 10 pong), mask bit, length (7/16/64 bit). Browser→server frames are masked (4-byte key); server frames are not. Max payload 1 MB.
- Difference to A: A is delimiter-framed (`\n`) with no handshake; B needs an HTTP handshake, is length-framed, supports control frames, and is the only one a phone browser can speak (browsers cannot open raw TCP sockets).

## 3. Additional feature 1 — Registration and persistent storage
- **What:** create an account, log in (wrong password rejected), see full history on any device; nothing accepted is lost when the server restarts.
- **How:** passwords hashed with PBKDF2-HMAC-SHA256 (120,000 iterations, random 16-byte salt, stored as `salt:hash`), never plain text. SQLite tables: `users, messages, pending_delivery, message_receipts, client_dedup, groups, group_members`. `HISTORY` is requested after every login, so a second device sees all past messages.
- **Design decision:** a message is saved to SQLite *before* the server answers `SENT`, and stays in `pending_delivery` until the recipient ACKs, so a crash cannot lose an accepted message.
- **Limits:** passwords travel over plain `ws://` (no TLS; trusted LAN only); one shared SQLite connection with synchronized methods (fine for a demo, not for scale); no password reset or account deletion; one active login per account.

## 4. Additional feature 2 — Group chat
- **What:** any user creates a group (UI requires ≥2 other members, i.e. 3 in total); every member receives group messages, online or offline.
- **How:** a group message is stored once; the server adds one `pending_delivery` row per member and pushes a copy to each online member. Messages carry the flag `G` and the group name as receiver; the UI keys them as `group:<name>`, so they never appear in one-to-one chats.
- **Design decision:** one stored message + one delivery record per member (not one copy per member), so each member can ACK, go offline and catch up independently, exactly once.
- **Limits:** membership fixed at creation (no add/remove/leave, no admin); group names are global, `[A-Za-z0-9_-]`; a group message shows "Delivered/Read" as soon as one member reports it.

## 5. Reliability and server robustness
- **No loss / no duplication:** delivery stays pending until ACK; the server de-duplicates by (sender, clientId) stored in SQLite; the receiving UI ignores a server message id it already shows.
- **Offline synchronization:** the page reconnects automatically and logs in again; the server immediately pushes all pending messages in order, no manual refresh. Pending messages are replayed on login (not re-sent while a client stays connected).
- **Closed sockets:** each client runs in its own thread inside try/catch/finally; on any error the server logs the user out, closes the socket and decrements the connection count. Other clients are not affected. Silent clients are dropped after 60 s without any traffic.
- **Live metrics** (`http://<laptop-IP>:8080`, refreshed every second): active/peak connections, TCP vs WebSocket connections, messages/s, bytes in/out per second, online users, messages waiting for offline users, protocol errors.
- **Security:** the phone web server serves only the 5 files of the web app (not `chat.db`).

## 6. Performance evaluation
Tool: `Benchmark.java` (see `docs/CHECKLIST.md` §7). Latency = time from sending a message until it arrives at the receiver, 50 messages per sender, ~25-byte text, measured over the real Wi-Fi.

| Metric | Setup | Result |
|---|---|---|
| 1. Latency (avg / p95) | 1 pair, laptop client → server over Wi-Fi | __ ms / __ ms |
| 2. Protocol comparison | TCP vs WebSocket, 1 pair | TCP __ ms, WebSocket __ ms |
| 3. Scalability | 1 / 5 / 20 pairs (2 / 10 / 40 clients), avg latency and msgs/s | __ / __ / __ ms |

*(Fill the table with the numbers printed by Benchmark on the actual network and add one sentence of explanation per row.)*
