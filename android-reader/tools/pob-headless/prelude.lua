-- LuaJIT-only globals PoB touches, stubbed for LuaJ (feasibility test)
jit = { opt = { start = function() end }, version = "LuaJ", os = "Linux", arch = "x64", status = function() return false end, off = function() end, on = function() end, flush = function() end }
math.pow = math.pow or function(a, b) return a ^ b end
table.getn = table.getn or function(t) return #t end
do local cg = collectgarbage; collectgarbage = function(op, ...) if op == "setpause" or op == "setstepmul" or op == "incremental" or op == "generational" then return 0 end return cg(op, ...) end end
-- lua-utf8 shim: PoB uses find/gsub/match/next/reverse/sub; byte-based versions (fine for ASCII data, approximate otherwise)
package.preload["lua-utf8"] = function()
  local u = {}
  u.find, u.gsub, u.match, u.sub = string.find, string.gsub, string.match, string.sub
  u.reverse = string.reverse
  u.next = function(s, i) i = (i or 0) + 1; if i > #s then return nil end; return i, s:byte(i) end
  u.len = string.len
  return u
end
