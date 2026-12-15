import java.io.*;
import java.net.Socket;

/**
 * Minimal console client for testing the server without a phone.
 *   java TestClient <server-ip> [port]
 * Type protocol lines (LOGIN alice / MSG m1 bob hello / LIST ...). Incoming "MSG" lines
 * are ACKed automatically, like a well-behaved client should.
 */
public class TestClient {
    public static void main(String[] args) throws IOException {
        String host = args.length > 0 ? args[0] : "localhost";
        int port = args.length > 1 ? Integer.parseInt(args[1]) : 5000;
        try (Socket socket = new Socket(host, port)) {
            BufferedReader in = new BufferedReader(new InputStreamReader(socket.getInputStream()));
            PrintWriter out = new PrintWriter(socket.getOutputStream(), true);

            Thread reader = new Thread(() -> {
                try {
                    String line;
                    while ((line = in.readLine()) != null) {
                        System.out.println("<< " + line);
                        if (line.startsWith("MSG ")) out.println("ACK " + line.split(" ")[1]);
                    }
                } catch (IOException ignored) { }
                System.out.println("(server closed the connection)");
            });
            reader.setDaemon(true);
            reader.start();

            // The server drops clients that are silent for 60 s, so keep the connection alive like the web page does.
            Thread pinger = new Thread(() -> {
                try { while (true) { Thread.sleep(15000); out.println("PING"); } } catch (InterruptedException ignored) { }
            });
            pinger.setDaemon(true);
            pinger.start();

            BufferedReader keyboard = new BufferedReader(new InputStreamReader(System.in));
            String typed;
            while ((typed = keyboard.readLine()) != null) out.println(typed);
        }
    }
}
