package tw.poepocket.reader;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;
import android.os.SystemClock;
import android.view.View;

/**
 * The desk pet: an original chibi "Claude" drawn on a Canvas in parts (hair, head, face, dress,
 * arms, cup) so each part can move: breathing, blinking, sipping from a cup, a swaying hair strand
 * and a slowly pulsing star-flower hair ornament. Thinking = hand on chin and a small spark
 * circling above the head. Optionally shows the user's own picture (PNG / animated GIF / WebP)
 * instead, with the same breathing.
 *
 * Not based on any official logo, mascot or fan art: simple shapes in a warm orange palette.
 */
final class PetView extends View {
    enum Pose {IDLE, THINK, SEARCHING, HAPPY, DRAG, LAND, ERROR, WAVE, READING}

    static final int ORANGE=Color.rgb(0xD9,0x77,0x57);      // Claude-like terracotta
    static final int HAIR=Color.rgb(0xE0,0x7B,0x4E);
    static final int HAIR_DARK=Color.rgb(0xB8,0x5A,0x38);
    static final int CREAM=Color.rgb(0xFA,0xF6,0xEE);
    static final int SKIN=Color.rgb(0xFD,0xE6,0xD5);
    static final int INK=Color.rgb(0x3B,0x24,0x18);
    static final int IRIS=Color.rgb(0xE8,0x84,0x3A);
    static final int IRIS_DARK=Color.rgb(0xA9,0x4E,0x22);

    private final Paint fill=new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint line=new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path=new Path();
    private final RectF oval=new RectF();
    private final long born=SystemClock.elapsedRealtime();
    private Pose pose=Pose.IDLE;
    private long poseUntil;
    private boolean maid=true;
    private Drawable custom;
    private boolean animating;
    private final Runnable redraw=this::invalidate;
    /** 1.29.2：動作播放稍微加快（1.1 倍），切換動作的間隔縮短一點。 */
    static final double PLAY_SPEED=1.1, GAP_SCALE=0.85;

    /** 動畫用的時鐘：比真實時間快 PLAY_SPEED 倍（只給動作圖片用；姿勢計時、休眠仍用真實時間）。 */
    private long spriteClock(long now) {return born+Math.round((now-born)*PLAY_SPEED);}
    private PetSprite sprite;
    private String shown="";
    private long lastActive=SystemClock.elapsedRealtime(), nextMotion;
    private final PetMotion motion=new PetMotion(new java.util.Random());
    private boolean rotation=true, menuOpen;
    private int rotationSeconds=PetMotion.DEFAULT_SECONDS;
    private String selectedClip;
    private boolean shortTap;
    private final Runnable tapWatchdog=()->{if (shortTap) finishClip();};
    private int motionRevision;
    private Runnable clipEnd;
    private boolean asleep;

    PetView(Context context) {
        super(context);
        line.setStyle(Paint.Style.STROKE);
        line.setStrokeCap(Paint.Cap.ROUND);
        line.setStrokeJoin(Paint.Join.ROUND);
        setContentDescription("Claude 桌寵（點一下開選單，長按進階選單，拖曳移動）");
    }

    void setMaid(boolean on) {maid=on;invalidate();}

    /** The user's own picture (null = built-in character). Animated drawables are started here. */
    void setCustom(Drawable drawable) {
        if (custom!=null) {
            custom.setCallback(null);
            if (custom instanceof android.graphics.drawable.Animatable) ((android.graphics.drawable.Animatable)custom).stop();
        }
        custom=drawable;
        if (drawable!=null) cancelClip();
        if (custom!=null) {
            custom.setCallback(this);
            if (custom instanceof android.graphics.drawable.Animatable) ((android.graphics.drawable.Animatable)custom).start();
        }
        invalidate();
    }

    @Override protected boolean verifyDrawable(Drawable who) {return who==custom || super.verifyDrawable(who);}

