package tw.poepocket.reader;

/** 幫我找: sentences → item / realm / pseudo conditions / trade body; AI JSON limited to known ids. */
final class TradeFinderCheck {
    public static void main(String[] args) throws Exception {
        Poedb.installAliases(new java.io.FileInputStream(args[1]));
        TradeFinder.Items items = TradeFinder.Items.load(new java.io.FileInputStream(args[0]));
        expect(items.byName.size() > 800, "uniques loaded " + items.byName.size());

        TradeFinder.Plan mb = TradeFinder.parse("幫我查魔血國際服多少", items);
        expect(mb.priceOnly() && "intl".equals(mb.realm) && mb.unique.ref.equals("Mageblood") && mb.unique.baseName.equals("重革腰帶"), "魔血 國際服");
        expect(TradeFinder.priceText(mb).equals("物品種類: 腰帶\n稀有度: 傳奇\n魔血\n重革腰帶\n--------\n物品等級: 84\n"), TradeFinder.priceText(mb));
        System.out.println("  ok  幫我查魔血國際服多少 → 查價 魔血（Mageblood，重革腰帶）· 國際服");

        TradeFinder.Plan ring = TradeFinder.parse("找 血量100以上 混抗30 總抗性80左右的混抗戒", items);
        expect(!ring.priceOnly() && ring.unique == null && "accessory.ring".equals(ring.category), "ring category");
        expect(ring.conditions.size() == 3, "3 conditions " + TradeFinder.describe(ring, "tw"));
        java.util.Map<String, TradeFinder.Condition> by = new java.util.HashMap<>();
        for (TradeFinder.Condition c : ring.conditions) by.put(c.id, c);
        expect(by.get("pseudo.pseudo_total_life").min == 100 && by.get("pseudo.pseudo_total_life").max == null, "life ≥ 100");
        expect(by.get("pseudo.pseudo_total_chaos_resistance").min == 30, "chaos ≥ 30");
        expect(by.get("pseudo.pseudo_total_resistance").min == 72 && by.get("pseudo.pseudo_total_resistance").max == 88, "total 72–88");
        org.json.JSONObject body = TradeFinder.request(ring, "tw");
        org.json.JSONObject q = body.getJSONObject("query");
        expect(q.getJSONArray("stats").getJSONObject(0).getJSONArray("filters").length() == 3, "3 stat filters");
        expect(q.getJSONObject("filters").getJSONObject("type_filters").getJSONObject("filters").getJSONObject("rarity").getString("option").equals("nonunique"), "nonunique");
        System.out.println("  ok  " + TradeFinder.describe(ring, "tw"));

        TradeFinder.Plan foul = TradeFinder.parse("穢生魔血", items);
        expect(foul.priceOnly() && foul.foulborn && TradeFinder.priceText(foul).contains("\n穢生 魔血\n"), "穢生魔血 price text");
        System.out.println("  ok  穢生魔血 → 查價文字「穢生 魔血」（上游解析器會辨識穢生）");

        // 穢生篩選：交易站欄位是 misc_filters.filters.mutated（上游核心送的 foulborn_item 會被忽略）
        TradeFinder.Plan foulCond = TradeFinder.parse("6L穢生血誓", items);
        org.json.JSONObject fm = TradeFinder.request(foulCond, "tw").getJSONObject("query").getJSONObject("filters").getJSONObject("misc_filters").getJSONObject("filters");
        expect(fm.getJSONObject("mutated").getString("option").equals("true") && !fm.has("foulborn_item"), "穢生血誓 → mutated true " + fm);
        org.json.JSONObject nm = TradeFinder.request(TradeFinder.parse("買 hh 國際服", items), "intl").getJSONObject("query").getJSONObject("filters").getJSONObject("misc_filters").getJSONObject("filters");
        expect(nm.getJSONObject("mutated").getString("option").equals("false"), "普通版 獵首 → mutated false " + nm);
        expect(!TradeFinder.request(ring, "tw").toString().contains("mutated"), "非傳奇條件搜尋不送穢生欄位");
        // 核心送來的搜尋：普通版 foulborn_item=false 改名 mutated；穢生版（核心沒送任何欄位）補 mutated=true；別的不動
        String coreNormal = "{\"query\":{\"status\":{\"option\":\"online\"},\"name\":\"魔血\",\"type\":\"重革腰帶\",\"filters\":{\"type_filters\":{\"filters\":{\"rarity\":{\"option\":\"unique\"}}},\"misc_filters\":{\"filters\":{\"foulborn_item\":{\"option\":\"false\"}}}}},\"sort\":{\"price\":\"asc\"}}";
        org.json.JSONObject rn = new org.json.JSONObject(TradeStatus.rewrite(coreNormal, false)).getJSONObject("query").getJSONObject("filters").getJSONObject("misc_filters").getJSONObject("filters");
        expect(rn.getJSONObject("mutated").getString("option").equals("false") && !rn.has("foulborn_item"), "核心普通版 → mutated false " + rn);
        String coreFoul = "{\"query\":{\"status\":{\"option\":\"online\"},\"name\":\"思動之手\",\"type\":\"帝國戰爪\",\"stats\":[{\"type\":\"and\",\"filters\":[]}],\"filters\":{\"type_filters\":{\"filters\":{\"rarity\":{\"option\":\"unique\"}}}}},\"sort\":{\"price\":\"asc\"}}";
        org.json.JSONObject rf = new org.json.JSONObject(TradeStatus.rewrite(coreFoul, true)).getJSONObject("query");
        expect(rf.getJSONObject("filters").getJSONObject("misc_filters").getJSONObject("filters").getJSONObject("mutated").getString("option").equals("true"), "核心穢生版 → mutated true " + rf);
        expect(!TradeStatus.rewrite(coreFoul, false).contains("mutated"), "不是穢生的工作階段不補");
        String coreFoulNoRarity = "{\"query\":{\"status\":{\"option\":\"online\"},\"name\":\"Hand of Thought and Motion\",\"type\":\"Imperial Claw\",\"filters\":{\"misc_filters\":{\"filters\":{\"corrupted\":{\"option\":\"false\"}}}}}}";
        expect(new org.json.JSONObject(TradeStatus.rewrite(coreFoulNoRarity, true)).getJSONObject("query").getJSONObject("filters").getJSONObject("misc_filters").getJSONObject("filters").getJSONObject("mutated").getString("option").equals("true"), "核心穢生版（只有名稱、沒有稀有度篩選）→ mutated true");
        String rareBody = "{\"query\":{\"status\":{\"option\":\"online\"},\"type\":\"帝國戰爪\",\"filters\":{\"type_filters\":{\"filters\":{\"rarity\":{\"option\":\"nonunique\"}}}}}}";
        expect(!TradeStatus.rewrite(rareBody, true).contains("mutated"), "非傳奇搜尋不補穢生欄位");
        System.out.println("  ok  穢生篩選 mutated：普通版 false、穢生版 true（TradeFinder 與核心兩條路都是）");

        // 核心認不出（item.unknown）時的重查選項：這個基底上的傳奇（保留穢生）＋稀有度；穢生不給改稀有
        String j = "物品種類: 爪\n稀有度: 傳奇\n穢生 女王之手\n帝國戰爪\n--------\n物品等級: 71\n--------\n增加 12% 力量";
        java.util.List<PriceFix.Choice> fix = PriceFix.choices(j, items);
        java.util.List<String> labels = new java.util.ArrayList<>();
        for (PriceFix.Choice c : fix) labels.add(c.label);
        expect(labels.contains("當「穢生 思動之手」查") && labels.contains("當「穢生 智行之手」查") && labels.stream().noneMatch(l -> l.contains("稀有")), "穢生候選 " + labels);
        PriceFix.Choice pick = fix.stream().filter(c -> c.label.contains("思動之手")).findFirst().get();
        expect(pick.text.equals("物品種類: 爪\n稀有度: 傳奇\n穢生 思動之手\n帝國戰爪\n--------\n物品等級: 71\n--------\n增加 12% 力量"), "只改名稱行: " + pick.text);
        java.util.List<PriceFix.Choice> rare = PriceFix.choices("Item Class: Boots\nRarity: Unique\nRune Hoof\nLeviathan Greaves\n--------\n+106 to maximum Life", items);
        expect(rare.stream().anyMatch(c -> c.label.equals("當稀有查") && c.text.startsWith("Item Class: Boots\nRarity: Rare\nRune Hoof\n"))
            && rare.stream().anyMatch(c -> c.text.contains("\nDoryani's Delusion\nLeviathan Greaves\n")), "英文：稀有度與基底上的傳奇（英文名）");
        System.out.println("  ok  解析失敗時的重查選項（基底上的傳奇、穢生保留、稀有度）");

        TradeFinder.Plan alias = TradeFinder.parse("買 hh 國際服", items);
        expect(alias.unique != null && alias.unique.ref.equals("Headhunter"), "alias hh");
        org.json.JSONObject intl = TradeFinder.request(alias, "intl").getJSONObject("query");
        expect(intl.getString("name").equals("Headhunter") && intl.getString("type").equals("Leather Belt"), "intl English name/type");
        System.out.println("  ok  買 hh 國際服 → 獵首；國際服送英文 Headhunter / Leather Belt");

        TradeFinder.Plan before = TradeFinder.parse("找 100血 30混抗 的項鍊", items);
        expect(before.conditions.size() == 2 && "accessory.amulet".equals(before.category), "number before word: " + TradeFinder.describe(before, "tw"));
        for (TradeFinder.Condition c : before.conditions)
            expect(c.id.endsWith("life") ? c.min == 100 : c.min == 30, "values " + c.describe());
        System.out.println("  ok  找 100血 30混抗 的項鍊 → " + TradeFinder.describe(before, "tw"));

        // 水水's sentence (v1.22.0 bug): 全抗 took 混抗's 30 and 混抗 took 生命's 90
        TradeFinder.Plan mixed = TradeFinder.parse("幫我找 生命90 混抗30 全抗加起來30的戒指", items);
        java.util.Map<String, Integer> got = new java.util.HashMap<>();
        for (TradeFinder.Condition c : mixed.conditions) got.put(c.id, c.min);
        expect(got.size() == 3 && got.get("pseudo.pseudo_total_life") == 90 && got.get("pseudo.pseudo_total_chaos_resistance") == 30
            && got.get("pseudo.pseudo_total_elemental_resistance") == 30 && "accessory.ring".equals(mixed.category), "mixed: " + TradeFinder.describe(mixed, "tw"));
        TradeFinder.Plan tight = TradeFinder.parse("找 生命90混抗30 至少 的戒指", items);
        expect(tight.conditions.size() == 2 && tight.conditions.stream().allMatch(c -> c.id.endsWith("life") ? c.min == 90 : c.min == 30), "no spaces");
        TradeFinder.Plan filler = TradeFinder.parse("找 生命至少 100 冰抗要40以上的鞋子", items);
        expect(filler.conditions.size() == 2 && filler.conditions.stream().allMatch(c -> c.id.endsWith("life") ? c.min == 100 : c.min == 40), "fillers");
        TradeFinder.Plan both = TradeFinder.parse("幫我找 80血 混抗20 總抗性40以上的戒指", items);
        java.util.Map<String, Integer> b2 = new java.util.HashMap<>();
        for (TradeFinder.Condition c : both.conditions) b2.put(c.id, c.min);
        expect(b2.size() == 3 && b2.get("pseudo.pseudo_total_life") == 80 && b2.get("pseudo.pseudo_total_chaos_resistance") == 20
            && b2.get("pseudo.pseudo_total_resistance") == 40, "mixed styles: " + TradeFinder.describe(both, "tw"));
        System.out.println("  ok  80血 混抗20 總抗性40以上 → " + TradeFinder.describe(both, "tw"));
        System.out.println("  ok  生命90 混抗30 全抗加起來30 → " + TradeFinder.describe(mixed, "tw"));
        expect(!TradeFinder.parse("找個好東西", items).understood(), "nothing understood → AI offer");
        expect(TradeFinder.isFindRequest("幫我找 混抗戒") && TradeFinder.isFindRequest("買 魔血") && !TradeFinder.isFindRequest("魔血"), "find prefix");

        java.util.List<Poedb.Entry> cands = java.util.Arrays.asList(new Poedb.Entry("Mageblood", "魔血", ""));
        TradeFinder.Plan ai = TradeFinder.fromAi("{\"item\":\"\",\"category\":\"accessory.ring\",\"realm\":\"intl\",\"stats\":[{\"id\":\"pseudo.pseudo_total_life\",\"min\":70,\"max\":null},{\"id\":\"explicit.stat_made_up\",\"min\":1}]}", cands, items);
        expect(ai != null && ai.conditions.size() == 1 && "intl".equals(ai.realm) && "accessory.ring".equals(ai.category), "AI JSON, unknown id dropped");
        expect(TradeFinder.fromAi("{\"item\":\"Invented_Item\",\"stats\":[]}", cands, items) == null, "invented slug rejected");
        expect(TradeFinder.aiPrompt("RGB獵首", cands).contains("pseudo.pseudo_total_life = 最大生命"), "prompt lists ids");
        System.out.println("  ok  AI 回覆只採用清單內的 id（編造的詞綴與物品被丟掉）");
        TradeFinder.Plan six = TradeFinder.parse("找 生命100的胸甲 要6連", items);
        String sixBody = TradeFinder.request(six, "tw").toString();
        expect(six.links == 6 && "armour.chest".equals(six.category) && six.conditions.size() == 1 && six.leftover.isEmpty()
            && sixBody.contains("\"socket_filters\":{\"filters\":{\"links\":{\"min\":6}}}"), "6連 in the trade body, nothing left over: " + six.leftover + " " + sixBody);
        TradeFinder.Plan cov = TradeFinder.parse("6L穢生血誓 要祭寫", items);
        expect(cov.unique != null && cov.unique.name.equals("血誓") && cov.foulborn && cov.links == 6 && cov.leftover.equals("祭寫"),
            "6L 穢生 血誓, unknown word shown: " + cov.leftover);
        TradeFinder.Plan boots = TradeFinder.parse("要護甲超過100的鞋子 混抗50以上", items);
        String bootsBody = TradeFinder.request(boots, "tw").toString();
        expect("armour.boots".equals(boots.category) && bootsBody.contains("\"armour_filters\":{\"filters\":{\"ar\":{\"min\":100}}}")
            && bootsBody.contains("pseudo_total_chaos_resistance") && boots.leftover.isEmpty(), "護甲 as base defence: " + bootsBody + " left " + boots.leftover);
        TradeFinder.Plan typo = TradeFinder.parse("要保護超過100的鞋子 混抗50以上", items);
        expect(!typo.leftover.isEmpty(), "unknown 保護 is reported, not silently dropped: " + typo.leftover);
        TradeFinder.Plan aiLinks = TradeFinder.fromAi("{\"item\":\"\",\"category\":\"armour.chest\",\"links\":6,\"stats\":[]}", cands, items);
        expect(aiLinks != null && aiLinks.links == 6, "AI links");
        System.out.println("  ok  6連／6L、護甲、沒看懂的字");
        // v1.25.1: rarity / flags / each-vs-total resist / learned words / typos
        TradeFinder.Plan uniq = TradeFinder.parse("幫我找混抗30的傳奇裝備", items);
        String uniqBody = TradeFinder.request(uniq, "tw").toString();
        expect("unique".equals(uniq.rarity) && uniq.conditions.size() == 1 && uniq.conditions.get(0).min == 30 && uniq.leftover.isEmpty()
            && uniq.question == null && uniq.category == null && uniqBody.contains("\"rarity\":{\"option\":\"unique\"}")
            && uniqBody.contains("pseudo_total_chaos_resistance"), "混抗30的傳奇裝備 → unique + chaos res 30: " + uniqBody + " left=" + uniq.leftover);
        for (String word : new String[]{"暗金", "橘裝", "橘色"}) expect("unique".equals(TradeFinder.parse("找 " + word + " 戒指 血量80", items).rarity), word + " = unique");
        expect("rare".equals(TradeFinder.parse("找 稀有戒指 血量80", items).rarity), "稀有 = rare");
        TradeFinder.Plan amb = TradeFinder.parse("找 三抗30 的戒指", items);
        expect(amb.question != null && amb.conditions.isEmpty() && amb.question.options.size() == 2, "三抗30 is ambiguous, nothing guessed");
        TradeFinder.Plan each = TradeFinder.parse(amb.question.options.get(0)[1], items);
        expect(each.question == null && each.conditions.size() == 3 && each.conditions.stream().allMatch(c -> c.min == 30), "三抗各30 → three conditions: " + amb.question.options.get(0)[1]);
        TradeFinder.Plan total = TradeFinder.parse(amb.question.options.get(1)[1], items);
        expect(total.question == null && total.conditions.size() == 1 && "pseudo.pseudo_total_elemental_resistance".equals(total.conditions.get(0).id), "三抗總共30 → total: " + amb.question.options.get(1)[1]);
        TradeFinder.Plan eachDirect = TradeFinder.parse("找混抗30 三抗各50 的項鍊", items);
        expect(eachDirect.conditions.size() == 4 && eachDirect.question == null, "混抗30 + 三抗各50 = 4 conditions");
        TradeFinder.Plan corr = TradeFinder.parse("找 未腐化 的弓 暴擊", items);
        expect(Boolean.FALSE.equals(corr.corrupted) && "weapon.bow".equals(corr.category)
            && TradeFinder.request(corr, "tw").toString().contains("\"corrupted\":{\"option\":\"false\"}"), "未腐化 弓");
        // learned words: explicit only, built-in words cannot be overridden, removable
        expect(LearnedTerms.refuse("混抗") != null && LearnedTerms.refuse("祭") != null && LearnedTerms.refuse("祭寫") == null, "learned: built-in / too short refused");
        java.util.Map<String, LearnedTerms.Term> learned = new java.util.LinkedHashMap<>();
        learned.put("祭寫", new LearnedTerms.Term("祭寫", "rarity", "unique", "傳奇"));
        org.json.JSONObject stored = null;
        try {stored = LearnedTerms.toJson(learned);} catch (org.json.JSONException e) {throw new AssertionError(e);}
        expect(LearnedTerms.parse(stored.toString()).size() == 1 && LearnedTerms.parse("garbage").isEmpty() && LearnedTerms.parse("{\"terms\":[{\"t\":\"x\",\"k\":\"bad\"}]}").isEmpty(), "learned json round trip, bad data skipped");
        TradeFinder.Plan before2 = TradeFinder.parse("找 祭寫 戒指 血量80", items);
        expect(before2.rarity == null && before2.leftover.contains("祭寫"), "unknown word is reported before it is taught");
        // typo suggestion: 混亢 → 混抗, never applied silently
        TradeFinder.Plan typo2 = TradeFinder.parse("找 混亢30 的戒指", items);
        java.util.List<String[]> fixes = TradeFinder.suggestions(typo2.leftover, "找 混亢30 的戒指");
        expect(fixes.stream().anyMatch(f -> f[1].contains("混抗30")) , "typo 混亢 → suggests 混抗: leftover=" + typo2.leftover + " " + fixes.size());
        // v1.25.2: free affix slots and "must not have"
        TradeFinder.Plan emp = TradeFinder.parse("找 空前綴 留一個後綴 的胸甲", items);
        expect(emp.conditions.size() == 2 && emp.conditions.stream().anyMatch(c -> c.id.equals("pseudo.pseudo_number_of_empty_prefix_mods") && c.min == 1)
            && emp.conditions.stream().anyMatch(c -> c.id.equals("pseudo.pseudo_number_of_empty_suffix_mods") && c.min == 1) && "armour.chest".equals(emp.category), "空前綴 + 留一個後綴");
        TradeFinder.Plan emp2 = TradeFinder.parse("找 兩空綴 的戒指", items);
        expect(emp2.conditions.size() == 1 && emp2.conditions.get(0).id.equals("pseudo.pseudo_number_of_empty_affix_mods") && emp2.conditions.get(0).min == 2, "兩空綴 = 2 empty affixes");
        TradeFinder.Plan notLife = TradeFinder.parse("找 沒有生命詞綴 混抗30 的胸甲", items);
        String notBody = TradeFinder.request(notLife, "tw").toString();
        expect(notLife.conditions.stream().anyMatch(c -> c.not && c.id.equals("explicit.stat_3299347043")) && notLife.conditions.stream().anyMatch(c -> !c.not && c.min != null && c.min == 30)
            && notBody.contains("\"type\":\"not\"") && notLife.leftover.isEmpty(), "沒有生命詞綴 → not-group on the plain life affix: " + notBody + " left=" + notLife.leftover);
        TradeFinder.Plan notRes = TradeFinder.parse("找 不要混抗 血量80 的鞋子", items);
        expect(notRes.conditions.stream().anyMatch(c -> c.not && c.id.equals("explicit.stat_2923486259")) && notRes.conditions.stream().anyMatch(c -> !c.not && c.min != null && c.min == 80), "不要混抗 + 血量80");
        // search knowledge (tools/train output): extra player words → explicit trade ids, built-ins untouched
        try {SearchKnowledge.install(new java.io.FileInputStream(args.length > 2 ? args[2] : "android-reader/assets/itemdb/search-knowledge.tsv.gz"));}
        catch (java.io.IOException e) {throw new AssertionError(e);}
        TradeFinder.Plan know = TradeFinder.parse("找 爆傷40以上 暴率80 的項鍊", items);
        expect(know.conditions.size() == 2 && know.conditions.stream().anyMatch(c -> c.id.equals("explicit.stat_3556824919") && c.min == 40)
            && know.conditions.stream().anyMatch(c -> c.id.equals("explicit.stat_587431675") && c.min == 80) && know.leftover.isEmpty(), "knowledge words: " + know.conditions.size() + " left=" + know.leftover);
        expect(TradeFinder.request(know, "tw").toString().contains("explicit.stat_3556824919"), "knowledge id goes into the trade body");
        expect(SearchKnowledge.all().get("混抗") == null && TradeFinder.parse("找 混抗30 戒指", items).conditions.get(0).id.equals("pseudo.pseudo_total_chaos_resistance"), "built-in words win");
        System.out.println("  ok  傳奇／各／腐化／教詞／錯字建議／知識庫");
        System.out.println("PASS: 幫我找 sentences (price / conditions / alias / 穢生 / intl names), trade body, AI JSON guard");
    }

    private static void expect(boolean ok, String what) {if (!ok) throw new AssertionError(what);}
}
