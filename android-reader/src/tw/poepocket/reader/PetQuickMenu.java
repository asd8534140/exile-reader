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

    PetQuickMenu(Context context,WindowManager manager,Consumer<String> select,Runnable dismiss,View.OnTouchListener petTouch,Consumer<int[]> nudge) {
        this.manager=manager;
        this.nudge=nudge;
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
    /** Angles (deg, 0 = right, -90 = up) on an ellipse that hugs the pet; the gap at the bottom is for 離開 under its feet. */
    private static final int[] ARC_ABOVE={-200,-156,-112,-68,-24,20};

    private WindowManager.LayoutParams window;
    private int size,petX,petY,petHalfW,petHalfH;
    private boolean forwarding;
    private long longPressAt;
    private final View.OnTouchListener petTouch;
    private final Consumer<int[]> nudge;
    private float offCx,offCy;   // centre of the visible character relative to the pet view

    /** Round buttons sit close around the pet; 離開 sits under its feet. The window is a transparent square around the pet. */
    boolean show(View anchor,Rect area) {
        petTarget=anchor;
        int[] location=new int[2];
        anchor.getLocationOnScreen(location);
        // hug the visible character, not the (larger) sprite frame
        android.graphics.RectF body=anchor instanceof PetView?((PetView)anchor).characterBounds():new android.graphics.RectF(0,0,anchor.getWidth(),anchor.getHeight());
        offCx=body.centerX();offCy=body.centerY();
        int cx=Math.round(location[0]+offCx), cy=Math.round(location[1]+offCy);
        int btn=dp(38), gap=dp(3), margin=dp(8);
        int hw=Math.max(Math.round(body.width()/2),dp(20)), hh=Math.max(Math.round(body.height()/2),dp(20));
        double rx=hw+btn/2.0+gap, ry=hh+btn/2.0+gap;
        // adjacent buttons must not touch: grow the ellipse until the chord is wide enough
        double k=1;
        for (; k<1.9; k+=0.04) {
            double min=1e9;
            for (int i=0;i+1<ARC_ABOVE.length;i++) {
                double a1=Math.toRadians(ARC_ABOVE[i]),a2=Math.toRadians(ARC_ABOVE[i+1]);
                min=Math.min(min,Math.hypot(rx*k*(Math.cos(a1)-Math.cos(a2)),ry*k*(Math.sin(a1)-Math.sin(a2))));
            }
            if (min>=btn+dp(3)) break;
        }
        rx*=k;ry*=k;
        size=(int)Math.ceil(2*(Math.max(rx,ry)+btn/2.0+margin));
        if (area.width()<size || area.height()<size) return false;
        // near a screen edge the ring would be cut off: nudge the pet (and so the ring) inward just enough
        int needX=(int)Math.ceil(rx+btn/2.0+margin), needTop=(int)Math.ceil(ry+btn/2.0+margin);
        int needBottom=Math.max(needTop,hh+dp(22)+dp(8));
        int dx=cx-needX<area.left?area.left+needX-cx:cx+needX>area.right?area.right-needX-cx:0;
        int dy=cy-needTop<area.top?area.top+needTop-cy:cy+needBottom>area.bottom?area.bottom-needBottom-cy:0;
        if ((dx!=0 || dy!=0) && nudge!=null) {nudge.accept(new int[]{dx,dy});cx+=dx;cy+=dy;}
        int wx=PetMath.clamp(cx-size/2,area.left,Math.max(area.left,area.right-size));
        int wy=PetMath.clamp(cy-size/2,area.top,Math.max(area.top,area.bottom-size));
        petX=cx-wx; petY=cy-wy; petHalfW=hw; petHalfH=hh;
        boolean flip=petY-ry-btn/2.0<dp(2);          // no room above: fan out below, 離開 goes above the head
        float d=view.getResources().getDisplayMetrics().density;
        StringBuilder items=new StringBuilder();
        for (int i=0;i<ITEMS.length;i++) {
            double ang=Math.toRadians(flip?-ARC_ABOVE[i]:ARC_ABOVE[i]);
            float x=(petX+(float)(rx*Math.cos(ang)))/d, y=(petY+(float)(ry*Math.sin(ang)))/d;
            items.append("<a class=\"b\" href=\"/").append(ITEMS[i][0]).append("\" style=\"left:").append(Math.round(x))
                .append("px;top:").append(Math.round(y)).append("px;--i:").append(i).append("\"><i>").append(ITEMS[i][1])
                .append("</i><b>").append(ITEMS[i][2]).append("</b></a>\n");
        }
        StringBuilder sparks=new StringBuilder();
        int[][] spots={{-150,10},{-95,8},{-40,10},{-195,5},{10,5}};
        for (int i=0;i<spots.length;i++) {
            double ang=Math.toRadians(flip?-spots[i][0]:spots[i][0]);
            double rr=Math.max(rx,ry)+btn/2.0+dp(spots[i][1]);
            float x=(petX+(float)(rr*Math.cos(ang)))/d, y=(petY+(float)(rr*Math.sin(ang)))/d;
            sparks.append("<span class=\"spark\" style=\"left:").append(Math.round(x)).append("px;top:").append(Math.round(y))
                .append("px;animation-delay:").append(i*0.3f).append("s\">✦</span>");
        }
        int exitH=dp(22);
        int exitY=flip?petY-hh-exitH-dp(2):Math.min(size-exitH-dp(2),petY+hh+dp(2));
        try {
            if (source==null) try (InputStream input=view.getContext().getAssets().open(PAGE)) {
                java.io.ByteArrayOutputStream bytes=new java.io.ByteArrayOutputStream();
                byte[] buffer=new byte[4096];
                for (int n;(n=input.read(buffer))!=-1;) bytes.write(buffer,0,n);
                source=bytes.toString("UTF-8");
            }
            double ringR=Math.max(rx,ry);
            String html=source.replace("{{BTN}}",String.valueOf(Math.round(btn/d)))
                .replace("{{RING_L}}",String.valueOf(Math.round((petX-rx)/d))).replace("{{RING_T}}",String.valueOf(Math.round((petY-ry)/d)))
                .replace("{{RING_W}}",String.valueOf(Math.round(2*rx/d))).replace("{{RING_H}}",String.valueOf(Math.round(2*ry/d)))
                .replace("{{ITEMS}}",items.toString()).replace("{{SPARKS}}",sparks.toString())
                .replace("{{EXIT_X}}",String.valueOf(Math.round(petX/d))).replace("{{EXIT_Y}}",String.valueOf(Math.round(exitY/d)));
            view.loadDataWithBaseURL(ORIGIN,html,"text/html","UTF-8",null);
            window=new WindowManager.LayoutParams(size,size,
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
