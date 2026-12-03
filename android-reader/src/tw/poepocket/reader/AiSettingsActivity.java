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

public final class AiSettingsActivity extends Activity {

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

        // ---- 買裝：Google Gemini 解析（放最上面）----
        form.addView(label("買裝：Google Gemini 解析",23,ReaderView.GOLD));
        GeminiKey gemini=new GeminiKey(this);
        form.addView(label("「買裝／幫我找」的句子（錯字、簡寫也可以）交給 Gemini 翻成台服官方名稱，再對照本機官方字庫表開市集。用你自己的 Gemini 免費版鑰匙，只傳給 Google，鑰匙加密存在手機。",14,ReaderView.INK));
        TextView howTo=label("免費申請：aistudio.google.com/apikey（點這行開啟）",13,ReaderView.GOLD);
        howTo.setOnClickListener(view->startActivity(new android.content.Intent(android.content.Intent.ACTION_VIEW,
            android.net.Uri.parse("https://aistudio.google.com/apikey"))));
        form.addView(howTo);
        TextView geminiState=label("目前鑰匙："+gemini.masked(),14,ReaderView.MUTED);
        form.addView(geminiState);
        EditText geminiField=field("貼上 AIza 開頭的鑰匙",InputType.TYPE_TEXT_VARIATION_PASSWORD,200);
        geminiField.setImportantForAutofill(android.view.View.IMPORTANT_FOR_AUTOFILL_NO);
        form.addView(geminiField);
        LinearLayout modelRow=new LinearLayout(this);
        modelRow.setGravity(android.view.Gravity.CENTER_VERTICAL);
        TextView modelLabel=label("模型",13,ReaderView.MUTED);
        modelLabel.setPadding(0,0,dp(8),0);
        modelRow.addView(modelLabel);
        EditText geminiModel=field(GeminiKey.DEFAULT_MODEL,0,80);
        geminiModel.setText(gemini.model());
        geminiModel.setTextSize(13);
        modelRow.addView(geminiModel,new LinearLayout.LayoutParams(0,-2,1));
        form.addView(modelRow);
        TextView geminiFeedback=label("",14,ReaderView.GOLD);
        LinearLayout geminiButtons=new LinearLayout(this);
        Button saveGemini=new Button(this);
        saveGemini.setAllCaps(false);
        saveGemini.setText("儲存 Gemini 設定");
        saveGemini.setOnClickListener(view->{
            try {
                String typed=geminiField.getText().toString().trim();
                if (!typed.isEmpty()) gemini.save(typed);
                gemini.setModel(geminiModel.getText().toString());
                geminiModel.setText(gemini.model());
                geminiField.setText("");
                geminiState.setText("目前鑰匙："+gemini.masked());
                geminiFeedback.setText(gemini.configured()?"已儲存。回浮窗按「買裝」試試看。":"請先貼上鑰匙");
            } catch (IllegalArgumentException bad) {geminiFeedback.setText(bad.getMessage());}
            catch (Exception error) {geminiFeedback.setText("儲存失敗："+error.getClass().getSimpleName());}
        });
        geminiButtons.addView(saveGemini,new LinearLayout.LayoutParams(0,-2,1));
        Button removeGemini=new Button(this);
        removeGemini.setAllCaps(false);
        removeGemini.setText("刪除鑰匙");
        removeGemini.setOnClickListener(view->{gemini.clear();geminiState.setText("目前鑰匙：未設定");geminiFeedback.setText("已刪除");});
        geminiButtons.addView(removeGemini,new LinearLayout.LayoutParams(0,-2,1));
        form.addView(geminiButtons);
        form.addView(geminiFeedback);
        form.addView(label("買裝記住的寫法",17,ReaderView.GOLD));
        form.addView(label("在買裝結果按「更正」選好正確名稱後會自動記在這裡，之後每次查詢優先套用。",13,ReaderView.MUTED));
        searchRules=new LinearLayout(this);
        searchRules.setOrientation(LinearLayout.VERTICAL);
        form.addView(searchRules);
        showSearchRules();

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

        form.addView(label("編年史：問 AI 俗稱",20,ReaderView.GOLD));
        form.addView(label("搜尋找不到時，下面會出現「問 AI 這是什麼」。AI 只能從 App 本地資料找到的候選裡挑，你按「是」才會記住。",14,ReaderView.INK));
        CheckBox autoAsk=new CheckBox(this);
        autoAsk.setText("找不到時自動問 AI（每次約 NT$0.01，用上面的金鑰）");
        autoAsk.setTextColor(ReaderView.INK);
        AliasLearner.load(this);
        autoAsk.setChecked(AliasLearner.autoAsk(this));
        autoAsk.setOnCheckedChangeListener((view,on)->AliasLearner.setAutoAsk(this,on));
        form.addView(autoAsk);
        form.addView(label("學到的俗稱",17,ReaderView.GOLD));
        LinearLayout learned=new LinearLayout(this);
        learned.setOrientation(LinearLayout.VERTICAL);
        form.addView(learned);
        showLearned(learned);
        Button copy=new Button(this);
        copy.setAllCaps(false);
        copy.setText("一鍵複製全部（輸入<TAB>slug）");
        copy.setOnClickListener(view->{
            android.content.ClipboardManager clipboard=getSystemService(android.content.ClipboardManager.class);
            if (clipboard!=null) clipboard.setPrimaryClip(android.content.ClipData.newPlainText("俗稱",AliasLearner.exportAll()));
            android.widget.Toast.makeText(this,"已複製 "+AliasLearner.all().size()+" 條",android.widget.Toast.LENGTH_SHORT).show();
        });
        form.addView(copy);

