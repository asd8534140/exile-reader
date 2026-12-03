package tw.poepocket.reader;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.RectF;
import android.view.MotionEvent;
import android.view.View;
import android.widget.ArrayAdapter;
import android.widget.Spinner;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import org.json.JSONException;
import org.json.JSONObject;

/** Holds one local screenshot while the user calibrates a currency tab. Detaching releases the screenshot. */
final class StashCalibrationPanel extends LinearLayout {
    private static final List<String> COMMON=java.util.Arrays.asList("Chaos Orb","Divine Orb","Exalted Orb",
        "Orb of Alteration","Orb of Transmutation","Orb of Alchemy","Orb of Chance","Orb of Fusing",
        "Jeweller's Orb","Chromatic Orb","Orb of Regret","Orb of Scouring","Orb of Annulment",
        "Vaal Orb","Regal Orb","Orb of Augmentation","Mirror of Kalandra");
    private final StashCurrencyLayout layout;
    private final Consumer<StashCurrencyLayout> save;
    private final Consumer<Bitmap> scan;
    private final Map<String,String> displayNames;
    private final List<String> choices=new ArrayList<>();
    private final TextView notice;
    private final Spinner name;
    private final Selection picture;
    private final LinearLayout rows;
    private final Button scanButton;
    private Bitmap frame;

    StashCalibrationPanel(Context context,Bitmap frame,StashCurrencyLayout layout,Map<String,String> names,
                          Consumer<StashCurrencyLayout> save,Consumer<Bitmap> scan) {
        super(context);
        this.frame=frame;this.layout=layout;this.save=save;this.scan=scan;
        this.displayNames=names;
        picture=new Selection(context);
        setOrientation(VERTICAL);
        addView(text("通貨頁格位校正",19,ReaderView.GOLD));
        addView(text("確認畫面是通貨頁。框住單一有通貨的格子，選品項並儲存，再掃描已校正的格位。",14,ReaderView.INK));
        scanButton=button("掃描已校正格位",()->{
            if (this.frame==null || layout.size()==0) return;
            Bitmap selected=this.frame;
            this.frame=null;
            picture.invalidate();
            scan.accept(selected);
        });
        addView(scanButton);
        addView(picture,new LayoutParams(-1,dp(255)));
        Button zoom=button("顯示完整畫面",()->{});
        zoom.setOnClickListener(view->{
            picture.cropped=!picture.cropped;
            zoom.setText(picture.cropped?"顯示完整畫面":"放大倉庫左側");
            picture.invalidate();
        });
        addView(zoom);
        name=new Spinner(context,Spinner.MODE_DROPDOWN);
        List<String> labels=new ArrayList<>();
        labels.add("選擇通貨品項");
        for (String ref:COMMON) if (names.containsKey(ref)) choices.add(ref);
        names.entrySet().stream().filter(entry->!COMMON.contains(entry.getKey()))
            .sorted(Map.Entry.comparingByValue()).forEach(entry->choices.add(entry.getKey()));
        for (String ref:choices) labels.add(names.get(ref)+" · "+ref);
        ArrayAdapter<String> options=new ArrayAdapter<>(context,android.R.layout.simple_spinner_item,labels);
        options.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        name.setAdapter(options);
        addView(name);
        notice=text("",13,ReaderView.GOLD);
        addView(button("儲存這一格",this::addSlot));
        addView(notice);
        rows=new LinearLayout(context);
        rows.setOrientation(VERTICAL);
        addView(rows);
        renderSlots();
    }

    private void addSlot() {
        if (frame==null) return;
        int selected=name.getSelectedItemPosition()-1;
        if (selected<0 || selected>=choices.size()) {notice.setText("請選資料庫中的通貨品項");return;}
        String ref=choices.get(selected);
        Rect bounds=picture.selection;
        int w=bounds.width(),h=bounds.height();
        if (w<12 || h<12) {notice.setText("請先拖曳框住一格通貨");return;}
        int[] fingerprint=new int[8*8*3];
        int position=0;
        for (int row=0;row<8;row++) for (int col=0;col<8;col++) {
            int x=bounds.left+(int)Math.floor(w*(0.15+(col+0.5)*0.70/8));
            int y=bounds.top+(int)Math.floor(h*(0.40+(row+0.5)*0.48/8));
            int color=frame.getPixel(x,y);
            fingerprint[position++]=Color.red(color);
            fingerprint[position++]=Color.green(color);
            fingerprint[position++]=Color.blue(color);
        }
        try {
            layout.add(bounds.left,bounds.top,w,h,ref,fingerprint);
            save.accept(layout);
            picture.selection.setEmpty();
            picture.invalidate();
            name.setSelection(0);
            notice.setText("已儲存 "+ref);
            renderSlots();
        } catch (JSONException | IllegalArgumentException invalid) {notice.setText(invalid.getMessage());}
    }

