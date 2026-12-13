"""假 MaaCore：用 v0.5 模擬器的「原生」策略產生與測試版 MaaCore 相同格式的 shadow 事件流。
用途：沒有遊戲時，端到端測試 shadow 伺服器、分歧記錄、磁碟上限與回放（不是真實 MaaCore 行為）。"""
from __future__ import annotations

import itertools

from maapro.tactics import sim
from maapro.battle.shadow import SUPPORTED_BASE, SUPPORTED_PATCH

_ids = itertools.count(1)


class _Recorder(sim.Policy):
    def __init__(self, battle_id: str, every: float = 0.2, cards: list[str] | None = None):
        self.bid, self.every, self.cards = battle_id, every, cards or []
        self.events: list[dict] = []
        self.next_t = 0.0
        self.frame = 0
        self.seen = 0
        self.aid = 0

    def tick(self, b: sim.Battle) -> None:
        # 與測試版 MaaCore 相同順序：update_cost/update_kills → 送快照 → 原生決策（do_best_deploy 等）
        self._snapshot(b)
        super().tick(b)
        for e in b.events[self.seen:]:
            self.seen += 1
            if e[1] not in ("deploy", "retreat", "skill"):
                continue
            self.aid += 1
            op = next((o for o in reversed(b.ops) if o.st.name == e[2]), None)
            tile = e[3] if len(e) > 3 else (op.tile if op else (-1, -1))
            self.events.append({"type": "native_action", "battle_id": self.bid, "action_id": self.aid, "frame": self.frame,
                                "t_ms": int(b.t * 1000), "kind": e[1], "name": e[2], "role": "",
                                "x": tile[0], "y": tile[1], "direction": op.direction if (op and e[1] == "deploy") else "none",
                                "issued": True, "kills": b.kills, "cost": int(b.dp)})

    def _snapshot(self, b: sim.Battle) -> None:
        if b.t + 1e-9 >= self.next_t:
            self.next_t = b.t + self.every
            self.frame += 1
            alive = {o.st.name: o for o in b.ops if o.alive}
            cards = []
            for name in self.cards:
                if name in alive:
                    continue
                st = b.stats(name, 2)
                cool = b.respawn.get(name, -1) > b.t
                cards.append({"name": name, "role": st.profession if st else "", "cost": st.cost if st else 0,
                              "available": bool(st) and not cool and st.cost <= b.dp, "cooling": cool, "index": 0})
            self.events.append({"type": "frame", "battle_id": self.bid, "frame": self.frame, "t_ms": int(b.t * 1000),
                                "cost": int(b.dp), "kills": b.kills, "total_kills": b.total, "speedup": True,
                                "cards": cards, "battlefield": [{"name": n, "role": "", "x": o.tile[0], "y": o.tile[1]}
                                                                for n, o in alive.items()], "dropped": 0})


def events(level, gd, plan: list[dict], *, theme: str, stage: str, extra_cards: list[str] = (), seed: int = 0,
           every: float = 0.2, **kw) -> list[dict]:
    bid = f"fake-{next(_ids)}"
    names = [p["oper"] for p in plan] + [c for c in extra_cards if c not in {p["oper"] for p in plan}]
    rec = _Recorder(bid, every, names)
    begin = {"type": "battle_begin", "v": 1, "mode": "shadow", "battle_id": bid, "maa_version": "fake",
             "patch": SUPPORTED_PATCH, "base": SUPPORTED_BASE, "game_mode": "roguelike", "theme": theme, "difficulty": 0,
             "stage": stage, "level_id": level.level_id, "width": level.width, "height": level.height,
             "elites": [{"name": n, "elite": 2} for n in names]}
    b = sim.Battle(level, gd, plan, seed=seed, policy=rec, **kw)
    r = b.run()
    end = {"type": "battle_end", "battle_id": bid, "reason": "end", "frames": rec.frame, "kills": b.kills,
           "total_kills": b.total, "dropped": 0, "_sim": r}
    return [begin] + rec.events + [end]
