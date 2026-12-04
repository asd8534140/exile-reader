package tw.poepocket.reader;

import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.text.InputFilter;
import android.text.InputType;
import android.view.Gravity;
import android.view.MotionEvent;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.util.Arrays;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;

/**
 * 買裝 AI 設定（完整 App 的「設定 → AI 設定」和懸浮視窗裡的「設定」共用同一塊）：
 *   ① 供應商（Gemini／Claude（小克）／GPT）
 *   ② 這家的 API 鑰匙（各家分開存）
 *   ③ 模型名稱（常用型號一點就填＋自由輸入，原樣儲存）
 *   ④ 買裝記住的寫法
 */
final class AiSettingsPanel extends LinearLayout {
    /** 浮窗與完整 App 不同的地方：叫出鍵盤、讀剪貼簿、開網頁。 */
    interface Host {
        void focus(EditText field);
        void paste(Consumer<String> got);
        void openUrl(String url);
    }

    private final Host host;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final LinearLayout providerPart, rules;

    AiSettingsPanel(Context context, Host host) {
        super(context);
        this.host = host;
        setOrientation(VERTICAL);
        addView(label("① 買裝用哪一家 AI", 19, ReaderView.GOLD, true));
        addView(label("三家的鑰匙和模型分開存，切換不會洗掉其他家的設定。", 13, ReaderView.MUTED, false));
        String current = BuyAi.provider(context);
        int index = Math.max(0, Arrays.asList(BuyAi.IDS).indexOf(current));
        InlineMenu.Choice provider = new InlineMenu.Choice(context, Arrays.asList(BuyAi.LABELS), index);
        provider.setTextColor(ReaderView.INK);
        provider.setBackground(frame(ReaderView.PANEL, ReaderView.GOLD));
        provider.onPick(i -> {
            BuyAi.setProvider(getContext(), BuyAi.IDS[i]);
            showProvider(BuyAi.IDS[i], "已切換到 " + BuyAi.LABELS[i] + "。");
        });
        LinearLayout row = new LinearLayout(context);
        row.addView(provider, new LayoutParams(-1, dp(46)));
        addView(row, new LayoutParams(-1, -2));
        android.widget.CheckBox relay = new android.widget.CheckBox(context);
        relay.setText("接力：選的那家失敗時，自動依 Gemini → Claude（小克）→ GPT 換下一家（只用有貼鑰匙的；Claude、GPT 會依用量計費）");
        relay.setTextColor(ReaderView.INK);
        relay.setTextSize(13);
        relay.setChecked(BuyAi.fallback(context));
        relay.setOnCheckedChangeListener((b, on) -> BuyAi.setFallback(getContext(), on));
        addView(relay, new LayoutParams(-1, -2));
        providerPart = new LinearLayout(context);
        providerPart.setOrientation(VERTICAL);
        addView(providerPart, new LayoutParams(-1, -2));
        addView(label("④ 買裝記住的寫法", 19, ReaderView.GOLD, true));
        addView(label("在買裝結果按「更正」選好正確名稱後會自動記在這裡（不含數字，台服、國際服共用），之後每次查詢優先套用。", 13, ReaderView.MUTED, false));
        rules = new LinearLayout(context);
        rules.setOrientation(VERTICAL);
        addView(rules, new LayoutParams(-1, -2));
        showProvider(current, "");
        showRules();
    }

    private static String signUp(String provider) {
        switch (provider) {
            case BuyAi.CLAUDE: return "https://console.anthropic.com/settings/keys";
            case BuyAi.GPT: return "https://platform.openai.com/api-keys";
            default: return "https://aistudio.google.com/apikey";
        }
    }

