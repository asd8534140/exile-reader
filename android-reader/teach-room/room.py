#!/usr/bin/env python3
"""雙 AI 教學聊天室（第一版原型，只用標準函式庫）。
流程：問句 → 本機核心找出未解詞 → 提案模型（官方候選內挑／可棄權）→ 審查模型（一輪）→ 水水只確認意圖（可更正一次）
     → 離線驗證（官方清單＋App 解析核心＋全部回歸）→ verified_rule／quarantine → 版本化規則包（App 可匯入、可撤銷）。
預設全 Mock（零費用）；真實 API 見 providers.py／budget.py／README-部署.md。"""
import hashlib, json, os, re, sqlite3, subprocess, sys, tempfile, threading, time
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer

import budget, providers

HERE = os.path.dirname(os.path.abspath(__file__))
ROOT = os.path.abspath(os.path.join(HERE, ".."))      # android-reader/
SCHEMA = """
CREATE TABLE IF NOT EXISTS messages(id INTEGER PRIMARY KEY, ts REAL, role TEXT, content TEXT);
CREATE TABLE IF NOT EXISTS cases(id INTEGER PRIMARY KEY, ts REAL, sentence TEXT, term TEXT, status TEXT, data TEXT);
CREATE TABLE IF NOT EXISTS rules(id INTEGER PRIMARY KEY, ts REAL, case_id INTEGER, term TEXT, kind TEXT, value TEXT, label TEXT,
  status TEXT, revoke_key TEXT, evidence TEXT);
CREATE TABLE IF NOT EXISTS ledger(id INTEGER PRIMARY KEY, ts REAL, provider TEXT, model TEXT, amount REAL, state TEXT, note TEXT);
CREATE TABLE IF NOT EXISTS nonces(nonce TEXT PRIMARY KEY, ts REAL);
"""


