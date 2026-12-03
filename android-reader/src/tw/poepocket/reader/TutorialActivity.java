package tw.poepocket.reader;

import android.app.Activity;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

/** 設定 → 新手教學：安裝、領免費 Gemini 鑰匙、貼進 App、開浮窗（使用者提供的教學，按鈕名稱已對照 App 實際畫面）。 */
public final class TutorialActivity extends Activity {
    private LinearLayout form;

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        getWindow().setStatusBarColor(ReaderView.BG);
        getWindow().setNavigationBarColor(ReaderView.BG);
        ScrollView scroll = new ScrollView(this);
        scroll.setBackgroundColor(ReaderView.BG);
        form = new LinearLayout(this);
        form.setOrientation(LinearLayout.VERTICAL);
        form.setPadding(dp(16), dp(16), dp(16), dp(24));
        scroll.addView(form);
        setContentView(BackBar.wrap(this, scroll));

        add("新手教學：安裝與免費啟用", 24, ReaderView.GOLD, true);

        step("1. 下載並安裝 App",
            "・點開 .apk 安裝檔（或 GitHub 下載連結）進行安裝。\n"
            + "・如果手機跳出「不允許安裝未知來源應用程式」，點「設定」把這個權限打開就能順利裝好。");

        step("2. 領取你自己的免費 Google AI 鑰匙（完全免費、不用綁信用卡）",
            "・手機開網頁到 aistudio.google.com，登入你的 Google 帳號。\n"
            + "・點畫面上的「Get API key」→「Create API key」→ 選預設的「Default Gemini Project」按建立。\n"
            + "・把產生出來的那一長串鑰匙複製下來（新的是「AQ.」開頭，舊帳號可能是「AIza」開頭，兩種都可以）。");
        Button studio = button("開啟 aistudio.google.com");
        studio.setOnClickListener(v -> startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse("https://aistudio.google.com/apikey"))));
        form.addView(studio, new LinearLayout.LayoutParams(-1, dp(48)));

        step("3. 把鑰匙貼進 App 裡",
            "・打開「流亡查閱器」→ 點右上角「設定 ▾」→「AI 設定」（供應商預設就是 Gemini）。在懸浮視窗裡按「⚙️ 設定」也能直接設定。\n"
            + "・把剛剛複製的鑰匙貼上去按「儲存」，可以順便按「測試」確認有通（最多等 5 秒）。\n"
            + "・台服／國際服在首頁的「截圖設定」→「交易伺服器」切換；預設就是台服，玩台服不用動。");
        Button ai = button("前往 AI 設定");
        ai.setOnClickListener(v -> startActivity(new Intent(this, AiSettingsActivity.class)));
        form.addView(ai, new LinearLayout.LayoutParams(-1, dp(48)));

        step("4. 開啟懸浮球開始使用",
            "・回到 App 首頁，按「設定浮窗權限」，打開「顯示在其他應用程式上層」。\n"
            + "・按「啟動浮窗」，畫面上就會出現可愛的看板娘懸浮球（可以隨意拖曳位置）。\n"
            + "・進遊戲或滑網頁時隨時點懸浮球，就能直接打簡寫買裝查價、貼 PoB 網址看中文天賦跟技能了！");

        step("之後要更新",
            "・到「設定 ▾」→「版本與更新」→ 按「檢查更新」，有新版就按「下載並安裝」，系統跳出確認後按安裝即可。\n"
            + "・第一次會請你允許「流亡查閱器」安裝應用程式，打開後回來再按一次。\n"
            + "・也可以拿到新版 .apk 直接點開安裝、蓋過舊版；設定、鑰匙和記住的寫法都會保留。\n"
            + "・買裝規則與詞庫會在每次打開 App 時自動更新，不用重裝。");
    }

    private void step(String title, String body) {
        add(title, 18, ReaderView.GOLD, true).setPadding(0, dp(18), 0, dp(4));
        add(body, 15, ReaderView.INK, false);
    }

    private Button button(String text) {
        Button b = new Button(this);
        b.setAllCaps(false);
        b.setText(text);
        return b;
    }

    private TextView add(String text, int size, int color, boolean bold) {
        TextView v = new TextView(this);
        v.setText(text);
        v.setTextSize(size);
        v.setTextColor(color);
        v.setLineSpacing(0, 1.15f);
        if (bold) v.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        v.setPadding(0, dp(6), 0, dp(6));
        form.addView(v);
        return v;
    }

    private int dp(int v) { return Math.round(v * getResources().getDisplayMetrics().density); }
}
