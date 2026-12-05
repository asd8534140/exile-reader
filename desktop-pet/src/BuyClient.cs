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
    /// 「幫我買」：白話需求 → 雲端後端（teach-room）→ 官方市集搜尋條件。
    /// 協定沿用現有專案的原生路由 POST /api/studio/app_resolve（Bearer ROOM_TOKEN + X-Nonce + X-Time）。
    /// ROOM_TOKEN 由使用者在「設定」頁自行輸入，並以 Windows DPAPI 加密存放，不寫死在程式裡。
    /// </summary>
    public static class BuyClient
    {
        static JavaScriptSerializer Ser()
        {
            var s = new JavaScriptSerializer();
            s.MaxJsonLength = int.MaxValue;
            return s;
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
            string url = st.BackendUrl.TrimEnd('/') + "/api/studio/app_" + op;
            HttpResult r = Http.Send("POST", url, Ser().Serialize(body), AuthHeaders(st.RoomToken), 30000);
            status = r.Status;
            return r.Body;
        }

        public static BuyResult Resolve(Settings st, string text)
        {
            var res = new BuyResult();
            if (st.RoomToken.Length == 0) { res.Message = "請先到「設定」頁填入雲端連線碼（ROOM_TOKEN）。"; return res; }
            string id = Guid.NewGuid().ToString();   // v4 UUID，符合後端 validId
            string realm = st.Realm == "tw" ? "tw" : "international";
            double nowMs = (DateTime.UtcNow - new DateTime(1970, 1, 1)).TotalMilliseconds;
            var body = new Dictionary<string, object>();
            body["id"] = id;
            body["text"] = text;
            body["realm"] = realm;
            body["league"] = st.League;
            body["expires"] = (long)(nowMs + 25 * 60 * 1000);

            int status;
            string json = Call(st, "resolve", body, out status);
            Dictionary<string, object> d = Parse(json);
            DateTime deadline = DateTime.UtcNow.AddSeconds(75);
            while (status == 200 && d != null && Str(d, "status") == "running" && DateTime.UtcNow < deadline)
            {
                Thread.Sleep(3000);
                var poll = new Dictionary<string, object>();
                poll["id"] = id;
                json = Call(st, "get", poll, out status);
                d = Parse(json);
            }
            if (status == 401) { res.Message = "雲端連線碼不正確或已過期（401）。請到「設定」頁檢查 ROOM_TOKEN。"; return res; }
            if (status == 429 || (d != null && Str(d, "error").Contains("頻繁"))) { res.Message = "雲端請求太頻繁，請稍後再試。"; return res; }
            if (status != 200 || d == null)
            {
                string err = d != null ? Str(d, "error") : "";
                res.Message = "雲端回應異常（HTTP " + status + "）" + (err.Length > 0 ? "：" + err : "");
                return res;
            }
            if (Str(d, "status") == "running") { res.Message = "雲端仍在處理，請稍後再按一次。"; return res; }

            // 1) 直接給交易計畫
            object plan;
            if (d.TryGetValue("tradePlan", out plan) && plan != null)
            {
                res.PlanJson = Ser().Serialize(plan);
                res.Url = PlanUrl(st, plan);
                res.Ok = true;
                res.Message = "已轉成官方市集搜尋條件。";
                return res;
            }
            // 2) 動作型回覆（trade_search / clarify ...）
            var reply = d.ContainsKey("reply") ? d["reply"] as Dictionary<string, object> : null;
            if (reply != null)
            {
                string action = Str(reply, "action");
                var args = reply.ContainsKey("args") ? reply["args"] as Dictionary<string, object> : null;
                if (action == "trade_search" && args != null)
                {
                    res.Url = SearchUrl(st, args, res);
                    res.Ok = true;
                    res.Message = "已轉成官方市集搜尋條件。";
                    return res;
                }
                if (args != null && args.ContainsKey("text")) { res.Message = Str(args, "text"); return res; }
                if (action == "unique_trade")
                {
                    res.Message = "這是傳奇變體搜尋，請改用雲端工作室 " + st.BackendUrl.TrimEnd('/') + "/studio/ 產生連結。";
                    return res;
                }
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

        static Dictionary<string, object> Parse(string json)
        {
            try { return Ser().DeserializeObject(json) as Dictionary<string, object>; }
            catch (Exception) { return null; }
        }

        static string Str(Dictionary<string, object> d, string k)
        {
            object v; return d.TryGetValue(k, out v) && v != null ? Convert.ToString(v) : "";
        }

        // 與雲端 RoomPlan.url 相同：host + /trade/search/{league}?q={plan JSON}
        static string PlanUrl(Settings st, object plan)
        {
            return TradeClient.Host(st.Realm) + "/trade/search/" + Uri.EscapeDataString(st.League) + "?q=" + Uri.EscapeDataString(Ser().Serialize(plan));
        }

        // 與雲端 RoomCore.compile（trade_search）相同的轉換
        static string SearchUrl(Settings st, Dictionary<string, object> args, BuyResult res)
        {
            var query = new Dictionary<string, object>();
            query["status"] = new Dictionary<string, object> { { "option", "online" } };
            if (args.ContainsKey("item"))
            {
                var identity = args["item"] as Dictionary<string, object>;
                if (identity != null) foreach (KeyValuePair<string, object> kv in identity) query[kv.Key] = kv.Value;
            }
            var filters = new List<object>();
            if (args.ContainsKey("stats"))
            {
                foreach (object o in (IEnumerable)args["stats"])
                {
                    var f = o as Dictionary<string, object>;
                    if (f == null) continue;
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
            if (price != null)
                fl["trade_filters"] = new Dictionary<string, object> { { "filters", new Dictionary<string, object> {
                    { "price", new Dictionary<string, object> { { "option", price["currency"] }, { "max", price["max"] } } } } } };
            query["filters"] = fl;
            var plan = new Dictionary<string, object>();
            plan["query"] = query;
            plan["sort"] = new Dictionary<string, object> { { "price", "asc" } };
            res.PlanJson = Ser().Serialize(plan);
            return PlanUrl(st, plan);
        }
    }
}
