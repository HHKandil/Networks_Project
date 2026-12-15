import java.nio.charset.StandardCharsets;
import java.util.Arrays;

/**
 * Minimal QR Code generator (no external library needed).
 *
 * It only supports what we need: one text string encoded in "byte" mode, with error
 * correction level L (7 %) or M (15 %), versions 1-40. The server uses it to turn the
 * phone URL (e.g. http://192.168.1.23:8000) into a QR code that is shown on the dashboard
 * and in the terminal, so nobody has to type an IP address on a phone.
 *
 * How a QR code is built (the same steps as in the code below):
 *   1. text -> UTF-8 bytes -> bit stream (mode 0100 + length + data + padding)
 *   2. add Reed-Solomon error-correction bytes so a damaged code can still be read
 *   3. draw the fixed patterns (3 big corner squares, timing lines, alignment squares)
 *   4. place the data bits in a zig-zag, XOR a "mask" pattern, keep the mask with the best score
 */
final class QrCode {
    enum Ecc { LOW(1), MEDIUM(0); final int formatBits; Ecc(int f) { formatBits = f; } }

    // Error-correction bytes per block and number of blocks, indexed [ecc.ordinal()][version]
    private static final int[][] ECC_PER_BLOCK = {
        {-1, 7, 10, 15, 20, 26, 18, 20, 24, 30, 18, 20, 24, 26, 30, 22, 24, 28, 30, 28, 28, 28, 28, 30, 30, 26, 28, 30, 30, 30, 30, 30, 30, 30, 30, 30, 30, 30, 30, 30, 30}, // LOW
        {-1, 10, 16, 26, 18, 24, 16, 18, 22, 22, 26, 30, 22, 22, 24, 24, 28, 28, 26, 26, 26, 26, 28, 28, 28, 28, 28, 28, 28, 28, 28, 28, 28, 28, 28, 28, 28, 28, 28, 28, 28}, // MEDIUM
    };
    private static final int[][] NUM_BLOCKS = {
        {-1, 1, 1, 1, 1, 1, 2, 2, 2, 2, 4, 4, 4, 4, 4, 6, 6, 6, 6, 7, 8, 8, 9, 9, 10, 12, 12, 12, 13, 14, 15, 16, 17, 18, 19, 19, 20, 21, 22, 24, 25}, // LOW
        {-1, 1, 1, 1, 2, 2, 4, 4, 4, 5, 5, 5, 8, 9, 9, 10, 10, 11, 13, 14, 16, 17, 17, 18, 20, 21, 23, 25, 26, 28, 29, 31, 33, 35, 37, 38, 40, 43, 45, 47, 49}, // MEDIUM
    };

    final int version;
    final int size;
    private final boolean[][] modules;     // true = dark square
    private final boolean[][] isFunction;  // true = part of a fixed pattern (never masked)

    /** Encodes text. Throws IllegalArgumentException if it does not fit in version 40. */
    static QrCode encode(String text, Ecc ecc) {
        byte[] data = text.getBytes(StandardCharsets.UTF_8);
        int version, dataBits = 0;
        for (version = 1; ; version++) {
            if (version > 40) throw new IllegalArgumentException("Text too long for a QR code");
            int countBits = version <= 9 ? 8 : 16;
            dataBits = 4 + countBits + data.length * 8;
            if (dataBits <= numDataCodewords(version, ecc) * 8) break;
        }
        // 1. bit stream: mode (0100 = byte), length, data, terminator, padding bytes 0xEC / 0x11
        BitBuffer bb = new BitBuffer();
        bb.append(0x4, 4);
        bb.append(data.length, version <= 9 ? 8 : 16);
        for (byte b : data) bb.append(b & 0xFF, 8);
        int capacityBits = numDataCodewords(version, ecc) * 8;
        bb.append(0, Math.min(4, capacityBits - bb.length()));
        bb.append(0, (8 - bb.length() % 8) % 8);
        for (int pad = 0xEC; bb.length() < capacityBits; pad ^= 0xEC ^ 0x11) bb.append(pad, 8);
        byte[] dataCodewords = new byte[bb.length() / 8];
        for (int i = 0; i < bb.length(); i++) dataCodewords[i >>> 3] |= bb.get(i) << (7 - (i & 7));
        return new QrCode(version, ecc, dataCodewords);
    }

