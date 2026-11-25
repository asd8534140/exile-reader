package tw.poepocket.reader;

import android.content.Context;
import org.json.JSONArray;
import org.json.JSONObject;
import java.util.ArrayList;
import java.util.List;

/** Saved PoB share codes (練等時快速打開上次看的那份). Most recent first, at most {@link #MAX}. */
final class PobLibrary {
    static final int MAX=12;
    private static final String PREFS="pob_library";

    static final class Saved {
        final String title, code;
        final long at;
        Saved(String title,String code,long at) {this.title=title;this.code=code;this.at=at;}
    }

    private PobLibrary() {}

    static List<Saved> list(Context context) {return parse(context.getSharedPreferences(PREFS,Context.MODE_PRIVATE).getString("list","[]"));}

    static Saved last(Context context) {List<Saved> all=list(context);return all.isEmpty()?null:all.get(0);}

    static boolean has(Context context,String code) {
        for (Saved s:list(context)) if (s.code.equals(code.trim())) return true;
        return false;
    }

    /** Adds or moves to the front. */
    static void remember(Context context,String title,String code) {
        store(context,add(list(context),title,code.trim(),System.currentTimeMillis()));
    }

    static void forget(Context context,String code) {
        List<Saved> all=list(context);
        all.removeIf(s->s.code.equals(code.trim()));
        store(context,all);
    }

    static List<Saved> add(List<Saved> all,String title,String code,long now) {
        List<Saved> out=new ArrayList<>(all);
        out.removeIf(s->s.code.equals(code));
        out.add(0,new Saved(title,code,now));
        while (out.size()>MAX) out.remove(out.size()-1);
        return out;
    }

    static List<Saved> parse(String json) {
        List<Saved> out=new ArrayList<>();
        try {
            JSONArray array=new JSONArray(json);
            for (int i=0;i<array.length();i++) {
                JSONObject o=array.optJSONObject(i);
                if (o!=null && !o.optString("code").isEmpty()) out.add(new Saved(o.optString("title"),o.optString("code"),o.optLong("at")));
            }
        } catch (Exception ignored) {}
        return out;
    }

    static String format(List<Saved> all) {
        JSONArray array=new JSONArray();
        try {for (Saved s:all) array.put(new JSONObject().put("title",s.title).put("code",s.code).put("at",s.at));}
        catch (Exception impossible) {throw new IllegalStateException(impossible);}
        return array.toString();
    }

    private static void store(Context context,List<Saved> all) {
        context.getSharedPreferences(PREFS,Context.MODE_PRIVATE).edit().putString("list",format(all)).apply();
    }
}
