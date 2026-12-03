package tw.poepocket.reader;

import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.text.DateFormat;
import java.util.Date;
import java.util.List;

/**
 * The 倉庫逐格價格 page in the reader window: market and quote time, known subtotal, unknown count, and a
 * correction row for every cell that is not fully known (quantity ± steps, 「此格不算」). The labels on the game
 * screen are drawn by StashGridOverlay; this page is where the player checks and fixes them.
 */
final class StashGridPanel extends LinearLayout {
    interface Actions {
        void adjust(String cellId,int delta);
        void ignore(String cellId);
        void requote();
        void rescan();
        void toggleOverlay();
        void close();
    }

    private final Actions actions;
    private final LinearLayout list;
    private final TextView summary,market;
    private boolean showAll;
    private final boolean currency;

    StashGridPanel(Context context,Actions actions,boolean currency) {
        super(context);
        this.actions=actions;this.currency=currency;
        setOrientation(VERTICAL);
        addView(text(currency?"倉庫逐格價格（通貨頁）":"倉庫逐格價格（碎片頁）",19,ReaderView.INK,true));
        market=text("",12,ReaderView.MUTED,false);
        addView(market);
        summary=text("",16,ReaderView.GOLD,true);
        summary.setPadding(0,dp(6),0,dp(6));
        addView(summary);
        LinearLayout bar=row();
        bar.addView(button("顯示／隱藏疊層",actions::toggleOverlay),weight());
        bar.addView(button("重新掃描",actions::rescan),weight());
        addView(bar);
        LinearLayout bar2=row();
        bar2.addView(button("再量一批價格",actions::requote),weight());
        bar2.addView(button("關閉疊層",actions::close),weight());
        addView(bar2);
        if (currency) addView(text("圖示改變或位置偏移時，請重新掃描並校正格位。",12,ReaderView.MUTED,false));
        list=new LinearLayout(context);
        list.setOrientation(VERTICAL);
        addView(list);
    }

    /** Rebuilds the page. note = market line (realm, league, source, time) or why there are no prices. */
    void update(List<StashGridPrices.Valuation> entries,String note,java.util.Map<String,String> zhNames) {
        market.setText(note);
        StashFlowRules.Summary s=StashFlowRules.summarize(entries);
        summary.setText(s.text());
        list.removeAllViews();
        int hidden=0;
        for (StashGridPrices.Valuation v:entries) {
            boolean complete=v.subtotal()!=null;
            if (complete && !showAll) {hidden++;continue;}
            list.addView(cellRow(v,zhNames));
        }
        if (hidden>0 || showAll) {
            Button toggle=button(showAll?"只看需要確認的格子":"也看已估好的 "+hidden+" 格",()->{});
            toggle.setOnClickListener(view->{showAll=!showAll;update(entries,note,zhNames);});
            list.addView(toggle);
        }
        if (entries.isEmpty()) list.addView(text("這一頁沒有可估價的格子。",14,ReaderView.INK,false));
    }

    private LinearLayout cellRow(StashGridPrices.Valuation v,java.util.Map<String,String> zhNames) {
        StashGridPrices.Cell cell=v.cell;
        LinearLayout box=new LinearLayout(getContext());
        box.setOrientation(VERTICAL);
        box.setPadding(dp(8),dp(6),dp(8),dp(6));
        GradientDrawable background=new GradientDrawable();
        background.setColor(ReaderView.PANEL);
        background.setCornerRadius(dp(7));
        box.setBackground(background);
        LayoutParams gap=new LayoutParams(-1,-2);
        gap.topMargin=dp(5);
        box.setLayoutParams(gap);
        String name=cell.refName==null?"（品項未確認 · "+cell.x+","+cell.y+"）":zhNames.getOrDefault(cell.refName,cell.refName);
        String quantity=cell.quantity==null?"數量未讀出":"× "+cell.quantity;
        String price=v.quote==null?"價格未知":StashFlowRules.chaos(v.quote.unit)+" / 個"+quoteTag(v.quote);
        box.addView(text(name+"　"+quantity,15,ReaderView.INK,true));
        Double subtotal=v.subtotal();
        box.addView(text(price+(subtotal==null?"":"　小計 "+StashFlowRules.chaos(subtotal)),13,ReaderView.MUTED,false));
        if (cell.refName!=null) {
            LinearLayout steps=row();
            for (int delta:new int[]{-10,-1,1,10}) {
                steps.addView(button((delta>0?"+":"")+delta,()->actions.adjust(cell.id,delta)),weight());
            }
            box.addView(steps);
            if (currency) {
                LinearLayout large=row();
                for (int delta:new int[]{-1000,-100,100,1000}) {
                    large.addView(button((delta>0?"+":"")+delta,()->actions.adjust(cell.id,delta)),weight());
                }
                box.addView(large);
            }
        }
        box.addView(button("此格不算",()->actions.ignore(cell.id)));
        return box;
    }

    private static String quoteTag(StashGridPrices.Quote quote) {
        if (quote.source==StashGridPrices.Source.CHAOS_UNIT) return "（混沌石計價單位）";
        String time=DateFormat.getTimeInstance(DateFormat.SHORT).format(new Date(quote.at));
        return quote.source==StashGridPrices.Source.OFFICIAL_LISTINGS?"（掛單 "+quote.samples+" 筆，"+time+"）":"（poe.ninja 參考，"+time+"）";
    }

    private int dp(int value) {return Math.round(value*getResources().getDisplayMetrics().density);}

    private TextView text(String value,int size,int color,boolean bold) {
        TextView view=new TextView(getContext());
        view.setText(value);
        view.setTextSize(size);
        view.setTextColor(color);
        if (bold) view.setTypeface(Typeface.DEFAULT_BOLD);
        return view;
    }

    private LinearLayout row() {
        LinearLayout row=new LinearLayout(getContext());
        row.setOrientation(HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        return row;
    }

    private LayoutParams weight() {
        LayoutParams p=new LayoutParams(0,dp(40),1);
        p.setMarginEnd(dp(3));
        return p;
    }

    private Button button(String label,Runnable run) {
        Button b=new Button(getContext());
        b.setAllCaps(false);
        b.setText(label);
        b.setTextSize(12);
        b.setTextColor(ReaderView.INK);
        b.setPadding(0,0,0,0);
        GradientDrawable shape=new GradientDrawable();
        shape.setColor(ReaderView.PANEL);
        shape.setStroke(dp(1),ReaderView.LINE);
        shape.setCornerRadius(dp(7));
        b.setBackground(shape);
        b.setOnClickListener(view->run.run());
        return b;
    }
}
