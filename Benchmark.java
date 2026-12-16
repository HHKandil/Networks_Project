import java.io.*;
import java.net.Socket;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.WebSocket;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Performance measurement tool for the report (latency, protocol comparison, scalability).
 *
 *   java -cp out;lib\sqlite-jdbc-3.41.2.2.jar Benchmark <server-ip> [messagesPerPair] [pairsList]
 *   example:  java -cp out;lib\sqlite-jdbc-3.41.2.2.jar Benchmark 192.168.1.23 50 1,5,20
 *
 * For every client count it creates N sender/receiver pairs, each sender sends messages one after the
 * other and waits until the receiver got it. Latency = time from "send" to "arrived at the receiver"
 * (sender and receiver run in this one program, so they share one clock).
 * It does this once over raw TCP (port 5000) and once over WebSocket (port 5001).
 *
 * Extra comparison for the additional feature (group chat):
 *   java -cp out;lib\sqlite-jdbc-3.41.2.2.jar Benchmark <server-ip> 50 group
 * measures a private message (1 sender -> 1 receiver) against a group message
 * (1 sender -> 2 receivers; latency = until BOTH members have it), over TCP and over WebSocket.
 *
 * IMPORTANT: it creates accounts named bench_*. Run it against a SEPARATE database so your demo
 * accounts are not polluted:   java -Dchat.db=bench.db -cp ... ChatServer     (then run this tool)
 */
public class Benchmark {
    interface Wire { void send(String line) throws IOException; void close(); }

    /** One logged-in client over either protocol. Incoming lines go to the queue. */
    static final class Client {
        final String name; final BlockingQueue<String> in = new LinkedBlockingQueue<>(); Wire wire;
        Client(String name) { this.name = name; }
        void send(String l) throws IOException { wire.send(l); }
        String await(String prefix, int ms) throws Exception {
            long end = System.currentTimeMillis() + ms;
            while (true) {
                String l = in.poll(Math.max(1, end - System.currentTimeMillis()), TimeUnit.MILLISECONDS);
                if (l == null) throw new TimeoutException("waiting for " + prefix);
                if (l.startsWith(prefix)) return l;
            }
        }
    }

    static Client connect(String host, boolean ws, String name) throws Exception {
        Client c = new Client(name);
        if (!ws) {
            Socket s = new Socket(host, 5000); s.setTcpNoDelay(true);
            BufferedReader r = new BufferedReader(new InputStreamReader(s.getInputStream(), StandardCharsets.UTF_8));
            PrintWriter w = new PrintWriter(new OutputStreamWriter(s.getOutputStream(), StandardCharsets.UTF_8), true);
            Thread t = new Thread(() -> { try { String l; while ((l = r.readLine()) != null) c.in.add(l); } catch (IOException ignored) { } });
            t.setDaemon(true); t.start();
            c.wire = new Wire() { public void send(String l) { w.print(l + "\n"); w.flush(); } public void close() { try { s.close(); } catch (IOException ignored) { } } };
        } else {
            StringBuilder part = new StringBuilder();
            WebSocket sock = HttpClient.newHttpClient().newWebSocketBuilder().buildAsync(URI.create("ws://" + host + ":5001"), new WebSocket.Listener() {
                public CompletionStage<?> onText(WebSocket w, CharSequence d, boolean last) {
                    part.append(d); if (last) { c.in.add(part.toString()); part.setLength(0); }
                    w.request(1); return null;
                }
                public void onOpen(WebSocket w) { w.request(1); }
            }).get(5, TimeUnit.SECONDS);
            c.wire = new Wire() { public void send(String l) { sock.sendText(l, true).join(); } public void close() { sock.sendClose(WebSocket.NORMAL_CLOSURE, "bye"); } };
        }
        c.await("WELCOME", 5000);
        return c;
    }

    static String b64(String s) { return Base64.getUrlEncoder().withoutPadding().encodeToString(s.getBytes(StandardCharsets.UTF_8)); }

    /** Registers (first run) or logs in. */
    static Client login(String host, boolean ws, String name) throws Exception {
        Client c = connect(host, ws, name);
        c.send("REGISTER " + name + " benchpass1 m");
        String r = c.await("OK LOGIN", 8000 ) ;
        c.in.clear();
        return c;
    }

    static final class Result { List<Double> ms = new ArrayList<>(); double seconds; int clients; }

    static Result run(String host, boolean ws, int pairs, int msgs) throws Exception {
        String tag = Long.toString(System.nanoTime() % 100000, 36);
        List<Client> senders = new ArrayList<>(), receivers = new ArrayList<>();
        for (int i = 0; i < pairs; i++) {
            senders.add(login(host, ws, "bench_s" + i + "_" + tag));
            receivers.add(login(host, ws, "bench_r" + i + "_" + tag));
        }
        Result res = new Result(); res.clients = pairs * 2;
        List<Double> all = Collections.synchronizedList(new ArrayList<>());
        ExecutorService ex = Executors.newFixedThreadPool(pairs);
        List<Future<?>> fs = new ArrayList<>();
        long t0 = System.nanoTime();
        for (int i = 0; i < pairs; i++) {
            final Client s = senders.get(i), r = receivers.get(i);
            fs.add(ex.submit(() -> {
                try {
                    for (int m = 0; m < msgs; m++) {
                        String text = "benchmark message number " + m;     // ~25 bytes of text
                        long a = System.nanoTime();
                        s.send("MSG id" + m + " " + r.name + " " + b64(text));
                        String got = r.await("MSG ", 5000);
                        all.add((System.nanoTime() - a) / 1e6);
                        r.send("ACK " + got.split(" ")[1]);
                        s.await("SENT", 5000);
                    }
                } catch (Exception e) { System.out.println("  [!] " + e); }
            }));
        }
        for (Future<?> f : fs) f.get();
        res.seconds = (System.nanoTime() - t0) / 1e9;
        ex.shutdown();
        for (Client c : senders) c.wire.close();
        for (Client c : receivers) c.wire.close();
        res.ms.addAll(all);
        return res;
    }

