"""安裝 / 回滾 / 移除 / 自癒（cache 模式）。

只寫入 `<MAA>/cache/resource`（MAA 熱更新用的使用者目錄，GUI 在官方 resource 之後載入），不碰 `<MAA>/resource` 與程式。
狀態放在 `<state>`（預設 `<MAA>/maapro-state`，MAA 不讀這個資料夾）：
  state.json            代數紀錄與目前代
  backup/<rel>          第一次覆蓋前，cache 裡原本的官方檔（沒有則記 null）
  generations/<id>/     每一代的完整輸出（可不重建直接回滾）
"""
from __future__ import annotations

import datetime as _dt
import shutil
from dataclasses import dataclass
from pathlib import Path
from typing import Any

from maapro import build as _build
from maapro import jsonio, maares


class InstallError(Exception):
    pass


@dataclass
class Installer:
    maa_root: Path
    state_dir: Path | None = None

    def __post_init__(self) -> None:
        self.maa_root = Path(self.maa_root)
        self.state_dir = Path(self.state_dir) if self.state_dir else self.maa_root / "maapro-state"
        self.cache = self.maa_root / "cache" / "resource"
        self.state_file = self.state_dir / "state.json"

    # ---- 狀態 ----------------------------------------------------------------------------
    def state(self) -> dict:
        if self.state_file.is_file():
            return jsonio.load(self.state_file)
        return {"generations": [], "current": None, "backups": {}}

    def _save(self, st: dict) -> None:
        jsonio.dump(st, self.state_file)

    def current(self, st: dict | None = None) -> dict | None:
        st = st or self.state()
        return next((g for g in st["generations"] if g["id"] == st["current"]), None)

    def tree(self) -> maares.MaaTree:
        """給建置用的 MaaTree：把我們裝的檔案排除在「官方」之外。"""
        st = self.state()
        cur = self.current(st)
        ignore = dict(cur["files"]) if cur else {}
        backups = {rel: self.state_dir / "backup" / rel for rel, b in st["backups"].items() if b}
        return maares.MaaTree(self.maa_root, ignore=ignore, backups=backups)

    def status(self) -> dict:
        st = self.state()
        cur = self.current(st)
        files = {}
        if cur:
            for rel, sha in cur["files"].items():
                p = self.cache / rel
                if not p.is_file():
                    files[rel] = "missing"
                elif jsonio.sha256_file(p) != sha:
                    files[rel] = "replaced_by_update"
                else:
                    files[rel] = "ok"
        healthy = all(v == "ok" for v in files.values())
        return {"current": cur and {k: cur.get(k) for k in ("id", "profile", "pack", "context", "installed_at")},
                "files": files, "healthy": healthy, "generations": [g["id"] for g in st["generations"]]}

    # ---- 內部動作 ------------------------------------------------------------------------
    def _absorb_updates(self, st: dict) -> list[str]:
        """MAA 熱更新覆蓋了我們的檔 → 那份新內容才是最新官方檔，更新備份。"""
        cur = self.current(st)
        changed = []
        if not cur:
            return changed
        for rel, sha in cur["files"].items():
            p = self.cache / rel
            if p.is_file() and jsonio.sha256_file(p) != sha:
                dst = self.state_dir / "backup" / rel
                dst.parent.mkdir(parents=True, exist_ok=True)
                shutil.copy2(p, dst)
                st["backups"][rel] = rel
                changed.append(rel)
        return changed

    def _restore(self, st: dict, rel: str) -> None:
        target = self.cache / rel
        if st["backups"].get(rel):
            target.parent.mkdir(parents=True, exist_ok=True)
            shutil.copy2(self.state_dir / "backup" / rel, target)
        elif target.is_file():
            target.unlink()

    def _apply_generation(self, st: dict, gen: dict) -> None:
        prev = self.current(st)
        gdir = self.state_dir / "generations" / gen["id"] / "resource"
        for rel in (prev["files"] if prev else {}):
            if rel not in gen["files"]:
                self._restore(st, rel)
        for rel, sha in gen["files"].items():
            target = self.cache / rel
            if rel not in st["backups"]:
                if target.is_file():
                    dst = self.state_dir / "backup" / rel
                    dst.parent.mkdir(parents=True, exist_ok=True)
                    shutil.copy2(target, dst)
                    st["backups"][rel] = rel
                else:
                    st["backups"][rel] = None
            target.parent.mkdir(parents=True, exist_ok=True)
            shutil.copy2(gdir / rel, target)
            if jsonio.sha256_file(target) != sha:
                raise InstallError(f"寫入後雜湊不符：{rel}")
        st["current"] = gen["id"]

    # ---- 公開動作 ------------------------------------------------------------------------
    def install(self, build_dir: Path, allow_candidate: bool = False) -> dict:
        build_dir = Path(build_dir)
        manifest = jsonio.load(build_dir / _build.MANIFEST)
        if manifest.get("deployable") is False and not allow_candidate:
            raise InstallError("建置內容含理論候選（deployable=false），需明確允許（--allow-candidate）才能安裝")
        st = self.state()
        self._absorb_updates(st)
        gid = f"g{len(st['generations']) + 1:04d}"
        gdir = self.state_dir / "generations" / gid
        if gdir.exists():
            shutil.rmtree(gdir)
        files = {}
        for rel, sha in manifest["outputs"].items():
            src = build_dir / "resource" / rel
            if jsonio.sha256_file(src) != sha:
                raise InstallError(f"建置輸出被改動：{rel}")
            dst = gdir / "resource" / rel
            dst.parent.mkdir(parents=True, exist_ok=True)
            shutil.copy2(src, dst)
            files[rel] = sha
        jsonio.dump(manifest, gdir / _build.MANIFEST)
        gen = {"id": gid, "profile": manifest.get("profile"), "pack": manifest.get("pack"),
               "context": manifest.get("context"), "files": files,
               "installed_at": _dt.datetime.now(_dt.timezone.utc).isoformat(timespec="seconds")}
        st["generations"].append(gen)
        self._apply_generation(st, gen)
        self._save(st)
        return gen

    def rollback(self, to: str | None = None) -> dict | None:
        """回到上一代（或指定代）。沒有更早的代就等同 uninstall。"""
        st = self.state()
        self._absorb_updates(st)
        ids = [g["id"] for g in st["generations"]]
        if to is None:
            if st["current"] not in ids:
                raise InstallError("目前沒有安裝中的代")
            i = ids.index(st["current"])
            if i == 0:
                self._uninstall(st)
                self._save(st)
                return None
            to = ids[i - 1]
        gen = next((g for g in st["generations"] if g["id"] == to), None)
        if gen is None:
            raise InstallError(f"沒有這一代：{to}")
        self._apply_generation(st, gen)
        self._save(st)
        return gen

    def _uninstall(self, st: dict) -> None:
        cur = self.current(st)
        for rel in (cur["files"] if cur else {}):
            self._restore(st, rel)
        st["current"] = None

    def uninstall(self) -> None:
        """回到純原版 MAA：還原所有備份、刪除我們寫入的檔。"""
        st = self.state()
        self._absorb_updates(st)
        self._uninstall(st)
        self._save(st)

    def ensure(self, pack: _build.Pack, profile: str, ctx: dict[str, Any] | None = None,
               allow_candidate: bool = False) -> dict:
        """掛機前呼叫（例如 AUTO-MAS 的任務前腳本）。冪等：
        - 已安裝且檔案完好、設定檔相同 → 不動；
        - 被熱更新覆蓋 / 設定檔不同 / 尚未安裝 → 以最新官方檔重建並安裝；
        - 重建失敗 → 移除覆蓋，退回純原版（fail-safe），回報原因。
        """
        if not pack.is_deployable(profile) and not allow_candidate:
            # 候選設定檔不得被例行掛機誤裝；不改動任何檔案
            return {"action": "refused", "reason": f"設定檔 {profile} 為理論候選（deployable=false），"
                                                   "需明確傳入 allow_candidate（CLI：--allow-candidate）才會安裝"}
        return self._ensure(lambda: _build.build(self.tree(), pack, profile, ctx), profile, pack.digest(), ctx)

    def ensure_selection(self, selection: list[tuple[_build.Pack, str]], ctx: dict[str, Any] | None = None,
                         allow_candidate: bool = False) -> dict:
        """統一切換介面：多個主題各選一個設定檔，合成一代安裝；語意同 ensure（冪等、失敗退回原版）。"""
        bad = [f"{p.theme}:{prof}" for p, prof in selection if not p.is_deployable(prof)]
        if bad and not allow_candidate:
            return {"action": "refused", "reason": f"含理論候選設定檔 {bad}（deployable=false），需 allow_candidate"}
        key = "+".join(f"{p.theme}:{prof}" for p, prof in selection)
        digest = jsonio.sha256_bytes("\n".join(f"{p.theme}:{prof}:{p.digest()}" for p, prof in selection).encode())
        return self._ensure(lambda: _build.build_selection(self.tree(), selection, ctx), key, digest, ctx)

    def _ensure(self, builder, profile: str, digest: str, ctx: dict[str, Any] | None) -> dict:
        stt = self.status()
        cur = stt["current"]
        if (cur and stt["healthy"] and cur["profile"] == profile and (cur.get("pack") or {}).get("digest") == digest
                and (cur.get("context") or {}) == dict(ctx or {})):
            return {"action": "none", "status": stt}
        try:
            res = builder()
        except _build.BuildError as e:
            self.uninstall()
            return {"action": "fallback_original", "reason": str(e), "issues": [str(i) for i in e.issues]}
        tmp = self.state_dir / "tmp-build"
        if tmp.exists():
            shutil.rmtree(tmp)
        _build.write(res, tmp)
        gen = self.install(tmp, allow_candidate=True)  # 是否允許候選已在呼叫端判定
        shutil.rmtree(tmp)
        return {"action": "installed", "generation": gen["id"],
                "warnings": [str(i) for i in res.issues if i.level == "warning"]}
