// POE1 物品文字解析：參考 Awakened PoE Trade 的「以 -------- 分段」邏輯。
// 注意：為了相容 Windows 內建的 csc.exe（C# 5），這裡不使用 ?. / $"" / => 成員。
using System;
using System.Collections.Generic;
using System.Globalization;
using System.Text;
using System.Text.RegularExpressions;

namespace PoePet
{
    public class Mod
    {
        public string Raw = "";
        public string Text = "";          // 去除標記與範圍提示後的詞綴文字
        public string Kind = "explicit";  // explicit / implicit / crafted / fractured / enchant / veiled
        public string Slot = "";          // prefix / suffix / ""
        public string Name = "";          // 詞綴名（進階複製才有）
        public int Tier;                  // 0 = 未知
        public int Rank;                  // 工藝詞綴的 Rank（語意未確認，不用於自動勾選）
        public string TierSource = "";    // header = 進階複製標頭；data = 由詞綴資料庫反推；空 = 未知
        public string Pending = "";       // 非空 = 待確認（原因／候選階級）
        public bool Influence;            // 勢力 / 古神(Eldritch) 詞綴
        public List<double> Values = new List<double>();

        public string Tag()
        {
            var parts = new List<string>();
            if (Tier > 0) parts.Add("T" + Tier + (TierSource == "data" ? "·推算" : ""));
            else if (Pending.Length > 0 && (Kind == "explicit" || Kind == "fractured" || Kind == "crafted")) parts.Add("階級待確認");
            switch (Kind)
            {
                case "fractured": parts.Add("破裂"); break;
                case "crafted": parts.Add("工藝"); break;
                case "implicit": parts.Add("固有"); break;
                case "enchant": parts.Add("附魔"); break;
                case "veiled": parts.Add("隱匿"); break;
            }
            if (Influence) parts.Add("勢力");
            if (Slot == "prefix") parts.Add("前綴");
            else if (Slot == "suffix") parts.Add("後綴");
            return parts.Count == 0 ? "" : "[" + string.Join("·", parts.ToArray()) + "]";
        }
    }

    public class ParsedItem
    {
        public string ItemClass = "";
        public string Rarity = "";        // Normal / Magic / Rare / Unique / Other
        public string Name = "";
        public string Base = "";
        public bool BaseKnown;            // 魔法裝備的基底無法從名稱可靠拆出
        public int ItemLevel;
        public string Sockets = "";
        public bool Corrupted, Mirrored, Unidentified;
        public List<string> Influences = new List<string>();
        public bool HasAdvanced;          // Ctrl+Alt+C 進階複製（有 { } 詞綴標頭，含階級）
        public bool IsCjk;
        public bool LocalProps;           // 武器／防具（局部詞綴）
        public List<Mod> Mods = new List<Mod>();

        public bool IsGear { get { return ItemLevel > 0 && (Rarity == "Normal" || Rarity == "Magic" || Rarity == "Rare" || Rarity == "Unique"); } }
    }

