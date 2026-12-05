using System;
using System.Collections;
using System.Collections.Generic;
using System.Globalization;
using System.IO;
using System.Text;
using System.Web.Script.Serialization;

namespace PoePet
{
    public class FilterRow
    {
        public Mod Mod;
        public StatEntry Stat;     // 官方詞綴；null = 詞庫沒對到，無法查價
        public bool Checked;
        public string Min = "";
        public string Max = "";
    }

    public class PriceResult
    {
        public int Total;
        public List<string> Lines = new List<string>();
        public string Summary = "";
        public string Badge = "";
        public string Url = "";
        public string Error = "";
    }

    public static class TradeClient
    {
        /// <summary>給使用者瀏覽器開啟的網址（永遠是官方市集）。</summary>
        public static string Host(string realm)
        {
            return realm == "tw" ? "https://" + Endpoints.TwTrade : "https://" + Endpoints.IntlTrade;
        }

        /// <summary>程式自己呼叫 API 用的主機（測試版可改指向本機模擬伺服器）。</summary>
        public static string ApiHost(string realm)
        {
#if TEST
            if (Endpoints.MockBackend.Length > 0) return Endpoints.MockBackend;
#endif
            return Host(realm);
        }

        static JavaScriptSerializer Ser()
        {
            var s = new JavaScriptSerializer();
            s.MaxJsonLength = int.MaxValue;
            return s;
        }

        // ------------------------------------------------------------ 詞庫與聯盟
        static readonly Dictionary<string, StatDb> dbs = new Dictionary<string, StatDb>();

        public static void ResetStats() { lock (dbs) { dbs.Clear(); } }

        public static StatDb GetStats(string realm)
        {
            lock (dbs)
            {
                StatDb db;
                if (dbs.TryGetValue(realm, out db)) return db;
            }
#if TEST
            string cache = Path.Combine(Settings.Dir, "test-stats-" + realm + ".json");
#else
            string cache = Path.Combine(Settings.Dir, "stats-" + realm + ".json");
#endif
            string json = null;
            try
            {
                if (File.Exists(cache) && (DateTime.UtcNow - File.GetLastWriteTimeUtc(cache)).TotalDays < 3)
                    json = File.ReadAllText(cache, Encoding.UTF8);
            }
            catch (Exception) { }
            if (json == null)
            {
                HttpResult r = Http.Send("GET", ApiHost(realm) + "/api/trade/data/stats", null, null, 20000);
                if (r.Status != 200) throw new Exception("詞綴庫下載失敗（HTTP " + r.Status + "）");
                json = r.Body;
                try { File.WriteAllText(cache, json, Encoding.UTF8); } catch (Exception) { }
            }
            StatDb loaded = StatDb.Parse(json);
            if (loaded.Count == 0) throw new Exception("詞綴庫格式無法辨識");
            lock (dbs) { dbs[realm] = loaded; }
            return loaded;
        }

        public static string GuessLeague(string realm)
        {
            HttpResult r = Http.Send("GET", ApiHost(realm) + "/api/trade/data/leagues", null, null, 15000);
            if (r.Status != 200) return null;
            var root = Ser().DeserializeObject(r.Body) as Dictionary<string, object>;
            if (root == null || !root.ContainsKey("result")) return null;
            foreach (object o in (IEnumerable)root["result"])
            {
                var d = o as Dictionary<string, object>;
                if (d == null || !d.ContainsKey("id")) continue;
                string id = Convert.ToString(d["id"]);
                if (d.ContainsKey("realm") && Convert.ToString(d["realm"]) != "pc") continue;
                if (System.Text.RegularExpressions.Regex.IsMatch(id, "Standard|Hardcore|HC|SSF|Solo|Ruthless|Private|^PL\\d|標準|專家|硬核|獨奏|殘酷", System.Text.RegularExpressions.RegexOptions.IgnoreCase)) continue;
                return id;
            }
            return null;
        }

        // ------------------------------------------------------------ 組查詢
        public static List<FilterRow> BuildRows(ParsedItem item, StatDb db, Settings st)
        {
            var rows = new List<FilterRow>();
            foreach (Mod m in item.Mods)
            {
                var row = new FilterRow();
                row.Mod = m;
                row.Stat = db == null ? null : db.Find(m, item.LocalProps);
                try { TierInfer.Apply(item, m, row.Stat); }
                catch (Exception) { m.Pending = "階級推算失敗"; }
                row.Checked = row.Stat != null && AutoRules.ShouldCheck(m, st.HighTier);
                FillRange(row, st.RelaxPercent);
                rows.Add(row);
            }
            return rows;
        }

