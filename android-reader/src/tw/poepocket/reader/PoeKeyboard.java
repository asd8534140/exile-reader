package tw.poepocket.reader;

import android.inputmethodservice.InputMethodService;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.InputDevice;
import android.view.KeyCharacterMap;
import android.view.KeyEvent;
import android.view.View;
import android.view.inputmethod.InputConnection;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;

/**
 * 「流亡查閱器鍵盤」: an Android input method with a few big buttons that send ordinary key
 * combinations (the same keys a physical keyboard would): Ctrl+C, and the Steam chat
 * sequence Shift+Tab → Ctrl+V → Enter → Shift+Tab.  Only sent when the user taps a button.
 */
public final class PoeKeyboard extends InputMethodService {
    private final Handler ui=new Handler(Looper.getMainLooper());
    private TextView status;

    @Override public View onCreateInputView() {
        LinearLayout root=new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(ReaderView.BG);
        int pad=dp(6);
        root.setPadding(pad,pad,pad,pad);
        status=new TextView(this);
        status.setTextColor(ReaderView.MUTED);
        status.setTextSize(12);
        status.setText("滑鼠停在裝備上 → 複製 → 傳送（Steam 聊天要先開好與小號的聊天室）");
        root.addView(status);
        LinearLayout row=new LinearLayout(this);
        row.addView(button("複製\nCtrl+C",this::copy),new LinearLayout.LayoutParams(0,dp(64),1));
        row.addView(button("傳送\nShift+Tab → 貼上 → Enter",this::send),new LinearLayout.LayoutParams(0,dp(64),1));
        row.addView(button("複製+傳送\n一次完成",()->{copy();ui.postDelayed(this::send,350);}),new LinearLayout.LayoutParams(0,dp(64),1));
        root.addView(row);
        LinearLayout tools=new LinearLayout(this);
        tools.addView(button("Shift+Tab",()->combo(KeyEvent.KEYCODE_TAB,KeyEvent.META_SHIFT_ON|KeyEvent.META_SHIFT_LEFT_ON,KeyEvent.KEYCODE_SHIFT_LEFT)),
            new LinearLayout.LayoutParams(0,dp(44),1));
        tools.addView(button("Ctrl+Alt+C",()->combo2(KeyEvent.KEYCODE_C)),new LinearLayout.LayoutParams(0,dp(44),1));
        tools.addView(button("Enter",()->tap(KeyEvent.KEYCODE_ENTER,0)),new LinearLayout.LayoutParams(0,dp(44),1));
        tools.addView(button("Esc",()->tap(KeyEvent.KEYCODE_ESCAPE,0)),new LinearLayout.LayoutParams(0,dp(44),1));
        tools.addView(button("換鍵盤",()->{
            if (!switchToPreviousInputMethod()) {
                android.view.inputmethod.InputMethodManager im=getSystemService(android.view.inputmethod.InputMethodManager.class);
                if (im!=null) im.showInputMethodPicker();
            }
        }),new LinearLayout.LayoutParams(0,dp(44),1));
        root.addView(tools);
        return root;
    }

    private Button button(String text,Runnable run) {
        Button b=new Button(this);
        b.setAllCaps(false);
        b.setText(text);
        b.setTextSize(13);
        b.setTextColor(ReaderView.GOLD);
        b.setOnClickListener(v->run.run());
        return b;
    }

    private int dp(int v) {return Math.round(v*getResources().getDisplayMetrics().density);}

    private void copy() {
        combo(KeyEvent.KEYCODE_C,KeyEvent.META_CTRL_ON|KeyEvent.META_CTRL_LEFT_ON,KeyEvent.KEYCODE_CTRL_LEFT);
        say("已送出 Ctrl+C");
    }

    private void send() {
        int shiftTab=KeyEvent.META_SHIFT_ON|KeyEvent.META_SHIFT_LEFT_ON;
        combo(KeyEvent.KEYCODE_TAB,shiftTab,KeyEvent.KEYCODE_SHIFT_LEFT);                   // open Steam overlay
        ui.postDelayed(()->combo(KeyEvent.KEYCODE_V,KeyEvent.META_CTRL_ON|KeyEvent.META_CTRL_LEFT_ON,KeyEvent.KEYCODE_CTRL_LEFT),900);
        ui.postDelayed(()->tap(KeyEvent.KEYCODE_ENTER,0),1200);
        ui.postDelayed(()->{combo(KeyEvent.KEYCODE_TAB,shiftTab,KeyEvent.KEYCODE_SHIFT_LEFT);say("已送出：Shift+Tab → Ctrl+V → Enter → Shift+Tab");},1700);
    }

    private void combo2(int key) {
        int meta=KeyEvent.META_CTRL_ON|KeyEvent.META_CTRL_LEFT_ON|KeyEvent.META_ALT_ON|KeyEvent.META_ALT_LEFT_ON;
        InputConnection ic=getCurrentInputConnection();
        if (ic==null) {say("沒有可輸入的目標（先點一下遊戲畫面）");return;}
        long t=SystemClock.uptimeMillis();
        ic.sendKeyEvent(event(t,KeyEvent.ACTION_DOWN,KeyEvent.KEYCODE_CTRL_LEFT,KeyEvent.META_CTRL_ON|KeyEvent.META_CTRL_LEFT_ON));
        ic.sendKeyEvent(event(t,KeyEvent.ACTION_DOWN,KeyEvent.KEYCODE_ALT_LEFT,meta));
        ic.sendKeyEvent(event(t,KeyEvent.ACTION_DOWN,key,meta));
        ic.sendKeyEvent(event(t,KeyEvent.ACTION_UP,key,meta));
        ic.sendKeyEvent(event(t,KeyEvent.ACTION_UP,KeyEvent.KEYCODE_ALT_LEFT,KeyEvent.META_CTRL_ON|KeyEvent.META_CTRL_LEFT_ON));
        ic.sendKeyEvent(event(t,KeyEvent.ACTION_UP,KeyEvent.KEYCODE_CTRL_LEFT,0));
        say("已送出 Ctrl+Alt+C");
    }

    /** modifier down → key down/up with meta → modifier up, like a physical keyboard. */
    private void combo(int key,int meta,int modifier) {
        InputConnection ic=getCurrentInputConnection();
        if (ic==null) {say("沒有可輸入的目標（先點一下遊戲畫面）");return;}
        long t=SystemClock.uptimeMillis();
        ic.sendKeyEvent(event(t,KeyEvent.ACTION_DOWN,modifier,meta));
        ic.sendKeyEvent(event(t,KeyEvent.ACTION_DOWN,key,meta));
        ic.sendKeyEvent(event(t,KeyEvent.ACTION_UP,key,meta));
        ic.sendKeyEvent(event(t,KeyEvent.ACTION_UP,modifier,0));
    }

    private void tap(int key,int meta) {
        InputConnection ic=getCurrentInputConnection();
        if (ic==null) {say("沒有可輸入的目標（先點一下遊戲畫面）");return;}
        long t=SystemClock.uptimeMillis();
        ic.sendKeyEvent(event(t,KeyEvent.ACTION_DOWN,key,meta));
        ic.sendKeyEvent(event(t,KeyEvent.ACTION_UP,key,meta));
    }

    private static KeyEvent event(long time,int action,int code,int meta) {
        return new KeyEvent(time,time,action,code,0,meta,KeyCharacterMap.VIRTUAL_KEYBOARD,0,0,InputDevice.SOURCE_KEYBOARD);
    }

    private void say(String text) {if (status!=null) status.setText(text);}
}
