// 頭頂圈圈選單：移植自 Android PetQuickMenu + assets/pet/quick-menu.html（橘咖啡色圓按鈕、虛線轉圈、閃爍星芒、離開 pill）。
// 逐像素 alpha 的分層視窗：透明處滑鼠穿透，只有按鈕／離開鍵（以 48dp 觸控範圍）接收點擊。不搶焦點。
using System;
using System.Drawing;
using System.Drawing.Drawing2D;
using System.Drawing.Text;
using System.Windows.Forms;

namespace PoePet
{
    public class RingItem
    {
        public string Command, Icon, Label;
        public RingItem(string c, string i, string l) { Command = c; Icon = i; Label = l; }
    }

    public class RingForm : Form
    {
        public static readonly RingItem[] Items = {
            new RingItem("reader", "📖", "編年史"), new RingItem("price", "💰", "查價"), new RingItem("buy", "🛒", "幫我買"),
            new RingItem("motions", "🎭", "動作"), new RingItem("build", "⚔", "機體"), new RingItem("settings", "⚙", "設定") };

        public event Action<string> Selected;   // reader price buy motions build settings exit
        PetRingLayout layout;
        Bitmap canvas;
        Point petOffset;                        // 角色中心相對視窗左上
        int hit = -2;                           // -1 = 離開；>=0 = 按鈕
        bool down;
        readonly System.Windows.Forms.Timer anim = new System.Windows.Forms.Timer();
        long born = Environment.TickCount;
        int btnLook, btnHit, exitW, exitH, exitHitW, exitHitH;
        double scale;

        public RingForm()
        {
            FormBorderStyle = FormBorderStyle.None; ShowInTaskbar = false; TopMost = true; StartPosition = FormStartPosition.Manual;
            anim.Interval = 50;
            anim.Tick += delegate { Draw(); };
        }

        protected override CreateParams CreateParams
        {
            get { CreateParams cp = base.CreateParams; cp.ExStyle |= Native.WS_EX_LAYERED | Native.WS_EX_TOOLWINDOW | Native.WS_EX_NOACTIVATE | Native.WS_EX_TOPMOST; return cp; }
        }
        protected override bool ShowWithoutActivation { get { return true; } }

        public bool Fits { get { return layout != null && layout.Fits; } }
        public PetRingLayout Layout { get { return layout; } }

        /// <summary>依角色可見範圍與可用螢幕區域排出圈圈；成功回 true。</summary>
        public bool Place(Rectangle body, Rectangle area, double dpiScale)
        {
            scale = dpiScale;
            btnHit = (int)Math.Round(48 * dpiScale); btnLook = (int)Math.Round(38 * dpiScale);
            exitHitW = (int)Math.Round(64 * dpiScale); exitHitH = (int)Math.Round(40 * dpiScale);
            exitW = (int)Math.Round(60 * dpiScale); exitH = (int)Math.Round(22 * dpiScale);
            int margin = (int)Math.Round(4 * dpiScale);
            int cx = body.Left + body.Width / 2, cy = body.Top + body.Height / 2;
            int hw = Math.Max(body.Width / 2, (int)(20 * dpiScale)), hh = Math.Max(body.Height / 2, (int)(20 * dpiScale));
            layout = PetRingLayout.Compute(cx, cy, hw, hh, btnHit, 0, margin, exitHitW, exitHitH, Items.Length, area.Left, area.Top, area.Right, area.Bottom);
            if (layout.WindowW < btnHit || layout.WindowH < btnHit) return false;
            petOffset = new Point(layout.PetX, layout.PetY);
            Bounds = new Rectangle(layout.WindowX, layout.WindowY, layout.WindowW, layout.WindowH);
            if (canvas != null) canvas.Dispose();
            canvas = new Bitmap(layout.WindowW, layout.WindowH, System.Drawing.Imaging.PixelFormat.Format32bppArgb);
            born = Environment.TickCount;
            return true;
        }

        /// <summary>桌寵被拖曳：圈圈跟著走，兩者一體。</summary>
        public void Follow(Rectangle body)
        {
            if (layout == null) return;
            int cx = body.Left + body.Width / 2, cy = body.Top + body.Height / 2;
            Location = new Point(cx - petOffset.X, cy - petOffset.Y);
            Draw();
        }

        protected override void OnVisibleChanged(EventArgs e) { base.OnVisibleChanged(e); if (Visible) { born = Environment.TickCount; anim.Start(); Draw(); } else anim.Stop(); }
        protected override void OnHandleCreated(EventArgs e) { base.OnHandleCreated(e); Draw(); }
        protected override void Dispose(bool disposing) { if (disposing) { anim.Dispose(); if (canvas != null) canvas.Dispose(); } base.Dispose(disposing); }

