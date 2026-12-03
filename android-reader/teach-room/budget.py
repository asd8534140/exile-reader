"""費用上限：先預留、再結算。未知價格／未知模型一律拒絕；失敗與重試也計帳；永不自動續費。"""
import json, sqlite3, time

TOTAL_CAP = 5.00                      # 首輪總預算（計入專案 US$30）
PROVIDER_CAP = {"openai": 2.00, "anthropic": 2.00}   # 其餘 1.00 為預留，需明確旗標才可動用
RESERVE_POOL = 1.00


class BudgetError(Exception):
    pass


def load_prices(path):
    """prices.json：{"<provider>/<model>": {"in_per_mtok":x,"out_per_mtok":y,"verified_on":"YYYY-MM-DD","source":"官方定價網址"}}"""
    try:
        return json.load(open(path, encoding="utf-8"))
    except FileNotFoundError:
        return {}


def max_cost(prices, provider, model, max_in_tokens, max_out_tokens):
    p = prices.get(f"{provider}/{model}")
    if not p or not p.get("verified_on") or not p.get("source"):
        raise BudgetError(f"{provider}/{model} 沒有已核實的官方價格，拒絕呼叫")
    return max_in_tokens * p["in_per_mtok"] / 1e6 + max_out_tokens * p["out_per_mtok"] / 1e6


def reserve(db, prices, provider, model, max_in_tokens, max_out_tokens, use_reserve=False, note=""):
    cost = max_cost(prices, provider, model, max_in_tokens, max_out_tokens)
    db.execute("BEGIN IMMEDIATE")
    try:
        spent = db.execute("SELECT COALESCE(SUM(amount),0) FROM ledger").fetchone()[0]
        mine = db.execute("SELECT COALESCE(SUM(amount),0) FROM ledger WHERE provider=?", (provider,)).fetchone()[0]
        cap_mine = PROVIDER_CAP.get(provider, 0) + (RESERVE_POOL if use_reserve else 0)
        cap_total = TOTAL_CAP if use_reserve else TOTAL_CAP - RESERVE_POOL
        if spent + cost > cap_total + 1e-9 or mine + cost > cap_mine + 1e-9:
            raise BudgetError(f"額度不足：已用 {spent:.4f}、本次最多 {cost:.4f}、上限 {cap_total:.2f}（{provider} 上限 {cap_mine:.2f}）")
        cur = db.execute("INSERT INTO ledger(ts,provider,model,amount,state,note) VALUES(?,?,?,?, 'reserved', ?)",
                         (time.time(), provider, model, cost, note))
        db.execute("COMMIT")
        return cur.lastrowid, cost
    except Exception:
        db.execute("ROLLBACK")
        raise


def settle(db, prices, ledger_id, provider, model, in_tokens, out_tokens):
    """成功：以實際用量結算（不超過預留）；失敗呼叫 settle 不會被呼叫 → 預留金額保留（失敗也計帳）。"""
    p = prices[f"{provider}/{model}"]
    actual = in_tokens * p["in_per_mtok"] / 1e6 + out_tokens * p["out_per_mtok"] / 1e6
    row = db.execute("SELECT amount FROM ledger WHERE id=?", (ledger_id,)).fetchone()
    db.execute("UPDATE ledger SET amount=?, state='settled' WHERE id=?", (min(actual, row[0]), ledger_id))
    db.commit()


def summary(db):
    spent = db.execute("SELECT COALESCE(SUM(amount),0) FROM ledger").fetchone()[0]
    rows = db.execute("SELECT provider, COALESCE(SUM(amount),0), COUNT(*) FROM ledger GROUP BY provider").fetchall()
    return {"total_cap": TOTAL_CAP, "spent": round(spent, 6), "by_provider": {r[0]: {"spent": round(r[1], 6), "calls": r[2]} for r in rows}}
