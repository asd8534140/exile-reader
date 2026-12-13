"""本機戰場辨識：重用使用者本機 MAA 安裝的 ONNX 模型與任務 ROI，不複製任何模型或模板進 repo。

模型（MAA resource，AGPL-3.0，隨 MAA 散布；僅執行時讀取）：
  onnx/operators_det.onnx       YOLOv8 單類：已部署幹員血條框（MAA BattlefieldDetector，閾值 0.3＋NMS）
  onnx/skill_ready_cls.onnx     技能就緒 c/n/y 三類（MAA BattlefieldClassifier：72→中心裁 64、ImageNet 正規化）
  onnx/deploy_direction_cls.onnx 部署方向 右/下/左/上
  PaddleOCR/rec/inference.onnx  文字辨識（費用、擊殺數），CTC greedy 解碼 keys.txt
前處理與後處理逐行對照 MAA 原始碼（src/MaaCore/Vision/Battle/*.cpp、Vision/OnnxHelper.cpp），見 docs/V0.6.md。

MAA 沒有的部分（本模組補上，均為**未經實機驗證的基線**）：
  hp_ratio()     血條填充比例（HSV 逐欄判定）
  ClassicEnemyDetector 敵人血條（紅/橙色細長色塊）傳統 CV 基線；可換成使用者自備的 ONNX 偵測器（同 YOLO 格式）
ONNX Runtime：有 CUDAExecutionProvider（RTX 3070 Ti）就用，否則 CPU；`Models.providers` 記錄實際使用者。
"""
from __future__ import annotations

import glob
import json
import os
from dataclasses import dataclass
from pathlib import Path
from typing import Protocol

import numpy as np

try:
    import cv2
except ImportError:  # pragma: no cover - 由測試 skip
    cv2 = None
try:
    import onnxruntime as ort
except ImportError:  # pragma: no cover
    ort = None

MEAN = np.array([0.485, 0.456, 0.406], np.float32)
STD = np.array([0.229, 0.224, 0.225], np.float32)
DIRECTION_CLASSES = ("right", "down", "left", "up")


def available() -> bool:
    return cv2 is not None and ort is not None


def providers(prefer_gpu: bool = True) -> list[str]:
    have = ort.get_available_providers() if ort else []
    out = [p for p in (["CUDAExecutionProvider", "DmlExecutionProvider"] if prefer_gpu else []) if p in have]
    return out + ["CPUExecutionProvider"]


# ---- MAA 任務 ROI ------------------------------------------------------------------------------
def load_tasks(maa_root: str | Path) -> dict:
    r = Path(maa_root) / "resource"
    files = [r / "tasks.json"] if (r / "tasks.json").is_file() else sorted(glob.glob(str(r / "tasks" / "**" / "*.json"), recursive=True))
    out: dict = {}
    for f in files:
        try:
            out.update(json.loads(Path(f).read_text(encoding="utf-8")))
        except (OSError, ValueError):
            continue
    return out


def move(base: tuple[int, int], rect_move: list[int]) -> tuple[int, int, int, int]:
    return base[0] + rect_move[0], base[1] + rect_move[1], rect_move[2], rect_move[3]


def crop(img: np.ndarray, rect) -> np.ndarray:
    x, y, w, h = (int(v) for v in rect)
    H, W = img.shape[:2]
    x0, y0, x1, y1 = max(x, 0), max(y, 0), min(x + w, W), min(y + h, H)
    return img[y0:y1, x0:x1]


def to_tensor(bgr: np.ndarray) -> np.ndarray:
    """OnnxHelper::image_to_tensor：BGR→RGB、HWC→CHW、/255。"""
    rgb = bgr[:, :, ::-1].astype(np.float32) / 255.0
    return np.ascontiguousarray(rgb.transpose(2, 0, 1))[None]


def softmax(x: np.ndarray) -> np.ndarray:
    e = np.exp(x - x.max(-1, keepdims=True))
    return e / e.sum(-1, keepdims=True)


def nms(boxes: list[tuple], iou: float = 0.7) -> list[tuple]:
    """boxes: (x, y, w, h, score)。"""
    out: list[tuple] = []
    for b in sorted(boxes, key=lambda b: -b[4]):
        if all(_iou(b, k) < iou for k in out):
            out.append(b)
    return out