        Point[] Centers()
        {
            var c = new Point[Items.Length];
            for (int i = 0; i < c.Length; i++) c[i] = new Point(layout.Buttons[i][0], layout.Buttons[i][1]);
            return c;
        }

        Rectangle ExitRect { get { return new Rectangle(layout.ExitX - exitHitW / 2, layout.ExitY, exitHitW, exitHitH); } }

        int HitTest(Point p)
        {
            if (layout == null) return -2;
            Point[] c = Centers();
            for (int i = 0; i < c.Length; i++)
            {
                int dx = p.X - c[i].X, dy = p.Y - c[i].Y;
                if (dx * dx + dy * dy <= (btnHit / 2) * (btnHit / 2)) return i;
            }
            if (ExitRect.Contains(p)) return -1;
            return -2;
        }

        void Draw()
        {
            if (!IsHandleCreated || canvas == null || layout == null) return;
            double t = (Environment.TickCount - born) / 1000.0;
            using (Graphics g = Graphics.FromImage(canvas))
            {
                g.Clear(Color.Transparent);
                g.SmoothingMode = SmoothingMode.AntiAlias;
                g.TextRenderingHint = TextRenderingHint.AntiAliasGridFit;
                // 虛線轉圈（40 秒一圈）
                using (var pen = new Pen(Color.FromArgb(115, 232, 157, 96), (float)Math.Max(1.5, 1.5 * scale)))
                {
                    pen.DashStyle = DashStyle.Dash;
                    GraphicsState st = g.Save();
                    g.TranslateTransform(petOffset.X, petOffset.Y);
                    g.RotateTransform((float)(t / 40.0 * 360 % 360));
                    g.DrawEllipse(pen, (float)-layout.Rx, (float)-layout.Ry, (float)(2 * layout.Rx), (float)(2 * layout.Ry));
                    g.Restore(st);
                }
                // 星芒
                int[][] spots = { new int[] { -150, 10 }, new int[] { -95, 8 }, new int[] { -40, 10 }, new int[] { -195, 5 }, new int[] { 10, 5 } };
                using (var f = new Font("Segoe UI Symbol", (float)(9 * scale), FontStyle.Regular, GraphicsUnit.Pixel))
                    for (int i = 0; i < spots.Length; i++)
                    {
                        double ang = (layout.Direction + spots[i][0] + 90) * Math.PI / 180;
                        double rr = Math.Max(layout.Rx, layout.Ry) + btnLook / 2.0 + spots[i][1] * scale;
                        float x = (float)(petOffset.X + rr * Math.Cos(ang)), y = (float)(petOffset.Y + rr * Math.Sin(ang));
                        double tw = 0.25 + 0.75 * Math.Abs(Math.Sin((t + i * 0.3) * Math.PI / 2.4));
                        using (var b = new SolidBrush(Color.FromArgb((int)(205 * tw), 255, 217, 176))) g.DrawString("✦", f, b, x - 5, y - 5);
                    }
                Point[] c = Centers();
                for (int i = 0; i < c.Length; i++) DrawButton(g, Items[i], c[i], i, t);
                DrawExit(g, t);
            }
            try { Native.SetBitmap(Handle, canvas, Left, Top); } catch (Exception) { }
        }

