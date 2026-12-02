import java.io.*;
import java.net.Socket;
import java.nio.charset.StandardCharsets;

/** Protocol 1: custom text protocol over a raw TCP socket. One message = one line ('\n'). */
final class TcpConnection implements Connection {
    private final Socket socket;
    private final BufferedReader in;
    private final BufferedWriter out;

    TcpConnection(Socket socket) throws IOException {
        this.socket = socket;
        socket.setTcpNoDelay(true);   // send small chat messages immediately (no Nagle delay)
        socket.setKeepAlive(true);
        in = new BufferedReader(new InputStreamReader(socket.getInputStream(), StandardCharsets.UTF_8));
        out = new BufferedWriter(new OutputStreamWriter(socket.getOutputStream(), StandardCharsets.UTF_8));
    }

    @Override public String readMessage() throws IOException {
        return in.readLine();
    }

    @Override public void send(String message) throws IOException {
        synchronized (out) {          // one writer at a time per client
            out.write(message);
            out.write('\n');
            out.flush();
        }
    }

    @Override public String remoteAddress() { return String.valueOf(socket.getRemoteSocketAddress()); }
    @Override public String protocolName() { return "TCP"; }

    @Override public void close() {
        try { socket.close(); } catch (IOException ignored) { }
    }
}
