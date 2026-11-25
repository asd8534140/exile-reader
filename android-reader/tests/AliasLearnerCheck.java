package tw.poepocket.reader;

/** 問 AI 俗稱: candidates, prompt, strict JSON (only candidate slugs), learned-alias store format. */
final class AliasLearnerCheck {
    public static void main(String[] args) throws Exception {
        Poedb.installAliases(new java.io.FileInputStream(args[0]));
        java.util.List<Poedb.Entry> options = AliasLearner.candidates("aa盾牌好用嗎");
        expect(options.size() > 5 && options.size() <= 40, "candidate count " + options.size());
        expect(options.stream().anyMatch(e -> e.slug.equals("Aegis_Aurora")), "幻芒聖盾 among candidates");
        System.out.println("  ok  「aa盾牌好用嗎」候選 " + options.size() + " 個，含 Aegis_Aurora");
        java.util.List<Poedb.Entry> loose = AliasLearner.candidates("幻芒盾");
        expect(loose.stream().anyMatch(e -> e.slug.equals("Aegis_Aurora")), "fuzzy: 幻芒盾 (no exact alias) still offers 幻芒聖盾");
        System.out.println("  ok  「幻芒盾」（不是正式名也不在別名表）候選仍含幻芒聖盾");
        String prompt = AliasLearner.prompt("aa盾", options);
        expect(prompt.contains("「aa盾」") && prompt.contains("Aegis_Aurora | 幻芒聖盾") && prompt.contains("不可自己編造"), "prompt");
        ClaudeVision.Result usage = new ClaudeVision.Result("", ClaudeKey.HAIKU, 900, 60, 800);
        AliasLearner.Suggestion ok = AliasLearner.parse("aa盾", "```json\n{\"slug\":\"Aegis_Aurora\",\"name\":\"幻芒聖盾\",\"reason\":\"aa 是 Aegis Aurora 縮寫\",\"extra\":\"\"}\n```", options, usage);
        expect(ok != null && ok.slug.equals("Aegis_Aurora") && ok.name.equals("幻芒聖盾"), "accept candidate");
        expect(AliasLearner.parse("aa盾", "{\"slug\":\"Made_Up_Page\",\"name\":\"x\"}", options, usage) == null, "reject invented slug");
        expect(AliasLearner.parse("aa盾", "{\"slug\":\"\"}", options, usage) == null, "empty slug");
        expect(AliasLearner.parse("aa盾", "不知道", options, usage) == null, "not json");
        System.out.println("  ok  只接受候選內的 slug（編造的 Made_Up_Page 被拒絕），會去掉 ``` 包裝");
        expect(String.format(java.util.Locale.ROOT, "%.3f", ClaudeVision.costTwd(usage)).equals("0.004"), "cost " + ClaudeVision.costTwd(usage));
        java.util.Map<String, String[]> map = AliasLearner.parse("aa盾\tAegis_Aurora\t幻芒聖盾\n壞行\n");
        expect(map.size() == 1 && map.get(Poedb.norm("AA盾"))[1].equals("Aegis_Aurora"), "tsv parse, case-insensitive key");
        expect(AliasLearner.format(map).equals("aa盾\tAegis_Aurora\t幻芒聖盾\n"), "tsv format");
        System.out.println("PASS: AI slang candidates, prompt, candidate-only JSON parsing, cost, learned alias storage");
    }

    private static void expect(boolean ok, String what) {if (!ok) throw new AssertionError(what);}
}
