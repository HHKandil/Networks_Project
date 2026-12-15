import java.net.*;
import java.util.*;

/**
 * Finds the laptop's IPv4 addresses on the local network and ranks them, so the QR code
 * and the printed links point at the address the phones can really reach.
 * (A laptop often has several: Wi-Fi, VirtualBox, WSL, Hyper-V, VPN... only one is right.)
 */
final class Lan {
    static final class Addr {
        final String ifName, ip; final int score;
        Addr(String ifName, String ip, int score) { this.ifName = ifName; this.ip = ip; this.score = score; }
    }

    static List<Addr> find() {
        List<Addr> list = new ArrayList<>();
        try {
            for (NetworkInterface ni : Collections.list(NetworkInterface.getNetworkInterfaces())) {
                if (!ni.isUp() || ni.isLoopback()) continue;
                for (InetAddress a : Collections.list(ni.getInetAddresses())) {
                    if (!(a instanceof Inet4Address) || !a.isSiteLocalAddress()) continue; // 10.x, 172.16-31.x, 192.168.x
                    String ip = a.getHostAddress(), name = ni.getDisplayName();
                    list.add(new Addr(name, ip, score(name.toLowerCase(Locale.ROOT), ip)));
                }
            }
        } catch (SocketException ignored) { }
        list.sort((x, y) -> y.score - x.score);
        return list;
    }

    private static int score(String name, String ip) {
        int s = 0;
        for (String bad : new String[]{"virtual", "vbox", "vmware", "vethernet", "hyper-v", "wsl", "docker", "vpn", "tap", "tun", "bluetooth", "pseudo", "npcap"})
            if (name.contains(bad)) s -= 50;
        if (ip.startsWith("192.168.56.") || ip.startsWith("192.168.99.")) s -= 50;   // VirtualBox / docker-machine host-only
        if (ip.startsWith("172.") && !name.contains("wi")) s -= 20;                    // typically WSL / Docker
        if (name.contains("wi-fi") || name.contains("wifi") || name.contains("wlan") || name.contains("wireless") || name.contains("wlp")) s += 30;
        if (ip.startsWith("192.168.137.")) s += 25;                                    // Windows "Mobile hotspot"
        if (name.contains("ethernet") || name.contains("eth") || name.contains("en0")) s += 5;
        if (ip.startsWith("192.168.")) s += 3;
        return s;
    }
}
