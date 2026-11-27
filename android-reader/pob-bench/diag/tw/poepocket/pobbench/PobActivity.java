package tw.poepocket.pobbench;

import android.app.NativeActivity;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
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
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.Toast;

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

    @Override protected void onCreate(Bundle b) {
        WindowManager.LayoutParams lp = getWindow().getAttributes();
        lp.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;
        getWindow().setAttributes(lp);
        super.onCreate(b);
        cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
        addOverlay();
        pollClipOut();
    }

    private File f(String n) { return new File(getFilesDir(), n); }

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

    private void addOverlay() {
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        Button kb = small("鍵盤");
        Button paste = small("貼上");
        col.addView(kb);
        col.addView(paste);
        kb.setOnClickListener(v -> {
            InputMethodManager imm = (InputMethodManager) getSystemService(Context.INPUT_METHOD_SERVICE);
            if (imm != null) imm.toggleSoftInput(InputMethodManager.SHOW_FORCED, 0);
        });
        paste.setOnClickListener(v -> {
            String t = clipboardText();
            if (t == null || t.isEmpty()) { Toast.makeText(this, "剪貼簿是空的", Toast.LENGTH_SHORT).show(); return; }
            write("clip-in.txt", t);
            write("paste-in.txt", t);
            Toast.makeText(this, "已貼上 " + t.length() + " 字", Toast.LENGTH_SHORT).show();
        });
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.END | Gravity.BOTTOM);
        lp.setMargins(0, 0, 12, 80);
        addContentView(col, lp);
    }

    /** PoB's "Copy" buttons write clip-out.txt; mirror it into the Android clipboard. */
    private void pollClipOut() {
        handler.postDelayed(new Runnable() {
            @Override public void run() {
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
                handler.postDelayed(this, 400);
            }
        }, 400);
    }

    @Override public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        if (hasFocus) {
            String t = clipboardText();
            if (t != null && !t.isEmpty()) write("clip-in.txt", t);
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
