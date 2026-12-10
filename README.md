# CSEN 503 — Real-Time Client–Server Messaging System
1. Architecture (layer by layer)
• Link/Network: the laptop (server) and all phones join one Wi-Fi/hotspot. The server listens on all
interfaces (0.0.0.0) and prints its LAN IPv4; phones open http://<laptop-IP>:8000 (static web
page served by python -m http.server).
• Transport: Java ServerSocket on TCP 5000 (Protocol A) and TCP 5001 (Protocol B). One
acceptor thread per port; every accepted socket gets its own pooled thread, so a silent or joining
client never blocks others. TCP_NODELAY is on for low latency.
• Application: a Connection interface hides TCP vs WebSocket; ClientHandler parses
commands; MessageRouter routes, stores and ACKs; Database (SQLite) persists; ServerStats
+ StatsHttpServer (port 8080) show live metrics.
• Client: mobile web UI (index.html, app.js, real-server.js): one separate chat log per
user/group, automatic reconnect (every 1.5 s), heartbeat PING every 15 s.

2. Application-layer protocols
Protocol A – line-based text command protocol over raw TCP (port 5000)
• Framing: one message = one UTF-8 line ending in \n; fields separated by a single space.
• Encoding: free text (message body, group name, member list) is Base64URL (UTF-8, no padding),
so spaces, quotes, braces, Arabic, emoji and real line breaks arrive exactly as typed and can never
split a line.
• Clientfiserver: REGISTER user pass gender | LOGIN user pass | MSG clientId target
b64text (target = username or G:group) | GROUP b64name b64members | ACK id | READ id |
LIST | HISTORY | PING | LOGOUT.
• Serverficlient: WELCOME, OK LOGIN, USERS, PRESENCE, MSG id b64from ts P|G b64to
b64text, SENT clientId serverId, DELIVERED id, READ id, GROUP, HISTORY… /
HISTORY_END, PONG, ERR code.
• Rules: log in first (else ERR NOT_LOGGED_IN); clientId must be unique per sender (a retry
returns the same SENT, never a 2nd copy);  the server re-sends a MSG until the recipient ACKs it; a
second login of the same user replaces the first.
Protocol B – the same commands inside WebSocket (RFC 6455) frames (port 5001)
• Setup: HTTP Upgrade handshake: client sends Sec-WebSocket-Key; server answers 101 with
Sec-WebSocket-Accept = Base64(SHA-1(key + fixed GUID)).
• Framing: one WebSocket text frame = one message, no \n needed. Header = FIN bit, opcode (1
text, 8 close, 9 ping, 10 pong), mask bit, length (7/16/64 bit). Browserfiserver frames are masked
with a 4-byte key; server frames are not. Max payload 1 MB

3. Additional feature 1 – Registration and persistent storage
• What it does: create an account, log in (wrong password rejected), and see full history on any
device; nothing accepted is lost when the server restarts.
• How it works: passwords are hashed with PBKDF2-HMAC-SHA256 (120,000 iterations, random
16-byte salt, stored as salt:hash), never in plain text. SQLite tables: users, messages,
pending_delivery, message_receipts, client_dedup, groups, group_members.
HISTORY is requested after every login, so a second device sees all past messages.
• Main design decision: a message is saved to SQLite before the server answers SENT, and stays in
pending_delivery until the recipient ACKs, so a crash cannot lose an accepted message.
• Known limits: passwords travel over plain ws:// (no TLS; trusted LAN only); one shared SQLite
connection with synchronized methods (fine for a demo, not for scale); no password reset or
account deletion.

4. Additional feature 2 – Group chat
• What it does: any user creates a group (UI requires ‡2 other members, i.e. 3 total) and every
member receives group messages, online or offline.
• How it works: a group message is stored once; the server then adds one pending_delivery row
per member and pushes a copy to each online member. Messages carry the flag G and the group
name as receiver; the UI keys them as group:<name>, so they never appear in one-to-one chats.
• Main design decision: one stored message + one delivery record per member (not one message
copy per member), so each member can ACK, go offline and catch up independently, exactly once.
• Known limits: membership is fixed at creation (no add/remove/leave, no admin); group names are
global and limited to letters, digits, _ and -; a group message shows “Delivered/Read” as soon as
one member reports it.

5. Reliability and server robustness
• No loss / no duplication: delivery stays pending until ACK; the server de-duplicates by (sender,
clientId) stored in SQLite; the receiving UI ignores a server message id it already shows.
• Offline synchronization: the page reconnects automatically and logs in again; the server
immediately pushes all pending messages in order, no manual refresh.
• Closed sockets: each client runs in its own thread inside try/catch/finally; on any error the server
logs the user out, closes the socket and decrements the active-connection count. Other clients are
not affected.
• Known limit: a phone that silently loses its network (airplane mode) is only noticed when TCP
reports an error or an idle timeout is configured (IDLE_TIMEOUT_MS in ChatServer).
• Live metrics (http://<laptop-IP>:8080, refreshed every second): active/peak connections, TCP
vs WebSocket connections, messages per second, bytes in/out per second, online users, protocol
errors.
