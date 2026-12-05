// 手機版（android-reader）外觀的桌面移植：配色、尺寸、按鈕／輸入框／勾選框樣式全部取自
//   ReaderView.java（BG / PANEL / INK / MUTED / GOLD / LINE、shape()、action()、label()、showFilter()）
//   OverlayService.java（showBubble() 的「流」圓形按鈕、control()）
// dp / sp 以 1.25 倍換算成桌面像素。
using System;
using System.Collections.Generic;
using System.Drawing;
using System.Drawing.Drawing2D;
using System.Drawing.Text;
using System.Windows.Forms;

namespace PoePet
{
    public static class Skin
    {
        // ReaderView.java 第 38～43 行
        public static readonly Color BG = Color.FromArgb(25, 22, 19);
        public static readonly Color PANEL = Color.FromArgb(41, 34, 27);
        public static readonly Color INK = Color.FromArgb(247, 235, 217);
        public static readonly Color MUTED = Color.FromArgb(200, 182, 155);
        public static readonly Color GOLD = Color.FromArgb(232, 183, 121);
        public static readonly Color LINE = Color.FromArgb(86, 68, 51);
        public const float Scale = 1.25f;
        const string Family = "Microsoft JhengHei UI";

        public static int Dp(int n) { return (int)Math.Round(n * Scale); }

        static readonly Dictionary<string, Font> fonts = new Dictionary<string, Font>();
        public static Font Sp(float size, bool bold)
        {
            string key = size + (bold ? "b" : "r");
            Font f;
            if (!fonts.TryGetValue(key, out f))
            {
                f = new Font(Family, size * Scale, bold ? FontStyle.Bold : FontStyle.Regular, GraphicsUnit.Pixel);
                fonts[key] = f;
            }
            return f;
        }

        /// <summary>ReaderView.shape(fill, stroke, radius)</summary>
        public static GraphicsPath Round(RectangleF r, float radius)
        {
            var p = new GraphicsPath();
            float d = Math.Max(1f, radius * 2);
            p.AddArc(r.X, r.Y, d, d, 180, 90);
            p.AddArc(r.Right - d, r.Y, d, d, 270, 90);
            p.AddArc(r.Right - d, r.Bottom - d, d, d, 0, 90);
            p.AddArc(r.X, r.Bottom - d, d, d, 90, 90);
            p.CloseFigure();
            return p;
        }

        public static void Shape(Graphics g, Rectangle bounds, Color fill, Color stroke, int radiusDp)
        {
            g.SmoothingMode = SmoothingMode.AntiAlias;
            var r = new RectangleF(0.5f, 0.5f, bounds.Width - 1.5f, bounds.Height - 1.5f);
            using (GraphicsPath p = Round(r, Dp(radiusDp)))
            {
                using (var b = new SolidBrush(fill)) g.FillPath(b, p);
                if (stroke != Color.Transparent) using (var pen = new Pen(stroke, Math.Max(1f, Scale))) g.DrawPath(pen, p);
            }
        }
    }
}
