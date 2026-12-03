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
        // 規則包整包決定（GPT #7248227732-3）：先完整檢查，壞包／舊版／同版不同內容／缺頁一律不改動手機上的規則
        LearnedTerms.PackResult v3 = LearnedTerms.readPack(good);
        LearnedTerms.Snapshot none = LearnedTerms.Snapshot.EMPTY;
        check(LearnedTerms.decide(v3, none) == null, "第一份合法規則包 → 套用");
        LearnedTerms.Snapshot current = new LearnedTerms.Snapshot(v3.version, v3.sha, 1, v3.accepted);
        check(LearnedTerms.decide(LearnedTerms.readPack(good), current).contains("已是最新"), "同版本同內容 → 已是最新");
        String sameVersionOther = "{\"v\":1,\"meta\":{\"pack_version\":3},\"terms\":[{\"t\":\"祭寫\",\"k\":\"rarity\",\"v\":\"unique\",\"l\":\"傳奇\"}]}";
        check(LearnedTerms.decide(LearnedTerms.readPack(sameVersionOther), current).contains("內容不同"), "同版本不同內容 → 不覆蓋");
        String older = sameVersionOther.replace("\"pack_version\":3", "\"pack_version\":2");
        check(LearnedTerms.decide(LearnedTerms.readPack(older), current).contains("舊"), "舊版本 → 不覆蓋");
        String revoke = sameVersionOther.replace("\"pack_version\":3", "\"pack_version\":4");
        check(LearnedTerms.decide(LearnedTerms.readPack(revoke), current) == null, "新版本（撤銷了「爆傷加成」）→ 套用整包");
        String withBad = "{\"v\":1,\"meta\":{\"pack_version\":5},\"terms\":[{\"t\":\"祭寫\",\"k\":\"rarity\",\"v\":\"unique\"},{\"t\":\"怪詞\",\"k\":\"stat\",\"v\":\"explicit.stat_000000000\"}]}";
        check(LearnedTerms.decide(LearnedTerms.readPack(withBad), current).startsWith("匯入失敗"), "有一條不認得的編號 → 整包不套用（不是只套一半）");
        String onlyBuiltIn = "{\"v\":1,\"meta\":{\"pack_version\":6},\"terms\":[{\"t\":\"祭寫\",\"k\":\"rarity\",\"v\":\"unique\"},{\"t\":\"戒指\",\"k\":\"category\",\"v\":\"accessory.ring\"}]}";
        check(LearnedTerms.decide(LearnedTerms.readPack(onlyBuiltIn), current) == null, "內建詞只略過，不擋整包");
        String truncated = "{\"v\":1,\"meta\":{\"pack_version\":7,\"count\":3,\"total\":3},\"terms\":[{\"t\":\"祭寫\",\"k\":\"rarity\",\"v\":\"unique\"}]}";
        check(LearnedTerms.decide(LearnedTerms.readPack(truncated), current).contains("不完整"), "缺頁（count／total 比實際多）→ 不套用");
        String noVersion = "{\"v\":1,\"terms\":[{\"t\":\"祭寫\",\"k\":\"rarity\",\"v\":\"unique\"}]}";
        check(LearnedTerms.decide(LearnedTerms.readPack(noVersion), current) != null, "沒有版本號 → 不套用");
        // 個人層優先、tombstone：玩家自己教的同一個詞蓋過規則包；玩家刪掉的規則包詞，新版規則包也不會帶回來
        java.util.Map<String, LearnedTerms.Term> own = new java.util.LinkedHashMap<>();
        own.put(LearnedTerms.key("祭寫"), new LearnedTerms.Term("祭寫", "rarity", "rare", "稀有"));
        own.put(LearnedTerms.key("爆傷加成"), new LearnedTerms.Term("爆傷加成", LearnedTerms.OFF, "", ""));
        java.util.Map<String, LearnedTerms.Term> merged = LearnedTerms.merge(current, own);
        check("rare".equals(merged.get(LearnedTerms.key("祭寫")).value) && !merged.containsKey(LearnedTerms.key("爆傷加成")), "自己教的優先；自己刪掉的規則包詞不再出現");
        // 存檔格式：個人層與規則包分開，上一版保留以便回復
        String state = LearnedTerms.stateJson(own, current, none);
        org.json.JSONObject root = new org.json.JSONObject(state);
        check(root.getInt("s") == 2 && root.getJSONArray("personal").length() == 2 && root.getJSONObject("pack").getInt("version") == 3 && root.has("previous"), "存檔：個人層、規則包快照、上一版分開");
        System.out.println(fail == 0 ? "PASS: learned pack check" : "FAILED: " + fail);
        if (fail > 0) System.exit(1);
    }
}
