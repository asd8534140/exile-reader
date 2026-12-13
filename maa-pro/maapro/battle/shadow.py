"""v0.6.1 Shadow Mode：接收測試版 MaaCore 的唯寫事件流，只觀察、提出建議、記錄分歧，絕不回傳任何操作。

事件（MaaCore → 顧問，JSON Lines，見 maacore/README.md）：
  battle_begin  {battle_id, maa_version, patch, base, theme, stage, level_id, width, height, elites[]}
  frame         {battle_id, frame, t_ms, cost, kills, total_kills, speedup, cards[], battlefield[], image?, dropped}
  native_action {battle_id, action_id, frame, t_ms, kind, name, role, x, y, direction, issued, kills, cost}
  battle_end    {battle_id, reason, frames, kills, total_kills, dropped}

四種狀態明確區分：
  suggested  顧問建議（shadow 下永不執行）
  issued     MaaCore 已送出輸入（native_action.issued=true；MaaCore 會立刻樂觀登記，不代表成功）
  confirmed  之後的幀看到結果（部署：卡片消失且出現在已部署清單；撤退：從清單消失）
  failed     逾時沒看到結果
分歧：agree / diff_oper / diff_tile / diff_kind / native_only / advisor_only，連同前後幀快照寫入有上限的記錄檔。
"""
from __future__ import annotations

import json
import os
import socketserver
import threading
import time
from collections import Counter, deque
from dataclasses import dataclass, field
from pathlib import Path
from typing import Any, Callable

from maapro.battle.advisor import Action, Advisor
from maapro.battle.state import BattleState, Card, Unit

SUPPORTED_BASE = "v6.23.3"
SUPPORTED_PATCH = "maapro-shadow-0.6.1"
MATCH_WINDOW_MS = 3000
CONFIRM_MS = 3000
CONTEXT_BEFORE = 6
CONTEXT_AFTER = 3


# ---- MaaCore 快照 → BattleState ---------------------------------------------------------------
def to_state(ev: dict, begin: dict, directions: dict[str, str] | None = None, limit: int | None = None) -> BattleState:
    """MaaCore 自己辨識到的資料（費用、擊殺、卡片、已部署格子）。血量、技能、敵人 MaaCore 沒有 → None／空。"""
    directions = directions or {}
    # MaaCore 的 available＝「現在買得起」（DeploymentOper.available）；BattleState.available＝「卡在、沒冷卻」，
    # 買不買得起由顧問用 cost 自己比 → 這裡不能直接照抄，否則顧問會把等費中的幹員當成不在而去找替補。
    cards = [Card(c["name"], c.get("cost"), not c.get("cooling"), bool(c.get("cooling")), None,
                  c.get("role", "")) for c in ev.get("cards", [])]
    units = [Unit(u["name"], (int(u["x"]), int(u["y"])), directions.get(u["name"], "right")) for u in ev.get("battlefield", [])]
    deploy_left = None if limit is None else max(0, limit - len(units))
    return BattleState(t=ev.get("t_ms", 0) / 1000.0, stage=begin.get("stage", ""), phase="running", cost=ev.get("cost"),
                       cost_conf=1.0, kills=ev.get("kills"), total=ev.get("total_kills"), deploy_left=deploy_left,
                       cards=cards, units=units, enemies=[], conf=1.0, source="maacore", frame=int(ev.get("frame", 0)),
                       mode=begin.get("game_mode", "roguelike"), theme=begin.get("theme", ""))


