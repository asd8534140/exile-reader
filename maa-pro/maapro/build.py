"""建置：官方有效檔 + 策略補丁 → MAA 原生 schema 的覆蓋檔 + manifest。

輸出目錄結構與 MAA 相同（`<out>/resource/roguelike/...`），可以：
- 直接給 MaaCore 當額外資源目錄（AsstLoadResource 參數為 `<out>`，即 resource 的上一層）；
- 或由 install.py 複製進 `<MAA>/cache/resource`（GUI / AUTO-MAS 用）。

為什麼不用 MAA 的 `X_custom.json`（ResourceLoader.cpp load_with_custom）：custom 檔一律放資源根目錄、只用檔名主幹，
`roguelike/*/recruitment.json` 的 custom 檔名 `recruitment_custom.json` 與公招 `recruitment.json` 相同，
會被公招 RecruitConfig::parse 以 at("tags") 讀取而失敗；autopilot 的 custom 會被當目錄遍歷。v6.23.3 下不可用。
"""
from __future__ import annotations

import datetime as _dt
from dataclasses import dataclass, field
from pathlib import Path
from typing import Any

from maapro import __version__, jsonio, maares, validate
from maapro.patches import PatchError, apply_ops

MANIFEST = "maapro-manifest.json"

# 證據等級（v0.3 策略包 schema 2 起強制）
VERIFIED_EVIDENCE = {
    "static_verified",    # 由官方檔案與 MaaCore 原始碼可證明（例：不可部署地塊上的條目必然失敗）
    "in_game_validated",  # 經 maapro compare 判定 promote 的實戰 A/B
}
THEORY_EVIDENCE = {
    "upstream_native",                     # 原生 JSON 內容查核
    "research_hypothesis",                 # 待測理論
    "published_manual_demonstration",      # 第三方手動示範，無本機成績
    "third_party_high_investment_report",  # 第三方高練經驗
    "map_heuristic",                       # 由地圖資料推導（草稿、路線覆蓋）
    "effect_text_derived",                 # 由收藏品效果文字與 battle_data 推導
}


class BuildError(Exception):
    def __init__(self, message: str, issues: list[validate.Issue] | None = None):
        super().__init__(message)
        self.issues = issues or []


@dataclass
class Pack:
    root: Path
    meta: dict
    patches: dict[str, dict]

    @classmethod
    def load(cls, root: Path) -> "Pack":
        root = Path(root)
        meta = jsonio.load(root / "pack.json")
        patches: dict[str, dict] = {}
        for f in sorted((root / "patches").glob("*.json")):
            p = jsonio.load(f)
            if p["id"] in patches:
                raise BuildError(f"補丁 id 重複：{p['id']}")
            p["_file"] = f.name
            patches[p["id"]] = p
        for name, prof in meta.get("profiles", {}).items():
            for pid in prof.get("patches", []):
                if pid not in patches:
                    raise BuildError(f"設定檔 {name} 引用不存在的補丁：{pid}")
        pack = cls(root, meta, patches)
        if pack.schema >= 2:
            for p in patches.values():
                ev = p.get("evidence_level")
                if ev not in VERIFIED_EVIDENCE | THEORY_EVIDENCE:
                    raise BuildError(f"{p['id']}：evidence_level 未知或缺少（{ev}）")
            for name, prof in meta.get("profiles", {}).items():
                if "deployable" not in prof:
                    raise BuildError(f"設定檔 {name} 必須宣告 deployable")
                if prof["deployable"]:
                    bad = [pid for pid in prof.get("patches", [])
                           if patches[pid]["evidence_level"] not in VERIFIED_EVIDENCE]
                    if bad:
                        raise BuildError(f"可部署設定檔 {name} 含未驗證補丁：{bad}（理論候選只能放 deployable=false 的設定檔）")
        return pack

    @property
    def schema(self) -> int:
        return int(self.meta.get("schema", 1))

    def is_deployable(self, profile: str) -> bool:
        """schema 1（v0.1/v0.2 舊包）沒有此概念，維持舊行為視為可部署。"""
        prof = self.meta.get("profiles", {}).get(profile, {})
        return bool(prof.get("deployable", True)) if self.schema >= 2 else True

    def digest(self) -> str:
        """策略包內容雜湊（pack.json、patches/、stages/ 全部檔案），內容一改就不同，不依賴版本號。"""
        h = []
        for f in sorted(self.root.rglob("*.json")):
            h.append(f.relative_to(self.root).as_posix() + ":" + jsonio.sha256_file(f))
        return jsonio.sha256_bytes("\n".join(h).encode())

    @property
    def theme(self) -> str:
        return self.meta["theme"]

    def profile(self, name: str) -> list[dict]:
        prof = self.meta.get("profiles", {}).get(name)
        if prof is None:
            raise BuildError(f"沒有設定檔：{name}（可用：{', '.join(self.meta.get('profiles', {}))}）")
        return [self.patches[pid] for pid in prof.get("patches", [])]