def _iou(a, b) -> float:
    ax1, ay1, bx1, by1 = a[0] + a[2], a[1] + a[3], b[0] + b[2], b[1] + b[3]
    iw, ih = max(0, min(ax1, bx1) - max(a[0], b[0])), max(0, min(ay1, by1) - max(a[1], b[1]))
    inter = iw * ih
    return inter / max(a[2] * a[3] + b[2] * b[3] - inter, 1e-6)


def parse_yolo(out: np.ndarray, sx: float, sy: float, thr: float = 0.3) -> list[tuple]:
    """YOLOv8 輸出 [1, 4+C, N]（cx, cy, w, h, conf...）→ 原圖座標框，與 BattlefieldDetector 相同（取最後一列為信心）。"""
    o = out[0]
    conf = o[-1]
    keep = np.nonzero(conf >= thr)[0]
    boxes = []
    for i in keep:
        cx, cy, w, h = o[0, i] / sx, o[1, i] / sy, o[2, i] / sx, o[3, i] / sy
        boxes.append((int(cx - w / 2), int(cy - h / 2), int(w), int(h), float(conf[i])))
    return nms(boxes)


class Models:
    """延遲載入 MAA ONNX 模型。"""

    def __init__(self, maa_root: str | Path, prefer_gpu: bool = True):
        self.root = Path(maa_root) / "resource"
        self.prefer_gpu = prefer_gpu
        self._s: dict[str, object] = {}
        self.used: dict[str, list[str]] = {}

    def session(self, rel: str):
        if rel not in self._s:
            p = self.root / rel
            if not p.is_file():
                raise FileNotFoundError(p)
            s = ort.InferenceSession(str(p), providers=providers(self.prefer_gpu))
            self._s[rel] = s
            self.used[rel] = s.get_providers()
        return self._s[rel]

    def has(self, rel: str) -> bool:
        return (self.root / rel).is_file()

    def run(self, rel: str, x: np.ndarray) -> np.ndarray:
        s = self.session(rel)
        return s.run(None, {s.get_inputs()[0].name: x})[0]


# ---- 辨識器 ------------------------------------------------------------------------------------
@dataclass
class Det:
    box: tuple[int, int, int, int]
    score: float
    kind: str = "operator"


class EnemyDetector(Protocol):
    def detect(self, img: np.ndarray) -> list[Det]: ...


class ClassicEnemyDetector:
    """敵人血條傳統 CV 基線：紅/橙色、細長、水平。只在血條出現（受傷）時有效；未經實機驗證。"""

    def __init__(self, hsv_ranges=(((0, 120, 120), (12, 255, 255)), ((170, 120, 120), (180, 255, 255))),
                 min_w: int = 12, max_h: int = 8, aspect: float = 3.0, ignore_rois: list | None = None):
        self.hsv_ranges, self.min_w, self.max_h, self.aspect = hsv_ranges, min_w, max_h, aspect
        self.ignore = ignore_rois or []

    def detect(self, img: np.ndarray) -> list[Det]:
        hsv = cv2.cvtColor(img, cv2.COLOR_BGR2HSV)
        mask = np.zeros(img.shape[:2], np.uint8)
        for lo, hi in self.hsv_ranges:
            mask |= cv2.inRange(hsv, np.array(lo), np.array(hi))
        for x, y, w, h in self.ignore:
            mask[max(y, 0):y + h, max(x, 0):x + w] = 0
        n, _, st, _ = cv2.connectedComponentsWithStats(mask, 8)
        out = []
        for i in range(1, n):
            x, y, w, h, area = st[i]
            if w >= self.min_w and h <= self.max_h and w >= self.aspect * h:
                fill = area / max(w * h, 1)
                out.append(Det((int(x), int(y), int(w), int(h)), round(float(min(1.0, 0.4 + 0.5 * fill)), 3), "enemy"))
        return out


