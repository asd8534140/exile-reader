"""統一戰場狀態。所有欄位都來自辨識或 MaaCore 回報，附信心值；顧問只讀這個結構。

座標：格子用 MAA 作業座標 (x, y)（y 由上往下，與 deploy_plan location 相同）；敵人位置為浮點格座標。
"""
from __future__ import annotations

from dataclasses import asdict, dataclass, field
from typing import Any

PHASES = ("unknown", "start", "running", "paused", "end", "anomaly")
DIRS = ("right", "down", "left", "up")


@dataclass
class Card:
    """待部署區的一張卡。cost/role 由辨識取得；elite/skill 由編隊資料（MAA 回報）補上。"""
    name: str
    cost: int | None = None
    available: bool = False
    cooling: bool = False
    redeploy_s: float | None = None  # 再部署剩餘秒數（未知為 None）
    role: str = ""
    elite: int | None = None
    skill: int | None = None
    conf: float = 1.0


@dataclass
class Unit:
    """已部署幹員。"""
    name: str
    tile: tuple[int, int]
    direction: str = "right"
    hp_ratio: float | None = None
    skill_ready: bool | None = None
    skill_active: bool | None = None
    blocking: int | None = None
    conf: float = 1.0


@dataclass
class Enemy:
    """敵人：位置、移動方向、距離藍門（沿路線格數）、威脅值。"""
    id: int
    pos: tuple[float, float]
    heading: tuple[float, float] = (0.0, 0.0)
    dist_to_gate: float | None = None
    threat: float = 1.0
    blocked: bool = False
    flying: bool = False
    hp_ratio: float | None = None
    name: str = ""
    route: int | None = None
    conf: float = 1.0


@dataclass
class BattleState:
    t: float
    stage: str = ""
    phase: str = "running"
    cost: int | None = None
    cost_conf: float = 1.0
    kills: int | None = None
    total: int | None = None
    life: int | None = None
    deploy_left: int | None = None
    cards: list[Card] = field(default_factory=list)
    units: list[Unit] = field(default_factory=list)
    enemies: list[Enemy] = field(default_factory=list)
    conf: float = 1.0
    source: str = "sim"
    frame: int = 0
    # 通用欄位：同一格式供六大肉鴿、主線、活動、EX、突襲共用（v0.6.1 只整合傀影）
    mode: str = "roguelike"  # roguelike / main / activity / ex / raid ...
    theme: str = ""  # 肉鴿主題（Phantom 等）；其他模式留空

    # ---- 便利查詢 ---------------------------------------------------------------------------
    def card(self, name: str) -> Card | None:
        return next((c for c in self.cards if c.name == name), None)

    def unit(self, name: str) -> Unit | None:
        return next((u for u in self.units if u.name == name), None)

    def occupied(self, tile) -> bool:
        return any(tuple(u.tile) == tuple(tile) for u in self.units)

    # ---- 序列化 -----------------------------------------------------------------------------
    def to_dict(self) -> dict[str, Any]:
        return asdict(self)

    @classmethod
    def from_dict(cls, d: dict[str, Any]) -> "BattleState":
        d = dict(d)
        cards = [Card(**c) for c in d.pop("cards", [])]
        units = [Unit(**{**u, "tile": tuple(u["tile"])}) for u in d.pop("units", [])]
        enemies = [Enemy(**{**e, "pos": tuple(e["pos"]), "heading": tuple(e.get("heading", (0, 0)))})
                   for e in d.pop("enemies", [])]
        known = {k: v for k, v in d.items() if k in cls.__dataclass_fields__}
        return cls(**known, cards=cards, units=units, enemies=enemies)

    def validate(self) -> list[str]:
        errs = []
        if self.phase not in PHASES:
            errs.append(f"phase {self.phase!r}")
        for u in self.units:
            if u.direction not in DIRS:
                errs.append(f"unit {u.name} direction {u.direction!r}")
            if u.hp_ratio is not None and not 0 <= u.hp_ratio <= 1.0001:
                errs.append(f"unit {u.name} hp_ratio {u.hp_ratio}")
        for x in [self.cost_conf, self.conf] + [c.conf for c in self.cards] + [u.conf for u in self.units] + \
                [e.conf for e in self.enemies]:
            if not 0 <= x <= 1:
                errs.append(f"conf {x}")
                break
        names = [u.name for u in self.units]
        if len(names) != len(set(names)):
            errs.append("duplicate unit names")
        return errs
