package tw.poepocket.reader;

import android.content.Context;
import android.content.res.AssetManager;
import java.io.BufferedReader;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.IOException;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.LinkedHashMap;
import java.util.Map;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/** An optional, offline-after-install copy of the original licensed aboutme-pets sheets. */
final class ClaudePetPack {
    static final String REVISION="df864c0c7db75857854740b301f6677e50d0b29c";
    static final String SOURCE="https://github.com/hunmer/aboutme-pets/tree/"+REVISION+"/pets/claude";
    static final String LICENSE="https://creativecommons.org/licenses/by-nc-sa/4.0/";
    static final int ACTIONS=166, FILES=174;
    static final String IDLE="待机呼吸休闲", TAP="点击回应-元气挥手";
    private static final String RAW="https://raw.githubusercontent.com/hunmer/aboutme-pets/"+REVISION+"/pets/claude/";
    private static final String ACTIONS_PATH="pet/claude-actions.json", INDEX_PATH="pet/claude-index.tsv";
    static final long TAP_MS=500;
    private static final int TAP_FIRST_FRAME=42, TAP_FRAME_COUNT=6;
    static final List<String> BASE_IDS=java.util.Collections.unmodifiableList(java.util.Arrays.asList(
        IDLE,TAP,
        "被鼠标拖拽悬空反馈","原地小憩沉眠","工作状态-思考冒泡",
        "工作状态-忙碌点按","工作状态-雀跃庆祝","工作状态-垂头叹气冒汗",
        "东张西望","超大伸懒腰","哈欠连天",
        "揉眼睛","原地敲击桌面互动","转手腕",
        "冲可可","撸猫","转笔",
        "原地漂浮踏步","点击回应-开心跃动","淑女屈膝礼"));
    private static volatile boolean working, paused;
    private static volatile int revision;
    private static volatile String error="";
    private static volatile long totalBytes, completedBytes, activeBytes;
    private static volatile String activePath="";
    private static SpriteManifest cachedManifest;
    private static volatile Map<String,Entry> cachedIndex;

    static final class Entry {
        final String hash,path;
        final long bytes;
        Entry(String hash,long bytes,String path) {this.hash=hash;this.bytes=bytes;this.path=path;}
    }

    static File directory(Context context) {return new File(context.getNoBackupFilesDir(),"pet-claude-"+REVISION);}
    static boolean ready(Context context) {
        File root=directory(context);
        return installed(root,"spritesheet/"+IDLE+".webp") && installed(root,"spritesheet/"+TAP+".webp");
    }

    static boolean installed(File root,String path) {
        Map<String,Entry> index=cachedIndex;
        Entry entry=index==null?null:index.get(path);
        return entry!=null && installed(root,entry);
    }

    static boolean installed(File root,Entry entry) {
        File file=new File(root,entry.path);
        return file.isFile() && file.length()==entry.bytes;
    }

    static void load(Context context) throws IOException,JSONException {manifest(context.getAssets());}
    static boolean installing() {return working;}
    static int revision() {return revision;}
    static String error() {return error;}
    static void pause() {paused=true;}

    static long fileProgress(String path) {return path.equals(activePath)?activeBytes:0;}
    static String progressText() {
        long total=totalBytes;
        long done=Math.min(total,completedBytes+activeBytes);
        int percent=total==0?0:(int)(100*done/total);
        return total==0?"準備下載…":"下載 "+size(done)+" / "+size(total)+" · "+percent+"%";
    }

    static String size(long bytes) {
        return bytes>=1000000?String.format(Locale.ROOT,"%.2f MB",bytes/1000000d)
            :String.format(Locale.ROOT,"%.0f KB",bytes/1000d);
    }

    static long bytes(Context context,List<String> ids,boolean missingOnly) {
        long sum=0;
        for (Entry entry:files(ids)) {
            if (!missingOnly || !installed(directory(context),entry)) sum+=entry.bytes;
        }
        return sum;
    }

    static List<Entry> files(List<String> ids) {
        return files(cachedIndex,ids);
    }

