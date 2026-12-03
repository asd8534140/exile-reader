package tw.poepocket.reader;

import java.awt.AlphaComposite;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.geom.AffineTransform;
import java.awt.geom.Path2D;
import java.awt.image.BufferedImage;
import java.io.File;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import javax.imageio.ImageIO;
import org.luaj.vm2.Globals;
import org.luaj.vm2.LuaTable;
import org.luaj.vm2.LuaValue;
import org.luaj.vm2.Varargs;
import org.luaj.vm2.lib.OneArgFunction;
import org.luaj.vm2.lib.TwoArgFunction;
import org.luaj.vm2.lib.jse.JsePlatform;

/**
 * JVM harness: runs Path of Building's REAL Launch.lua / Main.lua / Build UI on LuaJ over PobSg (the Java SimpleGraphic),
 * runs frames, times them, and rasterises the recorded draw calls to PNGs with Java2D.
 *
 * usage: PobSgRun <PoB checkout root (has src/, runtime/)> <out dir> <build.xml> [width height]
 */
public final class PobSgRun {
    static final String PRELUDE =
        "jit = { opt = { start = function() end }, version = 'LuaJ', os = 'Linux', arch = 'arm64', status = function() return false end,"
        + " off = function() end, on = function() end, flush = function() end }\n"
        + "math.pow = math.pow or function(a, b) return a ^ b end\n"
        + "table.getn = table.getn or function(t) return #t end\n"
        + "do local cg = collectgarbage; collectgarbage = function(op, ...) if op == 'setpause' or op == 'setstepmul' or op == 'incremental' or op == 'generational' then return 0 end return cg(op, ...) end end\n"
        + "package.preload['lua-utf8'] = function() local u = {} u.find, u.gsub, u.match, u.sub, u.reverse, u.len = string.find, string.gsub, string.match, string.sub, string.reverse, string.len\n"
        + " u.next = function(s, i) i = (i or 0) + 1 if i > #s then return nil end return i, s:byte(i) end return u end\n"
        + "io.read = function() return '' end\n"
        + "do local open = io.open; io.open = function(path, mode) if type(path) == 'string' and path:sub(1, 1) ~= '/' then path = POB_SRC .. '/' .. path end return open(path, mode) end end\n"
        + "do local lines = io.lines; io.lines = function(path, ...) if type(path) == 'string' and path:sub(1, 1) ~= '/' then path = POB_SRC .. '/' .. path end return lines(path, ...) end end\n"
        + "do local rm = os.remove; os.remove = function(path) if type(path) == 'string' and path:sub(1, 1) ~= '/' then path = POB_SRC .. '/' .. path end return rm(path) end end\n"
        + "do local rq = require; function require(name) if name == 'lcurl.safe' then return nil end return rq(name) end end\n"
        + "__callbackTable__ = {}\n"
        + "function runCallback(name, ...) local o = __mainObject__ if o and o[name] then return o[name](o, ...) end end\n";

    static Globals globals;
    static PobSg sg;
    static LuaValue launch;
    static long luaNanos, frames;

    static PobSg.ImageData decode(byte[] bytes, String name) throws java.io.IOException {
        BufferedImage im = ImageIO.read(new java.io.ByteArrayInputStream(bytes));
        if (im == null) throw new java.io.IOException("no decoder for " + name);
        int w = im.getWidth(), h = im.getHeight();
        int[] px = im.getRGB(0, 0, w, h, null, 0, w);
        return new PobSg.ImageData(w, h, px);
    }

    static byte[] readOrWebpPng(File f) throws java.io.IOException {
        if (!f.exists() && f.getName().endsWith(".webp")) f = new File(f.getPath() + ".png");   // converted by tools/pob-ui/webp2png.py (Android decodes WebP natively)
        return Files.readAllBytes(f.toPath());
    }

