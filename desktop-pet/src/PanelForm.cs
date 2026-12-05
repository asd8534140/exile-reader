using System;
using System.Collections.Generic;
using System.Diagnostics;
using System.Drawing;
using System.Globalization;
using System.Threading;
using System.Windows.Forms;

namespace PoePet
{
    /// <summary>
    /// 展開後的操作面板：查價 / 幫我買 / 設定 三個獨立分頁。
    /// 面板本身是「不可啟用」視窗（WS_EX_NOACTIVATE），點按鈕、勾選、捲動都不會搶遊戲焦點；
    /// 只有使用者主動用滑鼠點進輸入框時，才暫時允許啟用以便打字，失去焦點後立刻恢復。
    /// </summary>
    public class PanelForm : Form
    {
        // 手機版配色（ReaderView.java：BG / PANEL / GOLD / INK / MUTED）
        static readonly Color Bg = Skin.BG, Card = Skin.PANEL, Accent = Skin.GOLD, Fg = Skin.INK, Muted = Skin.MUTED,
            Good = Color.FromArgb(130, 230, 170), Bad = Color.FromArgb(255, 130, 130), Warn = Color.FromArgb(255, 170, 90);

        readonly Settings st;
        readonly ToolTip tip = new ToolTip();
        readonly Font font = new Font("Microsoft JhengHei UI", 9f);
        readonly Font small = new Font("Microsoft JhengHei UI", 8.25f);
        readonly Font bold = new Font("Microsoft JhengHei UI", 10f, FontStyle.Bold);

        Button btnTw, btnIntl;
        // 分頁順序與桌寵圈圈選單相同：編年史、查價、幫我買、動作、機體、設定
        public const int TabReader = 0, TabPrice = 1, TabBuy = 2, TabMotions = 3, TabBuild = 4, TabSettings = 5, TabCount = 6;
        Button[] tabButtons = new Button[TabCount];
        Panel[] tabs = new Panel[TabCount];
        int activeTab;

        // ---- 查價分頁狀態（只屬於查價）----
        Label lblItem, lblNote, lblStatus;
        Panel modScroll;
        TextBox txtResult;
        CheckBox chkIlvl;
        ParsedItem current;
        List<FilterRow> rows = new List<FilterRow>();
        int itemVersion, searchVersion;
        PriceResult lastPrice;
        bool openAfter, searching, searchQueued;
        DateTime lastSearchAt = DateTime.MinValue;
        readonly System.Windows.Forms.Timer gapTimer = new System.Windows.Forms.Timer();
        public int MinSearchGapMs = 1500;

        // ---- 幫我買分頁狀態（只屬於幫我買）----
        TextBox txtBuy;
        Label lblBuyStatus, lblBuyRealm;
        Button btnBuy;
        bool buying;

        // ---- 設定分頁 ----
        TextBox txtLeagueTw, txtLeagueIntl, txtToken;
        NumericUpDown numTier, numRelax;
        CheckBox chkAuto, chkExpand, chkAi, chkMotion;
        ComboBox cmbSize;
        NumericUpDown numAlpha, numMotion;

        /// <summary>fromPrice = true：查價造成的狀態（會更新價格標籤）；false：幫我買（不動價格標籤）。</summary>
        public event Action<PetMood, string, bool> MoodChanged;
        /// <summary>動作分頁：請桌寵播放某個動作。</summary>
        public event Action<string> MotionRequested;
        /// <summary>設定分頁按下儲存：桌寵大小／透明度／輪播已變更。</summary>
        public event Action PetSettingsChanged;

        public PanelForm(Settings settings)
        {
            st = settings;
            AutoScaleDimensions = new SizeF(96F, 96F);
            AutoScaleMode = AutoScaleMode.Dpi;
            FormBorderStyle = FormBorderStyle.None;
            ShowInTaskbar = false;
            TopMost = true;
            StartPosition = FormStartPosition.Manual;
            BackColor = Bg;
            ForeColor = Fg;
            Font = font;
            Size = new Size(430, 660);
            Padding = new Padding(1);
            BuildChrome();
            BuildReaderTab();
            BuildPriceTab();
            BuildBuyTab();
            BuildMotionsTab();
            BuildBuildTab();
            BuildSettingsTab();
            SelectTab(TabPrice);
            RefreshRealmButtons();
            gapTimer.Tick += delegate { gapTimer.Stop(); RunSearch(openAfter); };
            Paint += delegate (object s, PaintEventArgs e) { using (var pen = new Pen(Accent)) e.Graphics.DrawRectangle(pen, 0, 0, Width - 1, Height - 1); };
            Deactivate += delegate { if (IsHandleCreated) Native.ForbidActivate(Handle); };
        }