@dataclass
class BuildResult:
    manifest: dict
    docs: dict[str, Any] = field(default_factory=dict)  # rel -> 內容
    issues: list[validate.Issue] = field(default_factory=list)


def _applies(patch: dict, ctx: dict[str, Any]) -> tuple[bool, str]:
    """applies_to 在建置時（掛機前）評估；MAA 在局內無法依條件切換資源，這是刻意的限制。"""
    for k, allowed in (patch.get("applies_to") or {}).items():
        if k not in ctx:
            return False, f"缺少情境 {k}（需要 {allowed}）"
        if ctx[k] not in allowed:
            return False, f"{k}={ctx[k]} 不在 {allowed}"
    return True, ""


def _version_tuple(v: str) -> tuple[int, ...]:
    return tuple(int(x) for x in v.lstrip("v").split(".")[:3])


def check_compat(pack: Pack, maa: maares.MaaTree, ctx: dict[str, Any]) -> list[validate.Issue]:
    out: list[validate.Issue] = []
    compat = pack.meta.get("compat", {})
    core = ctx.get("maa_core")
    rng = compat.get("maa_core")
    if rng:
        if not core:
            out.append(validate.Issue("warning", "compat", "maa_core", f"未提供 MAA 版本，無法核對 {rng}"))
        else:
            ok = True
            for cond in rng.split(","):
                cond = cond.strip()
                op, ver = (cond[:2], cond[2:]) if cond[:2] in (">=", "<=") else (cond[:1], cond[1:])
                a, b = _version_tuple(core), _version_tuple(ver)
                ok &= {">=": a >= b, "<=": a <= b, ">": a > b, "<": a < b, "=": a == b}[op]
            if not ok:
                out.append(validate.Issue("error", "compat", "maa_core", f"MAA {core} 不在 {rng}"))
    lu_min = compat.get("resource_last_updated_min")
    lu = maa.resource_last_updated()
    if lu_min and lu and lu < lu_min:
        out.append(validate.Issue("error", "compat", "resource", f"資源版本 {lu} 早於 {lu_min}"))
    return out


