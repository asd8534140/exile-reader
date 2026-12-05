using System;
using System.Collections.Generic;
using PoePet;

static class T
{
    static int fail, pass;
    static void Ok(bool c, string name) { if (c) pass++; else { fail++; Console.WriteLine("FAIL: " + name); } }
    static void Eq(object a, object b, string name) { Ok(Equals(a, b), name + " (got '" + a + "', want '" + b + "')"); }

    const string AdvEn =
"Item Class: Rings\nRarity: Rare\nDoom Whorl\nAmethyst Ring\n--------\nRequirements:\nLevel: 49\n--------\nItem Level: 84\n--------\n" +
"{ Implicit Modifier — Resistance }\n+24(17-30)% to Chaos Resistance (implicit)\n--------\n" +
"{ Prefix Modifier \"Hale\" (Tier: 1) — Life }\n+97(90-100) to maximum Life\n" +
"{ Prefix Modifier \"Glimmering\" (Tier: 6) — Mana }\n+30(28-32) to maximum Mana\n" +
"{ Master Crafted Suffix Modifier \"of Craft\" (Rank: 3) — Resistance }\n+35% to Fire Resistance (crafted)\n" +
"{ Fractured Suffix Modifier \"of the Whelpling\" (Tier: 4) — Cold Resistance }\n+30(30-35)% to Cold Resistance (fractured)\n" +
"{ Suffix Modifier \"of the Crusader\" (Tier: 1) — Lightning Resistance }\n+40(36-40)% to Lightning Resistance\n" +
"--------\nCrusader Item\n--------\nCorrupted";

    const string PlainTw =
"物品種類: 戒指\n稀有度: 稀有\n末日螺旋\n紫晶戒指\n--------\n需求:\n等級: 49\n--------\n物品等級: 84\n--------\n" +
"+24% 混沌抗性 (固定)\n--------\n" +
"+97 最大生命\n+35% 火焰抗性 (工藝)\n+30% 冰冷抗性 (破裂)\n+40% 閃電抗性\n--------\n已腐化";

    const string WeaponEn =
"Item Class: Two Hand Swords\nRarity: Rare\nBeast Edge\nReaver Sword\n--------\nTwo Handed Sword\nQuality: +20% (augmented)\nPhysical Damage: 120-250 (augmented)\nCritical Strike Chance: 5.00%\nAttacks per Second: 1.30\n--------\nRequirements:\nLevel: 60\n--------\nSockets: R-R-G-B-B-B\n--------\nItem Level: 86\n--------\n" +
"Adds 10 to 20 Fire Damage\n+30% to Global Critical Strike Multiplier\n--------\nNote: ~price 5 divine";

    const string StatsJson = "{\"result\":[{\"id\":\"explicit\",\"label\":\"Explicit\",\"entries\":[" +
"{\"id\":\"explicit.stat_3299347043\",\"text\":\"+# to maximum Life\",\"type\":\"explicit\"}," +
"{\"id\":\"explicit.stat_3372524247\",\"text\":\"+#% to Fire Resistance\",\"type\":\"explicit\"}," +
"{\"id\":\"explicit.stat_1671376347\",\"text\":\"+#% to Lightning Resistance\",\"type\":\"explicit\"}," +
"{\"id\":\"explicit.stat_1050105434\",\"text\":\"+# to maximum Mana\",\"type\":\"explicit\"}," +
"{\"id\":\"explicit.stat_321077055\",\"text\":\"Adds # to # Fire Damage (Local)\",\"type\":\"explicit\"}," +
"{\"id\":\"explicit.stat_1\",\"text\":\"Adds # to # Fire Damage\",\"type\":\"explicit\"}," +
"{\"id\":\"explicit.stat_3556824919\",\"text\":\"+#% to Global Critical Strike Multiplier\",\"type\":\"explicit\"}]}," +
"{\"id\":\"implicit\",\"label\":\"Implicit\",\"entries\":[{\"id\":\"implicit.stat_2923486259\",\"text\":\"+#% to Chaos Resistance\",\"type\":\"implicit\"}]}," +
"{\"id\":\"crafted\",\"label\":\"Crafted\",\"entries\":[{\"id\":\"crafted.stat_3372524247\",\"text\":\"+#% to Fire Resistance\",\"type\":\"crafted\"}]}," +
"{\"id\":\"fractured\",\"label\":\"Fractured\",\"entries\":[{\"id\":\"fractured.stat_4220027924\",\"text\":\"+#% to Cold Resistance\",\"type\":\"fractured\"}]}]}";

