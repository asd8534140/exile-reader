package tw.poepocket.reader;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.RectF;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.ScaleGestureDetector;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.util.function.Consumer;

final class SnapshotOverlay extends LinearLayout {
    private final CanvasView image;
    private final Button read;
    private final Button mode;
    private final Button stop;
    private Rect approvedRegion;
    private TextView help;
    private boolean select=true;

    SnapshotOverlay(Context context,Bitmap frame,Rect previous,Runnable back,Runnable stopShare,Consumer<Rect> confirmed,Consumer<Rect> vision) {
        super(context);
        setOrientation(VERTICAL);
        setBackgroundColor(ReaderView.BG);
        setPadding(dp(8),dp(4),dp(8),dp(6));
        image=new CanvasView(context,frame,previous);
        LinearLayout top=row();
        top.addView(button("返回",back));
        TextView title=new TextView(context);
        title.setText("截圖預覽");
        title.setTextColor(ReaderView.INK);
        title.setTextSize(16);
        title.setGravity(Gravity.CENTER);
        top.addView(title,new LinearLayout.LayoutParams(0,-1,1));
        stop=button("結束分享",()->{stopShare.run();sharingEnded();});
        top.addView(stop);
        addView(top,new LinearLayout.LayoutParams(-1,dp(42)));
        addView(image,new LinearLayout.LayoutParams(-1,0,1));
        help=new TextView(context);
        help.setText("雙指縮放，拖框中央移動，拖邊調整。");
        help.setTextColor(ReaderView.MUTED);
        help.setTextSize(12);
        addView(help,new LinearLayout.LayoutParams(-1,-2));
        LinearLayout controls=row();
        controls.addView(button("−",()->image.zoom(1/1.4f)),new LinearLayout.LayoutParams(0,dp(42),1));
        controls.addView(button("＋",()->image.zoom(1.4f)),new LinearLayout.LayoutParams(0,dp(42),1));
        mode=button("模式：框選",()->{
            select=!select;
            modeLabel();
        });
        controls.addView(mode,new LinearLayout.LayoutParams(0,dp(42),2));
        read=button("本機 OCR",()->{
            Rect region=image.selected();
            if (region!=null) confirmed.accept(region);
        });
        read.setEnabled(image.selected()!=null);
        controls.addView(read,new LinearLayout.LayoutParams(0,dp(42),2));
        addView(controls,new LinearLayout.LayoutParams(-1,dp(42)));
        if (vision==null) return;
        LinearLayout aiRow=row();
        TextView aiNotice=new TextView(context);
        aiNotice.setTextSize(12);
        aiNotice.setTextColor(ReaderView.MUTED);
        aiNotice.setText("AI 需確認後才傳送框選圖片，可能計費。");
        aiRow.addView(aiNotice,new LinearLayout.LayoutParams(0,-2,1));
        Button ai=button("AI 精準辨識",()->{});
        ai.setOnClickListener(view->{
            Rect region=image.selected();
            if (region==null || (long)region.width()*region.height()*10L >= (long)frame.getWidth()*frame.getHeight()*9L) {
                approvedRegion=null;
                ai.setText("AI 精準辨識");
                aiNotice.setText("請只框裝備提示，避開整張畫面。");
                return;
            }
            if (!region.equals(approvedRegion)) {
                approvedRegion=new Rect(region);
                ai.setText("確認付費送出");
                aiNotice.setText("只傳目前框選的 "+region.width()+" × "+region.height()+" 圖片給 Anthropic（Claude，用你的金鑰）。");
                return;
            }
            approvedRegion=null;
            ai.setText("AI 精準辨識");
            vision.accept(region);
        });
        aiRow.addView(ai);
        addView(aiRow,new LinearLayout.LayoutParams(-1,dp(42)));
    }

    void hideShareControl() {stop.setVisibility(GONE);}

    /** Replaces the gesture help line (e.g. why the screenshot needs framing). */
    void hint(String text) {help.setText(text);help.setTextColor(ReaderView.GOLD);}

    void sharingEnded() {stop.setText("分享已結束");stop.setEnabled(false);}

    private void modeLabel() {mode.setText(select?"模式：框選":"模式：移動");}
    private int dp(int amount) {return Math.round(amount*getResources().getDisplayMetrics().density);}
    private LinearLayout row() {
        LinearLayout layout=new LinearLayout(getContext());
        layout.setGravity(Gravity.CENTER_VERTICAL);
        return layout;
    }
    private Button button(String text,Runnable action) {
        Button button=new Button(getContext());
        button.setAllCaps(false);button.setText(text);button.setTextSize(13);
        button.setPadding(dp(4),0,dp(4),0);
        button.setMinimumWidth(0);button.setMinWidth(0);
        button.setFocusable(false);
        button.setOnClickListener(view->action.run());
        return button;
    }