    private void renderSlots() {
        scanButton.setEnabled(layout.size()>0);
        rows.removeAllViews();
        for (int i=0;i<layout.size();i++) {
            final int index=i;
            String ref=layout.slot(i).optString("pinned");
            rows.addView(button("移除格位："+displayNames.getOrDefault(ref,ref),()->{
                layout.remove(index);
                save.accept(layout);
                picture.invalidate();
                renderSlots();
            }));
        }
    }

    private int dp(int units) {return Math.round(units*getResources().getDisplayMetrics().density);}
    private Button button(String label,Runnable action) {
        Button button=new Button(getContext());
        button.setAllCaps(false);
        button.setText(label);
        button.setOnClickListener(view->action.run());
        return button;
    }

    private TextView text(String label,int sp,int color) {
        TextView text=new TextView(getContext());
        text.setText(label);text.setTextSize(sp);text.setTextColor(color);
        return text;
    }

    @Override protected void onDetachedFromWindow() {
        if (frame!=null) {frame.recycle();frame=null;}
        super.onDetachedFromWindow();
    }

    private final class Selection extends View {
        private final Paint image=new Paint(Paint.FILTER_BITMAP_FLAG);
        private final Paint outline=new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Rect source=new Rect(),selection=new Rect();
        private final RectF display=new RectF();
        private boolean cropped=true;
        private int startX,startY;

        Selection(Context context) {
            super(context);
            setContentDescription("拖曳框選一格通貨");
            outline.setStyle(Paint.Style.STROKE);
            outline.setStrokeWidth(dp(2));
        }

        @Override protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            if (frame==null) return;
            int left=Math.max(0,Math.round((frame.getWidth()-frame.getHeight()*2.4f)/2));
            int right=cropped?Math.min(frame.getWidth(),left+Math.round(frame.getHeight()*0.95f)):frame.getWidth();
            source.set(cropped?left:0,0,right,frame.getHeight());
            float scale=Math.min((float)getWidth()/source.width(),(float)getHeight()/source.height());
            float w=source.width()*scale,h=source.height()*scale;
            display.set((getWidth()-w)/2,(getHeight()-h)/2,(getWidth()+w)/2,(getHeight()+h)/2);
            canvas.drawBitmap(frame,source,display,image);
            int checkpoint=canvas.save();
            canvas.clipRect(display);
            canvas.translate(display.left-source.left*scale,display.top);
            canvas.scale(scale,scale);
            outline.setStrokeWidth(dp(2)/Math.max(0.01f,scale));
            outline.setColor(0xff66eb9f);
            for (int i=0;i<layout.size();i++) {
                JSONObject slot=layout.slot(i);
                int x=slot.optInt("x"),y=slot.optInt("y");
                canvas.drawRect(x,y,x+slot.optInt("w"),y+slot.optInt("h"),outline);
            }
            outline.setColor(0xffffbd55);
            canvas.drawRect(selection,outline);
            canvas.restoreToCount(checkpoint);
        }

        @Override public boolean onTouchEvent(MotionEvent event) {
            if (frame==null || display.isEmpty()) return false;
            int x=source.left+Math.round(Math.max(0,Math.min(1,(event.getX()-display.left)/display.width()))*source.width());
            int y=Math.round(Math.max(0,Math.min(1,(event.getY()-display.top)/display.height()))*source.height());
            switch (event.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    if (!display.contains(event.getX(),event.getY())) return false;
                    getParent().requestDisallowInterceptTouchEvent(true);
                    startX=x;startY=y;selection.setEmpty();invalidate();return true;
                case MotionEvent.ACTION_MOVE:
                case MotionEvent.ACTION_UP:
                    selection.set(Math.min(startX,x),Math.min(startY,y),Math.max(startX,x),Math.max(startY,y));
                    if (event.getActionMasked()==MotionEvent.ACTION_UP) {
                        getParent().requestDisallowInterceptTouchEvent(false);
                        performClick();
                    }
                    invalidate();return true;
                case MotionEvent.ACTION_CANCEL:
                    selection.setEmpty();invalidate();
                    getParent().requestDisallowInterceptTouchEvent(false);return true;
                default:return false;
            }
        }

        @Override public boolean performClick() {super.performClick();return true;}
    }
}
