"""離線素材回放：截圖資料夾或錄影（模擬器內建錄影、OBS 等合法取得的素材）→ 每幀辨識狀態 JSON Lines。

不連模擬器、不操作遊戲。輸出可直接用顧問重算建議，或與 shadow 記錄對照。
"""
from __future__ import annotations

import json
from pathlib import Path

IMG_EXT = {".png", ".jpg", ".jpeg", ".bmp", ".webp"}


def iter_frames(source: str | Path, fps: float = 2.0, limit: int = 2000):
    import cv2
    src = Path(source)
    if src.is_dir():
        files = sorted(f for f in src.iterdir() if f.suffix.lower() in IMG_EXT)
        for i, f in enumerate(files[:limit]):
            img = cv2.imread(str(f))
            if img is not None:
                yield i, float(i) / fps, str(f), img
        return
    cap = cv2.VideoCapture(str(src))
    vfps = cap.get(cv2.CAP_PROP_FPS) or 30.0
    step = max(1, int(round(vfps / fps)))
    i = n = 0
    while n < limit:
        ok, img = cap.read()
        if not ok:
            break
        if i % step == 0:
            yield n, i / vfps, f"{src.name}#{i}", img
            n += 1
        i += 1
    cap.release()


def run(source, maa_root, level_id: str, out: str | Path, *, fps: float = 2.0, limit: int = 2000,
        prefer_gpu: bool = True, gamedata: str | None = None) -> int:
    import cv2
    from maapro.battle import vision as V
    from maapro.battle.tiles import TileMap
    v = V.Vision(maa_root, prefer_gpu=prefer_gpu)
    tm = TileMap.load(maa_root, level_id)
    motion = None
    if tm is not None and gamedata:
        from maapro.gamedata import GameData
        lv = GameData(gamedata).level(level_id.lower())
        if lv is not None:
            motion = V.MotionEnemyDetector(tm, [r["cells"] for r in lv.routes if len(r.get("cells", [])) >= 2])
    n = 0
    with open(out, "w", encoding="utf-8") as fh:
        for i, t, name, img in iter_frames(source, fps, limit):
            if img.shape[:2] != (720, 1280):
                img = cv2.resize(img, (1280, 720), interpolation=cv2.INTER_AREA)
            ops = v.operators(img)
            boxes = [d.box for d in ops]
            enemies = v.enemy.detect(img) + (motion.detect(img, boxes) if motion else [])
            rec = {"i": i, "t": round(t, 2), "src": name, "phase": v.phase(img)[0], "cost": v.cost(img),
                   "kills": v.kills(img)[:2],
                   "operators": [{"box": d.box, "score": round(d.score, 3), "hp": V.hp_ratio(img, d.box)[0],
                                  "tile": tm.tile_at(d.box[0] + d.box[2] / 2, d.box[1] + d.box[3] / 2 + 40) if tm else None}
                                 for d in ops],
                   "enemies": [{"box": d.box, "kind": d.kind, "score": d.score,
                                "pos": tm.pos_at(d.box[0] + d.box[2] / 2, d.box[1] + d.box[3]) if tm else None}
                               for d in enemies]}
            fh.write(json.dumps(rec, ensure_ascii=False) + "\n")
            n += 1
    return n
