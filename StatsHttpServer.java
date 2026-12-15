import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.List;

/**
 * Monitoring dashboard (default http://localhost:8080).
 *   /          dashboard page: QR code for the phones + live metrics (refreshes every second)
 *   /stats     the metrics as JSON
 *   /info      the phone links (one per network adapter) as JSON
 *   /qr.svg?ip=192.168.1.23   QR code image that points to http://<ip>:<web port>
 */
final class StatsHttpServer {
    private final int webPort, tcpPort, wsPort, statsPort;

    private static final String PAGE = """
            <!doctype html><html><head><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1">
            <title>CSEN 503 Chat - Server Dashboard</title>
            <style>
            :root{--bg:#0b0618;--card:#1a1030;--line:#ffffff22;--acc:#8b5cf6;--mut:#ffffff99}
            *{box-sizing:border-box}body{margin:0;font-family:system-ui,Segoe UI,sans-serif;background:var(--bg);color:#fff;padding:20px}
            h1{margin:0 0 4px;font-size:22px}.sub{color:var(--mut);margin-bottom:18px}
            .grid{display:grid;gap:16px;grid-template-columns:repeat(auto-fit,minmax(300px,1fr))}
            .card{background:var(--card);border:1px solid var(--line);border-radius:14px;padding:16px}
            .card h2{margin:0 0 10px;font-size:15px;color:#cdb8ff;text-transform:uppercase;letter-spacing:.05em}
            .qr{text-align:center}.qr img{width:240px;height:240px;border-radius:10px;background:#fff}
            .url{font-size:20px;font-weight:700;color:#fff;word-break:break-all;margin:10px 0 2px;display:block}
            a{color:#b69cff}.small{color:var(--mut);font-size:13px}
            select{background:#0b0618;color:#fff;border:1px solid var(--line);border-radius:8px;padding:6px;width:100%;margin-top:8px}
            .kpis{display:grid;grid-template-columns:repeat(2,1fr);gap:10px}
            .kpi{background:#ffffff0d;border-radius:10px;padding:10px}.kpi b{display:block;font-size:26px}.kpi span{color:var(--mut);font-size:12px}
            table{width:100%;border-collapse:collapse}td{padding:5px 4px;border-bottom:1px solid var(--line);font-size:14px}td:first-child{color:var(--mut)}
            .pill{display:inline-block;background:#22c55e33;color:#86efac;border-radius:99px;padding:2px 10px;margin:2px;font-size:13px}
            .ok{color:#86efac}
            </style></head><body>
            <h1>CSEN 503 Chat - Server Dashboard</h1><div class="sub">Live metrics, refreshed every second</div>
            <div class="grid">
              <div class="card qr"><h2>1. Open the chat on your phone</h2>
                <img id="qr" alt="QR code"><span class="url" id="phoneUrl">...</span>
                <div class="small">Phone must be on the same Wi-Fi / hotspot as this laptop. Scan the QR code with the camera.</div>
                <select id="ifs" title="If the QR does not work, pick another network adapter"></select>
              </div>
              <div class="card"><h2>Links</h2><table id="links"></table></div>
              <div class="card"><h2>Live metrics</h2><div class="kpis" id="kpis"></div></div>
              <div class="card"><h2>Online users</h2><div id="online" class="small">nobody yet</div>
                <h2 style="margin-top:16px">Recent protocol errors</h2><div id="errs" class="small">none</div>
                <h2 style="margin-top:16px">All metrics</h2><table id="t"></table></div>
            </div>
            <script>
            const $=id=>document.getElementById(id);let info=null;
            function esc(s){return String(s).replace(/[&<>"']/g,c=>({'&':'&amp;','<':'&lt;','>':'&gt;','"':'&quot;',"'":'&#39;'}[c]));}
            function pick(i){const a=info.addresses[i];if(!a)return;
              $('qr').src='/qr.svg?ip='+encodeURIComponent(a.ip);$('phoneUrl').textContent=a.chatUrl;
              $('links').innerHTML=[['Chat page (phones)','<a href="'+a.chatUrl+'" target="_blank">'+a.chatUrl+'</a>'],
                ['Dashboard (this page)','<a href="'+a.statsUrl+'" target="_blank">'+a.statsUrl+'</a>'],
                ['WebSocket (Protocol B)',a.wsUrl],['Raw TCP (Protocol A)',a.ip+':'+info.tcpPort],
                ['Network adapter',esc(a.ifName)]].map(r=>'<tr><td>'+r[0]+'</td><td>'+r[1]+'</td></tr>').join('');}
            async function loadInfo(){info=await (await fetch('/info')).json();
              if(!info.addresses.length){$('phoneUrl').textContent='No Wi-Fi/LAN address found - connect to Wi-Fi';return;}
              $('ifs').innerHTML=info.addresses.map((a,i)=>'<option value="'+i+'">'+esc(a.ip)+'  ('+esc(a.ifName)+')</option>').join('');
              $('ifs').style.display=info.addresses.length>1?'block':'none';$('ifs').onchange=e=>pick(+e.target.value);pick(0);}
            async function tick(){try{const s=await (await fetch('/stats')).json();
              const k=[['activeConnections','Active connections'],['peakConnections','Peak connections'],['onlineUsers','Users online'],['registeredUsers','Registered users'],
                ['messagesPerSecond','Messages / s'],['messagesReceived','Messages received'],['bytesInPerSecond','Bytes in / s'],['bytesOutPerSecond','Bytes out / s'],
                ['pendingMessages','Waiting for offline users'],['protocolErrors','Protocol errors']];
              $('kpis').innerHTML=k.map(x=>'<div class="kpi"><b>'+Math.round(s[x[0]]*10)/10+'</b><span>'+x[1]+'</span></div>').join('');
              $('t').innerHTML=Object.entries(s).filter(e=>e[0]!='online'&&e[0]!='lastErrors').map(([k,v])=>'<tr><td>'+k+'</td><td>'+esc(v)+'</td></tr>').join('');
              $('errs').innerHTML=s.lastErrors.length?s.lastErrors.map(x=>'<div>'+esc(x)+'</div>').join(''):'none';
              $('online').innerHTML=s.online.length?s.online.map(n=>'<span class="pill">'+esc(n)+'</span>').join(''):'nobody yet';}catch(e){}}
            loadInfo();tick();setInterval(tick,1000);
            </script></body></html>
            """;