        // ------------------------------------------------------------ 不搶焦點
        protected override bool ShowWithoutActivation { get { return true; } }

        protected override CreateParams CreateParams
        {
            get
            {
                CreateParams cp = base.CreateParams;
                cp.ExStyle |= Native.WS_EX_NOACTIVATE | Native.WS_EX_TOOLWINDOW | Native.WS_EX_TOPMOST;
                return cp;
            }
        }

        public void Raise() { if (IsHandleCreated && Visible) Native.KeepTopmost(Handle); }

        /// <summary>使用者用滑鼠點進輸入框 → 暫時允許啟用以便打字；Deactivate 時自動恢復。</summary>
        void HookInput(Control c)
        {
            MouseEventHandler h = delegate { if (IsHandleCreated) Native.AllowActivate(Handle); };
            c.MouseDown += h;
            foreach (Control k in c.Controls) k.MouseDown += h;   // NumericUpDown 內部的編輯框
        }

        // ------------------------------------------------------------ 外框
        Button Flat(string text, int x, int y, int w, int h, Color back, Color fore)
        {
            var b = new Button();
            b.Text = text; b.SetBounds(x, y, w, h);
            b.FlatStyle = FlatStyle.Flat; b.FlatAppearance.BorderSize = 0;
            b.BackColor = back; b.ForeColor = fore; b.Font = font; b.Cursor = Cursors.Hand;
            b.UseVisualStyleBackColor = false;
            b.TabStop = false;
            return b;
        }

        Label Lbl(Control parent, string text, int x, int y, int w, int h, Color color, Font f)
        {
            var l = new Label();
            l.Text = text; l.SetBounds(x, y, w, h); l.ForeColor = color; l.Font = f; l.BackColor = Color.Transparent;
            parent.Controls.Add(l);
            return l;
        }

        void BuildChrome()
        {
            var title = new Panel(); title.SetBounds(1, 1, Width - 2, 36); title.BackColor = Card;
            Controls.Add(title);
            Lbl(title, "✦ POE 桌寵", 10, 8, 90, 22, Accent, bold);
            btnTw = Flat("台服", 108, 5, 58, 26, Card, Fg);
            btnIntl = Flat("國際服", 170, 5, 66, 26, Card, Fg);
            btnTw.Click += delegate { SetRealm("tw"); };
            btnIntl.Click += delegate { SetRealm("international"); };
            title.Controls.Add(btnTw); title.Controls.Add(btnIntl);
            tip.SetToolTip(btnTw, "切換目前分頁使用的伺服器（查價與幫我買各自獨立）");
            Button close = Flat("—", title.Width - 40, 4, 32, 28, Card, Fg);
            close.Click += delegate { Hide(); };
            title.Controls.Add(close);
            tip.SetToolTip(close, "收起面板（點小精靈可再展開）");
            Point down = Point.Empty; bool drag = false;
            title.MouseDown += delegate (object s, MouseEventArgs e) { if (e.Button == MouseButtons.Left) { drag = true; down = Cursor.Position; } };
            title.MouseMove += delegate
            {
                if (!drag) return;
                Point p = Cursor.Position;
                Location = new Point(Left + p.X - down.X, Top + p.Y - down.Y); down = p;
            };
            title.MouseUp += delegate { drag = false; };

            string[] names = { "編年史", "查價", "幫我買", "動作", "機體", "設定" };
            int tw = (Width - 2) / TabCount;
            for (int i = 0; i < TabCount; i++)
            {
                int idx = i;
                tabButtons[i] = Flat(names[i], 1 + i * tw, 38, tw, 30, Bg, Muted);
                tabButtons[i].Click += delegate { SelectTab(idx); };
                Controls.Add(tabButtons[i]);
                tabs[i] = new Panel();
                tabs[i].SetBounds(1, 70, Width - 2, Height - 71);
                tabs[i].BackColor = Bg;
                Controls.Add(tabs[i]);
            }
        }

        public void SelectTab(int i)
        {
            activeTab = i;
            for (int k = 0; k < TabCount; k++)
            {
                tabs[k].Visible = k == i;
                tabButtons[k].BackColor = k == i ? Card : Bg;
                tabButtons[k].ForeColor = k == i ? Accent : Muted;
            }
            RefreshRealmButtons();
        }

        string TabRealm { get { return activeTab == TabBuy ? st.BuyRealm : st.Realm; } }

        void RefreshRealmButtons()
        {
            bool tw = TabRealm == "tw";
            btnTw.BackColor = tw ? Accent : Card; btnTw.ForeColor = tw ? Color.Black : Fg;
            btnIntl.BackColor = !tw ? Accent : Card; btnIntl.ForeColor = !tw ? Color.Black : Fg;
            if (lblBuyRealm != null) lblBuyRealm.Text = "幫我買使用：" + (st.BuyRealm == "tw" ? "台服（" + st.LeagueTw + "）" : "國際服（" + st.LeagueIntl + "）") + "　← 右上角可切換";
        }

