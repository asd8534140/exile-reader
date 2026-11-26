package tw.poepocket.reader;

import java.util.List;

/** Real-phone regression sentences (Issue #32): charges, resistances, no internal codes on screen. Free, offline.
 *  java ... SearchRegressionCheck items.ndjson aliases.tsv search-knowledge.tsv.gz */
public final class SearchRegressionCheck {
    private static int failures;

    private static void expect(boolean ok, String what) {
        if (!ok) {failures++; System.out.println("  FAIL " + what);} else System.out.println("  ok   " + what);
    }

    private static TradeFinder.Condition find(TradeFinder.Plan p, String id) {
        for (TradeFinder.Condition c : p.conditions) if (c.id.equals(id)) return c;
        return null;
    }

    private static String screen(TradeFinder.Plan p) {
        StringBuilder sb = new StringBuilder();
        for (String line : TradeFinder.describe(p, "tw")) sb.append(TradeFinder.scrub(line)).append('\n');
        if (p.question != null) {
            sb.append(TradeFinder.scrub(p.question.text)).append('\n');
            for (String[] o : p.question.options) sb.append(TradeFinder.scrub(o[0])).append('\n');
        }
        return sb.toString();
    }

    public static void main(String[] args) throws Exception {
        Poedb.installAliases(new java.io.FileInputStream(args[1]));
        TradeFinder.Items items = TradeFinder.Items.load(new java.io.FileInputStream(args[0]));
        SearchKnowledge.install(new java.io.FileInputStream(args[2]));
        SearchKnowledge.installCatalog(new java.io.FileInputStream(new java.io.File(new java.io.File(args[2]).getParentFile(), "stat-catalog.tsv.gz")));

        // 真機回歸：最小耐力球沒辨識、誤建議力量、顯示內部 pseudo ID
        TradeFinder.Plan a = TradeFinder.parse("幫我找 混抗30 總抗50 最小耐力球的戒指", items);
        TradeFinder.Condition chaos = find(a, "pseudo.pseudo_total_chaos_resistance"), total = find(a, "pseudo.pseudo_total_resistance"), minEnd = find(a, "explicit.stat_3706959521");
        expect(chaos != null && chaos.min == 30, "混抗30 → 混沌抗性 ≥ 30");
        expect(total != null && total.min == 50 && find(a, "pseudo.pseudo_total_elemental_resistance") == null, "總抗50 → 總抗性（不是元素抗性）");
        expect(minEnd != null && minEnd.min == null && minEnd.max == null && !minEnd.not, "最小耐力球 → +# 最小耐力球（沒講數值＝有這個詞綴即可）");
        expect(find(a, "pseudo.pseudo_total_strength") == null && a.conditions.size() == 3, "沒有誤配力量，共 3 個條件");
        expect("accessory.ring".equals(a.category) && a.leftover.isEmpty() && a.question == null, "戒指、沒有「沒看懂」、沒有詢問");
        String shown = screen(a);
        expect(!shown.contains("pseudo") && !shown.contains("explicit") && !shown.matches("(?s).*\\[\\[.*"), "畫面文字不含內部代碼");
        expect(shown.contains("有這個詞綴即可"), "沒有數值時明說「有這個詞綴即可，不限數值」");

        // 紅藍綠球
        String[][] charges = {
            {"找 最大紅球1以上 戒指", "explicit.stat_1515657623", "1"}, {"找 +1最小紅球", "explicit.stat_3706959521", "1"},
            {"找 最小綠球 2 以上", "explicit.stat_658456881", "2"}, {"找 最大綠球 1", "explicit.stat_4078695", "1"},
            {"找 最小藍球 1以上", "explicit.stat_1999711879", "1"}, {"找 最大藍球2以上的項鍊", "explicit.stat_227523295", "2"},
            {"找 最大耐力球 +1", "explicit.stat_1515657623", "1"}, {"找 最小狂怒球", "explicit.stat_658456881", ""},
            {"找 最小暴擊球", "explicit.stat_1999711879", ""}, {"find min endurance charge 1+", "explicit.stat_3706959521", "1"},
        };
        for (String[] c : charges) {
            TradeFinder.Plan p = TradeFinder.parse(c[0], items);
            TradeFinder.Condition hit = find(p, c[1]);
            boolean ok = hit != null && p.question == null && (c[2].isEmpty() ? hit.min == null : hit.min != null && hit.min == Integer.parseInt(c[2])) && find(p, "pseudo.pseudo_total_strength") == null;
            expect(ok, c[0] + " → " + (hit == null ? "找不到" : hit.label + " " + hit.min));
        }

        // 抗性：總抗 ≠ 全抗（全部元素抗性）
        TradeFinder.Plan r1 = TradeFinder.parse("找 全抗30 戒指", items), r2 = TradeFinder.parse("找 總抗80 腰帶", items), r3 = TradeFinder.parse("找 三抗合計75", items);
        expect(find(r1, "pseudo.pseudo_total_elemental_resistance") != null && find(r1, "pseudo.pseudo_total_resistance") == null, "全抗 → 元素抗性合計");
        expect(find(r2, "pseudo.pseudo_total_resistance") != null && find(r2, "pseudo.pseudo_total_elemental_resistance") == null, "總抗 → 總抗性");
        expect(find(r3, "pseudo.pseudo_total_elemental_resistance") != null && find(r3, "pseudo.pseudo_total_elemental_resistance").min == 75, "三抗合計75 → 元素抗性合計 ≥ 75");

        // 內碼不外露：釘住的詞綴、原始 id
        expect("最大生命".equals(TradeFinder.scrub("[[pseudo.pseudo_total_life]]")), "scrub: [[pseudo.pseudo_total_life]] → 最大生命");
        expect(TradeFinder.scrub("條件 explicit.stat_3706959521 90").contains("最小耐力球") && !TradeFinder.scrub("條件 explicit.stat_3706959521 90").contains("explicit"), "scrub: 內部 id → 名稱");
        expect("某個詞綴".equals(TradeFinder.scrub("pseudo.not_a_real_id")), "scrub: 不認得的 id → 某個詞綴");
        TradeFinder.Plan pinned = TradeFinder.parse("找 [[explicit.stat_3706959521]] 1以上 戒指", items);
        expect(find(pinned, "explicit.stat_3706959521") != null && find(pinned, "explicit.stat_3706959521").min == 1 && pinned.leftover.isEmpty(), "釘住的詞綴（消歧後重搜）照常解析");
        expect(!TradeFinder.scrub("「找 [[explicit.stat_3706959521]] 1以上」").contains("[["), "釘住的句子顯示時不出現 [[ ]]");

        System.out.println(failures == 0 ? "PASS: search regression (charges, resistances, no internal codes)" : "FAILED: " + failures);
        if (failures != 0) System.exit(1);
    }
}