    /** The orange-maid sprite player (null = Canvas character). Played instead of the Canvas pet unless the user picked a picture. */
    void setSprite(PetSprite next) {
        if (sprite!=null && sprite!=next) sprite.close();
        sprite=next;
        motion.setExtras(next==null?java.util.Collections.emptyList():next.idleExtras());
        motionRevision=next==null?0:next.downloadRevision();
        asleep=false;
        cancelClip();
        shown="";
        invalidate();
    }

    boolean spriteActive() {return sprite!=null && !sprite.failed() && custom==null;}

    /** The visible character inside this view (transparent margins of the sprite frame removed); the whole view when unknown. */
    RectF characterBounds() {
        RectF box=spriteActive()?sprite.visibleBounds(spriteDest):null;
        return box!=null && box.width()>dpx(20) && box.height()>dpx(20)?box:new RectF(0,0,getWidth(),getHeight());
    }

    private float dpx(int dp) {return dp*getResources().getDisplayMetrics().density;}

    void configureRotation(boolean enabled,int seconds) {
        rotation=enabled;
        rotationSeconds=PetMotion.normalize(seconds);
        scheduleMotion(SystemClock.elapsedRealtime());
        if (!enabled && asleep) poke();
        if (pose==Pose.IDLE && sprite!=null && sprite.idleId().equals(shown)) shown="";
        invalidate();
    }

    void setMenuOpen(boolean open) {
        if (menuOpen==open) return;
        menuOpen=open;
        poke();   // the running clip finishes by itself; restarting it here made the pet flash
        invalidate();
    }

    private void scheduleMotion(long now) {nextMotion=now+Math.round(motion.gapMillis(rotationSeconds)*GAP_SCALE);}

    void poke() {
        lastActive=SystemClock.elapsedRealtime();
        scheduleMotion(lastActive);
        if (asleep) {asleep=false;if (spriteActive()) startSprite(sprite.resolve("wake"),true);}
    }

    /** Capture, quote, drag and other explicit events take priority over scheduled motion. */
    void setPose(Pose next,long millis) {
        if (next==pose && next!=Pose.IDLE && millis==0 && poseUntil==0 && selectedClip==null && !shown.isEmpty()) {poke();return;}   // same pose again: nothing to restart
        cancelClip();
        pose=next;
        poseUntil=millis>0?SystemClock.elapsedRealtime()+millis:0;
        if (next!=Pose.IDLE) poke();
        shown="";
        invalidate();
    }

    boolean playingClip() {return selectedClip!=null;}

    private int manualIndex=-1;

    /** Motions that are installed and can be played by hand: {id, name}. */
    java.util.List<String[]> manualMotions() {
        java.util.List<String[]> list=new java.util.ArrayList<>();
        if (!spriteActive()) return list;
        for (SpriteManifest.Action clip:sprite.manifest.actions.values()) if (sprite.has(clip.id)) list.add(new String[]{clip.id,clip.name});
        return list;
    }

    /** 「動作」短按：切到下一個已安裝的動作並播放。回傳動作名稱，沒有可播的回 null。 */
    String playNextMotion() {
        java.util.List<String[]> list=manualMotions();
        if (list.isEmpty()) return null;
        manualIndex=(manualIndex+1)%list.size();
        String[] pick=list.get(manualIndex);
        return playClip(pick[0],null)?pick[1]:null;
    }

    /** 「動作」長按選單選中的動作。 */
    boolean playMotion(String id) {
        java.util.List<String[]> list=manualMotions();
        for (int i=0;i<list.size();i++) if (list.get(i)[0].equals(id)) manualIndex=i;
        return playClip(id,null);
    }

    boolean playTap(Runnable completion) {
        if (!spriteActive() || !playClip(sprite.clickId(),completion)) return false;
        shortTap=true;
        postDelayed(tapWatchdog,1250);
        return true;
    }

