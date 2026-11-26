package tw.poepocket.reader;

import android.content.Context;
import android.content.SharedPreferences;
import java.util.ArrayList;
import java.util.List;
import org.json.JSONArray;
import org.json.JSONObject;

/** Remembers guide links, variant-specific positions and favorites without caching publisher text. */
final class GuideProgress {
    private static final String PREFS="guide_progress_v1";
    private static final String KEY="links";
    static final int LIMIT=24;

    static final class Saved {
        final GuideDocument.Source source;
        final int stage;
        final boolean favorite;
        Saved(GuideDocument.Source source,int stage,boolean favorite) {
            if (source==null || stage<0 || stage>31) throw new IllegalArgumentException("Invalid guide position");
            this.source=source;
            this.stage=stage;
            this.favorite=favorite;
        }
    }

    static List<Saved> list(Context context) {
        return decode(prefs(context).getString(KEY,"[]"));
    }

    static synchronized void remember(Context context,Saved saved) {
        prefs(context).edit().putString(KEY,encode(update(list(context),saved))).apply();
    }

    static List<Saved> update(List<Saved> current,Saved saved) {
        List<Saved> next=new ArrayList<>(current);
        next.removeIf(entry->entry.source.url.equals(saved.source.url));
        next.add(0,saved);
        if (next.size()>LIMIT) {
            for (int i=next.size()-1;i>=0;i--) {
                if (!next.get(i).favorite) {next.remove(i);return next;}
            }
            throw new IllegalStateException("收藏已滿，請先取消一筆收藏");
        }
        return next;
    }

    static String encode(List<Saved> list) {
        JSONArray data=new JSONArray();
        try {
            for (Saved entry : list) data.put(new JSONObject().put("url",entry.source.url)
                .put("stage",entry.stage).put("favorite",entry.favorite));
        } catch (org.json.JSONException invalid) {
            throw new IllegalStateException("Guide position encoding failed",invalid);
        }
        return data.toString();
    }

    static List<Saved> decode(String json) {
        List<Saved> list=new ArrayList<>();
        if (json==null || json.length()>110_000) return list;
        try {
            JSONArray values=new JSONArray(json);
            for (int i=0;i<values.length() && list.size()<LIMIT;i++) {
                JSONObject value=values.optJSONObject(i);
                if (value==null) continue;
                GuideDocument.Source source=GuideDocument.source(value.optString("url"));
                int stage=value.optInt("stage",-1);
                if (source!=null && stage>=0 && stage<=31) list.add(new Saved(source,stage,value.optBoolean("favorite")));
            }
        } catch (org.json.JSONException invalid) {
            return new ArrayList<>();
        }
        return list;
    }

    private static SharedPreferences prefs(Context context) {
        return context.getSharedPreferences(PREFS,Context.MODE_PRIVATE);
    }

    private GuideProgress() {}
}
