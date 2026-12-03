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

        // 0b. 教學進度 in the app follows the room (Worker /api/cases at each stage)
        check(stage(a[3],"queued",items)==0,"教學進度：送出後 → 待提案");
        check(stage(a[3],"awaiting",items)==1,"教學進度：核心附候選、AI 提案後 → 待玩家確認");
        check(stage(a[3],"confirmed",items)==2,"教學進度：玩家按「對」→ 待驗證");
        TeachStatus.View published=view(a[3],"verified",items);
        check(published.stage==3 && published.detail.contains("同步規則包"),"教學進度：驗證通過、App 還沒同步 → 已發布（"+published.detail+"）");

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
        // the app's real layers (personal + pack), as after a restart
        LearnedTerms.loadState(stored);
        TeachStatus.View passed=view(a[3],"verified",items);
        check(passed.stage==5,"教學進度：匯入後解析這句真的用到 → 實際解析通過（"+passed.detail+"）");
        Map<String,LearnedTerms.Term> mine=new LinkedHashMap<>(own);
        mine.put(LearnedTerms.key("大爆倍率"),new LearnedTerms.Term("大爆倍率","stat","pseudo.pseudo_total_life","最大生命"));
        LearnedTerms.loadState(LearnedTerms.stateJson(mine,s1,null));
        TeachStatus.View mineWins=view(a[3],"verified",items);
        check(mineWins.stage==4 && mineWins.detail.contains("你自己教的"),"教學進度：玩家自己教的同一個詞優先 → 已同步，說明沒用規則包（"+mineWins.detail+"）");
        LearnedTerms.loadState(stored);
        TeachStatus.Case quarantined=find(a[3],"side","怪怪詞"), easy=find(a[3],"side","最大生命90");
        check(TeachStatus.view(quarantined,1,null,null,false).stage==-1 && TeachStatus.view(quarantined,1,null,null,false).detail.contains("官方清單"),"教學進度：驗證不過 → 已隔離＋原因");
        check(TeachStatus.view(easy,1,null,null,false).title.equals("核心本來就懂"),"教學進度：核心本來就懂 → 不用教");
        TeachStatus.View revokedNotSynced=view(a[3],"revoked",items);
        check(revokedNotSynced.stage==-1 && revokedNotSynced.detail.contains("同步"),"教學進度：撤銷了、App 還有 → 提示同步移除");
        check(TeachStatus.read("<html>").isEmpty(),"教學進度：壞回應 → 空清單，不當機");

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
        LearnedTerms.loadState(LearnedTerms.stateJson(own,s2,s1));
        TeachStatus.View revokedSynced=view(a[3],"revoked",items);
        check(revokedSynced.stage==-1 && revokedSynced.detail.contains("不再使用"),"教學進度：撤銷並同步後 → App 已不再使用");

        // 4. unknown words stay unknown (no guessing)
        check(!uses(TradeFinder.parse("找 完全沒教過的怪詞40 的項鍊",items),id),"沒教過的怪詞不會被猜成任何詞綴");
        LearnedTerms.clear();
        System.out.println(fail==0?"PASS: teach loop (Worker mock pack → import → restart → buy + screenshot → revoke)":"FAILED: "+fail);
        if (fail>0) System.exit(1);
    }

    private static TeachStatus.Case find(String dir,String stage,String inSentence) throws Exception {
        for (TeachStatus.Case c:TeachStatus.read(Files.readString(Path.of(dir,"cases-"+stage+".json"),StandardCharsets.UTF_8)))
            if (c.sentence.contains(inSentence)) return c;
        throw new AssertionError("no case "+inSentence+" in "+stage);
    }

    /** The app's view of the taught case at a stage, from the app's current layers (as ReaderView.teachProgressPage does). */
    private static TeachStatus.View view(String dir,String stage,TradeFinder.Items items) throws Exception {
        TeachStatus.Case c=find(dir,stage,"大爆倍率");
        boolean parses=!c.ruleTerm.isEmpty() && TeachStatus.used(TradeFinder.parse(c.sentence,items),c);
        return TeachStatus.view(c,LearnedTerms.packVersion(),LearnedTerms.packTerm(c.ruleTerm),LearnedTerms.effectiveTerm(c.ruleTerm),parses);
    }

    private static int stage(String dir,String stage,TradeFinder.Items items) throws Exception {return view(dir,stage,items).stage;}

    private static boolean uses(TradeFinder.Plan plan,String id) {
        if (plan==null) return false;
        for (TradeFinder.Condition c:plan.conditions) if (c.id.equals(id)) return true;
        return false;
    }
}
