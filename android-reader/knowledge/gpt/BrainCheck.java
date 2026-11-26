package tw.poepocket.reader;

import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import org.json.JSONArray;
import org.json.JSONObject;

/** Runs the original parser twice, and checks its final trade JSON rather than the display label. */
public final class BrainCheck {
    private static final String LIFE="pseudo.pseudo_total_life";
    private static final String FIRE="pseudo.pseudo_total_fire_resistance";
    private static final String COLD="pseudo.pseudo_total_cold_resistance";

    public static void main(String[] args) throws Exception {
        Path itemsPath=Path.of(args[0]), aliasesPath=Path.of(args[1]), catalogPath=Path.of(args[2]);
        Path baselinePath=Path.of(args[3]), gptPath=Path.of(args[4]), delta=Path.of(args[5]);
        Path questions=Path.of(args[6]), shop=Path.of(args[7]), out=Path.of(args[8]);
        Files.createDirectories(out);
        Poedb.installAliases(Files.newInputStream(aliasesPath));
        TradeFinder.Items items=TradeFinder.Items.load(Files.newInputStream(itemsPath));
        Map<String,String[]> bases=new LinkedHashMap<>();
        for (String[] row:items.bases.values()) bases.putIfAbsent(row[1],row);
        check(bases.size()>=1034,"base catalog below the original 1,034");
        try (InputStream stream=Files.newInputStream(catalogPath)) {SearchKnowledge.installCatalog(stream);}
        BrainText brain=BrainText.load(Files.newBufferedReader(delta.resolve("term-delta.tsv")),items);
        Path comparisonQuestions=out.resolve("questions-gpt.jsonl");
        StringBuilder rewritten=new StringBuilder();
        for (String line:Files.readAllLines(questions)) {
            if (line.isBlank() || line.startsWith("#")) continue;
            JSONObject row=new JSONObject(line);
            String sentence=row.getString("sentence");
            String expanded=brain.apply(sentence);
            String realm=row.optString("realm","tw");
            // The exam runner retains its original BuildShopping route. If an exam starts exercising
            // a typed entity, this guard prevents silently testing only the older rewrite path.
            JSONObject actual=ExamRunner.plan(brain.parse(sentence,items),realm);
            JSONObject runnerPlan=ExamRunner.plan(TradeFinder.parse(expanded,items),realm);
            check(actual.similar(runnerPlan),"round-001 typed entity requires exercising the adapter in the exam runner");
            row.put("sentence",expanded);
            rewritten.append(row).append('\n');
        }
        Files.writeString(comparisonQuestions,rewritten);
        runExam(args,baselinePath,questions,out.resolve("claude.jsonl"),shop);
        runExam(args,gptPath,comparisonQuestions,out.resolve("gpt.jsonl"),shop);
        var before=Files.readAllLines(out.resolve("claude.jsonl"));
        var after=Files.readAllLines(out.resolve("gpt.jsonl"));
        check(before.size()==100 && after.size()==100,"round-001 must contain all 100 cases");
        StringBuilder exam=new StringBuilder("# id\troute\tfinal-json-and-confirmation\n");
        int same=0, changed=0, regressed=0;
        for (int i=0;i<before.size();i++) {
            JSONObject a=new JSONObject(before.get(i)), b=new JSONObject(after.get(i));
            check(a.getString("id").equals(b.getString("id")) && !a.getString("route").equals("error") && !b.getString("route").equals("error"),
                "exam failed "+a);
            JSONObject left=semantics(a), right=semantics(b);
            boolean equal=left.similar(right);
            if (equal) same++; else changed++;
            if (!equal && (a.optJSONObject("plan")!=null && a.getJSONObject("plan").optBoolean("send_allowed")
                || a.getString("route").equals("build-shopping"))) regressed++;
            exam.append(a.getString("id")).append('\t').append(a.getString("route")).append('\t')
                .append(equal?"same":"changed").append('\n');
        }
        Files.writeString(out.resolve("round-001.tsv"),exam);
        Map<String,JSONObject> original=new HashMap<>();
        Map<String,Boolean> originalMatches=new HashMap<>();
        SearchKnowledge.install(Files.newInputStream(baselinePath));
        for (var entry:bases.entrySet()) for (int locale=0;locale<2;locale++) {
            String[] row=entry.getValue();
            String key=locale+"/"+row[1];
            String realm=locale==0?"tw":"intl";
            JSONObject request=TradeFinder.request(TradeFinder.parse(row[locale],items),realm);
            original.put(key,request);
            originalMatches.put(key,isBase(request,row[locale]));
        }
        SearchKnowledge.install(Files.newInputStream(gptPath));
        StringBuilder baseAudit=new StringBuilder("# en_base\ttw_base\trealm\tclaude\tgpt\tfinal_json\tgpt_explicit_base\n");
        int baselinePass=0,gptPass=0,baseChanged=0,explicitPass=0;
        for (var entry:bases.entrySet()) for (int locale=0;locale<2;locale++) {
            String[] row=entry.getValue();
            String key=locale+"/"+row[1];
            String realm=locale==0?"tw":"intl";
            JSONObject request=TradeFinder.request(TradeFinder.parse(brain.apply(row[locale]),items),realm);
            boolean old=originalMatches.get(key), ok=isBase(request,row[locale]), equal=original.get(key).similar(request);
            if (old) baselinePass++;
            if (ok) gptPass++;
            if (!equal) baseChanged++;
            boolean explicit=isBase(TradeFinder.request(TradeFinder.parse(brain.apply("基底 "+row[locale]),items),realm),row[locale]);
            if (explicit) explicitPass++;
            baseAudit.append(row[1]).append('\t').append(row[0]).append('\t').append(realm).append('\t')
                .append(old).append('\t').append(ok).append('\t').append(equal?"same":"changed").append('\t').append(explicit).append('\n');
        }
        Files.writeString(out.resolve("bases.tsv"),baseAudit);
        System.out.printf("round-001 %d same, %d changed, %d previously sendable or guided changed%n",same,changed,regressed);
        System.out.printf("bases %d distinct, %d checks, Claude %d match, GPT %d match, %d altered JSON%n",
            bases.size(),bases.size()*2,baselinePass,gptPass,baseChanged);
        System.out.printf("explicit base queries: %d/%d exact final types%n",explicitPass,bases.size()*2);
        check(explicitPass==bases.size()*2,"explicit base query did not resolve every starting base");

        JSONObject dual=trade("紫晶戒指 火冰雙抗 各至少25",brain,items,"tw");
        filter(dual,"and",FIRE,25,null);filter(dual,"and",COLD,25,null);
        check(isBase(dual,"紫晶戒指"),"compound kept the named base");
        JSONObject interval=trade("戒指 生命魔力雙池 分別 60 到 90",brain,items,"tw");
        filter(interval,"and",LIFE,60,90);
        filter(interval,"and","pseudo.pseudo_total_mana",60,90);
        JSONObject distinct=trade("戒指 生命至少70 不要混抗",brain,items,"tw");
        filter(distinct,"and",LIFE,70,null);
        filter(distinct,"not","explicit.stat_2923486259",null,null);
        JSONObject resistance=trade("戒指 火抗或冰抗30",brain,items,"tw");
        filter(resistance,"count",FIRE,30,null);
        filter(resistance,"count",COLD,30,null);
        JSONObject nickname=trade("找 冥河底腰 生命70",brain,items,"tw");
        check(isBase(nickname,"冥河腰帶"),"base nickname final type: "+nickname);
        JSONObject shield=trade("找 極光盾",brain,items,"intl");
        check("Aegis Aurora".equals(shield.getJSONObject("query").optString("name")),"unique nickname final name: "+shield);
        JSONObject stat=trade("項鍊 火焰持傷加成 至少20",brain,items,"tw");
        filter(stat,"and","explicit.stat_3382807662",20,null);
        JSONObject upper=trade("手套 法術傷害壓抑率最多15",brain,items,"tw");
        filter(upper,"and","explicit.stat_3680664274",null,15);
        check(brain.apply("戒指 火冰雙抗30").equals("戒指 火冰雙抗30"),"ambiguous aggregate must not mean each");
        check(brain.apply("我玩正火").equals("我玩正火"),"build glossary must not add implicit stats");
        check(brain.parse("不要 極光盾",items).unique==null,"do not choose a negated unique");
        check(brain.apply("不要 冥河底腰").equals("不要 冥河底腰"),"do not choose a negated base");
        check(brain.apply("戒指 不要 火冰雙抗 各30").equals("戒指 不要 火冰雙抗 各30"),"do not expand a negated compound");
        check(regressed==0 && changed==0 && baseChanged==0,"GPT overlay changed existing round-001 or base queries");
        StringBuilder aliasAudit=new StringBuilder("# alias\tid\tresult\n");
        int aliasesPassed=0, aliasesFailed=0;
        for (String line:Files.readAllLines(delta.resolve("stat-delta.tsv"))) {
            if (line.isBlank() || line.startsWith("#")) continue;
            String[] row=line.split("\t");
            var plan=TradeFinder.parse("找 "+row[0],items);
            JSONObject request=TradeFinder.request(plan,"tw");
            boolean match=plan.understood() && plan.leftover.isEmpty() && plan.question==null
                && plan.conditions.size()==1 && plan.conditions.get(0).id.equals(row[1]);
            if (match) {
                filter(request,"and",row[1],null,null);
                aliasesPassed++;
            } else aliasesFailed++;
            aliasAudit.append(row[0]).append('\t').append(row[1]).append('\t')
                .append(match?"pass":"reject").append('\n');
        }
        Files.writeString(out.resolve("stat-aliases.tsv"),aliasAudit);
        System.out.printf("new stat aliases: %d verified in final JSON, %d rejected by core%n",aliasesPassed,aliasesFailed);
        check(aliasesFailed==0,"remove entries from the active delta if the shared parser cannot emit the expected ID");

        Map<String,String> componentIds=Map.of("火抗",FIRE,"冰抗",COLD,"生命",LIFE,
            "電抗","pseudo.pseudo_total_lightning_resistance","混抗","pseudo.pseudo_total_chaos_resistance",
            "魔力","pseudo.pseudo_total_mana","力量","pseudo.pseudo_total_strength",
            "敏捷","pseudo.pseudo_total_dexterity","智慧","pseudo.pseudo_total_intelligence");
        int compounds=0;
        for (String line:Files.readAllLines(delta.resolve("term-delta.tsv"))) {
            if (!line.startsWith("compound\t")) continue;
            String[] row=line.split("\t");
            JSONObject request=trade("戒指 "+row[1]+" 各至少25",brain,items,"tw");
            for (String part:row[2].split("\\|")) filter(request,"and",componentIds.get(part),25,null);
            compounds++;
        }
        check(compounds==15,"every compound needs a final-JSON test");
        System.out.println("compound alias coverage: "+compounds+"/15 final JSON");

        StringBuilder entities=new StringBuilder("# kind\talias\tref\tresult\n");
        int entityPass=0, entityFail=0;
        for (String line:Files.readAllLines(delta.resolve("term-delta.tsv"))) {
            if (line.isBlank() || line.startsWith("#")) continue;
            String[] row=line.split("\t",-1);
            if (!java.util.Set.of("base","unique","item").contains(row[0])) continue;
            String input="找 "+row[1];
            TradeFinder.Plan plan=brain.parse(input,items);
            JSONObject request=TradeFinder.request(plan,"intl");
            boolean correct=plan.leftover.isEmpty() && plan.question==null && switch (row[0]) {
                case "base" -> isBase(request,row[2]);
                case "unique" -> row[2].equals(request.getJSONObject("query").optString("name"));
                default -> plan.priceOnly() && plan.other!=null
                    && TradeFinder.norm(row[2]).equals(TradeFinder.norm(plan.other.slug));
            };
            if (correct) entityPass++; else entityFail++;
            entities.append(row[0]).append('\t').append(row[1]).append('\t').append(row[2]).append('\t')
                .append(correct?"pass":"reject").append('\n');
        }
        Files.writeString(out.resolve("entity-aliases.tsv"),entities);
        System.out.printf("item/base/unique aliases: %d exact trade JSON or official price route, %d rejected%n",entityPass,entityFail);
        check(entityFail==0,"exclude unresolved entity slang from active rewrites");
    }

