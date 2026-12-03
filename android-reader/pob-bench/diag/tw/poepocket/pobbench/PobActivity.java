package tw.poepocket.pobbench;

import android.app.NativeActivity;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.graphics.Color;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.WindowInsets;
import android.view.WindowInsetsController;
import android.view.WindowManager;
import android.view.inputmethod.InputMethodManager;
import android.app.AlertDialog;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.PopupWindow;
import android.widget.Toast;
import android.graphics.drawable.ColorDrawable;

import java.io.File;
import java.io.FileOutputStream;
import java.io.FileInputStream;
import java.nio.charset.StandardCharsets;

/**
 * NativeActivity that runs PoB fullscreen (immersive, under the camera cut-out) in the :pob process.
 * It also owns two small overlay buttons (keyboard / paste) and syncs the Android clipboard with PoB through files:
 *   clip-out.txt  PoB -> clipboard        clip-in.txt  clipboard -> PoB        paste-in.txt  typed into PoB as characters
 */
public class PobActivity extends NativeActivity {
    private final Handler handler = new Handler(Looper.getMainLooper());
    private ClipboardManager cm;
    private PopupWindow popup;

    @Override protected void onCreate(Bundle b) {
        WindowManager.LayoutParams lp = getWindow().getAttributes();
        lp.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;
        getWindow().setAttributes(lp);
        super.onCreate(b);
        cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
        buildOverlay();   // clipboard polling starts in onResume
    }

    private File f(String n) { return new File(getFilesDir(), n); }

    private void trace(String m) {
        try (FileOutputStream o = new FileOutputStream(f("pob-trace.txt"), true)) {
            o.write(("[" + System.currentTimeMillis() / 1000 + "] java: " + m + "\n").getBytes(StandardCharsets.UTF_8));
        } catch (Throwable t) { }
    }

    private String read(File x) {
        try (FileInputStream in = new FileInputStream(x)) {
            java.io.ByteArrayOutputStream o = new java.io.ByteArrayOutputStream();
            byte[] buf = new byte[8192]; int n;
            while ((n = in.read(buf)) > 0) o.write(buf, 0, n);
            return new String(o.toByteArray(), StandardCharsets.UTF_8);
        } catch (Throwable t) { return null; }
    }

    private void write(String name, String text) {
        try {
            File tmp = f(name + ".tmp");
            try (FileOutputStream o = new FileOutputStream(tmp)) { o.write(text.getBytes(StandardCharsets.UTF_8)); }
            tmp.renameTo(f(name));
        } catch (Throwable t) { }
    }

    private String clipboardText() {
        try {
            ClipData d = cm.getPrimaryClip();
            if (d == null || d.getItemCount() == 0) return null;
            CharSequence c = d.getItemAt(0).coerceToText(this);
            return c == null ? null : c.toString();
        } catch (Throwable t) { return null; }
    }

    private Button small(String t) {
        Button b = new Button(this);
        b.setText(t);
        b.setTextSize(12);
        b.setAllCaps(false);
        b.setMinWidth(0); b.setMinimumWidth(0); b.setMinHeight(0); b.setMinimumHeight(0);
        b.setPadding(18, 10, 18, 10);
        b.setTextColor(Color.WHITE);
        b.setBackgroundColor(Color.argb(140, 40, 40, 40));
        return b;
    }

    private boolean langIsZh() {
        String t = read(f("lang.txt"));
        return t == null || !t.trim().equals("en");
    }

    private void sendEsc() { trace("Esc pressed"); write("key-cmd.txt", "esc"); }

    /** Finish this activity (back to the diagnostics home page) and end the :pob process: winit cannot start a second event loop in a living process. */
    private void exitPob() {
        trace("exit pressed: starting the home page and ending the :pob process");
        try {
            Intent i = new Intent(this, Diag.class);
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
            startActivity(i);
        } catch (Throwable t) { trace("exit: startActivity failed " + t); }
        // do not go through finish()/onDestroy: the native glue waits for the native thread there and can block the main thread
        handler.postDelayed(() -> android.os.Process.killProcess(android.os.Process.myPid()), 200);
    }

    /** Android Back = Esc inside PoB (closes popups / goes up one level); leaving is the explicit 離開 button. */
    @Override public void onBackPressed() { sendEsc(); }

    private boolean dialogShowing;
    private String lastClip = "";
    /** while the dialog text sits in clip-in.txt waiting for PoB's Ctrl+V, the Android clipboard must not overwrite it */
    private long holdClipUntil = 0;

