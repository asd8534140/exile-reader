#!/usr/bin/env python3
"""離線同步（小克在工作階段執行）：從聊天室取回待處理案件 → 用 App 解析核心做 parse／官方候選 → attach；
已確認案件 → 官方清單檢查＋範例句＋全部回歸（安裝候選規則後）→ 回寫 verified／quarantine。
  ROOM_URL=https://<worker>.<subdomain>.workers.dev ADMIN_TOKEN=... TOOLS=... python3 sync_admin.py
ADMIN_TOKEN 只放環境變數／平台秘密，不進 repo。Java 驗證只在這裡做，Worker 不跑 Java。"""
import json, os, sys, tempfile, time, urllib.request, uuid
sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import room as R


def api(base, token, path, body=None):
    # Cloudflare 會擋 Python 預設的 User-Agent（error 1010），所以帶一個明確的用戶端名稱。
    # token 為空字串時不送 Authorization：由網路代理注入已存的 ADMIN_TOKEN（我不經手金鑰）。
    h = {"X-Nonce": uuid.uuid4().hex, "X-Time": str(time.time()), "User-Agent": "teach-room-sync/1.0"}
    if token:
        h["Authorization"] = "Bearer " + token
    data = None
    if body is not None:
        data = json.dumps(body, ensure_ascii=False).encode()
        h["Content-Type"] = "application/json"
    req = urllib.request.Request(base.rstrip("/") + path, data, h)
    try:
        with urllib.request.urlopen(req, timeout=60) as r:
            return r.status, json.load(r)
    except urllib.error.HTTPError as e:
        return e.code, json.load(e)


def handoff_dir():
    return os.environ.get("HANDOFF_DIR", os.path.join(os.path.dirname(os.path.abspath(__file__)), "handoff"))


def _append(name, record):
    os.makedirs(handoff_dir(), exist_ok=True)
    with open(os.path.join(handoff_dir(), name), "a", encoding="utf-8") as fh:
        fh.write(json.dumps(record, ensure_ascii=False, sort_keys=True) + "\n")


def _core_version():
    try:
        import subprocess
        sha = subprocess.run(["git", "-C", os.path.dirname(os.path.abspath(__file__)), "rev-parse", "--short", "HEAD"], capture_output=True, text=True).stdout.strip()
    except Exception:
        sha = ""
    return sha or "unknown"


def record_handoff(case, rule, verdict, reasons, evidence):
    """GPT 讀取審查用的交接紀錄（去識別：只含詞、官方欄位、範例句；不含密碼／金鑰／私有聊天）。
    verified → verified-rules.jsonl；隔離／未通過 → review-queue.jsonl。每筆可追溯到聊天室案件編號與撤銷鍵。"""
    import hashlib
    rid = hashlib.sha256(f"{rule['t']}|{rule['k']}|{rule['v']}".encode()).hexdigest()[:12]
    rec = {
        "schema_version": 1,
        "rule_id": rid,
        "concept": rule.get("l", rule["t"]),
        "aliases": [rule["t"]],
        "scope": {"kind": rule["k"], "realm": "tw+intl（官方欄位／選項在兩服相同才採用；未核實雙服 ID 差異）"},
        "official": {rule["k"]: rule["v"]},
        "comparison": ">=（App 以句中數值方向決定；規則本身只定義詞的意思）",
        "source": {"origin": "教學聊天室（水水說明意圖，小克離線驗證）", "case_id": case["id"], "sentence": case["sentence"]},
        "tests": {"examples": evidence.get("examples", []), "regression_cases": evidence.get("regression_cases")},
        "verified_by": {"verifier": "TeachVerify+ExamRegressionCheck", "repo_commit": _core_version(), "reviewer_verdict": (case["data"].get("review") or {}).get("verdict")},
        "status": verdict,
        "reasons": reasons,
        "revoke_or_replace": None,
    }
    _append("verified-rules.jsonl" if verdict == "verified" else "review-queue.jsonl", rec)


def summarize(plan):
    return "；".join(c["describe"] for c in plan["conditions"]) or "（沒有詞綴條件）"


def run(base, token, tools, once=True):
    room = R.Room(":memory:", tools, "x")           # 只借用 core()／regression()
    code, pend = api(base, token, "/api/admin/pending")
    if code != 200:
        raise SystemExit(f"取不到待處理案件：{code} {pend}")
    done = []
    for c in pend["cases"]:
        if c["status"] in ("queued", "queued_correction"):
            sentence = c["sentence"]
            plan = room.core({"action": "parse", "sentence": sentence})["plan"]
            left = plan.get("leftover", "").strip()
            body = {"case": c["id"], "leftover": left, "plan_summary": summarize(plan)}
            if left:
                q = c["data"].get("user_intent") or sentence
                cands = room.core({"action": "candidates", "term": left, "sentence": q})
                body.update(stats=cands["stats"], rarities=cands["rarities"], categories=cands["categories"])
            done.append((c["id"], "attach", api(base, token, "/api/admin/attach", body)))
        elif c["status"] == "confirmed":
            cand, rev = c["data"]["candidate"], c["data"].get("review", {})
            rule = {"t": c["term"], "k": cand["kind"], "v": cand["value"], "l": cand.get("concept", c["term"])}
            reasons = []
            if rev.get("verdict") != "approve":
                reasons.append("審查模型未同意：" + "；".join(rev.get("reasons", [])))
            expect = {"stat": rule["v"]} if rule["k"] == "stat" else {rule["k"]: rule["v"]} if rule["k"] in ("rarity", "category") else None
            chk = room.core({"action": "check", "rule": rule, "examples": [{"sentence": c["sentence"], "expect": expect}] if expect else []})
            reasons += chk["problems"] + [f"範例句未通過：{e['sentence']} {e['note']}" for e in chk["examples"] if not e["ok"]]
            pack = os.path.join(tempfile.mkdtemp(prefix="sync-pack-"), "c.json")
            with open(pack, "w", encoding="utf-8") as fh:
                json.dump({"v": 1, "terms": [rule]}, fh, ensure_ascii=False)
            reg = room.regression(pack)
            if not reg["ok"]:
                reasons.append("既有回歸未全過：" + " | ".join(reg["tail"]))
            body = {"case": c["id"], "ok": not reasons, "reasons": reasons, "rule": rule,
                    "evidence": {"examples": [e["ok"] for e in chk["examples"]], "regression_cases": reg["cases"], "verifier": "TeachVerify+ExamRegressionCheck"}}
            res = api(base, token, "/api/admin/verified", body)
            outcome = "verified" if res[1].get("verified") else "quarantine"
            record_handoff(c, rule, outcome, body["reasons"] if outcome == "quarantine" and body["reasons"] else (["與已驗證規則衝突或其他隔離原因（見聊天室）"] if outcome == "quarantine" else []), body["evidence"])
            done.append((c["id"], "verify", res))
    return done


if __name__ == "__main__":
    base = os.environ.get("ROOM_URL") or sys.exit("需要 ROOM_URL")
    token = os.environ.get("ADMIN_TOKEN", "")   # 可留空：由代理注入
    tools = os.environ.get("TOOLS") or sys.exit("需要 TOOLS")
    for cid, what, (code, out) in run(base, token, tools):
        print(f"case {cid} {what}: {code} {json.dumps(out, ensure_ascii=False)[:200]}")
