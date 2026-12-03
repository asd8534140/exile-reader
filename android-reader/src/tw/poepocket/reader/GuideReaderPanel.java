package tw.poepocket.reader;

import android.content.Context;
import android.graphics.Typeface;
import android.view.View;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.Spinner;
import android.widget.TextView;
import java.util.ArrayList;
import java.util.List;

/** A mobile-width reader. The owner supplies the existing browser, paste and PoB handlers. */
final class GuideReaderPanel extends LinearLayout {
    interface Actions {
        void openOriginal(String url);
        void importPob(String codeOrLink);
        default void importGuideStage(String codeOrLink,String heading) {importPob(codeOrLink);}
        void pasteOriginal();
        void saveReading(GuideProgress.Saved saved);
    }

    private final GuideDocument document;
    private final Actions actions;
    private final LinearLayout body;
    private int selected;
    private boolean favorite;

    GuideReaderPanel(Context context,GuideDocument document,GuideProgress.Saved previous,Actions actions) {
        super(context);
        this.document=document;
        this.actions=actions;
        setOrientation(VERTICAL);
        boolean sameSource=previous!=null && document.source!=null && previous.source.url.equals(document.source.url);
        selected=sameSource?Math.min(previous.stage, Math.max(0,document.stages.size()-1)):0;
        favorite=sameSource && previous.favorite;
        addView(text(document.title.isEmpty()?"攻略閱讀":document.title,20,true));
        List<String> metadata=new ArrayList<>();
        if (document.source!=null) metadata.add(document.source.provider.label);
        if (!document.author.isEmpty()) metadata.add(document.author);
        if (!document.gameVersion.isEmpty()) metadata.add(document.gameVersion);
        if (document.updated!=null) metadata.add(document.updated.toString());
        if (!metadata.isEmpty()) addView(text(String.join(" · ",metadata),13,false));
        if (document.source!=null) {
            addView(button("在原站看攻略與階段",()->actions.openOriginal(document.source.url)));
            Button saved=button(favorite?"已收藏":"收藏攻略",()->{});
            saved.setOnClickListener(view->{
                favorite=!favorite;
                if (!remember()) favorite=!favorite;
                saved.setText(favorite?"已收藏":"收藏攻略");
            });
            addView(saved);
        }
        if (document.stages.isEmpty()) {
            addView(text("可在原站查看完整攻略，或貼上要在這裡閱讀的文字。用 ## 標題分隔階段。",14,false));
        } else {
            Spinner stages=new Spinner(context);
            stages.setContentDescription("選擇攻略階段");
            List<String> labels=new ArrayList<>();
            for (GuideDocument.Stage stage:document.stages) labels.add(stage.heading);
            ArrayAdapter<String> adapter=new ArrayAdapter<>(context,android.R.layout.simple_spinner_item,labels);
            adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
            stages.setAdapter(adapter);
            stages.setSelection(selected);
            stages.setOnItemSelectedListener(new android.widget.AdapterView.OnItemSelectedListener() {
                @Override public void onItemSelected(android.widget.AdapterView<?> parent,View item,int position,long id) {
                    if (position==selected) return;
                    selected=position;
                    remember();
                    showStage();
                }
                @Override public void onNothingSelected(android.widget.AdapterView<?> parent) {}
            });
            addView(stages);
        }
        addView(button(document.stages.isEmpty()?"貼上攻略文字":"更新本機攻略文字",actions::pasteOriginal));
        body=new LinearLayout(context);
        body.setOrientation(VERTICAL);
        addView(body);
        showStage();
    }

    private void showStage() {
        body.removeAllViews();
        if (document.stages.isEmpty()) {
            if (document.source!=null && document.source.provider==GuideDocument.Provider.POBBIN) {
                body.addView(button("匯入這個 PoB",()->actions.importPob(document.source.url)));
            }
            return;
        }
        GuideDocument.Stage stage=document.stages.get(selected);
        section("作者原文",stage.original,true);
        if (!stage.translation.isEmpty()) section("繁中翻譯",stage.translation,false);
        String pob=document.confirmedPob(selected);
        if (pob!=null) body.addView(button("匯入此階段 PoB",()->actions.importGuideStage(pob,stage.heading)));
        else body.addView(text("這個階段尚無已確認的 PoB 分享碼。",13,false));
    }

    private void section(String label,String contents,boolean visible) {
        if (contents.trim().isEmpty()) return;
        TextView text=text(contents,15,false);
        text.setTextIsSelectable(true);
        text.setLineSpacing(2,1.08f);
        text.setVisibility(visible?VISIBLE:GONE);
        Button toggle=button((visible?"收合 ":"展開 ")+label,()->{});
        toggle.setOnClickListener(view->{
            boolean show=text.getVisibility()!=VISIBLE;
            text.setVisibility(show?VISIBLE:GONE);
            toggle.setText((show?"收合 ":"展開 ")+label);
        });
        body.addView(toggle);
        body.addView(text);
    }

    private boolean remember() {
        if (document.source==null) return true;
        try {
            actions.saveReading(new GuideProgress.Saved(document.source,selected,favorite));
            return true;
        } catch (IllegalStateException error) {
            android.widget.Toast.makeText(getContext(),"暫時無法儲存閱讀位置，請檢查收藏空間。",android.widget.Toast.LENGTH_SHORT).show();
            return false;
        }
    }

    private TextView text(String value,int size,boolean bold) {
        TextView view=new TextView(getContext());
        view.setText(value);
        view.setTextColor(ReaderView.INK);
        view.setTextSize(size);
        if (bold) view.setTypeface(Typeface.DEFAULT,Typeface.BOLD);
        return view;
    }

    private Button button(String label,Runnable run) {
        Button button=new Button(getContext());
        button.setAllCaps(false);
        button.setText(label);
        button.setOnClickListener(view->run.run());
        return button;
    }
}
