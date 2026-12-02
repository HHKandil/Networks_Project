import java.io.IOException;
import java.nio.charset.StandardCharsets;

/**
 * One instance per connected phone. Runs on its own pool thread: reads commands in a loop
 * and hands them to the MessageRouter. If this client's socket breaks, only this handler
 * ends - the other handlers keep running (graceful handling of closed sockets).
 *
 * Text protocol (identical over TCP lines and WebSocket frames):
 *   client -> server                       server -> client
 *   LOGIN <name>                           OK LOGIN <name> pending=<n>
 *   MSG <clientMsgId> <to> <text>          SENT <clientMsgId> <serverId> <timestamp>  |  ERR ...
 *   ACK <serverId>                         MSG <serverId> <from> <timestamp> <text>
 *   LIST                                   USERS alice:online,bob:offline
 *   PING                                   PONG <serverTimeMillis>
 *   LOGOUT                                 OK BYE
 *                                          PRESENCE <name> online|offline
 */
final class ClientHandler implements Runnable {
    private static final int MAX_TEXT = 2000;

    private final Connection conn;
    private final MessageRouter router;
    private final ServerStats stats;
    volatile String username;            // null until LOGIN succeeds

    ClientHandler(Connection conn, MessageRouter router, ServerStats stats) {
        this.conn = conn;
        this.router = router;
        this.stats = stats;
    }

    @Override public void run() {
        stats.connectionOpened(conn.protocolName());
        System.out.println("[+] " + conn.protocolName() + " client connected: " + conn.remoteAddress());
        try {
            send("WELCOME Java Chat Server. First command: LOGIN <name>");
            String line;
            while ((line = conn.readMessage()) != null) {
                stats.bytesIn.addAndGet(line.getBytes(StandardCharsets.UTF_8).length);
                if (!handle(line.trim())) break;
            }
        } catch (IOException e) {
            System.out.println("[!] " + conn.remoteAddress() + " dropped: " + e.getMessage());
        } catch (RuntimeException e) {           // a bug for one client must not kill the server
            System.out.println("[!] error for " + conn.remoteAddress() + ": " + e);
        } finally {
            router.logout(this);
            conn.close();
            stats.connectionClosed();
            System.out.println("[-] " + (username == null ? "anonymous" : username) + " disconnected (" + conn.remoteAddress() + ")");
        }
    }

    /** @return false to end the session. */
    private boolean handle(String line) {
        if (line.isEmpty()) return true;
        String[] p = line.split(" ", 2);
        String cmd = p[0].toUpperCase();
        String rest = p.length > 1 ? p[1].trim() : "";

        switch (cmd) {
            case "LOGIN":
                if (username != null) return error("ALREADY_LOGGED_IN");
                if (!rest.matches("[A-Za-z0-9_]{1,20}")) return error("BAD_NAME use 1-20 letters/digits/underscore");
                router.login(this, rest);
                return true;

            case "MSG": {
                if (username == null) return error("NOT_LOGGED_IN");
                String[] a = rest.split(" ", 3);                  // clientMsgId, recipient, text
                if (a.length < 3 || a[2].isBlank()) return error("BAD_FORMAT usage: MSG <clientMsgId> <to> <text>");
                if (a[2].length() > MAX_TEXT) return error("TOO_LONG");
                router.route(this, a[0], a[1], a[2].replace('\r', ' ').replace('\n', ' ')); // one message = one line
                return true;
            }
            case "ACK":
                if (username == null) return error("NOT_LOGGED_IN");
                try { router.ack(this, Long.parseLong(rest)); }
                catch (NumberFormatException e) { return error("BAD_FORMAT usage: ACK <serverId>"); }
                return true;

            case "LIST":
                if (username == null) return error("NOT_LOGGED_IN");
                send("USERS " + router.userList());
                return true;

            case "PING":
                send("PONG " + System.currentTimeMillis());
                return true;

            case "LOGOUT":
                send("OK BYE");
                return false;

            default:
                return error("UNKNOWN_COMMAND " + cmd);
        }
    }

    private boolean error(String reason) {
        stats.protocolErrors.incrementAndGet();
        send("ERR " + reason);
        return true;
    }

    /** Thread-safe send. On failure the connection is closed, which ends run(). */
    boolean send(String line) {
        try {
            conn.send(line);
            stats.bytesOut.addAndGet(line.getBytes(StandardCharsets.UTF_8).length);
            return true;
        } catch (IOException e) {
            conn.close();
            return false;
        }
    }

    /** Used when the same user logs in from a second connection. */
    void kick(String reason) {
        send("ERR REPLACED " + reason);
        conn.close();
    }
}