    static List<Entry> files(Map<String,Entry> index,List<String> ids) {
        if (index==null) return java.util.Collections.emptyList();
        if (ids==null) return new ArrayList<>(index.values());
        List<Entry> entries=new ArrayList<>();
        for (String id:ids) {
            Entry sheet=index.get("spritesheet/"+id+".webp");
            if (sheet==null) throw new IllegalArgumentException("unknown action "+id);
            entries.add(sheet);
            Entry audio=index.get("audio/"+id+".m4a");
            if (audio!=null) entries.add(audio);
        }
        return entries;
    }

    static synchronized void install(Context context,List<String> ids) {
        if (working) return;
        try {load(context);}
        catch (IOException | JSONException failure) {
            error="找不到小克原版動作清單。";
            return;
        }
        Context app=context.getApplicationContext();
        List<Entry> assets=files(ids);
        File root=directory(app);
        assets.removeIf(entry->installed(root,entry));
        if (assets.isEmpty()) return;
        paused=false;
        error="";
        totalBytes=0;
        for (Entry entry:assets) totalBytes+=entry.bytes;
        completedBytes=0;
        activeBytes=0;
        activePath="";
        working=true;
        new Thread(()->{
            try {
                if (!root.isDirectory() && !root.mkdirs()) throw new IOException("pack directory");
                for (Entry entry:assets) {
                    if (paused) throw new IOException("paused");
                    File file=new File(root,entry.path);
                    File parent=file.getParentFile();
                    if (!parent.isDirectory() && !parent.mkdirs()) throw new IOException("asset directory");
                    activePath=entry.path;
                    download(file,entry);
                    activeBytes=0;
                    completedBytes+=entry.bytes;
                    revision++;
                }
            } catch (Exception failure) {
                error=paused?"已暫停，已核對的原檔會保留。":"下載未完成，可再按一次繼續。";
                android.util.Log.w("ClaudePetPack","Original pack download stopped",failure);
            } finally {
                activePath="";
                activeBytes=0;
                working=false;
            }
        },"poe-claude-install").start();
    }

    private static void download(File file,Entry entry) throws Exception {
        String encoded=android.net.Uri.encode(entry.path,"/");
        HttpURLConnection request=(HttpURLConnection)new URL(RAW+encoded).openConnection();
        request.setConnectTimeout(15000);
        request.setReadTimeout(25000);
        request.setInstanceFollowRedirects(false);
        File partial=new File(file.getParentFile(),file.getName()+".part");
        try {
            if (request.getResponseCode()!=200) throw new IOException("HTTP "+request.getResponseCode());
            try (InputStream input=request.getInputStream(); FileOutputStream output=new FileOutputStream(partial)) {
                if (!entry.hash.equals(hash(input,entry.bytes,output))) throw new IOException("asset hash");
            }
            java.nio.file.Files.move(partial.toPath(),file.toPath(),java.nio.file.StandardCopyOption.REPLACE_EXISTING,
                java.nio.file.StandardCopyOption.ATOMIC_MOVE);
        } finally {
            request.disconnect();
            partial.delete();
        }
    }

    // A contiguous half-second from the original wave, timed at its original 12 fps.
    static SpriteManifest.Action tapExcerpt(SpriteManifest.Action source) {
        SpriteManifest.Action shortClip=new SpriteManifest.Action(source.id,"once",source.name,source.category,null);
        shortClip.pages.addAll(source.pages);
        shortClip.frames.addAll(source.frames.subList(TAP_FIRST_FRAME,TAP_FIRST_FRAME+TAP_FRAME_COUNT));
        shortClip.totalMs=TAP_MS;
        return shortClip;
    }

    static String hash(InputStream input,long bytes,FileOutputStream output) throws Exception {
        MessageDigest digest=MessageDigest.getInstance("SHA-1");
        digest.update(("blob "+bytes+"\0").getBytes(StandardCharsets.US_ASCII));
        byte[] buffer=new byte[32768];
        long count=0;
        for (int n;(n=input.read(buffer))!=-1;) {
            count+=n;
            if (count>bytes || (output!=null && paused)) throw new IOException("asset length or cancellation");
            digest.update(buffer,0,n);
            if (output!=null) {
                output.write(buffer,0,n);
                activeBytes=count;
            }
        }
        if (count!=bytes) throw new IOException("incomplete asset");
        StringBuilder value=new StringBuilder(40);
        for (byte b:digest.digest()) {
            value.append(Character.forDigit((b>>>4)&15,16)).append(Character.forDigit(b&15,16));
        }
        return value.toString();
    }

