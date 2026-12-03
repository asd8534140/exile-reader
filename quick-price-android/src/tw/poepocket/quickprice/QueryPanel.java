package tw.poepocket.quickprice;

import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.webkit.WebSettings;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import org.json.JSONObject;

/**
 * 浮動視窗的畫面：
 *   上方：輸入框＋「查詢」
 *   下方：辨識出的裝備與詞綴（每條旁邊有橘色「更正」）＋「查直購價」「開啟市集」
 * 按「更正」會換成字庫表搜尋畫面，點選正確名稱後自動存進永久記憶。
 */
final class QueryPanel extends LinearLayout {

    interface Host {
        void minimize();
        void close();
        void moveBy(int dx, int dy);
    }

    private static Dictionary dictionary;   // 字庫表只載入一次

    private final Host host;
    private final MemoryStore memory;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final ExecutorService io = Executors.newSingleThreadExecutor();
    private final String userAgent;
    private final EditText input;
    private final TextView status;
    private final LinearLayout body;
    private final ScrollView scroll;

    private Plan plan;                 // 目前這一筆查詢；每次按「查詢」都換成全新的
    private int version;               // 查詢或修改後就 +1，舊的背景結果會被丟掉
    private Trade.Result searched;     // 這一版條件的市集結果
    private static String autoLeague;  // 自動抓到的賽季（只抓一次）
    private static boolean autoLeagueTaiwan;

