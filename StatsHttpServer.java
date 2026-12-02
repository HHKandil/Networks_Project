import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;

/** Tiny built-in HTTP server: /stats returns JSON, / shows a live auto-refreshing dashboard. */
final class StatsHttpServer {
    private static final String PAGE = """
            <!doctype html><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1">
            <title>Chat server stats</title>
            <style>body{font-family:system-ui,sans-serif;margin:1.5rem;max-width:40rem}
            table{border-collapse:collapse;width:100%}td{padding:.35rem .6rem;border-bottom:1px solid #8884}
            td:first-child{color:#888}</style>
            <h2>Chat server - live statistics</h2><table id="t"></table>
            <script>
            async function tick(){
              try{
                const s = await (await fetch('/stats')).json();
                document.getElementById('t').innerHTML = Object.entries(s)
                  .map(([k,v]) => '<tr><td>'+k+'</td><td>'+(Array.isArray(v)?v.join(', '):v)+'</td></tr>').join('');
              }catch(e){}
            }
            tick(); setInterval(tick, 1000);
            </script>
            """;

    StatsHttpServer(int port, ServerStats stats, MessageRouter router) throws IOException {
        HttpServer http = HttpServer.create(new InetSocketAddress(port), 0);
        http.createContext("/stats", ex -> reply(ex, "application/json", stats.toJson(router)));
        http.createContext("/", ex -> reply(ex, "text/html; charset=utf-8", PAGE));
        http.start();
        System.out.println("Stats dashboard on port " + port);
    }

    private static void reply(HttpExchange ex, String type, String body) throws IOException {
        byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
        ex.getResponseHeaders().set("Content-Type", type);
        ex.getResponseHeaders().set("Access-Control-Allow-Origin", "*");
        ex.sendResponseHeaders(200, bytes.length);
        try (OutputStream os = ex.getResponseBody()) { os.write(bytes); }
    }
}
