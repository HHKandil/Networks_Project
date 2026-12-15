import java.util.Locale;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;

/** Live server metrics. All counters are atomic because many client threads update them. */
final class ServerStats {
    final long startTime = System.currentTimeMillis();

    final AtomicInteger activeConnections = new AtomicInteger();
    final AtomicInteger peakConnections = new AtomicInteger();
    final AtomicLong totalConnections = new AtomicLong();
    final AtomicLong tcpConnections = new AtomicLong();
    final AtomicLong webSocketConnections = new AtomicLong();
    final AtomicLong messagesReceived = new AtomicLong();   // accepted from senders
    final AtomicLong messagesDelivered = new AtomicLong();  // pushed to recipients (includes re-deliveries)
    final AtomicLong bytesIn = new AtomicLong();
    final AtomicLong bytesOut = new AtomicLong();
    final AtomicLong protocolErrors = new AtomicLong();
    private final java.util.concurrent.ConcurrentLinkedDeque<String> lastErrors = new java.util.concurrent.ConcurrentLinkedDeque<>();

    /** Counts a rejected request and remembers the last few (shown on the dashboard and printed in the terminal). */
    void recordError(String user, String address, String error) {
        protocolErrors.incrementAndGet();
        String code = error.split(" ")[0];
        String entry = java.time.LocalTime.now().withNano(0) + "  " + (user == null ? "(not logged in)" : user) + "  " + code + "  [" + address + "]";
        lastErrors.addFirst(entry);
        while (lastErrors.size() > 8) lastErrors.removeLast();
        System.out.println("[PROTOCOL ERROR] " + entry);
    }

    // rates, refreshed by sample() once per second
    private volatile double msgPerSec, bytesInPerSec, bytesOutPerSec;
    private long lastMsgs, lastIn, lastOut, lastNanos = System.nanoTime();

    void connectionOpened(String protocol) {
        int now = activeConnections.incrementAndGet();
        peakConnections.accumulateAndGet(now, Math::max);
        totalConnections.incrementAndGet();
        (protocol.equals("TCP") ? tcpConnections : webSocketConnections).incrementAndGet();
    }

    void connectionClosed() { activeConnections.decrementAndGet(); }

    /** Called every second: turns counter differences into "per second" rates. */
    synchronized void sample() {
        long nowNanos = System.nanoTime();
        double dt = (nowNanos - lastNanos) / 1e9;
        long m = messagesReceived.get(), i = bytesIn.get(), o = bytesOut.get();
        msgPerSec = (m - lastMsgs) / dt;
        bytesInPerSec = (i - lastIn) / dt;
        bytesOutPerSec = (o - lastOut) / dt;
        lastMsgs = m; lastIn = i; lastOut = o; lastNanos = nowNanos;
    }

    String oneLineSummary(MessageRouter r) {
        return String.format(Locale.ROOT,
                "[STATS] connections=%d (peak %d) online=%d/%d pending=%d | msgs in=%d delivered=%d (%.1f msg/s) | traffic in=%.0f B/s out=%.0f B/s",
                activeConnections.get(), peakConnections.get(), r.onlineCount(), r.registeredCount(), r.pendingTotal(),
                messagesReceived.get(), messagesDelivered.get(), msgPerSec, bytesInPerSec, bytesOutPerSec);
    }

    String toJson(MessageRouter r) {
        StringBuilder names = new StringBuilder();
        for (String n : r.onlineNames()) {
            if (names.length() > 0) names.append(',');
            names.append('"').append(n).append('"');
        }
        StringBuilder errs = new StringBuilder();
        for (String e : lastErrors) {
            if (errs.length() > 0) errs.append(',');
            errs.append('"').append(e.replace("\\", "\\\\").replace("\"", "'")).append('"');
        }
        return String.format(Locale.ROOT,
                "{\"uptimeSeconds\":%d,\"activeConnections\":%d,\"peakConnections\":%d,\"totalConnections\":%d,"
                        + "\"tcpConnections\":%d,\"webSocketConnections\":%d,"
                        + "\"onlineUsers\":%d,\"registeredUsers\":%d,\"pendingMessages\":%d,"
                        + "\"messagesReceived\":%d,\"messagesDelivered\":%d,\"messagesPerSecond\":%.2f,"
                        + "\"bytesIn\":%d,\"bytesOut\":%d,\"bytesInPerSecond\":%.1f,\"bytesOutPerSecond\":%.1f,"
                        + "\"protocolErrors\":%d,\"online\":[%s],\"lastErrors\":[%s]}",
                (System.currentTimeMillis() - startTime) / 1000, activeConnections.get(), peakConnections.get(),
                totalConnections.get(), tcpConnections.get(), webSocketConnections.get(),
                r.onlineCount(), r.registeredCount(), r.pendingTotal(),
                messagesReceived.get(), messagesDelivered.get(), msgPerSec,
                bytesIn.get(), bytesOut.get(), bytesInPerSec, bytesOutPerSec,
                protocolErrors.get(), names, errs);
    }
}
