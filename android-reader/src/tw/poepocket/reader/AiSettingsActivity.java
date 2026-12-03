package tw.poepocket.reader;

import android.app.Activity;
import android.content.ClipboardManager;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;

/**
 * 完整 App 的「設定 → AI 設定」：買裝用的 AI 供應商、各家鑰匙與模型、記住的寫法（內容見 {@link AiSettingsPanel}，懸浮視窗裡也是同一塊）。
 * 截圖 AI 查價的 Claude 金鑰在「設定 → 截圖 AI 查價」（ClaudeSettingsActivity）。
 */
public final class AiSettingsActivity extends Activity {
    private AiSettingsPanel panel;

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        getWindow().setStatusBarColor(ReaderView.BG);
        getWindow().setNavigationBarColor(ReaderView.BG);
        getWindow().addFlags(android.view.WindowManager.LayoutParams.FLAG_SECURE);
        ScrollView scroll=new ScrollView(this);
        scroll.setBackgroundColor(ReaderView.BG);
        LinearLayout form=new LinearLayout(this);
        form.setOrientation(LinearLayout.VERTICAL);
        int pad=Math.round(16*getResources().getDisplayMetrics().density);
        form.setPadding(pad,pad,pad,pad);
        form.setFocusableInTouchMode(true);
        scroll.addView(form);
        setContentView(BackBar.wrap(this,scroll));
        panel=new AiSettingsPanel(this,new AiSettingsPanel.Host() {
            public void focus(EditText field) {}
            public void paste(java.util.function.Consumer<String> got) {
                ClipboardManager clipboard=getSystemService(ClipboardManager.class);
                CharSequence text=null;
                try {
                    if (clipboard!=null && clipboard.hasPrimaryClip() && clipboard.getPrimaryClip().getItemCount()>0)
                        text=clipboard.getPrimaryClip().getItemAt(0).coerceToText(AiSettingsActivity.this);
                } catch (RuntimeException ignored) {}
                got.accept(text==null?"":text.toString());
            }
            public void openUrl(String url) {startActivity(new Intent(Intent.ACTION_VIEW,Uri.parse(url)));}
        });
        form.addView(panel);
    }

    @Override protected void onResume() {
        super.onResume();
        if (panel!=null) panel.showRules();
    }
}
