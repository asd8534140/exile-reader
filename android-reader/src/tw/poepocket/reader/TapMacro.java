package tw.poepocket.reader;

import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.PixelFormat;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.Toast;

/**
 * Floating 「查」 button: tap = screenshot → Claude reads the tooltip → price check.
 * Long press = switch model / open AI settings. Draggable. (The v1.8.7–1.8.9 tap-recording
 * script was removed in v1.9.1.)
 */
final class TapMacro {
    interface Host {void hideMain(boolean hidden);}
    /** Returns true when a screenshot + AI read was started. */
    interface Capture {boolean run();}

    private static final String PREFS="tap_macro";
    /** Every overlay view this class adds, so nothing can be left behind. */
    private static final java.util.Map<View,WindowManager> ADDED=new java.util.LinkedHashMap<>();

    private final Context context;
    private final WindowManager manager;
    private final Capture aiCapture;
    private Button button;
    private WindowManager.LayoutParams buttonLayout;

    TapMacro(Context context,WindowManager manager,Capture capture,Host host) {
        this.context=context;this.manager=manager;this.aiCapture=capture;
    }

    private SharedPreferences prefs() {return context.getSharedPreferences(PREFS,Context.MODE_PRIVATE);}

    private int dp(int v) {return Math.round(v*context.getResources().getDisplayMetrics().density);}

    static int removeAll() {
        int count=0;
        synchronized (ADDED) {
            for (java.util.Map.Entry<View,WindowManager> e:ADDED.entrySet()) {
                try {e.getValue().removeView(e.getKey());count++;} catch (RuntimeException ignored) {}
            }
            ADDED.clear();
        }
        return count;
    }

    static boolean anyLeft() {synchronized (ADDED) {return !ADDED.isEmpty();}}

    /** Other floating windows (pet bubble) register here too, so 關閉 never leaves one behind. */
    static void track(View view,WindowManager manager) {synchronized (ADDED) {ADDED.put(view,manager);}}
    static void untrack(View view) {synchronized (ADDED) {ADDED.remove(view);}}

    void show() {
        if (button!=null) return;
        button=new Button(context);
        button.setAllCaps(false);
        button.setText("查");
        button.setTextSize(18);
        button.setTextColor(ReaderView.BG);
        android.graphics.drawable.GradientDrawable bg=new android.graphics.drawable.GradientDrawable();
        bg.setColor(ReaderView.GOLD);
        bg.setCornerRadius(dp(24));
        button.setBackground(bg);
        button.setPadding(0,0,0,0);
        button.setContentDescription("截圖 AI 查價（長按：切換模型／設定）");
        buttonLayout=new WindowManager.LayoutParams(dp(49),dp(49),WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE|WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,PixelFormat.TRANSLUCENT);
        buttonLayout.gravity=Gravity.TOP|Gravity.LEFT;
        buttonLayout.x=prefs().getInt("x",dp(8));
        buttonLayout.y=prefs().getInt("y",dp(120));
        button.setOnTouchListener(new DragOrClick());
        manager.addView(button,buttonLayout);
        OverlayCurtain.added(button);
        synchronized (ADDED) {ADDED.put(button,manager);}
    }

    /** Removes only the 「查」 button (the desk pet replaces it); other windows stay. */
    void hide() {
        if (button==null) return;
        try {manager.removeView(button);} catch (RuntimeException ignored) {}
        synchronized (ADDED) {ADDED.remove(button);}
        button=null;
    }

    void dismiss() {
        if (button!=null) {
            try {manager.removeView(button);} catch (RuntimeException ignored) {}
            synchronized (ADDED) {ADDED.remove(button);}
            button=null;
        }
        removeAll();
    }

    /** Drag to move; short tap = AI price check; long press = menu. */
    private final class DragOrClick implements View.OnTouchListener {
        float downX,downY;int startX,startY;boolean moved;long downAt;
        @Override public boolean onTouch(View v,MotionEvent e) {
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    downX=e.getRawX();downY=e.getRawY();startX=buttonLayout.x;startY=buttonLayout.y;moved=false;downAt=e.getEventTime();
                    return true;
                case MotionEvent.ACTION_MOVE:
                    if (Math.abs(e.getRawX()-downX)+Math.abs(e.getRawY()-downY)>dp(8)) moved=true;
                    if (moved) {
                        buttonLayout.x=startX+(int)(e.getRawX()-downX);
                        buttonLayout.y=startY+(int)(e.getRawY()-downY);
                        manager.updateViewLayout(button,buttonLayout);
                    }
                    return true;
                case MotionEvent.ACTION_UP:
                    if (moved) {prefs().edit().putInt("x",buttonLayout.x).putInt("y",buttonLayout.y).apply();return true;}
                    if (e.getEventTime()-downAt>550) menu(); else tap();
                    return true;
                default: return true;
            }
        }
    }

    private void tap() {
        if (aiCapture!=null && aiCapture.run()) return;
        Toast.makeText(context,"還沒設定 Anthropic 金鑰：主畫面「AI 設定」→ 截圖 AI 查價",Toast.LENGTH_LONG).show();
    }

    private void menu() {advancedMenu(context,button);}

    /** Long-press menu (model switch, AI settings); also used by the desk pet. */
    static void advancedMenu(Context context,View anchor) {
        ClaudeKey key=new ClaudeKey(context);
        boolean sonnet=key.model().equals(ClaudeKey.SONNET);
        android.widget.PopupMenu menu=new android.widget.PopupMenu(context,anchor);
        menu.getMenu().add(0,1,0,"模型："+(sonnet?"Sonnet（較準）":"Haiku（便宜）")+" → 切換");
        menu.getMenu().add(0,2,1,"開啟截圖 AI 查價設定");
        menu.setOnMenuItemClickListener(item->{
            if (item.getItemId()==1) {
                key.setModel(sonnet?ClaudeKey.HAIKU:ClaudeKey.SONNET);
                Toast.makeText(context,"已改用 "+(sonnet?"Haiku":"Sonnet"),Toast.LENGTH_SHORT).show();
            } else {
                context.startActivity(new Intent(context,ClaudeSettingsActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            }
            return true;
        });
        menu.show();
    }
}
