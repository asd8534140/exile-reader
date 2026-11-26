package tw.poepocket.reader;

/**
 * Pure (Android-free) rules of the desk pet: sizes, edge snapping, bubble placement, menu and the
 * idle animation timeline. Kept separate so the JVM checks can test them (PetMathCheck).
 */
final class PetMath {
    private PetMath() {}

    static final int SMALL=0, MEDIUM=1, LARGE=2;

    /** Character height in dp for 小／中／大. */
    static int characterDp(int size) {
        return size<=SMALL?56:size>=LARGE?84:68;
    }

    /** The character is drawn in a 100 × 120 box. */
    static int characterWidthDp(int size) {return Math.round(characterDp(size)*100f/120f);}

    /**
     * View size for the user's own picture: same height as the built-in pet for 小／中／大, width
     * from the picture's own aspect ratio (so it is never stretched and the touch area matches),
     * limited to 0.4–1.8 × the height. Returns {width, height} in dp.
     */
    static int[] customSizeDp(int size,int imageWidth,int imageHeight) {
        int height=characterDp(size);
        if (imageWidth<=0 || imageHeight<=0) return new int[]{characterWidthDp(size),height};
        float aspect=Math.max(0.4f,Math.min(1.8f,imageWidth/(float)imageHeight));
        return new int[]{Math.max(1,Math.round(height*aspect)),height};
    }

    /** The sprite tile is square and holds the figure with some margin: drawn 1.5 × the chibi height. */
    static int spriteDp(int size) {return Math.round(characterDp(size)*1.5f);}

    /** Idle for this long (no touch, no event) and the pet falls asleep. */
    static final long SLEEP_AFTER_MS=10*60*1000L;

    private static final String[] IDLE_EXTRAS={"tea","look_around","yawn","stretch"};

    /** The low-frequency idle action for the n-th idle window (deterministic, so it can be tested). */
    static String idleExtra(long window) {return IDLE_EXTRAS[(int)(hash(window)*IDLE_EXTRAS.length)];}

    /** Gap before the n-th idle extra: 25–45 s. */
    static long idleGapMs(long window) {return 25000+(long)(hash(window+977)*20000);}

    /** Toolbar button size in dp (scales a little with the pet). */
    static int toolDp(int size) {return size<=SMALL?22:size>=LARGE?28:25;}

    /** Opacity from the 40–100 % setting. */
    static float alpha(int percent) {return Math.max(40,Math.min(100,percent))/100f;}

    /** Release point → x that sticks to the nearer left/right screen edge. */
    static int snapX(int x,int width,int screenWidth) {
        if (screenWidth<=width) return 0;
        return x+width/2<screenWidth/2?0:screenWidth-width;
    }

    static int clamp(int value,int min,int max) {return Math.max(min,Math.min(max,value));}

    /**
     * Where the speech bubble goes: centred over the pet, above it when there is room, otherwise
     * below; always fully on screen. Returns {x, y}.
     */
    static int[] bubblePosition(int petX,int petY,int petWidth,int petHeight,int bubbleWidth,int bubbleHeight,
                                int screenWidth,int screenHeight,int gap) {
        int x=clamp(petX+petWidth/2-bubbleWidth/2,0,Math.max(0,screenWidth-bubbleWidth));
        int y=petY-bubbleHeight-gap;
        if (y<0) y=petY+petHeight+gap;
        y=clamp(y,0,Math.max(0,screenHeight-bubbleHeight));
        return new int[]{x,y};
    }

    /** The ^ menu, in order. Later features insert themselves before 設定. */
    static final String SCREENSHOT="截圖查價", FIND="幫我買", STASH="倉庫估價", CHAT="聊天", CHARACTER="PoB", INCOME="刷圖收益", STASH_GRID="倉庫逐格", TRADE="交易網站", CHRONICLE="編年史", SETTINGS="桌寵設定", CLOSE="關閉桌寵";

    static String[] menu() {return new String[]{SCREENSHOT,FIND,TRADE,STASH,STASH_GRID,INCOME,CHRONICLE,CHARACTER,SETTINGS,CLOSE};}

    // ---- idle animation timeline (seconds since the pet appeared) ----

    /** Breathing: −1 … 1, one breath every 3.2 s. */
    static float breath(double t) {return (float)Math.sin(t*Math.PI*2/3.2);}

    /** Blinks: a 0.16 s blink at a pseudo-random point of every 3.7 s window. */
    static boolean blinking(double t) {
        long window=(long)Math.floor(t/3.7);
        double start=window*3.7+0.4+hash(window)*2.8;
        return t>=start && t<start+0.16;
    }

    /** Sip from the cup every 11 s: 0 = cup down, 1 = cup at the mouth. */
    static float sip(double t) {
        double phase=t%11.0-7.0;          // sip happens at seconds 7–9 of each cycle
        if (phase<0 || phase>2.0) return 0f;
        if (phase<0.4) return (float)(phase/0.4);
        if (phase>1.6) return (float)((2.0-phase)/0.4);
        return 1f;
    }

    /** Ahoge (the single hair strand) sway in unit-box units. */
    static float sway(double t) {return (float)(Math.sin(t*2.1)*2.2);}

    /** Deterministic 0–1 noise for a window number. */
    static double hash(long n) {
        long x=n*0x9E3779B97F4A7C15L;
        x^=x>>>31;x*=0xBF58476D1CE4E5B9L;x^=x>>>29;
        return ((x>>>11)&((1L<<53)-1))/(double)(1L<<53);
    }
}