        void SetRealm(string realm)
        {
            if (activeTab == TabBuy)
            {
                if (st.BuyRealm == realm) return;
                st.BuyRealm = realm; st.Save(); RefreshRealmButtons();   // 只影響「幫我買」，不碰查價
                return;
            }
            if (st.Realm == realm) return;
            st.Realm = realm; st.Save();
            RefreshRealmButtons();
            lastPrice = null;
            if (current != null) ShowItem(current, false);
        }

        void Mood(PetMood m, string badge, bool fromPrice)
        {
            Action<PetMood, string, bool> h = MoodChanged;
            if (h != null) h(m, badge, fromPrice);
        }

        // ------------------------------------------------------------ 查價分頁
        void BuildPriceTab()
        {
            Panel t = tabs[TabPrice];
            lblItem = Lbl(t, "在遊戲裡對裝備按 Ctrl+C（或 Ctrl+Alt+C），這裡就會自動出現詞綴與價格。", 10, 8, 408, 40, Fg, bold);
            lblNote = Lbl(t, "", 10, 48, 408, 44, Warn, small);
            modScroll = new Panel();
            modScroll.SetBounds(8, 94, 412, 262); modScroll.BackColor = Card; modScroll.AutoScroll = true;
            t.Controls.Add(modScroll);

            chkIlvl = new CheckBox(); chkIlvl.Text = "限制物品等級 ≥ 此裝備"; chkIlvl.SetBounds(10, 360, 200, 22);
            chkIlvl.ForeColor = Fg; chkIlvl.Checked = st.UseIlvl; chkIlvl.BackColor = Color.Transparent; chkIlvl.TabStop = false;
            chkIlvl.CheckedChanged += delegate { st.UseIlvl = chkIlvl.Checked; st.Save(); };
            t.Controls.Add(chkIlvl);

            Button again = Flat("查價", 10, 386, 96, 30, Accent, Color.Black);
            Button open = Flat("開啟市集網頁", 112, 386, 120, 30, Card, Fg);
            Button reset = Flat("重設勾選", 238, 386, 90, 30, Card, Fg);
            Button none = Flat("全不勾", 334, 386, 84, 30, Card, Fg);
            again.Click += delegate { RunSearch(false); };
            open.Click += delegate { OpenMarket(); };
            reset.Click += delegate { if (current != null) ShowItem(current, false); };
            none.Click += delegate { foreach (FilterRow r in rows) r.Checked = false; BuildRowControls(); };
            t.Controls.Add(again); t.Controls.Add(open); t.Controls.Add(reset); t.Controls.Add(none);

            lblStatus = Lbl(t, "", 10, 422, 408, 40, Muted, small);
            txtResult = new TextBox();
            txtResult.SetBounds(8, 464, 412, 118); txtResult.Multiline = true; txtResult.ReadOnly = true; txtResult.ScrollBars = ScrollBars.Vertical;
            txtResult.BackColor = Card; txtResult.ForeColor = Fg; txtResult.BorderStyle = BorderStyle.None; txtResult.Font = font;
            txtResult.TabStop = false;
            t.Controls.Add(txtResult);
            HookInput(txtResult);
        }

