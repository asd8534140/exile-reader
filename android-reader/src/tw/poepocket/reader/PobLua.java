package tw.poepocket.reader;

import org.luaj.vm2.Globals;
import org.luaj.vm2.LuaTable;
import org.luaj.vm2.LuaValue;
import org.luaj.vm2.Varargs;
import org.luaj.vm2.lib.OneArgFunction;
import org.luaj.vm2.lib.ResourceFinder;
import org.luaj.vm2.lib.TwoArgFunction;
import org.luaj.vm2.lib.jse.JsePlatform;

/**
 * Path of Building's own calculator (PoB Community, MIT) running on LuaJ, pure Java Lua.
 * {@code root} holds PoB's src/ and runtime/lua/ (assets/pob/pob.zip, see tools/pack_pob.sh).
 * Nothing in PoB is modified: LuaJIT-only libraries get small shims and PoB's two LuaJIT syntax
 * extensions (x?.:m(), x ..= y) are rewritten while files load. Not thread-safe; one instance per
 * thread, which needs a big stack (PoB recurses deeply).
 */
final class PobLua {
    /** Status toggles offered in the app: {PoB config var, label, type}. Names checked in PoB's ConfigOptions.lua. */
    static final String[][] TOGGLES = {
        {"conditionEnemyShocked", "敵人感電", "check"},
        {"conditionEnemyChilled", "敵人冰緩", "check"},
        {"conditionEnemyIgnited", "敵人點燃", "check"},
        {"conditionEnemyFrozen", "敵人冰凍", "check"},
        {"conditionEnemyPoisoned", "敵人中毒", "check"},
        {"conditionEnemyBleeding", "敵人流血", "check"},
        {"conditionEnemyCursed", "敵人受詛咒", "check"},
        {"conditionEnemyBlinded", "敵人致盲", "check"},
        {"conditionEnemyIntimidated", "敵人恐嚇", "check"},
        {"conditionEnemyUnnerved", "敵人膽怯", "check"},
        {"conditionEnemyMaimed", "敵人瘸腿", "check"},
        {"conditionEnemyCoveredInAsh", "敵人覆灰", "check"},
        {"usePowerCharges", "暴擊球", "check"},
        {"useFrenzyCharges", "狂怒球", "check"},
        {"useEnduranceCharges", "耐力球", "check"},
        {"conditionUsingFlask", "藥劑啟用", "check"},
        {"buffOnslaught", "猛攻", "check"},
        {"buffFortification", "護體", "check"},
        {"buffUnholyMight", "不潔之力", "check"},
        {"buffElusive", "靈巧", "check"},
        {"conditionLeeching", "偷取中", "check"},
        {"conditionFullLife", "滿血", "check"},
        {"conditionLowLife", "低血", "check"},
        {"conditionKilledRecently", "近期擊殺", "check"},
        {"conditionHitRecently", "近期擊中", "check"},
        {"conditionCritRecently", "近期暴擊", "check"},
        {"conditionEnemyOnConsecratedGround", "敵人在奉獻地面", "check"},
    };
    /** enemyIsBoss list values. */
    static final String[][] BOSS = {{"None", "一般怪"}, {"Boss", "一般頭目"}, {"Pinnacle", "巔峰頭目"}, {"Uber", "Uber 頭目"}};

    /** Output keys read from build.calcsTab.mainOutput, with labels. */
    static final String[][] OUTPUTS = {
        {"CombinedDPS", "總 DPS"}, {"TotalDPS", "擊中 DPS"}, {"TotalDotDPS", "持續傷害 DPS"}, {"AverageHit", "平均擊中"},
        {"Speed", "每秒次數"}, {"CritChance", "暴擊率 %"}, {"CritMultiplier", "暴擊加成"},
        {"Life", "生命"}, {"EnergyShield", "能量護盾"}, {"Mana", "魔力"}, {"TotalEHP", "有效生命"},
        {"Armour", "護甲"}, {"Evasion", "閃避"}, {"SpellSuppressionChance", "法術壓制 %"}, {"BlockChance", "格擋 %"},
        {"FireResist", "火抗"}, {"ColdResist", "冰抗"}, {"LightningResist", "電抗"}, {"ChaosResist", "混抗"},
    };

