package tw.poepocket.reader;

import android.app.Activity;
import android.os.Bundle;
import android.text.InputFilter;
import android.text.InputType;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

/** 截圖 AI 查價（Claude 金鑰）與聊天人格卡：從「AI 設定」搬出來，功能與儲存位置不變。 */
public final class ClaudeSettingsActivity extends Activity {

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

        form.addView(label("截圖 AI 查價（推薦）",23,ReaderView.GOLD));
        ClaudeKey claude=new ClaudeKey(this);
        form.addView(label("按浮窗的「查」或「截一張」，AI 直接看截圖讀出物品，再自動查價。用你自己的 Anthropic 金鑰，只傳給 Anthropic 官方，金鑰加密存在手機。",14,ReaderView.INK));
        TextView keyState=label("目前金鑰："+claude.masked()+(claude.configured()?(claude.enabled()?" · 啟用中":" · 已暫停"):""),14,ReaderView.MUTED);
        form.addView(keyState);
        EditText apiKey=field("貼上 sk-ant- 開頭的金鑰",InputType.TYPE_TEXT_VARIATION_PASSWORD,320);
        apiKey.setImportantForAutofill(android.view.View.IMPORTANT_FOR_AUTOFILL_NO);
        form.addView(apiKey);
        android.widget.RadioGroup models=new android.widget.RadioGroup(this);
        android.widget.RadioButton haiku=new android.widget.RadioButton(this);
        haiku.setText("Haiku（便宜，每次約 NT$0.02）");
        haiku.setTextColor(ReaderView.INK);
        haiku.setId(android.view.View.generateViewId());
        android.widget.RadioButton sonnet=new android.widget.RadioButton(this);
        sonnet.setText("Sonnet（較準，每次約 NT$0.3）");
        sonnet.setTextColor(ReaderView.INK);
        sonnet.setId(android.view.View.generateViewId());
        models.addView(haiku);models.addView(sonnet);
        models.check(claude.model().equals(ClaudeKey.SONNET)?sonnet.getId():haiku.getId());
        form.addView(models);
        CheckBox retry=new CheckBox(this);
        retry.setText("Haiku 讀不出來時自動改用 Sonnet 再讀一次");
        retry.setTextColor(ReaderView.INK);
        retry.setChecked(claude.fallback());
        form.addView(retry);
        CheckBox useAi=new CheckBox(this);
        useAi.setText("啟用截圖 AI 查價（關掉就回到手動框選）");
        useAi.setTextColor(ReaderView.INK);
        useAi.setChecked(!claude.configured() || claude.enabled());
        form.addView(useAi);
        TextView claudeFeedback=label("",14,ReaderView.GOLD);
        Button saveKey=new Button(this);
        saveKey.setText("儲存截圖 AI 設定");
        saveKey.setOnClickListener(view->{
            try {
                String typed=apiKey.getText().toString().trim();
                if (!typed.isEmpty()) claude.save(typed);
                claude.setModel(models.getCheckedRadioButtonId()==sonnet.getId()?ClaudeKey.SONNET:ClaudeKey.HAIKU);
                claude.setFallback(retry.isChecked());
                if (claude.configured()) claude.setEnabled(useAi.isChecked());
                apiKey.setText("");
                keyState.setText("目前金鑰："+claude.masked()+(claude.configured()?(claude.enabled()?" · 啟用中":" · 已暫停"):""));
                claudeFeedback.setText(claude.configured()?"已儲存。回遊戲按「查」試試看。":"請先貼上金鑰");
            } catch (IllegalArgumentException bad) {claudeFeedback.setText(bad.getMessage());}
            catch (Exception error) {claudeFeedback.setText("儲存失敗："+error.getClass().getSimpleName());}
        });
        form.addView(saveKey);
        Button removeKey=new Button(this);
        removeKey.setText("刪除金鑰");
        removeKey.setOnClickListener(view->{claude.clear();keyState.setText("目前金鑰：未設定");claudeFeedback.setText("已刪除");});
        form.addView(removeKey);
        form.addView(claudeFeedback);

        form.addView(label("聊天人格卡",20,ReaderView.GOLD));
        form.addView(label("和 Claude 聊天時的身分與說話方式（系統提示）。清空後儲存＝恢復預設。",14,ReaderView.INK));
        EditText persona=new EditText(this);
        persona.setTextColor(ReaderView.INK);
        persona.setMinLines(4);
        persona.setText(ChatSession.persona(this));
        form.addView(persona);
        Button savePersona=new Button(this);
        savePersona.setAllCaps(false);
        savePersona.setText("儲存人格卡");
        savePersona.setOnClickListener(view->{
            ChatSession.savePersona(this,persona.getText().toString());
            persona.setText(ChatSession.persona(this));
            android.widget.Toast.makeText(this,"已儲存",android.widget.Toast.LENGTH_SHORT).show();
        });
        form.addView(savePersona);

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
