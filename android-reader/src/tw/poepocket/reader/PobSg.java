package tw.poepocket.reader;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import org.luaj.vm2.Globals;
import org.luaj.vm2.LuaTable;
import org.luaj.vm2.LuaValue;
import org.luaj.vm2.Varargs;
import org.luaj.vm2.lib.VarArgFunction;

/**
 * A Java implementation of SimpleGraphic, the native engine layer under Path of Building's Lua UI, on LuaJ.
 * Drawing calls are recorded as {@link Op}s (layer, viewport, colour, image / text) and rasterised by whoever
 * hosts it (the JVM harness uses Java2D; the app would use Canvas / OpenGL ES). No AWT / Android classes here.
 * Image decoding is delegated to {@link Decoder} (PNG / JPEG / WebP: ImageIO + a converter on the JVM,
 * BitmapFactory on Android); bitmap fonts are PoB's own .tgf + .tga files.
 */
final class PobSg {
    interface Decoder {ImageData decode(byte[] bytes, String name) throws IOException;}

    static final class ImageData {
        final int w, h;
        final int[] argb;
        ImageData(int w, int h, int[] argb) {this.w = w; this.h = h; this.argb = argb;}
    }

    static final class Image {
        String name;
        ImageData data;
        boolean valid;
        int w, h;
    }

    static final int IMAGE = 0, QUAD = 1, TEXT = 2;

    static final class Op {
        int kind, layer, sub, vx, vy, vw, vh, color, height, blend;
        long seq;
        Image img;
        double[] p;            // IMAGE: l,t,w,h,tcL,tcT,tcR,tcB   QUAD: x1..y4 (+ s1,t1..s4,t4)   TEXT: x,y
        String text;
        PobSgFont font;
    }

    final Globals g;
    final File script, runtime, user;
    final Decoder decoder;
    int screenW = 1280, screenH = 720;
    double dpiScale = 1.0;
    String workDir = "";

    // draw state
    int color = 0xFFFFFFFF, layer = 0, sub = 0, blend = 0;
    int vx, vy, vw = screenW, vh = screenH;
    double cursorX, cursorY;
    long seq;
    final Set<String> keysDown = new HashSet<>();
    String clipboard = "";
    final List<Op> ops = new ArrayList<>();
    final Map<String, PobSgFont> fonts = new HashMap<>();
    final Map<String, ImageData> imageCache = new HashMap<>();
    /** call counts and decode time, for the report. */
    final TreeMap<String, long[]> stats = new TreeMap<>();
    final List<String> missing = new ArrayList<>();
    final long startNanos = System.nanoTime();

    static final String[][] FONT_FILES = {
        {"FIXED", "Bitstream Vera Sans Mono"}, {"VAR", "Liberation Sans"}, {"VAR BOLD", "Liberation Sans Bold"},
        {"FONTIN SC", "Fontin SmallCaps"}, {"FONTIN SC ITALIC", "Fontin SmallCaps Italic"},
        {"FONTIN", "Fontin"}, {"FONTIN ITALIC", "Fontin Italic"},
    };

    PobSg(Globals g, File script, File runtime, File user, Decoder decoder) {
        this.g = g; this.script = script; this.runtime = runtime; this.user = user; this.decoder = decoder;
    }

    // ------------------------------------------------------------------------------------------------ helpers

    private interface Fn {Varargs call(Varargs a) throws Exception;}

    private void reg(String fnName, Fn fn) {
        g.set(fnName, new VarArgFunction() {
            @Override public Varargs invoke(Varargs a) {
                long t0 = System.nanoTime();
                try {return fn.call(a);}
                catch (RuntimeException e) {throw e;}
                catch (Exception e) {throw new org.luaj.vm2.LuaError(fnName + ": " + e);}
                finally {
                    long[] s = stats.computeIfAbsent(fnName, k -> new long[2]);
                    s[0]++; s[1] += System.nanoTime() - t0;
                }
            }
        });
    }

