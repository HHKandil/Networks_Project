# Database & Group Chat (SQLite)

## Files
- `Database.java` – all database code (tables + queries)
- `StoredMessage.java` – one saved message (data holder)
- `DatabaseTest.java` – quick manual test

## Tables
| Table | Columns | Purpose |
|---|---|---|
| `users` | username (PK) | registered users |
| `messages` | id (PK), sender, receiver, is_group, content, timestamp | every message (private or group) |
| `groups` | name (PK), creator | group chats |
| `group_members` | group_name, username (PK = both) | who is in which group |

## Key design decisions
- **No lost messages:** every message is saved before it's forwarded, so an offline user still gets it later.
- **No duplicates:** the message `id` is the PRIMARY KEY and we use `INSERT OR IGNORE`.
  `saveMessage` returns `false` for a duplicate, so the server doesn't forward it again.
- **Sync on reconnect:** `getHistory(username)` returns the user's sent messages, private messages
  to them, and messages of their groups, oldest first.
- **Thread safety:** each client is its own thread, so all methods are `synchronized`.
- **SQL injection safe:** all queries use `PreparedStatement` with `?` parameters.

## How the server uses it
```java
Database db = new Database("chat.db");               // once, at server start

db.addUser(username);                                // on login
for (StoredMessage m : db.getHistory(username)) {...} // on login: send history

if (db.saveMessage(id, from, to, isGroup, text, time)) {
    // new message -> forward to receiver (or to every db.getGroupMembers(to))
}

db.createGroup("team", creator);                     // group chat
db.addMember("team", "sara");
```

## Compile & test
```
javac -cp lib/sqlite-jdbc-3.41.2.2.jar -d out server/database/*.java
java -cp "out;lib/sqlite-jdbc-3.41.2.2.jar" database.DatabaseTest     (Windows)
java -cp "out:lib/sqlite-jdbc-3.41.2.2.jar" database.DatabaseTest     (Mac/Linux)
```
