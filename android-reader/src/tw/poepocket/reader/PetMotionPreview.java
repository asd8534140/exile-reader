package tw.poepocket.reader;

import android.app.Activity;
import android.app.AlertDialog;
import android.view.Gravity;
import android.view.View;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.Spinner;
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

    static void show(Activity activity,boolean claude,boolean audio) {
        PetView preview=new PetView(activity);
        PetSprite sprite=PetSprite.open(activity,claude,audio,preview::postInvalidate);
        Map<String,String> labels=labels(activity);
        if (sprite==null || (claude && !sprite.claude()) || (!sprite.claude() && !labels.keySet().containsAll(sprite.manifest.actions.keySet()))) {
            if (sprite!=null) sprite.close();
            new AlertDialog.Builder(activity).setTitle("動作暫時無法播放")
                .setMessage("請檢查選定角色的素材是否已安裝。").setPositiveButton("關閉",null).show();
            return;
        }
        preview.configureRotation(false,PetMotion.DEFAULT_SECONDS);
        preview.setSprite(sprite);
        List<String> clips=new ArrayList<>(sprite.manifest.actions.keySet());
        List<String> titles=new ArrayList<>();
        for (String id:clips) {
            SpriteManifest.Action clip=sprite.manifest.actions.get(id);
            titles.add(sprite.claude()?clip.category+" · "+clip.name:labels.get(id));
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
                android.widget.Toast.makeText(activity,"這個動作暫時無法讀取",android.widget.Toast.LENGTH_SHORT).show();
            }
        };
        choices.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override public void onItemSelected(AdapterView<?> parent,View view,int position,long id) {replay.run();}
            @Override public void onNothingSelected(AdapterView<?> parent) {}
        });
        Button repeat=new Button(activity);
        repeat.setText("重播");
        repeat.setOnClickListener(view->replay.run());
        body.addView(repeat,new LinearLayout.LayoutParams(-1,-2));
        AlertDialog dialog=new AlertDialog.Builder(activity)
            .setTitle("動作預覽 · "+clips.size()+" 種").setView(body).setPositiveButton("關閉",null).create();
        dialog.setOnDismissListener(ignored->preview.setSprite(null));
        dialog.show();
    }

    private static Map<String,String> labels(Activity activity) {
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

    private static int dp(Activity activity,int value) {
        return Math.round(value*activity.getResources().getDisplayMetrics().density);
    }
}