    void silence() {if (sprite!=null) sprite.stopAudio();}

    boolean playClip(String id,Runnable completion) {
        if (!spriteActive() || !sprite.has(id)) return false;
        asleep=false;
        poke();
        pose=Pose.IDLE;
        poseUntil=0;
        selectedClip=id;
        shortTap=false;
        clipEnd=completion;
        shown="";
        invalidate();
        return true;
    }

    void cancelClip() {
        removeCallbacks(tapWatchdog);
        if (selectedClip!=null) shown="";
        selectedClip=null;
        shortTap=false;
        clipEnd=null;
    }

    private void finishClip() {
        Runnable complete=clipEnd;
        cancelClip();
        if (complete!=null) post(complete);
        invalidate();
    }

    Pose pose() {return pose;}

    /**
     * 暫停：桌寵用透明度藏起來（連點模式）或螢幕關掉時，View 仍算「看得到」，不會收到 visibility 變化，動畫會一直解碼、重畫
     * （GPT #7248265048 耗電）。暫停就停止重畫並放掉解碼快取；恢復時從目前動作接著播。
     */
    private boolean paused;

    void setPaused(boolean pause) {
        if (paused==pause) return;
        paused=pause;
        animating=!paused && isAttachedToWindow() && isShown();
        if (animating) invalidate();
        else {
            removeCallbacks(redraw);
            cancelClip();
            if (sprite!=null) {sprite.release();shown="";}
        }
    }

    /** System memory is low: keep only what the current motion needs. */
    void trimCaches() {if (sprite!=null) sprite.trim();}

    @Override protected void onAttachedToWindow() {super.onAttachedToWindow();animating=!paused && isShown();invalidate();}
    @Override protected void onDetachedFromWindow() {
        animating=false;
        removeCallbacks(redraw);
        cancelClip();
        if (sprite!=null) {sprite.release();shown="";}
        super.onDetachedFromWindow();
    }
    @Override protected void onVisibilityChanged(View changed,int visibility) {
        super.onVisibilityChanged(changed,visibility);
        animating=!paused && isAttachedToWindow() && isShown();
        if (animating) invalidate();
        else {
            removeCallbacks(redraw);
            cancelClip();
            if (sprite!=null) {sprite.release();shown="";}
        }
    }

    @Override protected void onDraw(Canvas canvas) {
        removeCallbacks(redraw);
        long now=SystemClock.elapsedRealtime();
        if (poseUntil>0 && now>=poseUntil) {pose=Pose.IDLE;poseUntil=0;shown="";}
        double t=(now-born)/1000.0;
        float w=getWidth(), h=getHeight();
        float breath=PetMath.breath(t);
        if (spriteActive()) {
            long wait=drawSprite(canvas,now,w,h);
            if (animating && wait!=Long.MAX_VALUE) {   // 跟著螢幕刷新（vsync）排下一格，不會忽快忽慢
                if (wait<=16) postOnAnimation(redraw);
                else postOnAnimationDelayed(redraw,Math.min(wait,1000)-8);
            }
            return;
        }
        if (selectedClip!=null) finishClip();
        if (custom!=null) drawCustom(canvas,w,h);
        else {
            float s=Math.min(w/100f,h/120f);
            canvas.save();
            canvas.translate((w-100*s)/2f,h-120*s);
            canvas.scale(s,s);
            drawCharacter(canvas,t,breath);
            canvas.restore();
        }
        if (animating) postOnAnimation(redraw);   // 內建畫的角色：每一次螢幕刷新都更新（原本每 50ms 一格）
    }

    private static String actionFor(Pose p) {
        switch (p) {
            case THINK: return "think";
            case SEARCHING: return "searching";
            case HAPPY: return "happy";
            case DRAG: return "drag";
            case LAND: return "land";
            case ERROR: return "error";
            case WAVE: return "wave";
            case READING: return "reading";
            default: return "idle";
        }
    }

