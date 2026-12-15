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
    public static int STATS_PORT = 8080;    // http://<laptop-ip>:8080  -> live dashboard + QR code
    public static int WEB_PORT = 8000;      // http://<laptop-ip>:8000  -> the chat page the phones open
    // A client that sends nothing for this long is treated as gone (the web page sends PING every 15 s).
    // This is how a phone that silently lost Wi-Fi / airplane mode shows up as "offline".
    static final int IDLE_TIMEOUT_MS = 60_000;

    interface ConnectionFactory { Connection create(Socket s) throws IOException; }

    private static final ExecutorService pool = Executors.newCachedThreadPool(); // one thread per client, reused

    /** Project folder = where index.html lives (works whether you start from the project folder or from out/). */
    static java.nio.file.Path findRoot() {
        java.nio.file.Path cwd = java.nio.file.Path.of("").toAbsolutePath();
        if (java.nio.file.Files.exists(cwd.resolve("index.html"))) return cwd;
        try {
            java.nio.file.Path code = java.nio.file.Path.of(ChatServer.class.getProtectionDomain().getCodeSource().getLocation().toURI());
            for (java.nio.file.Path p = code; p != null; p = p.getParent())
                if (java.nio.file.Files.exists(p.resolve("index.html"))) return p;
        } catch (Exception ignored) { }
        return cwd;
    }

    /** Usage: java ChatServer [tcpPort] [wsPort] [statsPort] [webPort]    (-Dchat.db=other.db to use another database) */
    public static void main(String[] args) throws Exception {
        if (args.length > 0) PORT = Integer.parseInt(args[0]);
        if (args.length > 1) WS_PORT = Integer.parseInt(args[1]);
        if (args.length > 2) STATS_PORT = Integer.parseInt(args[2]);
        if (args.length > 3) WEB_PORT = Integer.parseInt(args[3]);

        java.nio.file.Path root = findRoot();
        if (!java.nio.file.Files.exists(root.resolve("index.html")))
            System.out.println("[!] index.html not found - start the server from the project folder, or phones will see 'Missing index.html'.");
        ServerStats stats = new ServerStats();
        String dbFile = root.resolve(System.getProperty("chat.db", "chat.db")).toString();
        database.Database database = new database.Database(dbFile);
        MessageRouter router = new MessageRouter(stats, database);

        System.out.println("Starting server on local network...  (database: " + dbFile + ")");
        try {
            listen("TCP", PORT, TcpConnection::new, router, stats);
            listen("WebSocket", WS_PORT, WebSocketConnection::new, router, stats);
            new StatsHttpServer(STATS_PORT, WEB_PORT, PORT, WS_PORT, stats, router);
            new WebHttpServer(WEB_PORT, root);
        } catch (java.net.BindException e) {
            System.out.println();
            System.out.println("[ERROR] A port is already in use: " + e.getMessage());
            System.out.println("        The server is probably already running in another window/terminal.");
            System.out.println("        Close it (Ctrl+C there), or on Windows run:  taskkill /F /IM java.exe   then start again.");
            System.exit(1);
        }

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

    /** Prints the links, a QR code (when the terminal supports colours) and opens the dashboard in the browser. */
    private static void printAddresses() {
        java.util.List<Lan.Addr> addrs = Lan.find();
        String line = "=".repeat(66);
        System.out.println();
        System.out.println(line);
        System.out.println("  CHAT SERVER IS RUNNING");
        System.out.println(line);
        System.out.println("  DASHBOARD + QR CODE (open on this laptop):  http://localhost:" + STATS_PORT);
        if (addrs.isEmpty()) {
            System.out.println("  PHONES: no Wi-Fi/LAN address found - connect the laptop to Wi-Fi / start the hotspot first.");
        } else {
            String best = "http://" + addrs.get(0).ip + ":" + WEB_PORT;
            System.out.println("  PHONES open (same Wi-Fi):                    " + best);
            if (addrs.size() > 1) {
                System.out.println("  (other adapters, use one of these if the first does not work:)");
                for (int i = 1; i < addrs.size(); i++)
                    System.out.println("     http://" + addrs.get(i).ip + ":" + WEB_PORT + "   [" + addrs.get(i).ifName + "]");
            }
            System.out.println("  Raw TCP client (Protocol A):  " + addrs.get(0).ip + ":" + PORT + "     WebSocket (Protocol B): ws://" + addrs.get(0).ip + ":" + WS_PORT);
            if (ansiSupported()) {
                System.out.println();
                System.out.println("  Scan with the phone camera:");
                System.out.print(QrCode.encode(best, QrCode.Ecc.MEDIUM).toAnsi());
            } else {
                System.out.println("  (QR code: see the dashboard page above - this terminal cannot draw it)");
            }
        }
        System.out.println(line);
        System.out.println("  Stop the server with Ctrl+C.");
        System.out.println();
        openBrowser("http://localhost:" + STATS_PORT);
    }

    private static boolean ansiSupported() {
        if ("false".equals(System.getProperty("chat.qr"))) return false;
        if (!System.getProperty("os.name", "").toLowerCase().contains("win")) return true;
        return System.getenv("WT_SESSION") != null || "vscode".equals(System.getenv("TERM_PROGRAM")) || System.getenv("ANSICON") != null;
    }

    private static void openBrowser(String url) {
        if ("false".equals(System.getProperty("chat.openBrowser"))) return;
        try {
            if (!java.awt.GraphicsEnvironment.isHeadless() && java.awt.Desktop.isDesktopSupported()
                    && java.awt.Desktop.getDesktop().isSupported(java.awt.Desktop.Action.BROWSE))
                java.awt.Desktop.getDesktop().browse(java.net.URI.create(url));
        } catch (Exception ignored) { }
    }
}
