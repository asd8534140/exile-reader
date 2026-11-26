import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.zip.ZipFile;
import org.luaj.vm2.*;
import org.luaj.vm2.lib.jse.JsePlatform;
import org.json.*;

public final class ExportPob {
    static LuaTable load(ZipFile zip,String name) throws IOException {
        try (InputStream in=zip.getInputStream(zip.getEntry(name))) {
            return JsePlatform.standardGlobals().load(new String(in.readAllBytes(),StandardCharsets.UTF_8),name).call().checktable();
        }
    }
    static JSONArray arr(LuaValue value) {
        JSONArray out=new JSONArray();
        if (value.istable()) for (int i=1;i<=value.length();i++) {
            LuaValue v=value.get(i);
            if (v.isnumber() && !v.isstring()) out.put(v.todouble());
            else if (v.isnumber()) out.put(v.tojstring());
            else out.put(v.tojstring());
        }
        return out;
    }
    public static void main(String[] a) throws Exception {
        try (ZipFile zip=new ZipFile(a[0]); var out=new PrintWriter(a[1],StandardCharsets.UTF_8)) {
            LuaTable tree=load(zip,"src/TreeData/3_30/tree.lua");
            LuaTable nodes=tree.get("nodes").checktable();
            for (LuaValue key:nodes.keys()) {
                if (!key.isnumber()) continue;
                LuaValue n=nodes.get(key);
                if (n.get("name").isnil()) continue;
                out.println(new JSONObject().put("kind","passive").put("id",key.toint())
                    .put("en",n.get("name").tojstring()).put("ascendancy",n.get("ascendancyName").optjstring(""))
                    .put("notable",n.get("isNotable").optboolean(false)).put("keystone",n.get("isKeystone").optboolean(false))
                    .put("mastery",n.get("isMastery").optboolean(false)).put("effects",arr(n.get("stats"))));
            }
            for (String file:List.of("ModExplicit","ModJewel","ModJewelAbyss","ModJewelCluster","ModItemExclusive")) {
                LuaTable mods=load(zip,"src/Data/"+file+".lua");
                for (LuaValue key:mods.keys()) {
                    LuaValue m=mods.get(key);
                    String id=key.tojstring();
                    JSONArray raw=new JSONArray();
                    for (int i=1;i<=m.length();i++) if (m.get(i).isstring()) raw.put(m.get(i).tojstring());
                    JSONArray hashes=new JSONArray();
                    if (m.get("tradeHashes").istable()) for (LuaValue k:m.get("tradeHashes").checktable().keys()) if (k.isnumber()) hashes.put(k.tojstring());
                    out.println(new JSONObject().put("kind","affix").put("id",id).put("source",file)
                        .put("group",m.get("group").optjstring("")).put("side",m.get("type").optjstring(""))
                        .put("level",m.get("level").optint(0)).put("ranges",raw).put("hashes",hashes)
                        .put("tags",arr(m.get("weightKey"))).put("weights",arr(m.get("weightVal"))));
                }
            }
        }
    }
}