    private void startSprite(String id,boolean once) {
        shown=sprite.resolve(id);
        sprite.play(shown,spriteClock(SystemClock.elapsedRealtime()),once,shortTap);
    }

    private long drawSprite(Canvas canvas,long now,float w,float h) {
        if (selectedClip!=null) {
            if (!selectedClip.equals(shown)) startSprite(selectedClip,true);
        } else if (shown.isEmpty() || sprite.finished()) {
            if (asleep) startSprite("sleep",false);
            else {
                if (pose!=Pose.IDLE && sprite.finished()) {pose=Pose.IDLE;poseUntil=0;}
                if (pose==Pose.IDLE && rotation && !menuOpen && now-lastActive>=PetMath.SLEEP_AFTER_MS) {
                    asleep=true;
                    startSprite("sleep_enter",true);
                } else if (pose==Pose.IDLE && rotation && !menuOpen && now>=nextMotion && nextMotion!=0) {
                    if (motionRevision!=sprite.downloadRevision()) {
                        motionRevision=sprite.downloadRevision();
                        motion.setExtras(sprite.idleExtras());
                    }
                    startSprite(motion.next(),true);
                    scheduleMotion(now);
                } else {
                    if (nextMotion==0) scheduleMotion(now);
                    startSprite(actionFor(pose),pose==Pose.IDLE && rotation && !menuOpen);
                }
            }
        }
        float k=Math.min(w/sprite.manifest.tile,h/sprite.manifest.height);
        float dw=sprite.manifest.tile*k, dh=sprite.manifest.height*k;
        spriteDest.set((w-dw)/2f,h-dh,(w+dw)/2f,h);
        long wait=sprite.draw(canvas,spriteDest,spritePaint,spriteClock(now));
        if (wait!=Long.MAX_VALUE) wait=Math.round(wait/PLAY_SPEED);
        if (selectedClip!=null && sprite.finished()) finishClip();
        return poseUntil>0?Math.min(wait,Math.max(16,poseUntil-now)):wait;
    }

    private final RectF spriteDest=new RectF();
    private final Paint spritePaint=new Paint(Paint.FILTER_BITMAP_FLAG);

    /** The user's picture, fitted inside the view without stretching, standing on the bottom edge. */
    private void drawCustom(Canvas canvas,float w,float h) {
        int iw=Math.max(1,custom.getIntrinsicWidth()), ih=Math.max(1,custom.getIntrinsicHeight());
        float k=Math.min(w/iw,h/ih);
        int dw=Math.round(iw*k), dh=Math.round(ih*k);
        int left=Math.round((w-dw)/2f), top=Math.round(h-dh);
        custom.setBounds(left,top,left+dw,top+dh);
        custom.draw(canvas);
    }

    /** Picture size (for the view size), or {0,0} without a picture. */
    int[] customSize() {
        if (custom==null && spriteActive()) return new int[]{sprite.manifest.tile,sprite.manifest.height};
        return custom==null?new int[]{0,0}:new int[]{custom.getIntrinsicWidth(),custom.getIntrinsicHeight()};
    }

