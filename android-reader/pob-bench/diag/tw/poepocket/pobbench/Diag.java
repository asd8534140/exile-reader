package tw.poepocket.pobbench;

import android.app.Activity;
import android.app.ActivityManager;
import android.app.ApplicationExitInfo;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.graphics.Typeface;
import android.os.Build;
import android.os.Bundle;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.FileOutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.io.File;
import java.io.FileInputStream;
import java.io.InputStreamReader;
import java.util.List;

/** Launcher: shows what happened last time PoB (separate process ":pob") started, so a phone-only user can copy the report. */
public class Diag extends Activity {
    private static final String BASE = "https://github.com/asd8534140/exile-reader/releases/download/pobdata-5606cc64-v3/";
    private TextView out;
    private TextView status;
    private volatile boolean downloading;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(24, 48, 24, 24);
        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        Button start = btn("啟動 PoB");
        Button refresh = btn("重新整理");
        Button copy = btn("複製報告");
        Button miss = btn("複製缺詞");
        Button dli = btn("圖片包");
        bar.addView(start); bar.addView(dli); bar.addView(miss); bar.addView(refresh); bar.addView(copy);
        root.addView(bar);
        LinearLayout sc = new LinearLayout(this);
        sc.setOrientation(LinearLayout.HORIZONTAL);
        TextView lab = new TextView(this); lab.setText("PoB 畫面縮放（預設 1.4，數字越小畫面越多）："); sc.addView(lab);
        for (final String v : new String[]{"1.0", "1.2", "1.4", "1.8", "2.2"}) {
            Button b2 = btn(v);
            b2.setOnClickListener(w -> {
                try (java.io.FileWriter fw = new java.io.FileWriter(new File(getFilesDir(), "ui-scale.txt"))) { fw.write(v); } catch (Throwable t) { }
                Toast.makeText(this, "縮放 " + v + "（下次啟動 PoB 生效）", Toast.LENGTH_SHORT).show();
            });
            sc.addView(b2);
        }
        root.addView(sc);
        status = new TextView(this);
        status.setTextSize(13);
        root.addView(status);
        ScrollView sv = new ScrollView(this);
        out = new TextView(this);
        out.setTextSize(11);
        out.setTypeface(Typeface.MONOSPACE);
        out.setTextIsSelectable(true);
        sv.addView(out);
        root.addView(sv, new LinearLayout.LayoutParams(-1, 0, 1f));
        setContentView(root);
        dli.setOnClickListener(v -> status.setText("圖片包（448 MB）因為專案是私人的，App 無法直接下載；先不影響測試。有 Wi-Fi 時再另外處理。"));
        start.setOnClickListener(v -> {
            if (!dataReady()) { status.setText("核心資料已內建，不需下載"); return; }
            // make sure no half-dead :pob process from an earlier run is still around (winit cannot start a second event loop in it)
            try { ((ActivityManager) getSystemService(Context.ACTIVITY_SERVICE)).killBackgroundProcesses(getPackageName()); } catch (Throwable t) { }
            appendTrace("start pressed");
            new android.os.Handler(android.os.Looper.getMainLooper()).postDelayed(() -> {
                try { startActivity(new Intent(this, PobActivity.class)); }
                catch (Throwable t) { out.setText("startActivity failed: " + t); }
            }, 300);
        });
        refresh.setOnClickListener(v -> { out.setText(report()); showStatus(); });
        miss.setOnClickListener(v -> {
            String t = read(new File(getFilesDir(), "untranslated.txt"), 200000);
            ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
            cm.setPrimaryClip(ClipData.newPlainText("untranslated", t));
            Toast.makeText(this, "已複製缺詞清單（給 GPT／Work 補譯）", Toast.LENGTH_SHORT).show();
        });
        copy.setOnClickListener(v -> {
            ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
            cm.setPrimaryClip(ClipData.newPlainText("pobbench", out.getText()));
            Toast.makeText(this, "已複製，貼給小克／GPT", Toast.LENGTH_SHORT).show();
        });
        out.setText(report());
        showStatus();
    }

    private File dir(String n) { return new File(getFilesDir(), n); }
    private boolean dataReady() { return true; }
    private void showStatus() {
        if (downloading) return;
        status.setText((dir("src/lua/xml.lua").exists() ? "核心資料：已解壓" : "核心資料：內建於 APK，第一次啟動時解壓") + (dir("pob-images.zip").exists() ? "；圖片包已下載待解壓" : ""));
    }

    private void download(String name) {
        if (downloading) return;
        if (name.equals("pob-core.zip") && dataReady()) { status.setText("核心資料已就緒，不需要再下載"); return; }
        downloading = true;
        new Thread(() -> {
            File part = dir(name + ".part"), fin = dir(name);
            try {
                long have = part.exists() ? part.length() : 0;
                HttpURLConnection c = (HttpURLConnection) new URL(BASE + name).openConnection();
                c.setConnectTimeout(20000); c.setReadTimeout(30000);
                if (have > 0) c.setRequestProperty("Range", "bytes=" + have + "-");
                int code = c.getResponseCode();
                if (code != 200 && code != 206) throw new java.io.IOException("HTTP " + code);
                if (code == 200) have = 0;
                long total = have + c.getContentLengthLong();
                long done = have, last = 0;
                try (InputStream in = c.getInputStream(); OutputStream o = new FileOutputStream(part, have > 0)) {
                    byte[] buf = new byte[1 << 16]; int n;
                    while ((n = in.read(buf)) > 0) {
                        o.write(buf, 0, n); done += n;
                        long now = System.currentTimeMillis();
                        if (now - last > 400) { last = now; final long d = done, t = total; runOnUiThread(() -> status.setText("下載中 " + d / 1048576 + " / " + t / 1048576 + " MB")); }
                    }
                }
                if (!part.renameTo(fin)) throw new java.io.IOException("rename failed");
                runOnUiThread(() -> status.setText("下載完成（" + fin.length() / 1048576 + " MB）。現在可按「啟動 PoB」，第一次會解壓。"));
            } catch (Throwable t) {
                runOnUiThread(() -> status.setText("下載失敗：" + t + "（再按一次會從中斷處續傳）"));
            } finally { downloading = false; }
        }).start();
    }

    private void appendTrace(String m) {
        try (java.io.FileOutputStream o = new java.io.FileOutputStream(new File(getFilesDir(), "pob-trace.txt"), true)) {
            o.write(("[" + System.currentTimeMillis() / 1000 + "] diag: " + m + "\n").getBytes("UTF-8"));
        } catch (Throwable t) { }
    }

    private Button btn(String t) { Button x = new Button(this); x.setText(t); return x; }

    private String report() {
        StringBuilder sb = new StringBuilder();
        sb.append("PobBench 診斷報告\n");
        sb.append(Build.MANUFACTURER).append(' ').append(Build.MODEL).append("  Android ").append(Build.VERSION.RELEASE)
          .append(" (API ").append(Build.VERSION.SDK_INT).append(")  abi=").append(Build.SUPPORTED_ABIS[0]).append('\n');
        ActivityManager am = (ActivityManager) getSystemService(Context.ACTIVITY_SERVICE);
        ActivityManager.MemoryInfo mi = new ActivityManager.MemoryInfo();
        am.getMemoryInfo(mi);
        sb.append("RAM total ").append(mi.totalMem / 1048576).append(" MB, avail ").append(mi.availMem / 1048576).append(" MB\n");
        sb.append("pageSize=").append(android.system.Os.sysconf(android.system.OsConstants._SC_PAGESIZE)).append('\n');
        sb.append("\n== 原生端足跡（pob-trace.txt）==\n");
        sb.append(read(new File(getFilesDir(), "pob-trace.txt"), 6000));
        if (Build.VERSION.SDK_INT >= 30) {
            sb.append("\n== 上次結束原因（ApplicationExitInfo）==\n");
            try {
                List<ApplicationExitInfo> l = am.getHistoricalProcessExitReasons(getPackageName(), 0, 5);
                for (ApplicationExitInfo e : l) {
                    sb.append(e.getProcessName()).append(" reason=").append(e.getReason()).append(" status=").append(e.getStatus())
                      .append(" desc=").append(e.getDescription()).append(" t=").append(e.getTimestamp()).append('\n');
                }
            } catch (Throwable t) { sb.append("n/a ").append(t).append('\n'); }
        }
        sb.append("\n== logcat（本程式）==\n");
        sb.append(logcat());
        return sb.toString();
    }

    private String read(File f, int max) {
        if (!f.exists()) return "(沒有檔案：原生程式碼還沒執行到寫第一行)\n";
        try (BufferedReader r = new BufferedReader(new InputStreamReader(new FileInputStream(f)))) {
            StringBuilder sb = new StringBuilder(); String s;
            while ((s = r.readLine()) != null) sb.append(s).append('\n');
            return sb.length() > max ? sb.substring(sb.length() - max) : sb.toString();
        } catch (Throwable t) { return "read failed " + t + "\n"; }
    }

    private String logcat() {
        try {
            Process p = new ProcessBuilder("logcat", "-d", "-t", "400", "-v", "threadtime").redirectErrorStream(true).start();
            StringBuilder sb = new StringBuilder();
            try (BufferedReader r = new BufferedReader(new InputStreamReader(p.getInputStream()))) {
                String s;
                while ((s = r.readLine()) != null) {
                    if (s.contains("PobBench") || s.contains("AndroidRuntime") || s.contains("DEBUG") || s.contains("libc")
                        || s.contains("rusty") || s.contains("linker") || s.contains("panic") || s.contains("Fatal")
                        || s.contains("tw.poepocket.pobbench") || s.contains("vulkan") || s.contains("wgpu") || s.contains("EGL"))
                        sb.append(s).append('\n');
                }
            }
            return sb.length() == 0 ? "(沒有相關紀錄)\n" : (sb.length() > 14000 ? sb.substring(sb.length() - 14000) : sb.toString());
        } catch (Throwable t) { return "logcat failed " + t + "\n"; }
    }
}
