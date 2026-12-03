package tw.poepocket.reader;

import android.app.Activity;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;

/** A visible 「← 上一頁」 on top of a settings page (the system back gesture is easy to miss, and the floating window has none). */
final class BackBar {
    private BackBar() {}

    static View wrap(Activity activity,View content) {
        float d=activity.getResources().getDisplayMetrics().density;
        LinearLayout root=new LinearLayout(activity);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(ReaderView.BG);
        Button back=new Button(activity);
        back.setAllCaps(false);
        back.setText("←  上一頁");
        back.setTextSize(16);
        back.setTextColor(ReaderView.GOLD);
        back.setGravity(android.view.Gravity.CENTER_VERTICAL|android.view.Gravity.START);
        back.setPadding(Math.round(14*d),0,Math.round(14*d),0);
        android.graphics.drawable.GradientDrawable bg=new android.graphics.drawable.GradientDrawable();
        bg.setColor(0xFF2A1C19);
        bg.setCornerRadius(10*d);
        bg.setStroke(Math.round(d),0xFFB76C44);
        back.setBackground(bg);
        back.setOnClickListener(view->activity.finish());
        LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(-2,Math.round(44*d));
        p.setMargins(Math.round(12*d),Math.round(10*d),0,Math.round(4*d));
        root.addView(back,p);
        root.addView(content,new LinearLayout.LayoutParams(-1,0,1));
        return root;
    }
}
