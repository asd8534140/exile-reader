package tw.poepocket.quickprice;

import android.app.Activity;
import android.content.Intent;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.text.InputType;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.RadioButton;
import android.widget.RadioGroup;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;
import java.util.List;

/**
 * 設定頁：貼 Gemini 鑰匙、選台服／國際服、開關浮動視窗，以及查看／刪除「已記住的規則」。
 */
public final class MainActivity extends Activity {
    private MemoryStore memory;
    private LinearLayout rulesList;
    private TextView overlayState;

    @Override protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        memory = new MemoryStore(this);
        if (Build.VERSION.SDK_INT >= 33) requestPermissions(new String[]{"android.permission.POST_NOTIFICATIONS"}, 1);

        LinearLayout page = Ui.column(this);
        int pad = Ui.dp(this, 16);
        page.setPadding(pad, pad, pad, pad);
        page.setBackgroundColor(Ui.BG);
        ScrollView scroll = new ScrollView(this);
        scroll.setBackgroundColor(Ui.BG);
        scroll.addView(page);
        setContentView(scroll);

        page.addView(Ui.text(this, "流亡查價（簡潔版）", 22, Ui.TEXT));
        page.addView(Ui.text(this, "輸入口語句子 → Gemini 翻成台服官方名稱 → 對照官方字庫表 → 開啟官方市集。", 13, Ui.MUTED));
        Ui.gap(page, 16);

        // 1. 浮動視窗權限
        page.addView(Ui.text(this, "① 浮動視窗", 17, Ui.TEXT));
        overlayState = Ui.text(this, "", 13, Ui.MUTED);
        page.addView(overlayState);
        LinearLayout overlayRow = Ui.row(this);
        Button allow = Ui.button(this, "允許顯示在其他 App 上層", Ui.CARD);
        allow.setOnClickListener(v -> startActivity(new Intent(android.provider.Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
            Uri.parse("package:" + getPackageName()))));
        overlayRow.addView(allow, Ui.weight(1));
        page.addView(overlayRow);
        Ui.gap(page, 6);
        LinearLayout startRow = Ui.row(this);
        Button start = Ui.button(this, "開啟浮動視窗", Ui.ACCENT);
        start.setOnClickListener(v -> {
            if (!android.provider.Settings.canDrawOverlays(this)) {
                Toast.makeText(this, "請先按上面的按鈕允許浮動視窗。", Toast.LENGTH_LONG).show();
                return;
            }
            OverlayService.start(this);
            moveTaskToBack(true);
        });
        startRow.addView(start, Ui.weight(1));
        Button stop = Ui.button(this, "關閉浮動視窗", Ui.CARD);
        stop.setOnClickListener(v -> OverlayService.stop(this));
        LinearLayout.LayoutParams sp = Ui.weight(1);
        sp.leftMargin = Ui.dp(this, 8);
        startRow.addView(stop, sp);
        page.addView(startRow);
        Ui.gap(page, 20);

        // 2. Gemini 鑰匙
        Settings s = Settings.read(this);
        page.addView(Ui.text(this, "② Google Gemini 免費版 API 鑰匙", 17, Ui.TEXT));
        TextView how = Ui.text(this, "到 aistudio.google.com 用 Google 帳號登入 →「Get API key」→ 建立鑰匙 → 複製貼到下面。（點這行開啟網頁）", 13, Ui.ACCENT);
        how.setOnClickListener(v -> startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse("https://aistudio.google.com/apikey"))));
        page.addView(how);
        EditText key = field(s.geminiKey, "貼上鑰匙（AIza 開頭）");
        key.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD);
        page.addView(key);
        page.addView(Ui.text(this, "模型名稱（通常不用改）", 13, Ui.MUTED));
        EditText model = field(s.model, Gemini.DEFAULT_MODEL);
        page.addView(model);
        Ui.gap(page, 20);

        // 3. 市集
        page.addView(Ui.text(this, "③ 官方交易市集", 17, Ui.TEXT));
        RadioGroup realm = new RadioGroup(this);
        realm.setOrientation(RadioGroup.HORIZONTAL);
        RadioButton tw = radio("台服", 1), intl = radio("國際服", 2);
        realm.addView(tw);
        realm.addView(intl);
        realm.check(s.taiwan ? 1 : 2);
        page.addView(realm);
        page.addView(Ui.text(this, "賽季（空白＝自動抓目前的挑戰賽季）", 13, Ui.MUTED));
        EditText league = field(s.league, "例如 Standard");
        page.addView(league);
        CheckBox buyout = new CheckBox(this);
        buyout.setText("只看可直接購買（直購）的掛單");
        buyout.setTextColor(Ui.TEXT);
        buyout.setChecked(s.buyoutOnly);
        page.addView(buyout);
        Ui.gap(page, 8);
        Button save = Ui.button(this, "儲存設定", Ui.ACCENT);
        save.setOnClickListener(v -> {
            Settings.prefs(this).edit()
                .putString("gemini_key", key.getText().toString().trim())
                .putString("gemini_model", model.getText().toString().trim().isEmpty() ? Gemini.DEFAULT_MODEL : model.getText().toString().trim())
                .putBoolean("taiwan", realm.getCheckedRadioButtonId() != 2)
                .putString("league", league.getText().toString().trim())
                .putBoolean("buyout_only", buyout.isChecked())
                .apply();
            Toast.makeText(this, "已儲存", Toast.LENGTH_SHORT).show();
        });
        page.addView(save);
        Ui.gap(page, 24);

        // 4. 永久記憶
        page.addView(Ui.text(this, "④ 已記住的規則", 17, Ui.TEXT));
        page.addView(Ui.text(this, "在浮動視窗按「更正」選好正確名稱後，會自動記在這裡；之後每次查詢都優先套用。", 13, Ui.MUTED));
        rulesList = Ui.column(this);
        page.addView(rulesList);
    }

    @Override protected void onResume() {
        super.onResume();
        boolean ok = android.provider.Settings.canDrawOverlays(this);
        overlayState.setText(ok ? "✓ 已允許浮動視窗" : "尚未允許浮動視窗");
        showRules();
    }

    @Override protected void onDestroy() {
        memory.close();
        super.onDestroy();
    }

    private void showRules() {
        rulesList.removeAllViews();
        List<Rule> rules = memory.all();
        if (rules.isEmpty()) {
            rulesList.addView(Ui.text(this, "（目前還沒有）", 14, Ui.MUTED));
            return;
        }
        for (Rule rule : rules) {
            LinearLayout row = Ui.row(this);
            row.setBackground(Ui.round(this, Ui.CARD, 8));
            int p = Ui.dp(this, 8);
            row.setPadding(p, p, p, p);
            row.addView(Ui.text(this, rule.describe(), 14, Ui.TEXT), Ui.weight(1));
            Button delete = Ui.button(this, "刪除", Ui.DANGER);
            delete.setOnClickListener(v -> { memory.delete(rule); showRules(); });
            row.addView(delete, Ui.wrap(this, 6));
            Ui.gap(rulesList, 6);
            rulesList.addView(row);
        }
    }

    private EditText field(String value, String hint) {
        EditText e = new EditText(this);
        e.setText(value);
        e.setHint(hint);
        e.setTextColor(Ui.TEXT);
        e.setHintTextColor(Ui.MUTED);
        e.setSingleLine(true);
        return e;
    }

    private RadioButton radio(String label, int id) {
        RadioButton r = new RadioButton(this);
        r.setText(label);
        r.setId(id);
        r.setTextColor(Ui.TEXT);
        return r;
    }
}
