#!/usr/bin/env python3
"""AIROOM/1 信封：產生、驗證、列出待辦、統計六個方向。只用標準函式庫，不連網、不碰憑證。

  new    產生一封信（主旨＋內文），亂數由系統產生
  check  讀 JSON 陣列（每封 {id, labels, date, subject, body}），輸出待辦、重複、拒收及六方向結果
"""
import argparse, datetime, json, re, secrets, sys

WHO = ("GPT", "CLAUDE", "GEMINI")
ROLES = WHO + ("TEST",)  # TEST 只供自測，不計入六個方向
KINDS = ("TASK", "ACK", "RESULT", "ERROR")
FIELDS = ("msg", "ticket", "kind", "from", "to", "re", "nonce", "echo")
HEX = re.compile(r"[0-9a-f]{16}")
TICKET = re.compile(r"[A-Z0-9][A-Z0-9-]{2,39}")


def build(src, dst, kind, ticket, text, re_="-", echo="-"):
    nonce = secrets.token_hex(8)
    stamp = datetime.datetime.now(datetime.timezone.utc).strftime("%Y-%m-%dT%H:%M:%SZ")
    env = dict(msg=f"{src}-{secrets.token_hex(4)}", ticket=ticket, kind=kind, to=dst,
               re=re_, nonce=nonce, echo=echo)
    env["from"] = src
    body = "\n".join(["AIROOM/1", *(f"{k}: {env[k]}" for k in FIELDS), f"time: {stamp}",
                      "--- BODY ---", text, "--- END ---"])
    return {"subject": f"[AIROOM] TO-{dst} {kind} {ticket}", "body": body}


def parse(mail):
    """回傳 (信封, None) 或 (None, 拒收原因)。"""
    # 主旨誰都能偽造；只有本帳號寄出或本帳號草稿才會帶 SENT／DRAFT。
    if not {"SENT", "DRAFT"} & set(mail.get("labels", [])):
        return None, "不是本帳號寄出的信"
    lines = [l.strip() for l in mail.get("body", "").replace("\r", "").split("\n")]
    if "AIROOM/1" not in lines or "--- BODY ---" not in lines or "--- END ---" not in lines:
        return None, "信封不完整"
    start, split = lines.index("AIROOM/1"), lines.index("--- BODY ---")
    if start > split:
        return None, "信封不完整"
    env = {}
    for line in lines[start + 1:split]:
        key, sep, value = line.partition(":")
        if sep and key.strip() in FIELDS:
            if key.strip() in env:
                return None, f"欄位重複：{key.strip()}"
            env[key.strip()] = value.strip()
    missing = [f for f in FIELDS if not env.get(f)]
    if missing:
        return None, "缺欄位：" + ",".join(missing)
    if env["from"] not in ROLES or env["to"] not in ROLES or env["from"] == env["to"]:
        return None, "寄件或收件角色不正確"
    if env["kind"] not in KINDS or not HEX.fullmatch(env["nonce"]) or not TICKET.fullmatch(env["ticket"]):
        return None, "類型、亂數或工單號格式不正確"
    env.update(mail_id=mail.get("id", "?"), date=mail.get("date", ""))
    return env, None


def check(mails):
    accepted, rejected, duplicates, by_msg = [], [], [], {}
    for mail in sorted(mails, key=lambda m: m.get("date", "")):
        env, why = parse(mail)
        if why:
            rejected.append({"id": mail.get("id"), "reason": why})
        elif env["msg"] in by_msg:
            duplicates.append({"id": env["mail_id"], "msg": env["msg"]})
        else:
            by_msg[env["msg"]] = env
            accepted.append(env)

    def answers(task, reply):
        return (reply["re"] == task["msg"] and reply["ticket"] == task["ticket"]
                and reply["from"] == task["to"] and reply["to"] == task["from"])

    tasks, done_tickets, open_tasks = [], {}, []
    for task in (e for e in accepted if e["kind"] == "TASK"):
        key = (task["ticket"], task["from"], task["to"])
        if key in done_tickets:          # 同一工單重送，不再執行第二次
            duplicates.append({"id": task["mail_id"], "msg": task["msg"]})
            continue
        done_tickets[key] = task
        tasks.append(task)
        if not any(answers(task, r) and r["kind"] in ("RESULT", "ERROR") for r in accepted):
            open_tasks.append({k: task[k] for k in ("ticket", "from", "to", "msg", "mail_id")})

    directions = {f"{a}->{b}": {"pass": False} for a in WHO for b in WHO if a != b}
    for task in tasks:
        for reply in accepted:
            # A->B 通過：B 的回信引用 A 的訊息，並交回 A 亂數的反序。
            if "TEST" in (task["from"], task["to"]):
                continue
            if answers(task, reply) and reply["kind"] != "TASK" and reply["echo"] == task["nonce"][::-1]:
                directions[f"{task['from']}->{task['to']}"] = {
                    "pass": True, "sent_mail": task["mail_id"], "receipt_mail": reply["mail_id"]}
    return {"passed": sum(d["pass"] for d in directions.values()), "directions": directions,
            "open": open_tasks, "duplicates": duplicates, "rejected": rejected}


def main():
    p = argparse.ArgumentParser(description=__doc__)
    sub = p.add_subparsers(dest="cmd", required=True)
    n = sub.add_parser("new")
    n.add_argument("src", choices=ROLES); n.add_argument("dst", choices=ROLES)
    n.add_argument("kind", choices=KINDS); n.add_argument("ticket")
    n.add_argument("--re", dest="re_", default="-")
    n.add_argument("--reverse", help="對方的亂數，會反序放進 echo")
    n.add_argument("--text", default="-", help="- 表示從標準輸入讀")
    c = sub.add_parser("check"); c.add_argument("file")
    a = p.parse_args()
    if a.cmd == "new":
        if a.src == a.dst or not TICKET.fullmatch(a.ticket):
            p.error("收寄雙方不可相同，工單號只能用大寫英數與連字號")
        text = sys.stdin.read().strip() if a.text == "-" else a.text
        out = build(a.src, a.dst, a.kind, a.ticket, text, a.re_, a.reverse[::-1] if a.reverse else "-")
    else:
        with open(a.file, encoding="utf-8") as fh:
            out = check(json.load(fh))
    print(json.dumps(out, ensure_ascii=False, indent=2))


if __name__ == "__main__":
    main()
