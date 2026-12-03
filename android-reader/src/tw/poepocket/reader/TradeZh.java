package tw.poepocket.reader;

import android.content.Context;
import org.json.JSONArray;
import org.json.JSONObject;
import java.io.BufferedReader;
import java.io.File;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;

/**
 * English → 台服中文 dictionary for showing the international trade site in Chinese (same idea as the
 * PoE 國際服市集中文化 userscripts: both official trade APIs use the same ids). Built on the phone from
 * www.pathofexile.com and pathofexile.tw /api/trade/data/{stats,static,filters} paired by id, item names
 * from the bundled ExileAppraiser data, plus the site's own button texts. Cached for 3 days.
 * JSON: {"t": exact text → 中文, "p": text with "#" for numbers → 中文 with "#"}.
 */
final class TradeZh {
    private static final long MAX_AGE=3L*24*3600*1000;
    private static volatile String cached;

    private TradeZh() {}

    /** Site UI texts that are not in the data API (our own wording, following the 台服 site where known). */
    static final String[][] UI={
        {"Search Items...","搜尋物品…"},{"Search","搜尋"},{"Clear","清除"},{"Show Filters","顯示篩選"},{"Hide Filters","隱藏篩選"},
        {"Add Stat Filter","新增詞綴篩選"},{"Add Stat Group","新增詞綴群組"},{"Stat Filters","詞綴篩選"},{"Activate Live Search","啟用即時搜尋"},
        {"Whisper","密語"},{"Direct Whisper","直接密語"},{"Travel to Hideout","前往藏身處"},{"Instant Buyout","直購"},
        {"Exact Price","精確價格"},{"Negotiable","議價"},{"Listed:","上架："},{"Indexed","上架時間"},{"Price","價格"},
        {"Min","最小"},{"Max","最大"},{"Any","任何"},{"Yes","是"},{"No","否"},{"And","且"},{"Not","不包含"},{"If","若"},
        {"Count","數量"},{"Weighted Sum","加權總和"},{"Load More","載入更多"},{"Online","線上"},{"Offline","離線"},{"AFK","暫離"},
        {"Bulk Item Exchange","大量物品交易"},{"I want","我想要"},{"I have","我擁有"},{"Collapse Listings by Account","依帳號合併"},
        {"Showing","顯示"},{"results","筆結果"},{"Log In","登入"},{"Settings","設定"},{"Copied!","已複製！"},
        {"Item Level","物品等級"},{"Quality","品質"},{"Corrupted","已汙染"},{"Mirrored","已複製"},{"Unidentified","未鑑定"},
        {"Requires","需求"},{"Level","等級"},{"Str","力量"},{"Dex","敏捷"},{"Int","智慧"},{"Sockets","插槽"},
        {"Armour","護甲"},{"Evasion Rating","閃避值"},{"Energy Shield","能量護盾"},{"Ward","護衛"},{"Physical Damage","物理傷害"},
        {"Elemental Damage","元素傷害"},{"Critical Strike Chance","暴擊率"},{"Attacks per Second","每秒攻擊次數"},
        {"Weapon Range","武器範圍"},{"Chance to Block","格擋率"},{"Stack Size","堆疊數量"},
    };

    static String dictionary(Context context) {
        if (cached!=null) return cached;
        File file=new File(context.getFilesDir(),"trade-zh.json");
        if (file.exists() && System.currentTimeMillis()-file.lastModified()<MAX_AGE) {
            try {cached=new String(java.nio.file.Files.readAllBytes(file.toPath()),StandardCharsets.UTF_8);return cached;}
            catch (Exception ignored) {}
        }
        try {
            String built=build(context).toString();
            java.nio.file.Files.write(file.toPath(),built.getBytes(StandardCharsets.UTF_8));
            cached=built;
        } catch (Exception error) {
            if (file.exists()) {  // stale cache is better than English
                try {cached=new String(java.nio.file.Files.readAllBytes(file.toPath()),StandardCharsets.UTF_8);} catch (Exception ignored) {}
            }
        }
        return cached;
    }

