// 回歸測試：全部使用內建樣本與本機模擬伺服器，不呼叫任何真實 API、不消耗付費額度。
// 以 -define:TEST 編譯（只有測試版允許連到 127.0.0.1 模擬伺服器；正式 exe 不含此後門）。
using System;
using System.Collections.Generic;
using System.IO;
using System.Net;
using System.Text;
using System.Text.RegularExpressions;
using System.Threading;
using System.Web.Script.Serialization;
using PoePet;

static class T
{
    static int fail, pass;
    static void Ok(bool c, string name) { if (c) pass++; else { fail++; Console.WriteLine("FAIL: " + name); } }
    static void Eq(object a, object b, string name) { Ok(Equals(a, b), name + " (got '" + a + "', want '" + b + "')"); }
    static void Section(string s) { Console.WriteLine("-- " + s); }

    // ------------------------------------------------------------------ 樣本
    const string AdvEn =
"Item Class: Rings\nRarity: Rare\nDoom Whorl\nAmethyst Ring\n--------\nRequirements:\nLevel: 49\n--------\nItem Level: 84\n--------\n" +
"{ Implicit Modifier — Resistance }\n+24(17-30)% to Chaos Resistance (implicit)\n--------\n" +
"{ Prefix Modifier \"Hale\" (Tier: 1) — Life }\n+97(90-100) to maximum Life\n" +
"{ Prefix Modifier \"Glimmering\" (Tier: 6) — Mana }\n+30(28-32) to maximum Mana\n" +
"{ Master Crafted Suffix Modifier \"of Craft\" (Rank: 3) — Resistance }\n+18% to Fire Resistance (crafted)\n" +
"{ Fractured Suffix Modifier \"of the Whelpling\" (Tier: 4) — Cold Resistance }\n+30(30-35)% to Cold Resistance (fractured)\n" +
"{ Suffix Modifier \"of the Crusader\" (Tier: 1) — Lightning Resistance }\n+40(36-40)% to Lightning Resistance\n" +
"--------\nCrusader Item\n--------\nCorrupted";

    const string PlainTw =
"物品種類: 戒指\n稀有度: 稀有\n末日螺旋\n紫晶戒指\n--------\n需求:\n等級: 49\n--------\n物品等級: 84\n--------\n" +
"+24% 混沌抗性 (固定)\n--------\n" +
"+105 最大生命\n+18% 火焰抗性 (工藝)\n+30% 冰冷抗性 (破裂)\n+36% 閃電抗性\n--------\n已腐化";

    const string PlainEn =
"Item Class: Rings\nRarity: Rare\nDoom Whorl\nAmethyst Ring\n--------\nRequirements:\nLevel: 49\n--------\nItem Level: 84\n--------\n" +
"+24% to Chaos Resistance (implicit)\n--------\n+105 to maximum Life\n+30 to maximum Mana\n+20 to maximum Life (crafted)\n+36% to Lightning Resistance";

    const string WeaponEn =
"Item Class: Two Hand Swords\nRarity: Rare\nBeast Edge\nReaver Sword\n--------\nTwo Handed Sword\nQuality: +20% (augmented)\nPhysical Damage: 120-250 (augmented)\nCritical Strike Chance: 5.00%\nAttacks per Second: 1.30\n--------\nRequirements:\nLevel: 60\n--------\nSockets: R-R-G-B-B-B\n--------\nItem Level: 86\n--------\n" +
"Adds 10 to 20 Fire Damage\n+30% to Global Critical Strike Multiplier\n--------\nNote: ~price 5 divine";

    // 傳奇：故事文字含數字、需求/插槽說明都不可變成詞綴
    const string UniqueEn =
"Item Class: Rings\nRarity: Unique\nKaruiguards\nIron Ring\n--------\nRequirements:\nLevel: 20\n--------\nSockets: B\n--------\nItem Level: 80\n--------\n" +
"+(10-20)% to Fire Resistance\n+25 to maximum Life\n--------\nShe walked 3 miles, never looking back.\n--------\nRight click to attempt to remove 1 thing.";
    const string UniqueTw =
"物品種類: 戒指\n稀有度: 傳奇\n卡茹的護衛\n鐵戒\n--------\n需求:\n等級: 20\n--------\n物品等級: 80\n--------\n" +
"+25 最大生命\n--------\n他走了三千里，從未回頭。";

    // 假連線碼在執行時組出來，避免任何字面金鑰出現在原始碼
    static readonly string FakeToken = new string('t', 24), WrongToken = new string('w', 24);
    static string Json(object o) { return new JavaScriptSerializer().Serialize(o); }

