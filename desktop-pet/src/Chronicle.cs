// 編年史：詞綴階級查詢。只重用既有資料（官方詞綴表 StatDb + 內建 Path of Building 階級表 AffixData），不新建資料庫。
using System;
using System.Collections.Generic;
using System.Globalization;
using System.Text;
using System.Text.RegularExpressions;

namespace PoePet
{
    public static class ReaderText
    {
        static string Range(ModRow r)
        {
            var parts = new List<string>();
            for (int i = 0; i < r.Min.Length; i++)
            {
                string a = r.Min[i].ToString("0.##", CultureInfo.InvariantCulture), b = r.Max[i].ToString("0.##", CultureInfo.InvariantCulture);
                parts.Add(a == b ? a : a + "~" + b);
            }
            return string.Join(" / ", parts.ToArray());
        }

        public static string Build(StatDb db, string query, int max, out string status)
        {
            status = "";
            if (db == null || db.All.Count == 0) { status = "詞綴庫是空的。"; return ""; }
            string q = query.Trim().ToLowerInvariant();
            var hits = new List<StatEntry>();
            var seen = new HashSet<string>();
            foreach (StatEntry e in db.All)
            {
                if (e.Text.ToLowerInvariant().IndexOf(q, StringComparison.Ordinal) < 0 || !seen.Add(e.Id)) continue;
                hits.Add(e);
            }
            if (hits.Count == 0) { status = "找不到含「" + query.Trim() + "」的詞綴。"; return ""; }
            // 有階級資料的（explicit）排前面
            hits.Sort(delegate (StatEntry a, StatEntry b)
            {
                int ra = a.Type == "explicit" ? 0 : 1, rb = b.Type == "explicit" ? 0 : 1;
                return ra != rb ? ra.CompareTo(rb) : string.CompareOrdinal(a.Text, b.Text);
            });
            AffixData.EnsureLoaded();
            var sb = new StringBuilder();
            int shown = 0;
            foreach (StatEntry e in hits)
            {
                if (shown >= max) break;
                shown++;
                sb.Append("■ ").Append(e.Text).Append("　（").Append(e.Type).Append("）\r\n");
                Match m = Regex.Match(e.Id, @"^explicit\.stat_(\d+)$");
                List<ModRow> rows = null;
                long hash;
                if (m.Success && long.TryParse(m.Groups[1].Value, out hash)) rows = AffixData.ByHash(hash);
                if (rows == null || rows.Count == 0) { sb.Append("　（沒有階級資料）\r\n\r\n"); continue; }
                var groups = new List<string>();
                var byGroup = new Dictionary<string, List<ModRow>>();
                foreach (ModRow r in rows)
                {
                    string key = (r.Craft ? "工藝" : "原生") + (r.Slot == 'P' ? "字首" : r.Slot == 'S' ? "字尾" : "") + "　" + r.Group;
                    List<ModRow> l;
                    if (!byGroup.TryGetValue(key, out l)) { l = new List<ModRow>(); byGroup[key] = l; groups.Add(key); }
                    l.Add(r);
                }
                groups.Sort(string.CompareOrdinal);
                foreach (string g in groups)
                {
                    List<ModRow> l = byGroup[g];
                    l.Sort(delegate (ModRow a, ModRow b) { return b.Level.CompareTo(a.Level); });
                    sb.Append("　").Append(g).Append("\r\n");
                    for (int i = 0; i < l.Count; i++)
                        sb.Append("　　T").Append(i + 1).Append("　iLv ").Append(l[i].Level).Append("　").Append(Range(l[i])).Append("\r\n");
                }
                sb.Append("\r\n");
            }
            status = "找到 " + hits.Count + " 條詞綴" + (hits.Count > shown ? "，顯示前 " + shown + " 條" : "") + "。T1＝最高階。";
            return sb.ToString();
        }
    }
}