# ---- 有上限的記錄 -----------------------------------------------------------------------------
class CappedLog:
    """JSONL 記錄：單檔超過 max_bytes/2 就輪替，只保留 current 與 .1 → 總量 ≤ max_bytes。
    分歧事件引用的截圖複製到 frames/，最多 max_frames 張（刪最舊的）。"""

    def __init__(self, root: str | Path, max_bytes: int = 50 * 1024 * 1024, max_frames: int = 200):
        self.root = Path(root)
        self.root.mkdir(parents=True, exist_ok=True)
        self.max_bytes, self.max_frames = max_bytes, max_frames
        self.lock = threading.Lock()

    def write(self, name: str, obj: dict) -> None:
        line = json.dumps(obj, ensure_ascii=False, separators=(",", ":")) + "\n"
        p = self.root / name
        with self.lock:
            if p.exists() and p.stat().st_size + len(line.encode()) > self.max_bytes // 2:
                p.replace(p.with_suffix(p.suffix + ".1"))
            with p.open("a", encoding="utf-8") as fh:
                fh.write(line)

    def keep_frame(self, src: str | None, tag: str) -> str | None:
        if not src or not os.path.isfile(src):
            return None
        d = self.root / "frames"
        d.mkdir(exist_ok=True)
        dst = d / f"{tag}.jpg"
        try:
            dst.write_bytes(Path(src).read_bytes())
        except OSError:
            return None
        files = sorted(d.glob("*.jpg"), key=lambda f: f.stat().st_mtime)
        for f in files[:max(0, len(files) - self.max_frames)]:
            f.unlink(missing_ok=True)
        return str(dst)

    def usage(self) -> int:
        return sum(f.stat().st_size for f in self.root.rglob("*") if f.is_file())


# ---- 單場戰鬥 ---------------------------------------------------------------------------------
@dataclass
class Suggestion:
    id: str
    action: Action
    t_ms: int
    frame: int
    seen: int = 1
    matched: bool = False


@dataclass
class NativeAct:
    ev: dict
    status: str = "issued"


