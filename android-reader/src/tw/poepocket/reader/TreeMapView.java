package tw.poepocket.reader;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.view.MotionEvent;
import android.view.ScaleGestureDetector;
import android.view.View;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.function.IntConsumer;

/**
 * 簡化天賦樹：用 PoB TreeData 的節點座標（assets/itemdb/tree-geometry.tsv.gz，tools/build_tree_geometry.py）
 * 畫整棵樹，已點的節點與連線亮起；可拖曳、雙指縮放，點一下節點回報 id（名稱由 PassiveTable 提供）。
 */
final class TreeMapView extends View {
    /** Node positions; shared (loaded once). */
    static final class Geometry {
        final int[] ids; final float[] x, y; final char[] type; final int[][] links;
        /** Group id (−1 unknown), orbit and group centre: same group and orbit = PoB draws the link as an arc around the centre. */
        final int[] group, orbit; final float[] gx, gy;
        final Map<Integer,Integer> index=new HashMap<>();
        float minX=Float.MAX_VALUE, maxX=-Float.MAX_VALUE, minY=Float.MAX_VALUE, maxY=-Float.MAX_VALUE;

        private Geometry(java.util.List<String[]> rows) {
            int n=rows.size();
            ids=new int[n];x=new float[n];y=new float[n];type=new char[n];links=new int[n][];
            group=new int[n];orbit=new int[n];gx=new float[n];gy=new float[n];
            for (int i=0;i<n;i++) {
                String[] c=rows.get(i);
                ids[i]=Integer.parseInt(c[0]);
                x[i]=Float.parseFloat(c[1]);y[i]=Float.parseFloat(c[2]);
                type[i]=c[3].charAt(0);
                group[i]=-1;
                if (c.length>=9) {
                    try {group[i]=Integer.parseInt(c[5]);orbit[i]=Integer.parseInt(c[6]);gx[i]=Float.parseFloat(c[7]);gy[i]=Float.parseFloat(c[8]);}
                    catch (NumberFormatException old) {group[i]=-1;}
                }
                index.put(ids[i],i);
                minX=Math.min(minX,x[i]);maxX=Math.max(maxX,x[i]);minY=Math.min(minY,y[i]);maxY=Math.max(maxY,y[i]);
            }
            for (int i=0;i<n;i++) {
                String[] c=rows.get(i);
                if (c.length<5 || c[4].isEmpty()) {links[i]=new int[0];continue;}
                String[] parts=c[4].split(",");
                int[] out=new int[parts.length];int k=0;
                for (String p:parts) {
                    try {Integer j=index.get(Integer.parseInt(p.trim())); if (j!=null) out[k++]=j;} catch (NumberFormatException ignored) {}
                }
                links[i]=java.util.Arrays.copyOf(out,k);
            }
        }

        static Geometry load(InputStream gz) throws IOException {
            java.util.List<String[]> rows=new java.util.ArrayList<>();
            try (BufferedReader in=new BufferedReader(new InputStreamReader(AssetStreams.text(gz),StandardCharsets.UTF_8))) {
                for (String line;(line=in.readLine())!=null;) {
                    if (line.startsWith("#")) continue;
                    String[] c=line.split("\t",-1);
                    if (c.length>=4) rows.add(c);
                }
            }
            return new Geometry(rows);
        }
    }

    private static Geometry shared;
    static synchronized Geometry geometry(Context context) throws IOException {
        if (shared==null) shared=Geometry.load(AssetStreams.open(context.getAssets(),"itemdb/tree-geometry.tsv.gz"));
        return shared;
    }

