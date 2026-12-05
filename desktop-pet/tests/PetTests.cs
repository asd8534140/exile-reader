// 桌寵動畫移植測試（原版 orange-maid）：29 動作完整性、時間軸、透明背景、快取上限、狀態機、點擊／拖曳連打、
// 圈圈選單邊界、DPI 縮放、長時間待機。全部本機執行，不連網、不呼叫任何 API。
using System;
using System.Collections.Generic;
using System.Drawing;
using System.Drawing.Imaging;
using System.IO;
using PoePet;

static class PT
{
    static int fail, pass;
    static void Ok(bool c, string name) { if (c) pass++; else { fail++; Console.WriteLine("FAIL: " + name); } }
    static void Eq(object a, object b, string name) { Ok(Equals(a, b), name + " (got '" + a + "', want '" + b + "')"); }
    static void Section(string s) { Console.WriteLine("-- " + s); }

    // 原版 manifest 的 29 個動作：frames, total_ms, mode（Android 1.29.12 orange-maid）
    static readonly string[] Expected = {
        "idle:30:3300:loop","breathe:24:2640:loop","blink:16:800:once","sleep:24:3600:loop","coax:28:2520:once","shy:28:2800:once",
        "think:17:1870:loop","happy:32:2310:once","angry:25:2280:once","tea:36:3405:once","talk:33:3000:once","sit_spin:32:2560:once",
        "lean_dance:56:5600:once","wave:61:3812:once","jelly_bounce:48:4000:loop","reading:3:1880:loop","searching:3:1370:loop",
        "busy:5:970:loop","asking:3:590:hold","error:5:1110:once","drag:2:340:hold","land:5:570:once","listening:3:610:hold",
        "sleep_enter:5:910:once","wake:7:1305:once","look_around:5:1060:once","yawn:5:1180:once","stretch:5:1065:once","startled:4:565:once" };

    static string Dir()
    {
        foreach (string p in new string[] { "data/pet", "../data/pet" }) if (File.Exists(Path.Combine(p, "manifest.json"))) return Path.GetFullPath(p);
        throw new FileNotFoundException("data/pet");
    }

    static bool AnyOpaque(BitmapData d, Rectangle r, int minAlpha)
    {
        for (int y = r.Top; y < r.Bottom; y++)
            for (int x = r.Left; x < r.Right; x++)
                if (System.Runtime.InteropServices.Marshal.ReadByte(d.Scan0, y * d.Stride + x * 4 + 3) >= minAlpha) return true;
        return false;
    }

