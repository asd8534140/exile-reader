package tw.poepocket.reader;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import org.json.JSONObject;

/**
 * 截圖查價離線重播（不連網、不花 API）：AI 讀圖原文 → App 的校正（ClaudeVision.correctAll）→ APK 內同一份查價核心解析與交易 query
 * （appraiser/test/screenshot-replay.cjs）→ App 送出前的改寫（TradeStatus.rewrite：交易方式、穢生）→ 比對預期。
 *   prepare <fixtures dir> <out.jsonl>     每個 *.txt 一筆 {id, raw, text, notes}
 *   check <replay.jsonl> <expect.tsv>      expect.tsv：id realm ok rarity name foulborn mutated（"-" 不檢查；realm "*" 兩服都要）
 * 只證明解析與 query 正確；HTTP、total、fetch、render 與真實掛單要實機。
 */
public final class ScreenshotPriceReplay {
    public static void main(String[] args) throws Exception {
        if (args[0].equals("prepare")) prepare(Path.of(args[1]),Path.of(args[2]));
        else check(Path.of(args[1]),Path.of(args[2]));
    }

    private static void prepare(Path dir,Path out) throws Exception {
        ItemEvidence db=new ItemEvidence(Files.newInputStream(Path.of("android-reader/assets/itemdb/poe1-330.tsv.gz")));
        Set<String> gems=new HashSet<>();
        for (String row:Files.readAllLines(Path.of("android-reader/assets/itemdb/gem-catalog.tsv"),StandardCharsets.UTF_8)) {
            String[] f=row.split("\t",-1);
            if (f.length==3 && f[0].equals("cmn-Hant")) gems.add(f[1]);
        }
        UniqueFingerprints prints=new UniqueFingerprints(Files.newInputStream(Path.of("android-reader/assets/itemdb/unique-fingerprints.tsv")));
        List<String> lines=new ArrayList<>();
        List<Path> files=new ArrayList<>();
        try (var list=Files.list(dir)) {list.filter(p->p.toString().endsWith(".txt")).sorted().forEach(files::add);}
        for (Path file:files) {
            String raw=Files.readString(file,StandardCharsets.UTF_8).trim();
            StringBuilder notes=new StringBuilder();
            String text=ClaudeVision.correctAll(raw,gems,db,prints,notes);
            String id=file.getFileName().toString().replaceFirst("\\.txt$","");
            lines.add(new JSONObject().put("id",id).put("raw",raw).put("text",text).put("language",AppraiserEngine.clientLanguage(text)).put("notes",notes.toString().trim()).toString());
            System.out.println("  "+id+"  ["+notes.toString().trim()+"]");
        }
        Files.write(out,lines,StandardCharsets.UTF_8);
    }

    private static void check(Path replay,Path expectFile) throws Exception {
        Map<String,JSONObject> rows=new TreeMap<>();
        for (String line:Files.readAllLines(replay,StandardCharsets.UTF_8)) {
            if (line.isBlank()) continue;
            JSONObject row=new JSONObject(line);
            rows.put(row.getString("id")+"/"+row.getString("realm"),row);
        }
        int checked=0, failed=0;
        for (String line:Files.readAllLines(expectFile,StandardCharsets.UTF_8)) {
            if (line.isBlank() || line.startsWith("#")) continue;
            String[] e=line.split("\t",-1);
            for (String realm:e[1].equals("*")?new String[]{"tw","intl"}:new String[]{e[1]}) {
                JSONObject row=rows.get(e[0]+"/"+realm);
                String problem=row==null?"沒有重播結果":verify(row,e);
                checked++;
                JSONObject item=row==null?null:row.optJSONObject("item");
                String got=row==null?"":row.optBoolean("ok")?item.optString("rarity")+" "+item.optString("name")
                    +(item.optString("baseName").isEmpty()?"":"／"+item.optString("baseName"))+(item.optBoolean("foulborn")?" 穢生":"")
                    +" · mutated="+mutated(row):"解析失敗 "+row.optString("error");
                if (problem==null) System.out.println("  ok  "+e[0]+" "+realm+" → "+got);
                else {failed++;System.out.println("  FAIL "+e[0]+" "+realm+" → "+got+"：" +problem);}
            }
        }
        if (failed>0) throw new AssertionError(failed+"/"+checked+" replay expectations failed");
        System.out.println("PASS: screenshot price replay ("+checked+" item×realm, parse + trade query only; no HTTP)");
    }

