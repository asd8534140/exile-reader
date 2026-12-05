using System;
using System.Diagnostics;
using System.Drawing;
using System.Drawing.Drawing2D;
using System.Drawing.Text;
using System.IO;
using System.Windows.Forms;

namespace PoePet
{
    /// <summary>事件狀態（由面板回報）；對應到原版的姿勢動畫。</summary>
    public enum PetMood { Idle, Alert, Busy, Happy, Sad }

    /// <summary>
    /// 原版橘髮女僕小克（orange-maid）桌寵視窗：無邊框、背景透明（逐像素 alpha）、永遠置頂、不搶遊戲焦點。
    /// 點一下 = Q 彈 + 頭頂圈圈選單；拖曳 = 懸空姿勢，放開播落地；閒置輪播待機動作，10 分鐘後睡著，一碰就醒。
    /// </summary>
    public class SpriteForm : Form
    {
        PetSprite sprite;
        readonly PetController ctl;
        readonly PetMotion motion = new PetMotion(new Random());
        readonly Stopwatch clock = Stopwatch.StartNew();
        readonly System.Windows.Forms.Timer timer = new System.Windows.Forms.Timer();
        readonly System.Windows.Forms.Timer trimTimer = new System.Windows.Forms.Timer();
        Bitmap canvas;
        int px;
        public int PetSizeSetting = PetMath.Medium;
        public int AlphaPercent = 100;
        bool paused, missing;
        public string AssetError = "";
        Point downScreen, downLocation;
        bool dragging, pressed;
        public event Action Clicked;
        public event Action Moved;
        public event Action Resized;

        public static double DpiScale()
        {
            try { using (Graphics g = Graphics.FromHwnd(IntPtr.Zero)) return g.DpiX / 96.0; } catch (Exception) { return 1.0; }
        }

        /// <summary>素材資料夾：exe 旁 pet\、data\pet\，或開發時上一層的 data\pet\。</summary>
        public static string FindAssetDir()
        {
            string b = AppDomain.CurrentDomain.BaseDirectory;
            foreach (string p in new string[] { Path.Combine(b, "pet"), Path.Combine(b, "data", "pet"), Path.Combine(b, "..", "data", "pet") })
                if (File.Exists(Path.Combine(p, "manifest.json"))) return Path.GetFullPath(p);
            return null;
        }

        public SpriteForm()
        {
            FormBorderStyle = FormBorderStyle.None;
            ShowInTaskbar = false;
            TopMost = true;
            StartPosition = FormStartPosition.Manual;
            Cursor = Cursors.Hand;
            ctl = new PetController(delegate (string id) { return sprite != null && sprite.Has(id); }, motion, Now());
            string dir = FindAssetDir();
            try
            {
                if (dir == null) throw new FileNotFoundException("找不到桌寵素材資料夾 data\\pet");
                sprite = PetSprite.Open(dir, 6);
                sprite.Cache.Loaded = delegate { try { if (IsHandleCreated && !IsDisposed) BeginInvoke(new Action(Tick)); } catch (Exception) { } };
            }
            catch (Exception ex) { missing = true; AssetError = ex.Message; Log.Error("SpriteForm.assets", ex); }
            ApplySize(PetSizeSetting, AlphaPercent);
            timer.Tick += delegate { Tick(); };
            trimTimer.Interval = 5 * 60 * 1000;
            trimTimer.Tick += delegate { if (sprite != null) sprite.Trim(); };
            trimTimer.Start();
            Microsoft.Win32.SystemEvents.SessionSwitch += OnSession;
        }

        long Now() { return clock.ElapsedMilliseconds; }
        long SpriteClock(long now) { return Math.Round(now * PetMath.PlaySpeed) > 0 ? (long)Math.Round(now * PetMath.PlaySpeed) : 0; }

        void OnSession(object s, Microsoft.Win32.SessionSwitchEventArgs e)
        {
            try
            {
                if (e.Reason == Microsoft.Win32.SessionSwitchReason.SessionLock) BeginInvoke(new Action(delegate { SetPaused(true); }));
                else if (e.Reason == Microsoft.Win32.SessionSwitchReason.SessionUnlock) BeginInvoke(new Action(delegate { SetPaused(false); }));
            }
            catch (Exception) { }
        }

        protected override CreateParams CreateParams
        {
            get
            {
                CreateParams cp = base.CreateParams;
                cp.ExStyle |= Native.WS_EX_LAYERED | Native.WS_EX_TOOLWINDOW | Native.WS_EX_NOACTIVATE | Native.WS_EX_TOPMOST;
                return cp;
            }
        }
        protected override bool ShowWithoutActivation { get { return true; } }