    private static final String PRELUDE =
        "jit = { opt = { start = function() end }, version = 'LuaJ', os = 'Linux', arch = 'arm64', status = function() return false end,"
        + " off = function() end, on = function() end, flush = function() end }\n"
        + "math.pow = math.pow or function(a, b) return a ^ b end\n"
        + "table.getn = table.getn or function(t) return #t end\n"
        + "do local cg = collectgarbage; collectgarbage = function(op, ...) if op == 'setpause' or op == 'setstepmul' or op == 'incremental' or op == 'generational' then return 0 end return cg(op, ...) end end\n"
        + "package.preload['lua-utf8'] = function() local u = {} u.find, u.gsub, u.match, u.sub, u.reverse, u.len = string.find, string.gsub, string.match, string.sub, string.reverse, string.len\n"
        + " u.next = function(s, i) i = (i or 0) + 1 if i > #s then return nil end return i, s:byte(i) end return u end\n"
        + "io.read = function() return '' end\n"
        // PoB opens files relative to its own folder; the app's working directory is elsewhere.
        + "do local open = io.open; io.open = function(path, mode) if type(path) == 'string' and path:sub(1, 1) ~= '/' then path = POB_SRC .. '/' .. path end return open(path, mode) end end\n"
        + "do local lines = io.lines; io.lines = function(path, ...) if type(path) == 'string' and path:sub(1, 1) ~= '/' then path = POB_SRC .. '/' .. path end return lines(path, ...) end end\n";

    private static final String SET =
        "local var, value = ... build.configTab.input[var] = value build.configTab:BuildModList() build.buildFlag = true runCallback('OnFrame')";

    private final Globals g;
    private final java.io.File root;
    private boolean loaded;

    PobLua(java.io.File root) {
        this.root = root;
        g = JsePlatform.standardGlobals();
        java.io.File src = new java.io.File(root, "src");
        g.finder = new ResourceFinder() {
            public java.io.InputStream findResource(String name) {
                java.io.File f = new java.io.File(name);
                if (!f.isAbsolute()) f = new java.io.File(src, name);
                if (!f.isFile()) return null;
                try {
                    String code = new String(java.nio.file.Files.readAllBytes(f.toPath()), java.nio.charset.StandardCharsets.UTF_8);
                    return new java.io.ByteArrayInputStream(rewrite(code).getBytes(java.nio.charset.StandardCharsets.UTF_8));
                } catch (java.io.IOException e) {return null;}
            }
        };
        LuaTable bit32 = (LuaTable) g.get("bit32");
        LuaTable bit = new LuaTable();
        for (String name : new String[]{"band", "bor", "bxor", "bnot", "lshift", "rshift", "arshift"}) bit.set(name, bit32.get(name));
        bit.set("rol", bit32.get("lrotate"));
        bit.set("ror", bit32.get("rrotate"));
        bit.set("bswap", new OneArgFunction() {public LuaValue call(LuaValue v) {return LuaValue.valueOf(Integer.reverseBytes(v.toint()));}});
        bit.set("tobit", new OneArgFunction() {public LuaValue call(LuaValue v) {return LuaValue.valueOf((int) (long) v.checkdouble());}});
        bit.set("tohex", new TwoArgFunction() {
            public LuaValue call(LuaValue v, LuaValue n) {
                int w = n.isnil() ? 8 : n.toint();
                return LuaValue.valueOf(String.format("%0" + w + "x", v.toint() & 0xffffffffL));
            }
        });
        ((LuaTable) g.get("package").get("loaded")).set("bit", bit);
        g.set("bit", bit);
        g.set("unpack", g.get("table").get("unpack"));
        g.set("loadstring", g.get("load"));
        g.get("package").set("path", LuaValue.valueOf(src.getPath() + "/?.lua;" + root.getPath() + "/runtime/lua/?.lua;" + root.getPath() + "/runtime/lua/?/init.lua"));
        g.set("arg", new LuaTable());
        g.set("POB_SRC", LuaValue.valueOf(src.getAbsolutePath()));
        g.load(PRELUDE, "prelude").call();
    }

    /** PoB's LuaJIT syntax extensions → standard Lua (only 3 places in PoB use them). */
    static String rewrite(String code) {
        if (code.contains("?.")) code = code.replace(")?.:", "):").replace("?.", ".");
        return java.util.regex.Pattern.compile("(?m)^(\\s*)([\\w.\\[\\]\"']+)\\s*(\\.\\.|\\+|-|\\*|/)=\\s(.*)$").matcher(code).replaceAll("$1$2 = $2 $3 ($4)");
    }