    private static JSONObject trade(String text,BrainText brain,TradeFinder.Items items,String realm) throws Exception {
        String expanded=brain.apply(text);
        TradeFinder.Plan plan=brain.parse(text,items);
        check(plan.understood() && plan.leftover.isEmpty() && plan.question==null && TradeFinder.conflict(plan)==null,
            text+" → "+expanded+" → "+ExamRunner.plan(plan,realm));
        return TradeFinder.request(plan,realm);
    }

    private static boolean isBase(JSONObject request,String expected) {
        JSONObject query=request.getJSONObject("query");
        return expected.equals(query.optString("type")) && !query.has("name");
    }

    private static void filter(JSONObject request,String group,String stat,Integer min,Integer max) {
        JSONArray groups=request.getJSONObject("query").getJSONArray("stats");
        for (int i=0;i<groups.length();i++) {
            JSONObject g=groups.getJSONObject(i);
            if (!group.equals(g.optString("type"))) continue;
            JSONArray filters=g.getJSONArray("filters");
            for (int j=0;j<filters.length();j++) {
                JSONObject f=filters.getJSONObject(j), v=f.optJSONObject("value");
                if (stat.equals(f.getString("id")) && !f.optBoolean("disabled") &&
                    (min==null?v==null || !v.has("min"):v!=null && min==v.optInt("min",Integer.MIN_VALUE)) &&
                    (max==null?v==null || !v.has("max"):v!=null && max==v.optInt("max",Integer.MIN_VALUE))) return;
            }
        }
        throw new AssertionError(group+" "+stat+" "+min+" "+max+" missing in "+request);
    }

