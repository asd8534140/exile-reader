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
    static String rewrite(String body) {
        if (body==null) return null;
        try {
            JSONObject json=new JSONObject(body);
            JSONObject query=json.optJSONObject("query");
            if (query==null || !query.has("status")) return body;
            query.put("status",new JSONObject().put("option",current));
            return json.toString();
        } catch (org.json.JSONException notJson) {return body;}
    }
}