        form.addView(label("教學聊天室",20,ReaderView.GOLD));
        form.addView(label("你自己的聊天室（Cloudflare）。App 平常完全離線；只有你按「同步規則包」或「丟到聊天室」時才連線，只傳那句話，不傳其他資料。密碼用手機加密保存。",14,ReaderView.INK));
        RoomClient room=new RoomClient(this);
        TextView roomState=label("目前："+room.host()+(room.configured()?" · 已設定":""),14,ReaderView.MUTED);
        form.addView(roomState);
        EditText roomUrl=field("聊天室網址，例如 https://名稱.帳號.workers.dev",InputType.TYPE_TEXT_VARIATION_URI,120);
        roomUrl.setText(room.url());
        form.addView(roomUrl);
        EditText roomToken=field("聊天室密碼（ROOM_TOKEN，留空＝不改）",InputType.TYPE_TEXT_VARIATION_PASSWORD,200);
        roomToken.setImportantForAutofill(android.view.View.IMPORTANT_FOR_AUTOFILL_NO);
        form.addView(roomToken);
        TextView roomFeedback=label("",14,ReaderView.GOLD);
        Button saveRoom=new Button(this);
        saveRoom.setAllCaps(false);
        saveRoom.setText("儲存並同步規則包");
        saveRoom.setOnClickListener(view->{
            try {
                room.save(roomUrl.getText().toString(),roomToken.getText().toString());
                roomToken.setText("");
                roomState.setText("目前："+room.host()+(room.configured()?" · 已設定":""));
                if (!room.configured()) {roomFeedback.setText("已存網址，還缺密碼");return;}
                roomFeedback.setText("同步中…");
                new Thread(()->{
                    String result;
                    try {result=room.sync(this);} catch (Exception error) {result="同步失敗："+(error.getMessage()==null?error.getClass().getSimpleName():error.getMessage());}
                    String shown=result;
                    runOnUiThread(()->roomFeedback.setText(shown));
                }).start();
            } catch (IllegalArgumentException bad) {roomFeedback.setText(bad.getMessage());}
            catch (Exception error) {roomFeedback.setText("儲存失敗："+error.getClass().getSimpleName());}
        });
        form.addView(saveRoom);
        Button clearRoom=new Button(this);
        clearRoom.setAllCaps(false);
        clearRoom.setText("刪除聊天室設定");
        clearRoom.setOnClickListener(view->{room.clear();roomUrl.setText("");roomState.setText("目前：未設定");roomFeedback.setText("已刪除（已匯入的規則包不會被刪，到「已教過的詞」可以管理）");});
        form.addView(clearRoom);
        form.addView(roomFeedback);
    }

    private LinearLayout searchRules;

    @Override protected void onResume() {
        super.onResume();
        if (searchRules!=null) showSearchRules();
    }

    /** 買裝的永久記憶清單（可刪除）。 */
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
            Button delete=new Button(this);
            delete.setAllCaps(false);
            delete.setText("刪除");
            delete.setOnClickListener(view->{
                SearchMemory m=new SearchMemory(this);
                try {m.delete(rule);} finally {m.close();}
                showSearchRules();
            });
            line.addView(delete,new LinearLayout.LayoutParams(-2,dp(40)));
            searchRules.addView(line);
        }
    }

    private void showLearned(LinearLayout list) {
        list.removeAllViews();
        java.util.List<String[]> rows=AliasLearner.all();
        if (rows.isEmpty()) {list.addView(label("還沒有。搜尋找不到時按「問 AI 這是什麼」，確認後就會記在這裡。",13,ReaderView.MUTED));return;}
        for (String[] row:rows) {
            LinearLayout line=new LinearLayout(this);
            line.setGravity(android.view.Gravity.CENTER_VERTICAL);
            TextView text=label(row[0]+" → "+row[2]+"（"+row[1]+"）",14,ReaderView.INK);
            line.addView(text,new LinearLayout.LayoutParams(0,-2,1));
            Button delete=new Button(this);
            delete.setAllCaps(false);
            delete.setText("刪除");
            delete.setOnClickListener(view->{AliasLearner.forget(this,row[0]);showLearned(list);});
            line.addView(delete,new LinearLayout.LayoutParams(-2,dp(40)));
            list.addView(line);
        }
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
