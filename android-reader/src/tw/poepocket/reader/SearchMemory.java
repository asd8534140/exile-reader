package tw.poepocket.reader;

import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteOpenHelper;
import java.util.ArrayList;
import java.util.List;

/**
 * 買裝的永久記憶：「玩家的寫法（簡寫／錯字）＝ 台服官方名稱」，存在手機本地 SQLite（覆蓋更新會保留）。
 * 在買裝結果按「更正」選好正確名稱後自動寫入；之後每次查詢都先套用，並一起交給 Gemini 當最高優先參考。
 */
final class SearchMemory extends SQLiteOpenHelper {

    /** 一條記憶。kind：item＝物品名稱、stat＝詞綴；type：詞綴類型（implicit＝瓦詞／隱性…）。 */
    static final class Rule {
        static final String ITEM = "item", STAT = "stat";
        final String source, target, kind, type;
        /** 存進來時的原文（舊版可能帶數字，刪除時要用）。 */
        final String raw;
        Rule(String source, String target, String kind, String type) {
            this.raw = source == null ? "" : source.trim();
            this.source = withoutNumbers(raw);
            this.target = target;
            this.kind = kind;
            this.type = type == null ? "" : type;
        }
        /** 比對用：去掉數字（「全抗70」與「全抗 45」都是「全抗」）。 */
        String key() { return OfficialTerms.nameKey(source); }
        String describe() {
            return source + " ＝ " + target + "（" + (ITEM.equals(kind) ? "物品" : GeminiSearch.typeLabel(type)) + "）";
        }
    }

    /**
     * 記憶只記關鍵詞：去掉數字和跟著數字的「以上／%／+」（「全抗70」→「全抗」、「生命100以上」→「生命」），
     * 以後輸入任何數字都能套用。整段都是數字就原樣保留。
     */
    static String withoutNumbers(String text) {
        String s = text == null ? "" : text.trim();
        String out = s.replaceAll("[+＋]?[0-9０-９]+(?:[.．][0-9０-９]+)?\\s*(?:以上|以下|％|%|點|\\+)?", "").replaceAll("\\s+", " ").trim();
        return out.isEmpty() ? s : out;
    }

    SearchMemory(Context context) {
        super(context.getApplicationContext(), "search_memory.db", null, 1);
    }

    @Override public void onCreate(SQLiteDatabase db) {
        db.execSQL("CREATE TABLE rules (skey TEXT PRIMARY KEY, source TEXT NOT NULL, target TEXT NOT NULL,"
            + " kind TEXT NOT NULL, type TEXT NOT NULL DEFAULT '', updated INTEGER NOT NULL)");
    }

    @Override public void onUpgrade(SQLiteDatabase db, int oldVersion, int newVersion) { }

    /** 新增或覆蓋（同一個寫法只留最新的一條）。 */
    void save(Rule rule) {
        if (rule.key().isEmpty()) return;
        ContentValues v = new ContentValues();
        v.put("skey", rule.key());
        v.put("source", rule.source);
        v.put("target", rule.target);
        v.put("kind", rule.kind);
        v.put("type", rule.type);
        v.put("updated", System.currentTimeMillis());
        getWritableDatabase().insertWithOnConflict("rules", null, v, SQLiteDatabase.CONFLICT_REPLACE);
    }

    void delete(Rule rule) {
        getWritableDatabase().delete("rules", "skey = ? OR skey = ?", new String[]{rule.key(), OfficialTerms.nameKey(rule.raw)});
    }

    /** 全部規則；寫法較長的排前面（「瓦免腐血」先於「腐血」）。 */
    List<Rule> all() {
        List<Rule> list = new ArrayList<>();
        try (Cursor c = getReadableDatabase().query("rules", new String[]{"source", "target", "kind", "type"},
                null, null, null, null, "length(skey) DESC, updated DESC")) {
            while (c.moveToNext()) list.add(new Rule(c.getString(0), c.getString(1), c.getString(2), c.getString(3)));
        }
        return list;
    }
}