    static void boot(File root, File out, int w, int h) throws Exception {
        File src = new File(root, "src");
        globals = JsePlatform.standardGlobals();
        globals.finder = name -> {
            File f = new File(name);
            if (!f.isAbsolute()) f = new File(src, name);
            if (!f.isFile()) return null;
            try {
                String code = new String(Files.readAllBytes(f.toPath()), java.nio.charset.StandardCharsets.UTF_8);
                return new java.io.ByteArrayInputStream(PobLua.rewrite(code).getBytes(java.nio.charset.StandardCharsets.UTF_8));
            } catch (java.io.IOException e) {return null;}
        };
        LuaTable bit32 = (LuaTable) globals.get("bit32");
        LuaTable bit = new LuaTable();
        for (String n : new String[]{"band", "bor", "bxor", "bnot", "lshift", "rshift", "arshift"}) bit.set(n, bit32.get(n));
        bit.set("rol", bit32.get("lrotate"));
        bit.set("ror", bit32.get("rrotate"));
        bit.set("bswap", new OneArgFunction() {public LuaValue call(LuaValue v) {return LuaValue.valueOf(Integer.reverseBytes(v.toint()));}});
        bit.set("tobit", new OneArgFunction() {public LuaValue call(LuaValue v) {return LuaValue.valueOf((int) (long) v.checkdouble());}});
        bit.set("tohex", new TwoArgFunction() {
            public LuaValue call(LuaValue v, LuaValue n) {int wd = n.isnil() ? 8 : n.toint(); return LuaValue.valueOf(String.format("%0" + wd + "x", v.toint() & 0xffffffffL));}
        });
        ((LuaTable) globals.get("package").get("loaded")).set("bit", bit);
        globals.set("bit", bit);
        globals.set("unpack", globals.get("table").get("unpack"));
        globals.set("loadstring", globals.get("load"));
        globals.get("package").set("path", LuaValue.valueOf(src.getPath() + "/?.lua;" + root.getPath() + "/runtime/lua/?.lua;" + root.getPath() + "/runtime/lua/?/init.lua"));
        globals.set("arg", new LuaTable());
        globals.set("POB_SRC", LuaValue.valueOf(src.getAbsolutePath()));
        globals.load(PRELUDE, "prelude").call();
        globals.loadfile("_SimpleGraphic.def.lua").call();      // defaults for LoadModule / PLoadModule / PCall / ConPrintf
        File user = new File(out, "user");
        user.mkdirs();
        sg = new PobSg(globals, src, new File(root, "runtime"), user, PobSgRun::decode);
        sg.screenW = w; sg.screenH = h; sg.vw = w; sg.vh = h;
        // webp fallback: the harness reads converted PNGs when a .webp is missing
        sg.install();
        globals.loadfile("Launch.lua").call();
        launch = globals.get("__mainObject__");
    }

    static void call(String method, LuaValue... args) {
        LuaValue[] a = new LuaValue[args.length + 1];
        a[0] = launch;
        System.arraycopy(args, 0, a, 1, args.length);
        launch.get(method).invoke(LuaValue.varargsOf(a));
    }

    static double frame() {
        sg.drain();
        long t0 = System.nanoTime();
        call("OnFrame");
        long dt = System.nanoTime() - t0;
        luaNanos += dt;
        frames++;
        return dt / 1e6;
    }

    static String prompt() {
        LuaValue p = launch.get("promptMsg");
        return p.isnil() ? null : p.tojstring().replaceAll("\\^(x[0-9A-Fa-f]{6}|[0-9])", "");
    }

    // ---------------------------------------------------------------------------------- rasteriser

