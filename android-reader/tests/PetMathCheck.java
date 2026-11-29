package tw.poepocket.reader;

/** Desk pet rules: sizes, edge snapping, bubble placement, menu, idle timeline, picture types. */
final class PetMathCheck {
    public static void main(String[] args) {
        expect(PetMath.characterDp(PetMath.SMALL)==56 && PetMath.characterDp(PetMath.MEDIUM)==68
            && PetMath.characterDp(PetMath.LARGE)==84,"sizes 56/68/84 dp");
        expect(PetMath.characterWidthDp(PetMath.MEDIUM)==57,"100:120 aspect");
        expect(PetMath.alpha(10)==0.4f && PetMath.alpha(100)==1f && PetMath.alpha(70)==0.7f,"opacity clamp");
        // own picture: same height per size, width from the picture (no stretching), clamped
        int[] square=PetMath.customSizeDp(PetMath.MEDIUM,512,512), tall=PetMath.customSizeDp(PetMath.SMALL,300,600),
            wide=PetMath.customSizeDp(PetMath.LARGE,1000,200);
        expect(square[0]==68 && square[1]==68,"square picture 68×68");
        expect(tall[0]==28 && tall[1]==56,"tall picture keeps 1:2");
        expect(wide[0]==151 && wide[1]==84,"very wide picture clamped to 1.8×");
        expect(PetMath.spriteDp(PetMath.SMALL)==84 && PetMath.spriteDp(PetMath.MEDIUM)==102 && PetMath.spriteDp(PetMath.LARGE)==126,"sprite 1.5× size");
        java.util.Set<String> extras=new java.util.HashSet<>();
        for (long w=0;w<200;w++) {
            extras.add(PetMath.idleExtra(w));
            expect(PetMath.idleGapMs(w)>=25000 && PetMath.idleGapMs(w)<45000,"idle gap 25–45 s");
        }
        expect(extras.equals(new java.util.HashSet<>(java.util.Arrays.asList("tea","look_around","yawn","stretch"))),"idle extras: "+extras);
        // snapping to the nearer side
        expect(PetMath.snapX(100,200,1080)==0,"left half → left edge");
        expect(PetMath.snapX(700,200,1080)==880,"right half → right edge");
        expect(PetMath.snapX(-50,200,1080)==0 && PetMath.snapX(2000,200,1080)==880,"off-screen release");
        expect(PetMath.snapX(10,300,200)==0,"window wider than screen");
        // bubble above the pet, centred, on screen
        int[] at=PetMath.bubblePosition(880,600,200,300,400,120,1080,2000,8);
        expect(at[0]==680 && at[1]==472,"bubble above, clamped to right edge: "+at[0]+","+at[1]);
        at=PetMath.bubblePosition(0,50,200,300,400,120,1080,2000,8);
        expect(at[0]==0 && at[1]==358,"no room above → below the pet: "+at[0]+","+at[1]);
        at=PetMath.bubblePosition(400,1900,200,300,300,120,1080,2000,8);
        expect(at[1]==1772,"stays above near the bottom");
        // menu: always has screenshot price check (selling) and a real close
        java.util.List<String> menu=java.util.Arrays.asList(PetMath.menu());
        expect(menu.get(0).equals("截圖查價") && menu.contains("交易網站") && menu.contains("編年史")
            && menu.get(menu.size()-1).equals("關閉桌寵"),"menu "+menu);
        // idle timeline
        int blinkFrames=0;
        for (int i=0;i<3700;i++) if (PetMath.blinking(i/100.0)) blinkFrames++;
        expect(blinkFrames>=100 && blinkFrames<=200,"about one 0.16 s blink per 3.7 s: "+blinkFrames);
        expect(PetMath.sip(3)==0f && PetMath.sip(8)==1f && PetMath.sip(7.2)>0f && PetMath.sip(7.2)<1f && PetMath.sip(10)==0f,"sip cycle");
        expect(Math.abs(PetMath.breath(0))<1e-6 && PetMath.breath(0.8)>0.99f,"breath");
        for (long n=0;n<1000;n++) {double h=PetMath.hash(n);expect(h>=0 && h<1,"hash range");}
        // custom picture signatures
        expect("png".equals(PetSettingsActivity.imageSignature(new byte[]{(byte)0x89,'P','N','G',13,10,26,10,0,0,0,0})),"png");
        expect("gif".equals(PetSettingsActivity.imageSignature("GIF89a......".getBytes())),"gif");
        expect("webp".equals(PetSettingsActivity.imageSignature("RIFF\0\0\0\0WEBP".getBytes())),"webp");
        expect(PetSettingsActivity.imageSignature("ÿØÿàJFIF....".getBytes())==null,"jpeg rejected");
        // 圈圈選單：角色在中間、四邊、四角都不挪角色，所有按鈕與離開鍵都在可用範圍內、互不重疊、不壓在角色身上
        int dp=3, W=1080, H=2340, hw=28*dp, hh=34*dp;
        // {button, gap, margin, exit width, exit height} in dp: the old 38dp look, and the 48dp touch targets the app uses now
        int[][] sizes={{38,3,8,60,22},{48,0,4,64,40}};
        for (int[] size:sizes) {
        int btn=size[0]*dp, gap=size[1]*dp, margin=size[2]*dp, exitW=size[3]*dp, exitH=size[4]*dp;
        int[][] spots={{W/2,H/2},{hw,H/2},{W-hw,H/2},{W/2,hh},{W/2,H-hh},{hw,hh},{W-hw,hh},{hw,H-hh},{W-hw,H-hh},{2340-hw,1080/2}};
        for (int[] pos:spots) {
            int right=pos==spots[9]?2340:W, bottom=pos==spots[9]?1080:H;   // last one: landscape, right edge
            PetRingLayout r=PetRingLayout.compute(pos[0],pos[1],hw,hh,btn,gap,margin,exitW,exitH,6,0,0,right,bottom);
            String where=pos[0]+","+pos[1]+" dir "+r.direction+" spread "+r.spread+" (button "+size[0]+"dp)";
            expect(r.fits,"ring fits at "+where);
            expect(r.windowX+r.petX==pos[0] && r.windowY+r.petY==pos[1],"pet not moved at "+where);
            expect(r.windowX>=0 && r.windowY>=0 && r.windowX+r.windowW<=right && r.windowY+r.windowH<=bottom,"window inside at "+where);
            for (int i=0;i<6;i++) {
                int x=r.windowX+r.buttons[i][0], y=r.windowY+r.buttons[i][1];
                expect(x-btn/2>=0 && x+btn/2<=right && y-btn/2>=0 && y+btn/2<=bottom,"button "+i+" on screen at "+where);
                expect(r.buttons[i][0]-btn/2>=0 && r.buttons[i][0]+btn/2<=r.windowW && r.buttons[i][1]-btn/2>=0 && r.buttons[i][1]+btn/2<=r.windowH,"button "+i+" inside its window at "+where);
                double ex=Math.abs(x-pos[0])/(double)(hw+btn/2), ey=Math.abs(y-pos[1])/(double)(hh+btn/2);
                expect(ex*ex+ey*ey>=0.99,"button "+i+" clear of the character at "+where);
                for (int j=i+1;j<6;j++) expect(Math.hypot(r.buttons[i][0]-r.buttons[j][0],r.buttons[i][1]-r.buttons[j][1])>=btn,"buttons "+i+"/"+j+" apart at "+where);
            }
            int exitLeft=r.windowX+r.exitX-exitW/2, exitTop=r.windowY+r.exitY;
            expect(exitLeft>=0 && exitLeft+exitW<=right && exitTop>=0 && exitTop+exitH<=bottom,"離開 on screen at "+where);
        }
        }
        int btn=38*dp;
        PetRingLayout middle=PetRingLayout.compute(W/2,H/2,hw,hh,btn,3*dp,8*dp,60*dp,22*dp,6,0,0,W,H);
        expect(middle.direction==-90 && middle.spread==220,"middle of the screen: the usual arc over the head");
        expect(Math.cos(Math.toRadians((PetRingLayout.compute(hw,H/2,hw,hh,btn,3*dp,8*dp,60*dp,22*dp,6,0,0,W,H).direction)))>0.2,"left edge: arc leans right (inward)");
        expect(Math.cos(Math.toRadians((PetRingLayout.compute(W-hw,H/2,hw,hh,btn,3*dp,8*dp,60*dp,22*dp,6,0,0,W,H).direction)))<-0.2,"right edge: arc leans left (inward)");
        System.out.println("PASS: pet sizes, edge snap, bubble placement, menu, ring layout at edges/corners (pet never moved), blink/sip/breath timeline, picture types");
    }

    private static void expect(boolean ok,String what) {if (!ok) throw new AssertionError(what);}
}