    private final Geometry geo;
    private final boolean[] on;
    private final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG);
    private float scale=1f, tx, ty;
    private boolean fitted;
    private final ScaleGestureDetector scaler;
    private float lastX, lastY, downX, downY;
    private boolean moved;
    private int selected=-1;
    private IntConsumer onPick;

    private final boolean[] jewelled;
    /** Jewel radius rings to draw: {centre node index, inner, outer} in tree units (JewelRadius). */
    private final java.util.List<float[]> rings=new java.util.ArrayList<>();
    private final android.graphics.RectF oval=new android.graphics.RectF();

    TreeMapView(Context context,Geometry geo,Set<Integer> allocated,Set<Integer> jewelNodes) {this(context,geo,allocated,jewelNodes,null);}

    /** {@code radii}: centre node id → {inner, outer} (the socket, or Impossible Escape's keystone). */
    TreeMapView(Context context,Geometry geo,Set<Integer> allocated,Set<Integer> jewelNodes,Map<Integer,int[]> radii) {
        super(context);
        this.geo=geo;
        if (radii!=null) for (Map.Entry<Integer,int[]> r:radii.entrySet()) {
            Integer i=geo.index.get(r.getKey());
            if (i!=null) rings.add(new float[]{i,r.getValue()[0],r.getValue()[1]});
        }
        on=new boolean[geo.ids.length];
        jewelled=new boolean[geo.ids.length];
        for (int id:jewelNodes) {Integer i=geo.index.get(id); if (i!=null) jewelled[i]=true;}
        for (int id:allocated) {Integer i=geo.index.get(id); if (i!=null) on[i]=true;}
        scaler=new ScaleGestureDetector(context,new ScaleGestureDetector.SimpleOnScaleGestureListener() {
            @Override public boolean onScale(ScaleGestureDetector d) {
                float f=d.getScaleFactor();
                float next=Math.max(fit()*0.8f,Math.min(fit()*14f,scale*f));
                f=next/scale;
                tx=d.getFocusX()-(d.getFocusX()-tx)*f;
                ty=d.getFocusY()-(d.getFocusY()-ty)*f;
                scale=next;
                invalidate();
                return true;
            }
        });
    }

    void onPick(IntConsumer pick) {onPick=pick;}

    int allocatedCount() {int n=0; for (boolean b:on) if (b) n++; return n;}

    private float fit() {
        float w=geo.maxX-geo.minX, h=geo.maxY-geo.minY;
        return Math.min(getWidth()/w,getHeight()/h);
    }

    /** Zoom to the allocated nodes the first time we are laid out. */
    private void fitToBuild() {
        float x0=Float.MAX_VALUE,x1=-Float.MAX_VALUE,y0=Float.MAX_VALUE,y1=-Float.MAX_VALUE;
        int n=0;
        for (int i=0;i<on.length;i++) if (on[i]) {
            x0=Math.min(x0,geo.x[i]);x1=Math.max(x1,geo.x[i]);y0=Math.min(y0,geo.y[i]);y1=Math.max(y1,geo.y[i]);n++;
        }
        if (n<2) {x0=geo.minX;x1=geo.maxX;y0=geo.minY;y1=geo.maxY;}
        float pad=400;
        x0-=pad;x1+=pad;y0-=pad;y1+=pad;
        scale=Math.min(getWidth()/(x1-x0),getHeight()/(y1-y0));
        tx=getWidth()/2f-scale*(x0+x1)/2f;
        ty=getHeight()/2f-scale*(y0+y1)/2f;
        fitted=true;
    }

    private int fixedHeight;

    /** 高度：0＝和寬度一樣的正方形；其他＝指定高度（橫屏、放大時用，讓整張圖塞得進浮窗）。 */
    void setFixedHeight(int height) {
        if (height==fixedHeight) return;
        fixedHeight=height;
        requestLayout();
    }

    @Override protected void onMeasure(int w,int h) {
        int width=MeasureSpec.getSize(w);
        setMeasuredDimension(width,fixedHeight>0?fixedHeight:width);
    }

    @Override protected void onSizeChanged(int w,int h,int ow,int oh) {fitted=false;}

    @Override protected void onDraw(Canvas canvas) {
        if (!fitted) fitToBuild();
        canvas.drawColor(0xFF0B1020);
        paint.setStyle(Paint.Style.STROKE);
        // links (Work 配色): the whole tree pale gray, taken links cyan
        paint.setStrokeWidth(Math.max(1f,scale*14f));
        for (int pass=0;pass<2;pass++) {
            paint.setColor(pass==0?0x669AA3B5:0xFF92DCD2);
            for (int i=0;i<geo.ids.length;i++) for (int j:geo.links[i]) {
                if ((on[i] && on[j])!=(pass==1)) continue;
                if (geo.group[i]>=0 && geo.group[i]==geo.group[j] && geo.orbit[i]==geo.orbit[j] && geo.orbit[i]>0) {
                    // PoB PassiveTree.lua BuildConnector: same group and orbit → the short arc of that orbit
                    float cx=geo.gx[i]*scale+tx, cy=geo.gy[i]*scale+ty;
                    double r=Math.hypot(geo.x[i]-geo.gx[i],geo.y[i]-geo.gy[i])*scale;
                    double a=Math.toDegrees(Math.atan2(geo.y[i]-geo.gy[i],geo.x[i]-geo.gx[i]));
                    double b=Math.toDegrees(Math.atan2(geo.y[j]-geo.gy[j],geo.x[j]-geo.gx[j]));
                    double sweep=((b-a)%360+540)%360-180;
                    oval.set((float)(cx-r),(float)(cy-r),(float)(cx+r),(float)(cy+r));
                    canvas.drawArc(oval,(float)a,(float)sweep,false,paint);
                } else canvas.drawLine(geo.x[i]*scale+tx,geo.y[i]*scale+ty,geo.x[j]*scale+tx,geo.y[j]*scale+ty,paint);
            }
        }
        // jewel radius (PoB tree units, same matrix as the nodes); normal jewels have none
        paint.setStrokeWidth(Math.max(1.5f,scale*10f));
        for (float[] ring:rings) {
            int c=(int)ring[0];
            float cx=geo.x[c]*scale+tx, cy=geo.y[c]*scale+ty;
            paint.setColor(0x55E9C779);
            paint.setStyle(Paint.Style.FILL);
            if (ring[1]<=0) canvas.drawCircle(cx,cy,ring[2]*scale,paint);
            paint.setStyle(Paint.Style.STROKE);
            paint.setColor(0xCCE9C779);
            canvas.drawCircle(cx,cy,ring[2]*scale,paint);
            if (ring[1]>0) canvas.drawCircle(cx,cy,ring[1]*scale,paint);
        }
        paint.setStyle(Paint.Style.FILL);
        for (int i=0;i<geo.ids.length;i++) {
            char t=geo.type[i];
            if (t=='M' && !on[i] || t=='J' && !on[i]) continue;   // a mastery shows once a effect is chosen (allocated)
            float r=(t=='K'?60f:t=='N'?38f:t=='J'?34f:t=='M'?30f:18f)*scale;
            r=Math.max(on[i]?2.2f:1.2f,r);
            // Work 配色（#7241484951）: untaken pale gray (notables / keystones a little brighter), taken cyan #92DCD2 (keystones / notables lighter)
            paint.setColor(on[i]?(t=='K'?0xFFD8F6F1:t=='N'?0xFFB5EAE3:t=='M'?0xFF6FBFB5:0xFF92DCD2):(t=='K'||t=='N'?0xFF8D96A8:0xFF5D6577));
            canvas.drawCircle(geo.x[i]*scale+tx,geo.y[i]*scale+ty,r,paint);
        }
        paint.setStyle(Paint.Style.STROKE);paint.setStrokeWidth(3f);paint.setColor(0xFF92DCD2);   // sockets with a jewel
        for (int i=0;i<jewelled.length;i++) if (jewelled[i]) canvas.drawCircle(geo.x[i]*scale+tx,geo.y[i]*scale+ty,Math.max(9f,50f*scale),paint);
        if (selected>=0) {   // the picked node (a picked jewel: 選中珠寶金圈): selection gold #E9C779
            paint.setStyle(Paint.Style.STROKE);paint.setStrokeWidth(3f);paint.setColor(0xFFE9C779);
            canvas.drawCircle(geo.x[selected]*scale+tx,geo.y[selected]*scale+ty,Math.max(12f,45f*scale),paint);
        }
    }

    @Override public boolean onTouchEvent(MotionEvent e) {
        scaler.onTouchEvent(e);
        if (scaler.isInProgress()) {moved=true;return true;}
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                getParent().requestDisallowInterceptTouchEvent(true);
                lastX=downX=e.getX();lastY=downY=e.getY();moved=false;return true;
            case MotionEvent.ACTION_MOVE:
                if (e.getPointerCount()==1) {
                    if (Math.abs(e.getX()-downX)+Math.abs(e.getY()-downY)>12) moved=true;
                    tx+=e.getX()-lastX;ty+=e.getY()-lastY;invalidate();
                }
                lastX=e.getX();lastY=e.getY();return true;
            case MotionEvent.ACTION_UP:
                getParent().requestDisallowInterceptTouchEvent(false);
                if (!moved) pick(e.getX(),e.getY());
                return true;
            case MotionEvent.ACTION_CANCEL:
                getParent().requestDisallowInterceptTouchEvent(false);return true;
            case MotionEvent.ACTION_POINTER_UP:
                lastX=e.getX(e.getActionIndex()==0?1:0);lastY=e.getY(e.getActionIndex()==0?1:0);return true;
            default: return true;
        }
    }

    /** Nearest named (notable／keystone) or allocated node within a finger's reach. */
    private void pick(float px,float py) {
        float best=dpToPx(26);best*=best;int hit=-1;
        for (int i=0;i<geo.ids.length;i++) {
            char t=geo.type[i];
            if (t=='M' && !on[i]) continue;   // a chosen mastery can be tapped (its effect is listed under the tree)
            if (!on[i] && t=='s') continue;
            float dx=geo.x[i]*scale+tx-px,dy=geo.y[i]*scale+ty-py,d=dx*dx+dy*dy;
            if (d<best) {best=d;hit=i;}
        }
        selected=hit;
        invalidate();
        if (hit>=0 && onPick!=null) onPick.accept(geo.ids[hit]);
    }

    private float dpToPx(float dp) {return dp*getResources().getDisplayMetrics().density;}
}