    /**
     * A normal dialog window has its own focus and input method, so typing (incl. IME composing) works.
     * replaceAll = true  : the dialog edits the focused PoB edit box (prefilled with its text; result replaces everything)
     * replaceAll = false : manual "輸入" button; result is inserted at the caret.
     */
    private void showInputDialog(String initial, boolean multiline, final boolean replaceAll) {
        if (dialogShowing) return;
        dialogShowing = true;
        trace("text dialog shown (" + (initial == null ? 0 : initial.length()) + " chars)");
        final EditText e = new EditText(this);
        e.setMinLines(multiline ? 4 : 1);
        if (!multiline) e.setSingleLine(false);
        e.setText(initial == null ? "" : initial);
        e.setSelection(e.getText().length());
        e.setHint("在這裡打字或貼上");
        AlertDialog d = new AlertDialog.Builder(this)
                .setTitle(replaceAll ? "編輯輸入框" : "輸入文字")
                .setView(e)
                .setPositiveButton("確定", (dlg, w) -> sendText(e.getText().toString(), replaceAll))
                .setNegativeButton("取消", null)
                .create();
        d.setOnDismissListener(dlg -> dialogShowing = false);
        d.getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE);
        d.show();
    }

    /** Short plain text goes in as characters; anything longer (e.g. a build code) goes through PoB's own Ctrl+V once. */
    private void sendText(String t, boolean replaceAll) {
        trace("dialog OK: " + t.length() + " chars, replaceAll=" + replaceAll);
        holdClipUntil = System.currentTimeMillis() + 4000;
        handler.postDelayed(() -> { String c = clipboardText(); if (c != null) { lastClip = c; write("clip-in.txt", c); } }, 4200);
        if (replaceAll) {
            write("clip-in.txt", t);
            write("input-set.txt", "1");
        } else if (t.length() <= 20) {
            write("paste-in.txt", t);
        } else {
            write("clip-in.txt", t);
            write("paste-cmd.txt", "v");
        }
    }

    private LinearLayout overlayView;

    private boolean treeAlloc() {
        try { String t = read(f("tree-mode.txt")); return t != null && t.trim().equals("alloc"); } catch (Throwable e) { return false; }
    }

    private void buildOverlay() {
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        final Button lang = small(langIsZh() ? "EN" : "中");
        final Button mode = small(treeAlloc() ? "樹:配點" : "樹:預覽");
        Button esc = small("Esc");
        Button quit = small("離開");
        col.addView(lang);
        col.addView(mode);
        col.addView(esc);
        col.addView(quit);
        lang.setOnClickListener(v -> {
            boolean zh = langIsZh();
            String next = zh ? "en" : "zh";
            write("lang.txt", next);
            write("lang-set.txt", next);
            lang.setText(zh ? "中" : "EN");
            trace("language button: " + next);
        });
        mode.setOnClickListener(v -> {
            boolean alloc = treeAlloc();
            write("tree-mode.txt", alloc ? "preview" : "alloc");
            mode.setText(alloc ? "樹:預覽" : "樹:配點");
            Toast.makeText(this, alloc ? "預覽模式：點天賦只看說明，不會配點" : "配點模式：點天賦會配點／取消", Toast.LENGTH_SHORT).show();
            trace("tree mode: " + (alloc ? "preview" : "alloc"));
        });
        esc.setOnClickListener(v -> sendEsc());
        quit.setOnClickListener(v -> new AlertDialog.Builder(this)
                .setTitle("離開 PoB？")
                .setMessage("回到診斷首頁。尚未儲存的 build 會消失。")
                .setPositiveButton("離開", (dlg, w) -> exitPob())
                .setNegativeButton("取消", null)
                .show());
        overlayView = col;
    }

    /** NativeActivity hands its window surface to native code, so ordinary Views are never drawn; a PopupWindow has its own window. */
    private void showOverlay() {
        if (overlayView == null || (popup != null && popup.isShowing())) return;
        try {
            popup = new PopupWindow(overlayView, android.view.ViewGroup.LayoutParams.WRAP_CONTENT, android.view.ViewGroup.LayoutParams.WRAP_CONTENT, false);
            popup.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            popup.setTouchable(true);
            popup.setOutsideTouchable(false);
            popup.showAtLocation(getWindow().getDecorView(), Gravity.END | Gravity.BOTTOM, 12, 80);
        } catch (Throwable t) { }
    }

    @Override protected void onDestroy() {
        handler.removeCallbacks(clipPoll);
        try { if (popup != null) popup.dismiss(); } catch (Throwable t) { }
        super.onDestroy();
    }

    // Polling only while PoB is in front (GPT #7248265048 耗電): one runnable, started in onResume, stopped in onPause /
    // onDestroy. Files PoB writes meanwhile (clip-out.txt, input-req.txt) wait on disk and are handled on return.
    @Override protected void onResume() {
        super.onResume();
        pollClipOut();
    }

    @Override protected void onPause() {
        handler.removeCallbacks(clipPoll);
        super.onPause();
    }

    /** PoB's "Copy" buttons write clip-out.txt; mirror it into the Android clipboard. Idempotent: never two loops. */
    private void pollClipOut() {
        handler.removeCallbacks(clipPoll);
        handler.postDelayed(clipPoll, 400);
    }

    private final Runnable clipPoll = new Runnable() {
            @Override public void run() {
                if (hasWindowFocus() && !dialogShowing && System.currentTimeMillis() > holdClipUntil) {
                    String c = clipboardText();
                    if (c != null && !c.equals(lastClip)) { lastClip = c; write("clip-in.txt", c); }
                }
                File rq = f("input-req.txt");
                if (rq.exists()) {
                    String r = read(rq);
                    rq.delete();
                    if (r != null && !dialogShowing) {
                        int nl = r.indexOf('\n');
                        boolean ml = nl > 0 && r.charAt(0) == '1';
                        showInputDialog(nl >= 0 ? r.substring(nl + 1) : "", ml, true);
                    }
                }
                File o = f("clip-out.txt");
                if (o.exists()) {
                    String t = read(o);
                    o.delete();
                    if (t != null) {
                        try {
                            cm.setPrimaryClip(ClipData.newPlainText("PoB", t));
                            Toast.makeText(PobActivity.this, "已複製", Toast.LENGTH_SHORT).show();
                        } catch (Throwable e) { }
                    }
                }
                handler.postDelayed(this, 250);
            }
        };

    @Override public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        if (hasFocus) {
            getWindow().getDecorView().post(this::showOverlay);
            String t = clipboardText();
            if (t != null && !t.isEmpty() && System.currentTimeMillis() > holdClipUntil) write("clip-in.txt", t);
        }
        if (hasFocus && Build.VERSION.SDK_INT >= 30) {
            getWindow().setDecorFitsSystemWindows(false);
            WindowInsetsController c = getWindow().getInsetsController();
            if (c != null) {
                c.hide(WindowInsets.Type.systemBars());
                c.setSystemBarsBehavior(WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE);
            }
        }
    }
}
