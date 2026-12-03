package tw.poepocket.reader;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/** TooltipLocator on synthetic screenshots: the boxes stand in for PaddleOcr.detect (ONNX does not run on the JVM here). */
public final class TooltipLocatorCheck {
    static int W=1200, H=540;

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

        // 7. other screen sizes (GFN stream scaled up / down): the same tooltip is found at each
        for (float scale:new float[]{0.6f,2f}) {
            W=Math.round(1200*scale);H=Math.round(540*scale);
            px=scene(12);boxes.clear();
            int[] scaled=tooltip(px,boxes,W/2,Math.round(60*scale),8,false,scale,WIDTHS_ZH);
            TooltipLocator.Result r=TooltipLocator.locate(boxes,px,W,H);
            expect(r.crop!=null && covers(r.crop,scaled) && inside(r.crop),"scale "+scale+" ("+W+"×"+H+") found ("+r.reason+")");
        }
        W=1200;H=540;

        // 8. English tooltip: longer lines, wider panel
        px=scene(13);boxes.clear();
        int[] en=tooltip(px,boxes,600,50,9,false,1f,WIDTHS_EN);
        TooltipLocator.Result english=TooltipLocator.locate(boxes,px,W,H);
        expect(english.crop!=null && covers(english.crop,en),"English (wider lines) found ("+english.reason+")");

        // 9. currency: one name line + stack size + two description lines = 4 lines → still a tooltip
        px=scene(14);boxes.clear();
        int[] currency=tooltip(px,boxes,600,120,3,false,1f,WIDTHS_ZH,1);
        TooltipLocator.Result few=TooltipLocator.locate(boxes,px,W,H);
        expect(few.crop!=null && covers(few.crop,currency),"currency with 4 lines found ("+few.reason+")");
        // … and with only 3 lines it falls back to framing, without claiming there is no item
        px=scene(15);boxes.clear();
        tooltip(px,boxes,600,120,2,false,1f,WIDTHS_ZH,1);
        TooltipLocator.Result three=TooltipLocator.locate(boxes,px,W,H);
        expect(three.crop==null && !three.reason.contains("沒有物品"),"3 lines → framing, not \"no item\" ("+three.reason+")");

        // 10. bright scene (snow, a lit town) behind a dark tooltip panel
        px=fill(215);boxes.clear();
        int[] bright=tooltip(px,boxes,700,70,8,false,1f,WIDTHS_ZH);
        TooltipLocator.Result lit=TooltipLocator.locate(boxes,px,W,H);
        expect(lit.crop!=null && covers(lit.crop,bright),"dark tooltip on a bright scene found ("+lit.reason+")");

        // 11. a tooltip near the right edge: the crop stays inside the screen
        px=scene(16);boxes.clear();
        int[] edge=tooltip(px,boxes,W-205,40,8,false,1f,WIDTHS_ZH);
        TooltipLocator.Result side=TooltipLocator.locate(boxes,px,W,H);
        expect(side.crop!=null && covers(side.crop,edge) && inside(side.crop),"tooltip at the edge, crop inside the screen ("+side.reason+")");
        // a stream cut off at the edge (lines cut by the frame): either a crop inside the screen or framing, never a crash
        px=scene(17);boxes.clear();
        tooltip(px,boxes,W-60,40,8,false,1f,WIDTHS_ZH);
        List<int[]> clipped=new ArrayList<>();
        for (int[] b:boxes) if (b[0]<W) clipped.add(new int[]{b[0],b[1],Math.min(W,b[2]),b[3]});
        TooltipLocator.Result truncated=TooltipLocator.locate(clipped,px,W,H);
        expect(truncated.crop==null || inside(truncated.crop),"tooltip cut by the screen edge → safe ("+(truncated.crop==null?truncated.reason:"crop inside")+")");

        // 12. no item: HUD numbers, chat and skill labels scattered, nothing stacked and centred
        px=scene(18);boxes.clear();
        Random r=new Random(5);
        for (int i=0;i<30;i++) {int x=r.nextInt(W-200), y=r.nextInt(H-30); box(px,boxes,x,y,x+40+r.nextInt(150),y+14+r.nextInt(6),true);}
        expect(TooltipLocator.locate(boxes,px,W,H).crop==null,"scattered HUD text, no item → framing");
        System.out.println("PASS: tooltip locator (single, Alt compare, light page, too few lines, split line, empty, scale, English, currency, bright scene, edge, no item)");
    }

    static final int[] WIDTHS_ZH={260,200,170,320,240,280,190,300,220,250}, WIDTHS_EN={340,260,300,380,350,330,290,370,310,360};

    private static boolean covers(int[] crop,int[] lines) {return crop[0]<=lines[0] && crop[1]<=lines[1] && crop[2]>=lines[2] && crop[3]>=lines[3];}
    private static boolean inside(int[] crop) {return crop[0]>=0 && crop[1]>=0 && crop[2]<=W && crop[3]<=H && crop[0]<crop[2] && crop[1]<crop[3];}

    private static int[] tooltip(int[] px,List<int[]> boxes,int cx,int top,int mods,boolean split) {return tooltip(px,boxes,cx,top,mods,split,1f,WIDTHS_ZH);}
    private static int[] tooltip(int[] px,List<int[]> boxes,int cx,int top,int mods,boolean split,float scale,int[] widths) {
        return tooltip(px,boxes,cx,top,mods,split,scale,widths,2);
    }

    /** {@code headers} larger lines + {@code mods} centred lines on a black panel centred at cx; returns the bounding box of all lines. */
    private static int[] tooltip(int[] px,List<int[]> boxes,int cx,int top,int mods,boolean split,float scale,int[] widths,int headers) {
        int rows=headers+mods, gap=Math.round(8*scale);
        int bottom=top+Math.round((headers*30+mods*24+20)*scale);
        int panelHalf=0;
        for (int i=0;i<rows;i++) panelHalf=Math.max(panelHalf,Math.round(widths[i%widths.length]*scale/2)+Math.round(20*scale));
        panel(px,cx-panelHalf,top-Math.round(30*scale),cx+panelHalf,bottom,12);
        int y=top, minX=Integer.MAX_VALUE, maxX=0;
        for (int i=0;i<rows;i++) {
            boolean header=i<headers;
            int h=Math.round((header?22:16)*scale), half=Math.round(widths[i%widths.length]*scale/2);
            if (split && i==4) {   // two pieces with a gap in the middle
                box(px,boxes,cx-half,y,cx-12,y+h,true);
                box(px,boxes,cx+12,y,cx+half,y+h,true);
            } else box(px,boxes,cx-half,y,cx+half,y+h,true);
            minX=Math.min(minX,cx-half);maxX=Math.max(maxX,cx+half);
            y+=h+gap;
        }
        return new int[]{minX,top,maxX,y-gap};
    }

    private static void box(int[] px,List<int[]> boxes,int x0,int y0,int x1,int y1,boolean brightText) {
        boxes.add(new int[]{x0,y0,x1,y1});
        for (int y=Math.max(0,y0);y<Math.min(H,y1);y++) for (int x=Math.max(0,x0);x<Math.min(W,x1);x++) if ((x+y)%3==0) px[y*W+x]=brightText?gray(225):gray(30);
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
