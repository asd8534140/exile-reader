package tw.poepocket.reader;

import android.content.Context;
import org.json.JSONArray;
import org.json.JSONObject;
import java.util.ArrayList;
import java.util.List;

/**
 * 聊天: talk with Claude (the user's own key, Haiku). The persona card is editable in AI 設定.
 * A reply may end with one JSON line asking the app to do something (price check / trade search);
 * the app only shows it as a button, the user decides.
 */
final class ChatSession {
    static final String PREFS="chat";
    /** Neutral default for everyone (朋友版, Work #7241484951): no personal nickname; the player writes their own in AI 設定. */
    static final String DEFAULT_PERSONA=
        "你是 Claude，住在使用者手機上「流亡查閱器」浮窗裡的桌寵助手，直接用「你」稱呼使用者。\n"
        +"使用者在手機用 GeForce NOW 玩 Path of Exile 1（3.30，台服與國際服）。回答用繁體中文、口語、簡短（通常 1～4 句）。\n"
        +"不確定的遊戲資料就說不確定，不要編造數值。";
    /** The card this app shipped before 1.28.21; an install that had it in use keeps it (see {@link #keepOldDefault}). */
    static final String OLD_DEFAULT_PERSONA=
        "你是 Claude，住在使用者手機上「流亡查閱器」浮窗裡的桌寵助手。使用者暱稱「水水」，請這樣稱呼對方。\n"
        +"使用者在手機用 GeForce NOW 玩 Path of Exile 1（3.30，台服與國際服）。回答用繁體中文、口語、簡短（通常 1～4 句）。\n"
        +"不確定的遊戲資料就說不確定，不要編造數值。";
    static final String ACTIONS=
        "\n\n如果使用者想查價或找東西買，你可以在回覆最後另起一行，只寫一個 JSON（不要放在程式碼區塊）："
        +"{\"action\":\"price\",\"text\":\"物品名稱（可加 國際服）\"} 或 {\"action\":\"find\",\"text\":\"一句搜尋條件，例如 血量100以上 混抗30 的戒指\"}。"
        +"App 會顯示成按鈕讓使用者自己決定要不要執行。沒有需要就不要寫。";

    /**
     * An update over an install that used the old built-in card (nothing saved, installed before this version) keeps it as its own
     * saved card, so nothing changes for that player; a new install starts neutral. Runs once.
     */
    static void keepOldDefault(Context context) {
        android.content.SharedPreferences p=context.getSharedPreferences(PREFS,Context.MODE_PRIVATE);
        if (p.getBoolean("persona_migrated",false)) return;
        boolean updated=false;
        try {
            android.content.pm.PackageInfo info=context.getPackageManager().getPackageInfo(context.getPackageName(),0);
            updated=info.firstInstallTime<info.lastUpdateTime;
        } catch (android.content.pm.PackageManager.NameNotFoundException impossible) {/* treat as new */}
        android.content.SharedPreferences.Editor e=p.edit().putBoolean("persona_migrated",true);
        if (updated && p.getString("persona","").trim().isEmpty()) e.putString("persona",OLD_DEFAULT_PERSONA);
        e.apply();
    }
    static final int KEEP=16;

    static final class Turn {
        final String role, text;
        Turn(String role,String text) {this.role=role;this.text=text;}
    }

    static final class Reply {
        final String text, action, actionText;
        final ClaudeVision.Result usage;
        Reply(String text,String action,String actionText,ClaudeVision.Result usage) {
            this.text=text;this.action=action;this.actionText=actionText;this.usage=usage;
        }
    }

    final List<Turn> turns=new ArrayList<>();

    static String persona(Context context) {
        keepOldDefault(context);
        String saved=context.getSharedPreferences(PREFS,Context.MODE_PRIVATE).getString("persona","");
        return saved.trim().isEmpty()?DEFAULT_PERSONA:saved;
    }

    static void savePersona(Context context,String text) {
        context.getSharedPreferences(PREFS,Context.MODE_PRIVATE).edit().putString("persona",text.trim()).apply();
    }

    /** The last {@link #KEEP} turns as API messages (starts with a user turn). */
    JSONArray messages() {
        JSONArray out=new JSONArray();
        int from=Math.max(0,turns.size()-KEEP);
        while (from<turns.size() && !turns.get(from).role.equals("user")) from++;
        try {
            for (int i=from;i<turns.size();i++) out.put(new JSONObject().put("role",turns.get(i).role).put("content",turns.get(i).text));
        } catch (org.json.JSONException impossible) {throw new IllegalStateException(impossible);}
        return out;
    }

    /** Splits a trailing action line off the reply text. */
    static Reply parse(String raw,ClaudeVision.Result usage) {
        String text=raw==null?"":raw.trim();
        int cut=text.lastIndexOf('\n');
        String last=(cut<0?text:text.substring(cut+1)).trim();
        if (last.startsWith("{") && last.endsWith("}")) {
            try {
                JSONObject json=new JSONObject(last);
                String action=json.optString("action"), what=json.optString("text").trim();
                if ((action.equals("price") || action.equals("find")) && !what.isEmpty())
                    return new Reply(cut<0?"":text.substring(0,cut).trim(),action,what,usage);
            } catch (org.json.JSONException ignored) {}
        }
        return new Reply(text,null,null,usage);
    }

    /** Network call (background thread). Adds the user turn and, on success, the reply. */
    Reply send(Context context,String message) throws java.io.IOException {
        ClaudeKey key=new ClaudeKey(context);
        String apiKey;
        try {apiKey=key.read();} catch (Exception bad) {apiKey=null;}
        if (apiKey==null) throw new java.io.IOException("尚未設定 Anthropic 金鑰（主畫面「AI 設定」）");
        turns.add(new Turn("user",message));
        try {
            ClaudeVision.Result result=ClaudeVision.chat(apiKey,ClaudeKey.HAIKU,persona(context)+ACTIONS,messages(),800);
            Reply reply=parse(result.text,result);
            turns.add(new Turn("assistant",result.text.trim().isEmpty()?"（沒有回覆）":result.text.trim()));
            return reply;
        } catch (java.io.IOException error) {
            turns.remove(turns.size()-1);
            throw error;
        }
    }
}
