"""宣告式策略補丁：以「名稱」定位（組名、幹員名、商品名、關卡名、座標），不用陣列索引，
官方檔增減條目時仍可套用；目標不存在就失敗（PatchError），整次建置中止（fail closed）。

補丁檔格式見 strategies/README.md。
"""
from __future__ import annotations

from typing import Any, Callable

from maapro import jsonio


class PatchError(Exception):
    pass


def _find(items: list[dict], key: str, value: Any, what: str) -> int:
    for i, it in enumerate(items):
        if isinstance(it, dict) and it.get(key) == value:
            return i
    raise PatchError(f"找不到{what}：{value}")


def _insert(items: list, item: Any, *, key: str, before: str | None, after: str | None) -> None:
    if before is not None:
        items.insert(_find(items, key, before, "插入位置"), item)
    elif after is not None:
        items.insert(_find(items, key, after, "插入位置") + 1, item)
    else:
        items.append(item)


# ---- recruitment ------------------------------------------------------------------------------

def _group(doc: dict, name: str) -> dict:
    return doc["priority"][_find(doc["priority"], "name", name, "組")]


def r_set_oper(doc: dict, op: dict) -> None:
    g = _group(doc, op["group"])
    o = g["opers"][_find(g["opers"], "name", op["oper"], f"組 {op['group']} 的幹員")]
    for k, v in op["fields"].items():
        if v is None:
            o.pop(k, None)
        else:
            o[k] = v


def r_add_oper(doc: dict, op: dict) -> None:
    g = _group(doc, op["group"])
    if any(o.get("name") == op["oper"]["name"] for o in g["opers"]):
        raise PatchError(f"組 {op['group']} 已有幹員 {op['oper']['name']}")
    _insert(g["opers"], jsonio.clone(op["oper"]), key="name", before=op.get("before"), after=op.get("after"))


def r_remove_oper(doc: dict, op: dict) -> None:
    g = _group(doc, op["group"])
    del g["opers"][_find(g["opers"], "name", op["oper"], f"組 {op['group']} 的幹員")]


def r_move_oper(doc: dict, op: dict) -> None:
    g = _group(doc, op["group"])
    item = g["opers"].pop(_find(g["opers"], "name", op["oper"], f"組 {op['group']} 的幹員"))
    _insert(g["opers"], item, key="name", before=op.get("before"), after=op.get("after"))


def r_add_group(doc: dict, op: dict) -> None:
    if any(g.get("name") == op["group"]["name"] for g in doc["priority"]):
        raise PatchError(f"組已存在：{op['group']['name']}")
    _insert(doc["priority"], jsonio.clone(op["group"]), key="name", before=op.get("before"), after=op.get("after"))


def r_set_team_complete(doc: dict, op: dict) -> None:
    doc["team_complete_condition"] = jsonio.clone(op["conditions"])


# ---- shopping ---------------------------------------------------------------------------------

def s_set_item(doc: dict, op: dict) -> None:
    it = doc["priority"][_find(doc["priority"], "name", op["name"], "商品")]
    for k, v in op["fields"].items():
        if v is None:
            it.pop(k, None)
        else:
            it[k] = v


def s_move_item(doc: dict, op: dict) -> None:
    item = doc["priority"].pop(_find(doc["priority"], "name", op["name"], "商品"))
    _insert(doc["priority"], item, key="name", before=op.get("before"), after=op.get("after"))


def s_add_item(doc: dict, op: dict) -> None:
    if any(i.get("name") == op["item"]["name"] for i in doc["priority"]):
        raise PatchError(f"商品已存在：{op['item']['name']}")
    _insert(doc["priority"], jsonio.clone(op["item"]), key="name", before=op.get("before"), after=op.get("after"))


def s_remove_item(doc: dict, op: dict) -> None:
    del doc["priority"][_find(doc["priority"], "name", op["name"], "商品")]


# ---- encounter --------------------------------------------------------------------------------

def e_set_event(doc: dict, op: dict) -> None:
    ev = doc["stage"][_find(doc["stage"], "name", op["name"], "事件")]
    for k, v in op["fields"].items():
        if v is None:
            ev.pop(k, None)
        else:
            ev[k] = v


# ---- autopilot（doc 是單一關卡作業；replace_stage 允許 doc 為 None 表示新關卡） ---------------------

