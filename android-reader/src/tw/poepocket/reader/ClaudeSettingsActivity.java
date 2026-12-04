package tw.poepocket.reader;

import android.app.Activity;
import android.os.Bundle;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

/** 桌寵聊天人格卡（舊的截圖 AI 查價鑰匙欄位已移除，鑰匙統一在「AI 設定」）。 */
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

        form.addView(label("桌寵聊天人格",23,ReaderView.GOLD));
        form.addView(label("AI 鑰匙已統一到「AI 設定」（Gemini／Claude／GPT 三選一）；這裡只剩聊天人格。",14,ReaderView.MUTED));
        form.addView(label("聊天人格卡",20,ReaderView.GOLD));
        form.addView(label("和 Claude 聊天時的身分與說話方式（系統提示）。清空後儲存＝恢復預設。",14,ReaderView.INK));
        EditText persona=new EditText(this);
        persona.setTextColor(ReaderView.INK);
        persona.setMinLines(4);
        persona.setText(ChatSession.persona(this));
        form.addView(persona);
        android.widget.Button savePersona=new android.widget.Button(this);
        savePersona.setAllCaps(false);
        savePersona.setText("儲存人格卡");
        savePersona.setOnClickListener(view->{
            ChatSession.savePersona(this,persona.getText().toString());
            persona.setText(ChatSession.persona(this));
            android.widget.Toast.makeText(this,"已儲存",android.widget.Toast.LENGTH_SHORT).show();
        });
        form.addView(savePersona);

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