    /**
     * Decodes the user's picture keeping transparency: PNG, or animated GIF / WebP (Android 9+,
     * AnimatedImageDrawable, looping). Long edge limited to {@code limit} px. Call off the UI thread.
     */
    static Drawable decode(Context context,java.io.File file,int limit) throws java.io.IOException {
        if (android.os.Build.VERSION.SDK_INT>=28) {
            Drawable picture=android.graphics.ImageDecoder.decodeDrawable(android.graphics.ImageDecoder.createSource(file),
                (decoder,info,source)->{
                    int iw=info.getSize().getWidth(), ih=info.getSize().getHeight();
                    float k=Math.min(1f,limit/(float)Math.max(1,Math.max(iw,ih)));
                    if (k<1f) decoder.setTargetSize(Math.max(1,Math.round(iw*k)),Math.max(1,Math.round(ih*k)));
                });
            if (picture instanceof android.graphics.drawable.AnimatedImageDrawable)
                ((android.graphics.drawable.AnimatedImageDrawable)picture).setRepeatCount(
                    android.graphics.drawable.AnimatedImageDrawable.REPEAT_INFINITE);
            return picture;
        }
        android.graphics.BitmapFactory.Options bounds=new android.graphics.BitmapFactory.Options();
        bounds.inJustDecodeBounds=true;
        android.graphics.BitmapFactory.decodeFile(file.getPath(),bounds);
        android.graphics.BitmapFactory.Options options=new android.graphics.BitmapFactory.Options();
        options.inSampleSize=Math.max(1,Math.max(bounds.outWidth,bounds.outHeight)/Math.max(1,limit));
        android.graphics.Bitmap bitmap=android.graphics.BitmapFactory.decodeFile(file.getPath(),options);
        if (bitmap==null) throw new java.io.IOException("圖片讀不到");
        return new android.graphics.drawable.BitmapDrawable(context.getResources(),bitmap);
    }

    private void drawCharacter(Canvas c,double t,float breath) {
        boolean think=pose==Pose.THINK, happy=pose==Pose.HAPPY;
        float sip=think||happy?0f:PetMath.sip(t);
        float bob=-breath*0.8f;                       // head rises a little while breathing in
        float lift=breath*0.012f;

        // shadow
        fill.setColor(0x33000000);
        oval.set(28,114,72,119);
        c.drawOval(oval,fill);

        // long back hair
        c.save();
        c.translate(0,bob*0.6f);
        fill.setColor(HAIR_DARK);
        path.reset();
        path.moveTo(22,44);
        path.cubicTo(14,70,18,92,24,100);
        path.quadTo(30,96,34,101);
        path.quadTo(42,96,50,100);
        path.quadTo(58,96,66,101);
        path.quadTo(70,96,76,100);
        path.cubicTo(82,92,86,70,78,44);
        path.close();
        c.drawPath(path,fill);
        c.restore();

        // body (dress) breathes
        c.save();
        c.scale(1f,1f+lift,50,112);
        drawLegs(c);
        drawDress(c,t);
        c.restore();

        // head
        c.save();
        c.translate(0,bob);
        float tilt=think?-6f:happy?(float)Math.sin(t*6)*4f:(float)Math.sin(t*0.8)*1.5f;
        c.rotate(tilt,50,66);
        drawHead(c,t,think,happy,sip);
        c.restore();

        // arms and cup in front
        drawArms(c,think,happy,sip,bob,t);
        if (think) drawThinking(c,t);
    }

    private void drawLegs(Canvas c) {
        fill.setColor(SKIN);
        c.drawRect(42,102,47,111,fill);
        c.drawRect(53,102,58,111,fill);
        fill.setColor(INK);
        oval.set(39.5f,109.5f,48.5f,115f);
        c.drawOval(oval,fill);
        oval.set(51.5f,109.5f,60.5f,115f);
        c.drawOval(oval,fill);
    }

