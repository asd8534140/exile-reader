package tw.poepocket.reader;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;
import android.widget.Toast;
import java.io.InputStream;

/**
 * 匯入使用者自己的 PoB 繁中語言包（天賦 tree.json 或整個 ZIP）：只開系統檔案選擇器、讀那一個檔，檢查通過才存進 App 私有資料夾。
 * 不連網、不上傳；浮窗沒有 Activity 可接結果，所以用這個透明的小頁面。
 */
public final class PobZhImportActivity extends Activity {
    private static final int PICK=7301;

    @Override protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        if (saved!=null) return;
        Intent pick=new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*")
            .putExtra(Intent.EXTRA_MIME_TYPES,new String[]{"application/json","application/zip","application/octet-stream","text/plain"});
        try {startActivityForResult(pick,PICK);}
        catch (RuntimeException none) {Toast.makeText(this,"找不到檔案選擇器",Toast.LENGTH_SHORT).show();finish();}
    }

    @Override protected void onActivityResult(int request,int result,Intent data) {
        super.onActivityResult(request,result,data);
        if (request!=PICK || result!=RESULT_OK || data==null || data.getData()==null) {finish();return;}
        android.net.Uri uri=data.getData();
        android.content.Context app=getApplicationContext();
        new Thread(()->{
            String message;
            try (InputStream in=getContentResolver().openInputStream(uri)) {
                message=in==null?"讀不到這個檔案":PobZhPack.importFile(app,in);
            } catch (Exception error) {message="讀不到這個檔案："+error.getClass().getSimpleName();}
            String shown=message;
            runOnUiThread(()->{Toast.makeText(app,shown,Toast.LENGTH_LONG).show();finish();});
        }).start();
    }
}
