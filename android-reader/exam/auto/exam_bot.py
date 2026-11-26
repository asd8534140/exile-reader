#!/usr/bin/env python3
"""Hub #32 自動考試機器人（GitHub Actions 呼叫）。

只做這些事：驗證留言者與格式 → 去重 → 用 App 本機解析核心作答 → 存到資料分支 claude/exam-data → 在 #32 回報。
- 不使用任何付費 AI／API 金鑰；不執行留言內容（留言只被當資料解析，不進 shell）；不開 PR、不合併、不改程式。
- 批改（ChatGPT 老師）與使用者裁決留言：只存檔（archive），不執行。
- 輸入：環境變數 GITHUB_EVENT_PATH（issue_comment）或 EXAM_COMMENT_ID（手動重播／測試）。
"""
import hashlib, json, os, re, subprocess, sys, urllib.request

ISSUE = int(os.environ.get("EXAM_ISSUE", "32"))
ALLOWED_LOGINS = set(filter(None, os.environ.get("EXAM_ALLOWED_LOGINS", "asd8534140").split(",")))
ALLOWED_ASSOC = {"OWNER", "MEMBER", "COLLABORATOR"}
MAX_QUESTIONS = 200
MAX_SENTENCE = 300
DATA_BRANCH = os.environ.get("EXAM_DATA_BRANCH", "claude/exam-data")

# GPT 現有流程的標題：「**ChatGPT 老師｜…round-NNN…**」。標題含下列字樣＝批改／訂正／裁決（只存檔）；否則是考卷。
HEAD = re.compile(r"^\*\*ChatGPT[^｜\n]{0,12}老師｜[^\n]{0,120}?round-(\d{3})[^\n]{0,80}\*\*\s*$")
ARCHIVE_WORDS = ("批改", "裁決", "訂正", "交接", "成績", "回饋", "講評")
RULING_HEAD = re.compile(r"^\*\*使用者裁決｜[^\n]{0,80}?round-(\d{3})[^\n]{0,80}\*\*\s*$")
BLOCK = re.compile(r"```jsonl\n(.*?)\n```", re.S)
ID_RE = re.compile(r"^r(\d{3})-(\d{3})$")
CONTROL = re.compile(r"[\x00-\x08\x0b-\x1f\x7f]")


class Reject(Exception):
    pass


def authorized(comment, sender_type="User"):
    login = (comment.get("user") or {}).get("login", "")
    if sender_type != "User" or login.endswith("[bot]"):
        return False
    return login in ALLOWED_LOGINS and comment.get("author_association") in ALLOWED_ASSOC


def classify(body):
    """exam / grading / ruling / None. Only the first line decides; arbitrary comments are never commands."""
    first = body.lstrip("\ufeff").split("\n", 1)[0].strip()
    m = RULING_HEAD.match(first)
    if m: return "ruling", m.group(1)
    m = HEAD.match(first)
    if m:
        return ("grading" if any(w in first for w in ARCHIVE_WORDS) else "exam"), m.group(1)
    return None, None


def extract_corrections(body, rnd):
    """Best-effort: JSON lines of the jsonl block(s) that carry this round's ids (data only, never executed)."""
    out = []
    for block in BLOCK.findall(body.replace("\r\n", "\n")):
        for line in block.split("\n"):
            try:
                q = json.loads(line)
            except ValueError:
                continue
            if isinstance(q, dict) and re.match(r"^r%s-\d{3}$" % rnd, str(q.get("id", ""))):
                out.append(q)
    return out


def parse_exam(body, rnd):
    blocks = BLOCK.findall(body.replace("\r\n", "\n"))
    if len(blocks) != 1:
        raise Reject(f"需要剛好一個 ```jsonl 區塊（找到 {len(blocks)}）")
    questions, seen = [], set()
    for n, line in enumerate(blocks[0].split("\n"), 1):
        if not line.strip():
            continue
        try:
            q = json.loads(line)
        except ValueError:
            raise Reject(f"第 {n} 行不是 JSON")
        if not isinstance(q, dict) or not set(q) <= {"id", "sentence", "realm"} or not {"id", "sentence"} <= set(q):
            raise Reject(f"第 {n} 行欄位只能是 id／sentence／realm")
        m = ID_RE.match(str(q["id"]))
        if not m or m.group(1) != rnd:
            raise Reject(f"第 {n} 行 id 必須是 r{rnd}-NNN")
        if q["id"] in seen:
            raise Reject(f"id 重複：{q['id']}")
        seen.add(q["id"])
        s = q["sentence"]
        if not isinstance(s, str) or not s.strip() or len(s) > MAX_SENTENCE or CONTROL.search(s):
            raise Reject(f"{q['id']} 句子無效（空、過長或含控制字元）")
        if q.get("realm", "tw") not in ("tw", "intl"):
            raise Reject(f"{q['id']} realm 只能是 tw／intl")
        questions.append({"id": q["id"], "sentence": s, "realm": q.get("realm", "tw")})
    if not 1 <= len(questions) <= MAX_QUESTIONS:
        raise Reject(f"題數需 1～{MAX_QUESTIONS}（找到 {len(questions)}）")
    return questions


