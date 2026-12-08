# CSEN 503 Project Review — Current ZIP

Reviewed against:
- `CSEN 503 - Project Description (Project).pdf` (V0): real-time client/server chat; local network; sockets; at least two application-layer protocols; demo, GitHub, 3-page design report, meaningful member contributions and oral defense.
- `CSEN 503 — Project Grading Rubric (V1)` (uploaded as supporting text): exact live-demo tests, 34-point rubric, protocol/report checks, selected feature checks and repository criteria.

Student 3's UI files are included in this team ZIP and were inspected. UI runtime behavior still needs browser/device testing. This audit is based on the submitted snapshot; it does not certify a live phone demo.

## Summary

**This is a useful partial implementation, not a complete ready-to-demo system.** The root Java server compiles. JavaScript codec tests pass. The standalone SQLite test passes. These results do not establish that the live system passes the TA's mobile demo.

## Responsibility map (inferred, not official team allocation)

| Student | Main files | Current status |
|---|---|---|
| 1 | `ChatServer.java`, `ClientHandler.java`, `Connection.java`, `TcpConnection.java`, `WebSocketConnection.java`, `MessageRouter.java`, `ServerStats.java`, `StatsHttpServer.java` | Core server/network code present and compiles; several protocol/reliability gaps remain |
| 2 | `src/main/java/protocol/*`, `web/protocol.js`, protocol tests | JSON and custom binary codecs + validation present; not used by live server |
| 3 | UI/client | Excluded as requested; no full browser chat client in this ZIP |
| 4 | `server/database/*` | SQLite helper module and manual test present; not called by live server |

## Rubric-by-rubric review

### Network / Link + Transport + core demo (V0 and Rubric V1)

| Rubric check | Evidence in code | Assessment / required next step | Main owner |
|---|---|---|---|
| All clients connect to server | `ChatServer` opens raw TCP port 5000 and WebSocket port 5001; binds wildcard; prints local IPv4 | Code supports it. Must test all phones on the actual hotspot, reconnect without phone-side config, and confirm dashboard count | 1 + 3 |
| Simultaneous clients | Accept loops + cached thread pool + per-client `ClientHandler` | Design supports concurrent handlers; run 4-phone plus an extra browser test and simultaneous send test | 1 + 3 |
| Bidirectional/private routing | `MessageRouter.route` stores for recipient and pushes to recipient session only | Basic routing logic present; no complete browser UI and no live test. Ensure sender/receiver conversations display separately | 1 + 3 |
| Offline synchronization | Per-user in-memory `pending` map; login pushes pending messages in order; ACK removes | Basic server-up/offline-client scenario is supported. Needs client auto-reconnect, automatic ACK, dedupe and airplane-mode test. Server restart loses pending messages | 1 + 3; 4 after DB integration |
| No message loss | Pending messages are retained until recipient ACK; offline queue | Conditional on correct client ACK/reconnect and server staying up. Database module is not integrated, so accepted messages do not survive server restart | 1 + 3 + 4 |
| No message duplication | Sender `clientMsgId` map; recipient pending IDs; ACK model | Partially present. Map is in-memory and bounded to 10,000 IDs; no recipient UI dedupe implementation in this ZIP. Concurrent duplicate retries should be made atomic/tested | 1 + 3 |
| Correct encapsulation / exact text | Live handler parses commands by spaces and newline; JSON codec has proper structured encoding; custom binary codec length-prefixes UTF-8 strings | Codec unit tests preserve UTF-8 and fields, but codec module is disconnected. Live TCP handler trims text and replaces actual CR/LF with spaces; fails exact multi-line content test. Integrate JSON/binary codec or add safe length framing/escaping | 1 + 2 + 3 |
| Live metrics, at least 2 | `/` dashboard refreshes `/stats` every second; active/peak connections, message/byte rates and counts | Code appears to meet metrics requirement; verify the count/rates react correctly in live test. Stats endpoint has no auth (LAN demo assumption) | 1 |
| Graceful client socket close | Handler has per-client try/catch/finally and router logout; acceptor runs separately | Good foundation; abrupt disconnect, airplane mode and other-client continuity need live test. TCP dead-peer detection can be delayed; don't promise instant offline status | 1 |
| Distinct chat logs + usable responsive UI | Not in ZIP | Student 3 scope; must integrate and test with server | 3 |
| Clean modular code | Server classes separated; protocol/database folders exist | Modules are separated, but README previously had a wrong compile command and two side modules are disconnected. Cleaned README now documents actual state | 1 + 2 + 4 |