    StatsHttpServer(int statsPort, int webPort, int tcpPort, int wsPort, ServerStats stats, MessageRouter router) throws IOException {
        this.statsPort = statsPort; this.webPort = webPort; this.tcpPort = tcpPort; this.wsPort = wsPort;
        HttpServer http = HttpServer.create(new InetSocketAddress(statsPort), 0);
        http.createContext("/stats", ex -> reply(ex, "application/json", stats.toJson(router)));
        http.createContext("/info", ex -> reply(ex, "application/json", infoJson()));
        http.createContext("/qr.svg", ex -> {
            String ip = "localhost";
            String q = ex.getRequestURI().getRawQuery();
            if (q != null && q.startsWith("ip=")) ip = URLDecoder.decode(q.substring(3), StandardCharsets.UTF_8);
            if (!ip.matches("[0-9a-zA-Z.\\-]{1,60}")) ip = "localhost";   // never put arbitrary text in the QR
            reply(ex, "image/svg+xml", QrCode.encode("http://" + ip + ":" + webPort, QrCode.Ecc.MEDIUM).toSvg());
        });
        http.createContext("/", ex -> reply(ex, "text/html; charset=utf-8", PAGE));
        http.setExecutor(java.util.concurrent.Executors.newCachedThreadPool());
        http.start();
    }

    private String infoJson() {
        List<Lan.Addr> addrs = Lan.find();
        StringBuilder sb = new StringBuilder("{\"tcpPort\":" + tcpPort + ",\"wsPort\":" + wsPort + ",\"webPort\":" + webPort + ",\"addresses\":[");
        for (int i = 0; i < addrs.size(); i++) {
            Lan.Addr a = addrs.get(i);
            if (i > 0) sb.append(',');
            sb.append("{\"ip\":\"").append(a.ip).append("\",\"ifName\":\"").append(a.ifName.replace("\\", "\\\\").replace("\"", "'"))
              .append("\",\"chatUrl\":\"http://").append(a.ip).append(':').append(webPort)
              .append("\",\"statsUrl\":\"http://").append(a.ip).append(':').append(statsPort)
              .append("\",\"wsUrl\":\"ws://").append(a.ip).append(':').append(wsPort).append("\"}");
        }
        return sb.append("]}").toString();
    }

    private static void reply(HttpExchange ex, String type, String body) throws IOException {
        byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
        ex.getResponseHeaders().set("Content-Type", type);
        ex.getResponseHeaders().set("Cache-Control", "no-store");
        ex.getResponseHeaders().set("Access-Control-Allow-Origin", "*");
        ex.sendResponseHeaders(200, bytes.length);
        try (OutputStream os = ex.getResponseBody()) { os.write(bytes); }
    }
}
