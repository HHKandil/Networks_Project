import java.io.*;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Base64;

/**
 * Protocol 2: WebSocket (RFC 6455) - needed because a phone's browser cannot open a raw TCP
 * socket. Implemented by hand on top of a TCP socket (handshake + frame parsing), so we
 * still "build sockets" ourselves. Each WebSocket text frame carries exactly one message
 * of the same text protocol used by TcpConnection.
 */
final class WebSocketConnection implements Connection {
    private static final String GUID = "258EAFA5-E914-47DA-95CA-C5AB0DC85B11";
    private static final int MAX_PAYLOAD = 1 << 20; // 1 MB safety limit

    private final Socket socket;
    private final InputStream in;
    private final OutputStream out;

    WebSocketConnection(Socket socket) throws IOException {
        this.socket = socket;
        socket.setTcpNoDelay(true);
        socket.setKeepAlive(true);
        this.in = new BufferedInputStream(socket.getInputStream());
        this.out = new BufferedOutputStream(socket.getOutputStream());
        handshake();
    }

    // ---------- HTTP upgrade handshake ----------
    private void handshake() throws IOException {
        readHttpLine(); // request line, e.g. "GET / HTTP/1.1"
        String key = null, line;
        while (!(line = readHttpLine()).isEmpty()) {
            int colon = line.indexOf(':');
            if (colon > 0 && line.substring(0, colon).trim().equalsIgnoreCase("Sec-WebSocket-Key")) {
                key = line.substring(colon + 1).trim();
            }
        }
        if (key == null) {
            byte[] body = "This port speaks WebSocket only.".getBytes(StandardCharsets.UTF_8);
            out.write(("HTTP/1.1 400 Bad Request\r\nContent-Length: " + body.length + "\r\n\r\n")
                    .getBytes(StandardCharsets.ISO_8859_1));
            out.write(body);
            out.flush();
            throw new IOException("Not a WebSocket handshake");
        }
        String accept;
        try {
            byte[] sha1 = MessageDigest.getInstance("SHA-1").digest((key + GUID).getBytes(StandardCharsets.ISO_8859_1));
            accept = Base64.getEncoder().encodeToString(sha1);
        } catch (java.security.NoSuchAlgorithmException e) {
            throw new IOException(e);
        }
        String response = "HTTP/1.1 101 Switching Protocols\r\n"
                + "Upgrade: websocket\r\n"
                + "Connection: Upgrade\r\n"
                + "Sec-WebSocket-Accept: " + accept + "\r\n\r\n";
        out.write(response.getBytes(StandardCharsets.ISO_8859_1));
        out.flush();
    }

    private String readHttpLine() throws IOException {
        StringBuilder sb = new StringBuilder();
        int c;
        while ((c = in.read()) != -1 && c != '\n') {
            if (c != '\r') sb.append((char) c);
            if (sb.length() > 8192) throw new IOException("HTTP header too long");
        }
        if (c == -1) throw new EOFException("Closed during handshake");
        return sb.toString();
    }

    // ---------- frame reading ----------
    private int readByte() throws IOException {
        int b = in.read();
        if (b < 0) throw new EOFException();
        return b;
    }

    @Override public String readMessage() throws IOException {
        ByteArrayOutputStream fragments = new ByteArrayOutputStream();
        try {
            while (true) {
                int b0 = readByte(), b1 = readByte();
                boolean fin = (b0 & 0x80) != 0;
                int opcode = b0 & 0x0F;
                boolean masked = (b1 & 0x80) != 0;      // frames from browsers are always masked
                long len = b1 & 0x7F;
                if (len == 126) len = (readByte() << 8) | readByte();
                else if (len == 127) { len = 0; for (int i = 0; i < 8; i++) len = (len << 8) | readByte(); }
                if (len > MAX_PAYLOAD) throw new IOException("Frame too large");

                byte[] mask = new byte[4];
                if (masked) for (int i = 0; i < 4; i++) mask[i] = (byte) readByte();
                byte[] data = new byte[(int) len];
                for (int i = 0; i < len; i++) {
                    data[i] = (byte) readByte();
                    if (masked) data[i] ^= mask[i % 4];
                }

                switch (opcode) {
                    case 0x8:  // close
                        try { sendFrame(0x8, new byte[0]); } catch (IOException ignored) { }
                        return null;
                    case 0x9:  // ping -> pong
                        sendFrame(0xA, data);
                        break;
                    case 0x1:  // text
                    case 0x0:  // continuation
                        fragments.write(data);
                        if (fin) return fragments.toString(StandardCharsets.UTF_8);
                        break;
                    default:   // pong / binary: ignore
                        break;
                }
            }
        } catch (EOFException e) {
            return null; // peer vanished
        }
    }

    // ---------- frame writing (server frames are never masked) ----------
    private void sendFrame(int opcode, byte[] payload) throws IOException {
        synchronized (out) {
            out.write(0x80 | opcode);
            if (payload.length < 126) {
                out.write(payload.length);
            } else if (payload.length < 65536) {
                out.write(126);
                out.write(payload.length >> 8);
                out.write(payload.length & 0xFF);
            } else {
                out.write(127);
                for (int i = 7; i >= 0; i--) out.write((int) (((long) payload.length >> (8 * i)) & 0xFF));
            }
            out.write(payload);
            out.flush();
        }
    }

    @Override public void send(String message) throws IOException {
        sendFrame(0x1, message.getBytes(StandardCharsets.UTF_8));
    }

    @Override public String remoteAddress() { return String.valueOf(socket.getRemoteSocketAddress()); }
    @Override public String protocolName() { return "WebSocket"; }

    @Override public void close() {
        try { socket.close(); } catch (IOException ignored) { }
    }
}
