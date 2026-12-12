"""讀取 MAA 安裝目錄的官方資源（唯讀）。

載入順序依據（MAA v6.23.3）：
- GUI `src/MaaWpfGui/Main/AsstProxy.cs` LoadResource()：官服先載 `<MAA>/resource`，再載 `<MAA>/cache/resource`。
- MaaCore `ResourceLoader::load_resource`：後載的目錄缺檔時沿用已載入的內容（回傳 m_loaded）。
所以「有效的官方檔」= cache 版存在就用 cache 版，否則用 resource 版。
"""
from __future__ import annotations

from dataclasses import dataclass, field
from pathlib import Path
from typing import Any

from maapro import jsonio

THEMES = ("Phantom", "Mizuki", "Sami", "Sarkaz", "JieGarden", "BlackFlow")
# Arknights-Tile-Pos 內傀影關卡的 levelId 片段（overview.json 實測）
THEME_LEVEL_PREFIX = {"Phantom": "roguelike/ro1/", "Mizuki": "roguelike/ro2/", "Sami": "roguelike/ro3/",
                      "Sarkaz": "roguelike/ro4/", "JieGarden": "roguelike/ro5/",
                      "BlackFlow": "roguelike/ro6/"}


def rel_recruitment(theme: str) -> str:
    return f"roguelike/{theme}/recruitment.json"


def rel_shopping(theme: str) -> str:
    return f"roguelike/{theme}/shopping.json"


def rel_encounter(theme: str, name: str = "default") -> str:
    return f"roguelike/{theme}/encounter/{name}.json"


def rel_autopilot_dir(theme: str) -> str:
    return f"roguelike/{theme}/autopilot"


