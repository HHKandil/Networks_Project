import java.io.IOException;
import java.net.*;
import java.util.*;
import java.util.concurrent.*;

/**
 * Entry point. Opens two listening sockets (one per application-layer protocol) plus a
 * small HTTP page for live statistics, and hands every accepted socket to a pool thread.
 */
public class ChatServer {
    public static int PORT = 5000;          // raw TCP clients (custom line protocol)
    public static int WS_PORT = 5001;       // WebSocket clients (phone browsers)
    public static int STATS_PORT = 8080;    // http://<laptop-ip>:8080  -> live dashboard
    static final int IDLE_TIMEOUT_MS = 0;   // 0 = never time out. e.g. 90_000 if clients send PING every 30 s

    interface ConnectionFactory { Connection create(Socket s) throws IOException; }

    private static final ExecutorService pool = Executors.newCachedThreadPool(); // one thread per client, reused

    public static void main(String[] args) throws Exception {
        if (args.length > 0) PORT = Integer.parseInt(args[0]);
        if (args.length > 1) WS_PORT = Integer.parseInt(args[1]);
        if (args.length > 2) STATS_PORT = Integer.parseInt(args[2]);

        ServerStats stats = new ServerStats();
        database.Database database = new database.Database("chat.db");
        MessageRouter router = new MessageRouter(stats, database);

        System.out.println("Starting server on local network...");
        listen("TCP", PORT, TcpConnection::new, router, stats);
        listen("WebSocket", WS_PORT, WebSocketConnection::new, router, stats);
        new StatsHttpServer(STATS_PORT, stats, router);

        printAddresses();

        // sample rates every second, print a summary every 5 seconds
        ScheduledExecutorService timer = Executors.newSingleThreadScheduledExecutor(r -> {
            Thread t = new Thread(r, "stats-timer"); t.setDaemon(true); return t;
        });
        int[] tick = {0};
        timer.scheduleAtFixedRate(() -> {
            stats.sample();
            if (++tick[0] % 5 == 0) System.out.println(stats.oneLineSummary(router));
        }, 1, 1, TimeUnit.SECONDS);
    }

    /** Starts an acceptor thread: accept() in a loop, never doing slow work itself. */
    private static void listen(String name, int port, ConnectionFactory factory,
                               MessageRouter router, ServerStats stats) throws IOException {
        ServerSocket serverSocket = new ServerSocket(port);   // binds to all interfaces (0.0.0.0)
        Thread acceptor = new Thread(() -> {
            while (!serverSocket.isClosed()) {
                try {
                    Socket socket = serverSocket.accept();
                    pool.execute(() -> {
                        try {
                            if (IDLE_TIMEOUT_MS > 0) socket.setSoTimeout(IDLE_TIMEOUT_MS);
                            // factory runs here (not in the acceptor) so a slow WebSocket handshake can't block new clients
                            new ClientHandler(factory.create(socket), router, stats).run();
                        } catch (IOException e) {
                            try { socket.close(); } catch (IOException ignored) { }
                        }
                    });
                } catch (IOException e) {
                    System.out.println("[!] " + name + " accept failed: " + e.getMessage());
                }
            }
        }, name + "-acceptor");
        acceptor.start();
        System.out.println(name + " listening on port " + port);
    }

    /** InetAddress.getLocalHost() often returns 127.0.1.1; scan the real Wi-Fi/LAN interfaces instead. */
    private static void printAddresses() throws SocketException {
        System.out.println("Server is running. Connect your phone (same Wi-Fi) to one of:");
        boolean found = false;
        for (NetworkInterface ni : Collections.list(NetworkInterface.getNetworkInterfaces())) {
            if (!ni.isUp() || ni.isLoopback() || ni.isVirtual()) continue;
            for (InetAddress a : Collections.list(ni.getInetAddresses())) {
                if (a instanceof Inet4Address && a.isSiteLocalAddress()) {
                    found = true;
                    String ip = a.getHostAddress();
                    System.out.println("  [" + ni.getDisplayName() + "] " + ip
                            + "   TCP:" + PORT + "   WebSocket: ws://" + ip + ":" + WS_PORT
                            + "   Stats: http://" + ip + ":" + STATS_PORT);
                }
            }
        }
        if (!found) System.out.println("  (no LAN address found - are you connected to Wi-Fi?)");
    }
}
