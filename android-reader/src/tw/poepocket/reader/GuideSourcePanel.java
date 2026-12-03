package tw.poepocket.reader;

import android.content.Context;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.PopupMenu;
import android.widget.TextView;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

/** Public-page loading and one-at-a-time variant navigation for the native guide reader. */
final class GuideSourcePanel extends LinearLayout {
    private ExecutorService worker;
    private final GuideReaderPanel.Actions actions;
    private GuideDocument.Source current;
    private GuideAutoReader.Read lastRead;
    private Future<?> request;
    private int ticket;

    GuideSourcePanel(Context context,GuideDocument.Source source,GuideReaderPanel.Actions actions) {
        super(context);
        this.current=source;
        this.actions=actions;
        setOrientation(VERTICAL);
    }

    @Override protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        worker=Executors.newSingleThreadExecutor();
        if (lastRead!=null && lastRead.document.source.url.equals(current.url)) show(lastRead);
        else load(current);
    }

    private void load(GuideDocument.Source source) {
        current=source;
        if (request!=null) request.cancel(true);
        int expected=++ticket;
        removeAllViews();
        if (source.provider!=GuideDocument.Provider.MOBALYTICS) {failed(source);return;}
        status("正在讀取所選攻略階段…");
        request=worker.submit(()->{
            try {
                GuideAutoReader.Read read=GuideAutoReader.fetch(source);
                post(()->{if (ticket==expected && isAttachedToWindow()) show(read);});
            } catch (Exception blocked) {
                post(()->{if (ticket==expected && isAttachedToWindow()) failed(source);});
            }
        });
    }

    private void show(GuideAutoReader.Read read) {
        lastRead=read;
        removeAllViews();
        GuideProgress.Saved saved=previous(read.document.source);
        if (!read.variants.isEmpty()) {
            Button choice=new Button(getContext());
            choice.setAllCaps(false);
            choice.setText("切換攻略階段");
            choice.setOnClickListener(view->{
                java.util.List<String> labels=new java.util.ArrayList<>();
                int now=-1;
                for (GuideAutoReader.Variant variant:read.variants) {if (variant.selected) now=labels.size();labels.add(variant.title);}
                InlineMenu.show(choice,labels,now,i->{
                    GuideAutoReader.Variant variant=read.variants.get(i);
                    if (!variant.selected) load(variant.target);
                });
            });
            addView(choice);
        }
        addView(new GuideReaderPanel(getContext(),read.document,saved,actions));
    }

    private void failed(GuideDocument.Source source) {
        removeAllViews();
        status("這個來源目前可從原站閱讀，也可主動貼入文字。");
        GuideDocument blank=GuideDocument.fromPaste(source,null,null,null,null,"");
        addView(new GuideReaderPanel(getContext(),blank,previous(source),actions));
    }

    private GuideProgress.Saved previous(GuideDocument.Source source) {
        if (source!=null) for (GuideProgress.Saved saved : GuideProgress.list(getContext())) {
            if (saved.source.url.equals(source.url)) return saved;
        }
        return null;
    }

    private void status(String text) {
        TextView view=new TextView(getContext());
        view.setTextColor(ReaderView.INK);
        view.setText(text);
        addView(view);
    }

    @Override protected void onDetachedFromWindow() {
        ticket++;
        if (request!=null) request.cancel(true);
        if (worker!=null) worker.shutdownNow();
        super.onDetachedFromWindow();
    }
}