    /** Starts PoB (several seconds on a PC, longer on a phone). */
    void start() throws java.io.IOException {
        try {
            g.loadfile("HeadlessWrapper.lua").call();
        } catch (org.luaj.vm2.LuaError error) {
            throw new java.io.IOException("PoB 啟動失敗：" + error.getMessage());
        }
        LuaValue prompt = ((LuaTable) g.get("__mainObject__")).get("promptMsg");
        if (!prompt.isnil()) throw new java.io.IOException("PoB 啟動失敗：" + prompt.tojstring());
    }

    void load(String xml) throws java.io.IOException {
        try {g.get("loadBuildFromXML").call(LuaValue.valueOf(xml));}
        catch (org.luaj.vm2.LuaError error) {throw new java.io.IOException("PoB 讀不了這個角色：" + error.getMessage());}
        LuaValue prompt = ((LuaTable) g.get("__mainObject__")).get("promptMsg");
        if (!prompt.isnil()) {
            String message = prompt.tojstring().replaceAll("\\^(x[0-9A-Fa-f]{6}|[0-9])", "");
            throw new java.io.IOException("PoB 讀不了這個角色（天賦樹版本太舊或資料缺少）：" + message.substring(0, Math.min(200, message.length())));
        }
        loaded = true;
    }

    /** Sets one Config option (Boolean for check, Number for count, String for list) and recalculates. */
    void set(String var, Object value) {
        LuaValue v = value == null ? LuaValue.NIL : value instanceof Boolean ? LuaValue.valueOf((Boolean) value)
            : value instanceof Number ? LuaValue.valueOf(((Number) value).doubleValue()) : LuaValue.valueOf(value.toString());
        g.load(SET, "set").invoke(LuaValue.varargsOf(new LuaValue[]{LuaValue.valueOf(var), v}));
    }

    /** Current Config value of a var (from the build's own config), or null. */
    Object get(String var) {
        LuaValue input = g.get("build").get("configTab").get("input");
        LuaValue v = input.get(var);
        if (v.isnil()) return null;
        if (v.isboolean()) return v.toboolean();
        if (v.isnumber()) return v.todouble();
        return v.tojstring();
    }

    /** Outputs as {key: number}; missing ones are left out. */
    java.util.Map<String, Double> outputs() throws java.io.IOException {
        if (!loaded) throw new java.io.IOException("尚未載入角色");
        LuaValue output = g.get("build").get("calcsTab").get("mainOutput");
        if (output.isnil()) throw new java.io.IOException("PoB 沒有算出結果（主技能可能無法計算）");
        java.util.Map<String, Double> out = new java.util.LinkedHashMap<>();
        for (String[] o : OUTPUTS) {
            LuaValue v = output.get(o[0]);
            if (v.isnumber()) out.put(o[0], v.todouble());
        }
        return out;
    }

    /** Every numeric / boolean entry of build.calcsTab.mainOutput (booleans as 1 / 0), for field-by-field comparison with real LuaJIT (tools/pob-reference). */
    java.util.Map<String, Double> dumpAll() throws java.io.IOException {
        if (!loaded) throw new java.io.IOException("尚未載入角色");
        LuaValue output = g.get("build").get("calcsTab").get("mainOutput");
        if (output.isnil()) throw new java.io.IOException("PoB 沒有算出結果");
        java.util.Map<String, Double> out = new java.util.TreeMap<>();
        for (LuaValue k = LuaValue.NIL; !(k = output.next(k).arg1()).isnil(); ) {
            LuaValue v = output.get(k);
            if (v.type() == LuaValue.TNUMBER) out.put(k.tojstring(), v.todouble());
            else if (v.isboolean()) out.put(k.tojstring(), v.toboolean() ? 1.0 : 0.0);
        }
        return out;
    }

    /** Name of the skill PoB calculates (main socket group's active skill), or "". */
    String mainSkill() {
        try {
            Varargs r = g.load("local s = build.calcsTab.mainEnv and build.calcsTab.mainEnv.player.mainSkill "
                + "return s and s.activeEffect and s.activeEffect.grantedEffect and s.activeEffect.grantedEffect.name or ''", "main").invoke();
            return r.arg1().tojstring();
        } catch (org.luaj.vm2.LuaError e) {return "";}
    }
}
