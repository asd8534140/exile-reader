using System;
using System.Drawing;
using System.Threading;
using System.Windows.Forms;

namespace PoePet
{
    static class Program
    {
        public static bool SelfTest;

        [STAThread]
        static int Main(string[] args)
        {
            SelfTest = Array.IndexOf(args, "--selftest") >= 0;
            Diag.Header(args);
            try
            {
                bool created;
                // 自我測試用另一個名稱的 mutex，不會和正在跑的桌寵衝突
                using (var mutex = new Mutex(true, SelfTest ? "PoePet.SelfTest.v1" : "PoePet.SingleInstance.v1", out created))
                {
                    if (!created)
                    {
                        Diag.Step("已有另一個桌寵在執行（mutex 已被占用），本次不重複啟動");
                        if (!SelfTest) MessageBox.Show("POE 桌寵已經在執行了。\n\n請看螢幕上的小克，或右下角系統匣（可能收在「^」裡）。\n若看不到，請到工作管理員結束 PoePet.exe 後再開一次。", "POE 桌寵", MessageBoxButtons.OK, MessageBoxIcon.Information);
                        return 3;
                    }
                    Diag.Step("mutex ok");
                    try { Native.SetProcessDPIAware(); Diag.Step("DPI aware ok"); } catch (Exception ex) { Diag.Step("DPI aware 略過：" + ex.Message); }   // 高 DPI：桌寵與圈圈依螢幕縮放比例正確大小
                    Application.EnableVisualStyles();
                    Application.SetCompatibleTextRenderingDefault(false);
                    Http.Init();
                    Diag.Step("WinForms / Http 初始化 ok");
                    // 任何未處理例外都只記錄（並顯示一次中文提示），不讓桌寵（或遊戲旁的視窗）崩潰
                    Application.SetUnhandledExceptionMode(UnhandledExceptionMode.CatchException);
                    Application.ThreadException += delegate (object s, ThreadExceptionEventArgs e) { Diag.Fatal("ThreadException", e.Exception, false); };
                    AppDomain.CurrentDomain.UnhandledException += delegate (object s, UnhandledExceptionEventArgs e)
                    {
                        Exception ex = e.ExceptionObject as Exception;
                        if (ex != null) Diag.Fatal("UnhandledException", ex, true);
                    };
                    PetContext ctx;
                    try { ctx = new PetContext(); }
                    catch (Exception ex) { Diag.Fatal("啟動桌寵（建立視窗）", ex, true); return 2; }
                    Diag.Step("PetContext 建立完成，進入訊息迴圈");
                    Application.Run(ctx);
                    Diag.Step("訊息迴圈結束（正常離開）exitCode=" + Environment.ExitCode);
                    return Environment.ExitCode;
                }
            }
            catch (Exception ex)
            {
                Diag.Fatal("Main", ex, true);
                return 1;
            }
        }
    }

    class PetContext : ApplicationContext
    {
        readonly Settings st = Settings.Load();
        readonly SpriteForm sprite;
        readonly PanelForm panel;
        ClipboardWatcher watcher;
        readonly NotifyIcon tray = new NotifyIcon();
        int selfCopied;
        RingForm ring;
        PillForm pill;
        double dpi = SpriteForm.DpiScale();