        /// <summary>收到剪貼簿裝備文字後呼叫（已確認是可查詞綴的裝備）。</summary>
        public void ShowItem(ParsedItem item, bool alert)
        {
            current = item;
            lastPrice = null;
            string note = "";
            bool wantTw = item.IsCjk;
            if (wantTw != (st.Realm == "tw"))
            {
                st.Realm = wantTw ? "tw" : "international"; st.Save(); RefreshRealmButtons();
                note = "物品是" + (wantTw ? "中文" : "英文") + "文字，查價已自動切到" + (wantTw ? "台服" : "國際服") + "。";
            }
            string rar = item.Rarity == "Rare" ? "稀有" : item.Rarity == "Magic" ? "魔法" : item.Rarity == "Unique" ? "傳奇" : item.Rarity == "Normal" ? "普通" : item.Rarity;
            string title = item.Name;
            if (item.Base.Length > 0 && item.Base != item.Name) title += "\n" + item.Base;
            lblItem.Text = title;
            var meta = new List<string>();
            meta.Add(rar);
            if (item.ItemLevel > 0) meta.Add("iLv " + item.ItemLevel);
            if (item.Sockets.Length > 0) meta.Add("插槽 " + item.Sockets);
            foreach (string inf in item.Influences) meta.Add(inf);
            if (item.Corrupted) meta.Add("已腐化");
            if (item.Mirrored) meta.Add("已鏡像");
            meta.Add(string.Format("{0}（{1}）", st.Realm == "tw" ? "台服" : "國際服", st.League));
            if (!item.HasAdvanced && item.Mods.Count > 0 && item.Rarity != "Unique")
                note += " 一般複製沒有階級：T 由資料庫依基底、物等、數值推算（標「推算」）；同數值可能跨階級者標「階級待確認」並不勾選。";
            lblNote.Text = note.Trim();
            lblStatus.ForeColor = Muted;
            lblStatus.Text = string.Join(" · ", meta.ToArray());
            txtResult.Text = "";
            int my = ++itemVersion;
            Mood(alert ? PetMood.Alert : PetMood.Busy, "", true);
            string realm = st.Realm;
            ThreadPool.QueueUserWorkItem(delegate
            {
                StatDb db = null; string err = "";
                try { db = TradeClient.GetStats(realm); }
                catch (PetNetException ex) { err = ex.Message; }
                catch (Exception) { err = "詞綴庫格式異常"; }
                try
                {
                    BeginInvoke(new Action(delegate
                    {
                        try
                        {
                            if (my != itemVersion) return;
                            rows = TradeClient.BuildRows(item, db, st);
                            BuildRowControls();
                            if (db == null) { lblStatus.ForeColor = Bad; lblStatus.Text = "詞綴庫載入失敗：" + err; Mood(PetMood.Sad, "", true); return; }
                            int ok = 0, pend = 0;
                            foreach (FilterRow r in rows) { if (r.Stat != null) ok++; if (r.Mod.Pending.Length > 0 && r.Mod.Tier == 0) pend++; }
                            lblStatus.Text += "\n詞綴對照 " + ok + "/" + rows.Count + "，自動勾選 " + CountChecked() + " 條" + (pend > 0 ? "，階級待確認 " + pend + " 條" : "");
                            if (st.AutoSearch) RunSearch(false); else Mood(PetMood.Alert, "", true);
                        }
                        catch (Exception ex) { Log.Error("ShowItem.UI", ex); }
                    }));
                }
                catch (Exception) { }
            });
        }

        int CountChecked()
        {
            int n = 0; foreach (FilterRow r in rows) if (r.Checked) n++;
            return n;
        }

        void BuildRowControls()
        {
            modScroll.SuspendLayout();
            modScroll.Controls.Clear();
            int y = 4;
            foreach (FilterRow row in rows)
            {
                FilterRow r = row;
                var cb = new CheckBox();
                string tag = r.Mod.Tag();
                cb.Text = (tag.Length > 0 ? tag + " " : "") + r.Mod.Text + (r.Stat == null ? "（詞庫無對應）" : "");
                cb.SetBounds(6, y, 262, 34);
                cb.Checked = r.Checked; cb.Enabled = r.Stat != null; cb.TabStop = false;
                bool pending = r.Mod.Pending.Length > 0 && r.Mod.Tier == 0 && (r.Mod.Kind == "explicit" || r.Mod.Kind == "crafted");
                cb.ForeColor = r.Stat == null ? Muted : pending ? Warn : (r.Mod.Kind == "fractured" || r.Mod.Influence ? Accent : Fg);
                cb.BackColor = Color.Transparent; cb.Font = small;
                cb.CheckedChanged += delegate { r.Checked = cb.Checked; };
                tip.SetToolTip(cb, r.Mod.Raw + (r.Stat != null ? "\n→ " + r.Stat.Id : "") + (r.Mod.Pending.Length > 0 ? "\n待確認：" + r.Mod.Pending : ""));
                modScroll.Controls.Add(cb);

                var min = new TextBox(); min.SetBounds(274, y + 5, 52, 22); min.Text = r.Min; min.Enabled = r.Stat != null;
                var max = new TextBox(); max.SetBounds(332, y + 5, 52, 22); max.Text = r.Max; max.Enabled = r.Stat != null;
                foreach (TextBox tb in new TextBox[] { min, max }) { tb.BackColor = Bg; tb.ForeColor = Fg; tb.BorderStyle = BorderStyle.FixedSingle; tb.Font = small; HookInput(tb); }
                min.TextChanged += delegate { r.Min = min.Text; };
                max.TextChanged += delegate { r.Max = max.Text; };
                tip.SetToolTip(min, "下限（留空＝不限）");
                tip.SetToolTip(max, "上限（留空＝不限）");
                modScroll.Controls.Add(min); modScroll.Controls.Add(max);
                y += 38;
            }
            if (rows.Count == 0)
            {
                var l = new Label(); l.Text = "（沒有可查詢的詞綴）"; l.ForeColor = Muted; l.SetBounds(8, 8, 300, 20); l.BackColor = Color.Transparent;
                modScroll.Controls.Add(l);
            }
            modScroll.ResumeLayout();
        }

