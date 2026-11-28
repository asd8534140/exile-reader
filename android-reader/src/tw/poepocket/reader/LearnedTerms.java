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

    // ---- rule packs (教學聊天室 → verified rules only): imported from text, removable by a newer pack, never override the player's own words

    /** What a pack contained: accepted terms, one line per refused entry, and the pack version if it carried one. */
    static final class PackResult {
        final Map<String,Term> accepted=new LinkedHashMap<>();
        final List<String> refused=new ArrayList<>();
        int version;
    }

    /** Pure check (no Android): every term must name something the app really knows; built-in words and bad kinds are refused. */
    static PackResult readPack(String json) {
        PackResult out=new PackResult();
        try {
            JSONObject root=new JSONObject(json==null?"":json.trim());
            if (root.optInt("v",0)!=VERSION) {out.refused.add("不是這個版本的規則包（v 必須是 "+VERSION+"）");return out;}
            JSONObject meta=root.optJSONObject("meta");
            out.version=meta==null?0:meta.optInt("pack_version",0);
            JSONArray list=root.optJSONArray("terms");
            if (list==null) {out.refused.add("規則包沒有 terms");return out;}
            for (int i=0;i<list.length();i++) {
                JSONObject o=list.optJSONObject(i);
                if (o==null) {out.refused.add("第 "+(i+1)+" 條不是物件");continue;}
                String text=o.optString("t"), kind=o.optString("k"), value=o.optString("v"), label=o.optString("l");
                String why=null;
                if (key(text).length()<2) why="詞太短";
                else if (key(text).length()>12) why="詞太長";
                else if (TradeFinder.isBuiltIn(key(text))) why="這個詞本來就懂";
                else if (!knownValue(kind,value)) why="App 不認得 "+kind+"「"+value+"」";
                else if (out.accepted.size()>=MAX) why="超過上限";
                if (why!=null) {out.refused.add("「"+text+"」"+why);continue;}
                out.accepted.put(key(text),new Term(text,kind,value,label.isEmpty()?text:label));
            }
        } catch (Exception unreadable) {out.refused.add("讀不懂這份規則包（需要 JSON）");}
        return out;
    }

    private static boolean knownValue(String kind,String value) {
        switch (kind) {
            case "ignore": return true;
            case "rarity": for (String[] r:TradeFinder.RARITIES) if (r[0].equals(value)) return true; return false;
            case "category": for (String[] c:TradeFinder.CATEGORIES) if (c[0].equals(value)) return true; return false;
            case "stat":
                for (String[] st:TradeFinder.STATS) if (st[0].equals(value)) return true;
                return SearchKnowledge.stat(value)!=null;
            default: return false;
        }
    }

    /**
     * Merges a pack into the learned words. Words the previous pack brought and the new pack no longer lists are removed (that is how a
     * revoke reaches the phone); the player's own words always win. Returns a one-line summary for a Toast.
     */
    static String importPack(Context context,String json) {
        PackResult pack=readPack(json);
        if (pack.accepted.isEmpty() && !pack.refused.isEmpty() && pack.version==0) return "匯入失敗：" + pack.refused.get(0);
        SharedPreferences p=prefs(context);
        java.util.Set<String> before=new java.util.HashSet<>();
        try {
            JSONArray prev=new JSONArray(p.getString("pack_terms","[]"));
            for (int i=0;i<prev.length();i++) before.add(prev.getString(i));
        } catch (Exception ignored) {}
        Map<String,Term> next=new LinkedHashMap<>(terms);
        int removed=0, added=0, skipped=0;
        for (String k:before) if (!pack.accepted.containsKey(k) && next.remove(k)!=null) removed++;
        JSONArray mine=new JSONArray();
        for (Map.Entry<String,Term> e:pack.accepted.entrySet()) {
            Term existing=next.get(e.getKey());
            if (existing!=null && !before.contains(e.getKey())) {skipped++;continue;}   // the player's own word wins
            if (existing==null) added++;
            next.put(e.getKey(),e.getValue());
            mine.put(e.getKey());
        }
        terms=next;
        save(context);
        p.edit().putString("pack_terms",mine.toString()).putInt("pack_version",pack.version).apply();
        return "規則包 v"+pack.version+"：新增 "+added+"、移除 "+removed+(skipped>0?"、略過 "+skipped+"（你自己教的優先）":"")+(pack.refused.isEmpty()?"":"、拒絕 "+pack.refused.size());
    }
}