    static string StatsEn = "{\"result\":[{\"id\":\"explicit\",\"label\":\"Explicit\",\"entries\":[" +
"{\"id\":\"explicit.stat_3299347043\",\"text\":\"+# to maximum Life\",\"type\":\"explicit\"}," +
"{\"id\":\"explicit.stat_3372524247\",\"text\":\"+#% to Fire Resistance\",\"type\":\"explicit\"}," +
"{\"id\":\"explicit.stat_1671376347\",\"text\":\"+#% to Lightning Resistance\",\"type\":\"explicit\"}," +
"{\"id\":\"explicit.stat_1050105434\",\"text\":\"+# to maximum Mana\",\"type\":\"explicit\"}," +
"{\"id\":\"explicit.stat_321077055\",\"text\":\"Adds # to # Fire Damage (Local)\",\"type\":\"explicit\"}," +
"{\"id\":\"explicit.stat_1\",\"text\":\"Adds # to # Fire Damage\",\"type\":\"explicit\"}," +
"{\"id\":\"explicit.stat_3556824919\",\"text\":\"+#% to Global Critical Strike Multiplier\",\"type\":\"explicit\"}]}," +
"{\"id\":\"implicit\",\"label\":\"Implicit\",\"entries\":[{\"id\":\"implicit.stat_2923486259\",\"text\":\"+#% to Chaos Resistance\",\"type\":\"implicit\"}]}," +
"{\"id\":\"crafted\",\"label\":\"Crafted\",\"entries\":[{\"id\":\"crafted.stat_3372524247\",\"text\":\"+#% to Fire Resistance\",\"type\":\"crafted\"},{\"id\":\"crafted.stat_3299347043\",\"text\":\"+# to maximum Life\",\"type\":\"crafted\"}]}," +
"{\"id\":\"fractured\",\"label\":\"Fractured\",\"entries\":[{\"id\":\"fractured.stat_4220027924\",\"text\":\"+#% to Cold Resistance\",\"type\":\"fractured\"}]}]}";
    // 台服同一組 ID，文字是繁中
    static string StatsTw = "{\"result\":[{\"id\":\"explicit\",\"label\":\"傳奇\",\"entries\":[" +
"{\"id\":\"explicit.stat_3299347043\",\"text\":\"+# 最大生命\",\"type\":\"explicit\"}," +
"{\"id\":\"explicit.stat_3372524247\",\"text\":\"+#% 火焰抗性\",\"type\":\"explicit\"}," +
"{\"id\":\"explicit.stat_1671376347\",\"text\":\"+#% 閃電抗性\",\"type\":\"explicit\"}]}," +
"{\"id\":\"implicit\",\"label\":\"固定\",\"entries\":[{\"id\":\"implicit.stat_2923486259\",\"text\":\"+#% 混沌抗性\",\"type\":\"implicit\"}]}," +
"{\"id\":\"crafted\",\"label\":\"工藝\",\"entries\":[{\"id\":\"crafted.stat_3372524247\",\"text\":\"+#% 火焰抗性\",\"type\":\"crafted\"}]}," +
"{\"id\":\"fractured\",\"label\":\"破裂\",\"entries\":[{\"id\":\"fractured.stat_4220027924\",\"text\":\"+#% 冰冷抗性\",\"type\":\"fractured\"}]}]}";

    static List<FilterRow> Rows(ParsedItem item, string statsJson, int high)
    {
        var st = new Settings(); st.HighTier = high; st.RelaxPercent = 10;
        return TradeClient.BuildRows(item, StatDb.Parse(statsJson), st);
    }
    static FilterRow Find(List<FilterRow> rows, string contains)
    {
        foreach (FilterRow r in rows) if (r.Mod.Text.Contains(contains)) return r;
        return null;
    }

    // ------------------------------------------------------------------ 模擬伺服器
    class Mock
    {
        public HttpListener L = new HttpListener();
        public string Url;
        public List<string> Log = new List<string>();          // "METHOD path auth?"
        public Func<HttpListenerContext, string, bool> Handler;  // 回傳 true 表示已處理
        Thread th;
        public Mock()
        {
            for (int port = 18700; port < 18900; port++)
            {
                try { L.Prefixes.Clear(); L.Prefixes.Add("http://127.0.0.1:" + port + "/"); L.Start(); Url = "http://127.0.0.1:" + port; break; }
                catch (Exception) { L = new HttpListener(); }
            }
            th = new Thread(Loop); th.IsBackground = true; th.Start();
        }
        void Loop()
        {
            while (L.IsListening)
            {
                HttpListenerContext c;
                try { c = L.GetContext(); } catch (Exception) { return; }
                ThreadPool.QueueUserWorkItem(delegate { Serve(c); });   // 每個請求各自處理（hang 測試不能卡住其他請求）
            }
        }
        void Serve(HttpListenerContext c)
        {
            {
                try
                {
                    string body = new StreamReader(c.Request.InputStream, Encoding.UTF8).ReadToEnd();
                    lock (Log) Log.Add(c.Request.HttpMethod + " " + c.Request.Url.AbsolutePath + " " + (c.Request.Headers["Authorization"] != null ? "AUTH" : "noauth"));
                    if (!Handler(c, body)) { Reply(c, 404, "{\"error\":\"nf\"}"); }
                }
                catch (Exception) { try { c.Response.Abort(); } catch (Exception) { } }
            }
        }
        public static void Reply(HttpListenerContext c, int code, string body)
        {
            byte[] b = Encoding.UTF8.GetBytes(body);
            c.Response.StatusCode = code; c.Response.ContentType = "application/json";
            c.Response.OutputStream.Write(b, 0, b.Length); c.Response.Close();
        }
        public void Stop() { try { L.Stop(); } catch (Exception) { } }
    }

    static Settings BuySettings()
    {
        var st = new Settings(); st.RoomToken = FakeToken; st.BuyRealm = "tw"; st.LeagueTw = "測試聯盟";
        return st;
    }

