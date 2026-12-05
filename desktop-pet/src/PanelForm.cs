using System;
using System.Collections.Generic;
using System.Diagnostics;
using System.Drawing;
using System.Globalization;
using System.Threading;
using System.Windows.Forms;

namespace PoePet
{
    /// <summary>展開後的操作面板：查價 / 幫我買 / 設定 三個獨立分頁。</summary>
    public class PanelForm : Form
    {
        static readonly Color Bg = Color.FromArgb(24, 24, 36), Card = Color.FromArgb(38, 38, 58),
            Accent = Color.FromArgb(255, 200, 90), Fg = Color.FromArgb(232, 232, 242), Muted = Color.FromArgb(150, 150, 172),
            Good = Color.FromArgb(130, 230, 170), Bad = Color.FromArgb(255, 130, 130);

        readonly Settings st;
        readonly ToolTip tip = new ToolTip();
        readonly Font font = new Font("Microsoft JhengHei UI", 9f);
        readonly Font small = new Font("Microsoft JhengHei UI", 8.25f);
        readonly Font bold = new Font("Microsoft JhengHei UI", 10f, FontStyle.Bold);

        Button btnTw, btnIntl;
        Button[] tabButtons = new Button[3];
        Panel[] tabs = new Panel[3];

        // 查價分頁
        Label lblItem, lblNote, lblStatus;
        Panel modScroll;
        TextBox txtResult;
        CheckBox chkIlvl;
        ParsedItem current;
        List<FilterRow> rows = new List<FilterRow>();
        int version;
        PriceResult lastPrice;
        bool openAfter;

        // 幫我買分頁
        TextBox txtBuy;
        Label lblBuyStatus;
        Button btnBuy;

        // 設定分頁
        TextBox txtLeagueTw, txtLeagueIntl, txtToken, txtBackend;
        NumericUpDown numTier, numRelax;
        CheckBox chkAuto, chkExpand;

        public event Action<PetMood, string> MoodChanged;

        public PanelForm(Settings settings)
        {
            st = settings;
            FormBorderStyle = FormBorderStyle.None;
            ShowInTaskbar = false;
            TopMost = true;
            StartPosition = FormStartPosition.Manual;
            BackColor = Bg;
            ForeColor = Fg;
            Font = font;
            Size = new Size(430, 640);
            Padding = new Padding(1);
            BuildChrome();
            BuildPriceTab();
            BuildBuyTab();
            BuildSettingsTab();
            SelectTab(0);
            RefreshRealmButtons();
            Paint += delegate (object s, PaintEventArgs e) { e.Graphics.DrawRectangle(new Pen(Accent), 0, 0, Width - 1, Height - 1); };
        }

        protected override bool ShowWithoutActivation { get { return true; } }

