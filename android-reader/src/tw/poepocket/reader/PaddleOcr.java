package tw.poepocket.reader;

import ai.onnxruntime.OnnxTensor;
import ai.onnxruntime.OrtEnvironment;
import ai.onnxruntime.OrtSession;
import java.nio.FloatBuffer;
import java.util.*;

/** PP-OCRv4 detector and recognizer for horizontal game tooltips. No Android or network dependency. */
final class PaddleOcr implements AutoCloseable {
    private static final int HEADING_HEIGHT=48;
    private static final int MAX_BOXES=48;
    private final OrtEnvironment env;
    private final OrtSession detector, recognizer;
    private final String detectorInput, recognizerInput;
    private final List<String> keys;
    private OrtSession alternate;
    private List<String> alternateKeys;

    PaddleOcr(byte[] det,byte[] rec,List<String> alphabet) throws Exception {
        keys=new ArrayList<>(alphabet);
        keys.add(" ");
        env=OrtEnvironment.getEnvironment();
        try (OrtSession.SessionOptions options=new OrtSession.SessionOptions()) {
            options.setIntraOpNumThreads(2);
            options.setInterOpNumThreads(1);
            detector=env.createSession(det,options);
            try {
                recognizer=env.createSession(rec,options);
            } catch (Exception | LinkageError error) {
                detector.close();
                throw error;
            }
        }
        detectorInput=detector.getInputNames().iterator().next();
        recognizerInput=recognizer.getInputNames().iterator().next();
    }

    static final class Line {
        final String text;
        final float confidence, numericConfidence;
        /** Where the line was found in the image given to read(), in pixels (0 when unknown). */
        int x,y,w,h;
        Line(String text,float confidence,float numericConfidence) {
            this.text=text;this.confidence=confidence;this.numericConfidence=numericConfidence;
        }
    }

    private static final class Box {
        int x0,y0,x1,y1;
        Box(int a,int b,int c,int d) {x0=a;y0=b;x1=c;y1=d;}
        int width() {return x1-x0;}
        int height() {return y1-y0;}
    }

    void loadAlternate(byte[] model,List<String> alphabet) throws Exception {
        if (alternate!=null) return;
        List<String> symbols=new ArrayList<>(alphabet);
        symbols.add(" ");
        try (OrtSession.SessionOptions options=new OrtSession.SessionOptions()) {
            options.setIntraOpNumThreads(2);
            options.setInterOpNumThreads(1);
            alternate=env.createSession(model,options);
            alternateKeys=symbols;
        }
    }

    List<Line> read(int[] pixels,int width,int height) throws Exception {
        return read(pixels,width,height,false);
    }

    static int[] detectorSize(int width,int height) {
        float ratio=Math.min(736f/Math.min(width,height),1600f/Math.max(width,height));
        return new int[]{Math.max(32,32*Math.round(width*ratio/32)),Math.max(32,32*Math.round(height*ratio/32))};
    }

    /**
     * Text boxes only (no recognition), unpadded, in the source pixel space: {x0,y0,x1,y1}. For locating the item
     * tooltip on a whole screenshot (TooltipLocator), so up to {@code maxBoxes} boxes, not the 48 a crop needs.
     */
    List<int[]> detect(int[] pixels,int width,int height,int maxBoxes) throws Exception {
        if (width<12 || height<12 || (long)width*height>16_000_000) return Collections.emptyList();
        int[] dimensions=detectorSize(width,height);
        int dw=dimensions[0],dh=dimensions[1];
        float[] detInput=new float[3*dw*dh];
        sample(pixels,width,new Box(0,0,width,height),dw,dh,dw,detInput,0);
        List<Box> found;
        try (OnnxTensor input=OnnxTensor.createTensor(env,FloatBuffer.wrap(detInput),new long[]{1,3,dh,dw});
             OrtSession.Result output=detector.run(Collections.singletonMap(detectorInput,input))) {
            float[][] map=((float[][][][])output.get(0).getValue())[0][0];
            found=boxes(map,width,height,maxBoxes,0f);
        }
        List<int[]> out=new ArrayList<>();
        for (Box b:found) out.add(new int[]{b.x0,b.y0,b.x1,b.y1});
        return out;
    }

    List<Line> read(int[] pixels,int width,int height,boolean useAlternate) throws Exception {
        if (width<12 || height<12 || (long)width*height>4_000_000) return Collections.emptyList();
        OrtSession network=useAlternate&&alternate!=null?alternate:recognizer;
        List<String> symbols=network==alternate?alternateKeys:keys;
        String inputName=network==alternate?alternate.getInputNames().iterator().next():recognizerInput;
        int[] dimensions=detectorSize(width,height);
        int dw=dimensions[0],dh=dimensions[1];
        float[] detInput=new float[3*dw*dh];
        sample(pixels,width,new Box(0,0,width,height),dw,dh,dw,detInput,0);
        List<Box> boxes;
        try (OnnxTensor input=OnnxTensor.createTensor(env,FloatBuffer.wrap(detInput),new long[]{1,3,dh,dw});
             OrtSession.Result output=detector.run(Collections.singletonMap(detectorInput,input))) {
            float[][] map=((float[][][][])output.get(0).getValue())[0][0];
            boxes=boxes(map,width,height,MAX_BOXES,0.70f);
        }
        List<Line> lines=new ArrayList<>();
        for (int offset=0;offset<boxes.size();offset+=6) {
            List<Box> batch=boxes.subList(offset,Math.min(offset+6,boxes.size()));
            int stride=320;
            for (Box box:batch) stride=Math.max(stride,recognitionWidth(box));
            float[] rows=new float[batch.size()*3*HEADING_HEIGHT*stride];
            for (int i=0;i<batch.size();i++) {
                Box box=batch.get(i);
                sample(pixels,width,box,recognitionWidth(box),HEADING_HEIGHT,stride,rows,
                    i*3*HEADING_HEIGHT*stride);
            }
            try (OnnxTensor input=OnnxTensor.createTensor(env,FloatBuffer.wrap(rows),
                    new long[]{batch.size(),3,HEADING_HEIGHT,stride});
                 OrtSession.Result output=network.run(Collections.singletonMap(inputName,input))) {
                int at=0;
                for (float[][] row:(float[][][])output.get(0).getValue()) {
                    Line decoded=decode(row,symbols);
                    Box where=batch.get(Math.min(at++,batch.size()-1));
                    decoded.x=where.x0;decoded.y=where.y0;decoded.w=where.width();decoded.h=where.height();
                    if (!decoded.text.isEmpty() && decoded.confidence>=0.45f) lines.add(decoded);
                }
            }
        }
        return lines;
    }

