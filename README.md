# CSEN 503 — Real-Time Client–Server Messaging System

**Current snapshot:** server/network foundation + protocol codec module + standalone SQLite module.  The browser chat UI is intentionally not included in this ZIP (Student 3's part).

> Important: the root Java server currently uses its own line-command protocol over raw TCP and WebSocket. The JSON/custom-binary codecs under `src/main/java/protocol` and `web/protocol.js` are currently a separate module and are **not wired into `ChatServer` / `ClientHandler` / `MessageRouter`.
> The SQLite implementation under `server/database` is also a standalone module and is **not used by the live server**. See `REVIEW_AND_RUBRIC_STATUS.md` for the detailed audit and remaining work.

## Requirements

- Java 17 or newer (tested with Java 21)
- Node.js 18+ only if running the JavaScript protocol tests
- SQLite JDBC JAR is included for the standalone database test
- Maven is needed to run the full Maven protocol test suite, including `JsonProtocol` tests (Gson and JUnit dependencies are declared in `pom.xml`)

## Run the current server (Student 1 foundation)

From the repository root in Windows PowerShell or a terminal:

```powershell
javac -d out ChatServer.java ClientHandler.java Connection.java Message.java MessageRouter.java ServerStats.java StatsHttpServer.java TcpConnection.java TestClient.java WebSocketConnection.java
java -cp out ChatServer
```

Default ports:

- `5000` — custom line-based commands over raw TCP (console/test clients)
- `5001` — WebSocket carrying the same command syntax (browser clients can connect here, but a complete chat UI is not in this snapshot)
- `8080` (or optional third command-line argument) — HTTP live statistics dashboard and `/stats` JSON endpoint

The server prints the laptop's local IPv4 addresses. Connect client devices to the same Wi-Fi/hotspot and use the correct LAN IP, not `localhost`. Allow Java through Windows Firewall for ports 5000, 5001 and 8080. Verify the hotspot does not enable client isolation.

Console TCP test client:

```powershell
java -cp out TestClient <LAPTOP_LAN_IP>
```

Commands:

```text
LOGIN alice
LOGIN bob
MSG client-message-001 bob Hello Bob
LIST
PING
ACK <server-message-id>
LOGOUT
```

The message text in this line protocol cannot safely contain actual newline characters; the current handler normalizes CR/LF to spaces. This does not meet the rubric's multi-line exact-text test yet. Literal backslash+n and backslash+t are ordinary characters.

## Run the standalone database test (Student 4 module)

```powershell
javac -cp lib/sqlite-jdbc-3.41.2.2.jar -d out-db server/database/Database.java server/database/StoredMessage.java server/database/DatabaseTest.java
java -cp "out-db;lib/sqlite-jdbc-3.41.2.2.jar" database.DatabaseTest
```

In PowerShell, use the correct classpath separator for Windows (`;`). The test creates and deletes a temporary `test.db` file. The database class provides user, message, history and group-table operations, but is not integrated into the live server yet.

## Run JavaScript codec tests (Student 2 module)

```bash
node web/protocol-test.cjs
```

## Run Maven protocol tests

From repository root, with Maven installed:

```bash
mvn test
```

The Maven module tests JSON and custom binary protocol encoding/decoding. It is separate from the live server at present.

## Architecture (current code, not target architecture)

| Area | Current implementation | Status |
|---|---|---|
| Network/link | Java `ServerSocket` listens on wildcard interface; server prints LAN IPv4s | Present; must verify on demo hotspot/devices |
| Transport | Raw TCP sockets + per-client cached-thread-pool handler; WebSocket uses TCP socket | Present; live multi-client tests still needed |
| Live app protocol A | Custom text commands, one command per TCP line | Present; actual multiline text is not preserved |
| Live app protocol B | WebSocket handshake/frames with the same text commands | Present; browser/mobile demo needed; manual RFC handling should be tested carefully |
| Student 2 codec module | JSON text and custom binary message formats, validator and JS codec | Present and unit/interoperability-tested; not connected to live server |
| Reliability | In-memory pending queue + ACK, offline flush at login, client message-ID retry dedupe | Implemented in live router but limited to server uptime; client-side ACK/retry/dedupe needed |
| Metrics | HTTP dashboard polls `/stats` once/sec; connection and message/byte counters | Present; verify on actual devices |
| Student 4 database | SQLite users/messages/groups/history + duplicate ID constraint | Standalone only; not integrated, no password/auth registration flow |
| Group chat | Database schema/helpers only | Not implemented in live server |
| Student 3 UI | Not included | Out of scope for this ZIP review |

## Student responsibilities (inferred from comments and folder structure)

- Student 1: root Java server, network binding, sockets, connection handlers, routing and statistics.
- Student 2: `src/main/java/protocol`, `web/protocol.js`, codec tests and protocol documentation.
- Student 3: client UI / browser integration; absent by scope in this ZIP.
- Student 4: `server/database` SQLite module and persistence/group data model.

The final team must agree on one wire-message schema and integrate the server, protocol codecs, database and UI. Do not claim the standalone database or codec module is a live-server feature until that integration is completed and tested.