class MotionEnemyDetector:
    """滿血敵人基線：只在「敵人路線格」投影出的走廊內做背景相減（OpenCV MOG2），排除幹員血條框。
    走廊來自關卡路線＋TileMap 投影，不需要任何敵人素材；移動中的敵人才看得到，靜止或特效重疊時會漏或誤判。
    未經實機驗證。"""

    def __init__(self, tilemap, routes: list[list], radius: float = 0.45, min_area: int = 120, warmup: int = 3):
        self.tm, self.radius, self.min_area, self.warmup = tilemap, radius, min_area, warmup
        self.mask = np.zeros((720, 1280), np.uint8)
        for cells in routes:
            for x, y in cells:
                poly = [tilemap.screen(x + dx, y + dy) for dx, dy in
                        ((-radius, -radius), (radius, -radius), (radius, radius), (-radius, radius))]
                cv2.fillConvexPoly(self.mask, np.array(poly, np.int32), 255)
        self.bg = cv2.createBackgroundSubtractorMOG2(history=60, varThreshold=24, detectShadows=False)
        self.n = 0

    def detect(self, img: np.ndarray, exclude: list | None = None) -> list[Det]:
        fg = self.bg.apply(img)
        self.n += 1
        if self.n <= self.warmup:
            return []
        fg = cv2.bitwise_and(fg, self.mask)
        for x, y, w, h in exclude or []:
            fg[max(y - 10, 0):y + h + 80, max(x - 10, 0):x + w + 10] = 0  # 血條下方就是幹員本體
        fg = cv2.morphologyEx(fg, cv2.MORPH_OPEN, np.ones((5, 5), np.uint8))
        n, _, st, cen = cv2.connectedComponentsWithStats(fg, 8)
        out = []
        for i in range(1, n):
            x, y, w, h, area = st[i]
            if area >= self.min_area:
                out.append(Det((int(x), int(y), int(w), int(h)), round(float(min(0.9, 0.3 + area / 4000)), 3), "enemy_motion"))
        return out


class OnnxEnemyDetector:
    """使用者自備、授權允許的 YOLOv8 敵人偵測模型（本專案不訓練、不附模型）。"""

    def __init__(self, path: str | Path, prefer_gpu: bool = True, thr: float = 0.3):
        self.s = ort.InferenceSession(str(path), providers=providers(prefer_gpu))
        self.thr = thr
        shp = self.s.get_inputs()[0].shape
        self.size = (int(shp[3]) if isinstance(shp[3], int) else 640, int(shp[2]) if isinstance(shp[2], int) else 640)

    def detect(self, img: np.ndarray) -> list[Det]:
        sx, sy = self.size[0] / img.shape[1], self.size[1] / img.shape[0]
        x = to_tensor(cv2.resize(img, self.size, interpolation=cv2.INTER_AREA))
        out = self.s.run(None, {self.s.get_inputs()[0].name: x})[0]
        return [Det(b[:4], b[4], "enemy") for b in parse_yolo(out, sx, sy, self.thr)]