    /** Group chat: 1 sender, 2 members. Latency = time until the slower of the two members received the message. */
    static Result runGroup(String host, boolean ws, int msgs) throws Exception {
        String tag = Long.toString(System.nanoTime() % 100000, 36);
        Client s = login(host, ws, "bench_gs_" + tag), r1 = login(host, ws, "bench_g1_" + tag), r2 = login(host, ws, "bench_g2_" + tag);
        String group = "bg" + tag;
        s.send("GROUP " + b64(group) + " " + b64(r1.name + "," + r2.name));
        s.await("GROUP ", 5000);
        Result res = new Result(); res.clients = 3;
        long t0 = System.nanoTime();
        try {
            for (int m = 0; m < msgs; m++) {
                long a = System.nanoTime();
                s.send("MSG id" + m + " G:" + group + " " + b64("benchmark group message number " + m));
                String g1 = r1.await("MSG ", 5000), g2 = r2.await("MSG ", 5000);
                res.ms.add((System.nanoTime() - a) / 1e6);
                r1.send("ACK " + g1.split(" ")[1]); r2.send("ACK " + g2.split(" ")[1]);
                s.await("SENT", 5000);
            }
        } catch (Exception e) { System.out.println("  [!] " + e); }
        res.seconds = (System.nanoTime() - t0) / 1e9;
        s.wire.close(); r1.wire.close(); r2.wire.close();
        return res;
    }

    static void printRow(String label, Result r) {
        List<Double> v = new ArrayList<>(r.ms); Collections.sort(v);
        if (v.isEmpty()) { System.out.println(label + ": no results"); return; }
        double avg = v.stream().mapToDouble(Double::doubleValue).average().orElse(0);
        System.out.printf(Locale.ROOT, "%-26s %-7d %8.2f %8.2f %8.2f %8.2f %8.2f%n", label, v.size(), avg, v.get(v.size() / 2),
                v.get((int) Math.min(v.size() - 1, Math.ceil(v.size() * 0.95) - 1)), v.get(0), v.get(v.size() - 1));
    }

    static void groupComparison(String host, int msgs) throws Exception {
        System.out.println("Group vs private, " + msgs + " messages each (latency = until every recipient has it)");
        System.out.printf("%-26s %-7s %8s %8s %8s %8s %8s%n", "case", "msgs", "avg ms", "median", "p95", "min", "max");
        for (boolean ws : new boolean[]{false, true}) {
            String p = ws ? "WebSocket" : "TCP";
            printRow(p + " private (1 receiver)", run(host, ws, 1, msgs));
            printRow(p + " group (2 receivers)", runGroup(host, ws, msgs));
        }
    }

    public static void main(String[] args) throws Exception {
        if (args.length > 2 && args[2].equalsIgnoreCase("group")) { groupComparison(args.length > 0 ? args[0] : "localhost", args.length > 1 ? Integer.parseInt(args[1]) : 50); System.exit(0); }
        String host = args.length > 0 ? args[0] : "localhost";
        int msgs = args.length > 1 ? Integer.parseInt(args[1]) : 50;
        String[] pairList = (args.length > 2 ? args[2] : "1,5,20").split(",");
        System.out.println("Benchmark against " + host + ", " + msgs + " messages per sender, latency = send -> arrival at receiver");
        System.out.printf("%-10s %-8s %-7s %8s %8s %8s %8s %8s %10s%n", "protocol", "clients", "msgs", "avg ms", "median", "p95", "min", "max", "msgs/s");
        for (String p : pairList) {
            int pairs = Integer.parseInt(p.trim());
            for (boolean ws : new boolean[]{false, true}) {
                Result r = run(host, ws, pairs, msgs);
                List<Double> v = new ArrayList<>(r.ms); Collections.sort(v);
                if (v.isEmpty()) { System.out.println("no results"); continue; }
                double avg = v.stream().mapToDouble(Double::doubleValue).average().orElse(0);
                System.out.printf(Locale.ROOT, "%-10s %-8d %-7d %8.2f %8.2f %8.2f %8.2f %8.2f %10.1f%n", ws ? "WebSocket" : "TCP", r.clients, v.size(), avg,
                        v.get(v.size() / 2), v.get((int) Math.min(v.size() - 1, Math.ceil(v.size() * 0.95) - 1)), v.get(0), v.get(v.size() - 1), v.size() / r.seconds);
            }
        }
        System.exit(0);
    }
}
