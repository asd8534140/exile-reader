package tw.poepocket.reader;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;
import android.widget.Toast;

/** Accepts item text shared from Steam (or any app) and hands it to the floating reader. */
public final class ShareReceiverActivity extends Activity {
    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        Intent intent=getIntent();
        CharSequence text=intent==null?null:intent.getCharSequenceExtra(Intent.EXTRA_TEXT);
        if (text!=null && ItemText.looksLikeItem(text.toString())) {
            ItemText.offer(text.toString(),"Android 分享");
            if (!OverlayService.running()) {
                startActivity(new Intent(this,MainActivity.class).putExtra(MainActivity.SHOW_ITEM,true)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK|Intent.FLAG_ACTIVITY_CLEAR_TOP));
            } else Toast.makeText(this,"已送到浮窗查價",Toast.LENGTH_SHORT).show();
        } else Toast.makeText(this,"分享的文字不是 POE 物品文字",Toast.LENGTH_LONG).show();
        finish();
    }
}