    static void Main()
    {
        string dir = Dir();
        SpriteManifest m = SpriteManifest.Load(dir);

        Section("29 個動作完整性");
        Eq(m.Actions.Count, 29, "29 actions");
        Eq(m.Tile, 192, "tile 192"); Eq(m.Height, 192, "tile height 192"); Eq(m.AnchorX, 96, "anchor x"); Eq(m.AnchorY, 180, "anchor y");
        foreach (string e in Expected)
        {
            string[] p = e.Split(':');
            SpriteAction a;
            if (!m.Actions.TryGetValue(p[0], out a)) { Ok(false, "action exists: " + p[0]); continue; }
            Eq(a.Frames.Count, int.Parse(p[1]), p[0] + " frame count");
            Eq(a.TotalMs, long.Parse(p[2]), p[0] + " total ms");
            Eq(a.Mode, p[3], p[0] + " mode");
            long sum = 0; foreach (SpriteFrame f in a.Frames) sum += f.Ms;
            Eq(sum, a.TotalMs, p[0] + " frames sum = total");
        }
        string zh = File.ReadAllText(Path.Combine(dir, "actions-zh.tsv"));
        foreach (string id in m.Order) Ok(zh.Contains(id + "\t"), "zh name for " + id);

        Section("圖集檔案、尺寸、frame rect、透明背景");
        var pageSeen = new HashSet<string>();
        int framesChecked = 0, bg = 0;
        foreach (string id in m.Order)
        {
            SpriteAction a = m.Actions[id];
            var bmps = new Dictionary<int, Bitmap>(); var datas = new Dictionary<int, BitmapData>();
            for (int pi = 0; pi < a.Pages.Count; pi++)
            {
                string path = Path.Combine(dir, a.Pages[pi]);
                Ok(File.Exists(path), id + " page file " + a.Pages[pi]);
                if (!File.Exists(path)) continue;
                var b = new Bitmap(path);
                bmps[pi] = b;
                Ok(b.Width <= 1152 && b.Height <= 768 && b.Width % 192 == 0 && b.Height % 192 == 0, id + " page size " + b.Width + "x" + b.Height);
                Ok(Image.IsAlphaPixelFormat(b.PixelFormat), id + " png has alpha");
                datas[pi] = b.LockBits(new Rectangle(0, 0, b.Width, b.Height), ImageLockMode.ReadOnly, PixelFormat.Format32bppArgb);
                pageSeen.Add(a.Pages[pi]);
            }
            foreach (SpriteFrame f in a.Frames)
            {
                framesChecked++;
                if (!bmps.ContainsKey(f.Page)) { Ok(false, id + " frame page index"); continue; }
                Bitmap b = bmps[f.Page];
                bool inside = f.W == 192 && f.H == 192 && f.X >= 0 && f.Y >= 0 && f.X + f.W <= b.Width && f.Y + f.H <= b.Height && f.X % 192 == 0 && f.Y % 192 == 0;
                if (!inside) Ok(false, id + " frame rect inside page");
                BitmapData d = datas[f.Page];
                var r = new Rectangle(f.X, f.Y, f.W, f.H);
                if (!AnyOpaque(d, r, 200)) Ok(false, id + " frame has character pixels");
                // 四個角必須是透明（背景透明，沒有被填色）
                int[][] corners = { new int[] { 0, 0 }, new int[] { 191, 0 }, new int[] { 0, 191 }, new int[] { 191, 191 } };
                foreach (int[] c in corners)
                    if (System.Runtime.InteropServices.Marshal.ReadByte(d.Scan0, (f.Y + c[1]) * d.Stride + (f.X + c[0]) * 4 + 3) != 0) { bg++; break; }
            }
            foreach (int k in datas.Keys) bmps[k].UnlockBits(datas[k]);
            foreach (Bitmap b in bmps.Values) b.Dispose();
        }
        Ok(framesChecked > 500, "checked frames: " + framesChecked);
        Eq(bg, 0, "no frame has opaque corner (transparent background everywhere)");
        Eq(pageSeen.Count, 39, "39 atlas pages referenced");
        Eq(Directory.GetFiles(dir, "*.png").Length, 39, "39 png files shipped");

        Section("時間軸（frameAt / untilNext）與點擊 Q 彈");
        SpriteAction loop = m.Actions["idle"], once = m.Actions["blink"], hold = m.Actions["drag"];
        Eq(SpriteManifest.FrameAt(loop, 0), 0, "loop t=0");
        Eq(SpriteManifest.FrameAt(loop, 3300), 0, "loop wraps");
        Eq(SpriteManifest.FrameAt(loop, 3300 + 111), 1, "loop second frame after wrap");
        Eq(SpriteManifest.FrameAt(once, 799), 15, "once last frame");
        Eq(SpriteManifest.FrameAt(once, 800), -1, "once finished = -1");
        Eq(SpriteManifest.FrameAt(hold, 99999), 1, "hold stays on last frame");
        Eq(SpriteManifest.UntilNext(hold, 99999), long.MaxValue, "hold needs no redraw");
        Eq(SpriteManifest.UntilNext(once, 800), 0L, "once finished: 0");
        Eq(SpriteManifest.UntilNext(loop, 50), 60L, "until next frame");
        SpriteAction tap = SpriteManifest.TapExcerpt(m.Actions["jelly_bounce"], 12);
        Eq(tap.Frames.Count, 6, "tap = 6 frames"); Eq(tap.TotalMs, 500L, "tap = 500 ms"); Eq(tap.Mode, "once", "tap plays once");
        Ok(tap.Frames[0] == m.Actions["jelly_bounce"].Frames[12] && tap.Frames[5] == m.Actions["jelly_bounce"].Frames[17], "tap uses original frames 12..17 (no redraw)");

        Section("按需載入與有限快取");
        long memBefore = GC.GetTotalMemory(true);
        var cache = new PageCache(dir, 6) { Synchronous = true };
        var keep = new HashSet<string>();
        int maxCount = 0;
        foreach (string id in m.Order)
            foreach (string pg in m.Actions[id].Pages) { cache.Request(pg, keep); maxCount = Math.Max(maxCount, cache.Count); }
        Ok(maxCount <= 6, "cache never exceeds capacity: " + maxCount);
        Eq(cache.Count, 6, "cache holds capacity at the end");
        cache.Trim(null); Eq(cache.Count, 0, "trim releases all");
        cache.Request("idle-0.png", null); cache.Request("idle-1.png", null);
        cache.Trim(new HashSet<string> { "idle-0.png" }); Eq(cache.Count, 1, "trim keeps requested pages");
        cache.Request("nope.png", null); Ok(cache.Failed, "missing page marks failure, no exception");
        cache.Dispose();

        Section("播放器：防閃爍、播完、記憶體");
        var sp = new PetSprite(m, new PageCache(dir, 6) { Synchronous = true });
        var cv = new Bitmap(192, 192, PixelFormat.Format32bppArgb);
        long t0 = 1000;
        sp.Play("idle", t0, false, false);
        long w;
        using (Graphics g = Graphics.FromImage(cv)) w = sp.Draw(g, new Rectangle(0, 0, 192, 192), t0);
        Ok(w >= 16 && w <= 120, "idle schedules next frame: " + w);
        var bd = cv.LockBits(new Rectangle(0, 0, 192, 192), ImageLockMode.ReadOnly, PixelFormat.Format32bppArgb);
        Ok(AnyOpaque(bd, new Rectangle(0, 0, 192, 192), 200), "idle draws the character"); cv.UnlockBits(bd);
        // 播完：blink once
        sp.Play("blink", t0, true, false);
        bool finished = false; long now = t0;
        for (int i = 0; i < 100 && !finished; i++) { using (Graphics g = Graphics.FromImage(cv)) sp.Draw(g, new Rectangle(0, 0, 192, 192), now); finished = sp.Finished; now += 50; }
        Ok(finished, "once action reports finished");
        // hold 不結束
        sp.Play("drag", now, false, false);
        for (int i = 0; i < 20; i++) { using (Graphics g = Graphics.FromImage(cv)) w = sp.Draw(g, new Rectangle(0, 0, 192, 192), now); now += 200; }
        Ok(!sp.Finished && w == long.MaxValue, "hold stays on last frame");
        // 點擊 Q 彈：0.5 秒後結束
        sp.Play("jelly_bounce", now, true, true);
        long start = now; bool tapDone = false;
        for (int i = 0; i < 100 && !tapDone; i++) { using (Graphics g = Graphics.FromImage(cv)) sp.Draw(g, new Rectangle(0, 0, 192, 192), now); tapDone = sp.Finished; now += 16; }
        Ok(tapDone && now - start >= 500 && now - start < 700, "tap bounce finishes in ~0.5 s: " + (now - start) + " ms");
        // 切換動作時圖還沒載入：保留上一幀（非同步快取）
        var slow = new PetSprite(m, new PageCache(dir, 6));   // 非同步
        slow.Cache.Request("idle-0.png", null); System.Threading.Thread.Sleep(600);
        slow.Play("idle", 0, false, false);
        using (Graphics g = Graphics.FromImage(cv)) { g.Clear(Color.Transparent); slow.Draw(g, new Rectangle(0, 0, 192, 192), 0); }
        slow.Play("lean_dance", 100, true, false);   // lean_dance-0 尚未載入
        using (Graphics g = Graphics.FromImage(cv)) { g.Clear(Color.Transparent); w = slow.Draw(g, new Rectangle(0, 0, 192, 192), 100); }
        bd = cv.LockBits(new Rectangle(0, 0, 192, 192), ImageLockMode.ReadOnly, PixelFormat.Format32bppArgb);
        Ok(AnyOpaque(bd, new Rectangle(0, 0, 192, 192), 200), "previous frame kept while next sheet decodes (no blink-out)"); cv.UnlockBits(bd);
        Ok(w == 125, "waiting for sheet: retry in 125 ms (" + w + ")");
        System.Threading.Thread.Sleep(900);
        using (Graphics g = Graphics.FromImage(cv)) slow.Draw(g, new Rectangle(0, 0, 192, 192), 200);
        Ok(slow.CurrentId == "lean_dance", "new action starts after its sheet is ready");
        slow.Dispose();
        // 全部 29 個動作各播一遍：快取不超過上限、記憶體有界
        int maxC = 0;
        foreach (string id in m.Order)
        {
            sp.Play(id, now, id != "idle" && id != "breathe" && id != "sleep", false);
            for (int i = 0; i < 40; i++) { using (Graphics g = Graphics.FromImage(cv)) sp.Draw(g, new Rectangle(0, 0, 192, 192), now); now += 140; maxC = Math.Max(maxC, sp.Cache.Count); }
        }
        Ok(maxC <= 6, "all 29 actions played, cache count max " + maxC);
        GC.Collect(); GC.WaitForPendingFinalizers(); GC.Collect();
        long grown = GC.GetTotalMemory(true) - memBefore;
        Ok(grown < 80L * 1024 * 1024, "managed memory after all actions < 80 MB (+" + grown / 1024 / 1024 + " MB)");
        sp.Release(); Eq(sp.Cache.Count, 0, "release (hidden / screen off) frees all sheets");
        RectangleF vb = sp.VisibleBounds(new Rectangle(0, 0, 192, 192)); Ok(vb.IsEmpty, "no visible bounds after release");
        sp.Play("idle", now, false, false);
        using (Graphics g = Graphics.FromImage(cv)) sp.Draw(g, new Rectangle(0, 0, 192, 192), now);
        vb = sp.VisibleBounds(new Rectangle(0, 0, 192, 192));
        Ok(vb.Width > 40 && vb.Height > 60 && vb.Right <= 192 && vb.Bottom <= 192, "visible bounds of the character: " + vb);
        sp.Dispose();

        Section("待機輪播（洗牌）");
        var rnd = new Random(7);
        var mo = new PetMotion(rnd);
        string prev = null; bool bad = false;
        for (int round = 0; round < 50; round++)
        {
            var got = new HashSet<string>();
            for (int i = 0; i < 8; i++)
            {
                string a = mo.Next();
                if (!got.Add(a)) bad = true;
                if (!m.Actions.ContainsKey(a)) bad = true;
                if (i == 0 && prev != null && a == prev) bad = true;
                prev = a;
            }
        }
        Ok(!bad, "every 8 picks are a full shuffle, no immediate repeat across rounds, all exist in manifest");
        long gmin = long.MaxValue, gmax = 0;
        for (int i = 0; i < 500; i++) { long g2 = mo.GapMillis(28); gmin = Math.Min(gmin, g2); gmax = Math.Max(gmax, g2); }
        Ok(gmin >= 23800 - 1 && gmax <= 32200 + 1, "gap 28 s * 0.85..1.15: " + gmin + ".." + gmax);
        Ok(mo.GapMillis(1) >= 12000 * 0.85 - 1 && mo.GapMillis(999) <= 90000 * 1.15 + 1, "gap clamps to 12..90 s");

        Section("狀態機：待機、點擊、拖曳、睡眠、喚醒、狀態動畫");
        PetController.HasClip has = delegate (string id) { return m.Actions.ContainsKey(id); };
        long T = 0;
        var c1 = new PetController(has, new PetMotion(new Random(3)), T);
        ClipStart s = c1.Update(T, false);
        Ok(s != null && s.Id == "idle" && s.Once, "starts idle (once, so rotation can interleave)");
        Ok(c1.Update(T + 16, false) == null, "nothing new while idle plays");
        // 輪播
        long next = 0; string motionId = null;
        for (long t = 100; t < 120000 && motionId == null; t += 100) { ClipStart q = c1.Update(t, true); if (q != null && q.Id != "idle") { motionId = q.Id; next = t; } }
        Ok(motionId != null && next >= 20000 && next <= 28000, "idle rotation fires after 28 s x 0.85 x (0.85..1.15): " + motionId + " @" + next);
        // 選單開啟：不輪播、不睡著
        c1.SetMenuOpen(true, next);
        bool anyMotion = false;
        for (long t = next + 100; t < next + 700000; t += 1000) { ClipStart q = c1.Update(t, true); if (q != null && q.Id != "idle") anyMotion = true; }
        Ok(!anyMotion && !c1.Asleep, "menu open: no rotation, no sleep");
        c1.SetMenuOpen(false, next + 700000);
        // 點擊 Q 彈
        long tt = next + 700000;
        Ok(c1.PlayTap(tt), "tap accepted");
        s = c1.Update(tt, false);
        Ok(s != null && s.Id == "jelly_bounce" && c1.ShortTap, "tap starts jelly_bounce (excerpt)");
        Ok(c1.AfterDraw(true) && !c1.PlayingClip, "tap ends when the excerpt finishes");
        s = c1.Update(tt + 50, true);
        Ok(s != null && s.Id == "idle", "back to idle after tap");
        // 快速連續點擊／拖曳：不例外、狀態一致
        bool boom = false;
        try
        {
            for (int i = 0; i < 500; i++)
            {
                long tn = tt + 100 + i * 7;
                switch (i % 5)
                {
                    case 0: c1.PlayTap(tn); break;
                    case 1: c1.SetPose(Pose.Drag, 0, tn); break;
                    case 2: c1.SetPose(Pose.Land, 0, tn); break;
                    case 3: c1.PlayClip("wave", tn); break;
                    default: c1.Poke(tn); break;
                }
                c1.Update(tn, i % 3 == 0); c1.AfterDraw(i % 4 == 0);
            }
        }
        catch (Exception ex) { boom = true; Console.WriteLine(ex); }
        Ok(!boom, "500 rapid taps/drags/pokes: no exception");
        c1.CancelClip(); c1.SetPose(Pose.Idle, 0, tt + 5000);
        s = c1.Update(tt + 5000, true); Ok(s != null && has(s.Id), "state still valid after spam");
        // 拖曳 → 落地 → 待機
        c1.SetPose(Pose.Drag, 0, 1000000); s = c1.Update(1000000, false); Eq(s == null ? "" : s.Id, "drag", "drag pose plays 'drag'");
        c1.SetPose(Pose.Land, 0, 1000500); s = c1.Update(1000500, false); Eq(s == null ? "" : s.Id, "land", "release plays 'land'");
        s = c1.Update(1001000, true); Eq(s == null ? "" : s.Id, "idle", "after land back to idle");
        // 狀態動畫
        c1.SetPose(Pose.Searching, 0, 1100000); Eq(c1.Update(1100000, false).Id, "searching", "price search → searching");
        Ok(c1.Update(1100100, false) == null, "same pose again does not restart (no flicker)");
        c1.SetPose(Pose.Searching, 0, 1100200); Ok(c1.Update(1100200, false) == null, "re-asserting same pose: still no restart");
        c1.SetPose(Pose.Think, 0, 1100300); Eq(c1.Update(1100300, false).Id, "think", "buy → think");
        c1.SetPose(Pose.Happy, 1400, 1100400); Eq(c1.Update(1100400, false).Id, "happy", "success → happy");
        s = c1.Update(1100400 + 1500, false); Eq(s == null ? "" : s.Id, "idle", "happy pose expires after 1.4 s");
        c1.SetPose(Pose.Error, 0, 1200000); Eq(c1.Update(1200000, false).Id, "error", "failure → error");
        c1.SetPose(Pose.Reading, 2500, 1300000); Eq(c1.Update(1300000, false).Id, "reading", "item copied → reading");
        // 睡眠與喚醒
        var d1 = new PetController(has, new PetMotion(new Random(5)), 0);
        d1.Update(0, false);
        s = d1.Update(PetMath.SleepAfterMs - 1, true); Ok(s == null || s.Id != "sleep_enter", "no sleep before 10 min");
        d1.Poke(PetMath.SleepAfterMs - 1);
        long late = PetMath.SleepAfterMs - 1 + PetMath.SleepAfterMs;
        s = d1.Update(late, true); Eq(s == null ? "" : s.Id, "sleep_enter", "10 min idle → sleep_enter (once)");
        Ok(d1.Asleep, "asleep");
        s = d1.Update(late + 1000, true); Ok(s != null && s.Id == "sleep" && !s.Once, "then sleep loops");
        Ok(d1.Update(late + 5000, false) == null, "sleep keeps looping, no restart");
        d1.Poke(late + 6000); Ok(!d1.Asleep, "touch wakes up");
        s = d1.Update(late + 6000, false); Ok(s != null && s.Id == "wake" && s.Once, "wake plays once");
        s = d1.Update(late + 7500, true); Eq(s == null ? "" : s.Id, "idle", "after wake back to idle");
        // 睡眠中被點擊 / 被拖曳
        var e2 = new PetController(has, new PetMotion(new Random(9)), 0);
        e2.Update(0, false); e2.Update(PetMath.SleepAfterMs + 5, true); e2.Update(PetMath.SleepAfterMs + 1000, true);
        Ok(e2.Asleep, "asleep again"); e2.PlayTap(PetMath.SleepAfterMs + 2000);
        Ok(!e2.Asleep && e2.Update(PetMath.SleepAfterMs + 2000, false).Id == "jelly_bounce", "tap while asleep wakes straight into the bounce");
        // 24 小時待機模擬：每次重畫都是合法動作，睡著後不再做輪播；呼叫次數有界
        var z = new PetController(has, new PetMotion(new Random(11)), 0);
        long vt = 0; int starts = 0; bool illegal = false; int sleepStarts = 0;
        long playUntil = 0; bool playing = false, looping = false;
        while (vt < 24L * 3600 * 1000)
        {
            bool fin = playing && !looping && vt >= playUntil;
            ClipStart q = z.Update(vt, fin);
            if (q != null)
            {
                starts++; if (!has(q.Id)) illegal = true; if (q.Id == "sleep") sleepStarts++;
                SpriteAction ac = m.Actions[q.Id];
                playing = true; looping = !q.Once && ac.Mode == "loop"; playUntil = vt + ac.TotalMs;
            }
            vt += 100;
        }
        Ok(!illegal, "24 h idle: only legal actions");
        Ok(z.Asleep, "24 h idle: asleep, not stuck rotating"); Ok(starts < 600 && sleepStarts == 1, "24 h idle: bounded work (" + starts + " starts, sleep started " + sleepStarts + "x)");

        Section("圈圈選單邊界與縮放（任意位置、任意螢幕、不超出）");
        int[][] screens = { new int[] { 800, 600 }, new int[] { 1366, 768 }, new int[] { 1920, 1080 }, new int[] { 2560, 1440 }, new int[] { 3840, 2160 } };
        double[] scales = { 1.0, 1.25, 1.5, 2.0 };
        int combos = 0, notFit = 0; bool outside = false, overlap = false, exitBad = false;
        foreach (int[] sc in screens)
            foreach (double k in scales)
            {
                int btn = (int)Math.Round(48 * k), margin = (int)Math.Round(4 * k), ew = (int)Math.Round(64 * k), eh = (int)Math.Round(40 * k);
                int petPx = PetMath.SpritePx(PetMath.Medium, k), hw = (int)(petPx * 0.3), hh = (int)(petPx * 0.42);
                if (sc[0] < 1000 && k > 1.25) continue;   // 800x600 配 150%+ 本來就不實際
                for (int gx = 0; gx <= 10; gx++)
                    for (int gy = 0; gy <= 10; gy++)
                    {
                        int cx = hw + (sc[0] - 2 * hw) * gx / 10, cy = hh + (sc[1] - 2 * hh) * gy / 10;
                        PetRingLayout L = PetRingLayout.Compute(cx, cy, hw, hh, btn, 0, margin, ew, eh, 6, 0, 0, sc[0], sc[1]);
                        combos++;
                        if (!L.Fits) { notFit++; continue; }
                        if (L.WindowX < 0 || L.WindowY < 0 || L.WindowX + L.WindowW > sc[0] || L.WindowY + L.WindowH > sc[1]) outside = true;
                        foreach (int[] b in L.Buttons)
                            if (b[0] - btn / 2 < 0 || b[0] + btn / 2 > L.WindowW || b[1] - btn / 2 < 0 || b[1] + btn / 2 > L.WindowH) outside = true;
                        for (int i = 0; i < L.Buttons.Length; i++)
                            for (int j = i + 1; j < L.Buttons.Length; j++)
                            {
                                double dx = L.Buttons[i][0] - L.Buttons[j][0], dy = L.Buttons[i][1] - L.Buttons[j][1];
                                if (Math.Sqrt(dx * dx + dy * dy) < btn * 0.9) overlap = true;
                            }
                        if (L.ExitX - ew / 2 < 0 || L.ExitX + ew / 2 > L.WindowW || L.ExitY < 0 || L.ExitY + eh > L.WindowH) exitBad = true;
                    }
            }
        Ok(combos > 1000, "layout combos tested: " + combos);
        Eq(notFit, 0, "ring always fits on realistic screens (corners/edges included)");
        Ok(!outside, "buttons and window stay inside the screen");
        Ok(!overlap, "buttons never overlap each other");
        Ok(!exitBad, "離開 pill stays inside the ring window");
        // 極小螢幕：不丟例外、視窗仍在範圍內
        bool tinyOk = true;
        try
        {
            PetRingLayout L = PetRingLayout.Compute(150, 100, 40, 50, 48, 0, 4, 64, 40, 6, 0, 0, 320, 240);
            tinyOk = L.WindowX >= 0 && L.WindowY >= 0 && L.WindowX + L.WindowW <= 320 && L.WindowY + L.WindowH <= 240;
        }
        catch (Exception) { tinyOk = false; }
        Ok(tinyOk, "tiny screen: no crash, window clamped");
        // 桌寵貼角落時，圈圈朝畫面內展開（不把桌寵推走）
        PetRingLayout corner = PetRingLayout.Compute(40, 50, 40, 50, 48, 0, 4, 64, 40, 6, 0, 0, 1920, 1080);
        Ok(corner.Fits && corner.Direction >= -45 && corner.Direction <= 135, "pet in top-left corner: ring opens toward the screen (dir " + corner.Direction + ")");
        PetRingLayout mid = PetRingLayout.Compute(900, 600, 40, 50, 48, 0, 4, 64, 40, 6, 0, 0, 1920, 1080);
        Eq(mid.Direction, -90, "pet mid-screen: ring opens above the head");

        Section("Windows 顯示縮放比例（DPI）");
        Eq(PetMath.SpritePx(PetMath.Small, 1.0), 120, "small @100%"); Eq(PetMath.SpritePx(PetMath.Medium, 1.0), 150, "medium @100%"); Eq(PetMath.SpritePx(PetMath.Large, 1.0), 192, "large @100% = original 192 px");
        Eq(PetMath.SpritePx(PetMath.Medium, 1.25), 188, "medium @125%"); Eq(PetMath.SpritePx(PetMath.Medium, 1.5), 225, "medium @150%");
        Eq(PetMath.SpritePx(PetMath.Large, 2.0), 384, "large @200% (2x, still sharp)"); Eq(PetMath.SpritePx(PetMath.Medium, 99), 600, "absurd dpi clamped to 4x");
        Eq(PetMath.Alpha(10), 0.4f, "alpha clamps to 40%"); Eq(PetMath.Alpha(250), 1f, "alpha clamps to 100%");
        // 各縮放下畫出來的角色仍有內容、且為透明背景
        var spd = new PetSprite(m, new PageCache(dir, 6) { Synchronous = true });
        foreach (double k in scales)
        {
            int px = PetMath.SpritePx(PetMath.Medium, k);
            using (var b2 = new Bitmap(px, px, PixelFormat.Format32bppArgb))
            {
                spd.Play("idle", 0, false, false);
                using (Graphics g = Graphics.FromImage(b2)) { g.Clear(Color.Transparent); spd.Draw(g, new Rectangle(0, 0, px, px), 0); }
                var bd2 = b2.LockBits(new Rectangle(0, 0, px, px), ImageLockMode.ReadOnly, PixelFormat.Format32bppArgb);
                bool content = AnyOpaque(bd2, new Rectangle(0, 0, px, px), 200);
                bool cornerClear = System.Runtime.InteropServices.Marshal.ReadByte(bd2.Scan0, 3) == 0;
                b2.UnlockBits(bd2);
                Ok(content && cornerClear, "render @" + k + " (" + px + " px): character visible, background transparent");
            }
        }
        spd.Dispose();

        Section("編年史（既有資料）");
        string status;
        var db = StatDb.Parse("{\"result\":[{\"id\":\"explicit\",\"label\":\"Explicit\",\"entries\":[{\"id\":\"explicit.stat_3299347043\",\"text\":\"+# to maximum Life\",\"type\":\"explicit\"},{\"id\":\"explicit.stat_3372524247\",\"text\":\"+#% to Fire Resistance\",\"type\":\"explicit\"}]}]}");
        string txt = ReaderText.Build(db, "maximum life", 8, out status);
        Ok(txt.Contains("maximum Life") && txt.Contains("T1") && txt.Contains("iLv"), "chronicle lists tiers for Life");
        Ok(status.Contains("找到 1"), "chronicle status: " + status);
        txt = ReaderText.Build(db, "zzzz", 8, out status); Ok(txt.Length == 0 && status.Contains("找不到"), "chronicle: no match handled");
        txt = ReaderText.Build(null, "life", 8, out status); Ok(txt.Length == 0 && status.Length > 0, "chronicle: empty db handled");

        Console.WriteLine("pass=" + pass + " fail=" + fail);
        Environment.Exit(fail == 0 ? 0 : 1);
    }
}
