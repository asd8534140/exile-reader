package tw.poepocket.reader;

/** 裝備詞綴中文化檢查（用 App 內建的官方詞綴目錄）：java ... ModTranslatorCheck items.ndjson aliases.tsv search-knowledge.tsv.gz */
public final class ModTranslatorCheck {
    static int fail = 0;
    static void check(boolean ok, String what) {System.out.println((ok ? "  ok   " : "  FAIL ") + what); if (!ok) fail++;}

    public static void main(String[] a) throws Exception {
        SearchKnowledge.install(new java.io.FileInputStream(a[2]));
        SearchKnowledge.installCatalog(new java.io.FileInputStream(new java.io.File(new java.io.File(a[2]).getParentFile(), "stat-catalog.tsv.gz")));
        ModTranslator t = new ModTranslator(SearchKnowledge.catalogZh(), SearchKnowledge.catalogEn());
        check(!t.isEmpty(), "目錄載入");
        check("+119 最大生命".equals(t.translate("+119 to maximum Life")), "+119 to maximum Life → " + t.translate("+119 to maximum Life"));
        check("+44% 火焰抗性".equals(t.translate("+44% to Fire Resistance")), "+44% to Fire Resistance → " + t.translate("+44% to Fire Resistance"));
        check("增加 73% 護甲與閃避".equals(t.translate("73% increased Armour and Evasion")), "73% increased Armour and Evasion → " + t.translate("73% increased Armour and Evasion"));
        check("增加 (6-7)% 你印記的效果".equals(t.translate("(6-7)% increased Effect of your Marks")), "範圍數值保留：" + t.translate("(6-7)% increased Effect of your Marks"));
        check("+30 力量".equals(t.translate("{crafted}+30 to Strength")), "去掉 {crafted} 標籤：" + t.translate("{crafted}+30 to Strength"));
        check(t.translate("Searing Exarch Item") == null && t.translate("") == null && t.translate(null) == null, "找不到的原樣不翻（回傳 null）");
        System.out.println(fail == 0 ? "PASS: mod translator check" : "FAILED: " + fail);
        if (fail > 0) System.exit(1);
    }
}
