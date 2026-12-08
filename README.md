# CSEN 503 — Real-Time Client–Server Messaging System

This is the team's **integration-oriented working build** based on the files supplied by all four students. It adds working account registration/login, SQLite persistence, private messages, group creation/delivery, history loading, offline pending delivery, and a browser UI connection.

## Important status / honest limitations
- The live Java server and browser currently use the team's line-command application protocol over raw TCP and WebSocket text frames. Student 2's JSON and custom-binary codecs remain separately tested modules; they are **not yet wired into the live server/client path**. Do not claim that JSON and custom binary are live protocols in the demo yet.
- WebSocket is implemented manually. Test with the supplied browser and do not claim full RFC 6455 conformance without protocol-compliance testing.
- Passwords are PBKDF2-HMAC-SHA256 hashed with a random per-account salt (120,000 iterations). The demo uses plain `ws://` on a trusted local network, not TLS. Do not use real/reused passwords or expose this server to the public internet.
- The server currently uses one SQLite connection with synchronized database methods. This is suitable for a student demo, not a production deployment.
- The app loads saved chat history on login and pending messages are replayed until the recipient ACKs them. Group membership is fixed at creation; there is no remove-member/admin interface.
- Gender is stored as a profile display attribute and is not part of authentication.
- The team must still run the complete multi-phone tests and finish the three-page design document/oral defense.

## Team ownership
- **Student 1 — Server & Networking:** `ChatServer.java`, `ClientHandler.java`, `Connection.java`, `TcpConnection.java`, `WebSocketConnection.java`, `MessageRouter.java`, `ServerStats.java`, `StatsHttpServer.java`.
- **Student 2 — Messages & Protocols:** `src/main/java/protocol/` and `web/protocol.js`, plus tests and protocol documentation. Current live command wire format is base64url-framed text; JSON/custom-binary codec integration remains a required follow-up.
- **Student 3 — Frontend/UI:** `index.html`, `style.css`, `app.js`, `real-server.js`, `avatars.js`.
- **Student 4 — Database:** `server/database/Database.java`, `StoredMessage.java`, `DatabaseTest.java`, and `lib/sqlite-jdbc-3.41.2.2.jar`.

## Requirements
- JDK 17+ (JDK 21 recommended)
- Maven 3.9+ for Student 2 Java protocol tests
- Node.js 18+ for JavaScript codec tests
- Python 3 for hosting static UI files
- SQLite JDBC driver is included in `lib/`

## 1. Easiest way to start (Windows — no Visual Studio required)

Double-click `START_CHAT.bat` in this project folder. It compiles the server and opens two separate Command Prompt windows: one for the Java server and one for the website. Keep both windows open while people use the chat. You may close Visual Studio after they have started; Visual Studio is not required to host the app. If you close either service window, that part of the website stops working.

- Laptop: `http://localhost:8000`
- Phone on the same Wi-Fi: `http://YOUR_LAPTOP_WIFI_IP:8000` (use the Wi-Fi IPv4 address printed by the Java server, not a VirtualBox address)
- Stats: `http://localhost:8080`

For phone access, allow Java and Python through Windows Firewall on a **Private network** if Windows asks. The laptop and phones must be on the same Wi-Fi. This launcher is for a local demo; it does not publish the website to the public internet and it stops when the laptop is shut down or asleep.

## 2. Run the complete server manually (Windows PowerShell)
Open a terminal in the project root (the folder containing `ChatServer.java`).

Compile:
```powershell
New-Item -ItemType Directory -Force out | Out-Null
javac -encoding UTF-8 -cp "lib/sqlite-jdbc-3.41.2.2.jar" -d out ChatServer.java ClientHandler.java Connection.java Message.java MessageRouter.java ServerStats.java StatsHttpServer.java TcpConnection.java TestClient.java WebSocketConnection.java server/database/Database.java server/database/StoredMessage.java
```

Start:
```powershell
java -cp "out;lib/sqlite-jdbc-3.41.2.2.jar" ChatServer
```

Default ports:
- TCP: `5000`
- WebSocket: `5001`
- Statistics dashboard: `8080`

The server prints LAN IP addresses. Allow Java through Windows Firewall on a private network if phones cannot connect.

## 3. Run the browser UI
Open a second terminal in the project root:
```powershell
python -m http.server 8000
```
On the laptop open `http://localhost:8000`. On phones on the same Wi-Fi open `http://LAPTOP_LAN_IP:8000`. Replace `LAPTOP_LAN_IP` with the address printed by the Java server. The browser connects to `ws://LAPTOP_LAN_IP:5001`.

