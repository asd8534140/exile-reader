package tw.poepocket.reader;

import android.content.res.AssetManager;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.BitmapRegionDecoder;
import android.media.MediaPlayer;
import android.media.AudioAttributes;
import java.io.File;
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
 * Plays the orange-maid atlas (assets/pet/orange-maid, SpriteManifest) or the original Claude pack. orange-maid: only the
 * pages the current frame needs (plus the next one) stay decoded. Claude pack: see {@link #requestRegions}. A frame that is
 * not ready yet keeps the last one on screen. Decoding runs on one background thread. Call everything else on the UI thread.
 */
final class PetSprite {
    static final String DIR="pet/orange-maid/";

    private final AssetManager assets;
    private final File originalPack;
    private final boolean audioEnabled;
    private BitmapRegionDecoder decoder;
    private String decoderSheet;
    private MediaPlayer audio;
    private boolean audioStarted;
    final SpriteManifest manifest;
    /** orange-maid: atlas pages by name. Claude pack: decoded sheet bands / whole sheets by {@link #sheetKey}, least recently used first. */
    private final Map<String,Bitmap> pages=new java.util.LinkedHashMap<>(16,0.75f,true);
    /** Claude pack: keys already stored in {@link #pages} (read by the loader thread to skip work a whole sheet made useless). */
    private final Set<String> ready=java.util.concurrent.ConcurrentHashMap.newKeySet();
    private long cachedBytes;
    private volatile int epoch;   // bumped by release(): queued decodes of a hidden pet are dropped
    /** Claude pack decode subsampling: 2 when the pet is drawn at most ~60% of the 640 px frame (it usually is), else 1. */
    private int sample=2;
    private static final long CLAUDE_CACHE_BYTES=40L*1024*1024;
    /** Whole-sheet decodes run here with their own decoder, so a new clip's first band never waits behind one. */
    private ExecutorService wholeLoader;
    private volatile String currentSheet="";
    private final Set<String> loading=new HashSet<>();
    private final Handler main=new Handler(Looper.getMainLooper());
    private final Set<String> wanted=new HashSet<>();
    private volatile int generation;
    private ExecutorService loader;
    private final Runnable onLoaded;
    private SpriteManifest.Action action;
    private long started,previousDraw;
    private int renderedFrame;
    private boolean once, shortTap;
    private boolean finished;
    private Bitmap lastBitmap;
    private final Rect lastSrc=new Rect();
    private boolean failed;

    private PetSprite(AssetManager assets,SpriteManifest manifest,Runnable onLoaded,File originalPack,boolean audioEnabled) {
        this.assets=assets;this.manifest=manifest;this.onLoaded=onLoaded;
        this.originalPack=originalPack;this.audioEnabled=audioEnabled;
    }

    /** The sprite set, or null when the app has no atlas (older build) or the manifest is unreadable. */
    static PetSprite open(AssetManager assets,Runnable onLoaded) {
        try (InputStream in=assets.open(DIR+"manifest.json")) {
            SpriteManifest manifest=SpriteManifest.parse(readText(in));
            return manifest.actions.containsKey("idle")?new PetSprite(assets,manifest,onLoaded,null,false):null;
        } catch (Exception error) {   // IOException, Android's checked JSONException, bad values
            return null;
        }
    }

    static String readText(InputStream in) throws IOException {
        java.io.ByteArrayOutputStream out=new java.io.ByteArrayOutputStream();
        byte[] buf=new byte[8192];
        for (int n;(n=in.read(buf))>0;) out.write(buf,0,n);
        return out.toString("UTF-8");
    }

    static PetSprite open(android.content.Context context,boolean claude,boolean audio,Runnable onLoaded) {
        if (claude) {
            PetSprite player=openClaude(context,audio,onLoaded);
            if (player!=null && ClaudePetPack.ready(context)) return player;
        }
        return open(context.getAssets(),onLoaded);
    }

    static PetSprite openClaude(android.content.Context context,boolean audio,Runnable onLoaded) {
        try {
            return new PetSprite(context.getAssets(),ClaudePetPack.manifest(context.getAssets()),onLoaded,
                ClaudePetPack.directory(context),audio);
        } catch (IOException | org.json.JSONException invalid) {
            android.util.Log.w("PetSprite","Original animation pack could not be opened",invalid);
            return null;
        }
    }

    boolean claude() {return originalPack!=null;}
    String idleId() {return manifest.idleId;}
    String clickId() {return claude()?ClaudePetPack.TAP:"jelly_bounce";}

    String resolve(String id) {
        if (has(id)) return id;
        if (claude() && manifest.actions.containsKey(id)) return idleId();
        if (!claude()) return idleId();
        switch (id) {
            case "drag": return "被鼠标拖拽悬空反馈";
            case "sleep": case "sleep_enter": return "原地小憩沉眠";
            case "think": return "工作状态-思考冒泡";
            case "reading": case "searching": return "工作状态-忙碌点按";
            case "happy": return "工作状态-雀跃庆祝";
            case "error": return "工作状态-垂头叹气冒汗";
            case "wave": return ClaudePetPack.TAP;
            default: return idleId();
        }
    }

    java.util.List<String> idleExtras() {
        java.util.List<String> extras=new java.util.ArrayList<>();
        if (claude()) for (SpriteManifest.Action clip:manifest.actions.values()) {
            if (has(clip.id) && ("小动作".equals(clip.category) || "娱乐休闲".equals(clip.category)
                || "日常起居".equals(clip.category) || "吃喝".equals(clip.category) || "移动".equals(clip.category))) {
                extras.add(clip.id);
            }
        }
        return extras;
    }

    boolean has(String id) {
        SpriteManifest.Action clip=manifest.actions.get(id);
        return clip!=null && (!claude() || ClaudePetPack.installed(originalPack,clip.pages.get(0)));
    }

    int downloadRevision() {return claude()?ClaudePetPack.revision():0;}
    boolean failed() {return failed;}
    boolean finished() {return finished;}

    void play(String id,long now,boolean playOnce,boolean tap) {
        SpriteManifest.Action next=manifest.actions.get(id);
        if (!has(id)) {
            String fallback=resolve(id);
            next=has(fallback)?manifest.actions.get(fallback):has(idleId())?manifest.actions.get(idleId()):null;
        }
        shortTap=tap && next!=null && clickId().equals(next.id);
        if (shortTap) next=claude()?ClaudePetPack.tapExcerpt(next):SpriteManifest.tapExcerpt(next,12);
        stopAudio();
        audioStarted=false;
        action=next;
        if (next==null) {release();return;}
        once=playOnce || "once".equals(next.mode);
        started=-1;
        previousDraw=now;
        renderedFrame=-1;
        finished=false;
        if (claude()) {
            currentSheet=next.pages.get(0);
            // decoded sheets stay cached across clips (replays and the idle loop start at once); the previous frame
            // stays on screen until the new clip's first band is decoded (clearing it made the pet blink out on every tap / drag)
            requestRegions(0);
        } else request(next.frames.get(0).page);
    }

    private Bitmap boxBitmap;
    private final Rect boxSrc=new Rect();
    private final RectF boxFraction=new RectF();

    /** Where the character really is inside the frame (transparent margins removed), mapped onto dest; null until a frame is decoded. */
    RectF visibleBounds(RectF dest) {
        Bitmap bitmap=lastBitmap;
        if (bitmap==null || bitmap.isRecycled() || lastSrc.isEmpty()) return null;
        if (bitmap!=boxBitmap || !boxSrc.equals(lastSrc)) {
            int x0=lastSrc.width(),y0=lastSrc.height(),x1=-1,y1=-1;
            int step=Math.max(1,Math.min(lastSrc.width(),lastSrc.height())/96);
            for (int y=0;y<lastSrc.height();y+=step) for (int x=0;x<lastSrc.width();x+=step) {
                if (android.graphics.Color.alpha(bitmap.getPixel(lastSrc.left+x,lastSrc.top+y))>40) {
                    if (x<x0) x0=x; if (x>x1) x1=x; if (y<y0) y0=y; if (y>y1) y1=y;
                }
            }
            if (x1<0) return null;
            boxBitmap=bitmap;
            boxSrc.set(lastSrc);
            boxFraction.set(x0/(float)lastSrc.width(),y0/(float)lastSrc.height(),Math.min(1f,(x1+step)/(float)lastSrc.width()),Math.min(1f,(y1+step)/(float)lastSrc.height()));
        }
        return new RectF(dest.left+boxFraction.left*dest.width(),dest.top+boxFraction.top*dest.height(),
            dest.left+boxFraction.right*dest.width(),dest.top+boxFraction.bottom*dest.height());
    }

    /** Keeps the previous image through a cache miss. Time before the first decoded frame is free. */
    long draw(Canvas canvas,RectF dest,Paint paint,long now) {
        if (action==null) return 200;
        long elapsed=started<0?0:now-started;
        if (shortTap && elapsed>=action.totalMs) {
            if (lastBitmap!=null) canvas.drawBitmap(lastBitmap,lastSrc,dest,paint);
            finished=true;
            return 0;
        }
        int last=action.frames.size()-1;
        int index=SpriteManifest.frameAt(action,once?Math.min(elapsed,action.totalMs-1):elapsed);
        if (claude() && !shortTap && renderedFrame>=0 && index!=renderedFrame) {
            int consecutive=(renderedFrame+1)%action.frames.size();
            if (index!=consecutive) {
                index=consecutive;
                elapsed=SpriteManifest.prefixDuration(action,index);
                started=now-elapsed;
            }
        }
        SpriteManifest.Frame frame=action.frames.get(index);
        String pageName=action.pages.get(frame.page);
        Bitmap page;
        if (claude()) {
            int want=dest.width()<=manifest.tile*0.6f?2:1;
            if (want!=sample) sample=want;
            requestRegions(index);
            int k=sample;
            Bitmap whole=pages.get(sheetKey(pageName,-1));
            if (whole!=null) {page=whole;claudeSrc.set(frame.x/k,frame.y/k,(frame.x+frame.w)/k,(frame.y+frame.h)/k);}
            else {
                page=pages.get(sheetKey(pageName,frame.y/manifest.height));
                if (page!=null) claudeSrc.set(frame.x/k,0,(frame.x+frame.w)/k,frame.h/k);
            }
            if (page!=null && (claudeSrc.right>page.getWidth() || claudeSrc.bottom>page.getHeight())) page=null;   // a band of another size: wait for the right one
        } else {
            if (!wanted.contains(pageName) || !wanted.contains(following(frame.page))) request(frame.page);
            page=pages.get(pageName);
        }
        if (page!=null) {
            if (started<0) {
                started=now;
                startAudio();
            }
            if (once && elapsed>=action.totalMs) {
                if (renderedFrame==last) finished=true;
                else {elapsed=action.totalMs-frame.ms;started=now-elapsed;}
            }
            renderedFrame=index;
            lastBitmap=page;
            if (claude()) lastSrc.set(claudeSrc);
            else lastSrc.set(frame.x,frame.y,frame.x+frame.w,frame.y+frame.h);
        } else if (started>=0 && !shortTap) {
            started+=now-previousDraw;
        }
        previousDraw=now;
        if (lastBitmap!=null) canvas.drawBitmap(lastBitmap,lastSrc,dest,paint);
        if (page==null) return shortTap && started>=0?Math.max(16,Math.min(33,action.totalMs-elapsed)):125;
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
            ensureLoader();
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

    private final Rect claudeSrc=new Rect();

    private String sheetKey(String sheet,int row) {return sheet+"|"+sample+"|"+row;}

    /**
     * Claude pack sheets are WebP up to 5120×5400 (8 frames of 640×360 per row). WebP decodes top-down, so cutting one
     * frame near the bottom costs almost a whole-sheet decode — doing that for every frame made long motions crawl
     * (實機：長按播放非常緩慢、桌寵卡頓). Now: the band (row of 8 frames) the clip is in and the next one first, so the
     * clip starts at once, then the whole sheet once at half size (it is drawn at about that size), after which every
     * frame is instant; decoded sheets stay cached (LRU, 40 MB) across clips. Large pets (sample 1) use bands only.
     */
    private void requestRegions(int current) {
        String sheet=action.pages.get(0);
        if (pages.containsKey(sheetKey(sheet,-1))) return;
        int rows=action.frames.get(action.frames.size()-1).y/manifest.height+1;
        int row=action.frames.get(current).y/manifest.height;
        decodeSheet(sheet,row,rows);
        if (row+1<rows) decodeSheet(sheet,row+1,rows);
        else if (!once && rows>1) decodeSheet(sheet,0,rows);
        if (sample>=2 && rows>2) decodeSheet(sheet,-1,rows);
    }

    /** row −1 = the whole sheet. Runs on the loader thread; stores on the main thread. */
    private void decodeSheet(String sheet,int row,int rows) {
        String key=sheetKey(sheet,row), whole=sheetKey(sheet,-1);
        if (pages.containsKey(key) || !loading.add(key)) return;
        int k=sample, token=epoch, bandHeight=manifest.height;
        ensureLoader();
        if (row<0 && wholeLoader==null) wholeLoader=Executors.newSingleThreadExecutor(r->new Thread(r,"poe-pet-sheet"));
        (row<0?wholeLoader:loader).execute(()->{
            boolean useless=row>=0?ready.contains(whole):!sheet.equals(currentSheet);   // a whole sheet for a clip no longer playing
            if (token!=epoch || useless) {main.post(()->{if (token==epoch) loading.remove(key);});return;}
            Bitmap result=null;
            BitmapRegionDecoder own=null;
            try {
                BitmapRegionDecoder source;
                if (row<0) source=own=BitmapRegionDecoder.newInstance(new File(originalPack,sheet).getPath(),false);
                else {
                    if (!sheet.equals(decoderSheet)) {
                        closeDecoder();
                        decoder=BitmapRegionDecoder.newInstance(new File(originalPack,sheet).getPath(),false);
                        decoderSheet=sheet;
                    }
                    source=decoder;
                }
                if (source!=null) {
                    BitmapFactory.Options options=new BitmapFactory.Options();
                    options.inPreferredConfig=Bitmap.Config.ARGB_8888;
                    options.inSampleSize=k;
                    int width=source.getWidth(), height=Math.min(source.getHeight(),rows*bandHeight);
                    Rect region=row<0?new Rect(0,0,width,height):new Rect(0,row*bandHeight,width,Math.min(height,(row+1)*bandHeight));
                    result=source.decodeRegion(region,options);
                }
            } catch (IOException | RuntimeException | OutOfMemoryError ignored) {}
            finally {if (own!=null) own.recycle();}
            Bitmap bitmap=result;
            main.post(()->{
                if (token!=epoch) return;
                loading.remove(key);
                if (bitmap==null) {if (row>=0) failed=true;return;}   // a whole sheet that does not fit in memory: bands keep working
                store(key,bitmap);
                if (row<0) {   // the bands of this sheet are no longer needed
                    String prefix=sheet+"|"+k+"|";
                    for (java.util.Iterator<Map.Entry<String,Bitmap>> it=pages.entrySet().iterator();it.hasNext();) {
                        Map.Entry<String,Bitmap> entry=it.next();
                        if (entry.getKey().startsWith(prefix) && !entry.getKey().equals(key)) {
                            cachedBytes-=entry.getValue().getAllocationByteCount();ready.remove(entry.getKey());it.remove();
                        }
                    }
                }
                if (onLoaded!=null) onLoaded.run();
            });
        });
    }

    private void store(String key,Bitmap bitmap) {
        Bitmap old=pages.put(key,bitmap);
        if (old!=null) cachedBytes-=old.getAllocationByteCount();
        cachedBytes+=bitmap.getAllocationByteCount();
        ready.add(key);
        // least recently drawn first; the bitmap on screen is never recycled, only dropped from the cache
        for (java.util.Iterator<Map.Entry<String,Bitmap>> it=pages.entrySet().iterator();cachedBytes>CLAUDE_CACHE_BYTES && it.hasNext();) {
            Map.Entry<String,Bitmap> entry=it.next();
            if (entry.getKey().equals(key)) continue;
            cachedBytes-=entry.getValue().getAllocationByteCount();
            ready.remove(entry.getKey());
            it.remove();
        }
    }

    private void ensureLoader() {
        if (loader==null) loader=Executors.newSingleThreadExecutor(r->new Thread(r,"poe-pet-atlas"));
    }

    private void closeDecoder() {
        if (decoder!=null) decoder.recycle();
        decoder=null;
        decoderSheet=null;
    }

    private void startAudio() {
        if (audioStarted || !audioEnabled || action.audio==null || !ClaudePetPack.installed(originalPack,action.audio)) return;
        audioStarted=true;
        try {
            MediaPlayer player=new MediaPlayer();
            audio=player;
            player.setAudioAttributes(new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_GAME)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build());
            player.setDataSource(new File(originalPack,action.audio).getPath());
            player.setOnPreparedListener(ready->{if (ready==audio) ready.start();});
            player.setOnErrorListener((failedPlayer,what,extra)->{if (failedPlayer==audio) stopAudio();return true;});
            player.setOnCompletionListener(done->{if (done==audio) stopAudio();});
            player.prepareAsync();
        } catch (IOException | RuntimeException error) {stopAudio();}
    }

    void stopAudio() {
        if (audio!=null) {audio.release();audio=null;}
    }

    /** Low memory: drop every cached sheet except the one playing now (the next motion decodes again). */
    void trim() {
        if (!claude()) return;
        String keep=currentSheet+"|";
        for (java.util.Iterator<Map.Entry<String,Bitmap>> it=pages.entrySet().iterator();it.hasNext();) {
            Map.Entry<String,Bitmap> e=it.next();
            if (e.getKey().startsWith(keep)) continue;
            cachedBytes-=e.getValue().getAllocationByteCount();
            ready.remove(e.getKey());
            it.remove();
        }
    }

    /** Frees decoded pages and invalidates queued work when the pet is hidden. */
    void release() {
        generation++;
        epoch++;
        stopAudio();
        if (claude() && loader!=null) loader.execute(this::closeDecoder);
        wanted.clear();
        loading.clear();
        pages.clear();
        ready.clear();
        cachedBytes=0;
        lastBitmap=null;
        action=null;
        finished=false;
    }

    void close() {
        release();
        if (loader!=null) {loader.shutdown();loader=null;}
        if (wholeLoader!=null) {wholeLoader.shutdown();wholeLoader=null;}
    }
}