    private void drawDress(Canvas c,double t) {
        // dress with a ruffled hem
        fill.setColor(CREAM);
        path.reset();
        path.moveTo(41,68);
        path.lineTo(59,68);
        path.cubicTo(64,80,68,92,72,101);
        for (int i=0;i<6;i++) {
            float x0=72-i*44f/6f, x1=x0-44f/6f;
            path.quadTo((x0+x1)/2f,106,x1,101);
        }
        path.cubicTo(32,92,36,80,41,68);
        path.close();
        c.drawPath(path,fill);
        line.setColor(0x33A0806A);
        line.setStrokeWidth(0.8f);
        c.drawPath(path,line);
        // orange pattern along the hem
        fill.setColor(ORANGE);
        for (int i=0;i<5;i++) spark(c,33+i*8.5f,97,1.5f,0f,fill);
        // apron with one star flower
        if (maid) {
            fill.setColor(Color.WHITE);
            path.reset();
            path.moveTo(42,78);
            path.lineTo(58,78);
            path.lineTo(61,98);
            path.quadTo(50,102,39,98);
            path.close();
            c.drawPath(path,fill);
            line.setColor(0x40C0A090);
            c.drawPath(path,line);
            flower(c,50,88,4.2f,(float)(t*20));
        }
        // black ribbon bow at the collar
        fill.setColor(INK);
        path.reset();
        path.moveTo(50,71);path.lineTo(43,67);path.lineTo(43,75);path.close();
        path.moveTo(50,71);path.lineTo(57,67);path.lineTo(57,75);path.close();
        c.drawPath(path,fill);
        path.reset();
        path.moveTo(49,72);path.lineTo(46,79);path.lineTo(48.5f,78.5f);path.close();
        path.moveTo(51,72);path.lineTo(54,79);path.lineTo(51.5f,78.5f);path.close();
        c.drawPath(path,fill);
        c.drawCircle(50,71,1.8f,fill);
    }

    private void drawHead(Canvas c,double t,boolean think,boolean happy,float sip) {
        // hair behind the face
        fill.setColor(HAIR);
        c.drawCircle(50,42,31,fill);
        // face
        fill.setColor(SKIN);
        oval.set(24,22,76,70);
        c.drawOval(oval,fill);
        // eyes
        boolean closed=happy || sip>0.5f || PetMath.blinking(t);
        float look=think?-2.2f:0f;
        if (closed) {
            line.setColor(INK);
            line.setStrokeWidth(1.6f);
            float bend=happy?-3f:2f;      // ^ ^ when happy, — when blinking/sipping
            path.reset();
            path.moveTo(35,51);path.quadTo(39.5f,51+bend,44,51);
            path.moveTo(56,51);path.quadTo(60.5f,51+bend,65,51);
            c.drawPath(path,line);
        } else {
            eye(c,39.5f,50,look);
            eye(c,60.5f,50,look);
        }
        // blush
        fill.setColor(0x55FF8F8F);
        oval.set(30,56,38,60);c.drawOval(oval,fill);
        oval.set(62,56,70,60);c.drawOval(oval,fill);
        // mouth
        if (sip<0.3f) {
            line.setColor(INK);
            line.setStrokeWidth(1.2f);
            path.reset();
            if (happy) {
                fill.setColor(0xFFC8504A);
                path.moveTo(46.5f,58.5f);path.quadTo(50,64,53.5f,58.5f);path.close();
                c.drawPath(path,fill);
            } else if (think) {
                c.drawLine(48,61,52,60.5f,line);
            } else {
                path.moveTo(47.5f,59.5f);path.quadTo(50,61.5f,52.5f,59.5f);
                c.drawPath(path,line);
            }
        }
        // bangs over the forehead
        fill.setColor(HAIR);
        path.reset();
        path.moveTo(21,46);
        path.cubicTo(18,22,36,10,50,11);
        path.cubicTo(64,10,82,22,79,46);
        // soft, rounded fringe tips
        float[] tips={72,35, 67,41, 61,32, 55,40, 50,31, 45,40, 39,32, 33,41, 28,35, 21,46};
        float px=79, py=46;
        for (int i=0;i<tips.length;i+=2) {
            float nx=tips[i], ny=tips[i+1];
            float mx=(px+nx)/2f, my=Math.min(py,ny)-1.5f;
            if (ny>py) path.quadTo(mx+1.2f,my+1.5f,nx,ny); else path.quadTo(mx-0.5f,(py+ny)/2f+1.5f,nx,ny);
            px=nx;py=ny;
        }
        path.close();
        c.drawPath(path,fill);
        // side locks in front of the face
        path.reset();
        path.moveTo(23,38);path.cubicTo(20,52,21,62,25,72);path.quadTo(27,62,30,52);path.close();
        path.moveTo(77,38);path.cubicTo(80,52,79,62,75,72);path.quadTo(73,62,70,52);path.close();
        c.drawPath(path,fill);
        // shine on the hair
        line.setColor(0x55FFFFFF);
        line.setStrokeWidth(1.4f);
        oval.set(30,16,70,40);
        c.drawArc(oval,200,50,false,line);
        // ahoge (single strand) sways
        float sway=PetMath.sway(t);
        line.setColor(HAIR);
        line.setStrokeWidth(2.6f);
        path.reset();
        path.moveTo(50,12);path.quadTo(52+sway,2,58+sway,4);path.quadTo(54+sway*0.5f,6,53,11);
        c.drawPath(path,line);
        // maid headdress: white frilled band over the top of the head
        if (maid) {
            line.setColor(Color.WHITE);
            line.setStrokeWidth(4.2f);
            oval.set(22,13,78,71);
            c.drawArc(oval,218,104,false,line);
            fill.setColor(Color.WHITE);
            for (int i=0;i<=8;i++) {
                double a=Math.toRadians(218+i*13);
                c.drawCircle(50+(float)Math.cos(a)*30.5f,42+(float)Math.sin(a)*31.5f,2.4f,fill);
            }
            line.setColor(0x40C0A090);
            line.setStrokeWidth(0.7f);
            oval.set(24.5f,15.5f,75.5f,68.5f);
            c.drawArc(oval,220,100,false,line);
        }
        // star-flower ornament, gently pulsing
        float pulse=1f+(float)Math.sin(t*2.4)*0.06f;
        flower(c,73,23,7.5f*pulse,(float)(Math.sin(t*0.7)*8));
    }