        void DrawButton(Graphics g, RingItem item, Point c, int i, double t)
        {
            // 彈出：每顆延遲 16ms，0.16 秒由 0 放大到 1（過衝）
            double p = Math.Max(0, Math.Min(1, (t - i * 0.016) / 0.16));
            double k = p >= 1 ? 1 : 1.12 * Math.Sin(p * Math.PI / 2) * (1 - 0.1 * p);
            if (p <= 0) return;
            bool pressed = down && hit == i;
            double d = btnLook * k * (pressed ? 0.93 : 1.0);
            var r = new RectangleF((float)(c.X - d / 2), (float)(c.Y - d / 2), (float)d, (float)d);
            // 點擊熱區（幾乎透明，確保 48dp 範圍可點）
            using (var hb = new SolidBrush(Color.FromArgb(2, 0, 0, 0))) g.FillEllipse(hb, c.X - btnHit / 2f, c.Y - btnHit / 2f, btnHit, btnHit);
            // 光暈
            for (int s = 3; s >= 1; s--)
                using (var gb = new SolidBrush(Color.FromArgb(18 + s * 6, 232, 157, 96)))
                    g.FillEllipse(gb, r.X - s * 2.2f, r.Y - s * 2.2f, r.Width + s * 4.4f, r.Height + s * 4.4f);
            using (var path = new GraphicsPath())
            {
                path.AddEllipse(r);
                using (var pg = new PathGradientBrush(path))
                {
                    pg.CenterPoint = new PointF(r.X + r.Width * 0.32f, r.Y + r.Height * 0.26f);
                    pg.CenterColor = pressed ? Color.FromArgb(200, 105, 63) : Color.FromArgb(122, 74, 54);
                    pg.SurroundColors = new Color[] { pressed ? Color.FromArgb(58, 33, 26) : Color.FromArgb(42, 28, 25) };
                    pg.FocusScales = new PointF(0.46f, 0.46f);
                    g.FillPath(pg, path);
                }
                using (var pen = new Pen(hit == i ? Color.FromArgb(255, 210, 174) : Color.FromArgb(232, 157, 96), (float)Math.Max(2, 2 * scale))) g.DrawPath(pen, path);
            }
            var sf = new StringFormat { Alignment = StringAlignment.Center, LineAlignment = StringAlignment.Center };
            using (var f = new Font("Segoe UI Emoji", (float)(14 * scale * k), FontStyle.Regular, GraphicsUnit.Pixel))
            using (var b = new SolidBrush(Color.FromArgb(255, 233, 212)))
                g.DrawString(item.Icon, f, b, new RectangleF(r.X, r.Y + r.Height * 0.04f, r.Width, r.Height * 0.52f), sf);
            using (var f = new Font("Microsoft JhengHei UI", (float)(9 * scale * k), FontStyle.Bold, GraphicsUnit.Pixel))
            using (var b = new SolidBrush(Color.FromArgb(255, 233, 212)))
                g.DrawString(item.Label, f, b, new RectangleF(r.X - 4, r.Y + r.Height * 0.52f, r.Width + 8, r.Height * 0.4f), sf);
        }

        void DrawExit(Graphics g, double t)
        {
            double a = Math.Max(0, Math.Min(1, (t - 0.1) / 0.12));
            if (a <= 0) return;
            Rectangle hitR = ExitRect;
            using (var hb = new SolidBrush(Color.FromArgb(2, 0, 0, 0))) g.FillRectangle(hb, hitR);
            var r = new Rectangle(hitR.X + (hitR.Width - exitW) / 2, hitR.Y + (hitR.Height - exitH) / 2, exitW, exitH);
            bool pressed = down && hit == -1;
            using (var path = Skin.Round(r, exitH / 2f))
            {
                using (var lg = new LinearGradientBrush(r, pressed ? Color.FromArgb((int)(255 * a), 185, 85, 47) : Color.FromArgb((int)(255 * a), 229, 139, 98),
                    pressed ? Color.FromArgb((int)(255 * a), 143, 63, 32) : Color.FromArgb((int)(255 * a), 196, 98, 60), 90f)) g.FillPath(lg, path);
                using (var pen = new Pen(Color.FromArgb((int)(255 * a), 255, 210, 174), (float)Math.Max(1.5, 1.5 * scale))) g.DrawPath(pen, path);
            }
            var sf = new StringFormat { Alignment = StringAlignment.Center, LineAlignment = StringAlignment.Center };
            using (var f = new Font("Microsoft JhengHei UI", (float)(11 * scale), FontStyle.Bold, GraphicsUnit.Pixel))
            using (var b = new SolidBrush(Color.FromArgb((int)(255 * a), 255, 247, 238)))
                g.DrawString("離開", f, b, r, sf);
        }

        protected override void OnMouseMove(MouseEventArgs e) { base.OnMouseMove(e); int h = HitTest(e.Location); if (h != hit) { hit = h; Cursor = h == -2 ? Cursors.Default : Cursors.Hand; Draw(); } }
        protected override void OnMouseLeave(EventArgs e) { base.OnMouseLeave(e); hit = -2; down = false; Draw(); }
        protected override void OnMouseDown(MouseEventArgs e) { base.OnMouseDown(e); if (e.Button == MouseButtons.Left) { down = true; hit = HitTest(e.Location); Draw(); } }
        protected override void OnMouseUp(MouseEventArgs e)
        {
            base.OnMouseUp(e);
            int h = HitTest(e.Location);
            bool fire = down && h == hit && h != -2;
            down = false; Draw();
            if (!fire) return;
            Action<string> s = Selected;
            if (s != null) s(h == -1 ? "exit" : Items[h].Command);
        }
    }
}
