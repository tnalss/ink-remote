package com.reoitapp.inkremote;

import android.graphics.Bitmap;
import android.graphics.Color;

import java.io.ByteArrayOutputStream;
import java.nio.charset.Charset;

/**
 * Pure Java QR Code encoder (Byte mode, Error Correction Level L, Versions 1..4).
 */
public final class QrCodeGenerator {

    private static final int[] VERSION_TOTAL_CW = {0, 26, 44, 70, 100};
    private static final int[] VERSION_DATA_CW  = {0, 19, 34, 55, 80};
    private static final int[] VERSION_EC_CW    = {0, 7, 10, 15, 20};
    private static final int[] VERSION_MAX_BYTES = {0, 17, 32, 53, 78};
    private static final int[] ALIGN_POS        = {0, -1, 18, 22, 26};

    private static final int[] GF_EXP = new int[512];
    private static final int[] GF_LOG = new int[256];

    static {
        int x = 1;
        for (int i = 0; i < 255; i++) {
            GF_EXP[i] = x;
            GF_LOG[x] = i;
            x <<= 1;
            if ((x & 0x100) != 0) {
                x ^= 0x11D;
            }
        }
        for (int i = 255; i < 512; i++) {
            GF_EXP[i] = GF_EXP[i - 255];
        }
    }

    private QrCodeGenerator() {
    }

    public static Bitmap renderBitmap(String text, int targetPx) {
        boolean[][] modules = encode(text);
        int n = modules.length;
        int quiet = 4;
        int full = n + quiet * 2;
        int scale = Math.max(1, targetPx / full);
        int imgPx = full * scale;

        int[] pixels = new int[imgPx * imgPx];
        for (int i = 0; i < pixels.length; i++) {
            pixels[i] = Color.WHITE;
        }
        for (int y = 0; y < n; y++) {
            int py0 = (y + quiet) * scale;
            for (int x = 0; x < n; x++) {
                if (!modules[y][x]) {
                    continue;
                }
                int px0 = (x + quiet) * scale;
                for (int dy = 0; dy < scale; dy++) {
                    int rowOffset = (py0 + dy) * imgPx + px0;
                    for (int dx = 0; dx < scale; dx++) {
                        pixels[rowOffset + dx] = Color.BLACK;
                    }
                }
            }
        }
        Bitmap bmp = Bitmap.createBitmap(imgPx, imgPx, Bitmap.Config.ARGB_8888);
        bmp.setPixels(pixels, 0, imgPx, 0, 0, imgPx, imgPx);
        return bmp;
    }

    public static boolean[][] encode(String text) {
        byte[] raw = text.getBytes(Charset.forName("UTF-8"));
        int version = 0;
        for (int v = 1; v <= 4; v++) {
            if (raw.length <= VERSION_MAX_BYTES[v]) {
                version = v;
                break;
            }
        }
        if (version == 0) {
            throw new IllegalArgumentException("QR text too long (" + raw.length + " bytes, max 78)");
        }

        int dataCwCount = VERSION_DATA_CW[version];
        int ecCwCount = VERSION_EC_CW[version];
        int totalCwCount = VERSION_TOTAL_CW[version];

        BitBuffer bits = new BitBuffer();
        bits.appendBits(0x4, 4);
        bits.appendBits(raw.length, 8);
        for (byte b : raw) {
            bits.appendBits(b & 0xFF, 8);
        }
        int dataCapBits = dataCwCount * 8;
        int termLen = Math.min(4, dataCapBits - bits.length);
        bits.appendBits(0, termLen);
        while ((bits.length & 7) != 0) {
            bits.appendBits(0, 1);
        }
        byte[] dataBytes = bits.toByteArray(dataCwCount);
        int curBytes = bits.length / 8;
        boolean alt = true;
        while (curBytes < dataCwCount) {
            dataBytes[curBytes++] = (byte) (alt ? 0xEC : 0x11);
            alt = !alt;
        }

        byte[] ecBytes = computeReedSolomon(dataBytes, ecCwCount);
        byte[] allCodewords = new byte[totalCwCount];
        System.arraycopy(dataBytes, 0, allCodewords, 0, dataCwCount);
        System.arraycopy(ecBytes, 0, allCodewords, dataCwCount, ecCwCount);

        int size = 17 + 4 * version;
        boolean[][] isFunc = new boolean[size][size];
        boolean[][] base = new boolean[size][size];

        drawFinderWithSep(base, isFunc, 0, 0, size);
        drawFinderWithSep(base, isFunc, size - 7, 0, size);
        drawFinderWithSep(base, isFunc, 0, size - 7, size);

        if (ALIGN_POS[version] > 0) {
            drawAlignment(base, isFunc, ALIGN_POS[version], ALIGN_POS[version]);
        }

        for (int i = 8; i < size - 8; i++) {
            boolean dark = (i % 2 == 0);
            base[6][i] = dark;
            isFunc[6][i] = true;
            base[i][6] = dark;
            isFunc[i][6] = true;
        }

        base[size - 8][8] = true;
        isFunc[size - 8][8] = true;

        for (int i = 0; i <= 8; i++) {
            isFunc[8][i] = true;
            isFunc[i][8] = true;
        }
        for (int i = size - 8; i < size; i++) {
            isFunc[8][i] = true;
        }
        for (int i = size - 7; i < size; i++) {
            isFunc[i][8] = true;
        }

        placeDataBits(base, isFunc, allCodewords, size);

        int bestPenalty = Integer.MAX_VALUE;
        boolean[][] bestMatrix = null;

        for (int mask = 0; mask < 8; mask++) {
            boolean[][] cand = applyMask(base, isFunc, mask, size);
            embedFormatInfo(cand, mask, size);
            int penalty = calcPenalty(cand, size);
            if (penalty < bestPenalty) {
                bestPenalty = penalty;
                bestMatrix = cand;
            }
        }
        return bestMatrix != null ? bestMatrix : base;
    }

