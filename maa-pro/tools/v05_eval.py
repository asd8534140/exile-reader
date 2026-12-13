"""v0.5 離線評估（需要環境變數 MAA_ROOT、AGD_ROOT）。結果見 docs/V0.5.md、docs/data/v05-eval.json。"""
import sys,time,json; sys.path.insert(0, str(__import__('pathlib').Path(__file__).resolve().parents[1]))
from maapro import maares
from maapro.gamedata import GameData
from maapro.tactics import evaluate as ev, sim, kb as K
from maapro.tactics.engine import Planner, Priors, add_backstops
m=maares.MaaTree(__import__('os').environ['MAA_ROOT'])
gd=GameData(__import__('os').environ['AGD_ROOT'])
cases=ev.dataset(m); tr,te=ev.split(cases); ro=K.Roster(None)
KW=dict(power=2.0,limit_bonus=2,seeds=2)
out={}
for split,cs in (('test',te),('train',tr)):
    agg={}; n=0
    def add(k,d):
        a=agg.setdefault(k,{})
        for x,v in d.items():
            if isinstance(v,(int,float)): a[x]=a.get(x,0)+v
    for c in cs:
        lid=gd.stage_levels(c.theme).get(c.stage); lv=gd.level(lid) if lid else None
        if not lv or not lv.spawns or (lv.height,lv.width)!=(len(c.tiles),len(c.tiles[0])): continue
        n+=1
        P=Planner(c.kb,ro,Priors())
        docs={'human':c.human,'v04':P.plan(c.stage,c.tiles)['doc'],'v05':P.plan(c.stage,c.tiles,level=lv)['doc'],
              'v05_aggro':Planner(c.kb,ro,Priors(),{'weights':{'aggro':-1.0}}).plan(c.stage,c.tiles,level=lv)['doc']}
        for k in ('v04','v05','v05_aggro'): add('match_'+k,ev.score_doc(c,docs[k]))
        docs['human_backstop']=add_backstops(c.kb,ro,c.human,c.tiles,lv)[0]
        for k,doc in docs.items():
            plan,res=sim.plan_from_doc(doc,c.kb,ro,gd,lv.tiles)
            add('sim_'+k,sim.simulate(lv,gd,plan,**KW))
            if k in ('human','v05'):
                add('sim_'+k+'_smart',sim.simulate(lv,gd,plan,policy_factory=lambda res=res:sim.SmartPolicy(res),**KW))
    out[split]={'cases':n,**{k:{x:round(v/n,3) for x,v in a.items() if x in('f1','home','precision','recall','clean','leaks','life_lost','deaths','unresolved')} for k,a in agg.items()}}
json.dump(out,open(sys.argv[1] if len(sys.argv)>1 else 'v05-eval.json','w'),ensure_ascii=False,indent=1)
for s,d in out.items():
    print(s,d['cases'])
    for k,v in d.items():
        if k!='cases': print(' ',k,v)
