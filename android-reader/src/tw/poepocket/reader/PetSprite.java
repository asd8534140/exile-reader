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
 * Plays the orange-maid atlas (assets/pet/orange-maid, SpriteManifest). Only the pages the current
 * frame needs (plus the next one) stay decoded; a page that is not ready yet keeps the last frame
 * on screen. Atlas decoding runs on one background thread. Call everything else on the UI thread.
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
            generation++;
            wanted.clear();loading.clear();pages.clear();
            // keep the previous frame on screen until the new clip's first frame is decoded (clearing it made the pet blink out on every tap / drag)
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
        if (claude()) requestRegions(index);
        else if (!wanted.contains(pageName) || !wanted.contains(following(frame.page))) request(frame.page);
        Bitmap page=pages.get(claude()?Integer.toString(index):pageName);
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
            if (claude()) lastSrc.set(0,0,page.getWidth(),page.getHeight());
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

    // Decode only the current cell and three original following cells, never the 5120×5400 sheet.
    private void requestRegions(int current) {
        Set<String> keep=new HashSet<>();
        int frames=action.frames.size();
        for (int offset=0;offset<4;offset++) {
            int index=current+offset;
            if (index>=frames) {
                if (once) break;
                index%=frames;
            }
            keep.add(Integer.toString(index));
        }
        if (wanted.equals(keep)) return;
        wanted.clear();
        wanted.addAll(keep);
        pages.keySet().retainAll(keep);
        String sheet=action.pages.get(0);
        for (int offset=0;offset<4;offset++) {
            int index=current+offset;
            if (index>=frames) {
                if (once) break;
                index%=frames;
            }
            String key=Integer.toString(index);
            if (pages.containsKey(key) || !loading.add(key)) continue;
            SpriteManifest.Frame frame=action.frames.get(index);
            int token=generation;
            ensureLoader();
            loader.execute(()->{
                if (token!=generation) return;
                Bitmap result=null;
                try {
                    if (!sheet.equals(decoderSheet)) {
                        closeDecoder();
                        decoder=BitmapRegionDecoder.newInstance(new File(originalPack,sheet).getPath(),false);
                        decoderSheet=sheet;
                    }
                    if (decoder!=null) {
                        BitmapFactory.Options options=new BitmapFactory.Options();
                        options.inPreferredConfig=Bitmap.Config.ARGB_8888;
                        result=decoder.decodeRegion(new Rect(frame.x,frame.y,frame.x+frame.w,frame.y+frame.h),options);
                    }
                } catch (IOException | RuntimeException | OutOfMemoryError ignored) {}
                Bitmap bitmap=result;
                main.post(()->{
                    if (token!=generation) return;
                    loading.remove(key);
                    if (!wanted.contains(key)) return;
                    if (bitmap==null) failed=true;
                    else pages.put(key,bitmap);
                    if (onLoaded!=null) onLoaded.run();
                });
            });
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

    /** Frees decoded pages and invalidates queued work when the pet is hidden. */
    void release() {
        generation++;
        stopAudio();
        if (claude() && loader!=null) loader.execute(this::closeDecoder);
        wanted.clear();
        loading.clear();
        pages.clear();
        lastBitmap=null;
        action=null;
        finished=false;
    }

    void close() {
        release();
        if (loader!=null) {loader.shutdown();loader=null;}
    }
}
