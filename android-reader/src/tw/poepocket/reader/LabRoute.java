package tw.poepocket.reader;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/** Local data format for recorded or authorized daily Labyrinth layouts. */
final class LabRoute {
    static final String[] TIERS={"normal","cruel","merciless","eternal"};
    static final int MAX_BYTES=96*1024;

    enum Kind {
        ROOM("房"), START("起"), FINISH("終"), GOLD_KEY("金鑰"), SILVER_KEY("銀鑰"),
        GOLD_DOOR("金門"), SILVER_DOOR("銀門"), BOSS("王"), SHRINE("神殿");

        final String label;
        Kind(String label) {this.label=label;}
    }

    static final class Room {
        final String id, name;
        final int column, row;
        final List<Kind> marks;

        Room(JSONObject raw) throws JSONException {
            id=requiredText(raw,"id",32);
            if (!id.matches("[A-Za-z0-9_-]+")) throw invalid("節點 ID 格式不符");
            name=requiredText(raw,"name",60);
            column=coordinate(raw,"column",40);
            row=coordinate(raw,"row",12);
            JSONArray kinds=raw.getJSONArray("marks");
            if (kinds.length()>Kind.values().length) throw invalid("節點標記過多");
            List<Kind> parsed=new ArrayList<>();
            for (int i=0;i<kinds.length();i++) {
                Kind mark;
                try {mark=Kind.valueOf(kinds.getString(i));}
                catch (IllegalArgumentException e) {throw invalid("未知節點標記");}
                if (parsed.contains(mark)) throw invalid("重複節點標記");
                parsed.add(mark);
            }
            marks=Collections.unmodifiableList(parsed);
        }

        private static int coordinate(JSONObject raw,String key,int limit) throws JSONException {
            Object value=raw.get(key);
            if (!(value instanceof Number)) throw invalid("節點座標格式不符");
            int number=((Number)value).intValue();
            if (number<0 || number>limit || ((Number)value).doubleValue()!=number) throw invalid("節點座標超出範圍");
            return number;
        }
    }

    static final class Passage {
        final Room from, to;
        final boolean recommended;

        Passage(Room from,Room to,boolean recommended) {
            this.from=from;this.to=to;this.recommended=recommended;
        }
    }

    final LocalDate day;
    final String tier, source;
    final List<Room> rooms, recommended;
    final List<Passage> passages;

    private LabRoute(LocalDate day,String tier,String source,List<Room> rooms,
                     List<Passage> passages,List<Room> recommended) {
        this.day=day;this.tier=tier;this.source=source;
        this.rooms=Collections.unmodifiableList(rooms);
        this.passages=Collections.unmodifiableList(passages);
        this.recommended=Collections.unmodifiableList(recommended);
    }

    static LocalDate dayAt(Instant current) {
        return current.atOffset(ZoneOffset.UTC).toLocalDate();
    }

    static LabRoute parse(String json,Instant now,String expectedTier) throws JSONException {
        if (json.length()>MAX_BYTES) throw invalid("資料過大");
        JSONObject input=new JSONObject(json);
        if (input.getInt("format")!=1) throw invalid("路線格式版本不符");
        String tier=requiredText(input,"tier",16);
        if (!tier.equals(expectedTier) || !java.util.Arrays.asList(TIERS).contains(tier)) {
            throw invalid("此檔對應的難度不同");
        }
        LocalDate day;
        try {day=LocalDate.parse(requiredText(input,"utcDate",10));}
        catch (java.time.format.DateTimeParseException e) {throw invalid("日期格式不符");}
        if (!day.equals(dayAt(now))) throw invalid("日期與今天的迷宮不同");

        JSONObject credit=input.getJSONObject("source");
        String method=requiredText(credit,"kind",18);
        String source=requiredText(credit,"credit",120);
        if ("authorized".equals(method)) source+="（"+requiredText(credit,"permission",180)+"）";
        else if ("survey".equals(method)) source+="（玩家實測紀錄）";
        else throw invalid("請提供實測紀錄或獲准使用的來源");

        JSONArray nodes=input.getJSONArray("rooms");
        if (nodes.length()<2 || nodes.length()>160) throw invalid("節點數量不符");
        Map<String,Room> rooms=new LinkedHashMap<>();
        Set<String> positions=new HashSet<>();
        int starts=0,finishes=0;
        for (int i=0;i<nodes.length();i++) {
            Room room=new Room(nodes.getJSONObject(i));
            if (rooms.put(room.id,room)!=null || !positions.add(room.column+":"+room.row)) {
                throw invalid("節點 ID 或位置重複");
            }
            if (room.marks.contains(Kind.START)) starts++;
            if (room.marks.contains(Kind.FINISH)) finishes++;
        }
        if (starts!=1 || finishes!=1) throw invalid("需標記一個入口與一個終點");
        JSONArray edges=input.getJSONArray("passages");
        if (edges.length()==0 || edges.length()>400) throw invalid("通路數量不符");
        Map<String,Passage> available=new LinkedHashMap<>();
        for (int i=0;i<edges.length();i++) {
            JSONArray edge=edges.getJSONArray(i);
            Room from=rooms.get(edge.getString(0)),to=rooms.get(edge.getString(1));
            if (edge.length()!=2 || from==null || to==null || from==to) throw invalid("通路兩端需為不同的有效節點");
            if (available.put(from.id+":"+to.id,new Passage(from,to,false))!=null) throw invalid("通路重複");
        }
        List<Room> recommended=new ArrayList<>();
        JSONArray path=input.optJSONArray("recommended");
        if (path!=null && path.length()>0) {
            if (path.length()<2 || path.length()>320) throw invalid("推薦路線長度不符");
            for (int i=0;i<path.length();i++) {
                Room room=rooms.get(path.getString(i));
                if (room==null) throw invalid("推薦路線引用未知節點");
                if (i>0) {
                    Room previous=recommended.get(i-1);
                    String key=previous.id+":"+room.id;
                    if (!available.containsKey(key)) throw invalid("推薦路線含未記錄的通路");
                    available.put(key,new Passage(previous,room,true));
                }
                recommended.add(room);
            }
            if (!recommended.get(0).marks.contains(Kind.START)
                || !recommended.get(recommended.size()-1).marks.contains(Kind.FINISH)) {
                throw invalid("推薦路線需從入口到終點");
            }
        }
        return new LabRoute(day,tier,source,new ArrayList<>(rooms.values()),new ArrayList<>(available.values()),recommended);
    }

    private static String requiredText(JSONObject input,String field,int max) throws JSONException {
        Object value=input.get(field);
        if (!(value instanceof String)) throw invalid("欄位格式不符");
        String result=((String)value).trim();
        if (result.isEmpty() || result.length()>max || result.matches("(?s).*[\\p{Cntrl}].*")) {
            throw invalid("欄位空白、過長或含控制字元");
        }
        return result;
    }

    private static JSONException invalid(String message) {return new JSONException(message);}
}