    private static void drawFinderWithSep(boolean[][] m, boolean[][] f, int x0, int y0, int size) {
        for (int dy = -1; dy <= 7; dy++) {
            int y = y0 + dy;
            if (y < 0 || y >= size) continue;
            for (int dx = -1; dx <= 7; dx++) {
                int x = x0 + dx;
                if (x < 0 || x >= size) continue;
                boolean dark = false;
                if (dx >= 0 && dx <= 6 && dy >= 0 && dy <= 6) {
                    int dist = Math.max(Math.abs(dx - 3), Math.abs(dy - 3));
                    dark = (dist != 2);
                }
                m[y][x] = dark;
                f[y][x] = true;
            }
        }
    }

    private static void drawAlignment(boolean[][] m, boolean[][] f, int cx, int cy) {
        for (int dy = -2; dy <= 2; dy++) {
            for (int dx = -2; dx <= 2; dx++) {
                int dist = Math.max(Math.abs(dx), Math.abs(dy));
                m[cy + dy][cx + dx] = (dist != 1);
                f[cy + dy][cx + dx] = true;
            }
        }
    }

    private static void placeDataBits(boolean[][] m, boolean[][] f, byte[] codewords, int size) {
        int totalBits = codewords.length * 8;
        int bitIdx = 0;
        boolean upward = true;
        for (int right = size - 1; right >= 1; right -= 2) {
            if (right == 6) {
                right = 5;
            }
            for (int step = 0; step < size; step++) {
                int y = upward ? (size - 1 - step) : step;
                for (int c = 0; c < 2; c++) {
                    int x = right - c;
                    if (f[y][x]) {
                        continue;
                    }
                    boolean bit = false;
                    if (bitIdx < totalBits) {
                        int bytePos = bitIdx >>> 3;
                        int bitInByte = 7 - (bitIdx & 7);
                        bit = (((codewords[bytePos] & 0xFF) >>> bitInByte) & 1) != 0;
                        bitIdx++;
                    }
                    m[y][x] = bit;
                }
            }
            upward = !upward;
        }
    }

    private static boolean[][] applyMask(boolean[][] base, boolean[][] isFunc, int mask, int size) {
        boolean[][] out = new boolean[size][size];
        for (int y = 0; y < size; y++) {
            for (int x = 0; x < size; x++) {
                boolean invert = false;
                if (!isFunc[y][x]) {
                    switch (mask) {
                        case 0: invert = ((x + y) & 1) == 0; break;
                        case 1: invert = (y & 1) == 0; break;
                        case 2: invert = (x % 3) == 0; break;
                        case 3: invert = ((x + y) % 3) == 0; break;
                        case 4: invert = (((y / 2) + (x / 3)) & 1) == 0; break;
                        case 5: invert = ((x * y) % 2 + (x * y) % 3) == 0; break;
                        case 6: invert = (((x * y) % 2 + (x * y) % 3) & 1) == 0; break;
                        case 7: invert = ((((x + y) & 1) + (x * y) % 3) & 1) == 0; break;
                        default: break;
                    }
                }
                out[y][x] = base[y][x] ^ invert;
            }
        }
        return out;
    }

    private static void embedFormatInfo(boolean[][] m, int mask, int size) {
        int data = (1 << 3) | (mask & 7);
        int rem = data;
        for (int i = 0; i < 10; i++) {
            rem = (rem << 1) ^ (((rem >>> 9) & 1) * 0x537);
        }
        int formatBits = ((data << 10) | rem) ^ 0x5412;

        for (int i = 0; i <= 5; i++) {
            m[i][8] = ((formatBits >>> i) & 1) != 0;
        }
        m[7][8] = ((formatBits >>> 6) & 1) != 0;
        m[8][8] = ((formatBits >>> 7) & 1) != 0;
        m[8][7] = ((formatBits >>> 8) & 1) != 0;
        for (int i = 9; i < 15; i++) {
            m[8][14 - i] = ((formatBits >>> i) & 1) != 0;
        }

        for (int i = 0; i < 8; i++) {
            m[8][size - 1 - i] = ((formatBits >>> i) & 1) != 0;
        }
        for (int i = 8; i < 15; i++) {
            m[size - 15 + i][8] = ((formatBits >>> i) & 1) != 0;
        }
    }

