package tw.poepocket.reader;

/**
 * 桌寵圈圈選單的排列（純計算，JVM 可測）。圈圈貼著角色排成一段弧；預設在頭上展開（離開鍵在腳下）。
 * 角色靠螢幕邊或角落時，不挪動角色（舊版會把角色往內推），改成弧朝畫面內側展開、必要時收窄弧度、拉大半徑，
 * 直到每顆按鈕與離開鍵都在可用範圍內。視窗只包住角色＋按鈕＋離開鍵，再限制在可用範圍內。
 * 所有座標是螢幕 px；結果的按鈕／離開鍵座標相對於視窗左上角。
 */
final class PetRingLayout {
    final int windowX, windowY, windowW, windowH;
    /** Pet centre relative to the window. */
    final int petX, petY;
    final double rx, ry;
    /** Arc centre direction (deg, 0 = right, -90 = up) and spread (deg). */
    final int direction, spread;
    /** Button centres relative to the window. */
    final int[][] buttons;
    /** 離開 pill: centre x and top y, relative to the window. */
    final int exitX, exitY;
    /** False when even the narrowest arc could not fit (buttons may be clipped by the window). */
    final boolean fits;

    private PetRingLayout(int wx,int wy,int ww,int wh,int px,int py,double rx,double ry,int direction,int spread,int[][] buttons,int exitX,int exitY,boolean fits) {
        windowX=wx;windowY=wy;windowW=ww;windowH=wh;petX=px;petY=py;this.rx=rx;this.ry=ry;
        this.direction=direction;this.spread=spread;this.buttons=buttons;this.exitX=exitX;this.exitY=exitY;this.fits=fits;
    }

    /** Preferred arc directions: up first, then leaning left/right, sideways, and down last. */
    private static final int[] DIRECTIONS={-90,-68,-112,-45,-135,-22,-158,0,180,22,158,45,135,68,112,90};
    private static final int[] SPREADS={220,180,150,120,100,90};   // 90°: the pet in a corner only has a quarter circle

    /**
     * @param cx,cy  centre of the visible character (screen px)
     * @param hw,hh  half width / height of the visible character
     * @param btn    button diameter; gap between character and buttons; margin kept from the usable edge
     * @param exitW,exitH  離開 pill size
     * @param left,top,right,bottom  usable screen area
     */
    static PetRingLayout compute(int cx,int cy,int hw,int hh,int btn,int gap,int margin,int exitW,int exitH,int count,
                                 int left,int top,int right,int bottom) {
        double baseRx=hw+btn/2.0+gap, baseRy=hh+btn/2.0+gap;
        for (int spread:SPREADS) {
            for (int dir:DIRECTIONS) {
                double[] r=radii(baseRx,baseRy,dir,spread,count,btn+Math.max(2,btn/12));
                int[][] b=buttons(cx,cy,r[0],r[1],dir,spread,count);
                if (!inside(b,btn/2+margin/2,left,top,right,bottom)) continue;
                int[] exit=exit(cx,cy,hw,hh,dir,exitW,exitH,gap,b,btn,left,top,right,bottom);
                if (exit!=null) return place(cx,cy,hw,hh,r[0],r[1],dir,spread,b,exit,btn,exitW,exitH,margin,left,top,right,bottom,true);
            }
        }
        // nothing fits (tiny screen): narrowest arc toward the screen centre; the window is clamped, a button may be cut
        int dir=(int)Math.round(Math.toDegrees(Math.atan2((top+bottom)/2.0-cy,(left+right)/2.0-cx)));
        int spread=SPREADS[SPREADS.length-1];
        double[] r=radii(baseRx,baseRy,dir,spread,count,btn+Math.max(2,btn/12));
        int[][] b=buttons(cx,cy,r[0],r[1],dir,spread,count);
        int[] exit=exit(cx,cy,hw,hh,dir,exitW,exitH,gap,b,btn,left,top,right,bottom);
        if (exit==null) exit=new int[]{cx,cy+hh+gap};
        return place(cx,cy,hw,hh,r[0],r[1],dir,spread,b,exit,btn,exitW,exitH,margin,left,top,right,bottom,false);
    }

