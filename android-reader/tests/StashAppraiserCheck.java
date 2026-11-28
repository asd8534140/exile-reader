package tw.poepocket.reader;

/** 倉庫估價: AI JSON → stacks (merge, unsure), name resolution (English / 台服), totals and top list. */
final class StashAppraiserCheck {
    public static void main(String[] args) throws Exception {
        StashAppraiser.Index index = StashAppraiser.Index.load(new java.io.FileInputStream(args[0]));
        String reply = "```json\n{\"items\":["
            + "{\"name_en\":\"Divine Orb\",\"name_zh\":\"神聖石\",\"count\":3,\"sure\":true},"
            + "{\"name_en\":\"Chaos Orb\",\"name_zh\":\"混沌石\",\"count\":200,\"sure\":true},"
            + "{\"name_en\":\"Chaos Orb\",\"name_zh\":\"混沌石\",\"count\":50,\"sure\":true},"
            + "{\"name_en\":\"\",\"name_zh\":\"崇高石\",\"count\":4,\"sure\":true},"
            + "{\"name_en\":\"Mirror?\",\"name_zh\":\"\",\"count\":1,\"sure\":true},"
            + "{\"name_en\":\"Orb of Alteration\",\"name_zh\":\"改造石\",\"count\":40,\"sure\":false},"
            + "{\"name_en\":\"Made Up Shard\",\"name_zh\":\"\",\"count\":9,\"sure\":true}]}\n```";
        java.util.List<StashAppraiser.Stack> stacks = StashAppraiser.parse(reply);
        expect(stacks.size() == 6, "merged stacks " + stacks.size());
        expect(stacks.get(1).count == 250, "chaos stacks merged to 250");
        expect(!stacks.get(3).sure && !stacks.get(4).sure, "'?' and sure:false are unsure");
        java.util.List<StashAppraiser.Stack> ask = StashAppraiser.resolve(stacks, index);
        expect(ask.size() == 2, "ask poe.ninja for divine + exalted only: " + ask.size());
        expect(ask.get(0).ref.equals("Divine Orb") && ask.get(0).ns.equals("ITEM"), "divine by English name");
        expect(ask.get(1).ref.equals("Exalted Orb"), "崇高石 by 台服 name → " + ask.get(1).ref);
        expect(stacks.get(1).unitChaos == 1.0, "chaos orb is 1c");
        ask.get(0).unitChaos = 372.0;
        ask.get(1).unitChaos = 2.0;
        StashAppraiser.Summary sum = StashAppraiser.summarize(stacks, 372.0, 6);
        expect(Math.abs(sum.chaos - (3 * 372 + 250 + 8)) < 0.01, "total " + sum.chaos);
        expect(sum.priced == 3 && sum.unsure == 2 && sum.unknown == 1, "counts " + sum.priced + "/" + sum.unsure + "/" + sum.unknown);
        expect(sum.top.get(0).ref.equals("Divine Orb") && sum.top.get(1).ref.equals("Chaos Orb"), "top order");
        expect(sum.line().equals("這頁 ≈ 3.7 D / 1,374 C"), sum.line());
        expect(StashAppraiser.parse("沒有").isEmpty() && StashAppraiser.parse("{\"items\":[]}").isEmpty(), "empty replies");
        System.out.println("  ok  " + sum.line() + "；不確定 2 格不算、查不到 1 種；最值錢：神聖石 × 3");
        // PoB 魔法／普通裝備只有一行名稱：從名稱找出基底（藥劑圖片）
        String flask = index.baseInName("Experimenter's Divine Life Flask of the Ample");
        if (!"Divine Life Flask".equals(flask)) throw new AssertionError("magic flask base: " + flask);
        if (!"Quicksilver Flask".equals(index.baseInName("Chemist's Quicksilver Flask of Adrenaline"))) throw new AssertionError("quicksilver");
        if (index.baseInName("Nothing Known Here") != null) throw new AssertionError("no guess");
        if (index.byEn.get(StashAppraiser.key(flask))[3].isEmpty()) throw new AssertionError("flask base has a picture");
        System.out.println("  ok  magic flask name → base Divine Life Flask (has a picture)");
        System.out.println("PASS: stash JSON (merge, unsure), English/台服 name resolution, chaos = 1c, totals, top list");
    }

    private static void expect(boolean ok, String what) {if (!ok) throw new AssertionError(what);}
}
