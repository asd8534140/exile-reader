// 階級反推：依「裝備基底（類型／生成標籤）＋物品等級＋詞綴數值範圍」反查詞綴階級。
// 資料來源：Path of Building Community（MIT）的 ModExplicit / ModMaster / Bases，與既有 exile-reader
// 專案文件註明的同一上游；台服基底名稱用既有專案 handoff-knowledge 的 EN↔TW 對照。
// 資料由 tools/build_affix_data.py 產生，內嵌於 exe。
using System;
using System.Collections.Generic;
using System.Globalization;
using System.IO;
using System.IO.Compression;
using System.Reflection;
using System.Text;
using System.Text.RegularExpressions;

namespace PoePet
{
    public class ModRow
    {
        public bool Craft;
        public long Hash;
        public string Id = "";
        public char Slot;
        public string Group = "";
        public int Level;
        public double[] Min = new double[0], Max = new double[0];
        public string[] WKeys = new string[0];
        public int[] WVals = new int[0];
        public string[] Types = new string[0];
    }

    public class BaseInfo
    {
        public string Name = "", Type = "";
        public HashSet<string> Tags = new HashSet<string>();
        public Dictionary<string, string> Infl = new Dictionary<string, string>();   // 勢力 → 標籤
    }

    public static class AffixData
    {
        static readonly object gate = new object();
        static bool loaded;
        static readonly Dictionary<long, List<ModRow>> byHash = new Dictionary<long, List<ModRow>>();
        static readonly Dictionary<string, List<ModRow>> natGroups = new Dictionary<string, List<ModRow>>();
        static readonly Dictionary<string, List<ModRow>> craftGroups = new Dictionary<string, List<ModRow>>();
        static readonly Dictionary<string, BaseInfo> bases = new Dictionary<string, BaseInfo>(StringComparer.OrdinalIgnoreCase);
        static readonly Dictionary<string, string> twToEn = new Dictionary<string, string>();
        static List<string> baseNamesByLength = new List<string>();
        public static string LoadError = "";

        static Stream Open(string resource, string file)
        {
            Stream s = Assembly.GetExecutingAssembly().GetManifestResourceStream("PoePet." + resource);
            if (s != null) return s;
            string dir = AppDomain.CurrentDomain.BaseDirectory;
            foreach (string p in new string[] { Path.Combine(dir, "data", file), Path.Combine(dir, "..", "data", file) })
                if (File.Exists(p)) return File.OpenRead(p);
            return null;
        }

        static IEnumerable<string[]> Rows(string resource, string file)
        {
            Stream s = Open(resource, file);
            if (s == null) throw new FileNotFoundException("缺少階級資料 " + file);
            using (s)
            using (var gz = new GZipStream(s, CompressionMode.Decompress))
            using (var rd = new StreamReader(gz, Encoding.UTF8))
            {
                string line;
                while ((line = rd.ReadLine()) != null) if (line.Length > 0) yield return line.Split('\t');
            }
        }

        static double[][] ParseRanges(string text, out int count)
        {
            string[] parts = text.Length == 0 ? new string[0] : text.Split(';');
            count = parts.Length;
            var mins = new double[count]; var maxs = new double[count];
            for (int i = 0; i < count; i++)
            {
                string[] mm = parts[i].Split('~');
                mins[i] = double.Parse(mm[0], CultureInfo.InvariantCulture);
                maxs[i] = double.Parse(mm[1], CultureInfo.InvariantCulture);
            }
            return new double[][] { mins, maxs };
        }

