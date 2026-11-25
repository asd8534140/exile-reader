-- Reference run: Path of Building's own HeadlessWrapper under REAL LuaJIT (the engine desktop PoB uses).
-- usage (cwd = PoB src/):  luajit ref.lua <build.xml> [ConfigVar=value ...]
-- Prints every numeric/boolean entry of build.calcsTab.mainOutput as "key<TAB>value", sorted, so the same
-- build can be compared field by field with the LuaJ result (tests/PobDump.java). Only a pure-Lua stand-in
-- for the lua-utf8 library is provided (PoB uses it for text widths in the UI, which headless never draws).
package.path = "../runtime/lua/?.lua;../runtime/lua/?/init.lua;" .. package.path
package.preload["lua-utf8"] = function()
	local u = {}
	u.find, u.gsub, u.match, u.sub, u.reverse, u.len = string.find, string.gsub, string.match, string.sub, string.reverse, string.len
	u.next = function(s, i) i = (i or 0) + 1 if i > #s then return nil end return i, s:byte(i) end
	return u
end
local path = arg[1]
local f = assert(io.open(path, "rb")); local xml = f:read("*a"); f:close()
io.read = function() return "" end   -- PoB waits on stdin after an error; never block
dofile("HeadlessWrapper.lua")
if __mainObject__ and __mainObject__.promptMsg then io.stderr:write("PoB prompt: " .. tostring(__mainObject__.promptMsg) .. "\n") end
loadBuildFromXML(xml)
for i = 2, #arg do
	local var, value = arg[i]:match("^([%w_]+)=(.*)$")
	if var then
		if value == "true" then value = true elseif value == "false" then value = false elseif tonumber(value) then value = tonumber(value) end
		build.configTab.input[var] = value
		build.configTab:BuildModList()
		build.buildFlag = true
		runCallback("OnFrame")
	end
end
local out = build.calcsTab.mainOutput
local keys = {}
for k, v in pairs(out) do if type(v) == "number" or type(v) == "boolean" then keys[#keys + 1] = k end end
table.sort(keys)
for _, k in ipairs(keys) do
	local v = out[k]
	print(k .. "\t" .. (type(v) == "number" and string.format("%.12g", v) or tostring(v)))
end
