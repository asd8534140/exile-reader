package tw.poepocket.reader;

import android.content.Context;
import android.content.SharedPreferences;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import org.json.JSONObject;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/** Version-2 pure package slot. Independent of the shared search parser. */
final class PureBrainStore {
    private static final long MAX_CATALOG=48L*1024*1024;
    private static final long MAX_ZIP=20L*1024*1024;
    private static final Set<String> FILES=new HashSet<>(java.util.Arrays.asList(
        "manifest.json","catalog.sqlite","catalog.lock.json","freeze.json","sources.tsv","grammar.json",
        "LICENSE-PathOfBuilding.md","LICENSE-ExileAppraiser.txt","LICENSE-Awakened-PoE-Trade.txt","NOTICE.md"));
    private final File dir;
    private final SharedPreferences prefs;

    PureBrainStore(Context context) {
        dir=new File(context.getNoBackupFilesDir(),"pure_brain_330");
        prefs=context.getSharedPreferences("pure_brain_330_selection",Context.MODE_PRIVATE);
    }

    private String current() {return prefs.getString("current","");}
    private String previous() {return prefs.getString("previous","");}
    boolean installed() {return catalogExists(current());}
    boolean hasPrevious() {return catalogExists(previous());}
    String installedHash() {String hash=current();return catalogExists(hash)?hash:"";}

    private boolean catalogExists(String hash) {
        File candidate=file(hash);
        return candidate!=null && candidate.isFile();
    }

    private File file(String key) {
        return key.matches("[a-f0-9]{64}")?new File(dir,key+".sqlite"):null;
    }

    String importZip(InputStream source) throws Exception {
        if (!dir.isDirectory() && !dir.mkdirs()) throw new IOException("catalog directory");
        File archive=File.createTempFile("pure-",".zip.part",dir);
        File db=File.createTempFile("pure-",".sqlite.part",dir);
        try {
            try (OutputStream out=Files.newOutputStream(archive.toPath())) {copy(source,out,MAX_ZIP);}
            Set<String> seen=new HashSet<>();
            JSONObject manifest=null;
            String sha=null;
            try (ZipInputStream zip=new ZipInputStream(Files.newInputStream(archive.toPath()))) {
                for (ZipEntry e;(e=zip.getNextEntry())!=null;) {
                    String name=e.getName();
                    if (e.isDirectory() || !FILES.contains(name) || !seen.add(name)) throw new IOException("unsupported ZIP entry");
                    if (name.equals("catalog.sqlite")) {
                        try (OutputStream out=Files.newOutputStream(db.toPath())) {sha=copy(zip,out,MAX_CATALOG);}
                    } else {
                        ByteArrayOutputStream out=new ByteArrayOutputStream();
                        copy(zip,out,128*1024L);
                        if ("manifest.json".equals(name)) manifest=new JSONObject(out.toString("UTF-8"));
                    }
                    zip.closeEntry();
                }
            }
            if (manifest==null || sha==null || manifest.getInt("format")!=2 || !"gpt-pure".equals(manifest.getString("profile"))
                    || !"POE1".equals(manifest.getString("game")) || !"3.30".equals(manifest.getString("game_version"))
                    || !sha.equals(manifest.getString("catalog_sha256"))) {
                throw new IOException("catalog manifest");
            }
            String version=manifest.getString("version");
            if (!version.matches("[A-Za-z0-9._-]{1,64}")) throw new IOException("invalid version name");
            validate(db);
            String old=current(), older=previous();
            if (sha.equals(old)) return version;
            File approved=file(sha);
            Files.move(db.toPath(),approved.toPath(),StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING);
            if (!prefs.edit().putString("current",sha).putString("previous",old).commit()) {
                prefs.edit().putString("current",old).putString("previous",older).commit();
                if (!sha.equals(older)) Files.deleteIfExists(approved.toPath());
                throw new IOException("catalog selection");
            }
            File obsolete=file(older);
            if (obsolete!=null && !older.equals(sha) && !older.equals(old)) obsolete.delete();
            return version;
        } finally {
            archive.delete();db.delete();
        }
    }

    void restore() throws IOException {
        String target=previous(), old=current();
        File db=file(target);
        if (db==null || !db.isFile()) throw new IOException("no previous database");
        validate(db);
        if (!prefs.edit().putString("current",target).putString("previous",old).commit()) {
            prefs.edit().putString("current",old).putString("previous",target).commit();
            throw new IOException("catalog selection");
        }
    }

