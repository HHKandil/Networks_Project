/**
 * Transport abstraction. The rest of the server (routing, stats, protocol) never
 * cares whether a client is on a raw TCP socket or a WebSocket - it just reads and
 * sends one text message at a time. This is what lets us support two
 * application-layer protocols with one server core.
 */
interface Connection {
    /** Blocks until one complete message arrives. Returns null when the peer closed. */
    String readMessage() throws java.io.IOException;

    /** Sends one message. Thread-safe (several threads may send to the same client). */
    void send(String message) throws java.io.IOException;

    String remoteAddress();

    /** "TCP" or "WebSocket" - used for statistics. */
    String protocolName();

    void close();
}