    private static Map<String,Entry> index(AssetManager assets) throws IOException {
        try (InputStream input=assets.open(INDEX_PATH)) {return index(input);}
    }

    static Map<String,Entry> index(InputStream input) throws IOException {
        Map<String,Entry> result=new LinkedHashMap<>();
        try (BufferedReader reader=new BufferedReader(new InputStreamReader(input,StandardCharsets.UTF_8))) {
            for (String line;(line=reader.readLine())!=null;) {
                String[] fields=line.split("\t",3);
                if (fields.length!=3 || !fields[0].matches("[a-f0-9]{40}")
                    || !fields[1].matches("[1-9][0-9]{0,7}")
                    || !fields[2].matches("(spritesheet/[^/]+\\.webp|audio/[^/]+\\.m4a)")) throw new IOException("asset index");
                if (result.put(fields[2],new Entry(fields[0],Long.parseLong(fields[1]),fields[2]))!=null) {
                    throw new IOException("duplicate asset");
                }
            }
        }
        if (result.size()!=FILES) throw new IOException("incomplete pack index");
        return result;
    }

    static synchronized SpriteManifest manifest(AssetManager assets) throws IOException,JSONException {
        if (cachedManifest==null) {
            Map<String,Entry> entries=index(assets);
            cachedManifest=manifest(assets,entries);
            cachedIndex=entries;
        }
        return cachedManifest;
    }

    private static SpriteManifest manifest(AssetManager assets,Map<String,Entry> entries) throws IOException,JSONException {
        try (InputStream in=assets.open(ACTIONS_PATH)) {return manifest(PetSprite.readText(in),entries);}
    }

    static SpriteManifest manifest(String source,Map<String,Entry> entries) throws IOException,JSONException {
        JSONObject root=new JSONObject(source);
        JSONArray items=root.getJSONArray("animations");
        if (!"claude-pet".equals(root.getString("petId")) || items.length()!=ACTIONS
            || root.getInt("schemaVersion")!=1) throw new IOException("unexpected action pack");
        SpriteManifest result=new SpriteManifest(640,360,320,306,IDLE);
        java.util.Set<String> used=new java.util.HashSet<>();
        for (int i=0;i<items.length();i++) {
            JSONObject item=items.getJSONObject(i);
            String id=item.getString("id"), category=item.getString("category");
            String sheet=item.getJSONObject("sources").getString("webp");
            JSONObject meta=item.getJSONObject("spritesheet");
            int w=meta.getInt("frameWidth"), h=meta.getInt("frameHeight"), columns=meta.getInt("columns");
            int rows=meta.getInt("rows"), count=meta.getInt("frameCount"), fps=meta.getInt("fps");
            if (!sheet.equals("spritesheet/"+id+".webp") || !entries.containsKey(sheet) || !used.add(sheet)
                || w!=640 || h!=360 || columns!=8 || rows<1 || rows>15 || count<1 || count>columns*rows || fps!=12) {
                throw new IOException("unexpected sprite sheet "+id);
            }
            String audio="audio/"+id+".m4a";
            if (!entries.containsKey(audio)) audio=null;
            else used.add(audio);
            boolean loop=IDLE.equals(id) || "原地小憩沉眠".equals(id) || "拖拽".equals(category)
                || category.equals("工作状态");
            SpriteManifest.Action action=new SpriteManifest.Action(id,loop?"loop":"once",item.getString("name"),category,audio);
            action.pages.add(sheet);
            for (int f=0;f<count;f++) {
                int duration=Math.round((f+1)*1000f/fps)-Math.round(f*1000f/fps);
                action.frames.add(new SpriteManifest.Frame(0,(f%columns)*w,(f/columns)*h,w,h,duration));
                action.totalMs+=duration;
            }
            if (result.actions.put(id,action)!=null) throw new IOException("duplicate movement");
        }
        if (used.size()!=FILES || !result.actions.containsKey(IDLE) || !result.actions.containsKey(TAP)) {
            throw new IOException("incomplete assets");
        }
        return result;
    }
}