    private void eye(Canvas c,float x,float y,float look) {
        fill.setColor(Color.WHITE);
        oval.set(x-4.6f,y-6.2f,x+4.6f,y+6.2f);
        c.drawOval(oval,fill);
        fill.setColor(IRIS);
        oval.set(x-4.1f,y-5.6f+look*0.4f,x+4.1f,y+5.6f+look*0.4f);
        c.drawOval(oval,fill);
        fill.setColor(IRIS_DARK);
        oval.set(x-4.1f,y-5.6f+look*0.4f,x+4.1f,y-0.5f+look*0.4f);
        c.drawArc(oval,180,180,true,fill);
        fill.setColor(INK);
        c.drawCircle(x,y+0.6f+look,2.1f,fill);
        fill.setColor(Color.WHITE);
        c.drawCircle(x-1.5f,y-2.4f+look,1.4f,fill);
        c.drawCircle(x+1.6f,y+2.4f+look,0.7f,fill);
        line.setColor(INK);
        line.setStrokeWidth(1.3f);
        oval.set(x-4.8f,y-6.4f,x+4.8f,y+6.4f);
        c.drawArc(oval,200,140,false,line);
    }

    private void drawArms(Canvas c,boolean think,boolean happy,float sip,float bob,double t) {
        // puffy sleeves
        fill.setColor(CREAM);
        c.drawCircle(39,75,4.6f,fill);
        c.drawCircle(61,75,4.6f,fill);
        line.setColor(0x33A0806A);
        line.setStrokeWidth(0.8f);
        c.drawCircle(39,75,4.6f,line);
        c.drawCircle(61,75,4.6f,line);
        line.setColor(SKIN);
        line.setStrokeWidth(3.2f);
        if (think) {
            // left arm down, right hand on the chin
            c.drawLine(37,78,35,90,line);
            c.drawLine(61,78,56,66+bob,line);
            fill.setColor(SKIN);
            c.drawCircle(35,91,2.4f,fill);
            c.drawCircle(55,64.5f+bob,2.8f,fill);
            return;
        }
        if (happy) {
            float wave=(float)Math.sin(t*10)*8f;
            c.drawLine(37,78,35,90,line);
            c.save();
            c.rotate(wave,62,76);
            c.drawLine(62,76,70,62,line);
            fill.setColor(SKIN);
            c.drawCircle(70.5f,60.5f,2.6f,fill);
            c.restore();
            fill.setColor(SKIN);
            c.drawCircle(35,91,2.4f,fill);
            return;
        }
        // both hands hold a cup; it rises to the mouth while sipping
        float cupY=85-sip*(85-63)+bob*sip;
        c.drawLine(38,78,45,cupY,line);
        c.drawLine(62,78,55,cupY,line);
        // cup
        fill.setColor(ORANGE);
        oval.set(45,cupY-5.5f,55,cupY+4.5f);
        c.drawRoundRect(oval,2,2,fill);
        fill.setColor(CREAM);
        c.drawRect(45,cupY-2.5f,55,cupY-1,fill);
        line.setColor(ORANGE);
        line.setStrokeWidth(1.3f);
        oval.set(53.5f,cupY-3.5f,58f,cupY+1.5f);
        c.drawArc(oval,-90,180,false,line);
        fill.setColor(SKIN);
        c.drawCircle(45,cupY+0.5f,2.4f,fill);
        c.drawCircle(55,cupY+0.5f,2.4f,fill);
        // steam while the cup is down
        if (sip<0.1f) {
            line.setColor(0x66A08070);
            line.setStrokeWidth(0.9f);
            float rise=(float)((t*6)%6);
            path.reset();
            path.moveTo(48,cupY-7-rise*0.3f);path.quadTo(46.5f,cupY-9-rise*0.5f,48.5f,cupY-11-rise*0.6f);
            path.moveTo(52,cupY-7-rise*0.4f);path.quadTo(53.5f,cupY-9.5f-rise*0.5f,51.5f,cupY-12-rise*0.6f);
            c.drawPath(path,line);
        }
    }

