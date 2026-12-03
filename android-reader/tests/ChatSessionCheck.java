package tw.poepocket.reader;

/** 聊天: action line parsing, history window for the API, persona text. */
final class ChatSessionCheck {
    public static void main(String[] args) {
        ChatSession.Reply plain = ChatSession.parse("水水好～今天想刷什麼？", null);
        expect(plain.action == null && plain.text.equals("水水好～今天想刷什麼？"), "plain reply");
        ChatSession.Reply find = ChatSession.parse("我幫你找找看。\n{\"action\":\"find\",\"text\":\"血量100以上 混抗30 的戒指\"}", null);
        expect("find".equals(find.action) && find.actionText.equals("血量100以上 混抗30 的戒指") && find.text.equals("我幫你找找看。"), "find action");
        ChatSession.Reply price = ChatSession.parse("{\"action\":\"price\",\"text\":\"魔血 國際服\"}", null);
        expect("price".equals(price.action) && price.text.isEmpty(), "action only");
        ChatSession.Reply bad = ChatSession.parse("看看\n{\"action\":\"delete_everything\",\"text\":\"x\"}", null);
        expect(bad.action == null, "unknown action is ignored");
        ChatSession session = new ChatSession();
        session.turns.add(new ChatSession.Turn("assistant", "orphan"));
        for (int i = 0; i < 20; i++) session.turns.add(new ChatSession.Turn(i % 2 == 0 ? "user" : "assistant", "m" + i));
        org.json.JSONArray messages = session.messages();
        expect(messages.length() <= ChatSession.KEEP && messages.optJSONObject(0).optString("role").equals("user"), "window starts with user");
        expect(ChatSession.DEFAULT_PERSONA.contains("Claude") && !ChatSession.DEFAULT_PERSONA.contains("水水") && !ChatSession.ACTIONS.contains("水水"),
            "default persona is neutral (no personal nickname in a shared build)");
        expect(ChatSession.OLD_DEFAULT_PERSONA.contains("水水"), "the old built-in card is kept for installs that used it");
        System.out.println("PASS: chat action lines (find / price only; others ignored), history window, persona card");
    }

    private static void expect(boolean ok, String what) {if (!ok) throw new AssertionError(what);}
}
