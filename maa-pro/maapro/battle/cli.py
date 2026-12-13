"""python -m maapro.battle <指令>

  sim     閉環模擬：官方作業 → 顧問＋追蹤器（可加辨識雜訊、動作失敗），輸出結果與結構化戰報；--record 錄製狀態
  replay  回放錄製檔，比對顧問目前輸出（回歸測試）
  serve   啟動本機顧問（127.0.0.1），供 MaaCore 測試版插件連線（方案 A）
  vision  對合法取得的靜態截圖跑辨識，輸出 BattleState 片段與耗時（--bench 次數）
  report  匯總戰報 JSON Lines，輸出各關問題統計與 learn 相容的候選補丁
  shadow  （v0.6.1）接收測試版 MaaCore 的唯寫事件流：只觀察、建議、記錄分歧（--capture 另存原始事件供回放）
  shadow-replay  離線回放 shadow 原始事件（--capture 的檔，或 fakecore 產生的）
  frames  把合法取得的截圖資料夾或錄影轉成辨識狀態 JSON Lines（離線素材回放）
  predict 依關卡資料預測接下來的敵人路線與波次
全部離線、零 Token；模擬數據是相對比較，不是真實勝率。
"""
from __future__ import annotations

import argparse
import json
import os
import sys
import time
from pathlib import Path


def _out(x) -> None:
    sys.stdout.write(json.dumps(x, ensure_ascii=False, indent=1, default=str) + "\n")


def _stage(a):
    from maapro import maares
    from maapro.gamedata import GameData
    from maapro.tactics import kb as K, sim, tpack
    m = maares.MaaTree(a.maa)
    gd = GameData(a.gamedata)
    lid = gd.stage_levels(a.theme).get(a.stage)
    level = gd.level(lid) if lid else None
    if level is None:
        raise SystemExit(f"找不到關卡資料：{a.theme} {a.stage}")
    rel = m.autopilot_files(a.theme).get(a.stage)
    if rel is None:
        raise SystemExit(f"官方沒有 {a.stage} 的作業")
    doc = m.load_official(rel)[0]
    kb, _ = tpack.load_kb(m, a.theme)
    roster = K.Roster.load(a.roster)
    plan, reserves = sim.plan_from_doc(doc, kb, roster, gd, level.tiles)
    return m, gd, level, plan, reserves


