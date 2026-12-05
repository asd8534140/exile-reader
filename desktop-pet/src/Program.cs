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
                try { Native.SetProcessDPIAware(); } catch (Exception) { }   // 高 DPI：桌寵與圈圈依螢幕縮放比例正確大小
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
        RingForm ring;
        PillForm pill;
        double dpi = SpriteForm.DpiScale();

        public PetContext()
        {
            Log.Secret = st.RoomToken;
            panel = new PanelForm(st);
            Rectangle wa = Screen.PrimaryScreen.WorkingArea;
            sprite.ApplySize(st.PetSize, st.PetAlpha);
            sprite.ConfigureRotation(st.AutoMotion, st.MotionSeconds);
            int x = st.PetX >= 0 ? st.PetX : wa.Right - sprite.Width - 40;
            int y = st.PetY >= 0 ? st.PetY : wa.Bottom - sprite.Height - 40;
            sprite.Location = ClampToScreen(new Point(x, y));
            sprite.Clicked += OnPetClick;
            sprite.Moved += delegate { if (panel.Visible) PlacePanel(); FollowMenu(); };
            sprite.Resized += delegate { CloseMenu(); };
            sprite.LocationChanged += delegate { st.PetX = sprite.Left; st.PetY = sprite.Top; };
            sprite.FormClosed += delegate { st.Save(); };
            // 查價的狀態 → 搜尋／成功／失敗動畫；幫我買 → 思考／成功／失敗動畫（兩邊互不覆蓋）
            panel.MoodChanged += delegate (PetMood m, string badge, bool fromPrice) { sprite.SetMood(m, fromPrice); };
            panel.MotionRequested += delegate (string id) { sprite.PlayClip(id); };
            panel.PetSettingsChanged += delegate
            {
                sprite.ApplySize(st.PetSize, st.PetAlpha);
                sprite.ConfigureRotation(st.AutoMotion, st.MotionSeconds);
            };
            watcher.ItemTextCopied += OnItem;

            tray.Icon = MakeIcon();
            tray.Text = "POE 桌寵";
            var menu = new ContextMenuStrip();
            menu.Items.Add("顯示／收起面板", null, delegate { TogglePanel(); });
            menu.Items.Add("小精靈移到螢幕右下角", null, delegate { CloseMenu(); sprite.Location = ClampToScreen(new Point(wa.Right - sprite.Width - 40, wa.Bottom - sprite.Height - 40)); sprite.Redraw(); });
            menu.Items.Add("離開", null, delegate { Quit(); });
            tray.ContextMenuStrip = menu;
            tray.DoubleClick += delegate { TogglePanel(); };
            tray.Visible = true;

            sprite.Show();
            sprite.Redraw();
        }

        void OnItem(string text)
        {
            try
            {
                ParsedItem item = ItemParser.Parse(text);
                // 非裝備（寶石／通貨／地圖／沒有物品等級）一律安靜忽略：不彈窗、不查價、桌寵不動
                if (item == null || !item.IsGear) return;
                sprite.SetMood(PetMood.Alert, true);
                sprite.Raise();
                if (st.AutoExpand)
                {
                    PlacePanel();
                    if (!panel.Visible) panel.Show();   // ShowWithoutActivation + WS_EX_NOACTIVATE：不搶遊戲焦點
                    panel.Raise();
                    panel.SelectTab(PanelForm.TabPrice);
                }
                panel.ShowItem(item, true);
            }
            catch (Exception ex) { Log.Error("OnItem", ex); }
        }

        // ------------------------------------------------------------ 點桌寵：Q 彈 + 圈圈選單 + 聊天小長條
        bool MenuOpen { get { return ring != null || pill != null; } }

        void OnPetClick()
        {
            try
            {
                if (MenuOpen) { CloseMenu(); return; }          // 再點一次桌寵 = 收起
                if (sprite.PlayingClip) return;                 // 連點：Q 彈播完前不重複開
                sprite.PlayTap();
                OpenMenu();
            }
            catch (Exception ex) { Log.Error("OnPetClick", ex); CloseMenu(); }
        }

        void OpenMenu()
        {
            Rectangle area = Screen.FromPoint(sprite.Location).WorkingArea;
            Rectangle body = sprite.CharacterBounds();
            var r = new RingForm();
            if (!r.Place(body, area, dpi)) { r.Dispose(); return; }   // 螢幕太小排不下：不開，不當機
            r.Selected += OnRingSelected;
            ring = r;
            r.Show();
            Native.KeepTopmost(r.Handle);
            sprite.SetMenuOpen(true);
            var p = new PillForm(dpi);
            p.Submitted += delegate (string q) { CloseMenu(); ShowPanel(PanelForm.TabReader); panel.ReaderSearch(q); };
            pill = p;
            PlacePill();
            p.Show();
            p.Raise();
            sprite.Raise();
        }

        void PlacePill()
        {
            if (pill == null) return;
            Rectangle body = sprite.CharacterBounds();
            Rectangle wa = Screen.FromPoint(sprite.Location).WorkingArea;
            int px = body.Left + (body.Width - pill.Width) / 2;
            int py = body.Top + (int)(body.Height * 0.62);
            pill.Location = new Point(Math.Max(wa.Left, Math.Min(px, wa.Right - pill.Width)), Math.Max(wa.Top, Math.Min(py, wa.Bottom - pill.Height)));
        }

        void FollowMenu()
        {
            if (ring != null) ring.Follow(sprite.CharacterBounds());
            PlacePill();
        }

        void CloseMenu()
        {
            RingForm r = ring; PillForm p = pill;
            ring = null; pill = null;
            if (r != null) { try { r.Hide(); r.Close(); } catch (Exception) { } }
            if (p != null) { try { p.Hide(); p.Close(); } catch (Exception) { } }
            sprite.SetMenuOpen(false);
        }

        void OnRingSelected(string command)
        {
            try
            {
                switch (command)
                {
                    case "exit": Quit(); return;
                    case "reader": CloseMenu(); ShowPanel(PanelForm.TabReader); break;
                    case "price": CloseMenu(); ShowPanel(PanelForm.TabPrice); break;
                    case "buy": CloseMenu(); ShowPanel(PanelForm.TabBuy); break;
                    case "motions": CloseMenu(); ShowPanel(PanelForm.TabMotions); break;
                    case "build": CloseMenu(); ShowPanel(PanelForm.TabBuild); break;
                    case "settings": CloseMenu(); ShowPanel(PanelForm.TabSettings); break;
                }
            }
            catch (Exception ex) { Log.Error("OnRingSelected", ex); }
        }

        void ShowPanel(int tab)
        {
            PlacePanel();
            if (!panel.Visible) panel.Show();
            panel.Raise();
            panel.SelectTab(tab);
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

        Point ClampToScreen(Point p)
        {
            Rectangle wa = Screen.FromPoint(p).WorkingArea;
            return new Point(Math.Max(wa.Left, Math.Min(p.X, wa.Right - sprite.Width)), Math.Max(wa.Top, Math.Min(p.Y, wa.Bottom - sprite.Height)));
        }

        /// <summary>系統匣圖示：直接取原版 idle 動作第一格（不重畫）。</summary>
        static Icon MakeIcon()
        {
            try
            {
                string dir = SpriteForm.FindAssetDir();
                if (dir != null)
                {
                    string first = SpriteManifest.Load(dir).Actions["idle"].Pages[0];
                    using (var sheet = new Bitmap(System.IO.Path.Combine(dir, first)))
                    using (var bmp = new Bitmap(32, 32))
                    using (Graphics g = Graphics.FromImage(bmp))
                    {
                        g.InterpolationMode = System.Drawing.Drawing2D.InterpolationMode.HighQualityBicubic;
                        g.DrawImage(sheet, new Rectangle(0, 0, 32, 32), 0, 0, 192, 192, GraphicsUnit.Pixel);
                        return Icon.FromHandle(bmp.GetHicon());
                    }
                }
            }
            catch (Exception) { }
            return SystemIcons.Application;
        }

        void Quit()
        {
            CloseMenu();
            st.Save();
            tray.Visible = false;
            watcher.Dispose();
            panel.Close();
            sprite.Close();
            ExitThread();
        }
    }
}
