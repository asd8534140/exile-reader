package tw.poepocket.reader;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.json.JSONArray;
import org.json.JSONObject;

public final class ClaudePetPackCheck {
    public static void main(String[] args) throws Exception {
        Path assets=Path.of(args[0]);
        Map<String,ClaudePetPack.Entry> entries=ClaudePetPack.index(Files.newInputStream(assets.resolve("claude-index.tsv")));
        check(entries.values().stream().mapToLong(entry->entry.bytes).sum()==329713701,"original package size");
        String json=Files.readString(assets.resolve("claude-actions.json"));
        JSONArray original=new JSONObject(json).getJSONArray("animations");
        SpriteManifest manifest=ClaudePetPack.manifest(json,entries);
        List<String> ids=new ArrayList<>(manifest.actions.keySet());
        check(ids.size()==166 && manifest.tile==640 && manifest.height==360,"complete original catalog");
        int audio=0;
        for (int i=0;i<ids.size();i++) {
            JSONObject item=original.getJSONObject(i);
            JSONObject sheet=item.getJSONObject("spritesheet");
            SpriteManifest.Action action=manifest.actions.get(ids.get(i));
            check(action.id.equals(item.getString("id")) && action.name.equals(item.getString("name")),"original action order and title");
            check(action.category.equals(item.getString("category")),"original action category");
            check(action.pages.get(0).equals(item.getJSONObject("sources").getString("webp")),"original WebP path");
            int frameCount=sheet.getInt("frameCount");
            check(action.frames.size()==frameCount && action.totalMs==Math.round(frameCount*1000f/12),"whole action at 12 fps");
            for (int f=0;f<frameCount;f++) {
                SpriteManifest.Frame frame=action.frames.get(f);
                check(frame.x==f%8*640 && frame.y==f/8*360 && frame.w==640 && frame.h==360,"original row-major frame bounds");
                int start=Math.round(f*1000f/12);
                check(SpriteManifest.frameAt(action,start)==f,"frame boundary");
            }
            if (action.audio!=null) {
                check(action.audio.equals("audio/"+action.id+".m4a") && entries.containsKey(action.audio),"matching original audio");
                audio++;
            }
        }
        check(audio==8 && entries.size()==174,"eight original audio tracks");
        check(manifest.actions.get(ClaudePetPack.TAP).totalMs==10000,"original tap duration");
        check(manifest.idleId.equals(ClaudePetPack.IDLE),"original standby action");
        check(ClaudePetPack.hash(new ByteArrayInputStream(new byte[0]),0,null)
            .equals("e69de29bb2d1d6434b8b29ae775ad8c2e48c5391"),"Git blob verification");
        try {
            ClaudePetPack.hash(new ByteArrayInputStream(new byte[0]),1,null);
            throw new AssertionError("truncated download accepted");
        } catch (IOException expected) {}
        if (args.length>1) {
            Path local=Path.of(args[1]);
            for (ClaudePetPack.Entry entry:entries.values()) {
                try (var input=Files.newInputStream(local.resolve(entry.path))) {
                    check(entry.hash.equals(ClaudePetPack.hash(input,entry.bytes,null)),"original bytes "+entry.path);
                }
            }
        }
        System.out.println("ClaudePetPackCheck OK (166 original action sequences, 8 audio tracks)");
    }

    private static void check(boolean result,String description) {
        if (!result) throw new AssertionError(description);
    }
}
