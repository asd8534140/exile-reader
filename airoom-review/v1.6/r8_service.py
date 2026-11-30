"""Keep the v1.5.3 planner and add read-only lookup against its locked r8 catalog."""
from concurrent.futures import ThreadPoolExecutor
from hmac import compare_digest
from http.server import ThreadingHTTPServer
import json
import os
from pathlib import Path
import sys
import unicodedata

sys.path.insert(0, str(Path(__file__).resolve().parents[1] / "v1.5.3" / "r8"))
from service import CLAUDE_TERMS, ENGINE, GPT_TERMS, HANDOFF, Handler, get_planner, verify_db  # noqa: E402

KINDS = {
    "equipment": {"SLOT", "BASE", "UNIQUE"},
    "stat": {"STAT"},
    "knowledge": {"SLOT", "BASE", "UNIQUE", "STAT", "CURRENCY"},
    "any": {"SLOT", "BASE", "UNIQUE", "STAT", "CURRENCY"},
}


def normalized(text):
    return unicodedata.normalize("NFKC", text).strip().casefold()


def verified_equipment_aliases(index, query, realm):
    terms = [(row["term"], row["en"], row["tw"], None, "confirmed_handoff") for row in HANDOFF["confirmedAliases"]]
    terms.extend((alias, en, tw, kind, "verified_brainpack") for kind, alias, en, tw, _ in [*CLAUDE_TERMS, *GPT_TERMS]
                 if kind in ("base", "unique"))
    pairs = {tuple(pair) for pair in HANDOFF["pairs"]}
    for alias, en, tw, kind, provenance in terms:
        if normalized(alias) != query and normalized(en) != query and normalized(tw) != query:
            continue
        row_en = HANDOFF["identities"]["en"].get(en)
        row_tw = HANDOFF["identities"]["tw"].get(tw)
        if not row_en or not row_tw or row_en[0] != row_tw[0] or (kind and (kind != row_en[0] or (en, tw) not in pairs)):
            continue
        label, (item_kind, base) = (tw, row_tw) if realm == "tw" else (en, row_en)
        entry = index.entities.get(f"{item_kind}:{label}:{base}")
        if entry:
            yield entry, alias, provenance


def lookup(data):
    if not isinstance(data, dict) or set(data) != {"query", "realm", "kind"}:
        raise ValueError("Expected a lookup query, realm and kind")
    query, realm, kind = data["query"], data["realm"], data["kind"]
    if not isinstance(query, str) or not 2 <= len(query.strip()) <= 80:
        raise ValueError("Invalid lookup query")
    if realm not in ("tw", "en") or not isinstance(kind, str) or kind not in KINDS:
        raise ValueError("Invalid lookup realm or kind")
    query = normalized(query)
    index = get_planner(realm, enhanced=True).index
    direct = index.entities.get(query)
    expected = "STAT" if kind == "stat" else "SLOT" if kind == "equipment" else None
    recalled = [] if direct else index.recall(query, expected_type=expected, limit=30)
    items = {}
    candidates = [(direct, query, "official_snapshot")] if direct else []
    if kind != "stat":
        candidates.extend(verified_equipment_aliases(index, query, realm))
    candidates.extend((hit["entity"], hit["evidence"]["matched_name"], None) for hit in recalled)
    for entity, matched, supplied_source in candidates:
        if entity["type"] not in KINDS[kind] or entity["id"] in items:
            continue
        official = next((row["text"] for row in entity["names"] if row["source"] == "official_snapshot"), None)
        provenance = supplied_source or next((row["source"] for row in entity["names"] if row["text"] == matched), None)
        if kind == "knowledge" and provenance == "official_snapshot" and entity is not direct:
            continue
        items[entity["id"]] = {
            "id": entity["id"], "kind": entity["type"], "label": (official or matched)[:160],
            "matched": matched[:100], "source": (provenance or "official_snapshot")[:100],
            "recallOnly": True,
        }
        if len(items) == 4:
            break
    return {"engine": ENGINE, "rows": list(items.values())}


class ResearchHandler(Handler):
    def do_POST(self):
        if self.path != "/lookup":
            return super().do_POST()
        token = os.environ.get("AIROOM_R8_TOKEN", "")
        remote = self.client_address[0] not in ("127.0.0.1", "::1")
        if (remote or token) and (not token or not compare_digest(self.headers.get("Authorization", ""), "Bearer " + token)):
            return self.send_error(401)
        try:
            length = int(self.headers.get("Content-Length", "0"))
            if not 1 <= length <= 2048:
                return self.send_error(413)
            data = json.loads(self.rfile.read(length))
            result = self.server.pool.submit(lookup, data).result(timeout=8)
            payload = json.dumps(result, ensure_ascii=False, allow_nan=False).encode()
        except (ValueError, TypeError):
            return self.send_error(400)
        except (TimeoutError, OSError):
            return self.send_error(503)
        self.send_response(200)
        self.send_header("Content-Type", "application/json")
        self.send_header("Content-Length", str(len(payload)))
        self.end_headers()
        self.wfile.write(payload)


def main():
    verify_db()
    host = os.environ.get("AIROOM_R8_HOST", "127.0.0.1")
    if host not in ("127.0.0.1", "::1") and not os.environ.get("AIROOM_R8_TOKEN"):
        raise SystemExit("A bearer token is required for non-loopback binding")
    with ThreadPoolExecutor(max_workers=2) as pool:
        with ThreadingHTTPServer((host, int(os.environ.get("PORT", "8766"))), ResearchHandler) as server:
            server.pool = pool
            server.serve_forever()


if __name__ == "__main__":
    main()