    public static class ItemParser
    {
        static readonly Regex Sep = new Regex(@"^\s*-{4,}\s*$");
        static readonly Regex RarityLine = new Regex(@"^\s*(?:Rarity|稀有度|稀有性)\s*[:：]\s*(.+?)\s*$", RegexOptions.IgnoreCase);
        static readonly Regex ClassLine = new Regex(@"^\s*(?:Item Class|物品種類|物品類別|物品类别)\s*[:：]\s*(.+?)\s*$", RegexOptions.IgnoreCase);
        static readonly Regex IlvlLine = new Regex(@"^\s*(?:Item Level|物品等級|物品等级)\s*[:：]\s*(\d+)", RegexOptions.IgnoreCase);
        static readonly Regex SocketLine = new Regex(@"^\s*(?:Sockets|插槽|洞)\s*[:：]\s*(.+?)\s*$", RegexOptions.IgnoreCase);
        static readonly Regex MarkerEnd = new Regex(@"\s*\((implicit|explicit|crafted|fractured|enchant|veiled|固定|固有|隱含|顯性|工藝|破裂|附魔|隱匿)\)\s*$", RegexOptions.IgnoreCase);
        static readonly Regex RangeHint = new Regex(@"\(\s*-?\d+(?:\.\d+)?\s*-\s*-?\d+(?:\.\d+)?\s*\)");
        static readonly Regex Unscalable = new Regex(@"\s*[—–-]+\s*(?:Unscalable Value|不可縮放的數值|無法縮放的數值)\s*$", RegexOptions.IgnoreCase);
        static readonly Regex NumberRe = new Regex(@"-?\d+(?:\.\d+)?");
        static readonly Regex HeaderTier = new Regex(@"\(\s*(?:Tier|階級|阶级|階層|階數)\s*[:：]\s*(\d+)\s*\)", RegexOptions.IgnoreCase);
        static readonly Regex HeaderRank = new Regex(@"\(\s*(?:Rank|等級|等级|階)\s*[:：]\s*(\d+)\s*\)", RegexOptions.IgnoreCase);
        static readonly Regex HeaderName = new Regex("[\"“「]([^\"”」]+)[\"”」]");
        static readonly Regex InfluenceWord = new Regex(
            @"Shaper|Elder|Crusader|Hunter|Redeemer|Warlord|Exarch|Eater of Worlds|塑界|尊師|尊师|聖戰|圣战|獵人|猎人|救贖|救赎|督軍|督军|煉獄|炼狱|吞噬|焚燒|焚烧|淨世|净世",
            RegexOptions.IgnoreCase);
        static readonly Regex FlagCorrupted = new Regex(@"^(?:Corrupted|已腐化|已汙染|已污染)$", RegexOptions.IgnoreCase);
        static readonly Regex FlagMirrored = new Regex(@"^(?:Mirrored|已鏡像|已镜像)$", RegexOptions.IgnoreCase);
        static readonly Regex FlagUnid = new Regex(@"^(?:Unidentified|未鑑定|未鉴定)$", RegexOptions.IgnoreCase);
        static readonly Regex FlagInfluence = new Regex(
            @"^(Shaper|Elder|Crusader|Hunter|Redeemer|Warlord|Searing Exarch|Eater of Worlds|塑界者?|尊師|尊师|聖戰者?|圣战者?|獵人|猎人|救贖者?|救赎者?|督軍|督军|焚燒者?|吞噬者?)\s*(?:Item|物品)$", RegexOptions.IgnoreCase);
        static readonly Regex FlagOther = new Regex(
            @"^(?:Split|Synthesised Item|Synthesized Item|Fractured Item|Unmodifiable|已分裂|追憶物品|追忆物品|破裂物品|無法修改|无法修改|Foulborn Item|穢生物品|秽生物品)$", RegexOptions.IgnoreCase);
        static readonly Regex Instruction = new Regex(
            @"^(?:Place into|Right click|Shift click|Can be used|Travel to|Note\s*:|Right-click|放入|右鍵|右键|按住|可用|備註|备注)", RegexOptions.IgnoreCase);
        static readonly Regex LocalPropKey = new Regex(
            @"^(?:Armour|Evasion Rating|Energy Shield|Ward|Physical Damage|Elemental Damage|Chaos Damage|Critical Strike Chance|Attacks per Second|Weapon Range|Block|護甲|闪避值|閃避值|能量護盾|能量护盾|物理傷害|物理伤害|元素傷害|混沌傷害|暴擊率|暴击率|每秒攻擊次數|每秒攻击次数|武器範圍|格擋率|格挡率)\s*[:：]", RegexOptions.IgnoreCase);

        /// <summary>快速預檢：一般文字、網址、空白、非 POE 內容都在這裡就被安靜擋掉（不解析、不查價）。</summary>
        public static bool LooksLikeItem(string text)
        {
            if (string.IsNullOrWhiteSpace(text) || text.Length < 30 || text.Length > 20000) return false;
            if (text.IndexOf("--------", StringComparison.Ordinal) < 0) return false;
            string trimmed = text.TrimStart();
            // POE 複製文字必以「物品種類」或「稀有度」開頭
            if (!Regex.IsMatch(trimmed, @"^(?:Item Class|物品種類|物品類別|物品类别|Rarity|稀有度|稀有性)\s*[:：]", RegexOptions.IgnoreCase)) return false;
            string head = trimmed.Length > 600 ? trimmed.Substring(0, 600) : trimmed;
            return Regex.IsMatch(head, @"^\s*(?:Rarity|稀有度|稀有性)\s*[:：]\s*\S", RegexOptions.IgnoreCase | RegexOptions.Multiline);
        }

