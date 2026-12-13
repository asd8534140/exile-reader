"""v0.5 離線評估（需要環境變數 MAA_ROOT、AGD_ROOT）。結果見 docs/V0.5.md、docs/data/v05-eval.json。"""
import sys; sys.path.insert(0, str(__import__('pathlib').Path(__file__).resolve().parents[1]))
from maapro import maares
from maapro.gamedata import GameData
from maapro.tactics import evaluate as ev, sim, kb as K
m=maares.MaaTree(__import__('os').environ['MAA_ROOT'])
gd=GameData(__import__('os').environ['AGD_ROOT'])
cases=ev.dataset(m); ro=K.Roster(None)
class SkillOnly(sim.SmartPolicy):
    def tick(self,b): sim.Policy.tick(self,b)
class RescueOnly(sim.Policy):
    def __init__(s,res): s.sp=sim.SmartPolicy(res)
    def tick(s,b):
        super().tick(b)
        for o in b.ops:
            if o.alive and o.blocking and o.hp<0.25*o.st.hp and not any(x.alive and x.st.profession=='MEDIC' and o.tile in x.cells for x in b.ops): b.retreat(o)
class InterceptOnly(sim.Policy):
    def __init__(s,res): s.sp=sim.SmartPolicy(res)
    def tick(s,b): super().tick(b); s.sp.intercept(b)
P={'native':lambda r:sim.Policy(),'skill_timing':lambda r:SkillOnly(r),'rescue':lambda r:RescueOnly(r),'intercept':lambda r:InterceptOnly(r),'smart_all':lambda r:sim.SmartPolicy(r)}
agg={k:[0,0,0] for k in P}; n=0
for c in cases:
    lid=gd.stage_levels(c.theme).get(c.stage); lv=gd.level(lid) if lid else None
    if not lv or not lv.spawns: continue
    n+=1; plan,res=sim.plan_from_doc(c.human,c.kb,ro,gd,lv.tiles)
    for k,f in P.items():
        r=sim.simulate(lv,gd,plan,policy_factory=lambda f=f,res=res:f(res),power=2.0,limit_bonus=2,seeds=2)
        agg[k][0]+=r['leaks']; agg[k][1]+=r['clean']; agg[k][2]+=r['deaths']
print('cases',n)
for k,v in agg.items(): print(k,'leaks',round(v[0]/n,3),'clean',round(v[1]/n,3),'deaths',round(v[2]/n,3))
