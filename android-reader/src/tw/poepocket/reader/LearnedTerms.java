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
 * Words the player explained to 幫我找 (「祭寫」 = 稀有度 傳奇, 「弓箭」 = 種類 弓, a stat word, or 「忽略」) and the verified rule
 * pack from the teaching room. Two layers (GPT #7248227732-3):
 * <ul>
 * <li>personal — the player's own explicit choices (never guessed, never from AI output alone); always wins, and a pack update
 *     never removes or changes them. Removing a pack word from the phone is stored here too (a tombstone), so it stays removed.</li>
 * <li>pack — an immutable snapshot of the last accepted rule pack (version, content hash, terms) plus the previous one for 回復.
 *     A pack is checked completely before anything changes (all or nothing): older version, same version with different content,
 *     incomplete (missing pages), oversize, or any entry the app does not recognise → refused, the phone keeps what it had.</li>
 * </ul>
 * Everything is one SharedPreferences value written with commit() (atomic), kept over updates; the v1 layout is migrated.
 * A stored word cannot override a built-in one. Pure parts are testable without Android.
 */
final class LearnedTerms {
    static final String PREFS="learned_terms";
    /** Term / pack format version; personal word limit (refused with a message, never cut silently); pack limit. */
    static final int VERSION=1, MAX=500, MAX_PACK=5000;
    static final String OFF="off";   // personal tombstone: the player removed a pack word

    /** kind: rarity (value = trade option), category (value = trade option), stat (value = pseudo id), ignore. */
    static final class Term {
        final String text, kind, value, label;
        Term(String text,String kind,String value,String label) {this.text=text;this.kind=kind;this.value=value;this.label=label;}
    }

    /** An accepted rule pack, never edited in place. */
    static final class Snapshot {
        final int version;
        final String sha;
        final long importedAt;
        final Map<String,Term> terms;
        Snapshot(int version,String sha,long importedAt,Map<String,Term> terms) {this.version=version;this.sha=sha;this.importedAt=importedAt;this.terms=terms;}
        static final Snapshot EMPTY=new Snapshot(0,"",0,new LinkedHashMap<>());
    }

    private static volatile Map<String,Term> personal=new LinkedHashMap<>();
    private static volatile Snapshot pack=Snapshot.EMPTY, previous=null;
    private static volatile Map<String,Term> terms=new LinkedHashMap<>();

    private LearnedTerms() {}

    /** The words in effect: the pack, then the player's own on top (tombstones hide pack words). */
    static Map<String,Term> all() {return terms;}

    static int packVersion() {return pack.version;}
    static int personalCount() {int n=0; for (Term t:personal.values()) if (!OFF.equals(t.kind)) n++; return n;}
    static int packCount() {return pack.terms.size();}
    static boolean canRollBack() {return previous!=null;}
    /** The installed rule pack's entry for a word, or null (教學進度: 已同步?). */
    static Term packTerm(String text) {return pack.terms.get(key(text));}
    /** The entry the app really uses for a word (the player's own words win; removed = null). */
    static Term effectiveTerm(String text) {return terms.get(key(text));}

    /** Pure (tests): the pack, then the player's own words on top; a tombstone hides the pack word. */
    static Map<String,Term> merge(Snapshot p,Map<String,Term> own) {
        Map<String,Term> out=new LinkedHashMap<>(p.terms);
        for (Map.Entry<String,Term> e:own.entrySet()) {
            if (OFF.equals(e.getValue().kind)) out.remove(e.getKey());
            else out.put(e.getKey(),e.getValue());
        }
        return out;
    }

    static String key(String text) {return TradeFinder.norm(text==null?"":text);}

    /** Why a word cannot be stored, or null. */
    static String refuse(String text) {
        String k=key(text);
        if (k.length()<2) return "太短";
        if (k.length()>12) return "太長";
        if (TradeFinder.isBuiltIn(k)) return "這個詞本來就懂";
        if (personalCount()>=MAX && !personal.containsKey(k)) return "自己教的詞已達上限（"+MAX+" 個），先刪掉用不到的";
        return null;
    }

    static JSONObject toJson(Map<String,Term> map) throws org.json.JSONException {
        JSONArray list=new JSONArray();
        for (Term t:map.values()) list.put(new JSONObject().put("t",t.text).put("k",t.kind).put("v",t.value).put("l",t.label));
        return new JSONObject().put("v",VERSION).put("terms",list);
    }

    private static boolean kindOk(String kind,boolean allowOff) {
        return kind.equals("rarity") || kind.equals("category") || kind.equals("stat") || kind.equals("ignore") || allowOff && kind.equals(OFF);
    }

    /** Reads any stored version (a missing "v" is version 1); unreadable entries are skipped. */
    static Map<String,Term> parse(String json) {return parse(json,MAX_PACK,false);}

    private static Map<String,Term> parse(String json,int limit,boolean allowOff) {
        Map<String,Term> out=new LinkedHashMap<>();
        try {
            JSONObject root=new JSONObject(json==null||json.isEmpty()?"{}":json);
            JSONArray list=root.optJSONArray("terms");
            if (list==null) return out;
            for (int i=0;i<list.length() && out.size()<limit;i++) {
                JSONObject o=list.optJSONObject(i);
                if (o==null) continue;
                String text=o.optString("t"), kind=o.optString("k");
                if (key(text).length()<2 || !kindOk(kind,allowOff)) continue;
                out.put(key(text),new Term(text,kind,o.optString("v"),o.optString("l")));
            }
        } catch (Exception unreadable) {/* start empty rather than fail */}
        return out;
    }

    @SuppressWarnings("deprecation")
    private static SharedPreferences prefs(Context c) {return c.getApplicationContext().getSharedPreferences(PREFS,Context.MODE_PRIVATE|Context.MODE_MULTI_PROCESS);}

    /** In-memory reset (tests). */
    static synchronized void clear() {personal=new LinkedHashMap<>();pack=Snapshot.EMPTY;previous=null;terms=new LinkedHashMap<>();}

    /** In-memory install as the player's own words (rule-pack verification / tests); does not touch SharedPreferences. */
    static synchronized void install(Map<String,Term> map) {
        personal=map==null?new LinkedHashMap<>():new LinkedHashMap<>(map);
        pack=Snapshot.EMPTY;previous=null;
        terms=merge(pack,personal);
    }

    // ---- storage: one value, written atomically

    private static JSONObject snapshotJson(Snapshot s) throws org.json.JSONException {
        return toJson(s.terms).put("version",s.version).put("sha",s.sha).put("at",s.importedAt);
    }

    private static Snapshot snapshotOf(JSONObject o) {
        if (o==null) return null;
        Map<String,Term> t=parse(o.toString(),MAX_PACK,false);
        return new Snapshot(o.optInt("version",0),o.optString("sha",""),o.optLong("at",0),t);
    }

    /** Pure: the stored state as JSON (layers kept apart). */
    static String stateJson(Map<String,Term> own,Snapshot current,Snapshot before) {
        try {
            JSONObject root=new JSONObject().put("s",2).put("personal",toJson(own).getJSONArray("terms")).put("pack",snapshotJson(current));
            if (before!=null) root.put("previous",snapshotJson(before));
            return root.toString();
        } catch (org.json.JSONException impossible) {throw new IllegalStateException(impossible);}
    }

    static synchronized void load(Context context) {
        SharedPreferences p=prefs(context);
        String state=p.getString("state","");
        if (!state.isEmpty()) {loadState(state);return;}
        // v1: one merged list + the keys the last pack brought
        Map<String,Term> merged=parse(p.getString("json",""),MAX_PACK,false);
        java.util.Set<String> fromPack=new java.util.HashSet<>();
        try {JSONArray keys=new JSONArray(p.getString("pack_terms","[]")); for (int i=0;i<keys.length();i++) fromPack.add(keys.getString(i));} catch (Exception ignored) {}
        Map<String,Term> own=new LinkedHashMap<>(), packed=new LinkedHashMap<>();
        for (Map.Entry<String,Term> e:merged.entrySet()) (fromPack.contains(e.getKey())?packed:own).put(e.getKey(),e.getValue());
        personal=own;
        pack=packed.isEmpty()?Snapshot.EMPTY:new Snapshot(p.getInt("pack_version",0),sha(packed),System.currentTimeMillis(),packed);
        previous=null;
        if (!merged.isEmpty()) p.edit().putString("state",stateJson(personal,pack,previous)).remove("json").remove("pack_terms").remove("pack_version").commit();
        terms=merge(pack,personal);
    }

    /** All layers from a stored state, in memory (what {@link #load} does; tests use it without SharedPreferences). */
    static synchronized void loadState(String state) {
        Object[] layers=readState(state);
        @SuppressWarnings("unchecked") Map<String,Term> own=(Map<String,Term>)layers[0];
        personal=own;pack=(Snapshot)layers[1];previous=(Snapshot)layers[2];
        terms=merge(pack,personal);
    }

    /** Pure: the stored state → {personal, pack, previous}; unreadable → empty layers (never a crash at start). */
    static Object[] readState(String state) {
        try {
            JSONObject root=new JSONObject(state);
            Map<String,Term> own=parse(new JSONObject().put("terms",root.optJSONArray("personal")).toString(),MAX+MAX_PACK,true);
            Snapshot current=snapshotOf(root.optJSONObject("pack"));
            return new Object[]{own,current==null?Snapshot.EMPTY:current,snapshotOf(root.optJSONObject("previous"))};
        } catch (Exception unreadable) {return new Object[]{new LinkedHashMap<String,Term>(),Snapshot.EMPTY,null};}
    }

    /** Pure (tests): the words in effect after a restart with this stored state. */
    @SuppressWarnings("unchecked")
    static Map<String,Term> effective(String state) {Object[] l=readState(state);return merge((Snapshot)l[1],(Map<String,Term>)l[0]);}

    private static boolean persist(Context context,Map<String,Term> own,Snapshot current,Snapshot before) {
        return prefs(context).edit().putString("state",stateJson(own,current,before)).commit();
    }

    /** Stores an explicit choice; returns an error text or null. */
    static synchronized String add(Context context,Term term) {
        String why=refuse(term.text);
        if (why!=null) return why;
        Map<String,Term> next=new LinkedHashMap<>(personal);
        next.put(key(term.text),term);
        if (!persist(context,next,pack,previous)) return "存檔失敗，沒有改動";
        personal=next;
        terms=merge(pack,personal);
        return null;
    }

    /** The player removes a word: their own is deleted; a pack word is hidden for good (a newer pack does not bring it back). */
    static synchronized void remove(Context context,String text) {
        String k=key(text);
        Map<String,Term> next=new LinkedHashMap<>(personal);
        next.remove(k);
        if (pack.terms.containsKey(k)) next.put(k,new Term(text,OFF,"",""));
        if (persist(context,next,pack,previous)) {personal=next;terms=merge(pack,personal);}
    }

    /** 全部清除: the player's words and the pack (the pack is kept as 上一版, so it can be brought back). */
    static synchronized void clear(Context context) {
        Snapshot before=pack==Snapshot.EMPTY?previous:pack;
        Map<String,Term> none=new LinkedHashMap<>();
        if (persist(context,none,Snapshot.EMPTY,before)) {personal=none;pack=Snapshot.EMPTY;previous=before;terms=new LinkedHashMap<>();}
    }

    static List<Term> list() {return new ArrayList<>(terms.values());}

    // ---- rule packs (教學聊天室 → verified rules only)

    /** What a pack contained: accepted terms, one line per refused entry, the pack metadata. */
    static final class PackResult {
        final Map<String,Term> accepted=new LinkedHashMap<>();
        final List<String> refused=new ArrayList<>();
        int version, builtIn;
        /** meta.count／meta.total when the pack says them (−1 = not given): a pack with fewer terms than it claims is incomplete. */
        int count=-1, total=-1;
        boolean incomplete;
        String sha="";
        /** Problems that make the whole pack unusable (everything refused except words the app already knows). */
        boolean fatal() {return refused.size()>builtIn || incomplete || version<=0 || accepted.size()>MAX_PACK;}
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
            if (meta!=null) {
                out.count=meta.optInt("count",-1);
                out.total=meta.optInt("total",-1);
                out.incomplete=out.count>=0 && out.count!=list.length() || out.total>=0 && out.total>list.length() || meta.has("complete") && !meta.optBoolean("complete");
            }
            for (int i=0;i<list.length();i++) {
                JSONObject o=list.optJSONObject(i);
                if (o==null) {out.refused.add("第 "+(i+1)+" 條不是物件");continue;}
                String text=o.optString("t"), kind=o.optString("k"), value=o.optString("v"), label=o.optString("l");
                String why=null;
                if (key(text).length()<2) why="詞太短";
                else if (key(text).length()>12) why="詞太長";
                else if (TradeFinder.isBuiltIn(key(text))) {why="這個詞本來就懂";out.builtIn++;}
                else if (!knownValue(kind,value)) why="App 不認得 "+kind+"「"+value+"」";
                else if (out.accepted.size()>=MAX_PACK) why="超過上限 "+MAX_PACK;
                if (why!=null) {out.refused.add("「"+text+"」"+why);continue;}
                out.accepted.put(key(text),new Term(text,kind,value,label.isEmpty()?text:label));
            }
            out.sha=sha(out.accepted);
        } catch (Exception unreadable) {out.refused.add("讀不懂這份規則包（需要 JSON）");}
        return out;
    }

    /** Content hash of a pack's terms (order-independent), to tell 「same version, same content」 from a conflict. */
    static String sha(Map<String,Term> map) {
        java.util.List<String> rows=new ArrayList<>();
        for (Map.Entry<String,Term> e:map.entrySet()) rows.add(e.getKey()+"\t"+e.getValue().kind+"\t"+e.getValue().value+"\t"+e.getValue().label);
        java.util.Collections.sort(rows);
        try {
            java.security.MessageDigest d=java.security.MessageDigest.getInstance("SHA-256");
            byte[] h=d.digest(String.join("\n",rows).getBytes(java.nio.charset.StandardCharsets.UTF_8));
            StringBuilder hex=new StringBuilder();
            for (int i=0;i<8;i++) hex.append(String.format("%02x",h[i]));
            return hex.toString();
        } catch (java.security.NoSuchAlgorithmException impossible) {throw new IllegalStateException(impossible);}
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

    /** Pure decision for a checked pack against the current one: null = apply, else why nothing changes. */
    static String decide(PackResult incoming,Snapshot current) {
        if (incoming.refused.size()>incoming.builtIn) return "匯入失敗，手機上的規則沒有改動："+firstProblem(incoming);
        if (incoming.version<=0) return "匯入失敗，手機上的規則沒有改動：規則包沒有版本號";
        if (incoming.incomplete) return "匯入失敗，手機上的規則沒有改動：規則包不完整（應有 "+Math.max(incoming.count,incoming.total)+" 條，只收到 "+(incoming.accepted.size()+incoming.refused.size())+" 條）";
        if (incoming.accepted.size()>MAX_PACK) return "匯入失敗：超過上限 "+MAX_PACK+" 條";
        if (incoming.version<current.version) return "這份規則包 v"+incoming.version+" 比手機上的 v"+current.version+" 舊，沒有覆蓋";
        if (incoming.version==current.version) return incoming.sha.equals(current.sha)?"規則包 v"+current.version+" 已是最新"
            :"規則包 v"+incoming.version+" 和手機上同版本但內容不同，沒有覆蓋（請聊天室重新發布新版本）";
        return null;
    }

    private static String firstProblem(PackResult r) {
        for (String why:r.refused) if (!why.endsWith("這個詞本來就懂")) return why+(r.refused.size()-r.builtIn>1?" 等 "+(r.refused.size()-r.builtIn)+" 條":"");
        return r.refused.isEmpty()?"":r.refused.get(0);
    }

    /**
     * Applies a verified pack as a whole: words the previous pack had and this one does not are gone (that is how a revoke
     * reaches the phone); the player's own words are untouched and still win. Returns a one-line summary for a Toast.
     */
    static synchronized String importPack(Context context,String json) {
        PackResult incoming=readPack(json);
        String no=decide(incoming,pack);
        if (no!=null) return no;
        Snapshot next=new Snapshot(incoming.version,incoming.sha,System.currentTimeMillis(),incoming.accepted);
        int added=0, removed=0, shadowed=0;
        for (String k:next.terms.keySet()) {if (!pack.terms.containsKey(k)) added++; if (personal.containsKey(k)) shadowed++;}
        for (String k:pack.terms.keySet()) if (!next.terms.containsKey(k)) removed++;
        if (!persist(context,personal,next,pack)) return "匯入失敗：存檔失敗，沒有改動";
        previous=pack;
        pack=next;
        terms=merge(pack,personal);
        return "規則包 v"+next.version+"：新增 "+added+"、移除 "+removed+(shadowed>0?"、"+shadowed+" 個用你自己教的":"")
            +(incoming.builtIn>0?"、"+incoming.builtIn+" 個本來就懂":"");
    }

    /** 回復上一版規則包 (the player's own words untouched). */
    static synchronized String rollBack(Context context) {
        if (previous==null) return "沒有上一版可以回復";
        Snapshot back=previous;
        if (!persist(context,personal,back,pack)) return "回復失敗：存檔失敗，沒有改動";
        previous=pack;
        pack=back;
        terms=merge(pack,personal);
        return "已回復規則包 v"+back.version;
    }
}