    /** Grow the ellipse until neighbouring buttons on the arc are at least {@code chord} apart. */
    private static double[] radii(double rx,double ry,int dir,int spread,int count,int chord) {
        double step=count>1?spread/(double)(count-1):0;
        for (double k=1;k<3.4;k+=0.04) {
            double min=1e9;
            for (int i=0;i+1<count;i++) {
                double a1=Math.toRadians(dir-spread/2.0+i*step), a2=Math.toRadians(dir-spread/2.0+(i+1)*step);
                min=Math.min(min,Math.hypot(rx*k*(Math.cos(a1)-Math.cos(a2)),ry*k*(Math.sin(a1)-Math.sin(a2))));
            }
            if (min>=chord) return new double[]{rx*k,ry*k};
        }
        return new double[]{rx*3.4,ry*3.4};
    }

    private static int[][] buttons(int cx,int cy,double rx,double ry,int dir,int spread,int count) {
        int[][] out=new int[count][2];
        double step=count>1?spread/(double)(count-1):0;
        for (int i=0;i<count;i++) {
            double a=Math.toRadians(dir-spread/2.0+i*step);
            out[i][0]=(int)Math.round(cx+rx*Math.cos(a));
            out[i][1]=(int)Math.round(cy+ry*Math.sin(a));
        }
        return out;
    }

    /**
     * 離開 hugging the body: first on the side opposite the arc, then under the feet, above the head, right, left —
     * the first spot on screen that no button covers. Returns {centre x, top y}, or null.
     */
    private static int[] exit(int cx,int cy,int hw,int hh,int dir,int exitW,int exitH,int gap,int[][] b,int btn,int left,int top,int right,int bottom) {
        // under the feet / above the head the pill may slide sideways to stay on screen (it is wider than a pet at the edge)
        int ex=Math.max(left+exitW/2,Math.min(right-exitW/2,cx));
        int[] below={ex,cy+hh+gap}, above={ex,cy-hh-gap-exitH}, east={cx+hw+gap+exitW/2,cy-exitH/2}, west={cx-hw-gap-exitW/2,cy-exitH/2};
        double a=Math.toRadians(dir+180), sx=Math.cos(a), sy=Math.sin(a);
        int[] opposite=Math.abs(sy)>=0.5?(sy>0?below:above):(sx>0?east:west);
        for (int[] spot:new int[][]{opposite,below,above,east,west}) {
            if (spot[0]-exitW/2<left || spot[0]+exitW/2>right || spot[1]<top || spot[1]+exitH>bottom) continue;
            boolean clear=true;
            for (int[] c:b) {
                double nx=Math.max(spot[0]-exitW/2.0,Math.min(c[0],spot[0]+exitW/2.0)), ny=Math.max(spot[1],Math.min(c[1],spot[1]+exitH));
                if (Math.hypot(c[0]-nx,c[1]-ny)<btn/2.0+2) {clear=false;break;}
            }
            if (clear) return spot;
        }
        return null;
    }

    private static boolean inside(int[][] centres,int half,int left,int top,int right,int bottom) {
        for (int[] c:centres) if (c[0]-half<left || c[0]+half>right || c[1]-half<top || c[1]+half>bottom) return false;
        return true;
    }

    private static PetRingLayout place(int cx,int cy,int hw,int hh,double rx,double ry,int dir,int spread,int[][] b,int[] exit,
                                       int btn,int exitW,int exitH,int margin,int left,int top,int right,int bottom,boolean fits) {
        int minX=cx-hw, maxX=cx+hw, minY=cy-hh, maxY=cy+hh;
        for (int[] c:b) {minX=Math.min(minX,c[0]-btn/2);maxX=Math.max(maxX,c[0]+btn/2);minY=Math.min(minY,c[1]-btn/2);maxY=Math.max(maxY,c[1]+btn/2);}
        minX=Math.min(minX,exit[0]-exitW/2);maxX=Math.max(maxX,exit[0]+exitW/2);minY=Math.min(minY,exit[1]);maxY=Math.max(maxY,exit[1]+exitH);
        int wx=Math.max(left,minX-margin), wy=Math.max(top,minY-margin);
        int ww=Math.min(right,maxX+margin)-wx, wh=Math.min(bottom,maxY+margin)-wy;
        int[][] rel=new int[b.length][2];
        for (int i=0;i<b.length;i++) {rel[i][0]=b[i][0]-wx;rel[i][1]=b[i][1]-wy;}
        return new PetRingLayout(wx,wy,Math.max(1,ww),Math.max(1,wh),cx-wx,cy-wy,rx,ry,dir,spread,rel,exit[0]-wx,exit[1]-wy,fits);
    }
}
