package tw.poepocket.reader;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.MotionEvent;
import android.view.ScaleGestureDetector;
import android.view.View;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Spinner;
import android.widget.TextView;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

public final class LabyrinthActivity extends Activity {
    private static final int PICK=328;
    private static final String PREFS="daily_lab_routes";
    private static final String[] TIERS_ZH={"一般","殘酷","無情","終極"};
    private final Handler clock=new Handler(Looper.getMainLooper());
    private String pendingTier;
    private boolean importing;
    private LocalDate displayedDay;
    private Spinner tier;
    private TextView status, order;
    private Button importButton;
    private RouteView map;

    private final Runnable refreshDate=new Runnable() {
        @Override public void run() {
            if (!LabRoute.dayAt(Instant.now()).equals(displayedDay)) refresh();
            clock.postDelayed(this,5000);
        }
    };

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        if (state!=null) pendingTier=state.getString("pendingTier");
        LinearLayout root=new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(12),dp(8),dp(12),dp(8));
        root.setBackgroundColor(0xff211d19);
        setContentView(root);

        LinearLayout header=new LinearLayout(this);
        header.addView(button("返回",this::finish));
        TextView title=text("帝王迷宮",20);
        header.addView(title,new LinearLayout.LayoutParams(0,-2,1));
        tier=new Spinner(this);
        ArrayAdapter<String> adapter=new ArrayAdapter<>(this,android.R.layout.simple_spinner_item,TIERS_ZH);
        adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        tier.setAdapter(adapter);
        tier.setSelection(state==null?3:state.getInt("tier",3));
        header.addView(tier);
        root.addView(header);

        status=text("",13);
        root.addView(status);
        map=new RouteView();
        root.addView(map,new LinearLayout.LayoutParams(-1,0,1));

        order=text("",13);
        ScrollView orderScroll=new ScrollView(this);
        orderScroll.addView(order);
        root.addView(orderScroll,new LinearLayout.LayoutParams(-1,dp(48)));

        LinearLayout controls=new LinearLayout(this);
        add(controls,"−",()->map.zoom(.8f,map.getWidth()/2f,map.getHeight()/2f));
        add(controls,"＋",()->map.zoom(1.25f,map.getWidth()/2f,map.getHeight()/2f));
        add(controls,"回到入口",map::reset);
        importButton=button("匯入路線",this::pick);
        controls.addView(importButton,new LinearLayout.LayoutParams(0,-2,1.6f));
        root.addView(controls);

        LinearLayout sources=new LinearLayout(this);
        add(sources,"PoELab",()->openSource("https://www.poelab.com/"));
        add(sources,"PathOfLab",()->openSource("https://pathoflab.com/"));
        root.addView(sources);

        tier.setOnItemSelectedListener(new android.widget.AdapterView.OnItemSelectedListener() {
            @Override public void onItemSelected(android.widget.AdapterView<?> view,View selected,int position,long id) {refresh();}
            @Override public void onNothingSelected(android.widget.AdapterView<?> view) {}
        });
    }

    @Override protected void onResume() {
        super.onResume();
        refresh();
        clock.post(refreshDate);
    }

    @Override protected void onPause() {
        clock.removeCallbacks(refreshDate);
        super.onPause();
    }

    @Override protected void onSaveInstanceState(Bundle state) {
        state.putString("pendingTier",pendingTier);
        state.putInt("tier",tier.getSelectedItemPosition());
        super.onSaveInstanceState(state);
    }

    private String tierId() {return LabRoute.TIERS[Math.max(0,tier.getSelectedItemPosition())];}

    private void refresh() {
        Instant now=Instant.now();
        displayedDay=LabRoute.dayAt(now);
        String date=displayedDay+" · 台灣時間 08:00 重置";
        String saved=getSharedPreferences(PREFS,MODE_PRIVATE).getString(tierId(),"");
        LabRoute route=null;
        if (!saved.isEmpty()) {
            try {route=LabRoute.parse(saved,now,tierId());}
            catch (org.json.JSONException ignored) {}
        }
        map.show(route);
        if (route==null) {
            importButton.setEnabled(!importing);
            status.setText(date+"\n今天這個難度還沒有已匯入的實測路線。");
            order.setText("可匯入自己記錄或獲准使用的 JSON。");
            return;
        }
        status.setText(date+"\n來源 "+route.source+"\n單指拖曳 · 雙指縮放 · 點房間看標記");
        if (route.recommended.isEmpty()) order.setText("來源未標出推薦路線。");
        else {
            List<String> rooms=new ArrayList<>();
            for (LabRoute.Room room:route.recommended) rooms.add(room.name);
            order.setText("推薦路線　"+String.join(" → ",rooms));
        }
    }

    private void openSource(String url) {
        try {startActivity(new Intent(Intent.ACTION_VIEW,Uri.parse(url)));}
        catch (android.content.ActivityNotFoundException error) {
            android.widget.Toast.makeText(this,"找不到可開啟網頁的 App",android.widget.Toast.LENGTH_SHORT).show();
        }
    }

    private void pick() {
        pendingTier=tierId();
        Intent choose=new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE)
            .setType("*/*").putExtra(Intent.EXTRA_MIME_TYPES,new String[]{"application/json","text/plain","application/octet-stream"});
        try {startActivityForResult(choose,PICK);}
        catch (android.content.ActivityNotFoundException error) {
            pendingTier=null;
            android.widget.Toast.makeText(this,"找不到檔案選擇器",android.widget.Toast.LENGTH_SHORT).show();
        }
    }

    @Override protected void onActivityResult(int request,int result,Intent data) {
        super.onActivityResult(request,result,data);
        if (request!=PICK) return;
        String selected=pendingTier;
        pendingTier=null;
        if (result!=RESULT_OK || data==null || data.getData()==null || selected==null || importing) return;
        Uri uri=data.getData();
        importing=true;
        importButton.setEnabled(false);
        new Thread(()->{
            String error=null;
            try (InputStream in=getContentResolver().openInputStream(uri)) {
                if (in==null) throw new IOException("找不到路線檔案");
                ByteArrayOutputStream bytes=new ByteArrayOutputStream();
                byte[] buffer=new byte[4096];
                for (int n;(n=in.read(buffer))!=-1;) {
                    if (bytes.size()+n>LabRoute.MAX_BYTES) throw new IOException("路線檔案過大");
                    bytes.write(buffer,0,n);
                }
                String json=new String(bytes.toByteArray(),StandardCharsets.UTF_8);
                LabRoute.parse(json,Instant.now(),selected);
                if (!getSharedPreferences(PREFS,MODE_PRIVATE).edit().putString(selected,json).commit()) {
                    throw new IOException("無法儲存");
                }
            } catch (IOException | org.json.JSONException | SecurityException e) {
                error=e.getMessage();
                if (error==null) error="讀取失敗";
            }
            String resultMessage=error;
            runOnUiThread(()->{
                if (isDestroyed() || isFinishing()) return;
                importing=false;
                importButton.setEnabled(true);
                refresh();
                if (resultMessage!=null) order.setText("未匯入："+resultMessage);
            });
        },"daily-lab-import").start();
    }

    private int dp(float pixels) {return Math.round(pixels*getResources().getDisplayMetrics().density);}
    private TextView text(String value,int size) {
        TextView view=new TextView(this);
        view.setText(value);view.setTextSize(size);view.setTextColor(0xffeee6db);
        view.setPadding(dp(7),dp(3),dp(7),dp(3));
        return view;
    }
    private Button button(String title,Runnable run) {
        Button button=new Button(this);
        button.setAllCaps(false);button.setText(title);button.setOnClickListener(v->run.run());
        return button;
    }
    private void add(LinearLayout line,String title,Runnable run) {
        line.addView(button(title,run),new LinearLayout.LayoutParams(0,-2,1));
    }

    private final class RouteView extends View {
        private final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG);
        private LabRoute route;
        private float scale=1, x, y, lastX, lastY, downX, downY;
        private boolean dragged;
        private final ScaleGestureDetector pinch;
        private int pointer=MotionEvent.INVALID_POINTER_ID;

        RouteView() {
            super(LabyrinthActivity.this);
            setBackgroundColor(0xff151310);
            setContentDescription("橫向迷宮路線圖。推薦順序在下方。");
            pinch=new ScaleGestureDetector(getContext(),new ScaleGestureDetector.SimpleOnScaleGestureListener(){
                @Override public boolean onScale(ScaleGestureDetector detector) {
                    dragged=true;
                    zoom(detector.getScaleFactor(),detector.getFocusX(),detector.getFocusY());
                    return true;
                }
            });
        }

        void show(LabRoute data) {route=data;reset();}
        void reset() {
            scale=1;x=dp(6);y=dp(6);
            if (route!=null) {
                for (LabRoute.Room room:route.rooms) {
                    if (!room.marks.contains(LabRoute.Kind.START)) continue;
                    x=dp(58)-roomX(room);y=getHeight()/2f-roomY(room);constrain();
                    break;
                }
            }
            invalidate();
        }
        void zoom(float factor,float fx,float fy) {
            if (route==null) return;
            float next=Math.max(.55f,Math.min(2.7f,scale*factor));
            x=fx-((fx-x)/scale)*next;
            y=fy-((fy-y)/scale)*next;
            scale=next;
            constrain();
            invalidate();
        }

        private void constrain() {
            float right=0,bottom=0;
            for (LabRoute.Room room:route.rooms) {
                right=Math.max(right,roomX(room)+dp(65));
                bottom=Math.max(bottom,roomY(room)+dp(44));
            }
            x=Math.max(Math.min(0,getWidth()-right*scale),Math.min(dp(20),x));
            y=Math.max(Math.min(0,getHeight()-bottom*scale),Math.min(dp(20),y));
        }

        @Override public boolean onTouchEvent(MotionEvent event) {
            if (route==null) return false;
            pinch.onTouchEvent(event);
            switch (event.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    pointer=event.getPointerId(0);lastX=downX=event.getX();lastY=downY=event.getY();dragged=false;
                    return true;
                case MotionEvent.ACTION_POINTER_DOWN: dragged=true;return true;
                case MotionEvent.ACTION_POINTER_UP: {
                    int up=event.getActionIndex();
                    if (event.getPointerId(up)==pointer) {
                        int next=up==0?1:0;
                        pointer=event.getPointerId(next);lastX=event.getX(next);lastY=event.getY(next);
                    }
                    return true;
                }
                case MotionEvent.ACTION_MOVE: {
                    int at=event.findPointerIndex(pointer);
                    if (at!=-1 && !pinch.isInProgress() && event.getPointerCount()==1) {
                        float nx=event.getX(at),ny=event.getY(at);
                        dragged|=Math.hypot(nx-downX,ny-downY)>dp(6);
                        if (dragged) {x+=nx-lastX;y+=ny-lastY;constrain();invalidate();}
                        lastX=nx;lastY=ny;
                    }
                    return true;
                }
                case MotionEvent.ACTION_UP:
                    if (!dragged) showRoom(event.getX(),event.getY());
                    pointer=MotionEvent.INVALID_POINTER_ID;
                    return true;
                case MotionEvent.ACTION_CANCEL:
                    pointer=MotionEvent.INVALID_POINTER_ID;
                    return true;
                default: return true;
            }
        }

        private void showRoom(float sx,float sy) {
            float cx=(sx-x)/scale,cy=(sy-y)/scale;
            for (LabRoute.Room room:route.rooms) {
                if (Math.hypot(roomX(room)-cx,roomY(room)-cy)<=dp(26)) {
                    List<String> marks=new ArrayList<>();
                    for (LabRoute.Kind kind:room.marks) marks.add(kind.label);
                    setContentDescription(room.name+" "+String.join(" ",marks));
                    order.setText(room.name+"　"+String.join(" · ",marks));
                    performClick();
                    return;
                }
            }
        }

        @Override public boolean performClick() {super.performClick();return true;}

        @Override protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            if (route==null) return;
            canvas.save();canvas.translate(x,y);canvas.scale(scale,scale);
            for (LabRoute.Passage passage:route.passages) if (!passage.recommended) line(canvas,passage);
            for (LabRoute.Passage passage:route.passages) if (passage.recommended) line(canvas,passage);
            for (LabRoute.Room room:route.rooms) {
                float cx=roomX(room),cy=roomY(room);
                paint.setColor(room.marks.contains(LabRoute.Kind.BOSS)?0xff773d58:0xff352b23);
                canvas.drawCircle(cx,cy,dp(20),paint);
                paint.setColor(0xffead0a1);paint.setTextAlign(Paint.Align.CENTER);paint.setTextSize(dp(12));
                String glyph=room.marks.isEmpty()?LabRoute.Kind.ROOM.label:room.marks.get(0).label;
                canvas.drawText(glyph,cx,cy+dp(4),paint);
                if (room.marks.size()>1) {
                    paint.setTextSize(dp(9));
                    List<String> labels=new ArrayList<>();
                    for (int i=1;i<room.marks.size();i++) labels.add(room.marks.get(i).label);
                    canvas.drawText(String.join("·",labels),cx,cy-dp(25),paint);
                }
                paint.setColor(Color.WHITE);paint.setTextSize(dp(11));
                String name=room.name.length()>10?room.name.substring(0,10)+"…":room.name;
                canvas.drawText(name,cx,cy+dp(35),paint);
            }
            canvas.restore();
        }

        private void line(Canvas canvas,LabRoute.Passage passage) {
            float fx=roomX(passage.from),fy=roomY(passage.from),tx=roomX(passage.to),ty=roomY(passage.to);
            paint.setColor(passage.recommended?0xffffc674:0xff81766a);
            paint.setStrokeWidth(dp(passage.recommended?3:1.5f));
            canvas.drawLine(fx,fy,tx,ty,paint);
            float length=(float)Math.hypot(tx-fx,ty-fy), ux=(tx-fx)/length,uy=(ty-fy)/length;
            float ax=tx-ux*dp(22),ay=ty-uy*dp(22);
            for (int side:new int[]{-1,1}) {
                canvas.drawLine(ax,ay,ax-dp(8)*ux+side*dp(4)*uy,ay-dp(8)*uy-side*dp(4)*ux,paint);
            }
        }

        private float roomX(LabRoute.Room room) {return dp(58+room.column*112);}
        private float roomY(LabRoute.Room room) {return dp(38+room.row*80);}
    }
}
