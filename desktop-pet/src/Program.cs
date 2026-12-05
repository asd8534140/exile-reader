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
                // 任何未處理例外都只記錄、不讓桌寵（或遊戲旁的視窗）崩潰
                Application.SetUnhandledExceptionMode(UnhandledExceptionMode.CatchException);
                Application.ThreadException += delegate (object s, ThreadExceptionEventArgs e) { Log.Error("ThreadException", e.Exception); };
                AppDomain.CurrentDomain.UnhandledException += delegate (object s, UnhandledExceptionEventArgs e)
                {
                    Exception ex = e.ExceptionObject as Exception;
                    if (ex != null) Log.Error("UnhandledException", ex);
                };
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
            Log.Secret = st.RoomToken;
            panel = new PanelForm(st);
            Rectangle wa = Screen.PrimaryScreen.WorkingArea;
            int x = st.PetX >= 0 ? st.PetX : wa.Right - 140;
            int y = st.PetY >= 0 ? st.PetY : wa.Bottom - 220;
            sprite.Location = ClampToScreen(new Point(x, y));
            sprite.Clicked += TogglePanel;
            sprite.Moved += delegate { if (panel.Visible) PlacePanel(); };
            sprite.LocationChanged += delegate { st.PetX = sprite.Left; st.PetY = sprite.Top; };
            sprite.FormClosed += delegate { st.Save(); };
            // 只有查價會更新價格標籤；幫我買的狀態不會覆蓋它
            panel.MoodChanged += delegate (PetMood m, string badge, bool fromPrice)
            {
                if (fromPrice) lastBadge = badge;
                sprite.SetState(m, lastBadge);
                ArmCalm(m);
            };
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
            try
            {
                ParsedItem item = ItemParser.Parse(text);
                // 非裝備（寶石／通貨／地圖／沒有物品等級）一律安靜忽略：不彈窗、不查價
                if (item == null || !item.IsGear) return;
                lastBadge = "";
                sprite.SetState(PetMood.Alert, "");
                sprite.Raise();
                if (st.AutoExpand)
                {
                    PlacePanel();
                    if (!panel.Visible) panel.Show();   // ShowWithoutActivation + WS_EX_NOACTIVATE：不搶遊戲焦點
                    panel.Raise();
                    panel.SelectTab(0);
                }
                panel.ShowItem(item, true);
            }
            catch (Exception ex) { Log.Error("OnItem", ex); }
        }

        void TogglePanel()
        {
            if (panel.Visible) { panel.Hide(); return; }
            PlacePanel();
            panel.Show();      // 不呼叫 Activate()：展開面板不會搶走遊戲焦點
            panel.Raise();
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
