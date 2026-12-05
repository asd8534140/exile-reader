// 桌寵的純邏輯（不含 WinForms）：尺寸、待機動作洗牌輪播、姿勢／睡眠／點擊狀態機、圈圈選單排列。
// 移植自 Android 1.29.12：PetMath.java、PetMotion.java、PetView.java（姿勢與計時）、PetRingLayout.java。
using System;
using System.Collections.Generic;

namespace PoePet
{
    public static class PetMath
    {
        public const int Small = 0, Medium = 1, Large = 2;
        /// <summary>閒置這麼久（無觸控、無事件）就睡著。</summary>
        public const long SleepAfterMs = 10 * 60 * 1000L;
        /// <summary>1.29.2：動作播放 1.1 倍速，切換動作間隔 ×0.85。</summary>
        public const double PlaySpeed = 1.1, GapScale = 0.85;
        public const int MinSeconds = 12, MaxSeconds = 90, DefaultSeconds = 28;

        /// <summary>桌寵畫格邊長（像素，100% 縮放）：小 120／中 150／大 192（＝原圖 1:1）。</summary>
        public static int SpritePx(int size, double dpiScale)
        {
            int basePx = size <= Small ? 120 : size >= Large ? 192 : 150;
            return (int)Math.Round(basePx * Math.Max(0.5, Math.Min(4.0, dpiScale)));
        }

        public static float Alpha(int percent) { return Math.Max(40, Math.Min(100, percent)) / 100f; }
        public static int NormalizeSeconds(int s) { return Math.Max(MinSeconds, Math.Min(MaxSeconds, s)); }
        public static int Clamp(int v, int lo, int hi) { return Math.Max(lo, Math.Min(hi, v)); }
    }

    /// <summary>待機小動作：整組洗牌後輪播，同一輪不重複，且新一輪不會和上一輪最後一個相同。</summary>
    public class PetMotion
    {
        static readonly string[] Maid = { "breathe", "blink", "wave", "tea", "stretch", "look_around", "reading", "yawn" };
        readonly Random random;
        readonly List<string> actions = new List<string>(Maid);
        int cursor;
        string last;

        public PetMotion(Random random) { this.random = random; cursor = actions.Count; }

        public string Next()
        {
            if (cursor >= actions.Count)
            {
                for (int i = actions.Count - 1; i > 0; i--) { int j = random.Next(i + 1); string t = actions[i]; actions[i] = actions[j]; actions[j] = t; }
                if (actions.Count > 1 && actions[0] == last) { string t = actions[0]; actions[0] = actions[1]; actions[1] = t; }
                cursor = 0;
            }
            last = actions[cursor++];
            return last;
        }

        public long GapMillis(int seconds)
        {
            return (long)Math.Round(PetMath.NormalizeSeconds(seconds) * 1000 * (0.85 + 0.30 * random.NextDouble()));
        }
    }

    public enum Pose { Idle, Think, Searching, Happy, Drag, Land, Error, Wave, Reading }

    public class ClipStart
    {
        public string Id; public bool Once;
    }

    /// <summary>
    /// 桌寵的狀態機（PetView 的姿勢、點擊、睡眠與待機輪播）。完全由外部時鐘驅動，方便測試。
    /// </summary>
    public class PetController
    {
        public delegate bool HasClip(string id);
        readonly HasClip has;
        readonly PetMotion motion;
        public Pose Pose = Pose.Idle;
        long poseUntil;
        public string SelectedClip;
        public bool ShortTap;
        public bool Asleep;
        public bool Rotation = true, MenuOpen;
        public int RotationSeconds = PetMath.DefaultSeconds;
        public string Shown = "";
        long lastActive, nextMotion, tapDeadline;
        ClipStart pending;
        public string IdleId = "idle";

        public PetController(HasClip has, PetMotion motion, long now) { this.has = has; this.motion = motion; lastActive = now; }

        string Resolve(string id) { return has(id) ? id : IdleId; }
        void ScheduleMotion(long now) { nextMotion = now + (long)Math.Round(motion.GapMillis(RotationSeconds) * PetMath.GapScale); }

