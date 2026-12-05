using System;
using System.Collections;
using System.Collections.Generic;
using System.IO;
using System.Text.RegularExpressions;
using System.Web.Script.Serialization;

namespace PoePet
{
    public class StatEntry
    {
        public string Id = "";
        public string Text = "";
        public string Type = "";
        public bool Local;
    }

    /// <summary>
    /// 官方詞綴對照：直接使用交易站公開的 /api/trade/data/stats（與雲端專案使用的
    /// explicit.stat_xxx 是同一套 ID）。台服抓 pathofexile.tw（繁中），國際服抓 pathofexile.com。
    /// </summary>
    public class StatDb
    {
        // type -> normalizedText -> entries
        readonly Dictionary<string, Dictionary<string, List<StatEntry>>> index =
            new Dictionary<string, Dictionary<string, List<StatEntry>>>();
        public int Count;
        public readonly List<StatEntry> All = new List<StatEntry>();

        public static string Normalize(string text)
        {
            string t = text.Replace('−', '-');
            t = Regex.Replace(t, @"\s*\((?:Local|局部|本地)\)\s*$", "", RegexOptions.IgnoreCase);
            t = Regex.Replace(t, @"[+\-]?\d+(?:\.\d+)?", "#");
            t = Regex.Replace(t, @"[+\-]#", "#");
            t = Regex.Replace(t, @"\s+", " ").Trim().ToLowerInvariant();
            return t;
        }

        public static StatDb Parse(string json)
        {
            var ser = new JavaScriptSerializer();
            ser.MaxJsonLength = int.MaxValue;
            ser.RecursionLimit = 100;
            var root = ser.DeserializeObject(json) as Dictionary<string, object>;
            var db = new StatDb();
            if (root == null || !root.ContainsKey("result")) return db;
            foreach (object g in (IEnumerable)root["result"])
            {
                var group = g as Dictionary<string, object>;
                if (group == null || !group.ContainsKey("entries")) continue;
                foreach (object e in (IEnumerable)group["entries"])
                {
                    var d = e as Dictionary<string, object>;
                    if (d == null || !d.ContainsKey("id") || !d.ContainsKey("text")) continue;
                    if (d.ContainsKey("option")) continue;   // 需要選項的詞綴（如「配置 #」）不處理
                    var s = new StatEntry();
                    s.Id = Convert.ToString(d["id"]);
                    s.Text = Convert.ToString(d["text"]);
                    s.Type = d.ContainsKey("type") ? Convert.ToString(d["type"]) : s.Id.Split('.')[0];
                    s.Local = Regex.IsMatch(s.Text, @"\((?:Local|局部|本地)\)\s*$", RegexOptions.IgnoreCase);
                    db.Add(s);
                }
            }
            return db;
        }

        void Add(StatEntry s)
        {
            Dictionary<string, List<StatEntry>> byText;
            if (!index.TryGetValue(s.Type, out byText))
            {
                byText = new Dictionary<string, List<StatEntry>>();
                index[s.Type] = byText;
            }
            string key = Normalize(s.Text);
            List<StatEntry> list;
            if (!byText.TryGetValue(key, out list))
            {
                list = new List<StatEntry>();
                byText[key] = list;
            }
            list.Add(s);
            All.Add(s);
            Count++;
        }

        List<StatEntry> Lookup(string type, string key)
        {
            Dictionary<string, List<StatEntry>> byText;
            List<StatEntry> list;
            if (index.TryGetValue(type, out byText) && byText.TryGetValue(key, out list)) return list;
            return null;
        }

        /// <summary>依詞綴類型找官方詞綴；找不到專屬類型時退回 explicit。局部屬性裝備優先選「(Local)」版本。</summary>
        public StatEntry Find(Mod mod, bool preferLocal)
        {
            string key = Normalize(mod.Text);
            string type = mod.Kind;
            if (type == "veiled") type = "explicit";
            List<StatEntry> list = Lookup(type, key);
            if (list == null && type != "explicit") list = Lookup("explicit", key);
            if (list == null && type == "explicit") list = Lookup("implicit", key);
            if (list == null || list.Count == 0) return null;
            foreach (StatEntry e in list) if (e.Local == preferLocal) return e;
            return list[0];
        }
    }
}