class Vision:
    """把 1280×720 BGR 截圖轉成 BattleState 片段。ROI 全部取自本機 MAA tasks（不硬編座標）。"""

    def __init__(self, maa_root: str | Path, prefer_gpu: bool = True, enemy_detector: EnemyDetector | None = None):
        self.models = Models(maa_root, prefer_gpu)
        self.tasks = load_tasks(maa_root)
        self.enemy = enemy_detector or ClassicEnemyDetector()
        self._keys: list[str] | None = None

    def roi(self, name: str):
        return self.tasks.get(name, {}).get("roi")

    def rect_move(self, name: str):
        return self.tasks.get(name, {}).get("rectMove")

    # 幹員血條（MAA operators_det）
    def operators(self, img: np.ndarray, thr: float = 0.3) -> list[Det]:
        sx, sy = 640.0 / img.shape[1], 640.0 / img.shape[0]
        x = to_tensor(cv2.resize(img, (640, 640), interpolation=cv2.INTER_AREA))
        out = self.models.run("onnx/operators_det.onnx", x)
        return [Det(b[:4], b[4]) for b in parse_yolo(out, sx, sy, thr)]

    # 技能就緒（MAA skill_ready_cls）：base 為幹員所在格的螢幕座標
    def skill_ready(self, img: np.ndarray, base: tuple[int, int]) -> tuple[str, float]:
        im = crop(img, move(base, self.rect_move("BattleSkillReady") or [-28, -140, 64, 64]))
        if im.size == 0:
            return "n", 0.0
        im = cv2.resize(im, (72, 72), interpolation=cv2.INTER_CUBIC)[4:68, 4:68]
        x = to_tensor(im)
        x = (x - MEAN[None, :, None, None]) / STD[None, :, None, None]
        p = softmax(self.models.run("onnx/skill_ready_cls.onnx", x.astype(np.float32)))[0]
        k = int(p.argmax())
        return "cny"[k], float(p[k])

    def deploy_direction(self, img: np.ndarray, base: tuple[int, int]) -> tuple[str, float]:
        im = crop(img, move(base, self.rect_move("BattleDeployDirectionRectMove") or [-48, -48, 96, 96]))
        if im.shape[:2] != (96, 96):
            im = cv2.resize(im, (96, 96)) if im.size else np.zeros((96, 96, 3), np.uint8)
        p = softmax(self.models.run("onnx/deploy_direction_cls.onnx", to_tensor(im)))[0]
        k = int(p.argmax())
        return DIRECTION_CLASSES[k], float(p[k])

    # 文字（PaddleOCR rec，CTC greedy）
    def keys(self) -> list[str]:
        if self._keys is None:
            p = self.models.root / "PaddleOCR" / "rec" / "keys.txt"
            self._keys = p.read_text(encoding="utf-8").splitlines()
        return self._keys

    def ocr(self, img: np.ndarray) -> tuple[str, float]:
        if img.size == 0:
            return "", 0.0
        h, w = img.shape[:2]
        nw = max(16, int(round(48 * w / max(h, 1))))
        im = cv2.resize(img, (nw, 48)).astype(np.float32) / 255.0
        x = ((im[:, :, ::-1] - 0.5) / 0.5).transpose(2, 0, 1)[None].astype(np.float32)
        out = self.models.run("PaddleOCR/rec/inference.onnx", x)[0]
        idx, prob = out.argmax(-1), out.max(-1)
        keys = self.keys()
        chars, ps, last = [], [], -1
        for i, p in zip(idx, prob):
            if i != last and i != 0:
                chars.append(keys[i - 1] if i - 1 < len(keys) else " ")
                ps.append(float(p))
            last = i
        return "".join(chars), (float(np.mean(ps)) if ps else 0.0)

    def number(self, img: np.ndarray) -> tuple[int | None, float]:
        s, c = self.ocr(img)
        d = "".join(ch for ch in s if ch.isdigit())
        return (int(d), c) if d else (None, 0.0)

    def cost(self, img: np.ndarray) -> tuple[int | None, float]:
        return self.number(crop(img, self.roi("BattleCostData") or [1199, 494, 80, 44]))

    def kills(self, img: np.ndarray) -> tuple[int | None, int | None, float]:
        s, c = self.ocr(crop(img, self.roi("BattleKills") or [50, 0, 100, 40]))
        parts = [p for p in "".join(ch if ch.isdigit() else " " for ch in s).split()]
        if not parts:
            return None, None, 0.0
        return int(parts[0]), (int(parts[1]) if len(parts) > 1 else None), c

    # 戰鬥階段：暫停鈕亮點數（MAA BattleHasStarted 同法，參數取自 tasks specialParams）
    def bright_count(self, img: np.ndarray, task: str) -> tuple[int, int]:
        t = self.tasks.get(task, {})
        thr, need = (t.get("specialParams") or [235, 200])[:2]
        g = cv2.cvtColor(crop(img, t.get("roi") or [0, 0, 1, 1]), cv2.COLOR_BGR2GRAY)
        return int((g >= thr).sum()), int(need)

    def phase(self, img: np.ndarray) -> tuple[str, float]:
        n, need = self.bright_count(img, "BattleHasStarted")
        if n >= need:
            return "running", min(1.0, n / (need * 1.5))
        return "unknown", 0.3

    def speed2x(self, img: np.ndarray) -> bool:
        n, need = self.bright_count(img, "BattleSpeedButton")
        return n >= need


def hp_ratio(img: np.ndarray, box, sat_min: int = 80, val_min: int = 120) -> tuple[float | None, float]:
    """血條框內，逐欄判定「有色且夠亮」為已填充；比例＝最右填充欄位置／框寬。回傳 (比例, 信心)。"""
    im = crop(img, box)
    if im.size == 0 or im.shape[1] < 4:
        return None, 0.0
    hsv = cv2.cvtColor(im, cv2.COLOR_BGR2HSV)
    filled = ((hsv[:, :, 1] >= sat_min) & (hsv[:, :, 2] >= val_min)).mean(0) >= 0.5
    if not filled.any():
        return 0.0, 0.5
    right = int(np.nonzero(filled)[0].max()) + 1
    ratio = right / im.shape[1]
    contiguous = filled[:right].mean()  # 填充段中間有斷裂 → 信心下降
    return round(float(ratio), 3), round(float(0.5 + 0.5 * contiguous), 3)


def maa_root_from_env() -> str | None:
    return os.environ.get("MAA_ROOT")
