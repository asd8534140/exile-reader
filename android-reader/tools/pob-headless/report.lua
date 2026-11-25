local function show(label)
  local o = build.calcsTab.mainOutput
  print(string.format("%-34s DPS %.1f  CombinedDPS %.1f  Life %s  ES %s  Fire %s  Cold %s  Light %s  Chaos %s  Crit %.2f%%",
    label, o.TotalDPS or 0, o.CombinedDPS or 0, tostring(o.Life), tostring(o.EnergyShield), tostring(o.FireResist), tostring(o.ColdResist),
    tostring(o.LightningResist), tostring(o.ChaosResist), (o.CritChance or 0)))
end
local function set(var, value)
  build.configTab.input[var] = value
  build.configTab:BuildModList()
  build.buildFlag = true
  runCallback("OnFrame")
end
local t = os.clock()
show("base (no config)")
set("conditionEnemyShocked", true); set("conditionShockEffect", 30); show("+ enemy shocked (30%)")
set("usePowerCharges", true); show("+ power charges")
set("conditionUsingFlask", true); show("+ flask active")
print(string.format("RECALC_CPU_S %.2f (3 recalcs)", os.clock() - t))
