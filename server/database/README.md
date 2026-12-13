# Database, Registration & Group Chat (SQLite)

The server's persistent storage. Every account, message, delivery state and group lives in one
SQLite file, `chat.db`, created automatically by `ChatServer` at startup.

## Files
| File | Role |
|---|---|
| `Database.java` | Creates the tables and holds every SQL query (one method per operation) |
| `StoredMessage.java` | Data holder for one row of the `messages` table |
| `DatabaseTest.java` | Standalone test: save, duplicate, groups, history |
| `../../lib/sqlite-jdbc-3.41.2.2.jar` | SQLite JDBC driver (lets Java talk to SQLite) |

**Used by:** `ClientHandler` (register / login) and `MessageRouter` (messages, ACKs, groups, history).
Both share one `Database` object.

## Tables
| Table | Columns (PK = primary key) | Purpose |
|---|---|---|
| `users` | **username** PK, password_hash, gender | Registered accounts |
| `messages` | **id** PK, sender, receiver, is_group, content, timestamp | Every message, private or group, stored once |
| `pending_delivery` | **(message_id, username)** PK | Messages a receiver has not ACKed yet |
| `message_receipts` | **(message_id, username)** PK, delivered, read_at | Delivered / read ticks |
| `client_dedup` | **(sender, client_id)** PK, server_id | Maps the phone's message ID to the server's ID |
| `groups` | **name** PK, creator | Group chats |
| `group_members` | **(group_name, username)** PK | Who is in which group |

- `receiver` is a username when `is_group = 0`, or a group name when `is_group = 1`.
- `id` and `timestamp` are set by the **server** (counter + server clock), so ordering is the same for everyone.
- `ensureColumn()` upgrades an older `chat.db` (adds `password_hash` / `gender` with `ALTER TABLE`).

## Design decisions

### No message loss (pending + ACK)
1. Message arrives → `saveMessage()` + `addPending(id, receiver)` for every receiver.
2. Receiver online → sent now. Offline → stays in `pending_delivery`.
3. Receiver's phone replies `ACK id` → `acknowledge()` deletes the pending row.
4. On login, `getPending(user)` (JOIN with `messages`) re-sends everything not yet ACKed.
- A row is deleted **only after the phone confirms**, so a dropped connection never loses a message.

### No duplication
- The phone tags each message with its own `clientId`.
- `findClientMessage(sender, clientId)`: if this pair was already seen, it's a re-send → reply `SENT` with
  the old ID, don't save or forward again.
- `rememberClientMessage()` stores the pair in a table, so it still works after a server restart.
- Backup: `messages.id` is a PK and all inserts use `INSERT OR IGNORE`; `executeUpdate()` returns 0 for a duplicate.

### Registration & login
- Passwords are **never stored**. `ClientHandler.hashPassword` stores `salt:hash` (PBKDF2-SHA256,
  random 16-byte salt, 120,000 rounds).
- `verifyUser()` re-hashes the typed password with the stored salt and compares in constant time
  (`MessageDigest.isEqual`).
- `registerUser()` returns `false` if the username is taken.

### Group chat
- `createGroup(name, creator, members)` runs in a **transaction** (`setAutoCommit(false)` … `commit()`):
  the group and all members are saved together, or nothing is (`rollback()` if the name is taken or a member doesn't exist).
- A group message is stored **once**; one pending row is added per member (except the sender).
- `isMember()` blocks non-members from posting; `getGroupMembers()` gives the recipients.

### Read receipts
- `addReceipt()` per receiver → `markDelivered()` on ACK → `markRead()` when opened.
- Both return the original sender so the server can notify them (`DELIVERED id` / `READ id`).
- `isRecipient()` stops a user from ACKing or reading a message that wasn't sent to them.

### Safety
- **Thread safety:** each client runs in its own thread but there's one DB connection, so every method is `synchronized`.
- **SQL injection:** every query uses `PreparedStatement` with `?` placeholders.
- **Resources:** try-with-resources closes every statement and result set automatically.

## Method reference
| Area | Methods |
|---|---|
| Users | `registerUser`, `verifyUser`, `userExists`, `genderOf`, `allUsers`, `addUser` (test only) |
| Messages | `saveMessage`, `findClientMessage`, `rememberClientMessage` |
| Delivery | `addPending`, `getPending`, `acknowledge` |
| Receipts | `addReceipt`, `markDelivered`, `markRead`, `isRecipient` |
| Groups | `createGroup`, `addMember`, `getGroupMembers`, `getGroupsOf`, `isMember` |
| History | `getHistory`: sent + received private + messages of the user's groups, oldest first |

`getPending` vs `getHistory`: pending = only unconfirmed messages, sent automatically at login;
history = every message the user is part of, sent when the phone asks (`HISTORY`).

## Compile & test (from the project root)
```
javac -encoding UTF-8 -cp lib/sqlite-jdbc-3.41.2.2.jar -d out server/database/*.java
java -cp "out;lib/sqlite-jdbc-3.41.2.2.jar" database.DatabaseTest     (Windows)
java -cp "out:lib/sqlite-jdbc-3.41.2.2.jar" database.DatabaseTest     (Mac/Linux)
```
Expected: duplicate save prints `false`; sara's history shows 1 private + 1 group message; omar's is empty.
