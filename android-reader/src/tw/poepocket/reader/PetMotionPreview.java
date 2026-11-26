package tw.poepocket.reader;

import android.content.Context;
import android.app.AlertDialog;
import android.view.Gravity;
import android.view.View;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.Spinner;
import android.widget.ScrollView;
import android.widget.TextView;
import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Play the installed atlas clips by name. Only the active clip's pages are decoded. */
final class PetMotionPreview {
    private PetMotionPreview() {}

    static void show(Context activity,boolean claude,boolean audio) {show(activity,claude,audio,null);}

    static void show(Context activity,boolean claude,boolean audio,PetOverlayDialogs overlay) {
        PetView preview=new PetView(activity);
        PetSprite sprite=claude?PetSprite.openClaude(activity,audio,preview::postInvalidate)
            :PetSprite.open(activity.getAssets(),preview::postInvalidate);
        Map<String,String> labels=labels(activity);
        if (sprite==null || (!sprite.claude() && !labels.keySet().containsAll(sprite.manifest.actions.keySet()))) {
            if (sprite!=null) sprite.close();
            AlertDialog error=new AlertDialog.Builder(activity).setTitle("動作暫時無法播放")
                .setMessage("請檢查選定角色的素材是否已安裝。").setPositiveButton("關閉",null).create();
            if (overlay==null) error.show(); else overlay.show(error,false,null);
            return;
        }
        preview.configureRotation(false,PetMotion.DEFAULT_SECONDS);
        preview.setSprite(sprite);
        List<String> clips=new ArrayList<>(sprite.manifest.actions.keySet());
        List<String> titles=new ArrayList<>();
        for (String id:clips) {
            SpriteManifest.Action clip=sprite.manifest.actions.get(id);
            titles.add(claude?clip.category+" · "+clip.name
                +" · "+ClaudePetPack.size(ClaudePetPack.bytes(activity,java.util.Collections.singletonList(id),false))
                :labels.get(id));
        }

        LinearLayout body=new LinearLayout(activity);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setGravity(Gravity.CENTER_HORIZONTAL);
        int pad=dp(activity,14);
        body.setPadding(pad,pad,pad,0);
        body.addView(preview,new LinearLayout.LayoutParams(dp(activity,176),dp(activity,176)));
        Spinner choices=new Spinner(activity,Spinner.MODE_DROPDOWN);
        ArrayAdapter<String> display=new ArrayAdapter<>(activity,android.R.layout.simple_spinner_item,titles);
        display.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        choices.setAdapter(display);
        body.addView(choices,new LinearLayout.LayoutParams(-1,-2));
        Runnable replay=()->{
            int selection=choices.getSelectedItemPosition();
            if (selection>=0 && !preview.playClip(clips.get(selection),null)) {
                preview.cancelClip();
                preview.silence();
                preview.invalidate();
            }
        };
        Button repeat=new Button(activity);
        repeat.setText("重播");
        repeat.setOnClickListener(view->replay.run());
        body.addView(repeat,new LinearLayout.LayoutParams(-1,-2));
        TextView status=new TextView(activity);
        Button one=new Button(activity), all=new Button(activity), pause=new Button(activity);
        if (claude) {
            body.addView(status,new LinearLayout.LayoutParams(-1,-2));
            body.addView(one,new LinearLayout.LayoutParams(-1,-2));
            body.addView(all,new LinearLayout.LayoutParams(-1,-2));
            pause.setText("暫停下載");
            body.addView(pause,new LinearLayout.LayoutParams(-1,-2));
        }
        ScrollView scroll=new ScrollView(activity);
        scroll.addView(body);
        AlertDialog dialog=new AlertDialog.Builder(activity)
            .setTitle("動作預覽 · "+clips.size()+" 種").setView(scroll).setPositiveButton("關閉",null).create();
        Runnable update=new Runnable() {
            private int revision=-1;
            private long missingTotal;
            private String playingId;
            @Override public void run() {
                if (!claude || !dialog.isShowing()) return;
                int position=choices.getSelectedItemPosition();
                if (position<0) return;
                String id=clips.get(position);
                List<String> selected=java.util.Collections.singletonList(id);
                boolean available=sprite.has(id);
                if (available && !id.equals(playingId)) replay.run();
                playingId=available?id:null;
                repeat.setEnabled(available);
                int version=ClaudePetPack.revision();
                if (revision!=version) {
                    revision=version;
                    missingTotal=ClaudePetPack.bytes(activity,null,true);
                }
                long missing=ClaudePetPack.bytes(activity,selected,true);
                boolean downloading=ClaudePetPack.installing();
                one.setEnabled(missing>0 && !downloading);
                one.setText(missing>0?"下載此動作 · "+ClaudePetPack.size(missing):"此動作已下載");
                all.setEnabled(missingTotal>0 && !downloading);
                all.setText(missingTotal>0?"下載全部剩餘動作 · "+ClaudePetPack.size(missingTotal):"166 種動作已下載");
                pause.setVisibility(downloading?View.VISIBLE:View.GONE);
                String details=available?"可離線播放":"尚未下載";
                for (ClaudePetPack.Entry file:ClaudePetPack.files(selected)) {
                    long bytes=ClaudePetPack.fileProgress(file.path);
                    details+="\n"+(file.path.startsWith("audio/")?"原版音軌 ":"原版圖集 ")+ClaudePetPack.size(file.bytes);
                    if (bytes>0) details+=" · "+(100*bytes/file.bytes)+"%";
                }
                if (downloading) details+="\n"+ClaudePetPack.progressText();
                else if (!ClaudePetPack.error().isEmpty()) details+="\n"+ClaudePetPack.error();
                status.setText(details);
                body.removeCallbacks(this);
                if (downloading) body.postDelayed(this,400);
            }
        };
        choices.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override public void onItemSelected(AdapterView<?> parent,View view,int position,long id) {
                if (!claude || !sprite.has(clips.get(position))) replay.run();
                update.run();
            }
            @Override public void onNothingSelected(AdapterView<?> parent) {}
        });
        if (claude) {
            one.setOnClickListener(view->{
                int position=choices.getSelectedItemPosition();
                if (position>=0) ClaudePetPack.install(activity,java.util.Collections.singletonList(clips.get(position)));
                update.run();
            });
            all.setOnClickListener(view->{
                ClaudePetPack.install(activity,null);
                update.run();
            });
            pause.setOnClickListener(view->{ClaudePetPack.pause();update.run();});
        }
        Runnable release=()->{body.removeCallbacks(update);preview.setSprite(null);};
        if (overlay==null) {
            dialog.setOnDismissListener(ignored->release.run());
            dialog.show();
        } else overlay.show(dialog,false,release);
        update.run();
    }

    private static Map<String,String> labels(Context activity) {
        Map<String,String> labels=new LinkedHashMap<>();
        try (BufferedReader input=new BufferedReader(new InputStreamReader(
                activity.getAssets().open("pet/actions-zh.tsv"),StandardCharsets.UTF_8))) {
            for (String line;(line=input.readLine())!=null;) {
                String[] fields=line.split("\t",2);
                if (fields.length==2) labels.put(fields[0],fields[1]);
            }
        } catch (java.io.IOException ignored) {}
        return labels;
    }

    private static int dp(Context activity,int value) {
        return Math.round(value*activity.getResources().getDisplayMetrics().density);
    }
}
