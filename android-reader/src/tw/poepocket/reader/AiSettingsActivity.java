package tw.poepocket.reader;

import android.app.Activity;
import android.os.Bundle;
import android.text.InputFilter;
import android.text.InputType;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

/**
 * AI 設定（買裝用）：只有三個區塊 ——
 *   ① Google Gemini API 鑰匙（貼上、儲存、測試連線）
 *   ② 模型名稱（預設已填好）
 *   ③ 買裝記住的寫法（查看、刪除）
 * 截圖 AI 查價的 Claude 金鑰在「設定 → 截圖 AI 查價」（ClaudeSettingsActivity）。
 */
public final class AiSettingsActivity extends Activity {
    private LinearLayout searchRules;

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        getWindow().setStatusBarColor(ReaderView.BG);
        getWindow().setNavigationBarColor(ReaderView.BG);
        getWindow().addFlags(android.view.WindowManager.LayoutParams.FLAG_SECURE);
        ScrollView scroll=new ScrollView(this);
        scroll.setBackgroundColor(ReaderView.BG);
        LinearLayout form=new LinearLayout(this);
        form.setOrientation(LinearLayout.VERTICAL);
        form.setPadding(dp(16),dp(16),dp(16),dp(16));
        form.setFocusableInTouchMode(true);
        scroll.addView(form);
        setContentView(BackBar.wrap(this,scroll));
        GeminiKey gemini=new GeminiKey(this);

        // ① 鑰匙
        form.addView(label("① Google Gemini API 鑰匙",20,ReaderView.GOLD));
        form.addView(label("買裝的句子交給 Gemini 翻成台服官方名稱。鑰匙加密存在手機，只傳給 Google。",14,ReaderView.INK));
        TextView howTo=label("免費申請：aistudio.google.com/apikey（點這行開啟）",13,ReaderView.GOLD);
        howTo.setOnClickListener(view->startActivity(new android.content.Intent(android.content.Intent.ACTION_VIEW,
            android.net.Uri.parse("https://aistudio.google.com/apikey"))));
        form.addView(howTo);
        TextView keyState=label("目前鑰匙："+gemini.masked(),14,ReaderView.MUTED);
        form.addView(keyState);
        EditText keyField=field("貼上鑰匙",InputType.TYPE_TEXT_VARIATION_PASSWORD,400);
        keyField.setImportantForAutofill(android.view.View.IMPORTANT_FOR_AUTOFILL_NO);
        form.addView(keyField);

        // ② 模型
        form.addView(label("② 模型名稱",20,ReaderView.GOLD));
        EditText modelField=field(GeminiKey.DEFAULT_MODEL,0,80);
        modelField.setText(gemini.model());
        form.addView(modelField);

        TextView feedback=label("",14,ReaderView.GOLD);
        LinearLayout buttons=new LinearLayout(this);
        Button save=button("儲存");
        save.setOnClickListener(view->{
            try {
                String typed=keyField.getText().toString().trim();
                if (!typed.isEmpty()) gemini.save(typed);
                gemini.setModel(modelField.getText().toString());
                modelField.setText(gemini.model());
                keyField.setText("");
                keyState.setText("目前鑰匙："+gemini.masked());
                feedback.setText(gemini.configured()?"已儲存。可以按「測試連線」確認。":"請先貼上鑰匙");
            } catch (IllegalArgumentException bad) {feedback.setText(bad.getMessage());}
            catch (Exception error) {feedback.setText("儲存失敗："+error.getClass().getSimpleName());}
        });
        buttons.addView(save,new LinearLayout.LayoutParams(0,-2,1));
        Button test=button("測試連線");
        test.setOnClickListener(view->{
            String typed=keyField.getText().toString().trim();
            String model=modelField.getText().toString().trim();
            feedback.setText("測試中…");
            test.setEnabled(false);
            new Thread(()->{
                String result;
                try {
                    String key=typed.isEmpty()?gemini.read():typed;
                    if (key==null || key.isEmpty()) result="還沒有鑰匙：先貼上再測試。";
                    else {
                        String used=GeminiSearch.ping(key,model.isEmpty()?GeminiKey.DEFAULT_MODEL:model);
                        result="連線成功 ✓（模型："+used+"）"+(typed.isEmpty()?"":"　記得按「儲存」。");
                    }
                } catch (Exception error) {result="連線失敗："+(error.getMessage()==null?error.getClass().getSimpleName():error.getMessage());}
                String shown=result;
                runOnUiThread(()->{feedback.setText(shown);test.setEnabled(true);});
            }).start();
        });
        buttons.addView(test,new LinearLayout.LayoutParams(0,-2,1));
        Button remove=button("刪除鑰匙");
        remove.setOnClickListener(view->{gemini.clear();keyState.setText("目前鑰匙：未設定");feedback.setText("已刪除");});
        buttons.addView(remove,new LinearLayout.LayoutParams(0,-2,1));
        form.addView(buttons);
        form.addView(feedback);

        // ③ 記住的寫法
        form.addView(label("③ 買裝記住的寫法",20,ReaderView.GOLD));
        form.addView(label("在買裝結果按「更正」選好正確名稱後會自動記在這裡，之後每次查詢優先套用。",13,ReaderView.MUTED));
        searchRules=new LinearLayout(this);
        searchRules.setOrientation(LinearLayout.VERTICAL);
        form.addView(searchRules);
        showSearchRules();
    }

    @Override protected void onResume() {
        super.onResume();
        if (searchRules!=null) showSearchRules();
    }

    private void showSearchRules() {
        searchRules.removeAllViews();
        SearchMemory memory=new SearchMemory(this);
        java.util.List<SearchMemory.Rule> rules;
        try {rules=memory.all();} finally {memory.close();}
        if (rules.isEmpty()) {searchRules.addView(label("還沒有。",13,ReaderView.MUTED));return;}
        for (SearchMemory.Rule rule:rules) {
            LinearLayout line=new LinearLayout(this);
            line.setGravity(android.view.Gravity.CENTER_VERTICAL);
            line.addView(label(TradeFinder.prettyLabel(rule.describe()),14,ReaderView.INK),new LinearLayout.LayoutParams(0,-2,1));
            Button delete=button("刪除");
            delete.setOnClickListener(view->{
                SearchMemory m=new SearchMemory(this);
                try {m.delete(rule);} finally {m.close();}
                showSearchRules();
            });
            line.addView(delete,new LinearLayout.LayoutParams(-2,dp(40)));
            searchRules.addView(line);
        }
    }

    private Button button(String text) {
        Button b=new Button(this);
        b.setAllCaps(false);
        b.setText(text);
        return b;
    }

    private EditText field(String hint,int variation,int limit) {
        EditText field=new EditText(this);
        field.setTextColor(ReaderView.INK);
        field.setHintTextColor(ReaderView.MUTED);
        field.setHint(hint);
        field.setSingleLine(true);
        field.setInputType(InputType.TYPE_CLASS_TEXT | variation);
        field.setFilters(new InputFilter[]{new InputFilter.LengthFilter(limit)});
        return field;
    }

    private TextView label(String text,int size,int color) {
        TextView view=new TextView(this);
        view.setText(text);
        view.setTextSize(size);
        view.setTextColor(color);
        view.setPadding(0,dp(8),0,dp(4));
        return view;
    }

    private int dp(int value) {return Math.round(value*getResources().getDisplayMetrics().density);}
}