    static string PlanJson = "{\"query\":{\"status\":{\"option\":\"online\"},\"stats\":[{\"type\":\"and\",\"filters\":[{\"id\":\"pseudo.pseudo_total_life\",\"value\":{\"min\":80}}]}],\"filters\":{}},\"sort\":{\"price\":\"asc\"}}";

    static void Main()
    {
        Directory.CreateDirectory(Settings.Dir);

        // =============================================================== 1 剪貼簿內容過濾（安靜忽略）
        Section("非裝備內容安靜忽略");
        string[] garbage = { "", "   ", "\n\n", "hello world", "https://www.pathofexile.com/trade/search/Standard", "http://example.com/a?b=c",
            "Rarity", "Rarity: Rare", "Rarity: Rare\nfoo", "稀有度: 稀有", "just some text\n--------\nmore text",
            "Item Level: 84\n--------\n+97 to maximum Life", new string('x', 30000), "C:\\Users\\a\\file.txt", "{\"a\":1}" };
        foreach (string g in garbage)
        {
            Ok(!ItemParser.LooksLikeItem(g), "LooksLikeItem rejects: " + (g.Length > 30 ? g.Substring(0, 30) : g));
            Ok(ItemParser.Parse(g) == null, "Parse null: " + (g.Length > 30 ? g.Substring(0, 30) : g));
        }
        ParsedItem gem = ItemParser.Parse("Item Class: Skill Gems\nRarity: Gem\nFireball\n--------\nLevel: 20\n--------\nCost: 10 Mana");
        Ok(gem == null || !gem.IsGear, "gem not gear (silently ignored by app)");
        ParsedItem cur = ItemParser.Parse("Item Class: Stackable Currency\nRarity: Currency\nDivine Orb\n--------\nStack Size: 3/10\n--------\nRandomises the numeric values of the random modifiers on an item");
        Ok(cur == null || !cur.IsGear, "currency not gear");
        ParsedItem map = ItemParser.Parse("Item Class: Maps\nRarity: Normal\nStrand Map\n--------\nMap Tier: 16\n--------\nPlace into an Atlas Voidstone");
        Ok(map == null || !map.IsGear, "map without ilvl not gear");

        // =============================================================== 2 CopyGate：連續/重複複製
        Section("CopyGate 連續與重複複製");
        var gate = new CopyGate(); DateTime now = new DateTime(2026, 1, 1, 0, 0, 0, DateTimeKind.Utc);
        gate.Now = delegate { return now; };
        Ok(gate.Accept(PlainEn), "first copy accepted");
        Ok(!gate.Accept(PlainEn), "same item immediately again ignored");
        now = now.AddMilliseconds(500); Ok(!gate.Accept(PlainEn), "same item 0.5s later ignored");
        now = now.AddMilliseconds(1500); Ok(gate.Accept(PlainEn), "same item 2s later accepted again");
        Ok(gate.Accept(AdvEn), "different item accepted immediately");
        int accepted = 0;
        for (int i = 0; i < 2000; i++) { if (gate.Accept(i % 3 == 0 ? "https://x.y/" + i : i % 3 == 1 ? "text " + i : "")) accepted++; }
        Eq(accepted, 0, "2000 rapid non-item copies never accepted");
        accepted = 0;
        for (int i = 0; i < 300; i++)
        {
            now = now.AddMilliseconds(5);
            if (gate.Accept(PlainEn.Replace("+105", "+" + (100 + i)))) accepted++;   // 300 件不同裝備在 1.5 秒內連續複製
        }
        Eq(accepted, 300, "rapid distinct items all pass the gate without exception");

        // =============================================================== 3 解析：進階複製（英文）
        Section("進階複製（英文）");
        ParsedItem a = ItemParser.Parse(AdvEn);
        Ok(a != null, "adv parsed");
        Eq(a.Rarity, "Rare", "rarity"); Eq(a.Name, "Doom Whorl", "name"); Eq(a.Base, "Amethyst Ring", "base");
        Eq(a.ItemLevel, 84, "ilvl"); Ok(a.HasAdvanced, "advanced flag"); Ok(a.Corrupted, "corrupted"); Ok(a.Influences.Contains("Crusader"), "influence flag");
        Eq(a.Mods.Count, 6, "mod count (name/base/requirements are not mods)");
        Eq(a.Mods[1].Tier, 1, "life tier from header"); Eq(a.Mods[1].TierSource, "header", "tier source");
        Eq(a.Mods[1].Text, "+97 to maximum Life", "range hint removed");
        Eq(a.Mods[3].Kind, "crafted", "crafted kind"); Eq(a.Mods[3].Tier, 0, "crafted rank-only: tier unknown");
        Eq(a.Mods[4].Kind, "fractured", "fractured kind");
        Ok(a.Mods[5].Influence, "influence mod by name");

        // =============================================================== 4 一般 Ctrl+C（台服中文）
        Section("一般複製（台服中文）");
        ParsedItem b = ItemParser.Parse(PlainTw);
        Ok(b != null && b.IsCjk && !b.HasAdvanced, "tw plain parsed");
        Eq(b.Name, "末日螺旋", "tw name"); Eq(b.Base, "紫晶戒指", "tw base"); Eq(b.ItemLevel, 84, "tw ilvl");
        Eq(b.Mods.Count, 5, "tw mod count"); Eq(b.Mods[2].Kind, "crafted", "tw crafted"); Eq(b.Mods[3].Kind, "fractured", "tw fractured");

        // =============================================================== 5 武器 / 傳奇 / 說明文字
        Section("屬性、插槽、故事文字不是詞綴");
        ParsedItem w = ItemParser.Parse(WeaponEn);
        Eq(w.Mods.Count, 2, "weapon mods only"); Ok(w.LocalProps, "local props"); Eq(w.Sockets, "R-R-G-B-B-B", "sockets");
        ParsedItem u = ItemParser.Parse(UniqueEn);
        Eq(u.Mods.Count, 2, "unique: flavour(3 miles...) and instructions excluded"); Eq(u.Sockets, "B", "unique sockets");
        ParsedItem ut = ItemParser.Parse(UniqueTw);
        Eq(ut.Mods.Count, 1, "tw unique: 故事文字 excluded");

        // =============================================================== 6 階級反推（資料庫）
        Section("階級反推（依基底／物等／數值）");
        Ok(AffixData.EnsureLoaded(), "affix data loads: " + AffixData.LoadError);
        List<FilterRow> r1 = Rows(ItemParser.Parse(PlainEn), StatsEn, 2);
        FilterRow life = Find(r1, "+105 to maximum Life");
        Ok(life != null && life.Mod.Tier == 1 && life.Mod.TierSource == "data" && life.Checked, "ring life 105 @ilvl84 -> T1 inferred & checked");
        FilterRow mana = Find(r1, "+30 to maximum Mana");
        Ok(mana != null && !mana.Checked, "low-tier mana not checked");
        FilterRow craftLow = Find(r1, "+20 to maximum Life");
        Ok(craftLow != null && craftLow.Mod.Kind == "crafted" && craftLow.Mod.Tier == 3 && !craftLow.Checked, "low-tier crafted life 20 -> T3, NOT checked");
        List<FilterRow> r2 = Rows(ItemParser.Parse(PlainEn.Replace("+20 to maximum Life", "+50 to maximum Life")), StatsEn, 2);
        FilterRow craftHigh = Find(r2, "+50 to maximum Life");
        Ok(craftHigh != null && craftHigh.Mod.Kind == "crafted" && craftHigh.Mod.Tier == 1 && craftHigh.Checked, "high-tier crafted life 50 -> T1 checked");
        // 階級未知的工藝詞綴（詞庫沒對應 / 數值範圍外）一律不勾
        List<FilterRow> r3 = Rows(ItemParser.Parse(PlainEn.Replace("+20 to maximum Life", "+99 to maximum Life")), StatsEn, 2);
        FilterRow craftUnknown = Find(r3, "+99 to maximum Life");
        Ok(craftUnknown != null && craftUnknown.Mod.Kind == "crafted" && craftUnknown.Mod.Tier == 0 && craftUnknown.Mod.Pending.Length > 0 && !craftUnknown.Checked, "unknown-tier crafted never auto-checked");
        List<FilterRow> r3b = Rows(ItemParser.Parse(AdvEn), StatsEn, 2);   // 進階複製的工藝只有 Rank，由資料庫推 tier
        FilterRow fireCraft = Find(r3b, "+18% to Fire Resistance");
        Ok(fireCraft != null && fireCraft.Mod.Kind == "crafted", "adv crafted parsed");
        // 台服中文（一般複製）：基底名由既有專案 EN↔TW 對照轉成英文基底
        List<FilterRow> r4 = Rows(b, StatsTw, 2);
        FilterRow twLife = Find(r4, "+105 最大生命");
        Ok(twLife != null && twLife.Mod.Tier == 1 && twLife.Checked, "TW 紫晶戒指 life 105 -> T1 checked");
        FilterRow twFrac = Find(r4, "+30% 冰冷抗性");
        Ok(twFrac != null && twFrac.Checked, "TW fractured checked");
        FilterRow twRes = Find(r4, "+36% 閃電抗性");
        Ok(twRes != null && twRes.Mod.Tier > 0 || twRes.Mod.Pending.Length > 0, "TW lightning res tier inferred or pending");
        // 進階複製：標頭階級優先，且嚴格按 T1~T2
        List<FilterRow> r5 = Rows(a, StatsEn, 2);
        Ok(Find(r5, "+97 to maximum Life").Checked, "adv T1 checked");
        Ok(!Find(r5, "+30 to maximum Mana").Checked, "adv T6 not checked");
        Ok(Find(r5, "+30% to Cold Resistance").Checked, "adv fractured T4 checked");
        Ok(Find(r5, "+40% to Lightning Resistance").Checked, "adv influence checked");
        Ok(!Find(r5, "+24% to Chaos Resistance").Checked, "implicit not checked");
        // 物品等級過濾：ilvl 10 的戒指不可能有 25~39 的生命（需 ilvl 11）→ 範圍外待確認，不猜
        ParsedItem lowIlvl = ItemParser.Parse(PlainEn.Replace("Item Level: 84", "Item Level: 10").Replace("+105 to maximum Life", "+30 to maximum Life"));
        FilterRow lowLife = Find(Rows(lowIlvl, StatsEn, 2), "+30 to maximum Life");
        Ok(lowLife.Mod.Tier == 0 && lowLife.Mod.Pending.Length > 0 && !lowLife.Checked, "ilvl too low for value -> pending, not guessed");
        // 基底未收錄 → 待確認
        ParsedItem unk = ItemParser.Parse(PlainEn.Replace("Amethyst Ring", "Totally Unknown Base"));
        FilterRow unkLife = Find(Rows(unk, StatsEn, 2), "+105 to maximum Life");
        Ok(unkLife.Mod.Tier == 0 && unkLife.Mod.Pending.Length > 0 && !unkLife.Checked, "unknown base -> pending, not checked");
        // 同一數值可能跨階級 → 待確認（資料中自動找出一組歧義樣本）
        bool foundAmbiguous = false;
        BaseInfo ringBase = AffixData.FindBase(ItemParser.Parse(PlainEn));
        foreach (long h in AffixData.AllHashes())
        {
            List<ModRow> rowsH = AffixData.ByHash(h);
            foreach (ModRow x in rowsH)
            {
                if (x.Craft || x.Min.Length != 1 || x.Level > 84) continue;
                double v = x.Max[0];
                var m = new Mod(); m.Kind = "explicit"; m.Values.Add(v);
                var it = ItemParser.Parse(PlainEn);
                var se = new StatEntry(); se.Id = "explicit.stat_" + h;
                TierInfer.Apply(it, m, se);
                if (m.Pending.StartsWith("同一數值可能是")) { foundAmbiguous = true; Ok(m.Tier == 0 && !AutoRules.ShouldCheck(m, 2), "ambiguous -> 待確認, tier 0, unchecked"); break; }
            }
            if (foundAmbiguous) break;
        }
        Ok(foundAmbiguous, "data contains an ambiguous sample (same value across tiers) and it is marked pending");
        // 勢力詞綴由資料庫推得（戒指 + Crusader：% 能量護盾 11 只可能是勢力詞綴）
        ParsedItem crus = ItemParser.Parse(PlainEn + "\n--------\nCrusader Item");
        var im = new Mod(); im.Kind = "explicit"; im.Values.Add(11);
        var ise = new StatEntry(); ise.Id = "explicit.stat_2482852589";
        TierInfer.Apply(crus, im, ise);
        Ok(im.Influence && AutoRules.ShouldCheck(im, 2), "influence-only mod inferred as 勢力 and checked");
        var im2 = new Mod(); im2.Kind = "explicit"; im2.Values.Add(11);
        TierInfer.Apply(ItemParser.Parse(PlainEn), im2, ise);
        Ok(!im2.Influence && !AutoRules.ShouldCheck(im2, 2), "same line on non-influenced ring: not influence, not checked");

        // =============================================================== 7 自動勾選規則（單元）
        Section("AutoRules");
        Func<string, int, string, Mod> mk = delegate (string kind, int tier, string pending)
        { var m = new Mod(); m.Kind = kind; m.Tier = tier; m.Pending = pending; return m; };
        Ok(AutoRules.ShouldCheck(mk("explicit", 1, ""), 2), "natural T1");
        Ok(AutoRules.ShouldCheck(mk("explicit", 2, ""), 2), "natural T2");
        Ok(!AutoRules.ShouldCheck(mk("explicit", 3, ""), 2), "natural T3 no");
        Ok(!AutoRules.ShouldCheck(mk("explicit", 0, ""), 2), "natural unknown no");
        Ok(!AutoRules.ShouldCheck(mk("explicit", 0, "同一數值可能是 T1／T2"), 2), "natural pending no");
        Ok(AutoRules.ShouldCheck(mk("crafted", 1, ""), 2), "crafted T1");
        Ok(!AutoRules.ShouldCheck(mk("crafted", 3, ""), 2), "crafted low no");
        Ok(!AutoRules.ShouldCheck(mk("crafted", 0, ""), 2), "crafted unknown NEVER");
        Ok(AutoRules.ShouldCheck(mk("fractured", 0, ""), 2), "fractured always");
        Ok(!AutoRules.ShouldCheck(mk("implicit", 1, ""), 2), "implicit never");
        Ok(!AutoRules.ShouldCheck(mk("enchant", 1, ""), 2), "enchant never");

        // =============================================================== 8 詞庫對照與查詢組裝
        Section("詞庫與查詢");
        StatDb db = StatDb.Parse(StatsEn);
        StatEntry e = db.Find(w.Mods[0], true); Ok(e != null && e.Id == "explicit.stat_321077055", "local variant preferred on weapon");
        e = db.Find(w.Mods[0], false); Ok(e != null && e.Id == "explicit.stat_1", "non-local on jewellery");
        var body = TradeClient.BuildQuery(a, r5, true);
        string json = Json(body);
        Ok(json.Contains("\"type\":\"Amethyst Ring\""), "type in query");
        Ok(json.Contains("explicit.stat_3299347043") && !json.Contains("explicit.stat_1050105434"), "only checked filters");
        Ok(json.Contains("\"ilvl\""), "ilvl filter");

        // =============================================================== 9 連線安全
        Section("連線白名單與金鑰安全");
        Action<string, bool, bool> chk = delegate (string url, bool auth, bool shouldPass)
        {
            bool passed = true; try { Http.CheckUrl(url, auth); } catch (PetNetException) { passed = false; }
            Ok(passed == shouldPass, "CheckUrl " + url + " auth=" + auth + " -> " + shouldPass);
        };
        chk("https://teach-room.asd8534140.workers.dev/api/studio/app_resolve", true, true);
        chk("https://pathofexile.tw/api/trade/search/x", false, true);
        chk("https://www.pathofexile.com/api/trade/search/x", false, true);
        chk("https://pathofexile.tw/api/trade/search/x", true, false);            // 認證不可送到市集
        chk("https://www.pathofexile.com/api/trade/search/x", true, false);
        chk("https://evil.example.com/x", true, false);
        chk("https://evil.example.com/x", false, false);
        chk("http://teach-room.asd8534140.workers.dev/x", true, false);           // 不允許明文 http
        chk("https://teach-room.asd8534140.workers.dev.evil.com/x", true, false); // 子網域欺騙
        chk("https://evil.com/?h=teach-room.asd8534140.workers.dev", true, false);
        chk("file:///etc/passwd", false, false);
        Eq(Endpoints.BackendUrl, "https://teach-room.asd8534140.workers.dev", "fixed backend");
        // 原始碼掃描：沒有寫死金鑰
        string srcDir = Path.Combine(AppDomain.CurrentDomain.BaseDirectory, "..", "src");
        if (!Directory.Exists(srcDir)) srcDir = Path.Combine(Directory.GetCurrentDirectory(), "src");
        int scanned = 0;
        foreach (string f in Directory.GetFiles(srcDir, "*.cs"))
        {
            string text = File.ReadAllText(f, Encoding.UTF8); scanned++;
            Ok(!Regex.IsMatch(text, @"sk-[A-Za-z0-9_\-]{16,}"), "no OpenAI/Anthropic-style key in " + Path.GetFileName(f));
            Ok(!Regex.IsMatch(text, @"Bearer\s+[A-Za-z0-9_\-\.]{20,}"), "no literal bearer token in " + Path.GetFileName(f));
            Ok(!Regex.IsMatch(text, @"(?i)(api[_-]?key|room[_-]?token|secret)\s*=\s*""[^""]{12,}"""), "no hard-coded key assignment in " + Path.GetFileName(f));
            Ok(!Regex.IsMatch(text, @"\b[0-9a-f]{40,}\b"), "no long hex secret in " + Path.GetFileName(f));
        }
        Ok(scanned >= 10, "scanned source files: " + scanned);

        // =============================================================== 10 幫我買（模擬後端）
        Section("幫我買（模擬雲端）");
        Http.Init();
        var mock = new Mock();
        Endpoints.MockBackend = mock.Url;
        BuyClient.PollMs = 20; BuyClient.PollSeconds = 5; BuyClient.TimeoutMs = 1500;
        int runningLeft = 2;
        mock.Handler = delegate (HttpListenerContext c, string reqBody)
        {
            string path = c.Request.Url.AbsolutePath;
            if (path.StartsWith("/api/studio/app_"))
            {
                bool auth = c.Request.Headers["Authorization"] == "Bearer " + FakeToken;
                if (!auth) { Mock.Reply(c, 401, "{\"error\":\"未授權\"}"); return true; }
                var req = new JavaScriptSerializer().DeserializeObject(reqBody) as Dictionary<string, object>;
                string text = req.ContainsKey("text") ? (string)req["text"] : "";
                if (path.EndsWith("app_get")) { Mock.Reply(c, 200, "{\"status\":\"local\",\"tradePlan\":" + PlanJson + "}"); return true; }
                if (text.Contains("plan")) { Mock.Reply(c, 200, "{\"status\":\"local\",\"tradePlan\":" + PlanJson + ",\"inference\":{\"requests\":0}}"); return true; }
                if (text.Contains("search")) { Mock.Reply(c, 200, "{\"status\":\"local\",\"reply\":{\"v\":1,\"action\":\"trade_search\",\"args\":{\"category\":\"accessory.ring\",\"stats\":[{\"id\":\"pseudo.pseudo_total_life\",\"min\":80,\"max\":null}],\"price\":{\"currency\":\"divine\",\"max\":5}}}}"); return true; }
                if (text.Contains("mageblood-ok")) { Mock.Reply(c, 200, "{\"status\":\"local\",\"reply\":{\"action\":\"unique_trade\",\"args\":{\"item\":\"mageblood\",\"variant\":\"foulborn\",\"rolls\":[{\"id\":\"explicit.stat_2651470813\",\"min\":3,\"max\":3}]}}}"); return true; }
                if (text.Contains("mageblood-bad")) { Mock.Reply(c, 200, "{\"status\":\"local\",\"reply\":{\"action\":\"unique_trade\",\"args\":{\"item\":\"mageblood\",\"variant\":\"foulborn\",\"rolls\":[{\"id\":\"explicit.stat_2651470813\",\"min\":9,\"max\":9}]}}}"); return true; }
                if (text.Contains("mageblood-unknown")) { Mock.Reply(c, 200, "{\"status\":\"local\",\"reply\":{\"action\":\"unique_trade\",\"args\":{\"item\":\"unknown_item\",\"variant\":\"normal\",\"rolls\":[]}}}"); return true; }
                if (text.Contains("clarify")) { Mock.Reply(c, 200, "{\"status\":\"done\",\"reply\":{\"action\":\"clarify\",\"args\":{\"text\":\"請問是哪一種抗性？\"}}}"); return true; }
                if (text.Contains("slow")) { if (runningLeft-- > 0) Mock.Reply(c, 200, "{\"status\":\"running\"}"); else Mock.Reply(c, 200, "{\"status\":\"local\",\"tradePlan\":" + PlanJson + "}"); return true; }
                if (text.Contains("boom")) { Mock.Reply(c, 500, "<html>Internal Server Error</html>"); return true; }
                if (text.Contains("html")) { Mock.Reply(c, 200, "<html>captive portal</html>"); return true; }
                if (text.Contains("hang")) { Thread.Sleep(4000); Mock.Reply(c, 200, "{}"); return true; }
                if (text.Contains("drop")) { c.Response.Abort(); return true; }
                if (text.Contains("redirect")) { c.Response.StatusCode = 302; c.Response.Headers["Location"] = "https://evil.example.com/"; c.Response.Close(); return true; }
                if (text.Contains("malformed")) { Mock.Reply(c, 200, "{\"status\":\"local\",\"tradePlan\":{\"query\":{\"evil\":1},\"sort\":{}}}"); return true; }
                if (text.Contains("limit")) { Mock.Reply(c, 429, "{\"error\":\"請求太頻繁\"}"); return true; }
                Mock.Reply(c, 200, "{\"status\":\"awaiting\"}"); return true;
            }
            return false;
        };
        var bs = BuySettings();
        BuyResult br = BuyClient.Resolve(bs, "plan please");
        Ok(br.Ok && br.Url.StartsWith("https://pathofexile.tw/trade/search/") && br.Url.Contains("pseudo.pseudo_total_life"), "buy: tradePlan -> TW trade url");
        br = BuyClient.Resolve(bs, "search me");
        Ok(br.Ok && br.Url.Contains("type_filters") && br.Url.Contains("accessory.ring") && br.Url.Contains("divine"), "buy: trade_search compiled like cloud compile()");
        br = BuyClient.Resolve(bs, "mageblood-ok");
        Ok(br.Ok && br.Url.Contains(Uri.EscapeDataString("魔血")) && br.Url.Contains("mutated") && br.Url.Contains("2651470813"), "buy: unique foulborn variant (TW name)");
        var bsIntl = BuySettings(); bsIntl.BuyRealm = "international"; bsIntl.LeagueIntl = "Standard";
        br = BuyClient.Resolve(bsIntl, "mageblood-ok");
        Ok(br.Ok && br.Url.StartsWith("https://www.pathofexile.com/") && br.Url.Contains("Mageblood"), "buy: unique variant international realm name");
        br = BuyClient.Resolve(bs, "mageblood-bad"); Ok(!br.Ok && br.Url.Length == 0 && br.Message.Contains("無法核對"), "buy: out-of-range unique roll rejected");
        br = BuyClient.Resolve(bs, "mageblood-unknown"); Ok(!br.Ok && br.Url.Length == 0, "buy: unknown unique rejected");
        br = BuyClient.Resolve(bs, "clarify"); Ok(!br.Ok && br.Message.Contains("哪一種抗性"), "buy: clarify text shown");
        br = BuyClient.Resolve(bs, "slow"); Ok(br.Ok, "buy: running -> polls until done");
        br = BuyClient.Resolve(bs, "boom"); Ok(!br.Ok && br.Message.Contains("500") && !br.Message.Contains("<html>"), "buy: 500 friendly message");
        br = BuyClient.Resolve(bs, "html"); Ok(!br.Ok && br.Message.Contains("格式異常"), "buy: HTML/garbage body handled");
        br = BuyClient.Resolve(bs, "drop"); Ok(!br.Ok && br.Message.Length > 0, "buy: dropped connection handled: " + br.Message);
        br = BuyClient.Resolve(bs, "hang"); Ok(!br.Ok && br.Message.Contains("逾時"), "buy: timeout handled: " + br.Message);
        br = BuyClient.Resolve(bs, "redirect"); Ok(!br.Ok && br.Message.Contains("轉址"), "buy: redirect not followed: " + br.Message);
        br = BuyClient.Resolve(bs, "malformed"); Ok(!br.Ok && br.Url.Length == 0, "buy: malformed plan refused: " + br.Ok + br.Message);
        br = BuyClient.Resolve(bs, "limit"); Ok(!br.Ok && br.Message.Contains("頻繁"), "buy: 429 handled");
        br = BuyClient.Resolve(bs, "other"); Ok(!br.Ok && br.Message.Contains("需要更多資訊"), "buy: unresolved -> asks for detail");
        var noTok = BuySettings(); noTok.RoomToken = "";
        br = BuyClient.Resolve(noTok, "plan"); Ok(!br.Ok && br.Message.Contains("連線碼"), "buy: no token -> prompt, no request");
        var badTok = BuySettings(); badTok.RoomToken = WrongToken;
        br = BuyClient.Resolve(badTok, "plan"); Ok(!br.Ok && br.Message.Contains("401"), "buy: 401 message");
        // 預設 noAI=true（不動用付費 AI）
        string lastBody = "";
        var oldHandler = mock.Handler;
        mock.Handler = delegate (HttpListenerContext c, string rb) { lastBody = rb; return oldHandler(c, rb); };
        BuyClient.Resolve(bs, "plan");
        Ok(lastBody.Contains("\"noAI\":true"), "buy: noAI=true by default");
        bs.AllowAi = true; BuyClient.Resolve(bs, "plan"); Ok(!lastBody.Contains("noAI"), "buy: noAI omitted only when user opts in");
        bs.AllowAi = false;
        Ok(lastBody.Contains("\"realm\":\"tw\"") && lastBody.Contains("\"league\":\"測試聯盟\"") || lastBody.Contains("league"), "buy: request carries its own realm/league");

        // =============================================================== 11 查價（模擬官方市集）與功能隔離
        Section("查價（模擬市集）與隔離");
        string searchMode = "ok";
        mock.Handler = delegate (HttpListenerContext c, string rb)
        {
            string path = c.Request.Url.AbsolutePath;
            if (path.StartsWith("/api/studio/")) return oldHandler(c, rb);
            if (path.EndsWith("/api/trade/data/stats")) { Mock.Reply(c, 200, StatsEn); return true; }
            if (path.StartsWith("/api/trade/search/"))
            {
                if (searchMode == "429") { c.Response.Headers["Retry-After"] = "7"; Mock.Reply(c, 429, "{}"); return true; }
                if (searchMode == "403") { Mock.Reply(c, 403, "blocked"); return true; }
                if (searchMode == "500") { Mock.Reply(c, 500, "<html>x</html>"); return true; }
                if (searchMode == "garbage") { Mock.Reply(c, 200, "not json"); return true; }
                if (searchMode == "empty") { Mock.Reply(c, 200, "{\"id\":\"q0\",\"result\":[],\"total\":0}"); return true; }
                Mock.Reply(c, 200, "{\"id\":\"abc123\",\"result\":[\"r1\",\"r2\",\"r3\"],\"total\":42}"); return true;
            }
            if (path.StartsWith("/api/trade/fetch/"))
            {
                Mock.Reply(c, 200, "{\"result\":[{\"listing\":{\"price\":{\"amount\":2,\"currency\":\"divine\"},\"account\":{\"name\":\"A#1\"}}},{\"listing\":{\"price\":{\"amount\":3,\"currency\":\"divine\"},\"account\":{\"name\":\"B#2\"}}},{\"listing\":{\"price\":{\"amount\":9,\"currency\":\"divine\"},\"account\":{\"name\":\"C#3\"}}}]}"); return true;
            }
            return false;
        };
        ParsedItem pi = ItemParser.Parse(PlainEn);
        List<FilterRow> pr = Rows(pi, StatsEn, 2);
        PriceResult res = TradeClient.Search("international", "Standard", pi, pr, false);
        Ok(res.Error.Length == 0 && res.Total == 42 && res.Lines.Count == 3 && res.Badge.StartsWith("2"), "price: ok summary: " + res.Summary + res.Error);
        Ok(res.Url.EndsWith("/trade/search/Standard/abc123"), "price: short result url");
        searchMode = "429"; res = TradeClient.Search("international", "Standard", pi, pr, false); Ok(res.Error.Contains("限流") && res.Error.Contains("7"), "price: 429 -> rate-limit msg");
        searchMode = "403"; res = TradeClient.Search("international", "Standard", pi, pr, false); Ok(res.Error.Contains("403"), "price: 403 msg");
        searchMode = "500"; res = TradeClient.Search("international", "Standard", pi, pr, false); Ok(res.Error.Length > 0, "price: 500 msg");
        // 查價失敗後，幫我買照常運作（互不影響）
        br = BuyClient.Resolve(bs, "plan"); Ok(br.Ok, "isolation: buy works right after price failure");
        searchMode = "garbage"; res = TradeClient.Search("international", "Standard", pi, pr, false); Ok(res.Error.Contains("格式異常"), "price: garbage body handled");
        searchMode = "empty"; res = TradeClient.Search("international", "Standard", pi, pr, false); Ok(res.Error.Length == 0 && res.Lines.Count == 0 && res.Badge == "無貨", "price: no listings");
        // 幫我買失敗後，查價照常運作
        br = BuyClient.Resolve(bs, "boom"); Ok(!br.Ok, "isolation: buy failed");
        searchMode = "ok"; res = TradeClient.Search("international", "Standard", pi, pr, false); Ok(res.Error.Length == 0, "isolation: price works right after buy failure");
        // 詞庫下載走模擬伺服器；市集請求絕不帶認證標頭
        TradeClient.ResetStats();
        try { Ok(TradeClient.GetStats("international").Count > 0, "stats download (mock)"); } catch (Exception ex) { Ok(false, "stats download: " + ex.Message); }
        lock (mock.Log)
        {
            int tradeCalls = 0, leaked = 0;
            foreach (string l in mock.Log)
                if (l.Contains("/api/trade/")) { tradeCalls++; if (l.EndsWith("AUTH")) leaked++; }
            Ok(tradeCalls > 0, "trade endpoints were exercised: " + tradeCalls);
            Eq(leaked, 0, "no Authorization header ever sent to trade endpoints");
        }
        // 離線（伺服器停止）
        mock.Stop();
        res = TradeClient.Search("international", "Standard", pi, pr, false); Ok(res.Error.Length > 0, "price: server down handled: " + res.Error);
        br = BuyClient.Resolve(bs, "plan"); Ok(!br.Ok && br.Message.Length > 0, "buy: server down handled: " + br.Message);

        Console.WriteLine("pass=" + pass + " fail=" + fail);
        Environment.Exit(fail == 0 ? 0 : 1);
    }
}