        // ------------------------------------------------------------ 外框
        Button Flat(string text, int x, int y, int w, int h, Color back, Color fore)
        {
            var b = new Button();
            b.Text = text; b.SetBounds(x, y, w, h);
            b.FlatStyle = FlatStyle.Flat; b.FlatAppearance.BorderSize = 0;
            b.BackColor = back; b.ForeColor = fore; b.Font = font; b.Cursor = Cursors.Hand;
            b.UseVisualStyleBackColor = false;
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
            Button close = Flat("—", title.Width - 40, 4, 32, 28, Card, Fg);
            close.Click += delegate { Hide(); };
            title.Controls.Add(close);
            tip.SetToolTip(close, "收起面板（點小精靈可再展開）");
            // 拖曳標題列移動面板
            Point down = Point.Empty; bool drag = false;
            MouseEventHandler md = delegate (object s, MouseEventArgs e) { if (e.Button == MouseButtons.Left) { drag = true; down = Cursor.Position; } };
            MouseEventHandler mm = delegate (object s, MouseEventArgs e)
            {
                if (!drag) return;
                Point p = Cursor.Position;
                Location = new Point(Left + p.X - down.X, Top + p.Y - down.Y); down = p;
            };
            MouseEventHandler mu = delegate { drag = false; };
            title.MouseDown += md; title.MouseMove += mm; title.MouseUp += mu;

            string[] names = { "查價", "幫我買", "設定" };
            for (int i = 0; i < 3; i++)
            {
                int idx = i;
                tabButtons[i] = Flat(names[i], 1 + i * 143, 38, 143, 30, Bg, Muted);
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
            for (int k = 0; k < 3; k++)
            {
                tabs[k].Visible = k == i;
                tabButtons[k].BackColor = k == i ? Card : Bg;
                tabButtons[k].ForeColor = k == i ? Accent : Muted;
            }
        }

        void RefreshRealmButtons()
        {
            bool tw = st.Realm == "tw";
            btnTw.BackColor = tw ? Accent : Card; btnTw.ForeColor = tw ? Color.Black : Fg;
            btnIntl.BackColor = !tw ? Accent : Card; btnIntl.ForeColor = !tw ? Color.Black : Fg;
        }

        void SetRealm(string realm)
        {
            if (st.Realm == realm) return;
            st.Realm = realm; st.Save();
            RefreshRealmButtons();
            lastPrice = null;
            if (current != null) ShowItem(current, false);
        }

        // ------------------------------------------------------------ 查價分頁
        void BuildPriceTab()
        {
            Panel t = tabs[0];
            lblItem = Lbl(t, "在遊戲裡對裝備按 Ctrl+C，這裡就會自動出現詞綴與價格。", 10, 8, 408, 40, Fg, bold);
            lblNote = Lbl(t, "", 10, 50, 408, 32, Accent, small);
            modScroll = new Panel();
            modScroll.SetBounds(8, 86, 412, 262); modScroll.BackColor = Card; modScroll.AutoScroll = true;
            t.Controls.Add(modScroll);

            chkIlvl = new CheckBox(); chkIlvl.Text = "限制物品等級 ≥ 此裝備"; chkIlvl.SetBounds(10, 352, 200, 22);
            chkIlvl.ForeColor = Fg; chkIlvl.Checked = st.UseIlvl; chkIlvl.BackColor = Color.Transparent;
            chkIlvl.CheckedChanged += delegate { st.UseIlvl = chkIlvl.Checked; st.Save(); };
            t.Controls.Add(chkIlvl);

            Button again = Flat("查價", 10, 378, 96, 30, Accent, Color.Black);
            Button open = Flat("開啟市集網頁", 112, 378, 120, 30, Card, Fg);
            Button reset = Flat("重設勾選", 238, 378, 90, 30, Card, Fg);
            Button none = Flat("全不勾", 334, 378, 84, 30, Card, Fg);
            again.Click += delegate { RunSearch(false); };
            open.Click += delegate { OpenMarket(); };
            reset.Click += delegate { if (current != null) ShowItem(current, false); };
            none.Click += delegate { foreach (FilterRow r in rows) r.Checked = false; BuildRowControls(); };
            t.Controls.Add(again); t.Controls.Add(open); t.Controls.Add(reset); t.Controls.Add(none);

            lblStatus = Lbl(t, "", 10, 414, 408, 36, Muted, small);
            txtResult = new TextBox();
            txtResult.SetBounds(8, 452, 412, 118); txtResult.Multiline = true; txtResult.ReadOnly = true; txtResult.ScrollBars = ScrollBars.Vertical;
            txtResult.BackColor = Card; txtResult.ForeColor = Fg; txtResult.BorderStyle = BorderStyle.None; txtResult.Font = font;
            t.Controls.Add(txtResult);
        }

        void Mood(PetMood m, string badge)
        {
            Action<PetMood, string> h = MoodChanged;
            if (h != null) h(m, badge);
        }

        /// <summary>收到剪貼簿裝備文字後呼叫。</summary>
        public void ShowItem(ParsedItem item, bool alert)
        {
            current = item;
            lastPrice = null;
            string note = "";
            bool wantTw = item.IsCjk;
            if (wantTw != (st.Realm == "tw"))
            {
                st.Realm = wantTw ? "tw" : "international"; st.Save(); RefreshRealmButtons();
                note = "物品是" + (wantTw ? "中文" : "英文") + "文字，已自動切到" + (wantTw ? "台服" : "國際服") + "。";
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
            if (!item.HasAdvanced && item.Mods.Count > 0)
                note += " 這是一般 Ctrl+C（沒有階級資訊）；改按 Ctrl+Alt+C 才能自動勾高T。";
            lblNote.Text = note.Trim();
            lblStatus.ForeColor = Muted;
            lblStatus.Text = string.Join(" · ", meta.ToArray());
            txtResult.Text = "";
            int my = ++version;
            if (!item.IsGear)
            {
                rows = new List<FilterRow>();
                BuildRowControls();
                lblNote.Text = "這不是可查詞綴的裝備（寶石／通貨／地圖等）。";
                return;
            }
            Mood(alert ? PetMood.Alert : PetMood.Busy, "");
            string realm = st.Realm;
            ThreadPool.QueueUserWorkItem(delegate
            {
                StatDb db = null; string err = "";
                try { db = TradeClient.GetStats(realm); } catch (Exception ex) { err = ex.Message; }
                try
                {
                    BeginInvoke(new Action(delegate
                    {
                        if (my != version) return;
                        rows = TradeClient.BuildRows(item, db, st);
                        BuildRowControls();
                        if (db == null) { lblStatus.ForeColor = Bad; lblStatus.Text = "詞綴庫載入失敗：" + err; Mood(PetMood.Sad, ""); return; }
                        int ok = 0, tot = rows.Count;
                        foreach (FilterRow r in rows) if (r.Stat != null) ok++;
                        lblStatus.Text += "\n詞綴對照 " + ok + "/" + tot + "，已自動勾選 " + CountChecked() + " 條";
                        if (st.AutoSearch) RunSearch(false); else Mood(PetMood.Alert, "");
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
                cb.Checked = r.Checked; cb.Enabled = r.Stat != null;
                cb.ForeColor = r.Stat == null ? Muted : (r.Mod.Kind == "fractured" || r.Mod.Influence ? Accent : Fg);
                cb.BackColor = Color.Transparent; cb.Font = small;
                cb.CheckedChanged += delegate { r.Checked = cb.Checked; };
                tip.SetToolTip(cb, r.Mod.Raw + (r.Stat != null ? "\n→ " + r.Stat.Id : ""));
                modScroll.Controls.Add(cb);

                var min = new TextBox(); min.SetBounds(274, y + 5, 52, 22); min.Text = r.Min; min.Enabled = r.Stat != null;
                var max = new TextBox(); max.SetBounds(332, y + 5, 52, 22); max.Text = r.Max; max.Enabled = r.Stat != null;
                foreach (TextBox tb in new TextBox[] { min, max }) { tb.BackColor = Bg; tb.ForeColor = Fg; tb.BorderStyle = BorderStyle.FixedSingle; tb.Font = small; }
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

        void RunSearch(bool thenOpen)
        {
            if (current == null || !current.IsGear) return;
            openAfter = thenOpen;
            int my = ++version;
            string realm = st.Realm, league = st.League;
            ParsedItem item = current;
            bool useIlvl = chkIlvl.Checked;
            lblStatus.ForeColor = Muted;
            lblStatus.Text = "查價中…（已勾 " + CountChecked() + " 條詞綴）";
            Mood(PetMood.Busy, "");
            ThreadPool.QueueUserWorkItem(delegate
            {
                PriceResult res;
                try { res = TradeClient.Search(realm, league, item, rows, useIlvl); }
                catch (Exception ex) { res = new PriceResult(); res.Error = "連線失敗：" + ex.Message; }
                try { BeginInvoke(new Action(delegate { if (my == version) ShowPrice(res); })); }
                catch (Exception) { }
            });
        }

        void ShowPrice(PriceResult res)
        {
            lastPrice = res;
            if (res.Error.Length > 0)
            {
                lblStatus.ForeColor = Bad; lblStatus.Text = res.Error;
                Mood(PetMood.Sad, "");
            }
            else
            {
                lblStatus.ForeColor = Good; lblStatus.Text = res.Summary;
                txtResult.Text = string.Join("\r\n", res.Lines.ToArray());
                Mood(PetMood.Happy, res.Badge);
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
            Panel t = tabs[1];
            Lbl(t, "用白話說你要買什麼，雲端會轉成官方市集搜尋條件並開啟網頁。", 10, 10, 408, 36, Fg, font);
            txtBuy = new TextBox();
            txtBuy.SetBounds(10, 52, 408, 110); txtBuy.Multiline = true; txtBuy.ScrollBars = ScrollBars.Vertical;
            txtBuy.BackColor = Card; txtBuy.ForeColor = Fg; txtBuy.BorderStyle = BorderStyle.FixedSingle; txtBuy.Font = new Font("Microsoft JhengHei UI", 11f);
            t.Controls.Add(txtBuy);
            Lbl(t, "範例：生命80 混抗20 紫晶戒指\n　　　三抗各30以上 腰帶 預算 5d", 10, 168, 408, 40, Muted, small);
            btnBuy = Flat("幫我買", 10, 212, 408, 36, Accent, Color.Black);
            btnBuy.Click += delegate { RunBuy(); };
            t.Controls.Add(btnBuy);
            lblBuyStatus = Lbl(t, "", 10, 258, 408, 120, Muted, font);
        }

        void RunBuy()
        {
            string text = txtBuy.Text.Trim();
            if (text.Length == 0) { lblBuyStatus.ForeColor = Bad; lblBuyStatus.Text = "請先輸入需求。"; return; }
            btnBuy.Enabled = false;
            lblBuyStatus.ForeColor = Muted; lblBuyStatus.Text = "雲端解析中…（最久約 1 分鐘）";
            Mood(PetMood.Busy, "");
            string realm = st.Realm, league = st.League;
            Settings snap = st;
            ThreadPool.QueueUserWorkItem(delegate
            {
                BuyResult res;
                try { res = BuyClient.Resolve(snap, text); }
                catch (Exception ex) { res = new BuyResult(); res.Message = "連線失敗：" + ex.Message; }
                if (res.Ok && res.Url.Length > 1800 && res.PlanJson.Length > 0)
                {
                    try { string shortUrl = TradeClient.ShortUrl(realm, league, res.PlanJson); if (shortUrl != null) res.Url = shortUrl; }
                    catch (Exception) { }
                }
                try
                {
                    BeginInvoke(new Action(delegate
                    {
                        btnBuy.Enabled = true;
                        lblBuyStatus.ForeColor = res.Ok ? Good : Bad;
                        lblBuyStatus.Text = res.Message;
                        Mood(res.Ok ? PetMood.Happy : PetMood.Sad, "");
                        if (res.Ok && res.Url.Length > 0) Open(res.Url);
                    }));
                }
                catch (Exception) { }
            });
        }

        // ------------------------------------------------------------ 設定分頁
        void BuildSettingsTab()
        {
            Panel t = tabs[2];
            int y = 10;
            Lbl(t, "台服聯盟名稱", 10, y + 3, 120, 20, Fg, font);
            txtLeagueTw = TB(t, 140, y, 278, st.LeagueTw); y += 32;
            Lbl(t, "國際服聯盟名稱", 10, y + 3, 120, 20, Fg, font);
            txtLeagueIntl = TB(t, 140, y, 278, st.LeagueIntl); y += 32;
            Lbl(t, "雲端網址", 10, y + 3, 120, 20, Fg, font);
            txtBackend = TB(t, 140, y, 278, st.BackendUrl); y += 32;
            Lbl(t, "雲端連線碼", 10, y + 3, 120, 20, Fg, font);
            txtToken = TB(t, 140, y, 278, st.RoomToken); txtToken.UseSystemPasswordChar = true; y += 26;
            Lbl(t, "連線碼只存在你的電腦（Windows 帳號加密），程式內沒有任何金鑰。", 10, y, 408, 34, Muted, small); y += 38;
            Lbl(t, "高階數門檻（T1～T？）", 10, y + 3, 170, 20, Fg, font);
            numTier = new NumericUpDown(); numTier.SetBounds(190, y, 60, 24); numTier.Minimum = 1; numTier.Maximum = 10; numTier.Value = Math.Max(1, Math.Min(10, st.HighTier));
            numTier.BackColor = Card; numTier.ForeColor = Fg; t.Controls.Add(numTier); y += 32;
            Lbl(t, "查價下限放寬 %", 10, y + 3, 170, 20, Fg, font);
            numRelax = new NumericUpDown(); numRelax.SetBounds(190, y, 60, 24); numRelax.Minimum = 0; numRelax.Maximum = 50; numRelax.Value = Math.Max(0, Math.Min(50, st.RelaxPercent));
            numRelax.BackColor = Card; numRelax.ForeColor = Fg; t.Controls.Add(numRelax); y += 32;
            chkAuto = Chk(t, "複製裝備後自動查價", 10, y, st.AutoSearch); y += 26;
            chkExpand = Chk(t, "複製裝備後自動展開面板", 10, y, st.AutoExpand); y += 34;
            Button save = Flat("儲存設定", 10, y, 120, 32, Accent, Color.Black);
            Button refresh = Flat("重新下載詞綴庫", 140, y, 140, 32, Card, Fg);
            Label saved = Lbl(t, "", 290, y + 7, 130, 20, Good, small);
            save.Click += delegate
            {
                st.LeagueTw = txtLeagueTw.Text.Trim(); st.LeagueIntl = txtLeagueIntl.Text.Trim();
                st.BackendUrl = txtBackend.Text.Trim(); st.RoomToken = txtToken.Text.Trim();
                st.HighTier = (int)numTier.Value; st.RelaxPercent = (int)numRelax.Value;
                st.AutoSearch = chkAuto.Checked; st.AutoExpand = chkExpand.Checked;
                st.Save(); saved.Text = "已儲存 ✓";
            };
            refresh.Click += delegate
            {
                try
                {
                    foreach (string f in System.IO.Directory.GetFiles(Settings.Dir, "stats-*.json")) System.IO.File.Delete(f);
                    TradeClient.ResetStats();
                    saved.Text = "下次查價會重新下載";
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
            p.Controls.Add(tb); return tb;
        }
        CheckBox Chk(Panel p, string text, int x, int y, bool value)
        {
            var c = new CheckBox(); c.Text = text; c.SetBounds(x, y, 300, 22); c.Checked = value; c.ForeColor = Fg; c.BackColor = Color.Transparent;
            p.Controls.Add(c); return c;
        }
    }
}
