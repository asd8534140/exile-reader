package tw.poepocket.quickprice;

import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteOpenHelper;
import java.util.ArrayList;
import java.util.List;

/** 永久記憶：存在手機本地 SQLite 資料庫（解除安裝 App 才會消失）。 */
final class MemoryStore extends SQLiteOpenHelper {

    MemoryStore(Context context) {
        super(context.getApplicationContext(), "memory.db", null, 1);
    }

    @Override public void onCreate(SQLiteDatabase db) {
        db.execSQL("CREATE TABLE rules (skey TEXT PRIMARY KEY, source TEXT NOT NULL, target TEXT NOT NULL,"
            + " kind TEXT NOT NULL, type TEXT NOT NULL DEFAULT '', updated INTEGER NOT NULL)");
    }

    @Override public void onUpgrade(SQLiteDatabase db, int oldVersion, int newVersion) { }

    /** 新增或覆蓋一條規則（同一個寫法只會留最新的那一條）。 */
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
        getWritableDatabase().delete("rules", "skey = ?", new String[]{rule.key()});
    }

    /** 全部規則，較長的寫法排前面（避免「免腐血」被「腐血」搶先套用）。 */
    List<Rule> all() {
        List<Rule> list = new ArrayList<>();
        try (Cursor c = getReadableDatabase().query("rules", new String[]{"source", "target", "kind", "type"},
                null, null, null, null, "length(skey) DESC, updated DESC")) {
            while (c.moveToNext()) list.add(new Rule(c.getString(0), c.getString(1), c.getString(2), c.getString(3)));
        }
        return list;
    }
}