        protected override void OnHandleCreated(EventArgs e) { base.OnHandleCreated(e); Redraw(); Schedule(1); }
        protected override void OnVisibleChanged(EventArgs e)
        {
            base.OnVisibleChanged(e);
            // 隱藏時停止重畫並放掉解碼快取（省電）；顯示後從目前動作接著播
            SetPaused(!Visible);
        }

        protected override void Dispose(bool disposing)
        {
            if (disposing)
            {
                Microsoft.Win32.SystemEvents.SessionSwitch -= OnSession;
                timer.Dispose(); trimTimer.Dispose();
                if (sprite != null) sprite.Dispose();
                if (canvas != null) canvas.Dispose();
            }
            base.Dispose(disposing);
        }

        // ------------------------------------------------------------ 對外
        public int FramePx { get { return px; } }

        public void ApplySize(int size, int alphaPercent)
        {
            PetSizeSetting = size; AlphaPercent = alphaPercent;
            int newPx = PetMath.SpritePx(size, DpiScale());
            if (newPx != px || canvas == null)
            {
                // 縮放時以腳下中心為準，角色不會跳位
                Point feet = new Point(Left + px / 2, Top + px);
                px = newPx;
                if (canvas != null) canvas.Dispose();
                canvas = new Bitmap(px, px, System.Drawing.Imaging.PixelFormat.Format32bppArgb);
                Size = new Size(px, px);
                if (IsHandleCreated && feet.X > 0) Location = new Point(feet.X - px / 2, feet.Y - px);
                Action r = Resized; if (r != null) r();
            }
            Redraw();
        }

        public void SetMood(PetMood m, bool fromPrice)
        {
            long now = Now();
            switch (m)
            {
                case PetMood.Alert: ctl.SetPose(Pose.Reading, 2500, now); break;      // 讀到裝備文字
                case PetMood.Busy: ctl.SetPose(fromPrice ? Pose.Searching : Pose.Think, 0, now); break;
                case PetMood.Happy: ctl.SetPose(Pose.Happy, 1400, now); break;
                case PetMood.Sad: ctl.SetPose(Pose.Error, 0, now); break;
                default: ctl.SetPose(Pose.Idle, 0, now); break;
            }
            Schedule(1);
        }

        public void Poke() { ctl.Poke(Now()); Schedule(1); }
        public bool PlayTap() { bool ok = ctl.PlayTap(Now()); Schedule(1); return ok; }
        public bool PlayClip(string id) { bool ok = ctl.PlayClip(id, Now()); Schedule(1); return ok; }
        public void SetMenuOpen(bool open) { ctl.SetMenuOpen(open, Now()); }
        public void ConfigureRotation(bool enabled, int seconds) { ctl.ConfigureRotation(enabled, seconds, Now()); Schedule(1); }
        public bool PlayingClip { get { return ctl.PlayingClip; } }
        public PetSprite Sprite { get { return sprite; } }
        public void Raise() { if (IsHandleCreated) Native.KeepTopmost(Handle); }
        public void TrimCaches() { if (sprite != null) sprite.Trim(); }

        /// <summary>角色實際佔的範圍（螢幕座標，去掉透明邊）；未知時回整個視窗。</summary>
        public Rectangle CharacterBounds()
        {
            if (sprite != null)
            {
                RectangleF v = sprite.VisibleBounds(new Rectangle(0, 0, px, px));
                if (v.Width > 20 && v.Height > 20) return new Rectangle(Left + (int)v.Left, Top + (int)v.Top, (int)v.Width, (int)v.Height);
            }
            return Bounds;
        }

        public void SetPaused(bool pause)
        {
            if (paused == pause) return;
            paused = pause;
            if (pause) { timer.Stop(); ctl.CancelClip(); if (sprite != null) sprite.Release(); ctl.Shown = ""; }
            else Schedule(1);
        }

        // ------------------------------------------------------------ 畫面
        void Schedule(long ms)
        {
            if (paused || !IsHandleCreated || IsDisposed) return;
            timer.Stop();
            timer.Interval = (int)Math.Max(1, Math.Min(1000, ms));
            timer.Start();
        }

        public void Redraw() { SafeRender(false); }

        void Tick() { SafeRender(true); }

        /// <summary>任何繪圖例外（例如顯示卡／桌面切換瞬間）只記錄，不讓桌寵崩潰；稍後重試。</summary>
        void SafeRender(bool animate)
        {
            try { Render(animate); }
            catch (Exception ex) { if (++renderErrors <= 3) Log.Error("SpriteForm.Render", ex); Schedule(250); }
        }
        int renderErrors;
        public int FramesDrawn;
        public bool LastUpdateOk;