    private static Varargs rv(LuaValue... v) {return LuaValue.varargsOf(v);}

    private static LuaValue num(double d) {return LuaValue.valueOf(d);}

    private byte[] readScriptFile(String rel) throws IOException {
        File f = new File(rel);
        if (!f.isAbsolute()) f = new File(script, rel);
        // the JVM harness has no WebP decoder: tools/pob-ui/webp2png.py writes "x.webp.png" next to it (Android decodes WebP natively)
        if (!f.exists() && rel.endsWith(".webp")) f = new File(f.getPath() + ".png");
        return Files.readAllBytes(f.toPath());
    }

    PobSgFont font(String name) {
        PobSgFont f = fonts.get(name);
        if (f != null) return f;
        String file = null;
        for (String[] row : FONT_FILES) if (row[0].equals(name)) file = row[1];
        if (file == null) file = "Liberation Sans";
        PobSgFont loaded = fonts.get(file);
        if (loaded == null) {
            try {
                File dir = new File(runtime, "SimpleGraphic/Fonts");
                loaded = new PobSgFont(file, rel -> Files.readAllBytes(new File(dir, rel).toPath()));
            } catch (IOException e) {throw new org.luaj.vm2.LuaError("font " + file + ": " + e);}
            fonts.put(file, loaded);
        }
        fonts.put(name, loaded);
        return loaded;
    }

    private static int packColor(double r, double gg, double b, double a) {
        return (clamp(a) << 24) | (clamp(r) << 16) | (clamp(gg) << 8) | clamp(b);
    }

    private static int clamp(double v) {return (int) Math.max(0, Math.min(255, Math.round(v * 255)));}

    private Op op(int kind) {
        Op o = new Op();
        o.kind = kind; o.layer = layer; o.sub = sub; o.vx = vx; o.vy = vy; o.vw = vw; o.vh = vh;
        o.color = color; o.blend = blend; o.seq = seq++;
        return o;
    }

    /** Takes the ops recorded since the last call. */
    List<Op> drain() {
        List<Op> out = new ArrayList<>(ops);
        ops.clear();
        return out;
    }

    // ------------------------------------------------------------------------------------------------ images

    private Image imageOf(LuaValue h) {
        if (h == null || h.isnil() || !h.istable()) return null;
        LuaValue u = h.get("__j");
        return u.isuserdata() ? (Image) u.touserdata() : null;
    }

    private LuaTable imageMethods;

    private LuaValue newImageHandle() {
        if (imageMethods == null) {
            imageMethods = new LuaTable();
            LuaTable m = imageMethods;
            m.set("Load", new VarArgFunction() {
                @Override public Varargs invoke(Varargs a) {
                    Image im = imageOf(a.arg1());
                    String name = a.arg(2).tojstring();
                    long t0 = System.nanoTime();
                    try {
                        ImageData d = imageCache.get(name);
                        if (d == null) {
                            d = decoder.decode(readScriptFile(name), name);
                            imageCache.put(name, d);
                        }
                        im.name = name; im.data = d; im.w = d.w; im.h = d.h; im.valid = true;
                    } catch (Exception e) {
                        im.name = name; im.valid = false;
                        missing.add(name + " (" + e.getMessage() + ")");
                    }
                    long[] s = stats.computeIfAbsent("Image:Load", k -> new long[2]);
                    s[0]++; s[1] += System.nanoTime() - t0;
                    return LuaValue.NONE;
                }
            });
            m.set("Unload", new VarArgFunction() {
                @Override public Varargs invoke(Varargs a) {Image im = imageOf(a.arg1()); im.data = null; im.valid = false; return LuaValue.NONE;}
            });
            m.set("IsValid", new VarArgFunction() {
                @Override public Varargs invoke(Varargs a) {return LuaValue.valueOf(imageOf(a.arg1()).valid);}
            });
            m.set("IsLoading", new VarArgFunction() {
                @Override public Varargs invoke(Varargs a) {return LuaValue.FALSE;}
            });
            m.set("SetLoadingPriority", new VarArgFunction() {
                @Override public Varargs invoke(Varargs a) {return LuaValue.NONE;}
            });
            m.set("ImageSize", new VarArgFunction() {
                @Override public Varargs invoke(Varargs a) {Image im = imageOf(a.arg1()); return rv(LuaValue.valueOf(im.w), LuaValue.valueOf(im.h));}
            });
        }
        LuaTable h = new LuaTable();
        h.set("__j", LuaValue.userdataOf(new Image()));
        LuaTable meta = new LuaTable();
        meta.set("__index", imageMethods);
        h.setmetatable(meta);
        return h;
    }