        public static bool EnsureLoaded()
        {
            lock (gate)
            {
                if (loaded) return LoadError.Length == 0;
                loaded = true;
                try
                {
                    foreach (string[] f in Rows("affix-mods.tsv.gz", "affix-mods.tsv.gz"))
                    {
                        if (f.Length < 10) continue;
                        var r = new ModRow();
                        r.Craft = f[0] == "C"; r.Hash = long.Parse(f[1]); r.Id = f[2]; r.Slot = f[3][0];
                        r.Group = f[4]; r.Level = int.Parse(f[5]);
                        int n; double[][] mm = ParseRanges(f[6], out n); r.Min = mm[0]; r.Max = mm[1];
                        if (f[7].Length > 0) r.WKeys = f[7].Split(',');
                        if (f[8].Length > 0)
                        {
                            string[] w = f[8].Split(',');
                            r.WVals = new int[w.Length];
                            for (int i = 0; i < w.Length; i++) r.WVals[i] = int.Parse(w[i]);
                        }
                        if (f[9].Length > 0) r.Types = f[9].Split(',');
                        List<ModRow> l;
                        if (!byHash.TryGetValue(r.Hash, out l)) { l = new List<ModRow>(); byHash[r.Hash] = l; }
                        l.Add(r);
                        var groups = r.Craft ? craftGroups : natGroups;
                        string gk = r.Group;
                        if (!groups.TryGetValue(gk, out l)) { l = new List<ModRow>(); groups[gk] = l; }
                        l.Add(r);
                    }
                    foreach (string[] f in Rows("bases.tsv.gz", "bases.tsv.gz"))
                    {
                        if (f.Length < 4) continue;
                        var b = new BaseInfo(); b.Name = f[0]; b.Type = f[1];
                        foreach (string t in f[2].Split(',')) if (t.Length > 0) b.Tags.Add(t);
                        foreach (string kv in f[3].Split(','))
                        {
                            string[] p = kv.Split(':');
                            if (p.Length == 2) b.Infl[p[0]] = p[1];
                        }
                        bases[b.Name] = b;
                    }
                    foreach (string[] f in Rows("base-names-tw.tsv.gz", "base-names-tw.tsv.gz"))
                        if (f.Length >= 2) twToEn[f[0]] = f[1];
                    baseNamesByLength = new List<string>(bases.Keys);
                    foreach (string k in twToEn.Keys) baseNamesByLength.Add(k);
                    baseNamesByLength.Sort(delegate (string a, string b) { return b.Length.CompareTo(a.Length); });
                }
                catch (Exception ex) { LoadError = ex.Message; }
                return LoadError.Length == 0;
            }
        }

        /// <summary>由裝備取得基底資料。魔法裝備的名稱含詞綴，改用「名稱內含的最長基底名」。</summary>
        public static BaseInfo FindBase(ParsedItem item)
        {
            if (!EnsureLoaded()) return null;
            BaseInfo b = Lookup(item.Base);
            if (b != null) return b;
            if (item.Rarity == "Magic" || !item.BaseKnown)
                foreach (string name in baseNamesByLength)
                    if (name.Length >= 3 && item.Name.IndexOf(name, StringComparison.OrdinalIgnoreCase) >= 0) return Lookup(name);
            return null;
        }

        static BaseInfo Lookup(string name)
        {
            BaseInfo b; string en;
            if (bases.TryGetValue(name, out b)) return b;
            if (twToEn.TryGetValue(name, out en) && bases.TryGetValue(en, out b)) return b;
            return null;
        }

        public static IEnumerable<long> AllHashes() { EnsureLoaded(); return byHash.Keys; }
        public static List<ModRow> ByHash(long hash) { List<ModRow> l; return byHash.TryGetValue(hash, out l) ? l : null; }
        public static List<ModRow> Group(string group, bool craft)
        {
            List<ModRow> l;
            return (craft ? craftGroups : natGroups).TryGetValue(group, out l) ? l : null;
        }
    }

    public static class TierInfer
    {
        static readonly Regex HashRe = new Regex(@"\.stat_(\d+)$");

        static int Weight(ModRow r, HashSet<string> tags)
        {
            for (int i = 0; i < r.WKeys.Length && i < r.WVals.Length; i++)
                if (tags.Contains(r.WKeys[i])) return r.WVals[i];
            return 0;
        }

        static bool ValuesFit(ModRow r, List<double> v)
        {
            if (v.Count != r.Min.Length || v.Count == 0) return false;
            for (int i = 0; i < v.Count; i++)
                if (v[i] < r.Min[i] - 1e-9 || v[i] > r.Max[i] + 1e-9) return false;
            return true;
        }

        /// <summary>同一詞綴群組在這個基底上的階級（T1 = 等級最高）；key = 詞綴 id。</summary>
        static Dictionary<string, int> TierMap(string group, bool craft, HashSet<string> tags, string baseType)
        {
            var rows = new List<ModRow>();
            var seen = new HashSet<string>();
            List<ModRow> all = AffixData.Group(group, craft);
            if (all != null)
                foreach (ModRow r in all)
                {
                    bool ok = craft ? Array.IndexOf(r.Types, baseType) >= 0 : Weight(r, tags) > 0;
                    string key = r.Id + "|" + r.Level + "|" + (r.Min.Length > 0 ? r.Min[0] : 0);
                    if (ok && seen.Add(key)) rows.Add(r);
                }
            rows.Sort(delegate (ModRow a, ModRow b)
            {
                int c = b.Level.CompareTo(a.Level);
                return c != 0 ? c : (b.Max.Length > 0 ? b.Max[0] : 0).CompareTo(a.Max.Length > 0 ? a.Max[0] : 0);
            });
            var map = new Dictionary<string, int>();
            for (int i = 0; i < rows.Count; i++)
                map[rows[i].Id + "|" + rows[i].Level + "|" + (rows[i].Min.Length > 0 ? rows[i].Min[0] : 0)] = i + 1;
            return map;
        }