    private QrCode(int version, Ecc ecc, byte[] dataCodewords) {
        this.version = version;
        this.size = version * 4 + 17;
        modules = new boolean[size][size];
        isFunction = new boolean[size][size];
        drawFunctionPatterns();
        byte[] all = addEccAndInterleave(dataCodewords, ecc);
        drawCodewords(all);
        // try all 8 masks, keep the one with the lowest penalty (= easiest to scan)
        int bestMask = 0, bestPenalty = Integer.MAX_VALUE;
        for (int m = 0; m < 8; m++) {
            applyMask(m);
            drawFormatBits(ecc, m);
            int p = penalty();
            if (p < bestPenalty) { bestPenalty = p; bestMask = m; }
            applyMask(m); // XOR again = undo
        }
        applyMask(bestMask);
        drawFormatBits(ecc, bestMask);
    }

    boolean get(int x, int y) { return x >= 0 && x < size && y >= 0 && y < size && modules[y][x]; }

    // ------------------------------------------------------------------ output

    /** SVG image (white background, 4-module quiet zone). Scales to any size. */
    String toSvg() {
        int border = 4, dim = size + border * 2;
        StringBuilder sb = new StringBuilder();
        sb.append("<svg xmlns=\"http://www.w3.org/2000/svg\" viewBox=\"0 0 ").append(dim).append(' ').append(dim)
          .append("\" shape-rendering=\"crispEdges\"><rect width=\"100%\" height=\"100%\" fill=\"#fff\"/><path fill=\"#000\" d=\"");
        for (int y = 0; y < size; y++)
            for (int x = 0; x < size; x++)
                if (modules[y][x]) sb.append('M').append(x + border).append(',').append(y + border).append("h1v1h-1z");
        return sb.append("\"/></svg>").toString();
    }

    /**
     * QR for a terminal that understands ANSI colours (VS Code terminal, Windows Terminal,
     * macOS, Linux). Every module is two characters wide so it looks square.
     */
    String toAnsi() {
        int border = 2;
        String dark = "\u001B[40m  \u001B[0m", light = "\u001B[47m  \u001B[0m";
        StringBuilder sb = new StringBuilder();
        for (int y = -border; y < size + border; y++) {
            sb.append("  ");
            for (int x = -border; x < size + border; x++) sb.append(get(x, y) ? dark : light);
            sb.append('\n');
        }
        return sb.toString();
    }

    // ------------------------------------------------------------------ drawing

    private void setFunction(int x, int y, boolean dark) {
        modules[y][x] = dark;
        isFunction[y][x] = true;
    }

    private void drawFunctionPatterns() {
        for (int i = 0; i < size; i++) { setFunction(6, i, i % 2 == 0); setFunction(i, 6, i % 2 == 0); } // timing
        drawFinder(3, 3); drawFinder(size - 4, 3); drawFinder(3, size - 4);
        int[] pos = alignmentPositions();
        int n = pos.length;
        for (int i = 0; i < n; i++)
            for (int j = 0; j < n; j++)
                if (!((i == 0 && j == 0) || (i == 0 && j == n - 1) || (i == n - 1 && j == 0)))
                    drawAlignment(pos[i], pos[j]);
        drawFormatBits(Ecc.LOW, 0); // placeholder: reserves the format area
        drawVersion();
    }

    private void drawFinder(int cx, int cy) {
        for (int dy = -4; dy <= 4; dy++)
            for (int dx = -4; dx <= 4; dx++) {
                int dist = Math.max(Math.abs(dx), Math.abs(dy)), x = cx + dx, y = cy + dy;
                if (x >= 0 && x < size && y >= 0 && y < size) setFunction(x, y, dist != 2 && dist != 4);
            }
    }

    private void drawAlignment(int cx, int cy) {
        for (int dy = -2; dy <= 2; dy++)
            for (int dx = -2; dx <= 2; dx++) setFunction(cx + dx, cy + dy, Math.max(Math.abs(dx), Math.abs(dy)) != 1);
    }

    private int[] alignmentPositions() {
        if (version == 1) return new int[0];
        int num = version / 7 + 2;
        int step = version == 32 ? 26 : (version * 4 + num * 2 + 1) / (num * 2 - 2) * 2;
        int[] r = new int[num];
        r[0] = 6;
        for (int i = num - 1, pos = size - 7; i >= 1; i--, pos -= step) r[i] = pos;
        return r;
    }