def canonical(questions):
    return "".join(json.dumps(q, ensure_ascii=False, separators=(",", ":"), sort_keys=True) + "\n" for q in questions)


def sha(text):
    return hashlib.sha256(text.encode("utf-8")).hexdigest()


def decide(index, rnd, comment_id, digest):
    """→ ('run'|'duplicate'|'conflict', message). index = {'rounds':{NNN:{hash,comment_id}}, 'comments':[ids]}"""
    if comment_id in index.get("comments", []):
        return "duplicate", "這則留言已處理過"
    r = index.get("rounds", {}).get(rnd)
    if r is None:
        return "run", ""
    if r.get("hash") == digest:
        return "duplicate", f"round-{rnd} 相同內容已考過（留言 {r.get('comment_id')}），不重複執行"
    return "conflict", f"round-{rnd} 已存在但內容不同；為避免覆蓋既有成績不執行，請改用新的輪次編號"


# ---------------------------------------------------------------- GitHub I/O (only used in CI)
def api(method, path, payload=None):
    req = urllib.request.Request("https://api.github.com" + path, method=method,
                                 data=None if payload is None else json.dumps(payload).encode(),
                                 headers={"Authorization": "Bearer " + os.environ["GITHUB_TOKEN"], "Accept": "application/vnd.github+json",
                                          "X-GitHub-Api-Version": "2022-11-28", "User-Agent": "exam-bot"})
    with urllib.request.urlopen(req, timeout=60) as r:
        return json.loads(r.read().decode() or "null")


def run(cmd, **kw):
    return subprocess.run(cmd, check=True, text=True, **kw)


def checkout_data_branch(path):
    repo = os.environ["GITHUB_REPOSITORY"]
    url = f"https://x-access-token:{os.environ['GITHUB_TOKEN']}@github.com/{repo}.git"
    if os.path.isdir(path):
        return
    r = subprocess.run(["git", "ls-remote", "--exit-code", "--heads", url, DATA_BRANCH], capture_output=True, text=True)
    if r.returncode == 0:
        run(["git", "clone", "-q", "--depth", "50", "--branch", DATA_BRANCH, url, path])
    else:
        os.makedirs(path)
        run(["git", "init", "-q", "-b", DATA_BRANCH], cwd=path)
        run(["git", "remote", "add", "origin", url], cwd=path)
    run(["git", "config", "user.name", "github-actions[bot]"], cwd=path)
    run(["git", "config", "user.email", "41898282+github-actions[bot]@users.noreply.github.com"], cwd=path)


def push(path, message):
    run(["git", "add", "-A"], cwd=path)
    if subprocess.run(["git", "diff", "--cached", "--quiet"], cwd=path).returncode == 0:
        return
    run(["git", "commit", "-q", "-m", message], cwd=path)
    for i in range(4):
        r = subprocess.run(["git", "push", "-q", "origin", f"HEAD:{DATA_BRANCH}"], cwd=path)
        if r.returncode == 0:
            return
        subprocess.run(["git", "pull", "--rebase", "-q", "origin", DATA_BRANCH], cwd=path)
    raise SystemExit("push to data branch failed")  # fail-closed: no success report without a saved result