## 4. Register and log in
- Choose **Create account** for a new account.
- Username: 3–20 letters, digits or underscores.
- Password: 8–128 characters, no spaces (demo limitation).
- Select a gender tile and press Join.
- Next time choose **Log in** and enter the same username/password.
- Wrong password should show `INVALID_USERNAME_OR_PASSWORD`.
- Registration rejects an existing username.

Use test-only passwords, not personal passwords.

## 5. Private-message test
1. Open the UI on two devices or two browser windows.
2. Register `alice01` and `bob001` with different test passwords.
3. Confirm each appears in the other's user list.
4. Open the other user and send a message.
5. Test Arabic, emoji, punctuation, and a message with an actual line break.
6. Confirm only the intended recipient receives it.
7. Confirm sender sees the Sent status.

The browser adapter encodes the message body as Base64URL before sending, so spaces/newlines do not split the command.

## 6. Group-chat test
1. Keep at least three accounts registered and online.
2. From one account choose **New group**.
3. Enter a unique group name and select at least two other users.
4. Create the group. All members should see it in their chat list.
5. Send a group message.
6. Confirm all other group members receive it and a non-member does not.
7. Restart the server and log in again; the group should still appear.

## 7. Persistence / reconnect test
1. Have Alice send Bob a private message.
2. Before Bob receives/ACKs it, disconnect Bob or close his browser.
3. Restart the Java server (the SQLite file `chat.db` remains in the project root).
4. Log Bob back in. The pending message should be replayed.
5. Refresh the browser and log in again; previous conversation messages should load from `HISTORY`.
6. Send the same client message ID again only in a controlled test; the server stores the sender/client-ID mapping in SQLite to avoid creating a second message after server restart.

Do not delete `chat.db` between persistence tests. To reset the demo completely, stop the server and delete `chat.db`.

## 8. Run the supplied checks
```powershell
.\test-local.ps1
```
This runs Student 2 Maven tests, JavaScript protocol tests, compiles the live server and runs Student 4's database test. If PowerShell blocks the script, use:
```powershell
powershell -ExecutionPolicy Bypass -File .\test-local.ps1
```

Student 2 Java/JavaScript binary interoperability:
```powershell
mvn -q test-compile exec:java "-Dexec.mainClass=protocol.ProtocolInteropTool" "-Dexec.args=write" "-Dexec.classpathScope=test"
node web/protocol-test.cjs
mvn -q test-compile exec:java "-Dexec.mainClass=protocol.ProtocolInteropTool" "-Dexec.args=read" "-Dexec.classpathScope=test"
```

## 9. Remaining work before claiming full evaluation compliance
1. Integrate Student 2 JSON and custom-binary codecs into the live server/client communication path (or agree with the instructor that the TCP command protocol and WebSocket command protocol satisfy the two-protocol requirement; verify the wording first).
2. Add an automated WebSocket protocol-conformance test and test abrupt disconnects with several simultaneous phones.
3. Verify exactly-once behavior under simultaneous duplicate sends and server restart.
4. Add UI feedback for all group/account errors and test on actual phone browsers.
5. Confirm the selected features and metric definitions with the TA; collect latency, protocol comparison and scalability evidence if these are in your evaluation sheet.
6. Keep meaningful commits from all four students, the final three-page design document, and oral-defense preparation.

## Wire commands used by the current live server
- `REGISTER username password gender`
- `LOGIN username password`
- `LIST`
- `HISTORY`
- `MSG clientMessageId recipient base64urlText`
- `MSG clientMessageId G:groupName base64urlText`
- `GROUP base64urlGroupName base64urlCommaSeparatedMembers`
- `ACK serverMessageId`
- `PING`

The account and message commands are parsed only by the server. Never put passwords into GitHub issues, screenshots, or demo recordings.

## Chat UI refresh and message receipts

The refreshed interface uses a neutral playful gradient theme, removes the crescent/star login ornament and Arabic greeting, and includes an emoji picker beside the message composer. On laptops, use the emoji button or `Ctrl+E` (`Cmd+E` on Mac) to open the picker.

For new messages, the sender sees:
- `✓ Sent` after the server accepts and stores the message.
- `✓✓ Delivered` after the recipient client receives and acknowledges it.
- `✓✓ Read` after the recipient opens that conversation and sends a read receipt.

Delivery/read receipts are persisted per recipient in SQLite's `message_receipts` table. The current group-chat display promotes a message to Delivered/Read when a member reports that state; it does not yet show per-member group receipt counts. Existing historical messages from before this update do not have receipt rows, so the three-state indicator is most reliable for messages sent after updating.
