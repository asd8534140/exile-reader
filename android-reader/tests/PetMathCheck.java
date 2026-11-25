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
        System.out.println("PASS: pet sizes, edge snap, bubble placement, menu, blink/sip/breath timeline, picture types");
    }

    private static void expect(boolean ok,String what) {if (!ok) throw new AssertionError(what);}
}