    private static int recognitionWidth(Box box) {
        return Math.max(16,Math.min(768,(int)Math.ceil(HEADING_HEIGHT*box.width()/(double)box.height())));
    }

    private static List<Box> boxes(float[][] map,int width,int height,int maxBoxes,float padding) {
        int w=map[0].length,h=map.length;
        boolean[] visited=new boolean[w*h];
        int[] queue=new int[w*h];
        List<Box> result=new ArrayList<>();
        for (int y=0;y<h && result.size()<maxBoxes;y++) for(int x=0;x<w && result.size()<maxBoxes;x++) {
            int start=y*w+x;
            if (visited[start]||map[y][x]<0.30f) continue;
            visited[start]=true;
            queue[0]=start;
            int tail=1;
            int left=x,right=x,top=y,bottom=y;
            float confidence=0;
            for (int head=0;head<tail;head++) {
                int index=queue[head],cx=index%w,cy=index/w;
                confidence+=map[cy][cx];
                left=Math.min(left,cx);right=Math.max(right,cx);top=Math.min(top,cy);bottom=Math.max(bottom,cy);
                for (int dy=-1;dy<=1;dy++) for (int dx=-1;dx<=1;dx++) {
                    int nx=cx+dx,ny=cy+dy;
                    if (nx<0||nx>=w||ny<0||ny>=h||map[ny][nx]<0.30f) continue;
                    int next=ny*w+nx;
                    if (!visited[next]) {visited[next]=true;queue[tail++]=next;}
                }
            }
            int span=bottom-top+1;
            if (tail<12||confidence/tail<0.50f||span<3||right-left<5||(right-left)<span*1.2) continue;
            int pad=padding<=0?0:Math.max(2,Math.round(span*padding));
            Box box=new Box(Math.max(0,(left-pad)*width/w),Math.max(0,(top-pad)*height/h),
                Math.min(width,((right+pad+1)*width+w-1)/w),Math.min(height,((bottom+pad+1)*height+h-1)/h));
            if (box.width()>=6&&box.height()>=5) result.add(box);
        }
        result.sort(Comparator.comparingInt((Box box)->box.y0).thenComparingInt(box->box.x0));
        return result;
    }

    private static void sample(int[] pixels,int width,Box rect,int targetWidth,int targetHeight,
        int stride,float[] destination,int offset) {
        int area=stride*targetHeight;
        for (int y=0;y<targetHeight;y++) {
            float sy=Math.max(rect.y0,Math.min(rect.y1-1,rect.y0+(y+0.5f)*rect.height()/targetHeight-0.5f));
            int y0=(int)sy,y1=Math.min(y0+1,rect.y1-1);
            float fy=sy-y0;
            for (int x=0;x<targetWidth;x++) {
                float sx=Math.max(rect.x0,Math.min(rect.x1-1,rect.x0+(x+0.5f)*rect.width()/targetWidth-0.5f));
                int x0=(int)sx,x1=Math.min(x0+1,rect.x1-1);
                float fx=sx-x0;
                int a=pixels[y0*width+x0],b=pixels[y0*width+x1],c=pixels[y1*width+x0],d=pixels[y1*width+x1];
                for (int channel=0;channel<3;channel++) {
                    int shift=channel*8;
                    float upper=((a>>>shift)&255)*(1-fx)+((b>>>shift)&255)*fx;
                    float lower=((c>>>shift)&255)*(1-fx)+((d>>>shift)&255)*fx;
                    destination[offset+channel*area+y*stride+x]=(upper*(1-fy)+lower*fy)/127.5f-1;
                }
            }
        }
    }

    private Line decode(float[][] rows,List<String> keys) {
        StringBuilder text=new StringBuilder();
        float sum=0,numeric=1;
        int last=-1,count=0;
        for (float[] row:rows) {
            int max=0;
            for (int i=1;i<row.length;i++) if (row[i]>row[max]) max=i;
            if (max!=last&&max>0&&max<=keys.size()) {
                String symbol=keys.get(max-1);
                text.append(symbol);
                sum+=row[max];
                count++;
                if (symbol.matches("[0-9%.+\\-]")) numeric=Math.min(numeric,row[max]);
            }
            last=max;
        }
        return new Line(text.toString().trim(),count==0?0:sum/count,numeric);
    }

    @Override public void close() throws ai.onnxruntime.OrtException {
        try {if (alternate!=null) alternate.close();} finally {
            try {recognizer.close();} finally {detector.close();}
        }
    }
}
