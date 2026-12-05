// 小克旁的聊天小長條（Android PetChatPill）：點桌寵後和圈圈一起彈出，點桌寵再點一次才收起。
// 只有使用者用滑鼠點進輸入框時才暫時允許啟用以便打字（不搶遊戲焦點）。
using System;
using System.Drawing;
using System.Windows.Forms;

namespace PoePet
{
    public class PillForm : Form
    {
        readonly TextBox input = new TextBox();
        public event Action<string> Submitted;

        public PillForm(double scale)
        {
            FormBorderStyle = FormBorderStyle.None; ShowInTaskbar = false; TopMost = true; StartPosition = FormStartPosition.Manual;
            BackColor = Color.FromArgb(38, 27, 25);
            Size = new Size((int)Math.Round(190 * scale), (int)Math.Round(26 * scale));
            input.BorderStyle = BorderStyle.None; input.BackColor = BackColor; input.ForeColor = Color.FromArgb(255, 240, 225);
            input.Font = new Font("Microsoft JhengHei UI", (float)(12 * scale), GraphicsUnit.Pixel);
            input.SetBounds((int)(9 * scale), (Height - input.PreferredHeight) / 2, Width - (int)(18 * scale), input.PreferredHeight);
            input.MaxLength = 80;
            Controls.Add(input);
            using (var gp = Skin.Round(new RectangleF(0, 0, Width, Height), Height / 2f)) Region = new Region(gp);
            input.MouseDown += delegate { if (IsHandleCreated) Native.AllowActivate(Handle); };
            input.KeyDown += delegate (object s, KeyEventArgs e)
            {
                if (e.KeyCode == Keys.Enter)
                {
                    e.SuppressKeyPress = true;
                    string t = input.Text.Trim();
                    if (t.Length > 0) { input.Text = ""; Action<string> h = Submitted; if (h != null) h(t); }
                }
                else if (e.KeyCode == Keys.Escape) { e.SuppressKeyPress = true; input.Text = ""; if (IsHandleCreated) Native.ForbidActivate(Handle); }
            };
            Deactivate += delegate { if (IsHandleCreated) Native.ForbidActivate(Handle); };
            Paint += delegate (object s, PaintEventArgs e)
            {
                e.Graphics.SmoothingMode = System.Drawing.Drawing2D.SmoothingMode.AntiAlias;
                using (var pen = new Pen(Color.FromArgb(183, 108, 68), 1.5f)) e.Graphics.DrawRectangle(pen, 0, 0, Width - 1, Height - 1);
                if (input.Text.Length == 0)
                    TextRenderer.DrawText(e.Graphics, "查詞綴階級…", input.Font, new Point(input.Left, input.Top), Color.FromArgb(150, 255, 226, 205), TextFormatFlags.NoPadding);
            };
            input.TextChanged += delegate { Invalidate(); };
        }

        protected override bool ShowWithoutActivation { get { return true; } }
        protected override CreateParams CreateParams
        {
            get { CreateParams cp = base.CreateParams; cp.ExStyle |= Native.WS_EX_NOACTIVATE | Native.WS_EX_TOOLWINDOW | Native.WS_EX_TOPMOST; return cp; }
        }
        public void Raise() { if (IsHandleCreated && Visible) Native.KeepTopmost(Handle); }
    }
}
