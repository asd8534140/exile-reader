package tw.poepocket.reader;

import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.net.Uri;
import android.content.ContentValues;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteOpenHelper;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;

final class PersonalEntries {
    private static final String KEY = "personal_entries";
    private final Context context;
    private static Database sharedDatabase;
    private final Database database;

    private static final class Database extends SQLiteOpenHelper {
        private final SharedPreferences legacy;

        Database(Context context) {
            super(context,"personal.db",null,1);
            legacy=context.getSharedPreferences("reader",Context.MODE_PRIVATE);
        }

        @Override public void onCreate(SQLiteDatabase db) {
            db.execSQL("CREATE TABLE notes (id TEXT PRIMARY KEY, title TEXT NOT NULL, keywords TEXT NOT NULL, "
                +"body TEXT NOT NULL, image TEXT NOT NULL, edited INTEGER NOT NULL)");
            db.execSQL("CREATE VIRTUAL TABLE note_text USING fts4(id, terms, tokenize=unicode61)");
            try {
                JSONArray legacyNotes=new JSONArray(legacy.getString(KEY,"[]"));
                long edited=System.currentTimeMillis();
                for(int i=0;i<legacyNotes.length();i++) {
                    JSONObject row=legacyNotes.optJSONObject(i);
                    if (row==null || row.optString("id").isEmpty() || row.optString("title").isEmpty()) continue;
                    write(db,new Note(row.optString("id"),row.optString("title"),row.optString("keywords"),
                        row.optString("body"),row.optString("image")),edited-i);
                }
            } catch (JSONException ignored) {
                // The original preference remains available if legacy data needs recovery.
            }
        }

        @Override public void onUpgrade(SQLiteDatabase db,int oldVersion,int newVersion) {}
    }

    static final class Note {
        final String id;
        final String title;
        final String keywords;
        final String body;
        final String image;

        Note(String id, String title, String keywords, String body, String image) {
            this.id = id;
            this.title = title;
            this.keywords = keywords;
            this.body = body;
            this.image = image;
        }
        Poedb.Entry entry() {
            return Poedb.Entry.local(id,title,keywords);
        }
    }

    PersonalEntries(Context context) {
        this.context = context;
        synchronized(PersonalEntries.class) {
            if (sharedDatabase==null) sharedDatabase=new Database(context.getApplicationContext());
            database=sharedDatabase;
        }
    }

    List<Note> all() {
        List<Note> notes=new ArrayList<>();
        try (Cursor rows=database.getReadableDatabase().rawQuery(
                "SELECT id,title,keywords,body,image FROM notes ORDER BY edited DESC",null)) {
            while(rows.moveToNext()) notes.add(read(rows));
        }
        return notes;
    }

    Note get(String id) {
        if(id==null) return null;
        try (Cursor r=database.getReadableDatabase().rawQuery("SELECT id,title,keywords,body,image FROM notes WHERE id=?",
                new String[]{id})) {
            return r.moveToFirst()?read(r):null;
        }
    }

    List<Poedb.Entry> searchEntries() {
        List<Poedb.Entry> entries = new ArrayList<>();
        try(Cursor rows=database.getReadableDatabase().rawQuery(
                "SELECT id,title,keywords FROM notes ORDER BY edited DESC",null)) {
            while(rows.moveToNext()) entries.add(Poedb.Entry.local(rows.getString(0),rows.getString(1),rows.getString(2)));
        }
        return entries;
    }