### Application-layer protocols (3 points)

| Rubric check | Evidence | Assessment / required next step | Main owner |
|---|---|---|---|
| Protocol A independently runs chat | Raw TCP line protocol (`LOGIN`, `MSG`, `ACK`, `LIST`, `PING`, `LOGOUT`) | Implemented in server; console TestClient exists. Test end-to-end chat and reconnect | 1 |
| Protocol B independently runs chat | WebSocket connection with RFC 6455 handshake/frames; carries same command set | Server supports a second connection type. WebSocket shares command semantics with TCP and differs in handshake/framing; make the distinction clear and demonstrate it. Test browser compatibility, fragmentation/control frames and disconnect behavior | 1 + 3 |
| Explain differences clearly | README describes raw TCP vs WebSocket | Good conceptual basis, but report should describe handshake, persistent duplex frames, line delimiter vs frame boundary and limitations | 1 + 2 |
| Student 2 JSON/custom binary formats | `JsonProtocol`, `CustomProtocol`, JS codec | These are a separate format module, not the two live server protocols currently. Do not list them as end-to-end demo protocols until integrated | 2 + 1 + 3 |

**Important protocol decision:** The current live pair is custom application commands over raw TCP and the same command language carried in WebSocket frames. WebSocket is an application protocol and custom chat syntax is another, but the team must explicitly explain that the message semantics are shared and framing/connection model differs. If the TA expects two distinct message formats/rules, integrate Student 2's JSON and binary formats into actual client/server processing rather than leaving them as codec tests.

### Additional features (6 points; two selected features)

| Candidate feature | Code evidence | Rubric status | Main owner |
|---|---|---|---|
| Registration + persistent history | DB users/messages/history functions and duplicate primary key | **Not implemented end-to-end.** Live server accepts a username on LOGIN with no password/authentication, and never calls SQLite. Rubric requires registration, wrong password rejection, password not plaintext, history on second device and survival after server restart | 4 + 1 + 3 |
| Group chat | DB groups/group_members + history query | **Not implemented end-to-end.** Live `MessageRouter` treats recipient as one username and does not fan out to group members; ClientHandler has no group commands | 4 + 1 + 3 |

The database manual test demonstrates table/helper behavior, not the two feature grading tables. Team should select two features and complete the full TA tests. Registration + persistent history and group chat are natural candidates but require integration work.

### PDF / performance / repository

| Rubric check | Current ZIP | Required next step |
|---|---|---|
| Protocol descriptions, formats, fields, rules and differences (3) | README describes current text protocol, but Student 2 codec schemas are separate | Produce 3-page report that documents the two protocols actually demoed and their difference |
| Two additional features described including how + limits (3) | No final feature design report; DB helper only | Choose exactly two, document behavior/design decisions/known limitations and show code |
| Three performance metrics (3) | Stats counters exist, no experiment results/report | Run 10+ message samples per setup, document message size, clients, protocol, distance/conditions, results and explanation. Suggested latency, protocol comparison, and client-count scaling |
| PDF format max 3 pages, 11–12 pt, single-spaced | No PDF in ZIP | Create final report and include in repo |
| README + PDF in repo | README present; no report PDF | Add the PDF; README is now more accurate |
| Repository layout/run instructions (3) | Modular code present; original README's `javac -d out src/*.java` was incorrect because root server files are at repository root | Corrected README gives exact root compile/run commands and describes disconnected modules |
| Git contributions/oral defense | ZIP cannot establish individual contribution history after cleanup | Keep meaningful commits per person; each member must explain code and design |

