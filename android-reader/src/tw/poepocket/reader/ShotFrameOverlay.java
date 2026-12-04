package tw.poepocket.reader;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.RectF;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.util.function.Consumer;

/**
 * 截圖查價：截完圖立刻顯示整張截圖，讓玩家用手指拉出裝備說明框；拉好後可以拖四個角微調、拖中間移動，
 * 按「確認」才把框選範圍交給 AI 看圖，按「取消」什麼都不送。框選的計算在 {@link ShotFrame}。
 */
final class ShotFrameOverlay extends LinearLayout {
    private final Bitmap frame;
    private final ShotFrame box;
    private final Button confirm;
    private final TextView hint;

    ShotFrameOverlay(Context context, Bitmap frame, Runnable cancel, Consumer<Rect> confirmed) {
        super(context);
        this.frame = frame;
        box = new ShotFrame(frame.getWidth(), frame.getHeight());
        setOrientation(VERTICAL);
        setBackgroundColor(0xff101010);
        Canvas view = new Canvas(context);
        addView(view, new LayoutParams(-1, 0, 1));
        LinearLayout bar = new LinearLayout(context);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setBackgroundColor(ReaderView.BG);
        bar.setPadding(dp(8), dp(2), dp(6), dp(2));
        hint = new TextView(context);
        hint.setTextColor(ReaderView.GOLD);
        hint.setTextSize(13);
        bar.addView(hint, new LayoutParams(0, -2, 1));
        Button redo = button("重拉", () -> {box.clear(); update(); view.invalidate();});
        bar.addView(redo, new LayoutParams(-2, dp(44)));
        bar.addView(button("取消", cancel), new LayoutParams(-2, dp(44)));
        confirm = button("確認", () -> {
            int[] r = box.region();
            if (r != null) confirmed.accept(new Rect(r[0], r[1], r[2], r[3]));
        });
        confirm.setTextColor(ReaderView.BG);
        confirm.setBackgroundColor(ReaderView.GOLD);
        LayoutParams wide = new LayoutParams(dp(84), dp(44));
        wide.setMarginStart(dp(4));
        bar.addView(confirm, wide);
        addView(bar, new LayoutParams(-1, -2));
        update();
    }

    private void update() {
        boolean ok = box.valid();
        confirm.setEnabled(ok);
        confirm.setAlpha(ok ? 1f : 0.4f);
        hint.setText(ok ? "拖四個角微調範圍、拖中間可移動；好了按「確認」送出查價"
            : "用手指在截圖上拉出裝備說明框（只框說明框，不要整個畫面）");
    }

    private int dp(int v) { return Math.round(v * getResources().getDisplayMetrics().density); }

    private Button button(String text, Runnable run) {
        Button b = new Button(getContext());
        b.setAllCaps(false);
        b.setText(text);
        b.setTextSize(15);
        b.setMinWidth(0);
        b.setMinimumWidth(0);
        b.setPadding(dp(10), 0, dp(10), 0);
        b.setFocusable(false);
        b.setOnClickListener(v -> run.run());
        return b;
    }

    /** 顯示截圖（整張縮到畫面裡）、暗掉框外、畫框與四個角的把手。 */
    private final class Canvas extends View {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
        private float scale = 1, offsetX, offsetY;
        private boolean twoFingers;

        Canvas(Context context) {
            super(context);
            setContentDescription("剛截的畫面：用手指拉出裝備說明框");
        }

        @Override protected void onSizeChanged(int w, int h, int ow, int oh) {
            scale = Math.min(w / (float) frame.getWidth(), h / (float) frame.getHeight());
            if (scale <= 0) scale = 1;
            offsetX = (w - frame.getWidth() * scale) / 2f;
            offsetY = (h - frame.getHeight() * scale) / 2f;
        }

        private float sx(float x) { return offsetX + x * scale; }
        private float sy(float y) { return offsetY + y * scale; }

        @Override protected void onDraw(android.graphics.Canvas c) {
            c.drawBitmap(frame, null, new RectF(sx(0), sy(0), sx(frame.getWidth()), sy(frame.getHeight())), paint);
            if (!box.set) return;
            float l = sx(box.left), t = sy(box.top), r = sx(box.right), b = sy(box.bottom);
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(0x99000000);
            c.drawRect(sx(0), sy(0), sx(frame.getWidth()), t, paint);
            c.drawRect(sx(0), b, sx(frame.getWidth()), sy(frame.getHeight()), paint);
            c.drawRect(sx(0), t, l, b, paint);
            c.drawRect(r, t, sx(frame.getWidth()), b, paint);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(dp(2));
            paint.setColor(ReaderView.GOLD);
            c.drawRect(l, t, r, b, paint);
            if (!box.valid()) return;
            float radius = dp(9);
            for (float[] p : new float[][]{{l, t}, {r, t}, {l, b}, {r, b}}) {
                paint.setStyle(Paint.Style.FILL);
                paint.setColor(ReaderView.GOLD);
                c.drawCircle(p[0], p[1], radius, paint);
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(dp(2));
                paint.setColor(0xff101010);
                c.drawCircle(p[0], p[1], radius, paint);
            }
        }

        @Override public boolean onTouchEvent(MotionEvent e) {
            float x = (e.getX() - offsetX) / scale, y = (e.getY() - offsetY) / scale;
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    twoFingers = false;
                    box.down(x, y, dp(30) / scale);   // 角落的把手抓得到的範圍：手指大小（約 30dp）
                    break;
                case MotionEvent.ACTION_POINTER_DOWN:
                    if (!twoFingers) box.cancel();
                    twoFingers = true;
                    break;
                case MotionEvent.ACTION_MOVE:
                    if (!twoFingers) box.drag(x, y);
                    break;
                case MotionEvent.ACTION_UP:
                    if (!twoFingers) { box.drag(x, y); box.up(); }
                    break;
                case MotionEvent.ACTION_CANCEL:
                    if (!twoFingers) box.cancel();
                    break;
                default:
                    break;
            }
            update();
            invalidate();
            return true;
        }
    }
}
