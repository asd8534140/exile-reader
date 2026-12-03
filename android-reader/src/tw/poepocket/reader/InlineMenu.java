package tw.poepocket.reader;

import android.graphics.Rect;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewParent;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import java.lang.ref.WeakReference;
import java.util.List;
import java.util.function.IntConsumer;

/**
 * 浮窗內的下拉選單：直接在版面裡、按鈕正下方展開一排選項（實機：系統的 PopupMenu／Spinner 是另一個小視窗，
 * 在懸浮視窗上點選常會穿透到背後的網頁）。選項就是浮窗自己的 View，點擊一定由浮窗接收。
 * 再點一次同一顆按鈕＝收起；同時間只開一個。
 */
final class InlineMenu {
    private static WeakReference<View> openPanel = new WeakReference<>(null);
    private static WeakReference<View> openAnchor = new WeakReference<>(null);

    private InlineMenu() {}

    /**
     * 在 anchor 所在的直向版面裡、anchor 那一列的下面展開。
     * @param checked 打勾的那一項，-1 為沒有
     * @return false＝找不到可以放的版面（呼叫端自行處理）
     */
    static boolean show(View anchor, List<String> labels, int checked, IntConsumer pick) {
        View previous = openPanel.get();
        boolean same = openAnchor.get() == anchor;
        close();
        if (same && previous != null) return true;   // 再點一次＝收起
        View row = anchor;
        LinearLayout host = null;
        for (ViewParent p = anchor.getParent(); p instanceof ViewGroup; p = p.getParent()) {
            if (p instanceof LinearLayout && ((LinearLayout) p).getOrientation() == LinearLayout.VERTICAL) {host = (LinearLayout) p;break;}
            row = (View) p;
        }
        if (host == null) return false;
        android.content.Context context = anchor.getContext();
        float density = context.getResources().getDisplayMetrics().density;
        LinearLayout list = new LinearLayout(context);
        list.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable frame = new GradientDrawable();
        frame.setColor(ReaderView.PANEL);
        frame.setCornerRadius(8 * density);
        frame.setStroke(Math.round(density), ReaderView.GOLD);
        list.setBackground(frame);
        int pad = Math.round(4 * density);
        list.setPadding(pad, pad, pad, pad);
        for (int i = 0; i < labels.size(); i++) {
            int index = i;
            TextView option = new TextView(context);
            option.setText((i == checked ? "✓ " : "") + labels.get(i));
            option.setTextSize(15);
            option.setTextColor(i == checked ? ReaderView.GOLD : ReaderView.INK);
            option.setGravity(Gravity.CENTER_VERTICAL);
            option.setMinHeight(Math.round(44 * density));
            option.setPadding(Math.round(12 * density), 0, Math.round(12 * density), 0);
            option.setClickable(true);
            option.setBackground(pressable(density));
            option.setOnClickListener(view -> {close();pick.accept(index);});
            list.addView(option, new LinearLayout.LayoutParams(-1, -2));
        }
        View panel = list;
        int max = Math.round(44 * 6.5f * density);
        if (labels.size() > 6) {   // 很長的清單：固定高度、清單內自己捲動
            ScrollView scroll = new ScrollView(context);
            scroll.addView(list);
            scroll.setOnTouchListener((view, event) -> {view.getParent().requestDisallowInterceptTouchEvent(true);return false;});
            panel = scroll;
        }
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, labels.size() > 6 ? max + 2 * pad : -2);
        params.topMargin = pad;
        params.bottomMargin = pad;
        host.addView(panel, host.indexOfChild(row) + 1, params);
        openPanel = new WeakReference<>(panel);
        openAnchor = new WeakReference<>(anchor);
        View shown = panel;
        panel.post(() -> shown.requestRectangleOnScreen(new Rect(0, 0, shown.getWidth(), shown.getHeight()), false));
        return true;
    }

    /** 收起目前展開的選單（沒有就什麼都不做）。 */
    static void close() {
        View panel = openPanel.get();
        if (panel != null && panel.getParent() instanceof ViewGroup) ((ViewGroup) panel.getParent()).removeView(panel);
        openPanel = new WeakReference<>(null);
        openAnchor = new WeakReference<>(null);
    }

    private static android.graphics.drawable.Drawable pressable(float density) {
        GradientDrawable down = new GradientDrawable();
        down.setColor(ReaderView.LINE);
        down.setCornerRadius(6 * density);
        android.graphics.drawable.StateListDrawable states = new android.graphics.drawable.StateListDrawable();
        states.addState(new int[]{android.R.attr.state_pressed}, down);
        states.addState(new int[]{}, new android.graphics.drawable.ColorDrawable(0));
        return states;
    }

    /** 取代 Spinner 的按鈕：顯示目前選的項目，點了在版面內展開清單。 */
    static final class Choice extends Button {
        private final List<String> labels;
        private int selected;
        private IntConsumer listener;

        Choice(android.content.Context context, List<String> labels, int selected) {
            super(context);
            this.labels = labels;
            this.selected = Math.max(0, Math.min(selected, labels.size() - 1));
            setAllCaps(false);
            refresh();
            setOnClickListener(view -> show(this, labels, this.selected, i -> {
                boolean changed = i != this.selected;
                setSelection(i);
                if (changed && listener != null) listener.accept(i);
            }));
        }
        void onPick(IntConsumer listener) {this.listener = listener;}
        int getSelectedItemPosition() {return selected;}
        void setSelection(int index) {selected = Math.max(0, Math.min(index, labels.size() - 1));refresh();}
        private void refresh() {setText(labels.isEmpty() ? "" : labels.get(selected) + " ▾");}
    }
}