    private static String verify(JSONObject row,String[] e) {
        boolean ok=row.optBoolean("ok");
        if (!e[2].equals("-") && ok!=Boolean.parseBoolean(e[2])) return "ok 應為 "+e[2]+"（"+row.optString("error")+"）";
        if (!ok) return null;
        JSONObject item=row.getJSONObject("item");
        if (!e[3].equals("-") && !e[3].equals(item.optString("rarity"))) return "稀有度應為 "+e[3];
        if (!e[4].equals("-") && !(item.optString("name")+"|"+item.optString("refName")).contains(e[4])) return "名稱應含 "+e[4];
        if (!e[5].equals("-") && item.optBoolean("foulborn")!=Boolean.parseBoolean(e[5])) return "穢生應為 "+e[5];
        if (!row.has("request")) return "沒有交易 query（"+row.optString("searchError")+"）";
        if (!e[6].equals("-") && !e[6].equals(mutated(row))) return "穢生篩選 mutated 應為 "+e[6];
        if (item.optBoolean("foulborn") && "Unique".equals(item.optString("rarity"))) {
            // 穢生：App 預設不送任何詞綴條件（GPT #7246914655 Q2），只用名稱＋基底＋mutated
            try {
                Appraisal app=new Appraisal(row.getJSONObject("raw"),null);
                if (app.foulbornHeld==0) return "穢生傳奇應該有預設不套用的詞綴條件";
                for (Appraisal.Row r:app.rows) if (r.enabled) return "穢生傳奇的詞綴「"+r.text+"」不該預設勾選";
            } catch (org.json.JSONException bad) {return "Appraisal 解析失敗："+bad.getMessage();}
            JSONObject held=row.optJSONObject("requestHeld");
            if (held==null) return "沒有穢生預設 query";
            org.json.JSONArray groups=held.getJSONObject("query").optJSONArray("stats");
            if (groups!=null) for (int g=0;g<groups.length();g++) {
                org.json.JSONArray fs=groups.getJSONObject(g).optJSONArray("filters");
                if (fs!=null) for (int f=0;f<fs.length();f++) if (!fs.getJSONObject(f).optBoolean("disabled",false)) return "穢生預設 query 還帶著詞綴 "+fs.getJSONObject(f).optString("id");
            }
            JSONObject sentHeld=new JSONObject(TradeStatus.rewrite(held.toString(),true)).getJSONObject("query");
            if (!sentHeld.has("name") || !sentHeld.has("type")) return "穢生預設 query 要有名稱與基底";
        }
        return null;
    }

    /** The mutated option the app would send after its rewrite ("none" when absent). */
    private static String mutated(JSONObject row) {
        JSONObject request=row.optJSONObject("request");
        if (request==null) return "none";
        JSONObject item=row.getJSONObject("item");
        boolean foulborn=item.optBoolean("foulborn") && "Unique".equals(item.optString("rarity"));
        JSONObject sent=new JSONObject(TradeStatus.rewrite(request.toString(),foulborn));
        JSONObject misc=sent.getJSONObject("query").optJSONObject("filters");
        misc=misc==null?null:misc.optJSONObject("misc_filters");
        misc=misc==null?null:misc.optJSONObject("filters");
        if (misc!=null && misc.has("foulborn_item")) return "foulborn_item(被忽略)";
        return misc!=null && misc.has("mutated")?misc.getJSONObject("mutated").optString("option"):"none";
    }
}