    // ------------------------------------------------------------------------------------------------ string.format

    /**
     * LuaJ's string.format ignores the precision of %f/%g (prints 2.0533333333 for "%.2f"), which PoB's stat display
     * relies on. Replace it with a C-printf-compatible version; only the display strings differ, not the maths.
     */
    private void fixStringFormat() {
        LuaValue str = g.get("string");
        final LuaValue orig = str.get("format");
        str.set("format", new VarArgFunction() {
            @Override public Varargs invoke(Varargs a) {
                String f = a.checkjstring(1);
                StringBuilder out = new StringBuilder();
                int arg = 2;
                for (int i = 0; i < f.length(); ) {
                    char c = f.charAt(i++);
                    if (c != '%') {out.append(c); continue;}
                    if (i < f.length() && f.charAt(i) == '%') {out.append('%'); i++; continue;}
                    int s = i;
                    while (i < f.length() && "-+ #0".indexOf(f.charAt(i)) >= 0) i++;
                    String flags = f.substring(s, i);
                    int ws = i;
                    while (i < f.length() && Character.isDigit(f.charAt(i))) i++;
                    String width = f.substring(ws, i);
                    String prec = null;
                    if (i < f.length() && f.charAt(i) == '.') {
                        int ps = ++i;
                        while (i < f.length() && Character.isDigit(f.charAt(i))) i++;
                        prec = f.substring(ps, i);
                        if (prec.isEmpty()) prec = "0";
                    }
                    if (i >= f.length()) throw new org.luaj.vm2.LuaError("invalid format string to 'format'");
                    char conv = f.charAt(i++);
                    String body;
                    switch (conv) {
                        case 'd': case 'i': {
                            long v = (long) a.checkdouble(arg++);
                            body = Long.toString(Math.abs(v));
                            if (prec != null) while (body.length() < Integer.parseInt(prec)) body = "0" + body;
                            body = (v < 0 ? "-" : flags.contains("+") ? "+" : flags.contains(" ") ? " " : "") + body;
                            break;
                        }
                        case 'u': body = Long.toString((long) a.checkdouble(arg++)); break;
                        case 'x': case 'X': case 'o': {
                            long v = (long) a.checkdouble(arg++);
                            body = conv == 'o' ? Long.toOctalString(v) : Long.toHexString(v);
                            if (conv == 'X') body = body.toUpperCase(java.util.Locale.ROOT);
                            if (flags.contains("#") && v != 0) body = (conv == 'o' ? "0" : conv == 'x' ? "0x" : "0X") + body;
                            break;
                        }
                        case 'c': body = String.valueOf((char) a.checkint(arg++)); break;
                        case 'f': case 'F': case 'e': case 'E': case 'g': case 'G': {
                            double v = a.checkdouble(arg++);
                            body = fmtDouble(v, conv, prec == null ? 6 : Integer.parseInt(prec), flags.contains("#"));
                            if (v >= 0 && !body.startsWith("-")) body = (flags.contains("+") ? "+" : flags.contains(" ") ? " " : "") + body;
                            break;
                        }
                        case 's': {
                            LuaValue v = a.arg(arg++);
                            body = v.checkjstring();
                            if (prec != null && body.length() > Integer.parseInt(prec)) body = body.substring(0, Integer.parseInt(prec));
                            break;
                        }
                        case 'q': {
                            String v = a.checkjstring(arg++);
                            body = '"' + v.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", "\\\n").replace("\r", "\\r").replace("\0", "\\0") + '"';
                            break;
                        }
                        default: return orig.invoke(a);
                    }
                    if (!width.isEmpty()) {
                        int w = Integer.parseInt(width);
                        boolean numeric = "diufFeEgGxXo".indexOf(conv) >= 0;
                        if (body.length() < w) {
                            if (flags.contains("-")) body = pad(body, w - body.length(), false);
                            else if (flags.contains("0") && numeric && !(body.contains("inf") || body.contains("nan"))) {
                                int sign = (body.startsWith("-") || body.startsWith("+") || body.startsWith(" ")) ? 1 : 0;
                                body = body.substring(0, sign) + "0".repeat(w - body.length()) + body.substring(sign);
                            } else body = pad(body, w - body.length(), true);
                        }
                    }
                    out.append(body);
                }
                return LuaValue.valueOf(out.toString());
            }
        });
    }

