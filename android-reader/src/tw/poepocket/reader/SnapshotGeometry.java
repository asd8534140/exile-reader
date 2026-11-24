package tw.poepocket.reader;

final class SnapshotGeometry {
    private final int imageWidth,imageHeight;
    float left,top,scale;
    private float fit;
    private int width,height;

    SnapshotGeometry(int imageWidth,int imageHeight) {
        this.imageWidth=imageWidth;this.imageHeight=imageHeight;
    }

    void layout(int width,int height) {
        if (width<1 || height<1) return;
        this.width=width;this.height=height;
        scale=fit=Math.min(width/(float)imageWidth,height/(float)imageHeight);
        left=(width-imageWidth*scale)/2;
        top=(height-imageHeight*scale)/2;
    }

    void zoom(float by,float x,float y) {
        if (fit<=0 || !Float.isFinite(by) || by<=0) return;
        float next=Math.max(fit,Math.min(fit*12,scale*by));
        left=x-(x-left)*next/scale;
        top=y-(y-top)*next/scale;
        scale=next;
        constrain();
    }

    void move(float dx,float dy) {
        left+=dx;top+=dy;
        constrain();
    }

    private void constrain() {
        left=position(left,width,imageWidth*scale);
        top=position(top,height,imageHeight*scale);
    }

    private static float position(float p,int viewport,float content) {
        if (content<=viewport) return (viewport-content)/2;
        return Math.max(viewport-content,Math.min(0,p));
    }

    float imageX(float x) {return Math.max(0,Math.min(imageWidth,(x-left)/scale));}
    float imageY(float y) {return Math.max(0,Math.min(imageHeight,(y-top)/scale));}
}
