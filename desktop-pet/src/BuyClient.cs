using System;
using System.Collections;
using System.Collections.Generic;
using System.Threading;
using System.Web.Script.Serialization;

namespace PoePet
{
    public class BuyResult
    {
        public string Url = "";
        public string Message = "";
        public bool Ok;
        public string PlanJson = "";   // 網址太長時，改用此 JSON 向官方市集換短網址
    }

    /// <summary>
    /// 傳奇變體搜尋（對應雲端 poe-named.js 的 PoeNamed.compile / validate）。
    /// 目前雲端目錄只有「魔血（穢生）」一項；目錄來自既有專案 poe-catalog.js，後端新增項目時需同步更新。
    /// </summary>
    public static class UniqueVariant
    {
        class Roll { public string Key, Id; public int Min, Max; }
        class Item { public string Key, Tw, Intl; public Dictionary<string, List<Roll>> Variants = new Dictionary<string, List<Roll>>(); }
        static readonly Dictionary<string, Item> catalog = Build();

        static Dictionary<string, Item> Build()
        {
            var d = new Dictionary<string, Item>();
            var m = new Item(); m.Key = "mageblood"; m.Tw = "魔血"; m.Intl = "Mageblood";
            m.Variants["normal"] = new List<Roll>();
            var r = new Roll(); r.Key = "utility_flask_count"; r.Id = "explicit.stat_2651470813"; r.Min = 2; r.Max = 4;
            m.Variants["foulborn"] = new List<Roll> { r };
            d[m.Key] = m;
            return d;
        }

        static string S(Dictionary<string, object> d, string k)
        {
            object v; return d.TryGetValue(k, out v) && v != null ? Convert.ToString(v) : "";
        }

        /// <summary>驗證後端回傳的 unique_trade 參數並轉成交易計畫；任何不符一律回傳 null（不猜）。</summary>
        public static Dictionary<string, object> Compile(Dictionary<string, object> args, string realm)
        {
            Item item; List<Roll> rolls;
            if (args == null || !catalog.TryGetValue(S(args, "item"), out item)) return null;
            if (!item.Variants.TryGetValue(S(args, "variant"), out rolls)) return null;
            if (!args.ContainsKey("rolls") || !(args["rolls"] is IEnumerable)) return null;
            var filters = new List<object>();
            var seen = new HashSet<string>();
            foreach (object o in (IEnumerable)args["rolls"])
            {
                var f = o as Dictionary<string, object>;
                if (f == null) return null;
                string id = S(f, "id");
                Roll roll = rolls.Find(delegate (Roll x) { return x.Id == id; });
                int min, max;
                if (roll == null || !seen.Add(id) || !int.TryParse(S(f, "min"), out min) || !int.TryParse(S(f, "max"), out max)) return null;
                if (min != max || min < roll.Min || min > roll.Max) return null;
                filters.Add(new Dictionary<string, object> { { "id", id }, { "value", new Dictionary<string, object> { { "min", min }, { "max", max } } } });
            }
            if (filters.Count > rolls.Count) return null;
            var query = new Dictionary<string, object>();
            query["status"] = new Dictionary<string, object> { { "option", "any" } };
            query["name"] = realm == "tw" ? item.Tw : item.Intl;
            query["stats"] = new object[] { new Dictionary<string, object> { { "type", "and" }, { "filters", filters.ToArray() } } };
            query["filters"] = new Dictionary<string, object> { { "misc_filters", new Dictionary<string, object> { { "filters",
                new Dictionary<string, object> { { "mutated", new Dictionary<string, object> { { "option", (S(args, "variant") == "foulborn") ? "true" : "false" } } } } } } } };
            var plan = new Dictionary<string, object>();
            plan["query"] = query;
            plan["sort"] = new Dictionary<string, object> { { "price", "asc" } };
            return plan;
        }
    }

    /// <summary>
    /// 「幫我買」：白話需求 → 雲端後端（teach-room）→ 官方市集搜尋條件。
    /// 協定沿用現有專案的原生路由 POST /api/studio/app_resolve（Bearer ROOM_TOKEN + X-Nonce + X-Time），
    /// 後端規則（AIROOM）完全不動。連線碼由使用者在「設定」輸入，Windows DPAPI 加密保存；
    /// 認證標頭只會送往 teach-room（見 Http.CheckUrl）。預設 noAI=true，不動用後端的付費 AI。
    /// </summary>
    public static class BuyClient
    {
        public static int PollMs = 3000;
        public static int PollSeconds = 75;
        public static int TimeoutMs = 30000;

        static JavaScriptSerializer Ser()
        {
            var s = new JavaScriptSerializer();
            s.MaxJsonLength = int.MaxValue;
            return s;
        }

