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
            && got.get("pseudo.pseudo_total_resistance") == 30 && "accessory.ring".equals(mixed.category), "mixed: " + TradeFinder.describe(mixed, "tw"));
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
        System.out.println("PASS: 幫我找 sentences (price / conditions / alias / 穢生 / intl names), trade body, AI JSON guard");
    }

    private static void expect(boolean ok, String what) {if (!ok) throw new AssertionError(what);}
}