## Technical issues found

1. **Disconnected modules:** live server uses `Message` and plain text commands. `protocol.ChatMessage`, JSON and custom binary codecs aren't wired into it. SQLite `Database` isn't called by server/router.
2. **Actual multiline content is altered:** `ClientHandler` calls `trim()` and normalizes `\r`/`\n` in message text to spaces. This will fail the rubric's multiline exact-message check. Use a frame-safe message format (JSON escaping, binary length-prefixing, or another explicit encoding) end-to-end.
3. **No persistence after server restart:** `MessageRouter` keeps user/pending/message-ID state in memory. SQLite helper is standalone.
4. **No real account registration/authentication:** `LOGIN <name>` creates/attaches a username with no password. It does not meet the registration feature's wrong-password/hash test.
5. **Group fanout missing in live server:** database group methods are not used by `MessageRouter`.
6. **Client-side behaviors are missing from this snapshot:** automatic reconnect, recipient ACK, message-ID dedupe, per-user chat logs and protocol selection must be implemented in Student 3's UI and coordinated with server wire format.
7. **README run command was wrong:** it referenced `src/*.java`, while the server Java files are in repository root. Corrected.
8. **Manual WebSocket implementation needs protocol testing:** it handles typical browser handshake, masked frames, text/continuation and ping/close basics, but lacks comprehensive validation of all RFC 6455 requirements (e.g., invalid frame/opcode/control-frame cases). Use an established WebSocket library if allowed, or add tests before claiming broad standards compliance.
9. **TCP line protocol is delimiter-based:** one message per newline; cannot represent actual newlines without encoding. Literal backslash sequences are fine but real multiline needs a format change.
10. **Stats port is now configurable:** pass a third command-line argument to `ChatServer` if port 8080 is already occupied.
11. **Client message dedupe is bounded/in-memory:** the server remembers the last 10,000 client IDs per user. That is a useful retry guard but not durable dedupe across restart.

## Checks actually run on this snapshot

- Root server Java files compile with Java 21: **PASS**.
- JavaScript protocol codec tests: **PASS** (JSON JS round-trip, binary JS round-trip, invalid/truncated frame rejection, JS custom-binary interop with Java).
- Java custom-binary codec interop tool: **PASS** (Java writes fixture, JS reads it; JS writes fixture, Java reads it).
- Standalone SQLite database manual test: **PASS** (message insert, duplicate ID reject, group membership, history query).
- Full Maven test suite: **NOT RUN** — Maven is not installed in the review environment. Gson/JUnit tests therefore not run here.
- Live 4-phone Wi-Fi demo, reconnect/airplane-mode test, metrics reaction, simultaneous send, actual multiline test: **NOT RUN** — requires team devices and hotspot.

## Priority order to finish (excluding Student 3's UI implementation itself)

1. Agree one canonical message schema and delimiters/encoding. Decide whether live demo protocols are raw TCP custom lines + WebSocket, or Student 2 JSON + custom binary formats. Avoid maintaining two competing wire formats.
2. Integrate Student 2 codecs into the server and client contract, or explicitly keep them as a separate experiment and document the live pair accurately.
3. Integrate SQLite into server login/message routing/history/ACK flow so accepted messages survive restart; add registration/password hashing if choosing that feature.
4. Implement group fanout, membership checks, per-member offline pending delivery and keep group messages out of private chats if choosing group chat.
5. Fix exact text preservation and ensure one complete message per frame, including Arabic, quotes, braces, pipe, backslash, literal `\\n`/`\\t`, and actual multiline content.
6. Add and test automatic client reconnect, ACK, duplicate suppression, distinct chat histories and protocol selection with Student 3.
7. Run every exact rubric test on the actual laptop, phones and hotspot; record results and prepare the 3-page PDF.