@dataclass
class MaaTree:
    """MAA 安裝根目錄（含 `resource/`）。`ignore` 是不視為官方內容的檔案（我們自己裝進 cache 的）。"""

    root: Path
    ignore: dict[str, str] = field(default_factory=dict)  # rel -> 我們裝的 sha256
    backups: dict[str, Path] = field(default_factory=dict)  # rel -> 安裝前的官方 cache 檔備份

    def __post_init__(self) -> None:
        self.root = Path(self.root)
        if not (self.root / "resource").is_dir():
            raise FileNotFoundError(f"不是 MAA 目錄（找不到 resource/）：{self.root}")
        self._tiles_index: dict[str, list[dict]] | None = None
        self._chars: dict[str, dict] | None = None

    @property
    def resource(self) -> Path:
        return self.root / "resource"

    @property
    def cache(self) -> Path:
        return self.root / "cache" / "resource"

    # ---- 有效官方檔 ----------------------------------------------------------------------
    def official_path(self, rel: str) -> tuple[Path | None, str]:
        """回傳 (路徑, 來源)。來源：cache / resource / backup / missing。

        若 cache 檔是我們裝的（雜湊等於 ignore 記錄），改用安裝前備份；沒有備份就代表原本沒有 cache 檔，退回 resource。
        """
        c = self.cache / rel
        if c.is_file():
            ours = self.ignore.get(rel)
            if ours is None or jsonio.sha256_file(c) != ours:
                return c, "cache"
            b = self.backups.get(rel)
            if b is not None and b.is_file():
                return b, "backup"
        r = self.resource / rel
        if r.is_file():
            return r, "resource"
        return None, "missing"

    def load_official(self, rel: str) -> tuple[Any, str, str]:
        """(內容, 來源, sha256)。找不到丟 FileNotFoundError。"""
        p, src = self.official_path(rel)
        if p is None:
            raise FileNotFoundError(f"官方資源不存在：{rel}")
        return jsonio.load(p), src, jsonio.sha256_file(p)

    def autopilot_files(self, theme: str) -> dict[str, str]:
        """stage_name -> 有效官方檔的 rel 路徑（cache 同名檔覆蓋 resource；MAA 以 stage_name 後者覆蓋前者）。"""
        out: dict[str, str] = {}
        d = rel_autopilot_dir(theme)
        for base in (self.resource, self.cache):
            folder = base / d
            if not folder.is_dir():
                continue
            for f in sorted(folder.rglob("*.json")):
                rel = f.relative_to(base).as_posix()
                p, _ = self.official_path(rel)
                if p is None:
                    continue
                try:
                    name = jsonio.load(p).get("stage_name")
                except (ValueError, OSError):
                    continue
                if isinstance(name, str):
                    out[name] = rel
        return out

    def global_stage_files(self) -> dict[str, tuple[str, str]]:
        """MaaCore 實際使用的作業：stage_name -> (主題, rel)。

        `RoguelikeCopilotConfig` 以 stage_name 為全域鍵（insert_or_assign，不分主題），
        `ResourceLoader.cpp` 依 Phantom→Mizuki→Sami→Sarkaz→JieGarden→BlackFlow 載入，後者覆蓋前者；
        先整輪載 resource 再整輪載 cache，所以 cache 檔一律最後生效。
        """
        out: dict[str, tuple[str, str]] = {}
        for base in (self.resource, self.cache):
            for theme in THEMES:
                folder = base / rel_autopilot_dir(theme)
                if not folder.is_dir():
                    continue
                for f in sorted(folder.rglob("*.json")):
                    rel = f.relative_to(base).as_posix()
                    p, _ = self.official_path(rel)
                    if p is None:
                        continue
                    try:
                        name = jsonio.load(p).get("stage_name")
                    except (ValueError, OSError):
                        continue
                    if isinstance(name, str):
                        out[name] = (theme, rel)
        return out

    def all_level_names(self) -> set[str]:
        """Arknights-Tile-Pos 所有關卡名。MaaCore 只接受 OCR 結果能在此找到的關卡名
        （RoguelikeBattleTaskPlugin.cpp:145-155 Tile.find），所以作業 stage_name 必須是其中之一。"""
        return set(self._tile_overview())

    def resource_last_updated(self) -> str | None:
        best = None
        for base in (self.resource, self.cache):
            f = base / "version.json"
            if f.is_file():
                v = jsonio.load(f).get("last_updated")
                if isinstance(v, str) and (best is None or v > best):
                    best = v
        return best

    # ---- 地圖與幹員資料 -------------------------------------------------------------------
    def _tile_overview(self) -> dict[str, list[dict]]:
        if self._tiles_index is None:
            p, _ = self.official_path("Arknights-Tile-Pos/overview.json")
            idx: dict[str, list[dict]] = {}
            if p is not None:
                for v in jsonio.load(p).values():
                    idx.setdefault(v.get("name", ""), []).append(v)
            self._tiles_index = idx
        return self._tiles_index

    def stage_maps(self, theme: str, stage_name: str) -> list[dict]:
        """該主題同名關卡的所有地圖變體：[{code, levelId, tiles}]。"""
        prefix = THEME_LEVEL_PREFIX.get(theme)
        out = []
        for v in self._tile_overview().get(stage_name.removesuffix("_collapse"), []):
            if prefix and prefix not in v.get("levelId", ""):
                continue
            p, _ = self.official_path(f"Arknights-Tile-Pos/{v['filename']}")
            if p is None:
                continue
            lv = jsonio.load(p)
            out.append({"code": v.get("code"), "levelId": v.get("levelId"), "tiles": lv["tiles"]})
        return out

    def theme_stage_names(self, theme: str) -> list[str]:
        prefix = THEME_LEVEL_PREFIX.get(theme)
        if not prefix:
            return []
        return sorted({n for n, vs in self._tile_overview().items()
                       for v in vs if prefix in v.get("levelId", "")})

    def battle_chars(self) -> list[dict]:
        p, _ = self.official_path("battle_data.json")
        return list(jsonio.load(p).get("chars", {}).values()) if p is not None else []

    def chars_by_name(self) -> dict[str, dict]:
        if self._chars is None:
            p, _ = self.official_path("battle_data.json")
            chars: dict[str, dict] = {}
            if p is not None:
                for v in jsonio.load(p).get("chars", {}).values():
                    chars.setdefault(v.get("name", ""), v)
            self._chars = chars
        return self._chars
