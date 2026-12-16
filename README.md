# CSEN 503 — Real-Time Client–Server Messaging System

**Run it:** `.\run-server.bat` (Windows) or `./run-server.sh` → dashboard + QR code open at `http://localhost:8080` → scan the QR with a phone on the same Wi-Fi. Full steps: `docs/CHECKLIST.md`.

## 1. Architecture (layer by layer)
- **Link/Network:** laptop (server) and phones join one Wi-Fi/hotspot. The server listens on all interfaces (`0.0.0.0`), finds the LAN IPv4 (ranking Wi-Fi above virtual adapters) and shows it as links and a QR code, so no IP has to be typed.
- **Transport:** Java `ServerSocket`s on **TCP 5000** (Protocol A) and **TCP 5001** (Protocol B). One acceptor thread per port; every accepted socket is handled by its own pooled thread, so a slow client never blocks the others. `TCP_NODELAY` is on (small chat messages are not delayed); a 60 s read timeout drops phones that silently lost the network.
- **Application:** `Connection` interface hides TCP vs WebSocket; `ClientHandler` parses commands; `MessageRouter` routes, stores and acknowledges; `Database` (SQLite) persists; `ServerStats` + `StatsHttpServer` (port 8080) show live metrics; `WebHttpServer` (port 8000) serves the phone page.
- **Client:** mobile web UI (`index.html`, `app.js`, `real-server.js`): separate chat log per user/group sorted by server message id, automatic reconnect after 1.5 s, heartbeat `PING` every 15 s.

## 2. Application-layer protocols
**Protocol A — line-based text commands over raw TCP (port 5000)**
- Framing: one message = one UTF-8 line ending in `\n`; fields separated by single spaces.
- Encoding: free text (message body, group name, member list) is Base64URL (UTF-8, no padding), so spaces, quotes, Arabic, emoji and real line breaks arrive exactly as typed and can never break the line framing.
- Client→server: `REGISTER user pass gender`, `LOGIN user pass`, `MSG clientId target b64text` (target = username or `G:group`), `GROUP b64name b64members`, `ACK id`, `READ id`, `LIST`, `HISTORY`, `PING`, `LOGOUT`.
- Server→client: `WELCOME`, `OK LOGIN`, `USERS`, `PRESENCE`, `MSG id b64from ts P|G b64to b64text`, `SENT clientId serverId`, `DELIVERED id`, `READ id`, `GROUP`, `HISTORY … / HISTORY_END`, `PONG`, `ERR code`.
- Rules: log in first (else `ERR NOT_LOGGED_IN`); `clientId` is unique per sender, a retry gets the same `SENT` and never a second copy; a second login of the same user replaces the first.

**Protocol B — the same commands inside WebSocket (RFC 6455) frames (port 5001)**
- Setup: HTTP `Upgrade` handshake; the server answers `101` with `Sec-WebSocket-Accept = Base64(SHA-1(key + fixed GUID))`.
- Framing: one WebSocket text frame = one message (no `\n` needed). Header = FIN bit, opcode (1 text, 8 close, 9 ping, 10 pong), mask bit, payload length (7/16/64 bit). Browser→server frames are masked with a 4-byte key; server frames are not. Maximum payload 1 MB.
- Difference to A: A is delimiter-framed with no handshake; B needs an HTTP handshake, is length-framed and has control frames. B is the only one a phone browser can use (browsers cannot open raw TCP sockets).

## 3. Additional feature 1 — Registration and persistent storage
- **What:** create an account, log in (wrong password rejected), see the full history on any device; nothing accepted is lost when the server restarts.
- **How:** passwords hashed with PBKDF2-HMAC-SHA256 (120,000 iterations, random 16-byte salt, stored as `salt:hash`), never in plain text. SQLite tables: `users, messages, pending_delivery, message_receipts, client_dedup, groups, group_members`. `HISTORY` is requested after every login, so a second device sees all past messages.
- **Design decision:** a message is written to SQLite *before* the server answers `SENT`, and stays in `pending_delivery` until the recipient ACKs, so a crash cannot lose an accepted message.
- **Limits:** passwords travel over plain `ws://` (no TLS, trusted LAN only); one shared SQLite connection (see §6); no password reset; one active login per account.

## 4. Additional feature 2 — Group chat
- **What:** any user creates a group (the UI requires ≥2 other members); every member receives group messages, online or offline.
- **How:** a group message is stored once; the server adds one `pending_delivery` and one receipt row per member and pushes a copy to every online member. Messages carry the flag `G` and the group name as receiver, so they never appear in one-to-one chats.
- **Design decision:** one stored message + one delivery record per member (not one copy per member), so each member can ACK, go offline and catch up independently, exactly once.
- **Limits:** membership is fixed at creation (no add/remove/leave); a group message shows "Delivered/Read" as soon as one member reports it.