    List<Poedb.Entry> findEntries(String term) {
        List<Poedb.Entry> matches=Poedb.personalMatches(term,searchEntries());
        java.util.Set<String> seen=new java.util.HashSet<>();
        for(Poedb.Entry entry:matches) seen.add(entry.noteId);
        String words=indexText(term);
        if (words.isEmpty()) return matches;
        try(Cursor rows=database.getReadableDatabase().rawQuery(
                "SELECT notes.id,notes.title,notes.keywords FROM note_text JOIN notes ON note_text.id=notes.id "
                +"WHERE note_text MATCH ? ORDER BY notes.edited DESC LIMIT 35",new String[]{"\""+words+"\""})) {
            while (rows.moveToNext()) if (seen.add(rows.getString(0))) {
                matches.add(Poedb.Entry.local(rows.getString(0),rows.getString(1),rows.getString(2)));
            }
        }
        return matches;
    }

    void save(Note note) {
        Note previous = get(note.id);
        writeAll(java.util.Collections.singletonList(note));
        if (previous!=null && !previous.image.equals(note.image)) releaseIfUnused(previous.image,all());
    }

    void delete(Note note) {
        SQLiteDatabase db=database.getWritableDatabase();
        db.beginTransaction();
        try {
            db.delete("notes","id=?",new String[]{note.id});
            db.delete("note_text","id=?",new String[]{note.id});
            db.setTransactionSuccessful();
        } finally {db.endTransaction();}
        releaseIfUnused(note.image,all());
    }

    void writeAll(List<Note> notes) {
        SQLiteDatabase db=database.getWritableDatabase();
        db.beginTransaction();
        try {
            long edited=System.currentTimeMillis();
            for (Note note : notes) {
                write(db,note,edited--);
            }
            db.setTransactionSuccessful();
        } finally {db.endTransaction();}
    }

    private static void write(SQLiteDatabase db,Note note,long edited) {
        ContentValues fields=new ContentValues();
        fields.put("id",note.id);
        fields.put("title",note.title);
        fields.put("keywords",note.keywords);
        fields.put("body",note.body);
        fields.put("image",note.image);
        fields.put("edited",edited);
        db.replaceOrThrow("notes",null,fields);
        db.delete("note_text","id=?",new String[]{note.id});
        ContentValues index=new ContentValues();
        index.put("id",note.id);
        index.put("terms",indexText(note.title+" "+note.keywords+" "+note.body));
        db.insertOrThrow("note_text",null,index);
    }

    private static Note read(Cursor row) {
        return new Note(row.getString(0),row.getString(1),row.getString(2),row.getString(3),row.getString(4));
    }

    private static String indexText(String value) {
        String folded=ReaderTerms.foldHan(value).toLowerCase(java.util.Locale.ROOT);
        return folded.replaceAll("(\\p{IsHan})"," $1 ").replaceAll("[^\\p{L}\\p{N}]+"," ").trim();
    }

    private void releaseIfUnused(String image, List<Note> notes) {
        if (image.isEmpty()) return;
        for (Note note : notes) if (note.image.equals(image)) return;
        try {
            context.getContentResolver().releasePersistableUriPermission(Uri.parse(image),Intent.FLAG_GRANT_READ_URI_PERMISSION);
        } catch (SecurityException ignored) {}
    }

    static Bitmap image(Context context, String image) throws IOException {
        Uri uri = Uri.parse(image);
        if (!"content".equals(uri.getScheme())) throw new IOException("圖片來源無效。");
        BitmapFactory.Options options = new BitmapFactory.Options();
        options.inJustDecodeBounds = true;
        try (InputStream input = context.getContentResolver().openInputStream(uri)) {
            BitmapFactory.decodeStream(input,null,options);
        }
        if (options.outWidth<1 || options.outHeight<1) throw new IOException("無法辨識圖片。");
        options.inSampleSize = 1;
        while (Math.max(options.outHeight,options.outWidth)/options.inSampleSize>2560) options.inSampleSize*=2;
        options.inJustDecodeBounds = false;
        try (InputStream input = context.getContentResolver().openInputStream(uri)) {
            Bitmap imageBitmap = BitmapFactory.decodeStream(input,null,options);
            if (imageBitmap==null) throw new IOException("圖片無法載入。");
            return imageBitmap;
        }
    }
}