def main(argv: list[str] | None = None) -> int:
    ap = argparse.ArgumentParser(prog="maapro.battle")
    sub = ap.add_subparsers(dest="cmd", required=True)

    def common(p, stage=True):
        p.add_argument("--maa", default=os.environ.get("MAA_ROOT"))
        p.add_argument("--gamedata", default=os.environ.get("AGD_ROOT"))
        if stage:
            p.add_argument("--theme", required=True)
            p.add_argument("--stage", required=True)
            p.add_argument("--roster")

    p = sub.add_parser("sim")
    common(p)
    p.add_argument("--seed", type=int, default=0)
    p.add_argument("--noise", action="store_true", help="套用 tools/v06_eval.py 的雜訊假設")
    p.add_argument("--fail", type=float, default=0.0)
    p.add_argument("--no-verify", action="store_true")
    p.add_argument("--period", type=float, default=0.6)
    p.add_argument("--record")
    p = sub.add_parser("replay")
    common(p)
    p.add_argument("file")
    p = sub.add_parser("serve")
    common(p, stage=False)
    p.add_argument("--port", type=int, default=37651)
    p = sub.add_parser("vision")
    p.add_argument("--maa", default=os.environ.get("MAA_ROOT"))
    p.add_argument("image")
    p.add_argument("--level", help="levelId（例 obt/roguelike/ro4/level_rogue4_1-1），用於像素→格子")
    p.add_argument("--bench", type=int, default=0)
    p.add_argument("--cpu", action="store_true")
    p = sub.add_parser("report")
    p.add_argument("file")
    p = sub.add_parser("shadow")
    common(p, stage=False)
    p.add_argument("--port", type=int, default=37651)
    p.add_argument("--log-dir", default="maapro_shadow")
    p.add_argument("--max-mb", type=int, default=50)
    p.add_argument("--max-frames", type=int, default=200)
    p.add_argument("--capture", action="store_true", help="另存原始事件（同樣受容量上限）")
    p = sub.add_parser("shadow-replay")
    common(p, stage=False)
    p.add_argument("file")
    p.add_argument("--log-dir", default="maapro_shadow_replay")
    p = sub.add_parser("frames")
    p.add_argument("--maa", default=os.environ.get("MAA_ROOT"))
    p.add_argument("--gamedata", default=os.environ.get("AGD_ROOT"))
    p.add_argument("source", help="圖片資料夾或錄影檔")
    p.add_argument("--level", required=True)
    p.add_argument("--fps", type=float, default=2.0)
    p.add_argument("--max", type=int, default=2000)
    p.add_argument("--out", required=True)
    p.add_argument("--cpu", action="store_true")
    p = sub.add_parser("predict")
    common(p)
    p.add_argument("--kills", type=int, default=0)
    p.add_argument("--leaks", type=int, default=0)
    p.add_argument("--alive", type=int, default=0)
    a = ap.parse_args(argv)

    if a.cmd == "sim":
        from maapro.battle import report, simloop as SL
        _, gd, level, plan, reserves = _stage(a)
        noise = SL.Noise(hp_sigma=0.1, pos_sigma=0.3, miss=0.1, ghost=0.05, cost_err=0.05, skill_flip=0.05,
                         low_conf=0.03) if a.noise else None
        rec: list | None = [] if a.record else None
        r, pol = SL.run(level, gd, plan, reserves, seed=a.seed, noise=noise, fail=a.fail, verify=not a.no_verify,
                        period=a.period, record=rec, power=2.0, limit_bonus=2, sp_cap=True)
        rep = report.build(pol.states, pol.tr, result="win" if r["leaks"] == 0 else "leak", stage=a.stage, advisor=pol.adv)
        if rec is not None:
            SL.save_recording(rec, a.record)
        _out({"result": r, "tracker": pol.tr.summary(), "report": rep, "note": "近似模擬，僅供相對比較"})
        return 0
    if a.cmd == "replay":
        from maapro.battle import simloop as SL
        from maapro.battle.advisor import Advisor
        _, gd, level, plan, reserves = _stage(a)
        cards = plan + reserves
        adv = Advisor(gd, level, plan, elites={c["oper"]: c.get("elite", 2) for c in cards})
        _out(SL.replay(a.file, adv))
        return 0
    if a.cmd == "serve":
        from maapro.battle import protocol
        from maapro.battle.advisor import Advisor
        from maapro.battle.tracker import Tracker
        from maapro.gamedata import GameData
        gd = GameData(a.gamedata)

        def factory(hello: dict):
            lid = hello.get("level_id")
            level = gd.level(lid) if lid else None
            elites = {c["name"]: c.get("elite", 2) for c in hello.get("cards", [])}
            usage = {c["name"]: c.get("skill_usage", 1) for c in hello.get("cards", [])}
            adv = Advisor(gd, level, hello.get("plan", []), elites=elites, skill_usage=usage, relics=hello.get("relics"))
            return protocol.Engine(adv, Tracker(), hello.get("stage", ""))
        srv = protocol.Server(factory, a.port)
        sys.stderr.write(f"advisor listening on 127.0.0.1:{srv.port}\n")
        try:
            srv.serve_forever()
        except KeyboardInterrupt:
            pass
        return 0
    if a.cmd == "vision":
        import cv2
        from maapro.battle import vision as V
        from maapro.battle.tiles import TileMap
        img = cv2.imread(a.image)
        if img is None:
            raise SystemExit("讀不到圖片")
        if img.shape[:2] != (720, 1280):
            img = cv2.resize(img, (1280, 720), interpolation=cv2.INTER_AREA)
        v = V.Vision(a.maa, prefer_gpu=not a.cpu)
        tm = TileMap.load(a.maa, a.level) if a.level else None

        def once():
            ops = v.operators(img)
            out = {"phase": v.phase(img), "cost": v.cost(img), "kills": v.kills(img), "speed2x": v.speed2x(img),
                   "operators": [{"box": d.box, "score": round(d.score, 3), "hp": V.hp_ratio(img, d.box),
                                  "tile": tm.tile_at(d.box[0] + d.box[2] / 2, d.box[1] + d.box[3] / 2 + 40) if tm else None}
                                 for d in ops],
                   "enemies": [{"box": d.box, "score": d.score,
                                "pos": tm.pos_at(d.box[0] + d.box[2] / 2, d.box[1] + 30) if tm else None}
                               for d in v.enemy.detect(img)]}
            return out
        res = once()
        if a.bench:
            t0 = time.perf_counter()
            for _ in range(a.bench):
                once()
            res["ms_per_frame"] = round((time.perf_counter() - t0) * 1000 / a.bench, 1)
        res["providers"] = v.models.used
        res["note"] = "hp 比例與敵人偵測為未經實機驗證的基線"
        _out(res)
        return 0
    if a.cmd in ("shadow", "shadow-replay"):
        from maapro.battle import shadow as SH
        log = SH.CappedLog(a.log_dir, getattr(a, "max_mb", 50) * 1024 * 1024, getattr(a, "max_frames", 200))
        hub = SH.ShadowHub(log, SH.advisor_factory(a.maa, a.gamedata) if a.gamedata else None)
        if a.cmd == "shadow-replay":
            evs = [json.loads(x) for x in Path(a.file).read_text(encoding="utf-8").splitlines() if x.strip()]
            for ev in evs:
                hub.handle_batch([ev])
            _out({"battles": hub.summaries, "errors": dict(hub.errors), "log_bytes": log.usage()})
            return 0
        if a.capture:
            orig = hub.handle_batch

            def capture(events):
                for ev in events:
                    log.write("events.jsonl", ev)
                orig(events)
            hub.handle_batch = capture  # type: ignore[method-assign]
        srv = SH.ShadowServer(hub, a.port)
        sys.stderr.write(f"shadow advisor listening on 127.0.0.1:{srv.port} (observe only), log: {a.log_dir}\n")
        try:
            srv.serve_forever()
        except KeyboardInterrupt:
            pass
        return 0
    if a.cmd == "frames":
        from maapro.battle import framesrc
        n = framesrc.run(a.source, a.maa, a.level, a.out, fps=a.fps, limit=a.max, prefer_gpu=not a.cpu,
                         gamedata=a.gamedata)
        _out({"frames": n, "out": a.out, "note": "辨識結果未經實機驗證"})
        return 0
    if a.cmd == "predict":
        from maapro.battle.predict import WavePredictor
        from maapro.gamedata import GameData
        gd = GameData(a.gamedata)
        lid = gd.stage_levels(a.theme).get(a.stage)
        if not lid:
            raise SystemExit("找不到關卡資料")
        wp = WavePredictor(gd.level(lid))
        _out({"progress": wp.progress(a.kills, a.leaks), "route_load": wp.route_load(a.kills, a.leaks, a.alive),
              "upcoming": [u.__dict__ for u in wp.upcoming(a.kills, a.leaks, a.alive, 8)]})
        return 0
    if a.cmd == "report":
        from maapro.battle import report
        reps = [json.loads(x) for x in Path(a.file).read_text(encoding="utf-8").splitlines() if x.strip()]
        agg = report.aggregate(reps)
        _out({"stages": agg, "hints": report.hints(agg)})
        return 0
    return 1


if __name__ == "__main__":
    raise SystemExit(main())
