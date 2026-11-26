package tw.poepocket.reader;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;
import android.text.InputFilter;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import java.io.IOException;
import java.io.InputStream;
import java.util.List;
import java.util.concurrent.Executors;
import java.util.concurrent.ExecutorService;

public final class PureBrainActivity extends Activity {
    private static final int PICK=741;
    private static final ExecutorService worker=Executors.newSingleThreadExecutor();
    private PureBrainStore store;
    private TextView output;
    private Button restore;
    private boolean working;

    @Override protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        store=new PureBrainStore(this);
        ScrollView scroll=new ScrollView(this);
        LinearLayout form=new LinearLayout(this);
        form.setOrientation(LinearLayout.VERTICAL);
        form.setPadding(20,18,20,18);
        scroll.addView(form);
        TextView title=new TextView(this);
        title.setText("GPT 純淨腦");
        title.setTextSize(23);
        form.addView(title);
        output=new TextView(this);
        output.setText(store.installed()?"已載入獨立知識庫。可查正式名稱及已驗證俗稱。":"請先匯入 GPT 純淨腦 ZIP。");
        form.addView(button("匯入更新",()->{
            if (working) return;
            try {
                startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE)
                    .setType("application/zip").putExtra(Intent.EXTRA_MIME_TYPES,new String[]{"application/zip","application/octet-stream"}),PICK);
            } catch (android.content.ActivityNotFoundException error) {output.setText("找不到可開啟 ZIP 的檔案選擇器。");}
        }));
        restore=button("還原上一版",()->run(()->{store.restore();return "已還原上一版知識庫。";}));
        restore.setEnabled(store.hasPrevious());
        form.addView(restore);
        CheckBox english=new CheckBox(this);
        english.setText("查國際服正式名稱");
        form.addView(english);
        EditText query=new EditText(this);
        query.setHint("輸入物品正式名或玩家俗稱");
        query.setSingleLine(true);
        query.setFilters(new InputFilter[]{new InputFilter.LengthFilter(200)});
        form.addView(query);
        form.addView(button("離線查知識庫",()->{
            String text=query.getText().toString().trim(), realm=english.isChecked()?"en":"tw";
            if (text.isEmpty()) {query.setError("請輸入要查的名稱");return;}
            run(()->{
                List<String> found=store.lookup(text,realm);
                return found.isEmpty()?"沒有足夠資料確認這個名稱或詞。":String.join("\n",found);
            });
        }));
        form.addView(output);
        form.addView(button("返回",this::finish));
        form.setFocusableInTouchMode(true);
        setContentView(scroll);
        form.requestFocus();
    }

    @Override protected void onActivityResult(int request,int result,Intent data) {
        super.onActivityResult(request,result,data);
        if (request!=PICK || result!=RESULT_OK || data==null || data.getData()==null) return;
        android.net.Uri uri=data.getData();
        run(()->{
            try (InputStream file=getContentResolver().openInputStream(uri)) {
                if (file==null) throw new IOException("selected document");
                store.importZip(file);
                return "GPT 純淨腦已更新。";
            }
        });
    }

    private interface Task {String get() throws Exception;}

    private void run(Task action) {
        if (working) return;
        working=true;
        restore.setEnabled(false);
        output.setText("本機處理中…");
        worker.execute(()->{
            String result;
            try {result=action.get();}
            catch (Exception error) {
                android.util.Log.w("PureBrain","Local pack action failed",error);
                result="無法完成。請確認 ZIP 是 GPT 純淨腦 3.30 更新包，並檢查可用儲存空間。";
            }
            String message=result;
            runOnUiThread(()->{
                if (isDestroyed() || isFinishing()) return;
                working=false;
                restore.setEnabled(store.hasPrevious());
                output.setText(message);
            });
        });
    }

    private Button button(String text,Runnable action) {
        Button button=new Button(this);
        button.setAllCaps(false);
        button.setText(text);
        button.setOnClickListener(view->action.run());
        return button;
    }
}
