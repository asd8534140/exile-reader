"""Compare the pinned poe-market-zh recall functions on locked catalogue labels."""
import argparse
import json
from pathlib import Path
import subprocess
from time import perf_counter

from match import CompositeMatcher
from semantic_knowledge import KnowledgeIndex


PROBES = (
    ("tw", "移速", ["explicit.stat_2250533757"]),
    ("tw", "火抗", ["pseudo.pseudo_total_fire_resistance"]),
    ("tw", "最生", ["pseudo.pseudo_total_life"]),
    ("en", "mvspd", ["explicit.stat_2250533757"]),
    ("tw", "最大 命", ["pseudo.pseudo_total_life"]),
    ("en", "global physical damage", ["explicit.stat_1310194496"]),
    ("en", "incphys", []),
    ("tw", "不要火抗", []),
    ("tw", "物等至少79", []),
)
LIMIT = 5


NODE = r"""
const fs = require('node:fs');
const vm = require('node:vm');
const upstream = fs.readFileSync(process.argv[1], 'utf8');
const start = upstream.indexOf('  function tightMatch(');
const end = upstream.indexOf('  // 走訪 options', start);
if (start < 0 || end < 0) throw new Error('Unrecognised upstream functions');
const source = upstream.slice(start, end);
const definitions = [...upstream.matchAll(/^  const (?:W_TIGHT|W_LEN|LEN_SAT|CJK_RE) = .*;$/gm)]
  .map(match => match[0]).join('\n');
if (definitions.split('\n').length !== 4) throw new Error('Unrecognised upstream scoring');
const functions = vm.runInNewContext(definitions + '\n' + source + '\n({fuzzyScore, qualifies})', {}, {timeout: 250});
const {rows, cases, limit} = JSON.parse(fs.readFileSync(0, 'utf8'));
const result = cases.map(q => {
  const start = performance.now();
  const query = q.toLowerCase().replace(/\s+/g, '');
  const tokens = q.toLowerCase().split(/\s+/).filter(Boolean);
  const scores = rows.flatMap(([id, labels]) => {
    const scored = labels.map(label => {
      const name = label.toLowerCase();
      const tokenAnd = tokens.length > 1 && tokens.every(token => name.includes(token));
      const fuzzy = functions.qualifies(q) ? functions.fuzzyScore(name, query) : null;
      return [tokenAnd ? 1 : 0, fuzzy, name];
    }).filter(([tokenAnd, fuzzy]) => tokenAnd || fuzzy !== null);
    if (!scored.length) return [];
    scored.sort((a, b) => b[0] - a[0] || (b[1] ?? -Infinity) - (a[1] ?? -Infinity));
    return [[id, ...scored[0]]];
  });
  scores.sort((a, b) => b[1] - a[1] || (b[2] ?? -Infinity) - (a[2] ?? -Infinity)
    || a[0].localeCompare(b[0], 'en'));
  return {ms: performance.now() - start, matched: scores.length, candidates: scores.slice(0, limit)};
});
console.log(JSON.stringify(result));
"""


def probe(db, script):
    evidence = []
    for realm in ("tw", "en"):
        matcher = CompositeMatcher(db, realm)
        try:
            index = KnowledgeIndex(matcher)
            cases = [(text, ids) for lang, text, ids in PROBES if lang == realm]
            stat_names = [(key, [n["text"] for n in item["names"]]) for key, item in index.entities.items()
                          if item["type"] == "STAT"]
            payload = {"rows": stat_names, "cases": [q for q, _ in cases], "limit": LIMIT}
            run = subprocess.run(["node", "-e", NODE, str(script)], input=json.dumps(payload),
                                 text=True, check=True, capture_output=True)
            alternatives = json.loads(run.stdout)
            for (text, expected), upstream in zip(cases, alternatives, strict=True):
                start = perf_counter()
                baseline = index.recall(text, "STAT", LIMIT)
                baseline_ms = (perf_counter() - start) * 1000
                base_ids = [candidate["entity"]["id"] for candidate in baseline]
                up_ids = [row[0] for row in upstream["candidates"]]
                evidence.append({"realm": realm, "raw": text, "expected_any": expected,
                                 "ngram": {"ms": baseline_ms, "ids": base_ids,
                                           "hit": bool(set(expected) & set(base_ids))},
                                 "upstream": upstream | {"hit": bool(set(expected) & set(up_ids))}})
        finally:
            matcher.affixes.db.close()
    return {"limit": LIMIT, "label": "workflow probes, not a blind test",
            "positive": sum(bool(row["expected_any"]) for row in evidence),
            "ngram_hits": sum(row["ngram"]["hit"] for row in evidence),
            "upstream_hits": sum(row["upstream"]["hit"] for row in evidence),
            "cases": evidence}


if __name__ == "__main__":
    cli = argparse.ArgumentParser(description=__doc__)
    cli.add_argument("database", type=Path)
    cli.add_argument("upstream_stat_search", type=Path)
    args = cli.parse_args()
    print(json.dumps(probe(args.database, args.upstream_stat_search), ensure_ascii=False, indent=2))
