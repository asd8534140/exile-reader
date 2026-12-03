package tw.poepocket.reader;

import android.content.Context;
import android.content.SharedPreferences;
import java.util.ArrayList;
import java.util.List;
import org.json.JSONArray;
import org.json.JSONObject;

/**
 * 倉庫快照紀錄（收益「心電圖」的資料）：每次倉庫估價完成記一筆（時間、這頁合計混沌、當時 1 D 換幾 C）。
 * 收益＝相鄰快照的差：快照之間要用同一個倉庫頁、中間沒有買賣倉庫物品才準，所以只算「差」，不假裝是自動記錄。
 * 純邏輯（parse／add／rate）不依賴 Android，可離線測試。
 */
final class StashHistory {
    static final int MAX=400;
    static final String PREFS="stash_history";

    static final class Snap {
        final long atMs;
        final double chaos, chaosPerDivine;
        Snap(long atMs,double chaos,double chaosPerDivine) {this.atMs=atMs;this.chaos=chaos;this.chaosPerDivine=chaosPerDivine;}
    }

    private StashHistory() {}

    static List<Snap> parse(String json) {
        List<Snap> out=new ArrayList<>();
        try {
            JSONArray list=new JSONArray(json==null||json.isEmpty()?"[]":json);
            for (int i=0;i<list.length() && out.size()<MAX;i++) {
                JSONObject o=list.optJSONObject(i);
                if (o==null) continue;
                long t=o.optLong("t",-1);
                double c=o.optDouble("c",Double.NaN);
                if (t<0 || !Double.isFinite(c) || c<0) continue;
                out.add(new Snap(t,c,o.optDouble("d",0)));
            }
        } catch (Exception unreadable) {/* start empty */}
        return out;
    }

    static String toJson(List<Snap> list) {
        JSONArray out=new JSONArray();
        try {for (Snap s:list) out.put(new JSONObject().put("t",s.atMs).put("c",s.chaos).put("d",s.chaosPerDivine));}
        catch (org.json.JSONException impossible) {throw new IllegalStateException(impossible);}
        return out.toString();
    }

    /** A new snapshot; two within 60 s (a re-render, a retry) count as one; oldest dropped past MAX. Never mutates the input. */
    static List<Snap> add(List<Snap> list,long atMs,double chaos,double chaosPerDivine) {
        List<Snap> out=new ArrayList<>(list);
        if (!Double.isFinite(chaos) || chaos<0 || atMs<0) return out;
        if (!out.isEmpty() && atMs-out.get(out.size()-1).atMs<60_000) out.remove(out.size()-1);
        out.add(new Snap(atMs,chaos,chaosPerDivine));
        while (out.size()>MAX) out.remove(0);
        return out;
    }

    /** Change since the previous snapshot, or NaN. */
    static double lastDelta(List<Snap> list) {
        int n=list.size();
        return n<2?Double.NaN:list.get(n-1).chaos-list.get(n-2).chaos;
    }

    /** Chaos per hour between the first and the last snapshot; NaN under two snapshots or under 5 minutes apart. */
    static double perHour(List<Snap> list) {
        if (list.size()<2) return Double.NaN;
        long span=list.get(list.size()-1).atMs-list.get(0).atMs;
        if (span<300_000) return Double.NaN;
        return (list.get(list.size()-1).chaos-list.get(0).chaos)*3_600_000.0/span;
    }

    static List<Snap> load(Context context) {return parse(prefs(context).getString("json",""));}

    /** Records one valuation (called once per finished 倉庫估價). Returns the new list. */
    static List<Snap> record(Context context,double chaos,double chaosPerDivine) {
        List<Snap> next=add(load(context),System.currentTimeMillis(),chaos,chaosPerDivine);
        prefs(context).edit().putString("json",toJson(next)).apply();
        return next;
    }

    static void clear(Context context) {prefs(context).edit().remove("json").apply();}

    private static SharedPreferences prefs(Context c) {return c.getApplicationContext().getSharedPreferences(PREFS,Context.MODE_PRIVATE);}
}
