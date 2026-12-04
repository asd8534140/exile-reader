package tw.poepocket.reader;

import java.io.FileInputStream;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/** 截圖查價接力查詢：中英文官方字庫秒對、數值降一成、記憶、AI 只能從候選挑。 */
public final class ScreenshotModsCheck {
    private static int failed;

    private static void check(boolean ok, String name) {
        System.out.println((ok ? "PASS " : "FAIL ") + name);
        if (!ok) failed++;
    }

    public static void main(String[] args) throws Exception {
        String data = args.length > 0 ? args[0] : "assets/appraiser/data/poe1/";
        OfficialTerms zh = OfficialTerms.load(new FileInputStream(data + "cmn-Hant/items.ndjson"), new FileInputStream(data + "cmn-Hant/stats.ndjson"));
        OfficialTerms en = OfficialTerms.load(new FileInputStream(data + "en/items.ndjson"), new FileInputStream(data + "en/stats.ndjson"));
        List<String> mods = Arrays.asList(
            "Recover 5% of Energy Shield when you Block",
            "+54 to maximum Life",
            "RECOVER 7% OF ENERGY SHIELD WHEN YOU BLOCK.",
            "+15% to Fire Resistance (implicit)",
            "{ Prefix Modifier \"Hale\" (Tier: 6) — Life } +54(50-59) to maximum Life",
            "+101 最大生命",
            "Adds 10 to 20 Physical Damage to Attacks",
            "10% increased Mana Cost of Skills",
            "Recovr 5% of Energy Shld when you Blck");
        List<ScreenshotMods.Line> lines = ScreenshotMods.match(mods, zh, en, new ArrayList<>());
        ScreenshotMods.Line es = lines.get(0);
        check(es.condition != null && es.condition.id.equals("explicit.stat_1606263610") && es.condition.min == 4,
            "英文原文秒對：Recover 5% of Energy Shield when you Block → 代碼 1606263610，下限 4（5 降一成）");
        check(es.condition != null && es.condition.label.matches(".*[\\u3400-\\u9fff].*"), "顯示台服文字：" + (es.condition == null ? "" : es.condition.label));
        check(lines.get(1).condition != null && lines.get(1).condition.min == 48, "+54 to maximum Life → 下限 48");
        check(lines.get(2).condition != null && lines.get(2).condition.id.equals(es.condition.id) && lines.get(2).condition.min == 6, "不分大小寫、忽略句點");
        check(lines.get(3).condition != null && lines.get(3).condition.id.startsWith("implicit.") && lines.get(3).condition.min == 13, "(implicit) 標記 → 隱性代碼");
        check(lines.get(4).condition != null && lines.get(4).condition.min == 48, "去掉詳細詞綴標題與範圍 (50-59)");
        check(lines.get(5).condition != null && lines.get(5).condition.id.equals(lines.get(1).condition.id) && lines.get(5).condition.min == 90, "中文原文秒對：+101 最大生命 → 下限 90");
        check(lines.get(6).condition != null && lines.get(6).condition.min == 13, "兩個數字（10 to 20）取平均 15 再降一成");
        ScreenshotMods.Line reduced = lines.get(7);
        check(reduced.condition != null && reduced.condition.min == null && reduced.condition.max != null && reduced.condition.max == -9,
            "反向寫法（此詞綴以 reduced 為正）→ 交易站的負數（最多 -9）");
        ScreenshotMods.Line typo = lines.get(8);
        check(typo.condition == null, "認錯字的不硬對");
        ScreenshotMods.fillCandidates(typo, zh, en, 8);
        boolean hasRight = false;
        for (OfficialTerms.Stat s : typo.candidates) if (s.ids.contains("explicit.stat_1606263610")) hasRight = true;
        check(hasRight, "候選清單裡有正確的那條（共 " + typo.candidates.size() + " 條）");
        List<ScreenshotMods.Line> missing = new ArrayList<>(Arrays.asList(typo));
        String prompt = ScreenshotMods.prompt(missing);
        check(prompt.contains("只能從候選挑") && prompt.contains("Recovr"), "題目只給候選、要求不編造");
        check(ScreenshotMods.applyPicks(missing, "{\"picks\":[{\"line\":0,\"choice\":99}]}", zh) == 0 && typo.condition == null, "AI 挑超出候選的編號 → 不收");
        int right = -1;
        for (int i = 0; i < typo.candidates.size(); i++) if (typo.candidates.get(i).ids.contains("explicit.stat_1606263610")) right = i;
        check(ScreenshotMods.applyPicks(missing, "```json\n{\"picks\":[{\"line\":0,\"choice\":" + right + "}]}\n```", zh) == 1
            && typo.condition.id.equals("explicit.stat_1606263610") && typo.condition.min == 4 && typo.condition.approximate, "AI 從候選挑對 → 補進條件（標示請確認）");
        List<SearchMemory.Rule> memory = new ArrayList<>();
        memory.add(new SearchMemory.Rule("Recovr 5% of Energy Shld when you Blck", "格擋時回復 #% 能量護盾", SearchMemory.Rule.STAT, "explicit"));
        OfficialTerms.Stat target = zh.statById("explicit.stat_1606263610");
        memory.set(0, new SearchMemory.Rule("Recovr 5% of Energy Shld when you Blck", target.text, SearchMemory.Rule.STAT, "explicit"));
        List<ScreenshotMods.Line> again = ScreenshotMods.match(Arrays.asList("Recovr 9% of Energy Shld when you Blck"), zh, en, memory);
        check(again.get(0).condition != null && again.get(0).condition.fromMemory && again.get(0).condition.min == 8, "更正記住後（不含數字）下次直接秒對");
        check(ScreenshotMods.lowerBound("Recover 5% of x") == 4, "更正時用原文數字降一成");
        if (failed > 0) { System.out.println(failed + " FAILED"); System.exit(1); }
        System.out.println("ScreenshotModsCheck OK");
    }
}