    private void showProvider(String provider, String message) {
        providerPart.removeAllViews();
        Context context = getContext();
        GeminiKey store = BuyAi.store(context, provider);
        String name = BuyAi.label(provider);
        providerPart.addView(label("② " + name + " API 鑰匙", 19, ReaderView.GOLD, true));
        providerPart.addView(label(BuyAi.GEMINI.equals(provider) ? "Gemini 有免費額度。鑰匙加密存在手機，只傳給 Google 官方。"
            : name + " 是付費 API（依用量計費）。鑰匙加密存在手機，只傳給 " + (BuyAi.CLAUDE.equals(provider) ? "Anthropic" : "OpenAI") + " 官方。",
            13, ReaderView.INK, false));
        TextView link = label("申請鑰匙：" + signUp(provider).replace("https://", "") + "（點這行開啟）", 13, ReaderView.GOLD, false);
        link.setOnClickListener(v -> host.openUrl(signUp(provider)));
        providerPart.addView(link);
        TextView state = label(keyState(provider, store), 14, ReaderView.MUTED, false);
        providerPart.addView(state);
        EditText keyField = field("貼上 " + name + " 鑰匙", InputType.TYPE_TEXT_VARIATION_PASSWORD, 400);
        keyField.setImportantForAutofill(IMPORTANT_FOR_AUTOFILL_NO);
        LinearLayout keyRow = new LinearLayout(context);
        keyRow.setGravity(Gravity.CENTER_VERTICAL);
        keyRow.addView(keyField, new LayoutParams(0, dp(46), 1));
        keyRow.addView(button("貼上", () -> host.paste(text -> {
            String t = text == null ? "" : text.trim();
            if (t.isEmpty()) toastLike(state, "剪貼簿是空的：先複製鑰匙再按「貼上」。");
            else { keyField.setText(t); keyField.setSelection(t.length()); }
        })), new LayoutParams(dp(72), dp(46)));
        providerPart.addView(keyRow, new LayoutParams(-1, -2));

        providerPart.addView(label("③ 模型名稱", 19, ReaderView.GOLD, true));
        providerPart.addView(label("點常用型號直接填入，也可以自己打；按「儲存」後原樣保存。", 13, ReaderView.MUTED, false));
        EditText modelField = field(BuyAi.defaultModel(provider), 0, 80);
        modelField.setText(store.model());
        providerPart.addView(modelField, new LayoutParams(-1, dp(46)));
        LinearLayout quick = new LinearLayout(context);
        for (String m : BuyAi.quickModels(provider)) {
            Button b = button(m, () -> { modelField.setText(m); modelField.setSelection(m.length()); });
            b.setTextSize(12);
            LayoutParams p = new LayoutParams(0, dp(42), 1);
            p.setMarginEnd(dp(4));
            quick.addView(b, p);
        }
        providerPart.addView(quick, new LayoutParams(-1, -2));

        TextView feedback = label(message, 14, ReaderView.GOLD, false);
        LinearLayout buttons = new LinearLayout(context);
        buttons.addView(button("儲存", () -> {
            try {
                String typed = keyField.getText().toString().trim();
                if (!typed.isEmpty()) store.save(typed);
                store.setModel(modelField.getText().toString());
                modelField.setText(store.model());
                keyField.setText("");
                state.setText(keyState(provider, store));
                feedback.setText(BuyAi.configured(getContext(), provider) ? "已儲存（模型：" + store.model() + "）。可以按「測試」確認。"
                    : "模型已儲存。還沒有鑰匙：請先貼上鑰匙再按「儲存」。");
            } catch (IllegalArgumentException bad) { feedback.setText(bad.getMessage()); }
            catch (Exception error) { feedback.setText("儲存失敗：" + error.getClass().getSimpleName()); }
        }), new LayoutParams(0, dp(46), 1));
        Button[] test = new Button[1];
        test[0] = button("測試", () -> test(provider, store, keyField, modelField, feedback, test[0]));
        buttons.addView(test[0], new LayoutParams(0, dp(46), 1));
        buttons.addView(button("刪除鑰匙", () -> {
            store.clear();
            state.setText(keyState(provider, store));
            feedback.setText("已刪除 " + name + " 鑰匙（其他家的不受影響）。");
        }), new LayoutParams(0, dp(46), 1));
        providerPart.addView(buttons, new LayoutParams(-1, -2));
        providerPart.addView(feedback);
    }

    private String keyState(String provider, GeminiKey store) {
        if (store.configured()) return "目前鑰匙：" + store.masked();
        if (BuyAi.CLAUDE.equals(provider) && new ClaudeKey(getContext()).configured())
            return "目前鑰匙：借用「截圖 AI 查價」的 Claude 鑰匙（" + new ClaudeKey(getContext()).masked() + "）";
        return "目前鑰匙：未設定";
    }

