package tw.poepocket.reader;

import android.content.Context;
import android.graphics.Color;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.drawable.GradientDrawable;
import android.text.InputType;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.util.function.Consumer;

/**
 * A small "talk to 小克" pill drawn over the pet where she holds the book. It only exists after the pet was tapped,
 * pops in within ~0.2 s, and stays until the pet is tapped again: touching anywhere else only drops the keyboard.
 */
final class PetChatPill {
    private final Context context;
    private final WindowManager manager;
    private final Consumer<String> send;
    private final LinearLayout box;
    private final EditText input;
    private WindowManager.LayoutParams window;
    private boolean attached, typing, closed;
    private int offsetX, offsetY;
    private final boolean finder;

    PetChatPill(Context context,WindowManager manager,Consumer<String> send) {this(context,manager,send,false);}

    /** finder: the 「幫我找」 box that sits above the pet's head (desk pet → 買裝). */
    PetChatPill(Context context,WindowManager manager,Consumer<String> send,boolean finder) {
        this.context=context;
        this.manager=manager;
        this.send=send;
        this.finder=finder;
        box=new LinearLayout(context);
        box.setOrientation(LinearLayout.HORIZONTAL);
        box.setGravity(Gravity.CENTER_VERTICAL);
        box.setPadding(dp(7),0,dp(2),0);
        GradientDrawable bg=new GradientDrawable();
        bg.setColor(Color.argb(240,38,27,25));
        bg.setCornerRadius(dp(11));
        bg.setStroke(dp(1),Color.rgb(0xB7,0x6C,0x44));
        box.setBackground(bg);
        input=new EditText(context);
        input.setBackground(null);
        input.setPadding(0,0,0,0);
        input.setSingleLine(true);
        input.setTextSize(finder?14:11);
        input.setTextColor(Color.rgb(255,240,225));
        input.setHintTextColor(Color.argb(150,255,226,205));
        input.setHint(finder?"幫我找：混抗30 生命70 戒指":"✎");
        input.setInputType(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        input.setImeOptions(EditorInfo.IME_ACTION_SEND);
        input.setOnEditorActionListener((view,action,event)->{
            if (action==EditorInfo.IME_ACTION_SEND || action==EditorInfo.IME_ACTION_DONE) {submit();return true;}
            return false;
        });
        input.setOnTouchListener((view,event)->{
            if (event.getActionMasked()==MotionEvent.ACTION_UP) startTyping();
            return false;
        });
        if (finder) {
            // 台服／國際服 for this search (the same setting the trade search uses); tap to switch
            TextView realm=new TextView(context);
            realm.setTextSize(12);
            realm.setTextColor(Color.rgb(0xFF,0xE9,0xD4));
            realm.setGravity(Gravity.CENTER);
            realm.setPadding(dp(7),0,dp(7),0);
            GradientDrawable chip=new GradientDrawable();
            chip.setColor(Color.rgb(0x7B,0x3C,0x25));
            chip.setCornerRadius(dp(10));
            realm.setBackground(chip);
            android.content.SharedPreferences prefs=CaptureOptions.prefs(context);
            realm.setText("tw".equals(prefs.getString("realm","tw"))?"台服":"國際服");
            realm.setOnClickListener(view->{
                String next="tw".equals(prefs.getString("realm","tw"))?"intl":"tw";
                prefs.edit().putString("realm",next).apply();
                realm.setText("tw".equals(next)?"台服":"國際服");
            });
            LinearLayout.LayoutParams chipParams=new LinearLayout.LayoutParams(-2,dp(22));
            chipParams.setMarginEnd(dp(6));
            box.addView(realm,chipParams);
        }
        box.addView(input,new LinearLayout.LayoutParams(0,-1,1f));
        TextView go=new TextView(context);
        go.setText("›");
        go.setTextColor(Color.WHITE);
        go.setTextSize(13);
        go.setGravity(Gravity.CENTER);
        GradientDrawable dot=new GradientDrawable();
        dot.setShape(GradientDrawable.OVAL);
        dot.setColor(Color.rgb(0xD9,0x77,0x57));
        go.setBackground(dot);
        go.setOnClickListener(view->submit());
        box.addView(go,new LinearLayout.LayoutParams(dp(18),dp(18)));
        box.setOnTouchListener((view,event)->{
            if (event.getActionMasked()==MotionEvent.ACTION_OUTSIDE) {stopTyping();return true;}   // elsewhere: keyboard goes away, the pill stays
            return false;
        });
    }

    /** Over the pet's chest (where the book is), centred, a little narrower than the pet. */
    boolean show(View anchor,Rect area) {
        int[] location=new int[2];
        anchor.getLocationOnScreen(location);
        android.graphics.RectF body=anchor instanceof PetView?((PetView)anchor).characterBounds():new android.graphics.RectF(0,0,anchor.getWidth(),anchor.getHeight());
        int w,h;
        if (finder) {
            // directly above the head, wide enough to type a sentence; if there is no room above, just below the feet
            w=Math.min(dp(260),Math.max(dp(160),area.width()-dp(16)));
            h=dp(36);
            int left=Math.round(location[0]+body.centerX()-w/2f);
            left=Math.max(area.left+dp(8),Math.min(left,area.right-dp(8)-w));
            offsetX=left-location[0];
            int above=Math.round(location[1]+body.top)-h-dp(4);
            offsetY=above>=area.top?Math.round(body.top)-h-dp(4):Math.round(body.bottom)+dp(4);
        } else {
            w=Math.max(dp(60),Math.min(dp(92),Math.round(body.width()*0.9f)));h=dp(22);
            offsetX=Math.round(body.centerX()-w/2f);
            offsetY=Math.round(body.top+body.height()*0.56f);
        }
        window=new WindowManager.LayoutParams(w,h,WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE|WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL
                |WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN|WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS
                |WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH,PixelFormat.TRANSLUCENT);
        if (android.os.Build.VERSION.SDK_INT>=30) window.setFitInsetsTypes(0);
        window.gravity=Gravity.TOP|Gravity.LEFT;
        window.softInputMode=WindowManager.LayoutParams.SOFT_INPUT_ADJUST_NOTHING;
        window.x=location[0]+offsetX;
        window.y=location[1]+offsetY;
        window.setTitle("桌寵對話條");
        try {
            box.setAlpha(0f);
            box.setScaleX(0.85f);
            box.setScaleY(0.85f);
            manager.addView(box,window);
            OverlayCurtain.added(box);
            attached=true;
            box.animate().alpha(1f).scaleX(1f).scaleY(1f).setDuration(200).start();   // pops in about 0.2 s
            if (finder) box.postDelayed(this::startTyping,120);   // the keyboard comes up by itself: type, press ›
            return true;
        } catch (RuntimeException failure) {
            return false;
        }
    }

    /** The pet moved: the pill moves with it. */
    void follow(View anchor) {
        if (!attached || closed || window==null) return;
        int[] location=new int[2];
        anchor.getLocationOnScreen(location);
        window.x=location[0]+offsetX;
        window.y=location[1]+offsetY;
        try {manager.updateViewLayout(box,window);} catch (RuntimeException ignored) {}
    }

    private void startTyping() {
        if (!attached || closed || typing) return;
        typing=true;
        window.flags&=~WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE;
        try {manager.updateViewLayout(box,window);} catch (RuntimeException ignored) {}
        input.requestFocus();
        InputMethodManager imm=(InputMethodManager)context.getSystemService(Context.INPUT_METHOD_SERVICE);
        if (imm!=null) input.post(()->imm.showSoftInput(input,InputMethodManager.SHOW_IMPLICIT));
    }

    private void stopTyping() {
        if (!attached || closed || !typing) return;
        typing=false;
        InputMethodManager imm=(InputMethodManager)context.getSystemService(Context.INPUT_METHOD_SERVICE);
        if (imm!=null) imm.hideSoftInputFromWindow(input.getWindowToken(),0);
        input.clearFocus();
        window.flags|=WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE;
        try {manager.updateViewLayout(box,window);} catch (RuntimeException ignored) {}
    }

    private void submit() {
        String text=input.getText().toString().trim();
        if (text.isEmpty()) {startTyping();return;}
        input.setText("");
        stopTyping();
        send.accept(text);
    }

    void close() {
        if (closed) return;
        stopTyping();
        closed=true;
        if (attached) {
            attached=false;
            if (box.isAttachedToWindow()) {
                try {manager.removeViewImmediate(box);}
                catch (IllegalArgumentException alreadyDetached) {}
                OverlayCurtain.removed(box);
            }
        }
    }

    private int dp(int value) {return Math.round(value*context.getResources().getDisplayMetrics().density);}
}