        /// <summary>查價（含節流）：同時只跑一個請求；連續觸發會合併成「最後一次」，且與上次至少間隔 MinSearchGapMs。</summary>
        void RunSearch(bool thenOpen)
        {
            if (current == null || !current.IsGear) return;
            if (thenOpen) openAfter = true;
            if (searching) { searchQueued = true; return; }
            double wait = MinSearchGapMs - (DateTime.UtcNow - lastSearchAt).TotalMilliseconds;
            if (wait > 50)
            {
                lblStatus.ForeColor = Muted; lblStatus.Text = "稍候，避免被官方市集限流…";
                gapTimer.Stop(); gapTimer.Interval = (int)wait; gapTimer.Start();
                return;
            }
            searching = true;
            lastSearchAt = DateTime.UtcNow;
            int my = ++searchVersion;
            int myItem = itemVersion;
            string realm = st.Realm, league = st.League;
            ParsedItem item = current;
            bool useIlvl = chkIlvl.Checked;
            lblStatus.ForeColor = Muted;
            lblStatus.Text = "查價中…（已勾 " + CountChecked() + " 條詞綴）";
            Mood(PetMood.Busy, "", true);
            ThreadPool.QueueUserWorkItem(delegate
            {
                PriceResult res;
                try { res = TradeClient.Search(realm, league, item, rows, useIlvl); }
                catch (PetNetException ex) { res = new PriceResult(); res.Error = ex.Message; }
                catch (Exception) { res = new PriceResult(); res.Error = "查價發生未預期的錯誤。"; }
                try
                {
                    BeginInvoke(new Action(delegate
                    {
                        try
                        {
                            searching = false;
                            if (my == searchVersion && myItem == itemVersion) ShowPrice(res);
                            if (searchQueued) { searchQueued = false; RunSearch(false); }
                        }
                        catch (Exception ex) { Log.Error("RunSearch.UI", ex); searching = false; }
                    }));
                }
                catch (Exception) { searching = false; }
            });
        }

        void ShowPrice(PriceResult res)
        {
            lastPrice = res;
            if (res.Error.Length > 0)
            {
                lblStatus.ForeColor = Bad; lblStatus.Text = res.Error;
                Mood(PetMood.Sad, "", true);   // 查價失敗只影響查價分頁與小精靈表情，不碰「幫我買」
            }
            else
            {
                lblStatus.ForeColor = Good; lblStatus.Text = res.Summary;
                txtResult.Text = string.Join("\r\n", res.Lines.ToArray());
                Mood(PetMood.Happy, res.Badge, true);
            }
            if (openAfter && res.Url.Length > 0) { openAfter = false; Open(res.Url); }
        }

        void OpenMarket()
        {
            if (current == null) return;
            if (lastPrice != null && lastPrice.Url.Length > 0) { Open(lastPrice.Url); return; }
            RunSearch(true);
        }

        public static void Open(string url)
        {
            try
            {
                var psi = new ProcessStartInfo(url); psi.UseShellExecute = true;
                Process.Start(psi);
            }
            catch (Exception) { }
        }

        // ------------------------------------------------------------ 幫我買分頁（與查價完全獨立）
        void BuildBuyTab()
        {
            Panel t = tabs[TabBuy];
            Lbl(t, "用白話說你要買什麼，雲端會轉成官方市集搜尋條件並開啟網頁。", 10, 10, 408, 36, Fg, font);
            lblBuyRealm = Lbl(t, "", 10, 40, 408, 18, Muted, small);
            txtBuy = new TextBox();
            txtBuy.SetBounds(10, 64, 408, 110); txtBuy.Multiline = true; txtBuy.ScrollBars = ScrollBars.Vertical;
            txtBuy.BackColor = Card; txtBuy.ForeColor = Fg; txtBuy.BorderStyle = BorderStyle.FixedSingle; txtBuy.Font = new Font("Microsoft JhengHei UI", 11f);
            t.Controls.Add(txtBuy);
            HookInput(txtBuy);
            Lbl(t, "範例：生命80 混抗20 紫晶戒指\n　　　三抗各30以上 腰帶 預算 5d\n　　　魔血 穢生 水3", 10, 180, 408, 56, Muted, small);
            btnBuy = Flat("幫我買", 10, 242, 408, 36, Accent, Color.Black);
            btnBuy.Click += delegate { RunBuy(); };
            t.Controls.Add(btnBuy);
            lblBuyStatus = Lbl(t, "", 10, 288, 408, 140, Muted, font);
        }