        static string BaseUrl()
        {
#if TEST
            if (Endpoints.MockBackend.Length > 0) return Endpoints.MockBackend;
#endif
            return Endpoints.BackendUrl;
        }

        static Dictionary<string, string> AuthHeaders(string token)
        {
            var h = new Dictionary<string, string>();
            h["Authorization"] = "Bearer " + token;
            h["X-Nonce"] = Guid.NewGuid().ToString("N");
            double now = (DateTime.UtcNow - new DateTime(1970, 1, 1)).TotalSeconds;
            h["X-Time"] = now.ToString("0.000", System.Globalization.CultureInfo.InvariantCulture);
            return h;
        }

        static string Call(Settings st, string op, Dictionary<string, object> body, out int status)
        {
            HttpResult r = Http.Send("POST", BaseUrl() + "/api/studio/app_" + op, Ser().Serialize(body), AuthHeaders(st.RoomToken), TimeoutMs);
            status = r.Status;
            return r.Body;
        }

        public static BuyResult Resolve(Settings st, string text)
        {
            var res = new BuyResult();
            try { return ResolveCore(st, text, res); }
            catch (PetNetException ex) { res.Ok = false; res.Message = ex.Message; return res; }
            catch (Exception) { res.Ok = false; res.Message = "雲端回應無法處理，請稍後再試。"; return res; }
        }

        static BuyResult ResolveCore(Settings st, string text, BuyResult res)
        {
            if (st.RoomToken.Length == 0) { res.Message = "請先到「設定」頁填入雲端連線碼（ROOM_TOKEN）。"; return res; }
            string realm = st.BuyRealm == "tw" ? "tw" : "international";
            string id = Guid.NewGuid().ToString();   // v4 UUID，符合後端 validId
            double nowMs = (DateTime.UtcNow - new DateTime(1970, 1, 1)).TotalMilliseconds;
            var body = new Dictionary<string, object>();
            body["id"] = id;
            body["text"] = text;
            body["realm"] = realm;
            body["league"] = st.BuyLeague;
            body["expires"] = (long)(nowMs + 25 * 60 * 1000);
            if (!st.AllowAi) body["noAI"] = true;   // 後端只用本機規則解析，不產生付費 AI 費用

            int status;
            string json = Call(st, "resolve", body, out status);
            Dictionary<string, object> d = Parse(json);
            DateTime deadline = DateTime.UtcNow.AddSeconds(PollSeconds);
            while (status == 200 && d != null && Str(d, "status") == "running" && DateTime.UtcNow < deadline)
            {
                Thread.Sleep(PollMs);
                var poll = new Dictionary<string, object>();
                poll["id"] = id;
                json = Call(st, "get", poll, out status);
                d = Parse(json);
            }
            if (status == 401) { res.Message = "雲端連線碼不正確或已過期（401）。請到「設定」頁檢查。"; return res; }
            if (status == 403) { res.Message = "雲端拒絕這次請求（403）。"; return res; }
            if (status == 429 || (d != null && Str(d, "error").Contains("頻繁"))) { res.Message = "雲端請求太頻繁，請稍後再試。"; return res; }
            if (status >= 500) { res.Message = "雲端暫時無法使用（HTTP " + status + "），請稍後再試。"; return res; }
            if (status >= 300 && status < 400) { res.Message = "雲端回應異常（轉址 " + status + "），已中止。"; return res; }
            if (d == null) { res.Message = "雲端回應格式異常（不是 JSON）。"; return res; }
            if (status != 200)
            {
                string err = Str(d, "error");
                res.Message = "雲端回應異常（HTTP " + status + "）" + (err.Length > 0 ? "：" + err : "");
                return res;
            }
            if (Str(d, "status") == "running") { res.Message = "雲端仍在處理，請稍後再按一次。"; return res; }

            // 1) 直接給交易計畫
            object plan;
            if (d.TryGetValue("tradePlan", out plan) && plan != null)
            {
                if (!PlanLooksValid(plan)) { res.Message = "雲端回傳的搜尋條件格式無法核對，已拒絕開啟。"; return res; }
                return Done(st, plan, res);
            }
            // 2) 動作型回覆
            var reply = d.ContainsKey("reply") ? d["reply"] as Dictionary<string, object> : null;
            if (reply != null)
            {
                string action = Str(reply, "action");
                var args = reply.ContainsKey("args") ? reply["args"] as Dictionary<string, object> : null;
                if (action == "trade_search" && args != null)
                {
                    var p = SearchPlan(args);
                    if (p == null) { res.Message = "雲端回傳的搜尋參數不完整，已拒絕。"; return res; }
                    return Done(st, p, res);
                }
                if (action == "unique_trade")
                {
                    var p = UniqueVariant.Compile(args, realm);
                    if (p == null) { res.Message = "傳奇變體搜尋的參數無法核對（不在已知目錄或數值超出範圍），已拒絕。"; return res; }
                    return Done(st, p, res);
                }
                if (args != null && args.ContainsKey("text")) { res.Message = Str(args, "text"); return res; }
            }
            var conf = d.ContainsKey("confirmation") ? d["confirmation"] as Dictionary<string, object> : null;
            if (conf != null)
            {
                res.Message = "後端想確認別名：「" + Str(conf, "term") + "」是「" + Str(conf, "label") + "」嗎？請至雲端工作室確認後再試。";
                return res;
            }
            string st2 = Str(d, "status");
            res.Message = "雲端需要更多資訊（狀態：" + (st2.Length > 0 ? st2 : "未知") + "）。請把需求說得更具體，例如：生命80 混抗20 紫晶戒指。";
            return res;
        }