    private static String pad(String s, int n, boolean left) {
        String sp = " ".repeat(n);
        return left ? sp + s : s + sp;
    }

    private static String fmtDouble(double v, char conv, int prec, boolean alt) {
        boolean upper = Character.isUpperCase(conv);
        if (Double.isNaN(v)) return upper ? "NAN" : (1 / v < 0 ? "-nan" : "nan");
        if (Double.isInfinite(v)) return (v < 0 ? "-" : "") + (upper ? "INF" : "inf");
        char lc = Character.toLowerCase(conv);
        String r;
        if (lc == 'f') {
            r = new java.math.BigDecimal(v).setScale(prec, java.math.RoundingMode.HALF_EVEN).toPlainString();
            if (v < 0 || (v == 0 && 1 / v < 0)) { if (!r.startsWith("-")) r = "-" + r; }
        } else if (lc == 'e') {
            r = expForm(v, prec);
        } else {
            int p = prec == 0 ? 1 : prec;
            if (v == 0) r = (1 / v < 0 ? "-0" : "0");
            else {
                int x = Integer.parseInt(expForm(v, p - 1).replaceAll(".*e", "").replace("+", ""));
                if (x < -4 || x >= p) r = expForm(v, p - 1);
                else r = new java.math.BigDecimal(v).setScale(Math.max(0, p - 1 - x), java.math.RoundingMode.HALF_EVEN).toPlainString();
                if (!alt) {
                    String mant = r, exp = "";
                    int ei = r.indexOf('e');
                    if (ei >= 0) {mant = r.substring(0, ei); exp = r.substring(ei);}
                    if (mant.indexOf('.') >= 0) {mant = mant.replaceAll("0+$", ""); if (mant.endsWith(".")) mant = mant.substring(0, mant.length() - 1);}
                    r = mant + exp;
                }
            }
        }
        return upper ? r.toUpperCase(java.util.Locale.ROOT) : r;
    }

    private static String expForm(double v, int prec) {
        if (v == 0) return (1 / v < 0 ? "-" : "") + "0" + (prec > 0 ? "." + "0".repeat(prec) : "") + "e+00";
        java.math.BigDecimal bd = new java.math.BigDecimal(v);
        int x = bd.precision() - bd.scale() - 1;
        java.math.BigDecimal m = bd.movePointLeft(x).setScale(prec, java.math.RoundingMode.HALF_EVEN);
        if (m.abs().compareTo(java.math.BigDecimal.TEN) >= 0) {x++; m = bd.movePointLeft(x).setScale(prec, java.math.RoundingMode.HALF_EVEN);}
        return m.toPlainString() + "e" + (x < 0 ? "-" : "+") + (Math.abs(x) < 10 ? "0" : "") + Math.abs(x);
    }

    // ------------------------------------------------------------------------------------------------ install