        public void Poke(long now)
        {
            lastActive = now; ScheduleMotion(now);
            if (Asleep) { Asleep = false; pending = new ClipStart { Id = Resolve("wake"), Once = true }; }
        }

        public void SetMenuOpen(bool open, long now) { if (MenuOpen == open) return; MenuOpen = open; Poke(now); }

        public void ConfigureRotation(bool enabled, int seconds, long now)
        {
            Rotation = enabled; RotationSeconds = PetMath.NormalizeSeconds(seconds); ScheduleMotion(now);
            if (!enabled && Asleep) Poke(now);
            if (Pose == Pose.Idle && Shown == IdleId) Shown = "";
        }

        public void SetPose(Pose next, long millis, long now)
        {
            // 同一姿勢再次要求：什麼都不重啟（防閃爍）
            if (next == Pose && next != Pose.Idle && millis == 0 && poseUntil == 0 && SelectedClip == null && Shown.Length > 0) { Poke(now); return; }
            CancelClip();
            Pose = next; poseUntil = millis > 0 ? now + millis : 0;
            if (next != Pose.Idle) Poke(now);
            Shown = "";
        }

        public bool PlayingClip { get { return SelectedClip != null; } }

        public bool PlayClip(string id, long now)
        {
            if (!has(id)) return false;
            Asleep = false; pending = null; Poke(now);
            Pose = Pose.Idle; poseUntil = 0; SelectedClip = id; ShortTap = false; Shown = "";
            return true;
        }

        /// <summary>點擊：播 Q 彈（取 6 格 0.5 秒），1.25 秒內沒播完也會結束（tapWatchdog）。</summary>
        public bool PlayTap(long now)
        {
            if (!PlayClip("jelly_bounce", now)) return false;
            ShortTap = true; tapDeadline = now + 1250;
            return true;
        }

        public void CancelClip() { if (SelectedClip != null) Shown = ""; SelectedClip = null; ShortTap = false; }

        static string ActionFor(Pose p)
        {
            switch (p)
            {
                case Pose.Think: return "think";
                case Pose.Searching: return "searching";
                case Pose.Happy: return "happy";
                case Pose.Drag: return "drag";
                case Pose.Land: return "land";
                case Pose.Error: return "error";
                case Pose.Wave: return "wave";
                case Pose.Reading: return "reading";
                default: return "idle";
            }
        }

        /// <summary>每次重畫前呼叫；回傳要開始播的動作，沒有就 null。finished＝目前這段已播完。</summary>
        public ClipStart Update(long now, bool finished)
        {
            if (poseUntil > 0 && now >= poseUntil) { Pose = Pose.Idle; poseUntil = 0; Shown = ""; }
            if (ShortTap && now >= tapDeadline) { CancelClip(); }
            if (pending != null) { ClipStart p = pending; pending = null; Shown = Resolve(p.Id); return new ClipStart { Id = Shown, Once = p.Once }; }
            if (SelectedClip != null)
            {
                if (SelectedClip != Shown) return Start(SelectedClip, true);
                return null;
            }
            if (Shown.Length == 0 || finished)
            {
                if (Asleep) return Start("sleep", false);
                if (Pose != Pose.Idle && finished) { Pose = Pose.Idle; poseUntil = 0; }
                bool free = Pose == Pose.Idle && Rotation && !MenuOpen;
                if (free && now - lastActive >= PetMath.SleepAfterMs) { Asleep = true; return Start("sleep_enter", true); }
                if (free && now >= nextMotion && nextMotion != 0) { ClipStart s = Start(motion.Next(), true); ScheduleMotion(now); return s; }
                if (nextMotion == 0) ScheduleMotion(now);
                return Start(ActionFor(Pose), free);
            }
            return null;
        }

        ClipStart Start(string id, bool once) { Shown = Resolve(id); return new ClipStart { Id = Shown, Once = once }; }

