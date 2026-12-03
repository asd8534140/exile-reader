package tw.poepocket.reader;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.view.GestureDetector;
import android.view.MotionEvent;
import android.view.ScaleGestureDetector;
import android.view.View;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Consumer;

final class AtlasMapView extends View {
    private final AtlasData data;
    private final Consumer<AtlasData.Node> onSelect;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final ScaleGestureDetector pinch;
    private final GestureDetector pan;
    private final Set<AtlasData.Node> highlighted = new HashSet<>();
    private AtlasData.Node selected;
    private boolean pendingFocus;
    private float zoom = 1;
    private float offsetX;
    private float offsetY;
    private float mapCenterX;
    private float mapCenterY;

    AtlasMapView(Context context, AtlasData data, Consumer<AtlasData.Node> onSelect) {
        super(context);
        this.data=data;
        this.onSelect=onSelect;
        setContentDescription("異界輿圖分佈，拖動平移，雙指縮放，點地圖查看");
        setClickable(true);
        mapCenterX=data.left+data.width/2;
        mapCenterY=data.top+data.height/2;
        paint.setTypeface(Typeface.create(Typeface.DEFAULT,Typeface.BOLD));
        pinch=new ScaleGestureDetector(context,new ScaleGestureDetector.SimpleOnScaleGestureListener(){
            @Override public boolean onScale(ScaleGestureDetector detector) {
                float old=zoom;
                zoom=Math.min(8,Math.max(1,zoom*detector.getScaleFactor()));
                float ratio=zoom/old;
                float focusX=detector.getFocusX()-getWidth()/2f;
                float focusY=detector.getFocusY()-getHeight()/2f;
                offsetX=focusX+(offsetX-focusX)*ratio;
                offsetY=focusY+(offsetY-focusY)*ratio;
                clamp();
                invalidate();
                return true;
            }
        });
        pan=new GestureDetector(context,new GestureDetector.SimpleOnGestureListener(){
            @Override public boolean onDown(MotionEvent event) {return true;}
            @Override public boolean onScroll(MotionEvent first,MotionEvent last,float dx,float dy) {
                if (pinch.isInProgress()||last.getPointerCount()>1) return true;
                offsetX-=dx;
                offsetY-=dy;
                clamp();
                invalidate();
                return true;
            }
            @Override public boolean onSingleTapUp(MotionEvent event) {
                AtlasData.Node best=null;
                float bestDistance=dp(20)*dp(20);
                for (AtlasData.Node node:data.nodes) {
                    float dx=screenX(node.x)-event.getX(), dy=screenY(node.y)-event.getY();
                    float distance=dx*dx+dy*dy;
                    if (distance<bestDistance) {best=node;bestDistance=distance;}
                }
                if (best!=null) {
                    performClick();
                    onSelect.accept(best);
                }
                return true;
            }
        });
    }

    void fit() {
        zoom=1;
        offsetX=offsetY=0;
        selected=null;
        pendingFocus=false;
        highlighted.clear();
        invalidate();
    }

    void highlights(List<AtlasData.Node> matches) {
        fit();
        highlighted.addAll(matches);
        invalidate();
    }

    void select(AtlasData.Node node,boolean focus) {
        selected=node;
        highlighted.clear();
        pendingFocus=focus&&(getWidth()==0||getHeight()==0);
        if (focus&&!pendingFocus) {
            zoom=Math.max(zoom,2.5f);
            offsetX=(mapCenterX-node.x)*scale();
            offsetY=(mapCenterY-node.y)*scale();
            clamp();
        }
        invalidate();
    }

    @Override public boolean onTouchEvent(MotionEvent event) {
        if (event.getActionMasked()==MotionEvent.ACTION_DOWN) getParent().requestDisallowInterceptTouchEvent(true);
        pinch.onTouchEvent(event);
        pan.onTouchEvent(event);
        if (event.getActionMasked()==MotionEvent.ACTION_UP||event.getActionMasked()==MotionEvent.ACTION_CANCEL)
            getParent().requestDisallowInterceptTouchEvent(false);
        return true;
    }

    @Override public boolean performClick() {return super.performClick();}

    @Override protected void onSizeChanged(int w,int h,int oldW,int oldH) {
        if (pendingFocus&&selected!=null&&w>0&&h>0) select(selected,true);
        else clamp();
    }

    private float dp(float value) {return value*getResources().getDisplayMetrics().density;}

    private float scale() {
        return Math.max(0.01f,Math.min((getWidth()-dp(12))/data.width,(getHeight()-dp(12))/data.height))*zoom;
    }
    private float screenX(float x) {return getWidth()/2f+offsetX+(x-mapCenterX)*scale();}
    private float screenY(float y) {return getHeight()/2f+offsetY+(y-mapCenterY)*scale();}

    private void clamp() {
        float x=Math.max(0,(data.width*scale()-getWidth())/2+dp(18));
        float y=Math.max(0,(data.height*scale()-getHeight())/2+dp(18));
        offsetX=Math.max(-x,Math.min(x,offsetX));
        offsetY=Math.max(-y,Math.min(y,offsetY));
    }

    @Override protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        paint.setColor(Color.rgb(24,23,20));
        canvas.drawRoundRect(new RectF(0,0,getWidth(),getHeight()),dp(8),dp(8),paint);

        paint.setColor(Color.rgb(87,77,64));
        paint.setStrokeWidth(dp(0.75f));
        for (AtlasData.Edge edge:data.edges)
            canvas.drawLine(screenX(edge.x1),screenY(edge.y1),screenX(edge.x2),screenY(edge.y2),paint);

        for (AtlasData.Node node:data.nodes) {
            float x=screenX(node.x), y=screenY(node.y);
            if(x<-dp(16)||y<-dp(16)||x>getWidth()+dp(16)||y>getHeight()+dp(16)) continue;
            paint.setColor(highlighted.contains(node)?ReaderView.GOLD:color(node));
            canvas.drawCircle(x,y,dp(highlighted.contains(node)?4:(zoom>=2?2.7f:2.05f)),paint);
            if (zoom>=3.4f&&node!=selected) caption(canvas,node.name,x,y-dp(5),10,ReaderView.MUTED);
        }
        if (selected!=null) {
            float x=screenX(selected.x),y=screenY(selected.y);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(dp(1.6f));
            paint.setColor(ReaderView.GOLD);
            canvas.drawCircle(x,y,dp(8),paint);
            paint.setStyle(Paint.Style.FILL);
            canvas.drawCircle(x,y,dp(3.2f),paint);
            caption(canvas,selected.name,x,y-dp(12),12,ReaderView.INK);
        }
    }

    private void caption(Canvas canvas,String text,float x,float y,float size,int color) {
        paint.setTextSize(dp(size));
        paint.setTextAlign(Paint.Align.CENTER);
        float half=paint.measureText(text)/2+dp(2);
        x=Math.max(half,Math.min(x,getWidth()-half));
        y=Math.max(dp(size+1),y);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(dp(2.5f));
        paint.setColor(ReaderView.BG);
        canvas.drawText(text,x,y,paint);
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(color);
        canvas.drawText(text,x,y,paint);
    }

    private int color(AtlasData.Node node) {
        switch(node.type) {
            case "tier1": return Color.rgb(228,223,210);
            case "tier2": return Color.rgb(222,184,102);
            case "tier3": return Color.rgb(218,111,100);
            case "unique": return Color.rgb(194,134,85);
            case "anomaly": return Color.rgb(159,137,208);
            default: return Color.rgb(106,175,182);
        }
    }
}