    private static JSONObject semantics(JSONObject raw) {
        JSONObject out=new JSONObject().put("route",raw.getString("route"));
        if (raw.optJSONObject("plan")!=null) {
            JSONObject plan=raw.getJSONObject("plan");
            for (String key:new String[]{"send_allowed","needs_confirmation","request","unsupported_qualifier","uncertain"}) {
                if (plan.has(key)) out.put(key,plan.get(key));
            }
            if (raw.has("request_other_realm")) out.put("request_other_realm",raw.get("request_other_realm"));
        } else {
            JSONArray options=raw.optJSONArray("options");
            JSONArray normalized=new JSONArray();
            if (options!=null) for (int i=0;i<options.length();i++) {
                JSONObject opt=options.getJSONObject(i), plan=opt.getJSONObject("plan");
                normalized.put(new JSONObject().put("id",opt.getString("id"))
                    .put("request",plan.opt("request")).put("needs_confirmation",plan.optBoolean("needs_confirmation")));
            }
            out.put("options",normalized);
            if (raw.has("choices")) out.put("choices",raw.get("choices"));
            if (raw.optJSONObject("fallback_plan")!=null) {
                JSONObject fallback=raw.getJSONObject("fallback_plan");
                out.put("fallback",fallback.opt("request"));
                out.put("fallback_confirmation",fallback.optBoolean("needs_confirmation"));
            }
        }
        return out;
    }

    private static void runExam(String[] args,Path lexicon,Path q,Path out,Path shopping) throws Exception {
        Path examFolder=out.getParent().resolve(out.getFileName()+".inputs");
        Files.createDirectories(examFolder);
        Files.copy(lexicon,examFolder.resolve("lexicon.tsv.gz"),java.nio.file.StandardCopyOption.REPLACE_EXISTING);
        Files.copy(Path.of(args[2]),examFolder.resolve("stat-catalog.tsv.gz"),java.nio.file.StandardCopyOption.REPLACE_EXISTING);
        ExamRunner.main(new String[]{args[0],args[1],examFolder.resolve("lexicon.tsv.gz").toString(),
            shopping.toString(),q.toString(),"1.27.2",args[9],out.toString()});
    }

    private static void check(boolean ok,String detail) {if (!ok) throw new AssertionError(detail);}
}
