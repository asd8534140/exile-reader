package tw.poepocket.reader;

import android.app.Activity;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.LinearLayout;
import android.widget.RadioButton;
import android.widget.RadioGroup;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.TextView;
import android.widget.Spinner;

/** 桌寵設定: look (Claude pet / original dot / own picture), size, opacity, toolbar, bubble. */
public final class PetSettingsActivity extends Activity {
    static final String EXTRA_SECTION="desk_pet_section";
    private static final int PICK=771;
    private static final long MAX_BYTES=8L*1024*1024;
    private PetSettings settings;
    private TextView pictureState;
    private CheckBox usePicture;
    private PetView preview;
    private Spinner character;
    private CheckBox sound;
    private Button packButton;
    private TextView packStatus;
    private boolean packReady, installRequested, packCatalog;
    private final Handler refresh=new Handler(Looper.getMainLooper());
    private final Runnable downloadRefresh=new Runnable() {
        @Override public void run() {
            updatePackStatus();
            refresh.postDelayed(this,800);
        }
    };

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        getWindow().setStatusBarColor(ReaderView.BG);
        getWindow().setNavigationBarColor(ReaderView.BG);
        settings=new PetSettings(this);
        ScrollView scroll=new ScrollView(this);
        scroll.setBackgroundColor(ReaderView.BG);
        LinearLayout form=new LinearLayout(this);
        form.setOrientation(LinearLayout.VERTICAL);
        form.setPadding(dp(16),dp(16),dp(16),dp(16));
        scroll.addView(form);
        setContentView(BackBar.wrap(this,scroll));

        form.addView(label("桌寵設定",23,ReaderView.GOLD));
        form.addView(label("點一下桌寵，會先播放互動動作再打開頭頂選單。長按可開進階選單，拖曳放手後會貼到左右邊。",14,ReaderView.INK));

        form.addView(label("角色",16,ReaderView.GOLD));
        character=new Spinner(this);
        ArrayAdapter<String> characters=new ArrayAdapter<>(this,android.R.layout.simple_spinner_item,
            new String[]{"橘髮女僕","小克（Aboutme Pets）"});
        characters.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        character.setAdapter(characters);
        character.setSelection(settings.claudePack()?1:0);
        form.addView(character);
        sound=check("播放小克的原版音效",settings.motionAudio());
        form.addView(sound);
        packStatus=label("",13,ReaderView.INK);
        form.addView(packStatus);
        packButton=new Button(this);
        packButton.setAllCaps(false);
        try {ClaudePetPack.load(this);packCatalog=true;}
        catch (java.io.IOException | org.json.JSONException ignored) {}
        packButton.setOnClickListener(view->{
            if (ClaudePetPack.installing()) ClaudePetPack.pause();
            else {
                installRequested=true;
                ClaudePetPack.install(this,ClaudePetPack.BASE_IDS);
            }
            updatePackStatus();
        });
        form.addView(packButton);
        TextView credit=label("",13,ReaderView.MUTED);
        credit.setText(android.text.Html.fromHtml("動畫及音效 <a href=\""+ClaudePetPack.SOURCE
            +"\">hunmer/aboutme-pets</a> · 角色原畫 <a href=\"https://github.com/lokicorvus/crosspet\">lokicorvus/crosspet</a>"
            +" · <a href=\""+ClaudePetPack.LICENSE+"\">CC BY-NC-SA 4.0</a>（非商用）",0));
        credit.setLinkTextColor(ReaderView.GOLD);
        credit.setMovementMethod(android.text.method.LinkMovementMethod.getInstance());
        form.addView(credit);

