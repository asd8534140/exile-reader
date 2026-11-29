package tw.poepocket.reader;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 教學閉環離線驗收（GPT #7248227732-5；零費用、不連網、不碰真實使用者資料）：
 * Worker＋Mock D1 產生的規則包（teach-room/worker/export-pack.mjs）→ App 整包檢查與匯入 → 存檔後「重啟」→
 * 買裝（TradeFinder 句子）與截圖查價的結構化備援（PobPricing.fromText）都用到同一條教學規則 →
 * 撤銷後的新版規則包匯入 → 兩個入口都不再用，玩家自己教的詞仍在；壞包／舊包不覆寫可用的規則。
 * 參數：items.ndjson aliases.tsv search-knowledge.tsv.gz <export-pack 輸出目錄>
 */
public final class TeachLoopCheck {
    static int fail=0;
    static void check(boolean ok,String what) {System.out.println((ok?"  ok   ":"  FAIL ")+what); if (!ok) fail++;}

    public static void main(String[] a) throws Exception {
        Poedb.installAliases(new java.io.FileInputStream(a[1]));
        SearchKnowledge.install(new java.io.FileInputStream(a[2]));
        SearchKnowledge.installCatalog(new java.io.FileInputStream(new java.io.File(new java.io.File(a[2]).getParentFile(),"stat-catalog.tsv.gz")));
        TradeFinder.Items items=TradeFinder.Items.load(new java.io.FileInputStream(a[0]));
        String v1=Files.readString(Path.of(a[3],"rulepack-v1.json"),StandardCharsets.UTF_8);
        String v2=Files.readString(Path.of(a[3],"rulepack-v2.json"),StandardCharsets.UTF_8);
        String id="explicit.stat_3556824919";
        String sentence="找 大爆倍率40 的項鍊";
        String screenshot="物品種類: 項鍊\n稀有度: 稀有\n暮色 護符\n瑪瑙護身符\n--------\n物品等級: 84\n--------\n+40% 大爆倍率\n+90 最大生命";
        LearnedTerms.clear();

        // 0. before teaching: neither entry understands the word
        check(!uses(TradeFinder.parse(sentence,items),id),"教之前：買裝不懂「大爆倍率」");
        check(!uses(PobPricing.fromText(screenshot,items,null).plan,id),"教之前：截圖備援也不懂");

        // 1. Worker pack v1 → checked as a whole → applied → stored → restart
        LearnedTerms.PackResult p1=LearnedTerms.readPack(v1);
        check(LearnedTerms.decide(p1,LearnedTerms.Snapshot.EMPTY)==null && p1.accepted.size()==1,"Worker 規則包 v1 通過整包檢查");
        LearnedTerms.Snapshot s1=new LearnedTerms.Snapshot(p1.version,p1.sha,1,p1.accepted);
        Map<String,LearnedTerms.Term> own=new LinkedHashMap<>();
        own.put(LearnedTerms.key("我的血量"),new LearnedTerms.Term("我的血量","stat","pseudo.pseudo_total_life","最大生命"));
        String stored=LearnedTerms.stateJson(own,s1,null);
        LearnedTerms.install(LearnedTerms.effective(stored));   // 「重啟」：只從存檔讀回
        TradeFinder.Plan buy=TradeFinder.parse(sentence,items);
        check(uses(buy,id),"重啟後：買裝用到教學規則 → "+id);
        PobPricing.Result shot=PobPricing.fromText(screenshot,items,null);
        check(uses(shot.plan,id),"重啟後：截圖備援用到同一條規則（"+shot.note+"）");
        check(uses(TradeFinder.parse("找 我的血量90 的戒指",items),"pseudo.pseudo_total_life"),"玩家自己教的詞也在");

        // 2. bad / old packs never overwrite what works
        check(LearnedTerms.decide(LearnedTerms.readPack("not json"),s1)!=null,"壞包不覆寫");
        check(LearnedTerms.decide(LearnedTerms.readPack(v1.replace("\"pack_version\":"+p1.version,"\"pack_version\":0")),s1)!=null,"沒有版本號的包不覆寫");

        // 3. revoke: pack v2 (the rule is gone) → both entries stop using it; the player's own word stays
        LearnedTerms.PackResult p2=LearnedTerms.readPack(v2);
        check(LearnedTerms.decide(p2,s1)==null && p2.version>p1.version,"撤銷後的規則包 v"+p2.version+" 可套用");
        LearnedTerms.Snapshot s2=new LearnedTerms.Snapshot(p2.version,p2.sha,2,p2.accepted);
        LearnedTerms.install(LearnedTerms.effective(LearnedTerms.stateJson(own,s2,s1)));
        check(!uses(TradeFinder.parse(sentence,items),id),"撤銷後：買裝不再用");
        check(!uses(PobPricing.fromText(screenshot,items,null).plan,id),"撤銷後：截圖備援也不再用");
        check(uses(TradeFinder.parse("找 我的血量90 的戒指",items),"pseudo.pseudo_total_life"),"撤銷規則包不動玩家自己教的詞");
        check(LearnedTerms.decide(p1,s2)!=null,"舊的 v1 不能再蓋回來");

        // 4. unknown words stay unknown (no guessing)
        check(!uses(TradeFinder.parse("找 完全沒教過的怪詞40 的項鍊",items),id),"沒教過的怪詞不會被猜成任何詞綴");
        LearnedTerms.clear();
        System.out.println(fail==0?"PASS: teach loop (Worker mock pack → import → restart → buy + screenshot → revoke)":"FAILED: "+fail);
        if (fail>0) System.exit(1);
    }

    private static boolean uses(TradeFinder.Plan plan,String id) {
        if (plan==null) return false;
        for (TradeFinder.Condition c:plan.conditions) if (c.id.equals(id)) return true;
        return false;
    }
}
