package tw.poepocket.reader;

/** 規則包讀取檢查（純 Java，不需 Android）：java ... LearnedPackCheck items.ndjson aliases.tsv search-knowledge.tsv.gz */
public final class LearnedPackCheck {
    static int fail = 0;
    static void check(boolean ok, String what) {System.out.println((ok ? "  ok   " : "  FAIL ") + what); if (!ok) fail++;}

    public static void main(String[] a) throws Exception {
        Poedb.installAliases(new java.io.FileInputStream(a[1]));
        SearchKnowledge.install(new java.io.FileInputStream(a[2]));
        SearchKnowledge.installCatalog(new java.io.FileInputStream(new java.io.File(new java.io.File(a[2]).getParentFile(), "stat-catalog.tsv.gz")));
        LearnedTerms.clear();
        String good = "{\"v\":1,\"meta\":{\"pack_version\":3},\"terms\":[{\"t\":\"祭寫\",\"k\":\"rarity\",\"v\":\"unique\",\"l\":\"傳奇\"},{\"t\":\"爆傷加成\",\"k\":\"stat\",\"v\":\"explicit.stat_3556824919\",\"l\":\"全域暴擊加成\"}]}";
        LearnedTerms.PackResult r = LearnedTerms.readPack(good);
        check(r.accepted.size() == 2 && r.refused.isEmpty() && r.version == 3, "合法規則包：2 條、版本 3、無拒絕");
        r = LearnedTerms.readPack("{\"v\":1,\"terms\":[{\"t\":\"怪詞\",\"k\":\"stat\",\"v\":\"explicit.stat_000000000\"},{\"t\":\"祭寫\",\"k\":\"rarity\",\"v\":\"不存在\"},{\"t\":\"生\",\"k\":\"rarity\",\"v\":\"unique\"},{\"t\":\"某詞\",\"k\":\"weird\",\"v\":\"x\"}]}");
        check(r.accepted.isEmpty() && r.refused.size() == 4, "編造 ID／不存在選項／太短／錯 kind 全被拒絕：" + r.refused);
        r = LearnedTerms.readPack("{\"v\":1,\"terms\":[{\"t\":\"戒指\",\"k\":\"category\",\"v\":\"accessory.ring\"}]}");
        check(r.accepted.isEmpty() && r.refused.get(0).contains("本來就懂"), "內建詞不可被規則包覆蓋：" + r.refused);
        check(!LearnedTerms.readPack("{\"v\":2,\"terms\":[]}").refused.isEmpty(), "版本不符被拒");
        check(!LearnedTerms.readPack("not json").refused.isEmpty(), "非 JSON 被拒");
        // 與聊天室輸出相容：Worker 規則包格式可原樣被 App 的 parse 讀入
        check(LearnedTerms.parse(good).size() == 2, "規則包同時是合法的 LearnedTerms 儲存格式");
        System.out.println(fail == 0 ? "PASS: learned pack check" : "FAILED: " + fail);
        if (fail > 0) System.exit(1);
    }
}