def _match(entry: dict, m: dict) -> bool:
    if "location" in m and entry.get("location") != m["location"]:
        return False
    if "groups" in m and entry.get("groups") != m["groups"]:
        return False
    if "groups_contains" in m and m["groups_contains"] not in entry.get("groups", []):
        return False
    return True


def _entries(doc: dict, op: dict) -> list[int]:
    plan = doc.get(op.get("plan", "deploy_plan"), [])
    hits = [i for i, e in enumerate(plan) if _match(e, op["match"])]
    if not hits:
        raise PatchError(f"{doc.get('stage_name')}：找不到符合 {op['match']} 的條目")
    if len(hits) > 1 and not op.get("all", False):
        raise PatchError(f"{doc.get('stage_name')}：{op['match']} 命中 {len(hits)} 條，請加條件或設 all=true")
    return hits


def a_replace_group(doc: dict, op: dict) -> None:
    n = 0
    for e in doc.get("deploy_plan", []):
        gs = e.get("groups", [])
        if op["from"] in gs:
            e["groups"] = [op["to"] if g == op["from"] else g for g in gs]
            n += 1
    if n == 0:
        raise PatchError(f"{doc.get('stage_name')}：deploy_plan 沒有組 {op['from']}")


def a_remove_entry(doc: dict, op: dict) -> None:
    plan = doc[op.get("plan", "deploy_plan")]
    for i in reversed(_entries(doc, op)):
        del plan[i]


def a_set_entry(doc: dict, op: dict) -> None:
    plan = doc[op.get("plan", "deploy_plan")]
    for i in _entries(doc, op):
        for k, v in op["fields"].items():
            if v is None:
                plan[i].pop(k, None)
            else:
                plan[i][k] = v


def a_insert_entry(doc: dict, op: dict) -> None:
    plan = doc.setdefault(op.get("plan", "deploy_plan"), [])
    entry = jsonio.clone(op["entry"])
    if "before" in op:
        idx = _entries(doc, {"match": op["before"], "plan": op.get("plan", "deploy_plan")})[0]
        plan.insert(idx, entry)
    else:
        plan.append(entry)


def a_set_field(doc: dict, op: dict) -> None:
    for k, v in op["fields"].items():
        if v is None:
            doc.pop(k, None)
        else:
            doc[k] = jsonio.clone(v)


OPS: dict[str, dict[str, Callable[[dict, dict], None]]] = {
    "recruitment": {"set_oper": r_set_oper, "add_oper": r_add_oper, "remove_oper": r_remove_oper,
                    "move_oper": r_move_oper, "add_group": r_add_group, "set_team_complete": r_set_team_complete},
    "shopping": {"set_item": s_set_item, "move_item": s_move_item, "add_item": s_add_item,
                 "remove_item": s_remove_item},
    "encounter": {"set_event": e_set_event},
    "autopilot": {"replace_group": a_replace_group, "remove_entry": a_remove_entry, "set_entry": a_set_entry,
                  "insert_entry": a_insert_entry, "set_field": a_set_field},
}


def apply_ops(target: str, doc: dict, ops: list[dict], skipped: list[str] | None = None) -> dict:
    """在副本上依序套用；任何一步失敗丟 PatchError，原 doc 不變。

    op 設 `"optional": true` 時，目標不存在視為「已不需要」（例如上游已修好該缺陷）而略過，原因記入 skipped。
    這讓缺陷修補在官方更新後自動失效，而不是讓整次建置失敗、退回原版。
    """
    table = OPS.get(target)
    if table is None:
        raise PatchError(f"未知目標：{target}")
    out = jsonio.clone(doc)
    for i, op in enumerate(ops):
        fn = table.get(op.get("op", ""))
        if fn is None:
            raise PatchError(f"{target} 不支援的操作：{op.get('op')}")
        trial = jsonio.clone(out) if op.get("optional") else out
        try:
            fn(trial, op)
        except KeyError as e:
            raise PatchError(f"第 {i + 1} 個操作缺少欄位：{e}") from e
        except PatchError as e:
            if not op.get("optional"):
                raise
            if skipped is not None:
                skipped.append(f"第 {i + 1} 個操作略過（optional）：{e}")
            continue
        out = trial
    return out