class Room:
    def __init__(self, db_path, tools, token="", prices_path=None, mock_knowledge=None, use_reserve=False):
        self.db = sqlite3.connect(db_path, check_same_thread=False, isolation_level=None)
        self.db.executescript(SCHEMA)
        self.lock = threading.Lock()
        self.tools = tools                      # 含 json.jar android-compile.jar jsoup.jar 的目錄
        self.token = token
        self.prices = budget.load_prices(prices_path or os.path.join(HERE, "prices.json"))
        self.proposer, self.reviewer = providers.build(mock_knowledge)
        self.use_reserve = use_reserve
        self.classes = None
        self.hits = {}

    # ---------------------------------------------------------------- Java 核心橋接
    def _classes(self):
        if self.classes is None:
            self.classes = tempfile.mkdtemp(prefix="teach-cls-")
            cp = ":".join(os.path.join(self.tools, j) for j in ("json.jar", "android-compile.jar", "jsoup.jar"))
            subprocess.run(["javac", "-nowarn", "-encoding", "UTF-8", "-cp", cp, "-sourcepath", os.path.join(ROOT, "src"), "-d", self.classes,
                            os.path.join(ROOT, "tests", "TeachVerify.java"), os.path.join(ROOT, "tests", "ExamRegressionCheck.java"),
                            os.path.join(ROOT, "tests", "ExamRunner.java")], check=True, capture_output=True)
        return self.classes

    def _cp(self):
        return ":".join([os.path.join(self.tools, j) for j in ("json.jar", "android-compile.jar", "jsoup.jar")] + [self._classes()])

    def _data(self):
        a = ROOT
        return [os.path.join(a, "assets/appraiser/data/poe1/cmn-Hant/items.ndjson"), os.path.join(a, "assets/itemdb/aliases.tsv"),
                os.path.join(a, "assets/itemdb/search-knowledge.tsv.gz")]

    def core(self, req):
        p = subprocess.run(["java", "-Dfile.encoding=UTF-8", "-cp", self._cp(), "tw.poepocket.reader.TeachVerify"] + self._data(),
                           input=json.dumps(req, ensure_ascii=False).encode(), capture_output=True, check=True)
        return json.loads(p.stdout.decode().strip().splitlines()[-1])

    def regression(self, pack):
        env = dict(os.environ, LEARNED_PACK=pack)
        a = ROOT
        p = subprocess.run(["java", "-Dfile.encoding=UTF-8", "-cp", self._cp(), "tw.poepocket.reader.ExamRegressionCheck"] + self._data() +
                           [os.path.join(a, "assets/build-shopping/righteous-fire-chieftain-330.json"), os.path.join(a, "exam/regression")],
                           capture_output=True, env=env)
        out = p.stdout.decode()
        m = re.search(r"PASS: exam regression (\d+) cases", out)
        return {"ok": bool(m) and p.returncode == 0, "cases": int(m.group(1)) if m else 0, "tail": out.strip().splitlines()[-3:]}

    # ---------------------------------------------------------------- 模型呼叫（先預留額度）
    def ask_model(self, prov, system, payload, max_in=3000, max_out=600, note=""):
        user = json.dumps(payload, ensure_ascii=False)
        led = None
        if prov.real:
            led, _ = budget.reserve(self.db, self.prices, prov.name, prov.model, max_in, max_out, self.use_reserve, note)
        text, tin, tout = prov.complete(system, user, max_out)      # 若丟例外：預留金額保留（失敗也計帳）
        if led:
            budget.settle(self.db, self.prices, led, prov.name, prov.model, tin, tout)
        try:
            return json.loads(text)
        except ValueError:
            return {"abstain": True, "verdict": "reject", "reason": "模型沒有回傳 JSON", "reasons": ["非 JSON 回覆"]}

    # ---------------------------------------------------------------- 對話
    def say(self, role, content):
        self.db.execute("INSERT INTO messages(ts,role,content) VALUES(?,?,?)", (time.time(), role, content))

    def messages(self):
        return [{"id": r[0], "ts": r[1], "role": r[2], "content": r[3]} for r in self.db.execute("SELECT id,ts,role,content FROM messages ORDER BY id")]

    def ask(self, sentence):
        """水水丟一句話。核心解得出來就直接回結果；有未解詞才開案。"""
        sentence = sentence.strip()[:300]
        self.say("user", sentence)
        plan = self.core({"action": "parse", "sentence": sentence})["plan"]
        left = plan.get("leftover", "").strip()
        if not left:
            self.say("system", "本機核心已完整解析，不需要問 AI（免費）。條件：" + "；".join(c["describe"] for c in plan["conditions"]))
            return {"case": None, "plan": plan}
        cur = self.db.execute("INSERT INTO cases(ts,sentence,term,status,data) VALUES(?,?,?,?,?)",
                              (time.time(), sentence, left, "proposing", json.dumps({"rounds": 0, "corrected": False})))
        cid = cur.lastrowid
        self.run_proposal(cid)
        return {"case": self.case(cid)}

    def run_proposal(self, cid, intent=None):
        c = self.case(cid)
        cands = self.core({"action": "candidates", "term": c["term"], "sentence": intent or c["sentence"]})
        stats = cands["stats"]
        ctx = {"sentence": c["sentence"], "term": c["term"], "stats": stats, "rarities": cands["rarities"], "categories": cands["categories"]}
        if intent:
            ctx["user_intent"] = intent
        cand = self.ask_model(self.proposer, PROPOSER_SYSTEM, ctx, note=f"propose case {cid}")
        review = self.ask_model(self.reviewer, REVIEWER_SYSTEM, dict(ctx, candidate=cand), note=f"review case {cid}")
        c["data"].update({"candidate": cand, "review": review, "candidates_offered": stats, "rounds": c["data"].get("rounds", 0) + 1})
        status = "awaiting_user" if not cand.get("abstain") else "abstained"
        self.save_case(cid, status, c["data"])
        self.say("proposer", self.render_candidate(cid))

    def render_candidate(self, cid):
        c = self.case(cid)
        cand, rev = c["data"]["candidate"], c["data"]["review"]
        if cand.get("abstain"):
            return f"「{c['term']}」我不確定，不亂猜：{cand.get('reason','')}。請你說明你想搜的是什麼。"
        label = next((s["zh"] for s in c["data"]["candidates_offered"] if s["id"] == cand.get("value")), cand.get("value"))
        return f"「{c['term']}」是不是指：{cand.get('kind')} → {label}？（審查：{rev.get('verdict')}）請按「對」或告訴我正確的意思（只能更正一次）。"

    def case(self, cid):
        r = self.db.execute("SELECT id,ts,sentence,term,status,data FROM cases WHERE id=?", (cid,)).fetchone()
        return {"id": r[0], "ts": r[1], "sentence": r[2], "term": r[3], "status": r[4], "data": json.loads(r[5])} if r else None

    def save_case(self, cid, status, data):
        self.db.execute("UPDATE cases SET status=?, data=? WHERE id=?", (status, json.dumps(data, ensure_ascii=False), cid))

    # ---------------------------------------------------------------- 使用者確認／更正
    def confirm(self, cid, yes, intent=None):
        c = self.case(cid)
        if c["status"] not in ("awaiting_user", "abstained"):
            return {"error": "這個案子不在等待確認狀態", "status": c["status"]}
        if yes and c["status"] == "awaiting_user":
            c["data"]["user_confirmed"] = True
            self.save_case(cid, "confirmed", c["data"])
            self.say("user", "對，就是這個意思")
            return self.verify(cid)
        if not intent:
            return {"error": "需要提供你想搜的意思"}
        if c["data"].get("corrected"):
            self.save_case(cid, "quarantine", dict(c["data"], quarantine_reason="更正次數已用完仍未確認"))
            self.say("system", "已更正過一次，這個詞先放進隔離區，不入庫。")
            return {"quarantined": True}
        c["data"]["corrected"] = True
        c["data"]["user_intent"] = intent[:200]
        self.save_case(cid, "proposing", c["data"])
        self.say("user", "我的意思是：" + intent)
        self.run_proposal(cid, intent=intent)
        return {"case": self.case(cid)}

    # ---------------------------------------------------------------- 驗證 → verified_rule / quarantine
    def verify(self, cid):
        c = self.case(cid)
        cand = c["data"]["candidate"]
        rule = {"t": c["term"], "k": cand["kind"], "v": cand["value"], "l": cand.get("concept", c["term"])}
        reasons = []
        if c["data"].get("review", {}).get("verdict") != "approve":
            reasons.append("審查模型未同意：" + "；".join(c["data"]["review"].get("reasons", [])))
        if not c["data"].get("user_confirmed") and not c["data"].get("corrected"):
            reasons.append("尚未經水水確認意圖")
        # 衝突不覆蓋
        for row in self.db.execute("SELECT term,kind,value FROM rules WHERE status='verified'"):
            if row[0] == rule["t"] and (row[1], row[2]) != (rule["k"], rule["v"]):
                reasons.append(f"與已驗證規則衝突（{row[1]}:{row[2]}），不覆蓋")
        expect = {"stat": rule["v"]} if rule["k"] == "stat" else {rule["k"]: rule["v"]} if rule["k"] in ("rarity", "category") else None
        chk = self.core({"action": "check", "rule": rule, "examples": [{"sentence": c["sentence"], "expect": expect}] if expect else []})
        reasons += chk["problems"]
        for e in chk["examples"]:
            if not e["ok"]:
                reasons.append(f"範例句未通過：{e['sentence']} {e['note']}")
        pack_path = os.path.join(tempfile.mkdtemp(prefix="teach-pack-"), "candidate.json")
        with open(pack_path, "w", encoding="utf-8") as fh:
            json.dump({"v": 1, "terms": [rule]}, fh, ensure_ascii=False)
        reg = self.regression(pack_path)
        if not reg["ok"]:
            reasons.append("既有回歸未全過：" + " | ".join(reg["tail"]))
        evidence = {"examples": chk["examples"], "regression": reg, "review": c["data"].get("review"), "user_intent": c["data"].get("user_intent")}
        if reasons:
            c["data"]["quarantine_reason"] = reasons
            self.save_case(cid, "quarantine", c["data"])
            self.say("system", "沒有通過驗證，先隔離、不入庫：" + "；".join(reasons))
            return {"quarantined": True, "reasons": reasons}
        key = hashlib.sha256(f"{rule['t']}|{rule['k']}|{rule['v']}|{time.time()}".encode()).hexdigest()[:16]
        self.db.execute("INSERT INTO rules(ts,case_id,term,kind,value,label,status,revoke_key,evidence) VALUES(?,?,?,?,?,?, 'verified', ?, ?)",
                        (time.time(), cid, rule["t"], rule["k"], rule["v"], rule["l"], key, json.dumps(evidence, ensure_ascii=False)))
        self.save_case(cid, "verified", c["data"])
        self.say("system", f"驗證通過（官方清單、解析核心、{reg['cases']} 題回歸全過），已加入規則包 v{self.pack_version()}。撤銷碼：{key}")
        return {"verified": True, "revoke_key": key, "regression_cases": reg["cases"]}

    # ---------------------------------------------------------------- 規則包
    def pack_version(self):
        n = self.db.execute("SELECT COUNT(*) FROM rules").fetchone()[0]
        return n

    def rulepack(self):
        rows = self.db.execute("SELECT term,kind,value,label,revoke_key,ts FROM rules WHERE status='verified' ORDER BY id").fetchall()
        # 與 App 的 LearnedTerms 格式相容：{"v":1,"terms":[{"t","k","v","l"}]}；額外的 meta 會被 App 忽略
        return {"v": 1, "terms": [{"t": r[0], "k": r[1], "v": r[2], "l": r[3]} for r in rows],
                "meta": {"pack_version": self.pack_version(), "generated": time.time(),
                         "rules": [{"term": r[0], "revoke_key": r[4], "verified_at": r[5]} for r in rows]}}

    def revoke(self, key):
        n = self.db.execute("UPDATE rules SET status='revoked' WHERE revoke_key=? AND status='verified'", (key,)).rowcount
        if n:
            self.db.execute("INSERT INTO rules(ts,case_id,term,kind,value,label,status,revoke_key,evidence) VALUES(?,?,?,?,?,?, 'tombstone', ?, ?)",
                            (time.time(), 0, "", "", "", "", "t-" + key, "revoked"))
            self.say("system", "已撤銷規則，規則包版本更新。")
        return {"revoked": bool(n)}

    # ---------------------------------------------------------------- 身分／限流／防重放
    def authorize(self, headers, token_ok_required=True):
        if not self.token:
            return "伺服器沒有設定 ROOM_TOKEN"
        auth = headers.get("Authorization", "")
        if not hashlib.sha256(auth.encode()).digest() == hashlib.sha256(("Bearer " + self.token).encode()).digest():
            return "未授權"
        nonce, ts = headers.get("X-Nonce", ""), headers.get("X-Time", "")
        try:
            ts = float(ts)
        except ValueError:
            return "缺少時間戳"
        now = time.time()
        if abs(now - ts) > 300 or len(nonce) < 8:
            return "請求過期或 nonce 無效"
        with self.lock:
            self.db.execute("DELETE FROM nonces WHERE ts<?", (now - 600,))
            if self.db.execute("SELECT 1 FROM nonces WHERE nonce=?", (nonce,)).fetchone():
                return "重放的請求"
            self.db.execute("INSERT INTO nonces(nonce,ts) VALUES(?,?)", (nonce, now))
            window = [t for t in self.hits.get("t", []) if now - t < 60] + [now]
            self.hits["t"] = window
            if len(window) > 30:
                return "請求太頻繁"
        return None


