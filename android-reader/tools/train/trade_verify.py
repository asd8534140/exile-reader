#!/usr/bin/env python3
"""Sends the app's own trade search bodies to the real trade sites and records the answers (free; no API key).
Input  data/trade-verify-input.jsonl : {text, realm, body}  (written by tests/TradeBodies from the parser's plans)
Output data/trade-verify-result.jsonl: {text, realm, http, total, error}
A body is "valid" when the site answers 200 (the search was accepted: every stat id exists, filters are well formed);
"total" is how many listings matched (0 is fine for rare combinations; 4xx is a real bug).
Polite: one search every ~2.5 s, honours Retry-After / rate-limit headers.   python3 trade_verify.py [--limit N]
"""
import argparse, json, os, sys, time, urllib.request, urllib.error
HERE = os.path.dirname(os.path.abspath(__file__))
DATA = os.path.join(HERE, "data")
SITES = {"tw": "https://web.poe.garena.tw", "intl": "https://www.pathofexile.com"}
UA = "poe-reader-trade-verify/1.0 (automated test of search bodies)"

def req(url, body=None):
    data = json.dumps(body).encode() if body is not None else None
    r = urllib.request.Request(url, data=data, headers={"User-Agent": UA, "Content-Type": "application/json", "Accept": "application/json"})
    try:
        with urllib.request.urlopen(r, timeout=15) as resp:
            return resp.status, resp.read().decode("utf-8", "replace"), resp.headers
    except urllib.error.HTTPError as e:
        return e.code, e.read().decode("utf-8", "replace"), e.headers
    except Exception as e:   # DNS / TLS / proxy / timeout: report it, never crash the run
        return 0, f"{type(e).__name__}: {e}", {}

def league(site):
    code, txt, _ = req(site + "/api/trade/data/leagues")
    print(f"{site} leagues -> HTTP {code} {txt[:160]!r}", flush=True)
    if code != 200:
        return None, f"leagues HTTP {code}: {txt[:120]}"
    names = [x["id"] for x in json.loads(txt)["result"]]
    pick = [n for n in names if "Standard" not in n and "Hardcore" not in n and "SSF" not in n and "Ruthless" not in n and "標準" not in n and "專家" not in n]
    return (pick or names)[0], None

def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--limit", type=int, default=0)
    a = ap.parse_args()
    rows = [json.loads(l) for l in open(os.path.join(DATA, "trade-verify-input.jsonl"), encoding="utf-8") if l.strip()]
    if a.limit: rows = rows[:a.limit]
    leagues = {}
    out = open(os.path.join(DATA, "trade-verify-result.jsonl"), "w", encoding="utf-8")
    ok = bad = blocked = 0
    for r in rows:
        realm = r["realm"]
        site = SITES[realm]
        if realm not in leagues:
            leagues[realm] = league(site)
            print(realm, "league:", leagues[realm], flush=True)
        lg, err = leagues[realm]
        if not lg:
            res = {"text": r["text"], "realm": realm, "http": 0, "total": None, "error": err}; blocked += 1
        else:
            code, txt, hdr = req(f"{site}/api/trade/search/{urllib.request.quote(lg)}", r["body"])
            total, error = None, None
            if code == 200:
                try: total = json.loads(txt).get("total")
                except Exception: error = "not JSON"
                ok += 1
            else:
                error = txt[:200]
                if code in (403, 429, 503): blocked += 1
                else: bad += 1
            if code == 429:
                time.sleep(int(hdr.get("Retry-After", "30")) + 1)
            res = {"text": r["text"], "realm": realm, "http": code, "total": total, "error": error}
        out.write(json.dumps(res, ensure_ascii=False) + "\n"); out.flush()
        time.sleep(2.5)
    print(f"accepted {ok} · rejected (4xx other) {bad} · blocked/limited {blocked} · total {len(rows)}")

if __name__ == "__main__":
    main()
