package tw.poepocket.reader;

/**
 * Dumps every numeric field of PoB's main output computed by the app's LuaJ engine, one "key TAB value" per line,
 * for tools/pob-reference/compare.py (against real LuaJIT).
 * usage: PobDump <pob package dir> <build.xml> [ConfigVar=value ...]
 */
public final class PobDump {
    public static void main(String[] args) throws Exception {
        PobLua pob = new PobLua(new java.io.File(args[0]));
        pob.start();
        pob.load(new String(java.nio.file.Files.readAllBytes(java.nio.file.Paths.get(args[1])), "UTF-8"));
        for (int i = 2; i < args.length; i++) {
            String[] kv = args[i].split("=", 2);
            Object value = kv[1].equals("true") ? Boolean.TRUE : kv[1].equals("false") ? Boolean.FALSE : kv[1];
            try {value = Double.parseDouble(kv[1]);} catch (NumberFormatException keep) {}
            pob.set(kv[0], value);
        }
        for (java.util.Map.Entry<String, Double> e : pob.dumpAll().entrySet()) System.out.println(e.getKey() + "\t" + e.getValue());
    }
}
