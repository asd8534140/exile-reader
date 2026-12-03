package tw.poepocket.reader;

import android.content.Context;
import android.content.SharedPreferences;
import org.json.JSONObject;
import java.util.ArrayList;
import java.util.List;

/**
 * 「問 AI 這是什麼」: when the chronicle search finds nothing, Claude (the user's own key, Haiku by
 * default) picks which entry a player's slang means — but only from candidates found in the
 * app's own catalog, so it cannot invent a page. Confirmed answers are kept on this phone as
 * learned aliases and join the normal search.
 */
final class AliasLearner {
    static final String PREFS="learned_aliases";
    private static final int CANDIDATES=40;

    static final class Suggestion {
        final String input, slug, name, reason, extra;
        final ClaudeVision.Result usage;
        Suggestion(String input,String slug,String name,String reason,String extra,ClaudeVision.Result usage) {
            this.input=input;this.slug=slug;this.name=name;this.reason=reason;this.extra=extra;this.usage=usage;
        }
    }

    /** input → {slug, name}; loaded from preferences, read by Poedb.localCatalog. */
    private static volatile java.util.Map<String,String[]> learned=new java.util.LinkedHashMap<>();

    private AliasLearner() {}

    /** 純淨腦: nothing the AI or the player taught this phone is read. */
    static void clear() {learned=parse("");}

    static void load(Context context) {learned=parse(prefs(context).getString("tsv",""));}

    @SuppressWarnings("deprecation")
    private static SharedPreferences prefs(Context context) {
        return context.getApplicationContext().getSharedPreferences(PREFS,Context.MODE_PRIVATE|Context.MODE_MULTI_PROCESS);
    }

    static boolean autoAsk(Context context) {return prefs(context).getBoolean("auto",false);}
    static void setAutoAsk(Context context,boolean on) {prefs(context).edit().putBoolean("auto",on).apply();}

    /** Lines "輸入<TAB>slug<TAB>名稱". */
    static java.util.Map<String,String[]> parse(String tsv) {
        java.util.Map<String,String[]> out=new java.util.LinkedHashMap<>();
        for (String line:tsv.split("\n")) {
            String[] cells=line.split("\t");
            if (cells.length>=2 && !cells[0].trim().isEmpty() && !cells[1].trim().isEmpty())
                out.put(Poedb.norm(cells[0]),new String[]{cells[0].trim(),cells[1].trim(),cells.length>2?cells[2].trim():cells[1].trim()});
        }
        return out;
    }

    static String format(java.util.Map<String,String[]> map) {
        StringBuilder out=new StringBuilder();
        for (String[] row:map.values()) out.append(row[0]).append('\t').append(row[1]).append('\t').append(row[2]).append('\n');
        return out.toString();
    }

    static Poedb.Entry learned(String query) {
        if (query==null) return null;
        String[] row=learned.get(Poedb.norm(query));
        return row==null?null:Poedb.Entry.topic(row[1],row[2],"學到的俗稱「"+row[0]+"」",row[0]);
    }

    static List<String[]> all() {return new ArrayList<>(learned.values());}

    static void remember(Context context,String input,String slug,String name) {
        java.util.Map<String,String[]> next=new java.util.LinkedHashMap<>(learned);
        next.put(Poedb.norm(input),new String[]{input.trim(),slug,name});
        learned=next;
        prefs(context).edit().putString("tsv",format(next)).apply();
    }

    static void forget(Context context,String input) {
        java.util.Map<String,String[]> next=new java.util.LinkedHashMap<>(learned);
        next.remove(Poedb.norm(input));
        learned=next;
        prefs(context).edit().putString("tsv",format(next)).apply();
    }

    /** For 「一鍵複製全部」: 輸入<TAB>slug per line (the format of tools/aliases-manual.tsv). */
    static String exportAll() {
        StringBuilder out=new StringBuilder();
        for (String[] row:learned.values()) out.append(row[0]).append('\t').append(row[1]).append('\n');
        return out.toString();
    }

    static List<Poedb.Entry> candidates(String input) {
        List<Poedb.Entry> found=Poedb.fuzzyCandidates(input,CANDIDATES);
        found.removeIf(entry->entry.slug.contains(":") && !entry.slug.startsWith(AffixCatalog.PREFIX));
        return found;
    }

    static String prompt(String input,List<Poedb.Entry> candidates) {
        StringBuilder list=new StringBuilder();
        for (Poedb.Entry entry:candidates) {
            list.append(entry.slug).append(" | ").append(entry.name);
            if (!entry.category.isEmpty()) list.append(" | ").append(entry.category);
            list.append('\n');
        }
        return "你是 Path of Exile 1（流亡黯道，台服繁體中文）的資料查詢助手。玩家在資料庫搜尋框輸入了一個俗稱或縮寫，"
            +"請判斷它指的是下面候選清單中的哪一個條目。\n"
            +"玩家輸入：「"+input+"」\n"
            +"候選（slug | 名稱 | 分類）：\n"+list
            +"規則：slug 只能從候選清單中逐字複製，不可自己編造；都不像就回 slug 為空字串。"
            +"只輸出一行 JSON，不要其他文字：{\"slug\":\"…\",\"name\":\"正式名稱\",\"reason\":\"一句話理由\",\"extra\":\"額外條件（例如 6 連、腐化），沒有就空字串\"}";
    }

    /** Parses the reply; only a slug from {@code candidates} is accepted. Null = no answer. */
    static Suggestion parse(String input,String reply,List<Poedb.Entry> candidates,ClaudeVision.Result usage) {
        if (reply==null) return null;
        String text=ClaudeVision.clean(reply);
        int open=text.indexOf('{'), close=text.lastIndexOf('}');
        if (open<0 || close<=open) return null;
        try {
            JSONObject json=new JSONObject(text.substring(open,close+1));
            String slug=json.optString("slug").trim();
            if (slug.isEmpty()) return null;
            Poedb.Entry match=null;
            for (Poedb.Entry entry:candidates) if (entry.slug.equals(slug)) {match=entry;break;}
            if (match==null) return null;
            return new Suggestion(input,match.slug,match.name,json.optString("reason").trim(),json.optString("extra").trim(),usage);
        } catch (org.json.JSONException bad) {return null;}
    }

    /** Network call (background thread). */
    static Suggestion ask(Context context,String input) throws java.io.IOException {
        ClaudeKey key=new ClaudeKey(context);
        String apiKey;
        try {apiKey=key.read();} catch (Exception error) {throw new java.io.IOException("金鑰讀取失敗，請到「AI 設定」重新貼上");}
        if (apiKey==null) throw new java.io.IOException("尚未設定 Anthropic 金鑰（主畫面「AI 設定」）");
        List<Poedb.Entry> options=candidates(input);
        if (options.isEmpty()) throw new java.io.IOException("本地資料裡找不到可以比對的候選。");
        ClaudeVision.Result result=ClaudeVision.ask(apiKey,ClaudeKey.HAIKU,prompt(input,options),400);
        Suggestion found=parse(input,result.text,options,result);
        if (found==null) return new Suggestion(input,null,null,null,null,result);
        return found;
    }
}
