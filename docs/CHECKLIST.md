# Run + demo checklist

## 0. One-time setup
- [ ] **JDK 17 or newer** installed. Check in the VS Code terminal: `javac -version` (must print a version; if "not recognized", install a JDK, not just a JRE, and restart VS Code).
- [ ] **Windows Firewall** (most common reason phones cannot connect): right-click `allow-firewall.bat` → *Run as administrator* (once). Or click **Allow access** when Windows asks about Java.
- [ ] Laptop and phones on the **same network**. Best: turn on the laptop's *Mobile hotspot* (Windows Settings → Network → Mobile hotspot) or use a phone hotspot. University Wi-Fi often blocks device-to-device traffic.
- [ ] Phones: mobile data OFF (otherwise some phones ignore the Wi-Fi).

## 1. Start the server (VS Code: Terminal → New Terminal)
```
cd path\to\Networks_Project
.\run-server.bat
```
That compiles and starts everything. (macOS/Linux: `./run-server.sh`.) Manual equivalent:
```
javac -encoding UTF-8 -cp "lib\sqlite-jdbc-3.41.2.2.jar" -d out ChatServer.java ClientHandler.java Connection.java Message.java MessageRouter.java ServerStats.java StatsHttpServer.java WebHttpServer.java Lan.java QrCode.java TcpConnection.java WebSocketConnection.java TestClient.java Benchmark.java server\database\Database.java server\database\StoredMessage.java
java -cp "out;lib\sqlite-jdbc-3.41.2.2.jar" ChatServer
```
Stop with **Ctrl+C**. If it says a port is in use, the server is already running somewhere: close that terminal or run `taskkill /F /IM java.exe`.

## 2. What you should see
- [ ] Terminal prints `CHAT SERVER IS RUNNING`, the phone link, and (in the VS Code terminal) a **QR code made of black/white blocks**.
- [ ] Your browser opens the **dashboard with a big QR code** automatically → `http://localhost:8080`.
- [ ] If the QR/link has the wrong IP (e.g. 192.168.56.x or 172.x): use the drop-down under the QR on the dashboard, or one of the "other adapters" links in the terminal. The right one is your Wi-Fi/hotspot address.

## 3. Links
| What | Link |
|---|---|
| Dashboard + QR (laptop) | `http://localhost:8080` |
| Chat page (phones) | `http://<laptop-IP>:8000` (= what the QR contains) |
| Metrics as JSON | `http://<laptop-IP>:8080/stats` |
| Protocol A (raw TCP) | `<laptop-IP>:5000` — test with `java -cp "out;lib\sqlite-jdbc-3.41.2.2.jar" TestClient <laptop-IP>` |
| Protocol B (WebSocket) | `ws://<laptop-IP>:5001` (used automatically by the web page) |

Find the IP yourself if needed: `ipconfig` → "Wireless LAN adapter Wi-Fi" → IPv4 Address.

## 4. If a phone cannot open the page
- [ ] On the **laptop** open `http://<laptop-IP>:8000` — works? If not, the server is not running.
- [ ] Works on the laptop but not on the phone → firewall (section 0) or the phone is on another network / client isolation → use a hotspot.
- [ ] Page opens on the phone but stays "Reconnecting…" → port 5001 blocked by the firewall (run `allow-firewall.bat`).

## 5. Demo tests for the TA (do them once before the real slot)
- [ ] 4 phones connect; dashboard shows **4 active connections**.
- [ ] Register 4 accounts; wrong password is rejected.
- [ ] A→B and B→A messages arrive instantly; each user sees a separate chat log.
- [ ] Message with Arabic + emoji + a real line break (Enter in the box) arrives exactly.
- [ ] Phone B airplane mode → A sends → B comes back → message appears **without refresh** (phone offline detection takes up to 60 s on the dashboard; messages are delivered anyway).
- [ ] Message sent exactly once (no duplicates after reconnect).
- [ ] Close one phone's browser tab → other phones keep working.
- [ ] Create a group with 3+ members; everyone receives; a non-member does not.
- [ ] **Restart the server** (Ctrl+C, run again): accounts, groups and history are still there.
- [ ] Log in with the same account on a 2nd device → full history shown (the first device is signed out).
- [ ] Dashboard numbers move while chatting (messages/s, bytes/s).
- [ ] Protocol A demo: `TestClient` over TCP (`REGISTER`/`LOGIN`, `MSG`) talking to a phone.

## 6. Deliverables
- [ ] GitHub repo: all 4 members have meaningful commits (don't commit `out/`, `chat.db` — already in `.gitignore`).
- [ ] 3-page PDF = print of `README.md` (fill the performance table first, check ≤ 3 pages, font 11–12). Upload to the repo + **print a copy for the TA**.
- [ ] Everyone can explain the code (oral defense, 1 minute each). Read `docs/STATUS.md` for the known limits.
- [ ] Book the TA slot (Week 11/12); arrive early, server already running.

## 7. Performance numbers for the report (3 metrics)
Use a **separate database** so benchmark accounts don't appear in your demo:
```
java -Dchat.db=bench.db -cp "out;lib\sqlite-jdbc-3.41.2.2.jar" ChatServer          (terminal 1, stop the normal server first)
java -cp "out;lib\sqlite-jdbc-3.41.2.2.jar" Benchmark <laptop-IP> 50 1,5,20        (terminal 2)
```
Run it from a **second computer on the Wi-Fi** (so traffic really crosses the Wi-Fi), once near the router and once far away if you want the "distance" metric. Copy the table into README §6.
