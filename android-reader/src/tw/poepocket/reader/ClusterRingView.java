package tw.poepocket.reader;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.view.View;

/** Small ring diagram of a cluster jewel: entrance at the top, cost number on every node. */
final class ClusterRingView extends View {
    private final ClusterLayout layout;
    private final ClusterEnchants table;
    private final Paint line=new Paint(Paint.ANTI_ALIAS_FLAG), fill=new Paint(Paint.ANTI_ALIAS_FLAG), text=new Paint(Paint.ANTI_ALIAS_FLAG);
    private final float density;

    ClusterRingView(Context context,ClusterLayout layout,ClusterEnchants table) {
        super(context);
        this.layout=layout;this.table=table;
        density=context.getResources().getDisplayMetrics().density;
        line.setStyle(Paint.Style.STROKE);
        line.setStrokeWidth(2*density);
        line.setColor(ReaderView.LINE);
        text.setTextAlign(Paint.Align.CENTER);
        setContentDescription("星團天賦排列圖");
    }

    @Override protected void onDraw(Canvas canvas) {
        int n=layout.ring.size();
        if (n==0) return;
        float cx=getWidth()/2f, cy=getHeight()/2f+4*density;
        float radius=Math.min(getWidth()*0.30f,getHeight()/2f-26*density);
        float[] xs=new float[n], ys=new float[n];
        for (int p=0;p<n;p++) {
            // Template index sets the angle, so gaps (missing indices) show as on the real tree.
            int total=layout.size.equals("Small")?6:12;
            double angle=-Math.PI/2+2*Math.PI*layout.ring.get(p).index/total;
            xs[p]=cx+(float)(radius*Math.cos(angle));
            ys[p]=cy+(float)(radius*Math.sin(angle));
        }
        for (int p=0;p+1<n;p++) canvas.drawLine(xs[p],ys[p],xs[p+1],ys[p+1],line);
        if (layout.closed && n>2) canvas.drawLine(xs[n-1],ys[n-1],xs[0],ys[0],line);
        // entrance link from the parent socket
        canvas.drawLine(xs[0],ys[0]-16*density,xs[0],ys[0],line);
        text.setColor(ReaderView.MUTED);
        text.setTextSize(10*density);
        canvas.drawText("入口",xs[0],ys[0]-19*density,text);
        for (int p=0;p<n;p++) {
            ClusterLayout.Node node=layout.ring.get(p);
            float r;
            switch (node.kind) {
                case NOTABLE: fill.setColor(ReaderView.GOLD);r=11*density;break;
                case SOCKET: fill.setColor(Color.rgb(98,160,214));r=10*density;break;
                default: fill.setColor(Color.rgb(120,104,86));r=7*density;
            }
            canvas.drawCircle(xs[p],ys[p],r,fill);
            text.setColor(node.kind==ClusterLayout.Kind.SMALL?ReaderView.INK:ReaderView.BG);
            text.setTextSize((node.kind==ClusterLayout.Kind.SMALL?9:11)*density);
            canvas.drawText(Integer.toString(node.cost),xs[p],ys[p]+text.getTextSize()*0.36f,text);
            if (node.kind!=ClusterLayout.Kind.SMALL) {
                String label=node.kind==ClusterLayout.Kind.SOCKET?"珠寶洞":name(node.notable);
                text.setColor(node.kind==ClusterLayout.Kind.SOCKET?Color.rgb(150,196,236):ReaderView.GOLD);
                text.setTextSize(11*density);
                float dx=xs[p]-cx, dy=ys[p]-cy, len=(float)Math.hypot(dx,dy);
                float lx=xs[p]+dx/len*30*density, ly=ys[p]+dy/len*22*density+4*density;
                canvas.drawText(label,lx,ly,text);
            }
        }
    }

    private String name(ClusterEnchants.Notable n) {
        String passive=table.passiveName(n);
        return passive==null?n.zh:passive;
    }
}