## 5. Reliability and server robustness
- **No loss / no duplication:** delivery stays pending until ACK; the server de-duplicates by (sender, clientId) stored in SQLite; the UI ignores a server message id it already shows.
- **Offline synchronization:** the page reconnects automatically and logs in again; the server pushes all pending messages at once, no manual refresh. The UI orders every chat by server message id, so replayed messages land in the true order.
- **Closed sockets:** each client runs in its own thread with try/catch/finally; on any error the server logs the user out, closes the socket and updates the counters. Other clients are unaffected.
- **Live metrics** (`http://<laptop-IP>:8080`, refreshed every second): active/peak connections, TCP vs WebSocket connections, messages/s, bytes in/out per second, online users, messages waiting for offline users, protocol errors (with the reason of the last ones).
- **Security:** the phone web server serves only the 5 files of the web app (never `chat.db`).

## 6. Performance evaluation
**Setup:** server and `Benchmark` tool on the same Windows laptop (localhost, SQLite file on the local disk), so this measures the server and the two protocols, **not** the Wi-Fi radio. 50 messages per sender, ~25-byte text, one pair = one sender + one receiver. Latency = time from sending until the message arrives at the receiver. Run twice (run 1 includes Java warm-up). Each sender waits at most 5 s per message.

| Clients (pairs) | Protocol | Messages completed | Avg latency ms (run 1 / run 2) | p95 ms (run 1 / run 2) | Msgs/s (run 1 / run 2) |
|---|---|---|---|---|---|
| 2 (1) | TCP | 50 / 50 | 121.8 / 92.6 | 158.9 / 104.9 | 8.2 / 10.7 |
| 2 (1) | WebSocket | 50 / 50 | 118.3 / 96.5 | 139.3 / 222.1 | 8.4 / 10.3 |
| 10 (5) | TCP | 250 / 250 | 564.5 / 673.8 | 1045.9 / 1537.6 | 8.7 / 6.4 |
| 10 (5) | WebSocket | 250 / 250 | 457.8 / 588.3 | 858.7 / 1362.5 | 9.9 / 7.1 |
| 40 (20) | TCP | 902 / 536 of 1000 | 1570.4 / 1707.8 | 3115.4 / 4172.4 | 11.3 / 6.9 |
| 40 (20) | WebSocket | 874 / 90 of 1000 | 1545.3 / 1031.9 | 3152.6 / 4247.7 | 11.2 / 3.5 |

- **Metric 1 — latency:** with one active pair a message needs on average 93–122 ms (TCP) and 96–118 ms (WebSocket); median 79–117 ms.
- **Metric 2 — protocol comparison:** TCP and WebSocket are practically equal at 2 clients (122 vs 118 ms, 93 vs 96 ms). At 10 clients WebSocket was 13–19 % faster in both runs, but the gap is small next to the ~90 ms server time per message. The protocol framing cost (a newline vs a 2–14 byte WebSocket header) is negligible, so the protocol is not the bottleneck.
- **Metric 3 — scalability:** throughput stays at about 6–11 messages/s no matter how many clients are connected, while latency grows roughly in proportion to the number of concurrently sending pairs (≈0.1 s → ≈0.6 s → ≈1.6 s). This fits Little's law, latency ≈ concurrent senders ÷ throughput: 1 ÷ 10.7 = 93 ms (measured 93 ms); 5 ÷ 8.7 = 575 ms (measured 565 ms, run 1 TCP). At 40 clients, senders that waited more than 5 s gave up, so only 90–902 of 1000 messages completed: this is overload (delay > 5 s); we did not check whether those messages were delivered later. The 90/1000 row is not a reliable latency value.
- **Cause (diagnosis from code and measurements):** for every message the server runs about six separate SQLite write statements (`saveMessage`, `rememberClientMessage`, `addPending`, `addReceipt` on send; `acknowledge`, `markDelivered` on ACK) through one shared connection whose methods are `synchronized`. SQLite commits each statement to disk, so the server handles one message at a time at ≈90–100 ms on this laptop's disk, independent of the protocol. We have not profiled this separately.
- **Possible improvement (not implemented):** WAL mode with `synchronous=NORMAL` and one transaction per message.
- **Additional-feature comparison — group vs private message** (separate run, 50 messages; 1 sender → 1 receiver vs 1 sender → 2 group members; latency until every recipient has the message):

| Protocol | Private (1 receiver) avg / p95 ms | Group (2 receivers) avg / p95 ms | Group slower by (avg) |
|---|---|---|---|
| TCP | 61.9 / 86.3 | 87.5 / 125.8 | +41 % |
| WebSocket | 46.7 / 64.3 | 81.2 / 103.7 | +74 % |

- **Explanation:** before a private message reaches its receiver the server makes 4 database writes (message, duplicate-protection record, pending row, receipt row); a group message to 2 members needs 6 (the same 2 plus pending + receipt for each member), so about +50 % is expected. We measured +41 % (TCP) and +74 % (WebSocket) on the average, +44 % / +62 % on the median. Each member also sends its own ACK (2 more writes each), so the cost of a group message grows with the number of members. This run was faster than the earlier 2-client runs (47–62 ms vs 93–122 ms) on the same laptop, so run-to-run variation is large; private and group should only be compared inside this run.
