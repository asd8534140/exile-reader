package tw.poepocket.reader;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 教學挑詞綴用完整官方目錄（GPT #7248227732-2）：候選都是官方目錄裡的正式 id、超出 TradeFinder.STATS 的詞綴也挑得到、
 * 打字搜尋照打的字找、教了之後買裝真的用到那個 id。參數：items.ndjson aliases.tsv search-knowledge.tsv.gz
 */
public final class TeachPickerCheck {
    static int fail=0;
    static void check(boolean ok,String what) {System.out.println((ok?"  ok   ":"  FAIL ")+what); if (!ok) fail++;}

    public static void main(String[] a) throws Exception {
        Poedb.installAliases(new java.io.FileInputStream(a[1]));
        SearchKnowledge.install(new java.io.FileInputStream(a[2]));
        SearchKnowledge.installCatalog(new java.io.FileInputStream(new java.io.File(new java.io.File(a[2]).getParentFile(),"stat-catalog.tsv.gz")));
        TradeFinder.Items items=TradeFinder.Items.load(new java.io.FileInputStream(a[0]));
        LearnedTerms.clear();
        int catalog=SearchKnowledge.catalogZh().size();
        check(catalog>TradeFinder.STATS.length*20,"完整官方目錄 "+catalog+" 條（常用清單只有 "+TradeFinder.STATS.length+" 條）");

        List<TeachPicker.Choice> typed=TeachPicker.candidates("大爆倍率","找 大爆倍率40 的項鍊","暴擊加成",24);
        check(!typed.isEmpty() && allOfficial(typed),"打「暴擊加成」：候選都是官方目錄裡的正式 id（"+typed.size()+" 個）");
        TeachPicker.Choice crit=find(typed,"explicit.stat_3556824919");
        check(crit!=null,"找得到全域暴擊加成（explicit.stat_3556824919）："+labels(typed,5));
        check(!inCommon("explicit.stat_3556824919"),"它不在常用清單 TradeFinder.STATS 裡（以前的選單挑不到）");

        List<TeachPicker.Choice> life=TeachPicker.candidates("怪詞","找 怪詞90 的戒指","血量",24);
        check(!life.isEmpty() && life.get(0).id.equals("pseudo.pseudo_total_life"),"打常用說法「血量」→ 偽屬性合計生命排第一："+labels(life,3));

        List<TeachPicker.Choice> untyped=TeachPicker.candidates("移速","找 移速25 的鞋子","",24);
        check(untyped.size()>=10 && allOfficialOrCommon(untyped),"沒打字：用詞與整句找＋常用清單補上（"+untyped.size()+" 個）："+labels(untyped,4));
        check(TeachPicker.candidates("x","y","qqqqzzzz",24).stream().allMatch(c->SearchKnowledge.stat(c.id)!=null),"亂打的字不會冒出目錄外的 id");
        check(TeachPicker.kind("explicit.stat_1").equals("外加") && TeachPicker.kind("pseudo.pseudo_total_life").startsWith("偽屬性"),"顯示交易站分組（外加／偽屬性…）");

        // teach it → the buy sentence really uses that id
        Map<String,LearnedTerms.Term> own=new LinkedHashMap<>();
        own.put(LearnedTerms.key("大爆倍率"),new LearnedTerms.Term("大爆倍率","stat",crit==null?"":crit.id,crit==null?"":crit.label));
        LearnedTerms.install(own);
        TradeFinder.Plan plan=TradeFinder.parse("找 大爆倍率40 的項鍊",items);
        boolean used=false;
        for (TradeFinder.Condition c:plan.conditions) used|=c.id.equals("explicit.stat_3556824919");
        check(used && plan.leftover.isEmpty(),"教了目錄裡的詞綴之後，買裝真的用到它（剩餘字：「"+plan.leftover+"」）");
        LearnedTerms.clear();
        System.out.println(fail==0?"PASS: teach picker (full official stat catalog, typed search, common words, taught id used)":"FAILED: "+fail);
        if (fail>0) System.exit(1);
    }

    private static boolean allOfficial(List<TeachPicker.Choice> list) {
        for (TeachPicker.Choice c:list) if (SearchKnowledge.stat(c.id)==null) return false;
        return true;
    }

    private static boolean allOfficialOrCommon(List<TeachPicker.Choice> list) {
        for (TeachPicker.Choice c:list) if (SearchKnowledge.stat(c.id)==null && !inCommon(c.id)) return false;
        return true;
    }

    private static boolean inCommon(String id) {
        for (String[] st:TradeFinder.STATS) if (st[0].equals(id)) return true;
        return false;
    }

    private static TeachPicker.Choice find(List<TeachPicker.Choice> list,String id) {
        for (TeachPicker.Choice c:list) if (c.id.equals(id)) return c;
        return null;
    }

    private static String labels(List<TeachPicker.Choice> list,int n) {
        StringBuilder b=new StringBuilder();
        for (int i=0;i<Math.min(n,list.size());i++) b.append(i==0?"":"、").append(list.get(i).label);
        return b.toString();
    }
}
