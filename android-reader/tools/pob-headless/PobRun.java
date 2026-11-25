import org.luaj.vm2.*;
import org.luaj.vm2.lib.*;
import org.luaj.vm2.lib.jse.*;

/** Feasibility: run Path of Building's HeadlessWrapper.lua on LuaJ (pure-Java Lua 5.2). */
public class PobRun {
    public static void main(String[] a) throws Exception {
        long t0=System.currentTimeMillis();
        Globals g=JsePlatform.standardGlobals();
        // PoB's LuaJIT fork accepts `x?.:m()` (safe navigation); standard Lua does not. Rewrite on load.
        g.finder=new ResourceFinder(){public java.io.InputStream findResource(String name){
            try {
                java.io.File f=new java.io.File(name);
                if (!f.isFile()) return null;
                String src=new String(java.nio.file.Files.readAllBytes(f.toPath()),java.nio.charset.StandardCharsets.UTF_8);
                if (src.contains("?.")) src=src.replace(")?.:",")"+":").replace("?.",".");
                // compound assignment (x ..= y, x += y) → x = x .. (y)
                src=java.util.regex.Pattern.compile("(?m)^(\\s*)([\\w.\\[\\]\"']+)\\s*(\\.\\.|\\+|-|\\*|/)=\\s(.*)$")
                    .matcher(src).replaceAll("$1$2 = $2 $3 ($4)");
                return new java.io.ByteArrayInputStream(src.getBytes(java.nio.charset.StandardCharsets.UTF_8));
            } catch (java.io.IOException e) {return null;}
        }};
        // LuaJIT "bit" module → LuaJ bit32
        LuaTable bit32=(LuaTable)g.get("bit32");
        LuaTable bit=new LuaTable();
        for (String[] p:new String[][]{{"band","band"},{"bor","bor"},{"bxor","bxor"},{"bnot","bnot"},{"lshift","lshift"},{"rshift","rshift"},{"arshift","arshift"}})
            bit.set(p[0],bit32.get(p[1]));
        bit.set("rol",bit32.get("lrotate"));
        bit.set("ror",bit32.get("rrotate"));
        bit.set("bswap",new OneArgFunction(){public LuaValue call(LuaValue v){int x=v.toint();return LuaValue.valueOf(Integer.reverseBytes(x));}});
        bit.set("tobit",new OneArgFunction(){public LuaValue call(LuaValue v){long x=(long)v.checkdouble();return LuaValue.valueOf((int)x);}});
        bit.set("tohex",new TwoArgFunction(){public LuaValue call(LuaValue v,LuaValue n){int w=n.isnil()?8:n.toint();return LuaValue.valueOf(String.format("%0"+w+"x",v.toint()&0xffffffffL));}});
        ((LuaTable)g.get("package").get("loaded")).set("bit",bit);
        g.set("bit",bit);
        // Lua 5.1 compat
        g.set("unpack",g.get("table").get("unpack"));
        g.set("loadstring",g.get("load"));
        g.get("package").set("path",LuaValue.valueOf("./?.lua;"+a[0]+"/runtime/lua/?.lua;"+a[0]+"/runtime/lua/?/init.lua"));
        g.set("arg",new LuaTable());
        g.load(new String(java.nio.file.Files.readAllBytes(java.nio.file.Paths.get(System.getProperty("prelude"))),"UTF-8"),"prelude").call();
        LuaValue chunk=g.loadfile("HeadlessWrapper.lua");
        chunk.call();
        long t1=System.currentTimeMillis();
        System.out.println("INIT_MS "+(t1-t0)+" MEM_MB "+(Runtime.getRuntime().totalMemory()-Runtime.getRuntime().freeMemory())/1048576);
        if (a.length>1) {
            String xml=new String(java.nio.file.Files.readAllBytes(java.nio.file.Paths.get(a[1])),"UTF-8");
            g.get("loadBuildFromXML").call(LuaValue.valueOf(xml));
            long t2=System.currentTimeMillis();
            System.out.println("LOAD_MS "+(t2-t1));
            g.load(new String(java.nio.file.Files.readAllBytes(java.nio.file.Paths.get(a[2])),"UTF-8"),"report").call();
            System.out.println("TOTAL_MS "+(System.currentTimeMillis()-t0)+" MEM_MB "+(Runtime.getRuntime().totalMemory()-Runtime.getRuntime().freeMemory())/1048576);
        }
    }
}
