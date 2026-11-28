package tw.poepocket.reader;

import android.app.AlertDialog;
import android.content.Context;
import android.graphics.Rect;
import android.view.View;
import android.view.Window;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.LinearLayout;
import android.widget.SeekBar;
import android.widget.ScrollView;
import android.widget.TextView;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

/** The pet's settings live in overlay windows. Only an explicitly opened reminder editor can take focus. */
final class PetOverlayDialogs {
    private final Context context;
    private final Supplier<Rect> area;
    private final List<AlertDialog> open=new ArrayList<>();

    PetOverlayDialogs(Context context,Supplier<Rect> area) {
        this.context=context;
        this.area=area;
    }

    boolean showing() {return !open.isEmpty();}

    void close() {
        for (AlertDialog dialog:new ArrayList<>(open)) dialog.dismiss();
    }

    void show(AlertDialog dialog,boolean textEditor,Runnable dismissed) {
        Window window=dialog.getWindow();
        if (window==null) {if (dismissed!=null) dismissed.run();return;}
        window.setType(WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY);
        window.addFlags(WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL|WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH);
        window.clearFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
        if (textEditor) window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN
            |WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        else window.addFlags(WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE);
        dialog.setCanceledOnTouchOutside(true);
        dialog.setOnDismissListener(ignored->{
            open.remove(dialog);
            OverlayCurtain.removed(window.getDecorView());
            if (dismissed!=null) dismissed.run();
        });
        try {
            dialog.show();
            open.add(dialog);
            OverlayCurtain.added(window.getDecorView());
            Rect usable=area.get();
            window.setLayout(Math.min(dp(360),Math.max(1,usable.width()-dp(20))),
                Math.min(dp(380),Math.max(1,usable.height()-dp(16))));
        } catch (RuntimeException error) {
            android.util.Log.w("PetOverlayDialogs","Cannot attach pet dialog",error);
            boolean attached=open.remove(dialog);
            if (dialog.isShowing()) dialog.dismiss();
            else if (!attached && dismissed!=null) dismissed.run();
        }
    }

    void menu(String[] choices,java.util.function.Consumer<String> selected) {
        LinearLayout list=new LinearLayout(context);
        list.setOrientation(LinearLayout.VERTICAL);
        ScrollView scroll=new ScrollView(context);
        scroll.addView(list);
        AlertDialog dialog=new AlertDialog.Builder(context).setTitle("桌寵功能").setView(scroll)
            .setNegativeButton("關閉",null).create();
        for (String choice:choices) {
            Button action=new Button(context);
            action.setAllCaps(false);
            action.setText(choice);
            action.setOnClickListener(view->{
                dialog.dismiss();
                selected.accept(choice);
            });
            list.addView(action,new LinearLayout.LayoutParams(-1,-2));
        }
        show(dialog,false,null);
    }

    void settings(PetSettings settings,Runnable applied) {
        LinearLayout form=new LinearLayout(context);
        form.setOrientation(LinearLayout.VERTICAL);
        form.setPadding(dp(16),dp(4),dp(16),dp(8));
        ScrollView scroll=new ScrollView(context);
        scroll.addView(form);
        CheckBox claude=check("使用小克角色",settings.claudePack());
        CheckBox sound=check("播放小克原版音效",settings.motionAudio());
        CheckBox rotate=check("自動輪換動作",settings.autoMotion());
        form.addView(claude);form.addView(sound);form.addView(rotate);
        TextView interval=new TextView(context);
        form.addView(interval);
        SeekBar gap=new SeekBar(context);
        gap.setMax(PetMotion.MAX_SECONDS-PetMotion.MIN_SECONDS);
        gap.setProgress(settings.motionSeconds()-PetMotion.MIN_SECONDS);
        interval.setText(settings.motionSeconds()+" 秒");
        gap.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            public void onStartTrackingTouch(SeekBar bar) {}
            public void onStopTrackingTouch(SeekBar bar) {}
            public void onProgressChanged(SeekBar bar,int value,boolean user) {interval.setText((value+PetMotion.MIN_SECONDS)+" 秒");}
        });
        form.addView(gap);
        Button install=new Button(context);
        TextView hint=new TextView(context);
        form.addView(install);form.addView(hint);
        try {ClaudePetPack.load(context);} catch (Exception unavailable) {install.setEnabled(false);}
        Runnable progress=new Runnable() {
            @Override public void run() {
                long missing=ClaudePetPack.bytes(context,ClaudePetPack.BASE_IDS,true);
                boolean running=ClaudePetPack.installing();
                install.setVisibility(running || missing>0?View.VISIBLE:View.GONE);
                install.setText(running?"暫停下載":"下載基礎包 · "+ClaudePetPack.size(missing));
                hint.setText(running?ClaudePetPack.progressText():ClaudePetPack.error());
                if (running) form.postDelayed(this,450);
            }
        };
        install.setOnClickListener(view->{
            if (ClaudePetPack.installing()) ClaudePetPack.pause();
            else ClaudePetPack.install(context,ClaudePetPack.BASE_IDS);
            form.removeCallbacks(progress);
            progress.run();
        });
        AlertDialog dialog=new AlertDialog.Builder(context).setTitle("桌寵設定").setView(scroll)
            .setNegativeButton("關閉",null).setPositiveButton("套用",null).create();
        dialog.setOnShowListener(v->dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(button->{
            if (claude.isChecked() && !ClaudePetPack.ready(context)) {
                hint.setText("請先下載小克的基礎包。");
                return;
            }
            settings.saveCharacter(claude.isChecked(),sound.isChecked());
            settings.saveMotion(rotate.isChecked(),gap.getProgress()+PetMotion.MIN_SECONDS);
            dialog.dismiss();
            applied.run();
        }));
        show(dialog,false,()->form.removeCallbacks(progress));
        if (dialog.isShowing()) progress.run();
    }

    private CheckBox check(String text,boolean on) {
        CheckBox box=new CheckBox(context);
        box.setText(text);
        box.setChecked(on);
        return box;
    }

    private int dp(int n) {return Math.round(n*context.getResources().getDisplayMetrics().density);}
}