        void RunBuy()
        {
            if (buying) return;
            string text = txtBuy.Text.Trim();
            if (text.Length == 0) { lblBuyStatus.ForeColor = Bad; lblBuyStatus.Text = "請先輸入需求。"; return; }
            buying = true;
            btnBuy.Enabled = false;
            lblBuyStatus.ForeColor = Muted; lblBuyStatus.Text = "雲端解析中…（最久約 1 分鐘）";
            Mood(PetMood.Busy, "", false);
            string realm = st.BuyRealm, league = st.BuyLeague;
            Settings snap = st;
            ThreadPool.QueueUserWorkItem(delegate
            {
                BuyResult res;
                try { res = BuyClient.Resolve(snap, text); }
                catch (Exception) { res = new BuyResult(); res.Message = "雲端請求發生未預期的錯誤。"; }
                if (res.Ok && res.Url.Length > 1800 && res.PlanJson.Length > 0)
                {
                    try { string shortUrl = TradeClient.ShortUrl(realm, league, res.PlanJson); if (shortUrl != null) res.Url = shortUrl; }
                    catch (Exception) { }
                }
                try
                {
                    BeginInvoke(new Action(delegate
                    {
                        try
                        {
                            buying = false;
                            btnBuy.Enabled = true;
                            lblBuyStatus.ForeColor = res.Ok ? Good : Bad;
                            lblBuyStatus.Text = res.Message;
                            Mood(res.Ok ? PetMood.Happy : PetMood.Sad, "", false);
                            if (res.Ok && res.Url.Length > 0) Open(res.Url);
                        }
                        catch (Exception ex) { Log.Error("RunBuy.UI", ex); buying = false; }
                    }));
                }
                catch (Exception) { buying = false; }
            });
        }

        // ------------------------------------------------------------ 編年史（詞綴階級查詢，只讀既有資料）
        TextBox txtReaderQ, txtReaderOut;
        Label lblReaderStatus;
        int readerVersion;

        void BuildReaderTab()
        {
            Panel t = tabs[TabReader];
            Lbl(t, "編年史：輸入詞綴關鍵字，查各階級的等級與數值範圍。", 10, 10, 408, 22, Fg, font);
            Lbl(t, "資料：官方交易站詞綴表（與查價同一份）＋ Path of Building 階級表（內建、離線）。台服請輸入中文，國際服請輸入英文。", 10, 34, 408, 44, Muted, small);
            txtReaderQ = new TextBox(); txtReaderQ.SetBounds(10, 84, 300, 26);
            txtReaderQ.BackColor = Card; txtReaderQ.ForeColor = Fg; txtReaderQ.BorderStyle = BorderStyle.FixedSingle; txtReaderQ.Font = font;
            t.Controls.Add(txtReaderQ); HookInput(txtReaderQ);
            Button go = Flat("查詢", 318, 82, 100, 30, Card, Accent);
            go.Click += delegate { RunReaderSearch(); };
            t.Controls.Add(go);
            txtReaderQ.KeyDown += delegate (object s2, KeyEventArgs e) { if (e.KeyCode == Keys.Enter) { e.SuppressKeyPress = true; RunReaderSearch(); } };
            lblReaderStatus = Lbl(t, "", 10, 118, 408, 20, Muted, small);
            txtReaderOut = new TextBox();
            txtReaderOut.SetBounds(8, 142, 412, 440); txtReaderOut.Multiline = true; txtReaderOut.ReadOnly = true; txtReaderOut.ScrollBars = ScrollBars.Vertical;
            txtReaderOut.BackColor = Card; txtReaderOut.ForeColor = Fg; txtReaderOut.BorderStyle = BorderStyle.None; txtReaderOut.Font = small; txtReaderOut.TabStop = false;
            t.Controls.Add(txtReaderOut); HookInput(txtReaderOut);
        }

        /// <summary>從桌寵的聊天小長條送來的查詢。</summary>
        public void ReaderSearch(string q)
        {
            SelectTab(TabReader);
            txtReaderQ.Text = q;
            RunReaderSearch();
        }

        void RunReaderSearch()
        {
            string q = txtReaderQ.Text.Trim();
            if (q.Length < 2) { lblReaderStatus.ForeColor = Warn; lblReaderStatus.Text = "請至少輸入 2 個字。"; return; }
            int my = ++readerVersion;
            string realm = st.Realm;
            lblReaderStatus.ForeColor = Muted; lblReaderStatus.Text = "查詢中…";
            ThreadPool.QueueUserWorkItem(delegate
            {
                string text, status; bool ok = true;
                try
                {
                    StatDb db = TradeClient.GetStats(realm);
                    text = ReaderText.Build(db, q, 8, out status);
                }
                catch (PetNetException ex) { text = ""; status = ex.Message; ok = false; }
                catch (Exception) { text = ""; status = "詞綴庫載入失敗"; ok = false; }
                try
                {
                    BeginInvoke(new Action(delegate
                    {
                        if (my != readerVersion) return;
                        lblReaderStatus.ForeColor = ok ? Muted : Bad; lblReaderStatus.Text = status;
                        txtReaderOut.Text = text;
                    }));
                }
                catch (Exception) { }
            });
        }

