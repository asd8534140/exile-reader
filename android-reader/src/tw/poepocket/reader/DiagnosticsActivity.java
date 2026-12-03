package tw.poepocket.reader;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Color;
import android.os.Bundle;
import android.view.Gravity;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;
import java.util.ArrayList;
import java.util.List;

/**
 * 診斷中心: the last 128 local events (category, result, time, coarse error code, count), manual CSV export through
 * the system file picker, and clear. Nothing leaves the phone unless the player exports it.
 */
public final class DiagnosticsActivity extends Activity {
    private static final int EXPORT=7;
    private LinearLayout list;
    private TextView summary,technical;

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        LinearLayout root=new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(ReaderView.BG);
        int pad=Math.round(14*getResources().getDisplayMetrics().density);
        root.setPadding(pad,pad,pad,pad);
        root.addView(text("診斷中心",22,true));
        root.addView(text("只記類別、成功或失敗、耗時、錯誤類型和數量；不記圖片、辨識文字、交易內容、帳號或金鑰。資料只在這支手機，按「匯出」才會給你一份 CSV。",13,false));
        summary=text("讀取中…",14,false);
        root.addView(summary);
        LinearLayout buttons=new LinearLayout(this);
        buttons.addView(button("匯出 CSV",this::export),new LinearLayout.LayoutParams(0,-2,1));
        buttons.addView(button("清除",this::clear),new LinearLayout.LayoutParams(0,-2,1));
        buttons.addView(button("關閉",this::finish),new LinearLayout.LayoutParams(0,-2,1));
        root.addView(buttons);
        ScrollView scroll=new ScrollView(this);
        list=new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        LinearLayout details=new LinearLayout(this);
        details.setOrientation(LinearLayout.VERTICAL);
        technical=text("",12,false);
        technical.setTextIsSelectable(true);
        details.addView(technical);
        details.addView(list);
        scroll.addView(details);
        root.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));
        setContentView(BackBar.wrap(this,root));
        refresh();
    }

    private void refresh() {
        String recent=Diagnostics.technical();
        Diagnostics.with(this,log->{
            List<DiagnosticLog.Event> events=new ArrayList<>(log.preview());
            String details=buildDetails();
            runOnUiThread(()->{
                technical.setText(details+(recent.isEmpty()?"":"\n本次暫存除錯資訊（不列入匯出）\n"+recent));
                show(events);
            });
        },()->runOnUiThread(()->summary.setText("無法讀取診斷紀錄。")));
    }

    private String buildDetails() {
        StringBuilder details=new StringBuilder();
        try {
            android.content.pm.PackageInfo app=getPackageManager().getPackageInfo(getPackageName(),0);
            details.append("App ").append(app.versionName);
        } catch (android.content.pm.PackageManager.NameNotFoundException ignored) {}
        try (java.util.zip.ZipInputStream zip=new java.util.zip.ZipInputStream(getAssets().open("knowledge/gpt-brain.zip"))) {
            for (java.util.zip.ZipEntry entry;(entry=zip.getNextEntry())!=null;) {
                if (!entry.getName().equals("manifest.json")) continue;
                org.json.JSONObject meta=new org.json.JSONObject(new String(BrainPack.readBytes(zip,4096),java.nio.charset.StandardCharsets.UTF_8));
                details.append("\nGPT 內建知識庫 ").append(meta.getString("version"))
                    .append("\n原詞庫 SHA-256 ").append(meta.getString("base_content_sha256"));
                break;
            }
        } catch (java.io.IOException | org.json.JSONException ignored) {}
        return details.toString();
    }

    private void show(List<DiagnosticLog.Event> events) {
        list.removeAllViews();
        int bad=0;
        for (DiagnosticLog.Event e:events) if (e.status!=DiagnosticLog.Status.OK) bad++;
        summary.setText(events.isEmpty()?"目前沒有紀錄。":"最近 "+events.size()+" 則，其中失敗 "+bad+" 則（上限 "+DiagnosticLog.CAPACITY+" 則，舊的自動刪除）");
        for (int i=events.size()-1;i>=0;i--) {
            DiagnosticLog.Event e=events.get(i);
            String line=label(e.category)+"　"+(e.status==DiagnosticLog.Status.OK?"成功":"失敗")
                +"　"+(e.elapsedMs>=1000?String.format(java.util.Locale.ROOT,"%.1f 秒",e.elapsedMs/1000.0):e.elapsedMs+" ms")
                +(e.code==DiagnosticLog.Code.NONE?"":"　"+e.code)+(e.count>0?"　× "+e.count:"");
            TextView row=text(line,14,false);
            row.setTextColor(e.status==DiagnosticLog.Status.OK?ReaderView.INK:ReaderView.GOLD);
            list.addView(row);
        }
    }

    private static String label(DiagnosticLog.Category c) {
        switch (c) {
            case OCR: return "文字辨識";
            case TRADE: return "交易查詢";
            case POB: return "PoB 計算";
            case SEMANTIC: return "智慧搜尋";
            case AI: return "AI";
            default: return "資料";
        }
    }

    private void export() {
        Intent pick=new Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("text/csv")
            .putExtra(Intent.EXTRA_TITLE,"poe-reader-diagnostics.csv");
        try {startActivityForResult(pick,EXPORT);}
        catch (android.content.ActivityNotFoundException none) {Toast.makeText(this,"找不到可存檔的程式",Toast.LENGTH_SHORT).show();}
    }

    @Override protected void onActivityResult(int request,int result,Intent data) {
        super.onActivityResult(request,result,data);
        if (request!=EXPORT || result!=RESULT_OK || data==null || data.getData()==null) return;
        android.net.Uri target=data.getData();
        Diagnostics.with(this,log->{
            try (java.io.OutputStream out=getContentResolver().openOutputStream(target)) {
                if (out==null) throw new java.io.IOException("no stream");
                log.exportTo(out);
            }
            runOnUiThread(()->Toast.makeText(this,"已匯出",Toast.LENGTH_SHORT).show());
        },()->runOnUiThread(()->Toast.makeText(this,"匯出失敗",Toast.LENGTH_SHORT).show()));
    }

    private void clear() {
        new android.app.AlertDialog.Builder(this).setMessage("清除手機上的診斷紀錄？（你已匯出的檔案不受影響）")
            .setPositiveButton("清除",(d,w)->Diagnostics.with(this,log->{log.clear();runOnUiThread(this::refresh);},null))
            .setNegativeButton("取消",null).show();
    }

    private TextView text(String value,int size,boolean bold) {
        TextView view=new TextView(this);
        view.setText(value);
        view.setTextSize(size);
        view.setTextColor(ReaderView.INK);
        if (bold) view.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        view.setPadding(0,8,0,8);
        return view;
    }

    private Button button(String label,Runnable run) {
        Button b=new Button(this);
        b.setAllCaps(false);
        b.setText(label);
        b.setOnClickListener(v->run.run());
        return b;
    }
}
