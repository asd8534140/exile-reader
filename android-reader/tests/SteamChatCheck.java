package tw.poepocket.reader;

import org.json.JSONObject;
import java.util.List;
import java.util.Map;

/** Offline checks of SteamWebChat response handling (shapes of the web chat API responses). */
public final class SteamChatCheck {
    public static void main(String[] args) throws Exception {
        Map<Long,Long> sessions=SteamWebChat.activeSessions(new JSONObject(
            "{\"response\":{\"message_sessions\":[{\"accountid_friend\":111,\"last_message\":1700000100,\"unread_message_count\":1},"
            +"{\"accountid_friend\":222,\"last_message\":1700000050}],\"timestamp\":1700000200}}"));
        expect(sessions.size()==2 && sessions.get(111L)==1700000100L,"active sessions");
        expect(SteamWebChat.activeSessions(new JSONObject("{\"response\":{}}")).isEmpty(),"no sessions");
        String item="物品種類: 可堆疊通貨\n稀有度: 通貨\n高階異能灰燼\n--------\n堆疊數量: 1 / 10\n--------\n說明 \\[x\\]";
        JSONObject recent=new JSONObject().put("response",new JSONObject().put("messages",new org.json.JSONArray()
            .put(new JSONObject().put("accountid",111).put("timestamp",1700000100).put("ordinal",1).put("message","second"))
            .put(new JSONObject().put("accountid",111).put("timestamp",1700000100).put("ordinal",0).put("message",item))
            .put(new JSONObject().put("accountid",999).put("timestamp",1700000100).put("message","my own reply"))
            .put(new JSONObject().put("accountid",111).put("timestamp",1699999999).put("message","old"))));
        List<String> got=SteamWebChat.newMessages(recent,111,1700000000);
        expect(got.size()==2,"only friend's new messages ("+got.size()+")");
        expect(got.get(0).endsWith("說明 [x]") && got.get(1).equals("second"),"order by ordinal and bracket unescape");
        expect(ItemText.looksLikeItem(got.get(0)) && ItemText.looksComplete(got.get(0)),"multi-line item text kept intact");
        expect(SteamWebChat.STEAMID64_BASE+111==76561197960265839L,"steamid64 from account id");
        String jwt="eyJhbGciOiJFZERTQSJ9.eyJzdWIiOiI3NjU2MTE5OCJ9.c2ln";
        expect(SteamWebChat.loginJwt("sessionid=abc; steamLoginSecure=76561198000000000%7C%7C"+jwt+"; timezoneOffset=28800,0").equals(jwt),
            "JWT from steamLoginSecure cookie");
        expect(SteamWebChat.loginJwt("sessionid=abc").isEmpty() && SteamWebChat.loginJwt(null).isEmpty(),"no login cookie");
        System.out.println("PASS: Steam web chat parsing");
    }
    private static void expect(boolean ok,String stage) {
        if (!ok) throw new AssertionError(stage);
        System.out.println("  ok  "+stage);
    }
}
