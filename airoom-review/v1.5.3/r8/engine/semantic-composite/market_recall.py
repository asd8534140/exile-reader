"""Candidate-only port of poe-market-zh page/stat-search.js (MIT)."""
from collections import defaultdict
from heapq import nsmallest
import re


CJK = re.compile(r"[\u3400-\u4dbf\u4e00-\u9fff\uf900-\ufaff]")


def tight_match(text, query):
    """Port upstream's forward match followed by backward tightening."""
    if not query:
        return -1
    end = -1
    for char in query:
        end = text.find(char, end + 1)
        if end < 0:
            return -1
    start = end + 1
    for char in reversed(query):
        start = text.rfind(char, 0, start)
    return end - start + 1


def fuzzy_score(text, query):
    span = tight_match(text, query)
    if span < 0:
        return None
    return 100 * len(query) / span - 100 * min(1, (len(text) - len(query)) / 25)


class MarketStatRecall:
    def __init__(self, entities):
        self.labels = {}
        self.postings = defaultdict(set)
        for stat_id, entity in entities.items():
            if entity["type"] != "STAT":
                continue
            labels = [(row["text"].lower(), row["text"]) for row in entity["names"]]
            self.labels[stat_id] = labels
            for label, _ in labels:
                for char in set(label):
                    self.postings[char].add(stat_id)

    def search(self, text, limit):
        tokens = text.lower().split()
        query = "".join(tokens)
        if (not query or len(query) > 36 or len(tokens) > 4
                or (len(tokens) < 2 and len(query) < 3 and len(CJK.findall(query)) < 2)):
            return []
        postings = sorted((self.postings[char] for char in set(query)), key=len)
        stat_ids = postings[0].intersection(*postings[1:])

        def ranked():
            for stat_id in stat_ids:
                scores = []
                for label, raw in self.labels[stat_id]:
                    all_tokens = len(tokens) > 1 and all(token in label for token in tokens)
                    score = fuzzy_score(label, query)
                    if all_tokens or score is not None:
                        scores.append((all_tokens, score if score is not None else -100, raw))
                if scores:
                    exact_tokens, score, raw = max(scores)
                    yield stat_id, exact_tokens, score, raw

        return nsmallest(limit, ranked(), key=lambda row: (-row[1], -row[2], row[0]))