    static BufferedImage raster(List<PobSg.Op> ops, int w, int h) {
        BufferedImage img = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = img.createGraphics();
        g.setColor(new Color(20, 20, 24));
        g.fillRect(0, 0, w, h);
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
        ops.sort((a, b) -> a.layer != b.layer ? Integer.compare(a.layer, b.layer) : a.sub != b.sub ? Integer.compare(a.sub, b.sub) : Long.compare(a.seq, b.seq));
        for (PobSg.Op o : ops) {
            g.setClip(o.vx, o.vy, o.vw, o.vh);
            float a = ((o.color >>> 24) & 255) / 255f;
            g.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, a));
            if (o.kind == PobSg.TEXT) {text(img, o); continue;}
            BufferedImage tex = o.img != null && o.img.valid ? texture(o.img, o.color) : null;
            if (o.kind == PobSg.IMAGE) {
                double x = o.vx + o.p[0], y = o.vy + o.p[1], ww = o.p[2], hh = o.p[3];
                if (tex == null) {
                    if (o.img == null) {g.setColor(new Color(o.color & 0xFFFFFF)); g.fillRect((int) Math.round(x), (int) Math.round(y), (int) Math.round(ww), (int) Math.round(hh));}
                    continue;
                }
                int tw = tex.getWidth(), th = tex.getHeight();
                g.drawImage(tex, (int) Math.round(x), (int) Math.round(y), (int) Math.round(x + ww), (int) Math.round(y + hh),
                    (int) Math.round(o.p[4] * tw), (int) Math.round(o.p[5] * th), (int) Math.round(o.p[6] * tw), (int) Math.round(o.p[7] * th), null);
            } else {
                double[] p = o.p;
                double[] xs = {p[0], p[2], p[4], p[6]}, ys = {p[1], p[3], p[5], p[7]};
                Path2D poly = new Path2D.Double();
                poly.moveTo(o.vx + xs[0], o.vy + ys[0]);
                for (int i = 1; i < 4; i++) poly.lineTo(o.vx + xs[i], o.vy + ys[i]);
                poly.closePath();
                if (tex == null) {
                    if (o.img == null) {g.setColor(new Color(o.color & 0xFFFFFF)); g.fill(poly);}
                    continue;
                }
                int tw = tex.getWidth(), th = tex.getHeight();
                AffineTransform at = new AffineTransform((xs[1] - xs[0]) / tw, (ys[1] - ys[0]) / tw, (xs[3] - xs[0]) / th, (ys[3] - ys[0]) / th, o.vx + xs[0], o.vy + ys[0]);
                java.awt.Shape old = g.getClip();
                g.clip(poly);
                g.drawImage(tex, at, null);
                g.setClip(old);
            }
        }
        g.dispose();
        return img;
    }

    private static final java.util.Map<PobSg.Image, BufferedImage> TEX = new java.util.IdentityHashMap<>();

    private static BufferedImage texture(PobSg.Image im, int tint) {
        BufferedImage t = TEX.get(im);
        if (t == null) {
            t = new BufferedImage(im.data.w, im.data.h, BufferedImage.TYPE_INT_ARGB);
            t.setRGB(0, 0, im.data.w, im.data.h, im.data.argb, 0, im.data.w);
            TEX.put(im, t);
        }
        int r = (tint >> 16) & 255, gg = (tint >> 8) & 255, b = tint & 255;
        if (r == 255 && gg == 255 && b == 255) return t;
        java.awt.image.RescaleOp op = new java.awt.image.RescaleOp(new float[]{r / 255f, gg / 255f, b / 255f, 1f}, new float[4], null);
        return op.filter(t, null);
    }

    private static void text(BufferedImage dst, PobSg.Op o) {
        int clipX0 = Math.max(0, o.vx), clipY0 = Math.max(0, o.vy), clipX1 = Math.min(dst.getWidth(), o.vx + o.vw), clipY1 = Math.min(dst.getHeight(), o.vy + o.vh);
        o.font.layout(o.height, o.text, o.vx + o.p[0], o.vy + o.p[1], o.color, (atlas, sx, sy, sw, sh, dx, dy, dw, dh, tint) -> {
            int x0 = (int) Math.floor(dx), y0 = (int) Math.floor(dy), x1 = (int) Math.ceil(dx + dw), y1 = (int) Math.ceil(dy + dh);
            int ta = (tint >>> 24) & 255, tr = (tint >> 16) & 255, tg = (tint >> 8) & 255, tb = tint & 255;
            for (int y = Math.max(y0, clipY0); y < Math.min(y1, clipY1); y++) {
                for (int x = Math.max(x0, clipX0); x < Math.min(x1, clipX1); x++) {
                    int u = sx + Math.min(sw - 1, (int) ((x - dx) / dw * sw)), v = sy + Math.min(sh - 1, (int) ((y - dy) / dh * sh));
                    if (u < 0 || v < 0 || u >= atlas.width || v >= atlas.height) continue;
                    int px = atlas.argb[v * atlas.width + u];
                    int cov = (px >>> 24) == 255 ? (px >> 16 & 255) : (px >>> 24);   // alpha when present, else luminance
                    int al = cov * ta / 255;
                    if (al == 0) continue;
                    int d = dst.getRGB(x, y);
                    int nr = ((d >> 16 & 255) * (255 - al) + tr * al) / 255, ng = ((d >> 8 & 255) * (255 - al) + tg * al) / 255, nb = ((d & 255) * (255 - al) + tb * al) / 255;
                    dst.setRGB(x, y, 0xFF000000 | nr << 16 | ng << 8 | nb);
                }
            }
        });
    }

    // ---------------------------------------------------------------------------------- scenario

    static void shot(File out, String name, int w, int h) throws Exception {
        List<PobSg.Op> ops = sg.drain();
        BufferedImage im = raster(new ArrayList<>(ops), w, h);
        ImageIO.write(im, "png", new File(out, name + ".png"));
        System.out.printf(Locale.ROOT, "  png %-14s %5d draw calls%n", name, ops.size());
    }

    static void report(String label, double[] ms, int ops) {
        System.out.printf(Locale.ROOT, "  %-10s first %7.1f ms | next: %s ms | last frame %d draw calls%n", label, ms[0],
            java.util.Arrays.stream(ms, 1, ms.length).mapToObj(d -> String.format(Locale.ROOT, "%.1f", d)).collect(java.util.stream.Collectors.joining(" ")), ops);
    }

    static double[] run(int n) {
        double[] ms = new double[n];
        for (int i = 0; i < n; i++) ms[i] = frame();
        return ms;
    }

    static long usedMb() {
        System.gc(); System.gc();
        Runtime r = Runtime.getRuntime();
        return (r.totalMemory() - r.freeMemory()) / (1024 * 1024);
    }

    public static void main(String[] args) throws Exception {
        System.setProperty("java.awt.headless", "true");
        File root = new File(args[0]), out = new File(args[1]);
        String xml = new String(Files.readAllBytes(new File(args[2]).toPath()), "UTF-8");
        int w = args.length > 3 ? Integer.parseInt(args[3]) : 1280, h = args.length > 4 ? Integer.parseInt(args[4]) : 720;
        out.mkdirs();
        long t0 = System.nanoTime();
        boot(root, out, w, h);
        long tBoot = System.nanoTime();
        call("OnInit");
        double init = (System.nanoTime() - tBoot) / 1e6;
        System.out.printf(Locale.ROOT, "boot (Launch.lua) %.0f ms, OnInit (Main.Init, data load) %.0f ms, heap after %d MB%n", (tBoot - t0) / 1e6, init, usedMb());
        if (prompt() != null) System.out.println("PROMPT: " + prompt());
        double[] ms = run(3);
        report("menu", ms, sg.ops.size());
        shot(out, "00-menu", w, h);
        if (prompt() != null) System.out.println("PROMPT after menu: " + prompt());

        LuaValue main = launch.get("main");
        main.get("SetMode").invoke(LuaValue.varargsOf(new LuaValue[]{main, LuaValue.valueOf("BUILD"), LuaValue.FALSE, LuaValue.valueOf("harness"), LuaValue.valueOf(xml)}));
        ms = run(4);
        report("build load", ms, sg.ops.size());
        if (prompt() != null) System.out.println("PROMPT after build: " + prompt());
        LuaValue build = main.get("modes").get("BUILD");
        System.out.println("  build.viewMode = " + build.get("viewMode") + ", heap " + usedMb() + " MB");
        String[] tabs = {"TREE", "SKILLS", "ITEMS", "CALCS", "CONFIG", "NOTES", "IMPORT", "PARTY", "COMPARE"};
        for (int i = 0; i < tabs.length; i++) {
            build.set("viewMode", LuaValue.valueOf(tabs[i]));
            ms = run(5);
            report(tabs[i], ms, sg.ops.size());
            shot(out, String.format("%02d-%s", i + 1, tabs[i].toLowerCase()), w, h);
            if (prompt() != null) {System.out.println("PROMPT in " + tabs[i] + ": " + prompt()); launch.set("promptMsg", LuaValue.NIL);}
        }
        // mouse: click the "Items" tab button through PoB's own input handling
        build.set("viewMode", LuaValue.valueOf("TREE"));
        run(3);
        LuaValue btn = build.get("controls").get("modeItems");
        Varargs pos = btn.get("GetPos").invoke(btn);
        Varargs sz = btn.get("GetSize").invoke(btn);
        double bx = pos.arg(1).todouble() + sz.arg(1).todouble() / 2, by = pos.arg(2).todouble() + sz.arg(2).todouble() / 2;
        sg.cursorX = bx; sg.cursorY = by;
        run(2);
        call("OnKeyDown", LuaValue.valueOf("LEFTBUTTON"), LuaValue.FALSE);
        run(1);
        call("OnKeyUp", LuaValue.valueOf("LEFTBUTTON"));
        run(2);
        System.out.println("  click on the Items tab at " + (int) bx + "," + (int) by + " → viewMode " + build.get("viewMode") + (build.get("viewMode").tojstring().equals("ITEMS") ? "  OK" : "  FAILED"));
        // dump the calculation output for the parity check against real LuaJIT
        LuaValue outTable = build.get("calcsTab").get("mainOutput");
        List<String> lines = new ArrayList<>();
        for (LuaValue k = LuaValue.NIL; !(k = outTable.next(k).arg1()).isnil(); ) {
            LuaValue v = outTable.get(k);
            if (v.type() == LuaValue.TNUMBER) lines.add(k.tojstring() + "\t" + v.todouble());
            else if (v.isboolean()) lines.add(k.tojstring() + "\t" + (v.toboolean() ? 1.0 : 0.0));
        }
        java.util.Collections.sort(lines);
        Files.write(new File(out, "ui-output.txt").toPath(), lines);
        System.out.printf(Locale.ROOT, "total Lua frame time %.0f ms over %d frames, final heap %d MB, JVM max %d MB%n", luaNanos / 1e6, frames, usedMb(), Runtime.getRuntime().maxMemory() / (1024 * 1024));
        System.out.println("missing images: " + sg.missing.size());
        for (int i = 0; i < Math.min(12, sg.missing.size()); i++) System.out.println("   " + sg.missing.get(i));
        System.out.println("SimpleGraphic calls (count, total ms inside Java):");
        for (java.util.Map.Entry<String, long[]> e : sg.stats.entrySet()) System.out.printf(Locale.ROOT, "   %-26s %9d  %8.1f ms%n", e.getKey(), e.getValue()[0], e.getValue()[1] / 1e6);
        System.exit(0);
    }
}
