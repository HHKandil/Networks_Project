import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;

/**
 * Serves the phone chat page (index.html, app.js, ...) so no Python / extra web server is needed.
 * Only the five files of the web app are served (an allow-list). The old "python -m http.server"
 * served EVERY file in the folder, including chat.db (all password hashes) to anyone on the Wi-Fi.
 */
final class WebHttpServer {
    private static final Map<String, String> FILES = Map.of(
            "/", "index.html", "/index.html", "index.html",
            "/app.js", "app.js", "/real-server.js", "real-server.js",
            "/avatars.js", "avatars.js", "/style.css", "style.css");

    WebHttpServer(int port, Path root) throws IOException {
        HttpServer http = HttpServer.create(new InetSocketAddress(port), 0);
        http.createContext("/", ex -> {
            String file = FILES.get(ex.getRequestURI().getPath());
            if (file == null) { reply(ex, 404, "text/plain", "Not found".getBytes()); return; }
            Path p = root.resolve(file);
            if (!Files.exists(p)) { reply(ex, 404, "text/plain", ("Missing " + file).getBytes()); return; }
            String type = file.endsWith(".html") ? "text/html; charset=utf-8" : file.endsWith(".js") ? "text/javascript; charset=utf-8" : "text/css; charset=utf-8";
            reply(ex, 200, type, Files.readAllBytes(p));
        });
        http.setExecutor(java.util.concurrent.Executors.newCachedThreadPool());
        http.start();
    }

    private static void reply(HttpExchange ex, int code, String type, byte[] body) throws IOException {
        ex.getResponseHeaders().set("Content-Type", type);
        ex.getResponseHeaders().set("Cache-Control", "no-store");   // phones must always get the newest JS
        ex.sendResponseHeaders(code, body.length);
        try (OutputStream os = ex.getResponseBody()) { os.write(body); }
    }
}