        preview=new PetView(this);
        packReady=ClaudePetPack.ready(this);
        refreshCharacter();
        preview.setOnClickListener(view->preview.playTap(null));
        character.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override public void onItemSelected(AdapterView<?> parent,View view,int position,long id) {refreshCharacter();}
            @Override public void onNothingSelected(AdapterView<?> parent) {}
        });
        sound.setOnCheckedChangeListener((view,on)->refreshCharacter());
        LinearLayout previewRow=new LinearLayout(this);
        previewRow.setGravity(android.view.Gravity.CENTER);
        previewRow.setBackground(roundedLight());
        previewRow.addView(preview,new LinearLayout.LayoutParams(dp(188),dp(120)));
        LinearLayout.LayoutParams previewParams=new LinearLayout.LayoutParams(-1,dp(136));
        previewParams.topMargin=dp(6);
        form.addView(previewRow,previewParams);
        Button bounce=new Button(this);
        bounce.setAllCaps(false);
        bounce.setText("試播點擊動作");
        bounce.setOnClickListener(view->preview.playTap(null));
        form.addView(bounce);
        Button allMotions=new Button(this);
        allMotions.setText("全部動作預覽");
        allMotions.setOnClickListener(view->showMotions());
        form.addView(allMotions);
        CheckBox autoMotion=check("自動輪換動作",settings.autoMotion());
        form.addView(autoMotion);
        TextView motionLabel=label("約每 "+settings.motionSeconds()+" 秒換個動作",14,ReaderView.INK);
        form.addView(motionLabel);
        SeekBar motionSeconds=new SeekBar(this);
        motionSeconds.setMax(PetMotion.MAX_SECONDS-PetMotion.MIN_SECONDS);
        motionSeconds.setProgress(settings.motionSeconds()-PetMotion.MIN_SECONDS);
        motionSeconds.setEnabled(autoMotion.isChecked());
        autoMotion.setOnCheckedChangeListener((view,checked)->motionSeconds.setEnabled(checked));
        motionSeconds.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            public void onProgressChanged(SeekBar bar,int value,boolean fromUser) {
                motionLabel.setText("約每 "+(value+PetMotion.MIN_SECONDS)+" 秒換個動作");
            }
            public void onStartTrackingTouch(SeekBar bar) {}
            public void onStopTrackingTouch(SeekBar bar) {}
        });
        form.addView(motionSeconds);

        CheckBox enabled=check("使用桌寵（取消＝回到原本的「流」小圓點和金色「查」按鈕）",settings.enabled());
        form.addView(enabled);

        form.addView(label("大小",16,ReaderView.GOLD));
        RadioGroup sizes=new RadioGroup(this);
        sizes.setOrientation(RadioGroup.HORIZONTAL);
        String[] names={"小","中","大"};
        RadioButton[] sizeButtons=new RadioButton[3];
        for (int i=0;i<3;i++) {
            sizeButtons[i]=new RadioButton(this);
            sizeButtons[i].setText(names[i]+"（"+PetMath.characterDp(i)+"dp）");
            sizeButtons[i].setTextColor(ReaderView.INK);
            sizeButtons[i].setId(android.view.View.generateViewId());
            sizes.addView(sizeButtons[i]);
        }
        sizes.check(sizeButtons[Math.max(0,Math.min(2,settings.size()))].getId());
        form.addView(sizes);

        TextView alphaLabel=label("透明度："+settings.alphaPercent()+"%",16,ReaderView.GOLD);
        form.addView(alphaLabel);
        SeekBar alpha=new SeekBar(this);
        alpha.setMax(60);
        alpha.setProgress(settings.alphaPercent()-40);
        alpha.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            public void onProgressChanged(SeekBar bar,int value,boolean user) {alphaLabel.setText("透明度："+(value+40)+"%");}
            public void onStartTrackingTouch(SeekBar bar) {}
            public void onStopTrackingTouch(SeekBar bar) {}
        });
        form.addView(alpha);

        CheckBox toolbar=check("顯示下方小工具列（✎ 打字、語音、︿ 選單）",settings.toolbar());
        form.addView(toolbar);
        CheckBox bubble=check("顯示對話泡泡（狀態、AI 讀圖中…）",settings.bubble());
        form.addView(bubble);
        CheckBox maid=check("女僕頭飾與圍裙",settings.maid());
        maid.setOnCheckedChangeListener((view,on)->preview.setMaid(on));
        preview.setMaid(settings.maid());
        form.addView(maid);

        form.addView(label("自訂外觀（只存在這支手機）",16,ReaderView.GOLD));
        form.addView(label("可選 PNG（建議去背）或 GIF／WebP 動圖。圖片只複製到 App 自己的資料夾，不會上傳。",13,ReaderView.MUTED));
        pictureState=label("",13,ReaderView.INK);
        form.addView(pictureState);
        usePicture=check("優先使用自訂圖片",settings.useCustom());
        usePicture.setOnCheckedChangeListener((view,on)->refreshPicture());
        form.addView(usePicture);
        Button pick=new Button(this);
        pick.setAllCaps(false);
        pick.setText("從相簿選圖片");
        pick.setOnClickListener(view->{
            Intent open=new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("image/*")
                .putExtra(Intent.EXTRA_MIME_TYPES,new String[]{"image/png","image/gif","image/webp"});
            try {startActivityForResult(open,PICK);}
            catch (RuntimeException error) {pictureState.setText("這支手機沒有可選圖片的程式。");}
        });
        form.addView(pick);
        Button remove=new Button(this);
        remove.setAllCaps(false);
        remove.setText("刪除自訂圖片，改用所選角色");
        remove.setOnClickListener(view->{
            settings.customFile().delete();
            usePicture.setChecked(false);
            refreshPicture();
        });
        form.addView(remove);
        refreshPicture();

        TextView feedback=label("",14,ReaderView.GOLD);
        form.addView(label("桌寵陪伴",16,ReaderView.GOLD));
        CheckBox chat=check("偶爾閒聊（只在你沒在操作時）",settings.chat());
        form.addView(chat);
        CheckBox lootBubble=check("記入收益時顯示泡泡",settings.lootBubble());
        form.addView(lootBubble);
        CheckBox reminderBubble=check("顯示提醒泡泡（休息、喝水等）",settings.reminderBubble());
        form.addView(reminderBubble);
        Button reminders=new Button(this);
        reminders.setAllCaps(false);
        reminders.setText("管理提醒清單");
        reminders.setOnClickListener(view->new PetReminderManager(this,settings).show());
        form.addView(reminders);
        form.addView(label("泡泡停留秒數（2–10）",13,ReaderView.MUTED));
        android.widget.SeekBar bubbleSec=new android.widget.SeekBar(this);
        bubbleSec.setMax(8);bubbleSec.setProgress((int)(settings.bubbleMs()/1000)-2);
        form.addView(bubbleSec);
        form.addView(label("閒聊間隔分鐘（1–60）",13,ReaderView.MUTED));
        android.widget.SeekBar chatMin=new android.widget.SeekBar(this);
        chatMin.setMax(59);chatMin.setProgress(settings.chatMinutes()-1);
        form.addView(chatMin);
        Button save=new Button(this);
        save.setAllCaps(false);
        save.setText("儲存並套用");
        save.setOnClickListener(view->{
            if (selectedClaude() && !ClaudePetPack.ready(this)) {
                feedback.setText("請先下載小克的基礎包，或在預覽頁下載待機及元氣揮手。");
                return;
            }
            int size=0;
            for (int i=0;i<3;i++) if (sizes.getCheckedRadioButtonId()==sizeButtons[i].getId()) size=i;
            settings.save(enabled.isChecked(),size,alpha.getProgress()+40,toolbar.isChecked(),bubble.isChecked(),
                maid.isChecked(),usePicture.isChecked() && settings.customFile().isFile());
            settings.saveCharacter(selectedClaude(),sound.isChecked());
            settings.saveMotion(autoMotion.isChecked(),motionSeconds.getProgress()+PetMotion.MIN_SECONDS);
            settings.saveCompanion(chat.isChecked(),lootBubble.isChecked(),reminderBubble.isChecked(),bubbleSec.getProgress()+2,chatMin.getProgress()+1);
            if (OverlayService.running()) {
                startService(new Intent(this,OverlayService.class).setAction(PetSettings.RELOAD));
                feedback.setText("已套用到浮窗。");
            } else feedback.setText("已儲存，下次開浮窗時生效。");
        });
        form.addView(save);
        form.addView(feedback);
        if (state==null) {
            String section=getIntent().getStringExtra(EXTRA_SECTION);
            if ("motions".equals(section)) form.post(this::showMotions);
            if ("reminders".equals(section)) form.post(()->new PetReminderManager(this,settings).show());
        }
    }

    private boolean selectedClaude() {return character.getSelectedItemPosition()==1;}

    private void refreshCharacter() {
        boolean claude=selectedClaude();
        preview.setSprite(claude && !packReady?null:PetSprite.open(this,claude,sound.isChecked(),preview::postInvalidate));
        preview.setVisibility(claude && !packReady?View.INVISIBLE:View.VISIBLE);
        preview.configureRotation(false,PetMotion.DEFAULT_SECONDS);
    }

    private void showMotions() {PetMotionPreview.show(this,selectedClaude(),sound.isChecked());}

    private void updatePackStatus() {
        boolean ready=ClaudePetPack.ready(this), installing=ClaudePetPack.installing();
        long missing=ClaudePetPack.bytes(this,ClaudePetPack.BASE_IDS,true);
        packButton.setVisibility(packCatalog && (missing>0 || installing)?View.VISIBLE:View.GONE);
        packButton.setText(installing?"暫停下載":"下載基礎包 · 20 種 · "+ClaudePetPack.size(missing));
        if (!packCatalog) packStatus.setText("找不到小克原版動作清單。");
        else if (installing) packStatus.setText(ClaudePetPack.progressText());
        else if (!ClaudePetPack.error().isEmpty()) packStatus.setText(ClaudePetPack.error());
        else if (missing==0) packStatus.setText("基礎包已安裝，可離線播放。其他動作可在預覽頁下載。");
        else packStatus.setText("首次只需下載基礎包。可在預覽頁單獨下載其他動作或下載全部。");
        if (!installing && missing==0 && installRequested) {
            installRequested=false;
            character.setSelection(1);
        }
        if (packReady!=ready) {
            packReady=ready;
            refreshCharacter();
        }
    }

    @Override protected void onStart() {
        super.onStart();
        refresh.post(downloadRefresh);
    }

    @Override protected void onStop() {
        refresh.removeCallbacks(downloadRefresh);
        preview.silence();
        super.onStop();
    }

    private void refreshPicture() {
        java.io.File file=settings.customFile();
        boolean show=file.isFile() && usePicture.isChecked();
        new Thread(()->{
            android.graphics.drawable.Drawable picture=null;
            if (show) try {picture=PetView.decode(this,file,dp(240));} catch (Exception | OutOfMemoryError ignored) {}
            android.graphics.drawable.Drawable done=picture;
            runOnUiThread(()->{if (!isFinishing()) preview.setCustom(done);});
        },"poe-pet-preview").start();
        pictureState.setText(file.isFile()?"已選圖片（"+Math.max(1,file.length()/1024)+" KB）":"尚未選圖片");
        usePicture.setEnabled(file.isFile());
        if (!file.isFile()) usePicture.setChecked(false);
    }

    @Override protected void onDestroy() {
        if (preview!=null) {preview.setCustom(null);preview.setSprite(null);}
        super.onDestroy();
    }

    @Override protected void onActivityResult(int request,int result,Intent data) {
        super.onActivityResult(request,result,data);
        if (request!=PICK || result!=RESULT_OK || data==null || data.getData()==null) return;
        Uri uri=data.getData();
        java.io.File target=settings.customFile();
        java.io.File temp=new java.io.File(target.getParentFile(),"incoming");
        try {
            target.getParentFile().mkdirs();
            long total=0;
            try (java.io.InputStream in=getContentResolver().openInputStream(uri);
                 java.io.OutputStream out=new java.io.FileOutputStream(temp)) {
                if (in==null) throw new java.io.IOException("無法開啟");
                byte[] buffer=new byte[16384];
                for (int n;(n=in.read(buffer))>0;) {
                    total+=n;
                    if (total>MAX_BYTES) throw new java.io.IOException("圖片超過 8 MB");
                    out.write(buffer,0,n);
                }
            }
            if (!looksLikeImage(temp)) throw new java.io.IOException("只支援 PNG、GIF、WebP");
            if (!temp.renameTo(target)) throw new java.io.IOException("無法儲存");
            usePicture.setChecked(true);
            refreshPicture();
            pictureState.append("，按「儲存並套用」生效");
        } catch (Exception error) {
            temp.delete();
            pictureState.setText("選圖失敗："+(error.getMessage()==null?error.getClass().getSimpleName():error.getMessage()));
        }
    }

    /** PNG, GIF or WebP by signature. */
    static boolean looksLikeImage(java.io.File file) {
        byte[] head=new byte[12];
        try (java.io.InputStream in=new java.io.FileInputStream(file)) {
            if (in.read(head)<12) return false;
        } catch (java.io.IOException error) {return false;}
        return imageSignature(head)!=null;
    }

    static String imageSignature(byte[] h) {
        if (h.length>=8 && (h[0]&0xFF)==0x89 && h[1]=='P' && h[2]=='N' && h[3]=='G') return "png";
        if (h.length>=6 && h[0]=='G' && h[1]=='I' && h[2]=='F' && h[3]=='8') return "gif";
        if (h.length>=12 && h[0]=='R' && h[1]=='I' && h[2]=='F' && h[3]=='F' && h[8]=='W' && h[9]=='E' && h[10]=='B' && h[11]=='P') return "webp";
        return null;
    }

    private android.graphics.drawable.GradientDrawable roundedLight() {
        android.graphics.drawable.GradientDrawable bg=new android.graphics.drawable.GradientDrawable();
        bg.setColor(0xFF3A3029);
        bg.setCornerRadius(dp(10));
        return bg;
    }

    private CheckBox check(String text,boolean on) {
        CheckBox box=new CheckBox(this);
        box.setText(text);
        box.setTextColor(ReaderView.INK);
        box.setChecked(on);
        return box;
    }

    private TextView label(String text,int size,int color) {
        TextView view=new TextView(this);
        view.setText(text);
        view.setTextSize(size);
        view.setTextColor(color);
        view.setPadding(0,dp(8),0,dp(4));
        return view;
    }

    private int dp(int value) {return Math.round(value*getResources().getDisplayMetrics().density);}
}
