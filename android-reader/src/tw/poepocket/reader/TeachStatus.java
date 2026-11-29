package tw.poepocket.reader;

import java.util.ArrayList;
import java.util.List;
import org.json.JSONArray;
import org.json.JSONObject;

/**
 * 教學進度（GPT #7248227732-4）：聊天室案件（Worker /api/cases）加上 App 這邊的狀態，算出走到哪一步：
 * 待提案 → 待玩家確認 → 待驗證 → 已發布 → 已同步 → 實際解析通過。
 * 前四步看聊天室；「已同步」看 App 匯入的規則包裡有沒有同一條規則；「實際解析通過」看 App 的解析核心拿這句話真的用到它。
 * 線外的結局（隔離、核心本來就懂、已撤銷）不排進六步。純函式，離線可測（TeachLoopCheck）。
 */
final class TeachStatus {
    static final String[] STAGES={"待提案","待玩家確認","待驗證","已發布","已同步","實際解析通過"};

    /** One case as the room reports it. rule* are empty when no rule was made for it. */
    static final class Case {
        final long id;
        final String sentence, term, status, ruleTerm, ruleKind, ruleValue, ruleLabel, ruleStatus, reasons;
        final int rulePack;
        Case(JSONObject o) {
            id=o.optLong("id");
            sentence=o.optString("sentence");
            term=o.optString("term");
            status=o.optString("status");
            JSONObject r=o.optJSONObject("rule");
            ruleTerm=r==null?"":r.optString("t");
            ruleKind=r==null?"":r.optString("k");
            ruleValue=r==null?"":r.optString("v");
            ruleLabel=r==null?"":r.optString("l");
            ruleStatus=r==null?"":r.optString("status");
            rulePack=r==null?0:r.optInt("pack_version");
            JSONArray why=o.optJSONArray("reasons");
            StringBuilder b=new StringBuilder();
            for (int i=0;why!=null && i<why.length();i++) b.append(b.length()==0?"":"；").append(why.optString(i));
            reasons=b.toString();
        }
    }

    /** {@code stage}: 0–5 on the line above, -1 for an end state outside it. */
    static final class View {
        final int stage;
        final String title, detail;
        View(int stage,String title,String detail) {this.stage=stage;this.title=title;this.detail=detail;}
    }

    /** The room's answer, newest first; an unreadable answer gives an empty list (shown as an error by the caller). */
    static List<Case> read(String json) {
        List<Case> out=new ArrayList<>();
        try {
            JSONArray list=new JSONObject(json).optJSONArray("cases");
            for (int i=0;list!=null && i<list.length();i++) if (list.optJSONObject(i)!=null) out.add(new Case(list.getJSONObject(i)));
        } catch (org.json.JSONException bad) {/* empty */}
        return out;
    }

    /**
     * @param appPack  the rule pack version the app has installed
     * @param inPack   the app's pack entry for the rule's word, or null
     * @param inEffect the word the app really uses (the player's own words win), or null
     * @param parses   the app's parser, run on the case sentence, used the rule's value
     */
    static View view(Case c,int appPack,LearnedTerms.Term inPack,LearnedTerms.Term inEffect,boolean parses) {
        switch (c.status) {
            case "queued": return new View(0,STAGES[0],"等小克用 App 的解析核心離線處理（核心懂就不問 AI）");
            case "queued_correction": return new View(0,STAGES[0],"收到你的更正，等小克重新找官方候選");
            case "awaiting_user": return new View(1,STAGES[1],"到聊天室按「對」，或更正一次");
            case "abstained": return new View(1,STAGES[1],"AI 不確定、沒有亂猜：請到聊天室說明你想搜什麼");
            case "confirmed": return new View(2,STAGES[2],"你確認了意思，等小克離線驗證（官方清單、解析核心、全部回歸）；驗證前不生效");
            case "quarantine": return new View(-1,"已隔離（沒有入庫）",c.reasons.isEmpty()?"沒有通過驗證":c.reasons);
            case "resolved_by_core": return new View(-1,"核心本來就懂","不用教，App 直接解析得出來");
            case "verified": break;
            default: return new View(-1,c.status,"聊天室回報的狀態 App 還不認得");
        }
        if (c.ruleTerm.isEmpty()) return new View(3,STAGES[3],"聊天室說已驗證，但沒附規則內容；請重新整理");
        boolean packHas=same(inPack,c);
        if ("revoked".equals(c.ruleStatus))
            return new View(-1,"已撤銷",packHas?"App 的規則包還有這條：按「同步規則包」移除":"App 已不再使用");
        if (!"verified".equals(c.ruleStatus)) return new View(3,STAGES[3],"規則狀態："+c.ruleStatus);
        if (!packHas) return new View(3,STAGES[3],appPack<c.rulePack
            ?"已加入規則包 v"+c.rulePack+"；App 目前 v"+appPack+"，按「同步規則包」"
            :"App 的規則包 v"+appPack+" 沒有這條（可能被拒或版本不符），請重新同步");
        if (inEffect==null) return new View(4,STAGES[4],"你移除了「"+c.ruleTerm+"」，App 不會用這條規則");
        if (!same(inEffect,c)) return new View(4,STAGES[4],"你自己教的「"+c.ruleTerm+"」優先（"+label(inEffect)+"），沒用規則包這條");
        if (!parses) return new View(4,STAGES[4],"已同步，但 App 解析「"+c.sentence+"」還沒用到它（請回報給小克）");
        return new View(5,STAGES[5],"「"+c.ruleTerm+"」→ "+(c.ruleLabel.isEmpty()?c.ruleValue:c.ruleLabel)+"，App 解析這句已經用到");
    }

    private static boolean same(LearnedTerms.Term t,Case c) {
        return t!=null && t.kind.equals(c.ruleKind) && t.value.equals(c.ruleValue);
    }

    private static String label(LearnedTerms.Term t) {return t.label==null || t.label.isEmpty()?t.value:t.label;}

    /** Did the parser use the rule? stat → a condition with the id; rarity / category → the chosen option; ignore → no leftover word. */
    static boolean used(TradeFinder.Plan plan,Case c) {
        if (plan==null) return false;
        switch (c.ruleKind) {
            case "stat": for (TradeFinder.Condition one:plan.conditions) if (one.id.equals(c.ruleValue)) return true; return false;
            case "rarity": return c.ruleValue.equals(plan.rarity);
            case "category": return c.ruleValue.equals(plan.category);
            case "ignore": return !plan.leftover.contains(c.ruleTerm);
            default: return false;
        }
    }

    /** 「● ● ● ○ ○ ○」 progress dots for a stage, empty for an end state. */
    static String dots(int stage) {
        if (stage<0) return "";
        StringBuilder b=new StringBuilder();
        for (int i=0;i<STAGES.length;i++) b.append(i<=stage?"●":"○");
        return b.toString();
    }
}
