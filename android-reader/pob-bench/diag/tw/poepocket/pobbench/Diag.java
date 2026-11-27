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
import java.io.File;
import java.io.FileInputStream;
import java.io.InputStreamReader;
import java.util.List;

/** Launcher: shows what happened last time PoB (separate process ":pob") started, so a phone-only user can copy the report. */
public class Diag extends Activity {
    private TextView out;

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
        bar.addView(start); bar.addView(refresh); bar.addView(copy);
        root.addView(bar);
        ScrollView sv = new ScrollView(this);
        out = new TextView(this);
        out.setTextSize(11);
        out.setTypeface(Typeface.MONOSPACE);
        out.setTextIsSelectable(true);
        sv.addView(out);
        root.addView(sv, new LinearLayout.LayoutParams(-1, 0, 1f));
        setContentView(root);
        start.setOnClickListener(v -> {
            try { startActivity(new Intent(this, android.app.NativeActivity.class)); }
            catch (Throwable t) { out.setText("startActivity failed: " + t); }
        });
        refresh.setOnClickListener(v -> out.setText(report()));
        copy.setOnClickListener(v -> {
            ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
            cm.setPrimaryClip(ClipData.newPlainText("pobbench", out.getText()));
            Toast.makeText(this, "已複製，貼給小克／GPT", Toast.LENGTH_SHORT).show();
        });
        out.setText(report());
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