    /** 測試：鑰匙空白先提醒；用目前選的供應商與模型；5 秒沒回應一定結束並說明原因。 */
    private void test(String provider, GeminiKey store, EditText keyField, EditText modelField, TextView feedback, Button button) {
        String typed = keyField.getText().toString().trim();
        String model = modelField.getText().toString().trim();
        if (model.isEmpty()) model = store.model();
        if (typed.isEmpty() && !BuyAi.configured(getContext(), provider)) {
            feedback.setText("還沒有 " + BuyAi.label(provider) + " 鑰匙：請先貼上鑰匙並按「儲存」，再按「測試」。");
            return;
        }
        String chosen = model;
        Context app = getContext().getApplicationContext();
        AtomicBoolean done = new AtomicBoolean();
        feedback.setText("測試中…（" + BuyAi.label(provider) + "／" + chosen + "，最多等 5 秒）");
        button.setEnabled(false);
        Consumer<String> finish = text -> main.post(() -> {
            if (!done.compareAndSet(false, true)) return;
            feedback.setText(text);
            button.setEnabled(true);
        });
        main.postDelayed(() -> finish.accept("測試失敗：超過 5 秒沒有回應（網路太慢、伺服器塞車，或模型名稱不對），請稍後再試或換模型。"),
            BuyAi.TEST_TIMEOUT_MS + 700);
        Thread worker = new Thread(() -> {
            String result;
            try {
                String key = typed.isEmpty() ? BuyAi.readKey(app, provider) : typed;
                if (key == null) result = "讀不到鑰匙：請重新貼上並按「儲存」。";
                else {
                    String used = BuyAi.ping(provider, key, chosen);
                    result = "連線成功 ✓（" + BuyAi.label(provider) + "／" + used + "）" + (typed.isEmpty() ? "" : "　記得按「儲存」。");
                }
            } catch (AiHttp.Timeout slow) {
                result = "測試失敗：超過 5 秒沒有回應（網路太慢或伺服器塞車），請稍後再試或換模型。";
            } catch (Exception error) {
                result = "測試失敗：" + (error.getMessage() == null ? error.getClass().getSimpleName() : error.getMessage());
            }
            finish.accept(result);
        }, "ai-test");
        worker.setDaemon(true);
        worker.start();
    }

    void showRules() {
        rules.removeAllViews();
        SearchMemory memory = new SearchMemory(getContext());
        java.util.List<SearchMemory.Rule> list;
        try { list = memory.all(); } finally { memory.close(); }
        if (list.isEmpty()) { rules.addView(label("還沒有。", 13, ReaderView.MUTED, false)); return; }
        for (SearchMemory.Rule rule : list) {
            LinearLayout line = new LinearLayout(getContext());
            line.setGravity(Gravity.CENTER_VERTICAL);
            line.addView(label(TradeFinder.prettyLabel(rule.describe()), 14, ReaderView.INK, false), new LayoutParams(0, -2, 1));
            line.addView(button("刪除", () -> {
                SearchMemory m = new SearchMemory(getContext());
                try { m.delete(rule); } finally { m.close(); }
                showRules();
            }), new LayoutParams(dp(64), dp(40)));
            rules.addView(line);
        }
    }

    private void toastLike(TextView where, String text) { where.setText(text); }

    private EditText field(String hint, int variation, int limit) {
        EditText f = new EditText(getContext());
        f.setTextColor(ReaderView.INK);
        f.setHintTextColor(ReaderView.MUTED);
        f.setHint(hint);
        f.setTextSize(14);
        f.setSingleLine(true);
        f.setInputType(InputType.TYPE_CLASS_TEXT | variation);
        f.setFilters(new InputFilter[]{new InputFilter.LengthFilter(limit)});
        f.setPadding(dp(10), 0, dp(10), 0);
        f.setBackground(frame(ReaderView.PANEL, ReaderView.LINE));
        f.setOnTouchListener((v, e) -> {
            if (e.getAction() == MotionEvent.ACTION_UP) host.focus(f);
            return false;
        });
        return f;
    }

    private Button button(String text, Runnable run) {
        Button b = new Button(getContext());
        b.setAllCaps(false);
        b.setText(text);
        b.setTextColor(ReaderView.INK);
        b.setTextSize(14);
        b.setBackground(frame(ReaderView.PANEL, ReaderView.GOLD));
        b.setOnClickListener(v -> run.run());
        return b;
    }

    private android.graphics.drawable.GradientDrawable frame(int fill, int stroke) {
        android.graphics.drawable.GradientDrawable d = new android.graphics.drawable.GradientDrawable();
        d.setColor(fill);
        d.setCornerRadius(dp(8));
        d.setStroke(Math.max(1, dp(1)), stroke);
        return d;
    }

    private TextView label(String text, int size, int color, boolean bold) {
        TextView v = new TextView(getContext());
        v.setText(text);
        v.setTextSize(size);
        v.setTextColor(color);
        if (bold) v.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        v.setPadding(0, dp(7), 0, dp(4));
        return v;
    }

    private int dp(int v) { return Math.round(v * getResources().getDisplayMetrics().density); }
}
