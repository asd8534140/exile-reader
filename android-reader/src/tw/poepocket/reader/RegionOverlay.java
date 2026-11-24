package tw.poepocket.reader;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.PointF;
import android.graphics.Rect;
import android.graphics.RectF;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.util.function.Consumer;

final class RegionOverlay extends FrameLayout {
    private final Selection drawing;
    private final Button read;

    RegionOverlay(Context context,Rect previous,Runnable cancelled,Consumer<Rect> selected) {
        super(context);
        setBackgroundColor(Color.TRANSPARENT);
        setFocusable(false);
        drawing=new Selection(context);
        addView(drawing,new FrameLayout.LayoutParams(-1,-1));
        LinearLayout panel=new LinearLayout(context);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setPadding(dp(8),dp(6),dp(8),dp(6));
        panel.setBackgroundColor(Color.argb(224,25,22,19));
        TextView help=new TextView(context);
        help.setText("框住裝備文字。拖框內移動，拖角落微調。");
        help.setTextSize(13);
        help.setTextColor(ReaderView.INK);
        panel.addView(help,new LinearLayout.LayoutParams(-1,-2));
        LinearLayout controls=new LinearLayout(context);
        controls.addView(button("取消",cancelled),new LinearLayout.LayoutParams(0,dp(42),1));
        controls.addView(button("重畫",drawing::reset),new LinearLayout.LayoutParams(0,dp(42),1));
        read=button("辨識",()->{
            Rect bounds=drawing.toScreen();
            if (bounds!=null) selected.accept(bounds);
        });
        controls.addView(read,new LinearLayout.LayoutParams(0,dp(42),1));
        read.setEnabled(false);
        panel.addView(controls,new LinearLayout.LayoutParams(-1,-2));
        FrameLayout.LayoutParams bottom=new FrameLayout.LayoutParams(Math.min(dp(315),
            context.getResources().getDisplayMetrics().widthPixels-dp(20)),-2,Gravity.BOTTOM|Gravity.CENTER_HORIZONTAL);
        bottom.bottomMargin=dp(24);
        addView(panel,bottom);
        if (previous!=null) drawing.post(()->drawing.restore(previous));
    }

    private Button button(String title,Runnable action) {
        Button button=new Button(getContext());
        button.setText(title);
        button.setTextSize(13);
        button.setAllCaps(false);
        button.setFocusable(false);
        button.setOnClickListener(view->action.run());
        return button;
    }

    private int dp(int n) {return Math.round(n*getResources().getDisplayMetrics().density);}

    private final class Selection extends View {
        private final RectF box=new RectF();
        private final RectF original=new RectF();
        private final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG);
        private final PointF anchor=new PointF();
        private int activePointer=-1;
        private int operation;

        Selection(Context context) {
            super(context);
            setContentDescription("透明框選區，拖曳繪製或調整矩形。");
        }

        @Override protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            if (box.isEmpty()) return;
            paint.setColor(0xff15100b);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(dp(4));
            canvas.drawRect(box,paint);
            paint.setColor(ReaderView.GOLD);
            paint.setStrokeWidth(dp(2));
            canvas.drawRect(box,paint);
            paint.setStyle(Paint.Style.FILL);
            canvas.drawCircle(box.left,box.top,dp(5),paint);
            canvas.drawCircle(box.right,box.top,dp(5),paint);
            canvas.drawCircle(box.left,box.bottom,dp(5),paint);
            canvas.drawCircle(box.right,box.bottom,dp(5),paint);
        }

        @Override public boolean onTouchEvent(MotionEvent event) {
            int type=event.getActionMasked();
            if (type==MotionEvent.ACTION_DOWN) {
                activePointer=event.getPointerId(0);
                anchor.set(event.getX(),event.getY());
                original.set(box);
                operation=hit(anchor.x,anchor.y);
                if (operation==0) box.set(anchor.x,anchor.y,anchor.x,anchor.y);
                refresh();
            } else if (type==MotionEvent.ACTION_MOVE || type==MotionEvent.ACTION_UP) {
                int index=event.findPointerIndex(activePointer);
                if (index!=-1) update(event.getX(index),event.getY(index));
                if (type==MotionEvent.ACTION_UP) activePointer=-1;
            } else if (type==MotionEvent.ACTION_CANCEL
                || (type==MotionEvent.ACTION_POINTER_UP&&event.getPointerId(event.getActionIndex())==activePointer)) {
                activePointer=-1;
            }
            return true;
        }

        private int hit(float x,float y) {
            if (!valid()) return 0;
            float margin=dp(20);
            if (Math.abs(x-box.left)<=margin && Math.abs(y-box.top)<=margin) return 2;
            if (Math.abs(x-box.right)<=margin && Math.abs(y-box.top)<=margin) return 3;
            if (Math.abs(x-box.left)<=margin && Math.abs(y-box.bottom)<=margin) return 4;
            if (Math.abs(x-box.right)<=margin && Math.abs(y-box.bottom)<=margin) return 5;
            return box.contains(x,y)?1:0;
        }

        private void update(float x,float y) {
            float maxW=getWidth(),maxH=getHeight(),minimum=dp(16);
            x=clamp(x,0,maxW);
            y=clamp(y,0,maxH);
            if (operation==0) {
                box.set(Math.min(x,anchor.x),Math.min(y,anchor.y),Math.max(x,anchor.x),Math.max(y,anchor.y));
            } else if (operation==1) {
                float left=clamp(original.left+x-anchor.x,0,Math.max(0,maxW-original.width()));
                float top=clamp(original.top+y-anchor.y,0,Math.max(0,maxH-original.height()));
                box.set(left,top,left+original.width(),top+original.height());
            } else {
                boolean left=operation==2||operation==4;
                boolean top=operation==2||operation==3;
                box.set(left?Math.min(x,original.right-minimum):original.left,
                    top?Math.min(y,original.bottom-minimum):original.top,
                    left?original.right:Math.max(x,original.left+minimum),
                    top?original.bottom:Math.max(y,original.top+minimum));
            }
            refresh();
        }

        private float clamp(float value,float min,float max) {return Math.max(min,Math.min(max,value));}
        private boolean valid() {return box.width()>=dp(16)&&box.height()>=dp(16);}
        private void refresh() {read.setEnabled(valid());invalidate();}
        private void reset() {box.setEmpty();refresh();}

        private void restore(Rect previous) {
            int[] offset=new int[2];
            getLocationOnScreen(offset);
            box.set(previous.left-offset[0],previous.top-offset[1],previous.right-offset[0],previous.bottom-offset[1]);
            if (!box.intersect(0,0,getWidth(),getHeight())) box.setEmpty();
            refresh();
        }

        private Rect toScreen() {
            if (!valid()) return null;
            int[] offset=new int[2];
            getLocationOnScreen(offset);
            return new Rect((int)Math.floor(box.left)+offset[0],(int)Math.floor(box.top)+offset[1],
                (int)Math.ceil(box.right)+offset[0],(int)Math.ceil(box.bottom)+offset[1]);
        }
    }
}
