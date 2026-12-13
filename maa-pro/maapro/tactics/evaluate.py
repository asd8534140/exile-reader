"""離線評估與調參：以官方人工作業為參照（成熟知識庫），量化引擎與 v0.1 草稿的品質，並以座標搜尋調整權重。

沒有遊戲模擬器，無法離線算勝率；這裡的指標是「與人工作業的吻合度」：
- slot_f1：人工條目（去重格子＋戰術類別）與生成條目，同類別且曼哈頓距離 ≤1 視為命中。
- home：生成的阻擋點是否落在人工 replacement_home 1 格內（與 v0.1 draft 指標相同）。
吻合度只能說明「像不像熟練作者」，真正勝率仍須 A/B。
"""
from __future__ import annotations

import copy
import hashlib
from collections import Counter
from dataclasses import dataclass
from typing import Any

from maapro import audit, draft, maares
from maapro.tactics import kb as K
from maapro.tactics.engine import DEFAULT_RULES, Planner, Priors
from maapro.tactics.geo import MapModel


@dataclass
class Case:
    theme: str
    stage: str
    tiles: list[list[dict]]
    human: dict
    kb: K.KB


def dataset(maa: maares.MaaTree, themes=maares.THEMES) -> list[Case]:
    """有地圖、且人工作業吻合地圖（audit map_fit ≥ 0.8）的關卡。"""
    import json
    bd = json.loads(maa.official_path("battle_data.json")[0].read_text(encoding="utf-8"))
    out = []
    for t in themes:
        kb = K.KB.from_battle_data(bd)
        kb.load_groups(maa.load_official(maares.rel_recruitment(t))[0])
        fit = audit.audit(maa, t)["stage_fit"]
        for stage, f in sorted(fit.items()):
            if not f["has_map"] or f["map_fit"] < audit.FIX_MIN_MAP_FIT or stage.endswith("_collapse"):
                continue
            maps = maa.stage_maps(t, stage)
            out.append(Case(t, stage, maps[0]["tiles"], maa.load_official(f["rel"])[0], kb))
    return out


def split(cases: list[Case], test_mod: int = 3) -> tuple[list[Case], list[Case]]:
    """確定性切分（關卡名雜湊），約 1/3 當測試集。"""
    h = lambda c: int(hashlib.sha256(f"{c.theme}/{c.stage}".encode()).hexdigest(), 16) % test_mod  # noqa: E731
    return [c for c in cases if h(c) != 0], [c for c in cases if h(c) == 0]


def entry_class(kb: K.KB, groups: list[str]) -> str | None:
    by = {g.name: g for g in kb.groups}
    cs = Counter(by[g].cls for g in groups if g in by and by[g].cls != K.DEVICE)
    return cs.most_common(1)[0][0] if cs else None


def human_slots(c: Case) -> list[tuple[str, tuple[int, int]]]:
    seen, out = set(), []
    for e in c.human.get("deploy_plan", []):
        cls = entry_class(c.kb, e.get("groups", []))
        p = tuple(e.get("location", []))
        if cls and len(p) == 2 and (cls, p) not in seen:
            seen.add((cls, p))
            out.append((cls, p))
    return out


def train_priors(cases: list[Case]) -> dict[str, dict[str, int]]:
    table: dict[str, Counter] = {}
    for c in cases:
        m = MapModel(c.tiles)
        for cls, p in human_slots(c):
            if m.inside(p):
                table.setdefault(cls, Counter())[m.feature(p)] += 1
    return {k: dict(v) for k, v in table.items()}


def score_doc(c: Case, doc: dict | None) -> dict[str, float]:
    hs = human_slots(c)
    gs = []
    if doc:
        for e in doc.get("deploy_plan", []):
            cls = entry_class(c.kb, e.get("groups", []))
            if cls:
                gs.append((cls, tuple(e["location"])))
    near = lambda a, b: a[0] == b[0] and abs(a[1][0] - b[1][0]) + abs(a[1][1] - b[1][1]) <= 1  # noqa: E731
    tp_g = sum(1 for g in gs if any(near(g, h) for h in hs))
    tp_h = sum(1 for h in hs if any(near(g, h) for g in gs))
    prec = tp_g / len(gs) if gs else 0.0
    rec = tp_h / len(hs) if hs else 0.0
    f1 = 2 * prec * rec / (prec + rec) if prec + rec else 0.0
    home = bool(doc) and draft.home_agreement(doc, c.human)
    return {"precision": prec, "recall": rec, "f1": f1, "home": float(home)}


def run(cases: list[Case], method: str, priors: dict | None = None, rules: dict | None = None) -> dict[str, Any]:
    rows = []
    for c in cases:
        if method == "draft_v01":
            doc = draft.generate(c.stage, c.tiles, {g.name for g in c.kb.groups})
        else:
            doc = Planner(c.kb, K.Roster(None), Priors(priors), rules).plan(c.stage, c.tiles)["doc"]
        rows.append({"theme": c.theme, "stage": c.stage, **score_doc(c, doc)})
    n = max(len(rows), 1)
    agg = {k: round(sum(r[k] for r in rows) / n, 4) for k in ("precision", "recall", "f1", "home")}
    return {"method": method, "n": len(rows), **agg, "rows": rows}


def tune(train: list[Case], priors: dict, rules: dict | None = None, rounds: int = 2,
         steps=(0.0, 0.5, 2.0)) -> tuple[dict, list[dict]]:
    """座標搜尋：每次調一個權重（乘上 steps 中的倍數），保留讓訓練集 f1+home 提升的值。確定性、CPU 即可。"""
    best = copy.deepcopy(rules or DEFAULT_RULES)
    obj = lambda r: (lambda s: s["f1"] + 0.5 * s["home"])(run(train, "engine", priors, r))  # noqa: E731
    cur = obj(best)
    log = [{"step": "init", "objective": round(cur, 4)}]
    for _ in range(rounds):
        improved = False
        for k in sorted(best["weights"]):
            base = best["weights"][k]
            for mult in steps:
                trial = copy.deepcopy(best)
                trial["weights"][k] = base * mult if base else (mult - 1.0)
                v = obj(trial)
                if v > cur + 1e-6:
                    best, cur, improved = trial, v, True
                    log.append({"step": f"{k}×{mult}", "objective": round(cur, 4)})
            base = best["weights"][k]
        if not improved:
            break
    return best, log
