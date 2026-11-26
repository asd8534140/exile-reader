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
import java.util.HashMap;
import java.util.Map;
import android.os.Handler;
import android.os.Looper;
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
    private final Map<String,Bitmap> pages=new HashMap<>();
    private final Set<String> loading=new HashSet<>();
    private final Handler main=new Handler(Looper.getMainLooper());
    private final Set<String> wanted=new HashSet<>();
    private volatile int generation;
    private ExecutorService loader;
    private final Runnable onLoaded;
    private SpriteManifest.Action action;
    private long started,previousDraw;
    private int renderedFrame;
    private boolean once;
    private boolean finished;
    private Bitmap lastBitmap;
    private final Rect lastSrc=new Rect();
    private boolean failed;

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

    void play(String id,long now,boolean playOnce) {
        SpriteManifest.Action next=manifest.actions.get(id);
        if (next==null) next=manifest.actions.get("idle");
        action=next;
        once=playOnce || "once".equals(next.mode);
        started=-1;
        previousDraw=now;
        renderedFrame=-1;
        finished=false;
        request(next.frames.get(0).page);
    }

    /** Keeps the previous image through a cache miss. Time before the first decoded frame is free. */
    long draw(Canvas canvas,RectF dest,Paint paint,long now) {
        if (action==null) return 200;
        long elapsed=started<0?0:now-started;
        int last=action.frames.size()-1;
        int index=SpriteManifest.frameAt(action,once?Math.min(elapsed,action.totalMs-1):elapsed);
        SpriteManifest.Frame frame=action.frames.get(index);
        String pageName=action.pages.get(frame.page);
        if (!wanted.contains(pageName) || !wanted.contains(following(frame.page))) request(frame.page);
        Bitmap page=pages.get(pageName);
        if (page!=null) {
            if (started<0) started=now;
            if (once && elapsed>=action.totalMs) {
                if (renderedFrame==last) finished=true;
                else {elapsed=action.totalMs-frame.ms;started=now-elapsed;}
            }
            renderedFrame=index;
            lastBitmap=page;
            lastSrc.set(frame.x,frame.y,frame.x+frame.w,frame.y+frame.h);
        } else if (started>=0) {
            started+=now-previousDraw;
        }
        previousDraw=now;
        if (lastBitmap!=null) canvas.drawBitmap(lastBitmap,lastSrc,dest,paint);
        if (page==null) return 125;
        if (finished) return 0;
        long next=once?Math.min(action.totalMs-elapsed,SpriteManifest.untilNext(action,elapsed))
                      :SpriteManifest.untilNext(action,elapsed);
        return next==Long.MAX_VALUE?Long.MAX_VALUE:Math.max(16,next);
    }

    private String following(int page) {
        if (page+1<action.pages.size()) return action.pages.get(page+1);
        if (!once && "loop".equals(action.mode)) return action.pages.get(0);
        return action.pages.get(page);
    }

    private void request(int page) {
        wanted.clear();
        wanted.add(action.pages.get(page));
        wanted.add(following(page));
        pages.keySet().retainAll(wanted);
        for (String name:wanted) {
            if (pages.containsKey(name) || !loading.add(name)) continue;
            if (loader==null) loader=Executors.newSingleThreadExecutor(r->new Thread(r,"poe-pet-atlas"));
            int token=generation;
            loader.execute(()->{
                if (token!=generation) return;
                Bitmap result=null;
                BitmapFactory.Options options=new BitmapFactory.Options();
                options.inPreferredConfig=Bitmap.Config.ARGB_8888;
                try (InputStream in=assets.open(DIR+name)) {result=BitmapFactory.decodeStream(in,null,options);}
                catch (IOException | OutOfMemoryError ignored) {}
                Bitmap bitmap=result;
                main.post(()->{
                    if (generation!=token) return;
                    loading.remove(name);
                    if (!wanted.contains(name)) return;
                    if (bitmap==null) failed=true;
                    else pages.put(name,bitmap);
                    if (onLoaded!=null) onLoaded.run();
                });
            });
        }
    }

    /** Frees decoded pages and invalidates queued work when the pet is hidden. */
    void release() {
        generation++;
        wanted.clear();
        loading.clear();
        pages.clear();
        lastBitmap=null;
        action=null;
        finished=false;
    }

    void close() {
        release();
        if (loader!=null) {loader.shutdownNow();loader=null;}
    }
}
