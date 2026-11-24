package tw.poepocket.reader;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.graphics.PixelFormat;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;
import org.json.JSONArray;
import org.json.JSONObject;
import java.util.ArrayList;
import java.util.List;

/**
 * 「查」按鈕：replays a tap sequence the user recorded once (GFN keyboard → Ctrl → C → … → send),
 * using the accessibility service's dispatchGesture.  Only runs when the user presses the button.
 * Recording is "teach by doing": each recorded point is also tapped for real so GFN advances.
 */
final class TapMacro {
    interface Host {void hideMain(boolean hidden);}

    private static final String PREFS="tap_macro";
    private final Context context;
    private final WindowManager manager;
    private final Host host;
    private final Handler ui=new Handler(Looper.getMainLooper());
    private final List<int[]> recording=new ArrayList<>();
    private Button button;
    private WindowManager.LayoutParams buttonLayout;
    private LinearLayout panel;
    private TextView panelText;
    private View capture;
    private boolean playing;

    TapMacro(Context context,WindowManager manager,Host host) {
        this.context=context;this.manager=manager;this.host=host;
    }

    private SharedPreferences prefs() {return context.getSharedPreferences(PREFS,Context.MODE_PRIVATE);}

    private int dp(int v) {return Math.round(v*context.getResources().getDisplayMetrics().density);}