    static void Main()
    {
        // ---- 進階複製（英文）----
        ParsedItem a = ItemParser.Parse(AdvEn);
        Ok(a != null, "adv parsed");
        Eq(a.Rarity, "Rare", "rarity"); Eq(a.Name, "Doom Whorl", "name"); Eq(a.Base, "Amethyst Ring", "base");
        Eq(a.ItemLevel, 84, "ilvl"); Eq(a.ItemClass, "Rings", "class");
        Ok(a.HasAdvanced, "advanced flag"); Ok(a.Corrupted, "corrupted"); Ok(a.Influences.Contains("Crusader"), "influence flag");
        Eq(a.Mods.Count, 6, "mod count (no name/base/props as mods)");
        Eq(a.Mods[0].Kind, "implicit", "implicit kind"); Eq(a.Mods[0].Text, "+24% to Chaos Resistance", "hint stripped");
        Eq(a.Mods[1].Tier, 1, "life tier"); Eq(a.Mods[1].Slot, "prefix", "life slot"); Eq(a.Mods[1].Text, "+97 to maximum Life", "range hint removed");
        Eq(a.Mods[1].Values[0], 97.0, "value");
        Eq(a.Mods[3].Kind, "crafted", "crafted kind"); Eq(a.Mods[3].Rank, 3, "crafted rank");
        Eq(a.Mods[4].Kind, "fractured", "fractured kind"); Eq(a.Mods[4].Tier, 4, "fractured tier");
        Ok(a.Mods[5].Influence, "influence mod by name");
        // 自動勾選規則（高 T = T1~T2）
        Ok(AutoRules.ShouldCheck(a.Mods[1], 2), "T1 natural -> checked");
        Ok(!AutoRules.ShouldCheck(a.Mods[2], 2), "T6 natural -> not checked");
        Ok(AutoRules.ShouldCheck(a.Mods[3], 2), "crafted -> checked");
        Ok(AutoRules.ShouldCheck(a.Mods[4], 2), "fractured T4 -> checked");
        Ok(AutoRules.ShouldCheck(a.Mods[5], 2), "influence -> checked");
        Ok(!AutoRules.ShouldCheck(a.Mods[0], 2), "implicit -> not checked");

        // ---- 一般 Ctrl+C（台服中文）----
        ParsedItem b = ItemParser.Parse(PlainTw);
        Ok(b != null && b.IsCjk, "tw parsed");
        Eq(b.Rarity, "Rare", "tw rarity"); Eq(b.Name, "末日螺旋", "tw name"); Eq(b.Base, "紫晶戒指", "tw base"); Eq(b.ItemLevel, 84, "tw ilvl");
        Eq(b.Mods.Count, 5, "tw mod count"); Ok(!b.HasAdvanced, "tw plain");
        Eq(b.Mods[0].Kind, "implicit", "tw implicit"); Eq(b.Mods[2].Kind, "crafted", "tw crafted"); Eq(b.Mods[3].Kind, "fractured", "tw fractured");
        Ok(b.Corrupted, "tw corrupted");
        Ok(!AutoRules.ShouldCheck(b.Mods[1], 2), "plain natural unknown tier -> not checked");
        Ok(AutoRules.ShouldCheck(b.Mods[3], 2), "plain fractured -> checked");
        Ok(AutoRules.ShouldCheck(b.Mods[2], 2), "plain crafted -> checked");

        // ---- 武器：屬性段不能被當成詞綴；本地詞綴；插槽；備註 ----
        ParsedItem w = ItemParser.Parse(WeaponEn);
        Eq(w.Mods.Count, 2, "weapon mods only");
        Ok(w.LocalProps, "local props"); Eq(w.Sockets, "R-R-G-B-B-B", "sockets");
        Eq(w.Mods[0].Values.Count, 2, "two-number mod");

        // ---- 詞庫對照 ----
        StatDb db = StatDb.Parse(StatsJson);
        Eq(db.Count, 10, "stat count");
        StatEntry e = db.Find(a.Mods[1], false); Ok(e != null && e.Id == "explicit.stat_3299347043", "life -> id");
        e = db.Find(a.Mods[0], false); Ok(e != null && e.Id == "implicit.stat_2923486259", "implicit lookup");
        e = db.Find(a.Mods[3], false); Ok(e != null && e.Id == "crafted.stat_3372524247", "crafted lookup");
        e = db.Find(a.Mods[4], false); Ok(e != null && e.Id == "fractured.stat_4220027924", "fractured lookup");
        e = db.Find(w.Mods[0], true); Ok(e != null && e.Id == "explicit.stat_321077055", "local variant preferred on weapon");
        e = db.Find(w.Mods[0], false); Ok(e != null && e.Id == "explicit.stat_1", "non-local on jewellery");

        // ---- 查詢組裝 ----
        var st = new Settings(); st.HighTier = 2; st.RelaxPercent = 10;
        List<FilterRow> rows = TradeClient.BuildRows(a, db, st);
        int checkedCount = 0; foreach (FilterRow r in rows) if (r.Checked) checkedCount++;
        Eq(checkedCount, 4, "checked rows (T1 life, crafted, fractured, influence)");
        Eq(rows[1].Min, "87", "min relaxed 10% (97 -> 87)");
        var body = TradeClient.BuildQuery(a, rows, true);
        string json = new System.Web.Script.Serialization.JavaScriptSerializer().Serialize(body);
        Ok(json.Contains("\"type\":\"Amethyst Ring\""), "type in query");
        Ok(json.Contains("explicit.stat_3299347043") && !json.Contains("explicit.stat_1050105434"), "only checked filters");
        Ok(json.Contains("\"ilvl\""), "ilvl filter");

        // ---- 非裝備文字 ----
        Ok(ItemParser.Parse("hello world") == null, "garbage ignored");
        Ok(!ItemParser.LooksLikeItem("Rarity"), "not item");
        ParsedItem gem = ItemParser.Parse("Item Class: Skill Gems\nRarity: Gem\nFireball\n--------\nLevel: 20\n");
        Ok(gem != null && !gem.IsGear, "gem not gear");

        Console.WriteLine("pass=" + pass + " fail=" + fail);
        Environment.Exit(fail == 0 ? 0 : 1);
    }
}