PROPOSER_SYSTEM = ("你是台灣繁中《流亡黯道》交易詞綴助理。只輸出 JSON。任務：玩家的句子裡有一個本機規則不認得的詞(term)，"
                   "請判斷它在這句話裡的意思，並且只能從提供的官方候選(stats / rarities / categories)中挑一個值，不得自創 ID。"
                   "不確定、候選裡沒有、或詞義有歧義就棄權。格式：{\"abstain\":bool,\"reason\":str,\"kind\":\"stat|rarity|category|ignore\","
                   "\"value\":官方ID或選項,\"concept\":簡短概念,\"comparison\":\">=|<=|=\",\"source_note\":依據,\"unresolved\":未解部分}")
REVIEWER_SYSTEM = ("你是獨立審查員。只輸出 JSON。檢查提案是否合理：值是否在官方候選內、語意是否符合句子、有沒有過度猜測。"
                   "格式：{\"verdict\":\"approve|reject|unsure\",\"reasons\":[str]}。")


def make_handler(room):
    static = os.path.join(HERE, "static")

    class H(BaseHTTPRequestHandler):
        def log_message(self, *a):
            pass

        def send(self, code, obj, ctype="application/json"):
            body = obj if isinstance(obj, bytes) else json.dumps(obj, ensure_ascii=False).encode()
            self.send_response(code)
            self.send_header("Content-Type", ctype + "; charset=utf-8")
            self.send_header("Content-Length", str(len(body)))
            self.send_header("Cache-Control", "no-store")
            self.end_headers()
            self.wfile.write(body)

        def do_GET(self):
            if self.path in ("/", "/index.html"):
                with open(os.path.join(static, "index.html"), "rb") as fh:
                    return self.send(200, fh.read(), "text/html")
            err = room.authorize(self.headers)
            if err:
                return self.send(401, {"error": err})
            if self.path == "/api/messages":
                return self.send(200, {"messages": room.messages(), "budget": budget.summary(room.db), "real_api": room.proposer.real})
            if self.path == "/api/rulepack":
                return self.send(200, room.rulepack())
            m = re.match(r"/api/case/(\d+)$", self.path)
            if m:
                return self.send(200, room.case(int(m.group(1))) or {})
            self.send(404, {"error": "not found"})

        def do_POST(self):
            err = room.authorize(self.headers)
            if err:
                return self.send(401, {"error": err})
            n = int(self.headers.get("Content-Length", "0"))
            if n > 8192:
                return self.send(413, {"error": "too large"})
            try:
                body = json.loads(self.rfile.read(n) or b"{}")
                if self.path == "/api/ask":
                    return self.send(200, room.ask(str(body["sentence"])))
                if self.path == "/api/confirm":
                    return self.send(200, room.confirm(int(body["case"]), bool(body.get("yes")), body.get("intent")))
                if self.path == "/api/revoke":
                    return self.send(200, room.revoke(str(body["revoke_key"])))
            except budget.BudgetError as e:
                return self.send(402, {"error": str(e)})
            except (KeyError, ValueError) as e:
                return self.send(400, {"error": "bad request: " + str(e)})
            self.send(404, {"error": "not found"})
    return H


def main():
    tools = os.environ.get("TOOLS") or sys.exit("需要 TOOLS 環境變數（含 json.jar android-compile.jar jsoup.jar）")
    room = Room(os.environ.get("ROOM_DB", os.path.join(HERE, "room.db")), tools, os.environ.get("ROOM_TOKEN", ""),
                use_reserve=os.environ.get("ROOM_USE_RESERVE") == "1")
    port = int(os.environ.get("PORT", "8787"))
    print(f"教學聊天室 http://0.0.0.0:{port}  真實 API：{'開' if room.proposer.real else '關（Mock，零費用）'}")
    ThreadingHTTPServer(("0.0.0.0", port), make_handler(room)).serve_forever()


if __name__ == "__main__":
    main()
