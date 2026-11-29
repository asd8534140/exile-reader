package tw.poepocket.reader;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/** TooltipLocator on synthetic screenshots: the boxes stand in for PaddleOcr.detect (ONNX does not run on the JVM here). */
public final class TooltipLocatorCheck {
    static final int W=1200, H=540;

    public static void main(String[] args) {
        // 1. one tooltip (centred lines on a black panel) + left-aligned chat lines on a dark strip + busy scene
        int[] px=scene(7);
        List<int[]> boxes=new ArrayList<>();
        int[] tip=tooltip(px,boxes,600,60,9,false);
        panel(px,10,380,460,520,22);
        int[] chat={300,150,420,220,360};
        for (int i=0;i<chat.length;i++) box(px,boxes,20,390+i*24,20+chat[i],406+i*24,true);
        TooltipLocator.Result one=TooltipLocator.locate(boxes,px,W,H);
        expect(one.crop!=null,"single tooltip found ("+one.reason+")");
        expect(one.crop[0]<=tip[0] && one.crop[1]<=tip[1] && one.crop[2]>=tip[2] && one.crop[3]>=tip[3],"crop covers every tooltip line");
        long area=(long)(one.crop[2]-one.crop[0])*(one.crop[3]-one.crop[1]), tipArea=(long)(tip[2]-tip[0])*(tip[3]-tip[1]);
        expect(area<=tipArea*2.2,"crop is the tooltip, not the screen ("+area+" vs "+tipArea+")");
        expect(one.crop[0]>200,"chat lines are not part of it");

        // 2. Alt compare: hovered item and the equipped one side by side → do not guess
        px=scene(8);boxes.clear();
        tooltip(px,boxes,420,60,8,false);
        tooltip(px,boxes,820,80,7,false);
        TooltipLocator.Result two=TooltipLocator.locate(boxes,px,W,H);
        expect(two.crop==null && two.reason.contains("兩個"),"two tooltips → manual framing ("+two.reason+")");

        // 3. centred text on a light page (a website) → not a tooltip panel
        px=fill(235);boxes.clear();
        for (int i=0;i<8;i++) box(px,boxes,600-120+(i%3)*10,60+i*26,600+120-(i%3)*10,78+i*26,false);
        TooltipLocator.Result light=TooltipLocator.locate(boxes,px,W,H);
        expect(light.crop==null,"light background → manual framing ("+light.reason+")");

        // 4. only three lines
        px=scene(9);boxes.clear();
        tooltip(px,boxes,600,60,1,false);   // header (2 lines) + 1 mod = 3 lines
        expect(TooltipLocator.locate(boxes,px,W,H).crop==null,"three lines are not enough");

        // 5. a mod line the detector cut in two pieces still counts as one centred line
        px=scene(10);boxes.clear();
        int[] split=tooltip(px,boxes,600,60,7,true);
        TooltipLocator.Result cut=TooltipLocator.locate(boxes,px,W,H);
        expect(cut.crop!=null && cut.crop[0]<=split[0] && cut.crop[2]>=split[2],"split line merged ("+cut.reason+")");

        // 6. nothing at all
        expect(TooltipLocator.locate(new ArrayList<>(),scene(11),W,H).crop==null,"no text → manual framing");
        System.out.println("PASS: tooltip locator (single, Alt compare, light page, too few lines, split line, empty)");
    }

    /** Header (2 larger lines) + {@code mods} centred lines on a black panel centred at cx; returns the bounding box of all lines. */
    private static int[] tooltip(int[] px,List<int[]> boxes,int cx,int top,int mods,boolean split) {
        int[] widths={260,200,170,320,240,280,190,300,220,250};
        int rows=2+mods, bottom=top+2*30+mods*24+20;
        int panelHalf=200;
        panel(px,cx-panelHalf,top-30,cx+panelHalf,bottom,12);
        int y=top, minX=Integer.MAX_VALUE, maxX=0;
        for (int i=0;i<rows;i++) {
            boolean header=i<2;
            int h=header?22:16, half=widths[i%widths.length]/2;
            if (split && i==4) {   // two pieces with a gap in the middle
                box(px,boxes,cx-half,y,cx-12,y+h,true);
                box(px,boxes,cx+12,y,cx+half,y+h,true);
            } else box(px,boxes,cx-half,y,cx+half,y+h,true);
            minX=Math.min(minX,cx-half);maxX=Math.max(maxX,cx+half);
            y+=h+(header?8:8);
        }
        return new int[]{minX,top,maxX,y-8};
    }

    private static void box(int[] px,List<int[]> boxes,int x0,int y0,int x1,int y1,boolean brightText) {
        boxes.add(new int[]{x0,y0,x1,y1});
        for (int y=y0;y<y1;y++) for (int x=x0;x<x1;x++) if ((x+y)%3==0) px[y*W+x]=brightText?gray(225):gray(30);
    }

    private static void panel(int[] px,int x0,int y0,int x1,int y1,int lum) {
        for (int y=Math.max(0,y0);y<Math.min(H,y1);y++) for (int x=Math.max(0,x0);x<Math.min(W,x1);x++) px[y*W+x]=gray(lum);
    }

    private static int[] scene(long seed) {
        Random r=new Random(seed);
        int[] px=new int[W*H];
        for (int i=0;i<px.length;i++) {int v=60+r.nextInt(140);px[i]=0xFF000000|(v<<16)|((v*9/10)<<8)|(v*7/10);}
        return px;
    }

    private static int[] fill(int lum) {int[] px=new int[W*H];java.util.Arrays.fill(px,gray(lum));return px;}
    private static int gray(int v) {return 0xFF000000|(v<<16)|(v<<8)|v;}
    private static void expect(boolean ok,String what) {if (!ok) throw new AssertionError(what);System.out.println("  ok  "+what);}
}