    private static int calcPenalty(boolean[][] m, int size) {
        int penalty = 0;
        for (int y = 0; y < size; y++) {
            boolean prev = m[y][0];
            int run = 1;
            for (int x = 1; x < size; x++) {
                if (m[y][x] == prev) {
                    run++;
                } else {
                    if (run >= 5) penalty += 3 + (run - 5);
                    prev = m[y][x];
                    run = 1;
                }
            }
            if (run >= 5) penalty += 3 + (run - 5);
        }
        for (int x = 0; x < size; x++) {
            boolean prev = m[0][x];
            int run = 1;
            for (int y = 1; y < size; y++) {
                if (m[y][x] == prev) {
                    run++;
                } else {
                    if (run >= 5) penalty += 3 + (run - 5);
                    prev = m[y][x];
                    run = 1;
                }
            }
            if (run >= 5) penalty += 3 + (run - 5);
        }
        for (int y = 0; y < size - 1; y++) {
            for (int x = 0; x < size - 1; x++) {
                boolean c = m[y][x];
                if (m[y][x + 1] == c && m[y + 1][x] == c && m[y + 1][x + 1] == c) {
                    penalty += 3;
                }
            }
        }
        for (int y = 0; y < size; y++) {
            for (int x = 0; x <= size - 11; x++) {
                if (matchesFinderLike(m, x, y, 1, 0)) penalty += 40;
            }
        }
        for (int y = 0; y <= size - 11; y++) {
            for (int x = 0; x < size; x++) {
                if (matchesFinderLike(m, x, y, 0, 1)) penalty += 40;
            }
        }
        int darkCount = 0;
        for (int y = 0; y < size; y++) {
            for (int x = 0; x < size; x++) {
                if (m[y][x]) darkCount++;
            }
        }
        int total = size * size;
        int k = Math.abs(darkCount * 20 - total * 10) / total;
        penalty += k * 10;
        return penalty;
    }

    private static boolean matchesFinderLike(boolean[][] m, int x, int y, int dx, int dy) {
        boolean p1 = true;
        boolean p2 = true;
        for (int i = 0; i < 11; i++) {
            boolean v = m[y + i * dy][x + i * dx];
            boolean exp1 = (i == 0 || i == 2 || i == 3 || i == 4 || i == 6);
            boolean exp2 = (i == 4 || i == 6 || i == 7 || i == 8 || i == 10);
            if (v != exp1) p1 = false;
            if (v != exp2) p2 = false;
            if (!p1 && !p2) return false;
        }
        return true;
    }

    private static byte[] computeReedSolomon(byte[] data, int ecCount) {
        int[] gen = new int[]{1};
        for (int i = 0; i < ecCount; i++) {
            int[] next = new int[gen.length + 1];
            int factor = GF_EXP[i];
            for (int j = 0; j < gen.length; j++) {
                next[j] ^= gen[j];
                next[j + 1] ^= gfMul(gen[j], factor);
            }
            gen = next;
        }
        int[] buf = new int[data.length + ecCount];
        for (int i = 0; i < data.length; i++) {
            buf[i] = data[i] & 0xFF;
        }
        for (int i = 0; i < data.length; i++) {
            int coef = buf[i];
            if (coef != 0) {
                for (int j = 0; j < gen.length; j++) {
                    buf[i + j] ^= gfMul(gen[j], coef);
                }
            }
        }
        byte[] ec = new byte[ecCount];
        for (int i = 0; i < ecCount; i++) {
            ec[i] = (byte) buf[data.length + i];
        }
        return ec;
    }

    private static int gfMul(int a, int b) {
        if (a == 0 || b == 0) return 0;
        return GF_EXP[GF_LOG[a] + GF_LOG[b]];
    }

    private static final class BitBuffer {
        private final ByteArrayOutputStream out = new ByteArrayOutputStream();
        private int currentByte = 0;
        private int numBitsInByte = 0;
        int length = 0;

        void appendBits(int val, int bitCount) {
            for (int i = bitCount - 1; i >= 0; i--) {
                currentByte = (currentByte << 1) | ((val >>> i) & 1);
                numBitsInByte++;
                length++;
                if (numBitsInByte == 8) {
                    out.write(currentByte);
                    currentByte = 0;
                    numBitsInByte = 0;
                }
            }
        }

        byte[] toByteArray(int targetLen) {
            byte[] arr = new byte[targetLen];
            byte[] written = out.toByteArray();
            System.arraycopy(written, 0, arr, 0, Math.min(written.length, targetLen));
            if (numBitsInByte > 0 && written.length < targetLen) {
                arr[written.length] = (byte) (currentByte << (8 - numBitsInByte));
            }
            return arr;
        }
    }
}