    private static int overlayType() {return WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY;}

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
        button.setContentDescription("自動複製並傳送裝備查價（長按：錄製／設定）");
        buttonLayout=new WindowManager.LayoutParams(dp(49),dp(49),overlayType(),
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE|WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,PixelFormat.TRANSLUCENT);
        buttonLayout.gravity=Gravity.TOP|Gravity.LEFT;
        buttonLayout.x=prefs().getInt("x",dp(8));
        buttonLayout.y=prefs().getInt("y",dp(120));
        button.setOnTouchListener(new DragOrClick());
        manager.addView(button,buttonLayout);
    }

    void dismiss() {
        ui.removeCallbacksAndMessages(null);
        removeCapture();
        if (panel!=null) {try {manager.removeView(panel);} catch (RuntimeException ignored) {} panel=null;}
        if (button!=null) {try {manager.removeView(button);} catch (RuntimeException ignored) {} button=null;}
        if (playing) host.hideMain(false);
        playing=false;
    }

    /** Drag to move; short tap = play; long press = menu. */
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
                    if (e.getEventTime()-downAt>550) menu(); else play();
                    return true;
                default: return true;
            }
        }
    }

    private void menu() {
        android.widget.PopupMenu menu=new android.widget.PopupMenu(context,button);
        int steps=load().size();
        menu.getMenu().add(0,1,0,"重新錄製（目前 "+steps+" 步）");
        menu.getMenu().add(0,2,1,"速度："+(delay()>=800?"慢（目前）":"標準（目前）")+" → 切換");
        menu.getMenu().add(0,3,2,"試跑一次");
        menu.setOnMenuItemClickListener(item->{
            if (item.getItemId()==1) startRecording();
            else if (item.getItemId()==2) prefs().edit().putInt("delay",delay()>=800?450:850).apply();
            else play();
            return true;
        });
        menu.show();
    }

    private int delay() {return prefs().getInt("delay",450);}

    // ---- recording ----

    private void startRecording() {
        if (!ScreenshotService.gesturesAvailable()) {
            toast("請先到「設定 → 無障礙」開啟「流亡查閱器單張截圖」（更新後可能要關掉再打開一次）");
            return;
        }
        recording.clear();
        panel=new LinearLayout(context);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setBackgroundColor(Color.argb(235,25,22,19));
        panel.setPadding(dp(10),dp(8),dp(10),dp(8));
        panelText=new TextView(context);
        panelText.setTextColor(ReaderView.INK);
        panelText.setTextSize(13);
        panel.addView(panelText);
        LinearLayout row=new LinearLayout(context);
        row.addView(panelButton("記錄下一點",this::armCapture));
        row.addView(panelButton("復原",()->{if (!recording.isEmpty()) recording.remove(recording.size()-1);updatePanel();}));
        row.addView(panelButton("完成",this::finishRecording));
        row.addView(panelButton("取消",this::cancelRecording));
        panel.addView(row);
        WindowManager.LayoutParams lp=new WindowManager.LayoutParams(WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,overlayType(),WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,PixelFormat.TRANSLUCENT);
        lp.gravity=Gravity.TOP|Gravity.CENTER_HORIZONTAL;
        lp.y=dp(4);
        manager.addView(panel,lp);
        updatePanel();
    }

    private Button panelButton(String text,Runnable run) {
        Button b=new Button(context);
        b.setAllCaps(false);
        b.setText(text);
        b.setTextSize(13);
        b.setOnClickListener(v->run.run());
        return b;
    }

    private void updatePanel() {
        if (panelText==null) return;
        panelText.setText("錄製中：已記錄 "+recording.size()+" 步\n"
            +"照平常順序操作：每一下先按「記錄下一點」，再點 GFN 上要按的位置（App 會替你點下去）。\n"
            +"建議順序：鍵盤圖示 → Ctrl → C → 關鍵盤 → Steam 圖示 → 聊天輸入框 → 鍵盤圖示 → Ctrl → V → Enter → 關鍵盤 → 關閉 Steam。\n"
            +"物品要先選好（游標停在物品上）再開始。");
    }

    private void armCapture() {
        removeCapture();
        TextView layer=new TextView(context);
        layer.setBackgroundColor(Color.argb(40,232,183,121));
        layer.setText("點要按的位置");
        layer.setTextColor(ReaderView.GOLD);
        layer.setTextSize(16);
        layer.setGravity(Gravity.CENTER);
        layer.setOnTouchListener((v,e)->{
            if (e.getActionMasked()==MotionEvent.ACTION_UP) {
                int x=Math.round(e.getRawX()), y=Math.round(e.getRawY());
                removeCapture();
                recording.add(new int[]{x,y});
                updatePanel();
                // Tap for real so GFN moves to the next screen state.
                ui.postDelayed(()->ScreenshotService.tap(x,y,null),120);
            }
            return true;
        });
        WindowManager.LayoutParams lp=new WindowManager.LayoutParams(WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,overlayType(),
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE|WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS
                |WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,PixelFormat.TRANSLUCENT);
        lp.gravity=Gravity.TOP|Gravity.LEFT;
        if (android.os.Build.VERSION.SDK_INT>=28)
            lp.layoutInDisplayCutoutMode=WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;
        capture=layer;
        manager.addView(capture,lp);
    }

    private void removeCapture() {
        if (capture!=null) {try {manager.removeView(capture);} catch (RuntimeException ignored) {} capture=null;}
    }

    private void finishRecording() {
        removeCapture();
        JSONArray points=new JSONArray();
        for (int[] p:recording) points.put(new JSONArray().put(p[0]).put(p[1]));
        android.util.DisplayMetrics m=context.getResources().getDisplayMetrics();
        prefs().edit().putString("points",points.toString()).putString("screen",m.widthPixels+"x"+m.heightPixels).apply();
        closePanel();
        toast("已儲存 "+recording.size()+" 步。之後選好物品按「查」即可。");
    }

    private void cancelRecording() {removeCapture();closePanel();toast("已取消錄製");}

    private void closePanel() {
        if (panel!=null) {try {manager.removeView(panel);} catch (RuntimeException ignored) {} panel=null;panelText=null;}
    }

    // ---- playback ----

    private List<int[]> load() {
        List<int[]> out=new ArrayList<>();
        try {
            JSONArray points=new JSONArray(prefs().getString("points","[]"));
            for (int i=0;i<points.length();i++) out.add(new int[]{points.getJSONArray(i).getInt(0),points.getJSONArray(i).getInt(1)});
        } catch (org.json.JSONException ignored) {}
        return out;
    }

    private void play() {
        if (playing) return;
        List<int[]> steps=load();
        if (steps.isEmpty()) {toast("還沒有錄製腳本，開始錄製。");startRecording();return;}
        if (!ScreenshotService.gesturesAvailable()) {
            toast("無障礙服務未開啟：設定 → 無障礙 →「流亡查閱器單張截圖」");
            return;
        }
        android.util.DisplayMetrics m=context.getResources().getDisplayMetrics();
        String now=m.widthPixels+"x"+m.heightPixels, saved=prefs().getString("screen",now);
        if (!saved.equals(now)) {toast("畫面方向或大小和錄製時不同（"+saved+" → "+now+"），請轉回相同方向或重新錄製。");return;}
        playing=true;
        host.hideMain(true);
        button.setAlpha(0f);
        buttonLayout.flags|=WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE;
        manager.updateViewLayout(button,buttonLayout);
        step(steps,0);
    }

    private void step(List<int[]> steps,int index) {
        if (!playing) return;
        if (index>=steps.size()) {ui.postDelayed(this::endPlay,300);return;}
        int[] p=steps.get(index);
        ui.postDelayed(()->ScreenshotService.tap(p[0],p[1],ok->{
            if (!ok) {endPlay();toast("第 "+(index+1)+" 步點擊失敗，已停止");return;}
            step(steps,index+1);
        }),index==0?150:delay());
    }

    private void endPlay() {
        playing=false;
        host.hideMain(false);
        if (button!=null) {
            button.setAlpha(1f);
            buttonLayout.flags&=~WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE;
            manager.updateViewLayout(button,buttonLayout);
        }
    }

    private void toast(String text) {Toast.makeText(context,text,Toast.LENGTH_LONG).show();}
}
