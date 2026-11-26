package tw.poepocket.reader;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.zip.GZIPInputStream;
import org.json.JSONObject;

/** 雙腦詞庫隔離與「精確名稱優先」回歸（免費、離線）。
 *  java ... BrainIsolationCheck itemdb-dir items.ndjson aliases.tsv gpt-brain.zip */
public final class BrainIsolationCheck {
    static void check(boolean ok,String what) {if (!ok) throw new AssertionError(what);System.out.println("  ok  "+what);}

    public static void main(String[] a) throws Exception {
        File dir=new File(a[0]);
        byte[] baseline;
        try (InputStream in=new GZIPInputStream(new FileInputStream(new File(dir,"search-knowledge.tsv.gz")))) {baseline=BrainComparison.readAll(in);}
        byte[] official;
        try (InputStream in=new GZIPInputStream(new FileInputStream(new File(dir,"stat-catalog.tsv.gz")))) {official=OfficialLexicon.filter(baseline,in);}
        String off=new String(official,StandardCharsets.UTF_8);
        check(BrainComparison.lines(official)>5000 && BrainComparison.lines(official)<BrainComparison.lines(baseline)/5,"official-only lexicon is a small slice of the stock one");
        check(!off.contains("紅球下限\t") && !off.contains("血女魔\t") && !off.contains("奉獻女魔血\t"),"no hand-curated or AI alias in the official-only lexicon");
        check(off.contains("奉獻女魔") ,"official wording is kept");
        try (InputStream in=new FileInputStream(new File(dir,"stat-catalog.tsv.gz"))) {SearchKnowledge.installCatalog(in);}
        Poedb.installAliases(new FileInputStream(a[2]));
        TradeFinder.Items items=TradeFinder.Items.load(new FileInputStream(a[1]));
        BrainPack pack;
        try (InputStream in=new FileInputStream(a[3])) {pack=BrainPack.read(in,BrainPack.GPT,BrainPack.sha(baseline));}
        BrainText adapter=BrainText.load(new StringReader(new String(pack.terms,StandardCharsets.UTF_8)),items);
        byte[] gpt=BrainComparison.concat(baseline,pack.stats), pure=BrainComparison.concat(official,pack.stats);
        // exact item names beat similarity and stay the same item in every configuration (field report: 魔血 → 奉獻女魔, Mageblood → 咒術災厄)
        for (String name:new String[]{"魔血","Mageblood","mageblood","魔血 國際服"}) {
            JSONObject[] r={BrainComparison.run("official",official,null,items,name,"tw"),BrainComparison.run("pure",pure,adapter,items,name,"tw"),
                BrainComparison.run("gpt",gpt,adapter,items,name,"tw"),BrainComparison.run("claude",baseline,null,items,name,"tw")};
            for (JSONObject x:r) check("魔血".equals(x.opt("unique")) && x.getJSONArray("conditions").length()==0,name+" → unique 魔血, no stat condition ("+x.getString("config")+")");
        }
        // every verified item alias that names a unique resolves to that unique with the stock lexicon (no stat steals it)
        int total=0,bad=0,stolen=0;
        SearchKnowledge.install(new ByteArrayInputStream(baseline));
        StatSearch.reset();
        try (BufferedReader rows=new BufferedReader(new InputStreamReader(new FileInputStream(a[2]),StandardCharsets.UTF_8))) {
            for (String line;(line=rows.readLine())!=null;) {
                String[] f=line.split("\t",-1);
                if (line.startsWith("#") || f.length<4) continue;
                TradeFinder.Item want=items.byRef.get(TradeFinder.norm(f[0].replace('_',' ')));
                if (want==null) continue;
                for (String alias:f[3].split(",")) {
                    alias=alias.trim();
                    if (alias.length()<2 || TradeFinder.isBuiltIn(TradeFinder.norm(alias))) continue;
                    total++;
                    TradeFinder.Plan p=TradeFinder.parse(alias,items);
                    if (p.unique==null || !p.unique.ref.equals(want.ref) || !p.conditions.isEmpty()) {bad++; if (!p.conditions.isEmpty()) stolen++; if (bad<=10) System.out.println("    alias miss: "+alias+" → "+(p.unique==null?null:p.unique.ref)+" conds="+p.conditions.size()+" want "+want.ref);}
                }
            }
        }
        System.out.println("  unique aliases resolved: "+(total-bad)+"/"+total);
        System.out.println("  aliases whose letters a stat condition took instead: "+stolen+" (was 180 of 1133 before exact names were locked first)");
        // floor, not a goal: before the exact-name lock 540/1133 resolved and 180 were stolen by a stat; simplified-only names remain a known gap
        check(total>1000 && (total-bad)*100>=total*68 && stolen*100<=total*7,"verified unique aliases: >=68% resolve, <=7% stolen by a stat condition");
        // every official unique name, Chinese and English, alone → that unique, no stat condition, nothing left over (permanent regression, not just 魔血)
        SearchKnowledge.install(new ByteArrayInputStream(baseline));
        StatSearch.reset();
        java.util.Set<String> seen=new java.util.HashSet<>();
        int names=0,missed=0;
        for (TradeFinder.Item it:items.byRef.values()) for (String name:new String[]{it.name,it.ref}) {
            if (!seen.add(name)) continue;
            names++;
            TradeFinder.Plan p=TradeFinder.parse(name,items);
            boolean ok=p.unique!=null && (p.unique.ref.equals(it.ref) || p.unique.name.equals(it.name)) && p.conditions.isEmpty() && p.leftover.isEmpty();
            if (!ok) {missed++; System.out.println("    name miss: "+name+" → "+(p.unique==null?null:p.unique.ref)+" conds="+p.conditions.size()+" left="+p.leftover);}
        }
        System.out.println("  official unique names (zh+en) resolved: "+(names-missed)+"/"+names);
        check(names>2500 && missed*200<=names,"at least 99.5% of all official unique names resolve to themselves (was 1825/2933 before exact names were locked first)");
        // the player's own taught words do not reach the pure brain
        AliasLearner.clear();
        LearnedTerms.clear();
        check(AliasLearner.all().isEmpty() && LearnedTerms.all().isEmpty(),"pure brain reads no taught words");
        System.out.println("PASS: brain isolation");
    }
}
