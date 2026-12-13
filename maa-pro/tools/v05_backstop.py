"""v0.5 離線評估（需要環境變數 MAA_ROOT、AGD_ROOT）。結果見 docs/V0.5.md、docs/data/v05-eval.json。"""
import sys; sys.path.insert(0, str(__import__('pathlib').Path(__file__).resolve().parents[1]))
from maapro import maares
from maapro.gamedata import GameData
from maapro.tactics import evaluate as ev, sim, kb as K
from maapro.tactics.engine import Planner, Priors, add_backstops
m=maares.MaaTree(__import__('os').environ['MAA_ROOT'])
gd=GameData(__import__('os').environ['AGD_ROOT'])
cases=ev.dataset(m); ro=K.Roster(None)
KW=dict(power=2.0,limit_bonus=2,seeds=2)
agg={}; n=0; nch=0
def add(k,r):
    a=agg.setdefault(k,[0,0]); a[0]+=r['leaks']; a[1]+=r['clean']
for c in cases:
    lid=gd.stage_levels(c.theme).get(c.stage); lv=gd.level(lid) if lid else None
    if not lv or not lv.spawns or (lv.height,lv.width)!=(len(c.tiles),len(c.tiles[0])): continue
    n+=1
    d5=Planner(c.kb,ro,Priors()).plan(c.stage,c.tiles,level=lv)['doc']
    for name,doc in (('human',c.human),('v05',d5)):
        bdoc,ch=add_backstops(c.kb,ro,doc,c.tiles,lv); nch+=bool(ch) if name=='human' else 0
        plan,res=sim.plan_from_doc(doc,c.kb,ro,gd,lv.tiles); bplan,bres=sim.plan_from_doc(bdoc,c.kb,ro,gd,lv.tiles)
        add(name+'_native',sim.simulate(lv,gd,plan,**KW))
        add(name+'_backstop',sim.simulate(lv,gd,bplan,**KW))
        add(name+'_smart',sim.simulate(lv,gd,plan,policy_factory=lambda res=res:sim.SmartPolicy(res),**KW))
        add(name+'_backstop_smart',sim.simulate(lv,gd,bplan,policy_factory=lambda res=bres:sim.SmartPolicy(res),**KW))
print('cases',n,'human docs changed',nch)
for k,v in agg.items(): print(k,'leaks',round(v[0]/n,3),'clean',round(v[1]/n,3))
