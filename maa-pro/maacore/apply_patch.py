"""把 MAA Pro shadow advisor patch 套到「另一份」MAA 原始碼（官方 v6.23.3）上，或撤銷。

    python maacore/apply_patch.py D:\\src\\MaaAssistantArknights            # 檢查＋套用
    python maacore/apply_patch.py D:\\src\\MaaAssistantArknights --check    # 只檢查
    python maacore/apply_patch.py D:\\src\\MaaAssistantArknights --revert   # 撤銷（git apply -R）
    python maacore/apply_patch.py D:\\src\\MaaAssistantArknights --status

只接受 git 原始碼目錄，且 HEAD 必須是 v6.23.3（2ad2c02）；拒絕任何含 MAA.exe / MaaCore.dll 的執行目錄，
避免碰到正在使用的正式 MAA。只用 git，不下載任何東西。
"""
from __future__ import annotations

import argparse
import subprocess
import sys
from pathlib import Path

BASE_TAG = "v6.23.3"
BASE_COMMIT = "2ad2c02e12e58f0aa9e6204f0f79e9763339b6a5"
PATCH = Path(__file__).resolve().parent / "patches" / "0001-maapro-shadow-advisor.patch"
MARKER = "src/MaaCore/Task/Roguelike/MaaPro/AdvisorShadow.cpp"


def git(src: Path, *args: str, check: bool = True) -> subprocess.CompletedProcess:
    return subprocess.run(["git", "-C", str(src), *args], capture_output=True, text=True, check=check)


def preflight(src: Path) -> list[str]:
    errs = []
    if not (src / ".git").exists():
        errs.append("不是 git 原始碼目錄（請另外 clone 官方原始碼，不要用正式 MAA 執行目錄）")
    for exe in ("MAA.exe", "MaaCore.dll"):
        if (src / exe).exists():
            errs.append(f"目錄內有 {exe}：看起來是正式 MAA 執行目錄，拒絕修改")
    if not (src / "src" / "MaaCore" / "Task" / "BattleHelper.cpp").exists():
        errs.append("找不到 src/MaaCore/Task/BattleHelper.cpp")
    if errs:
        return errs
    head = git(src, "rev-parse", "HEAD").stdout.strip()
    if head != BASE_COMMIT:
        errs.append(f"HEAD={head[:10]}，不是 {BASE_TAG}（{BASE_COMMIT[:7]}）：請 git checkout {BASE_TAG}")
    return errs


def applied(src: Path) -> bool:
    return (src / MARKER).exists() and git(src, "apply", "-R", "--check", str(PATCH), check=False).returncode == 0


def main(argv: list[str] | None = None) -> int:
    ap = argparse.ArgumentParser()
    ap.add_argument("src", type=Path)
    g = ap.add_mutually_exclusive_group()
    g.add_argument("--check", action="store_true")
    g.add_argument("--revert", action="store_true")
    g.add_argument("--status", action="store_true")
    a = ap.parse_args(argv)
    src = a.src.resolve()
    errs = preflight(src)
    if errs:
        print("\n".join("ERROR: " + e for e in errs))
        return 2
    is_applied = applied(src)
    if a.status:
        print("applied" if is_applied else "not applied")
        return 0
    if a.revert:
        if not is_applied:
            print("patch 未套用，不需撤銷")
            return 0
        r = git(src, "apply", "-R", str(PATCH), check=False)
        print(r.stdout + r.stderr or "已撤銷；原始碼回到官方 v6.23.3")
        return r.returncode
    if is_applied:
        print("patch 已套用")
        return 0
    r = git(src, "apply", "--check", str(PATCH), check=False)
    if r.returncode != 0:
        print("ERROR: patch 無法乾淨套用：\n" + r.stderr)
        return 3
    if a.check:
        print(f"OK：可乾淨套用到 {BASE_TAG}")
        return 0
    r = git(src, "apply", str(PATCH), check=False)
    if r.returncode == 0:
        print("已套用。建置時加 -DWITH_MAAPRO_ADVISOR=ON；不加則行為與官方相同。撤銷：--revert")
    else:
        print(r.stderr)
    return r.returncode


if __name__ == "__main__":
    sys.exit(main())
