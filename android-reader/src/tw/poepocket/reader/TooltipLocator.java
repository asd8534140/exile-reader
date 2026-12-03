package tw.poepocket.reader;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;

/**
 * 截圖查價：在整張乾淨截圖上本機找出「唯一可信」的物品說明框，只把那塊裁下來送付費 AI（GPT #7246914655 Q3／#7241482304：
 * 預設不傳全屏）。純計算、JVM 可測；文字框由 PaddleOcr.detect 提供（{x0,y0,x1,y1}，截圖座標）。
 *
 * 說明框的特徵：好幾行文字上下相連、每行都置中對齊同一條中線、背景幾乎全黑。聊天、HUD、倉庫分頁名稱不會同時滿足。
 * 判斷保守：少於 4 行、背景不夠暗、或有第二個差不多大的候選（按 Alt 比較時的「已裝備」框）就不猜，回 null 讓玩家框選。
 */
final class TooltipLocator {
    static final class Result {
        /** Crop in screenshot pixels {left, top, right, bottom}, or null when no single trustworthy tooltip was found. */
        final int[] crop;
        final int lines;
        final String reason;
        Result(int[] crop,int lines,String reason) {this.crop=crop;this.lines=lines;this.reason=reason;}
    }

    static final int MIN_LINES=4;

    private TooltipLocator() {}

    private static final class Line {
        int x0,y0,x1,y1;
        Line(int[] b) {x0=b[0];y0=b[1];x1=b[2];y1=b[3];}
        int h() {return y1-y0;}
        float cx() {return (x0+x1)/2f;}
    }

    private static final class Cluster {
        final List<Line> lines=new ArrayList<>();
        float cx;
        int x0=Integer.MAX_VALUE,y0=Integer.MAX_VALUE,x1,y1;
        float dark;
        void add(Line l) {
            lines.add(l);
            x0=Math.min(x0,l.x0);y0=Math.min(y0,l.y0);x1=Math.max(x1,l.x1);y1=Math.max(y1,l.y1);
            float[] centres=new float[lines.size()];
            for (int i=0;i<centres.length;i++) centres[i]=lines.get(i).cx();
            Arrays.sort(centres);
            cx=centres[centres.length/2];
        }
        int medianHeight() {
            int[] hs=new int[lines.size()];
            for (int i=0;i<hs.length;i++) hs[i]=lines.get(i).h();
            Arrays.sort(hs);
            return Math.max(1,hs[hs.length/2]);
        }
        Line last() {return lines.get(lines.size()-1);}
    }

