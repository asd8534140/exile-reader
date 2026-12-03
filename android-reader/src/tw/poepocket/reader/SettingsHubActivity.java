package tw.poepocket.reader;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

/** One settings list for both the app and the floating pet ring, so the two always show the same entries. */
public final class SettingsHubActivity extends Activity {
    private static final Object[][] ENTRIES={
        {"📘","新手教學（安裝與免費啟用）",TutorialActivity.class},
        {"🔑","AI 設定（買裝：Gemini／Claude／GPT）",AiSettingsActivity.class},
        {"📷","截圖 AI 查價（Claude 金鑰）",ClaudeSettingsActivity.class},
        {"🐾","桌寵設定（含提醒、動作預覽）",PetSettingsActivity.class},
        {"🧠","換腦搜尋",BrainActivity.class},
        {"🩺","診斷中心",DiagnosticsActivity.class},
        {"⬆️","版本與更新",VersionActivity.class}};

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        getWindow().setStatusBarColor(ReaderView.BG);
        getWindow().setNavigationBarColor(ReaderView.BG);
        ScrollView scroll=new ScrollView(this);
        scroll.setBackgroundColor(ReaderView.BG);
        LinearLayout form=new LinearLayout(this);
        form.setOrientation(LinearLayout.VERTICAL);
        form.setPadding(dp(16),dp(16),dp(16),dp(16));
        scroll.addView(form);
        setContentView(BackBar.wrap(this,scroll));
        TextView title=new TextView(this);
        title.setText("設定");
        title.setTextSize(24);
        title.setTextColor(ReaderView.GOLD);
        title.setPadding(0,0,0,dp(10));
        form.addView(title);
        for (Object[] entry:ENTRIES) {
            Button b=new Button(this);
            b.setAllCaps(false);
            b.setText(entry[0]+"  "+entry[1]);
            b.setTextSize(17);
            b.setGravity(android.view.Gravity.CENTER_VERTICAL|android.view.Gravity.START);
            b.setPadding(dp(16),0,dp(16),0);
            b.setTextColor(ReaderView.INK);
            android.graphics.drawable.GradientDrawable bg=new android.graphics.drawable.GradientDrawable(
                android.graphics.drawable.GradientDrawable.Orientation.TL_BR,new int[]{0xFF4A2F26,0xFF2A1C19});
            bg.setCornerRadius(dp(12));
            bg.setStroke(dp(1),0xFFB76C44);
            b.setBackground(bg);
            Class<?> target=(Class<?>)entry[2];
            b.setOnClickListener(view->startActivity(new Intent(this,target)));
            LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(-1,dp(60));
            p.topMargin=dp(8);
            form.addView(b,p);
        }
    }

    private int dp(int v) {return Math.round(v*getResources().getDisplayMetrics().density);}
}
