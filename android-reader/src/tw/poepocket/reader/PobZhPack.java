package tw.poepocket.reader;

import android.content.Context;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import org.json.JSONObject;

/**
 * 使用者自己匯入的 PoB 繁中語言包（天賦部分，GPT #7249091444）：格式同 pob-bench/lang/zh-Hant-TW 的
 * {meta:{game, locale, pobCommit, treeVersion, packVersion}, exact:{英文原文: 繁中}}，可以直接選 tree.json，或整個語言包 ZIP（取裡面的 tree.json）。
 * 只做逐字（exact）對照；meta 的 PoB commit 必須是 App 釘的 5606cc64（天賦資料同一版），否則整包拒絕、手機上的不變。
 * 存在 App 私有資料夾，不進 APK、不上傳、不分享（私人包不放朋友版）。
 */
final class PobZhPack {
    static final String PINNED_COMMIT="5606cc64";
    static final int MAX_BYTES=24*1024*1024;

    static final class Result {
        final Map<String,String> exact;
        final String problem;     // null = usable
        final int packVersion;
        /** The version as the pack writes it (「0.9」), for display. */
        String label="";
        final String source;      // the file name inside the ZIP, or "tree.json"
        Result(Map<String,String> exact,String problem,int packVersion,String source) {this.exact=exact;this.problem=problem;this.packVersion=packVersion;this.source=source;}
    }

    private static volatile Map<String,String> tree;

    private PobZhPack() {}

    /** Pure: check one tree JSON. */
    static Result read(String json,String source) {return read(json,source,null);}

    /**
     * @param manifest the ZIP's MANIFEST.json (PobBench private pack format: schemaVersion 1, locale, pobCommit, version,
     *                 files{name:{bytes, sha256}}), used when tree.json carries no meta of its own; null for a plain file
     */
    static Result read(String json,String source,JSONObject manifest) {
        Map<String,String> exact=new HashMap<>();
        try {
            JSONObject root=new JSONObject(json);
            JSONObject meta=root.optJSONObject("meta");
            if (meta==null && manifest!=null) meta=new JSONObject().put("game","poe1").put("locale",manifest.optString("locale"))
                .put("pobCommit",manifest.optString("pobCommit")).put("packVersion",manifest.optInt("packVersion",parseVersion(manifest.optString("version")))).put("version",manifest.optString("version"));
            if (meta==null) return new Result(exact,"缺少 meta（不是 PoB 語言包格式）",0,source);
            String game=meta.optString("game","poe1"), locale=meta.optString("locale",""), commit=meta.optString("pobCommit","");
            if (!game.equals("poe1")) return new Result(exact,"不是 PoE1 的語言包（"+game+"）",0,source);
            if (!locale.equalsIgnoreCase("zh-Hant-TW")) return new Result(exact,"語系不是 zh-Hant-TW（"+locale+"）",0,source);
            if (!commit.startsWith(PINNED_COMMIT)) return new Result(exact,"PoB 版本不同（"+(commit.isEmpty()?"沒寫":commit.substring(0,Math.min(8,commit.length())))+"，App 用 "+PINNED_COMMIT+"）",0,source);
            JSONObject map=root.optJSONObject("exact");
            if (map==null || map.length()==0) return new Result(exact,"沒有 exact 對照",0,source);
            for (Iterator<String> keys=map.keys();keys.hasNext();) {
                String en=keys.next();
                Object zh=map.opt(en);
                if (!(zh instanceof String)) return new Result(new HashMap<>(),"「"+en+"」的譯文不是文字",0,source);
                if (!((String)zh).trim().isEmpty()) exact.put(en,(String)zh);
            }
            if (exact.isEmpty()) return new Result(exact,"exact 對照都是空的",0,source);
            Result ok=new Result(exact,null,meta.optInt("packVersion",0),source);
            ok.label=meta.optString("version",String.valueOf(ok.packVersion));
            return ok;
        } catch (org.json.JSONException bad) {return new Result(exact,"不是 JSON",0,source);}
    }

