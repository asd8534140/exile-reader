package tw.poepocket.reader;

import java.io.IOException;

/** Minimal TGA reader (types 2/3/10/11, 8/24/32 bit) for PoB's bitmap-font atlases. Pure Java (no AWT / Android). */
final class PobSgTga {
    final int width, height;
    /** ARGB, top row first. */
    final int[] argb;

    private PobSgTga(int w, int h, int[] argb) {width = w; height = h; this.argb = argb;}

    static PobSgTga decode(byte[] d) throws IOException {
        if (d.length < 18) throw new IOException("TGA too short");
        int idLen = d[0] & 255, mapType = d[1] & 255, type = d[2] & 255;
        int mapLen = (d[5] & 255) | ((d[6] & 255) << 8), mapBits = d[7] & 255;
        int w = (d[12] & 255) | ((d[13] & 255) << 8), h = (d[14] & 255) | ((d[15] & 255) << 8);
        int bpp = d[16] & 255, desc = d[17] & 255;
        if (type != 2 && type != 3 && type != 10 && type != 11) throw new IOException("unsupported TGA type " + type);
        int bytes = bpp / 8;
        if (bytes != 1 && bytes != 3 && bytes != 4) throw new IOException("unsupported TGA depth " + bpp);
        int pos = 18 + idLen + (mapType != 0 ? mapLen * ((mapBits + 7) / 8) : 0);
        byte[] raw = new byte[w * h * bytes];
        if (type == 2 || type == 3) {
            System.arraycopy(d, pos, raw, 0, Math.min(raw.length, d.length - pos));
        } else {
            int o = 0;
            while (o < raw.length && pos < d.length) {
                int head = d[pos++] & 255, n = (head & 127) + 1;
                if ((head & 128) != 0) {
                    for (int i = 0; i < n && o < raw.length; i++) {System.arraycopy(d, pos, raw, o, bytes); o += bytes;}
                    pos += bytes;
                } else {
                    int len = n * bytes;
                    System.arraycopy(d, pos, raw, o, Math.min(len, raw.length - o));
                    o += len; pos += len;
                }
            }
        }
        int[] out = new int[w * h];
        boolean topDown = (desc & 0x20) != 0;
        for (int y = 0; y < h; y++) {
            int sy = topDown ? y : h - 1 - y;
            for (int x = 0; x < w; x++) {
                int i = (sy * w + x) * bytes, a = 255, r, g, b;
                if (bytes == 1) {r = g = b = raw[i] & 255;}
                else {b = raw[i] & 255; g = raw[i + 1] & 255; r = raw[i + 2] & 255; if (bytes == 4) a = raw[i + 3] & 255;}
                out[y * w + x] = (a << 24) | (r << 16) | (g << 8) | b;
            }
        }
        return new PobSgTga(w, h, out);
    }
}
