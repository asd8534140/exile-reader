"""v0.6 閉環評估（需要 MAA_ROOT、AGD_ROOT）。模擬器相對比較，不是真實勝率。

用法：python tools/v06_eval.py <variant> [N] > out.json；summarize：python tools/v06_eval.py summarize a.json b.json ...
變體：native / smart(v0.5 模擬器內建、讀內部真值) / adv(顧問，乾淨感知) / adv_noise / adv_noise_fail /
      adv_noise_fail_noverify（樂觀提交對照） / adv_p02（0.2 秒感知週期）
"""
import json, os, random, sys
from pathlib import Path
sys.path.insert(0, str(Path(__file__).resolve().parents[1]))

NOISE = dict(hp_sigma=0.1, pos_sigma=0.3, miss=0.1, ghost=0.05, cost_err=0.05, skill_flip=0.05, low_conf=0.03)
SEEDS = 2


def run(variant, N):
    from maapro import maares
    from maapro.gamedata import GameData
    from maapro.tactics import evaluate as ev, sim, kb as K
    from maapro.battle import simloop as SL
    from maapro.battle.advisor import Rules
    m = maares.MaaTree(os.environ['MAA_ROOT']); gd = GameData(os.environ['AGD_ROOT'])
    cases = ev.dataset(m); ro = K.Roster(None)
    test = {(c.theme, c.stage) for c in ev.split(cases)[1]}
    common = dict(power=2.0, limit_bonus=2, sp_cap=True)
    adv = {'adv': {}, 'adv_noise': dict(noise=SL.Noise(**NOISE)), 'adv_noise_fail': dict(noise=SL.Noise(**NOISE), fail=0.2),
           'adv_noise_fail_noverify': dict(noise=SL.Noise(**NOISE), fail=0.2, verify=False),
           'adv_p02': dict(period=0.2, rules=Rules(debounce=1))}
    out = {}
    for c in cases[:N]:
        lid = gd.stage_levels(c.theme).get(c.stage); lv = gd.level(lid) if lid else None
        if not lv or not lv.spawns:
            continue
        plan, res = sim.plan_from_doc(c.human, c.kb, ro, gd, lv.tiles)
        agg = {}
        for s in range(SEEDS):
            if variant == 'native':
                r = sim.Battle(lv, gd, plan, seed=s, **common).run()
            elif variant == 'smart':
                r = sim.Battle(lv, gd, plan, seed=s, policy=sim.SmartPolicy(res), **common).run()
            else:
                r, p = SL.run(lv, gd, plan, res, seed=s, **common, **adv[variant])
                r['fail_events'] = sum(1 for e in p.tr.events if e['event'] == 'failed')
            for k, v in r.items():
                agg[k] = agg.get(k, 0) + v / SEEDS
        out[f"{c.theme}/{c.stage}/{'test' if (c.theme, c.stage) in test else 'train'}"] = {k: round(v, 3) for k, v in agg.items()}
    return out


def summarize(files):
    data = {Path(f).stem: json.loads(Path(f).read_text()) for f in files}
    base = data.get('native')
    keys = sorted(set.intersection(*(set(d) for d in data.values())))
    rows = {}
    rng = random.Random(0)
    for name, d in data.items():
        L = [d[k]['leaks'] for k in keys]; D = [d[k]['deaths'] for k in keys]
        row = {'n': len(keys), 'leaks': round(sum(L) / len(L), 3), 'deaths': round(sum(D) / len(D), 3),
               'clean': round(sum(1 for x in L if x < 0.5) / len(L), 3),
               'handoff': round(sum(d[k].get('handoff', 0) for k in keys) / len(keys), 3)}
        if base is not None and name != 'native':
            diff = [d[k]['leaks'] - base[k]['leaks'] for k in keys]
            boots = sorted(sum(rng.choice(diff) for _ in diff) / len(diff) for _ in range(2000))
            row['leaks_vs_native'] = round(sum(diff) / len(diff), 3)
            row['ci95'] = [round(boots[50], 3), round(boots[1949], 3)]
        rows[name] = row
    return rows


if __name__ == '__main__':
    if sys.argv[1] == 'summarize':
        print(json.dumps(summarize(sys.argv[2:]), ensure_ascii=False, indent=1))
    else:
        print(json.dumps(run(sys.argv[1], int(sys.argv[2]) if len(sys.argv) > 2 else 10**6), ensure_ascii=False))