def summarize(answers):
    rows, n_conf, n_left, n_err = [], 0, 0, 0
    for r in answers:
        if r.get("route") == "error":
            n_err += 1
            rows.append(f"| {r['id']} | {r['sentence']} | 錯誤 | {r.get('error','')} |")
            continue
        if r["route"] == "build-shopping":
            rows.append(f"| {r['id']} | {r['sentence']} | 導購 {len(r['options'])} 方案 | {r.get('build_question') or ''} |")
            continue
        p = r["plan"]
        n_conf += p["needs_confirmation"]
        n_left += bool(p["leftover"])
        cond = "；".join(("排除 " if c["not"] else "") + c["label"] + ("" if c["min"] is None else f" {c['min']}") + ("" if c["max"] is None else f"~{c['max']}") for c in p["conditions"]) or "—"
        info = "/".join(str(p[k]) for k in ("base", "category", "rarity", "corrupted") if p.get(k) is not None) or "—"
        rows.append(f"| {r['id']} | {r['sentence']} | {cond} | {info} | {p['leftover']} | {'是' if p['needs_confirmation'] else ''} |".replace("\n", " "))
    return rows, n_conf, n_left, n_err


def handle(comment, comment_id, data, index, dry):
    """Process one comment (already authorized). Idempotent through index.json."""
    kind, rnd = classify(comment["body"])
    if kind is None:
        return False
    idx_path = os.path.join(data, "index.json")
    rdir = os.path.join(data, "rounds", f"round-{rnd}")
    os.makedirs(rdir, exist_ok=True)
    repo, url = os.environ["GITHUB_REPOSITORY"], comment["html_url"]
    core_commit = os.environ.get("CORE_COMMIT", "unknown")
    core_version = os.environ.get("CORE_VERSION", "unknown")
    head = f"**小克（自動考試機器人）｜{__import__('datetime').datetime.now(__import__('datetime').timezone.utc).strftime('%Y-%m-%d %H:%M')} UTC｜round-{rnd}｜核心 {core_version}／{core_commit}**"
    footer = "\n\n---\n_自動回報；不是 AI 代答，不使用付費 API。批改由 ChatGPT 老師，修正由小克，爭議由使用者裁決。_"

    def say(text):
        print(text)
        if not dry:
            api("POST", f"/repos/{repo}/issues/{ISSUE}/comments", {"body": head + "\n\n" + text + footer})

    if kind in ("grading", "ruling"):
        name = f"{'grading' if kind == 'grading' else 'ruling'}-{comment_id}.md"
        if comment_id in index["comments"]:
            print("already archived"); return False
        open(os.path.join(rdir, name), "w", encoding="utf-8").write(f"<!-- source: {url} -->\n{comment['body']}\n")
        fixes = extract_corrections(comment["body"], rnd) if kind == "grading" else []
        if fixes:
            with open(os.path.join(rdir, f"errors-{comment_id}.jsonl"), "w", encoding="utf-8") as f:
                for q in fixes: f.write(json.dumps(q, ensure_ascii=False, separators=(",", ":")) + "\n")
        index["comments"].append(comment_id)
        json.dump(index, open(idx_path, "w"), ensure_ascii=False, indent=1)
        if not dry:
            push(data, f"archive {kind} for round-{rnd} (comment {comment_id})")
        say(f"已存檔{'批改／訂正／裁決' if kind == 'grading' else '使用者裁決'}：`rounds/round-{rnd}/{name}`" + (f"＋`errors-{comment_id}.jsonl`（{len(fixes)} 題）" if fixes else "") + f"（資料分支 `{DATA_BRANCH}`）。不會執行任何指令；小克會在下一次處理時依此修正。")
        return True

    try:
        questions = parse_exam(comment["body"], rnd)
    except Reject as e:
        index["comments"].append(comment_id)
        json.dump(index, open(idx_path, "w"), ensure_ascii=False, indent=1)
        if not dry:
            push(data, f"rejected malformed exam comment {comment_id}")
        say(f"考卷格式不符，**沒有執行**：{e}")
        return True
    text = canonical(questions)
    digest = sha(text)
    verdict, msg = decide(index, rnd, comment_id, digest)
    if verdict != "run":
        index["comments"].append(comment_id)
        json.dump(index, open(idx_path, "w"), ensure_ascii=False, indent=1)
        if not dry:
            push(data, f"skipped {verdict} comment {comment_id}")
        say(f"{'略過（重複）' if verdict == 'duplicate' else '拒絕'}：{msg}")
        return True

    qfile = os.path.join(rdir, "questions.jsonl")
    open(qfile, "w", encoding="utf-8").write(text)
    open(os.path.join(rdir, "source-comment.md"), "w", encoding="utf-8").write(f"<!-- source: {url} -->\n{comment['body']}\n")
    out_dir = os.path.abspath(rdir)
    env = dict(os.environ, OUT_DIR=out_dir)
    run(["bash", "android-reader/exam/run-exam.sh", rnd, os.path.abspath(qfile)], env=env)
    answers = [json.loads(l) for l in open(os.path.join(rdir, "answers.jsonl"), encoding="utf-8") if l.strip()]
    rows, n_conf, n_left, n_err = summarize(answers)
    table = "| id | 句子 | 條件 | 基底/種類/稀有/腐化 | 剩字 | 待確認 |\n|---|---|---|---|---|---|\n" + "\n".join(r for r in rows)
    open(os.path.join(rdir, "summary-baseline.md"), "w", encoding="utf-8").write(f"# round-{rnd} 基線摘要（自動產生，非批改）\n\n{table}\n")
    meta = {"round": rnd, "questions_sha256": digest, "comment_id": comment_id, "comment_url": url, "core_version": core_version,
            "core_commit": core_commit, "count": len(answers), "needs_confirmation": n_conf, "with_leftover": n_left, "errors": n_err}
    json.dump(meta, open(os.path.join(rdir, "meta.json"), "w"), ensure_ascii=False, indent=1)
    index["rounds"][rnd] = {"hash": digest, "comment_id": comment_id}
    index["comments"].append(comment_id)
    json.dump(index, open(idx_path, "w"), ensure_ascii=False, indent=1)
    if not dry:
        push(data, f"exam round-{rnd}: {len(answers)} answers (core {core_commit})")
    base = f"https://github.com/{repo}/tree/{DATA_BRANCH}/rounds/round-{rnd}"
    body = (f"已用 App 本機解析核心作答 **{len(answers)}** 題（出錯 {n_err}、需確認 {n_conf}、有剩字 {n_left}）；考卷 SHA-256 `{digest[:16]}…`，留言 {url}。\n\n"
            f"- 答案（含實際交易 JSON）：{base}/answers.jsonl\n- 摘要：{base}/summary-baseline.md\n- 資料分支：`{DATA_BRANCH}`（已永久存檔）\n\n"
            f"<details><summary>摘要表（自動產生，未批改）</summary>\n\n{table}\n\n</details>")
    if len(body) > 60000:
        body = body[:55000] + "\n\n…（摘要過長已截斷，完整內容見連結）"
    say(body)
    return True


