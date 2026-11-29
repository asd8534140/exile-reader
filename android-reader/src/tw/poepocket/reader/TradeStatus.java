package tw.poepocket.reader;

import android.content.Context;
import android.content.SharedPreferences;
import org.json.JSONObject;

/**
 * 交易方式（官方交易站 query.status.option）：查價與買裝共用，記住選擇。
 * online＝面對面（線上玩家）、securable＝前往藏身處即時購買、available＝兩種都可交易、any＝含離線。
 * 預設維持 online（一直在用、已知可用）；其他選項需到實機確認台服也接受。不自動交易、不私訊。
 */
final class TradeStatus {
    static final String[][] OPTIONS={
        {"online","面對面交易（線上）"},
        {"available","全部可交易（面對面＋即時購買）"},
        {"securable","前往藏身處即時購買"},
        {"any","全部（含離線）"}};
    private static volatile String current="online";

    private TradeStatus() {}

    static void init(Context context) {
        SharedPreferences prefs=context.getApplicationContext().getSharedPreferences("trade_status",Context.MODE_PRIVATE);
        String saved=prefs.getString("option","online");
        if (valid(saved)) current=saved;
    }

    static String option() {return current;}

    static String label() {
        for (String[] o:OPTIONS) if (o[0].equals(current)) return o[1];
        return OPTIONS[0][1];
    }

    static void set(Context context,String option) {
        if (!valid(option)) return;
        current=option;
        context.getApplicationContext().getSharedPreferences("trade_status",Context.MODE_PRIVATE).edit().putString("option",option).apply();
    }

    private static boolean valid(String option) {
        for (String[] o:OPTIONS) if (o[0].equals(option)) return true;
        return false;
    }

    /** The search body with the chosen 交易方式 (anything that is not a search body with a status is returned unchanged). */
    static String rewrite(String body) {return rewrite(body,false);}

    /**
     * 交易方式＋穢生篩選。{@code foulbornUnique}：這次查價的物品被核心解析成穢生（Foulborn）傳奇。
     * Anything that is not a search body with a status is returned unchanged.
     */
    static String rewrite(String body,boolean foulbornUnique) {
        if (body==null) return null;
        try {
            JSONObject json=new JSONObject(body);
            JSONObject query=json.optJSONObject("query");
            if (query==null || !query.has("status")) return body;
            query.put("status",new JSONObject().put("option",current));
            foulborn(query,foulbornUnique);
            return json.toString();
        } catch (org.json.JSONException notJson) {return body;}
    }

    /**
     * 穢生（Foulborn）：交易站的篩選欄位是 misc_filters.filters.mutated（網頁顯示「Foulborn」）。上游核心 v0.3.13 送的
     * foulborn_item 交易站會忽略（Hsiung-Shao/exile-appraiser 後續版本註記，2026-11-19 實測 Headhunter：不帶／帶 foulborn_item
     * 都 10000+ 筆、mutated true 277 筆），所以普通版傳奇的價格會混進穢生版。核心只在普通版送 foulborn_item=false、
     * 穢生版什麼都不送（靠進階文字的穢生詞綴標記，截圖文字沒有）。這裡：foulborn_item 改名 mutated（同值）；
     * 穢生傳奇的搜尋（有名稱、沒有非傳奇的稀有度篩選、沒有任何穢生欄位）補 mutated=true。已有 mutated 的不動。
     */
    static void foulborn(JSONObject query,boolean foulbornUnique) throws org.json.JSONException {
        JSONObject filters=query.optJSONObject("filters");
        JSONObject misc=filters==null?null:filters.optJSONObject("misc_filters");
        JSONObject miscFilters=misc==null?null:misc.optJSONObject("filters");
        if (miscFilters!=null && miscFilters.has("foulborn_item")) {
            Object value=miscFilters.remove("foulborn_item");
            if (!miscFilters.has("mutated")) miscFilters.put("mutated",value);
            return;
        }
        if (!foulbornUnique || miscFilters!=null && miscFilters.has("mutated") || !query.has("name")) return;
        JSONObject type=filters==null?null:filters.optJSONObject("type_filters");
        JSONObject typeFilters=type==null?null:type.optJSONObject("filters");
        JSONObject rarity=typeFilters==null?null:typeFilters.optJSONObject("rarity");
        if (rarity!=null && !rarity.optString("option").startsWith("unique")) return;   // the core sends uniques by name, without a rarity filter
        if (filters==null) {filters=new JSONObject();query.put("filters",filters);}
        if (misc==null) {misc=new JSONObject();filters.put("misc_filters",misc);}
        if (miscFilters==null) {miscFilters=new JSONObject();misc.put("filters",miscFilters);}
        miscFilters.put("mutated",new JSONObject().put("option","true"));
    }

    /**
     * The stat filters the app asked for (enabled) that are missing from what was really sent: the upstream trade client drops
     * ids the realm does not know (dropIdsUnknownToRealm), which silently widens the search (GPT #7248708811-5). Pure.
     */
    static java.util.List<String> droppedStatIds(String asked,String sent) {
        java.util.List<String> out=new java.util.ArrayList<>();
        if (asked==null || sent==null) return out;
        java.util.Set<String> kept=statIds(sent), wanted=statIds(asked);
        if (kept==null || wanted==null) return out;   // unreadable: unknown, never a false alarm
        for (String id:wanted) if (!kept.contains(id)) out.add(id);
        return out;
    }

    /** Enabled stat filter ids of a trade body, or null when it is not a readable body. */
    private static java.util.Set<String> statIds(String body) {
        java.util.Set<String> ids=new java.util.LinkedHashSet<>();
        try {
            JSONObject root=new JSONObject(body);
            JSONObject query=root.has("query")?root.getJSONObject("query"):root;
            org.json.JSONArray groups=query.optJSONArray("stats");
            if (groups==null) return ids;
            for (int g=0;g<groups.length();g++) {
                org.json.JSONArray filters=groups.getJSONObject(g).optJSONArray("filters");
                if (filters==null) continue;
                for (int f=0;f<filters.length();f++) {
                    JSONObject one=filters.getJSONObject(f);
                    if (!one.optBoolean("disabled",false)) ids.add(one.optString("id"));
                }
            }
        } catch (org.json.JSONException unreadable) {return null;}
        return ids;
    }
}