        /// <summary>畫完後呼叫：選播的動作播完就結束。</summary>
        public bool AfterDraw(bool finished)
        {
            if (SelectedClip != null && finished) { CancelClip(); return true; }
            return false;
        }

        public bool HasPoseTimer { get { return poseUntil > 0; } }
        public long PoseUntil { get { return poseUntil; } }
    }

    /// <summary>
    /// 圈圈選單排列（純計算）。圈圈貼著角色排成一段弧，預設往頭上展開、離開鍵在腳下；
    /// 角色靠螢幕邊／角落時，弧改朝畫面內側展開、必要時收窄弧度、拉大半徑，直到每顆按鈕與離開鍵都在可用範圍內。
    /// 座標單位＝螢幕像素；結果的按鈕／離開鍵座標相對於視窗左上角。
    /// </summary>
    public class PetRingLayout
    {
        public int WindowX, WindowY, WindowW, WindowH, PetX, PetY, Direction, Spread, ExitX, ExitY;
        public double Rx, Ry;
        public int[][] Buttons;
        public bool Fits;

        static readonly int[] Directions = { -90, -68, -112, -45, -135, -22, -158, 0, 180, 22, 158, 45, 135, 68, 112, 90 };
        static readonly int[] Spreads = { 220, 180, 150, 120, 100, 90 };

        public static PetRingLayout Compute(int cx, int cy, int hw, int hh, int btn, int gap, int margin, int exitW, int exitH, int count,
                                            int left, int top, int right, int bottom)
        {
            double baseRx = hw + btn / 2.0 + gap, baseRy = hh + btn / 2.0 + gap;
            foreach (int spread in Spreads)
                foreach (int dir in Directions)
                {
                    double[] r = Radii(baseRx, baseRy, dir, spread, count, btn + Math.Max(2, btn / 12));
                    int[][] b = Place(cx, cy, r[0], r[1], dir, spread, count);
                    if (!Inside(b, btn / 2 + margin / 2, left, top, right, bottom)) continue;
                    int[] exit = Exit(cx, cy, hw, hh, dir, exitW, exitH, gap, b, btn, left, top, right, bottom);
                    if (exit != null) return Make(cx, cy, hw, hh, r[0], r[1], dir, spread, b, exit, btn, exitW, exitH, margin, left, top, right, bottom, true);
                }
            int d = (int)Math.Round(Math.Atan2((top + bottom) / 2.0 - cy, (left + right) / 2.0 - cx) * 180 / Math.PI);
            int sp = Spreads[Spreads.Length - 1];
            double[] rr = Radii(baseRx, baseRy, d, sp, count, btn + Math.Max(2, btn / 12));
            int[][] bb = Place(cx, cy, rr[0], rr[1], d, sp, count);
            int[] ex = Exit(cx, cy, hw, hh, d, exitW, exitH, gap, bb, btn, left, top, right, bottom);
            if (ex == null) ex = new int[] { cx, cy + hh + gap };
            return Make(cx, cy, hw, hh, rr[0], rr[1], d, sp, bb, ex, btn, exitW, exitH, margin, left, top, right, bottom, false);
        }

        static double[] Radii(double rx, double ry, int dir, int spread, int count, int chord)
        {
            double step = count > 1 ? spread / (double)(count - 1) : 0;
            for (double k = 1; k < 3.4; k += 0.04)
            {
                double min = 1e9;
                for (int i = 0; i + 1 < count; i++)
                {
                    double a1 = (dir - spread / 2.0 + i * step) * Math.PI / 180, a2 = (dir - spread / 2.0 + (i + 1) * step) * Math.PI / 180;
                    min = Math.Min(min, Math.Sqrt(Math.Pow(rx * k * (Math.Cos(a1) - Math.Cos(a2)), 2) + Math.Pow(ry * k * (Math.Sin(a1) - Math.Sin(a2)), 2)));
                }
                if (min >= chord) return new double[] { rx * k, ry * k };
            }
            return new double[] { rx * 3.4, ry * 3.4 };
        }