    /** @param pixels ARGB, row-major; @param boxes text boxes {x0,y0,x1,y1} in the same pixel space */
    static Result locate(List<int[]> boxes,int[] pixels,int width,int height) {
        if (width<32 || height<32 || boxes==null || boxes.isEmpty()) return new Result(null,0,"畫面上沒有找到文字");
        // 1. text boxes of a plausible text-line size, pieces on the same row merged into one line
        List<Line> raw=new ArrayList<>();
        for (int[] b:boxes) {
            int h=b[3]-b[1], w=b[2]-b[0];
            if (h<Math.max(4,height*0.006f) || h>height*0.07f || w<h) continue;
            raw.add(new Line(b));
        }
        raw.sort(Comparator.comparingInt((Line l)->l.y0).thenComparingInt(l->l.x0));
        List<Line> lines=new ArrayList<>();
        for (Line l:raw) {
            Line joined=null;
            for (Line m:lines) {
                int overlap=Math.min(m.y1,l.y1)-Math.max(m.y0,l.y0);
                int gap=Math.max(m.x0,l.x0)-Math.min(m.x1,l.x1);
                if (overlap>0.5f*Math.min(m.h(),l.h()) && gap<1.5f*Math.max(m.h(),l.h())) {joined=m;break;}
            }
            if (joined==null) lines.add(l);
            else {joined.x0=Math.min(joined.x0,l.x0);joined.x1=Math.max(joined.x1,l.x1);joined.y0=Math.min(joined.y0,l.y0);joined.y1=Math.max(joined.y1,l.y1);}
        }
        lines.sort(Comparator.comparingInt(l->l.y0));
        // 2. stack centred lines: same centre (a few px), next line starts soon below the previous one
        List<Cluster> clusters=new ArrayList<>();
        for (Line l:lines) {
            Cluster best=null;
            float bestShift=Float.MAX_VALUE;
            for (Cluster c:clusters) {
                int mh=c.medianHeight();
                float tolerance=Math.max(width*0.012f,0.6f*mh);
                float shift=Math.abs(l.cx()-c.cx);
                int gap=l.y0-c.last().y1;
                if (shift<=tolerance && gap>=-mh/2 && gap<=2.6f*mh && shift<bestShift) {best=c;bestShift=shift;}
            }
            if (best==null) {best=new Cluster();clusters.add(best);}
            best.add(l);
        }
        // 3. a tooltip sits on an almost black panel
        List<Cluster> candidates=new ArrayList<>();
        for (Cluster c:clusters) {
            if (c.lines.size()<MIN_LINES) continue;
            c.dark=darkness(c,pixels,width,height);
            if (c.dark>=0.70f) candidates.add(c);
        }
        if (candidates.isEmpty()) {
            int most=0;
            for (Cluster c:clusters) most=Math.max(most,c.lines.size());
            return new Result(null,most,most<MIN_LINES?"看不到一疊置中的說明文字":"文字背後不像說明框的黑底");
        }
        candidates.sort(Collections.reverseOrder(Comparator.comparingInt((Cluster c)->c.lines.size())));
        Cluster top=candidates.get(0);
        if (candidates.size()>1 && candidates.get(1).lines.size()>=0.6f*top.lines.size())
            return new Result(null,top.lines.size(),"畫面上有兩個以上的說明框（例如按 Alt 比較）");
        // 4. crop: the lines plus the header frame above and a margin around
        int mh=top.medianHeight();
        int left=Math.max(0,Math.round(top.x0-1.4f*mh)), right=Math.min(width,Math.round(top.x1+1.4f*mh));
        int topY=Math.max(0,Math.round(top.y0-2.4f*mh)), bottom=Math.min(height,Math.round(top.y1+1.4f*mh));
        if ((long)(right-left)*(bottom-topY)*10L>=(long)width*height*9L) return new Result(null,top.lines.size(),"找到的範圍幾乎是整張畫面");
        return new Result(new int[]{left,topY,right,bottom},top.lines.size(),"");
    }

    /** Share of very dark pixels in the cluster's box, outside the text boxes (the panel behind the text). */
    private static float darkness(Cluster c,int[] pixels,int width,int height) {
        int dark=0,total=0;
        int step=Math.max(1,c.medianHeight()/4);
        int y0=Math.max(0,c.y0),y1=Math.min(height,c.y1),x0=Math.max(0,c.x0),x1=Math.min(width,c.x1);
        for (int y=y0;y<y1;y+=step) for (int x=x0;x<x1;x+=step) {
            boolean text=false;
            for (Line l:c.lines) if (x>=l.x0 && x<l.x1 && y>=l.y0 && y<l.y1) {text=true;break;}
            if (text) continue;
            int p=pixels[y*width+x];
            int lum=(299*((p>>16)&255)+587*((p>>8)&255)+114*(p&255))/1000;
            total++;
            if (lum<50) dark++;
        }
        // lines that touch each other leave few gaps: then judge the line boxes' own darkest parts
        if (total<12) {
            for (Line l:c.lines) for (int x=Math.max(0,l.x0);x<Math.min(width,l.x1);x+=step) {
                int y=Math.min(height-1,Math.max(0,l.y0+1));
                int p=pixels[y*width+x];
                int lum=(299*((p>>16)&255)+587*((p>>8)&255)+114*(p&255))/1000;
                total++;
                if (lum<50) dark++;
            }
        }
        return total==0?0:dark/(float)total;
    }
}
