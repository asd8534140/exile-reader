package tw.poepocket.reader;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;
import android.text.InputFilter;
import android.view.View;
import android.view.WindowManager;
import android.view.inputmethod.InputMethodManager;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.RadioButton;
import android.widget.RadioGroup;
import android.widget.ScrollView;
import android.widget.TextView;

import java.io.IOException;
import java.io.InputStream;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public final class BrainActivity extends Activity {
    private static final int IMPORT=410;
    private static final String COMPARE="compare";
    private static final ExecutorService worker=Executors.newSingleThreadExecutor();
    private static BrainEngine shared;
    private BrainEngine engine;
    private EditText sentence;
    private LinearLayout outputs;
    private TextView status;
    private Button search,restoreClaude,restoreGpt;
    private String importBrain;
    private boolean working;
    private int generation;

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        if (shared==null) shared=new BrainEngine(this);
        engine=shared;
        if (state!=null) importBrain=state.getString("importBrain");
        getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN|WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        ScrollView scroll=new ScrollView(this);
        scroll.setFillViewport(true);
        LinearLayout root=new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(16),dp(12),dp(16),dp(12));
        root.setBackgroundColor(ReaderView.BG);
        root.setFocusableInTouchMode(true);
        scroll.addView(root);
        LinearLayout heading=new LinearLayout(this);
        heading.addView(label("換腦搜尋",22,ReaderView.GOLD),new LinearLayout.LayoutParams(0,-2,1));
        heading.addView(button("返回",this::finish));
        root.addView(heading);
        RadioGroup modes=new RadioGroup(this);
        modes.setOrientation(RadioGroup.HORIZONTAL);
        String[] names={"小克腦","GPT 腦","GPT 純淨腦","三腦比較"};
        String[] values={BrainPack.CLAUDE,BrainPack.GPT,BrainPack.PURE,COMPARE};
        int selected=0;
        for (int i=0;i<names.length;i++) {
            RadioButton radio=new RadioButton(this);
            radio.setText(names[i]);
            radio.setTextColor(ReaderView.INK);
            radio.setId(View.generateViewId());
            modes.addView(radio,new RadioGroup.LayoutParams(0,-2,1));
            if (values[i].equals(engine.mode())) selected=radio.getId();
        }
        modes.check(selected==0?modes.getChildAt(0).getId():selected);
        modes.setOnCheckedChangeListener((group,id)->{
            for (int i=0;i<values.length;i++) if (modes.getChildAt(i).getId()==id) engine.setMode(values[i]);
            generation++;
            outputs.removeAllViews();
            status.setText("");
        });
        root.addView(modes);
        sentence=new EditText(this);
        sentence.setHint("輸入裝備條件或玩家俗稱");
        sentence.setTextColor(ReaderView.INK);
        sentence.setHintTextColor(ReaderView.MUTED);
        sentence.setFilters(new InputFilter[]{new InputFilter.LengthFilter(300)});
        root.addView(sentence,new LinearLayout.LayoutParams(-1,-2));
        search=button("離線解析",this::runQuery);
        root.addView(search);
        status=label("",14,ReaderView.GOLD);
        root.addView(status);
        outputs=new LinearLayout(this);
        outputs.setOrientation(LinearLayout.VERTICAL);
        root.addView(outputs);
        root.addView(label("知識庫管理",17,ReaderView.GOLD));
        restoreClaude=addManage(root,"小克腦",BrainPack.CLAUDE);
        restoreGpt=addManage(root,"GPT 腦",BrainPack.GPT);
        refreshControls();
        setContentView(BackBar.wrap(this,scroll));
        root.requestFocus();
    }

    @Override protected void onSaveInstanceState(Bundle out) {
        super.onSaveInstanceState(out);
        out.putString("importBrain",importBrain);
    }

    private Button addManage(LinearLayout root,String title,String brain) {
        LinearLayout row=new LinearLayout(this);
        row.addView(label(title,15,ReaderView.INK),new LinearLayout.LayoutParams(0,-2,1));
        row.addView(button("匯入更新",()->pick(brain)));
        Button restore=button("還原",()->restore(brain));
        row.addView(restore);
        root.addView(row);
        return restore;
    }

    private void refreshControls() {
        search.setEnabled(!working);
        restoreClaude.setEnabled(!working && engine.canRestore(BrainPack.CLAUDE));
        restoreGpt.setEnabled(!working && engine.canRestore(BrainPack.GPT));
    }

    private void pick(String brain) {
        if (working) return;
        importBrain=brain;
        Intent intent=new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("application/zip")
            .putExtra(Intent.EXTRA_MIME_TYPES,new String[]{"application/zip","application/octet-stream"});
        try {startActivityForResult(intent,IMPORT);}
        catch (android.content.ActivityNotFoundException absent) {status.setText("這支手機無法開啟檔案選擇器。");}
    }

    @Override protected void onActivityResult(int request,int result,Intent data) {
        super.onActivityResult(request,result,data);
        if (request!=IMPORT || result!=RESULT_OK || data==null || data.getData()==null || importBrain==null) return;
        String brain=importBrain;
        android.net.Uri uri=data.getData();
        importBrain=null;
        change(()->{
            try (InputStream in=getContentResolver().openInputStream(uri)) {
                if (in==null) throw new IOException("unavailable document");
                engine.install(brain,in);
            }
        },"知識庫已更新，可還原上一版。","匯入失敗。請確認檔案選對知識庫，且與目前 App 資料相容。");
    }

    private void restore(String brain) {
        change(()->engine.restore(brain),"已切換到上一版知識庫。","上一版知識庫無法還原。");
    }

    private interface Task {void run() throws Exception;}

    private void change(Task action,String done,String failure) {
        if (working) return;
        working=true;
        generation++;
        outputs.removeAllViews();
        status.setText("處理中…");
        refreshControls();
        worker.execute(()->{
            String result;
            try {action.run();result=done;}
            catch (Exception error) {android.util.Log.w("BrainActivity","Pack operation failed",error);result=failure;}
            String message=result;
            runOnUiThread(()->{
                if (isFinishing() || isDestroyed()) return;
                working=false;
                status.setText(message);
                refreshControls();
            });
        });
    }

    private void runQuery() {
        if (working) return;
        String input=sentence.getText().toString().trim();
        if (input.isEmpty()) {sentence.setError("請輸入要找的裝備或條件");return;}
        getSystemService(InputMethodManager.class).hideSoftInputFromWindow(sentence.getWindowToken(),0);
        String mode=engine.mode(), realm=CaptureOptions.prefs(this).getString("realm","tw");
        int request=++generation;
        working=true;
        outputs.removeAllViews();
        status.setText("本機解析中…");
        refreshControls();
        worker.execute(()->{
            BrainEngine.Preview claude=null,gpt=null,pure=null;
            String message="";
            try {
                boolean all=COMPARE.equals(mode);
                if (all || BrainPack.CLAUDE.equals(mode)) claude=engine.query(BrainPack.CLAUDE,input,realm);
                if (all || BrainPack.GPT.equals(mode)) gpt=engine.query(BrainPack.GPT,input,realm);
                if (all || BrainPack.PURE.equals(mode)) pure=engine.query(BrainPack.PURE,input,realm);
                if (all && claude!=null && gpt!=null && pure!=null)
                    message=claude.agrees(gpt) && gpt.agrees(pure)?"三套交易條件與確認狀態一致。":"三套交易條件或確認狀態有不同。";
            } catch (Exception error) {
                android.util.Log.w("BrainActivity","Offline preview unavailable",error);
                message="無法載入所選知識庫。可切換另一套，或在下方還原。";
            }
            BrainEngine.Preview c=claude,g=gpt,u=pure;
            String result=message;
            runOnUiThread(()->{
                if (isFinishing() || isDestroyed()) return;
                working=false;
                refreshControls();
                if (request!=generation) return;
                status.setText(result);
                show("小克腦",c);
                show("GPT 腦",g);
                show("GPT 純淨腦（官方資料＋GPT 957 筆）",u);
            });
        });
    }

    private void show(String name,BrainEngine.Preview preview) {
        if (preview==null) return;
        outputs.addView(label(name+" · "+preview.status,17,ReaderView.GOLD));
        for (String line:preview.text) outputs.addView(label(TradeFinder.scrub(line),14,ReaderView.INK));
    }

    private TextView label(String text,int sp,int color) {
        TextView view=new TextView(this);
        view.setText(text);
        view.setTextSize(sp);
        view.setTextColor(color);
        view.setPadding(dp(4),dp(5),dp(4),dp(5));
        return view;
    }

    private Button button(String text,Runnable click) {
        Button view=new Button(this);
        view.setAllCaps(false);
        view.setText(text);
        view.setOnClickListener(v->click.run());
        return view;
    }

    private int dp(int n) {return Math.round(n*getResources().getDisplayMetrics().density);}
}