        void Render(bool animate)
        {
            if (!IsHandleCreated || canvas == null || paused) return;
            long wait = 125;
            using (Graphics g = Graphics.FromImage(canvas))
            {
                g.SmoothingMode = SmoothingMode.AntiAlias;
                g.Clear(Color.Transparent);
                if (sprite == null || missing) DrawMissing(g);
                else
                {
                    long now = Now();
                    ClipStart s = ctl.Update(now, sprite.Finished);
                    if (s != null) sprite.Play(s.Id, SpriteClock(now), s.Once, ctl.ShortTap);
                    long w = sprite.Draw(g, new Rectangle(0, 0, px, px), SpriteClock(now));
                    if (w != long.MaxValue) wait = (long)Math.Round(w / PetMath.PlaySpeed); else wait = long.MaxValue;
                    ctl.AfterDraw(sprite.Finished);
                    if (ctl.HasPoseTimer) wait = Math.Min(wait, Math.Max(16, ctl.PoseUntil - now));
                }
            }
            Bitmap src = canvas;
            if (AlphaPercent < 100) src = WithAlpha(canvas, PetMath.Alpha(AlphaPercent));
            try { LastUpdateOk = Native.SetBitmap(Handle, src, Left, Top); FramesDrawn++; if (!LastUpdateOk && ++renderErrors <= 3) Diag.Step("UpdateLayeredWindow 失敗 win32error=" + Native.LastError); }
            finally { if (!ReferenceEquals(src, canvas)) src.Dispose(); }
            if (animate || timer.Enabled || true)
            {
                if (wait == long.MaxValue) timer.Stop(); else Schedule(wait <= 16 ? 16 : wait - 8);
            }
        }

        static Bitmap WithAlpha(Bitmap src, float a)
        {
            var o = new Bitmap(src.Width, src.Height, System.Drawing.Imaging.PixelFormat.Format32bppArgb);
            using (Graphics g = Graphics.FromImage(o))
            using (var ia = new System.Drawing.Imaging.ImageAttributes())
            {
                var m = new System.Drawing.Imaging.ColorMatrix(); m.Matrix33 = a;
                ia.SetColorMatrix(m);
                g.DrawImage(src, new Rectangle(0, 0, src.Width, src.Height), 0, 0, src.Width, src.Height, GraphicsUnit.Pixel, ia);
            }
            return o;
        }

        void DrawMissing(Graphics g)
        {
            var r = new Rectangle(2, px / 2 - 24, px - 5, 48);
            Skin.Shape(g, r, Skin.PANEL, Skin.GOLD, 8);
            using (var f = new Font("Microsoft JhengHei UI", 9f, FontStyle.Bold, GraphicsUnit.Pixel))
            using (var sf = new StringFormat { Alignment = StringAlignment.Center, LineAlignment = StringAlignment.Center })
            using (var b = new SolidBrush(Skin.INK))
                g.DrawString("找不到桌寵素材\ndata\\pet", f, b, r, sf);
        }

        // ------------------------------------------------------------ 拖曳 / 點擊
        protected override void OnMouseDown(MouseEventArgs e)
        {
            base.OnMouseDown(e);
            if (e.Button != MouseButtons.Left) return;
            pressed = true; dragging = false;
            downScreen = Cursor.Position; downLocation = Location;
            ctl.Poke(Now());
        }
        protected override void OnMouseMove(MouseEventArgs e)
        {
            base.OnMouseMove(e);
            if (!pressed) return;
            Point p = Cursor.Position;
            int dx = p.X - downScreen.X, dy = p.Y - downScreen.Y;
            Size slop = SystemInformation.DragSize;
            if (!dragging && (Math.Abs(dx) > Math.Max(4, slop.Width / 2) || Math.Abs(dy) > Math.Max(4, slop.Height / 2)))
            {
                dragging = true;
                ctl.SetPose(Pose.Drag, 0, Now());
            }
            if (dragging)
            {
                Location = new Point(downLocation.X + dx, downLocation.Y + dy);
                Redraw();
                Action m = Moved; if (m != null) m();
            }
        }
        protected override void OnMouseUp(MouseEventArgs e)
        {
            base.OnMouseUp(e);
            if (!pressed) return;
            pressed = false;
            if (dragging) { ctl.SetPose(Pose.Land, 0, Now()); Schedule(1); }   // 放開處就是落點，不吸邊
            else { Action c = Clicked; if (c != null) c(); }
            dragging = false;
        }
        protected override void OnMouseCaptureChanged(EventArgs e)
        {
            base.OnMouseCaptureChanged(e);
            if (pressed && !Capture && dragging) { pressed = false; dragging = false; ctl.SetPose(Pose.Land, 0, Now()); Schedule(1); }
        }
    }
}