    /**
     * Pure: a ZIP language pack → its tree.json (with MANIFEST.json: size and SHA-256 must match what it lists);
     * a plain JSON file as it is.
     */
    static Result readFile(byte[] data) {
        if (data.length>=2 && data[0]=='P' && data[1]=='K') {
            try (ZipInputStream zip=new ZipInputStream(new java.io.ByteArrayInputStream(data))) {
                StringBuilder seen=new StringBuilder();
                byte[] tree=null, manifest=null;
                String treeName="";
                for (ZipEntry e;(e=zip.getNextEntry())!=null;) {
                    String name=e.getName();
                    if (e.isDirectory()) continue;
                    if (name.contains("..")) return new Result(new HashMap<>(),"ZIP 裡有不安全的檔名",0,"");
                    String base=name.substring(name.lastIndexOf('/')+1);
                    if (base.equalsIgnoreCase("tree.json")) {tree=readAll(zip);treeName=name;}
                    else if (base.equals("MANIFEST.json")) manifest=readAll(zip);
                    else if (name.endsWith(".json")) seen.append(seen.length()==0?"":"、").append(base);
                }
                if (tree==null) return new Result(new HashMap<>(),"ZIP 裡沒有 tree.json"+(seen.length()==0?"":"（只有 "+seen+"）"),0,"");
                JSONObject m=null;
                if (manifest!=null) {
                    try {
                        m=new JSONObject(new String(manifest,StandardCharsets.UTF_8));
                        JSONObject listed=m.optJSONObject("files")==null?null:m.getJSONObject("files").optJSONObject("tree.json");
                        if (listed==null) return new Result(new HashMap<>(),"MANIFEST 沒有列出 tree.json",0,treeName);
                        if (listed.optLong("bytes",-1)!=tree.length) return new Result(new HashMap<>(),"tree.json 大小和 MANIFEST 不符",0,treeName);
                        if (!listed.optString("sha256").equalsIgnoreCase(sha256(tree))) return new Result(new HashMap<>(),"tree.json 的 SHA-256 和 MANIFEST 不符",0,treeName);
                    } catch (org.json.JSONException bad) {return new Result(new HashMap<>(),"MANIFEST.json 讀不出來",0,treeName);}
                }
                return read(new String(tree,StandardCharsets.UTF_8),treeName,m);
            } catch (IOException bad) {return new Result(new HashMap<>(),"ZIP 讀不出來",0,"");}
        }
        return read(new String(data,StandardCharsets.UTF_8),"tree.json");
    }

    static String sha256(byte[] data) {
        try {
            StringBuilder hex=new StringBuilder();
            for (byte b:java.security.MessageDigest.getInstance("SHA-256").digest(data)) hex.append(String.format("%02x",b));
            return hex.toString();
        } catch (java.security.NoSuchAlgorithmException impossible) {throw new IllegalStateException(impossible);}
    }

    /** "0.9" → 9, "1.2" → 12, "3" → 3; unreadable → 0 (shown only). */
    private static int parseVersion(String v) {
        String digits=v==null?"":v.replaceAll("[^0-9]","");
        try {return digits.isEmpty()?0:Integer.parseInt(digits.length()>6?digits.substring(0,6):digits);} catch (NumberFormatException bad) {return 0;}
    }

    private static byte[] readAll(InputStream in) throws IOException {
        ByteArrayOutputStream out=new ByteArrayOutputStream();
        byte[] buf=new byte[16384];
        for (int n;(n=in.read(buf))>0;) {
            out.write(buf,0,n);
            if (out.size()>MAX_BYTES) throw new IOException("too large");
        }
        return out.toByteArray();
    }

    private static File file(Context context) {return new File(new File(context.getFilesDir(),"pob-zh"),"tree.json");}

    /** Checked as a whole, then written to a temp file and renamed: a bad file never replaces a working one. */
    static String importFile(Context context,InputStream in) {
        byte[] data;
        try {data=readAll(in);} catch (IOException bad) {return "讀不到檔案（或超過 24 MB）";}
        Result r=readFile(data);
        if (r.problem!=null) return "沒有匯入，手機上的對照不變："+r.problem;
        try {
            File target=file(context);
            File dir=target.getParentFile();
            if (!dir.isDirectory() && !dir.mkdirs()) return "沒有匯入：無法建立資料夾";
            File temp=new File(dir,"tree.json.tmp");
            JSONObject root=new JSONObject().put("meta",new JSONObject().put("game","poe1").put("locale","zh-Hant-TW")
                .put("pobCommit",PINNED_COMMIT).put("packVersion",r.packVersion).put("version",r.label).put("source",r.source)).put("exact",new JSONObject(r.exact));
            try (FileOutputStream out=new FileOutputStream(temp)) {
                out.write(root.toString().getBytes(StandardCharsets.UTF_8));
                out.getFD().sync();
            }
            if (!temp.renameTo(target)) {temp.delete();return "沒有匯入：寫入失敗";}
            tree=r.exact;
            return "已匯入天賦繁中對照 "+r.exact.size()+" 條（語言包 v"+r.label+"，只存在這支手機）";
        } catch (IOException | org.json.JSONException bad) {return "沒有匯入：寫入失敗";}
    }

    static void remove(Context context) {file(context).delete();tree=new HashMap<>();}

    /** The imported tree pack (empty when none); loaded once. */
    static Map<String,String> tree(Context context) {
        Map<String,String> t=tree;
        if (t!=null) return t;
        synchronized (PobZhPack.class) {
            if (tree!=null) return tree;
            Map<String,String> loaded=new HashMap<>();
            File f=file(context);
            if (f.isFile()) {
                try (InputStream in=new java.io.FileInputStream(f)) {
                    Result r=read(new String(readAll(in),StandardCharsets.UTF_8),"tree.json");
                    if (r.problem==null) loaded=r.exact;
                } catch (IOException ignored) {/* unreadable: as if none */}
            }
            tree=loaded;
            return loaded;
        }
    }

    /** In-memory install (tests). */
    static void install(Map<String,String> exact) {tree=exact==null?new HashMap<>():exact;}
}