        public PetContext()
        {
            Log.Secret = st.RoomToken;
            Diag.Step("設定載入 ok（Realm=" + st.Realm + " PetSize=" + st.PetSize + " 位置=" + st.PetX + "," + st.PetY + "）");
            sprite = new SpriteForm();
            Diag.Step("桌寵視窗建立 ok" + (sprite.AssetError.Length > 0 ? "（素材載入失敗：" + sprite.AssetError + "）" : "（動畫素材載入 ok）"));
            panel = new PanelForm(st);
            Diag.Step("面板建立 ok（6 個分頁）");
            Rectangle wa = Screen.PrimaryScreen.WorkingArea;
            sprite.ApplySize(st.PetSize, st.PetAlpha);
            sprite.ConfigureRotation(st.AutoMotion, st.MotionSeconds);
            int x = st.PetX >= 0 ? st.PetX : wa.Right - sprite.Width - 40;
            int y = st.PetY >= 0 ? st.PetY : wa.Bottom - sprite.Height - 40;
            Point start = ClampToScreen(new Point(x, y));
            // 上次的位置若已不在任何螢幕內（拔掉螢幕、改解析度）→ 回到主螢幕右下角，不會「看不到桌寵」
            if (!OnAnyScreen(new Rectangle(start, sprite.Size))) start = ClampToScreen(new Point(wa.Right - sprite.Width - 40, wa.Bottom - sprite.Height - 40));
            sprite.Location = start;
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

            // 剪貼簿監聽：失敗時桌寵仍照常顯示，只是不能 Ctrl+C 查價（並明確告知）
            try
            {
                watcher = new ClipboardWatcher();
                watcher.ItemTextCopied += Program.SelfTest ? new Action<string>(OnSelfTestCopy) : new Action<string>(OnItem);
                Diag.Step("剪貼簿監聽 ok");
            }
            catch (Exception ex)
            {
                watcher = null;
                Diag.Step("剪貼簿監聽失敗：" + ex.GetType().Name + ": " + ex.Message);
                Log.Error("ClipboardWatcher", ex);
                try { MessageBox.Show("無法監聽剪貼簿（" + Diag.Explain(ex) + "）。\n桌寵仍會顯示，但按 Ctrl+C 不會自動查價。\n詳細紀錄：" + Diag.LogPath, "POE 桌寵", MessageBoxButtons.OK, MessageBoxIcon.Warning); } catch (Exception) { }
            }

            try
            {
                tray.Icon = MakeIcon();
                tray.Text = "POE 桌寵";
                var menu = new ContextMenuStrip();
                menu.Items.Add("顯示／收起面板", null, delegate { TogglePanel(); });
                menu.Items.Add("小精靈移到螢幕右下角", null, delegate { CloseMenu(); sprite.Location = ClampToScreen(new Point(wa.Right - sprite.Width - 40, wa.Bottom - sprite.Height - 40)); sprite.Redraw(); });
                menu.Items.Add("離開", null, delegate { Quit(); });
                tray.ContextMenuStrip = menu;
                tray.DoubleClick += delegate { TogglePanel(); };
                tray.Visible = true;
                Diag.Step("系統匣圖示 ok");
            }
            catch (Exception ex) { Diag.Step("系統匣圖示失敗（不影響桌寵）：" + ex.Message); Log.Error("tray", ex); }

            sprite.Show();
            sprite.Redraw();
            Diag.Step("桌寵已顯示：visible=" + sprite.Visible + " bounds=" + sprite.Bounds + " handle=" + sprite.Handle + " frames=" + sprite.FramesDrawn + " layeredOk=" + sprite.LastUpdateOk);
            if (Program.SelfTest) StartSelfTest();
            else Diag.Step("RUNNING（桌寵啟動完成）");
        }

        static bool OnAnyScreen(Rectangle r)
        {
            foreach (Screen s in Screen.AllScreens) { Rectangle i = Rectangle.Intersect(s.WorkingArea, r); if (i.Width >= r.Width / 2 && i.Height >= r.Height / 2) return true; }
            return false;
        }

        // ------------------------------------------------------------ 自我測試（--selftest）：真的開視窗、播動畫、收剪貼簿，再寫結果並離開
        void OnSelfTestCopy(string text) { selfCopied++; }

        void StartSelfTest()
        {
            var t = new System.Windows.Forms.Timer();
            int phase = 0;
            t.Interval = 1500;
            t.Tick += delegate
            {
                try
                {
                    phase++;
                    if (phase == 1)
                    {
                        try { Clipboard.SetText("Item Class: Rings\nRarity: Rare\nDoom Whorl\nAmethyst Ring\n--------\nItem Level: 84\n--------\n+97 to maximum Life\n+30 to maximum Mana\n+36% to Lightning Resistance"); Diag.Step("selftest: 已寫入剪貼簿樣本"); }
                        catch (Exception ex) { Diag.Step("selftest: 寫剪貼簿失敗（" + ex.Message + "）"); }
                        sprite.PlayTap();
                    }
                    if (phase == 3)
                    {
                        t.Stop();
                        var fails = new System.Collections.Generic.List<string>();
                        if (!sprite.Visible) fails.Add("桌寵視窗不可見");
                        if (sprite.AssetError.Length > 0) fails.Add("動畫素材：" + sprite.AssetError);
                        if (sprite.FramesDrawn < 5) fails.Add("動畫畫格數太少 " + sprite.FramesDrawn);
                        if (!sprite.LastUpdateOk) fails.Add("UpdateLayeredWindow 失敗 win32=" + Native.LastError);
                        if (sprite.Sprite != null && sprite.Sprite.Failed) fails.Add("圖集載入失敗");
                        if (watcher == null) fails.Add("剪貼簿監聽未啟動");
                        else if (selfCopied < 1) fails.Add("剪貼簿事件沒有收到");
                        Rectangle wa = Screen.PrimaryScreen.WorkingArea;
                        var ring = new RingForm();
                        if (!ring.Place(sprite.CharacterBounds(), wa, dpi)) fails.Add("圈圈選單排不下");
                        else { ring.Show(); ring.Close(); }
                        panel.Show(); panel.Hide();
                        Diag.Step("selftest: frames=" + sprite.FramesDrawn + " clipboardEvents=" + selfCopied + " bounds=" + sprite.Bounds);
                        if (fails.Count == 0) { Diag.Step("SELFTEST PASS"); Environment.ExitCode = 0; }
                        else { foreach (string f in fails) Diag.Step("SELFTEST FAIL: " + f); Environment.ExitCode = 10; }
                        Quit();
                    }
                }
                catch (Exception ex) { Diag.Step("SELFTEST FAIL: 例外 " + ex); Environment.ExitCode = 11; Quit(); }
            };
            t.Start();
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
            if (watcher != null) watcher.Dispose();
            panel.Close();
            sprite.Close();
            ExitThread();
        }
    }
}