        // 不是詞綴的行：需求、屬性、插槽、物品等級、敘述句（傳奇故事文字／說明）
        static readonly Regex NonModLine = new Regex(
            @"^(?:Requirements?|需求)\s*[:：]?$|^(?:Level|等級|等级|Str|Dex|Int|力量|敏捷|智慧|智力)\s*[:：]\s*\d+|^(?:Item Level|物品等級|物品等级)\s*[:：]|^(?:Sockets|插槽|洞)\s*[:：]|^(?:Quality|品質|品质)\s*[:：]|^(?:Stack Size|堆疊數量)\s*[:：]",
            RegexOptions.IgnoreCase);

        static bool IsProse(string line)
        {
            if (Regex.IsMatch(line, @"[，。；！？、]")) return true;                       // 中文敘述
            if (Regex.IsMatch(line, @"[.!?][""”']?$") && line.Split(' ').Length >= 4) return true;   // 英文整句
            if (Regex.IsMatch(line, @"^[""“「『].*[""”」』]$")) return true;               // 引言
            return false;
        }

        static List<List<string>> Segments(string text)
        {
            var result = new List<List<string>>();
            var cur = new List<string>();
            foreach (string raw in text.Replace("\r\n", "\n").Replace('\r', '\n').Split('\n'))
            {
                if (Sep.IsMatch(raw))
                {
                    result.Add(cur);
                    cur = new List<string>();
                    continue;
                }
                string line = raw.Trim();
                if (line.Length > 0) cur.Add(line);
            }
            result.Add(cur);
            result.RemoveAll(delegate (List<string> s) { return s.Count == 0; });
            return result;
        }

        public static string MapRarity(string v)
        {
            v = v.Trim();
            if (Regex.IsMatch(v, "^(Normal|普通|一般|白裝)$", RegexOptions.IgnoreCase)) return "Normal";
            if (Regex.IsMatch(v, "^(Magic|魔法)$", RegexOptions.IgnoreCase)) return "Magic";
            if (Regex.IsMatch(v, "^(Rare|稀有)$", RegexOptions.IgnoreCase)) return "Rare";
            if (Regex.IsMatch(v, "^(Unique|傳奇|传奇)$", RegexOptions.IgnoreCase)) return "Unique";
            return "Other";
        }

