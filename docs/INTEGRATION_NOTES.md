# Integration notes and changed files

## Main integration changes
- `ChatServer.java`: creates the SQLite database and injects it into `MessageRouter`.
- `ClientHandler.java`: supports REGISTER, LOGIN, LIST, HISTORY, MSG, GROUP, ACK, PING and LOGOUT; validates usernames/password length; hashes passwords with PBKDF2-HMAC-SHA256, random 16-byte salts and 120,000 iterations.
- `MessageRouter.java`: persistent private/group routing, pending delivery, ACK removal, saved group membership, account list, history replay and persisted sender/client-ID de-duplication.
- `server/database/Database.java`: schema for salted password hashes, messages, groups, members, pending delivery and client-message de-duplication; migration for older users table; transaction for group creation.
- `real-server.js`: browser WebSocket adapter sends Base64URL payloads and supports registration/login, history, groups and private/group messages.
- `index.html`: adds login/register selection and password field.
- `app.js`: waits for successful authentication before showing the chat screen and consumes group/history/message events.
- `README.md`, `docs/TEST_PLAN.md`, `test-local.ps1`: run/test instructions.

## Important compatibility note
The Java Student 2 JSON/custom-binary codec classes and `web/protocol.js` remain in the project and their tests remain available. The live server command protocol is a separate Base64URL-framed text command protocol over TCP/WebSocket. Integrating JSON/custom binary into the live server requires extending `Connection` to support binary frames and selecting/decoding a protocol per client; this is deliberately not represented as completed in this package.
