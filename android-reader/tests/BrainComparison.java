package tw.poepocket.reader;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.zip.GZIPInputStream;
import org.json.JSONArray;
import org.json.JSONObject;

/** Four-way, same-core comparison (free, offline): 官方原始 / GPT 純淨腦 / 原 GPT 腦 / 小克腦, with the parse trace of every condition.
 *  java ... BrainComparison itemdb-dir items.ndjson aliases.tsv gpt-brain.zip sentences.txt  [--json out.jsonl] */
public final class BrainComparison {
    static byte[] readAll(InputStream in) throws IOException {ByteArrayOutputStream o=new ByteArrayOutputStream();in.transferTo(o);return o.toByteArray();}

    static JSONObject run(String name,byte[] lexicon,BrainText adapter,TradeFinder.Items items,String sentence,String realm) throws Exception {
        SearchKnowledge.install(new ByteArrayInputStream(lexicon));
        StatSearch.reset();
        TradeFinder.Plan plan=adapter==null?TradeFinder.parse(sentence,items):adapter.parse(sentence,items);
        JSONObject o=new JSONObject().put("config",name);
        JSONArray conds=new JSONArray();
        for (TradeFinder.Condition c:plan.conditions) conds.put(c.id+"|"+c.min+"|"+c.max+"|"+c.not+"|"+c.orGroup);
        o.put("conditions",conds).put("unique",plan.unique==null?JSONObject.NULL:plan.unique.name).put("other",plan.other==null?JSONObject.NULL:plan.other.slug)
         .put("category",plan.category==null?JSONObject.NULL:plan.category).put("base",plan.baseName==null?JSONObject.NULL:plan.baseName)
         .put("leftover",plan.leftover).put("uncertain",plan.uncertain).put("question",plan.question!=null);
        if (plan.understood() && !plan.priceOnly()) o.put("request",TradeFinder.request(plan,realm));
        return o;
    }

    public static void main(String[] a) throws Exception {
        File dir=new File(a[0]);
        byte[] baseline;
        try (InputStream in=new GZIPInputStream(new FileInputStream(new File(dir,"search-knowledge.tsv.gz")))) {baseline=readAll(in);}
        byte[] official;
        try (InputStream in=new GZIPInputStream(new FileInputStream(new File(dir,"stat-catalog.tsv.gz")))) {official=OfficialLexicon.filter(baseline,in);}
        try (InputStream in=new FileInputStream(new File(dir,"stat-catalog.tsv.gz"))) {SearchKnowledge.installCatalog(in);}
        Poedb.installAliases(new FileInputStream(a[2]));
        TradeFinder.Items items=TradeFinder.Items.load(new FileInputStream(a[1]));
        String baseHash=BrainPack.sha(baseline);
        BrainPack pack;
        try (InputStream in=new FileInputStream(a[3])) {pack=BrainPack.read(in,BrainPack.GPT,baseHash);}
        BrainText adapter=BrainText.load(new StringReader(new String(pack.terms,StandardCharsets.UTF_8)),items);
        byte[] gptLex=concat(baseline,pack.stats), pureLex=concat(official,pack.stats);
        PrintWriter json=a.length>6 && a[5].equals("--json")?new PrintWriter(a[6],"UTF-8"):null;
        System.out.println("lexicon rows: stock="+lines(baseline)+" official-only="+lines(official)+" gpt-delta="+lines(pack.stats));
        for (String s:Files.readAllLines(Paths.get(a[4]),StandardCharsets.UTF_8)) {
            if (s.isBlank()) continue;
            JSONObject[] r={run("official",official,null,items,s,"tw"),run("pure",pureLex,adapter,items,s,"tw"),run("gpt",gptLex,adapter,items,s,"tw"),run("claude",baseline,null,items,s,"tw")};
            System.out.println("\n「"+s+"」");
            for (JSONObject x:r) System.out.println(String.format("  %-8s unique=%s other=%s cat=%s base=%s left=%s unc=%s q=%s\n           %s",x.getString("config"),x.opt("unique"),x.opt("other"),x.opt("category"),x.opt("base"),x.getString("leftover"),x.getBoolean("uncertain"),x.getBoolean("question"),x.getJSONArray("conditions")));
            if (json!=null) {JSONObject row=new JSONObject().put("sentence",s).put("results",new JSONArray(java.util.Arrays.asList(r)));json.println(row);}
        }
        if (json!=null) json.close();
    }
    static int lines(byte[] b) {int n=0;for (byte x:b) if (x=='\n') n++;return n;}
    static byte[] concat(byte[] x,byte[] y) {byte[] o=new byte[x.length+y.length+1];System.arraycopy(x,0,o,0,x.length);o[x.length]='\n';System.arraycopy(y,0,o,x.length+1,y.length);return o;}
}