        public static ParsedItem Parse(string text)
        {
            if (!LooksLikeItem(text)) return null;
            var segs = Segments(text);
            if (segs.Count == 0) return null;
            var item = new ParsedItem();
            item.IsCjk = Regex.IsMatch(text, @"[一-鿿]");

            // ---- 第 1 段：物品種類 / 稀有度 / 名稱 / 基底 ----
            var names = new List<string>();
            foreach (string line in segs[0])
            {
                Match m = ClassLine.Match(line);
                if (m.Success) { item.ItemClass = m.Groups[1].Value; continue; }
                m = RarityLine.Match(line);
                if (m.Success) { item.Rarity = MapRarity(m.Groups[1].Value); continue; }
                names.Add(line);
            }
            if (item.Rarity.Length == 0) return null;
            if (item.Rarity == "Rare" || item.Rarity == "Unique")
            {
                if (names.Count >= 2) { item.Name = names[0]; item.Base = names[1]; item.BaseKnown = true; }
                else if (names.Count == 1) { item.Name = names[0]; item.Base = names[0]; item.BaseKnown = true; item.Unidentified = true; }
            }
            else if (item.Rarity == "Normal")
            {
                if (names.Count > 0) { item.Name = names[0]; item.Base = names[0]; item.BaseKnown = true; }
            }
            else
            {
                if (names.Count > 0) { item.Name = names[0]; item.Base = names[names.Count - 1]; item.BaseKnown = item.Rarity != "Magic"; }
            }

            // ---- 其餘分段：先找到「物品等級」那一段，之後才是詞綴區 ----
            int ilvlIndex = -1;
            for (int i = 1; i < segs.Count; i++)
            {
                foreach (string line in segs[i])
                {
                    Match m = IlvlLine.Match(line);
                    if (m.Success) { item.ItemLevel = int.Parse(m.Groups[1].Value, CultureInfo.InvariantCulture); ilvlIndex = i; }
                    m = SocketLine.Match(line);
                    if (m.Success) item.Sockets = m.Groups[1].Value;
                    if (LocalPropKey.IsMatch(line)) item.LocalProps = true;
                }
                if (ilvlIndex >= 0) break;
            }
            // 物品等級可能與插槽同段，插槽也可能在等級之後；全篇掃一次插槽與局部屬性
            for (int i = 1; i < segs.Count; i++)
            {
                foreach (string line in segs[i])
                {
                    Match m = SocketLine.Match(line);
                    if (m.Success && item.Sockets.Length == 0) item.Sockets = m.Groups[1].Value;
                    if (i <= (ilvlIndex < 0 ? 0 : ilvlIndex) && LocalPropKey.IsMatch(line)) item.LocalProps = true;
                }
            }
            if (ilvlIndex < 0) return item;   // 沒有物品等級：寶石／通貨／地圖碎片等，不拆詞綴

            for (int i = ilvlIndex + 1; i < segs.Count; i++)
            {
                var lines = new List<string>();
                foreach (string line in segs[i])
                {
                    if (FlagCorrupted.IsMatch(line)) { item.Corrupted = true; continue; }
                    if (FlagMirrored.IsMatch(line)) { item.Mirrored = true; continue; }
                    if (FlagUnid.IsMatch(line)) { item.Unidentified = true; continue; }
                    Match fm = FlagInfluence.Match(line);
                    if (fm.Success) { item.Influences.Add(fm.Groups[1].Value); continue; }
                    if (FlagOther.IsMatch(line)) continue;
                    if (NonModLine.IsMatch(line) || LocalPropKey.IsMatch(line)) continue;
                    lines.Add(line);
                }
                if (lines.Count == 0) continue;
                if (Instruction.IsMatch(lines[0])) continue;

                bool advanced = lines[0].StartsWith("{");
                if (advanced)
                {
                    item.HasAdvanced = true;
                    ParseAdvanced(lines, item);
                    continue;
                }
                bool anyMarker = false, anyDigit = false;
                foreach (string l in lines)
                {
                    if (MarkerEnd.IsMatch(l)) anyMarker = true;
                    if (Regex.IsMatch(l, @"\d")) anyDigit = true;
                }
                // 傳奇物品最後一段若沒有數字也沒有標記，是風味文字
                if (item.Rarity == "Unique" && !anyMarker && !anyDigit) continue;
                if (item.HasAdvanced) continue;  // 進階模式下，無標頭的段落不是詞綴

                foreach (string l in lines)
                {
                    if (!l.StartsWith("{") && IsProse(l) && !MarkerEnd.IsMatch(l)) continue;   // 故事／說明文字不是詞綴
                    Mod mod = BuildMod(l, "explicit", null);
                    if (mod == null) continue;
                    item.Mods.Add(mod);
                }
            }
            return item;
        }

        static void ParseAdvanced(List<string> lines, ParsedItem item)
        {
            string header = null;
            foreach (string l in lines)
            {
                if (l.StartsWith("{"))
                {
                    header = l;
                    continue;
                }
                Mod mod = BuildMod(l, null, header);
                if (mod != null) item.Mods.Add(mod);
            }
        }

        static string KindFromMarker(string m)
        {
            m = m.ToLowerInvariant();
            switch (m)
            {
                case "implicit": case "固定": case "固有": case "隱含": return "implicit";
                case "crafted": case "工藝": return "crafted";
                case "fractured": case "破裂": return "fractured";
                case "enchant": case "附魔": return "enchant";
                case "veiled": case "隱匿": return "veiled";
                default: return "explicit";
            }
        }

