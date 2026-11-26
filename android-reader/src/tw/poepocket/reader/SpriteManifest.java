package tw.poepocket.reader;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/**
 * assets/pet/orange-maid/manifest.json (schema 1): per-action frame lists on transparent atlas
 * pages. Pure rules (no Android) so the JVM checks can test the timeline.
 */
final class SpriteManifest {
    static final class Frame {
        final int page, x, y, w, h, ms;
        Frame(int page,int x,int y,int w,int h,int ms) {this.page=page;this.x=x;this.y=y;this.w=w;this.h=h;this.ms=ms;}
    }

    static final class Action {
        final String id, mode, name, category, audio;
        final List<String> pages=new ArrayList<>();
        final List<Frame> frames=new ArrayList<>();
        long totalMs;
        Action(String id,String mode) {this(id,mode,id,"",null);}
        Action(String id,String mode,String name,String category,String audio) {
            this.id=id;this.mode=mode;this.name=name;this.category=category;this.audio=audio;
        }
    }

    final int tile, height, anchorX, anchorY;
    final String idleId;
    final Map<String,Action> actions=new LinkedHashMap<>();

    SpriteManifest(int width,int height,int anchorX,int anchorY,String idleId) {
        this.tile=width;this.height=height;this.anchorX=anchorX;this.anchorY=anchorY;this.idleId=idleId;
    }

    static SpriteManifest parse(String json) throws JSONException {
        JSONObject root=new JSONObject(json);
        if (root.getInt("schema_version")!=1) throw new JSONException("unsupported schema");
        JSONArray tile=root.getJSONArray("tile_px"), anchor=root.getJSONArray("anchor_px");
        SpriteManifest out=new SpriteManifest(tile.getInt(0),tile.getInt(1),anchor.getInt(0),anchor.getInt(1),"idle");
        JSONObject actions=root.getJSONObject("actions");
        for (java.util.Iterator<String> keys=actions.keys();keys.hasNext();) {
            String id=keys.next();
            JSONObject a=actions.getJSONObject(id);
            Action action=new Action(id,a.getString("mode"));
            JSONArray pages=a.getJSONArray("pages");
            for (int i=0;i<pages.length();i++) action.pages.add(pages.getJSONObject(i).getString("file"));
            JSONArray frames=a.getJSONArray("frames");
            for (int i=0;i<frames.length();i++) {
                JSONObject f=frames.getJSONObject(i);
                JSONArray r=f.getJSONArray("rect");
                int ms=Math.max(1,f.getInt("duration_ms"));
                action.frames.add(new Frame(f.getInt("page"),r.getInt(0),r.getInt(1),r.getInt(2),r.getInt(3),ms));
                action.totalMs+=ms;
            }
            if (!action.frames.isEmpty()) out.actions.put(id,action);
        }
        return out;
    }

    static final long TAP_MS=500;

    /** Play six contiguous original 12 fps frames with their existing atlas coordinates. */
    static Action tapExcerpt(Action original,int first) {
        int from=Math.max(0,Math.min(first,original.frames.size()-6));
        Action tap=new Action(original.id,"once",original.name,original.category,null);
        tap.pages.addAll(original.pages);
        tap.frames.addAll(original.frames.subList(from,Math.min(from+6,original.frames.size())));
        tap.totalMs=TAP_MS;
        return tap;
    }

    static long prefixDuration(Action action,int frames) {
        long duration=0;
        for (int i=0;i<Math.min(frames,action.frames.size());i++) duration+=action.frames.get(i).ms;
        return duration;
    }

    /** Frame index at {@code elapsed} ms; -1 once a "once" action has finished (hold stays on its last frame). */
    static int frameAt(Action a,long elapsed) {
        long t=Math.max(0,elapsed);
        if (a.mode.equals("loop")) t%=a.totalMs;
        else if (t>=a.totalMs) return a.mode.equals("hold")?a.frames.size()-1:-1;
        long acc=0;
        for (int i=0;i<a.frames.size();i++) {acc+=a.frames.get(i).ms;if (t<acc) return i;}
        return a.frames.size()-1;
    }

    /** ms until the shown frame changes; Long.MAX_VALUE when it never does (hold on its last frame). */
    static long untilNext(Action a,long elapsed) {
        long t=Math.max(0,elapsed);
        if (a.mode.equals("loop")) t%=a.totalMs;
        else if (t>=a.totalMs) return a.mode.equals("hold")?Long.MAX_VALUE:0;
        long acc=0;
        for (Frame f:a.frames) {acc+=f.ms;if (t<acc) return acc-t;}
        return 1;
    }
}
