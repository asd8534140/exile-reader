package tw.poepocket.reader;

import java.nio.ByteBuffer;

final class ProjectionPixels {
    static int[] crop(ByteBuffer rgba,int rowStride,int pixelStride,int left,int top,int width,int height) {
        long end=(long)(top+height-1)*rowStride+(long)(left+width-1)*pixelStride+3;
        if (width<1||height<1||left<0||top<0||rowStride<1||pixelStride<4||end>rgba.remaining()) {
            throw new IllegalArgumentException("Invalid projected image bounds");
        }
        int[] out=new int[Math.multiplyExact(width,height)];
        int index=0,base=rgba.position();
        for (int y=top;y<top+height;y++) {
            int at=base+y*rowStride+left*pixelStride;
            for (int x=0;x<width;x++,at+=pixelStride) {
                out[index++]=0xff000000|((rgba.get(at)&255)<<16)|((rgba.get(at+1)&255)<<8)|(rgba.get(at+2)&255);
            }
        }
        return out;
    }

    static boolean blank(int[] pixels) {
        // A uniform frame alone cannot identify FLAG_SECURE. A selection can also be empty.
        int first=pixels[0];
        int step=Math.max(1,pixels.length/2500);
        for (int i=0;i<pixels.length;i+=step) {
            int candidate=pixels[i];
            if (Math.abs(((first>>16)&255)-((candidate>>16)&255))>12
                || Math.abs(((first>>8)&255)-((candidate>>8)&255))>12
                || Math.abs((first&255)-(candidate&255))>12) return false;
        }
        return true;
    }
}
