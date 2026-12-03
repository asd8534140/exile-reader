package tw.poepocket.reader;

import org.json.JSONArray;
import org.json.JSONObject;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * 倉庫估價: one screenshot of a stash tab → Claude lists every stack it can read (name + count,
 * "?" when unsure) → names resolved to the price core's items (namespace + English name) → poe.ninja
 * unit prices → page total. Unsure cells are listed but not counted. Only runs when the user asks.
 */
final class StashAppraiser {
    private StashAppraiser() {}

    static final String PROMPT=
        "這是 Path of Exile 1（繁體中文客戶端，透過 GeForce NOW 串流）的倉庫（倉庫頁／通貨頁／命運卡頁…）截圖。\n"
        +"列出你看得到的每一格物品：名稱與堆疊數量（圖示左上角的數字，沒有數字就是 1）。同名的多格請合併數量。\n"
        +"名稱請給英文官方名稱（name_en）與台服繁體中文名稱（name_zh），不知道其中一種就留空字串。\n"
        +"看不清楚、不確定是什麼的格子，sure 設 false（不要猜）。虛擬手把按鈕、浮窗按鈕、背包不是倉庫，忽略。\n"
        +"只輸出 JSON，不要其他文字：{\"items\":[{\"name_en\":\"Chaos Orb\",\"name_zh\":\"混沌石\",\"count\":123,\"sure\":true}]}\n"
        +"畫面上沒有倉庫就輸出 {\"items\":[]}";

    static final class Stack {
        final String nameEn, nameZh;
        final int count;
        final boolean sure;
        String ns, ref, shown;     // resolved
        Double unitChaos;          // from poe.ninja
        Stack(String en,String zh,int count,boolean sure) {nameEn=en;nameZh=zh;this.count=count;this.sure=sure;}
        double totalChaos() {return unitChaos==null?0:unitChaos*count;}
    }

    /** Names → namespace + English name, from the price core's items.ndjson (台服 and English names). */
    static final class Index {
        final Map<String,String[]> byEn=new HashMap<>(), byZh=new HashMap<>();

        /**
         * PoB 的魔法／普通裝備只有一行名稱（「Experimenter's Divine Life Flask of the Ample」），沒有獨立的基底列，用整個名稱
         * 查不到圖片（實機：藥劑 1／2／3 一直是空白）。回傳名稱裡最長、且是已知物品基底的連續字詞（英文 refName），找不到 null。
         */
        String baseInName(String name) {
            if (name==null || name.isEmpty()) return null;
            String[] words=name.trim().split("\\s+");
            for (int len=words.length;len>=1;len--) for (int from=0;from+len<=words.length;from++) {
                String span=String.join(" ",java.util.Arrays.copyOfRange(words,from,from+len));
                String[] hit=byEn.get(key(span));
                if (hit!=null && "ITEM".equals(hit[0])) return hit[1];
            }
            return null;
        }
        static Index load(java.io.InputStream ndjson) throws java.io.IOException {
            Index out=new Index();
            try (java.io.BufferedReader in=new java.io.BufferedReader(new java.io.InputStreamReader(ndjson,java.nio.charset.StandardCharsets.UTF_8))) {
                for (String line;(line=in.readLine())!=null;) {
                    if (!line.startsWith("{")) continue;
                    try {
                        JSONObject row=new JSONObject(line);
                        String ns=row.optString("namespace");
                        if (!ns.equals("ITEM") && !ns.equals("UNIQUE") && !ns.equals("DIVINATION_CARD") && !ns.equals("GEM")) continue;
                        String[] value={ns,row.optString("refName"),row.optString("name"),row.optString("icon")};
                        out.byEn.putIfAbsent(key(value[1]),value);
                        out.byZh.putIfAbsent(key(value[2]),value);
                    } catch (org.json.JSONException ignored) {}
                }
            }
            return out;
        }
        String[] find(Stack stack) {
            String[] hit=stack.nameEn.isEmpty()?null:byEn.get(key(stack.nameEn));
            if (hit==null && !stack.nameZh.isEmpty()) hit=byZh.get(key(stack.nameZh));
            return hit;
        }
    }

    static String key(String name) {return name.toLowerCase(Locale.ROOT).replaceAll("[\\s'’．·\\-]+","");}

    static List<Stack> parse(String reply) {
        List<Stack> out=new ArrayList<>();
        String text=ClaudeVision.clean(reply==null?"":reply);
        int open=text.indexOf('{'), close=text.lastIndexOf('}');
        if (open<0 || close<=open) return out;
        try {
            JSONArray items=new JSONObject(text.substring(open,close+1)).optJSONArray("items");
            if (items==null) return out;
            Map<String,Stack> merged=new java.util.LinkedHashMap<>();
            for (int i=0;i<items.length();i++) {
                JSONObject row=items.optJSONObject(i);
                if (row==null) continue;
                String en=row.optString("name_en").trim(), zh=row.optString("name_zh").trim();
                if (en.isEmpty() && zh.isEmpty()) continue;
                int count=Math.max(1,row.optInt("count",1));
                boolean sure=row.optBoolean("sure",true) && !en.contains("?") && !zh.contains("?");
                String k=(sure?"":"?")+key(en.isEmpty()?zh:en);
                Stack before=merged.get(k);
                merged.put(k,before==null?new Stack(en,zh,count,sure):new Stack(en,zh,before.count+count,sure));
            }
            out.addAll(merged.values());
        } catch (org.json.JSONException ignored) {}
        return out;
    }

    /** Resolve names; Chaos Orb is the unit itself (1c). Returns the stacks that need a poe.ninja price. */
    static List<Stack> resolve(List<Stack> stacks,Index index) {
        List<Stack> ask=new ArrayList<>();
        for (Stack s:stacks) {
            String[] hit=index.find(s);
            if (hit!=null) {s.ns=hit[0];s.ref=hit[1];s.shown=hit[2];}
            else s.shown=s.nameZh.isEmpty()?s.nameEn:s.nameZh;
            if (!s.sure || hit==null) continue;
            if (s.ref.equals("Chaos Orb")) {s.unitChaos=1.0;continue;}
            ask.add(s);
        }
        return ask;
    }

    static final class Summary {
        double chaos, divineRate;
        int priced, unsure, unknown;
        final List<Stack> top=new ArrayList<>();
        String line() {
            String c=String.format(Locale.ROOT,"%,.0f C",chaos);
            if (divineRate>1) return String.format(Locale.ROOT,"這頁 ≈ %.1f D / %s",chaos/divineRate,c);
            return "這頁 ≈ "+c;
        }
    }

    static Summary summarize(List<Stack> stacks,double divineRate,int topCount) {
        Summary sum=new Summary();
        sum.divineRate=divineRate;
        List<Stack> priced=new ArrayList<>();
        for (Stack s:stacks) {
            if (!s.sure) {sum.unsure++;continue;}
            if (s.unitChaos==null) {sum.unknown++;continue;}
            sum.priced++;
            sum.chaos+=s.totalChaos();
            priced.add(s);
        }
        priced.sort((a,b)->Double.compare(b.totalChaos(),a.totalChaos()));
        sum.top.addAll(priced.subList(0,Math.min(topCount,priced.size())));
        return sum;
    }
}
