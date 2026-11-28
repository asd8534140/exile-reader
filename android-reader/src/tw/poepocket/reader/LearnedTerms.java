package tw.poepocket.reader;

import android.content.Context;
import android.content.SharedPreferences;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.json.JSONArray;
import org.json.JSONObject;

/**
 * Words the player explained to 幫我找 (「祭寫」 = 稀有度 傳奇, 「弓箭」 = 種類 弓, a stat word, or
 * 「忽略」). Only explicit choices are stored (never guessed, never from AI output alone), each can be
 * removed, and a stored word cannot override a built-in one. Kept on this phone (SharedPreferences,
 * versioned) so an update over the install keeps them. Pure parts are testable without Android.
 */
final class LearnedTerms {
    static final String PREFS="learned_terms";
    static final int VERSION=1, MAX=200;

    /** kind: rarity (value = trade option), category (value = trade option), stat (value = pseudo id), ignore. */
    static final class Term {
        final String text, kind, value, label;
        Term(String text,String kind,String value,String label) {this.text=text;this.kind=kind;this.value=value;this.label=label;}
    }

    private static volatile Map<String,Term> terms=new LinkedHashMap<>();

    private LearnedTerms() {}

    static Map<String,Term> all() {return terms;}

    static String key(String text) {return TradeFinder.norm(text==null?"":text);}

    /** Why a word cannot be stored, or null. */
    static String refuse(String text) {
        String k=key(text);
        if (k.length()<2) return "太短";
        if (k.length()>12) return "太長";
        if (TradeFinder.isBuiltIn(k)) return "這個詞本來就懂";
        if (terms.size()>=MAX && !terms.containsKey(k)) return "已達上限";
        return null;
    }

    static JSONObject toJson(Map<String,Term> map) throws org.json.JSONException {
        JSONArray list=new JSONArray();
        for (Term t:map.values()) list.put(new JSONObject().put("t",t.text).put("k",t.kind).put("v",t.value).put("l",t.label));
        return new JSONObject().put("v",VERSION).put("terms",list);
    }

    /** Reads any stored version (a missing "v" is version 1); unreadable entries are skipped. */
    static Map<String,Term> parse(String json) {
        Map<String,Term> out=new LinkedHashMap<>();
        try {
            JSONObject root=new JSONObject(json==null||json.isEmpty()?"{}":json);
            JSONArray list=root.optJSONArray("terms");
            if (list==null) return out;
            for (int i=0;i<list.length() && out.size()<MAX;i++) {
                JSONObject o=list.optJSONObject(i);
                if (o==null) continue;
                String text=o.optString("t"), kind=o.optString("k");
                if (key(text).length()<2 || !(kind.equals("rarity") || kind.equals("category") || kind.equals("stat") || kind.equals("ignore"))) continue;
                out.put(key(text),new Term(text,kind,o.optString("v"),o.optString("l")));
            }
        } catch (Exception unreadable) {/* start empty rather than fail */}
        return out;
    }

    @SuppressWarnings("deprecation")
    private static SharedPreferences prefs(Context c) {return c.getApplicationContext().getSharedPreferences(PREFS,Context.MODE_PRIVATE|Context.MODE_MULTI_PROCESS);}

    static void clear() {terms=parse("");}

    /** In-memory install (rule-pack verification / tests); does not touch SharedPreferences. */
    static void install(Map<String,Term> map) {terms=map==null?new LinkedHashMap<>():map;}

    static void load(Context context) {terms=parse(prefs(context).getString("json",""));}

    private static void save(Context context) {
        try {prefs(context).edit().putString("json",toJson(terms).toString()).apply();} catch (Exception ignored) {}
    }

    /** Stores an explicit choice; returns an error text or null. */
    static String add(Context context,Term term) {
        String why=refuse(term.text);
        if (why!=null) return why;
        Map<String,Term> next=new LinkedHashMap<>(terms);
        next.put(key(term.text),term);
        terms=next;
        save(context);
        return null;
    }

    static void remove(Context context,String text) {
        Map<String,Term> next=new LinkedHashMap<>(terms);
        next.remove(key(text));
        terms=next;
        save(context);
    }

    static void clear(Context context) {terms=new LinkedHashMap<>();save(context);}

    static List<Term> list() {return new ArrayList<>(terms.values());}
}
