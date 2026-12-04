#!/usr/bin/env python3
"""官方交易市集完整詞綴庫 → App 用的雙語對照表（GitHub Actions 每週／手動執行，免費、不用 AI）。

輸入：國際服英文 https://www.pathofexile.com/api/trade/data/stats 與台服繁中 https://pathofexile.tw/api/trade/data/stats
（兩邊用同一套官方交易編號）。輸出：
  assets/remote/trade-stats.tsv.gz   id TAB 類型 TAB 英文 TAB 繁中（帶選項的詞綴展開成 id|選項）
  assets/remote/trade-stats.json     {"version","count","zh","sha256"}：App 啟動時比版本、驗證雜湊後才換上
任何一邊讀不到或格式不對就不覆寫舊檔（exit 1），App 照用手上的。
用法：python3 -I sync_trade_stats.py en.json tw.json 輸出資料夾
"""
import gzip, hashlib, io, json, sys, datetime

KEEP = ("explicit", "implicit", "fractured", "crafted", "enchant", "pseudo", "veiled", "scourge", "imbued", "sanctum")

def entries(path):
    with open(path, encoding="utf-8") as f:
        data = json.load(f)
    out = {}
    for group in data["result"]:
        for e in group.get("entries", []):
            sid, text = e.get("id", ""), e.get("text", "")
            kind = sid.split(".", 1)[0]
            if kind not in KEEP or not text:
                continue
            out[sid] = (kind, text)
            for o in ((e.get("option") or {}).get("options") or []):
                if "#" in text and o.get("text"):
                    out[f"{sid}|{o['id']}"] = (kind, text.replace("#", str(o["text"]), 1))
    return out

def main():
    en, tw, outdir = sys.argv[1], sys.argv[2], sys.argv[3]
    e, z = entries(en), entries(tw)
    if len(e) < 5000:
        sys.exit(f"國際服只讀到 {len(e)} 條，不像完整清單，不更新")
    rows = []
    for sid in sorted(e):
        kind, text = e[sid]
        zh = z.get(sid, ("", ""))[1]
        rows.append("\t".join((sid, kind, text.replace("\n", "\\n").replace("\t", " "), zh.replace("\n", "\\n").replace("\t", " "))))
    body = ("\n".join(rows) + "\n").encode("utf-8")
    buf = io.BytesIO()
    with gzip.GzipFile(fileobj=buf, mode="wb", mtime=0) as g:
        g.write(body)
    blob = buf.getvalue()
    zh_count = sum(1 for r in rows if r.split("\t")[3])
    manifest = {"version": datetime.datetime.utcnow().strftime("%Y.%m.%d"), "count": len(rows), "zh": zh_count,
                "sha256": hashlib.sha256(blob).hexdigest()}
    old = None
    try:
        with open(f"{outdir}/trade-stats.json", encoding="utf-8") as f:
            old = json.load(f)
    except (OSError, ValueError):
        pass
    if old and old.get("sha256") == manifest["sha256"]:
        print(f"沒有變化（{len(rows)} 條）")
        return
    with open(f"{outdir}/trade-stats.tsv.gz", "wb") as f:
        f.write(blob)
    with open(f"{outdir}/trade-stats.json", "w", encoding="utf-8") as f:
        json.dump(manifest, f, ensure_ascii=False)
        f.write("\n")
    print(f"已更新：{len(rows)} 條詞綴，其中 {zh_count} 條有台服繁中")

if __name__ == "__main__":
    main()