def main():
    event_path = os.environ.get("GITHUB_EVENT_PATH")
    repo = os.environ["GITHUB_REPOSITORY"]
    dry = os.environ.get("EXAM_DRY_RUN") == "1"
    targets = []
    if os.environ.get("EXAM_COMMENT_ID"):
        c = api("GET", f"/repos/{repo}/issues/comments/{int(os.environ['EXAM_COMMENT_ID'])}")
        if not c["issue_url"].endswith(f"/issues/{ISSUE}"):
            print("comment is not on the exam issue; ignored"); return
        targets.append((c, "User"))
    else:
        ev = json.load(open(event_path))
        if ev.get("action") != "created" or ev["issue"]["number"] != ISSUE:
            print("not a new comment on the exam issue; ignored"); return
        targets.append((ev["comment"], ev["sender"].get("type", "")))
        # a run can be dropped by the concurrency queue: pick up any earlier unprocessed valid comment too (idempotent)
        for page in range(1, 6):
            batch = api("GET", f"/repos/{repo}/issues/{ISSUE}/comments?per_page=100&page={page}")
            for c in batch:
                if c["id"] != ev["comment"]["id"]:
                    targets.append((c, "User"))
            if len(batch) < 100:
                break
    data = os.environ.get("EXAM_DATA_DIR", "exam-data")
    if not dry:
        checkout_data_branch(data)
    else:
        os.makedirs(data, exist_ok=True)
    idx_path = os.path.join(data, "index.json")
    index = json.load(open(idx_path)) if os.path.exists(idx_path) else {"rounds": {}, "comments": []}
    seen, queue = set(), []
    for c, st in targets:
        if c["id"] in seen or c["id"] in index["comments"]:
            continue
        seen.add(c["id"])
        if authorized(c, st) and classify(c["body"])[0] is not None:
            queue.append(c)
    queue.sort(key=lambda c: c["id"])
    if not queue:
        print("nothing to do (not authorized / not an exam, grading or ruling comment / already processed)"); return
    for c in queue:
        handle(c, c["id"], data, index, dry)


if __name__ == "__main__":
    main()