        public static double Representative(Mod m)
        {
            if (m.Values.Count == 0) return double.NaN;
            if (m.Values.Count == 1) return m.Values[0];
            double sum = 0; foreach (double v in m.Values) sum += v;
            return sum / m.Values.Count;   // 「增加 5 到 10 點傷害」這類雙數值，交易站用平均值
        }

        static void FillRange(FilterRow row, int relaxPercent)
        {
            double v = Representative(row.Mod);
            if (double.IsNaN(v)) return;
            double min = v >= 0 ? Math.Floor(v * (100 - relaxPercent) / 100.0) : v;
            row.Min = min.ToString("0.##", CultureInfo.InvariantCulture);
        }

        static bool TryNum(string s, out double d)
        {
            return double.TryParse(s.Trim(), NumberStyles.Float, CultureInfo.InvariantCulture, out d);
        }

        public static Dictionary<string, object> BuildQuery(ParsedItem item, List<FilterRow> rows, bool useIlvl)
        {
            var query = new Dictionary<string, object>();
            query["status"] = new Dictionary<string, object> { { "option", "online" } };
            if (item.Rarity == "Unique" && item.Name.Length > 0 && !item.Unidentified) query["name"] = item.Name;
            if (item.BaseKnown && item.Base.Length > 0 && item.Rarity != "Magic") query["type"] = item.Base;

            var filters = new List<object>();
            foreach (FilterRow r in rows)
            {
                if (!r.Checked || r.Stat == null) continue;
                var f = new Dictionary<string, object>();
                f["id"] = r.Stat.Id;
                var val = new Dictionary<string, object>();
                double d;
                if (TryNum(r.Min, out d)) val["min"] = d;
                if (TryNum(r.Max, out d)) val["max"] = d;
                if (val.Count > 0) f["value"] = val;
                f["disabled"] = false;
                filters.Add(f);
            }
            query["stats"] = new object[] {
                new Dictionary<string, object> { { "type", "and" }, { "filters", filters.ToArray() } } };

            if (useIlvl && item.ItemLevel > 0)
            {
                var misc = new Dictionary<string, object>();
                misc["filters"] = new Dictionary<string, object> {
                    { "ilvl", new Dictionary<string, object> { { "min", item.ItemLevel } } } };
                query["filters"] = new Dictionary<string, object> { { "misc_filters", misc } };
            }
            var body = new Dictionary<string, object>();
            body["query"] = query;
            body["sort"] = new Dictionary<string, object> { { "price", "asc" } };
            return body;
        }

        public static string WebUrl(string realm, string league, Dictionary<string, object> body)
        {
            return Host(realm) + "/trade/search/" + Uri.EscapeDataString(league) + "?q=" + Uri.EscapeDataString(Ser().Serialize(body));
        }

        static readonly Dictionary<string, string> CurrencyZh = new Dictionary<string, string> {
            { "chaos", "混沌" }, { "divine", "神聖" }, { "exalted", "崇高" }, { "mirror", "鏡子" },
            { "alch", "點金" }, { "vaal", "瓦爾" }, { "fusing", "連結" }, { "chrome", "幻色" }, { "jewellers", "工匠" },
            { "aug", "增幅" }, { "alt", "改造" }, { "regal", "富豪" }, { "annul", "重鑄" }, { "transmute", "蛻變" },
            { "ancient", "遠古" }, { "gcp", "寶石匠" }, { "scour", "重洗" }, { "chance", "機會" }, { "blessed", "祝福" } };

        public static string PriceText(object amount, object currency, bool zh)
        {
            string c = Convert.ToString(currency);
            string a = Convert.ToString(amount, CultureInfo.InvariantCulture);
            string name;
            if (zh && CurrencyZh.TryGetValue(c, out name)) c = name;
            return a + " " + c;
        }

        /// <summary>網址太長時，先向官方市集送出搜尋，換成 /trade/search/聯盟/查詢ID 的短網址。</summary>
        public static string ShortUrl(string realm, string league, string planJson)
        {
            HttpResult r = Http.Send("POST", ApiHost(realm) + "/api/trade/search/" + Uri.EscapeDataString(league), planJson, null, 20000);
            if (r.Status != 200) return null;
            var d = Ser().DeserializeObject(r.Body) as Dictionary<string, object>;
            if (d == null || !d.ContainsKey("id")) return null;
            return Host(realm) + "/trade/search/" + Uri.EscapeDataString(league) + "/" + Convert.ToString(d["id"]);
        }

