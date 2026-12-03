package tw.poepocket.reader;

import android.content.Context;
import android.graphics.Color;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;
import android.webkit.WebResourceRequest;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import java.io.InputStream;
import java.io.IOException;
import java.util.function.Consumer;

/** A bounded, nonmodal overlay. The HTML is also the exact source for the visual preview. */
final class PetQuickMenu {
    private static final String PAGE="pet/quick-menu.html";
    private static final String ORIGIN="https://pet.invalid/";
    private static String source;
    private final WindowManager manager;
    private final WebView view;
    private boolean attached, disposed;
    private View petTarget;

    PetQuickMenu(Context context,WindowManager manager,Consumer<String> select,Runnable dismiss,View.OnTouchListener petTouch) {
        this.manager=manager;
        this.petTouch=petTouch;
        view=new WebView(context);
        view.setBackgroundColor(Color.TRANSPARENT);
        view.setVerticalScrollBarEnabled(false);
        view.setHorizontalScrollBarEnabled(false);
        view.setOnTouchListener((v,event)->{
            int action=event.getActionMasked();
            // touching outside the ring does NOT close it: only tapping the pet again (or choosing a button) does
            if (action==android.view.MotionEvent.ACTION_OUTSIDE) return false;
            // touches on the pet itself (drag / tap) belong to the pet, even though this window covers it
            if (action==android.view.MotionEvent.ACTION_DOWN) {
                forwarding=Math.abs(event.getX()-petX)<=petHalfW && Math.abs(event.getY()-petY)<=petHalfH && petTarget!=null;
            }
            if (forwarding && petTarget!=null) {
                petTouch.onTouch(petTarget,event);
                if (action==android.view.MotionEvent.ACTION_UP || action==android.view.MotionEvent.ACTION_CANCEL) forwarding=false;
                return true;
            }
            return false;
        });
        view.setLongClickable(true);
        view.setOnLongClickListener(v->{
            android.webkit.WebView.HitTestResult hit=view.getHitTestResult();
            if (hit.getType()==android.webkit.WebView.HitTestResult.SRC_ANCHOR_TYPE && (ORIGIN+"motions").equals(hit.getExtra())) {
                longPressAt=android.os.SystemClock.elapsedRealtime();
                view.post(()->{if (attached) select.accept("motions-menu");});
                return true;
            }
            return false;
        });
        view.getSettings().setAllowFileAccess(false);
        view.getSettings().setAllowContentAccess(false);
        view.getSettings().setBlockNetworkLoads(true);
        view.setWebViewClient(new WebViewClient() {
            @Override public boolean shouldOverrideUrlLoading(WebView web,WebResourceRequest request) {
                if (!request.isForMainFrame() || !attached) return true;
                String uri=request.getUrl().toString();
                if (uri.startsWith(ORIGIN)) {
                    String command=uri.substring(ORIGIN.length());
                    if ("motions".equals(command) && android.os.SystemClock.elapsedRealtime()-longPressAt<900) return true;   // the release after a long press is not a tap
                    if (command.matches("reader|price|buy|income|motions|motions-menu|build|reminders|settings|exit|close")) view.post(()->{
                        if (attached) select.accept(command);
                    });
                }
                return true;
            }
        });
    }

    private static final String[][] ITEMS={
        {"reader","📖","編年史"},{"price","💰","查價"},{"buy","🛒","買裝"},{"motions","🎭","動作"},{"build","⚔️","機體"},{"settings","⚙️","設定"}};

    private WindowManager.LayoutParams window;
    private int size,petX,petY,petHalfW,petHalfH;
    private boolean forwarding;
    private long longPressAt;
    private final View.OnTouchListener petTouch;
    private float offCx,offCy;   // centre of the visible character relative to the pet view