    /** Thinking: a small spark circling above the head and three dots. */
    private void drawThinking(Canvas c,double t) {
        double a=t*3.2;
        float x=(float)(62+Math.cos(a)*14), y=(float)(6+Math.sin(a)*3.5);
        fill.setColor(ORANGE);
        spark(c,x,y,4.2f,(float)(t*180),fill);
        fill.setColor(0xAA7A5A48);
        int dots=1+(int)((t*2.5)%3);
        for (int i=0;i<dots;i++) c.drawCircle(80+i*4.5f,16,1.3f,fill);
    }

    /** Eight-ray spark (rays alternate long/short). */
    private void spark(Canvas c,float cx,float cy,float r,float rotation,Paint paint) {
        c.save();
        c.rotate(rotation,cx,cy);
        path.reset();
        for (int i=0;i<16;i++) {
            double angle=Math.PI*i/8;
            float rr=i%2==0?(i%4==0?r:r*0.72f):r*0.28f;
            float px=cx+(float)Math.cos(angle)*rr, py=cy+(float)Math.sin(angle)*rr;
            if (i==0) path.moveTo(px,py); else path.lineTo(px,py);
        }
        path.close();
        c.drawPath(path,paint);
        c.restore();
    }

    /** Star flower: rounded petals around a light centre. */
    private void flower(Canvas c,float cx,float cy,float r,float rotation) {
        c.save();
        c.rotate(rotation,cx,cy);
        fill.setColor(ORANGE);
        for (int i=0;i<8;i++) {
            c.save();
            c.rotate(i*45,cx,cy);
            oval.set(cx-r*0.26f,cy-r,cx+r*0.26f,cy-r*0.15f);
            c.drawOval(oval,fill);
            c.restore();
        }
        fill.setColor(Color.rgb(0xF6,0xC0,0x8C));
        c.drawCircle(cx,cy,r*0.3f,fill);
        c.restore();
    }
}
