package tw.poepocket.reader;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.view.View;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** Paints non-interactive labels at the captured coordinates. The host window controls touch-through. */
final class StashGridOverlay extends View {
    private final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF badge=new RectF();
    private List<StashGridPrices.Valuation> cells=Collections.emptyList();
    private RectF viewport=new RectF();
    private int captureWidth,captureHeight;
    private boolean units;
    private double highlight;

    StashGridOverlay(Context context) {
        super(context);
        setClickable(false);
        setFocusable(false);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
    }

    /** viewport is the on-screen position of the scan crop, in this view's coordinate system. */
    void present(List<StashGridPrices.Valuation> cells,int width,int height,RectF viewport,boolean units,double highlightChaos) {
        this.cells=new ArrayList<>(cells);
        this.captureWidth=width;
        this.captureHeight=height;
        this.viewport=new RectF(viewport);
        this.units=units;
        this.highlight=highlightChaos;
        invalidate();
    }

    void clear() {
        cells=Collections.emptyList();
        invalidate();
    }

    @Override protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        if (captureWidth<=0 || captureHeight<=0 || viewport.isEmpty()) return;
        float sx=viewport.width()/captureWidth, sy=viewport.height()/captureHeight;
        canvas.save();
        canvas.clipRect(viewport);
        for (StashGridPrices.Valuation entry : cells) {
            StashGridPrices.Cell cell=entry.cell;
            float x=viewport.left+cell.x*sx, y=viewport.top+(cell.y+cell.h)*sy;
            float width=cell.w*sx, height=cell.h*sy;
            if (width<20 || height<20) continue;
            String text=entry.badge(units);
            if (text.startsWith("?")) text="?";
            float glyph=Math.max(8,Math.min(18,height*0.27f));
            paint.setTextSize(glyph);
            if (paint.measureText(text)>width-4) paint.setTextSize(glyph*(width-4)/paint.measureText(text));
            float h=glyph*1.4f;
            badge.set(x,y-h,x+width,y);
            paint.setColor(0xdb121218);
            canvas.drawRoundRect(badge,3,3,paint);
            Double total=entry.subtotal();
            paint.setColor(entry.quote==null || cell.quantity==null?0xffffcca0:
                total!=null && highlight>0 && total>=highlight?0xffffcf62:0xffeeeeee);
            canvas.drawText(text,x+(width-paint.measureText(text))/2,y-4,paint);
        }
        canvas.restore();
    }
}