        // ------------------------------------------------------------ 查價
        public static PriceResult Search(string realm, string league, ParsedItem item, List<FilterRow> rows, bool useIlvl)
        {
            var res = new PriceResult();
            try { return SearchCore(realm, league, item, rows, useIlvl, res); }
            catch (PetNetException ex) { res.Error = ex.Message; return res; }
            catch (Exception) { res.Error = "官方市集回應格式異常，請稍後再試或按「開啟市集網頁」。"; return res; }
        }

        static PriceResult SearchCore(string realm, string league, ParsedItem item, List<FilterRow> rows, bool useIlvl, PriceResult res)
        {
            Dictionary<string, object> body = BuildQuery(item, rows, useIlvl);
            res.Url = WebUrl(realm, league, body);
            var ser = Ser();
            string host = Host(realm), api = ApiHost(realm);
            HttpResult r = Http.Send("POST", api + "/api/trade/search/" + Uri.EscapeDataString(league), ser.Serialize(body), null, 20000);
            if (r.Status == 429) { res.Error = "官方市集限流，請 " + (r.RetryAfter.Length > 0 ? r.RetryAfter + " 秒" : "稍後") + "再試。"; return res; }
            if (r.Status == 403) { res.Error = "官方市集拒絕連線（HTTP 403），可改按「開啟市集網頁」。"; return res; }
            if (r.Status != 200)
            {
                string msg = "";
                try
                {
                    var err = ser.DeserializeObject(r.Body) as Dictionary<string, object>;
                    if (err != null && err.ContainsKey("error"))
                    {
                        var ed = err["error"] as Dictionary<string, object>;
                        if (ed != null && ed.ContainsKey("message")) msg = "：" + Convert.ToString(ed["message"]);
                    }
                }
                catch (Exception) { }
                res.Error = "查價失敗（HTTP " + r.Status + "）" + msg;
                return res;
            }
            var sr = ser.DeserializeObject(r.Body) as Dictionary<string, object>;
            if (sr == null) { res.Error = "查價回應格式有誤"; return res; }
            string queryId = Convert.ToString(sr["id"]);
            res.Total = sr.ContainsKey("total") ? Convert.ToInt32(sr["total"]) : 0;
            var ids = new List<string>();
            if (sr.ContainsKey("result"))
                foreach (object o in (IEnumerable)sr["result"]) { ids.Add(Convert.ToString(o)); if (ids.Count >= 10) break; }
            if (queryId.Length > 0) res.Url = host + "/trade/search/" + Uri.EscapeDataString(league) + "/" + queryId;
            if (ids.Count == 0) { res.Summary = "目前沒有符合的上架商品。"; res.Badge = "無貨"; return res; }

            HttpResult f = Http.Send("GET", api + "/api/trade/fetch/" + string.Join(",", ids.ToArray()) + "?query=" + queryId, null, null, 20000);
            if (f.Status != 200) { res.Error = "取得價格失敗（HTTP " + f.Status + "）"; return res; }
            var fr = ser.DeserializeObject(f.Body) as Dictionary<string, object>;
            bool zh = realm == "tw";
            var prices = new List<double>();
            string firstCur = "";
            if (fr != null && fr.ContainsKey("result"))
            {
                foreach (object o in (IEnumerable)fr["result"])
                {
                    var d = o as Dictionary<string, object>;
                    if (d == null || !d.ContainsKey("listing")) continue;
                    var listing = d["listing"] as Dictionary<string, object>;
                    if (listing == null || !listing.ContainsKey("price")) continue;
                    var price = listing["price"] as Dictionary<string, object>;
                    if (price == null) continue;
                    string who = "";
                    var acc = listing.ContainsKey("account") ? listing["account"] as Dictionary<string, object> : null;
                    if (acc != null && acc.ContainsKey("name")) who = Convert.ToString(acc["name"]);
                    res.Lines.Add(PriceText(price["amount"], price["currency"], zh) + "    " + who);
                    double amt;
                    if (double.TryParse(Convert.ToString(price["amount"], CultureInfo.InvariantCulture), NumberStyles.Float, CultureInfo.InvariantCulture, out amt)
                        && (firstCur.Length == 0 || firstCur == Convert.ToString(price["currency"])))
                    {
                        firstCur = Convert.ToString(price["currency"]);
                        prices.Add(amt);
                    }
                }
            }
            if (res.Lines.Count > 0 && prices.Count > 0)
            {
                prices.Sort();
                double med = prices[prices.Count / 2];
                string low = PriceText(prices[0], firstCur, zh);
                res.Summary = "共 " + res.Total + " 筆，最低 " + low + "，中位 " + PriceText(med, firstCur, zh);
                res.Badge = low;
            }
            else res.Summary = "共 " + res.Total + " 筆（無標價）";
            return res;
        }
    }
}
