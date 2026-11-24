package tw.poepocket.reader;

import android.app.Activity;
import android.os.Bundle;
import android.text.InputFilter;
import android.text.InputType;
import android.widget.Button;
import android.widget.ArrayAdapter;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Spinner;
import android.widget.TextView;

public final class AiSettingsActivity extends Activity {
    private static final int[] BUDGETS={0,1,3,5,10};

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        getWindow().setStatusBarColor(ReaderView.BG);
        getWindow().setNavigationBarColor(ReaderView.BG);
        getWindow().addFlags(android.view.WindowManager.LayoutParams.FLAG_SECURE);
        AiConfig config=new AiConfig(this);
        ScrollView scroll=new ScrollView(this);
        scroll.setBackgroundColor(ReaderView.BG);
        LinearLayout form=new LinearLayout(this);
        form.setOrientation(LinearLayout.VERTICAL);
        form.setPadding(dp(16),dp(16),dp(16),dp(16));
        form.setFocusableInTouchMode(true);
        scroll.addView(form);
        setContentView(scroll);

        form.addView(label("AI 連線設定",23,ReaderView.GOLD));
        form.addView(label("先查本地及編年史。只有需要補查或分析時才送出 AI 請求。查價使用免費來源。",15,ReaderView.INK));
        form.addView(label("每月 AI 預算（美元）",14,ReaderView.INK));
        Spinner budget=new Spinner(this);
        String[] amounts=new String[BUDGETS.length];
        int selection=2;
        for(int i=0;i<BUDGETS.length;i++) {
            amounts[i]="US$"+BUDGETS[i];
            if(BUDGETS[i]==config.budget()) selection=i;
        }
        ArrayAdapter<String> options=new ArrayAdapter<>(this,android.R.layout.simple_spinner_item,amounts);
        options.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        budget.setAdapter(options);
        budget.setSelection(selection);
        form.addView(budget);
        CheckBox paid=new CheckBox(this);
        paid.setText("我已確認，允許使用付費 AI 搜尋");
        paid.setChecked(config.enabled());
        form.addView(paid);
        form.addView(label("AI 伺服器網址",14,ReaderView.INK));
        EditText endpoint=field("https://你的伺服器/ask",InputType.TYPE_TEXT_VARIATION_URI,512);
        endpoint.setText(config.endpoint());
        form.addView(endpoint);
        form.addView(label("伺服器連線碼",14,ReaderView.INK));
        EditText token=field("填入伺服器的 READER_TOKEN",InputType.TYPE_TEXT_VARIATION_PASSWORD,128);
        token.setImportantForAutofill(android.view.View.IMPORTANT_FOR_AUTOFILL_NO);
        form.addView(token);
        form.addView(label("連線碼由你的伺服器設定。OpenAI API 金鑰只填在伺服器的 Secrets。",13,ReaderView.MUTED));
        TextView feedback=label("",14,ReaderView.GOLD);
        form.addView(feedback);
        Button save=new Button(this);
        save.setText("儲存設定");
        save.setOnClickListener(view->{
            try {
                int selectedBudget=BUDGETS[budget.getSelectedItemPosition()];
                String address=endpoint.getText().toString().trim();
                String access=token.getText().toString().trim();
                if (address.isEmpty() && (!access.isEmpty() || (paid.isChecked() && selectedBudget>0))) {
                    throw new IllegalArgumentException("請先填入已設定預算管控的 AI 伺服器網址。");
                }
                if (address.isEmpty()) config.clear();
                else if (!address.equals(config.endpoint()) || !access.isEmpty()) {
                    config.save(new AiLookup.Connection(address,access));
                }
                config.savePolicy(selectedBudget,paid.isChecked());
                token.setText("");
                finish();
            } catch (IllegalArgumentException error) {
                feedback.setText(error.getMessage());
            } catch (Exception error) {
                feedback.setText("手機無法安全儲存連線設定。");
            }
        });
        form.addView(save);
        if (!config.endpoint().isEmpty()) {
            TextView usage=label("",14,ReaderView.INK);
            Button refresh=new Button(this);
            refresh.setText("查看用量與歷史");
            refresh.setOnClickListener(view->showUsage(config,usage,refresh));
            form.addView(refresh);
            form.addView(usage);
            Button disable=new Button(this);
            disable.setText("停用 AI 連線");
            disable.setOnClickListener(view->{config.savePolicy(config.budget(),false);finish();});
            form.addView(disable);
        }
        form.requestFocus();
    }

    private void showUsage(AiConfig config,TextView display,Button refresh) {
        refresh.setEnabled(false);
        display.setText("正在取得用量…");
        new Thread(()->{
            String message;
            try {
                org.json.JSONObject data=AiLookup.usage(config.read(),config.budget());
                long used=data.optLong("used_micros",0);
                long limit=data.optLong("limit_micros",0);
                StringBuilder report=new StringBuilder(data.optString("month"))
                    .append(" ｜ 台灣時間\\n已用含保留 ").append(money(used))
                    .append("\\n剩餘 ").append(money(Math.max(0,limit-used)))
                    .append(" / ").append(money(limit));
                if (!data.optBoolean("enabled")) report.append("\\n付費 AI 伺服器尚未啟用");
                org.json.JSONArray history=data.optJSONArray("history");
                if (history!=null) for (int i=0;i<history.length();i++) {
                    org.json.JSONObject row=history.getJSONObject(i);
                    String time=java.time.Instant.ofEpochMilli(row.optLong("at")).atZone(java.time.ZoneId.of("Asia/Taipei"))
                        .format(java.time.format.DateTimeFormatter.ofPattern("MM/dd HH:mm"));
                    String state=row.optString("state");
                    String detail=state.equals("cached")?"快取":state.equals("done")?money(row.optLong("micros")):
                        state.equals("refused")?"未計費":"待核對 "+money(row.optLong("micros"));
                    report.append("\\n").append(time).append(" · ").append(detail).append("\\n").append(row.optString("query"));
                }
                message=report.toString();
            } catch (Exception error) {
                message=error.getClass()==java.io.IOException.class?error.getMessage():"暫時無法讀取用量。";
            }
            String result=message;
            runOnUiThread(()->{if(!isDestroyed()){display.setText(result);refresh.setEnabled(true);}});
        },"poe-ai-usage").start();
    }

    private static String money(long micros) {
        return String.format(java.util.Locale.US,"US$%.4f",micros/1_000_000.0);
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