        public static string InflKey(string name)
        {
            if (Regex.IsMatch(name, "Shaper|塑界", RegexOptions.IgnoreCase)) return "shaper";
            if (Regex.IsMatch(name, "Elder|尊師|尊师", RegexOptions.IgnoreCase)) return "elder";
            if (Regex.IsMatch(name, "Crusader|聖戰|圣战", RegexOptions.IgnoreCase)) return "crusader";
            if (Regex.IsMatch(name, "Hunter|獵人|猎人", RegexOptions.IgnoreCase)) return "basilisk";
            if (Regex.IsMatch(name, "Redeemer|救贖|救赎", RegexOptions.IgnoreCase)) return "eyrie";
            if (Regex.IsMatch(name, "Warlord|督軍|督军", RegexOptions.IgnoreCase)) return "adjudicator";
            return "";
        }

        /// <summary>
        /// 對一條詞綴推算階級。只在能「唯一確認」時才設定 Tier；其餘一律標成待確認，不猜。
        /// 進階複製（Ctrl+Alt+C）標頭已有階級者不覆寫。
        /// </summary>
        public static void Apply(ParsedItem item, Mod mod, StatEntry stat)
        {
            mod.Pending = "";
            if (mod.Kind != "explicit" && mod.Kind != "fractured" && mod.Kind != "crafted") return;
            if (item.Rarity == "Unique" || item.Rarity == "Normal") return;
            if (mod.Tier > 0 && mod.TierSource == "header") return;
            if (stat == null) { mod.Pending = "詞庫無對應"; return; }
            Match hm = HashRe.Match(stat.Id);
            if (!hm.Success) { mod.Pending = "無法對應詞綴編號"; return; }
            if (!AffixData.EnsureLoaded()) { mod.Pending = "階級資料載入失敗"; return; }
            BaseInfo b = AffixData.FindBase(item);
            if (b == null) { mod.Pending = "基底未收錄"; return; }
            List<ModRow> rows = AffixData.ByHash(long.Parse(hm.Groups[1].Value));
            if (rows == null) { mod.Pending = "階級資料未收錄此詞綴"; return; }
            bool craft = mod.Kind == "crafted";
            int ilvl = item.ItemLevel;

            var tiers = new SortedDictionary<int, bool>();   // 候選階級
            var maps = new Dictionary<string, Dictionary<string, int>>();
            int natural = 0, influence = 0;
            foreach (ModRow r in rows)
            {
                if (r.Craft != craft) continue;
                if (ilvl > 0 && r.Level > ilvl) continue;
                if (mod.Slot == "prefix" && r.Slot != 'P') continue;
                if (mod.Slot == "suffix" && r.Slot != 'S') continue;
                if (!ValuesFit(r, mod.Values)) continue;
                bool spawn = craft ? Array.IndexOf(r.Types, b.Type) >= 0 : Weight(r, b.Tags) > 0;
                if (!spawn)
                {
                    if (craft || mod.Kind == "crafted") continue;
                    // 勢力詞綴：基底標籤加上該勢力標籤後才會生成
                    bool infl = false;
                    foreach (string name in item.Influences)
                    {
                        string k = InflKey(name), tag;
                        if (k.Length > 0 && b.Infl.TryGetValue(k, out tag))
                        {
                            var t2 = new HashSet<string>(b.Tags); t2.Add(tag);
                            if (Weight(r, t2) > 0) infl = true;
                        }
                    }
                    if (infl) influence++;
                    continue;
                }
                string mk = r.Group;
                Dictionary<string, int> map;
                if (!maps.TryGetValue(mk, out map)) { map = TierMap(r.Group, craft, b.Tags, b.Type); maps[mk] = map; }
                int tier;
                if (map.TryGetValue(r.Id + "|" + r.Level + "|" + (r.Min.Length > 0 ? r.Min[0] : 0), out tier)) { tiers[tier] = true; natural++; }
            }
            if (natural == 0 && influence > 0 && !craft) { mod.Influence = true; mod.TierSource = "data"; return; }
            if (natural > 0 && influence > 0) { mod.Pending = "自然詞綴或勢力詞綴，無法分辨"; return; }
            if (natural == 0) { mod.Pending = "數值不在已收錄範圍（物等、特殊來源或資料不足）"; return; }
            if (tiers.Count == 1)
            {
                foreach (int t in tiers.Keys) mod.Tier = t;
                mod.TierSource = "data";
                return;
            }
            var list = new List<string>();
            foreach (int t in tiers.Keys) list.Add("T" + t);
            mod.Pending = "同一數值可能是 " + string.Join("／", list.ToArray());
        }
    }
}
