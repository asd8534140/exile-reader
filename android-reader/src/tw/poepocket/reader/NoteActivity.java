package tw.poepocket.reader;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.graphics.Typeface;
import android.net.Uri;
import android.os.Bundle;
import android.text.InputFilter;
import android.text.InputType;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.UUID;

public final class NoteActivity extends Activity {
    static final int EDIT_REQUEST = 301;
    static final String NOTE_ID = "note_id";
    private static final int PICK_IMAGE = 302;
    private PersonalEntries entries;
    private PersonalEntries.Note original;
    private EditText title;
    private EditText keywords;
    private EditText body;
    private TextView imageStatus;
    private Button removeImage;
    private TextView status;
    private String image = "";

    @Override protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        entries = new PersonalEntries(this);
        original = entries.get(getIntent().getStringExtra(NOTE_ID));
        image = saved!=null?saved.getString("image",""):(original==null?"":original.image);

        LinearLayout screen = new LinearLayout(this);
        screen.setOrientation(LinearLayout.VERTICAL);
        screen.setPadding(dp(14),dp(12),dp(14),dp(10));
        screen.setBackgroundColor(ReaderView.BG);
        TextView heading = text(original==null?"新增自訂資料":"編輯自訂資料",23);
        heading.setTypeface(Typeface.DEFAULT,Typeface.BOLD);
        screen.addView(heading);
        status = text("",14);
        status.setTextColor(ReaderView.GOLD);
        screen.addView(status);

        ScrollView scroll = new ScrollView(this);
        LinearLayout form = new LinearLayout(this);
        form.setOrientation(LinearLayout.VERTICAL);
        form.setFocusableInTouchMode(true);
        scroll.addView(form);
        screen.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));

        title = field(form,"名稱","例如：密教表",100,false);
        keywords = field(form,"搜尋別名（選填）","例如：密教、西拉克",220,false);
        body = field(form,"文字內容（選填）","可貼上筆記或表格文字",24000,true);
        title.setText(saved!=null?saved.getString("title",""):(original==null?"":original.title));
        keywords.setText(saved!=null?saved.getString("keywords",""):(original==null?"":original.keywords));
        body.setText(saved!=null?saved.getString("body",""):(original==null?"":original.body));

        LinearLayout imageActions = new LinearLayout(this);
        imageActions.addView(button("加入表格圖片",this::pickImage));
        removeImage = button("移除圖片",()->{image="";updateImageStatus();});
        imageActions.addView(removeImage);
        form.addView(imageActions);
        imageStatus = text("",14);
        form.addView(imageStatus);
        updateImageStatus();

        LinearLayout footer = new LinearLayout(this);
        if (original!=null) footer.addView(button("刪除",()->new AlertDialog.Builder(this)
            .setMessage("刪除「"+original.title+"」？")
            .setNegativeButton("取消",null)
            .setPositiveButton("刪除",(dialog,choice)->{entries.delete(original);done();}).show()));
        footer.addView(button("取消",this::finish));
        footer.addView(button("儲存",this::save),new LinearLayout.LayoutParams(0,dp(50),1));
        screen.addView(footer);
        setContentView(screen);
        form.requestFocus();
    }

    private int dp(int value) {
        return Math.round(value*getResources().getDisplayMetrics().density);
    }

    private TextView text(String value, int size) {
        TextView view = new TextView(this);
        view.setText(value);
        view.setTextSize(size);
        view.setTextColor(ReaderView.INK);
        return view;
    }

    private Button button(String value, Runnable action) {
        Button button = new Button(this);
        button.setAllCaps(false);
        button.setText(value);
        button.setOnClickListener(view->action.run());
        return button;
    }

    private EditText field(LinearLayout form, String label, String hint, int length, boolean multiline) {
        TextView caption = text(label,15);
        caption.setPadding(0,dp(11),0,0);
        form.addView(caption);
        EditText input = new EditText(this);
        input.setId(android.view.View.generateViewId());
        caption.setLabelFor(input.getId());
        input.setHint(hint);
        input.setTextSize(16);
        input.setSingleLine(!multiline);
        input.setInputType(InputType.TYPE_CLASS_TEXT | (multiline?InputType.TYPE_TEXT_FLAG_MULTI_LINE:0));
        input.setFilters(new InputFilter[]{new InputFilter.LengthFilter(length)});
        if (multiline) {
            input.setMinLines(4);
            input.setMaxLines(12);
            input.setGravity(android.view.Gravity.TOP|android.view.Gravity.START);
        }
        form.addView(input,new LinearLayout.LayoutParams(-1,-2));
        return input;
    }

    @SuppressWarnings("deprecation")
    private void pickImage() {
        Intent pick = new Intent(Intent.ACTION_OPEN_DOCUMENT)
            .addCategory(Intent.CATEGORY_OPENABLE)
            .setType("image/*")
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION|Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION);
        try { startActivityForResult(pick,PICK_IMAGE); }
        catch (android.content.ActivityNotFoundException error) {status.setText("這台裝置目前沒有可用的圖片選取器。");}
    }

    @Override protected void onActivityResult(int request, int result, Intent data) {
        super.onActivityResult(request,result,data);
        if (request!=PICK_IMAGE || result!=RESULT_OK || data==null || data.getData()==null) return;
        Uri uri = data.getData();
        if (!"content".equals(uri.getScheme())) {
            status.setText("請選擇手機圖片。");
            return;
        }
        image = uri.toString();
        status.setText("");
        updateImageStatus();
    }

    private void updateImageStatus() {
        boolean hasImage = !image.isEmpty();
        removeImage.setEnabled(hasImage);
        imageStatus.setText(hasImage?"已加入 1 張圖片":"尚未加入圖片");
    }

    private void save() {
        String name = title.getText().toString().trim();
        String content = body.getText().toString().trim();
        if (name.isEmpty()) { title.setError("請輸入名稱"); return; }
        if (content.isEmpty() && image.isEmpty()) { status.setText("請輸入文字，或加入一張圖片。"); return; }
        if (!image.isEmpty() && (original==null || !image.equals(original.image))) {
            try {getContentResolver().takePersistableUriPermission(Uri.parse(image),Intent.FLAG_GRANT_READ_URI_PERMISSION);}
            catch (SecurityException error) {
                status.setText("這個來源無法保留圖片讀取權限，請從手機檔案重新選取。");
                return;
            }
        }
        String id = original==null?UUID.randomUUID().toString():original.id;
        entries.save(new PersonalEntries.Note(id,name,keywords.getText().toString().trim(),content,image));
        done();
    }

    private void done() {
        setResult(RESULT_OK);
        finish();
    }

    @Override protected void onSaveInstanceState(Bundle out) {
        out.putString("title",title.getText().toString());
        out.putString("keywords",keywords.getText().toString());
        out.putString("body",body.getText().toString());
        out.putString("image",image);
        super.onSaveInstanceState(out);
    }
}