def build(maa: maares.MaaTree, pack: Pack, profile: str, ctx: dict[str, Any] | None = None) -> BuildResult:
    ctx = dict(ctx or {})
    theme = pack.theme
    issues = check_compat(pack, maa, ctx)
    if validate.errors(issues):
        raise BuildError("版本不相容", issues)

    selected, skipped = [], []
    for p in pack.profile(profile):
        ok, why = _applies(p, ctx)
        (selected if ok else skipped).append((p, why))

    # 依目標檔分組，保持設定檔順序
    targets: dict[str, list[dict]] = {}
    for p, _ in selected:
        if p["target"] == "autopilot":
            key = f"autopilot:{p['stage']}"
        elif p["target"] == "encounter":
            key = f"encounter:{p.get('file', 'default')}"
        else:
            key = p["target"]
        targets.setdefault(key, []).append(p)

    docs: dict[str, Any] = {}
    bases: dict[str, dict] = {}
    applied: list[dict] = []
    autopilot_index = maa.autopilot_files(theme)

    def base_for(key: str, patch: dict) -> tuple[str, Any, dict]:
        if key == "recruitment":
            rel = maares.rel_recruitment(theme)
        elif key == "shopping":
            rel = maares.rel_shopping(theme)
        elif key.startswith("encounter:"):
            rel = maares.rel_encounter(theme, patch.get("file", "default"))
        else:
            stage = patch["stage"]
            rel = autopilot_index.get(stage)
            if rel is None:
                if "clone_official" in patch:
                    # 官方作業 stage_name 寫錯（地圖名不同）而永遠載不到：以該官方檔為內容、改成正確的關卡名
                    src_rel = autopilot_index.get(patch["clone_official"])
                    if src_rel is None:
                        raise BuildError(f"{patch['id']}：找不到要複製的官方作業 {patch['clone_official']}")
                    doc, src, sha = maa.load_official(src_rel)
                    doc = jsonio.clone(doc)
                    doc["stage_name"] = stage
                    rel = f"{maares.rel_autopilot_dir(theme)}/{stage}.json"
                    return rel, doc, {"source": "clone", "from": src_rel, "sha256": sha}
                if "create_from" not in patch:
                    raise BuildError(f"{patch['id']}：官方沒有關卡 {stage} 的作業，且補丁未提供 create_from")
                doc = jsonio.load(pack.root / patch["create_from"])
                rel = f"{maares.rel_autopilot_dir(theme)}/{stage}.json"
                return rel, doc, {"source": "pack", "file": patch["create_from"]}
        doc, src, sha = maa.load_official(rel)
        return rel, doc, {"source": src, "sha256": sha}

    for key, plist in targets.items():
        rel, doc, base_info = None, None, None
        for p in plist:
            if rel is None:
                rel, doc, base_info = base_for(key, p)
            if (key.startswith("autopilot:") and base_info["source"] not in ("pack", "clone")
                    and ("create_from" in p or "clone_official" in p)):
                if "clone_official" in p:
                    issues.append(validate.Issue("warning", "official_exists", p["id"],
                                                 f"官方已有 {p['stage']} 的作業，略過別名"))
                    skipped.append((p, "官方已有作業"))
                    continue
                if p.get("on_official_exists", "skip") == "skip":
                    issues.append(validate.Issue("warning", "official_exists", p["id"],
                                                 f"官方已有 {p['stage']} 的作業，略過草稿（on_official_exists=skip）"))
                    skipped.append((p, "官方已有作業"))
                    continue
                doc = jsonio.load(pack.root / p["create_from"])  # override：以策略包版本取代官方作業
            want = (p.get("requires") or {}).get("base_sha256")
            if want and base_info.get("sha256") and want != base_info["sha256"]:
                if p.get("on_base_change", "try") == "fail":
                    raise BuildError(f"{p['id']}：官方檔已變更（{rel}），補丁要求重新審核")
                issues.append(validate.Issue("warning", "base_changed", p["id"], f"官方檔 {rel} 已變更，按名稱重新套用"))
            try:
                op_skips: list[str] = []
                doc = apply_ops(p["target"], doc, p.get("ops", []), op_skips)
            except PatchError as e:
                raise BuildError(f"{p['id']} 套用失敗：{e}") from e
            for msg in op_skips:
                issues.append(validate.Issue("warning", "op_skipped", p["id"], msg))
            entry = {"id": p["id"], "version": p.get("version", 1), "target": rel}
            if "evidence_level" in p:
                entry["evidence_level"] = p["evidence_level"]
            applied.append(entry)
        if rel is not None and any(a["target"] == rel for a in applied):
            docs[rel] = doc
            bases[rel] = base_info

    # ---- 驗證最終內容 ----
    rec_rel = maares.rel_recruitment(theme)
    rec = docs.get(rec_rel) or maa.load_official(rec_rel)[0]
    chars = maa.chars_by_name()
    if rec_rel in docs:
        issues += [i for i in validate.recruitment(rec, rec_rel, chars) if i.level == "error"]
    groups = {g["name"] for g in rec.get("priority", [])}
    positions = validate.group_positions(rec, chars)
    for rel, doc in docs.items():
        if "/autopilot/" in rel:
            issues += validate.autopilot(doc, rel, groups=groups, maps=maa.stage_maps(theme, doc["stage_name"]),
                                         positions=positions)
        elif rel.endswith("shopping.json"):
            issues += validate.shopping(doc, rel)
        elif "/encounter/" in rel:
            issues += validate.encounter(doc, rel)
    if validate.errors(issues):
        raise BuildError("驗證失敗，未產生覆蓋檔", issues)

    manifest = {
        "maapro": __version__,
        "pack": {"name": pack.meta.get("name"), "version": pack.meta.get("version"), "digest": pack.digest()},
        "profile": profile,
        "deployable": pack.is_deployable(profile),
        "context": ctx,
        "theme": theme,
        "built_at": _dt.datetime.now(_dt.timezone.utc).isoformat(timespec="seconds"),
        "maa_resource_last_updated": maa.resource_last_updated(),
        "applied": applied,
        "skipped": [{"id": p["id"], "reason": why} for p, why in skipped],
        "bases": bases,
        "outputs": {rel: jsonio.sha256_bytes(jsonio.dumps(d)) for rel, d in docs.items()},
    }
    return BuildResult(manifest, docs, issues)


