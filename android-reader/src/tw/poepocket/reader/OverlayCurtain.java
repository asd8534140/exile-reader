package tw.poepocket.reader;

import android.content.Context;
import android.view.View;
import android.view.inputmethod.InputMethodManager;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;

/**
 * 截圖遮簾：本 App 加到畫面上的每一個浮窗（主浮窗、桌寵泡泡、圈圈選單、聊天／尋找膠囊、對話框、框選／預覽、倉庫標籤、
 * 連點按鈕）在 addView 後登記。取圖前 {@link #close} 一次全部隱藏並收起鍵盤；取到圖、失敗、取消或逾時就 {@link #open}，
 * 只把這次遮掉的（當時看得到、之後沒被別人改過的）恢復，不重開已關的選單或鍵盤。全部在主執行緒呼叫。
 * 不操作背後的遊戲、不跳離 GFN，也不繞過 FLAG_SECURE。
 */
final class OverlayCurtain {
    private static final Map<View,Boolean> windows=new WeakHashMap<>();

    private OverlayCurtain() {}

    /** A window root this app just added with WindowManager.addView (or a dialog's decor view). */
    static void added(View window) {if (window!=null) windows.put(window,Boolean.TRUE);}

    static void removed(View window) {if (window!=null) windows.remove(window);}

    static final class Token {
        final List<View> hidden=new ArrayList<>();
        final long at=android.os.SystemClock.elapsedRealtime();
        boolean restored;
        int count() {return hidden.size();}
    }

    /** Hide every visible overlay window of this app and dismiss the keyboard; returns what to restore. */
    static Token close(Context context) {
        Token token=new Token();
        InputMethodManager ime=context==null?null:(InputMethodManager)context.getSystemService(Context.INPUT_METHOD_SERVICE);
        for (View window:new ArrayList<>(windows.keySet())) {
            if (window==null || !window.isAttachedToWindow()) continue;
            if (ime!=null && window.findFocus()!=null) {
                try {ime.hideSoftInputFromWindow(window.getWindowToken(),0);} catch (RuntimeException ignored) {}
            }
            if (window.getVisibility()!=View.VISIBLE) continue;
            window.setVisibility(View.INVISIBLE);
            token.hidden.add(window);
        }
        return token;
    }

    /** Show again what {@link #close} hid (once; windows removed or changed meanwhile are left alone). */
    static void open(Token token) {
        if (token==null || token.restored) return;
        token.restored=true;
        for (View window:token.hidden)
            if (window.isAttachedToWindow() && window.getVisibility()==View.INVISIBLE) window.setVisibility(View.VISIBLE);
    }

    /** Number of registered windows still on screen (diagnostics). */
    static int attached() {
        int n=0;
        for (View window:windows.keySet()) if (window!=null && window.isAttachedToWindow()) n++;
        return n;
    }
}