class ShadowBattle:
    def __init__(self, begin: dict, advisor: Advisor | None, log: CappedLog, *, limit: int | None = None):
        self.begin, self.adv, self.log = begin, advisor, log
        self.id = begin["battle_id"]
        self.limit = limit
        self.frames: deque[dict] = deque(maxlen=CONTEXT_BEFORE)
        self.suggestions: list[Suggestion] = []
        self.native: list[NativeAct] = []
        self.directions: dict[str, str] = {}
        self.awaiting: list[dict] = []  # 分歧事件等待後續幀
        self.stats = Counter()
        self.latency: list[float] = []
        self.last_frame = 0
        self.skill_observable = False  # 快照帶 skill_ready 時（之後版本或辨識補上）才比對技能
        self.warnings = []
        if begin.get("base") != SUPPORTED_BASE or begin.get("patch") != SUPPORTED_PATCH:
            self.warnings.append(f"version mismatch: base={begin.get('base')} patch={begin.get('patch')}")

    # 幀
    def on_frame(self, ev: dict, decide: bool = True) -> list[Suggestion]:
        fno = int(ev.get("frame", 0))
        if fno <= self.last_frame:
            self.stats["frame_out_of_order"] += 1
            return []
        self.last_frame = fno
        s = to_state(ev, self.begin, self.directions, self.limit)
        self._confirm_native(ev, s)
        snap = {"frame": fno, "t_ms": ev.get("t_ms"), "cost": ev.get("cost"), "kills": ev.get("kills"),
                "cards": ev.get("cards"), "battlefield": ev.get("battlefield"), "image": ev.get("image")}
        for w in self.awaiting:
            w["after"].append(snap)
        done = [w for w in self.awaiting if len(w["after"]) >= CONTEXT_AFTER]
        for w in done:
            self._flush(w)
        self.awaiting = [w for w in self.awaiting if w not in done]
        self.frames.append(snap)
        out = []
        if decide and self.adv is not None:
            t0 = time.perf_counter()
            acts = [a for a in self.adv.decide(s) if a.hand]
            ms = (time.perf_counter() - t0) * 1000
            self.latency.append(ms)
            self.stats["decided_frames"] += 1
            for i, a in enumerate(acts[:3]):
                prev = next((x for x in self.suggestions if not x.matched and _same(x.action, a)), None)
                if prev:
                    prev.seen += 1
                    continue
                sg = Suggestion(f"{self.id}:{fno}:{i}", a, int(ev.get("t_ms", 0)), fno)
                self.suggestions.append(sg)
                out.append(sg)
                self.stats["suggested"] += 1
        else:
            self.stats["stale_frames_skipped"] += 1
        self._expire(int(ev.get("t_ms", 0)))
        return out

    # 原生動作
    def on_native(self, ev: dict) -> str:
        self.stats["native_" + ev.get("kind", "?")] += 1
        if not ev.get("issued"):
            self.stats["native_not_issued"] += 1
            return "not_issued"
        if ev.get("kind") == "deploy" and ev.get("direction") not in (None, "none"):
            self.directions[ev["name"]] = ev["direction"]
        self.native.append(NativeAct(ev))
        if ev.get("kind") == "skill" and not self.skill_observable:
            self.stats["skill_unobservable"] += 1  # MaaCore 快照沒有技能狀態，顧問無從建議：不算分歧
            return "skill_unobservable"
        t = int(ev.get("t_ms", 0))
        best, verdict = None, "native_only"
        for sg in self.suggestions:
            if sg.matched or abs(t - sg.t_ms) > MATCH_WINDOW_MS:
                continue
            v = _compare(sg.action, ev)
            rank = ["agree", "diff_tile", "diff_oper", "diff_kind"].index(v)
            if best is None or rank < best[0]:
                best = (rank, sg, v)
        if best is not None and best[2] != "diff_kind":
            best[1].matched = True
            verdict = best[2]
        self.stats[verdict] += 1
        if verdict != "agree":
            self._event(verdict, ev, best[1] if best and best[2] != "diff_kind" else None)
        return verdict

    def on_end(self, ev: dict) -> dict:
        self._expire(10 ** 12)
        for w in self.awaiting:
            self._flush(w)
        self.awaiting = []
        for n in self.native:
            if n.status == "issued":
                n.status = "unconfirmed_at_end"
                self.stats["native_unconfirmed"] += 1
        lat = sorted(self.latency)
        summary = {"type": "battle_summary", "battle_id": self.id, "stage": self.begin.get("stage"),
                   "theme": self.begin.get("theme"), "level_id": self.begin.get("level_id"),
                   "reason": ev.get("reason"), "frames": ev.get("frames"), "dropped_by_core": ev.get("dropped"),
                   "stats": dict(self.stats), "warnings": self.warnings,
                   "decide_ms": {"p50": round(lat[len(lat) // 2], 2) if lat else None,
                                 "p95": round(lat[int(len(lat) * 0.95)], 2) if lat else None,
                                 "max": round(lat[-1], 2) if lat else None},
                   "advisor": self.adv is not None}
        self.log.write("battles.jsonl", summary)
        return summary

    # 內部
    def _confirm_native(self, ev: dict, s: BattleState) -> None:
        t = int(ev.get("t_ms", 0))
        cards = {c.name for c in s.cards}
        for n in self.native:
            if n.status != "issued":
                continue
            a = n.ev
            u = s.unit(a["name"]) if a.get("name") else None
            ok = False
            if a["kind"] == "deploy":
                # MaaCore 樂觀登記：已部署清單本身不可信，要求待部署區卡片也消失
                ok = u is not None and a["name"] not in cards
            elif a["kind"] == "retreat":
                ok = u is None
            elif a["kind"] == "skill":
                ok = True  # MaaCore 快照沒有技能狀態：只記為 issued，不判定
                n.status = "issued_only"
                continue
            if ok:
                n.status = "confirmed"
                self.stats["native_confirmed_" + a["kind"]] += 1
            elif t - int(a.get("t_ms", 0)) > CONFIRM_MS:
                n.status = "failed"
                self.stats["native_failed_" + a["kind"]] += 1
                self._event("native_failed", a, None)

    def _expire(self, t_ms: int) -> None:
        keep = []
        for sg in self.suggestions:
            if sg.matched:
                continue
            if t_ms - sg.t_ms > MATCH_WINDOW_MS:
                if sg.seen >= 2:  # 至少連續兩幀都這樣建議才算分歧（抗單幀雜訊）
                    self.stats["advisor_only"] += 1
                    self._event("advisor_only", None, sg)
                else:
                    self.stats["advisor_transient"] += 1
                continue
            keep.append(sg)
        self.suggestions = keep

    def _event(self, kind: str, native: dict | None, sg: Suggestion | None) -> None:
        w = {"type": "divergence", "battle_id": self.id, "kind": kind, "stage": self.begin.get("stage"),
             "native": native, "suggestion": ({**sg.action.to_dict(), "suggestion_id": sg.id, "frame": sg.frame,
                                               "t_ms": sg.t_ms, "seen": sg.seen} if sg else None),
             "before": list(self.frames), "after": []}
        self.awaiting.append(w)

    def _flush(self, w: dict) -> None:
        imgs = []
        for snap in (w["before"][-1:] + w["after"][:1]):
            kept = self.log.keep_frame(snap.get("image"), f"{self.id}_{snap['frame']}")
            if kept:
                imgs.append(kept)
        w["kept_images"] = imgs
        self.log.write("divergence.jsonl", w)


def _int(x) -> int | None:
    try:
        return int(x)
    except (TypeError, ValueError):
        return None


def _same(a: Action, b: Action) -> bool:
    return a.kind == b.kind and a.oper == b.oper and tuple(a.tile or ()) == tuple(b.tile or ())


def _compare(a: Action, ev: dict) -> str:
    if a.kind != ev.get("kind"):
        return "diff_kind"
    tile = (int(ev.get("x", -99)), int(ev.get("y", -99)))
    same_tile = a.tile is not None and tuple(a.tile) == tile
    if a.oper == ev.get("name") and (same_tile or a.kind == "skill"):
        return "agree"
    if a.oper == ev.get("name"):
        return "diff_tile"
    return "diff_oper"


# ---- 會話與伺服器 -----------------------------------------------------------------------------
class ShadowHub:
    """多場戰鬥分派；advisor_factory(begin) → (Advisor | None, characterLimit | None)。"""

    def __init__(self, log: CappedLog, advisor_factory: Callable[[dict], tuple[Advisor | None, int | None]] | None = None):
        self.log = log
        self.factory = advisor_factory
        self.battles: dict[str, ShadowBattle] = {}
        self.summaries: list[dict] = []
        self.errors = Counter()
        self.lock = threading.Lock()

    def handle_batch(self, events: list[dict]) -> None:
        """一批事件依序處理；同一戰鬥若批內有更新的幀，舊幀只更新追蹤、不跑顧問（過期資料直接丟棄）。"""
        latest: dict[str, int] = {}
        for ev in events:
            if isinstance(ev, dict) and ev.get("type") == "frame":
                n = _int(ev.get("frame"))
                if n is not None:
                    latest[ev.get("battle_id", "")] = max(latest.get(ev.get("battle_id", ""), 0), n)
        with self.lock:
            for ev in events:
                try:
                    self._one(ev, latest)
                except Exception as e:  # noqa: BLE001 - 顧問出錯不影響後續事件
                    self.errors[type(e).__name__] += 1

    def _one(self, ev: dict, latest: dict[str, int]) -> None:
        if not isinstance(ev, dict):
            self.errors["not_object"] += 1
            return
        t, bid = ev.get("type"), ev.get("battle_id", "")
        if t == "battle_begin":
            adv, limit = (None, None)
            if self.factory is not None:
                try:
                    adv, limit = self.factory(ev)
                except Exception:  # noqa: BLE001
                    self.errors["advisor_factory"] += 1
            self.battles[bid] = ShadowBattle(ev, adv, self.log, limit=limit)
            return
        b = self.battles.get(bid)
        if b is None:
            self.errors["unknown_battle"] += 1
            return
        if t == "frame":
            b.on_frame(ev, decide=int(ev["frame"]) >= latest.get(bid, 0))
        elif t == "native_action":
            b.on_native(ev)
        elif t == "battle_end":
            self.summaries.append(b.on_end(ev))
            del self.battles[bid]
        else:
            self.errors["unknown_type"] += 1


class _Handler(socketserver.StreamRequestHandler):
    def handle(self):
        hub: ShadowHub = self.server.hub  # type: ignore[attr-defined]
        q: deque[dict] = deque()
        cv = threading.Condition()
        done = threading.Event()

        def worker():
            while not (done.is_set() and not q):
                with cv:
                    cv.wait_for(lambda: q or done.is_set(), timeout=0.2)
                    batch = list(q)
                    q.clear()
                if batch:
                    hub.handle_batch(batch)
        th = threading.Thread(target=worker, daemon=True)
        th.start()
        for line in self.rfile:  # 只讀不寫：shadow 模式不回任何東西給 MaaCore
            try:
                ev = json.loads(line)
            except ValueError:
                hub.errors["parse"] += 1
                continue
            with cv:
                q.append(ev)
                cv.notify()
        done.set()
        with cv:
            cv.notify()
        th.join(timeout=5)


class ShadowServer(socketserver.ThreadingTCPServer):
    allow_reuse_address = True
    daemon_threads = True

    def __init__(self, hub: ShadowHub, port: int = 0):
        super().__init__(("127.0.0.1", port), _Handler)
        self.hub = hub

    @property
    def port(self) -> int:
        return self.server_address[1]

    def start(self) -> threading.Thread:
        th = threading.Thread(target=self.serve_forever, daemon=True)
        th.start()
        return th


def advisor_factory(maa_root: str | None, gamedata_root: str | None) -> Callable[[dict], tuple[Advisor | None, int | None]]:
    """依 battle_begin 的關卡與本場卡片建立顧問：官方作業（本機 MAA 資源）＋本機 ArknightsGameData。"""
    from maapro import maares
    from maapro.gamedata import GameData
    from maapro.tactics import kb as K, sim, tpack
    m = maares.MaaTree(maa_root) if maa_root else None
    gd = GameData(gamedata_root) if gamedata_root else None
    kbs: dict[str, Any] = {}

    def make(begin: dict):
        if gd is None:
            return None, None
        level = gd.level(begin["level_id"].lower()) if begin.get("level_id") else None
        # 剩餘部署數：關卡 characterLimit 會被收藏品等加成改變，MaaCore 也沒辨識畫面上的剩餘數 → 視為未知
        limit = None
        elites = {e["name"]: int(e.get("elite", 2)) for e in begin.get("elites", [])}
        plan: list[dict] = []
        theme, stage = begin.get("theme", ""), begin.get("stage", "")
        if m is not None and level is not None:
            rel = m.autopilot_files(theme).get(stage)
            if rel is not None:
                if theme not in kbs:
                    kbs[theme] = tpack.load_kb(m, theme)[0]
                roster = K.Roster(elites or None)
                plan, _ = sim.plan_from_doc(m.load_official(rel)[0], kbs[theme], roster, gd, level.tiles)
        return Advisor(gd, level, plan, elites=elites), limit
    return make


class ActionGate:
    """（接管模式預備，本輪不啟用）防止延遲或重複的建議被執行：
    battle_id 必須是目前這場、frame 不得落後最新幀超過 max_lag、同一 action id 只接受一次。"""

    def __init__(self, max_lag: int = 1):
        self.battle = ""
        self.latest = 0
        self.max_lag = max_lag
        self.done: set[str] = set()

    def new_battle(self, battle_id: str) -> None:
        self.battle, self.latest, self.done = battle_id, 0, set()

    def frame(self, n: int) -> None:
        self.latest = max(self.latest, n)

    def accept(self, battle_id: str, frame: int, action_id: str) -> tuple[bool, str]:
        if battle_id != self.battle:
            return False, "other_battle"
        if frame < self.latest - self.max_lag:
            return False, "stale"
        if action_id in self.done:
            return False, "duplicate"
        self.done.add(action_id)
        return True, "ok"