        // ------------------------------------------------------------ 動作（預覽全部 29 個動作）
        void BuildMotionsTab()
        {
            Panel t = tabs[TabMotions];
            Lbl(t, "點一個動作，桌寵就會播放它。", 10, 10, 408, 22, Fg, font);
            Lbl(t, "待機輪播、睡眠與喚醒仍照原版自動進行；這裡是手動預覽。", 10, 32, 408, 20, Muted, small);
            var list = new Panel(); list.SetBounds(6, 58, 418, 530); list.AutoScroll = true; list.BackColor = Bg;
            t.Controls.Add(list);
            string dir = SpriteForm.FindAssetDir();
            var names = new List<string[]>();
            try
            {
                if (dir != null)
                {
                    string tsv = System.IO.Path.Combine(dir, "actions-zh.tsv");
                    if (System.IO.File.Exists(tsv))
                        foreach (string line in System.IO.File.ReadAllLines(tsv, System.Text.Encoding.UTF8))
                        { string[] p = line.Split('\t'); if (p.Length >= 2 && p[0].Length > 0) names.Add(p); }
                    else foreach (string id in SpriteManifest.Load(dir).Order) names.Add(new string[] { id, id });
                }
            }
            catch (Exception ex) { Log.Error("BuildMotionsTab", ex); }
            if (names.Count == 0) { Lbl(list, "找不到桌寵動作清單（data\\pet）。", 4, 6, 380, 22, Warn, font); return; }
            int col = 0, row = 0, w = 132, h = 32;
            foreach (string[] n in names)
            {
                string id = n[0];
                Button b = Flat(n[1], 4 + col * (w + 6), 4 + row * (h + 6), w, h, Card, Accent);
                b.Font = small;
                b.Click += delegate { Action<string> r = MotionRequested; if (r != null) r(id); };
                tip.SetToolTip(b, id);
                list.Controls.Add(b);
                if (++col == 3) { col = 0; row++; }
            }
        }

        // ------------------------------------------------------------ 機體（尚未移植）
        void BuildBuildTab()
        {
            Panel t = tabs[TabBuild];
            Lbl(t, "機體（尚未移植）", 10, 14, 408, 24, Accent, bold);
            Lbl(t, "手機版的「機體」（PoB 機體檢視、簡化天賦樹、裝備組）還沒有移植到電腦版，這裡只保留入口，沒有任何假功能。\n\n要看機體請先用手機版。", 10, 46, 408, 120, Fg, font);
        }