        static Mod BuildMod(string line, string defaultKind, string header)
        {
            var mod = new Mod();
            mod.Raw = line;
            string t = line.Replace('−', '-').Replace('–', '-');
            Match mk = MarkerEnd.Match(t);
            string kind = defaultKind;
            if (mk.Success)
            {
                kind = KindFromMarker(mk.Groups[1].Value);
                t = t.Substring(0, mk.Index);
            }
            if (header != null)
            {
                string h = header;
                if (kind == null || kind == "explicit")
                {
                    if (Regex.IsMatch(h, @"Fractured|破裂", RegexOptions.IgnoreCase)) kind = "fractured";
                    else if (Regex.IsMatch(h, @"Crafted|Craft|工藝|工匠|大師", RegexOptions.IgnoreCase)) kind = "crafted";
                    else if (Regex.IsMatch(h, @"Implicit|隱含|固有|固定", RegexOptions.IgnoreCase)) kind = "implicit";
                    else if (Regex.IsMatch(h, @"Enchant|附魔", RegexOptions.IgnoreCase)) kind = "enchant";
                    else if (Regex.IsMatch(h, @"Veiled|隱匿", RegexOptions.IgnoreCase)) kind = "veiled";
                }
                if (Regex.IsMatch(h, @"Prefix|前綴|前缀", RegexOptions.IgnoreCase)) mod.Slot = "prefix";
                else if (Regex.IsMatch(h, @"Suffix|後綴|后缀", RegexOptions.IgnoreCase)) mod.Slot = "suffix";
                Match mt = HeaderTier.Match(h);
                if (mt.Success) { mod.Tier = int.Parse(mt.Groups[1].Value, CultureInfo.InvariantCulture); mod.TierSource = "header"; }
                Match mr = HeaderRank.Match(h);
                if (mr.Success && !mt.Success) mod.Rank = int.Parse(mr.Groups[1].Value, CultureInfo.InvariantCulture);
                Match mn = HeaderName.Match(h);
                if (mn.Success) mod.Name = mn.Groups[1].Value;
                if (InfluenceWord.IsMatch(mod.Name.Length > 0 ? mod.Name : "") || Regex.IsMatch(h, @"Exarch|Eater of Worlds|Eldritch|焚燒|吞噬|古神", RegexOptions.IgnoreCase) ||
                    Regex.IsMatch(h, @"(?:Shaper|Elder|Crusader|Hunter|Redeemer|Warlord|塑界|尊師|聖戰|獵人|救贖|督軍)", RegexOptions.IgnoreCase))
                    mod.Influence = true;
            }
            mod.Kind = kind == null ? "explicit" : kind;
            t = Unscalable.Replace(t, "");
            t = RangeHint.Replace(t, "");
            t = Regex.Replace(t, @"\s+", " ").Trim();
            if (t.Length == 0) return null;
            mod.Text = t;
            foreach (Match nm in NumberRe.Matches(t))
            {
                double v;
                if (double.TryParse(nm.Value, NumberStyles.Float, CultureInfo.InvariantCulture, out v)) mod.Values.Add(v);
            }
            return mod;
        }
    }

    public static class AutoRules
    {
        /// <summary>
        /// 自動勾選規則（嚴格）：
        /// 1. 破裂詞綴、勢力詞綴（含古神）一律勾選；
        /// 2. 原生詞綴：階級「已確認」且 ≤ highTier 才勾（進階複製標頭，或由資料庫唯一反推）；
        /// 3. 工藝詞綴：同上，階級已確認且 ≤ highTier 才勾；階級未知或待確認一律不勾；
        /// 4. 待確認、低階、固有、附魔、隱匿一律不勾。
        /// </summary>
        public static bool ShouldCheck(Mod m, int highTier)
        {
            if (m.Kind == "fractured") return true;
            if (m.Influence && m.Kind != "implicit" && m.Kind != "enchant") return true;
            if (m.Pending.Length > 0) return false;
            if (m.Kind == "explicit" || m.Kind == "crafted") return m.Tier > 0 && m.Tier <= highTier;
            return false;
        }
    }
}
