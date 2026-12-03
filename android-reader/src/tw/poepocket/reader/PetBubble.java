package tw.poepocket.reader;

import android.content.Context;
import android.graphics.Color;
import android.graphics.PixelFormat;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;
import android.widget.LinearLayout;
import android.widget.TextView;

/**
 * White two-line speech bubble over the pet (bold title + grey status). Its own overlay window
 * that never takes touches (FLAG_NOT_TOUCHABLE), so the game underneath keeps working.
 */
final class PetBubble {
    private final Context context;
    private final WindowManager manager;
    private final Handler ui=new Handler(Looper.getMainLooper());
    private final LinearLayout box;
    private final TextView title, status;
    private final WindowManager.LayoutParams layout;
    private boolean shown;
    private int anchorX,anchorY,anchorW,anchorH,screenW,screenH;
    private final Runnable hide=this::hide;

    PetBubble(Context context,WindowManager manager) {
        this.context=context;this.manager=manager;
        box=new LinearLayout(context);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(11),dp(6),dp(11),dp(7));
        GradientDrawable bg=new GradientDrawable();
        bg.setColor(Color.argb(240,255,255,255));
        bg.setCornerRadius(dp(16));
        bg.setStroke(dp(1),Color.argb(60,0xD9,0x77,0x57));
        box.setBackground(bg);
        box.setElevation(dp(3));
        title=new TextView(context);
        title.setTextSize(13);
        title.setTypeface(Typeface.DEFAULT,Typeface.BOLD);
        title.setTextColor(Color.rgb(0x3B,0x2A,0x20));
        title.setMaxLines(1);
        title.setEllipsize(android.text.TextUtils.TruncateAt.END);
        status=new TextView(context);
        status.setTextSize(11);
        status.setTextColor(Color.rgb(0x8A,0x7A,0x6E));
        status.setMaxLines(3);
        status.setEllipsize(android.text.TextUtils.TruncateAt.END);
        box.addView(title);
        box.addView(status);
        layout=new WindowManager.LayoutParams(WindowManager.LayoutParams.WRAP_CONTENT,WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE|WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
                |WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,PixelFormat.TRANSLUCENT);
        layout.gravity=Gravity.TOP|Gravity.LEFT;
        layout.setTitle("桌寵對話泡泡");
    }

    private int dp(int v) {return Math.round(v*context.getResources().getDisplayMetrics().density);}

    /** Where the pet window is now; the bubble follows it. */
    void anchor(int x,int y,int width,int height,int screenWidth,int screenHeight) {
        anchorX=x;anchorY=y;anchorW=width;anchorH=height;screenW=screenWidth;screenH=screenHeight;
        if (shown) place();
    }

    /** Show for {@code millis} ms (0 = until hidden or replaced). */
    void show(String heading,String detail,long millis) {
        if (anchorW<=0 || anchorH<=0) return;   // the pet has not been placed yet: never open at the corner
        title.setText(heading==null?"":heading);
        status.setText(detail==null?"":detail);
        status.setVisibility(detail==null||detail.isEmpty()?View.GONE:View.VISIBLE);
        int maxWidth=Math.min(dp(240),Math.max(dp(120),screenW-dp(16)));
        title.setMaxWidth(maxWidth-dp(22));
        status.setMaxWidth(maxWidth-dp(22));
        try {
            if (!shown) {
                place();
                manager.addView(box,layout);
                OverlayCurtain.added(box);
                TapMacro.track(box,manager);
                shown=true;
            }
            place();
        } catch (RuntimeException ignored) {shown=false;return;}
        ui.removeCallbacks(hide);
        if (millis>0) ui.postDelayed(hide,millis);
    }

    private void place() {
        box.measure(View.MeasureSpec.makeMeasureSpec(Math.max(1,screenW),View.MeasureSpec.AT_MOST),
            View.MeasureSpec.makeMeasureSpec(0,View.MeasureSpec.UNSPECIFIED));
        int[] at=PetMath.bubblePosition(anchorX,anchorY,anchorW,anchorH,box.getMeasuredWidth(),box.getMeasuredHeight(),
            screenW,screenH,dp(3));
        layout.x=at[0];layout.y=at[1];
        if (shown) try {manager.updateViewLayout(box,layout);} catch (RuntimeException ignored) {}
    }

    boolean showing() {return shown;}

    void hide() {
        ui.removeCallbacks(hide);
        if (!shown) return;
        shown=false;
        try {manager.removeView(box);} catch (RuntimeException ignored) {}
        OverlayCurtain.removed(box);
        TapMacro.untrack(box);
    }
}