        // ------------------------------------------------------------ 設定分頁
        void BuildSettingsTab()
        {
            Panel t = tabs[TabSettings];
            int y = 10;
            Lbl(t, "台服聯盟名稱", 10, y + 3, 120, 20, Fg, font);
            txtLeagueTw = TB(t, 140, y, 278, st.LeagueTw); y += 32;
            Lbl(t, "國際服聯盟名稱", 10, y + 3, 120, 20, Fg, font);
            txtLeagueIntl = TB(t, 140, y, 278, st.LeagueIntl); y += 32;
            Lbl(t, "雲端連線碼", 10, y + 3, 120, 20, Fg, font);
            txtToken = TB(t, 140, y, 278, st.RoomToken); txtToken.UseSystemPasswordChar = true; y += 28;
            Lbl(t, "後端固定為 " + Endpoints.BackendHost + "，連線碼只會送到這裡；以 Windows 帳號加密存在你的電腦，程式內沒有任何金鑰。", 10, y, 408, 44, Muted, small); y += 48;
            chkAi = Chk(t, "允許雲端用付費 AI 解析（可能產生費用，預設關）", 10, y, st.AllowAi); chkAi.Width = 400; y += 28;
            Lbl(t, "高階數門檻（T1～T？）", 10, y + 3, 170, 20, Fg, font);
            numTier = new NumericUpDown(); numTier.SetBounds(190, y, 60, 24); numTier.Minimum = 1; numTier.Maximum = 10; numTier.Value = Math.Max(1, Math.Min(10, st.HighTier));
            numTier.BackColor = Card; numTier.ForeColor = Fg; t.Controls.Add(numTier); HookInput(numTier); y += 32;
            Lbl(t, "查價下限放寬 %", 10, y + 3, 170, 20, Fg, font);
            numRelax = new NumericUpDown(); numRelax.SetBounds(190, y, 60, 24); numRelax.Minimum = 0; numRelax.Maximum = 50; numRelax.Value = Math.Max(0, Math.Min(50, st.RelaxPercent));
            numRelax.BackColor = Card; numRelax.ForeColor = Fg; t.Controls.Add(numRelax); HookInput(numRelax); y += 32;
            chkAuto = Chk(t, "複製裝備後自動查價", 10, y, st.AutoSearch); y += 26;
            chkExpand = Chk(t, "複製裝備後自動展開面板", 10, y, st.AutoExpand); y += 30;
            Lbl(t, "桌寵大小", 10, y + 3, 100, 20, Fg, font);
            cmbSize = new ComboBox(); cmbSize.DropDownStyle = ComboBoxStyle.DropDownList; cmbSize.Items.AddRange(new object[] { "小", "中", "大" });
            cmbSize.SetBounds(190, y, 60, 24); cmbSize.SelectedIndex = Math.Max(0, Math.Min(2, st.PetSize)); cmbSize.BackColor = Card; cmbSize.ForeColor = Fg; t.Controls.Add(cmbSize); y += 30;
            Lbl(t, "桌寵透明度 %（40～100）", 10, y + 3, 175, 20, Fg, font);
            numAlpha = new NumericUpDown(); numAlpha.SetBounds(190, y, 60, 24); numAlpha.Minimum = 40; numAlpha.Maximum = 100; numAlpha.Value = Math.Max(40, Math.Min(100, st.PetAlpha));
            numAlpha.BackColor = Card; numAlpha.ForeColor = Fg; t.Controls.Add(numAlpha); HookInput(numAlpha); y += 30;
            chkMotion = Chk(t, "待機時自動做小動作（輪播）", 10, y, st.AutoMotion); chkMotion.Width = 230;
            numMotion = new NumericUpDown(); numMotion.SetBounds(260, y, 56, 24); numMotion.Minimum = 12; numMotion.Maximum = 90; numMotion.Value = Math.Max(12, Math.Min(90, st.MotionSeconds));
            numMotion.BackColor = Card; numMotion.ForeColor = Fg; t.Controls.Add(numMotion); HookInput(numMotion);
            Lbl(t, "秒", 320, y + 3, 30, 20, Fg, font); y += 34;
            Button save = Flat("儲存設定", 10, y, 120, 32, Accent, Color.Black);
            Button refresh = Flat("重新下載詞綴庫", 140, y, 140, 32, Card, Fg);
            Label saved = Lbl(t, "", 290, y + 7, 130, 20, Good, small);
            save.Click += delegate
            {
                st.LeagueTw = txtLeagueTw.Text.Trim(); st.LeagueIntl = txtLeagueIntl.Text.Trim();
                st.RoomToken = txtToken.Text.Trim(); Log.Secret = st.RoomToken;
                st.HighTier = (int)numTier.Value; st.RelaxPercent = (int)numRelax.Value;
                st.AutoSearch = chkAuto.Checked; st.AutoExpand = chkExpand.Checked; st.AllowAi = chkAi.Checked;
                st.PetSize = cmbSize.SelectedIndex; st.PetAlpha = (int)numAlpha.Value; st.AutoMotion = chkMotion.Checked; st.MotionSeconds = (int)numMotion.Value;
                st.Save(); RefreshRealmButtons();
                Action pc = PetSettingsChanged; if (pc != null) pc();
                saved.ForeColor = st.TokenPersisted ? Good : Warn;
                saved.Text = st.TokenPersisted ? "已儲存 ✓" : "已儲存（連線碼無法加密，僅本次有效）";
            };
            refresh.Click += delegate
            {
                try
                {
                    foreach (string f in System.IO.Directory.GetFiles(Settings.Dir, "stats-*.json")) System.IO.File.Delete(f);
                    TradeClient.ResetStats();
                    saved.ForeColor = Good; saved.Text = "下次查價會重新下載";
                }
                catch (Exception) { }
            };
            t.Controls.Add(save); t.Controls.Add(refresh);
            Lbl(t, "提示：遊戲請用「視窗化」或「無邊框全螢幕」，桌寵才能顯示在遊戲上方（獨佔全螢幕無法疊加）。", 10, y + 44, 408, 50, Muted, small);
        }

        TextBox TB(Panel p, int x, int y, int w, string text)
        {
            var tb = new TextBox(); tb.SetBounds(x, y, w, 24); tb.Text = text;
            tb.BackColor = Card; tb.ForeColor = Fg; tb.BorderStyle = BorderStyle.FixedSingle; tb.Font = font;
            p.Controls.Add(tb); HookInput(tb); return tb;
        }
        CheckBox Chk(Panel p, string text, int x, int y, bool value)
        {
            var c = new CheckBox(); c.Text = text; c.SetBounds(x, y, 300, 22); c.Checked = value; c.ForeColor = Fg; c.BackColor = Color.Transparent; c.TabStop = false;
            p.Controls.Add(c); return c;
        }
    }
}
