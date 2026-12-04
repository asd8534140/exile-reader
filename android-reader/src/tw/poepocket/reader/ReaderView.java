package tw.poepocket.reader;

import android.app.Activity;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.text.InputFilter;
import android.text.InputType;
import android.text.Editable;
import android.text.TextWatcher;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;
import org.json.JSONArray;
import org.json.JSONObject;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

final class ReaderView extends LinearLayout {
    static final int BG = Color.rgb(25,22,19);
    static final int PANEL = Color.rgb(41,34,27);
    static final int INK = Color.rgb(247,235,217);
    static final int MUTED = Color.rgb(200,182,155);
    static final int GOLD = Color.rgb(232,183,121);
    /** 教學聊天室／教詞／問 AI 俗稱的入口（買裝改用 Gemini＋更正後不再顯示；舊資料仍保留並提供給 Gemini）。 */
    static final boolean TEACH_ENTRIES = false;
    static final int LINE = Color.rgb(86,68,51);
    static final int WARN = Color.rgb(255,107,94);

    interface InputMode {
        void enable(EditText input);
        void disable(EditText input);
        /** The trade web page needs keyboard focus (overlay window becomes focusable while it is shown). */
        default void webInput(boolean on) {}
        /**
         * Run {@code read} while this window has input focus. Android 10+ only lets the focused app read the
         * clipboard; the floating window is normally not focusable, so 「貼上」 over Chrome read nothing.
         * Activities already have focus: run it now.
         */
        default void withFocus(Runnable read) {read.run();}
    }

    /**
     * 讀剪貼簿（貼上鍵）：先讓浮窗短暫取得輸入焦點再讀，讀完交還；不叫出鍵盤。got 在主執行緒收到文字（讀不到是空字串）。
     * 不記錄剪貼簿內容，只在診斷寫「有沒有拿到焦點、有沒有內容」。
     */
    void readClipboard(java.util.function.Consumer<String> got) {
        keyboard.withFocus(()->{
            ClipboardManager clipboard=(ClipboardManager)getContext().getSystemService(Context.CLIPBOARD_SERVICE);
            CharSequence text=null;
            try {
                if (clipboard!=null && clipboard.hasPrimaryClip() && clipboard.getPrimaryClip().getItemCount()>0)
                    text=clipboard.getPrimaryClip().getItemAt(0).coerceToText(getContext());
            } catch (RuntimeException denied) {text=null;}
            String value=text==null?"":text.toString();
            Diagnostics.technical("貼上：視窗焦點 "+hasWindowFocus()+" · 剪貼簿"+(value.trim().isEmpty()?"讀不到或是空的":"有內容"));
            got.accept(value);
        });
    }

    private final ExecutorService io = Executors.newSingleThreadExecutor();
    private final ExecutorService lookupIo = Executors.newSingleThreadExecutor();
    private final SharedPreferences preferences;
    private final PersonalEntries personal;
    private final boolean compact;
    private final LinearLayout searchRow;
    private final EditText query;
    private final LinearLayout queryBox;
    private final Button screenshot;
    private final Button submitButton;
    private final Button priceButton;
    private final ScrollView scroll;
    private final LinearLayout suggestions;
    private final LinearLayout content;
    private final InputMode keyboard;
    private final Runnable updateSuggestions = this::renderSuggestions;
    private java.util.function.Consumer<String> craftTargetSearch;
    private Runnable resizeOverlay;
    private int overlayHeight = 55;
    private AtlasData atlas;
    private AtlasMapView atlasMap;
    private TextView atlasSelection;
    private LinearLayout atlasActions;
    /** Small window over the atlas map: divination cards of the tapped map. */
    private LinearLayout atlasCards;
    private volatile DivinationDrops divinationDrops;
    /** Cluster point planner state (kept while re-rendering the same enchant page). */
    private String plannerSlug;
    private int plannerPassives, plannerSockets;
    private final java.util.LinkedHashSet<String> plannerChosen=new java.util.LinkedHashSet<>();
    private Runnable atlasBack;
    private Future<?> pending;
    private int ticket;
    private boolean editing;
    private boolean disposed;
    private boolean priceMode;
    private Runnable captureAction;
    private Runnable snapshotAction;
    private Runnable reopenSnapshot;
    private boolean hasSnapshot;
    private LinearLayout rangeEditor;
    private String searchKeyword="";
    private Lookup lookup;

    private static final class Lookup {
        final String term;
        final String keyword;
        final List<Poedb.Entry> local;
        final int mode;
        Future<?> poedbRequest;
        Poedb.SearchResults found;
        /** 問 AI 這是什麼: asked once per lookup; result, error or dismissal. */
        boolean aiAsked, aiDismissed;
        AliasLearner.Suggestion aiAnswer;
        String aiError;
        String poedbError;
        LinearLayout panel;
        Button poedbTab;

        Lookup(String term,String keyword,List<Poedb.Entry> local,int mode) {
            this.term=term;this.keyword=keyword;this.local=local;this.mode=mode;
        }
    }

    ReaderView(Context context, InputMode keyboard) {
        this(context,keyboard,false);
    }

    private static volatile boolean lexiconLoaded;

    /** The search lexicon (aliases for every stat) then the catalog, then the fuzzy index — in that order, once per process. */
    private static void loadSearchLexicon(Context context) {
        if (lexiconLoaded) return;
        synchronized (ReaderView.class) {
            if (lexiconLoaded) return;
            try (java.io.InputStream knowledge=AssetStreams.open(context.getAssets(),"itemdb/search-knowledge.tsv.gz")) {SearchKnowledge.install(knowledge);}
            catch (java.io.IOException missing) {/* older data: the built-in words still work */}
            try (java.io.InputStream catalog=AssetStreams.open(context.getAssets(),"itemdb/stat-catalog.tsv.gz")) {SearchKnowledge.installCatalog(catalog);}
            catch (java.io.IOException missing) {return;}
            StatSearch.reset();
            StatSearch.get();
            lexiconLoaded=true;
        }
    }

    ReaderView(Context context, InputMode keyboard, boolean compact) {
        super(context);
        TradeStatus.init(context);
        this.keyboard = keyboard;
        this.compact = compact;
        preferences = context.getSharedPreferences("reader", Context.MODE_PRIVATE);
        personal = new PersonalEntries(context);
        AliasLearner.load(context);
        LearnedTerms.load(context);
        io.execute(()->loadSearchLexicon(context));   // ~4 MB of words: never on the UI thread
        io.execute(this::loadReaderTables);
        setOrientation(VERTICAL);
        setBackground(shape(BG,LINE,12));
        setPadding(dp(compact?6:9),dp(compact?5:7),dp(compact?6:9),dp(compact?5:6));

        searchRow = horizontal();
        query = new EditText(context) {
            @Override public boolean onKeyPreIme(int code, KeyEvent event) {
                if (code == KeyEvent.KEYCODE_BACK && event.getAction() == KeyEvent.ACTION_UP && editing) {
                    endInput();
                    return true;
                }
                return super.onKeyPreIme(code,event);
            }
        };
        query.setSingleLine(true);
        query.setTextSize(15);
        query.setTextColor(INK);
        query.setHintTextColor(MUTED);
        query.setHint(searchHint());
        query.setInputType(InputType.TYPE_CLASS_TEXT);
        query.setImeOptions(EditorInfo.IME_ACTION_SEARCH | EditorInfo.IME_FLAG_NO_EXTRACT_UI);
        query.setFilters(new InputFilter[]{new InputFilter.LengthFilter(240)});
        query.setPadding(dp(9),0,dp(2),0);
        query.setBackgroundColor(Color.TRANSPARENT);
        query.setFocusableInTouchMode(false);
        query.setFocusable(false);
        query.setOnClickListener(view -> beginInput());
        query.setOnEditorActionListener((view, action, event) -> {
            if (action != EditorInfo.IME_ACTION_SEARCH) return false;
            submit();
            return true;
        });
        Button clearQuery=overlayControl("×","清除查詢文字",()->query.setText(""));
        clearQuery.setVisibility(GONE);
        query.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence text,int start,int count,int after) {}
            public void onTextChanged(CharSequence text,int start,int before,int count) {}
            public void afterTextChanged(Editable text) {
                clearQuery.setVisibility(text.length()==0?GONE:VISIBLE);
                if (editing) scheduleSuggestions();
            }
        });
        queryBox=horizontal();
        queryBox.setBackground(shape(PANEL,LINE,8));
        queryBox.addView(query,new LayoutParams(0,-1,1));
        queryBox.addView(clearQuery,new LayoutParams(dp(compact?29:40),-1));
        searchRow.addView(queryBox,new LayoutParams(0,dp(45),1));
        screenshot=action("截一張",this::requestSnapshot);
        screenshot.setVisibility(GONE);
        searchRow.addView(screenshot,new LayoutParams(0,dp(45),1));
        submitButton=action(compact?"查":"查詢",this::submit);
        submitButton.setOnLongClickListener(view->{if (!priceMode) chooseSearchMode(view);return !priceMode;});
        LayoutParams submitParams = new LayoutParams(dp(compact?36:65),dp(45));
        submitParams.setMarginStart(dp(compact?3:6));
        searchRow.addView(submitButton,submitParams);
        priceButton=action(compact?"價":"查價",this::enterPrice);
        priceButton.setContentDescription("遊戲內框選查價");
        priceButton.setPadding(0,0,0,0);
        LayoutParams pricing=new LayoutParams(dp(compact?33:50),dp(45));
        pricing.setMarginStart(dp(3));
        searchRow.addView(priceButton,pricing);
        priceButton.setVisibility(GONE);   // price check lives in the ring / home 「查價」 now; the top-bar 價 is not needed
        setPriceMode(false);
        addView(searchRow,new LayoutParams(-1,-2));

        scroll = new ScrollView(context);
        scroll.setFillViewport(false);
        scroll.setClipToPadding(false);
        scroll.setPadding(0,dp(compact?2:7),0,0);
        LinearLayout panels = new LinearLayout(context);
        panels.setOrientation(VERTICAL);
        suggestions = new LinearLayout(context);
        suggestions.setOrientation(VERTICAL);
        panels.addView(suggestions,new LayoutParams(-1,-2));
        content = new LinearLayout(context);
        content.setOrientation(VERTICAL);
        panels.addView(content,new LayoutParams(-1,-2));
        scroll.addView(panels,new ScrollView.LayoutParams(-1,-2));
        addView(scroll,new LayoutParams(-1,0,1));
        home();
    }

    private Button maximizeButton;
    private View resizeHandle;

    void installResizeHandle(View handle) {
        resizeHandle=handle;
        LayoutParams params=new LayoutParams(dp(38),dp(24));
        params.gravity=android.view.Gravity.END;
        addView(handle,params);
    }

    private boolean overlayMaximized;
    private Runnable maximizeOverlay;

    void setMaximized(boolean maximized) {
        overlayMaximized=maximized;
        if (maximizeButton!=null) {
            maximizeButton.setText(maximized?"❐":"□");
            maximizeButton.setContentDescription(maximized?"還原浮窗":"最大化浮窗");
        }
        if (resizeHandle!=null) resizeHandle.setVisibility(maximized?GONE:VISIBLE);
    }

    void installOverlayControls(OnTouchListener drag, Runnable collapse, Runnable close, Runnable resize, Runnable maximize) {
        Button grip=overlayControl("⠿","拖動浮窗",()->{});
        grip.setOnTouchListener(drag);
        searchRow.addView(grip,0,new LayoutParams(dp(31),dp(45)));
        maximizeButton=overlayControl("□","最大化浮窗",maximize);
        maximizeOverlay=maximize;
        searchRow.addView(maximizeButton,new LayoutParams(dp(33),dp(45)));
        searchRow.addView(overlayControl("−","收合浮窗",collapse),new LayoutParams(dp(34),dp(45)));
        searchRow.addView(overlayControl("×","關閉浮窗",close),new LayoutParams(dp(34),dp(45)));
        resizeOverlay=resize;
    }

    private Button overlayControl(String symbol, String description, Runnable run) {
        Button control=action(symbol,run);
        control.setContentDescription(description);
        control.setTextSize(19);
        control.setPadding(0,0,0,0);
        control.setBackgroundColor(Color.TRANSPARENT);
        return control;
    }

    int overlayHeight() { return dp(overlayHeight); }

    void resetOverlay() {
        endInput();
        query.setText("");
        home();
    }

    private void syncPanels() {
        if (!compact) return;
        // while typing, the page normally folds away for the suggestions; not when the search box itself sits inside the page (chronicle, 機體)
        int count = suggestions.getChildCount();
        // 打字時有建議清單才把頁面收起來給建議用；沒有建議時頁面照常顯示（以前會整片空白，浮窗變大後更明顯）
        boolean hasBody = (!editing || searchInContent || count==0) && content.getChildCount()>0;
        content.setVisibility(hasBody?VISIBLE:GONE);
        scroll.setVisibility(hasBody || count>0?VISIBLE:GONE);
        int height = hasBody?315+(searchInContent && count>0?Math.min(count,4)*43:0):55+(count==0?0:4+count*43);
        if (height!=overlayHeight) {
            overlayHeight=height;
            if (resizeOverlay!=null) resizeOverlay.run();
        }
    }

    int dp(int size) { return Math.round(size * getResources().getDisplayMetrics().density); }

    /** 浮窗內的下拉選單：在版面裡展開（{@link InlineMenu}），不用會點穿到背後網頁的系統彈出選單。 */
    void dropdown(View anchor,List<String> labels,int checked,java.util.function.IntConsumer pick) {
        if (InlineMenu.show(anchor,labels,checked,pick)) return;
        android.widget.PopupMenu menu=new android.widget.PopupMenu(getContext(),anchor);   // 找不到可放的版面時才用（不應發生）
        for (int i=0;i<labels.size();i++) menu.getMenu().add(0,i,i,labels.get(i));
        menu.setOnMenuItemClickListener(m->{pick.accept(m.getItemId());return true;});
        menu.show();
    }

    GradientDrawable shape(int fill, int stroke, int radius) {
        GradientDrawable background = new GradientDrawable();
        background.setColor(fill);
        background.setCornerRadius(dp(radius));
        if (stroke != Color.TRANSPARENT) background.setStroke(dp(1),stroke);
        return background;
    }

    private LinearLayout horizontal() {
        LinearLayout layout = new LinearLayout(getContext());
        layout.setOrientation(HORIZONTAL);
        layout.setGravity(Gravity.CENTER_VERTICAL);
        return layout;
    }

    private TextView label(String text, int size, int color, boolean bold) {
        TextView view = new TextView(getContext());
        view.setText(TradeFinder.scrub(text));   // internal stat ids and [[pins]] are never shown
        view.setTextSize(size);
        view.setTextColor(color);
        if (bold) view.setTypeface(Typeface.DEFAULT,Typeface.BOLD);
        return view;
    }

    private Button action(String name, Runnable run) {
        Button button = new Button(getContext());
        button.setAllCaps(false);
        button.setText(TradeFinder.scrub(name));
        button.setTextSize(13);
        button.setTextColor(GOLD);
        button.setPadding(dp(8),0,dp(8),0);
        button.setMinWidth(0);
        button.setMinimumWidth(0);
        button.setMinHeight(0);
        button.setMinimumHeight(0);
        button.setBackground(shape(PANEL,LINE,7));
        button.setOnClickListener(view -> run.run());
        return button;
    }

    private void addRow(LinearLayout list, View row) {
        LayoutParams params = new LayoutParams(-1,-2);
        params.topMargin = dp(5);
        list.addView(row,params);
        if (list==content && list.getChildCount()==1) syncPanels();
    }

    private View entryRow(Poedb.Entry entry, Runnable open) {
        LinearLayout row = new LinearLayout(getContext());
        row.setOrientation(VERTICAL);
        row.setPadding(dp(10),dp(7),dp(9),dp(7));
        row.setMinimumHeight(dp(45));
        row.setBackground(shape(PANEL,LINE,8));
        row.addView(label(entry.name,15,INK,true));
        if (!entry.category.isEmpty()) row.addView(label(entry.category,12,MUTED,false));
        row.setFocusable(true);
        row.setOnClickListener(view -> open.run());
        return row;
    }

    private boolean searchInContent;

    /** Chronicle pages: the search box leaves the top bar (and 查／價 hide) and sits under the title. Every other page restores it. */
    private void searchIntoContent() {
        if (queryBox==null || searchInContent) return;
        if (queryBox.getParent()!=null) ((android.view.ViewGroup)queryBox.getParent()).removeView(queryBox);
        queryBox.setVisibility(VISIBLE);
        submitButton.setVisibility(GONE);
        priceButton.setVisibility(GONE);
        LayoutParams params=new LayoutParams(-1,dp(45));
        params.topMargin=dp(5);
        content.addView(queryBox,params);
        searchInContent=true;
    }

    private void searchBackToTop() {
        if (!searchInContent) return;
        searchInContent=false;
        if (queryBox.getParent()!=null) ((android.view.ViewGroup)queryBox.getParent()).removeView(queryBox);
        searchRow.addView(queryBox,maximizeButton!=null?1:0,new LayoutParams(0,dp(45),1));
        submitButton.setVisibility(VISIBLE);
        setPriceMode(priceMode);
    }

    private java.util.function.Consumer<Boolean> chromeHider;
    /** The host can hide its own header / launch buttons while a detail page (機體) uses the whole screen. */
    void setChromeHider(java.util.function.Consumer<Boolean> hider) {chromeHider=hider;}
    private void deepPage(boolean deep) {if (chromeHider!=null) chromeHider.accept(deep);}

    private void clear() {
        if (activeField!=null) endInput();   // 離開設定頁：交還鑰匙欄的鍵盤焦點
        showChrome(true);   // 天賦樹「放大」藏起來的上方列：換頁一律放回來
        deepPage(false);
        searchBackToTop();
        finderInput=false;
        if (chat!=null) {chat=null;chatList=null;}
        craftTargetSearch=null;
        query.setHint(searchHint());
        closeTradeWeb();
        closeRangeEditor();
        if (atlas!=null) {
            atlas=null;
            atlasMap=null;
            atlasActions=null;
            atlasCards=null;
            atlasSelection=null;
            atlasBack=null;
            query.setText("");
            query.setHint(searchHint());
        }
        content.removeAllViews();
        scroll.scrollTo(0,0);
        // Renderers replace the body in this UI pass. Do not briefly shrink the live overlay.
        post(this::syncPanels);
    }

    private void resetRequest() {
        ticket++;
        if (pending != null) pending.cancel(true);
        pending = null;
    }

    private void beginInput() {
        if (!editing) {
            editing = true;
            query.setFocusableInTouchMode(true);
            query.setFocusable(true);
            keyboard.enable(query);
            syncPanels();
            scheduleSuggestions();
        }
    }

    void endInput() {
        if (activeField!=null) {   // 浮窗設定頁的鑰匙／模型欄
            EditText field=activeField;
            activeField=null;
            keyboard.disable(field);
            field.clearFocus();
        }
        if (!editing) return;
        if (craftTargetSearch!=null) {
            craftTargetSearch=null;
            query.setHint(searchHint());
        }
        editing = false;
        removeCallbacks(updateSuggestions);
        suggestions.removeAllViews();
        keyboard.disable(query);
        query.clearFocus();
        query.setFocusableInTouchMode(false);
        query.setFocusable(false);
        syncPanels();
    }

    private void scheduleSuggestions() {
        removeCallbacks(updateSuggestions);
        if (priceMode || craftTargetSearch!=null) return;
        String text=query.getText().toString().trim();
        if (text.isEmpty() || isArticleLink(text)) {
            suggestions.removeAllViews();
            syncPanels();
            return;
        }
        postDelayed(updateSuggestions,120);
        if (text.length()>=2 && atlas==null && TopicCatalog.find(text)==null) {
            Poedb.refreshSuggestionCatalog(()->post(()->{if (editing && !disposed) renderSuggestions();}));
        }
    }

    private void renderSuggestions() {
        if (!editing || disposed) return;
        String term=query.getText().toString().trim();
        suggestions.removeAllViews();
        if (!term.isEmpty() && !isArticleLink(term)) {
            int limit=compact?3:6;
            if (atlas!=null) {
                List<AtlasData.Node> matches=atlas.find(term);
                for(int i=0;i<Math.min(limit,matches.size());i++) {
                    AtlasData.Node node=matches.get(i);
                    suggestion(node.name+"  ·  "+node.subtitle(),()->{
                        endInput();
                        query.setText(node.name);
                        focusAtlasNode(node,true);
                    });
                }
                if (!matches.isEmpty()) scroll.scrollTo(0,0);
                syncPanels();
                return;
            }
            TopicCatalog.Topic topic=tradeBox==null ? TopicCatalog.find(term) : null;
            if (topic!=null) {
                if (chronicleMode) suggestion(topic.title,()->{endInput();query.setText(topic.title);showChronicle(topic.id,this::openChronicle);});   // 編年史：直接開本地資料
                else suggestion(topic.title,()->fillQuery(term,topic.title));   // 主畫面／買裝：填進搜尋框，不自動跳去編年史
                scroll.scrollTo(0,0);
                syncPanels();
                return;
            }
            List<Poedb.Entry> personalOptions=personal.searchEntries();
            personalOptions.addAll(readEntries("recent"));
            personalOptions.addAll(readEntries("favorites"));
            List<Poedb.Entry> matches=Poedb.suggestions(term,personalOptions);
            for (int i=0;i<Math.min(limit,matches.size());i++) {
                Poedb.Entry item=matches.get(i);
                suggestion(item.name+(item.noteId==null?"":"  ·  自訂資料"),()->{
                    if (item.noteId!=null) {endInput();searchKeyword=term;openEntry(item,this::home);return;}
                    if (chronicleMode) {endInput();query.setText(item.name);searchKeyword=term;openEntry(item,this::openChronicle);return;}   // 編年史：直接開，不經過 AI
                    fillQuery(term,item.name);   // 填進搜尋框，可以繼續補打詞綴；不自動跳去編年史
                });
            }
            if (!matches.isEmpty()) scroll.scrollTo(0,0);
        }
        syncPanels();
    }

    /**
     * 點關鍵字建議：把正在打的那一段換成建議的名稱（「瓦免腐血的風暴」→「瓦免腐血的風暴籠罩」），游標放最後、鍵盤不收，
     * 可以繼續補打。
     */
    private void fillQuery(String typed,String name) {
        String text=query.getText().toString();
        String base=text.trim().equals(typed)?typed:text.trim();
        String filled=name;
        for (int k=Math.min(base.length(),name.length());k>=1;k--) {
            String tail=base.substring(base.length()-k);
            if (name.startsWith(tail) || name.contains(tail)) {filled=base.substring(0,base.length()-k)+name;break;}
        }
        query.setText(filled);
        query.setSelection(query.getText().length());
        query.requestFocus();
    }

    private void suggestion(String title,Runnable select) {
        TextView row=label(title,14,INK,false);
        row.setSingleLine(true);
        row.setEllipsize(TextUtils.TruncateAt.END);
        row.setGravity(Gravity.CENTER_VERTICAL|Gravity.START);
        row.setPadding(dp(9),0,dp(9),0);
        row.setBackground(shape(PANEL,LINE,7));
        row.setFocusable(true);
        row.setOnClickListener(view->select.run());
        LayoutParams params=new LayoutParams(-1,dp(40));
        params.topMargin=dp(3);
        suggestions.addView(row,params);
    }

    private String searchHint() {return compact?"輸入關鍵字或問題":"中英文關鍵字、問題或 PoEDB 連結";}

    /** Desk pet ✎: the search box with the keyboard up. */
    void startTyping() {beginInput();}

    /** Desk pet chat pill: same as typing the text into the search box and pressing search. */
    void submitTyped(String text) {
        beginInput();
        query.setText(text);
        query.setSelection(query.getText().length());
        submit();
    }

    /** Desk pet → 編年史: the chronicle directory (same as the home button). */
    /** 這一連串頁面是從「編年史」（或它的搜尋）開始的：只有這時候才記成編年史的「上次畫面」。 */
    private boolean chronicleTrail;

    /** 圈圈／首頁的「編年史」：回到上次看的條目或搜尋（App 重開也一樣）；上一頁回編年史首頁。 */
    void openChronicle() {
        endInput();
        chronicleMode=true;
        chronicleTrail=true;
        String last=preferences.getString("last_chronicle","");
        Runnable root=this::openChronicleHome;
        if (last.startsWith("find:") && last.length()>5) {find(last.substring(5));return;}
        if (last.startsWith("open:") && last.length()>5 && !last.equals("open:Items")) {open(last.substring(5),root);return;}
        openChronicleHome();
    }

    /** 編年史首頁（重新查詢的入口）。 */
    private void openChronicleHome() {
        endInput();
        chronicleMode=true;
        chronicleTrail=true;
        open("Items",this::home);
    }

    /**
     * 編年史模式（按「📖 編年史」或看編年史內容時）：打字、送出、點建議都只查 App 內的編年史資料，絕不呼叫買裝 AI。
     * 回主畫面、進買裝、設定、機體、查價就離開。
     */
    private boolean chronicleMode;

    // ---------------------------------------------------------------- 刷圖收益（FarmingSession）

    void openIncome() {income(this::home);}

    private static final java.text.DateFormat STAMP=java.text.DateFormat.getDateTimeInstance(java.text.DateFormat.SHORT,java.text.DateFormat.SHORT);

    /** 收益: stash snapshots drawn as a heart-rate style line. Each 「記錄倉庫」 is one stash valuation; income is the change between them. */
    private void income(Runnable back) {
        chronicleMode=false;
        endInput();
        resetRequest();
        cancelLookup();
        clear();
        backBar(back);
        Runnable self=()->income(back);
        addRow(content,label("收益",19,INK,true));
        addRow(content,label("開著倉庫頁按下面的鍵記一次；過一段時間再記一次，曲線就是資產變化。每次請用同一個倉庫頁（例如通貨頁），中間不要買賣，數字才準。",12,MUTED,false));
        Button record=action("📸  記錄倉庫",()->{
            if (stashAction!=null) stashAction.run();
            else Toast.makeText(getContext(),"倉庫估價要在浮窗裡用（需要「設定 → 截圖 AI 查價」的金鑰）。",Toast.LENGTH_LONG).show();
        });
        record.setTextSize(19);
        record.setMinHeight(dp(64));
        record.setMinimumHeight(dp(64));
        record.setBackground(shape(GOLD,LINE,12));
        record.setTextColor(BG);
        addRow(content,record);
        List<StashHistory.Snap> snaps=StashHistory.load(getContext());
        if (snaps.isEmpty()) {
            addRow(content,label("還沒有紀錄。打開倉庫頁，按上面的「記錄倉庫」。",14,INK,false));
        } else {
            StashHistory.Snap last=snaps.get(snaps.size()-1);
            double rate=last.chaosPerDivine;
            LinearLayout box=new LinearLayout(getContext());
            box.setOrientation(VERTICAL);
            box.setBackground(shape(PANEL,GOLD,10));
            box.setPadding(dp(10),dp(8),dp(10),dp(8));
            box.addView(label(String.format(java.util.Locale.ROOT,"現在 %,.0f C",last.chaos)+(rate>1?String.format(java.util.Locale.ROOT,"（≈ %.1f D）",last.chaos/rate):""),20,GOLD,true));
            double delta=StashHistory.lastDelta(snaps), hourly=StashHistory.perHour(snaps);
            if (!Double.isNaN(delta)) box.addView(label(String.format(java.util.Locale.ROOT,"較上次 %+,.0f C",delta),15,delta>=0?0xFF6FCF97:0xFFEB5757,true));
            box.addView(label(Double.isNaN(hourly)?"每小時：至少要兩筆、相隔 5 分鐘以上才算":String.format(java.util.Locale.ROOT,"平均 %+,.0f C／小時",hourly)
                +(rate>1?String.format(java.util.Locale.ROOT,"（≈ %+.2f D／小時）",hourly/rate):""),14,INK,false));
            addRow(content,box);
            EcgView ecg=new EcgView(getContext(),snaps);
            addRow(content,ecg);
            addRow(content,label("每個點是一次「記錄倉庫」；綠＝上升，紅＝下降。",11,MUTED,false));
            addRow(content,label("紀錄（最近 20 筆）",14,GOLD,true));
            for (int i=snaps.size()-1;i>=0 && i>=snaps.size()-20;i--) {
                StashHistory.Snap e=snaps.get(i);
                String change=i==0?"":String.format(java.util.Locale.ROOT,"　%+,.0f",e.chaos-snaps.get(i-1).chaos);
                addRow(content,label(STAMP.format(new java.util.Date(e.atMs))+"　"+String.format(java.util.Locale.ROOT,"%,.0f C",e.chaos)+change,13,INK,false));
            }
            addRow(content,action("清除紀錄",()->{StashHistory.clear(getContext());self.run();}));
        }
    }

    /** Heart-rate style line of the stash snapshots: grid, glow line, green when rising and red when falling. */
    private static final class EcgView extends View {
        private final List<StashHistory.Snap> snaps;
        private final android.graphics.Paint grid=new android.graphics.Paint(), glow=new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG),
            line=new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG), dot=new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG),
            text=new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
        EcgView(Context context,List<StashHistory.Snap> snaps) {
            super(context);
            this.snaps=snaps;
            float d=context.getResources().getDisplayMetrics().density;
            setMinimumHeight(Math.round(170*d));
            grid.setColor(0x33B76C44);grid.setStrokeWidth(Math.max(1f,d*0.7f));
            glow.setStyle(android.graphics.Paint.Style.STROKE);glow.setStrokeWidth(d*6f);glow.setStrokeCap(android.graphics.Paint.Cap.ROUND);glow.setStrokeJoin(android.graphics.Paint.Join.ROUND);
            line.setStyle(android.graphics.Paint.Style.STROKE);line.setStrokeWidth(d*2.2f);line.setStrokeCap(android.graphics.Paint.Cap.ROUND);line.setStrokeJoin(android.graphics.Paint.Join.ROUND);
            text.setColor(MUTED);text.setTextSize(d*10f);
        }
        @Override protected void onMeasure(int w,int h) {setMeasuredDimension(View.getDefaultSize(0,w),Math.max(getSuggestedMinimumHeight(),View.getDefaultSize(0,h)));}
        @Override protected void onDraw(android.graphics.Canvas c) {
            float w=getWidth(),h=getHeight(),d=getResources().getDisplayMetrics().density,left=d*6,right=w-d*6,top=d*14,bottom=h-d*16;
            for (int i=0;i<=4;i++) {float y=top+(bottom-top)*i/4f;c.drawLine(left,y,right,y,grid);}
            for (int i=0;i<=8;i++) {float x=left+(right-left)*i/8f;c.drawLine(x,top,x,bottom,grid);}
            if (snaps.isEmpty()) return;
            double min=Double.MAX_VALUE,max=-Double.MAX_VALUE;
            for (StashHistory.Snap s:snaps) {min=Math.min(min,s.chaos);max=Math.max(max,s.chaos);}
            double pad=Math.max((max-min)*0.15,Math.max(1,max*0.01));
            min-=pad;max+=pad;
            long t0=snaps.get(0).atMs,t1=snaps.get(snaps.size()-1).atMs;
            float[] xs=new float[snaps.size()],ys=new float[snaps.size()];
            for (int i=0;i<snaps.size();i++) {
                xs[i]=t1==t0?(left+right)/2f:left+(float)((snaps.get(i).atMs-t0)/(double)(t1-t0))*(right-left);
                ys[i]=(float)(bottom-(bottom-top)*(snaps.get(i).chaos-min)/(max-min));
            }
            for (int i=1;i<snaps.size();i++) {
                boolean up=snaps.get(i).chaos>=snaps.get(i-1).chaos;
                int color=up?0xFF6FCF97:0xFFEB5757;
                glow.setColor((color&0x00FFFFFF)|0x33000000);
                line.setColor(color);
                c.drawLine(xs[i-1],ys[i-1],xs[i],ys[i],glow);
                c.drawLine(xs[i-1],ys[i-1],xs[i],ys[i],line);
            }
            for (int i=0;i<snaps.size();i++) {
                dot.setColor(i==snaps.size()-1?GOLD:0xFFE8D4BF);
                c.drawCircle(xs[i],ys[i],d*(i==snaps.size()-1?4.5f:2.5f),dot);
            }
            c.drawText(String.format(java.util.Locale.ROOT,"%,.0f C",max),left,top-d*3,text);
            c.drawText(String.format(java.util.Locale.ROOT,"%,.0f C",min),left,h-d*3,text);
        }
    }

    private static final class SparkView extends View {
        private final double[] values;
        private final android.graphics.Paint line=new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG),
            base=new android.graphics.Paint();
        SparkView(Context context,double[] values) {
            super(context);
            this.values=values;
            line.setColor(GOLD);line.setStyle(android.graphics.Paint.Style.STROKE);line.setStrokeWidth(4f);
            base.setColor(LINE);
        }
        @Override protected void onDraw(android.graphics.Canvas c) {
            float w=getWidth(),h=getHeight();
            c.drawRect(0,h-2,w,h,base);
            double max=0;
            for (double v:values) if (!Double.isNaN(v)) max=Math.max(max,v);
            if (max<=0) return;
            android.graphics.Path path=new android.graphics.Path();
            boolean open=false;
            for (int i=0;i<values.length;i++) {
                if (Double.isNaN(values[i])) {open=false;continue;}
                float x=values.length==1?0:i*(w/(values.length-1)), y=(float)(h-6-(h-12)*values[i]/max);
                if (!open) {path.moveTo(x,y);open=true;} else path.lineTo(x,y);
            }
            c.drawPath(path,line);
        }
    }

    /** 幫我找: the search box with 「幫我找 」 typed and the keyboard up. */
    /** 買裝 (app home): the box is 「幫我找：」 only; what is typed is the sentence, sent straight to the trade site. */
    private boolean finderInput;

    /** 最後一次買裝（文字＋辨識結果）：關掉、縮小或切到別頁再回來「買裝」時原樣顯示，直到按查詢送出新的文字。 */
    private static String lastBuySentence;
    private static TradeFinder.Plan lastBuyPlan;

    /** 圈圈的「幫我買」：直接打開幫我買主浮窗（回到上次查的頁面；沒有才是輸入畫面）。 */
    void openBuy() {
        endInput();
        resetRequest();
        cancelLookup();
        if (priceMode) setPriceMode(false);
        startFinder();
    }

    void startFinder() {
        chronicleMode=false;
        finderBack=null;
        if (lastBuySentence==null) lastBuySentence=preferences.getString("last_buy_sentence",null);   // App 重開：至少把文字放回去
        if (lastBuySentence!=null && lastBuyPlan!=null) {
            String sentence=lastBuySentence;
            showGeminiPlan(sentence,lastBuyPlan);
            query.setText(sentence);
            query.setSelection(query.getText().length());
            return;
        }
        if (lastBuySentence!=null && restoreBuy(lastBuySentence)) return;
        startFinderInput();
    }

    /** 買裝的輸入狀態（上次的文字放回去，改字後按查詢就是新的一筆）。 */
    private void startFinderInput() {
        home();
        finderInput=true;
        query.setText(lastBuySentence==null?"":lastBuySentence);
        query.setSelection(query.getText().length());
        query.setHint("幫我找：混抗30 生命70 戒指");
        beginInput();
    }

    /** 剛解析好、還沒顯示的那一筆：{句子, AI 回覆（本地秒查是 null）, 接力的 AI 名稱}。顯示時一起存進手機。 */
    private static volatile String[] pendingBuy;

    private void rememberBuy(String sentence,TradeFinder.Plan plan) {
        lastBuySentence=sentence;
        lastBuyPlan=plan;
        SharedPreferences.Editor edit=preferences.edit().putString("last_buy_sentence",sentence);
        String[] fresh=pendingBuy;
        if (fresh!=null && fresh[0].equals(sentence)) {   // 只記 AI 原本的解析；之後在畫面上的更正不會改到這份
            pendingBuy=null;
            edit.putString("last_buy_reply_for",sentence)
                .putString("last_buy_reply",fresh[1]==null?"":fresh[1])
                .putBoolean("last_buy_instant",fresh[1]==null)
                .putString("last_buy_by",fresh[2]==null?"":fresh[2]);
        }
        edit.apply();
    }

    /** App 重開後回到上次買裝的條件頁：用存下的 AI 回覆重建（同一套解析，不再問 AI）；不行就只放回文字。 */
    private boolean restoreBuy(String sentence) {
        if (!sentence.equals(preferences.getString("last_buy_reply_for",null))) return false;
        boolean instant=preferences.getBoolean("last_buy_instant",false);
        String reply=preferences.getString("last_buy_reply",""), by=preferences.getString("last_buy_by","");
        if (!instant && reply.isEmpty()) return false;
        resetRequest();
        clear();
        backBar(this::home);
        addRow(content,label("讀取上次的買裝條件…",15,MUTED,false));
        int current=ticket;
        Context context=getContext().getApplicationContext();
        pending=io.submit(()->{
            TradeFinder.Plan plan=null;
            try {
                List<SearchMemory.Rule> rules=BuyRules.current().withShared(memoryRules(context));
                OfficialTerms terms=OfficialTerms.get(context);
                GeminiSearch.Reading reading=instant?GeminiSearch.local(sentence,rules,terms):GeminiSearch.read(sentence,reply);
                if (reading!=null) {
                    if (!instant) {GeminiSearch.applyMemory(reading,rules);GeminiSearch.applyBuiltIns(reading);}
                    plan=GeminiSearch.toPlan(reading,terms);
                    plan.instant=instant;
                    if (!by.isEmpty()) plan.answeredBy=by;
                }
            } catch (Exception broken) {plan=null;}
            TradeFinder.Plan shown=plan;
            post(()->{
                if (disposed || current!=ticket) return;
                if (shown==null) {startFinderInput();return;}
                showGeminiPlan(sentence,shown);
                query.setText(sentence);
                query.setSelection(query.getText().length());
            });
        });
        return true;
    }

    private static volatile TradeFinder.Items finderItems;

    private TradeFinder.Items finderItems() throws java.io.IOException {
        if (finderItems==null) {
            synchronized (ReaderView.class) {
                if (finderItems==null) finderItems=TradeFinder.Items.load(getContext().getAssets().open("appraiser/data/poe1/cmn-Hant/items.ndjson"));
            }
        }
        return finderItems;
    }

    /** Where 「上一頁」 goes from 幫我找: home, or the chat it was started from. */
    private Runnable finderBack;

    private Runnable finderBack() {return finderBack!=null?finderBack:this::home;}

    /** 「幫我找 …」: understand the sentence offline, then price check or open the trade search. */
    private void finder(String sentence) {finder(sentence,true);}

    /** Desk pet → 買裝: the sentence typed above her head. Understood completely → straight to the trade search. */
    void finderAuto(String sentence) {
        finderBack=null;
        endInput();
        finder(sentence.trim(),true);
    }

    private boolean autoSearchReady(TradeFinder.Plan plan) {
        return plan.understood() && plan.leftover.isEmpty() && plan.question==null && !plan.uncertain
            && TradeFinder.conflict(plan)==null && !plan.unsupportedQualifier;
    }

    /**
     * 買裝：句子＋永久記憶 → Google Gemini → 台服官方名稱 → 對照官方字庫表 → 條件頁（可更正）→ 開啟官方市集。
     * 每次都重新解析：不讀上一筆的條件，輸入框的文字也不會被清掉。
     */
    private void finder(String sentence,boolean auto) {
        chronicleMode=false;
        resetRequest();
        cancelLookup();
        clear();
        keepFinderInput();
        backBar(finderBack());
        addRow(content,label("幫我找",19,INK,true));
        addRow(content,label("「"+sentence+"」",14,MUTED,false));
        String provider=BuyAi.provider(getContext());
        String providerName=BuyAi.label(provider);
        TextView status=label("解析中…",14,MUTED,false);
        addRow(content,status);
        int current=ticket;
        Context context=getContext();
        pending=io.submit(()->{
            try {
                BuildShopping.Match build=null;
                try {
                    BuildShopping shopping=buildShopping();
                    build=shopping==null?null:shopping.match(sentence);
                } catch (RuntimeException bad) {build=null;}
                if (build!=null) {   // 流派購裝（正火頭…）的本機方案照舊
                    BuildShopping.Match found=build;
                    post(()->{if (!disposed && current==ticket) showBuildOptions(sentence,found);});
                    return;
                }
                List<SearchMemory.Rule> rules=BuyRules.current().withShared(memoryRules(context));   // 個人記憶優先，再加上倉庫同步的共用寫法
                OfficialTerms terms=OfficialTerms.get(context);
                GeminiSearch.Reading instant=GeminiSearch.local(sentence,rules,terms);
                if (instant!=null) {   // 整句都是記住的寫法／官方名稱：本地秒查，不連網
                    TradeFinder.Plan plan=GeminiSearch.toPlan(instant,terms);
                    plan.instant=true;
                    pendingBuy=new String[]{sentence,null,null};
                    post(()->{if (!disposed && current==ticket) showGeminiPlan(sentence,plan);});
                    return;
                }
                if (!BuyAi.anyConfigured(context)) {
                    post(()->{
                        if (disposed || current!=ticket) return;
                        status.setText("買裝目前用 "+providerName+" 讀句子，但還沒有鑰匙。請先到「設定 → AI 設定」貼上 "+providerName+" 的 API 鑰匙（Gemini 有免費版）。");
                        status.setTextColor(GOLD);
                        addRow(content,action("前往 AI 設定",this::openAiSettings));
                    });
                    return;
                }
                post(()->{if (!disposed && current==ticket) status.setText(providerName+" 解析中…（最多等 8 秒，沒回應會自動重試一次）");});
                String[] answer=BuyAi.askChain(context,sentence,rules,learnedWords(),p->{
                    if (!p.equals(provider)) post(()->{if (!disposed && current==ticket) status.setText("改由 "+BuyAi.label(p)+" 接力解析中…（"+providerName+" 沒成功或沒有鑰匙）");});
                });
                String reply=answer[1];
                GeminiSearch.Reading reading=GeminiSearch.read(sentence,reply);
                GeminiSearch.applyMemory(reading,rules);
                GeminiSearch.applyBuiltIns(reading);
                TradeFinder.Plan plan=GeminiSearch.toPlan(reading,terms);
                if (!answer[0].equals(provider)) plan.answeredBy=BuyAi.label(answer[0]);
                pendingBuy=new String[]{sentence,reply,plan.answeredBy};
                post(()->{if (!disposed && current==ticket) showGeminiPlan(sentence,plan);});
            } catch (Exception error) {
                String why=error.getMessage()==null?error.getClass().getSimpleName():error.getMessage();
                Diagnostics.record(context,DiagnosticLog.Category.AI,false,0,DiagnosticLog.Code.INVALID_DATA,0);
                post(()->{if (!disposed && current==ticket) failure("買裝解析失敗："+why,()->finder(sentence),this::home);});
            }
        });
    }

    /** 留在買裝模式：上方輸入框的文字保留，改字後再按一次就是一筆全新的查詢。 */
    private void keepFinderInput() {
        finderInput=true;
        query.setHint("幫我找：瓦免腐血的風暴壟罩");
    }

    private void openAiSettings() {
        if (inOverlay()) {Runnable back=finderBack();openSettings(()->{finderBack=null;back.run();});return;}
        getContext().startActivity(new Intent(getContext(),AiSettingsActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
    }

    /** 懸浮視窗（不是完整 App 的畫面）。 */
    private boolean inOverlay() {return !(getContext() instanceof android.app.Activity);}

    /** 正在打字的設定欄位（浮窗裡的鑰匙／模型欄）：收鍵盤時一起交還焦點。 */
    private EditText activeField;

    /** 「⚙️ 設定」：浮窗裡直接顯示設定（不開完整 App 蓋住遊戲）；完整 App 照舊開設定頁。 */
    void openSettings() {openSettings(this::home);}

    private void openSettings(Runnable back) {
        if (!inOverlay()) {
            getContext().startActivity(new Intent(getContext(),SettingsHubActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            return;
        }
        endInput();
        resetRequest();
        cancelLookup();
        clear();
        chronicleMode=false;
        backBar(back);
        addRow(content,label("設定",19,INK,true));
        AiSettingsPanel panel=new AiSettingsPanel(getContext(),new AiSettingsPanel.Host() {
            public void focus(EditText field) {
                if (editing) endInput();
                if (activeField==field) return;
                activeField=field;
                field.setFocusableInTouchMode(true);
                field.setFocusable(true);
                keyboard.enable(field);
            }
            public void paste(java.util.function.Consumer<String> got) {readClipboard(got);}
            public void openUrl(String url) {
                getContext().startActivity(new Intent(Intent.ACTION_VIEW,android.net.Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            }
        });
        addRow(content,panel);

        addRow(content,label("交易伺服器",19,GOLD,true));
        String[] realms={"tw","intl"};
        InlineMenu.Choice server=new InlineMenu.Choice(getContext(),java.util.Arrays.asList("台服","國際服"),realm().equals("tw")?0:1);
        server.setTextColor(INK);
        server.setBackground(shape(PANEL,GOLD,8));
        server.onPick(i->CaptureOptions.prefs(getContext()).edit().putString("realm",realms[i]).apply());
        addRow(content,server);

        addRow(content,label("版本與更新",19,GOLD,true));
        addRow(content,label("目前版本："+appVersion()+"\n"+RemoteRules.status(getContext())+"\n"+TradeStatsSync.status(getContext()),13,MUTED,false));
        TextView updateState=label("",13,GOLD,false);
        addRow(content,action("檢查更新",()->{
            updateState.setText("檢查中…");
            new Thread(()->{
                String text;
                try {
                    UpdateCheck.Release found=UpdateCheck.newest(UpdateCheck.releases(),appVersion());
                    text=found==null?"已經是最新版 ✓":"有新版 "+found.versionText()+"：按下面「其他設定」→「版本與更新」下載安裝（安裝時系統會跳確認）。";
                } catch (Exception error) {text="檢查失敗："+(error.getMessage()==null?error.getClass().getSimpleName():error.getMessage());}
                String shown=text;
                post(()->updateState.setText(shown));
            },"update-check").start();
        }));
        addRow(content,updateState);

        addRow(content,label("其他設定（會開啟完整 App）",19,GOLD,true));
        Object[][] others={{"📘 新手教學",TutorialActivity.class},{"💬 桌寵聊天人格",ClaudeSettingsActivity.class},
            {"🐾 桌寵設定",PetSettingsActivity.class},{"🩺 診斷中心",DiagnosticsActivity.class},{"⬆️ 版本與更新（下載安裝）",VersionActivity.class}};
        for (Object[] o:others) {
            Class<?> target=(Class<?>)o[1];
            addRow(content,action((String)o[0],()->getContext().startActivity(new Intent(getContext(),target).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))));
        }
    }

    private String appVersion() {
        try {return getContext().getPackageManager().getPackageInfo(getContext().getPackageName(),0).versionName;}
        catch (Exception error) {return "0.0.0";}
    }

    private static List<SearchMemory.Rule> memoryRules(Context context) {
        SearchMemory memory=new SearchMemory(context);
        try {return memory.all();} finally {memory.close();}
    }

    /** 以前在教詞頁教過的詞（寫法 → 意思），給 Gemini 當參考。 */
    private static List<String[]> learnedWords() {
        List<String[]> out=new ArrayList<>();
        for (LearnedTerms.Term t:LearnedTerms.all().values()) {
            if (LearnedTerms.OFF.equals(t.kind) || "ignore".equals(t.kind)) continue;
            out.add(new String[]{t.text,t.label});
        }
        return out;
    }

    /** 買裝結果：辨識出的物品與詞綴（每條旁邊有「更正」），下面是「開啟市集」。 */
    private void showGeminiPlan(String sentence,TradeFinder.Plan plan) {
        clear();
        chronicleTrail=false;
        keepFinderInput();
        rememberBuy(sentence,plan);
        Runnable self=()->showGeminiPlan(sentence,plan);
        backBar(finderBack());
        addRow(content,label("幫我找",19,INK,true));
        addRow(content,label("「"+sentence+"」 · Gemini 解析",14,MUTED,false));
        String forRealm=plan.realm==null?realm():plan.realm;
        // 台服／國際服切換：只換要開哪一邊的交易網，條件與手填的數字都留著，不重新問 AI
        LinearLayout realms=horizontal();
        realms.addView(label("伺服器：",13,MUTED,false),new LayoutParams(-2,-2));
        for (String[] r:new String[][]{{"tw","台服"},{"intl","國際服"}}) {
            boolean on=r[0].equals(forRealm);
            Button b=action((on?"● ":"○ ")+r[1],()->{
                if (r[0].equals(plan.realm==null?realm():plan.realm)) return;
                endInput();
                plan.realm=r[0];
                CaptureOptions.prefs(getContext()).edit().putString("realm",r[0]).apply();
                self.run();
            });
            b.setTextSize(13);
            if (on) {b.setBackground(shape(GOLD,LINE,7));b.setTextColor(BG);b.setTypeface(Typeface.DEFAULT,Typeface.BOLD);}
            LayoutParams size=new LayoutParams(0,dp(38),1);
            size.setMarginStart(dp(4));
            realms.addView(b,size);
        }
        addRow(content,realms);
        LinearLayout box=new LinearLayout(getContext());
        box.setOrientation(VERTICAL);
        box.setBackground(shape(PANEL,LINE,9));
        box.setPadding(dp(9),dp(5),dp(9),dp(8));
        box.addView(label("辨識出的裝備與詞綴條件（"+("intl".equals(forRealm)?"國際服":"台服")+"）；有 N 的詞綴可直接填數值，留空＝不限",13,MUTED,false));
        if (plan.official!=null) {
            box.addView(geminiRow("物品："+plan.official.describe(),geminiNote(plan.itemSource,plan.itemApproximate,plan.itemFromMemory),
                ()->correctGemini(sentence,plan,null,true,"","explicit"),()->{GeminiSearch.clearItem(plan);self.run();}));
        } else if (plan.categoryLabel!=null) {
            box.addView(geminiRow("種類："+plan.categoryLabel,"",null,()->{plan.category=null;plan.categoryLabel=null;self.run();}));
        }
        for (TradeFinder.Condition c:new ArrayList<>(plan.conditions)) box.addView(geminiConditionRow(sentence,plan,c,self));
        if (plan.links!=null && plan.links<6) box.addView(geminiRow(plan.links+" 連以上","",null,()->{plan.links=null;self.run();}));
        box.addView(buyOptions(plan,self));
        if (plan.priceMax!=null) box.addView(geminiRow("預算：最多 "+GeminiSearch.number(plan.priceMax)+" "+GeminiSearch.currencyLabel(plan.priceCurrency),"",null,
            ()->{plan.priceMax=null;plan.priceCurrency=null;self.run();}));
        if (!plan.understood() && plan.priceMax==null)
            box.addView(label("沒有辨識出條件。可以換個說法再查，或用下面的「＋」自己加。",14,GOLD,false));
        LinearLayout add=horizontal();
        if (plan.official==null) add.addView(action("＋ 物品",()->correctGemini(sentence,plan,null,true,"","explicit")),new LayoutParams(0,dp(38),1));
        add.addView(action("＋ 詞綴",()->correctGemini(sentence,plan,null,false,"","explicit")),new LayoutParams(0,dp(38),1));
        LayoutParams addParams=new LayoutParams(-1,-2);
        addParams.topMargin=dp(6);
        box.addView(add,addParams);
        addRow(content,box);

        String clash=TradeFinder.conflict(plan);
        if (clash!=null) {addRow(content,label(clash,15,GOLD,true));return;}
        if (plan.understood() || plan.priceMax!=null) {
            Button go=action("開啟市集（"+("intl".equals(forRealm)?"國際服":"台服")+"）",()->runFinderSearch(sentence,plan,forRealm,self));
            go.setBackground(shape(GOLD,LINE,7));
            go.setTextColor(BG);
            go.setTextSize(15);
            go.setMinHeight(dp(44));
            go.setMinimumHeight(dp(44));
            addRow(content,go);
            String text=plan.priceOnly()?TradeFinder.priceText(plan):null;
            if (text!=null) addRow(content,action("查價（交易站＋poe.ninja）",()->{
                switchRealmIfNeeded(forRealm);
                priceBack=self;
                showItemText(new ItemText.Entry(text,"幫我找 · "+sentence,true));
            }));
        }
        addRow(content,action("📖 改到編年史查「"+sentence+"」",()->{endInput();find(sentence);}));   // 只有按這顆才開編年史
        if (plan.answeredBy!=null) addRow(content,label("🔁 "+BuyAi.label(BuyAi.provider(getContext()))+" 這次沒成功，改由 "+plan.answeredBy+" 接力解析（付費 API 會依用量計費）。",12,GOLD,false));
        if (plan.instant) addRow(content,label("⚡ 本地秒查：整句都是記住的寫法或官方名稱，這次沒有連網問 Gemini。",12,GOLD,false));
        addRow(content,label("每次查詢都重新解析，不沿用上一筆。名稱不對就按「更正」，選好後會永久記住；記住的寫法在「設定 → AI 設定」可查看或刪除。",12,MUTED,false));
    }

    /**
     * 條件方框裡的常用選項：稀有度、汙染狀態（浮窗內展開的下拉選單）、6 連勾選。
     * 改這三項不重新問 AI，直接帶進台服／國際服的交易站搜尋。
     */
    private View buyOptions(TradeFinder.Plan plan,Runnable refresh) {
        LinearLayout row=horizontal();
        row.setPadding(0,dp(4),0,dp(2));
        if (plan.unique==null) {
            List<String> labels=new ArrayList<>();
            int checked=0;
            for (int i=0;i<TradeFinder.RARITY_CHOICES.length;i++) {
                String[] c=TradeFinder.RARITY_CHOICES[i];
                labels.add(c[1]);
                if (java.util.Objects.equals(c[0],plan.rarity)) checked=i;
            }
            int now=checked;
            Button rarity=action("稀有度："+labels.get(now)+" ▼",()->{});
            rarity.setTextSize(12);
            rarity.setOnClickListener(v->{endInput();dropdown(v,labels,now,i->{
                if (i<0 || i>=labels.size()) return;
                TradeFinder.setRarity(plan,TradeFinder.RARITY_CHOICES[i][0]);
                refresh.run();
            });});
            row.addView(rarity,new LayoutParams(0,dp(38),1));
        }
        List<String> states=java.util.Arrays.asList("不限","未汙染","已汙染");
        int state=TradeFinder.corruptedChoice(plan);
        Button corrupted=action("汙染："+states.get(state)+" ▼",()->{});
        corrupted.setTextSize(12);
        corrupted.setOnClickListener(v->{endInput();dropdown(v,states,state,i->{
            if (i<0 || i>2) return;
            TradeFinder.setCorrupted(plan,i);
            refresh.run();
        });});
        LayoutParams middle=new LayoutParams(0,dp(38),1);
        middle.setMarginStart(dp(4));
        row.addView(corrupted,middle);
        boolean six=plan.links!=null && plan.links>=6;
        android.widget.CheckBox links=toggle("6 連",six,v->{
            plan.links=v?Integer.valueOf(6):null;
            refresh.run();
        });
        LayoutParams end=new LayoutParams(-2,dp(38));
        end.setMarginStart(dp(4));
        row.addView(links,end);
        return row;
    }

    private static String geminiNote(String source,boolean approximate,boolean memory) {
        StringBuilder b=new StringBuilder();
        if (source!=null && !source.isEmpty()) b.append("原文：").append(source);
        if (memory) b.append(b.length()>0?"　":"").append("✓ 套用記憶");
        if (approximate) b.append(b.length()>0?"　":"").append("⚠ 字庫表沒有完全一樣的，這是最接近的，請確認或按更正");
        return b.toString();
    }

    /** 一列結果：文字＋（顯眼的金色「更正」）＋✕。 */
    private View geminiRow(String main,String note,Runnable fix,Runnable remove) {
        LinearLayout row=horizontal();
        LinearLayout texts=new LinearLayout(getContext());
        texts.setOrientation(VERTICAL);
        texts.addView(label(main,14,INK,false));
        if (!note.isEmpty()) texts.addView(label(note,11,note.contains("⚠")?GOLD:MUTED,false));
        row.addView(texts,new LayoutParams(0,LayoutParams.WRAP_CONTENT,1));
        if (fix!=null) row.addView(fixButton(fix),new LayoutParams(dp(54),dp(36)));
        row.addView(action("✕",remove),new LayoutParams(dp(40),dp(36)));
        row.setPadding(0,dp(3),0,dp(3));
        return row;
    }

    private Button fixButton(Runnable fix) {
        Button b=action("更正",fix);
        b.setBackground(shape(GOLD,LINE,7));
        b.setTextColor(BG);
        b.setTypeface(Typeface.DEFAULT,Typeface.BOLD);
        return b;
    }

    /** 詞綴列：原本的 −／＋ 微調，再加「更正」與 ✕。 */
    private View geminiConditionRow(String sentence,TradeFinder.Plan plan,TradeFinder.Condition c,Runnable refresh) {
        LinearLayout row=horizontal();
        LinearLayout texts=new LinearLayout(getContext());
        texts.setOrientation(VERTICAL);
        texts.addView(label(GeminiSearch.typeLabel(c.statType)+"："+c.describe(),14,INK,false));
        String note=geminiNote(c.source,c.approximate,c.fromMemory);
        if (!note.isEmpty()) texts.addView(label(note,11,note.contains("⚠")?GOLD:MUTED,false));
        row.addView(texts,new LayoutParams(0,LayoutParams.WRAP_CONTENT,1));
        if (TradeFinder.numeric(c)) {
            // 帶數字（N）的詞綴：直接打下限／上限（留空＝不限數值；兩格填一樣＝指定值）。打字時不重畫，焦點不會跑掉。
            TextView shown=(TextView)texts.getChildAt(0);
            LinearLayout numbers=horizontal();
            numbers.addView(label("數值",11,MUTED,false),new LayoutParams(-2,-2));
            numbers.addView(numberField(c.min,"下限",v->{c.min=v;shown.setText(GeminiSearch.typeLabel(c.statType)+"："+c.describe());}),new LayoutParams(dp(62),dp(36)));
            numbers.addView(label("～",13,MUTED,false),new LayoutParams(-2,-2));
            numbers.addView(numberField(c.max,"上限",v->{c.max=v;shown.setText(GeminiSearch.typeLabel(c.statType)+"："+c.describe());}),new LayoutParams(dp(62),dp(36)));
            for (int i=0;i<numbers.getChildCount();i++) ((LayoutParams)numbers.getChildAt(i).getLayoutParams()).gravity=Gravity.CENTER_VERTICAL;
            texts.addView(numbers);
        } else if (c.min!=null) {
            int step=c.min<10?1:c.min<100?5:10;
            row.addView(action("−",()->{c.min=Math.max(0,c.min-step);refresh.run();}),new LayoutParams(dp(36),dp(36)));
            row.addView(action("＋",()->{c.min=c.min+step;refresh.run();}),new LayoutParams(dp(36),dp(36)));
        }
        row.addView(fixButton(()->correctGemini(sentence,plan,c,false,"",c.statType)),new LayoutParams(dp(54),dp(36)));
        row.addView(action("✕",()->{plan.conditions.remove(c);refresh.run();}),new LayoutParams(dp(40),dp(36)));
        row.setPadding(0,dp(3),0,dp(3));
        return row;
    }

    /** 浮窗裡可以打數字的小格子（點了才開鍵盤；按完成或回上一頁收鍵盤）。 */
    private EditText numberField(Integer value,String hint,java.util.function.Consumer<Integer> set) {
        EditText f=new EditText(getContext());
        f.setTextColor(INK);
        f.setHintTextColor(MUTED);
        f.setHint(hint);
        f.setTextSize(13);
        f.setSingleLine(true);
        f.setGravity(Gravity.CENTER);
        f.setInputType(InputType.TYPE_CLASS_NUMBER|InputType.TYPE_NUMBER_FLAG_SIGNED);
        f.setImeOptions(EditorInfo.IME_ACTION_DONE|EditorInfo.IME_FLAG_NO_EXTRACT_UI);
        f.setFilters(new InputFilter[]{new InputFilter.LengthFilter(6)});
        f.setPadding(dp(4),0,dp(4),0);
        f.setBackground(shape(PANEL,LINE,7));
        f.setText(value==null?"":String.valueOf(value));
        f.setFocusable(false);
        f.setFocusableInTouchMode(false);
        f.setOnTouchListener((v,e)->{
            if (e.getAction()==android.view.MotionEvent.ACTION_UP) focusField(f);
            return false;
        });
        f.setOnEditorActionListener((v,action,event)->{endInput();return true;});
        f.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence text,int start,int count,int after) {}
            public void onTextChanged(CharSequence text,int start,int before,int count) {}
            public void afterTextChanged(Editable text) {set.accept(TradeFinder.parseBound(text.toString()));}
        });
        return f;
    }

    /**
     * 頁面內專屬的打字搜尋框（更正詞綴／＋詞綴／更正物品／教詞頁）：和最上方的主搜尋框完全分開——
     * 點了才開鍵盤；邊打字邊篩選（停 0.35 秒）、按鍵盤的搜尋或「搜尋」鈕立刻搜；× 清空。
     * 只會呼叫 search 重畫下面的清單，不會改主搜尋框的字，也不會送出主查詢。
     */
    private EditText pageSearch(String initial,String hint,java.util.function.Consumer<String> search) {
        LinearLayout box=horizontal();
        box.setBackground(shape(PANEL,GOLD,8));
        box.setGravity(Gravity.CENTER_VERTICAL);
        EditText f=new EditText(getContext());
        f.setSingleLine(true);
        f.setTextSize(15);
        f.setTextColor(INK);
        f.setHintTextColor(MUTED);
        f.setHint(hint);
        f.setInputType(InputType.TYPE_CLASS_TEXT);
        f.setImeOptions(EditorInfo.IME_ACTION_SEARCH|EditorInfo.IME_FLAG_NO_EXTRACT_UI);
        f.setFilters(new InputFilter[]{new InputFilter.LengthFilter(80)});
        f.setPadding(dp(9),0,dp(2),0);
        f.setBackgroundColor(Color.TRANSPARENT);
        f.setText(initial==null?"":initial);
        f.setFocusable(false);
        f.setFocusableInTouchMode(false);
        f.setOnTouchListener((v,e)->{
            if (e.getAction()==android.view.MotionEvent.ACTION_UP) focusField(f);
            return false;
        });
        Runnable[] pending={null};
        Runnable now=()->{
            if (pending[0]!=null) removeCallbacks(pending[0]);
            pending[0]=null;
            if (f.isAttachedToWindow()) search.accept(f.getText().toString());
        };
        f.setOnEditorActionListener((v,action,event)->{
            if (action!=EditorInfo.IME_ACTION_SEARCH && action!=EditorInfo.IME_ACTION_DONE && event==null) return false;
            now.run();
            endInput();   // 收鍵盤（只收這一格的；主搜尋框不受影響）
            return true;
        });
        Button clearText=overlayControl("×","清除搜尋文字",()->f.setText(""));
        clearText.setVisibility(f.length()==0?GONE:VISIBLE);
        f.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence text,int start,int count,int after) {}
            public void onTextChanged(CharSequence text,int start,int before,int count) {}
            public void afterTextChanged(Editable text) {
                clearText.setVisibility(text.length()==0?GONE:VISIBLE);
                if (pending[0]!=null) removeCallbacks(pending[0]);
                Runnable later=()->{pending[0]=null;if (f.isAttachedToWindow()) search.accept(f.getText().toString());};
                pending[0]=later;
                postDelayed(later,350);
            }
        });
        box.addView(f,new LayoutParams(0,dp(44),1));
        box.addView(clearText,new LayoutParams(dp(38),dp(44)));
        Button go=action("搜尋",()->{now.run();endInput();});
        go.setTextSize(13);
        box.addView(go,new LayoutParams(-2,dp(40)));
        addRow(content,box);
        return f;
    }

    /** 讓浮窗裡的某個輸入格拿到鍵盤（和設定頁的鑰匙欄同一套）。 */
    private void focusField(EditText field) {
        if (editing) endInput();
        if (activeField==field) return;
        if (activeField!=null) {keyboard.disable(activeField);activeField.clearFocus();}
        activeField=field;
        field.setFocusableInTouchMode(true);
        field.setFocusable(true);
        keyboard.enable(field);
    }

    /**
     * 更正頁：從台服官方字庫表搜尋並點選正確的物品／詞綴（上方搜尋框可打字找），點選後替換並永久記住
     * 「原文寫法 ＝ 官方名稱」。target＝要換掉的詞綴（null＝新增）。
     */
    private void correctGemini(String sentence,TradeFinder.Plan plan,TradeFinder.Condition target,boolean item,String typed,String type) {
        endInput();
        resetRequest();
        clear();
        Runnable back=()->{query.setText(sentence);showGeminiPlan(sentence,plan);};
        backBar(back);
        String now=item?(plan.official==null?"":plan.official.name):(target==null?"":target.label);
        String source=item?plan.itemSource:(target==null?"":target.source);
        addRow(content,label(item?"更正物品":"更正詞綴",19,INK,true));
        addRow(content,label(now.isEmpty()?"新增一條":"目前：「"+TradeFinder.prettyLabel(now)+"」",14,MUTED,false));
        addRow(content,label(source.isEmpty()?"這條沒有原文寫法，選好後只替換、不記住。":"選好後會永久記住：「"+source+"」＝ 你選的官方名稱",12,GOLD,false));
        EditText[] box={null};   // 類型改了重畫頁面時，把框裡打到一半的字帶過去
        if (!item) {
            Button kind=action("類型："+GeminiSearch.typeLabel(type)+" ▾",()->{});
            kind.setOnClickListener(view->{
                List<String> labels=new ArrayList<>();
                int picked=-1;
                for (int i=0;i<GeminiSearch.TYPES.length;i++) {labels.add(GeminiSearch.typeLabel(GeminiSearch.TYPES[i]));if (GeminiSearch.TYPES[i].equals(type)) picked=i;}
                dropdown(kind,labels,picked,i->correctGemini(sentence,plan,target,false,box[0]==null?typed:box[0].getText().toString(),GeminiSearch.TYPES[i]));
            });
            addRow(content,kind);
        }
        String initial=!typed.isEmpty()?typed:!now.isEmpty()?TradeFinder.prettyLabel(now).replace("N","").trim():source;
        TextView heading=label("",12,MUTED,false);
        LinearLayout results=new LinearLayout(getContext());
        results.setOrientation(VERTICAL);
        int[] generation={0};
        Context context=getContext();
        java.util.function.Consumer<String> fill=term->{
            String search=term==null?"":term.trim();
            int gen=++generation[0];
            results.removeAllViews();
            heading.setText(search.isEmpty()?"在上面的框打字搜尋官方字庫（只篩選下面的清單，不會動到最上面的查詢）。":"「"+search+"」找到的官方名稱（點一下替換）：");
            if (search.isEmpty()) return;
            int current=ticket;
            lookupIo.execute(()->{
                OfficialTerms terms;
                try {terms=OfficialTerms.get(context);} catch (java.io.IOException bad) {terms=null;}
                OfficialTerms found=terms;
                List<OfficialTerms.Item> items=found==null||!item?new ArrayList<>():found.searchItems(search,30);
                List<OfficialTerms.Stat> stats=found==null||item?new ArrayList<>():found.searchStats(search,30);
                post(()->{
                    if (disposed || current!=ticket || gen!=generation[0] || !results.isAttachedToWindow()) return;
                    if (items.isEmpty() && stats.isEmpty()) {addRow(results,label("字庫表沒有相符的名稱，換個字搜尋看看。",13,MUTED,false));return;}
                    for (OfficialTerms.Item it:items) {
                        Button pick=action(it.describe(),()->{
                            GeminiSearch.setItem(plan,it,source,false,false);
                            rememberGemini(new SearchMemory.Rule(source,it.name,SearchMemory.Rule.ITEM,""));
                            back.run();
                        });
                        pick.setGravity(Gravity.START|Gravity.CENTER_VERTICAL);
                        addRow(results,pick);
                    }
                    java.util.function.Consumer<OfficialTerms.Stat> choose=st->{
                        TradeFinder.Condition replaced=GeminiSearch.condition(st,type,source,
                            target==null||target.min==null?null:(double)target.min,target==null||target.max==null?null:(double)target.max,false,false);
                        int at=target==null?-1:plan.conditions.indexOf(target);
                        if (at>=0) plan.conditions.set(at,replaced); else plan.conditions.add(replaced);
                        rememberGemini(new SearchMemory.Rule(source,st.text,SearchMemory.Rule.STAT,type));
                        back.run();
                    };
                    java.util.Set<String> families=new java.util.HashSet<>();
                    for (OfficialTerms.Stat st:stats) {
                        if (st.hasOption()) {
                            // 帶下拉選項的詞綴（逃脫不能的核心天賦…）：同一組只列一次，點了在版面內展開選項
                            if (!families.add(st.baseId())) continue;
                            List<OfficialTerms.Stat> family=found.family(st);
                            List<String> options=new ArrayList<>();
                            for (OfficialTerms.Stat member:family) options.add(OfficialTerms.optionLabel(member,family));
                            Button pick=action(TradeFinder.prettyLabel(OfficialTerms.optionTemplate(st,family))+"（"+family.size()+" 個選項 ▾）",()->{});
                            pick.setOnClickListener(view->dropdown(pick,options,family.indexOf(st),i->choose.accept(family.get(i))));
                            pick.setGravity(Gravity.START|Gravity.CENTER_VERTICAL);
                            addRow(results,pick);
                            continue;
                        }
                        Button pick=action(TradeFinder.prettyLabel(st.text),()->choose.accept(st));
                        pick.setGravity(Gravity.START|Gravity.CENTER_VERTICAL);
                        addRow(results,pick);
                    }
                });
            });
        };
        box[0]=pageSearch(initial,item?"打物品名稱，例如 風暴籠罩":"打詞綴，例如 腐化之血、最大生命、逃脫不能",fill);
        addRow(content,heading);
        addRow(content,results);
        fill.accept(initial);
    }

    /** 更正後自動永久記住（原文寫法空白就只替換）。 */
    private void rememberGemini(SearchMemory.Rule rule) {
        if (rule.key().isEmpty()) {Toast.makeText(getContext(),"已替換（這條沒有原文寫法，所以沒有記住）",Toast.LENGTH_SHORT).show();return;}
        SearchMemory memory=new SearchMemory(getContext());
        try {memory.save(rule);} finally {memory.close();}
        Toast.makeText(getContext(),"已記住："+rule.source+" ＝ "+TradeFinder.prettyLabel(rule.target),Toast.LENGTH_LONG).show();
    }

    /** The chosen brain (小克／GPT) reads the sentence; the stock path is used while nothing was switched or on any problem. */
    private TradeFinder.Plan parseWithBrain(String sentence,TradeFinder.Items items) {
        try {
            BrainEngine engine=BrainEngine.forSearch(getContext());
            if (engine.switching()) return engine.parse(sentence);
        } catch (Exception | LinkageError problem) {/* a broken pack never blocks the search */}
        return TradeFinder.parse(sentence,items);
    }

    private BuildShopping buildShoppingData;
    private boolean buildShoppingTried;

    /** The local build-shopping presets (正火頭…), loaded once; null when the data is missing or unreadable. */
    private synchronized BuildShopping buildShopping() {
        if (!buildShoppingTried) {
            buildShoppingTried=true;
            try (java.io.InputStream in=getContext().getAssets().open("build-shopping/righteous-fire-chieftain-330.json")) {
                buildShoppingData=BuildShopping.load(in);
            } catch (java.io.IOException | RuntimeException bad) {buildShoppingData=null;}
        }
        return buildShoppingData;
    }

    /** 「我要買正火頭」: the player picks a preset (or confirms the only one), then edits the plan before searching. */
    private void showBuildOptions(String sentence,BuildShopping.Match match) {
        clear();
        backBar(finderBack());
        addRow(content,label("流派購裝",19,INK,true));
        addRow(content,label("「"+sentence+"」",14,MUTED,false));
        addRow(content,label("正義之火酋長 · 3.30 · 本機流派資料（下限只是起點，可以改）",12,MUTED,false));
        if (!match.question.isEmpty()) addRow(content,label(match.question,15,GOLD,true));
        for (String[] choice:match.choices) addRow(content,action(choice[0],()->finder(choice[1])));
        for (BuildShopping.Option option:match.options) {
            LinearLayout box=new LinearLayout(getContext());
            box.setOrientation(VERTICAL);
            box.setBackground(shape(PANEL,LINE,9));
            box.setPadding(dp(9),dp(6),dp(9),dp(8));
            box.addView(label(option.label,16,INK,true));
            box.addView(label(option.note,12,MUTED,false));
            for (TradeFinder.Condition c:option.plan.conditions) box.addView(label("• "+c.describe(),13,INK,false));
            addRow(content,box);
            addRow(content,action("用「"+option.label+"」→ 看條件並搜尋",()->showPlan(sentence,option.plan,"流派方案："+option.label+"（3.30 本機資料，可編輯）")));
        }
        StringBuilder sources=new StringBuilder("資料來源：");
        for (String url:buildShoppingData==null?java.util.Collections.<String>emptyList():buildShoppingData.sources) sources.append(url.replaceFirst("^https?://","").replaceFirst("/.*$","")).append("  ");
        addRow(content,label(sources.toString().trim(),11,MUTED,false));
    }

    /** A condition row the player can nudge (− / ＋) or drop (✕) before searching. */
    private View conditionRow(TradeFinder.Condition c,TradeFinder.Plan plan,Runnable refresh) {
        LinearLayout row=horizontal();
        TextView text=label(c.describe(),14,INK,false);
        row.addView(text,new LayoutParams(0,LayoutParams.WRAP_CONTENT,1));
        int step=c.min==null?1:c.min<10?1:c.min<100?5:10;
        if (!c.not && c.min!=null) {
            Button less=action("−",()->{c.min=Math.max(0,c.min-step);refresh.run();});
            Button more=action("＋",()->{c.min=c.min+step;refresh.run();});
            row.addView(less,new LayoutParams(dp(40),dp(36)));
            row.addView(more,new LayoutParams(dp(40),dp(36)));
        }
        Button drop=action("✕",()->{plan.conditions.remove(c);refresh.run();});
        row.addView(drop,new LayoutParams(dp(40),dp(36)));
        return row;
    }

    private void showPlan(String sentence,TradeFinder.Plan plan,String aiNote) {
        if (aiNote==null) Diagnostics.record(getContext(),DiagnosticLog.Category.SEMANTIC,plan.understood() && plan.leftover.isEmpty() && plan.question==null,
            0,DiagnosticLog.Code.UNSUPPORTED,plan.conditions.size());
        clear();
        Runnable self=()->showPlan(sentence,plan,aiNote);
        backBar(finderBack());
        addRow(content,label("幫我找",19,INK,true));
        addRow(content,label("「"+sentence+"」",14,MUTED,false));
        if (!plan.understood()) {
            addRow(content,label("看不懂這句要找什麼。可以換個說法再查一次。",14,INK,false));
            moreMenu(self,sentence,plan,aiNote);
            return;
        }
        String forRealm=plan.realm==null?realm():plan.realm;
        LinearLayout box=new LinearLayout(getContext());
        box.setOrientation(VERTICAL);
        box.setBackground(shape(PANEL,LINE,9));
        box.setPadding(dp(9),dp(5),dp(9),dp(8));
        for (String line:TradeFinder.describe(plan,forRealm)) if (!line.startsWith("條件：")) box.addView(label(line,15,INK,false));
        for (TradeFinder.Condition c:new ArrayList<>(plan.conditions)) box.addView(conditionRow(c,plan,self));
        if (aiNote!=null) box.addView(label(aiNote,12,MUTED,false));
        addRow(content,box);
        if (plan.question!=null) {
            // Ambiguous phrase (「三抗30」): ask, don't guess. The search waits for the answer.
            addRow(content,label(plan.question.text,15,GOLD,true));
            for (String[] option:plan.question.options) addRow(content,action(option[0],()->finder(option[1])));
            learnedLink(self);
            return;
        }
        String clash=TradeFinder.conflict(plan);
        if (clash!=null) {
            // contradictory conditions: nothing is searched until one of them is removed (✕ above)
            addRow(content,label(clash,15,GOLD,true));
            learnedLink(self);
            return;
        }
        if (aiNote==null && plan.leftover.isEmpty() && plan.uncertain) {
            addRow(content,label("有些詞綴是用相似度比對出來的，不是完全吻合；搜尋前請確認上面的條件。",12,MUTED,false));
        }
        if (aiNote==null && !plan.leftover.isEmpty()) {
            // Typos / slang the local parser did not use: say so, offer corrections and learning, never drop silently.
            addRow(content,label("沒看懂：「"+plan.leftover+"」（沒放進搜尋）",14,GOLD,false));
            if (plan.unsupportedQualifier) addRow(content,label("你提到召喚物／圖騰／敵人／武器這類限定，但這個詞綴我還不確定是哪一條，所以沒有拿玩家自己的詞綴去搜（那會搜錯）。可以改成完整的詞綴名。",12,MUTED,false));
            for (String[] fix:TradeFinder.suggestions(plan.leftover,sentence)) addRow(content,action(fix[0],()->finder(fix[1])));
        }
        String text=plan.priceOnly()?TradeFinder.priceText(plan):null;
        if (text!=null) {
            Button price=action("查價（交易站＋poe.ninja）",()->{
                switchRealmIfNeeded(forRealm);
                priceBack=self;
                showItemText(new ItemText.Entry(text,"幫我找 · "+sentence,true));
            });
            price.setBackground(shape(GOLD,LINE,7));
            price.setTextColor(BG);
            price.setMinHeight(dp(44));
            price.setMinimumHeight(dp(44));
            addRow(content,price);
            addRow(content,action("改成在交易網頁搜尋",()->runFinderSearch(sentence,plan,forRealm,self)));
        } else {
            boolean unexplained=aiNote==null && !plan.leftover.isEmpty();   // words left over: never searched silently
            Button go=action(unexplained?"忽略「"+plan.leftover+"」，照其他條件搜尋":"在浮窗開交易網頁搜尋",()->runFinderSearch(sentence,plan,forRealm,self));
            go.setMinHeight(dp(44));
            go.setMinimumHeight(dp(44));
            if (!unexplained) {
                go.setBackground(shape(GOLD,LINE,7));
                go.setTextColor(BG);
            }
            addRow(content,go);
        }
        addRow(content,label("條件不對？改字再搜一次，或在交易網頁裡直接調整。",12,MUTED,false));
        moreMenu(self,sentence,plan,aiNote);
    }

    /** One 「更多」 button instead of a stack of secondary buttons: AI second look, send to the chat room, learned words / rule packs. */
    private void moreMenu(Runnable self,String sentence,TradeFinder.Plan plan,String aiNote) {
        if (!TEACH_ENTRIES) return;   // 1.29.1：教學聊天室入口已隱藏
        Button more=action("更多 ▾",()->{});
        more.setOnClickListener(view->{
            List<String> labels=new ArrayList<>();
            List<Runnable> picks=new ArrayList<>();
            labels.add("丟到聊天室，讓小克驗證");picks.add(()->roomSubmit(sentence));
            labels.add("同步規則包（從聊天室）");picks.add(()->roomSync(self));
            int n=LearnedTerms.all().size();
            labels.add(n>0?"聊天室學到的詞（"+n+"）":"聊天室學到的詞");picks.add(()->learnedTermsPage(self));
            dropdown(more,labels,-1,i->picks.get(i).run());
        });
        addRow(content,more);
    }

    /** 「已教過的詞」 entry (only when there are any). */
    private void learnedLink(Runnable back) {
        if (!TEACH_ENTRIES) return;   // 1.29.1：已教過的詞入口已隱藏（資料保留給 Gemini 參考）
        int n=LearnedTerms.all().size();
        if (n>0) addRow(content,action("已教過的詞（"+n+"）",()->learnedTermsPage(back)));
        else addRow(content,action("已教過的詞／匯入規則包",()->learnedTermsPage(back)));
    }

    /** The player explains a word 幫我找 did not understand: a rarity, an item kind, any official stat, or "ignore". */
    private void teachWord(String word,String sentence) {teachWord(word,sentence,"");}

    /**
     * 教詞頁：稀有度／種類用選單，詞綴從完整官方詞綴目錄挑（TeachPicker；上方搜尋框可打字找），也可以「忽略」。
     * 只列官方目錄裡的正式 stat id，挑哪個由玩家決定。
     */
    private void teachWord(String word,String sentence,String typed) {
        endInput();
        resetRequest();
        clear();
        Runnable back=()->finder(sentence,false);
        backBar(back);
        addRow(content,label("「"+word+"」是什麼意思？",19,INK,true));
        addRow(content,label("「"+sentence+"」 · 只記在這支手機，之後同一個詞都照這個意思",12,MUTED,false));
        LinearLayout kinds=horizontal();
        Button rarity=action("稀有度 ▾",()->{});
        rarity.setOnClickListener(view->{
            List<String> labels=new ArrayList<>();
            List<Runnable> picks=new ArrayList<>();
            for (String[] r:TradeFinder.RARITIES) {labels.add(r[1]);picks.add(()->learn(word,"rarity",r[0],r[1],sentence));}
            dropdown(rarity,labels,-1,i->picks.get(i).run());
        });
        Button category=action("物品種類 ▾",()->{});
        category.setOnClickListener(view->{
            List<String> labels=new ArrayList<>();
            List<Runnable> picks=new ArrayList<>();
            for (String[] k:TradeFinder.CATEGORIES) {labels.add(k[1]);picks.add(()->learn(word,"category",k[0],k[1],sentence));}
            dropdown(category,labels,-1,i->picks.get(i).run());
        });
        kinds.addView(rarity,new LayoutParams(0,dp(40),1));
        kinds.addView(category,new LayoutParams(0,dp(40),1));
        kinds.addView(action("忽略這個詞",()->learn(word,"ignore","","忽略",sentence)),new LayoutParams(0,dp(40),1));
        addRow(content,kinds);
        TextView heading=label("",12,MUTED,false);
        LinearLayout results=new LinearLayout(getContext());
        results.setOrientation(VERTICAL);
        int[] generation={0};
        java.util.function.Consumer<String> fill=term->{
            String search=term==null?"":term.trim();
            int gen=++generation[0];
            results.removeAllViews();
            heading.setText(search.isEmpty()?"可能的詞綴（依「"+word+"」與整句找；不對就在上面的框打字搜尋）：":"「"+search+"」找到的詞綴：");
            int current=ticket;
            lookupIo.execute(()->{
                loadSearchLexicon(getContext());
                List<TeachPicker.Choice> list=TeachPicker.candidates(word,sentence,search,24);
                post(()->{
                    if (disposed || current!=ticket || gen!=generation[0] || !results.isAttachedToWindow()) return;
                    if (list.isEmpty()) {addRow(results,label("找不到相符的詞綴，換個說法搜尋，或丟到聊天室讓小克查。",13,MUTED,false));return;}
                    for (TeachPicker.Choice c:list) {
                        Button pick=action(c.label+(c.kind.isEmpty()?"":"　· "+c.kind),()->learn(word,"stat",c.id,c.label,sentence));
                        pick.setGravity(Gravity.START|Gravity.CENTER_VERTICAL);
                        pick.setAllCaps(false);
                        addRow(results,pick);
                    }
                });
            });
        };
        pageSearch(typed,"搜尋詞綴（完整官方目錄 "+SearchKnowledge.catalogZh().size()+" 條），例如 暴擊加成、移動速度",fill);
        addRow(content,heading);
        addRow(content,results);
        fill.accept(typed);
    }

    private void learn(String word,String kind,String value,String label,String sentence) {
        String why=LearnedTerms.add(getContext(),new LearnedTerms.Term(word,kind,value,label));
        if (why!=null) {Toast.makeText(getContext(),"沒有記下：「"+word+"」"+why,Toast.LENGTH_SHORT).show();return;}
        Toast.makeText(getContext(),"記住了：「"+word+"」＝"+label,Toast.LENGTH_SHORT).show();
        finder(sentence);
    }

    /** Learned words: each can be removed, or all cleared. */
    private void learnedTermsPage(Runnable back) {
        resetRequest();   // a progress page still loading must not draw over this one
        clear();
        backBar(back);
        addRow(content,label("已教過的詞",19,INK,true));
        addRow(content,label("只記你自己選的；刪掉就不再套用。內建的詞不會被蓋掉。",12,MUTED,false));
        addRow(content,label("自己教的 "+LearnedTerms.personalCount()+"／"+LearnedTerms.MAX+" 個 · 規則包 "
            +(LearnedTerms.packVersion()>0?"v"+LearnedTerms.packVersion()+"（"+LearnedTerms.packCount()+" 條）":"未匯入")
            +" · 同一個詞以你自己教的為準",12,GOLD,false));
        for (LearnedTerms.Term t:LearnedTerms.list()) {
            LinearLayout row=horizontal();
            row.setGravity(Gravity.CENTER_VERTICAL);
            String meaning=t.kind.equals("ignore")?"忽略":("rarity".equals(t.kind)?"稀有度 ":"category".equals(t.kind)?"種類 ":"詞綴 ")+t.label;
            row.addView(label("「"+t.text+"」＝"+meaning,14,INK,false),new LayoutParams(0,-2,1));
            row.addView(action("刪除",()->{LearnedTerms.remove(getContext(),t.text);learnedTermsPage(back);}),new LayoutParams(dp(70),dp(38)));
            addRow(content,row);
        }
        if (LearnedTerms.all().isEmpty()) addRow(content,label("目前沒有。",14,MUTED,false));
        else addRow(content,action("全部清除",()->{LearnedTerms.clear(getContext());learnedTermsPage(back);}));
        addRow(content,label("教學聊天室的規則包：先在聊天室複製規則包文字，再按下面的按鈕。只收驗證過、App 認得的詞；新版規則包會移除已撤銷的詞。",12,MUTED,false));
        addRow(content,action("同步規則包（從你的聊天室）",()->roomSync(()->learnedTermsPage(back))));
        addRow(content,action("教學進度（我的聊天室）",()->teachProgressPage(()->learnedTermsPage(back))));
        if (LearnedTerms.canRollBack()) addRow(content,action("回復上一版規則包",()->{
            Toast.makeText(getContext(),LearnedTerms.rollBack(getContext()),Toast.LENGTH_LONG).show();
            learnedTermsPage(back);
        }));
        addRow(content,action("匯入規則包（讀剪貼簿）",()->readClipboard(text->{
            Toast.makeText(getContext(),LearnedTerms.importPack(getContext(),text),Toast.LENGTH_LONG).show();
            learnedTermsPage(back);
        })));
    }

    /**
     * 教學進度：聊天室最近的案件走到哪一步（待提案 → 待玩家確認 → 待驗證 → 已發布 → 已同步 → 實際解析通過）。
     * 只在按下時連線、只讀；後兩步在手機上用 App 自己的規則包與解析核心判斷（TeachStatus）。
     */
    private void teachProgressPage(Runnable back) {
        RoomClient room=new RoomClient(getContext());
        if (!room.configured()) {openRoomSettings();return;}
        resetRequest();
        clear();
        backBar(back);
        addRow(content,label("教學進度",19,INK,true));
        addRow(content,label("讀取聊天室中…",13,MUTED,false));
        int current=ticket;
        Context context=getContext();
        lookupIo.execute(()->{
            String problem=null;
            List<TeachStatus.Case> cases=new ArrayList<>();
            List<TeachStatus.View> views=new ArrayList<>();
            try {
                cases=TeachStatus.read(room.cases());
                loadSearchLexicon(context);
                TradeFinder.Items items=finderItems();
                for (TeachStatus.Case c:cases) {
                    boolean parses=false;
                    if (!c.ruleTerm.isEmpty()) {
                        try {parses=TeachStatus.used(TradeFinder.parse(c.sentence,items),c);} catch (RuntimeException odd) {parses=false;}
                    }
                    views.add(TeachStatus.view(c,LearnedTerms.packVersion(),LearnedTerms.packTerm(c.ruleTerm),LearnedTerms.effectiveTerm(c.ruleTerm),parses));
                }
            } catch (Exception error) {problem=error.getMessage()==null?error.getClass().getSimpleName():error.getMessage();}
            String failed=problem;
            List<TeachStatus.Case> shownCases=cases;
            post(()->{
                if (disposed || ticket!=current) return;
                clear();
                backBar(back);
                addRow(content,label("教學進度",19,INK,true));
                addRow(content,label("待提案 → 待玩家確認 → 待驗證 → 已發布 → 已同步 → 實際解析通過 · App 規則包 "
                    +(LearnedTerms.packVersion()>0?"v"+LearnedTerms.packVersion():"未匯入"),12,MUTED,false));
                LinearLayout buttons=horizontal();
                buttons.addView(action("重新整理",()->teachProgressPage(back)),new LayoutParams(0,dp(40),1));
                buttons.addView(action("同步規則包",()->roomSync(()->teachProgressPage(back))),new LayoutParams(0,dp(40),1));
                addRow(content,buttons);
                if (failed!=null) {addRow(content,label("讀不到聊天室："+failed,13,GOLD,false));return;}
                if (shownCases.isEmpty()) {addRow(content,label("聊天室還沒有案件。查不到的句子可以按「丟到聊天室」。",13,MUTED,false));return;}
                for (int i=0;i<shownCases.size();i++) {
                    TeachStatus.Case c=shownCases.get(i);
                    TeachStatus.View v=views.get(i);
                    String head=(v.stage>=0?TeachStatus.dots(v.stage)+" ":"")+v.title;
                    addRow(content,label("#"+c.id+" "+head,14,v.stage==5?GOLD:INK,true));
                    addRow(content,label("「"+c.sentence+"」"+(c.term.isEmpty()?"":" · 詞：「"+c.term+"」"),13,INK,false));
                    addRow(content,label(v.detail,12,MUTED,false));
                }
            });
        });
    }

    /** Network off the main thread; the result goes to a Toast. Not configured → open the settings page. */
    private void roomSync(Runnable after) {
        RoomClient room=new RoomClient(getContext());
        if (!room.configured()) {openRoomSettings();return;}
        Toast.makeText(getContext(),"同步中…",Toast.LENGTH_SHORT).show();
        new Thread(()->{
            String result;
            try {result=room.sync(getContext());} catch (Exception error) {result="同步失敗："+(error.getMessage()==null?error.getClass().getSimpleName():error.getMessage());}
            String shown=result;
            post(()->{if (disposed) return;Toast.makeText(getContext(),shown,Toast.LENGTH_LONG).show();after.run();});
        }).start();
    }

    private void roomSubmit(String sentence) {
        RoomClient room=new RoomClient(getContext());
        if (!room.configured()) {openRoomSettings();return;}
        new Thread(()->{
            String result;
            try {result=room.submit(sentence);} catch (Exception error) {result="沒送成功："+(error.getMessage()==null?error.getClass().getSimpleName():error.getMessage());}
            String shown=result;
            post(()->{if (!disposed) Toast.makeText(getContext(),shown,Toast.LENGTH_LONG).show();});
        }).start();
    }

    private void openRoomSettings() {
        Intent open=new Intent(getContext(),AiSettingsActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        getContext().startActivity(open);
        Toast.makeText(getContext(),"到最下面的「教學聊天室」填網址和密碼",Toast.LENGTH_LONG).show();
    }

    private void switchRealmIfNeeded(String wanted) {
        if (wanted.equals(realm())) return;
        CaptureOptions.prefs(getContext()).edit().putString("realm",wanted).apply();
        Toast.makeText(getContext(),"已切到"+(wanted.equals("tw")?"台服":"國際服"),Toast.LENGTH_SHORT).show();
    }

    /** Gets the realm's league (fetching it once), sends the search, opens /trade/search/{league}/{id}. */
    private void runFinderSearch(String sentence,TradeFinder.Plan plan,String forRealm,Runnable parent) {
        clear();
        backBar(parent);
        addRow(content,label("搜尋交易站中…",15,MUTED,false));
        String league=preferences.getString("trade_league_"+forRealm,"");
        if (league.isEmpty()) {
            appraiser().leagues(forRealm,(result,error)->{
                if (disposed) return;
                String picked=error==null && result.optBoolean("ok")?result.optString("picked"):"";
                if (picked.isEmpty()) picked="Standard";
                else preferences.edit().putString("trade_league_"+forRealm,picked).apply();
                sendFinderSearch(plan,forRealm,picked,parent);
            });
        } else sendFinderSearch(plan,forRealm,league,parent);
    }

    private void sendFinderSearch(TradeFinder.Plan plan,String forRealm,String league,Runnable parent) {
        org.json.JSONObject body=TradeFinder.request(plan,forRealm);
        String site=(forRealm.equals("tw")?"https://pathofexile.tw":"https://www.pathofexile.com")+"/trade/search/"+android.net.Uri.encode(league);
        long tradeStart=android.os.SystemClock.elapsedRealtime();
        appraiser().tradeSearch(forRealm,league,body,(result,error)->{
            boolean found=error==null && result.optBoolean("ok") && !result.optString("id").isEmpty();
            Diagnostics.record(getContext(),DiagnosticLog.Category.TRADE,found,android.os.SystemClock.elapsedRealtime()-tradeStart,
                found?DiagnosticLog.Code.NONE:Appraisal.tradeErrorCode(error!=null?error:result.optString("error")),found?result.optInt("total"):0);
            if (disposed) return;
            if (error==null && result.optBoolean("ok") && !result.optString("id").isEmpty()) {
                int total=result.optInt("total");
                Toast.makeText(getContext(),total==0?"零筆：沒有符合的掛單（條件沒有自動放寬）":"找到 "+total+" 筆",Toast.LENGTH_SHORT).show();
                openTradeWeb(site+"/"+result.optString("id"),parent,
                    Appraisal.droppedNote(TradeStatus.droppedStatIds(body.toString(),appraiser().lastSearchBody())));
            } else {
                // The site also takes the query in the address (?q=); it shows its own error if any.
                Toast.makeText(getContext(),Appraisal.friendlyTradeError(error!=null?error:result.optString("error","失敗"))+"；改用網址帶條件開啟",Toast.LENGTH_LONG).show();
                openTradeWeb(site+"?q="+android.net.Uri.encode(body.optJSONObject("query").toString()),parent);
            }
        });
    }

    private void askFinderAi(String sentence) {
        clear();
        backBar(finderBack());
        addRow(content,label("AI 解析中…",15,MUTED,false));
        int current=ticket;
        Context context=getContext();
        lookupIo.execute(()->{
            String problem=null;
            TradeFinder.Plan plan=null;
            String note=null;
            try {
                ClaudeKey key=new ClaudeKey(context);
                String apiKey;
                try {apiKey=key.read();} catch (Exception bad) {apiKey=null;}
                if (apiKey==null) throw new java.io.IOException("尚未設定 Claude 鑰匙（AI 設定 → Claude）");
                loadSearchLexicon(context);
                TradeFinder.Items items=finderItems();
                List<Poedb.Entry> candidates=Poedb.fuzzyCandidates(sentence,30);
                ClaudeVision.Result result=ClaudeVision.ask(apiKey,ClaudeKey.HAIKU,TradeFinder.aiPrompt(sentence,candidates),800);
                plan=TradeFinder.fromAi(result.text,candidates,items);
                note=String.format(java.util.Locale.ROOT,"AI 解析 · Haiku · 約 NT$%.3f",ClaudeVision.costTwd(result));
                if (plan==null) problem="AI 也看不懂這句（"+note+"）。";
            } catch (Exception error) {problem=error.getMessage()==null?error.getClass().getSimpleName():error.getMessage();}
            TradeFinder.Plan done=plan;
            String fail=problem, cost=note;
            Diagnostics.record(context,DiagnosticLog.Category.AI,done!=null,0,DiagnosticLog.Code.INVALID_DATA,done==null?0:done.conditions.size());
            post(()->{
                if (disposed || current!=ticket) return;
                if (done!=null) showPlan(sentence,done,cost);
                else failure(fail,()->askFinderAi(sentence),this::home);
            });
        });
    }

    // ---------------------------------------------------------------- 倉庫估價

    private Runnable stashAction;

    void installStash(Runnable action) {stashAction=action;home();}

    private Runnable stashGridAction;

    /** 倉庫逐格 (local scan + per-cell prices); entry next to the AI 倉庫估價 pages, the pet menu has the main one. */
    void installStashGrid(Runnable action) {stashGridAction=action;}

    /** Shows a self-contained page (the stash grid corrections) with a back button to home. */
    void showPanel(View panel) {
        endInput();
        resetRequest();
        cancelLookup();
        clear();
        backBar(this::home);
        addRow(content,panel);
    }

    private static volatile StashAppraiser.Index stashIndex;

    private StashAppraiser.Index stashIndex() throws java.io.IOException {
        if (stashIndex==null) {
            synchronized (ReaderView.class) {
                if (stashIndex==null) stashIndex=StashAppraiser.Index.load(getContext().getAssets().open("appraiser/data/poe1/cmn-Hant/items.ndjson"));
            }
        }
        return stashIndex;
    }

    /** AI-read stash stacks → poe.ninja unit prices → 「這頁 ≈ X D / Y C」 and the most valuable stacks. */
    void showStash(List<StashAppraiser.Stack> stacks,String aiInfo) {
        endInput();
        resetRequest();
        cancelLookup();
        clear();
        backBar(this::home);
        addRow(content,label("倉庫估價",19,INK,true));
        addRow(content,label(aiInfo,12,MUTED,false));
        if (stacks.isEmpty()) {
            addRow(content,label("AI 在畫面上沒看到倉庫物品。打開倉庫頁、讓格子完整露出後再試。",14,INK,false));
            if (stashAction!=null) addRow(content,action("再截一次",stashAction));
            return;
        }
        addRow(content,label("查 poe.ninja 單價中…",14,MUTED,false));
        int current=ticket;
        pending=io.submit(()->{
            try {
                List<StashAppraiser.Stack> ask=StashAppraiser.resolve(stacks,stashIndex());
                org.json.JSONArray list=new org.json.JSONArray();
                for (StashAppraiser.Stack s:ask) list.put(new org.json.JSONObject().put("ns",s.ns).put("name",s.ref));
                post(()->{
                    if (disposed || current!=ticket) return;
                    if (ask.isEmpty()) {renderStash(stacks,0,"",aiInfo);return;}
                    appraiser().ninjaMany(realm(),league().isEmpty()?"Standard":league(),list,(result,error)->{
                        if (disposed || current!=ticket) return;
                        if (error!=null || !result.optBoolean("ok")) {
                            renderStash(stacks,0,"poe.ninja 暫時查不到價格："+(error!=null?error:result.optString("error")),aiInfo);
                            return;
                        }
                        org.json.JSONArray prices=result.optJSONArray("prices");
                        for (int i=0;i<ask.size() && prices!=null && i<prices.length();i++) {
                            org.json.JSONObject p=prices.optJSONObject(i);
                            if (p!=null && !p.isNull("chaos")) ask.get(i).unitChaos=p.optDouble("chaos");
                        }
                        renderStash(stacks,result.optDouble("divineRate",0),(result.optBoolean("intl")?"國際服 ":"")+result.optString("league"),aiInfo);
                    });
                });
            } catch (Exception error) {
                post(()->{if (!disposed && current==ticket) failure("物品資料讀取失敗："+error.getClass().getSimpleName(),()->showStash(stacks,aiInfo),this::home);});
            }
        });
    }

    private void renderStash(List<StashAppraiser.Stack> stacks,double divineRate,String source,String aiInfo) {
        clear();
        backBar(this::home);
        addRow(content,label("倉庫估價",19,INK,true));
        StashAppraiser.Summary sum=StashAppraiser.summarize(stacks,divineRate,6);
        if (sum.chaos>0) StashHistory.record(getContext(),sum.chaos,divineRate);   // feeds the 收益 line
        LinearLayout box=new LinearLayout(getContext());
        box.setOrientation(VERTICAL);
        box.setBackground(shape(PANEL,GOLD,9));
        box.setPadding(dp(9),dp(6),dp(9),dp(8));
        box.addView(label(sum.line(),19,GOLD,true));
        String note="已計價 "+sum.priced+" 種"+(sum.unsure>0?" · 不確定 "+sum.unsure+" 格（不算）":"")+(sum.unknown>0?" · 查不到價 "+sum.unknown+" 種":"");
        box.addView(label(note,12,MUTED,false));
        addRow(content,box);
        if (!sum.top.isEmpty()) addRow(content,label("最值錢",14,GOLD,true));
        for (StashAppraiser.Stack s:sum.top) {
            String each=String.format(java.util.Locale.ROOT,"%s × %d　≈ %,.0f C（單價 %s C）",s.shown,s.count,s.totalChaos(),
                s.unitChaos>=10?String.format(java.util.Locale.ROOT,"%,.0f",s.unitChaos):String.format(java.util.Locale.ROOT,"%.2f",s.unitChaos));
            addRow(content,label(each,14,INK,false));
        }
        LinearLayout others=new LinearLayout(getContext());
        others.setOrientation(VERTICAL);
        others.setVisibility(GONE);
        for (StashAppraiser.Stack s:stacks) {
            String state=!s.sure?"（不確定，不算）":s.unitChaos==null?"（查不到價）":String.format(java.util.Locale.ROOT,"≈ %,.0f C",s.totalChaos());
            others.addView(label((s.sure?"":"? ")+s.shown+" × "+s.count+"　"+state,13,s.sure?INK:MUTED,false));
        }
        addRow(content,action("全部 "+stacks.size()+" 項（展開／收起）",()->others.setVisibility(others.getVisibility()==GONE?VISIBLE:GONE)));
        addRow(content,others);
        addRow(content,label("價格：poe.ninja"+(source.isEmpty()?"":" · "+source)+"（台服沒有 poe.ninja，用國際服行情）。"+aiInfo+"。AI 可能看錯數量，重要的請自己核對。",12,MUTED,false));
        if (stashAction!=null) addRow(content,action("換一頁再估",stashAction));
        if (stashGridAction!=null) addRow(content,action("倉庫逐格價格（碎片頁，本機辨識）",stashGridAction));
    }

    // ---------------------------------------------------------------- 角色（PoB 分享碼）

    void startCharacter() {
        pobTreeZoom=false;
        chronicleMode=false;
        chronicleTrail=false;
        endInput();
        resetRequest();
        cancelLookup();
        clear();
        backBar(this::home);
        addRow(content,label("機體",19,INK,true));
        PobView session=sessionPob;
        String[] lastSaved=session==null?lastPob():null;
        if (session!=null) {
            Button again=action("↩ 回到剛才的機體：「"+session.title+"」",()->{session.scrollTab=session.lastTab;renderPob(session,session.lastTab,session.selSpec,session.selSkill,session.selItem);});
            again.setBackground(shape(GOLD,LINE,7));
            again.setTextColor(BG);
            addRow(content,again);
        } else if (lastSaved!=null) {
            Button again=action("↩ 繼續看上次的機體"+(lastSaved[2].isEmpty()?"":"：「"+lastSaved[2]+"」"),()->showPob(lastSaved[0],null,Integer.parseInt(lastSaved[1])));
            again.setBackground(shape(GOLD,LINE,7));
            again.setTextColor(BG);
            addRow(content,again);
        }
        searchIntoContent();   // the paste box sits in the page (a box in the top bar folds the page away while typing)
        addRow(content,label("貼上分享碼或連結（pobb.in、poe.ninja、pastebin、maxroll、mobalytics…）",13,MUTED,false));
        List<PobLibrary.Saved> saved=PobLibrary.list(getContext());
        if (!saved.isEmpty()) {
            PobLibrary.Saved last=saved.get(0);
            Button open=action("打開上次看的：「"+last.title+"」",()->showPob(last.code));
            open.setBackground(shape(GOLD,LINE,7));
            open.setTextColor(BG);
            addRow(content,open);
            addRow(content,label("收藏",14,GOLD,true));
            for (PobLibrary.Saved item:saved) {
                LinearLayout row=horizontal();
                row.addView(action(item.title,()->showPob(item.code)),new LayoutParams(0,dp(40),1));
                row.addView(action("刪",()->{PobLibrary.forget(getContext(),item.code);startCharacter();}),new LayoutParams(dp(44),dp(40)));
                addRow(content,row);
            }
        }
        List<GuideProgress.Saved> guides=GuideProgress.list(getContext());
        if (!guides.isEmpty()) {
            addRow(content,label("攻略",14,GOLD,true));
            for (GuideProgress.Saved g:guides) {
                String name=(g.favorite?"★ ":"")+g.source.provider.label+" · "+g.source.url.replaceFirst("^https://(www\\.)?","").replaceFirst("\\?.*$","");
                addRow(content,action(name,()->showGuide(g.source,this::startCharacter)));
            }
        }
        query.setText("");
        query.setHint("貼上 PoB 分享碼或連結…");
        Button paste=action("📋 貼上剪貼簿的連結／分享碼",()->readClipboard(text->{
            if (text.trim().isEmpty()) {Toast.makeText(getContext(),"讀不到剪貼簿：先在 Maxroll／pobb.in 複製連結，再按這個鍵；若仍讀不到，點一下浮窗本體再按一次。",Toast.LENGTH_LONG).show();return;}
            importGuidePob(text.trim(),null);
        }));
        paste.setTextSize(17);
        paste.setMinHeight(dp(56));
        paste.setMinimumHeight(dp(56));
        paste.setBackground(shape(GOLD,LINE,10));
        paste.setTextColor(BG);
        addRow(content,paste);
        addRow(content,label("或點上面的輸入框直接貼上。",12,MUTED,false));
    }

    /** A share link (pobb.in, poe.ninja/pob, pastebin…): fetch the code from the site's raw URL, then show it. */
    private void importPob(String link) {importPob(link,null);}

    /** {@code stage}: a guide stage heading; picks the tree / skill / item set whose label matches it. */
    private void importPob(String link,String stage) {
        resetRequest();
        cancelLookup();
        clear();
        backBar(this::startCharacter);
        addRow(content,label("從 "+PobSources.label(link)+" 讀取中…",15,MUTED,false));
        int current=ticket;
        pending=io.submit(()->{
            try {
                String code=PobSources.fetch(PobSources.rawUrl(link));
                post(()->{if (!disposed && current==ticket) showPob(code,stage);});
            } catch (Exception error) {
                post(()->{if (!disposed && current==ticket) failure(error.getMessage()==null?"讀取失敗":error.getMessage(),()->importPob(link,stage),this::startCharacter);});
            }
        });
    }

    private static volatile PassiveTable passiveTable;

    private PassiveTable passiveTable() throws java.io.IOException {
        if (passiveTable==null) {
            synchronized (ReaderView.class) {
                if (passiveTable==null) passiveTable=PassiveTable.load(getContext().getAssets().open("itemdb/passives.tsv"));
            }
        }
        return passiveTable;
    }

    private void showPob(String code) {showPob(code,null);}

    private void showPob(String code,String stage) {showPob(code,stage,0);}

    /** 最後看的機體（分享碼＋分頁）存在手機：關掉重開 App 後「機體」直接回到它。 */
    private static final String LAST_POB="last-pob.json";
    private String savedPobKey;

    private void rememberPob(PobView v,int tab) {
        String key=v.code.hashCode()+":"+v.code.length()+":"+tab;
        if (key.equals(savedPobKey)) return;
        savedPobKey=key;
        try {
            java.io.File dir=getContext().getFilesDir(), tmp=new java.io.File(dir,LAST_POB+".tmp"), f=new java.io.File(dir,LAST_POB);
            try (java.io.FileOutputStream out=new java.io.FileOutputStream(tmp)) {
                out.write(new org.json.JSONObject().put("code",v.code).put("tab",tab).put("title",v.title).toString().getBytes(java.nio.charset.StandardCharsets.UTF_8));
            }
            if (!tmp.renameTo(f)) {f.delete();tmp.renameTo(f);}
        } catch (Exception ignored) {}
    }

    /** {分享碼, 分頁, 標題}；沒有回 null。 */
    private String[] lastPob() {
        java.io.File f=new java.io.File(getContext().getFilesDir(),LAST_POB);
        if (!f.isFile()) return null;
        try {
            org.json.JSONObject o=new org.json.JSONObject(new String(java.nio.file.Files.readAllBytes(f.toPath()),java.nio.charset.StandardCharsets.UTF_8));
            String code=o.optString("code");
            return code.isEmpty()?null:new String[]{code,String.valueOf(o.optInt("tab",3)),o.optString("title")};
        } catch (Exception broken) {f.delete();return null;}
    }

    private void showPob(String code,String stage,int tab) {
        resetRequest();
        cancelLookup();
        clear();
        backBar(this::startCharacter);
        addRow(content,label("讀取 PoB 分享碼中…",15,MUTED,false));
        int current=ticket;
        pending=io.submit(()->{
            try {
                PobCode.Build build=PobCode.parse(code);
                StashAppraiser.Index names=stashIndex();
                TradeFinder.Items uniques=finderItems();
                PassiveTable tree=passiveTable();
                post(()->{
                    if (disposed || current!=ticket) return;
                    String title=pobTitle(build);
                    // remember it as 「上次看的」 (moves to the front of the saved list only if already saved)
                    if (PobLibrary.has(getContext(),code)) PobLibrary.remember(getContext(),title,code);
                    int spec=build.activeSpec, skills=build.activeSkillSet, items=build.activeItemSet;
                    if (stage!=null) {
                        GuideAutoReader.PobSelection pick=GuideAutoReader.matchingLoadout(stage,build);
                        if (pick.tree>=0) spec=pick.tree;
                        if (pick.skills>=0) skills=pick.skills;
                        if (pick.items>=0) items=pick.items;
                    }
                    renderPob(new PobView(code,build,names,uniques,tree,title),tab,spec,skills,items);
                });
            } catch (Exception error) {
                post(()->{if (!disposed && current==ticket) failure(error.getMessage()==null?"分享碼讀不出來":error.getMessage(),()->showPob(code,stage),this::startCharacter);});
            }
        });
    }

    private static final class PobView {
        final String code, title;
        final PobCode.Build build;
        final StashAppraiser.Index names;
        final TradeFinder.Items uniques;
        final PassiveTable tree;
        PobView(String code,PobCode.Build build,StashAppraiser.Index names,TradeFinder.Items uniques,PassiveTable tree,String title) {
            this.code=code;this.build=build;this.names=names;this.uniques=uniques;this.tree=tree;this.title=title;
        }
        /** 傷害 tab (PobCalcService): last result, the toggles' values, progress. */
        org.json.JSONObject outputs, config;
        /** Sets the player picked (0-based) and the ones the last calculation used. */
        int selSpec=-1, selSkill=-1, selItem=-1;
        String calcKey="";
        String mainSkill="", status, error;
        boolean running;
        String xml, baseXml;
        long calcStart;
        /** 返回時還原：最後看的 tab、點開的那件裝備（裝備清單裡的序號）、捲動位置（scrollTab＝那個位置屬於哪個 tab）。 */
        int lastTab=3, openRow=-1, scrollY, scrollTab=-1;
        /** 筆記翻譯：進行中（鎖住按鈕防連點）、進度、上次失敗的白話原因。 */
        boolean translating;
        String notesProgress="", notesError;
    }

    /**
     * 這次浮窗／桌寵服務期間最後看的機體（含階段、tab、裝備組、點開的裝備、捲動位置）。切首頁、查價、買裝、收起面板再打開
     * 都能回來，不用重貼分享碼；服務關掉（關閉桌寵）才清。收藏與歷史另外存，不受影響。
     */
    private PobView sessionPob;

    /** 圈圈「機體」：有剛才看的機體就直接回到它（原 tab、裝備組、捲動），沒有才到貼分享碼的頁。 */
    void openCharacter() {
        PobView v=sessionPob;
        if (v==null) {
            String[] last=lastPob();
            if (last!=null) {endInput();showPob(last[0],null,Integer.parseInt(last[1]));return;}
            startCharacter();
            return;
        }
        endInput();
        resetRequest();
        cancelLookup();
        v.scrollTab=v.lastTab;
        renderPob(v,v.lastTab,v.selSpec,v.selSkill,v.selItem);
    }

    private String className(String english) {
        if (english==null || english.isEmpty()) return "";
        String zh=ChronicleDirectory.ascendancyZh(english);
        if (zh==null) zh=Poedb.aliasName(english);
        return zh==null?english:zh;
    }

    private String pobTitle(PobCode.Build build) {
        String who=build.ascendancy.isEmpty()?className(build.className):className(build.ascendancy);
        return who+" "+build.level+(build.mainSkill.isEmpty()?"":" · "+zhName(stashIndexOrNull(),build.mainSkill).replaceAll("（.*）$",""));
    }

    private StashAppraiser.Index stashIndexOrNull() {try {return stashIndex();} catch (Exception e) {return null;}}

    private String zhName(StashAppraiser.Index names,String english) {
        if (names==null) return english;
        String[] hit=byEnglish(names,english);
        return hit==null?english:hit[2]+"（"+english+"）";
    }

    /**
     * 英文名稱 → 字庫列。PoB 的輔助寶石存的是「Combustion」，字庫是「Combustion Support」（實機：輔助寶石顯示英文、沒有圖示），
     * 所以對不到時補上／去掉 Support 再找一次（大小寫與空白已由 key() 處理）。
     */
    static String[] byEnglish(StashAppraiser.Index names,String english) {
        if (names==null || english==null || english.trim().isEmpty()) return null;
        String name=english.trim();
        String[] hit=names.byEn.get(StashAppraiser.key(name));
        if (hit==null) hit=names.byEn.get(StashAppraiser.key(name+" Support"));
        if (hit==null && name.toLowerCase(java.util.Locale.ROOT).endsWith(" support"))
            hit=names.byEn.get(StashAppraiser.key(name.substring(0,name.length()-8)));
        return hit;
    }

    /** tab: 0 天賦, 1 技能, 2 裝備, 3 筆記. */
    private void renderPob(PobView v,int tab,int spec,int skillSet,int itemSet) {
        if (tab==0) tab=3;   // viewer: gear / links / tree / notes only (no damage calculation), overlay and in-app
        final int shownTab=tab;
        clear();
        deepPage(true);
        PobCode.Build build=v.build;
        if (itemSet!=v.selItem) v.openRow=-1;   // another item set: the opened slot belonged to the old one
        Runnable self=()->{v.scrollY=scroll.getScrollY();v.scrollTab=shownTab;renderPob(v,shownTab,spec,skillSet,itemSet);};
        boolean zoom=shownTab==1 && pobTreeZoom;
        if (!zoom) {
            // 橫屏：上一頁／首頁、標題、新 PoB、收藏擠成一列，分頁按鈕也矮一點，把高度留給下面的內容
            boolean wide=landscape();
            LinearLayout bar=backBar(()->{v.scrollY=scroll.getScrollY();v.scrollTab=shownTab;startCharacter();});
            LinearLayout head=wide?bar:horizontal();
            int h=dp(wide?34:38);
            TextView title=label(v.title,wide?14:18,INK,true);
            title.setSingleLine(true);
            title.setEllipsize(android.text.TextUtils.TruncateAt.END);
            LayoutParams titleSize=new LayoutParams(0,-2,1);
            titleSize.setMarginStart(dp(wide?6:0));
            titleSize.gravity=android.view.Gravity.CENTER_VERTICAL;
            head.addView(title,titleSize);
            Button another=action("＋新 PoB",()->{v.scrollY=scroll.getScrollY();v.scrollTab=shownTab;startCharacter();});
            another.setTextSize(11);
            head.addView(another,new LayoutParams(-2,h));
            boolean saved=PobLibrary.has(getContext(),v.code);
            Button star=action(saved?"★ 已收藏":"☆ 收藏",()->{
                if (PobLibrary.has(getContext(),v.code)) PobLibrary.forget(getContext(),v.code);
                else PobLibrary.remember(getContext(),v.title,v.code);
                self.run();
            });
            if (wide) star.setTextSize(11);
            head.addView(star,new LayoutParams(-2,h));
            if (!wide) addRow(content,head);
            String[] names={"傷害","天賦","技能","裝備","筆記"};
            LinearLayout tabs=horizontal();
            for (int i=1;i<names.length;i++) {
                int index=i;
                Button b=action(names[i],()->renderPob(v,index,spec,skillSet,itemSet));
                b.setBackground(shape(PANEL,i==shownTab?GOLD:LINE,7));
                b.setPadding(0,0,0,0);
                if (wide) b.setTextSize(13);
                LayoutParams p=new LayoutParams(0,dp(wide?32:38),1);
                p.setMarginEnd(dp(3));
                tabs.addView(b,p);
            }
            addRow(content,tabs);
        } else showChrome(false);   // 天賦樹放大：網址列、按鈕、分頁、等級列全部先藏起來
        v.selSpec=spec;v.selSkill=skillSet;v.selItem=itemSet;v.lastTab=shownTab;
        shownPob=v;shownPobTab=shownTab;pobRedraw=self;
        sessionPob=v;
        chronicleTrail=false;
        rememberPob(v,shownTab);
        if (shownTab==0) pobDamage(v);
        else if (shownTab==1) pobTree(v,spec,skillSet,itemSet);
        else if (shownTab==2) pobSkills(v,spec,skillSet,itemSet);
        else if (shownTab==3) pobItems(v,spec,skillSet,itemSet,self);
        else pobNotes(v);
        if (v.scrollTab==shownTab && v.scrollY>0) {   // coming back (price page, 上一頁, 回到剛才的機體): same place on the page
            int y=v.scrollY;
            scroll.post(()->scroll.scrollTo(0,y));
        }
        v.scrollTab=-1;
    }

    // ---------------------------------------------------------------- 傷害（Path of Building 計算）

    private PobView shownPob;
    private int shownPobTab;
    private Runnable pobRedraw;
    private android.os.Messenger pobService;
    private boolean pobBinding;
    private final List<android.os.Message> pobQueue=new ArrayList<>();
    private final android.os.Messenger pobReplies=new android.os.Messenger(new android.os.Handler(android.os.Looper.getMainLooper(),this::pobReply));
    /** The PobView each request belongs to (replies come back in order). */
    private final java.util.ArrayDeque<PobView> pobWaiting=new java.util.ArrayDeque<>();
    private final android.content.ServiceConnection pobConnection=new android.content.ServiceConnection() {
        @Override public void onServiceConnected(android.content.ComponentName name,android.os.IBinder binder) {
            pobService=new android.os.Messenger(binder);
            pobBinding=false;
            for (android.os.Message m:pobQueue) try {pobService.send(m);} catch (android.os.RemoteException ignored) {}
            pobQueue.clear();
        }
        @Override public void onServiceDisconnected(android.content.ComponentName name) {
            pobService=null;
            for (PobView v:pobWaiting) {v.running=false;v.error="計算程式停止了（可能記憶體不足），請再試一次";}
            pobWaiting.clear();
            if (pobRedraw!=null && shownPobTab==0) pobRedraw.run();
        }
    };

    /** Asks the calculator process; {@code change} = Config vars to set (may be empty). */
    private void pobCalc(PobView v,org.json.JSONObject change) {
        if (v.baseXml==null) {
            try {v.baseXml=PobCode.xml(v.code);} catch (java.io.IOException bad) {v.error=bad.getMessage();return;}
        }
        v.xml=v.selSpec<0?v.baseXml:PobCode.withActive(v.baseXml,v.selSpec,v.selSkill,v.selItem);
        String timeless=PobTimeless.socketed(v.xml);
        if (timeless!=null) {v.running=false;v.error=PobTimeless.message(timeless);return;}   // no calculator process needed
        android.os.Message m=android.os.Message.obtain(null,PobCalcService.CALC);
        android.os.Bundle data=new android.os.Bundle();
        data.putString("xml",v.xml);
        data.putString("config",change.toString());
        m.setData(data);
        m.replyTo=pobReplies;
        v.running=true;
        v.error=null;
        v.calcStart=android.os.SystemClock.elapsedRealtime();
        pobWaiting.add(v);
        if (pobService!=null) {
            try {pobService.send(m);return;} catch (android.os.RemoteException dead) {pobService=null;}
        }
        pobQueue.add(m);
        if (!pobBinding) {
            pobBinding=getContext().bindService(new Intent(getContext(),PobCalcService.class),pobConnection,Context.BIND_AUTO_CREATE);
            if (!pobBinding) {v.running=false;v.error="無法啟動計算程式";pobWaiting.remove(v);}
        }
    }

    private boolean pobReply(android.os.Message m) {
        PobView v=pobWaiting.peek();
        if (v==null) return true;
        android.os.Bundle data=m.getData();
        if (m.what==PobCalcService.STATUS) v.status=data.getString("status");
        else if (m.what==PobCalcService.RESULT) {
            pobWaiting.poll();
            v.running=false;
            v.status=null;
            if (data.getBoolean("ok")) {
                try {
                    v.outputs=new org.json.JSONObject(data.getString("outputs","{}"));
                    v.config=new org.json.JSONObject(data.getString("config","{}"));
                } catch (Exception bad) {v.error="結果格式錯誤";}
                v.mainSkill=data.getString("main","");
            } else v.error=data.getString("error","計算失敗");
            Diagnostics.record(getContext(),DiagnosticLog.Category.POB,v.error==null,android.os.SystemClock.elapsedRealtime()-v.calcStart,
                DiagnosticLog.Code.UNKNOWN,v.outputs==null?0:v.outputs.length());
        }
        if (!disposed && v==shownPob && shownPobTab==0 && pobRedraw!=null) pobRedraw.run();
        return true;
    }

    private static String number(double value) {
        if (Math.abs(value)>=1_000_000) return String.format(java.util.Locale.ROOT,"%.2fM",value/1_000_000);
        if (Math.abs(value)>=10_000) return String.format(java.util.Locale.ROOT,"%,.0f",value);
        if (value==Math.rint(value)) return String.format(java.util.Locale.ROOT,"%.0f",value);
        return String.format(java.util.Locale.ROOT,"%.2f",value);
    }

    private void pobDamage(PobView v) {
        String key=v.selSpec+"|"+v.selSkill+"|"+v.selItem;
        if (!key.equals(v.calcKey) && !v.running) {   // another tree / skill / item set was picked: calculate that one
            if (!v.calcKey.isEmpty()) {v.outputs=null;v.config=null;v.error=null;}
            v.calcKey=key;
        }
        if (v.outputs==null && !v.running && v.error==null) pobCalc(v,new org.json.JSONObject());
        if (v.running) addRow(content,label(v.status==null?"Path of Building 計算中…":v.status,14,GOLD,false));
        if (v.error!=null) {
            addRow(content,label(v.error,14,WARN,false));
            addRow(content,action("再算一次",()->{v.error=null;pobCalc(v,new org.json.JSONObject());pobRedraw.run();}));
        }
        if (v.outputs==null) {
            addRow(content,label("用 Path of Building 官方的計算程式在手機上算（第一次要準備約 1 分鐘，之後切換狀態約 1 秒）。",12,MUTED,false));
            return;
        }
        String skill=v.mainSkill.isEmpty()?v.build.mainSkill:v.mainSkill;
        addRow(content,label((skill.isEmpty()?"":zhName(v.names,skill).replaceAll("（.*）$","")+" · ")+"總 DPS "+number(v.outputs.optDouble("CombinedDPS",0)),18,GOLD,true));
        LinearLayout grid=null;
        int inRow=0;
        for (String[] o:PobLua.OUTPUTS) {
            if (o[0].equals("CombinedDPS") || !v.outputs.has(o[0])) continue;
            double value=v.outputs.optDouble(o[0],0);
            if (value==0 && !o[0].endsWith("Resist")) continue;
            if (grid==null || inRow==2) {grid=horizontal();addRow(content,grid);inRow=0;}
            TextView cell=label(o[1]+"  "+number(value),13,INK,false);
            grid.addView(cell,new LayoutParams(0,-2,1));
            inRow++;
        }
        // enemy type
        addRow(content,label("敵人",14,GOLD,true));
        String boss=v.config==null?"":v.config.optString("enemyIsBoss","");
        LinearLayout bosses=horizontal();
        for (String[] b:PobLua.BOSS) {
            Button pick=action(b[1],()->{
                if (v.running) return;
                try {pobCalc(v,new org.json.JSONObject().put("enemyIsBoss",b[0]));} catch (Exception ignored) {}
                pobRedraw.run();
            });
            pick.setPadding(0,0,0,0);
            pick.setBackground(shape(b[0].equals(boss)?GOLD:PANEL,LINE,7));
            pick.setTextColor(b[0].equals(boss)?BG:GOLD);
            LayoutParams p=new LayoutParams(0,dp(36),1);
            p.setMarginEnd(dp(3));
            bosses.addView(pick,p);
        }
        addRow(content,bosses);
        addRow(content,label("狀態（勾選後重算；感電以 30% 計）",14,GOLD,true));
        LinearLayout row=null;
        int n=0;
        for (String[] t:PobLua.TOGGLES) {
            if (row==null || n%2==0) {row=horizontal();addRow(content,row);}
            android.widget.CheckBox box=new android.widget.CheckBox(getContext());
            box.setText(t[1]);
            box.setTextColor(INK);
            box.setTextSize(13);
            box.setChecked(v.config!=null && v.config.optBoolean(t[0],false));
            box.setEnabled(!v.running);
            box.setOnCheckedChangeListener((view,on)->{
                try {
                    org.json.JSONObject change=new org.json.JSONObject().put(t[0],on);
                    if (t[0].equals("conditionEnemyShocked")) change.put("conditionShockEffect",on?30:0);
                    pobCalc(v,change);
                } catch (Exception ignored) {}
                pobRedraw.run();
            });
            row.addView(box,new LayoutParams(0,-2,1));
            n++;
        }
        addRow(content,label("計算：Path of Building Community（MIT），與電腦版同一套程式；角色本身在 PoB 設定的狀態會先帶入。",11,MUTED,false));
    }

    void disposePob() {
        if (pobService!=null || pobBinding) {
            try {getContext().unbindService(pobConnection);} catch (RuntimeException ignored) {}
            pobService=null;pobBinding=false;
        }
    }

    /** Horizontal chooser for specs / skill sets / item sets. */
    private void chooser(List<String> titles,int chosen,java.util.function.IntConsumer pick) {
        if (titles.size()<=1) return;
        HorizontalScrollView scrollRow=new HorizontalScrollView(getContext());
        scrollRow.setHorizontalScrollBarEnabled(false);
        LinearLayout row=horizontal();
        scrollRow.addView(row);
        for (int i=0;i<titles.size();i++) {
            int index=i;
            Button b=action(titles.get(i),()->pick.accept(index));
            b.setBackground(shape(i==chosen?GOLD:PANEL,LINE,7));
            b.setTextColor(i==chosen?BG:GOLD);
            LayoutParams p=new LayoutParams(-2,dp(36));
            p.setMarginEnd(dp(4));
            row.addView(b,p);
        }
        addRow(content,scrollRow);
    }

    private void pobTree(PobView v,int spec,int skillSet,int itemSet) {
        PobCode.Build build=v.build;
        if (build.specs.isEmpty()) {pobTreeZoom=false;showChrome(true);addRow(content,label("這份 PoB 沒有天賦樹資料。",14,MUTED,false));return;}
        boolean zoom=pobTreeZoom;
        Button zoomButton=action(zoom?"🔍 縮小（回到完整畫面）":"🔍 放大天賦樹",()->{
            pobTreeZoom=!pobTreeZoom;
            v.scrollY=0;
            renderPob(v,1,spec,skillSet,itemSet);
        });
        zoomButton.setBackground(shape(GOLD,LINE,7));
        zoomButton.setTextColor(BG);
        zoomButton.setTextSize(13);
        LinearLayout zoomRow=horizontal();
        zoomRow.addView(zoomButton,new LayoutParams(-1,dp(34)));
        addRow(content,zoomRow);
        List<String> titles=new ArrayList<>();
        for (PobCode.Spec s:build.specs) titles.add(s.title);
        if (!zoom) chooser(titles,spec,i->renderPob(v,1,i,skillSet,itemSet));
        PobCode.Spec current=build.specs.get(spec);
        PassiveTable.View view=v.tree.view(current,spec>0?build.specs.get(spec-1):null);
        String cls=current.classId>=0 && current.classId<PobCode.CLASSES.length?className(PobCode.CLASSES[current.classId]):"";
        // the ascendancy the build file names (PoB's own) wins over the one guessed from node ids: older passive data still files some
        // of 3.25's Warden nodes under the old Raider, so the title said Warden while this line said Raider
        String ascendancy=view.ascendancy.isEmpty()?"":!build.ascendancy.isEmpty()?build.ascendancy:view.ascendancy;
        if (!zoom) addRow(content,label(cls+(ascendancy.isEmpty()?"":" · "+className(ascendancy))+" · 天賦點 約 "+view.points
            +(current.treeVersion.isEmpty()?"":" · 樹版本 "+current.treeVersion.replace('_','.')),landscape()?12:14,INK,false));
        try {
            PassiveTable names=v.tree;
            // jewel radius rings as PoB draws them: the socket (or Impossible Escape's keystone) is the centre; no Radius line = no ring
            java.util.Map<Integer,int[]> radii=new java.util.LinkedHashMap<>();
            java.util.Map<Integer,JewelRadius> radiusOf=new java.util.HashMap<>();
            for (java.util.Map.Entry<Integer,String> socket:current.jewelText.entrySet()) {
                JewelRadius r=JewelRadius.of(socket.getValue(),current.treeVersion);
                if (r==null) continue;
                radiusOf.put(socket.getKey(),r);
                int centre=socket.getKey();
                if (r.keystone!=null) {
                    Integer key=null;
                    for (java.util.Map.Entry<Integer,PassiveTable.Node> n:names.nodes.entrySet())
                        if (n.getValue().english.trim().equalsIgnoreCase(r.keystone)) {key=n.getKey();break;}
                    if (key==null) continue;   // keystone not found: do not guess a centre
                    centre=key;
                }
                radii.put(centre,new int[]{r.inner,r.outer});
            }
            TreeMapView map=new TreeMapView(getContext(),TreeMapView.geometry(getContext()),new java.util.HashSet<>(current.nodes),current.jewels.keySet(),radii);
            TextView picked=label("拖曳／雙指縮放；點亮著的節點看名稱。"+(radii.isEmpty()?"":"金色圈＝珠寶作用範圍（同 PoB）。"),zoom?11:13,MUTED,false);
            List<TreeExtras.Row> extras=TreeExtras.rows(current,masteryEffects(),masteryZh());
            java.util.Map<Integer,TreeExtras.Row> extraAt=new java.util.HashMap<>();
            for (TreeExtras.Row r:extras) extraAt.put(r.nodeId,r);
            map.onPick(id->{
                PassiveTable.Node n=names.nodes.get(id);
                String jewel=current.jewels.get(id);
                JewelRadius range=radiusOf.get(id);
                TreeExtras.Row extra=extraAt.get(id);
                if (jewel!=null) picked.setText("珠寶：「"+jewel+"」"+(range!=null?"\n"+range.describe():"（這顆沒有作用範圍）"));
                else if (extra!=null) picked.setText(extraText(extra));
                else if (n==null) picked.setText("小天賦（節點 "+id+"）");
                else picked.setText(n.shown()+(n.zh.isEmpty()||n.english.trim().isEmpty()?"":"　"+n.english.trim()));
            });
            addRow(content,map);
            fitTreeMap(map,zoom);
            addRow(content,picked);
            if (zoom) return;   // 放大時只有樹（和下面一行點選說明），專精／紋身清單縮小後再看
            if (!extras.isEmpty()) {
                addRow(content,label(TreeExtras.summary(extras),15,GOLD,true));
                for (TreeExtras.Row r:extras) addRow(content,label(extraText(r),12,INK,false));
                boolean packed=!PobZhPack.tree(getContext()).isEmpty();
                addRow(content,action(packed?"重新匯入 PoB 繁中語言包":"匯入 PoB 繁中語言包（私人，只存在這支手機）",()->{
                    Intent open=new Intent(getContext(),PobZhImportActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                    getContext().startActivity(open);
                    Toast.makeText(getContext(),"選 tree.json 或整個語言包 ZIP；匯入後重新打開這個機體",Toast.LENGTH_LONG).show();
                }));
            }
        } catch (java.io.IOException | RuntimeException error) {
            addRow(content,label("天賦圖載入失敗："+error.getMessage(),13,MUTED,false));
        }
    }

    private boolean pobTreeZoom;   // 天賦樹「放大」：上方各列藏起來，樹撐滿浮窗

    private boolean landscape() {
        return getResources().getConfiguration().orientation==android.content.res.Configuration.ORIENTATION_LANDSCAPE;
    }

    /** 上方網址列（含拖動、最大化、收合、關閉）顯示或隱藏；隱藏時內容區也不留上邊距。 */
    private void showChrome(boolean show) {
        int want=show?VISIBLE:GONE;
        if (searchRow.getVisibility()!=want) searchRow.setVisibility(want);
        int top=show?dp(compact?2:7):0;
        if (scroll.getPaddingTop()!=top) scroll.setPadding(0,top,0,0);
    }

    /**
     * 天賦圖的高度跟著浮窗走：放大時＝內容區整個高度扣掉「縮小」鈕與一行說明；平常＝正方形，但橫屏時不超過內容區高度
     * （整張圖都看得到，不用先捲動）。浮窗被拉大拉小時會自動跟著調。
     */
    private void fitTreeMap(TreeMapView map,boolean zoom) {
        Runnable fit=()->{
            int h=scroll.getHeight()-scroll.getPaddingTop();
            if (h<=0 || map.getWidth()<=0) return;
            if (!zoom && !landscape()) {map.setFixedHeight(0);return;}   // 直屏平常：照舊正方形（直屏浮窗高度跟著內容走）
            int want=zoom?h-dp(34)-dp(36):Math.min(map.getWidth(),h-dp(8));
            map.setFixedHeight(Math.max(dp(zoom?160:200),want));
        };
        View.OnLayoutChangeListener follow=new View.OnLayoutChangeListener() {
            @Override public void onLayoutChange(View view,int l,int t,int r,int b,int ol,int ot,int or,int ob) {
                if (!map.isAttachedToWindow()) {scroll.removeOnLayoutChangeListener(this);return;}
                if (b-t!=ob-ot || r-l!=or-ol) view.post(fit);
            }
        };
        scroll.addOnLayoutChangeListener(follow);
        map.addOnLayoutChangeListener((view,l,t,r,b,ol,ot,or,ob)->{if (r-l!=or-ol) view.post(fit);});
        scroll.post(fit);
    }

    private static java.util.Map<Integer,TreeExtras.Effect> masteryEffectTable;
    private static java.util.Map<String,String> masteryZhTable;

    /** 專精／紋身的繁中：先用匯入的 PoB 語言包，沒有再用內附的 assets/itemdb/mastery-zh.tsv（poedb 專精頁，英文逐字對照）。 */
    private java.util.function.Function<String,String> masteryZh() {
        java.util.Map<String,String> pack=PobZhPack.tree(getContext());
        if (masteryZhTable==null) {
            java.util.Map<String,String> table=new java.util.HashMap<>();
            try (java.io.InputStream in=getContext().getAssets().open("itemdb/mastery-zh.tsv")) {table=TreeExtras.loadZh(in);}
            catch (java.io.IOException ignored) {}
            masteryZhTable=table;
        }
        java.util.Map<String,String> table=masteryZhTable;
        return english->{
            String z=pack.get(english);
            return z!=null && !z.trim().isEmpty()?z:table.get(english.trim());
        };
    }

    /** Mastery effects of the pinned PoB tree (assets/itemdb/mastery-effects.tsv, ~30 KB), loaded once. */
    private java.util.Map<Integer,TreeExtras.Effect> masteryEffects() throws java.io.IOException {
        if (masteryEffectTable==null) {
            try (java.io.InputStream in=getContext().getAssets().open("itemdb/mastery-effects.tsv")) {masteryEffectTable=TreeExtras.loadEffects(in);}
        }
        return masteryEffectTable;
    }

    /** 「專精｜Recovery Mastery」 + lines: Chinese (with the English under it) where the imported pack has it, else English marked 未收錄. */
    private static String extraText(TreeExtras.Row r) {
        StringBuilder b=new StringBuilder(r.kind).append("｜").append(r.titleZh!=null?r.titleZh+"（"+r.title+"）":r.title);
        for (int i=0;i<r.lines.size();i++) {
            String zh=r.linesZh.get(i);
            b.append("\n・").append(zh!=null?zh+"\n　"+r.lines.get(i):r.lines.get(i));
        }
        if (!r.translated()) b.append("\n（繁中未收錄，顯示 PoB 英文原文）");
        return b.toString();
    }

    /** 點寶石：展開中文名、等級品質、顏色、標籤（頁內展開，浮窗也能用）。官方繁中效果描述沒有收錄，明講而不編造。 */
    private String gemCardText(PobCode.Gem gem,GemInfo facts,String zhName) {
        StringBuilder text=new StringBuilder();
        text.append(zhName).append("（").append(gem.name).append("）\n");
        text.append(gem.support?"輔助寶石":"主動技能寶石").append("　等級 ").append(gem.level).append("／品質 ").append(gem.quality).append('\n');
        if (facts!=null) {
            text.append("顏色：").append(facts.colorName());
            if (!facts.tags.isEmpty()) text.append("　類型：").append(facts.tags);
            text.append("　最高等級 ").append(facts.maxLevel).append('\n');
        } else text.append("（這顆寶石沒有基本資料）\n");
        text.append("效果說明：官方繁中描述資料尚未收錄，不編造。");
        return text.toString();
    }

    private void pobSkills(PobView v,int spec,int skillSet,int itemSet) {
        PobCode.Build build=v.build;
        List<String> titles=new ArrayList<>();
        for (PobCode.Named<PobCode.SkillGroup> s:build.skillSets) titles.add(s.title);
        chooser(titles,skillSet,i->renderPob(v,2,spec,i,itemSet));
        if (build.skillSets.isEmpty()) {addRow(content,label("沒有技能資料。",14,MUTED,false));return;}
        for (PobCode.SkillGroup group:build.skillSets.get(skillSet).list) {
            boolean main=false;
            for (PobCode.Gem gem:group.gems) if (!gem.support && gem.name.equals(build.mainSkill)) main=true;
            LinearLayout card=new LinearLayout(getContext());
            card.setOrientation(VERTICAL);
            card.setBackground(shape(PANEL,main?GOLD:LINE,9));
            card.setPadding(dp(10),dp(6),dp(10),dp(8));
            String head=(main?"★ ":"")+(group.slot.isEmpty()?"技能":slotZh(group.slot))+(group.enabled?"":"（未啟用）");
            card.addView(label(head,12,main?GOLD:MUTED,true));
            List<PobCode.Gem> ordered=new ArrayList<>();   // active gems first: a support is never the group's heading
            for (PobCode.Gem gem:group.gems) if (!gem.support) ordered.add(gem);
            for (PobCode.Gem gem:group.gems) if (gem.support) ordered.add(gem);
            for (int i=0;i<ordered.size();i++) {
                PobCode.Gem gem=ordered.get(i);
                boolean first=i==0, last=i==ordered.size()-1;
                String name=zhName(v.names,gem.name).replaceAll("（.*）$","");
                String prefix=first?"":(last?"└─ ":"├─ ");
                android.text.SpannableStringBuilder line=new android.text.SpannableStringBuilder(prefix+name);
                int from=line.length();
                line.append("   ").append(String.valueOf(gem.level)).append("/").append(String.valueOf(gem.quality));
                line.setSpan(new android.text.style.RelativeSizeSpan(0.8f),from,line.length(),android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                line.setSpan(new android.text.style.ForegroundColorSpan(MUTED),from,line.length(),android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                GemInfo facts=GemInfo.find(getContext(),gem.name);
                TextView t=label("",first?17:14,facts!=null?facts.argb():gem.support?0xFFD9C7B4:INK,first && !gem.support);
                t.setText(line);
                LinearLayout gemRow=horizontal();
                TextView gemDetail=label(gemCardText(gem,facts,name),12,MUTED,false);
                gemDetail.setVisibility(GONE);
                gemDetail.setPadding(dp(44),0,0,dp(6));
                // a real touch target with a visible ▸／▾, so it is clear the row opens (實機：技能點不開)
                gemRow.setClickable(true);
                gemRow.setMinimumHeight(dp(44));
                TextView arrow=label("▸",14,MUTED,false);
                gemRow.setOnClickListener(view->{
                    boolean open=gemDetail.getVisibility()==GONE;
                    gemDetail.setVisibility(open?VISIBLE:GONE);
                    arrow.setText(open?"▾":"▸");
                });
                android.widget.ImageView gemIcon=iconView(iconUrl(v.names,gem.name),32);
                int size=first?36:28;
                LayoutParams iconParams=new LayoutParams(dp(size),dp(size));
                iconParams.setMarginEnd(dp(8));
                gemRow.addView(gemIcon,iconParams);
                gemRow.addView(t,new LayoutParams(0,-2,1));
                gemRow.addView(arrow,new LayoutParams(dp(24),-2));
                card.addView(gemRow);
                card.addView(gemDetail);
            }
            addRow(content,card);
        }
    }

    private static volatile ModTranslator modTranslator;

    private ModTranslator modTranslator() {
        ModTranslator t=modTranslator;
        if (t==null) {
            synchronized (ReaderView.class) {
                if (modTranslator==null) {
                    try {loadSearchLexicon(getContext());} catch (RuntimeException ignored) {}
                    modTranslator=new ModTranslator(SearchKnowledge.catalogZh(),SearchKnowledge.catalogEn());
                }
                t=modTranslator;
            }
        }
        return t;
    }

    private boolean pobZh() {return preferences.getBoolean("pob_zh",true);}

    /** Picture for a PoB item: the unique's own, else the base's (found inside a magic / normal item's name). */
    private static String itemIcon(StashAppraiser.Index names,PobCode.Item item,boolean unique) {
        String picture=iconUrl(names,unique?item.name:item.base);
        if (picture==null) picture=iconUrl(names,item.base);
        if (picture==null && names!=null) picture=iconUrl(names,names.baseInName(item.base));
        return picture;
    }

    /** The game's own picture for an item / gem name (the item data carries the image address), or null. */
    private static String iconUrl(StashAppraiser.Index names,String english) {
        String[] hit=byEnglish(names,english);
        return hit!=null && hit.length>3 && !hit[3].isEmpty()?hit[3]:null;
    }

    private android.widget.ImageView iconView(String url,int sizeDp) {
        android.widget.ImageView view=new android.widget.ImageView(getContext());
        view.setScaleType(android.widget.ImageView.ScaleType.FIT_CENTER);
        view.setAdjustViewBounds(true);
        if (url!=null) IconLoader.load(getContext(),url,view);
        return view;
    }

    /** PoB slot names in Chinese. */
    private static String slotZh(String slot) {
        String s=slot==null?"":slot.trim();
        switch (s) {
            case "Weapon 1": return "武器";
            case "Weapon 2": return "副手／第二武器";
            case "Weapon 1 Swap": return "切換武器";
            case "Weapon 2 Swap": return "切換副手";
            case "Helmet": return "頭盔";
            case "Body Armour": return "胸甲";
            case "Gloves": return "手套";
            case "Boots": return "鞋子";
            case "Amulet": return "項鍊";
            case "Ring 1": return "戒指（左）";
            case "Ring 2": return "戒指（右）";
            case "Ring 3": return "戒指（三）";
            case "Belt": return "腰帶";
            // other spellings seen in exported builds (實機：Head／Body／Arm 是英文)
            case "Head": case "Helm": return "頭盔";
            case "Body": case "Chest": return "胸甲";
            case "Arm": case "Arms": case "Hand": case "Hands": return "手套";
            case "Feet": case "Foot": return "鞋子";
            case "Neck": return "項鍊";
            case "Waist": return "腰帶";
            case "Weapon": case "Main Hand": return "武器";
            case "Offhand": case "Off Hand": case "Off-hand": case "Shield": return "副手";
            case "Quiver": return "箭袋";
            default:
                if (s.startsWith("Flask")) return "藥劑"+s.substring(5);
                if (s.startsWith("Jewel")) return "珠寶"+s.substring(5);
                if (s.startsWith("Abyssal Socket")) return "深淵插槽"+s.substring(14);
                if (s.startsWith("Ring")) return "戒指"+s.substring(4);
                return s.isEmpty()?"":"欄位 "+s;
        }
    }

    /** 裝備欄位排列（仿 Maxroll／pobb.in）：武器直立在左右、中間頭盔→項鍊→胸甲→腰帶、戒指／手套／鞋在兩側，藥劑一排；只放有裝備的格子，點一下在下方展開中文詞綴與查價。 */
    private View gearGrid(List<String> slots,List<View> rows,List<String> pictures,List<Integer> colors,java.util.function.IntConsumer opened) {
        LinearLayout grid=new LinearLayout(getContext());
        grid.setOrientation(VERTICAL);
        grid.setPadding(0,dp(4),0,dp(4));
        boolean[] used=new boolean[slots.size()];
        // 點格附近開詞綴卡（Work #7241484951）: the card opens right under the part of the grid the tile is in, not below everything
        java.util.Map<Integer,LinearLayout> near=new java.util.HashMap<>();
        java.util.function.IntConsumer place=index->{
            LinearLayout holder=near.get(index);
            View row=index>=0 && index<rows.size()?rows.get(index):null;
            if (holder==null || row==null || row.getParent()==holder) return;
            if (row.getParent() instanceof android.view.ViewGroup) ((android.view.ViewGroup)row.getParent()).removeView(row);
            LayoutParams p=new LayoutParams(-1,-2);
            p.topMargin=dp(4);p.bottomMargin=dp(4);
            holder.addView(row,p);
        };
        java.util.function.IntConsumer show=index->{
            boolean open=index>=0 && index<rows.size() && rows.get(index).getVisibility()==GONE;
            if (open) place.accept(index);
            for (int i=0;i<rows.size();i++) rows.get(i).setVisibility(i==index && open?VISIBLE:GONE);
            if (opened!=null) opened.accept(open?index:-1);
        };
        String[][][] columns={
            {{"Weapon 1","128"},{"Ring 1","56"},{"Gloves","76"}},
            {{"Helmet","76"},{"Amulet","52"},{"Body Armour","116"},{"Belt","52"}},
            {{"Weapon 2","128"},{"Ring 2","56"},{"Boots","76"}}};
        float[] weights={1f,1.25f,1f};
        LinearLayout body=new LinearLayout(getContext());
        body.setOrientation(HORIZONTAL);
        for (int c=0;c<3;c++) {
            LinearLayout column=new LinearLayout(getContext());
            column.setOrientation(VERTICAL);
            for (String[] spec:columns[c]) {
                int index=slots.indexOf(spec[0]);
                if (index<0) continue;
                used[index]=true;
                column.addView(gearTile(index,spec[0],slots,pictures,colors,show),new LayoutParams(-1,dp(Integer.parseInt(spec[1]))));
            }
            body.addView(column,new LayoutParams(0,-2,weights[c]));
        }
        grid.addView(body);
        LinearLayout underBody=section(grid);
        for (int i=0;i<slots.size();i++) if (used[i]) near.put(i,underBody);
        LinearLayout flasks=new LinearLayout(getContext());
        flasks.setOrientation(HORIZONTAL);
        int flaskCount=0;
        for (int n=1;n<=5;n++) {
            int index=slots.indexOf("Flask "+n);
            if (index<0) continue;
            used[index]=true;flaskCount++;
            flasks.addView(gearTile(index,"Flask "+n,slots,pictures,colors,show),new LayoutParams(0,dp(72),1));
        }
        if (flaskCount>0) {
            grid.addView(flasks);
            LinearLayout underFlasks=section(grid);
            for (int n=1;n<=5;n++) {int index=slots.indexOf("Flask "+n); if (index>=0) near.put(index,underFlasks);}
        }
        List<Integer> extras=new ArrayList<>();
        for (int i=0;i<slots.size();i++) if (!used[i]) extras.add(i);
        for (int start=0;start<extras.size();start+=5) {
            LinearLayout rowView=new LinearLayout(getContext());
            rowView.setOrientation(HORIZONTAL);
            for (int k=0;k<5;k++) {
                int index=start+k<extras.size()?extras.get(start+k):-1;
                rowView.addView(index>=0?gearTile(index,slots.get(index),slots,pictures,colors,show):new View(getContext()),new LayoutParams(0,dp(60),1));
            }
            grid.addView(rowView);
            LinearLayout underRow=section(grid);
            for (int k=0;k<5 && start+k<extras.size();k++) near.put(extras.get(start+k),underRow);
        }
        for (int i=0;i<rows.size();i++) if (rows.get(i).getVisibility()==VISIBLE) place.accept(i);   // the card open before 查價, back in place
        return grid;
    }

    /** An empty slot in the gear grid where the card of a tile above opens. */
    private LinearLayout section(LinearLayout grid) {
        LinearLayout holder=new LinearLayout(getContext());
        holder.setOrientation(VERTICAL);
        grid.addView(holder,new LayoutParams(-1,-2));
        return holder;
    }

    private View gearTile(int index,String slot,List<String> slots,List<String> pictures,List<Integer> colors,java.util.function.IntConsumer show) {
        FrameLayout cell=new FrameLayout(getContext());
        cell.setPadding(dp(2),dp(2),dp(2),dp(2));
        if (slot.isEmpty()) return cell;
        TextView back=label(index>=0 && pictures.get(index)!=null?"":slotZh(slot),11,MUTED,false);
        back.setGravity(android.view.Gravity.CENTER);
        back.setBackground(shape(PANEL,LINE,8));
        cell.addView(back,new FrameLayout.LayoutParams(-1,-1));
        if (index>=0) {
            back.setBackground(shape(PANEL,colors.get(index),8));
            android.widget.ImageView icon=iconView(pictures.get(index),52);
            icon.setPadding(dp(3),dp(3),dp(3),dp(3));
            cell.addView(icon,new FrameLayout.LayoutParams(-1,-1));
            cell.setOnClickListener(view->show.accept(index));
        }
        return cell;
    }

    private void pobItems(PobView v,int spec,int skillSet,int itemSet,Runnable self) {
        PobCode.Build build=v.build;
        List<String> titles=new ArrayList<>();
        for (PobCode.Named<PobCode.Item> s:build.itemSets) titles.add(s.title);
        chooser(titles,itemSet,i->renderPob(v,3,spec,skillSet,i));
        if (build.itemSets.isEmpty()) {addRow(content,label("沒有裝備資料。",14,MUTED,false));return;}
        boolean zhOn=pobZh();
        Button zhToggle=action(zhOn?"中文化：開（按一下改看英文原文）":"中文化：關（按一下改看中文）",()->{preferences.edit().putBoolean("pob_zh",!zhOn).apply();self.run();});
        addRow(content,zhToggle);
        ModTranslator translator=zhOn?modTranslator():null;
        List<TradeFinder.Item> priced=new ArrayList<>();
        final LinearLayout detail=new LinearLayout(getContext());
        detail.setOrientation(VERTICAL);
        final List<String> slotOrder=new ArrayList<>();
        final List<View> detailRows=new ArrayList<>();
        final List<String> tilePictures=new ArrayList<>();
        final List<Integer> tileColors=new ArrayList<>();
        for (PobCode.Item item:build.itemSets.get(itemSet).list) {
            LinearLayout row=new LinearLayout(getContext());
            row.setOrientation(VERTICAL);
            row.setBackground(shape(PANEL,LINE,9));
            row.setPadding(dp(10),dp(6),dp(10),dp(8));
            TradeFinder.Item unique=item.rarity.equalsIgnoreCase("UNIQUE")?v.uniques.byRef.get(TradeFinder.norm(item.name.replaceFirst("^(?i)Foulborn\\s+",""))):null;
            String picture=itemIcon(v.names,item,unique!=null);
            int rarityColor=item.rarity.equalsIgnoreCase("UNIQUE")?0xFFE8A04C:item.rarity.equalsIgnoreCase("RARE")?0xFFF2DC6B:item.rarity.equalsIgnoreCase("MAGIC")?0xFF9BA8FF:INK;
            LinearLayout header=horizontal();
            LinearLayout headText=new LinearLayout(getContext());
            headText.setOrientation(VERTICAL);
            android.widget.ImageView picView=iconView(picture,52);
            header.addView(picView,new LayoutParams(dp(52),dp(52)));
            headText.setPadding(dp(8),0,0,0);
            headText.addView(label(slotZh(item.slot),12,MUTED,true));
            String title=unique!=null?unique.name+"（"+item.name+"）":item.name;
            headText.addView(label(title,16,rarityColor,true));
            if (!item.base.isEmpty() && !item.base.equals(item.name)) {
                String[] baseHit=zhOn && v.names!=null?v.names.byEn.get(StashAppraiser.key(item.base)):null;
                headText.addView(label(baseHit!=null?baseHit[2]+"（"+item.base+"）":item.base,13,MUTED,false));
            }
            header.addView(headText,new LayoutParams(0,-2,1));
            row.addView(header);
            StringBuilder shown=new StringBuilder();
            for (String raw:item.lines) {
                String zhLine=translator!=null?translator.translate(raw):null;
                shown.append(shown.length()==0?"":"\n").append(zhLine!=null?zhLine:raw);
            }
            TextView mods=label(shown.toString(),13,INK,false);
            mods.setPadding(0,dp(4),0,dp(2));
            row.addView(mods);
            header.setOnClickListener(view->mods.setVisibility(mods.getVisibility()==GONE?VISIBLE:GONE));
            if (unique!=null) priced.add(unique);
            int rowIndex=detailRows.size();
            row.addView(action("💰 查價／買裝",()->{
                PobPricing.Result priceResult=PobPricing.plan(item,v.uniques,modTranslator());
                v.openRow=rowIndex;v.scrollY=scroll.getScrollY();v.scrollTab=3;
                // the 買裝 page's 上一頁 uses finderBack (it was null → went home and the build was gone): back to this build, same place
                Runnable backToBuild=()->{finderBack=null;v.scrollTab=3;renderPob(v,3,spec,skillSet,itemSet);};
                finderBack=backToBuild;
                priceBack=backToBuild;
                String forNote=priceResult.note+(priceResult.unmapped.isEmpty()?"":"\n未對應：\n"+String.join("\n",priceResult.unmapped));
                showPlan(priceResult.sentence,priceResult.plan,forNote);
            }),new LayoutParams(-2,dp(38)));
            row.setVisibility(GONE);
            detail.addView(row);
            slotOrder.add(item.slot==null?"":item.slot.trim());
            detailRows.add(row);
            tilePictures.add(picture);
            tileColors.add(rarityColor);
        }
        if (v.openRow>=0 && v.openRow<detailRows.size()) detailRows.get(v.openRow).setVisibility(VISIBLE);   // the item that was open before 查價
        addRow(content,gearGrid(slotOrder,detailRows,tilePictures,tileColors,i->v.openRow=i));
        addRow(content,detail);
        if (priced.isEmpty()) return;
        TextView total=label("",15,GOLD,true);
        addRow(content,action("整套傳奇估價（poe.ninja，"+priced.size()+" 件）",()->{
            total.setText("查詢中…");
            org.json.JSONArray list=new org.json.JSONArray();
            try {for (TradeFinder.Item u:priced) list.put(new org.json.JSONObject().put("ns","UNIQUE").put("name",u.ref));}
            catch (Exception impossible) {return;}
            appraiser().ninjaMany(realm(),league().isEmpty()?"Standard":league(),list,(result,error)->{
                if (disposed) return;
                if (error!=null || !result.optBoolean("ok")) {total.setText("poe.ninja 查不到："+(error!=null?error:result.optString("error")));return;}
                double chaos=0;int missing=0;
                org.json.JSONArray prices=result.optJSONArray("prices");
                for (int i=0;prices!=null && i<prices.length();i++) {
                    org.json.JSONObject p=prices.optJSONObject(i);
                    if (p==null || p.isNull("chaos")) missing++; else chaos+=p.optDouble("chaos");
                }
                double rate=result.optDouble("divineRate",0);
                total.setText(String.format(java.util.Locale.ROOT,"傳奇合計 ≈ %s%,.0f C%s（%s）",
                    rate>1?String.format(java.util.Locale.ROOT,"%.1f D / ",chaos/rate):"",chaos,
                    missing>0?"，"+missing+" 件查不到":"",(result.optBoolean("intl")?"國際服 ":"")+result.optString("league")));
            });
        }));
        addRow(content,total);
    }

    /** 筆記的上色版：PoB 的 ^ 顏色碼變成文字顏色（太暗的看不見就用預設色）。 */
    private CharSequence colouredNotes(String notes) {
        android.text.SpannableStringBuilder text=new android.text.SpannableStringBuilder();
        for (PobCode.Run run:PobCode.noteRuns(notes)) {
            int from=text.length();
            text.append(run.text);
            // PoB's black / very dark codes are unreadable on the dark panel: keep the default colour.
            if (run.color!=0 && (android.graphics.Color.red(run.color)+android.graphics.Color.green(run.color)+android.graphics.Color.blue(run.color))>120)
                text.setSpan(new android.text.style.ForegroundColorSpan(run.color),from,text.length(),android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        }
        return text;
    }

    private java.io.File notesDir() {return new java.io.File(getContext().getFilesDir(),"pob-notes");}

    /** 這份筆記目前看中文還是英文（跟著筆記內容存，預設：有翻譯就看中文）。 */
    private boolean notesInChinese(String notes) {
        return !"en".equals(getContext().getSharedPreferences("pob_notes",Context.MODE_PRIVATE).getString("lang_"+PobNotesTranslator.hash(notes),"zh"));
    }

    private void setNotesLanguage(String notes,boolean chinese) {
        getContext().getSharedPreferences("pob_notes",Context.MODE_PRIVATE).edit().putString("lang_"+PobNotesTranslator.hash(notes),chinese?"zh":"en").apply();
    }

    /** 目前畫面上的筆記（翻譯完成時，還在看這份筆記才重畫；已經切到別頁就只存檔）。 */
    private View notesShown;

    private void pobNotes(PobView v) {
        String notes=v.build.notes;
        if (notes.trim().isEmpty()) {addRow(content,label("作者沒有寫筆記。",14,MUTED,false));return;}
        boolean english=PobNotesTranslator.english(notes);
        String[] saved=english?PobNotesTranslator.load(notesDir(),notes):null;
        boolean chinese=saved!=null && notesInChinese(notes);
        TextView view=label("",14,INK,false);
        view.setText(colouredNotes(chinese?saved[0]:notes));
        view.setTextIsSelectable(true);
        if (english) {
            LinearLayout tools=horizontal();
            if (v.translating) {
                Button wait=action(v.notesProgress.isEmpty()?"翻譯中…":v.notesProgress,()->{});
                wait.setEnabled(false);
                tools.addView(wait,new LayoutParams(0,dp(44),1));
            } else if (saved!=null) {
                Button flip=action(chinese?"▶ 中文 ｜ 英文":"中文 ｜ ▶ 英文",()->{setNotesLanguage(notes,!chinese);redrawNotes(v);});
                tools.addView(flip,new LayoutParams(0,dp(44),1));
                Button again=action("重翻",()->{PobNotesTranslator.forget(notesDir(),notes);translateNotes(v,notes);});
                again.setTextSize(11);
                tools.addView(again,new LayoutParams(dp(52),dp(44)));
            } else {
                tools.addView(action("🌐 翻譯備註",()->{
                    if (BuyAi.anyConfigured(getContext())) translateNotes(v,notes);
                    else shareNotesToTranslator(notes);   // 沒有任何 AI 鑰匙：照舊交給手機上的翻譯 App
                }),new LayoutParams(0,dp(44),1));
            }
            Button copy=action("複製原文",()->{
                ClipboardManager clipboard=(ClipboardManager)getContext().getSystemService(Context.CLIPBOARD_SERVICE);
                if (clipboard!=null) clipboard.setPrimaryClip(android.content.ClipData.newPlainText("PoB 備註",PobCode.plainNotes(notes)));
                Toast.makeText(getContext(),"已複製備註原文",Toast.LENGTH_SHORT).show();
            });
            tools.addView(copy,new LayoutParams(0,dp(44),1));
            addRow(content,tools);
            if (v.notesError!=null) {
                TextView why=label("翻譯沒有完成："+v.notesError+"\n（下面保留原文，可以再按一次或換一家 AI）",12,GOLD,false);
                why.setTextIsSelectable(true);
                addRow(content,why);
            } else if (saved==null) {
                addRow(content,label(BuyAi.anyConfigured(getContext())
                    ?"英文備註：按「翻譯備註」用「AI 設定」選的 AI 在這裡直譯成中文（只翻譯，不加建議或總結）；翻好會存起來，下次直接看。"
                    :"英文備註：還沒有 AI 鑰匙，按「翻譯備註」會交給手機上的翻譯 App；這裡保留原文。",12,MUTED,false));
            } else if (chinese) {
                addRow(content,label("AI 直譯"+(saved[1].isEmpty()?"":"（"+saved[1]+"）")+"：專有名詞以台服名稱為準，有疑問可切回英文對照。",11,MUTED,false));
            }
        }
        addRow(content,view);
        notesShown=view;
    }

    private void shareNotesToTranslator(String notes) {
        Intent send=new Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT,PobCode.plainNotes(notes));
        Intent chooser=Intent.createChooser(send,"用哪個 App 翻譯？（Google 翻譯等）").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        try {getContext().startActivity(chooser);} catch (RuntimeException failure) {Toast.makeText(getContext(),"找不到可以翻譯的 App。",Toast.LENGTH_LONG).show();}
    }

    /** 還在看這份機體的筆記分頁才重畫（保留捲動位置）。 */
    private void redrawNotes(PobView v) {
        if (disposed) return;
        View shown=notesShown;
        if (shownPob==v && shownPobTab==4 && shown!=null && shown.getParent()!=null && pobRedraw!=null) pobRedraw.run();
    }

    /** 用「AI 設定」選的 AI 原地直譯（背景執行；翻譯中鎖住按鈕；失敗只顯示白話原因，原文不動）。 */
    private void translateNotes(PobView v,String notes) {
        if (v.translating) return;
        v.translating=true;
        v.notesError=null;
        v.notesProgress="";
        redrawNotes(v);
        Context context=getContext().getApplicationContext();
        java.io.File dir=notesDir();
        StashAppraiser.Index names=v.names;
        Thread worker=new Thread(()->{
            String error=null;
            try {
                // 先清掉行內顏色碼（只留換行與排版），再按行切成每批約 25～30 行依序翻、照順序接回
                String plain=PobNotesTranslator.clean(notes);
                List<String[]> glossary=PobNotesTranslator.glossary(plain,en->{
                    String[] hit=byEnglish(names,en);
                    return hit==null?null:hit[2];
                },80);
                List<String> parts=PobNotesTranslator.batches(plain);
                StringBuilder out=new StringBuilder();
                String by="";
                for (int i=0;i<parts.size();i++) {
                    String progress="翻譯中 "+(i+1)+"/"+parts.size()+"…";
                    post(()->{v.notesProgress=progress;redrawNotes(v);});
                    String batch=parts.get(i);
                    String text;
                    if (latinCount(batch)==0) text=batch;   // 整批沒有英文（空行、數字、網址以外的中文）：照抄，不花錢
                    else {
                        String[] answer=BuyAi.translateChain(context,PobNotesTranslator.system(),PobNotesTranslator.prompt(batch,glossary,i,parts.size()));
                        by=BuyAi.label(answer[0]);
                        text=PobNotesTranslator.cleanReply(answer[1]);
                        if (PobNotesTranslator.untranslated(batch,text)) {   // 還殘留大量英文：這一批自動重翻一次
                            String retry=progress.replace("…","（重翻漏掉的英文）…");
                            post(()->{v.notesProgress=retry;redrawNotes(v);});
                            String[] again=BuyAi.translateChain(context,PobNotesTranslator.system(),PobNotesTranslator.retryPrompt(batch,glossary,i,parts.size()));
                            String second=PobNotesTranslator.cleanReply(again[1]);
                            if (!second.isEmpty()) {text=second;by=BuyAi.label(again[0]);}
                        }
                    }
                    if (i>0) out.append("\n");
                    out.append(text);
                }
                PobNotesTranslator.save(dir,notes,out.toString(),by);
                context.getSharedPreferences("pob_notes",Context.MODE_PRIVATE).edit().putString("lang_"+PobNotesTranslator.hash(notes),"zh").apply();
            } catch (Throwable failed) {
                error=failed instanceof OutOfMemoryError?"手機記憶體不夠，請關掉其他 App 再試":failed.getMessage()==null?failed.getClass().getSimpleName():failed.getMessage();
            }
            String why=error;
            post(()->{
                v.translating=false;
                v.notesError=why;
                v.notesProgress="";
                View shown=notesShown;
                if (shownPob==v && shownPobTab==4 && shown!=null && shown.getParent()!=null) redrawNotes(v);
                else if (!disposed) {
                    try {Toast.makeText(getContext(),why==null?"PoB 筆記翻好了（回到「筆記」就能看）":"PoB 筆記翻譯沒有完成："+why,Toast.LENGTH_LONG).show();}
                    catch (RuntimeException ignored) {}
                }
            });
        },"pob-notes-translate");
        try {worker.start();}
        catch (Throwable cannot) {v.translating=false;v.notesError="手機現在沒辦法開新的工作";redrawNotes(v);}
    }

    private static int latinCount(String s) {
        int n=0;
        for (int i=0;i<s.length();i++) {char ch=s.charAt(i);if ((ch>='a'&&ch<='z')||(ch>='A'&&ch<='Z')) n++;}
        return n;
    }

    // ---------------------------------------------------------------- 聊天

    private ChatSession chat;
    private LinearLayout chatList;
    /** Kept across opening other pages from the chat, so 「上一頁」 comes back to the conversation. */
    private ChatSession lastChat;

    void startChat() {startChat(lastChat==null?new ChatSession():lastChat);}

    private void startChat(ChatSession session) {
        endInput();
        resetRequest();
        cancelLookup();
        clear();
        chat=session;
        lastChat=session;
        backBar(this::home);
        addRow(content,label("和 Claude 聊天",19,INK,true));
        addRow(content,label("用你的金鑰（Haiku，每句約 NT$0.01）。人格卡在「設定 → 截圖 AI 查價」可以改。",12,MUTED,false));
        chatList=new LinearLayout(getContext());
        chatList.setOrientation(VERTICAL);
        addRow(content,chatList);
        if (session.turns.isEmpty()) chatBubble("assistant","有什麼想問的？查價、找東西、遊戲機制都可以問我。",null,null,null);
        for (ChatSession.Turn turn:session.turns) {
            ChatSession.Reply shown=turn.role.equals("assistant")?ChatSession.parse(turn.text,null):null;
            chatBubble(turn.role,shown==null?turn.text:shown.text,shown==null?null:shown.action,shown==null?null:shown.actionText,null);
        }
        if (!session.turns.isEmpty()) addRow(content,action("清除對話",()->{lastChat=null;startChat(new ChatSession());}));
        query.setText("");
        query.setHint("跟 Claude 說話…");
        beginInput();
    }

    private void chatBubble(String role,String text,String action,String actionText,String cost) {
        if (chatList==null) return;
        boolean mine=role.equals("user");
        LinearLayout box=new LinearLayout(getContext());
        box.setOrientation(VERTICAL);
        box.setPadding(dp(9),dp(6),dp(9),dp(7));
        box.setBackground(shape(mine?LINE:PANEL,mine?LINE:GOLD,10));
        if (!text.isEmpty()) {
            TextView words=label(text,15,INK,false);
            words.setTextIsSelectable(true);
            box.addView(words);
        }
        if (action!=null) {
            ChatSession session=chat;
            String sentence=(action.equals("price")?"幫我查 ":"幫我找 ")+actionText;
            Button go=action((action.equals("price")?"查價：":"找交易：")+actionText,()->{
                endInput();
                lastChat=session;
                finderBack=()->startChat(session);
                finder(sentence);
            });
            go.setBackground(shape(GOLD,LINE,7));
            go.setTextColor(BG);
            box.addView(go,new LayoutParams(-1,dp(38)));
        }
        if (cost!=null) box.addView(label(cost,11,MUTED,false));
        LayoutParams params=new LayoutParams(-1,-2);
        params.topMargin=dp(5);
        if (mine) params.setMarginStart(dp(36)); else params.setMarginEnd(dp(24));
        chatList.addView(box,params);
        scroll.post(()->scroll.fullScroll(FOCUS_DOWN));
    }

    private void sendChat(String message) {
        ChatSession session=chat;
        query.setText("");
        chatBubble("user",message,null,null,null);
        TextView waiting=label("Claude 思考中…",13,MUTED,false);
        chatList.addView(waiting);
        Context context=getContext();
        lookupIo.execute(()->{
            ChatSession.Reply reply=null;
            String error=null;
            try {reply=session.send(context,message);}
            catch (Exception failure) {error=failure.getMessage()==null?failure.getClass().getSimpleName():failure.getMessage();}
            ChatSession.Reply done=reply;
            String problem=error;
            post(()->{
                if (disposed || chat!=session || chatList==null) return;
                chatList.removeView(waiting);
                if (problem!=null) {chatBubble("assistant","（沒送出）"+problem,null,null,null);return;}
                chatBubble("assistant",done.text,done.action,done.actionText,
                    String.format(java.util.Locale.ROOT,"Haiku · %.1f 秒 · 約 NT$%.3f",done.usage.millis/1000.0,ClaudeVision.costTwd(done.usage)));
            });
        });
    }

    /** Desk pet → 交易網頁 (current server and league). */
    void openTradeHome() {openTradeWeb(tradeHome(),this::home);}

    private void home() {
        pobTreeZoom=false;   // 回首頁：下次打開天賦樹是完整畫面
        chronicleMode=false;
        chronicleTrail=false;
        resetRequest();
        cancelLookup();
        clear();
        searchKeyword="";
        setPriceMode(false);
        // the same six entries as the pet ring, so the app and the floating window match
        Runnable price=()->{if (compact && snapshotAction!=null) openPrice(); else enterPrice();};
        Runnable settings=this::openSettings;   // 浮窗：在視窗裡顯示設定
        Runnable motions=()->getContext().startActivity(new Intent(getContext(),PetSettingsActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        String[][] entries={{"📖","編年史"},{"💰","查價"},{"🛒","買裝"},{"🎭","動作"},{"⚔️","機體"},{"⚙️","設定"}};
        Runnable[] runs={this::openChronicle,price,this::startFinder,motions,this::openCharacter,settings};
        LinearLayout grid=null;
        for (int i=0;i<entries.length;i++) {
            if (i%3==0) {grid=horizontal();addRow(content,grid);}
            Button b=action(entries[i][0]+"\n"+entries[i][1],runs[i]);
            b.setTextSize(15);
            b.setLineSpacing(0,1.05f);
            android.graphics.drawable.GradientDrawable bg=new android.graphics.drawable.GradientDrawable(
                android.graphics.drawable.GradientDrawable.Orientation.TL_BR,new int[]{0xFF5A3A2E,0xFF2A1C19});
            bg.setCornerRadius(dp(14));
            bg.setStroke(dp(2),GOLD);
            b.setBackground(bg);
            b.setTextColor(0xFFFFE9D4);
            LayoutParams cell=new LayoutParams(0,dp(compact?64:76),1);
            if (i%3!=2) cell.setMarginEnd(dp(5));
            grid.addView(b,cell);
        }
        Button tradeHome=action("🌐  交易網站首頁",()->openTradeWeb(tradeHome(),this::home));
        addRow(content,tradeHome);
        if (compact) return;
        LinearLayout top = horizontal();
        TextView title = label("最近開過",17,INK,true);
        top.addView(title,new LayoutParams(0,-2,1));
        top.addView(action("自訂資料",this::managePersonalEntries),new LayoutParams(dp(83),dp(40)));
        Button favoritesButton=action("☆",this::favorites);
        favoritesButton.setContentDescription("收藏");
        favoritesButton.setTextSize(18);
        top.addView(favoritesButton,new LayoutParams(dp(50),dp(40)));
        addRow(content,top);
        savedRows("recent",this::home);
    }

    // ---------------------------------------------------------------- 攻略閱讀（GuideSourcePanel）

    /** A build guide link (Mobalytics / Maxroll / Pohx): the native reader with stage switching and PoB import. */
    private void showGuide(GuideDocument.Source source,Runnable back) {
        endInput();
        resetRequest();
        cancelLookup();
        clear();
        backBar(back);
        addRow(content,new GuideSourcePanel(getContext(),source,guideActions(source,back)));
    }

    private GuideReaderPanel.Actions guideActions(GuideDocument.Source source,Runnable back) {
        Runnable again=()->showGuide(source,back);
        return new GuideReaderPanel.Actions() {
            @Override public void openOriginal(String url) {openTradeWeb(url,again);}
            @Override public void importPob(String codeOrLink) {importGuidePob(codeOrLink,null);}
            @Override public void importGuideStage(String codeOrLink,String heading) {importGuidePob(codeOrLink,heading);}
            @Override public void pasteOriginal() {pasteGuide(source,again);}
            @Override public void saveReading(GuideProgress.Saved saved) {GuideProgress.remember(getContext(),saved);}
        };
    }

    private void importGuidePob(String codeOrLink,String stage) {
        endInput();
        if (PobCode.looksLikeCode(codeOrLink)) showPob(codeOrLink.trim(),stage);
        else if (PobSources.rawUrl(codeOrLink)!=null) importPob(codeOrLink.trim(),stage);
        else Toast.makeText(getContext(),"這個 PoB 連結不在支援的分享站清單內，請在原站按 Copy PoB。",Toast.LENGTH_LONG).show();
    }

    /** The player pastes the guide text they want to read (## headings split the stages). Nothing is read unless they press the button. */
    private void pasteGuide(GuideDocument.Source source,Runnable again) {
        readClipboard(text->pasteGuide(source,again,text));
    }

    private void pasteGuide(GuideDocument.Source source,Runnable again,String text) {
        if (text.trim().isEmpty()) {
            Toast.makeText(getContext(),"讀不到剪貼簿：先在原站複製攻略文字，再按「貼上」；若仍讀不到，點一下浮窗本體再按一次。",Toast.LENGTH_LONG).show();
            return;
        }
        final GuideDocument document;
        try {document=GuideDocument.fromPaste(source,"",null,null,null,text.toString());}
        catch (IllegalArgumentException tooBig) {Toast.makeText(getContext(),tooBig.getMessage(),Toast.LENGTH_LONG).show();return;}
        clear();
        backBar(again);
        GuideProgress.Saved previous=null;
        for (GuideProgress.Saved saved:GuideProgress.list(getContext())) if (source!=null && saved.source.url.equals(source.url)) previous=saved;
        addRow(content,new GuideReaderPanel(getContext(),document,previous,guideActions(source,again)));
    }

    private void submit() {
        if (priceMode) {returnToDatabase();return;}
        String term = query.getText().toString().trim();
        if (term.isEmpty()) { beginInput(); return; }
        if (finderInput) {finderInput=false;finderAuto(term);return;}
        if (craftTargetSearch!=null) {
            java.util.function.Consumer<String> search=craftTargetSearch;
            craftTargetSearch=null;
            endInput();
            search.accept(term);
            return;
        }
        if (chat!=null) {sendChat(term);return;}
        if (PobCode.looksLikeCode(term)) {endInput();showPob(term);return;}
        if (PobSources.rawUrl(term)!=null) {endInput();importPob(term);return;}
        GuideDocument.Source guide=GuideDocument.source(term);
        if (guide!=null && guide.provider!=GuideDocument.Provider.POBBIN) {showGuide(guide,this::startCharacter);return;}
        if (PobSources.pageHost(term)) {endInput();openTradeWeb(term.trim(),this::startCharacter);return;}
        if (!chronicleMode && TradeFinder.isFindRequest(term)) {endInput();finderBack=null;finder(term);return;}
        if (ReaderTerms.priceQuestion(term)) {enterPrice();return;}
        // 主畫面／買裝：打字送出一律是買裝。編年史模式：只查本地編年史，絕不呼叫買裝 AI
        if (!chronicleMode && atlas==null && tradeBox==null && !isArticleLink(term)) {endInput();finderBack=null;finder(term);return;}
        TopicCatalog.Topic topic=TopicCatalog.find(term);
        if (topic!=null && atlas==null && tradeBox==null) {
            endInput();
            showChronicle(topic.id,this::home);
            return;
        }
        endInput();
        if (atlas!=null) {searchAtlas(term);return;}
        if (tradeBox!=null) {tradeHints(term);return;}
        if (isArticleLink(term)) {
            cancelLookup();
            searchKeyword="";
            String address = term.replaceFirst("(?i)^https?://","");
            open("https://" + address,this::home);
        } else find(term);
    }

    private boolean isArticleLink(String term) {
        return term.matches("(?is)^(https?://)?poedb\\.tw/.*");
    }

    private void find(String term) {find(term,term);}

    private void find(String term,String keyword) {
        chronicleMode=true;
        chronicleTrail=true;
        if (term!=null && !term.trim().isEmpty() && term.length()<200) preferences.edit().putString("last_chronicle","find:"+term.trim()).apply();
        searchKeyword=keyword;
        resetRequest();
        cancelLookup();
        List<Poedb.Entry> local=personal.findEntries(term);
        local.addAll(Poedb.localCatalog(term));
        Lookup next=new Lookup(term,keyword,local,searchMode());
        lookup=next;
        showLookup(next);
        boolean exact = local.stream().anyMatch(entry->ReaderTerms.exact(entry,Poedb.norm(term)));
        if (next.mode!=ReaderTerms.AI && !ReaderTerms.needsAnalysis(term)
            && !ReaderTerms.needsCurrentSource(term) && (exact || PlayerTerms.resolve(term)!=null || AffixCatalog.resolve(term)!=null)) {
            next.found=new Poedb.SearchResults(new ArrayList<>(),false);
            renderLookupTab(next);
            return;
        }
        lookupPoedb(next);
    }

    private void lookupPoedb(Lookup state) {
        state.poedbError=null;
        renderLookupTab(state);
        state.poedbRequest=lookupIo.submit(()->{
            try {
                Poedb.SearchResults found=Poedb.search(Poedb.retrievalTerm(state.term));
                post(()->{
                    if (lookup!=state || disposed) return;
                    state.found=found;
                    completeFreeSearch(state,found.limited);
                });
            } catch (Exception error) {
                post(()->{
                    if (lookup!=state || disposed) return;
                    state.poedbError="編年史目前無法完成查詢。";
                    completeFreeSearch(state,true);
                });
            }
        });
    }

    private void completeFreeSearch(Lookup state,boolean limited) {
        List<Poedb.Entry> found=state.found==null?java.util.Collections.emptyList():state.found.entries;
        renderLookupTab(state);
    }

    private void cancelLookup() {
        if (lookup==null) return;
        if (lookup.poedbRequest!=null) lookup.poedbRequest.cancel(true);
        lookup=null;
    }

    private void showLookup(Lookup state) {
        if (lookup!=state) {home();return;}
        resetRequest();
        clear();
        searchKeyword=state.keyword;
        LinearLayout nav=backBar(this::home);
        nav.addView(action("收藏清單",this::favorites),new LayoutParams(-2,dp(37)));
        query.setText(state.term);
        addRow(content,label(state.term,17,INK,true));
        LinearLayout tabs=horizontal();
        state.poedbTab=action("資料",()->renderLookupTab(state));
        tabs.addView(state.poedbTab,new LayoutParams(0,dp(39),1));
        Button mode=action(ReaderTerms.MODES[searchMode()]+" ▾",()->{});
        mode.setOnClickListener(view->chooseSearchMode(view));
        tabs.addView(mode,new LayoutParams(-2,dp(39)));
        addRow(content,tabs);
        state.panel=new LinearLayout(getContext());
        state.panel.setOrientation(VERTICAL);
        addRow(content,state.panel);
        renderLookupTab(state);
    }

    private void renderLookupTab(Lookup state) {
        LinearLayout panel=state.panel;
        if (panel==null || panel.getParent()!=content) return;
        state.poedbTab.setBackground(shape(GOLD,LINE,7));
        state.poedbTab.setTextColor(BG);
        panel.removeAllViews();
        Runnable back=()->showLookup(state);
        if (!state.local.isEmpty()) addRow(panel,label("本地資料",13,GOLD,true));
        for (Poedb.Entry entry : state.local) {
            addRow(panel,entryRow(entry,()->openEntry(entry,back)));
        }
        if (state.poedbError!=null) {
            addRow(panel,label(state.poedbError,14,MUTED,false));
            addRow(panel,action("重試編年史",()->lookupPoedb(state)));
            return;
        }
        if (state.found==null) {
            addRow(panel,label("正在查詢編年史…",14,MUTED,false));
            return;
        }
        if (state.found.limited) addRow(panel,label("部分資料分類暫時無法讀取。",13,MUTED,false));
        if (state.local.isEmpty() && state.found.entries.isEmpty()) {
            addRow(panel,label("編年史沒有符合的條目。可試試更短的關鍵字。",15,MUTED,false));
            aiGuess(state,panel);
        }
        List<Poedb.Entry> online=new ArrayList<>(state.found.entries);
        online.removeIf(entry->state.local.stream().anyMatch(local->local.slug.equals(entry.slug)));
        if (!online.isEmpty()) addRow(panel,label("流亡編年史 PoEDB",13,GOLD,true));
        for (Poedb.Entry entry : online) {
            addRow(panel,entryRow(entry,()->openEntry(entry,back)));
        }
    }

    /** 「問 AI 這是什麼」 under an empty search: never automatic unless the user turned that on. */
    private void aiGuess(Lookup state,LinearLayout panel) {
        if (!TEACH_ENTRIES) return;   // 1.29.1：「問 AI 這是什麼（俗稱）」已隱藏
        Runnable back=()->showLookup(state);
        if (!state.aiAsked) {
            Button ask=action("問 AI 這是什麼（Haiku，約 NT$0.01）",()->askAi(state));
            addRow(panel,ask);
            if (AliasLearner.autoAsk(getContext()) && new ClaudeKey(getContext()).enabled()) post(()->askAi(state));
            return;
        }
        if (state.aiError!=null) {addRow(panel,label("AI："+state.aiError,13,WARN,false));return;}
        AliasLearner.Suggestion answer=state.aiAnswer;
        if (answer==null) {addRow(panel,label("AI 判斷中…",14,MUTED,false));return;}
        String cost=answer.usage==null?"":String.format(java.util.Locale.ROOT,"（約 NT$%.3f）",ClaudeVision.costTwd(answer.usage));
        if (answer.slug==null) {addRow(panel,label("AI 也看不出「"+state.term+"」是什麼"+cost,13,MUTED,false));return;}
        if (state.aiDismissed) {addRow(panel,label("好，不記錄這個猜測。",13,MUTED,false));return;}
        LinearLayout box=new LinearLayout(getContext());
        box.setOrientation(VERTICAL);
        box.setBackground(shape(PANEL,GOLD,8));
        box.setPadding(dp(9),dp(6),dp(9),dp(8));
        box.addView(label(state.term+" → "+answer.name+"？",16,INK,true));
        String why=answer.reason+(answer.extra.isEmpty()?"":"　條件："+answer.extra);
        if (!why.trim().isEmpty()) box.addView(label(why.trim(),13,MUTED,false));
        box.addView(label("AI 猜測 · Haiku"+cost,12,MUTED,false));
        LinearLayout buttons=horizontal();
        Button yes=action("是，打開",()->{
            AliasLearner.remember(getContext(),state.term,answer.slug,answer.name);
            Toast.makeText(getContext(),"已記住：「"+state.term+"」= "+answer.name,Toast.LENGTH_SHORT).show();
            openEntry(new Poedb.Entry(answer.slug,answer.name,""),back);
        });
        yes.setBackground(shape(GOLD,LINE,7));
        yes.setTextColor(BG);
        LayoutParams first=new LayoutParams(0,dp(40),1);
        first.setMarginEnd(dp(6));
        buttons.addView(yes,first);
        buttons.addView(action("不是",()->{state.aiDismissed=true;renderLookupTab(state);}),new LayoutParams(0,dp(40),1));
        LayoutParams gap=new LayoutParams(-1,-2);
        gap.topMargin=dp(5);
        box.addView(buttons,gap);
        addRow(panel,box);
    }

    private void askAi(Lookup state) {
        if (state.aiAsked) return;
        state.aiAsked=true;
        renderLookupTab(state);
        Context context=getContext();
        lookupIo.execute(()->{
            AliasLearner.Suggestion answer=null;
            String error=null;
            try {answer=AliasLearner.ask(context,state.term);}
            catch (Exception failure) {error=failure.getMessage()==null?failure.getClass().getSimpleName():failure.getMessage();}
            AliasLearner.Suggestion done=answer;
            String problem=error;
            post(()->{
                if (disposed) return;
                state.aiAnswer=done;
                state.aiError=problem;
                if (lookup==state) renderLookupTab(state);
            });
        });
    }

    private int searchMode() {
        int mode=preferences.getInt("search_mode",ReaderTerms.AUTO);
        return mode>=0 && mode<ReaderTerms.MODES.length?mode:ReaderTerms.AUTO;
    }

    private void chooseSearchMode(View anchor) {
        List<String> labels=new ArrayList<>(java.util.Arrays.asList(ReaderTerms.MODES));
        int modes=labels.size();
        labels.add("收藏清單");
        labels.add("最近開過");
        dropdown(anchor,labels,searchMode(),i->{
            if (i==modes) {favorites();return;}
            if (i==modes+1) {recentPages();return;}
            preferences.edit().putInt("search_mode",i).apply();
            if (lookup!=null && lookup.panel!=null && lookup.panel.getParent()==content) find(lookup.term,lookup.keyword);
            else Toast.makeText(getContext(),ReaderTerms.MODES[i],Toast.LENGTH_SHORT).show();
        });
    }

    private void setPriceMode(boolean enabled) {
        priceMode=enabled;
        queryBox.setVisibility(enabled?GONE:VISIBLE);
        screenshot.setVisibility(GONE);   // duplicated by the big button on the price page
        submitButton.setVisibility(enabled?GONE:VISIBLE);   // price page: only 上一頁／首頁 and the big 截一張
        submitButton.setText(enabled?(compact?"查":"資料"):(compact?"查":"查詢"));
        submitButton.setContentDescription(enabled?"切換至資料搜尋":"查詢資料");
        submitButton.setBackground(shape(enabled?PANEL:GOLD,LINE,7));
        submitButton.setTextColor(enabled?GOLD:BG);
        priceButton.setBackground(shape(enabled?GOLD:PANEL,LINE,7));
        priceButton.setTextColor(enabled?BG:GOLD);
    }

    void installCapture(Runnable capture,Runnable snapshot,Runnable reopen) {
        captureAction=capture;
        snapshotAction=snapshot;
        reopenSnapshot=reopen;
    }

    void snapshotAvailable(int width,int height) {
        hasSnapshot=true;
        showCaptureStatus("已擷取一張（"+width+" × "+height+"）。可回看截圖並框選辨識。");
    }

    private void enterPrice() {
        chronicleMode=false;
        if (!priceMode) {
            endInput();
            String draft=query.getText().toString();
            resetRequest();
            clear();
            query.setText(draft);
            setPriceMode(true);
            appraiser().warmUp();
        }
        showCaptureStatus(snapshotAction==null?"可在首頁設定單張截圖或備用螢幕分享。":"");
    }

    /** Desk pet → 查價: take the screenshot immediately; the result goes straight to the price / trade answer. */
    void priceByScreenshot() {
        if (snapshotAction==null) {enterPrice();return;}
        if (!priceMode) {
            endInput();
            resetRequest();
            clear();
            setPriceMode(true);
            appraiser().warmUp();
        }
        showCaptureStatus("截圖中…");
        snapshotAction.run();
    }

    private void requestSnapshot() {
        if (snapshotAction==null) {
            showCaptureStatus("可在首頁設定單張截圖或備用螢幕分享，再到 GFN 內按浮窗的「價」。");
        } else snapshotAction.run();
    }

    private void captureOptions() {
        if (captureAction==null) return;
        LinearLayout row=horizontal();
        row.addView(action("框選",captureAction),new LayoutParams(0,dp(40),1));
        Button reopen=action("回看截圖",reopenSnapshot);
        reopen.setEnabled(hasSnapshot);
        row.addView(reopen,new LayoutParams(0,dp(40),1));
        addRow(content,row);
    }

    /** Where 「上一頁」 on the price page goes when it was opened from a PoEDB page. */
    private Runnable priceBack;

    private void returnToDatabase() {
        String draft=query.getText().toString();
        setPriceMode(false);
        Runnable back=priceBack;
        priceBack=null;
        if (back!=null) {back.run();return;}
        if (lookup!=null) showLookup(lookup);
        else home();
        query.setText(draft);
    }

    // ---------------------------------------------------------------- 截圖查價（全新獨立流程；和「幫我買」分開）

    /** 這一張截圖（重試、換 AI 都用同一張，不重截）。 */
    private byte[] shotJpeg;
    private String shotHow="";
    /** 這一張的辨識結果：勾選、調數值、換伺服器、從交易網回來微調、重新搜尋都用它，不會再叫看圖 AI。 */
    private ScreenshotPrice.Result shotResult;
    /** AI 看圖已讀到、但後面步驟失敗時留著的原文（錯誤頁顯示）。 */
    private ScreenshotVision.Reading shotReading;
    /** 這一張已經請 AI 看幾次（含換別家）；上限 SHOT_TRIES，避免無限重試、亂花錢。 */
    private int shotTries;
    private static final int SHOT_TRIES=3;
    /** 看圖進行中：連續點擊不會重複送出。 */
    private volatile boolean shotBusy;
    private java.util.function.Consumer<String> shotDone;

    /**
     * 截圖查價：整張截圖 → 「AI 設定」選的 AI 看圖照抄原文 → 依種類分流 → 稀有裝用中英文官方字庫秒對（對不到的請 AI 從候選挑）→
     * 稀有裝顯示勾選卡片；傳奇／寶石／地圖／通貨直接開官方交易網（上方有摘要，上一頁可微調）。
     * 每一步都包在保護裡：出錯只在浮窗顯示白話原因，不會讓 App 關掉。done 在主執行緒收到一句給桌寵說的話。
     */
    void priceShot(byte[] jpeg,String how,java.util.function.Consumer<String> done) {
        if (shotBusy) {
            try {Toast.makeText(getContext(),"上一張還在看，請等一下",Toast.LENGTH_SHORT).show();} catch (RuntimeException ignored) {}
            if (done!=null) done.accept("");
            return;
        }
        shotJpeg=jpeg;
        shotHow=how;
        shotResult=null;
        shotReading=null;
        shotTries=0;
        shotDone=done;
        runShot(null);
    }

    /** 用手上這張截圖請 AI 看（only＝指定哪一家；null＝AI 設定選的那家）。 */
    private void runShot(String only) {
        java.util.function.Consumer<String> done=shotDone;
        shotDone=null;
        if (shotBusy) {if (done!=null) done.accept("");return;}
        if (shotJpeg==null) {shotError("沒有截圖可以送，請再截一張。");if (done!=null) done.accept("");return;}
        if (shotTries>=SHOT_TRIES) {shotError("這張截圖已經請 AI 看了 "+SHOT_TRIES+" 次都沒成功，為了不亂花錢先停下來。請再截一張，或到「AI 設定」換一家。");if (done!=null) done.accept("");return;}
        shotTries++;
        shotBusy=true;
        byte[] jpeg=shotJpeg;
        String provider=only!=null?only:BuyAi.provider(getContext());
        try {
            showAiStatus("AI 看圖中（"+BuyAi.label(provider)+" · "+shotHow+(shotTries>1?" · 第 "+shotTries+" 次":"")+"）…");
        } catch (RuntimeException ignored) {}
        int current=ticket;
        Context context=getContext().getApplicationContext();
        Thread worker=new Thread(()->{
            ScreenshotPrice.Result result=null;
            ScreenshotVision.Reading reading=null;
            String problem=null;
            try {
                reading=ScreenshotVision.read(context,jpeg,only);
                if (!reading.found) problem="AI 在截圖上找不到物品說明框。請先讓物品說明顯示出來再按一次（或按「框選說明框再送」只框說明框）。";
                else {
                    postShotStatus(current,"讀到「"+reading.name+"」，用內建字庫比對中…");
                    OfficialTerms zh=OfficialTerms.get(context), en=OfficialTerms.english(context);
                    TradeStatsSync.apply(context,zh,en);   // 官方交易市集完整清單（國際服＋台服）當第二層
                    result=ScreenshotPrice.build(reading,zh,en,new ArrayList<>(),shotTiers(context));   // 截圖查價不用「幫我買」的學習記憶
                    if (!result.missing.isEmpty()) {
                        postShotStatus(current,"字庫對不到 "+result.missing.size()+" 條，請 AI 從候選裡挑…");
                        try {
                            String[] answer=BuyAi.completeChain(context,"你是《流亡黯道》詞綴比對助手，只能從題目給的候選挑選，不可以自己編造詞綴；都不像就回 -1。",
                                ScreenshotMods.prompt(result.missing));
                            int filled=ScreenshotMods.applyPicks(result.missing,answer[1],zh);
                            result.aiAnswer=answer[1];
                            if (filled>0) result.notes.add("AI 從候選補上 "+filled+" 條（標 ⚠ 的請確認）");
                        } catch (Exception aiFailed) {
                            result.notes.add("AI 補救沒成功，對不到的先略過："+(aiFailed.getMessage()==null?aiFailed.getClass().getSimpleName():aiFailed.getMessage()));
                        }
                    }
                    ScreenshotPrice.settle(result);
                }
            } catch (OutOfMemoryError full) {
                problem="手機記憶體不夠，讀不完字庫。請關掉其他 App 後再試一次。";
            } catch (Throwable error) {
                problem=error.getMessage()==null?"查價失敗："+error.getClass().getSimpleName():error.getMessage();
            }
            ScreenshotPrice.Result shown=result;
            ScreenshotVision.Reading read=reading;
            String why=problem;
            post(()->{
                shotBusy=false;
                if (disposed || current!=ticket) {if (done!=null) done.accept("");return;}
                try {
                    shotReading=read;
                    if (why!=null) {shotError(why);if (done!=null) done.accept("沒看懂…");return;}
                    shotResult=shown;
                    showShot(shown);   // 一律留在浮窗：卡片＋下方直接列出市集價格（不自動開交易網，見 ShotPriceRulesCheck）
                    if (done!=null) done.accept(ScreenshotPrice.kindLabel(shown.kind)+"：找到了");
                } catch (RuntimeException broken) {
                    shotError("畫面顯示失敗："+broken.getClass().getSimpleName()+(broken.getMessage()==null?"":"（"+broken.getMessage()+"）"));
                }
            });
        },"screenshot-price");
        worker.setUncaughtExceptionHandler((t,e)->post(()->{shotBusy=false;shotError("查價失敗："+e.getClass().getSimpleName());if (done!=null) done.accept("");}));
        try {worker.start();}
        catch (Throwable cannot) {shotBusy=false;shotError("手機現在沒辦法開新的工作："+cannot.getClass().getSimpleName());if (done!=null) done.accept("");}
    }

    private void postShotStatus(int current,String text) {
        post(()->{if (!disposed && current==ticket) {try {showAiStatus(text);} catch (RuntimeException ignored) {}}});
    }

    /**
     * 任何一步出錯：浮窗上顯示白話原因（可截圖回報），不關 App。截圖與已讀到的原文都留著：
     * 可以用同一張重試、換別家 AI 看同一張、框選再送或再截一張（每張最多請 AI 看 SHOT_TRIES 次）。
     */
    private void shotError(String why) {
        try {
            if (!priceMode) setPriceMode(true);
            clear();
            backBar(this::returnToDatabase);
            addRow(content,label("截圖查價沒有完成",18,GOLD,true));
            TextView reason=label(why,14,INK,false);
            reason.setTextIsSelectable(true);
            addRow(content,reason);
            if (shotJpeg!=null && !shotBusy) {
                if (shotTries<SHOT_TRIES) {
                    String chosen=BuyAi.provider(getContext());
                    addRow(content,action("🔁 用同一張再試一次（"+BuyAi.label(chosen)+"，還可以 "+(SHOT_TRIES-shotTries)+" 次）",()->runShot(null)));
                    for (String p:new String[]{BuyAi.GEMINI,BuyAi.CLAUDE,BuyAi.GPT})
                        if (!p.equals(chosen) && BuyAi.configured(getContext(),p)) addRow(content,action("換 "+BuyAi.label(p)+" 看同一張",()->runShot(p)));
                } else addRow(content,label("這張已經試了 "+SHOT_TRIES+" 次，先停下來不再花錢。",12,MUTED,false));
            }
            if (captureAction!=null) addRow(content,action("框選說明框再送（只送說明框，比較準也比較省）",captureAction));
            if (snapshotAction!=null) addRow(content,action("📸 再截一張",this::requestSnapshot));
            if (shotResult!=null) addRow(content,action("↩ 回到上一個查價結果（不重新看圖）",this::backToShot));
            if (shotReading!=null && shotReading.found && !shotReading.mods.isEmpty()) {
                addRow(content,label("AI 已讀到的原文（保留給你核對）：",12,MUTED,false));
                StringBuilder b=new StringBuilder(shotReading.name+(shotReading.base.isEmpty()?"":"\n"+shotReading.base));
                for (String[] m:shotReading.mods) b.append("\n・").append(m[1]).append("（").append(ScreenshotPrice.typeLabel(m[0])).append("）");
                TextView raw=label(b.toString(),12,MUTED,false);
                raw.setTextIsSelectable(true);
                addRow(content,raw);
            }
            addRow(content,action("回主畫面",()->{setPriceMode(false);home();}));
            Diagnostics.technical("截圖查價失敗："+why);
        } catch (RuntimeException ignored) {/* 連錯誤畫面都畫不出來時，至少不讓 App 關掉 */}
    }

    /** 回到這一張的結果（不重新看圖）。 */
    private void backToShot() {
        ScreenshotPrice.Result r=shotResult;
        if (r==null) return;
        showShot(r);
    }

    /** 辨識結果卡片：每條詞綴可勾選、可 −／＋；上方是部位、連線、汙染等開關。全部用快取的結果，不會再叫看圖 AI。 */
    private void showShot(ScreenshotPrice.Result r) {
        try {
            if (!priceMode) setPriceMode(true);
            clear();
            chronicleTrail=false;
            shotResult=r;
            saveShot();
            LinearLayout bar=backBar(this::returnToDatabase);
            Runnable self=()->showShot(r);
            String forRealm=realm();
            Button realmButton=action(forRealm.equals("tw")?"台服 ▾":"國際服 ▾",()->{
                CaptureOptions.prefs(getContext()).edit().putString("realm",realm().equals("tw")?"intl":"tw").apply();
                self.run();
            });
            realmButton.setTextSize(11);
            bar.addView(realmButton,new LayoutParams(-2,dp(30)));
            ScreenshotVision.Reading reading=r.reading;
            // 標題：上面多留空隙、可以換行，新的一張一律捲回最上面（以前會被上方按鈕列切掉半行）
            TextView heading=label(ScreenshotPrice.kindLabel(r.kind)+(r.title.isEmpty()?"":"「"+r.title+"」"),17,INK,true);
            heading.setIncludeFontPadding(true);
            heading.setPadding(0,dp(4),0,dp(2));
            LayoutParams headingSize=new LayoutParams(-1,-2);
            headingSize.topMargin=dp(10);
            content.addView(heading,headingSize);
            if (shotShownFor!=r) {shotShownFor=r;scroll.post(()->scroll.scrollTo(0,0));}
            addRow(content,label("看圖："+BuyAi.label(reading.provider)+"（"+reading.model+"）· "+String.format(java.util.Locale.ROOT,"%.1f",reading.millis/1000.0)+" 秒",11,MUTED,false));
            for (String note:r.notes) addRow(content,label("・"+note,12,GOLD,false));
            if (snapshotAction!=null) {
                Button next=action("📸 再截一張（換下一件）",this::requestSnapshot);
                next.setBackground(shape(GOLD,LINE,7));
                next.setTextColor(BG);
                addRow(content,next);
            } else addRow(content,label("要查下一件：到遊戲裡按浮窗金色的「查」。",12,MUTED,false));

            LinearLayout box=new LinearLayout(getContext());
            box.setOrientation(VERTICAL);
            box.setBackground(shape(PANEL,LINE,9));
            box.setPadding(dp(9),dp(5),dp(9),dp(8));
            String type=ScreenshotPrice.or(r.typeZh,r.typeEn);
            if (r.kind.equals(ScreenshotPrice.RARE) && type!=null)
                box.addView(toggle("指定基底："+type,r.typeOn,v->{r.typeOn=v;saveShot();}));
            if (r.categoryLabel!=null) box.addView(label("部位："+r.categoryLabel,13,INK,false));
            if (r.links!=null) box.addView(toggle(r.links+" 連以上",r.linksOn,v->{r.linksOn=v;saveShot();}));
            if (r.gemLevel!=null) box.addView(toggle("寶石等級 ≥ "+r.gemLevel,r.gemLevelOn,v->{r.gemLevelOn=v;saveShot();}));
            if (r.quality!=null) box.addView(toggle("品質 ≥ "+r.quality+"%",r.qualityOn,v->{r.qualityOn=v;saveShot();}));
            if (r.mapTier!=null) box.addView(toggle("地圖階級 T"+r.mapTier,r.mapTierOn,v->{r.mapTierOn=v;saveShot();}));
            if (r.kind.equals(ScreenshotPrice.MAP)) {
                box.addView(toggle("凋落",r.blighted,v->{r.blighted=v;saveShot();}));
                box.addView(toggle("凋落蔓延",r.blightRavaged,v->{r.blightRavaged=v;saveShot();}));
            }
            if (r.itemLevel!=null && r.kind.equals(ScreenshotPrice.RARE)) box.addView(toggle("物品等級 ≥ "+r.itemLevel,r.itemLevelOn,v->{r.itemLevelOn=v;saveShot();}));
            if (!r.influences.isEmpty()) box.addView(toggle("勢力："+String.join("／",ScreenshotPrice.influenceLabels(r.influences)),r.influencesOn,v->{r.influencesOn=v;saveShot();}));
            box.addView(toggle(r.corrupted?"已汙染（只找已汙染的）":"未汙染（只找未汙染的）",r.corruptedOn,v->{r.corruptedOn=v;saveShot();}));
            if (!r.rows.isEmpty()) {
                box.addView(label("詞綴（勾選要查的；右邊下拉選 T 階或搜尋下限）",13,MUTED,false));
                LinearLayout all=horizontal();
                all.addView(action("全選",()->{for (ScreenshotPrice.Row row:r.rows) row.on=true;self.run();}),new LayoutParams(0,dp(34),1));
                all.addView(action("全不選",()->{for (ScreenshotPrice.Row row:r.rows) row.on=false;self.run();}),new LayoutParams(0,dp(34),1));
                all.addView(action("還原原值",()->{for (ScreenshotPrice.Row row:r.rows) row.restore();self.run();}),new LayoutParams(0,dp(34),1));
                all.addView(action("下限降一成",()->{for (ScreenshotPrice.Row row:r.rows) row.lower();self.run();}),new LayoutParams(0,dp(34),1));
                box.addView(all);
            }
            for (ScreenshotPrice.Row row:r.rows) box.addView(shotRow(row,self));
            // 這一張第一次顯示：直接在浮窗裡抓價格（條件區先收合，方便看價）
            org.json.JSONObject firstFetch=shotListFor!=r?beginShotFetch(r):null;
            // 條件區可以一鍵收合（勾選與數值都照舊，只是先藏起來），把位置讓給下面的價格清單。
            boolean open=preferences.getBoolean("shot_box_open",true);
            int picked=0;
            for (ScreenshotPrice.Row row:r.rows) if (row.on) picked++;
            String count=r.rows.isEmpty()?"":"（"+picked+"／"+r.rows.size()+" 條詞綴已勾）";
            Button fold=action(open?"▲ 收合條件"+count:"▼ 展開條件"+count,()->{
                preferences.edit().putBoolean("shot_box_open",!open).apply();
                self.run();
            });
            fold.setTextSize(13);
            addRow(content,fold);
            if (open) addRow(content,box);
            else addRow(content,label(r.summary(),12,MUTED,false));
            if (!r.unmatched.isEmpty() && open) {
                addRow(content,label("對不到、這次先略過的詞綴（不會拿去查）：",12,MUTED,false));
                for (ScreenshotMods.Line l:r.unmatched) addRow(content,label("・"+l.text,12,MUTED,false));
            }

            LinearLayout prices=new LinearLayout(getContext());
            prices.setOrientation(VERTICAL);
            prices.setBackground(shape(PANEL,LINE,9));
            prices.setPadding(dp(9),dp(6),dp(9),dp(8));
            addRow(content,prices);
            shotPricesView=prices;
            renderShotPrices(r,prices);

            // 備用：只有按這一顆才開網頁（價格本來就直接列在上面）
            addRow(content,label("想看更多掛單或私訊賣家，才需要開網頁：",11,MUTED,false));
            Button go=action("開啟官方交易網（"+("intl".equals(forRealm)?"國際服":"台服")+"）",()->openShotTradeWeb(r));
            go.setTextSize(13);
            addRow(content,go);
            if (snapshotAction!=null) addRow(content,action("📸 再截一張",this::requestSnapshot));
            if (firstFetch!=null) sendShotFetch(r,forRealm,firstFetch);
        } catch (RuntimeException broken) {
            shotError("結果畫面顯示失敗："+broken.getClass().getSimpleName());
        }
    }

    // 截圖查價浮窗裡的價格清單（哪一張、用什麼條件抓的、結果或錯誤）
    private ScreenshotPrice.Result shotListFor,shotShownFor;
    private String shotListBody,shotListError;
    private org.json.JSONObject shotList;
    private boolean shotListBusy;
    private int shotFetchGen;   // 每次查價 +1：舊的回應（換了一張、或又按了重新查價）直接丟掉
    private LinearLayout shotPricesView;   // 目前畫面上的價格區（畫面重畫過，結果就畫到新的那一塊）

    private String shotBodyKey(ScreenshotPrice.Result r,String forRealm) {
        try {return forRealm+"|"+ScreenshotPrice.body(r,forRealm,TradeStatus.option());}
        catch (Exception broken) {return forRealm+"|?";}
    }

    /** 價格清單區：查價按鈕＋最低價前幾筆（價格、通貨、上架時間、賣家狀態、關鍵數值）。只重畫這一塊，不動上面的條件。 */
    private void renderShotPrices(ScreenshotPrice.Result r,LinearLayout prices) {
        try {
            prices.removeAllViews();
            boolean stale=shotListFor==r && shotListBody!=null && !shotListBody.equals(shotBodyKey(r,realm()));
            LinearLayout head=horizontal();
            head.addView(label("市集價格（目前在線、最便宜的在前）",13,INK,true),new LayoutParams(0,-2,1));
            Button fetch=action(shotListBusy?"查價中…":shotListFor==r?"🔄 重新查價":"🔎 查價",()->fetchShotPrices(r,prices));
            fetch.setTextSize(12);
            fetch.setEnabled(!shotListBusy);
            if (stale) {fetch.setBackground(shape(GOLD,LINE,7));fetch.setTextColor(BG);}
            head.addView(fetch,new LayoutParams(-2,dp(36)));
            prices.addView(head);
            if (shotListBusy) {prices.addView(label("向交易站查詢中…（約幾秒）",12,MUTED,false));return;}
            if (shotListFor!=r) {prices.addView(label("按「查價」抓目前的掛單價格。",12,MUTED,false));return;}
            if (stale) prices.addView(label("⚠ 條件改過了：下面是改之前的價格，按「重新查價」更新。",12,GOLD,false));
            if (shotListError!=null) {
                prices.addView(label("這次沒查到價格："+shotListError+"\n（交易網偶爾會暫時擋連線，等幾秒按「重新查價」通常就好；也可以先放寬條件。）",12,GOLD,false));
                shotRelaxButtons(r,prices);
                return;
            }
            org.json.JSONArray rows=shotList==null?null:shotList.optJSONArray("results");
            if (rows==null || rows.length()==0) {
                prices.addView(label("交易站目前沒有符合這些條件的在線掛單（0 筆）。\n可以放寬下面的條件（按了就直接在這裡重新查價，不會重新看圖），或展開條件自己取消幾條。",12,MUTED,false));
                shotRelaxButtons(r,prices);
                return;
            }
            prices.addView(label(ShotListing.summary(shotList),14,GOLD,true));
            for (int i=0;i<rows.length();i++) {
                org.json.JSONObject row=rows.optJSONObject(i);
                if (row==null) continue;
                String[] t=ShotListing.lines(row,i);
                LinearLayout one=new LinearLayout(getContext());
                one.setOrientation(VERTICAL);
                one.setPadding(0,dp(5),0,dp(3));
                one.addView(label(t[0],13,INK,true));
                if (!t[1].isEmpty()) one.addView(label(t[1],11,MUTED,false));
                if (!t[2].isEmpty()) one.addView(label(t[2],11,GOLD,false));
                prices.addView(one);
            }
        } catch (RuntimeException broken) {
            prices.removeAllViews();
            prices.addView(label("價格清單顯示失敗："+broken.getClass().getSimpleName(),12,GOLD,false));
        }
    }

    /** 用目前勾選的條件在浮窗裡重新抓最便宜的前幾筆（不開網頁）：條件區收合、整張卡片重畫成「查價中」。 */
    private void fetchShotPrices(ScreenshotPrice.Result r,LinearLayout prices) {
        if (shotListBusy) return;
        org.json.JSONObject body=beginShotFetch(r);
        String forRealm=realm();
        if (shotResult==r) showShot(r); else renderShotPrices(r,prices);
        if (body!=null) sendShotFetch(r,forRealm,body);
    }

    /** 記下「這一張、這組條件正在查」並收合條件區；組不出查詢就記成錯誤、回傳 null。 */
    private org.json.JSONObject beginShotFetch(ScreenshotPrice.Result r) {
        String forRealm=realm();
        shotFetchGen++;
        shotListFor=r;
        shotListBody=shotBodyKey(r,forRealm);
        shotListError=null;
        shotList=null;
        preferences.edit().putBoolean("shot_box_open",false).apply();   // 收合條件，把位置讓給價格清單
        try {
            org.json.JSONObject body=ScreenshotPrice.body(r,forRealm,TradeStatus.option());
            shotListBusy=true;
            return body;
        } catch (Exception broken) {
            shotListBusy=false;
            shotListError="組查詢條件失敗（"+broken.getClass().getSimpleName()+"）";
            return null;
        }
    }

    /** 向交易站要最便宜的前 10 筆，結果只畫在浮窗的價格區（不論成功、0 筆或失敗都不開網頁）。 */
    private void sendShotFetch(ScreenshotPrice.Result r,String forRealm,org.json.JSONObject body) {
        int gen=shotFetchGen;
        try {
            java.util.function.Consumer<String> send=league->appraiser().tradeListings(forRealm,league,body,10,(result,error)->{
                if (disposed || gen!=shotFetchGen) return;
                shotListBusy=false;
                if (error!=null) shotListError=Appraisal.friendlyTradeError(error);
                else if (result==null || !result.optBoolean("ok")) shotListError=Appraisal.friendlyTradeError(result==null?"失敗":result.optString("error","失敗"));
                else shotList=result;
                LinearLayout now=shotPricesView;
                if (shotResult==r && now!=null && now.isAttachedToWindow()) renderShotPrices(r,now);
            });
            String league=preferences.getString("trade_league_"+forRealm,"");
            if (!league.isEmpty()) {send.accept(league);return;}
            appraiser().leagues(forRealm,(result,error)->{
                if (disposed || gen!=shotFetchGen) return;
                String found=error==null && result!=null && result.optBoolean("ok")?result.optString("picked"):"";
                if (found.isEmpty()) found="Standard";
                else preferences.edit().putString("trade_league_"+forRealm,found).apply();
                send.accept(found);
            });
        } catch (RuntimeException broken) {
            shotListBusy=false;
            shotListError="查價失敗（"+broken.getClass().getSimpleName()+"）";
            LinearLayout now=shotPricesView;
            if (now!=null) renderShotPrices(r,now);
        }
    }

    /** 0 筆或查不到時的放寬鈕：改條件後直接在浮窗裡重新查價（不重新看圖、不開網頁）。 */
    private void shotRelaxButtons(ScreenshotPrice.Result r,LinearLayout prices) {
        List<Button> relax=new ArrayList<>();
        boolean anyRow=false;
        for (ScreenshotPrice.Row row:r.rows) if (row.on && row.searchValue()!=null && !row.exact) anyRow=true;
        if (anyRow) relax.add(action("勾選的詞綴下限再降一成",()->{
            for (ScreenshotPrice.Row row:r.rows) if (row.on && !row.exact) {
                TradeFinder.Condition c=row.condition;
                if (row.negative && c.max!=null) c.max=(int)Math.ceil(c.max*0.9); else if (c.min!=null) c.min=(int)Math.floor(c.min*0.9);
            }
            fetchShotPrices(r,prices);
        }));
        if (r.itemLevelOn) relax.add(action("不限物品等級",()->{r.itemLevelOn=false;fetchShotPrices(r,prices);}));
        if (r.influencesOn) relax.add(action("不限勢力",()->{r.influencesOn=false;fetchShotPrices(r,prices);}));
        if (r.typeOn && r.kind.equals(ScreenshotPrice.RARE)) relax.add(action("不指定基底",()->{r.typeOn=false;fetchShotPrices(r,prices);}));
        if (r.linksOn) relax.add(action("不限連線",()->{r.linksOn=false;fetchShotPrices(r,prices);}));
        if (r.corruptedOn) relax.add(action("汙染與否都可以",()->{r.corruptedOn=false;fetchShotPrices(r,prices);}));
        if (r.qualityOn) relax.add(action("不限品質",()->{r.qualityOn=false;fetchShotPrices(r,prices);}));
        if (r.gemLevelOn) relax.add(action("不限寶石等級",()->{r.gemLevelOn=false;fetchShotPrices(r,prices);}));
        if (r.mapTierOn && r.kind.equals(ScreenshotPrice.MAP)) relax.add(action("不限地圖階級",()->{r.mapTierOn=false;fetchShotPrices(r,prices);}));
        for (Button b:relax) {
            b.setTextSize(12);
            LayoutParams size=new LayoutParams(-1,dp(38));
            size.topMargin=dp(4);
            prices.addView(b,size);
        }
    }

    private static volatile ShotTiers shotTiers;

    /** 部位＋勢力 T 階表（第一次用時在背景讀；讀不到就是 null，卡片照樣能用，只是沒有 T 階）。 */
    static ShotTiers shotTiers(android.content.Context context) {
        ShotTiers t=shotTiers;
        if (t!=null) return t;
        try (java.io.InputStream in=AssetStreams.open(context.getAssets(),"itemdb/shot-tiers.tsv.gz")) {
            t=new ShotTiers(in);
            shotTiers=t;
            return t;
        } catch (Exception|OutOfMemoryError missing) {
            return null;
        }
    }

    private View shotRow(ScreenshotPrice.Row row,Runnable refresh) {
        TradeFinder.Condition c=row.condition;
        LinearLayout line=horizontal();
        android.widget.CheckBox on=new android.widget.CheckBox(getContext());
        on.setChecked(row.on);
        on.setOnCheckedChangeListener((v,checked)->{row.on=checked;saveShot();});
        line.addView(on,new LayoutParams(-2,-2));
        LinearLayout texts=new LinearLayout(getContext());
        texts.setOrientation(VERTICAL);
        texts.addView(label(ScreenshotPrice.typeLabel(row.group)+"："+c.describe(),13,INK,false));
        String numbers;
        if (row.fixedText) numbers="固定詞（只查有沒有這條，不填數值）";
        else if (row.original==null) numbers="";
        else {
            Integer now=row.searchValue();
            ShotTiers.Tier t=row.currentTier;
            numbers="原值 "+row.original+(t==null?"":"（T"+t.tier+" "+t.range()+"）")
                +(now==null?"　不限數值":row.exact?"　搜尋 ＝ "+now:row.negative?"　搜尋 ≥ "+now+"（交易站記為 "+c.max+"）":"　搜尋下限 "+now);
        }
        if (!numbers.isEmpty()) texts.addView(label(numbers,11,GOLD,false));
        String note=(c.source==null||c.source.isEmpty()?"":"原文："+c.source)+(c.approximate?"　⚠ AI 從候選挑的，請確認":"");
        if (!note.isEmpty()) texts.addView(label(note,10,c.approximate?GOLD:MUTED,false));
        line.addView(texts,new LayoutParams(0,-2,1));
        Button pick=action(row.choiceLabel()+" ▼",()->{});
        pick.setTextSize(12);
        pick.setOnClickListener(v->shotChoices(v,row,refresh));
        line.addView(pick,new LayoutParams(-2,dp(36)));
        line.setPadding(0,dp(2),0,dp(2));
        return line;
    }

    /**
     * 每條詞綴的下拉選單（在浮窗裡展開，不用系統彈出選單）：最上面固定「不限數值／原值／下限降一成」，
     * 下面是這個部位＋勢力的 T 階（目前那一階有標記）；原文沒數字的固定詞只顯示「固定詞」。
     */
    private void shotChoices(View anchor,ScreenshotPrice.Row row,Runnable refresh) {
        try {
            List<String> labels=new ArrayList<>();
            List<Runnable> picks=new ArrayList<>();
            int checked=-1;
            String now=row.choiceLabel();
            if (row.fixedText || row.original==null) {
                labels.add("固定詞（只查這條詞綴，不填數值）");
                picks.add(row::any);
                checked=0;
            } else {
                labels.add("不限數值（只查這條詞綴）");
                picks.add(row::any);
                labels.add("原值 "+row.original);
                picks.add(row::restore);
                labels.add(row.exact?"下限降一成（這條是固定編號，維持原值）":"下限降一成（≥ "+(int)Math.floor(row.original*0.9)+"）");
                picks.add(row::lower);
                if (now.equals("不限數值")) checked=0;
                for (ShotTiers.Tier t:row.tiers) {
                    String name="T"+t.tier+" "+t.range();
                    if (name.equals(now)) checked=labels.size();
                    String who=t.influence==null?"":"・"+String.join("",ScreenshotPrice.influenceLabels(java.util.Collections.singletonList(t.influence)))+"詞";
                    labels.add(name+who+(t==row.currentTier?"（目前）":""));
                    picks.add(()->row.pick(t));
                }
                if (row.tiers.isEmpty()) {
                    labels.add("（這條沒有分 T 階）");
                    picks.add(null);
                }
            }
            boolean shown=InlineMenu.show(anchor,labels,checked,i->{
                try {
                    if (i<0 || i>=picks.size() || picks.get(i)==null) return;
                    picks.get(i).run();
                    row.on=true;
                    refresh.run();
                } catch (RuntimeException broken) {shotError("調整條件失敗："+broken.getClass().getSimpleName());}
            });
            if (!shown) Toast.makeText(getContext(),"選單打不開，請用上方的「還原原值／下限降一成」",Toast.LENGTH_SHORT).show();
        } catch (RuntimeException broken) {
            shotError("打開選單失敗："+broken.getClass().getSimpleName());
        }
    }

    /**
     * 1.29.13 起截圖查價不記住上次的結果頁（機體、幫我買、編年史照舊各自記住）：這裡什麼都不存，
     * 舊版留下的存檔在下一次按「截圖查價」時刪掉。
     */
    private void saveShot() {}

    /**
     * 圈圈／首頁的「截圖查價」：一律立刻截圖，進入框選畫面（拉框、拖四角微調、按確認才送出）。
     * 不再回到上次的結果頁。
     */
    void openPrice() {
        if (shotBusy) {
            if (!priceMode) setPriceMode(true);
            showAiStatus("上一張還在看圖中，請等一下…");
            return;
        }
        try {new java.io.File(getContext().getFilesDir(),ShotMemory.FILE).delete();} catch (RuntimeException ignored) {}
        endInput();
        resetRequest();
        priceByScreenshot();
    }

    /**
     * 備用：只有卡片最下面「開啟官方交易網」這一顆會呼叫（查價結果本來就直接列在浮窗裡）。
     * 先用同樣條件向交易站要搜尋編號再開網頁；要不到就用網址帶條件開。0 筆也照開（是你自己按的）。
     */
    private void openShotTradeWeb(ScreenshotPrice.Result r) {
        try {
            String forRealm=realm();
            org.json.JSONObject body=ScreenshotPrice.body(r,forRealm,TradeStatus.option());
            Runnable adjust=()->showShot(r);
            String summary="🔎 "+r.summary()+"　（按「上一頁」回到浮窗價格清單）";
            java.util.function.Consumer<String> open=league->{
                String site=(forRealm.equals("tw")?"https://pathofexile.tw":"https://www.pathofexile.com")+"/trade/search/"+android.net.Uri.encode(league);
                appraiser().tradeSearch(forRealm,league,body,(result,error)->{
                    try {
                        if (disposed) return;
                        if (error==null && result!=null && result.optBoolean("ok") && !result.optString("id").isEmpty())
                            openTradeWeb(site+"/"+result.optString("id"),adjust,summary);
                        else openTradeWeb(site+"?q="+android.net.Uri.encode(body.optJSONObject("query").toString()),adjust,summary);
                    } catch (RuntimeException broken) {shotError("開交易網失敗："+broken.getClass().getSimpleName());}
                });
            };
            Toast.makeText(getContext(),"開啟官方交易網中…",Toast.LENGTH_SHORT).show();
            String league=preferences.getString("trade_league_"+forRealm,"");
            if (!league.isEmpty()) {open.accept(league);return;}
            appraiser().leagues(forRealm,(result,error)->{
                if (disposed) return;
                String picked=error==null && result!=null && result.optBoolean("ok")?result.optString("picked"):"";
                if (picked.isEmpty()) picked="Standard";
                else preferences.edit().putString("trade_league_"+forRealm,picked).apply();
                open.accept(picked);
            });
        } catch (Exception broken) {
            shotError("開交易網失敗："+broken.getClass().getSimpleName());
        }
    }

    /** Status line while Claude reads a screenshot (switches to price mode). */
    void showAiStatus(String status) {
        if (disposed) return;
        if (!priceMode) {resetRequest();clear();setPriceMode(true);}
        showCaptureStatus(status);
    }

    void showCaptureStatus(String status) {
        if (disposed||!priceMode) return;
        clear();
        backBar(this::returnToDatabase);
        if (snapshotAction!=null) {   // screenshot is available (overlay, or in-app with the screen capture set up): status + one retake button
            if (!status.isEmpty()) addRow(content,label(status,14,MUTED,false));
            Button shot=action("📸  截一張",this::requestSnapshot);
            shot.setTextSize(20);
            shot.setMinHeight(dp(72));
            shot.setMinimumHeight(dp(72));
            shot.setBackground(shape(GOLD,LINE,12));
            shot.setTextColor(BG);
            addRow(content,shot);
            if (shotResult!=null && !shotBusy) addRow(content,action("↩ 回到剛才的查價結果（不重新看圖）",this::backToShot));
            return;
        }
        addRow(content,label("裝備查價",18,INK,true));
        addRow(content,label("在桌寵圈圈按「查價」截一張，「AI 設定」選的那家 AI 看圖後自動查價。",12,MUTED,false));
        addRow(content,label("只想讀某一塊？",14,INK,true));
        captureOptions();
        addRow(content,label(status,14,MUTED,false));
    }

    // ---- v1.8.0: raw item text → ExileAppraiser core → editable stat ranges → trade search ----

    private AppraiserEngine appraiser;
    private TierLadders tierLadders;
    private UniqueRanges uniqueRanges;
    private Appraisal appraisal;
    /** poe.ninja reference for the current item (null = none / not loaded). */
    private org.json.JSONObject ninjaResult;
    private boolean listingsOpen=true;
    private ItemText.Entry itemEntry;
    private String appraisalStatus="";
    private org.json.JSONObject searchResult;
    private String searchError="";
    /** Conditions the realm's trade site did not know and the client left out of the last search ("" = none known). */
    private String searchDropped="";
    private long parseMillis;

    private AppraiserEngine appraiser() {
        if (appraiser==null) appraiser=new AppraiserEngine(this);
        return appraiser;
    }

    private String realm() {return CaptureOptions.prefs(getContext()).getString("realm","tw");}

    private String league() {return preferences.getString("trade_league_"+realm(),"");}

    /** Load the price core, its item data and the tier ladders in the background. */
    void warmUpAppraiser() {
        if (disposed) return;
        appraiser().warmUp();
        // Load the 2×~5 MB data set now (data only: never replaces the item being priced).
        appraiser().warmData((result,error)->{});
        io.execute(()->{
            loadTables();
        });
    }

    /** Tier ladders and unique roll ranges (io thread). */
    private void loadTables() {
        try {if (tierLadders==null) tierLadders=new TierLadders(AssetStreams.open(getContext().getAssets(),"itemdb/tier-ladders.tsv.gz"));}
        catch (java.io.IOException ignored) {}
        try {if (uniqueRanges==null) uniqueRanges=new UniqueRanges(getContext().getAssets().open("itemdb/unique-fingerprints.tsv"),getContext().getAssets().open("itemdb/unique-ranges.tsv"));}
        catch (java.io.IOException ignored) {}
    }

    /** Entry point for item text from the AI screenshot reader, Android share, clipboard or paste. */
    void showItemText(ItemText.Entry entry) {
        if (disposed || entry==null) return;
        if (!entry.origin.startsWith("編年史") && !entry.origin.startsWith("幫我找")) priceBack=null;
        endInput();
        if (!priceMode) {
            resetRequest();
            clear();
            setPriceMode(true);
        }
        itemEntry=entry;
        appraisal=null;
        fixChoices=null;
        ninjaResult=null;
        searchResult=null;
        searchError="";
        searchDropped="";
        appraisalStatus="解析中…（首次載入物品資料庫約需數秒）";
        renderAppraisal();
        long started=android.os.SystemClock.elapsedRealtime();
        Runnable parse=()->appraiser().appraise(entry.text,realm(),league().isEmpty()?"Standard":league(),(result,error)->{
            if (disposed || itemEntry!=entry) return;
            parseMillis=android.os.SystemClock.elapsedRealtime()-started;
            if (error!=null) {appraisalStatus="解析失敗："+error;renderAppraisal();return;}
            if (!result.optBoolean("ok")) {
                appraisalStatus="流亡鑑價無法解析這段文字："+result.optString("error","未知原因");
                renderAppraisal();
                // 不停在錯誤：列出這個基底上的傳奇與稀有度，讓玩家選一個重查（不自動選、不猜）
                io.execute(()->{
                    java.util.List<PriceFix.Choice> choices;
                    try {choices=PriceFix.choices(entry.text,finderItems());}
                    catch (java.io.IOException unreadable) {choices=PriceFix.choices(entry.text,null);}
                    java.util.List<PriceFix.Choice> found=choices;
                    post(()->{
                        if (disposed || itemEntry!=entry || appraisal!=null) return;
                        fixChoices=found;
                        renderAppraisal();
                    });
                });
                return;
            }
            io.execute(()->{
                loadTables();
                post(()->{
                    if (disposed || itemEntry!=entry) return;
                    try {
                        appraisal=new Appraisal(result,tierLadders,uniqueRanges);
                        appraisalStatus="";
                    } catch (org.json.JSONException bad) {appraisalStatus="解析結果格式錯誤";}
                    renderAppraisal();
                    if (appraisal!=null) loadNinja(entry);
                    if (appraisal!=null && preferences.getBoolean("auto_search",true)) runSearch();
                });
            });
        });
        if (league().isEmpty()) refreshLeague(parse); else parse.run();
    }

    /** One-line poe.ninja reference (uniques, gems, cards, currency, maps); silent when there is none. */
    private void loadNinja(ItemText.Entry entry) {
        appraiser().ninja((result,error)->{
            if (disposed || itemEntry!=entry || error!=null || result==null || !result.optBoolean("ok")) return;
            ninjaResult=result;
            renderAppraisal();
        });
    }

    private void refreshLeague(Runnable then) {
        String forRealm=realm();
        appraiser().leagues(forRealm,(result,error)->{
            if (disposed) return;
            if (error==null && result.optBoolean("ok") && !result.optString("picked").isEmpty()) {
                preferences.edit().putString("trade_league_"+forRealm,result.optString("picked")).apply();
                org.json.JSONArray all=result.optJSONArray("leagues");
                if (all!=null) preferences.edit().putString("trade_leagues_"+forRealm,all.toString()).apply();
            } else if (league().isEmpty()) {
                appraisalStatus="無法取得聯盟清單（"+(error==null?result.optString("error"):error)+"），暫用 Standard，可按「聯盟」改選。";
            }
            if (then!=null) then.run();
        });
    }

    private ItemText.Entry renderedEntry;
    /** 核心解析失敗時的「改名稱／稀有度重查」選項（PriceFix）；null＝沒有失敗或還在算。 */
    private java.util.List<PriceFix.Choice> fixChoices;

    private void renderAppraisal() {
        if (disposed || !priceMode) return;
        long renderStart=android.os.SystemClock.elapsedRealtime();
        // Keep the list position when re-rendering the same item after an edit.
        int keepScroll=renderedEntry==itemEntry && appraisal!=null?scroll.getScrollY():0;
        renderedEntry=itemEntry;
        clear();
        if (keepScroll>0) scroll.post(()->scroll.scrollTo(0,keepScroll));
        LinearLayout bar=backBar(this::returnToDatabase);
        if (appraisal!=null) {
            // Compact realm / league selectors on the top bar, like desktop price checkers.
            Button realmButton=action(realm().equals("tw")?"台服 ▾":"國際服 ▾",()->{
                CaptureOptions.prefs(getContext()).edit().putString("realm",realm().equals("tw")?"intl":"tw").apply();
                if (itemEntry!=null) showItemText(itemEntry);
            });
            realmButton.setTextSize(11);
            Button leagueButton=action((league().isEmpty()?"Standard":league())+" ▾",()->{});
            leagueButton.setOnClickListener(this::chooseLeague);
            leagueButton.setTextSize(11);
            LayoutParams small=new LayoutParams(-2,dp(30));
            small.setMarginStart(dp(4));
            bar.addView(realmButton,small);
            bar.addView(leagueButton,new LayoutParams(-2,dp(30)));
        } else addRow(content,label("裝備查價",18,INK,true));
        if (itemEntry!=null && appraisal==null) {
            String time=new java.text.SimpleDateFormat("HH:mm:ss",java.util.Locale.ROOT).format(new java.util.Date(itemEntry.at));
            String origin=itemEntry.origin.startsWith("AI 看圖")?"AI 看圖":itemEntry.origin;
            addRow(content,label("來源："+origin+" · "+time+" · "+itemEntry.text.length()+" 字"
                +(itemEntry.complete?"":"\n⚠ 文字可能不完整"),12,itemEntry.complete?MUTED:GOLD,false));
        }
        if (!appraisalStatus.isEmpty()) addRow(content,label(appraisalStatus,14,MUTED,false));
        if (appraisal==null && fixChoices!=null && itemEntry!=null) {
            if (fixChoices.isEmpty()) addRow(content,label("看不出是哪件物品。可以按「查看原始物品文字」核對，或重新截圖。",13,GOLD,false));
            else {
                addRow(content,label("核心認不出名稱或稀有度。選一個重查（只改名稱／稀有度，其餘照原文）：",13,GOLD,false));
                LinearLayout row=null;
                for (int i=0;i<fixChoices.size();i++) {
                    PriceFix.Choice c=fixChoices.get(i);
                    if (i%2==0) {row=horizontal();addRow(content,row);}
                    ItemText.Entry from=itemEntry;
                    row.addView(action(c.label,()->showItemText(new ItemText.Entry(c.text,from.origin+" · "+c.note,from.complete))),new LayoutParams(0,dp(40),1));
                }
                if (fixChoices.size()%2==1 && row!=null) row.addView(new View(getContext()),new LayoutParams(0,dp(40),1));
            }
        }
        if (itemEntry!=null && itemEntry.origin.contains("稀有度待確認")) {
            // the AI could not tell the rarity (未鑑定 uniques and rares both show only the base name): let the player switch
            addRow(content,label("稀有度看不出來，先當稀有查；不對的話改一下：",13,GOLD,false));
            LinearLayout pick=horizontal();
            String[][] choices={{"傳奇","Unique"},{"稀有","Rare"},{"魔法","Magic"},{"普通","Normal"}};
            for (String[] c:choices) pick.addView(action("當"+c[0]+"查",()->{
                String text=itemEntry.text.replaceFirst("(?m)^稀有度\\s*[:：].*$","稀有度: "+c[0]).replaceFirst("(?m)^Rarity\\s*[:：].*$","Rarity: "+c[1]);
                showItemText(new ItemText.Entry(text,itemEntry.origin.replace("稀有度待確認","稀有度已手動選「"+c[0]+"」"),itemEntry.complete));
            }),new LayoutParams(0,dp(38),1));
            addRow(content,pick);
        }
        if (appraisal!=null) renderAppraisalBody();
        if (itemEntry!=null) {
            LinearLayout debug=new LinearLayout(getContext());
            debug.setOrientation(VERTICAL);
            debug.setVisibility(GONE);
            String diagnostics="來源 "+itemEntry.origin+"\n解析語言 "+(appraisal==null?"—":appraisal.language)
                +" · 解析 "+parseMillis+" ms · 核心載入 "+(appraiser==null?"—":appraiser.readyMillis+" ms")
                +" · 畫面 "+(android.os.SystemClock.elapsedRealtime()-renderStart)+" ms\n"
                +"查價核心 "+(appraisal==null?"ExileAppraiser v0.3.13":appraisal.raw.optString("upstream"));
            if (appraisal!=null) {
                org.json.JSONArray unknown=appraisal.item.optJSONArray("unknown");
                if (unknown!=null && unknown.length()>0) {
                    StringBuilder lines=new StringBuilder("\n未辨識詞綴：");
                    for (int i=0;i<unknown.length();i++) lines.append("\n· ").append(unknown.optString(i));
                    diagnostics+=lines;
                }
            }
            Diagnostics.technical("裝備查價\n"+diagnostics);
            TextView raw=label(itemEntry.text,12,MUTED,false);
            raw.setTextIsSelectable(true);
            debug.addView(raw);
            addRow(content,action("查看原始物品文字",()->debug.setVisibility(debug.getVisibility()==GONE?VISIBLE:GONE)));
            addRow(content,debug);
        }
    }

    private void renderAppraisalBody() {
        Appraisal item=appraisal;
        org.json.JSONObject info=item.item;
        String rarity=item.rarity;
        String identity;
        if (info.has("gemLevel") || "GEM".equals(info.optString("namespace"))) {
            identity="技能寶石 "+info.optString("name")+"\n等級 "+info.optString("gemLevel","—")
                +" · 品質 "+(info.has("quality")?info.optInt("quality")+"%":"0%")+" · "+(info.optBoolean("corrupted")?"已腐化":"未腐化");
        } else if (rarity.equals("Rare")) {
            identity="稀有 · 基底 "+info.optString("baseName",info.optString("name"))
                +"\n物品等級 "+info.optString("itemLevel","—")+" · "+(info.optBoolean("corrupted")?"已腐化":"未腐化");
        } else if (rarity.equals("Unique")) {
            identity="傳奇 "+info.optString("name")+"\n基底 "+info.optString("baseName","—")
                +" · 物品等級 "+info.optString("itemLevel","—")+" · "+(info.optBoolean("corrupted")?"已腐化":"未腐化");
        } else {
            identity=Appraisal.rarityLabel(rarity)+" "+info.optString("name")
                +(info.has("itemLevel")?"\n物品等級 "+info.optInt("itemLevel"):"")+(info.optBoolean("corrupted")?" · 已腐化":"");
        }
        if (info.has("linked")) identity+=" · "+info.optInt("linked")+" 連";
        addRow(content,label(identity,14,INK,false));
        org.json.JSONArray notRead=info.optJSONArray("unknown");
        if (notRead!=null && notRead.length()>0 && itemEntry!=null) {
            addRow(content,label("查價核心有 "+notRead.length()+" 條詞綴沒認出，下面的條件不包含它們。",13,GOLD,false));
        }
        if (item.foulbornHeld>0) addRow(content,label("穢生：先只用「名稱＋基底＋只看穢生」查。下面 "+item.foulbornHeld
            +" 條詞綴條件預設沒有套用（穢生詞綴在交易站的編號還沒核實，勾錯會查到 0 筆），要的話自己勾再重新查價。",13,GOLD,false));

        // 改版（Work #7241484951）：摘要（身分＋價格）→ 詞綴條件 → 掛單；寬的橫向畫面把條件與掛單左右並排
        addRow(content,label("價格",16,GOLD,true));
        renderPriceHeader();

        int conditionsStart=content.getChildCount();
        addRow(content,label("查價條件",16,GOLD,true));
        if (item.presetIds.size()>1) {
            LinearLayout presets=horizontal();
            for (String id:item.presetIds) {
                Button choose=action(presetLabel(id),()->{
                    try {
                        org.json.JSONArray all=item.raw.getJSONArray("presets");
                        for (int i=0;i<all.length();i++) if (all.getJSONObject(i).getString("id").equals(id)) item.select(all.getJSONObject(i),tierLadders);
                    } catch (org.json.JSONException ignored) {}
                    searchResult=null;
                    renderAppraisal();
                });
                if (id.equals(item.presetId)) {choose.setBackground(shape(GOLD,LINE,7));choose.setTextColor(BG);}
                presets.addView(choose,new LayoutParams(0,dp(36),1));
            }
            addRow(content,presets);
        }

        LinearLayout toggles=horizontal();
        if (item.filters.has("itemLevel")) toggles.addView(toggle("物等 ≥"+item.filters.optJSONObject("itemLevel").optInt("value"),
            item.itemLevelEnabled,v->item.itemLevelEnabled=v));
        if (item.filters.has("gemLevel")) toggles.addView(toggle("寶石等級 ≥"+item.filters.optJSONObject("gemLevel").optInt("value"),
            item.gemLevelEnabled,v->item.gemLevelEnabled=v));
        if (item.filters.has("quality")) toggles.addView(toggle("品質 ≥"+item.filters.optJSONObject("quality").optInt("value"),
            item.qualityEnabled,v->item.qualityEnabled=v));
        if (item.filters.has("linkedSockets")) toggles.addView(toggle("連線",item.linksEnabled,v->item.linksEnabled=v));
        Button tradeMode=action("交易："+TradeStatus.label()+" ▾",()->{});
        tradeMode.setOnClickListener(view->{
            List<String> labels=new ArrayList<>();
            for (int i=0;i<TradeStatus.OPTIONS.length;i++) labels.add(TradeStatus.OPTIONS[i][1]);
            dropdown(tradeMode,labels,-1,i->{
                TradeStatus.set(getContext(),TradeStatus.OPTIONS[i][0]);
                searchResult=null;
                renderAppraisal();
            });
        });
        toggles.addView(tradeMode,new LayoutParams(-2,dp(36)));
        HorizontalScrollView toggleScroll=new HorizontalScrollView(getContext());
        toggleScroll.addView(toggles);
        addRow(content,toggleScroll);

        String section=null;
        for (Appraisal.Row row:item.rows) {
            String heading=Appraisal.tagLabel(row.tag);
            if (!heading.equals(section)) {
                section=heading;
                addRow(content,label(heading,12,GOLD,true));
            }
            renderStatRow(row);
        }
        addRow(content,action(searchResult==null?"用這些條件查價":"改好條件，重新查價",this::runSearch));

        int listingsStart=content.getChildCount();
        if (searchResult!=null) {
            int count=listingCount(searchResult);
            if (count>0) {
                addRow(content,label("掛單（"+count+" 筆，便宜的在前）",16,GOLD,true));
                addRow(content,action((listingsOpen?"收起":"展開 "+count+" 筆")+"掛單",()->{listingsOpen=!listingsOpen;renderAppraisal();}));
                if (listingsOpen) renderListings(searchResult);
            }
        }
        int listingsEnd=content.getChildCount();
        if (wideLayout() && listingsEnd>listingsStart) sideBySide(conditionsStart,listingsStart,listingsEnd);
    }

    /** A landscape panel wide enough for two columns (GFN in landscape, a tablet): ≥ 560 dp and wider than tall. */
    private boolean wideLayout() {
        int w=getWidth()>0?getWidth():getResources().getDisplayMetrics().widthPixels;
        int h=getHeight()>0?getHeight():getResources().getDisplayMetrics().heightPixels;
        return w>=dp(560) && w>h;
    }

    /** Moves content rows [left, right) and [right, end) into two columns side by side, at the place of the first. */
    private void sideBySide(int left,int right,int end) {
        LinearLayout row=horizontal();
        row.setGravity(Gravity.TOP);
        LinearLayout a=new LinearLayout(getContext()), b=new LinearLayout(getContext());
        a.setOrientation(VERTICAL);b.setOrientation(VERTICAL);
        List<View> first=new ArrayList<>(), second=new ArrayList<>();
        for (int i=left;i<right;i++) first.add(content.getChildAt(i));
        for (int i=right;i<end;i++) second.add(content.getChildAt(i));
        for (View v:first) {android.view.ViewGroup.LayoutParams p=v.getLayoutParams();content.removeView(v);a.addView(v,p);}
        for (View v:second) {android.view.ViewGroup.LayoutParams p=v.getLayoutParams();content.removeView(v);b.addView(v,p);}
        LayoutParams pa=new LayoutParams(0,-2,1), pb=new LayoutParams(0,-2,1);
        pb.setMarginStart(dp(10));
        row.addView(a,pa);
        row.addView(b,pb);
        LayoutParams rp=new LayoutParams(-1,-2);
        rp.topMargin=dp(5);
        content.addView(row,left,rp);
    }

    private static int listingCount(org.json.JSONObject result) {
        org.json.JSONArray rows=result.optJSONArray("results");
        return rows==null?0:rows.length();
    }

    /** "參考價 12 神聖石（poe.ninja）": tap opens the poe.ninja page. */
    private void renderNinja() {
        org.json.JSONObject n=ninjaResult;
        if (n==null) return;
        String unit="div".equals(n.optString("currency"))?"神聖石":"混沌石";
        String text="參考價 "+Appraisal.number(n.optDouble("amount"))+" "+unit+"（poe.ninja"
            +(n.optBoolean("intl")?" 國際服":"")+(n.optBoolean("lowConfidence")?" · 樣本少":"")+"）";
        // poe.ninja 這裡查的是名稱＋基底，不分穢生：穢生版只當普通版參考，掛單價以下方交易站（已篩穢生）為準
        if (appraisal!=null && appraisal.item.optBoolean("foulborn")) text+="\n↑ 普通版參考價；穢生版價格看下方交易站（已只篩穢生）";
        TextView line=label(text,13,MUTED,false);
        String url=n.optString("url");
        if (!url.isEmpty()) line.setOnClickListener(view->openUrl(url));
        addRow(content,line);
    }

    /** Price summary and the search buttons, shown right under the item identity. */
    private void renderPriceHeader() {
        renderNinja();
        LinearLayout go=horizontal();
        go.addView(action(searchResult==null?"查價":"重新查價",this::runSearch),new LayoutParams(0,dp(42),2));
        go.addView(action("交易網頁",this::openTradeSite),new LayoutParams(0,dp(42),1));
        addRow(content,go);
        if (!searchError.isEmpty()) {
            addRow(content,label(searchError,13,GOLD,false));
            if (searchError.contains("驗證")) addRow(content,action("開啟交易站驗證頁",()->{
                Intent open=new Intent(getContext(),TradeVerifyActivity.class).putExtra("realm",realm());
                open.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                getContext().startActivity(open);
            }));
        }
        if (searchResult!=null) renderSearchResult(searchResult);
    }

    private String presetLabel(String id) {
        switch (id) {
            case "filters.preset_exact": return "完整詞綴";
            case "filters.preset_pseudo": return "合計屬性";
            case "filters.preset_base_item": return "僅基底";
            case "filters.preset_bulk": return "大量交易";
            default: return id.replaceFirst("^filters\\.preset_","");
        }
    }

    private android.widget.CheckBox toggle(String text,boolean checked,java.util.function.Consumer<Boolean> set) {
        android.widget.CheckBox box=new android.widget.CheckBox(getContext());
        box.setText(text);
        box.setTextSize(12);
        box.setTextColor(INK);
        box.setChecked(checked);
        box.setOnCheckedChangeListener((view,value)->set.accept(value));
        return box;
    }

    private void renderStatRow(Appraisal.Row row) {
        LinearLayout actions=horizontal();
        android.widget.CheckBox enabled=new android.widget.CheckBox(getContext());
        enabled.setContentDescription("篩選 "+row.text);
        enabled.setChecked(row.enabled);
        enabled.setPadding(0,0,0,0);
        enabled.setOnCheckedChangeListener((view,checked)->{row.enabled=checked;row.edited=true;});
        actions.addView(enabled,new LayoutParams(dp(30),dp(36)));
        // The stat as it reads on the item: "#" replaced by the observed value.
        long marks=row.text.chars().filter(c->c=='#').count();
        String shown=row.observed.isEmpty()?row.text:marks==1?row.text.replaceFirst("#",java.util.regex.Matcher.quoteReplacement(row.observed))
            :row.observed+"  "+row.text;
        boolean odd=!row.suspect.isEmpty();
        TextView name=label((odd?"⚠ ":"")+shown+(row.tier>0?"  T"+row.tier:""),13,odd?(row.impossible?WARN:GOLD):INK,row.enabled);
        name.setPadding(0,0,dp(4),0);
        if (odd) name.setOnClickListener(view->Toast.makeText(getContext(),row.suspect.substring(2),Toast.LENGTH_LONG).show());
        actions.addView(name,new LayoutParams(0,-2,1));
        if (row.hasRoll && !row.fixed) {
            Button pick=action(rangeCaption(row)+" ▾",()->{});
            pick.setTextSize(12);
            pick.setPadding(dp(6),0,dp(6),0);
            pick.setMaxWidth(dp(120));
            pick.setContentDescription("選擇搜尋區間");
            pick.setOnClickListener(view->chooseRange(view,row));
            actions.addView(pick,new LayoutParams(-2,dp(34)));
        } else if (row.fixed) {
            actions.addView(label("固定",11,MUTED,false));
        }
        addRow(content,actions);
    }

    /** One dropdown per stat: T1 a~b, T2 a~b, …, at least the current value, any, custom. */
    private void chooseRange(View anchor,Appraisal.Row row) {
        List<String> labels=new ArrayList<>();
        java.util.List<Runnable> picks=new java.util.ArrayList<>();
        for (AffixFilter.Band band:row.bands) {
            String label=(band.tier>0?"T"+band.tier+"  ":"合法範圍  ")+band.min+"~"+band.max+(band.tier>0&&band.tier==row.tier?"  ← 這件":"");
            labels.add(label);
            picks.add(()->{row.range.min=""+band.min;row.range.max=band.tier>0?"":""+band.max;});
        }
        if (!row.observed.isEmpty()) {
            labels.add("≥ 目前數值 "+row.observed);
            picks.add(()->{row.range.min=row.observed;row.range.max="";});
        }
        labels.add("不限");
        picks.add(()->{row.range.min="";row.range.max="";});
        int custom=picks.size();
        labels.add("自訂…");
        picks.add(null);
        dropdown(anchor,labels,-1,i->{
            if (i==custom) {
                LinearLayout host=new LinearLayout(getContext());
                host.setOrientation(VERTICAL);
                int at=content.indexOfChild((View)anchor.getParent());
                content.addView(host,at+1,new LayoutParams(-1,-2));
                editRange(host,row.range,0,()->{
                    host.removeAllViews();
                    LinearLayout bounds=horizontal();
                    bounds.addView(action("下限 "+(row.range.min.isEmpty()?"不限":row.range.min),()->editRange(host,row.range,0,()->{row.enabled=true;row.edited=true;renderAppraisal();})),
                        new LayoutParams(0,dp(34),1));
                    bounds.addView(action("上限 "+(row.range.max.isEmpty()?"不限":row.range.max),()->editRange(host,row.range,1,()->{row.enabled=true;row.edited=true;renderAppraisal();})),
                        new LayoutParams(0,dp(34),1));
                    bounds.addView(action("完成",()->{row.enabled=true;row.edited=true;renderAppraisal();}),new LayoutParams(dp(60),dp(34)));
                    host.addView(bounds);
                });
                return;
            }
            picks.get(i).run();
            row.enabled=!(row.range.min.isEmpty()&&row.range.max.isEmpty())||row.enabled;
            row.edited=true;
            renderAppraisal();
        });
    }

    private static String rangeCaption(Appraisal.Row row) {
        String min=row.range.min,max=row.range.max;
        if (min.isEmpty() && max.isEmpty()) return "不限";
        if (!min.isEmpty() && min.equals(max)) return "= "+min;
        if (max.isEmpty()) {
            for (AffixFilter.Band band:row.bands) if (band.tier>0 && Integer.toString(band.min).equals(min)) return "T"+band.tier+" ≥"+min;
            return "≥ "+min;
        }
        if (min.isEmpty()) return "≤ "+max;
        return min+"～"+max;
    }

    private void chooseLeague(View anchor) {
        String stored=preferences.getString("trade_leagues_"+realm(),"");
        java.util.List<String> names=new java.util.ArrayList<>();
        try {
            org.json.JSONArray all=new org.json.JSONArray(stored.isEmpty()?"[]":stored);
            for (int i=0;i<all.length();i++) names.add(all.getString(i));
        } catch (org.json.JSONException ignored) {}
        if (names.isEmpty()) {
            appraisalStatus="正在取得聯盟清單…";
            renderAppraisal();
            refreshLeague(()->{appraisalStatus="";renderAppraisal();});
            return;
        }
        List<String> labels=new ArrayList<>(names);
        labels.add("重新取得清單");
        dropdown(anchor,labels,names.indexOf(league()),i->{
            if (i==names.size()) {
                preferences.edit().remove("trade_leagues_"+realm()).apply();
                chooseLeague(anchor);
            } else {
                preferences.edit().putString("trade_league_"+realm(),names.get(i)).apply();
                if (itemEntry!=null) showItemText(itemEntry);
            }
        });
    }

    private void runSearch() {
        Appraisal item=appraisal;
        if (item==null) return;
        searchError="";
        searchDropped="";
        searchResult=null;
        listingsOpen=true;
        appraisalStatus="查價中…（"+(realm().equals("tw")?"台服":"國際服")+" · "+(league().isEmpty()?"Standard":league())+"）";
        renderAppraisal();
        long searchStart=android.os.SystemClock.elapsedRealtime();
        try {
            appraiser().search(item.presetId,item.statEdits(),item.filterEdits(),true,(result,error)->{
                boolean ok=error==null && result.optBoolean("ok");
                Diagnostics.record(getContext(),DiagnosticLog.Category.TRADE,ok,android.os.SystemClock.elapsedRealtime()-searchStart,
                    ok?DiagnosticLog.Code.NONE:Appraisal.tradeErrorCode(error!=null?error:result.optString("error")),ok?result.optInt("total"):0);
                if (disposed || appraisal!=item) return;
                appraisalStatus="";
                if (error!=null) searchError=Appraisal.friendlyTradeError(error);
                else if (!result.optBoolean("ok")) searchError=Appraisal.friendlyTradeError(result.optString("error"));
                else {
                    searchResult=result;
                    org.json.JSONObject asked=result.optJSONObject("request");
                    searchDropped=asked==null?"":Appraisal.droppedNote(TradeStatus.droppedStatIds(asked.toString(),appraiser().lastSearchBody()));
                }
                renderAppraisal();
            });
        } catch (org.json.JSONException impossible) {searchError="查詢條件格式錯誤";renderAppraisal();}
    }

    private void renderSearchResult(org.json.JSONObject result) {
        if ("bulk".equals(result.optString("api"))) {
            addRow(content,label("此物品屬於大量交易（通貨兌換）。請按「交易網頁」查看兌換價格。",13,MUTED,false));
            return;
        }
        int total=result.optInt("total");
        org.json.JSONArray rows=result.optJSONArray("results");
        int shown=rows==null?0:rows.length();
        if (!searchDropped.isEmpty()) addRow(content,label(searchDropped,12,GOLD,false));
        if (rows==null || shown==0) {
            addRow(content,label("【零筆】交易站有回應，但沒有符合條件的掛單（不是錯誤，也沒有自動放寬）。可自己放寬區間或取消部分詞綴後重新查價。",13,MUTED,false));
            return;
        }
        String summary=Appraisal.suggestion(rows);
        String all="共 "+total+" 筆"+(result.optBoolean("inexact")?"以上":"");
        addRow(content,label(summary.isEmpty()?all:summary+" · "+all,15,GOLD,true));
    }

    private void renderListings(org.json.JSONObject result) {
        org.json.JSONArray rows=result.optJSONArray("results");
        int shown=rows==null?0:rows.length();
        if (shown==0) return;
        for (int i=0;i<shown;i++) {
            org.json.JSONObject row=rows.optJSONObject(i);
            if (row==null) continue;
            String price=row.has("amount")?Appraisal.number(row.optDouble("amount"))+" "+currencyLabel(row.optString("currency")):"未標價";
            String extra=(row.has("itemLevel")?" · 物等 "+row.optString("itemLevel"):"")
                +(row.has("level")?" · 等級 "+row.optString("level"):"")
                +(row.has("quality")?" · 品質 "+row.optString("quality"):"")
                +(row.optBoolean("corrupted")?" · 腐化":"");
            addRow(content,label(price+" · "+row.optString("relative")+" · "+row.optString("status")+extra,13,INK,false));
        }
    }

    static String currencyLabel(String id) {return Appraisal.currencyLabel(id);}

    private void openTradeSite() {
        Appraisal item=appraisal;
        if (item==null) return;
        String ready=searchResult==null?"":searchResult.optString("webUrl");
        Runnable back=this::renderAppraisal;
        if (!ready.isEmpty()) {openTradeWeb(ready,back);return;}
        try {
            appraiser().search(item.presetId,item.statEdits(),item.filterEdits(),false,(result,error)->{
                if (error==null && result.optBoolean("ok") && !result.optString("webUrl").isEmpty()) openTradeWeb(result.optString("webUrl"),back);
                else Toast.makeText(getContext(),"無法產生交易網址",Toast.LENGTH_SHORT).show();
            });
        } catch (org.json.JSONException ignored) {}
    }

    // ---- Official trade site inside the panel (台服 pathofexile.tw is Chinese; 國際服 is English) ----

    private static final String[] TRADE_WEB_HOSTS={"pathofexile.tw","www.pathofexile.tw","www.pathofexile.com","pathofexile.com",
        "challenges.cloudflare.com"};
    private android.webkit.WebView tradeWeb;
    private LinearLayout tradeBox;
    private String tradeWebUrl="";

    static boolean tradeWebHost(String url) {
        try {
            android.net.Uri uri=android.net.Uri.parse(url);
            if (!"https".equals(uri.getScheme())) return false;
            for (String host:TRADE_WEB_HOSTS) if (host.equals(uri.getHost())) return true;
        } catch (RuntimeException ignored) {}
        return false;
    }

    private String tradeHome() {return tradeHome(realm());}

    private String tradeHome(String forRealm) {
        String league=preferences.getString("trade_league_"+forRealm,"");
        if (league.isEmpty()) league="Standard";
        return (forRealm.equals("tw")?"https://pathofexile.tw":"https://www.pathofexile.com")+"/trade/search/"+android.net.Uri.encode(league);
    }

    private static boolean intlTradeUrl(String url) {
        try {String host=android.net.Uri.parse(url).getHost();return "www.pathofexile.com".equals(host)||"pathofexile.com".equals(host);}
        catch (RuntimeException bad) {return false;}
    }

    /** Opens the other realm's trade site; fetches that realm's league first when none is stored. */
    private void switchTradeRealm(Runnable parent) {
        String other=intlTradeUrl(tradeWebUrl)?"tw":"intl";
        if (!preferences.getString("trade_league_"+other,"").isEmpty()) {openTradeWeb(tradeHome(other),parent);return;}
        appraiser().leagues(other,(result,error)->{
            if (disposed) return;
            if (error==null && result.optBoolean("ok") && !result.optString("picked").isEmpty())
                preferences.edit().putString("trade_league_"+other,result.optString("picked")).apply();
            openTradeWeb(tradeHome(other),parent);
        });
    }

    private boolean tradeZhOn() {return preferences.getBoolean("trade_zh",true);}

    /** Loads the 英→中 dictionary (network, cached 3 days) and translates the page when ready. */
    private void translateTradePage() {
        android.webkit.WebView web=tradeWeb;
        if (web==null || !tradeZhOn() || !intlTradeUrl(String.valueOf(web.getUrl()))) return;
        Context context=getContext().getApplicationContext();
        io.execute(()->{
            String dict=TradeZh.dictionary(context);
            post(()->{
                if (dict==null) {Toast.makeText(getContext(),"中文化資料暫時無法取得",Toast.LENGTH_SHORT).show();return;}
                if (tradeWeb==web && intlTradeUrl(String.valueOf(web.getUrl()))) {
                    web.evaluateJavascript(ZH_SCRIPT,null);
                    web.evaluateJavascript(ZH_INPUT,null);
                }
            });
        });
    }

    /** Translates text nodes / placeholders of the international trade site with the 台服 wording. */
    private static final String ZH_SCRIPT="(function(){if(window.__poeZh)return;var raw=PoeReader.zhDict();if(!raw)return;var d;"
        +"try{d=JSON.parse(raw)}catch(e){return}window.__poeZh=1;var T=d.t||{},P=d.p||{};"
        +"function tr(s){var k=s.trim();if(!k||k.length>300)return null;var z=T[k]||P[k];if(z)return s.replace(k,z);"
        +"if(/\\d/.test(k)){var n=[];var key=k.replace(/\\d+(?:\\.\\d+)?/g,function(m){n.push(m);return '#'});z=P[key]||T[key];"
        +"if(z){var i=0;return s.replace(k,z.replace(/#/g,function(){return i<n.length?n[i++]:'#'}));}}return null}"
        +"var seen=new WeakMap();function text(node){var v=node.nodeValue;if(seen.get(node)===v)return;var r=tr(v);"
        +"if(r!=null&&r!==v)node.nodeValue=r;seen.set(node,node.nodeValue)}"
        +"function walk(root){if(!root)return;if(root.nodeType===3){var pt=root.parentNode&&root.parentNode.tagName;if(pt!=='SCRIPT'&&pt!=='STYLE'&&pt!=='TEXTAREA')text(root);return}"
        +"if(root.nodeType!==1)return;var tag=root.tagName;if(tag==='SCRIPT'||tag==='STYLE'||tag==='TEXTAREA')return;"
        +"var w=document.createTreeWalker(root,NodeFilter.SHOW_TEXT,null),n;while((n=w.nextNode())){var p=n.parentNode&&n.parentNode.tagName;"
        +"if(p==='SCRIPT'||p==='STYLE'||p==='TEXTAREA')continue;text(n)}"
        +"var list=root.querySelectorAll?root.querySelectorAll('input[placeholder]'):[];for(var i=0;i<list.length;i++){var q=tr(list[i].placeholder);if(q)list[i].placeholder=q}}"
        +"var pending=[],busy=false;new MutationObserver(function(ms){for(var i=0;i<ms.length;i++){var m=ms[i];"
        +"if(m.type==='characterData')pending.push(m.target);else for(var j=0;j<m.addedNodes.length;j++)pending.push(m.addedNodes[j])}"
        +"if(!busy){busy=true;requestAnimationFrame(function(){busy=false;var l=pending;pending=[];for(var k=0;k<l.length;k++)walk(l[k])})}})"
        +".observe(document.body,{childList:true,subtree:true,characterData:true});walk(document.body)})();";

    /**
     * Chinese typed into any text box of the international site: a small list under the box with
     * 中文 → English (items, stats, filters); picking one puts the English text in the box so the
     * site's own suggestions appear (and are shown in Chinese by ZH_SCRIPT).
     */
    private static final String ZH_INPUT="(function(){if(window.__poeZhInput)return;var raw=PoeReader.zhDict();if(!raw)return;var d;"
        +"try{d=JSON.parse(raw)}catch(e){return}window.__poeZhInput=1;var R=[];"
        +"function add(m){for(var en in m){var zh=m[en];if(/[\\u3400-\\u9fff]/.test(zh))R.push([zh,en,zh.replace(/[\\s#+%]/g,'')])}}add(d.t||{});add(d.p||{});"
        +"var box=document.createElement('div');box.setAttribute('data-poe-reader','1');"
        +"box.style.cssText='position:fixed;z-index:2147483647;background:#221d18;border:1px solid #e8b779;max-height:45vh;overflow:auto;display:none;font-size:15px;line-height:1.3';"
        +"document.body.appendChild(box);function hide(){box.style.display='none'}"
        +"document.addEventListener('input',function(e){var t=e.target;if(!t||t.tagName!=='INPUT'||t.__poeSetting)return;var v=(t.value||'').trim();"
        +"if(!/[\\u3400-\\u9fff]/.test(v)){hide();return}var q=v.replace(/[\\s#+%]/g,'');var hits=[];"
        +"for(var i=0;i<R.length;i++){if(R[i][2].indexOf(q)>=0)hits.push(R[i])}"
        +"hits.sort(function(a,b){return a[2].length-b[2].length});hits=hits.slice(0,8);box.innerHTML='';if(!hits.length){hide();return}"
        +"hits.forEach(function(h){var row=document.createElement('div');row.textContent=h[0]+'  →  '+h[1];"
        +"row.style.cssText='padding:9px 10px;color:#f7ebd9;border-bottom:1px solid #564433';"
        +"row.addEventListener('pointerdown',function(ev){ev.preventDefault();var en=h[1].replace(/#/g,'').replace(/\\s+/g,' ').trim();"
        +"t.__poeSetting=1;t.value=en;t.dispatchEvent(new Event('input',{bubbles:true}));t.__poeSetting=0;hide();t.focus()});box.appendChild(row)});"
        +"var r=t.getBoundingClientRect();box.style.left=r.left+'px';box.style.top=(r.bottom+2)+'px';box.style.width=Math.max(r.width,260)+'px';box.style.display='block'},true);"
        +"document.addEventListener('pointerdown',function(e){if(!box.contains(e.target)&&e.target.tagName!=='INPUT')hide()},true)})();";

    /** Remembers the page's last focused text box, for 中文→英文 fill-in. */
    private static final String FOCUS_HOOK="(function(){if(window.__poeFocus)return;window.__poeFocus=1;"
        +"document.addEventListener('focusin',function(e){var t=e.target;if(t&&t.tagName==='INPUT'&&(t.type==='text'||t.type==='search'||!t.type))window.__poeLastInput=t},true)})();";

    private List<String[]> reverseDictionary;

    /** 中文 → the English text the international site understands (items, stats, filters). */
    private void tradeHints(String term) {
        if (tradeHints==null) return;
        tradeHints.removeAllViews();
        String dict=TradeZh.dictionary(getContext().getApplicationContext());
        if (dict==null) {tradeHints.addView(label("中文化資料還沒載入，稍後再試",12,MUTED,false));return;}
        if (reverseDictionary==null) {
            reverseDictionary=new ArrayList<>();
            try {
                org.json.JSONObject d=new org.json.JSONObject(dict);
                for (String key:new String[]{"t","p"}) {
                    org.json.JSONObject map=d.optJSONObject(key);
                    if (map==null) continue;
                    for (java.util.Iterator<String> it=map.keys();it.hasNext();) {
                        String en=it.next();
                        reverseDictionary.add(new String[]{en,map.optString(en),Poedb.norm(map.optString(en))});
                    }
                }
            } catch (org.json.JSONException ignored) {}
        }
        String wanted=Poedb.norm(term);
        List<String[]> found=new ArrayList<>();
        for (String[] row:reverseDictionary) if (row[2].contains(wanted)) found.add(row);
        found.sort((a,b)->Integer.compare(a[2].length(),b[2].length()));
        if (found.isEmpty()) {tradeHints.addView(label("找不到「"+term+"」",12,MUTED,false));return;}
        tradeHints.addView(label("點一下填進網頁上一次點的搜尋框（國際服只認英文）",11,MUTED,false));
        for (int i=0;i<Math.min(6,found.size());i++) {
            String[] row=found.get(i);
            String english=row[0].replace("#","").replaceAll("\\s+"," ").trim();
            Button pick=action(row[1]+"  →  "+row[0],()->{
                if (tradeWeb!=null) tradeWeb.evaluateJavascript("(function(v){var a=window.__poeLastInput;if(!a)return;a.focus();a.value=v;"
                    +"a.dispatchEvent(new Event('input',{bubbles:true}));})("+org.json.JSONObject.quote(english)+")",null);
                tradeHints.removeAllViews();
            });
            pick.setTextSize(12);
            pick.setAllCaps(false);
            tradeHints.addView(pick,new LayoutParams(-1,-2));
        }
    }

    private LinearLayout tradeHints;

    /** Copies the whisper (or any text the trade page copies) to the Android clipboard. */
    private final class TradeBridge {
        @android.webkit.JavascriptInterface public String zhDict() {
            String dict=TradeZh.dictionary(getContext().getApplicationContext());
            return dict==null?"":dict;
        }
        @android.webkit.JavascriptInterface public void copy(String text) {
            post(()->{
                if (tradeWeb==null || text==null || text.isEmpty()) return;
                String page=String.valueOf(tradeWeb.getUrl());
                if (PobSources.pageHost(page)) {
                    // build guide page: a copied PoB code or share link opens in the PoB viewer
                    String t=text.trim();
                    if (PobCode.looksLikeCode(t)) {closeTradeWeb();showPob(t);}
                    else if (PobSources.rawUrl(t)!=null) {closeTradeWeb();importPob(t);}
                    return;
                }
                if (!tradeWebHost(page)) return;
                ClipboardManager clipboard=(ClipboardManager)getContext().getSystemService(Context.CLIPBOARD_SERVICE);
                if (clipboard!=null) clipboard.setPrimaryClip(ClipData.newPlainText("POE",text));
                Toast.makeText(getContext(),text.startsWith("@")?"已複製密語，到遊戲聊天貼上":"已複製",Toast.LENGTH_SHORT).show();
            });
        }
    }

    /** Hooks the page's clipboard writes (whisper button) so they reach the Android clipboard. */
    private static final String COPY_HOOK="(function(){if(window.__poeReaderCopy)return;window.__poeReaderCopy=1;"
        +"var w=function(t){PoeReader.copy(String(t));return Promise.resolve();};"
        +"try{if(window.Clipboard)Clipboard.prototype.writeText=w;}catch(e){}"
        +"try{if(navigator.clipboard)Object.defineProperty(navigator.clipboard,'writeText',{value:w,configurable:true});}catch(e){}"
        +"document.addEventListener('copy',function(){try{var a=document.activeElement,s='';"
        +"if(a&&(a.tagName==='TEXTAREA'||a.tagName==='INPUT')&&a.selectionEnd>a.selectionStart)s=a.value.substring(a.selectionStart,a.selectionEnd);"
        +"else if(window.getSelection)s=String(window.getSelection());if(s)PoeReader.copy(s);}catch(e){}},true);})();";

    private android.webkit.WebView tradeWebView() {
        if (tradeWeb!=null) return tradeWeb;
        android.webkit.WebView web=new android.webkit.WebView(getContext());
        android.webkit.WebSettings settings=web.getSettings();
        settings.setJavaScriptEnabled(true);
        settings.setDomStorageEnabled(true);
        settings.setUseWideViewPort(true);
        settings.setLoadWithOverviewMode(true);
        settings.setBuiltInZoomControls(true);
        settings.setDisplayZoomControls(false);
        settings.setAllowFileAccess(false);
        settings.setAllowContentAccess(false);
        settings.setUserAgentString(AppraiserEngine.userAgent(getContext()));
        android.webkit.CookieManager.getInstance().setAcceptCookie(true);
        android.webkit.CookieManager.getInstance().setAcceptThirdPartyCookies(web,true);
        web.addJavascriptInterface(new TradeBridge(),"PoeReader");
        web.setWebViewClient(new android.webkit.WebViewClient() {
            @Override public boolean shouldOverrideUrlLoading(android.webkit.WebView view,android.webkit.WebResourceRequest request) {
                String url=request.getUrl().toString();
                if (tradeWebHost(url) || PobSources.pageHost(url)) return false;
                openExternal(url);        // other sites (login providers etc.) open in the browser
                return true;
            }
            @Override public void onPageFinished(android.webkit.WebView view,String url) {
                if (PobSources.pageHost(url)) view.evaluateJavascript(COPY_HOOK,null);   // 「Copy PoB」 → app
                // fit the page to the small window: a narrower layout viewport, so the whole page shows (pinch to enlarge)
                if (tradeWebHost(url)) view.evaluateJavascript("(function(){var m=document.querySelector('meta[name=viewport]');if(!m){m=document.createElement('meta');m.name='viewport';document.head.appendChild(m);}m.content='width=760,initial-scale=0.1';})()",null);
                if (tradeWebHost(url)) {
                    view.evaluateJavascript(COPY_HOOK,null);
                    view.evaluateJavascript(FOCUS_HOOK,null);
                    translateTradePage();
                }
                android.webkit.CookieManager.getInstance().flush();
            }
        });
        tradeWeb=web;
        return web;
    }

    /** Shows the trade site in the panel; 上一頁 returns to {@code parent}. */
    private void openTradeWeb(String url,Runnable parent) {openTradeWeb(url,parent,"");}

    /** {@code note}: one warning line above the page (e.g. conditions the realm did not know), "" for none. */
    private void openTradeWeb(String url,Runnable parent,String note) {
        boolean buildPage=PobSources.pageHost(url);
        if (!tradeWebHost(url) && !buildPage) {openUrl(url);return;}
        endInput();
        resetRequest();
        clear();
        android.webkit.WebView web=tradeWebView();
        tradeBox=new LinearLayout(getContext());
        tradeBox.setOrientation(VERTICAL);
        LinearLayout bar=horizontal();
        bar.addView(action("上一頁",()->{closeTradeWeb();parent.run();}),new LayoutParams(dp(62),dp(36)));
        LayoutParams small=new LayoutParams(dp(50),dp(36));
        small.setMarginStart(dp(3));
        bar.addView(action("首頁",()->{closeTradeWeb();home();}),small);
        bar.addView(action("←",()->{if (web.canGoBack()) web.goBack();}),new LayoutParams(dp(40),dp(36)));
        bar.addView(action("↻",web::reload),new LayoutParams(dp(40),dp(36)));
        bar.addView(new View(getContext()),new LayoutParams(0,1,1));
        boolean intl=intlTradeUrl(url);
        if (!buildPage) bar.addView(action(intl?"切到台服":"切到國際服",()->switchTradeRealm(parent)),new LayoutParams(-2,dp(36)));
        if (intl) {
            Button zh=action(tradeZhOn()?"中文化 開":"中文化 關",()->{});
            zh.setOnClickListener(view->{
                preferences.edit().putBoolean("trade_zh",!tradeZhOn()).apply();
                zh.setText(tradeZhOn()?"中文化 開":"中文化 關");
                web.reload();
            });
            bar.addView(zh,new LayoutParams(-2,dp(36)));
        }
        bar.addView(action("外部",()->openExternal(String.valueOf(web.getUrl()))),new LayoutParams(-2,dp(36)));
        HorizontalScrollView barScroll=new HorizontalScrollView(getContext());
        barScroll.setHorizontalScrollBarEnabled(false);
        barScroll.addView(bar);
        tradeBox.addView(barScroll,new LayoutParams(-1,-2));
        if (buildPage) tradeBox.addView(label("按頁面上的「Copy PoB」或複製分享碼／連結，會自動在 PoB 頁打開",11,GOLD,false));
        else tradeBox.addView(label(intl?"國際服 · 網頁搜尋框可直接打中文，從下面跳出的選項點一下 · Whisper 自動複製"
            :"台服交易站（中文）· 按「密語」會自動複製，到遊戲聊天貼上 · 一直轉圈：按 ↻ 或「外部」",11,MUTED,false));
        if (note!=null && !note.isEmpty()) tradeBox.addView(label(note,12,GOLD,false));
        tradeHints=new LinearLayout(getContext());
        tradeHints.setOrientation(VERTICAL);
        tradeBox.addView(tradeHints,new LayoutParams(-1,-2));
        if (web.getParent() instanceof android.view.ViewGroup) ((android.view.ViewGroup)web.getParent()).removeView(web);
        tradeBox.addView(web,new LayoutParams(-1,0,1));
        scroll.setVisibility(GONE);
        addView(tradeBox,indexOfChild(scroll)+1,new LayoutParams(-1,0,1));
        keyboard.webInput(true);
        if (!url.equals(tradeWebUrl) || web.getUrl()==null) {tradeWebUrl=url;web.loadUrl(url);}
    }

    private void closeTradeWeb() {
        if (tradeBox==null) return;
        removeView(tradeBox);
        tradeBox=null;
        tradeHints=null;
        scroll.setVisibility(VISIBLE);
        keyboard.webInput(false);
    }

    private void openExternal(String url) {
        Intent view=new Intent(Intent.ACTION_VIEW,android.net.Uri.parse(url));
        view.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        try {getContext().startActivity(view);}
        catch (android.content.ActivityNotFoundException missing) {
            Toast.makeText(getContext(),"找不到瀏覽器",Toast.LENGTH_SHORT).show();
        }
    }

    private void openUrl(String url) {
        if (!AppraiserEngine.allowedTradeUrl(url)) return;
        Intent view=new Intent(Intent.ACTION_VIEW,android.net.Uri.parse(url));
        view.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        try {getContext().startActivity(view);}
        catch (android.content.ActivityNotFoundException missing) {
            Toast.makeText(getContext(),"找不到瀏覽器",Toast.LENGTH_SHORT).show();
        }
    }

    private void closeRangeEditor() {
        if (rangeEditor!=null) {
            android.view.ViewParent parent=rangeEditor.getParent();
            if (parent instanceof LinearLayout) ((LinearLayout)parent).removeView(rangeEditor);
            rangeEditor=null;
        }
    }

    private void editRange(LinearLayout host,ItemReadout.Range range,int mode,Runnable changed) {
        closeRangeEditor();
        rangeEditor=new LinearLayout(getContext());
        rangeEditor.setOrientation(VERTICAL);
        StringBuilder input=new StringBuilder(mode==1?range.max:mode==0?range.min:"");
        TextView preview=label(input.length()==0?"未設定":input.toString(),15,INK,true);
        rangeEditor.addView(preview,new LayoutParams(-1,-2));
        for (String keys : new String[]{"789","456","123","-0."}) {
            LinearLayout digits=horizontal();
            for (int i=0;i<keys.length();i++) {
                char key=keys.charAt(i);
                digits.addView(action(String.valueOf(key),()->{
                    if (input.length()>=12 || (key=='-'&&input.length()!=0) || (key=='.'&&input.indexOf(".")>=0)) return;
                    input.append(key);
                    preview.setText(input.toString());
                }),new LayoutParams(0,dp(32),1));
            }
            rangeEditor.addView(digits,new LayoutParams(-1,-2));
        }
        LinearLayout buttons=horizontal();
        buttons.addView(action("退格",()->{
            if (input.length()>0) input.setLength(input.length()-1);
            preview.setText(input.length()==0?"未設定":input.toString());
        }),new LayoutParams(0,dp(36),1));
        buttons.addView(action("清除",()->{input.setLength(0);preview.setText("未設定");}),
            new LayoutParams(0,dp(36),1));
        buttons.addView(action("套用",()->{
            String value=input.toString();
            try {
                if (!value.isEmpty()) new java.math.BigDecimal(value);
                String low=mode==1?range.min:value;
                String high=mode==0?range.max:mode==3?"":value;
                if (!low.isEmpty()&&!high.isEmpty()
                    &&new java.math.BigDecimal(low).compareTo(new java.math.BigDecimal(high))>0) {
                    preview.setText("最小值不能大於最大值");
                    return;
                }
            } catch (NumberFormatException error) {
                preview.setText("請輸入有效數值");
                return;
            }
            if (mode!=1) range.min=value;
            if (mode!=0) range.max=mode==3?"":value;
            closeRangeEditor();
            changed.run();
        }),new LayoutParams(0,dp(36),1));
        rangeEditor.addView(buttons,new LayoutParams(-1,-2));
        host.addView(rangeEditor,new LayoutParams(-1,-2));
    }

    void managePersonalEntries() {
        endInput();
        resetRequest();
        clear();
        backBar(this::home);
        LinearLayout bar=horizontal();
        bar.addView(label("自訂資料",18,INK,true),new LayoutParams(0,-2,1));
        bar.addView(action("新增資料",()->editPersonalEntry(null)),new LayoutParams(dp(87),dp(42)));
        addRow(content,bar);
        if (getContext() instanceof Activity) {
            Button transfer=action("匯入／匯出",()->{});
            transfer.setOnClickListener(anchor->{
                int[] codes={NoteTransfer.IMPORT,NoteTransfer.EXPORT_JSON,NoteTransfer.EXPORT_CSV};
                dropdown(anchor,java.util.Arrays.asList("匯入 JSON／CSV","匯出 JSON","匯出 CSV"),-1,i->transferNotes(codes[i]));
            });
            addRow(content,transfer);
            addRow(content,label("匯入與匯出包含名稱、關鍵字和文字內容。",12,MUTED,false));
        }
        List<PersonalEntries.Note> notes=personal.all();
        if (notes.isEmpty()) {
            addRow(content,label("加入筆記或表格圖片，就能在搜尋列用名稱找到。",14,MUTED,false));
        }
        for (PersonalEntries.Note note : notes) {
            addRow(content,entryRow(note.entry(),()->showPersonalEntry(note,this::managePersonalEntries)));
        }
    }

    private void transferNotes(int request) {
        boolean csv=request==NoteTransfer.EXPORT_CSV;
        Intent file;
        if (request==NoteTransfer.IMPORT) {
            file=new Intent(Intent.ACTION_OPEN_DOCUMENT).setType("*/*");
        } else {
            file=new Intent(Intent.ACTION_CREATE_DOCUMENT).setType(csv?"text/csv":"application/json")
                .putExtra(Intent.EXTRA_TITLE,csv?"poe-notes.csv":"poe-notes.json");
        }
        file.addCategory(Intent.CATEGORY_OPENABLE);
        try {((Activity)getContext()).startActivityForResult(file,request);}
        catch (RuntimeException error) {Toast.makeText(getContext(),"找不到檔案選擇器。",Toast.LENGTH_SHORT).show();}
    }

    private void editPersonalEntry(String id) {
        Intent intent=new Intent(getContext(),NoteActivity.class).putExtra(NoteActivity.NOTE_ID,id);
        ((Activity)getContext()).startActivityForResult(intent,NoteActivity.EDIT_REQUEST);
    }

    private void openEntry(Poedb.Entry entry,Runnable parent) {
        if (entry.noteId==null) {
            Poedb.Entry boss=BossCatalog.entry(entry.slug);
            if (BossCatalog.encounter(entry.slug)==null && boss!=null) {
                showBossName(boss,parent);
            } else open(entry.slug,parent);
            return;
        }
        PersonalEntries.Note note=personal.get(entry.noteId);
        if (note==null) {
            parent.run();
            Toast.makeText(getContext(),"這筆自訂資料已刪除。",Toast.LENGTH_SHORT).show();
        } else showPersonalEntry(note,parent);
    }

    private void showPersonalEntry(PersonalEntries.Note note,Runnable parent) {
        endInput();
        resetRequest();
        clear();
        LinearLayout bar=detailBar(parent,note.entry());
        if (!compact) bar.addView(action("編輯",()->editPersonalEntry(note.id)),new LayoutParams(dp(65),dp(37)));
        addRow(content,label(note.title,21,INK,true));
        if (!note.body.isEmpty()) {
            TextView body=label(note.body,15,INK,false);
            if (!compact) body.setTextIsSelectable(true);
            addRow(content,body);
        }
        if (!note.image.isEmpty()) showPersonalImage(note.image);
    }

    private void showPersonalImage(String image) {
        TextView status=label("載入圖片…",14,MUTED,false);
        addRow(content,status);
        int current=ticket;
        pending=io.submit(()->{
            try {
                android.graphics.Bitmap bitmap=PersonalEntries.image(getContext(),image);
                post(()->{
                    if (disposed || current!=ticket) {bitmap.recycle();return;}
                    status.setText("點圖片放大，再點一次還原");
                    HorizontalScrollView viewport=new HorizontalScrollView(getContext());
                    viewport.setFillViewport(true);
                    ImageView picture=new ImageView(getContext());
                    picture.setAdjustViewBounds(true);
                    picture.setContentDescription("自訂圖片，點一下放大或還原");
                    picture.setImageBitmap(bitmap);
                    boolean[] zoomed={false};
                    picture.setOnClickListener(view->{
                        zoomed[0]=!zoomed[0];
                        android.view.ViewGroup.LayoutParams size=picture.getLayoutParams();
                        size.width=Math.max(1,viewport.getWidth())*(zoomed[0]?2:1);
                        picture.setLayoutParams(size);
                        if (!zoomed[0]) viewport.scrollTo(0,0);
                    });
                    viewport.addView(picture,new HorizontalScrollView.LayoutParams(dp(200),-2));
                    viewport.addOnLayoutChangeListener((view,l,t,r,b,ol,ot,or,ob)->{
                        if (r-l<=0 || r-l==or-ol) return;
                        android.view.ViewGroup.LayoutParams size=picture.getLayoutParams();
                        size.width=(r-l)*(zoomed[0]?2:1);
                        picture.setLayoutParams(size);
                    });
                    addRow(content,viewport);
                });
            } catch (java.io.IOException | SecurityException error) {
                post(()->{if (!disposed && current==ticket) status.setText("讀不到圖片。請在自訂資料重新選取。");});
            }
        });
    }

    private LinearLayout backBar(Runnable parent) {
        LinearLayout bar=horizontal();
        bar.addView(action("上一頁",()->{resetRequest(); parent.run();}),new LayoutParams(dp(66),dp(37)));
        LayoutParams homeSize=new LayoutParams(dp(54),dp(37));
        homeSize.setMarginStart(dp(4));
        bar.addView(action("首頁",this::home),homeSize);
        addRow(content,bar);
        return bar;
    }

    private LinearLayout detailBar(Runnable parent,Poedb.Entry entry) {
        String keyword=searchKeyword;
        Poedb.Entry saved=new Poedb.Entry(entry.slug,entry.name,keyword);
        remember("recent",saved,12);
        LinearLayout bar=backBar(parent);
        bar.addView(new View(getContext()),new LayoutParams(0,1,1));
        Button save=action(isSaved(entry.slug)?"★":"☆",()->{});
        save.setContentDescription("收藏");
        save.setTextSize(18);
        save.setOnClickListener(view->{
            if (isSaved(entry.slug)) remove("favorites",entry.slug);
            else remember("favorites",saved,120);
            save.setText(isSaved(entry.slug)?"★":"☆");
        });
        bar.addView(save,new LayoutParams(dp(44),dp(37)));
        Button collection=action("☆清單",this::favorites);
        collection.setContentDescription("收藏清單");
        LayoutParams collectionSize=new LayoutParams(dp(62),dp(37));
        collectionSize.setMarginStart(dp(4));
        bar.addView(collection,collectionSize);
        return bar;
    }

    private void showUberExarch(Runnable parent) {
        endInput();
        resetRequest();
        clear();
        detailBar(parent,BossCatalog.entry(PlayerTerms.UBER_EXARCH));
        addRow(content,label("Uber 紅王",22,INK,true));
        addRow(content,label("終極灼烙總督 · Uber Searing Exarch",14,GOLD,false));
        addRow(content,label("門票：熾熱碎片 ×4\n區域：躁動失智之地，等級 85",16,INK,false));
        addRow(content,action("在輿圖標出位置",()->openAtlas(()->showUberExarch(parent),PlayerTerms.UBER_AREA)));
        addRow(content,action("熾熱碎片資料",()->open("Blazing_Fragment",()->showUberExarch(parent))));
        addRow(content,action("躁動失智之地資料",()->open(PlayerTerms.UBER_AREA,()->showUberExarch(parent))));
        addRow(content,label("資料來源  PoEDB",12,MUTED,false));
    }

    private void showBossName(Poedb.Entry entry,Runnable parent) {
        endInput();
        resetRequest();
        clear();
        detailBar(parent,entry);
        addRow(content,label(entry.name,21,INK,true));
        addRow(content,label(entry.category,14,GOLD,false));
        addRow(content,action("查看頭目資料 · PoEDB",()->open(entry.slug,()->showBossName(entry,parent))));
    }

    private void showBossEncounter(BossCatalog.Encounter encounter,Runnable parent) {
        endInput();
        resetRequest();
        clear();
        detailBar(parent,encounter.entry);
        addRow(content,label(encounter.entry.name,21,INK,true));
        addRow(content,label(encounter.entry.category,14,GOLD,false));
        if (encounter.detail!=null) addRow(content,label(encounter.detail,15,INK,false));
        Runnable back=()->showBossEncounter(encounter,parent);
        if (encounter.arena!=null && encounter.arena.startsWith("mapname:")) {
            addRow(content,action("在輿圖標出地圖 · PoEDB",()->openAtlas(back,encounter.arena)));
            return;
        }
        if (encounter.arena!=null) addRow(content,action("查看戰鬥區域 · PoEDB",()->open(encounter.arena,back)));
        if (encounter.ticket!=null) addRow(content,action("查看門票資料 · PoEDB",()->open(encounter.ticket,back)));
        addRow(content,action("查看頭目或聯盟資料 · PoEDB",()->open(encounter.source,back)));
    }

    private void openAtlas(Runnable parent,String selectedSlug) {
        endInput();
        resetRequest();
        int current=ticket;
        clear();
        backBar(parent);
        addRow(content,label("正在讀取輿圖座標與連線…",15,MUTED,false));
        pending=io.submit(()->{
            try {
                AtlasData data=AtlasData.load();
                post(()->{if (!disposed&&current==ticket) showAtlas(data,parent,selectedSlug);});
            } catch (Exception error) {
                post(()->{
                    if (!disposed&&current==ticket) {
                        String message=error.getMessage();
                        failure(message==null?"輿圖目前載入失敗。":message,()->openAtlas(parent,selectedSlug),parent);
                    }
                });
            }
        });
    }

    private void showAtlas(AtlasData data,Runnable parent,String selectedSlug) {
        clear();
        atlas=data;
        atlasBack=parent;
        query.setText("");
        query.setHint("輸入地圖名或 T3");
        LinearLayout toolbar=horizontal();
        toolbar.addView(action("上一頁",parent),new LayoutParams(dp(62),dp(36)));
        TextView title=label("  輿圖地圖分佈",16,INK,true);
        toolbar.addView(title,new LayoutParams(0,-2,1));
        toolbar.addView(action("全覽",()->{
            endInput();
            query.setText("");
            atlasMap.fit();
            showAtlasPrompt();
        }),new LayoutParams(dp(50),dp(36)));
        addRow(content,toolbar);

        atlasSelection=label("",14,INK,false);
        addRow(content,atlasSelection);
        atlasMap=new AtlasMapView(getContext(),data,node->focusAtlasNode(node,false));
        android.widget.FrameLayout mapFrame=new android.widget.FrameLayout(getContext());
        mapFrame.addView(atlasMap,new android.widget.FrameLayout.LayoutParams(-1,-1));
        atlasCards=new LinearLayout(getContext());
        atlasCards.setOrientation(VERTICAL);
        atlasCards.setPadding(dp(6),dp(4),dp(6),dp(5));
        atlasCards.setBackground(shape(Color.argb(235,25,22,19),GOLD,8));
        atlasCards.setVisibility(GONE);
        android.widget.FrameLayout.LayoutParams cardsSize=new android.widget.FrameLayout.LayoutParams(-1,-2,Gravity.BOTTOM);
        cardsSize.setMargins(dp(4),0,dp(4),dp(4));
        mapFrame.addView(atlasCards,cardsSize);
        LayoutParams canvasSize=new LayoutParams(-1,dp(compact?220:340));
        canvasSize.topMargin=dp(5);
        content.addView(mapFrame,canvasSize);
        atlasActions=horizontal();
        addRow(content,atlasActions);
        addRow(content,label("白／黃／紅點是地圖階級分組。資料來源  PoEDB",12,MUTED,false));

        showAtlasPrompt();
        AtlasData.Node chosen=data.bySlug(selectedSlug);
        if (chosen==null && selectedSlug!=null && selectedSlug.startsWith("mapname:")) {
            String mapName=selectedSlug.substring("mapname:".length());
            String key=Poedb.norm(mapName);
            for (AtlasData.Node node : data.find(mapName)) {
                if (Poedb.norm(node.name).equals(key)) {chosen=node;break;}
            }
            if (chosen==null) atlasSelection.setText("目前輿圖找不到「"+mapName+"」。");
        }
        if (chosen!=null) focusAtlasNode(chosen,true);
    }

    private void showAtlasPrompt() {
        atlasSelection.setText("點地圖查看 · 雙指縮放 · 拖動平移");
        atlasActions.removeAllViews();
        if (atlasCards!=null) atlasCards.setVisibility(GONE);
    }

    /** Card window over the map: small art, Chinese name and stack size; tap a card to look it up. */
    private void showMapCards(AtlasData.Node node) {
        if (atlasCards==null) return;
        atlasCards.removeAllViews();
        DivinationDrops drops=divinationDrops;
        List<DivinationDrops.Card> cards=drops==null?new ArrayList<>():drops.forMap(node.name,node.slug);
        LinearLayout head=horizontal();
        head.addView(label(cards.isEmpty()?node.name+" · 沒有專屬命運卡資料":node.name+" · 命運卡 "+cards.size()+" 種",12,GOLD,true),
            new LayoutParams(0,-2,1));
        TextView close=label("  ✕  ",14,MUTED,true);
        close.setOnClickListener(view->atlasCards.setVisibility(GONE));
        head.addView(close);
        atlasCards.addView(head);
        if (!cards.isEmpty()) {
            HorizontalScrollView strip=new HorizontalScrollView(getContext());
            strip.setHorizontalScrollBarEnabled(false);
            LinearLayout row=horizontal();
            strip.addView(row);
            int width=dp(68);
            for (DivinationDrops.Card card:cards) {
                LinearLayout cell=new LinearLayout(getContext());
                cell.setOrientation(VERTICAL);
                cell.setGravity(Gravity.CENTER_HORIZONTAL);
                cell.setPadding(dp(2),dp(2),dp(2),dp(2));
                ImageView art=new ImageView(getContext());
                art.setScaleType(ImageView.ScaleType.CENTER_CROP);
                art.setBackground(shape(PANEL,LINE,4));
                art.setContentDescription(card.name());
                if (!card.art.isEmpty()) CardArt.load(art,card.art,width*2);
                cell.addView(art,new LayoutParams(width,dp(46)));
                TextView name=label(card.name(),11,INK,false);
                name.setGravity(Gravity.CENTER_HORIZONTAL);
                name.setMaxLines(2);
                name.setEllipsize(TextUtils.TruncateAt.END);
                cell.addView(name,new LayoutParams(width,-2));
                TextView stack=label("×"+card.stack,10,MUTED,false);
                stack.setGravity(Gravity.CENTER_HORIZONTAL);
                cell.addView(stack,new LayoutParams(width,-2));
                Runnable back=atlasBack;
                cell.setOnClickListener(view->open(card.en.replace("'","").replace(' ','_'),()->openAtlas(back,node.slug)));
                LayoutParams cellSize=new LayoutParams(-2,-2);
                cellSize.setMarginEnd(dp(4));
                row.addView(cell,cellSize);
            }
            atlasCards.addView(strip);
        }
        atlasCards.setVisibility(VISIBLE);
    }

    private void searchAtlas(String term) {
        List<AtlasData.Node> matches=atlas.find(term);
        if (matches.size()==1 || (!matches.isEmpty()&&matches.get(0).score(Poedb.norm(term),0)==100)) {
            focusAtlasNode(matches.get(0),true);
            return;
        }
        atlasMap.highlights(matches);
        atlasActions.removeAllViews();
        if (matches.isEmpty()) atlasSelection.setText("找不到「"+term+"」，可試地圖全名或 T3。");
        else atlasSelection.setText("符合 "+matches.size()+" 個地點，金色標記可點選。");
    }

    private void focusAtlasNode(AtlasData.Node node,boolean zoom) {
        atlasMap.select(node,zoom);
        atlasSelection.setText(node.name+" · "+node.subtitle());
        atlasActions.removeAllViews();
        showMapCards(node);
        Runnable parent=atlasBack;
        atlasActions.addView(action("地圖條目",()->open(node.slug,()->openAtlas(parent,node.slug))),
            new LayoutParams(dp(84),dp(36)));
    }

    private void open(String slug, Runnable parent) {
        chronicleMode=true;
        if (slug==null || slug.trim().isEmpty()) {
            Toast.makeText(getContext(),"這個項目沒有可開啟的條目。",Toast.LENGTH_SHORT).show();
            return;
        }
        if (chronicleTrail) preferences.edit().putString("last_chronicle","open:"+slug.trim()).apply();
        if (slug.startsWith(ChronicleDirectory.PREFIX)) {
            showChronicle(slug.substring(ChronicleDirectory.PREFIX.length()),parent);
            return;
        }
        if (PlayerTerms.FIRE_CLUSTER.equals(slug)) {showFireCluster(parent);return;}
        if (slug.startsWith(ClusterEnchants.PREFIX)) {showClusterEnchant(slug,parent);return;}
        if (slug.startsWith(PlayerTerms.CLUSTER_PREFIX)) {openCluster(slug,parent);return;}
        if (slug.startsWith(AffixCatalog.PREFIX)) {openAffix(slug,parent);return;}
        if (PlayerTerms.ATLAS.equals(slug) || PlayerTerms.ATLAS.equals(Poedb.slugFromLink(slug,Poedb.ROOT))) {
            openAtlas(parent,null);
            return;
        }
        if (PlayerTerms.UBER_EXARCH.equals(slug)) {
            showUberExarch(parent);
            return;
        }
        BossCatalog.Encounter encounter=BossCatalog.encounter(slug);
        if (encounter!=null) {showBossEncounter(encounter,parent);return;}
        String publicSlug=Poedb.publicSlug(slug);
        if (publicSlug==null) {
            Toast.makeText(getContext(),"請使用 PoEDB 台服的公開條目網址。",Toast.LENGTH_SHORT).show();
            return;
        }
        String directory=TopicCatalog.directoryId(publicSlug);
        if (directory!=null) {showChronicle(directory,parent);return;}
        openChronicleArticle(publicSlug,null,null,parent);
    }

    private void openChronicleArticle(String slug,String title,String firstTab,Runnable parent) {
        endInput();
        resetRequest();
        int current = ticket;
        clear();
        backBar(parent);
        addRow(content,label("正在讀取編年史資料…",15,MUTED,false));
        pending=io.submit(()->{
            try {
                Poedb.Page page=Poedb.page(slug);
                post(()->{
                    if (disposed || current!=ticket) return;
                    Poedb.Entry topic=title==null?null:new Poedb.Entry(
                        ChronicleDirectory.PREFIX+(firstTab.equals("獻祭獵譜")?ChronicleDirectory.CRAFTS:ChronicleDirectory.BEASTS), title,"獸園");
                    article(page,parent,topic,null,null,firstTab);
                });
            } catch (Exception error) {
                post(()->{
                    if (!disposed && current==ticket) {
                        String helpful=error instanceof java.net.SocketTimeoutException
                            ? "讀取編年史逾時，請重試。" :
                            error.getMessage()==null?"這個條目暫時無法讀取。":error.getMessage();
                        failure(helpful,()->openChronicleArticle(slug,title,firstTab,parent),parent);
                        addRow(content,action("用瀏覽器開啟來源",()->openExternal(Poedb.canonical(slug))));
                    }
                });
            }
        });
    }

    private void showChronicle(String id,Runnable parent) {
        chronicleMode=true;
        String selected=ChronicleDirectory.CRAFTS.equals(id)?"獻祭獵譜":
            ChronicleDirectory.BEASTS.equals(id)?"Legendary 獸獵":null;
        if (selected!=null) {
            openChronicleArticle("Bestiary_league",
                ChronicleDirectory.CRAFTS.equals(id)?"野獸工藝 · 獻祭獵譜":"野獸種類與稀有野獸",selected,parent);
            return;
        }
        if (ChronicleDirectory.FULL_ITEMS.equals(id)) {
            openChronicleArticle("Items",null,null,parent);
            return;
        }
        TopicCatalog.Topic topic=TopicCatalog.byId(id);
        String title=topic==null?chronicleCategoryTitle(id):topic.title;
        endInput();
        resetRequest();
        clear();
        Runnable here=()->showChronicle(id,parent);
        if (title==null) {
            backBar(parent);
            addRow(content,label("找不到這個分類。",14,MUTED,false));
            return;
        }
        detailBar(parent,new Poedb.Entry(ChronicleDirectory.PREFIX+id,title,"編年史"));
        addRow(content,label(title,21,INK,true));
        searchIntoContent();
        switch (id) {
            case ChronicleDirectory.LAB: showLabyrinth(here); return;
            case ChronicleDirectory.TIMELESS: showTimeless(here); return;
            case ChronicleDirectory.REGEX: showMapRegex(); return;
            case ChronicleDirectory.CRAFTING: showCrafting(here); return;
        }
        if (id.equals("bloodline")) {
            addRow(content,label("點選血裔查看節點效果與原站天賦圖。下方小字為解鎖頭目或遭遇。",13,MUTED,false));
        }
        if (id.equals("bestiary")) {
            addRow(content,label("3.30 起黃色野獸無法捕捉，也不再是配方需求。配方以遊戲與 3.30 公告為準。",13,MUTED,false));
        }
        for (ChronicleDirectory.Group group:ChronicleDirectory.groups(id)) {
            if (!group.name.isEmpty()) addRow(content,label(group.name,14,GOLD,true));
            // links without a note become small buttons, three to a row: all the categories are visible at a glance
            LinearLayout grid=null;
            int inRow=0;
            for (ChronicleDirectory.Link link:group.links) {
                if (link.note==null || link.note.isEmpty()) {
                    if (grid==null || inRow==3) {grid=horizontal();addRow(content,grid);inRow=0;}
                    LayoutParams cell=new LayoutParams(0,dp(40),1);
                    cell.setMarginEnd(dp(4));
                    Button b=action(link.title,()->open(link.slug,here));
                    b.setPadding(dp(2),0,dp(2),0);
                    grid.addView(b,cell);
                    inRow++;
                } else {
                    if (grid!=null) while (inRow++<3) grid.addView(new View(getContext()),new LayoutParams(0,dp(40),1));
                    grid=null;inRow=0;
                    addRow(content,entryRow(new Poedb.Entry(link.slug,link.title,link.note),()->open(link.slug,here)));
                }
            }
            if (grid!=null) while (inRow++<3) grid.addView(new View(getContext()),new LayoutParams(0,dp(40),1));
        }
        if (topic==null && !id.equals("mechanics")) {
            for (AffixCatalog.Part part:AffixCatalog.PARTS) {
                if (part.group.equals(title) || (id.equals("accessory") && (part.group.equals("飾品") || part.group.equals("珠寶")))) {
                    addRow(content,entryRow(new Poedb.Entry(part.slug,part.name,"基底、傳奇與詞綴"),()->open(part.slug,here)));
                }
            }
        }
        if (id.equals("ascendancy")) addRow(content,action("PoEDB 昇華職業資料",
            ()->openChronicleArticle("Ascendancy_class",null,null,here)));
        if (id.equals("bloodline")) addRow(content,action("PoEDB 血裔職業資料",
            ()->openChronicleArticle("Bloodline_Ascendancy_class",null,null,here)));
    }

    private String chronicleCategoryTitle(String id) {
        switch (id) {
            case "one-hand": return "單手武器";
            case "two-hand": return "雙手武器";
            case "armour": return "防具";
            case "accessory": return "飾品與珠寶";
            case "mechanics": return "聯盟機制";
            default: return null;
        }
    }

    private void showLabyrinth(Runnable here) {
        TextView date=label("",15,GOLD,true);
        Runnable refresh=()->date.setText("路線日期（台灣時間 08:00 重置） "+ChronicleSources.labyrinthDate(java.time.Instant.now()));
        refresh.run();
        addRow(content,date);
        addRow(content,label("在來源頁選一般、殘酷、無情或終極難度，核對發布日期。來源尚未更新時，請等當日路線。",13,MUTED,false));
        addRow(content,action("開啟當日路線 · PoELab",()->openExternal(ChronicleSources.POELAB)));
        addRow(content,action("開啟社群備援 · PathOfLab",()->openExternal(ChronicleSources.PATH_OF_LAB)));
        addRow(content,action("更新日期",refresh));
        addRow(content,action("試煉與迷宮規則 · PoEDB",
            ()->openChronicleArticle("The_Lords_Labyrinth",null,null,here)));
    }

    private void showTimeless(Runnable here) {
        addRow(content,label("正查可選珠寶種類、歷史人物、編號、插槽及天賦樹版本。想找特定詞綴時，開啟 Seed Finder 做反查。",14,INK,false));
        addRow(content,action("正查／反查 · TimelessCalc（3.30）",()->openExternal(ChronicleSources.TIMELESS_CALC)));
        addRow(content,action("舊版樹備援 · Vilsol",()->openExternal(ChronicleSources.VILSOL)));
        addRow(content,action("珠寶與歷史人物 · PoEDB",()->openChronicleArticle("Timeless_Jewel",null,null,here)));
        addRow(content,label("可自行在計算器貼上對應的 PoB 分享資料。App 不會自動傳送目前機體。",13,MUTED,false));
    }

    private void showCrafting(Runnable here) {
        addRow(content,label("先選基底種類與裝備屬性，再查看可出現的目標詞綴、物等及工藝來源。",14,INK,false));
        addRow(content,action("選基底與可用詞綴",()->showAffixBrowser(here)));
        addRow(content,action("工藝台配方",()->open("Crafting_Bench",here)));
        addRow(content,action("精髓保證詞綴",()->open("Essence",here)));
        addRow(content,action("園藝工藝",()->open("Horticrafting",here)));
        addRow(content,action("野獸工藝",()->showChronicle(ChronicleDirectory.CRAFTS,here)));
        addRow(content,action("化石與共振器",()->open("Fossil",here)));
    }

    private void showMapRegex() {
        try {
            MapRegexCatalog catalog=new MapRegexCatalog(getContext().getAssets().open("mapregex/catalog.json"));
            addRow(content,new MapRegexPanel(getContext(),catalog,keyboard));
        } catch (java.io.IOException | org.json.JSONException invalid) {
            addRow(content,label("無法讀取本機地圖詞庫。",14,MUTED,false));
            addRow(content,action("開啟地圖 Regex 網頁",()->openExternal(ChronicleSources.MAP_REGEX)));
        }
    }

    /** Offline tables of the reader tab (io thread): cluster enchants, map divination cards. */
    private void loadReaderTables() {
        try {
            if (Poedb.aliasCount()==0) Poedb.installAliases(getContext().getAssets().open("itemdb/aliases.tsv"));
        } catch (java.io.IOException ignored) {}
        try {
            if (ClusterEnchants.get()==null) {
                java.io.InputStream notables=null;
                try {notables=getContext().getAssets().open("itemdb/cluster-notables.tsv");} catch (java.io.IOException missing) {}
                java.io.InputStream mods=null;
                try {mods=getContext().getAssets().open("itemdb/cluster-mods.tsv");} catch (java.io.IOException missing) {}
                ClusterEnchants.install(new ClusterEnchants(getContext().getAssets().open("itemdb/cluster-enchants.tsv"),notables,mods));
            }
        } catch (java.io.IOException ignored) {}
        try {
            if (divinationDrops==null) divinationDrops=new DivinationDrops(getContext().getAssets().open("itemdb/divination-drops.tsv"));
        } catch (java.io.IOException ignored) {}
    }

    /** Local page for one cluster enchant: bonus, passive count and the notables it can roll. */
    private void showClusterEnchant(String slug,Runnable parent) {
        ClusterEnchants table=ClusterEnchants.get();
        ClusterEnchants.Enchant enchant=table==null?null:table.bySlug(slug);
        if (enchant==null) {failure("星團資料尚未載入，請再點一次。",()->showClusterEnchant(slug,parent),parent);return;}
        endInput();
        resetRequest();
        clear();
        Runnable self=()->showClusterEnchant(slug,parent);
        if (!slug.equals(plannerSlug)) {
            plannerSlug=slug;
            plannerPassives=ClusterLayout.minPassives(enchant.size);
            plannerSockets=ClusterLayout.defaultSockets(enchant.size);
            plannerChosen.clear();
        }
        detailBar(parent,enchant.entry(""));
        addRow(content,label(enchant.sizeName()+" · "+enchant.bonus(),19,INK,true));
        addRow(content,label(enchant.zh+"\n附加天賦 "+enchant.passives+" 個",13,MUTED,false));
        clusterPlanner(enchant,table,slug,parent);
        clusterModTable(enchant,table,slug,parent,self);
        String page=enchant.size+"_Cluster_Jewel";
        addRow(content,action(enchant.size.equals("Large")?"巨型星團全部詞綴 · PoEDB":enchant.size.equals("Medium")?"中型星團全部詞綴 · PoEDB":"小型星團全部詞綴 · PoEDB",
            ()->open(page,self)));
        addRow(content,label("% = 在同一種（前綴或後綴）詞綴裡抽到它的機率，依 Path of Building 權重計算；物等不足的詞綴不會出現，實際機率會更高。大天賦效果來自 PoEDB。",11,MUTED,false));
    }

    private void rerenderKeepingScroll(Runnable render) {
        int y=scroll.getScrollY();
        render.run();
        scroll.post(()->scroll.scrollTo(0,y));
    }

    private List<ClusterEnchants.Notable> plannerNotables(ClusterEnchants.Enchant enchant) {
        List<ClusterEnchants.Notable> out=new ArrayList<>();
        for (ClusterEnchants.Notable n:enchant.notables) if (plannerChosen.contains(n.en)) out.add(n);
        return out;
    }

    /** "省點配置": passive / socket count, ring diagram with point costs, cheapest notable pairs. */
    private void clusterPlanner(ClusterEnchants.Enchant enchant,ClusterEnchants table,String slug,Runnable parent) {
        Runnable again=()->rerenderKeepingScroll(()->showClusterEnchant(slug,parent));
        addRow(content,label("省點配置（依 Path of Building 排列規則）",14,GOLD,true));
        LinearLayout counts=horizontal();
        counts.addView(label("天賦數 ",12,MUTED,false));
        for (int p=ClusterLayout.minPassives(enchant.size);p<=ClusterLayout.maxPassives(enchant.size);p++) {
            int value=p;
            Button b=action(Integer.toString(p),()->{plannerPassives=value;again.run();});
            b.setTextSize(12);
            if (p==plannerPassives) {b.setBackground(shape(GOLD,LINE,6));b.setTextColor(BG);}
            counts.addView(b,new LayoutParams(dp(36),dp(32)));
        }
        if (!enchant.size.equals("Small")) {
            counts.addView(label("  洞 ",12,MUTED,false));
            for (int k=0;k<=ClusterLayout.defaultSockets(enchant.size);k++) {
                int value=k;
                Button b=action(Integer.toString(k),()->{plannerSockets=value;again.run();});
                b.setTextSize(12);
                if (k==plannerSockets) {b.setBackground(shape(GOLD,LINE,6));b.setTextColor(BG);}
                counts.addView(b,new LayoutParams(dp(32),dp(32)));
            }
        }
        HorizontalScrollView countScroll=new HorizontalScrollView(getContext());
        countScroll.setHorizontalScrollBarEnabled(false);
        countScroll.addView(counts);
        addRow(content,countScroll);

        int limit=ClusterLayout.maxNotables(enchant.size,plannerPassives,plannerSockets);
        while (plannerChosen.size()>limit) plannerChosen.remove(plannerChosen.iterator().next());
        List<ClusterEnchants.Notable> chosen=plannerNotables(enchant);
        ClusterLayout layout=new ClusterLayout(enchant.size,plannerPassives,plannerSockets,chosen);
        content.addView(new ClusterRingView(getContext(),layout,table),new LayoutParams(-1,dp(compact?170:200)));
        StringBuilder summary=new StringBuilder();
        if (chosen.isEmpty()) summary.append("在下面大天賦勾「配」（最多 ").append(limit).append(" 個），或點下面的最省組合。");
        else {
            for (ClusterLayout.Node node:layout.of(ClusterLayout.Kind.NOTABLE)) {
                String nm=table.passiveName(node.notable);
                summary.append(nm==null?node.notable.zh:nm).append(" ").append(node.cost).append(" 點 · ");
            }
            summary.append("大天賦全拿 ").append(layout.costFor(layout.of(ClusterLayout.Kind.NOTABLE))).append(" 點");
            if (!layout.of(ClusterLayout.Kind.SOCKET).isEmpty())
                summary.append("\n大天賦＋1 個珠寶洞 ").append(layout.costNotablesAndOneSocket()).append(" 點");
        }
        addRow(content,label(summary.toString(),13,INK,true));
        addRow(content,label("圓圈裡的數字＝點到那一格要幾點（含入口）。金＝大天賦、藍＝珠寶洞。哪個大天賦在哪一格由遊戲固定排序決定，換搭配位置會變。",11,MUTED,false));

        // Cheapest pairs for this passive / socket count.
        int k=Math.min(2,limit);
        if (k>=1 && enchant.notables.size()>=k) {
            List<Object[]> combos=new ArrayList<>();
            List<ClusterEnchants.Notable> all=enchant.notables;
            for (int i=0;i<all.size();i++) for (int j=(k==1?i:i+1);j<(k==1?i+1:all.size());j++) {
                List<ClusterEnchants.Notable> pair=new ArrayList<>();
                pair.add(all.get(i));
                if (k==2) pair.add(all.get(j));
                ClusterLayout l=new ClusterLayout(enchant.size,plannerPassives,plannerSockets,pair);
                int cost=l.of(ClusterLayout.Kind.SOCKET).isEmpty()?l.costFor(l.of(ClusterLayout.Kind.NOTABLE)):l.costNotablesAndOneSocket();
                combos.add(new Object[]{cost,pair});
            }
            combos.sort((a,b)->Integer.compare((int)a[0],(int)b[0]));
            addRow(content,label("最省點的組合（"+plannerPassives+" 天賦"+(plannerSockets>0?"，含 1 個珠寶洞":"")+"）",12,GOLD,true));
            for (int c=0;c<Math.min(3,combos.size());c++) {
                @SuppressWarnings("unchecked") List<ClusterEnchants.Notable> pair=(List<ClusterEnchants.Notable>)combos.get(c)[1];
                StringBuilder names=new StringBuilder();
                for (ClusterEnchants.Notable n:pair) {
                    String nm=table.passiveName(n);
                    names.append(names.length()==0?"":" + ").append(nm==null?n.zh:nm);
                }
                Button use=action(names+"：" +combos.get(c)[0]+" 點",()->{
                    plannerChosen.clear();
                    for (ClusterEnchants.Notable n:pair) plannerChosen.add(n.en);
                    again.run();
                });
                use.setTextSize(13);
                addRow(content,use);
            }
        }
    }

    private static String percent(float value) {
        return value>=10?Math.round(value)+"%":String.format(java.util.Locale.ROOT,"%.1f%%",value);
    }

    /**
     * PoEDB-style table of every mod this enchant can roll: name + tag chips, weight (share of the
     * prefix / suffix pool under it), level, prefix / suffix. Notables: tap = effect, long press = PoEDB,
     * 「配」 = add to the point planner above.
     */
    private void clusterModTable(ClusterEnchants.Enchant enchant,ClusterEnchants table,String slug,Runnable parent,Runnable self) {
        if (enchant.mods.isEmpty()) return;
        addRow(content,label("全部詞綴（點大天賦看效果、長按開 PoEDB；勾「配」放進上面的省點配置）",12,MUTED,false));
        LinearLayout header=horizontal();
        header.setPadding(dp(6),dp(4),dp(4),dp(4));
        header.addView(label("天賦／詞綴",12,INK,true),new LayoutParams(0,-2,1));
        header.addView(cell("比重",12,INK,true),new LayoutParams(dp(46),-2));
        header.addView(cell("等級",12,INK,true),new LayoutParams(dp(32),-2));
        header.addView(cell("前後",12,INK,true),new LayoutParams(dp(34),-2));
        header.addView(cell("配",12,INK,true),new LayoutParams(dp(32),-2));
        header.setBackground(shape(PANEL,LINE,4));
        addRow(content,header);
        float density=getResources().getDisplayMetrics().density;
        int stripe=0;
        for (ClusterEnchants.Mod mod:enchant.mods) {
            ClusterEnchants.Notable notable=null;
            if (mod.notable()) for (ClusterEnchants.Notable n:enchant.notables) if (mod.en.equals("1 Added Passive Skill is "+n.en)) notable=n;
            String passive=notable==null?null:table.passiveName(notable);
            String effect=notable==null?null:table.effect(notable);
            String name=notable==null?mod.shortZh():passive==null?notable.zh:passive;
            LinearLayout box=new LinearLayout(getContext());
            box.setOrientation(VERTICAL);
            box.setPadding(dp(6),dp(5),dp(4),dp(5));
            box.setBackgroundColor(stripe++%2==0?Color.rgb(31,27,23):BG);
            LinearLayout row=horizontal();
            row.setGravity(Gravity.CENTER_VERTICAL);
            TextView title=new TextView(getContext());
            title.setText(TagChips.withChips(name,mod.tags,density));
            title.setTextSize(notable==null?13:15);
            title.setTextColor(notable==null?INK:GOLD);
            title.setLineSpacing(dp(3),1f);
            row.addView(title,new LayoutParams(0,-2,1));
            TextView weight=cell(mod.weight+"\n"+percent(enchant.share(mod)),13,INK,false);
            row.addView(weight,new LayoutParams(dp(46),-2));
            row.addView(cell(Integer.toString(mod.level),13,INK,false),new LayoutParams(dp(32),-2));
            row.addView(cell(mod.prefix?"前綴":"後綴",12,MUTED,false),new LayoutParams(dp(34),-2));
            if (notable!=null) {
                ClusterEnchants.Notable n=notable;
                android.widget.CheckBox pick=new android.widget.CheckBox(getContext());
                pick.setChecked(plannerChosen.contains(n.en));
                pick.setContentDescription("放進省點配置 "+name);
                pick.setOnCheckedChangeListener((view,on)->{
                    if (on) plannerChosen.add(n.en); else plannerChosen.remove(n.en);
                    int limit=ClusterLayout.maxNotables(enchant.size,plannerPassives,plannerSockets);
                    while (plannerChosen.size()>limit) plannerChosen.remove(plannerChosen.iterator().next());
                    rerenderKeepingScroll(()->showClusterEnchant(slug,parent));
                });
                row.addView(pick,new LayoutParams(dp(32),dp(32)));
            } else row.addView(new View(getContext()),new LayoutParams(dp(32),1));
            box.addView(row);
            if (notable!=null) {
                ClusterEnchants.Notable n=notable;
                if (passive!=null && !passive.equals(n.zh)) box.addView(label("詞綴寫作「"+n.zh+"」 · "+n.en,11,MUTED,false));
                StringBuilder lines=new StringBuilder();
                if (effect!=null) for (String line:effect.split(" / ")) {
                    if (line.trim().startsWith("（")) continue;
                    lines.append(lines.length()==0?"":"\n").append("· ").append(line.trim());
                }
                TextView detail=label(lines.toString(),13,GOLD,false);
                detail.setPadding(0,dp(3),0,0);
                detail.setVisibility(GONE);
                box.addView(detail);
                String page=n.en.replace("'","").replace(' ','_');
                box.setOnClickListener(view->{
                    if (lines.length()==0) {open(page,self);return;}
                    detail.setVisibility(detail.getVisibility()==GONE?VISIBLE:GONE);
                });
                box.setOnLongClickListener(view->{open(page,self);return true;});
            }
            content.addView(box,new LayoutParams(-1,-2));
        }
    }

    private TextView cell(String text,int size,int color,boolean bold) {
        TextView view=label(text,size,color,bold);
        view.setGravity(Gravity.CENTER_HORIZONTAL);
        return view;
    }


    /** "cluster:Large_Cluster_Jewel:召喚": the PoEDB page, opened on the lines for that type. */
    private void openCluster(String slug,Runnable parent) {
        String[] parts=slug.substring(PlayerTerms.CLUSTER_PREFIX.length()).split(":",2);
        if (parts.length<2) {open(parts[0],parent);return;}
        String page=parts[0], type=parts[1];
        String size=page.startsWith("Large")?"巨型星團珠寶":page.startsWith("Medium")?"中型星團珠寶":page.startsWith("Small")?"小型星團珠寶":"星團珠寶";
        Poedb.Entry topic=Poedb.Entry.topic(slug,size+" · "+type,"",type);
        endInput();
        resetRequest();
        int current=ticket;
        clear();
        backBar(parent);
        addRow(content,label("正在讀取編年史資料…",15,MUTED,false));
        pending=io.submit(()->{
            try {
                Poedb.Page loaded=Poedb.page(page);
                post(()->{if (!disposed && current==ticket) article(loaded,parent,topic,type,PlayerTerms.clusterWords(type));});
            } catch (Exception error) {
                post(()->{
                    if (!disposed && current==ticket) failure(error.getMessage()==null?"這個條目暫時無法讀取。":error.getMessage(),
                        ()->openCluster(slug,parent),parent);
                });
            }
        });
    }

    private static int matches(Poedb.Section section,String[] words) {
        int count=0;
        for (String line:section.lines) if (contains(line,words)) count++;
        return count;
    }

    private static boolean contains(String line,String[] words) {
        for (String word:words) if (line.contains(word)) return true;
        return false;
    }

    private void showFireCluster(Runnable parent) {
        endInput();
        resetRequest();
        clear();
        detailBar(parent,new Poedb.Entry(PlayerTerms.FIRE_CLUSTER,"巨型星團珠寶 · 火焰傷害",""));
        addRow(content,label("巨型星團珠寶 · 火焰傷害",19,INK,true));
        addRow(content,label("火焰基底的小型天賦增加 12% 火焰傷害。12 天賦是附加天賦數，核心天賦取決於詞綴與物品等級。",15,INK,false));
        addRow(content,label("火焰基底的核心天賦範例",14,GOLD,true));
        addRow(content,action("燃燒閃耀",()->open("Burning_Bright",()->showFireCluster(parent))));
        addRow(content,action("巨型星團全部詞綴 · PoEDB",()->open("Large_Cluster_Jewel",()->showFireCluster(parent))));
    }

    private void failure(String detail, Runnable retry, Runnable parent) {
        clear();
        backBar(parent);
        addRow(content,label(detail,15,MUTED,false));
        LinearLayout bar=horizontal();
        bar.addView(action("重試",retry),new LayoutParams(dp(70),dp(42)));
        addRow(content,bar);
    }

    private void article(Poedb.Page page, Runnable parent) {article(page,parent,null,null,null);}

    // ------------------------------------------------------------------ 詞綴瀏覽

    /** Part list (胸甲、頭部…), then attributes, then the PoEDB affix page. */
    private void showAffixBrowser(Runnable parent) {
        endInput();
        resetRequest();
        cancelLookup();
        clear();
        Runnable self=()->showAffixBrowser(parent);
        backBar(parent);
        addRow(content,label("詞綴瀏覽",19,INK,true));
        addRow(content,label("選部位 → 選屬性（力量、敏捷、智慧…），打開 PoEDB 該種裝備的詞綴：前綴、後綴、紅王、藍王、追憶、工藝台、精髓。也可以直接搜「智慧胸甲」「ES 手套」「紅王詞 胸甲」。",13,MUTED,false));
        String group=null;
        LinearLayout grid=null;
        int inRow=0;
        for (AffixCatalog.Part part:AffixCatalog.PARTS) {
            if (!part.group.equals(group)) {
                group=part.group;
                addRow(content,label(group,14,GOLD,true));
                grid=null;
            }
            if (grid==null || inRow==4) {
                grid=horizontal();
                addRow(content,grid);
                inRow=0;
            }
            LayoutParams cell=new LayoutParams(0,dp(40),1);
            cell.setMarginEnd(dp(4));
            grid.addView(action(part.name,()->{
                if (part.hasAttributes()) showAffixAttributes(part,null,self);
                else open(AffixCatalog.entry(part,null,null).slug,self);
            }),cell);
            inRow++;
        }
        if (grid!=null) while (inRow++<4) grid.addView(new View(getContext()),new LayoutParams(0,dp(40),1));
        addRow(content,label("其他詞綴頁",14,GOLD,true));
        for (Poedb.Entry shortcut:AffixCatalog.SHORTCUTS) addRow(content,entryRow(shortcut,()->open(shortcut.slug,self)));
    }

    private void showAffixAttributes(AffixCatalog.Part part,String tab,Runnable parent) {
        endInput();
        resetRequest();
        clear();
        Runnable self=()->showAffixAttributes(part,tab,parent);
        backBar(parent);
        addRow(content,label(part.name+" · 選屬性"+(tab==null||tab.isEmpty()?"":"（"+AffixCatalog.shortTab(tab)+"）"),19,INK,true));
        addRow(content,label("力量＝護甲、敏捷＝閃避、智慧＝能量護盾；混合基底選兩個屬性。",13,MUTED,false));
        LinearLayout grid=null;
        int inRow=0;
        for (String code:part.attributes) {
            AffixCatalog.Attribute attribute=AffixCatalog.attribute(code);
            if (grid==null || inRow==3) {grid=horizontal();addRow(content,grid);inRow=0;}
            LayoutParams cell=new LayoutParams(0,dp(44),1);
            cell.setMarginEnd(dp(4));
            grid.addView(action(AffixCatalog.title(part,attribute),()->open(AffixCatalog.entry(part,attribute,tab).slug,self)),cell);
            inRow++;
        }
        if (grid!=null) while (inRow++<3) grid.addView(new View(getContext()),new LayoutParams(0,dp(44),1));
    }

    /** "affix:Body_Armours_int:紅王 灼烙總督" → PoEDB page on that tab; part only → attribute choice. */
    private void openAffix(String slug,Runnable parent) {
        String[] parts=slug.substring(AffixCatalog.PREFIX.length()).split(":",2);
        String page=parts[0], tab=parts.length>1?parts[1]:"";
        Object[] kind=AffixCatalog.split(page);
        if (kind!=null && kind[1]==null && ((AffixCatalog.Part)kind[0]).hasAttributes()) {
            showAffixAttributes((AffixCatalog.Part)kind[0],tab,parent);
            return;
        }
        String title=kind==null?page:AffixCatalog.title((AffixCatalog.Part)kind[0],(AffixCatalog.Attribute)kind[1])+" 詞綴";
        Poedb.Entry topic=new Poedb.Entry(page,title,"裝備詞綴");
        endInput();
        resetRequest();
        int current=ticket;
        clear();
        backBar(parent);
        addRow(content,label("正在讀取 "+title+"（PoEDB 頁面較大，約需幾秒）…",15,MUTED,false));
        pending=io.submit(()->{
            try {
                Poedb.Page loaded=Poedb.page(page);
                post(()->{
                    if (disposed || current!=ticket) return;
                    showCraftAffixes(loaded,parent,topic,tab.isEmpty()?null:tab,null);
                });
            } catch (Exception error) {
                post(()->{
                    if (!disposed && current==ticket) failure(error.getMessage()==null?"這個條目暫時無法讀取。":error.getMessage(),
                        ()->openAffix(slug,parent),parent);
                });
            }
        });
    }

    private void showCraftAffixes(Poedb.Page page,Runnable parent,Poedb.Entry topic,String tab,String target) {
        article(page,parent,topic,target,target==null?null:new String[]{target},tab);
        Button search=action(target==null?"在此基底找目標詞綴":"變更目標詞綴",()->{
            craftTargetSearch=term->showCraftAffixes(page,parent,topic,null,term);
            query.setHint("輸入目標詞綴文字");
            query.setText(target==null?"":target);
            beginInput();
        });
        LayoutParams params=new LayoutParams(-1,dp(42));
        params.topMargin=dp(5);
        content.addView(search,Math.min(2,content.getChildCount()),params);
    }

    /** With focus words: open the tab with the most matching lines and show only those lines first. */
    private void article(Poedb.Page page, Runnable parent, Poedb.Entry topic, String focusName, String[] focus) {
        article(page,parent,topic,focusName,focus,null);
    }

    private void article(Poedb.Page page,Runnable parent,Poedb.Entry topic,String focusName,String[] focus,String initialTab) {
        clear();
        detailBar(parent,topic==null?page.entry:topic);
        String itemText=topic==null?PriceText.fromPage(page.entry.name,page.stats,Poedb.aliasCategory(page.entry.slug)):null;
        if (itemText!=null) {
            LinearLayout head=horizontal();
            head.setGravity(Gravity.CENTER_VERTICAL);
            head.addView(label(page.entry.name,21,INK,true),new LayoutParams(0,-2,1));
            Button price=action("查市場價",()->{
                priceBack=()->article(page,parent,null,null,null);
                showItemText(new ItemText.Entry(itemText,"編年史 · "+page.entry.name,true));
            });
            price.setBackground(shape(GOLD,LINE,7));
            price.setTextColor(BG);
            head.addView(price,new LayoutParams(-2,dp(38)));
            addRow(content,head);
        } else addRow(content,label(topic==null?page.entry.name:topic.name,21,INK,true));
        if (ChronicleDirectory.bloodline(page.entry.slug)) {
            addRow(content,action("在 PoEDB 查看天賦圖",()->openExternal(Poedb.canonical(page.entry.slug))));
        }
        if ("獻祭獵譜".equals(initialTab)) {
            addRow(content,label("此處列 PoEDB 配方與具名野獸。通用替代材料及最終需求請核對 3.30 遊戲。",13,MUTED,false));
        }
        // Sections that only repeat the 目錄 grid (e.g. the 物品 page's own list) are not shown as a tab.
        java.util.Set<String> groupNames=new java.util.HashSet<>();
        for (Poedb.LinkGroup g:page.groups) {groupNames.add(g.title);for (Poedb.Entry e:g.links) groupNames.add(e.name);}
        List<Poedb.Section> shownSections=new ArrayList<>();
        for (Poedb.Section section:page.sections) {
            int dup=0;
            for (String line:section.lines) if (groupNames.contains(line)) dup++;
            if (section.cards.isEmpty() && !groupNames.isEmpty() && dup*10>=section.lines.size()*6) continue;
            shownSections.add(section);
        }
        int focusTab=-1;
        if (focus!=null) {
            int best=0;
            for (int i=0;i<shownSections.size();i++) {
                int found=matches(shownSections.get(i),focus);
                if (found>best) {best=found;focusTab=i;}
            }
            if (focusTab<0) addRow(content,label("這頁沒有找到「"+focusName+"」相關的內容，下面是整頁資料。",13,GOLD,false));
        }
        int openTab=focusTab;
        if (initialTab!=null) {
            for (int i=0;i<shownSections.size();i++) if (shownSections.get(i).title.startsWith(initialTab)) {openTab=i;break;}
        }
        if (!page.stats.isEmpty()) {
            LinearLayout info=new LinearLayout(getContext());
            info.setOrientation(VERTICAL);
            info.setBackground(shape(PANEL,LINE,9));
            info.setPadding(dp(9),dp(5),dp(9),dp(8));
            for (String stat : page.stats) addRow(info,label(stat,15,INK,false));
            addRow(content,info);
        }
        String[] currentTab={initialTab};
        Runnable here=()->{
            if (topic!=null && "裝備詞綴".equals(topic.category)) showCraftAffixes(page,parent,topic,currentTab[0],focusName);
            else article(page,parent,topic,focusName,focus,currentTab[0]);
        };
        rowOpener=slug->open(slug,here);
        boolean directory=page.entry.slug.equals("Items");
        if (directory && !page.menu.isEmpty()) {
            addRow(content,label("選單",16,INK,true));
            linkGroups(page.menu,here);
        }
        if (!page.groups.isEmpty()) {
            addRow(content,label(directory?"物品分類":"分類",16,INK,true));
            linkGroups(page.groups,here);
        }
        if (!shownSections.isEmpty() || !page.links.isEmpty()) {
            HorizontalScrollView tabScroll=new HorizontalScrollView(getContext());
            tabScroll.setHorizontalScrollBarEnabled(false);
            LinearLayout tabs=horizontal();
            tabScroll.addView(tabs);
            addRow(content,tabScroll);
            LinearLayout rows=new LinearLayout(getContext());
            rows.setOrientation(VERTICAL);
            addRow(content,rows);
            List<Button> buttons = new ArrayList<>();
            for (int i=0; i<shownSections.size(); i++) {
                Poedb.Section section=shownSections.get(i);
                int selection=i;
                boolean focused=i==focusTab;
                Button tab=action(ChronicleDirectory.tabLabel(section.title),()->{
                    currentTab[0]=section.title;
                    selectTab(buttons,selection);
                    if (focused) focusedRows(rows,section,focusName,focus);
                    else sectionRows(rows,section,0);
                });
                buttons.add(tab);
            }
            if (!page.links.isEmpty()) {
                int selection=buttons.size();
                if ("相關條目".equals(initialTab)) openTab=selection;
                buttons.add(action("相關條目",()->{
                    currentTab[0]="相關條目";
                    selectTab(buttons,selection);
                    related(rows,page,here,0);
                }));
            }
            for(Button tab:buttons) {
                LayoutParams p=new LayoutParams(-2,dp(39));
                p.setMarginEnd(dp(5));
                tabs.addView(tab,p);
            }
            if (!buttons.isEmpty()) buttons.get(Math.max(openTab,0)).performClick();
            if (openTab>0) {
                Button chosen=buttons.get(openTab);
                tabScroll.post(()->tabScroll.smoothScrollTo(Math.max(0,chosen.getLeft()-dp(12)),0));
            }
        }
        LinearLayout attribution=horizontal();
        attribution.addView(label("資料來源  PoEDB",12,MUTED,false),new LayoutParams(0,-2,1));
        attribution.addView(action("複製連結",()->{
            ClipboardManager clipboard=(ClipboardManager)getContext().getSystemService(Context.CLIPBOARD_SERVICE);
            if (clipboard != null) {
                clipboard.setPrimaryClip(ClipData.newPlainText("PoEDB",Poedb.canonical(page.entry.slug)));
                Toast.makeText(getContext(),"已複製編年史連結",Toast.LENGTH_SHORT).show();
            }
        }),new LayoutParams(dp(87),dp(40)));
        addRow(content,attribution);
    }

    private void selectTab(List<Button> buttons, int selection) {
        for (int i=0; i<buttons.size(); i++) {
            Button tab=buttons.get(i);
            tab.setSelected(i==selection);
            tab.setBackground(shape(PANEL,i==selection?GOLD:LINE,7));
        }
    }

    private void sectionRows(LinearLayout list, Poedb.Section section, int offset) {
        if (offset==0) list.removeAllViews();
        if (!section.cards.isEmpty()) {cardRows(list,section,offset);return;}
        int end=Math.min(offset+65,section.lines.size());
        int i=offset;
        while (i<end) {
            int blockEnd=Poedb.tableBlockEnd(section,i);
            if (blockEnd>i) {
                // A whole table (or 150 rows of a long one) at once, so its header can stay on top.
                int stop=Math.min(blockEnd,i+150);
                int header=Poedb.headerOf(section,i);
                if (header==i && Poedb.repeatsHeader(section,header)) {
                    // Same columns again (密教獎勵 second table: long encounter names): folded away.
                    int from=i, to=stop;
                    LinearLayout holder=new LinearLayout(getContext());
                    holder.setOrientation(VERTICAL);
                    holder.addView(action("同欄位的另一張表（"+(to-from-1)+" 列，展開）",()->{
                        holder.removeAllViews();
                        holder.addView(tableBlock(section,header,from,to),new LayoutParams(-1,-2));
                    }),new LayoutParams(-1,dp(40)));
                    list.addView(holder,new LayoutParams(-1,-2));
                } else list.addView(tableBlock(section,header,i,stop),new LayoutParams(-1,-2));
                i=stop;
                continue;
            }
            list.addView(sectionLine(section,i,false),new LayoutParams(-1,-2));
            i++;
        }
        int next=i;
        if (next<section.lines.size()) more(list,()->sectionRows(list,section,next));
    }

    /** True when every row fits the one-line name + narrow columns layout of {@link #sectionLine}. */
    private static boolean compactRow(Poedb.Row row) {
        if (row==null || row.cells.size()<2 || row.cells.size()>6 || row.main>=row.cells.size()) return false;
        for (int c=0;c<row.cells.size();c++) if (c!=row.main && row.cells.get(c).length()>14) return false;
        return true;
    }

    /**
     * Lines from..to of one table with its header kept on screen while scrolling. Narrow tables
     * (mod lists) keep the PoEDB row look; wide ones (密教獎勵 etc.) become a bordered grid that
     * scrolls sideways with the first column fixed.
     */
    private View tableBlock(Poedb.Section section,int header,int from,int to) {
        int start=header==from?from+1:from;
        boolean compact=header<0 || compactRow(Poedb.rowAt(section,header));
        for (int i=start;i<to && compact;i++) compact=compactRow(Poedb.rowAt(section,i));
        if (Poedb.matrix(section,header,to)) compact=false;
        if (compact) {
            LinearLayout body=new LinearLayout(getContext());
            body.setOrientation(VERTICAL);
            if (header>=0) body.addView(sectionLine(section,header,false),new LayoutParams(-1,-2));
            for (int i=start;i<to;i++) body.addView(sectionLine(section,i,false),new LayoutParams(-1,-2));
            return sticky(body,header>=0?sectionLine(section,header,false):null,null,new ArrayList<>());
        }
        List<Poedb.Row> rows=new ArrayList<>();
        for (int i=start;i<to;i++) rows.add(Poedb.rowAt(section,i));
        Poedb.Row head=header>=0?Poedb.rowAt(section,header):null;
        int columns=head==null?0:head.cells.size();
        for (Poedb.Row r:rows) columns=Math.max(columns,r.cells.size());
        int[] widths=new int[columns];
        for (int c=0;c<columns;c++) widths[c]=dp(c==0?60:64);
        List<List<String>> all=new ArrayList<>();
        if (head!=null) all.add(Poedb.gridCells(head,columns,true));
        for (Poedb.Row r:rows) all.add(Poedb.gridCells(r,columns,false));
        for (List<String> cells:all) for (int c=0;c<columns;c++) {
            int units=0;
            for (String part:cells.get(c).split("\n")) {
                int u=0;
                for (char ch:part.toCharArray()) u+=ch>0x2e80?2:1;
                units=Math.max(units,u);
            }
            widths[c]=Math.max(widths[c],Math.min(dp(c==0?92:150),dp(16)+units*dp(13)/2));
        }
        List<View> frozen=new ArrayList<>();
        LinearLayout body=new LinearLayout(getContext());
        body.setOrientation(VERTICAL);
        int k=0;
        if (head!=null) body.addView(gridRow(all.get(k++),widths,true,null,0,frozen));
        for (int r=0;r<rows.size();r++) body.addView(gridRow(all.get(k++),widths,false,rows.get(r).link,r,frozen));
        View overlay=head==null?null:gridRow(all.get(0),widths,true,null,0,frozen);
        HorizontalScrollView sideways=new HorizontalScrollView(getContext());
        sideways.setHorizontalScrollBarEnabled(true);
        sideways.setFillViewport(false);
        View block=sticky(body,overlay,sideways,frozen);
        sideways.addView(block);
        LinearLayout wrap=new LinearLayout(getContext());
        wrap.setOrientation(VERTICAL);
        wrap.setPadding(0,dp(3),0,dp(6));
        wrap.addView(sideways,new LayoutParams(-1,-2));
        if (totalWidth(widths)>getWidth() && getWidth()>0) wrap.addView(label("← 左右滑動看其他欄 →",11,MUTED,false));
        return wrap;
    }

    private static int totalWidth(int[] widths) {int t=0;for (int w:widths) t+=w;return t;}

    private View gridRow(List<String> cells,int[] widths,boolean header,String link,int index,List<View> frozen) {
        LinearLayout line=horizontal();
        float density=getResources().getDisplayMetrics().density;
        for (int c=0;c<cells.size();c++) {
            TextView cell=new TextView(getContext());
            cell.setText(cells.get(c));
            cell.setTextSize(header?13:c==0?13:12.5f);
            boolean first=c==0;
            cell.setTextColor(header?GOLD:first?(link!=null?GOLD:INK):INK);
            if (header || first) cell.setTypeface(Typeface.DEFAULT_BOLD);
            cell.setGravity(first?Gravity.CENTER_VERTICAL|Gravity.START:Gravity.CENTER);
            cell.setPadding(dp(5),dp(6),dp(5),dp(6));
            cell.setLineSpacing(dp(2),1f);
            GradientDrawable box=new GradientDrawable();
            box.setColor(header?PANEL:first?Color.rgb(36,30,24):index%2==0?Color.rgb(31,27,23):BG);
            box.setStroke(Math.max(1,Math.round(density)),LINE);
            cell.setBackground(box);
            if (first) {
                // Stays at the left edge while the other columns scroll sideways (translationX set by sticky()).
                cell.setTranslationZ(dp(2));
                cell.setOutlineProvider(null);
                frozen.add(cell);
                if (link!=null && rowOpener!=null) {
                    java.util.function.Consumer<String> opener=rowOpener;
                    cell.setOnClickListener(view->opener.accept(link));
                }
            }
            line.addView(cell,new LayoutParams(widths[c],LayoutParams.MATCH_PARENT));
        }
        return line;
    }

    /**
     * body with a copy of its header row that appears at the top of the panel once the real header
     * scrolled away, and stays until the table ends; frozen views follow the sideways scroll.
     */
    private View sticky(View body,View overlay,HorizontalScrollView sideways,List<View> frozen) {
        android.widget.FrameLayout frame=new android.widget.FrameLayout(getContext());
        frame.addView(body,new android.widget.FrameLayout.LayoutParams(-2,-2));
        if (overlay!=null) {
            overlay.setVisibility(INVISIBLE);
            frame.addView(overlay,new android.widget.FrameLayout.LayoutParams(sideways==null?-1:-2,-2,Gravity.TOP));
        }
        if (sideways==null) body.setLayoutParams(new android.widget.FrameLayout.LayoutParams(-1,-2));
        int[] outer=new int[2], mine=new int[2];
        android.view.ViewTreeObserver.OnScrollChangedListener follow=()->{
            if (overlay!=null && frame.isAttachedToWindow()) {
                scroll.getLocationOnScreen(outer);
                frame.getLocationOnScreen(mine);
                int delta=outer[1]-mine[1];
                int max=frame.getHeight()-overlay.getHeight()*2;
                if (delta>0 && max>0) {
                    overlay.setTranslationY(Math.min(delta,max));
                    overlay.setVisibility(VISIBLE);
                } else overlay.setVisibility(INVISIBLE);
            }
            if (sideways!=null) {
                float x=sideways.getScrollX();
                for (View v:frozen) v.setTranslationX(x);
            }
        };
        frame.addOnAttachStateChangeListener(new OnAttachStateChangeListener() {
            @Override public void onViewAttachedToWindow(View v) {v.getViewTreeObserver().addOnScrollChangedListener(follow);}
            @Override public void onViewDetachedFromWindow(View v) {v.getViewTreeObserver().removeOnScrollChangedListener(follow);}
        });
        return frame;
    }

    /** PoEDB item cards (傳奇／基底 lists), 20 at a time. */
    private void cardRows(LinearLayout list,Poedb.Section section,int offset) {
        int end=Math.min(offset+20,section.cards.size());
        for (int i=offset;i<end;i++) list.addView(cardView(section.cards.get(i)),new LayoutParams(-1,-2));
        if (end<section.cards.size()) more(list,()->cardRows(list,section,end));
    }

    static final int UNIQUE_COLOR=Color.rgb(0xAF,0x60,0x25), MOD_COLOR=Color.rgb(0x88,0x88,0xFF), CRAFT_COLOR=Color.rgb(0xB4,0xB4,0xFF);

    private View cardView(Poedb.Card card) {
        LinearLayout row=horizontal();
        row.setGravity(Gravity.TOP);
        row.setPadding(dp(6),dp(6),dp(8),dp(7));
        row.setBackground(shape(PANEL,LINE,8));
        if (card.image!=null && CardArt.allowed(card.image)) {
            android.widget.ImageView art=new android.widget.ImageView(getContext());
            art.setAdjustViewBounds(true);
            art.setScaleType(android.widget.ImageView.ScaleType.FIT_START);
            CardArt.load(art,card.image,dp(52));
            LayoutParams p=new LayoutParams(dp(46),-2);
            p.setMarginEnd(dp(8));
            row.addView(art,p);
        }
        LinearLayout text=new LinearLayout(getContext());
        text.setOrientation(VERTICAL);
        boolean unique=!card.base.isEmpty();
        text.addView(label(card.name,15,unique?UNIQUE_COLOR:INK,true));
        if (unique) text.addView(label(card.base,13,MUTED,false));
        for (String[] line:card.lines) {
            if (line[0].equals("separator")) {
                View rule=new View(getContext());
                rule.setBackgroundColor(LINE);
                LayoutParams p=new LayoutParams(-1,dp(1));
                p.topMargin=dp(3);p.bottomMargin=dp(3);
                text.addView(rule,p);
                continue;
            }
            int color=line[0].contains("Mod")?(line[0].contains("crafted")||line[0].contains("enchant")?CRAFT_COLOR:MOD_COLOR)
                :line[0].contains("requirements")?MUTED:INK;
            text.addView(label(line[1],13,color,false));
        }
        row.addView(text,new LayoutParams(0,-2,1));
        if (card.slug!=null && rowOpener!=null) {
            java.util.function.Consumer<String> opener=rowOpener;
            row.setOnClickListener(view->opener.accept(card.slug));
        }
        LinearLayout wrap=new LinearLayout(getContext());
        wrap.setOrientation(VERTICAL);
        LayoutParams gap=new LayoutParams(-1,-2);
        gap.topMargin=dp(4);
        wrap.addView(row,gap);
        return wrap;
    }

    /** 目錄: titled groups of link buttons (PoEDB itemList blocks / site menu), 3 per row. */
    private void linkGroups(List<Poedb.LinkGroup> groups,Runnable back) {
        for (Poedb.LinkGroup group:groups) {
            if (!group.title.isEmpty()) addRow(content,label(group.title,14,GOLD,true));
            LinearLayout grid=null;
            int inRow=0;
            for (Poedb.Entry link:group.links) {
                if (grid==null || inRow==3) {grid=horizontal();addRow(content,grid);inRow=0;}
                LayoutParams cell=new LayoutParams(0,dp(40),1);
                cell.setMarginEnd(dp(4));
                grid.addView(action(link.name,()->open(link.slug,back)),cell);
                inRow++;
            }
            if (grid!=null) while (inRow++<3) grid.addView(new View(getContext()),new LayoutParams(0,dp(40),1));
        }
    }

    /** Opens a link from a PoEDB table row (set by article()). */
    private java.util.function.Consumer<String> rowOpener;

    /**
     * One line of a PoEDB section. Table rows become a PoEDB-style row: name + coloured tag chips,
     * then the other cells (比重 / 等級 / 前綴…) in narrow columns; tapping a linked name opens it.
     */
    private View sectionLine(Poedb.Section section,int i,boolean highlight) {
        Poedb.Row row=section.rows.size()>i?section.rows.get(i):null;
        boolean table=row!=null && row.cells.size()>=2 && row.cells.size()<=6 && row.main<row.cells.size();
        if (table) for (int c=0;c<row.cells.size();c++) if (c!=row.main && row.cells.get(c).length()>14) table=false;
        if (!table) {
            // A short line right before a table header is that table's title (e.g. 「增加 12% 燃燒傷害 核心天賦」).
            Poedb.Row next=section.rows.size()>i+1?section.rows.get(i+1):null;
            if (row==null && next!=null && next.header && section.lines.get(i).length()<=40) {
                TextView heading=label(section.lines.get(i),15,GOLD,true);
                heading.setPadding(dp(4),dp(10),dp(4),dp(4));
                return heading;
            }
            TextView plain=label(section.lines.get(i),14,INK,false);
            plain.setPadding(dp(8),dp(6),dp(8),dp(6));
            plain.setBackground(shape(PANEL,highlight?GOLD:Color.TRANSPARENT,5));
            return wrapGap(plain);
        }
        LinearLayout line=horizontal();
        line.setGravity(Gravity.CENTER_VERTICAL);
        line.setPadding(dp(6),dp(6),dp(4),dp(6));
        if (row.header) line.setBackground(shape(PANEL,LINE,4));
        else if (highlight) line.setBackground(shape(Color.rgb(31,27,23),GOLD,4));
        else line.setBackgroundColor(i%2==0?Color.rgb(31,27,23):BG);
        int[] widths=columnWidths(section);
        for (int c=0;c<row.cells.size();c++) {
            if (c==row.main) {
                TextView name=new TextView(getContext());
                name.setText(TagChips.withBadges(row.cells.get(c),row.tags,getResources().getDisplayMetrics().density));
                name.setTextSize(row.header?12:14);
                name.setTextColor(row.header?INK:row.link!=null?GOLD:INK);
                if (row.header) name.setTypeface(Typeface.DEFAULT_BOLD);
                name.setLineSpacing(dp(3),1f);
                name.setPadding(dp(2),0,dp(4),0);
                line.addView(name,new LayoutParams(0,-2,1));
                continue;
            }
            TextView cellView=cell(row.cells.get(c),row.header?12:13,row.header?INK:c==row.cells.size()-1?MUTED:INK,row.header);
            cellView.setPadding(dp(2),0,dp(2),0);
            line.addView(cellView,new LayoutParams(c<widths.length?widths[c]:dp(40),-2));
        }
        if (row.link!=null && !row.header && rowOpener!=null) {
            String slug=row.link;
            java.util.function.Consumer<String> opener=rowOpener;
            line.setOnClickListener(view->opener.accept(slug));
        }
        return line;
    }

    private final java.util.Map<Poedb.Section,int[]> widthCache=new java.util.WeakHashMap<>();

    /** Column widths per section so the columns line up (longest cell, CJK counted double). */
    private int[] columnWidths(Poedb.Section section) {
        int[] cached=widthCache.get(section);
        if (cached!=null) return cached;
        int[] units=new int[6];
        for (Poedb.Row row:section.rows) {
            if (row==null) continue;
            for (int c=0;c<row.cells.size() && c<6;c++) {
                if (c==row.main) continue;
                int u=0;
                for (char ch:row.cells.get(c).toCharArray()) u+=ch>0x2e80?2:1;
                units[c]=Math.max(units[c],u);
            }
        }
        int[] out=new int[6];
        for (int c=0;c<6;c++) out[c]=Math.max(dp(30),Math.min(dp(84),dp(8)+units[c]*dp(4)+dp(units[c])*3/2));
        widthCache.put(section,out);
        return out;
    }

    private View wrapGap(View view) {
        LinearLayout box=new LinearLayout(getContext());
        box.setOrientation(VERTICAL);
        box.setPadding(0,dp(2),0,dp(2));
        box.addView(view,new LayoutParams(-1,-2));
        return box;
    }

    /** Only the lines that mention the type, plus a button for the whole tab. */
    private void focusedRows(LinearLayout list, Poedb.Section section, String name, String[] words) {
        list.removeAllViews();
        int shown=0;
        for (int i=0;i<section.lines.size();i++) {
            Poedb.Row row=section.rows.size()>i?section.rows.get(i):null;
            boolean header=row!=null && row.header;
            if (!header && !contains(section.lines.get(i),words)) continue;
            list.addView(sectionLine(section,i,!header),new LayoutParams(-1,-2));
            if (!header) shown++;
        }
        addRow(list,action("顯示這頁全部（目前只顯示含「"+name+"」的 "+shown+" 行）",()->sectionRows(list,section,0)));
    }

    private void related(LinearLayout list, Poedb.Page page, Runnable here, int offset) {
        if (offset==0) list.removeAllViews();
        int end=Math.min(offset+55,page.links.size());
        for(int i=offset;i<end;i++) {
            Poedb.Entry entry=page.links.get(i);
            addRow(list,entryRow(entry,()->open(entry.slug,here)));
        }
        if (end<page.links.size()) more(list,()->related(list,page,here,end));
    }

    private void more(LinearLayout list, Runnable show) {
        Button more=action("顯示更多",()->{list.removeViewAt(list.getChildCount()-1);show.run();});
        addRow(list,more);
    }

    private void favorites() {
        endInput();
        resetRequest();
        cancelLookup();
        clear();
        backBar(this::home);
        addRow(content,label("收藏",18,INK,true));
        savedRows("favorites",this::favorites);
    }

    private void recentPages() {
        endInput();
        if (!compact) {home();return;}
        resetRequest();
        cancelLookup();
        clear();
        backBar(this::home);
        addRow(content,label("最近開過",18,INK,true));
        savedRows("recent",this::recentPages);
    }

    private void savedRows(String key,Runnable parent) {
        List<Poedb.Entry> items=readEntries(key);
        if (items.isEmpty()) {
            String text="favorites".equals(key)?"打開資料頁後按「收藏」，就會顯示在這裡。":"你打開過的資料會顯示在這裡。";
            addRow(content,label(text,14,MUTED,false));
        }
        for (Poedb.Entry entry:items) {
            String caption=entry.category.isEmpty()?"":"搜尋詞 · "+entry.category;
            addRow(content,entryRow(new Poedb.Entry(entry.slug,entry.name,caption),()->{
                searchKeyword=entry.category;
                if (entry.slug.startsWith("note:")) {
                    String id=entry.slug.substring(5);
                    openEntry(Poedb.Entry.local(id,entry.name,""),parent);
                } else openEntry(entry,parent);
            }));
        }
    }

    private boolean isSaved(String slug) {
        for(Poedb.Entry entry:readEntries("favorites")) if (entry.slug.equals(slug)) return true;
        return false;
    }

    private List<Poedb.Entry> readEntries(String key) {
        List<Poedb.Entry> items = new ArrayList<>();
        try {
            JSONArray values=new JSONArray(preferences.getString(key,"[]"));
            for(int i=0;i<values.length();i++) {
                JSONObject value=values.optJSONObject(i);
                if (value!=null && !value.optString("slug").isEmpty()) {
                    items.add(new Poedb.Entry(value.optString("slug"),value.optString("name"),value.optString("keyword")));
                }
            }
        } catch (Exception ignored) {}
        return items;
    }

    private void remove(String key, String slug) {
        List<Poedb.Entry> items=readEntries(key);
        items.removeIf(entry->entry.slug.equals(slug));
        writeEntries(key,items);
    }

    private void remember(String key, Poedb.Entry entry, int limit) {
        List<Poedb.Entry> items=readEntries(key);
        items.removeIf(saved->saved.slug.equals(entry.slug));
        items.add(0,entry);
        writeEntries(key,items.subList(0,Math.min(limit,items.size())));
    }

    private void writeEntries(String key,List<Poedb.Entry> items) {
        JSONArray values=new JSONArray();
        for (Poedb.Entry item:items) {
            try { values.put(new JSONObject().put("slug",item.slug).put("name",item.name).put("keyword",item.category)); }
            catch (Exception ignored) {}
        }
        preferences.edit().putString(key,values.toString()).apply();
    }

    void dispose() {
        disposePob();
        disposed=true;
        endInput();
        resetRequest();
        cancelLookup();
        if (appraiser!=null) appraiser.close();
        io.shutdownNow();
        lookupIo.shutdownNow();
    }
}