    static JSONObject build(Context context) throws Exception {
        Map<String,String> exact=new HashMap<>(), pattern=new HashMap<>();
        for (String[] row:UI) exact.put(row[0],row[1]);
        // Item names (uniques, bases, gems, cards, currency) from the bundled 3.30 data.
        try (InputStream in=context.getAssets().open("appraiser/data/poe1/cmn-Hant/items.ndjson")) {
            BufferedReader reader=new BufferedReader(new InputStreamReader(in,StandardCharsets.UTF_8));
            for (String line;(line=reader.readLine())!=null;) {
                try {
                    JSONObject o=new JSONObject(line);
                    String en=o.optString("refName"), zh=o.optString("name");
                    if (!en.isEmpty() && !zh.isEmpty() && !en.equals(zh)) exact.put(en,zh);
                } catch (Exception ignored) {}
            }
        }
        // Stats / currency / filters from both official trade APIs, paired by id.
        boolean online=false;
        try {
            pairStats(get("https://www.pathofexile.com/api/trade/data/stats"),get("https://pathofexile.tw/api/trade/data/stats"),exact,pattern);
            pairStatic(get("https://www.pathofexile.com/api/trade/data/static"),get("https://pathofexile.tw/api/trade/data/static"),exact);
            pairFilters(get("https://www.pathofexile.com/api/trade/data/filters"),get("https://pathofexile.tw/api/trade/data/filters"),exact);
            online=true;
        } catch (Exception offline) {
            offlineStats(context,pattern);   // bundled ExileAppraiser stats when an API is unreachable
        }
        JSONObject out=new JSONObject();
        out.put("t",new JSONObject(exact));
        out.put("p",new JSONObject(pattern));
        out.put("online",online);
        return out;
    }

    private static void put(Map<String,String> exact,Map<String,String> pattern,String en,String zh) {
        if (en==null || zh==null || en.isEmpty() || zh.isEmpty() || en.equals(zh)) return;
        if (en.contains("#") && pattern!=null) pattern.put(en,zh); else exact.put(en,zh);
    }

    static void pairStats(JSONObject intl,JSONObject tw,Map<String,String> exact,Map<String,String> pattern) {
        Map<String,String> zh=new HashMap<>();
        JSONArray groups=tw.optJSONArray("result");
        for (int g=0;groups!=null && g<groups.length();g++) {
            JSONObject group=groups.optJSONObject(g);
            if (group==null) continue;
            zh.put("label:"+group.optString("id"),group.optString("label"));
            JSONArray entries=group.optJSONArray("entries");
            for (int e=0;entries!=null && e<entries.length();e++) {
                JSONObject entry=entries.optJSONObject(e);
                if (entry!=null) zh.put(entry.optString("id"),entry.optString("text"));
            }
        }
        groups=intl.optJSONArray("result");
        for (int g=0;groups!=null && g<groups.length();g++) {
            JSONObject group=groups.optJSONObject(g);
            if (group==null) continue;
            put(exact,pattern,group.optString("label"),zh.get("label:"+group.optString("id")));
            JSONArray entries=group.optJSONArray("entries");
            for (int e=0;entries!=null && e<entries.length();e++) {
                JSONObject entry=entries.optJSONObject(e);
                if (entry!=null) put(exact,pattern,entry.optString("text"),zh.get(entry.optString("id")));
            }
        }
    }

    static void pairStatic(JSONObject intl,JSONObject tw,Map<String,String> exact) {
        Map<String,String> zh=new HashMap<>();
        JSONArray groups=tw.optJSONArray("result");
        for (int g=0;groups!=null && g<groups.length();g++) {
            JSONObject group=groups.optJSONObject(g);
            if (group==null) continue;
            zh.put("label:"+group.optString("id"),group.optString("label"));
            JSONArray entries=group.optJSONArray("entries");
            for (int e=0;entries!=null && e<entries.length();e++) {
                JSONObject entry=entries.optJSONObject(e);
                if (entry!=null) zh.put(group.optString("id")+"/"+entry.optString("id"),entry.optString("text"));
            }
        }
        groups=intl.optJSONArray("result");
        for (int g=0;groups!=null && g<groups.length();g++) {
            JSONObject group=groups.optJSONObject(g);
            if (group==null) continue;
            put(exact,null,group.optString("label"),zh.get("label:"+group.optString("id")));
            JSONArray entries=group.optJSONArray("entries");
            for (int e=0;entries!=null && e<entries.length();e++) {
                JSONObject entry=entries.optJSONObject(e);
                if (entry!=null) put(exact,null,entry.optString("text"),zh.get(group.optString("id")+"/"+entry.optString("id")));
            }
        }
    }

