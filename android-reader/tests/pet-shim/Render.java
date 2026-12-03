package tw.poepocket.reader; import java.awt.image.BufferedImage; import java.awt.*;
public class Render { public static void main(String[] a) throws Exception {
 String[][] frames={{"idle","1000","IDLE","1"},{"blink-sip","8000","IDLE","1"},{"think","2000","THINK","1"},{"happy","2000","HAPPY","1"},{"nomaid","1000","IDLE","0"}};
 int W=200,H=240; BufferedImage out=new BufferedImage(W*frames.length,H+90,BufferedImage.TYPE_INT_ARGB); Graphics2D g=out.createGraphics();
 g.setColor(new Color(0x2a,0x3a,0x4a)); g.fillRect(0,0,out.getWidth(),out.getHeight());
 for(int i=0;i<frames.length;i++){ String[] f=frames[i]; android.os.SystemClock.now=0; PetView v=new PetView(null); v.w=W; v.h=H; v.setMaid(f[3].equals("1")); v.setPose(PetView.Pose.valueOf(f[2]),0); android.os.SystemClock.now=Long.parseLong(f[1]);
  Graphics2D gg=(Graphics2D)g.create(); gg.translate(i*W,0); v.onDraw(new android.graphics.Canvas(gg)); gg.dispose();
  // small size preview (68dp at ~2.6x density ≈ 177px tall; at 1x 68px)
  PetView s=new PetView(null); s.w=57; s.h=68; s.setMaid(f[3].equals("1")); s.setPose(PetView.Pose.valueOf(f[2]),0); android.os.SystemClock.now=Long.parseLong(f[1]);
  Graphics2D g2=(Graphics2D)g.create(); g2.translate(i*W+70,H+10); s.onDraw(new android.graphics.Canvas(g2)); g2.dispose();
  g.setColor(Color.WHITE); g.drawString(f[0],i*W+5,H+85); }
 javax.imageio.ImageIO.write(out,"png",new java.io.File(a[0])); } }
