"""v0.6.1：用假 MaaCore（v0.5 模擬器的原生策略）產生 shadow 事件，逐筆餵給 ShadowHub，檢查分歧記錄、確認、延遲與磁碟上限。
不是真實 MaaCore 行為，只驗證 shadow 管線。

    MAA_ROOT=... AGD_ROOT=... python tools/v061_shadow_replay.py --stages 12 --log-dir /tmp/shadowlog
"""
import argparse
import json
import os
import sys
from collections import Counter
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))
from maapro import maares  # noqa: E402
from maapro.battle import fakecore, shadow as SH  # noqa: E402
from maapro.gamedata import GameData  # noqa: E402
from maapro.tactics import evaluate as E, kb as K, sim, tpack  # noqa: E402


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--stages", type=int, default=12)
    ap.add_argument("--theme", default="Phantom")
    ap.add_argument("--log-dir", required=True)
    ap.add_argument("--max-mb", type=float, default=2.0)
    a = ap.parse_args()
    maa, agd = os.environ["MAA_ROOT"], os.environ["AGD_ROOT"]
    m, gd = maares.MaaTree(maa), GameData(agd)
    fac = SH.advisor_factory(maa, agd)
    log = SH.CappedLog(a.log_dir, int(a.max_mb * 1024 * 1024), 20)
    tot, lat, n = Counter(), [], 0
    kb = tpack.load_kb(m, a.theme)[0]
    for c in [c for c in E.dataset(m) if c.theme == a.theme][:a.stages]:
        lid = gd.stage_levels(c.theme).get(c.stage)
        lv = gd.level(lid) if lid else None
        if not lv or not lv.spawns:
            continue
        plan, res = sim.plan_from_doc(c.human, kb, K.Roster(None), gd, lv.tiles)
        evs = fakecore.events(lv, gd, plan, theme=c.theme, stage=c.stage, extra_cards=[r["oper"] for r in res],
                              power=2.0, limit_bonus=2, sp_cap=True)
        hub = SH.ShadowHub(log, fac)
        for e in evs:
            hub.handle_batch([e])
        s = hub.summaries[0]
        tot.update(s["stats"])
        lat.append(s["decide_ms"]["max"] or 0)
        n += 1
    why = Counter()
    for f in sorted(Path(a.log_dir).glob("divergence.jsonl*")):
        for line in f.read_text(encoding="utf-8").splitlines():
            d = json.loads(line)
            if d["kind"] == "advisor_only":
                sg = d["suggestion"]
                why[f'{sg["kind"]}:{sg.get("reason", "")}'] += 1
    print(json.dumps({"battles": n, "stats": dict(tot), "decide_ms_max": max(lat, default=0),
                      "log_bytes": log.usage(), "advisor_only_by_reason(kept log)": dict(why.most_common(8))},
                     ensure_ascii=False, indent=1))


if __name__ == "__main__":
    main()