    QueryPanel(Context context, Host host) {
        super(context);
        this.host = host;
        this.memory = new MemoryStore(context);
        String ua;
        try { ua = WebSettings.getDefaultUserAgent(context); } catch (RuntimeException e) { ua = "Mozilla/5.0 (Linux; Android)"; }
        userAgent = ua;
        setOrientation(VERTICAL);
        setBackground(Ui.round(context, Ui.BG, 14));
        int pad = Ui.dp(context, 10);
        setPadding(pad, pad, pad, pad);

        // 標題列（可拖曳移動）
        LinearLayout header = Ui.row(context);
        TextView title = Ui.text(context, "≡ 流亡查價", 16, Ui.TEXT);
        header.addView(title, Ui.weight(1));
        Button settings = Ui.button(context, "設定", Ui.CARD);
        settings.setOnClickListener(v -> {
            Intent i = new Intent(context, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            context.startActivity(i);
            host.minimize();
        });
        header.addView(settings, Ui.wrap(context, 4));
        Button small = Ui.button(context, "縮小", Ui.CARD);
        small.setOnClickListener(v -> host.minimize());
        header.addView(small, Ui.wrap(context, 4));
        Button close = Ui.button(context, "✕", Ui.CARD);
        close.setOnClickListener(v -> host.close());
        header.addView(close, Ui.wrap(context, 4));
        title.setOnTouchListener(new DragListener());
        addView(header);
        Ui.gap(this, 8);

        // 輸入框＋查詢
        LinearLayout ask = Ui.row(context);
        input = new EditText(context);
        input.setHint("例：瓦免腐血的風暴壟罩");
        input.setTextColor(Ui.TEXT);
        input.setHintTextColor(Ui.MUTED);
        input.setSingleLine(true);
        input.setInputType(InputType.TYPE_CLASS_TEXT);
        input.setImeOptions(EditorInfo.IME_ACTION_SEARCH);
        input.setOnEditorActionListener((v, action, e) -> { runQuery(); return true; });
        ask.addView(input, Ui.weight(1));
        Button go = Ui.button(context, "查詢", Ui.ACCENT);
        go.setOnClickListener(v -> runQuery());
        ask.addView(go, Ui.wrap(context, 6));
        addView(ask);

        status = Ui.text(context, "", 13, Ui.MUTED);
        addView(status);

        scroll = new ScrollView(context);
        body = Ui.column(context);
        scroll.addView(body);
        addView(scroll, new LayoutParams(LayoutParams.MATCH_PARENT, 0, 1));
        io.execute(() -> { try { dictionary(context); } catch (Exception ignored) { } });
    }

    static synchronized Dictionary dictionary(Context context) throws java.io.IOException {
        if (dictionary == null) {
            dictionary = Dictionary.load(context.getAssets().open("dict/items.tsv"), context.getAssets().open("dict/stats.tsv"));
        }
        return dictionary;
    }

    void dispose() {
        io.shutdownNow();
        memory.close();
    }

    // ================= 查詢 =================

    private void runQuery() {
        // 注意：輸入框的文字永遠不會被自動清空。
        String sentence = input.getText().toString().trim();
        if (sentence.isEmpty()) { status.setText("請先輸入想查的東西。"); return; }
        Settings s = Settings.read(getContext());
        if (s.geminiKey.trim().isEmpty()) { status.setText("請先按「設定」貼上 Gemini 免費版 API 鑰匙。"); return; }
        // 每次查詢都是全新的：清掉上一筆的結果與條件（不動輸入框）。
        int mine = ++version;
        plan = null;
        searched = null;
        body.removeAllViews();
        status.setText("Gemini 辨識中…");
        Context context = getContext();
        io.execute(() -> {
            try {
                Dictionary dict = dictionary(context);
                List<Rule> rules = memory.all();
                String reply = Gemini.ask(s.geminiKey, s.model, sentence, rules);
                Plan fresh = Plan.fromGemini(sentence, reply);
                fresh.applyRules(rules);
                fresh.resolve(dict);
                main.post(() -> {
                    if (mine != version) return;
                    plan = fresh;
                    status.setText("");
                    render();
                });
            } catch (Exception e) {
                String why = e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage();
                main.post(() -> { if (mine == version) status.setText("查詢失敗：" + why); });
            }
        });
    }

    // ================= 結果畫面 =================

    private void render() {
        body.removeAllViews();
        Context c = getContext();
        if (plan == null) return;
        body.addView(Ui.text(c, "辨識出的裝備與詞綴條件", 14, Ui.MUTED));

        if (plan.item != null) {
            Plan.ItemPick it = plan.item;
            String name = it.found == null ? it.asked + "（字庫表找不到）"
                : it.found.name + "（" + it.found.kindLabel() + (it.found.baseName.isEmpty() ? "" : "・" + it.found.baseName) + "）";
            addResult("裝備：" + name, note(it.source, it.exact, it.fromMemory),
                v -> openItemPicker(), v -> { plan.item = null; changed(); });
        } else if (plan.category != null) {
            addResult("類別：" + Plan.CATEGORIES.get(plan.category), "", null, v -> { plan.category = null; changed(); });
        }
        for (Plan.Condition cond : plan.conditions) {
            addResult(Plan.typeLabel(cond.usedType()) + "：" + Plan.describe(cond), note(cond.source, cond.exact, cond.fromMemory),
                v -> openStatPicker(cond), v -> { plan.conditions.remove(cond); changed(); });
        }
        if (plan.corrupted != null)
            addResult(plan.corrupted ? "已腐化" : "未腐化", "", null, v -> { plan.corrupted = null; changed(); });
        if (plan.links != null)
            addResult(plan.links + " 連", "", null, v -> { plan.links = null; changed(); });
        if (plan.maxPrice != null)
            addResult("預算：最多 " + Plan.number(plan.maxPrice) + " " + Plan.currencyLabel(plan.currency), "", null,
                v -> { plan.maxPrice = null; changed(); });

        if (plan.isEmpty() && plan.corrupted == null && plan.links == null)
            body.addView(Ui.text(c, "沒有辨識出條件，請換個說法，或用下面的「＋」手動加入。", 14, Ui.WARN));

        LinearLayout add = Ui.row(c);
        if (plan.item == null) {
            Button addItem = Ui.button(c, "＋ 裝備", Ui.CARD);
            addItem.setOnClickListener(v -> openItemPicker());
            add.addView(addItem);
        }
        Button addStat = Ui.button(c, "＋ 詞綴", Ui.CARD);
        addStat.setOnClickListener(v -> openStatPicker(null));
        add.addView(addStat, Ui.wrap(c, plan.item == null ? 6 : 0));
        Ui.gap(body, 6);
        body.addView(add);
        Ui.gap(body, 10);

        LinearLayout actions = Ui.row(c);
        Button prices = Ui.button(c, "查直購價", Ui.CARD);
        prices.setOnClickListener(v -> market(false));
        actions.addView(prices, Ui.weight(1));
        Button open = Ui.button(c, "開啟市集", Ui.ACCENT);
        open.setOnClickListener(v -> market(true));
        LayoutParams lp = Ui.weight(1);
        lp.leftMargin = Ui.dp(c, 8);
        actions.addView(open, lp);
        body.addView(actions);
        if (searched != null) showPrices(searched);
    }

    private static String note(String source, boolean exact, boolean memory) {
        StringBuilder b = new StringBuilder();
        if (source != null && !source.isEmpty()) b.append("原文：").append(source);
        if (memory) b.append(b.length() > 0 ? "　" : "").append("✓ 套用記憶");
        if (!exact) b.append(b.length() > 0 ? "　" : "").append("⚠ 近似，請確認或按更正");
        return b.toString();
    }

    private void addResult(String main, String sub, OnClickListener fix, OnClickListener remove) {
        Context c = getContext();
        LinearLayout card = Ui.row(c);
        card.setBackground(Ui.round(c, Ui.CARD, 8));
        int p = Ui.dp(c, 8);
        card.setPadding(p, p, p, p);
        LinearLayout texts = Ui.column(c);
        texts.addView(Ui.text(c, main, 15, Ui.TEXT));
        if (!sub.isEmpty()) texts.addView(Ui.text(c, sub, 12, sub.contains("⚠") ? Ui.WARN : Ui.MUTED));
        card.addView(texts, Ui.weight(1));
        if (fix != null) {
            Button b = Ui.button(c, "更正", Ui.FIX);
            b.setOnClickListener(fix);
            card.addView(b, Ui.wrap(c, 6));
        }
        Button x = Ui.button(c, "✕", Ui.DANGER);
        x.setOnClickListener(remove);
        card.addView(x, Ui.wrap(c, 6));
        Ui.gap(body, 6);
        body.addView(card);
    }

    /** 條件被手動修改過：之前的市集結果就不算數了。 */
    private void changed() {
        version++;
        searched = null;
        render();
    }

    // ================= 更正（從字庫表挑正確名稱） =================

    private void openItemPicker() {
        Plan.ItemPick it = plan.item;
        String now = it == null ? "" : (it.found != null ? it.found.name : it.asked);
        openPicker("更正裝備：" + (now.isEmpty() ? "（新增）" : now), it == null ? "" : it.source, now, null, (query, list) -> {
            Dictionary dict = dictionaryOrNull();
            if (dict == null) return;
            for (Dictionary.Item item : dict.searchItems(query, 40)) {
                String label = item.name + "（" + item.kindLabel() + (item.baseName.isEmpty() ? "" : "・" + item.baseName) + "）";
                list.add(label, source -> {
                    Plan.ItemPick pick = new Plan.ItemPick();
                    pick.asked = item.name;
                    pick.found = item;
                    pick.exact = true;
                    pick.source = source;
                    plan.item = pick;
                    remember(new Rule(source, item.name, Rule.ITEM, ""));
                });
            }
        });
    }

    private void openStatPicker(Plan.Condition existing) {
        String now = existing == null ? "" : (existing.found != null ? existing.found.text : existing.asked);
        String[] type = {existing == null ? "explicit" : existing.type};
        openPicker("更正詞綴：" + (now.isEmpty() ? "（新增）" : now), existing == null ? "" : existing.source, now, type, (query, list) -> {
            Dictionary dict = dictionaryOrNull();
            if (dict == null) return;
            for (Dictionary.Stat stat : dict.searchStats(query, 40)) {
                list.add(stat.text, source -> {
                    Plan.Condition cond = existing;
                    if (cond == null) { cond = new Plan.Condition(); plan.conditions.add(cond); }
                    cond.asked = stat.text;
                    cond.found = stat;
                    cond.exact = true;
                    cond.type = type[0];
                    cond.source = source;
                    cond.fromMemory = false;
                    remember(new Rule(source, stat.text, Rule.STAT, type[0]));
                });
            }
        });
    }

    private Dictionary dictionaryOrNull() {
        try { return dictionary(getContext()); } catch (Exception e) { return null; }
    }

    /** 自動存進永久記憶（原本寫法空白就不存）。 */
    private void remember(Rule rule) {
        if (rule.key().isEmpty()) {
            Toast.makeText(getContext(), "已替換（原本寫法空白，所以沒有記住）", Toast.LENGTH_SHORT).show();
            return;
        }
        memory.save(rule);
        Toast.makeText(getContext(), "已記住：" + rule.source + " ＝ " + rule.target, Toast.LENGTH_LONG).show();
    }

    interface Choice { void pick(String source); }
    interface Results { void add(String label, Choice choice); }
    interface Searcher { void search(String query, Results list); }

    private void openPicker(String heading, String source, String query, String[] type, Searcher searcher) {
        Context c = getContext();
        body.removeAllViews();
        body.addView(Ui.text(c, heading, 15, Ui.TEXT));
        Ui.gap(body, 6);
        body.addView(Ui.text(c, "你原本的寫法（選好後會永久記住）", 12, Ui.MUTED));
        EditText sourceEdit = new EditText(c);
        sourceEdit.setText(source == null ? "" : source);
        sourceEdit.setTextColor(Ui.TEXT);
        sourceEdit.setSingleLine(true);
        body.addView(sourceEdit);
        if (type != null) {
            Button typeButton = Ui.button(c, "類型：" + Plan.typeLabel(type[0]) + "（點一下切換）", Ui.CARD);
            typeButton.setOnClickListener(v -> {
                int i = java.util.Arrays.asList(Plan.TYPES).indexOf(type[0]);
                type[0] = Plan.TYPES[(i + 1) % Plan.TYPES.length];
                typeButton.setText("類型：" + Plan.typeLabel(type[0]) + "（點一下切換）");
            });
            body.addView(typeButton);
        }
        body.addView(Ui.text(c, "搜尋台服官方字庫表", 12, Ui.MUTED));
        EditText search = new EditText(c);
        search.setText(query);
        search.setTextColor(Ui.TEXT);
        search.setSingleLine(true);
        body.addView(search);
        Button cancel = Ui.button(c, "取消，回到結果", Ui.CARD);
        cancel.setOnClickListener(v -> render());
        body.addView(cancel);
        LinearLayout list = Ui.column(c);
        body.addView(list);

        Runnable refresh = () -> {
            list.removeAllViews();
            String q = search.getText().toString().trim();
            if (q.isEmpty()) return;
            int[] count = {0};
            searcher.search(q, (label, choice) -> {
                count[0]++;
                TextView t = Ui.text(c, label, 15, Ui.TEXT);
                t.setBackground(Ui.round(c, Ui.CARD, 6));
                int p = Ui.dp(c, 10);
                t.setPadding(p, p, p, p);
                t.setOnClickListener(v -> {
                    choice.pick(sourceEdit.getText().toString().trim());
                    changed();
                });
                Ui.gap(list, 4);
                list.addView(t);
            });
            if (count[0] == 0) list.addView(Ui.text(c, "字庫表沒有相符的項目，試試換個字。", 13, Ui.WARN));
        };
        search.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int d) { }
            @Override public void onTextChanged(CharSequence s, int a, int b, int d) { }
            @Override public void afterTextChanged(Editable s) { refresh.run(); }
        });
        refresh.run();
        scroll.scrollTo(0, 0);
    }

    // ================= 官方交易市集 =================

    private void market(boolean open) {
        if (plan == null) return;
        Settings s = Settings.read(getContext());
        JSONObject query;
        try { query = plan.tradeQuery(s.taiwan, s.status()); }
        catch (Exception e) { status.setText("條件組合失敗：" + e.getMessage()); return; }
        if (open && searched != null) { openUrl(searched.url); return; }
        int mine = version;
        status.setText("查詢市集中…");
        io.execute(() -> {
            Trade trade = new Trade(s.taiwan, userAgent);
            String league = s.league.trim();
            if (league.isEmpty()) {
                if (autoLeague == null || autoLeagueTaiwan != s.taiwan) {
                    autoLeague = trade.currentLeague();
                    autoLeagueTaiwan = s.taiwan;
                }
                league = autoLeague;
            }
            String usedLeague = league;
            try {
                Trade.Result r = trade.search(league, query);
                main.post(() -> {
                    if (mine != version) return;
                    searched = r;
                    status.setText("");
                    render();
                    if (open) openUrl(r.url);
                });
            } catch (Exception e) {
                String why = e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage();
                main.post(() -> {
                    if (mine != version) return;
                    status.setText("讀不到價格（" + why + "）" + (open ? "，改用網址直接開啟市集。" : ""));
                    if (open) openUrl(Trade.directUrl(s.taiwan, usedLeague, query));
                });
            }
        });
    }

    private void showPrices(Trade.Result r) {
        Context c = getContext();
        String text = r.total == 0 ? "市集目前沒有符合的掛單（條件不會自動放寬）。"
            : "共 " + r.total + " 筆。最便宜的直購價：\n" + String.join("、", r.prices);
        TextView t = Ui.text(c, text, 14, Ui.TEXT);
        t.setGravity(Gravity.START);
        Ui.gap(body, 8);
        body.addView(t);
    }

    private void openUrl(String url) {
        Intent i = new Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        try {
            getContext().startActivity(i);
            host.minimize();
        } catch (Exception e) {
            status.setText("找不到瀏覽器可以開啟市集。");
        }
    }

    /** 拖曳標題列移動視窗。 */
    private final class DragListener implements OnTouchListener {
        private float lastX, lastY;
        @Override public boolean onTouch(View v, MotionEvent e) {
            if (e.getAction() == MotionEvent.ACTION_DOWN) { lastX = e.getRawX(); lastY = e.getRawY(); return true; }
            if (e.getAction() == MotionEvent.ACTION_MOVE) {
                host.moveBy(Math.round(e.getRawX() - lastX), Math.round(e.getRawY() - lastY));
                lastX = e.getRawX(); lastY = e.getRawY();
                return true;
            }
            return false;
        }
    }
}