    private void drawFormatBits(Ecc ecc, int mask) {
        int data = ecc.formatBits << 3 | mask, rem = data;
        for (int i = 0; i < 10; i++) rem = (rem << 1) ^ ((rem >>> 9) * 0x537);
        int bits = (data << 10 | rem) ^ 0x5412;
        for (int i = 0; i <= 5; i++) setFunction(8, i, bit(bits, i));
        setFunction(8, 7, bit(bits, 6));
        setFunction(8, 8, bit(bits, 7));
        setFunction(7, 8, bit(bits, 8));
        for (int i = 9; i < 15; i++) setFunction(14 - i, 8, bit(bits, i));
        for (int i = 0; i < 8; i++) setFunction(size - 1 - i, 8, bit(bits, i));
        for (int i = 8; i < 15; i++) setFunction(8, size - 15 + i, bit(bits, i));
        setFunction(8, size - 8, true); // the always-dark module
    }

    private void drawVersion() {
        if (version < 7) return;
        int rem = version;
        for (int i = 0; i < 12; i++) rem = (rem << 1) ^ ((rem >>> 11) * 0x1F25);
        int bits = version << 12 | rem;
        for (int i = 0; i < 18; i++) {
            boolean b = bit(bits, i);
            int a = size - 11 + i % 3, c = i / 3;
            setFunction(a, c, b);
            setFunction(c, a, b);
        }
    }

    private void drawCodewords(byte[] data) {
        int i = 0;
        for (int right = size - 1; right >= 1; right -= 2) {
            if (right == 6) right = 5;
            for (int vert = 0; vert < size; vert++)
                for (int j = 0; j < 2; j++) {
                    int x = right - j;
                    boolean upward = ((right + 1) & 2) == 0;
                    int y = upward ? size - 1 - vert : vert;
                    if (!isFunction[y][x] && i < data.length * 8) {
                        modules[y][x] = bit(data[i >>> 3], 7 - (i & 7));
                        i++;
                    }
                }
        }
    }

    private void applyMask(int m) {
        for (int y = 0; y < size; y++)
            for (int x = 0; x < size; x++) {
                boolean invert;
                switch (m) {
                    case 0: invert = (x + y) % 2 == 0; break;
                    case 1: invert = y % 2 == 0; break;
                    case 2: invert = x % 3 == 0; break;
                    case 3: invert = (x + y) % 3 == 0; break;
                    case 4: invert = (x / 3 + y / 2) % 2 == 0; break;
                    case 5: invert = x * y % 2 + x * y % 3 == 0; break;
                    case 6: invert = (x * y % 2 + x * y % 3) % 2 == 0; break;
                    default: invert = ((x + y) % 2 + x * y % 3) % 2 == 0; break;
                }
                if (invert && !isFunction[y][x]) modules[y][x] ^= true;
            }
    }

    /** Standard QR penalty score (lower = better): long runs, 2x2 blocks, finder-like patterns, balance. */
    private int penalty() {
        int result = 0;
        for (int pass = 0; pass < 2; pass++) { // rows, then columns
            for (int a = 0; a < size; a++) {
                int run = 1;
                StringBuilder line = new StringBuilder();
                for (int b = 0; b < size; b++) {
                    boolean cur = pass == 0 ? modules[a][b] : modules[b][a];
                    line.append(cur ? '1' : '0');
                    if (b > 0) {
                        boolean prev = pass == 0 ? modules[a][b - 1] : modules[b - 1][a];
                        if (cur == prev) { run++; if (run == 5) result += 3; else if (run > 5) result++; }
                        else run = 1;
                    }
                }
                String s = line.toString();
                for (int i = s.indexOf("10111010000"); i >= 0; i = s.indexOf("10111010000", i + 1)) result += 40;
                for (int i = s.indexOf("00001011101"); i >= 0; i = s.indexOf("00001011101", i + 1)) result += 40;
            }
        }
        for (int y = 0; y < size - 1; y++)
            for (int x = 0; x < size - 1; x++) {
                boolean c = modules[y][x];
                if (c == modules[y][x + 1] && c == modules[y + 1][x] && c == modules[y + 1][x + 1]) result += 3;
            }
        int dark = 0;
        for (boolean[] row : modules) for (boolean m : row) if (m) dark++;
        int total = size * size;
        int k = (Math.abs(dark * 20 - total * 10) + total - 1) / total - 1;
        return result + Math.max(k, 0) * 10;
    }