def build_selection(maa: maares.MaaTree, selection: list[tuple[Pack, str]],
                    ctx: dict[str, Any] | None = None) -> BuildResult:
    """統一切換：一次建置多個主題的策略包，合成一代安裝。

    各主題輸出檔路徑互不重疊（roguelike/<theme>/...），同主題重複選取視為錯誤。任何一包失敗整代失敗（fail closed）。
    作業以 stage_name 全域生效（RoguelikeCopilotConfig），cache 檔在 resource 之後載入，故我們的覆蓋檔一律優先。
    """
    if not selection:
        raise BuildError("沒有選取任何策略包")
    themes = [p.theme for p, _ in selection]
    if len(set(themes)) != len(themes):
        raise BuildError(f"同一主題只能選一個設定檔：{themes}")
    docs: dict[str, Any] = {}
    issues: list[validate.Issue] = []
    parts = []
    for pack, prof in selection:
        r = build(maa, pack, prof, ctx)
        for rel in r.docs:
            if rel in docs:
                raise BuildError(f"輸出檔衝突：{rel}")
        docs.update(r.docs)
        issues += r.issues
        parts.append({k: r.manifest[k] for k in ("pack", "profile", "deployable", "theme", "applied", "skipped", "bases")})
    key = "+".join(f"{p['theme']}:{p['profile']}" for p in parts)
    digest = jsonio.sha256_bytes("\n".join(f"{p['theme']}:{p['profile']}:{p['pack']['digest']}" for p in parts).encode())
    manifest = {
        "maapro": __version__,
        "pack": {"name": "selection", "version": None, "digest": digest},
        "profile": key,
        "deployable": all(p["deployable"] for p in parts),
        "context": dict(ctx or {}),
        "theme": [p["theme"] for p in parts],
        "selection": parts,
        "built_at": _dt.datetime.now(_dt.timezone.utc).isoformat(timespec="seconds"),
        "maa_resource_last_updated": maa.resource_last_updated(),
        "applied": [a for p in parts for a in p["applied"]],
        "outputs": {rel: jsonio.sha256_bytes(jsonio.dumps(d)) for rel, d in docs.items()},
    }
    return BuildResult(manifest, docs, issues)


def write(result: BuildResult, out: Path) -> Path:
    out = Path(out)
    for rel, doc in result.docs.items():
        jsonio.dump(doc, out / "resource" / rel)
    jsonio.dump(result.manifest, out / MANIFEST)
    return out