    /** Defines every SimpleGraphic function on the Globals (call after _SimpleGraphic.def.lua has run so LoadModule & co exist). */
    void install() {
        fixStringFormat();
        reg("NewImageHandle", a -> newImageHandle());
        reg("GetScreenSize", a -> rv(LuaValue.valueOf(screenW), LuaValue.valueOf(screenH)));
        reg("GetScreenScale", a -> num(dpiScale));
        reg("SetDPIScaleOverridePercent", a -> LuaValue.NONE);
        reg("GetDPIScaleOverridePercent", a -> LuaValue.valueOf(0));
        reg("RenderInit", a -> LuaValue.NONE);
        reg("SetClearColor", a -> LuaValue.NONE);
        reg("SetWindowTitle", a -> LuaValue.NONE);
        reg("ConExecute", a -> LuaValue.NONE);
        reg("ConClear", a -> LuaValue.NONE);
        reg("ConPrintTable", a -> LuaValue.NONE);
        reg("ShowCursor", a -> LuaValue.NONE);
        reg("SetForeground", a -> LuaValue.NONE);
        reg("SetProfiling", a -> LuaValue.NONE);
        reg("TakeScreenshot", a -> LuaValue.NONE);
        reg("OpenURL", a -> {System.err.println("[sg] OpenURL " + a.arg1()); return LuaValue.NONE;});
        reg("SpawnProcess", a -> LuaValue.NONE);
        reg("GetAsyncCount", a -> LuaValue.valueOf(0));
        reg("GetCloudProvider", a -> LuaValue.NIL);
        reg("Restart", a -> LuaValue.NONE);
        reg("Exit", a -> LuaValue.NONE);

        reg("SetDrawLayer", a -> {
            layer = a.arg1().toint();
            sub = a.narg() >= 2 && !a.arg(2).isnil() ? a.arg(2).toint() : 0;
            return LuaValue.NONE;
        });
        reg("GetDrawLayer", a -> rv(LuaValue.valueOf(layer), LuaValue.valueOf(sub)));
        reg("SetViewport", a -> {
            if (a.narg() == 0 || a.arg1().isnil()) {vx = 0; vy = 0; vw = screenW; vh = screenH;}
            else {vx = a.arg1().toint(); vy = a.arg(2).toint(); vw = a.arg(3).toint(); vh = a.arg(4).toint();}
            return LuaValue.NONE;
        });
        reg("SetBlendMode", a -> {
            String m = a.arg1().tojstring();
            blend = "ALPHA".equals(m) ? 0 : "ADDITIVE".equals(m) ? 1 : "PREALPHA".equals(m) ? 2 : 0;
            return LuaValue.NONE;
        });
        reg("SetDrawColor", a -> {
            if (a.arg1().isstring() && !a.arg1().isnumber()) {
                String s = a.arg1().tojstring();
                if (s.length() >= 2 && s.charAt(0) == '^') {
                    char c = s.charAt(1);
                    if (c >= '0' && c <= '9') color = (color & 0xFF000000) | (PobSgFont.PALETTE[c - '0'] & 0xFFFFFF);
                    else if (c == 'x' && s.length() >= 8) color = (color & 0xFF000000) | Integer.parseInt(s.substring(2, 8), 16);
                }
                if (a.narg() >= 2 && !a.arg(2).isnil()) color = (color & 0xFFFFFF) | (clamp(a.arg(2).todouble()) << 24);
            } else {
                double r = a.arg1().todouble(), gg = a.arg(2).todouble(), b = a.arg(3).todouble();
                double al = a.narg() >= 4 && !a.arg(4).isnil() ? a.arg(4).todouble() : 1.0;
                color = packColor(r, gg, b, al);
            }
            return LuaValue.NONE;
        });
        reg("GetDrawColor", a -> rv(num(((color >> 16) & 255) / 255.0), num(((color >> 8) & 255) / 255.0), num((color & 255) / 255.0), num(((color >>> 24) & 255) / 255.0)));

        reg("DrawImage", a -> {
            Op o = op(IMAGE);
            o.img = imageOf(a.arg1());
            o.p = new double[]{a.arg(2).todouble(), a.arg(3).todouble(), a.arg(4).todouble(), a.arg(5).todouble(), 0, 0, 1, 1};
            if (a.narg() >= 9 && !a.arg(6).isnil()) for (int i = 0; i < 4; i++) o.p[4 + i] = a.arg(6 + i).todouble();
            ops.add(o);
            return LuaValue.NONE;
        });
        reg("DrawImageQuad", a -> {
            Op o = op(QUAD);
            o.img = imageOf(a.arg1());
            boolean tc = a.narg() >= 17 && !a.arg(10).isnil() && a.arg(10).isnumber();
            o.p = new double[tc ? 16 : 8];
            for (int i = 0; i < o.p.length; i++) o.p[i] = a.arg(2 + i).todouble();
            ops.add(o);
            return LuaValue.NONE;
        });
        reg("DrawString", a -> {
            Op o = op(TEXT);
            double left = a.arg1().todouble(), top = a.arg(2).todouble();
            String align = a.arg(3).isnil() ? "LEFT" : a.arg(3).tojstring();
            int height = a.arg(4).toint();
            o.font = font(a.arg(5).tojstring());
            o.text = a.arg(6).tojstring();
            o.height = height;
            double w = o.font.width(height, o.text), x = left;
            switch (align) {
                case "CENTER": x = (vw - w) / 2 + left; break;
                case "RIGHT": x = vw - w + left; break;
                case "CENTER_X": x = left - w / 2; break;
                case "RIGHT_X": x = left - w; break;
                default: break;
            }
            o.p = new double[]{x, top};
            ops.add(o);
            return LuaValue.NONE;
        });
        reg("DrawStringWidth", a -> num(font(a.arg(2).tojstring()).width(a.arg(1).toint(), a.arg(3).tojstring())));
        reg("DrawStringCursorIndex", a -> {
            PobSgFont f = font(a.arg(2).tojstring());
            return LuaValue.valueOf(f.cursorIndex(a.arg(1).toint(), a.arg(3).tojstring(), a.arg(4).todouble()));
        });
        reg("StripEscapes", a -> LuaValue.valueOf(PobSgFont.strip(a.arg1().tojstring())));

        reg("GetCursorPos", a -> rv(num(cursorX), num(cursorY)));
        reg("SetCursorPos", a -> {cursorX = a.arg1().todouble(); cursorY = a.arg(2).todouble(); return LuaValue.NONE;});
        reg("IsKeyDown", a -> LuaValue.valueOf(keysDown.contains(a.arg1().tojstring().toUpperCase())));
        reg("Copy", a -> {clipboard = a.arg1().tojstring(); return LuaValue.NONE;});
        reg("Paste", a -> LuaValue.valueOf(clipboard));

        reg("GetTime", a -> LuaValue.valueOf((int) ((System.nanoTime() - startNanos) / 1_000_000L)));
        reg("GetScriptPath", a -> LuaValue.valueOf(script.getAbsolutePath()));
        reg("GetRuntimePath", a -> LuaValue.valueOf(runtime.getAbsolutePath()));
        reg("GetUserPath", a -> LuaValue.valueOf(user.getAbsolutePath()));
        reg("MakeDir", a -> {
            File d = pathOf(a.arg1().tojstring());
            return d.isDirectory() || d.mkdirs() ? LuaValue.TRUE : rv(LuaValue.NIL, LuaValue.valueOf("cannot create " + d));
        });
        reg("RemoveDir", a -> {delete(pathOf(a.arg1().tojstring()), a.arg(2).toboolean()); return LuaValue.NONE;});
        reg("SetWorkDir", a -> {workDir = a.arg1().tojstring(); return LuaValue.NONE;});
        reg("GetWorkDir", a -> LuaValue.valueOf(workDir.isEmpty() ? script.getAbsolutePath() : workDir));

        reg("Deflate", a -> {
            byte[] in = bytesOf(a.arg1());
            java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
            if (a.arg(2).toboolean()) {
                try (java.util.zip.GZIPOutputStream z = new java.util.zip.GZIPOutputStream(out)) {z.write(in);}
            } else {
                try (java.util.zip.DeflaterOutputStream z = new java.util.zip.DeflaterOutputStream(out)) {z.write(in);}
            }
            return LuaValue.valueOf(out.toByteArray());
        });
        reg("Inflate", a -> {
            byte[] in = bytesOf(a.arg1());
            try {
                java.io.InputStream z = in.length > 2 && (in[0] & 255) == 0x1f && (in[1] & 255) == 0x8b
                    ? new java.util.zip.GZIPInputStream(new java.io.ByteArrayInputStream(in))
                    : new java.util.zip.InflaterInputStream(new java.io.ByteArrayInputStream(in));
                java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
                byte[] buf = new byte[65536];
                for (int n; (n = z.read(buf)) > 0; ) out.write(buf, 0, n);
                return LuaValue.valueOf(out.toByteArray());
            } catch (IOException e) {
                return rv(LuaValue.NIL, LuaValue.valueOf(String.valueOf(e.getMessage())));
            }
        });

        // sub scripts (background HTTP, update checks, trade queries) never start here: report them as finished
        reg("LaunchSubScript", a -> LuaValue.NIL);
        reg("AbortSubScript", a -> LuaValue.NONE);
        reg("IsSubScriptRunning", a -> LuaValue.FALSE);

        reg("NewFileSearch", a -> {
            String spec = a.arg1().tojstring();
            boolean dirs = a.arg(2).toboolean();
            File base = pathOf(spec);
            File dir = base.getParentFile();
            String pattern = base.getName();
            java.util.regex.Pattern re = java.util.regex.Pattern.compile(pattern.replace(".", "\\.").replace("*", ".*").replace("?", "."));
            List<File> found = new ArrayList<>();
            File[] list = dir == null ? null : dir.listFiles();
            if (list != null) for (File f : list) if (f.isDirectory() == dirs && re.matcher(f.getName()).matches()) found.add(f);
            found.sort((x, y) -> x.getName().compareToIgnoreCase(y.getName()));
            if (found.isEmpty()) return LuaValue.NIL;
            LuaTable h = new LuaTable();
            int[] at = {0};
            LuaTable methods = new LuaTable();
            methods.set("NextFile", new VarArgFunction() {
                @Override public Varargs invoke(Varargs v) {return at[0] + 1 < found.size() ? (Varargs) LuaValue.valueOf(++at[0] >= 0) : LuaValue.NIL;}
            });
            methods.set("GetFileName", new VarArgFunction() {
                @Override public Varargs invoke(Varargs v) {return LuaValue.valueOf(found.get(at[0]).getName());}
            });
            methods.set("GetFileSize", new VarArgFunction() {
                @Override public Varargs invoke(Varargs v) {return LuaValue.valueOf((double) found.get(at[0]).length());}
            });
            methods.set("GetFileModifiedTime", new VarArgFunction() {
                @Override public Varargs invoke(Varargs v) {return LuaValue.valueOf(found.get(at[0]).lastModified() / 1000.0);}
            });
            LuaTable meta = new LuaTable();
            meta.set("__index", methods);
            h.setmetatable(meta);
            return h;
        });
    }

    private File pathOf(String p) {
        File f = new File(p);
        return f.isAbsolute() ? f : new File(workDir.isEmpty() ? script : new File(workDir), p);
    }

    private static void delete(File f, boolean recurse) {
        File[] c = f.listFiles();
        if (c != null && recurse) for (File x : c) delete(x, true);
        f.delete();
    }

    private static byte[] bytesOf(LuaValue v) {
        org.luaj.vm2.LuaString s = v.checkstring();
        byte[] out = new byte[s.m_length];
        System.arraycopy(s.m_bytes, s.m_offset, out, 0, s.m_length);
        return out;
    }
}