    // ------------------------------------------------------------------ error correction

    private static int numRawModules(int ver) {
        int r = (16 * ver + 128) * ver + 64;
        if (ver >= 2) {
            int num = ver / 7 + 2;
            r -= (25 * num - 10) * num - 55;
            if (ver >= 7) r -= 36;
        }
        return r;
    }

    private static int numDataCodewords(int ver, Ecc ecc) {
        return numRawModules(ver) / 8 - ECC_PER_BLOCK[ecc.ordinal()][ver] * NUM_BLOCKS[ecc.ordinal()][ver];
    }

    private static byte[] addEccAndInterleave(byte[] data, Ecc ecc) {
        // (version is recovered from the data length; every version has a unique data capacity per ecc)
        int ver = 1;
        while (numDataCodewords(ver, ecc) != data.length) ver++;
        int blocks = NUM_BLOCKS[ecc.ordinal()][ver], eccLen = ECC_PER_BLOCK[ecc.ordinal()][ver];
        int raw = numRawModules(ver) / 8, shortBlocks = blocks - raw % blocks, shortLen = raw / blocks;
        byte[][] out = new byte[blocks][];
        byte[] div = rsDivisor(eccLen);
        for (int i = 0, k = 0; i < blocks; i++) {
            byte[] dat = Arrays.copyOfRange(data, k, k + shortLen - eccLen + (i < shortBlocks ? 0 : 1));
            k += dat.length;
            byte[] ec = rsRemainder(dat, div);
            if (i < shortBlocks) dat = Arrays.copyOf(dat, dat.length + 1);
            byte[] block = Arrays.copyOf(dat, shortLen + 1);
            System.arraycopy(ec, 0, block, block.length - eccLen, eccLen);
            out[i] = block;
        }
        byte[] result = new byte[raw];
        for (int i = 0, r = 0; i < out[0].length; i++)
            for (int j = 0; j < blocks; j++)
                if (i != shortLen - eccLen || j >= shortBlocks) result[r++] = out[j][i];
        return result;
    }

    private static byte[] rsDivisor(int degree) {
        byte[] r = new byte[degree];
        r[degree - 1] = 1;
        int root = 1;
        for (int i = 0; i < degree; i++) {
            for (int j = 0; j < degree; j++) {
                r[j] = (byte) gfMul(r[j] & 0xFF, root);
                if (j + 1 < degree) r[j] ^= r[j + 1];
            }
            root = gfMul(root, 0x02);
        }
        return r;
    }

    private static byte[] rsRemainder(byte[] data, byte[] divisor) {
        byte[] r = new byte[divisor.length];
        for (byte b : data) {
            int factor = (b ^ r[0]) & 0xFF;
            System.arraycopy(r, 1, r, 0, r.length - 1);
            r[r.length - 1] = 0;
            for (int i = 0; i < r.length; i++) r[i] ^= gfMul(divisor[i] & 0xFF, factor);
        }
        return r;
    }

    /** Multiplication in GF(2^8) with the QR polynomial x^8+x^4+x^3+x^2+1 (0x11D). */
    private static int gfMul(int x, int y) {
        int z = 0;
        for (int i = 7; i >= 0; i--) {
            z = (z << 1) ^ ((z >>> 7) * 0x11D);
            z ^= ((y >>> i) & 1) * x;
        }
        return z;
    }

    private static boolean bit(int x, int i) { return ((x >>> i) & 1) != 0; }

    /** Growable list of bits. */
    private static final class BitBuffer {
        private boolean[] bits = new boolean[64];
        private int len;
        int length() { return len; }
        int get(int i) { return bits[i] ? 1 : 0; }
        void append(int value, int count) {
            for (int i = count - 1; i >= 0; i--) {
                if (len == bits.length) bits = Arrays.copyOf(bits, len * 2);
                bits[len++] = ((value >>> i) & 1) != 0;
            }
        }
    }
}
