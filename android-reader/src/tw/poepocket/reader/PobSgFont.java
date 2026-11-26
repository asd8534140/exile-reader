package tw.poepocket.reader;

import java.io.IOException;
import java.util.TreeMap;

/**
 * One SimpleGraphic bitmap font family: runtime/SimpleGraphic/Fonts/NAME.tgf (text: "HEIGHT n;" blocks of
 * "GLYPH x y w left right;" lines, one per character code) plus NAME.n.tga atlases. Pure Java so the same class
 * serves the JVM harness and Android.
 */
final class PobSgFont {
    static final class Glyph {
        int x, y, w, left, right;
        int advance() {return left + w + right;}
    }

    static final class Size {
        final int height;
        final Glyph[] glyphs = new Glyph[256];
        int count;
        PobSgTga atlas;
        Size(int height) {this.height = height;}
    }

    final String name;
    final TreeMap<Integer, Size> sizes = new TreeMap<>();

    interface Files {byte[] read(String relativeName) throws IOException;}

    PobSgFont(String name, Files files) throws IOException {
        this.name = name;
        String tgf = new String(files.read(name + ".tgf"), java.nio.charset.StandardCharsets.ISO_8859_1);
        Size cur = null;
        for (String line : tgf.split("\n")) {
            line = line.trim();
            if (line.startsWith("HEIGHT")) {
                cur = new Size(Integer.parseInt(line.substring(6).replace(";", "").trim()));
                sizes.put(cur.height, cur);
            } else if (line.startsWith("GLYPH") && cur != null) {
                String[] f = line.substring(5, line.indexOf(';')).trim().split("\\s+");
                Glyph g = new Glyph();
                g.x = Integer.parseInt(f[0]); g.y = Integer.parseInt(f[1]); g.w = Integer.parseInt(f[2]);
                g.left = Integer.parseInt(f[3]); g.right = Integer.parseInt(f[4]);
                if (cur.count < 256) cur.glyphs[cur.count++] = g;
            }
        }
        for (Size s : sizes.values()) s.atlas = PobSgTga.decode(files.read(name + "." + s.height + ".tga"));
    }

    /** The block closest to the requested pixel height. */
    Size sizeFor(int height) {
        Size best = null;
        for (Size s : sizes.values()) if (best == null || Math.abs(s.height - height) < Math.abs(best.height - height)) best = s;
        return best;
    }

    private static Glyph glyph(Size s, int ch) {
        Glyph g = ch >= 0 && ch < 256 ? s.glyphs[ch] : null;
        if (g == null) g = s.glyphs['?'];
        return g;
    }

    /** Colour escape: ^0-9, ^xRRGGBB. Returns the escape's length (0 when not an escape). */
    static int escapeLength(String t, int i) {
        if (i + 1 >= t.length() || t.charAt(i) != '^') return 0;
        char c = t.charAt(i + 1);
        if (c >= '0' && c <= '9') return 2;
        if (c == 'x' && i + 8 <= t.length()) {
            for (int k = i + 2; k < i + 8; k++) if (Character.digit(t.charAt(k), 16) < 0) return 0;
            return 8;
        }
        return 0;
    }

    static String strip(String t) {
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < t.length(); ) {
            int e = escapeLength(t, i);
            if (e > 0) i += e; else b.append(t.charAt(i++));
        }
        return b.toString();
    }

    /** Width in pixels of the text at the requested height (escapes ignored). */
    double width(int height, String text) {
        Size s = sizeFor(height);
        double scale = height / (double) s.height, w = 0;
        String t = strip(text);
        for (int i = 0; i < t.length(); i++) {
            if (t.charAt(i) == '\n') continue;
            w += glyph(s, t.charAt(i)).advance();
        }
        return w * scale;
    }

    /** Character index (0-based, in the text with escapes) nearest to x (pixels from the text's left edge). */
    int cursorIndex(int height, String text, double x) {
        Size s = sizeFor(height);
        double scale = height / (double) s.height, pen = 0;
        int out = 0;
        for (int i = 0; i < text.length(); ) {
            int e = escapeLength(text, i);
            if (e > 0) {i += e; out += e; continue;}
            double adv = glyph(s, text.charAt(i)).advance() * scale;
            if (x < pen + adv / 2) return out;
            pen += adv; i++; out++;
        }
        return out;
    }

    interface Painter {void glyph(PobSgTga atlas, int sx, int sy, int sw, int sh, double dx, double dy, double dw, double dh, int argbTint);}

    static final int[] PALETTE = {0xFF000000, 0xFFFF0000, 0xFF00FF00, 0xFF0000FF, 0xFFFFFF00, 0xFFFF00FF, 0xFF00FFFF, 0xFFFFFFFF, 0xFFB2B2B2, 0xFF666666};

    /** Lays the text out from (x, y) and calls the painter per glyph; returns the pen advance. */
    double layout(int height, String text, double x, double y, int tint, Painter painter) {
        Size s = sizeFor(height);
        double scale = height / (double) s.height, pen = x;
        int color = tint;
        for (int i = 0; i < text.length(); ) {
            int e = escapeLength(text, i);
            if (e > 0) {
                char c = text.charAt(i + 1);
                int rgb = c == 'x' ? Integer.parseInt(text.substring(i + 2, i + 8), 16) : PALETTE[c - '0'] & 0xFFFFFF;
                color = (tint & 0xFF000000) | rgb;
                i += e;
                continue;
            }
            char ch = text.charAt(i++);
            if (ch == '\n') continue;
            Glyph g = glyph(s, ch);
            if (g.w > 0 && painter != null)
                painter.glyph(s.atlas, g.x, g.y, g.w, s.height, pen + g.left * scale, y, g.w * scale, s.height * scale, color);
            pen += g.advance() * scale;
        }
        return pen - x;
    }
}