    static void pairFilters(JSONObject intl,JSONObject tw,Map<String,String> exact) {
        Map<String,String> zh=new HashMap<>();
        walkFilters(tw,(key,text)->zh.put(key,text));
        walkFilters(intl,(key,text)->put(exact,null,text,zh.get(key)));
    }

    private interface Visit {void visit(String key,String text);}

    private static void walkFilters(JSONObject doc,Visit visit) {
        JSONArray groups=doc.optJSONArray("result");
        for (int g=0;groups!=null && g<groups.length();g++) {
            JSONObject group=groups.optJSONObject(g);
            if (group==null) continue;
            String gid=group.optString("id");
            visit.visit(gid,group.optString("title"));
            JSONArray filters=group.optJSONArray("filters");
            for (int f=0;filters!=null && f<filters.length();f++) {
                JSONObject filter=filters.optJSONObject(f);
                if (filter==null) continue;
                String fid=gid+"/"+filter.optString("id");
                visit.visit(fid,filter.optString("text"));
                if (filter.has("tip")) visit.visit(fid+"#tip",filter.optString("tip"));
                JSONObject option=filter.optJSONObject("option");
                JSONArray options=option==null?null:option.optJSONArray("options");
                for (int o=0;options!=null && o<options.length();o++) {
                    JSONObject opt=options.optJSONObject(o);
                    if (opt!=null) visit.visit(fid+"="+opt.opt("id"),opt.optString("text"));
                }
            }
        }
    }

    private static void offlineStats(Context context,Map<String,String> pattern) {
        try (InputStream en=context.getAssets().open("appraiser/data/poe1/en/stats.ndjson");
             InputStream zh=context.getAssets().open("appraiser/data/poe1/cmn-Hant/stats.ndjson")) {
            Map<String,String> zhByRef=new HashMap<>();
            BufferedReader z=new BufferedReader(new InputStreamReader(zh,StandardCharsets.UTF_8));
            for (String line;(line=z.readLine())!=null;) {
                try {
                    JSONObject o=new JSONObject(line);
                    JSONArray m=o.optJSONArray("matchers");
                    if (m!=null && m.length()>0) zhByRef.put(o.optString("ref"),m.getJSONObject(0).optString("string").trim());
                } catch (Exception ignored) {}
            }
            for (Map.Entry<String,String> e:zhByRef.entrySet()) put(new HashMap<>(),pattern,e.getKey(),e.getValue());
        } catch (Exception ignored) {}
    }

    private static JSONObject get(String address) throws Exception {
        HttpURLConnection c=(HttpURLConnection)new URL(address).openConnection();
        c.setConnectTimeout(15000);
        c.setReadTimeout(30000);
        c.setRequestProperty("User-Agent",AppraiserEngine.currentUserAgent());
        c.setRequestProperty("Accept","application/json");
        String cookie=android.webkit.CookieManager.getInstance().getCookie(address);
        if (cookie!=null) c.setRequestProperty("Cookie",cookie);
        if (c.getResponseCode()!=200) throw new java.io.IOException(address+" HTTP "+c.getResponseCode());
        try (InputStream in=c.getInputStream()) {
            java.io.ByteArrayOutputStream out=new java.io.ByteArrayOutputStream();
            byte[] buffer=new byte[16384];
            for (int n;(n=in.read(buffer))!=-1;) out.write(buffer,0,n);
            return new JSONObject(out.toString("UTF-8"));
        } finally {c.disconnect();}
    }
}
