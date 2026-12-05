using System;
using System.Drawing;
using System.Drawing.Drawing2D;
using System.Drawing.Text;
using System.Windows.Forms;

namespace PoePet
{
    public enum PetMood { Idle, Alert, Busy, Happy, Sad }

    /// <summary>無邊框、背景透明、永遠置頂、不搶遊戲焦點的小精靈。拖曳移動，點一下展開／收合面板。</summary>
    public class SpriteForm : Form
    {
        const int W = 112, H = 118;
        PetMood mood = PetMood.Idle;
        string badge = "";
        Point downScreen, downLocation;
        bool dragging, pressed;
        public event Action Clicked;
        public event Action Moved;

        public SpriteForm()
        {
            FormBorderStyle = FormBorderStyle.None;
            ShowInTaskbar = false;
            TopMost = true;
            StartPosition = FormStartPosition.Manual;
            Size = new Size(W, H);
            Cursor = Cursors.Hand;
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

        protected override void OnHandleCreated(EventArgs e)
        {
            base.OnHandleCreated(e);
            Redraw();
        }

        public void SetState(PetMood m, string badgeText)
        {
            mood = m; badge = badgeText ?? "";
            Redraw();
        }

        public void Raise() { if (IsHandleCreated) Native.KeepTopmost(Handle); }

        public void Redraw()
        {
            if (!IsHandleCreated) return;
            using (Bitmap bmp = Render())
                Native.SetBitmap(Handle, bmp, Left, Top);
        }

        Bitmap Render()
        {
            var bmp = new Bitmap(W, H, System.Drawing.Imaging.PixelFormat.Format32bppArgb);
            using (Graphics g = Graphics.FromImage(bmp))
            {
                g.SmoothingMode = SmoothingMode.AntiAlias;
                g.TextRenderingHint = TextRenderingHint.AntiAlias;
                g.Clear(Color.Transparent);
                int cx = W / 2, top = 8;

                // 影子
                using (var sh = new SolidBrush(Color.FromArgb(60, 0, 0, 0)))
                    g.FillEllipse(sh, cx - 26, top + 62, 52, 10);

                // 身體：圓潤的小幽靈（頭大、底部兩個小波浪）
                var body = new GraphicsPath();
                body.AddArc(cx - 30, top, 60, 60, 180, 180);
                body.AddLine(cx + 30, top + 30, cx + 30, top + 58);
                body.AddArc(cx + 10, top + 52, 20, 14, 0, 180);
                body.AddArc(cx - 10, top + 52, 20, 14, 0, 180);
                body.AddArc(cx - 30, top + 52, 20, 14, 0, 180);
                body.CloseFigure();
                Color c1 = mood == PetMood.Alert ? Color.FromArgb(255, 255, 214, 120)
                         : mood == PetMood.Sad ? Color.FromArgb(255, 170, 178, 200)
                         : Color.FromArgb(255, 152, 232, 214);
                Color c2 = mood == PetMood.Alert ? Color.FromArgb(255, 255, 160, 90)
                         : mood == PetMood.Sad ? Color.FromArgb(255, 120, 128, 160)
                         : Color.FromArgb(255, 130, 140, 235);
                using (var lg = new LinearGradientBrush(new Rectangle(cx - 30, top, 60, 70), c1, c2, 90f))
                    g.FillPath(lg, body);
                using (var pen = new Pen(Color.FromArgb(200, 40, 40, 80), 2f))
                    g.DrawPath(pen, body);

                // 頭頂小火苗（流亡黯道的混沌氣息）
                var flame = new GraphicsPath();
                flame.AddBezier(cx, top - 6, cx - 9, top + 4, cx - 5, top + 10, cx, top + 10);
                flame.AddBezier(cx, top + 10, cx + 5, top + 10, cx + 9, top + 4, cx, top - 6);
                using (var fb = new SolidBrush(Color.FromArgb(235, 255, 190, 60))) g.FillPath(fb, flame);

                // 臉
                using (var dark = new SolidBrush(Color.FromArgb(255, 36, 34, 66)))
                using (var white = new SolidBrush(Color.White))
                using (var pink = new SolidBrush(Color.FromArgb(120, 255, 130, 170)))
                {
                    if (mood == PetMood.Happy)
                    {
                        using (var p = new Pen(Color.FromArgb(255, 36, 34, 66), 3f))
                        {
                            g.DrawArc(p, cx - 19, top + 24, 12, 10, 200, 140);
                            g.DrawArc(p, cx + 7, top + 24, 12, 10, 200, 140);
                        }
                    }
                    else
                    {
                        int ey = mood == PetMood.Busy ? 2 : 0;
                        g.FillEllipse(dark, cx - 19, top + 22 + ey, 12, 15);
                        g.FillEllipse(dark, cx + 7, top + 22 + ey, 12, 15);
                        g.FillEllipse(white, cx - 16, top + 24 + ey, 5, 5);
                        g.FillEllipse(white, cx + 10, top + 24 + ey, 5, 5);
                    }
                    g.FillEllipse(pink, cx - 26, top + 36, 10, 6);
                    g.FillEllipse(pink, cx + 16, top + 36, 10, 6);
                    using (var p = new Pen(Color.FromArgb(255, 36, 34, 66), 2f))
                    {
                        if (mood == PetMood.Sad) g.DrawArc(p, cx - 5, top + 42, 10, 6, 200, 140);
                        else g.DrawArc(p, cx - 5, top + 36, 10, 8, 20, 140);
                    }
                }

                // 狀態小圖示
                if (mood == PetMood.Alert) Bubble(g, "!", cx + 22, top - 4, Color.FromArgb(255, 230, 70, 70));
                else if (mood == PetMood.Busy) Bubble(g, "…", cx + 22, top - 4, Color.FromArgb(255, 90, 110, 220));

                // 價格標籤
                if (badge.Length > 0)
                {
                    using (var f = new Font("Microsoft JhengHei UI", 9f, FontStyle.Bold))
                    {
                        SizeF ts = g.MeasureString(badge, f);
                        float bw = Math.Min(W - 4, ts.Width + 14), bh = 20;
                        float bx = (W - bw) / 2, by = H - bh - 2;
                        var path = Round(new RectangleF(bx, by, bw, bh), 9);
                        using (var b = new SolidBrush(Color.FromArgb(235, 30, 30, 52))) g.FillPath(b, path);
                        using (var p = new Pen(Color.FromArgb(255, 255, 200, 90), 1.5f)) g.DrawPath(p, path);
                        var sf = new StringFormat(); sf.Alignment = StringAlignment.Center; sf.LineAlignment = StringAlignment.Center;
                        sf.Trimming = StringTrimming.EllipsisCharacter; sf.FormatFlags = StringFormatFlags.NoWrap;
                        using (var tb = new SolidBrush(Color.FromArgb(255, 255, 226, 150)))
                            g.DrawString(badge, f, tb, new RectangleF(bx, by, bw, bh), sf);
                    }
                }
            }
            return bmp;
        }

        static void Bubble(Graphics g, string text, int x, int y, Color color)
        {
            using (var b = new SolidBrush(color)) g.FillEllipse(b, x, y, 22, 22);
            using (var f = new Font("Segoe UI", 11f, FontStyle.Bold))
            {
                var sf = new StringFormat(); sf.Alignment = StringAlignment.Center; sf.LineAlignment = StringAlignment.Center;
                g.DrawString(text, f, Brushes.White, new RectangleF(x, y - 1, 22, 22), sf);
            }
        }

        static GraphicsPath Round(RectangleF r, float rad)
        {
            var p = new GraphicsPath();
            p.AddArc(r.X, r.Y, rad * 2, rad * 2, 180, 90);
            p.AddArc(r.Right - rad * 2, r.Y, rad * 2, rad * 2, 270, 90);
            p.AddArc(r.Right - rad * 2, r.Bottom - rad * 2, rad * 2, rad * 2, 0, 90);
            p.AddArc(r.X, r.Bottom - rad * 2, rad * 2, rad * 2, 90, 90);
            p.CloseFigure();
            return p;
        }

        // ------------------------------------------------------------ 拖曳 / 點擊
        protected override void OnMouseDown(MouseEventArgs e)
        {
            base.OnMouseDown(e);
            if (e.Button != MouseButtons.Left) return;
            pressed = true; dragging = false;
            downScreen = Cursor.Position; downLocation = Location;
        }
        protected override void OnMouseMove(MouseEventArgs e)
        {
            base.OnMouseMove(e);
            if (!pressed) return;
            Point p = Cursor.Position;
            int dx = p.X - downScreen.X, dy = p.Y - downScreen.Y;
            if (!dragging && (Math.Abs(dx) > 4 || Math.Abs(dy) > 4)) dragging = true;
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
            if (!dragging) { Action c = Clicked; if (c != null) c(); }
            dragging = false;
        }
    }
}
