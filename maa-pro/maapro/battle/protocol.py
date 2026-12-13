"""MaaCore 測試版戰鬥插件 ↔ 本機顧問的協定：JSON Lines over TCP，只綁 127.0.0.1。

一場戰鬥一條連線；所有遊戲操作仍由 MaaCore 自己執行（單一控制權）。顧問只回「建議動作」。
  core → advisor  {"type":"hello","v":1,"stage":..,"level_id":..,"cards":[{name,elite,skill,skill_usage}],"plan":[...],"relics":[...]}
  advisor → core  {"type":"ready","v":1}
  core → advisor  {"type":"state","state":{BattleState}}
  advisor → core  {"type":"actions","frame":n,"actions":[Action...]}      逾時（預設 300 ms）→ core 當作空清單、走原生邏輯
  core → advisor  {"type":"result","id":n,"ok":bool,"why":".."}            核心執行回報（僅記錄；成敗仍以下一幀辨識為準）
  core → advisor  {"type":"end","result":"win|lose|abort"}
  advisor → core  {"type":"report","report":{...}}
任何解析錯誤、未知訊息、版本不符 → advisor 回 {"type":"native"}，core 本場改走原生邏輯（不重試、不雙控）。
"""
from __future__ import annotations

import json
import socket
import socketserver
import threading
from typing import Any, Callable

from maapro.battle.state import BattleState

VERSION = 1
HOST = "127.0.0.1"


def encode(msg: dict) -> bytes:
    return (json.dumps(msg, ensure_ascii=False, separators=(",", ":")) + "\n").encode("utf-8")


def decode(line: bytes | str) -> dict:
    d = json.loads(line)
    if not isinstance(d, dict) or "type" not in d:
        raise ValueError("bad message")
    return d


class Session:
    """單場戰鬥的顧問端狀態機；由 factory(hello) 建立 advisor 與 tracker。"""

    def __init__(self, factory: Callable[[dict], Any]):
        self.factory = factory
        self.engine = None
        self.frame = 0
        self.native = False

    def handle(self, msg: dict) -> dict | None:
        t = msg.get("type")
        if self.native and t != "end":
            return {"type": "native"}
        try:
            if t == "hello":
                if msg.get("v") != VERSION:
                    self.native = True
                    return {"type": "native", "why": "version"}
                self.engine = self.factory(msg)
                return {"type": "ready", "v": VERSION}
            if t == "state":
                if self.engine is None:
                    raise ValueError("state before hello")
                s = BattleState.from_dict(msg["state"])
                self.frame += 1
                acts = self.engine.step(s)
                if any(a.kind == "native" for a in acts):
                    self.native = True
                    return {"type": "native", "why": "breaker"}
                return {"type": "actions", "frame": self.frame, "actions": [a.to_dict() for a in acts]}
            if t == "result":
                if self.engine is not None:
                    self.engine.result(msg)
                return None
            if t == "end":
                rep = self.engine.end(msg.get("result", "unknown")) if self.engine is not None else {}
                return {"type": "report", "report": rep}
        except Exception as e:  # noqa: BLE001 - 任何例外都交回原生，不讓核心卡住
            self.native = True
            return {"type": "native", "why": f"error: {type(e).__name__}: {e}"[:200]}
        self.native = True
        return {"type": "native", "why": f"unknown type {t!r}"}


class Engine:
    """顧問＋追蹤器＋戰報，供 Session 使用。"""

    def __init__(self, advisor, tracker, stage: str = ""):
        from maapro.battle import report
        self.adv, self.tr, self.stage = advisor, tracker, stage
        self.states: list[BattleState] = []
        self.report = report

    def step(self, s: BattleState):
        s = self.tr.observe(s)
        self.states.append(s)
        acts = self.tr.gate(s, self.adv.decide(s, self.tr.reserved()))
        out = []
        hand = False
        for a in acts:
            if a.kind in ("deploy", "retreat"):
                if hand:
                    continue
                hand = True
            out.append(self.tr.submit(a, s.t) if a.kind != "native" else a)
        return out

    def result(self, msg: dict) -> None:
        self.tr.log(self.states[-1].t if self.states else 0.0, "core_result", id=msg.get("id"), ok=msg.get("ok"),
                    why=msg.get("why"))

    def end(self, result: str) -> dict:
        return self.report.build(self.states, self.tr, result=result, stage=self.stage, advisor=self.adv)


class _Handler(socketserver.StreamRequestHandler):
    def handle(self):
        sess = Session(self.server.factory)  # type: ignore[attr-defined]
        for line in self.rfile:
            try:
                msg = decode(line)
            except ValueError:
                self.wfile.write(encode({"type": "native", "why": "parse"}))
                sess.native = True
                continue
            out = sess.handle(msg)
            if out is not None:
                self.wfile.write(encode(out))
                self.wfile.flush()


class Server(socketserver.ThreadingTCPServer):
    allow_reuse_address = True
    daemon_threads = True

    def __init__(self, factory: Callable[[dict], Any], port: int = 0):
        super().__init__((HOST, port), _Handler)
        self.factory = factory

    @property
    def port(self) -> int:
        return self.server_address[1]

    def start(self) -> threading.Thread:
        th = threading.Thread(target=self.serve_forever, daemon=True)
        th.start()
        return th


class Client:
    """參考客戶端（模擬 MaaCore 插件端行為，供測試與錄影回放用）。逾時回 None → 呼叫端走原生。"""

    def __init__(self, port: int, timeout: float = 0.3, host: str = HOST):
        self.sock = socket.create_connection((host, port), timeout=2.0)
        self.sock.settimeout(timeout)
        self.f = self.sock.makefile("rwb")

    def call(self, msg: dict, expect_reply: bool = True) -> dict | None:
        try:
            self.f.write(encode(msg))
            self.f.flush()
            if not expect_reply:
                return None
            line = self.f.readline()
            return decode(line) if line else None
        except (OSError, ValueError):
            return None

    def close(self) -> None:
        try:
            self.f.close()
            self.sock.close()
        except OSError:
            pass
