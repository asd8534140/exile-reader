package tw.poepocket.reader;

import android.content.res.AssetManager;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.RectF;
import java.io.IOException;
import java.io.InputStream;
import java.util.HashSet;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Plays the orange-maid atlas (assets/pet/orange-maid, SpriteManifest). Only the pages the current
 * frame needs (plus the next one) stay decoded; a page that is not ready yet keeps the last frame
 * on screen. Atlas decoding runs on one background thread. Call everything else on the UI thread.
 */
final class PetSprite {
    static final String DIR="pet/orange-maid/";

    private final AssetManager assets;
    final SpriteManifest manifest;
    private final ConcurrentHashMap<String,Bitmap> pages=new ConcurrentHashMap<>();
    private final Set<String> loading=ConcurrentHashMap.newKeySet();
    private ExecutorService loader;
    private final Runnable onLoaded;
    private SpriteManifest.Action action;
    private long started;
    private boolean finished;
    private Bitmap lastBitmap;
    private final Rect lastSrc=new Rect();
    private volatile boolean failed;

    private PetSprite(AssetManager assets,SpriteManifest manifest,Runnable onLoaded) {
        this.assets=assets;this.manifest=manifest;this.onLoaded=onLoaded;
    }

    /** The sprite set, or null when the app has no atlas (older build) or the manifest is unreadable. */
    static PetSprite open(AssetManager assets,Runnable onLoaded) {
        try (InputStream in=assets.open(DIR+"manifest.json")) {
            java.io.ByteArrayOutputStream out=new java.io.ByteArrayOutputStream();
            byte[] buf=new byte[8192];
            for (int n;(n=in.read(buf))>0;) out.write(buf,0,n);
            SpriteManifest manifest=SpriteManifest.parse(out.toString("UTF-8"));
            return manifest.actions.containsKey("idle")?new PetSprite(assets,manifest,onLoaded):null;
        } catch (Exception error) {   // IOException, Android's checked JSONException, bad values
            return null;
        }
    }

    boolean has(String id) {return manifest.actions.containsKey(id);}
    boolean failed() {return failed;}
    boolean finished() {return finished;}
    String current() {return action==null?null:action.id;}

    void play(String id,long now) {
        SpriteManifest.Action next=manifest.actions.get(id);
        if (next==null) next=manifest.actions.get("idle");
        action=next;started=now;finished=false;
        request(next.frames.get(0).page,next);
    }

    /** Draws the frame due at {@code now} into {@code dest}; returns ms until the picture changes. */
    long draw(Canvas canvas,RectF dest,Paint paint,long now) {
        if (action==null) return 200;
        long elapsed=now-started;
        int index=SpriteManifest.frameAt(action,elapsed);
        if (index<0) {finished=true;index=action.frames.size()-1;}
        SpriteManifest.Frame f=action.frames.get(index);
        Bitmap page=pages.get(action.pages.get(f.page));
        request(f.page,action);
        if (page!=null) {lastBitmap=page;lastSrc.set(f.x,f.y,f.x+f.w,f.y+f.h);}
        if (lastBitmap!=null) canvas.drawBitmap(lastBitmap,lastSrc,dest,paint);
        else return 100;
        if (page==null) return 60;
        long next=SpriteManifest.untilNext(action,elapsed);
        if (finished) return 0;
        return next==Long.MAX_VALUE?Long.MAX_VALUE:Math.max(16,next);
    }

    /** Keeps this page and the next one, drops the others, starts decoding what is missing. */
    private void request(int page,SpriteManifest.Action a) {
        Set<String> keep=new HashSet<>();
        keep.add(a.pages.get(page));
        if (page+1<a.pages.size()) keep.add(a.pages.get(page+1));
        for (String name:new HashSet<>(pages.keySet())) if (!keep.contains(name)) pages.remove(name);
        for (String name:keep) {
            if (pages.containsKey(name) || loading.contains(name)) continue;
            loading.add(name);
            if (loader==null) loader=Executors.newSingleThreadExecutor(r->new Thread(r,"poe-pet-atlas"));
            loader.execute(()->{
                Bitmap bitmap=null;
                BitmapFactory.Options options=new BitmapFactory.Options();
                options.inPreferredConfig=Bitmap.Config.ARGB_8888;
                try (InputStream in=assets.open(DIR+name)) {bitmap=BitmapFactory.decodeStream(in,null,options);}
                catch (IOException | OutOfMemoryError error) {bitmap=null;}
                if (bitmap==null) failed=true;
                else pages.put(name,bitmap);
                loading.remove(name);
                if (onLoaded!=null) onLoaded.run();
            });
        }
    }

    /** Frees every decoded page (pet hidden, screenshot, panel open). The next play() reloads. */
    void release() {
        pages.clear();
        lastBitmap=null;
        if (action!=null) finished=false;
    }

    void close() {
        release();
        if (loader!=null) {loader.shutdownNow();loader=null;}
    }
}
