package tw.poepocket.reader;

import java.time.Instant;
import org.json.JSONException;
import org.json.JSONObject;

public final class LabRouteCheck {
    private static final Instant CURRENT=Instant.parse("2026-11-26T23:59:59Z");
    private static final Instant NEXT=Instant.parse("2026-11-27T00:00:00Z");

    private static JSONObject fixture() throws JSONException {
        return new JSONObject("""
            {"format":1,"tier":"eternal","utcDate":"2026-11-26",
             "source":{"kind":"survey","credit":"本機驗證用圖結構"},
             "rooms":[
              {"id":"start","name":"測試入口","column":0,"row":1,"marks":["START"]},
              {"id":"a","name":"測試中繼","column":1,"row":1,"marks":["GOLD_KEY","SHRINE"]},
              {"id":"b","name":"測試中繼","column":1,"row":0,"marks":["SILVER_KEY","SILVER_DOOR"]},
              {"id":"end","name":"測試終點","column":2,"row":1,"marks":["GOLD_DOOR","BOSS","FINISH"]}],
             "passages":[["start","a"],["a","end"],["start","b"]],
             "recommended":["start","a","end"]}
            """);
    }

    private static void require(boolean value) {
        if (!value) throw new AssertionError("invalid route behavior");
    }

    private static void reject(JSONObject value,Instant now,String tier) throws Exception {
        try {LabRoute.parse(value.toString(),now,tier);}
        catch (JSONException expected) {return;}
        throw new AssertionError("invalid route admitted");
    }

    public static void main(String[] args) throws Exception {
        LabRoute route=LabRoute.parse(fixture().toString(),CURRENT,"eternal");
        require(route.passages.stream().filter(p->p.recommended).count()==2);
        require(route.rooms.get(1).marks.contains(LabRoute.Kind.SHRINE));
        require(route.rooms.get(2).marks.contains(LabRoute.Kind.SILVER_DOOR));
        require(route.recommended.get(2).marks.contains(LabRoute.Kind.BOSS));
        require(LabRoute.parse(fixture().put("recommended",new org.json.JSONArray()).toString(),CURRENT,"eternal").recommended.isEmpty());
        reject(fixture(),NEXT,"eternal");
        reject(fixture(),CURRENT,"cruel");
        reject(fixture().put("recommended",new org.json.JSONArray("[\"start\",\"b\",\"end\"]")),CURRENT,"eternal");
        reject(fixture().put("source",new JSONObject("{\"kind\":\"authorized\",\"credit\":\"測試\"}")),CURRENT,"eternal");
        reject(fixture().put("source",new JSONObject("{\"kind\":\"unlicensed\",\"credit\":\"測試\"}")),CURRENT,"eternal");
        JSONObject positions=fixture();
        positions.getJSONArray("rooms").getJSONObject(2).put("row",1);
        reject(positions,CURRENT,"eternal");
        System.out.println("PASS tier/day gating, marks, recommended adjacency and source metadata");
    }
}