    private static void validate(File file) throws IOException {
        try (SQLiteDatabase db=open(file)) {
            if (db.getVersion()!=2) throw new IOException("wrong database version");
            Set<String> required=new HashSet<>(java.util.Arrays.asList("items","stats","terms","paired_entities","mechanics"));
            try (Cursor c=db.rawQuery("SELECT type,name,sql FROM sqlite_master WHERE name NOT LIKE 'sqlite_%'",null)) {
                while (c.moveToNext()) {
                    String type=c.getString(0), sql=c.getString(2);
                    if ((!type.equals("table") && !type.equals("index")) || sql==null
                        || sql.toLowerCase(Locale.ROOT).contains("virtual table")) throw new IOException("unexpected database schema");
                    if (type.equals("table")) required.remove(c.getString(1));
                }
            }
            if (!required.isEmpty()) throw new IOException("incomplete catalog table");
            try (Cursor c=db.rawQuery("PRAGMA quick_check",null)) {
                if (!c.moveToFirst() || !"ok".equals(c.getString(0))) throw new IOException("damaged database");
            }
        } catch (RuntimeException error) {throw new IOException("unreadable catalog",error);}
    }

    private static SQLiteDatabase open(File file) {
        return SQLiteDatabase.openDatabase(file.getPath(),null,SQLiteDatabase.OPEN_READONLY|SQLiteDatabase.NO_LOCALIZED_COLLATORS);
    }

    /** Opens only the selected GPT catalog. The caller owns the connection. */
    SQLiteDatabase openActiveCatalog() throws IOException {
        File selected=file(current());
        if (selected==null || !selected.isFile()) throw new IOException("no GPT catalog installed");
        try {return open(selected);}
        catch (RuntimeException error) {throw new IOException("cannot open GPT catalog",error);}
    }

    List<String> lookup(String input,String realm) throws IOException {
        String key=key(input);
        if (key.isEmpty()) return Collections.emptyList();
        try (SQLiteDatabase db=openActiveCatalog()) {
            List<String> rows=new ArrayList<>();
            try (Cursor c=db.rawQuery("SELECT DISTINCT name,base,kind FROM items WHERE realm=? AND name_key=? LIMIT 20",new String[]{realm,key})) {
                while (c.moveToNext()) rows.add(c.getString(0)+(c.getString(2).equals("unique")?" · "+c.getString(1):""));
            }
            if (!rows.isEmpty()) return rows;
            boolean blocked=false;
            Set<String> candidates=new java.util.LinkedHashSet<>();
            try (Cursor c=db.rawQuery("SELECT DISTINCT kind,target,canonical,status,note FROM terms WHERE key=? LIMIT 20",new String[]{key})) {
                while (c.moveToNext()) {
                    String kind=c.getString(0), status=c.getString(3);
                    if (status.equals("active") && (kind.equals("unique") || kind.equals("base"))) {
                        String name=realm.equals("en")?c.getString(1):c.getString(2);
                        try (Cursor item=db.rawQuery("SELECT DISTINCT name,base FROM items WHERE realm=? AND name=? AND kind=? LIMIT 10",
                                new String[]{realm,name,kind})) {
                            while (item.moveToNext()) rows.add(item.getString(0)+" · "+item.getString(1));
                        }
                    } else if (status.equals("active") && kind.equals("stat")) {
                        try (Cursor stat=db.rawQuery("SELECT text FROM stats WHERE realm=? AND id=?",
                                new String[]{realm,c.getString(1)})) {
                            if (stat.moveToFirst()) rows.add(stat.getString(0));
                        }
                    } else if (status.equals("context")) {
                        try (Cursor context=db.rawQuery("SELECT facts FROM mechanics WHERE key=? LIMIT 3",new String[]{c.getString(1)})) {
                            while (context.moveToNext()) rows.add(context.getString(0));
                        }
                    } else if (status.startsWith("hold")) {
                        blocked=true;
                        if (status.equals("hold-ambiguous") && (kind.equals("unique") || kind.equals("base"))) {
                            String name=realm.equals("en")?c.getString(1):c.getString(2);
                            try (Cursor item=db.rawQuery("SELECT 1 FROM items WHERE realm=? AND name=? AND kind=? LIMIT 1",
                                    new String[]{realm,name,kind})) {
                                if (item.moveToFirst()) candidates.add(name);
                            }
                        }
                    } else if (!c.getString(4).isEmpty()) rows.add(c.getString(4));
                }
            }
            if (rows.isEmpty() && blocked) {
                rows.add("這個說法需要確認。請試正式名稱。");
                for (String candidate:candidates) rows.add("候選名稱："+candidate);
            }
            return new ArrayList<>(new java.util.LinkedHashSet<>(rows));
        }
    }

    private static String key(String s) {
        return Normalizer.normalize(s,Normalizer.Form.NFKC).toLowerCase(Locale.ROOT)
            .replaceAll("[\\s'’‘‐‑–_．·.]+","");
    }

    private static String copy(InputStream in,OutputStream out,long maximum) throws Exception {
        MessageDigest sha=MessageDigest.getInstance("SHA-256");
        byte[] buffer=new byte[32768];
        long n=0;
        for (int got;(got=in.read(buffer))!=-1;) {
            n+=got;
            if (n>maximum) throw new IOException("input too large");
            out.write(buffer,0,got);
            sha.update(buffer,0,got);
        }
        StringBuilder result=new StringBuilder();
        for (byte b:sha.digest()) result.append(Character.forDigit((b>>>4)&15,16)).append(Character.forDigit(b&15,16));
        return result.toString();
    }
}
