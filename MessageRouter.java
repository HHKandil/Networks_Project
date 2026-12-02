import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;

/**
 * The heart of the server: knows every user, who is online, and which messages still
 * need to reach whom.
 *
 * Guarantees:
 *  - Routing:      a message goes only to its addressee.
 *  - No loss:      a message stays in the recipient's "pending" box until the recipient ACKs it,
 *                  so a message sent to a phone that silently dropped off Wi-Fi is re-sent on reconnect.
 *  - No duplicate: every send is serialized per user (see synchronized(user)), and a sender's retry
 *                  with the same client message id is recognised and not routed twice.
 */
final class MessageRouter {
    /** true  = keep messages until the client sends ACK (safest, no loss).
     *  false = drop from pending as soon as the write succeeds (use only if the client never ACKs). */
    static final boolean REQUIRE_ACK = true;

    private static final int SENT_IDS_REMEMBERED = 10_000;

    /** Everything we track about one user. The user object itself is the lock. */
    private static final class UserState {
        final String name;
        ClientHandler session;                                   // null = offline (guarded by 'this')
        final LinkedHashMap<Long, Message> pending = new LinkedHashMap<>(); // unacked, in order (guarded by 'this')
        final Map<String, Long> sentIds = Collections.synchronizedMap(
                new LinkedHashMap<String, Long>() {              // clientMsgId -> serverMsgId, bounded
                    @Override protected boolean removeEldestEntry(Map.Entry<String, Long> e) {
                        return size() > SENT_IDS_REMEMBERED;
                    }
                });
        UserState(String name) { this.name = name; }
    }

    private final Map<String, UserState> users = new ConcurrentHashMap<>();
    private final AtomicLong nextId = new AtomicLong();
    private final ServerStats stats;

    MessageRouter(ServerStats stats) { this.stats = stats; }

    // ------------------------------------------------------------------ login / logout
    /** Registers the user on first login, attaches the session, and flushes anything they missed. */
    void login(ClientHandler handler, String name) {
        UserState u = users.computeIfAbsent(name, UserState::new);
        ClientHandler old;
        synchronized (u) {
            old = u.session;
            u.session = handler;
            handler.username = name;
            handler.send("OK LOGIN " + name + " pending=" + u.pending.size());
            for (Message m : new ArrayList<>(u.pending.values())) {   // reconnect sync, oldest first
                if (!push(u, handler, m)) break;                       // socket died again: keep the rest pending
            }
        }
        if (old != null && old != handler) old.kick("logged in from another connection");
        broadcastPresence(name, true);
    }

    /** Detaches a session. Safe to call twice and safe if the user already re-logged-in elsewhere. */
    void logout(ClientHandler handler) {
        String name = handler.username;
        if (name == null) return;
        UserState u = users.get(name);
        boolean wasCurrent = false;
        synchronized (u) {
            if (u.session == handler) { u.session = null; wasCurrent = true; }
        }
        if (wasCurrent) broadcastPresence(name, false);
    }

    // ------------------------------------------------------------------ messaging
    void route(ClientHandler sender, String clientMsgId, String to, String text) {
        UserState from = users.get(sender.username);

        Long already = from.sentIds.get(clientMsgId);                    // sender retried -> don't duplicate
        if (already != null) { sender.send("SENT " + clientMsgId + " " + already); return; }

        UserState target = users.get(to);
        if (target == null) { sender.send("ERR " + clientMsgId + " UNKNOWN_USER " + to); return; }

        Message m = new Message(nextId.incrementAndGet(), sender.username, to, text, System.currentTimeMillis());
        from.sentIds.put(clientMsgId, m.id);
        stats.messagesReceived.incrementAndGet();

        synchronized (target) {
            target.pending.put(m.id, m);                                 // store first => never lost
            if (target.session != null) push(target, target.session, m); // online: deliver now
        }                                                                // offline: stays until they log in
        sender.send("SENT " + clientMsgId + " " + m.id + " " + m.timestamp);
    }

    /** Recipient confirms receipt -> safe to forget the message. */
    void ack(ClientHandler h, long messageId) {
        UserState u = users.get(h.username);
        synchronized (u) { u.pending.remove(messageId); }
    }

    /** Must be called while holding the lock of 'u'. */
    private boolean push(UserState u, ClientHandler session, Message m) {
        if (!session.send(m.toWire())) return false;
        stats.messagesDelivered.incrementAndGet();
        if (!REQUIRE_ACK) u.pending.remove(m.id);
        return true;
    }

    // ------------------------------------------------------------------ presence / queries
    private void broadcastPresence(String name, boolean online) {
        String line = "PRESENCE " + name + " " + (online ? "online" : "offline");
        for (UserState u : users.values()) {
            ClientHandler s;
            synchronized (u) { s = u.session; }
            if (s != null && !u.name.equals(name)) s.send(line);
        }
    }

    /** "alice:online,bob:offline" (sorted). */
    String userList() {
        StringJoiner sj = new StringJoiner(",");
        for (String n : new TreeSet<>(users.keySet())) {
            UserState u = users.get(n);
            boolean on; synchronized (u) { on = u.session != null; }
            sj.add(n + ":" + (on ? "online" : "offline"));
        }
        return sj.toString();
    }

    List<String> onlineNames() {
        List<String> out = new ArrayList<>();
        for (UserState u : users.values()) synchronized (u) { if (u.session != null) out.add(u.name); }
        Collections.sort(out);
        return out;
    }

    int onlineCount() { return onlineNames().size(); }
    int registeredCount() { return users.size(); }

    int pendingTotal() {
        int n = 0;
        for (UserState u : users.values()) synchronized (u) { n += u.pending.size(); }
        return n;
    }
}