        static BuyResult Done(Settings st, object plan, BuyResult res)
        {
            res.PlanJson = Ser().Serialize(plan);
            res.Url = TradeClient.Host(st.BuyRealm) + "/trade/search/" + Uri.EscapeDataString(st.BuyLeague) + "?q=" + Uri.EscapeDataString(res.PlanJson);
            res.Ok = true;
            res.Message = "已轉成官方市集搜尋條件。";
            return res;
        }

        static Dictionary<string, object> Parse(string json)
        {
            try { return Ser().DeserializeObject(json) as Dictionary<string, object>; }
            catch (Exception) { return null; }
        }

        static string Str(Dictionary<string, object> d, string k)
        {
            object v; return d.TryGetValue(k, out v) && v != null ? Convert.ToString(v) : "";
        }

        // 與雲端 RoomPlan.valid 同精神的輕量檢查：結構要像官方市集查詢，且不含意外欄位
        static bool PlanLooksValid(object plan)
        {
            var p = plan as Dictionary<string, object>;
            if (p == null || !p.ContainsKey("query") || !p.ContainsKey("sort")) return false;
            foreach (string k in p.Keys) if (k != "query" && k != "sort") return false;
            var q = p["query"] as Dictionary<string, object>;
            if (q == null) return false;
            foreach (string k in q.Keys)
                if (k != "status" && k != "name" && k != "type" && k != "stats" && k != "filters") return false;
            return true;
        }

        // 與雲端 RoomCore.compile（trade_search）相同的轉換
        static Dictionary<string, object> SearchPlan(Dictionary<string, object> args)
        {
            var query = new Dictionary<string, object>();
            query["status"] = new Dictionary<string, object> { { "option", "online" } };
            if (args.ContainsKey("item"))
            {
                var identity = args["item"] as Dictionary<string, object>;
                if (identity != null)
                    foreach (KeyValuePair<string, object> kv in identity)
                    {
                        if (kv.Key != "name" && kv.Key != "type") return null;
                        query[kv.Key] = kv.Value;
                    }
            }
            var filters = new List<object>();
            if (args.ContainsKey("stats") && args["stats"] is IEnumerable)
            {
                foreach (object o in (IEnumerable)args["stats"])
                {
                    var f = o as Dictionary<string, object>;
                    if (f == null || !f.ContainsKey("id")) return null;
                    var value = new Dictionary<string, object>();
                    if (f.ContainsKey("min") && f["min"] != null) value["min"] = f["min"];
                    if (f.ContainsKey("max") && f["max"] != null) value["max"] = f["max"];
                    filters.Add(new Dictionary<string, object> { { "id", f["id"] }, { "value", value } });
                }
            }
            query["stats"] = new object[] { new Dictionary<string, object> { { "type", "and" }, { "filters", filters.ToArray() } } };
            var fl = new Dictionary<string, object>();
            if (args.ContainsKey("category") && args["category"] != null)
                fl["type_filters"] = new Dictionary<string, object> { { "filters", new Dictionary<string, object> {
                    { "category", new Dictionary<string, object> { { "option", args["category"] } } } } } };
            var price = args.ContainsKey("price") ? args["price"] as Dictionary<string, object> : null;
            if (price != null && price.ContainsKey("currency") && price.ContainsKey("max"))
                fl["trade_filters"] = new Dictionary<string, object> { { "filters", new Dictionary<string, object> {
                    { "price", new Dictionary<string, object> { { "option", price["currency"] }, { "max", price["max"] } } } } } };
            query["filters"] = fl;
            var plan = new Dictionary<string, object>();
            plan["query"] = query;
            plan["sort"] = new Dictionary<string, object> { { "price", "asc" } };
            return plan;
        }
    }
}