        static int[][] Place(int cx, int cy, double rx, double ry, int dir, int spread, int count)
        {
            var o = new int[count][];
            double step = count > 1 ? spread / (double)(count - 1) : 0;
            for (int i = 0; i < count; i++)
            {
                double a = (dir - spread / 2.0 + i * step) * Math.PI / 180;
                o[i] = new int[] { (int)Math.Round(cx + rx * Math.Cos(a)), (int)Math.Round(cy + ry * Math.Sin(a)) };
            }
            return o;
        }

        static int[] Exit(int cx, int cy, int hw, int hh, int dir, int exitW, int exitH, int gap, int[][] b, int btn, int left, int top, int right, int bottom)
        {
            int ex = Math.Max(left + exitW / 2, Math.Min(right - exitW / 2, cx));
            int[] below = { ex, cy + hh + gap }, above = { ex, cy - hh - gap - exitH }, east = { cx + hw + gap + exitW / 2, cy - exitH / 2 }, west = { cx - hw - gap - exitW / 2, cy - exitH / 2 };
            double a = (dir + 180) * Math.PI / 180, sx = Math.Cos(a), sy = Math.Sin(a);
            int[] opposite = Math.Abs(sy) >= 0.5 ? (sy > 0 ? below : above) : (sx > 0 ? east : west);
            foreach (int[] spot in new int[][] { opposite, below, above, east, west })
            {
                if (spot[0] - exitW / 2 < left || spot[0] + exitW / 2 > right || spot[1] < top || spot[1] + exitH > bottom) continue;
                bool clear = true;
                foreach (int[] c in b)
                {
                    double nx = Math.Max(spot[0] - exitW / 2.0, Math.Min(c[0], spot[0] + exitW / 2.0)), ny = Math.Max(spot[1], Math.Min(c[1], spot[1] + exitH));
                    if (Math.Sqrt((c[0] - nx) * (c[0] - nx) + (c[1] - ny) * (c[1] - ny)) < btn / 2.0 + 2) { clear = false; break; }
                }
                if (clear) return spot;
            }
            return null;
        }

        static bool Inside(int[][] cs, int half, int left, int top, int right, int bottom)
        {
            foreach (int[] c in cs) if (c[0] - half < left || c[0] + half > right || c[1] - half < top || c[1] + half > bottom) return false;
            return true;
        }

        static PetRingLayout Make(int cx, int cy, int hw, int hh, double rx, double ry, int dir, int spread, int[][] b, int[] exit,
                                  int btn, int exitW, int exitH, int margin, int left, int top, int right, int bottom, bool fits)
        {
            int minX = cx - hw, maxX = cx + hw, minY = cy - hh, maxY = cy + hh;
            foreach (int[] c in b) { minX = Math.Min(minX, c[0] - btn / 2); maxX = Math.Max(maxX, c[0] + btn / 2); minY = Math.Min(minY, c[1] - btn / 2); maxY = Math.Max(maxY, c[1] + btn / 2); }
            minX = Math.Min(minX, exit[0] - exitW / 2); maxX = Math.Max(maxX, exit[0] + exitW / 2); minY = Math.Min(minY, exit[1]); maxY = Math.Max(maxY, exit[1] + exitH);
            int wx = Math.Max(left, minX - margin), wy = Math.Max(top, minY - margin);
            int ww = Math.Min(right, maxX + margin) - wx, wh = Math.Min(bottom, maxY + margin) - wy;
            var rel = new int[b.Length][];
            for (int i = 0; i < b.Length; i++) rel[i] = new int[] { b[i][0] - wx, b[i][1] - wy };
            return new PetRingLayout
            {
                WindowX = wx, WindowY = wy, WindowW = Math.Max(1, ww), WindowH = Math.Max(1, wh), PetX = cx - wx, PetY = cy - wy,
                Rx = rx, Ry = ry, Direction = dir, Spread = spread, Buttons = rel, ExitX = exit[0] - wx, ExitY = exit[1] - wy, Fits = fits
            };
        }
    }
}
