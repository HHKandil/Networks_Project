# Chat Server (Student 1 – Server & Networking)

Java 17+ (tested on 21), no external libraries.

## Run
```
javac -d out src/*.java
java -cp out ChatServer            # TCP :5000, WebSocket :5001, stats :8080
java -cp out TestClient <ip>       # console test client (TCP)
```
Allow Java through the laptop firewall (inbound TCP 5000, 5001, 8080). Phones must be on the same Wi-Fi.

## Architecture
| Layer | Design decision |
|---|---|
| Network/Link | Server binds to 0.0.0.0 on the Wi-Fi LAN; prints the real LAN IPv4 address (scans interfaces) |
| Transport | `ServerSocket` per protocol; one pool thread per client (`ClientHandler`); `TCP_NODELAY`, keep-alive |
| Application | Two protocols behind one `Connection` interface: (1) custom line-based text over raw TCP, (2) the same commands in WebSocket text frames (RFC 6455, hand-written handshake + framing) |

## Reliability
- **No loss:** every message is stored in the recipient's *pending* box and removed only on `ACK <id>`.
- **Reconnect sync:** on `LOGIN`, all pending messages are pushed in order.
- **No duplicates:** a per-user lock serialises live delivery vs. the reconnect flush; sender retries with the same `clientMsgId` are recognised. Receiving clients should ignore a message id they already have (it can be re-sent if the ACK was lost).
- **Closed sockets:** a broken client only ends its own handler; others are unaffected.

## Protocol (one message per line / per WebSocket frame)
| Client → Server | Meaning | Server → Client |
|---|---|---|
| `LOGIN <name>` | name = 1–20 letters/digits/_ ; first login registers the user | `OK LOGIN <name> pending=<n>` |
| `MSG <clientMsgId> <to> <text>` | send a message | `SENT <clientMsgId> <id> <ts>` or `ERR <clientMsgId> UNKNOWN_USER <to>` |
| `ACK <id>` | confirm receipt of message `<id>` | – |
| `LIST` | all users + status | `USERS alice:online,bob:offline` |
| `PING` | keep-alive / latency probe | `PONG <serverMillis>` |
| `LOGOUT` | clean disconnect | `OK BYE` |
| – | delivered message | `MSG <id> <from> <ts> <text>` |
| – | someone came/went | `PRESENCE <name> online\|offline` |

Errors: `ERR NOT_LOGGED_IN`, `BAD_FORMAT`, `BAD_NAME`, `TOO_LONG`, `UNKNOWN_COMMAND`, `REPLACED` (same user logged in elsewhere).

## Statistics
`http://<laptop-ip>:8080` (live dashboard) · `/stats` (JSON) · console summary every 5 s:
active/peak/total connections (TCP vs WebSocket), online users, pending messages, messages received/delivered, msg/s, bytes in/out and B/s, protocol errors.