    private final class CanvasView extends View {
        private final Bitmap frame;
        private final SnapshotGeometry box;
        private final ScaleGestureDetector pinch;
        private final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG|Paint.FILTER_BITMAP_FLAG);
        private final RectF region=new RectF();
        private final RectF beforeGesture=new RectF();
        private float startX,startY,lastX,lastY;
        private boolean multiTouch;
        private int edgeX,edgeY;
        private boolean moveRegion;

        CanvasView(Context context,Bitmap frame,Rect previous) {
            super(context);
            this.frame=frame;
            box=new SnapshotGeometry(frame.getWidth(),frame.getHeight());
            if (previous!=null) region.set(previous);
            setContentDescription("剛擷取的畫面，可雙指放大或框選文字。");
            pinch=new ScaleGestureDetector(context,new ScaleGestureDetector.SimpleOnScaleGestureListener() {
                @Override public boolean onScale(ScaleGestureDetector detector) {
                    box.zoom(detector.getScaleFactor(),detector.getFocusX(),detector.getFocusY());
                    invalidate();
                    return true;
                }
            });
            pinch.setQuickScaleEnabled(false);
        }

        @Override protected void onSizeChanged(int w,int h,int oldW,int oldH) {box.layout(w,h);}

        @Override protected void onDraw(Canvas canvas) {
            canvas.drawColor(0xff101010);
            canvas.drawBitmap(frame,null,new RectF(box.left,box.top,box.left+frame.getWidth()*box.scale,
                box.top+frame.getHeight()*box.scale),paint);
            if (region.isEmpty()) return;
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(dp(2));
            paint.setColor(ReaderView.GOLD);
            canvas.drawRect(box.left+region.left*box.scale,box.top+region.top*box.scale,
                box.left+region.right*box.scale,box.top+region.bottom*box.scale,paint);
            paint.setStyle(Paint.Style.FILL);
        }

        void zoom(float factor) {
            box.zoom(factor,getWidth()/2f,getHeight()/2f);
            invalidate();
        }

        Rect selected() {
            if (region.width()<8 || region.height()<8) return null;
            return new Rect((int)Math.floor(region.left),(int)Math.floor(region.top),
                Math.min(frame.getWidth(),(int)Math.ceil(region.right)),
                Math.min(frame.getHeight(),(int)Math.ceil(region.bottom)));
        }

        @Override public boolean onTouchEvent(MotionEvent event) {
            if (box.scale<=0) return false;
            pinch.onTouchEvent(event);
            switch(event.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    multiTouch=false;
                    beforeGesture.set(region);
                    lastX=event.getX();lastY=event.getY();
                    startX=box.imageX(lastX);startY=box.imageY(lastY);
                    edgeX=edgeY=0;
                    moveRegion=false;
                    float tolerance=dp(12)/box.scale;
                    if (select && !region.isEmpty()) {
                        if (startY>=region.top-tolerance && startY<=region.bottom+tolerance) {
                            if (Math.abs(startX-region.left)<tolerance) edgeX=-1;
                            else if (Math.abs(startX-region.right)<tolerance) edgeX=1;
                        }
                        if (startX>=region.left-tolerance && startX<=region.right+tolerance) {
                            if (Math.abs(startY-region.top)<tolerance) edgeY=-1;
                            else if (Math.abs(startY-region.bottom)<tolerance) edgeY=1;
                        }
                        moveRegion=edgeX==0 && edgeY==0 && region.contains(startX,startY);
                    }
                    return true;
                case MotionEvent.ACTION_POINTER_DOWN:
                    multiTouch=true;
                    region.set(beforeGesture);
                    break;
                case MotionEvent.ACTION_MOVE:
                case MotionEvent.ACTION_UP:
                    if (multiTouch) break;
                    float x=event.getX(),y=event.getY();
                    if (select) {
                        float ex=box.imageX(x),ey=box.imageY(y);
                        if (moveRegion) {
                            float dx=Math.max(-beforeGesture.left,Math.min(frame.getWidth()-beforeGesture.right,ex-startX));
                            float dy=Math.max(-beforeGesture.top,Math.min(frame.getHeight()-beforeGesture.bottom,ey-startY));
                            region.set(beforeGesture);
                            region.offset(dx,dy);
                        } else if (edgeX!=0 || edgeY!=0) {
                            region.set(beforeGesture);
                            if (edgeX<0) region.left=Math.min(ex,region.right-8);
                            if (edgeX>0) region.right=Math.max(ex,region.left+8);
                            if (edgeY<0) region.top=Math.min(ey,region.bottom-8);
                            if (edgeY>0) region.bottom=Math.max(ey,region.top+8);
                        } else region.set(Math.min(startX,ex),Math.min(startY,ey),Math.max(startX,ex),Math.max(startY,ey));
                    } else box.move(x-lastX,y-lastY);
                    lastX=x;lastY=y;
                    break;
                case MotionEvent.ACTION_CANCEL:
                    region.set(beforeGesture);
                    break;
                default:
                    break;
            }
            read.setEnabled(selected()!=null);
            invalidate();
            return true;
        }
    }
}
