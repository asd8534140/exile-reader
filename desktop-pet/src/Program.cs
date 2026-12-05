using System;
using System.Drawing;
using System.Threading;
using System.Windows.Forms;

namespace PoePet
{
    static class Program
    {
        [STAThread]
        static void Main()
        {
            bool created;
            using (var mutex = new Mutex(true, "PoePet.SingleInstance.v1", out created))
            {
                if (!created) return;   // 已經有一隻桌寵在跑
                Application.EnableVisualStyles();
                Application.SetCompatibleTextRenderingDefault(false);
                Http.Init();
                Application.Run(new PetContext());
            }
        }
    }

    class PetContext : ApplicationContext
    {
        readonly Settings st = Settings.Load();
        readonly SpriteForm sprite = new SpriteForm();
        readonly PanelForm panel;
        readonly ClipboardWatcher watcher = new ClipboardWatcher();
        readonly NotifyIcon tray = new NotifyIcon();
        string lastBadge = "";
        readonly System.Windows.Forms.Timer calm = new System.Windows.Forms.Timer();

        public PetContext()
        {
            panel = new PanelForm(st);
            Rectangle wa = Screen.PrimaryScreen.WorkingArea;
            int x = st.PetX >= 0 ? st.PetX : wa.Right - 140;
            int y = st.PetY >= 0 ? st.PetY : wa.Bottom - 220;
            sprite.Location = ClampToScreen(new Point(x, y));
            sprite.Clicked += TogglePanel;
            sprite.Moved += delegate { if (panel.Visible) PlacePanel(); };
            sprite.LocationChanged += delegate { st.PetX = sprite.Left; st.PetY = sprite.Top; };
            sprite.FormClosed += delegate { st.Save(); };
            panel.MoodChanged += delegate (PetMood m, string badge) { if (badge.Length > 0 || m == PetMood.Alert || m == PetMood.Busy) lastBadge = badge; sprite.SetState(m, badge); ArmCalm(m); };
            watcher.ItemTextCopied += OnItem;

            // 小精靈放鬆回平常表情（價格標籤保留，方便一眼看價）
            calm.Interval = 6000;
            calm.Tick += delegate { calm.Stop(); sprite.SetState(PetMood.Idle, lastBadge); };

            tray.Icon = MakeIcon();
            tray.Text = "POE 桌寵";
            var menu = new ContextMenuStrip();
            menu.Items.Add("顯示／收起面板", null, delegate { TogglePanel(); });
            menu.Items.Add("小精靈移到螢幕右下角", null, delegate { sprite.Location = ClampToScreen(new Point(wa.Right - 140, wa.Bottom - 220)); sprite.Redraw(); });
            menu.Items.Add("離開", null, delegate { Quit(); });
            tray.ContextMenuStrip = menu;
            tray.DoubleClick += delegate { TogglePanel(); };
            tray.Visible = true;

            sprite.Show();
            sprite.Redraw();
        }

        void ArmCalm(PetMood m)
        {
            if (m == PetMood.Happy || m == PetMood.Sad) { calm.Stop(); calm.Start(); }
        }

        void OnItem(string text)
        {
            ParsedItem item = null;
            try { item = ItemParser.Parse(text); } catch (Exception) { }
            if (item == null) return;
            lastBadge = "";
            sprite.SetState(PetMood.Alert, "");
            if (st.AutoExpand) { PlacePanel(); if (!panel.Visible) panel.Show(); panel.SelectTab(0); }
            panel.ShowItem(item, true);
        }

        void TogglePanel()
        {
            if (panel.Visible) { panel.Hide(); return; }
            PlacePanel();
            panel.Show();
            panel.Activate();
        }

        void PlacePanel()
        {
            Rectangle wa = Screen.FromPoint(sprite.Location).WorkingArea;
            int x = sprite.Left - panel.Width - 6;
            if (x < wa.Left) x = sprite.Right + 6;
            int y = Math.Min(sprite.Top, wa.Bottom - panel.Height);
            panel.Location = new Point(Math.Max(wa.Left, x), Math.Max(wa.Top, y));
        }

        static Point ClampToScreen(Point p)
        {
            Rectangle wa = Screen.FromPoint(p).WorkingArea;
            return new Point(Math.Max(wa.Left, Math.Min(p.X, wa.Right - 112)), Math.Max(wa.Top, Math.Min(p.Y, wa.Bottom - 118)));
        }

        static Icon MakeIcon()
        {
            using (var bmp = new Bitmap(32, 32))
            using (Graphics g = Graphics.FromImage(bmp))
            {
                g.SmoothingMode = System.Drawing.Drawing2D.SmoothingMode.AntiAlias;
                g.FillEllipse(new SolidBrush(Color.FromArgb(140, 150, 235)), 3, 3, 26, 26);
                g.FillEllipse(Brushes.Black, 9, 11, 5, 7);
                g.FillEllipse(Brushes.Black, 18, 11, 5, 7);
                g.FillEllipse(Brushes.Gold, 13, 0, 6, 8);
                return Icon.FromHandle(bmp.GetHicon());
            }
        }

        void Quit()
        {
            st.Save();
            tray.Visible = false;
            watcher.Dispose();
            panel.Close();
            sprite.Close();
            ExitThread();
        }
    }
}