    /** Round buttons sit close around the pet (PetRingLayout); 離開 on the opposite side. The window just covers pet, buttons and 離開. */
    boolean show(View anchor,Rect area) {
        petTarget=anchor;
        int[] location=new int[2];
        anchor.getLocationOnScreen(location);
        // hug the visible character, not the (larger) sprite frame
        android.graphics.RectF body=anchor instanceof PetView?((PetView)anchor).characterBounds():new android.graphics.RectF(0,0,anchor.getWidth(),anchor.getHeight());
        offCx=body.centerX();offCy=body.centerY();
        int cx=Math.round(location[0]+offCx), cy=Math.round(location[1]+offCy);
        // the ring is laid out by the 48dp touch target (Work #7241484951); the round button drawn inside stays 38dp
        int btn=dp(48), look=dp(38), gap=dp(0), margin=dp(4);
        int hw=Math.max(Math.round(body.width()/2),dp(20)), hh=Math.max(Math.round(body.height()/2),dp(20));
        // near an edge or corner the ring fans out toward the screen instead of pushing the pet inward (the pet stays where it was put)
        PetRingLayout ring=PetRingLayout.compute(cx,cy,hw,hh,btn,gap,margin,dp(64),dp(40),ITEMS.length,area.left,area.top,area.right,area.bottom);
        if (ring.windowW<btn || ring.windowH<btn) return false;
        double rx=ring.rx, ry=ring.ry;
        size=Math.max(ring.windowW,ring.windowH);
        petX=ring.petX; petY=ring.petY; petHalfW=hw; petHalfH=hh;
        int wx=ring.windowX, wy=ring.windowY;
        if (!ring.fits) android.util.Log.w("PetQuickMenu","ring does not fully fit the usable area");
        float d=view.getResources().getDisplayMetrics().density;
        StringBuilder items=new StringBuilder();
        for (int i=0;i<ITEMS.length;i++) {
            float x=ring.buttons[i][0]/d, y=ring.buttons[i][1]/d;
            items.append("<a class=\"b\" href=\"/").append(ITEMS[i][0]).append("\" style=\"left:").append(Math.round(x))
                .append("px;top:").append(Math.round(y)).append("px;--i:").append(i).append("\"><span><i>").append(ITEMS[i][1])
                .append("</i><b>").append(ITEMS[i][2]).append("</b></span></a>\n");
        }
        StringBuilder sparks=new StringBuilder();
        int[][] spots={{-150,10},{-95,8},{-40,10},{-195,5},{10,5}};   // relative to the arc's centre direction (-90 = straight along it)
        for (int i=0;i<spots.length;i++) {
            double ang=Math.toRadians(ring.direction+spots[i][0]+90);
            double rr=Math.max(rx,ry)+look/2.0+dp(spots[i][1]);
            float x=(petX+(float)(rr*Math.cos(ang)))/d, y=(petY+(float)(rr*Math.sin(ang)))/d;
            sparks.append("<span class=\"spark\" style=\"left:").append(Math.round(x)).append("px;top:").append(Math.round(y))
                .append("px;animation-delay:").append(i*0.3f).append("s\">✦</span>");
        }
        int exitY=ring.exitY;
        int exitX=ring.exitX;
        try {
            if (source==null) try (InputStream input=view.getContext().getAssets().open(PAGE)) {
                java.io.ByteArrayOutputStream bytes=new java.io.ByteArrayOutputStream();
                byte[] buffer=new byte[4096];
                for (int n;(n=input.read(buffer))!=-1;) bytes.write(buffer,0,n);
                source=bytes.toString("UTF-8");
            }
            double ringR=Math.max(rx,ry);
            String html=source.replace("{{BTN}}",String.valueOf(Math.round(look/d))).replace("{{HIT}}",String.valueOf(Math.round(btn/d)))
                .replace("{{RING_L}}",String.valueOf(Math.round((petX-rx)/d))).replace("{{RING_T}}",String.valueOf(Math.round((petY-ry)/d)))
                .replace("{{RING_W}}",String.valueOf(Math.round(2*rx/d))).replace("{{RING_H}}",String.valueOf(Math.round(2*ry/d)))
                .replace("{{ITEMS}}",items.toString()).replace("{{SPARKS}}",sparks.toString())
                .replace("{{EXIT_X}}",String.valueOf(Math.round(exitX/d))).replace("{{EXIT_Y}}",String.valueOf(Math.round(exitY/d)));
            view.loadDataWithBaseURL(ORIGIN,html,"text/html","UTF-8",null);
            window=new WindowManager.LayoutParams(ring.windowW,ring.windowH,
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE|WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL
                    |WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN|WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,PixelFormat.TRANSLUCENT);
            if (android.os.Build.VERSION.SDK_INT>=30) window.setFitInsetsTypes(0);
            window.gravity=Gravity.TOP|Gravity.LEFT;
            window.x=wx;
            window.y=wy;
            window.setTitle("桌寵功能選單");
            manager.addView(view,window);
            OverlayCurtain.added(view);
            attached=true;
            return true;
        } catch (IOException | RuntimeException failure) {
            return false;
        }
    }

    /** The pet moved (dragged): the ring moves with it, so they behave as one piece. */
    void follow(View anchor) {
        if (!attached || disposed || window==null) return;
        int[] location=new int[2];
        anchor.getLocationOnScreen(location);
        window.x=Math.round(location[0]+offCx)-petX;
        window.y=Math.round(location[1]+offCy)-petY;
        try {manager.updateViewLayout(view,window);} catch (RuntimeException ignored) {}
    }

    void close() {
        if (disposed) return;
        disposed=true;
        if (attached) {
            attached=false;
            if (view.isAttachedToWindow()) {
                try {manager.removeViewImmediate(view);}
                catch (IllegalArgumentException alreadyDetached) {}
                OverlayCurtain.removed(view);
            }
        }
        view.destroy();
    }

    private int dp(int value) {return Math.round(value*view.getResources().getDisplayMetrics().density);}
}
