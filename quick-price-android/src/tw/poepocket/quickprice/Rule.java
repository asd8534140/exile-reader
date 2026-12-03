package tw.poepocket.quickprice;

/** 一條永久記憶：玩家的寫法（簡寫／錯字）＝ 台服官方名稱。 */
final class Rule {
    static final String ITEM = "item";
    static final String STAT = "stat";

    final String source;   // 玩家原本的寫法，例如「免腐血」
    final String target;   // 台服官方名稱，例如「腐化之血對你沒有影響」
    final String kind;     // item＝裝備名稱、stat＝詞綴
    final String type;     // 詞綴類型（implicit、explicit…），裝備則為空

    Rule(String source, String target, String kind, String type) {
        this.source = source.trim();
        this.target = target;
        this.kind = kind;
        this.type = type == null ? "" : type;
    }

    String key() { return Dictionary.nameKey(source); }

    String describe() {
        return source + " ＝ " + target + "（" + (ITEM.equals(kind) ? "裝備" : Plan.typeLabel(type)) + "）";
    }
}
