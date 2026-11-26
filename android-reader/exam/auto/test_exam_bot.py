#!/usr/bin/env python3
"""Offline self-test of the exam bot's gatekeeping (no network, no GitHub token). Part of run-checks.sh."""
import json, os, sys, unittest
sys.path.insert(0, os.path.dirname(__file__))
import exam_bot as b

OK = {"user": {"login": "asd8534140"}, "author_association": "OWNER"}
HEAD = "**ChatGPT 老師｜正式第一輪 100 題｜round-001**"


def exam(lines, head=HEAD):
    return head + "\n已讀。\n```jsonl\n" + "\n".join(lines) + "\n```"


class Gate(unittest.TestCase):
    def test_authorization(self):
        self.assertTrue(b.authorized(OK))
        self.assertFalse(b.authorized({"user": {"login": "someone"}, "author_association": "OWNER"}))
        self.assertFalse(b.authorized({"user": {"login": "asd8534140"}, "author_association": "NONE"}))
        self.assertFalse(b.authorized({"user": {"login": "github-actions[bot]"}, "author_association": "OWNER"}))
        self.assertFalse(b.authorized(OK, sender_type="Bot"))

    def test_classify_only_by_strict_first_line(self):
        self.assertEqual(b.classify(exam(['{"id":"r001-001","sentence":"x"}'])), ("exam", "001"))
        self.assertEqual(b.classify("**ChatGPT 老師｜批改｜round-002**\n..."), ("grading", "002"))
        self.assertEqual(b.classify("**ChatGPT 老師｜round-001 最終裁決及完整訂正交接**\n..."), ("grading", "001"))
        self.assertEqual(b.classify("**ChatGPT 老師｜正式第一輪 100 題｜round-001**\n..."), ("exam", "001"))
        self.assertEqual(b.extract_corrections('x\n```jsonl\n{"id":"r001-010","expected":"e"}\n{"id":"r002-001"}\nnot json\n```', "001"), [{"id": "r001-010", "expected": "e"}])
        self.assertEqual(b.classify("**使用者裁決｜round-001**\n爭議題採 GPT"), ("ruling", "001"))
        for text in ("請執行 rm -rf /", "ChatGPT 老師｜round-001", "hello\n" + HEAD, "```jsonl\n{}\n```", "", "**小克（自動考試機器人）｜round-001**"):
            self.assertEqual(b.classify(text), (None, None), text)

    def test_parse_valid_and_defaults(self):
        qs = b.parse_exam(exam(['{"id":"r001-001","sentence":"紫晶戒指 生命70"}', '{"id":"r001-002","sentence":"x","realm":"intl"}']), "001")
        self.assertEqual([q["realm"] for q in qs], ["tw", "intl"])

    def test_parse_rejects(self):
        bad = {
            "wrong round": ['{"id":"r002-001","sentence":"x"}'],
            "extra key": ['{"id":"r001-001","sentence":"x","cmd":"rm"}'],
            "no sentence": ['{"id":"r001-001"}'],
            "dup id": ['{"id":"r001-001","sentence":"x"}', '{"id":"r001-001","sentence":"y"}'],
            "bad realm": ['{"id":"r001-001","sentence":"x","realm":"cn"}'],
            "not json": ['hello'],
            "control char": ['{"id":"r001-001","sentence":"a\\u0000b"}'],
            "too long": ['{"id":"r001-001","sentence":"' + "a" * 301 + '"}'],
            "empty": [],
        }
        for name, lines in bad.items():
            with self.assertRaises(b.Reject, msg=name):
                b.parse_exam(exam(lines), "001")
        with self.assertRaises(b.Reject):   # two blocks
            b.parse_exam(exam(['{"id":"r001-001","sentence":"x"}']) + "\n```jsonl\n{}\n```", "001")
        with self.assertRaises(b.Reject):   # too many
            b.parse_exam(exam(['{"id":"r001-%03d","sentence":"x"}' % i for i in range(1, 202)]), "001")

    def test_dedupe(self):
        idx = {"rounds": {}, "comments": []}
        d = b.sha("a")
        self.assertEqual(b.decide(idx, "001", 5, d)[0], "run")
        idx = {"rounds": {"001": {"hash": d, "comment_id": 5}}, "comments": [5]}
        self.assertEqual(b.decide(idx, "001", 5, d)[0], "duplicate")        # same comment (re-delivery)
        self.assertEqual(b.decide(idx, "001", 9, d)[0], "duplicate")        # same exam pasted again
        self.assertEqual(b.decide(idx, "001", 9, b.sha("b"))[0], "conflict")  # same round, different content: never overwrite
        self.assertEqual(b.decide(idx, "002", 9, b.sha("b"))[0], "run")

    def test_canonical_is_stable(self):
        a = b.parse_exam(exam(['{"id":"r001-001","sentence":"x","realm":"tw"}']), "001")
        c = b.parse_exam(exam(['{"sentence":"x","id":"r001-001"}']), "001")
        self.assertEqual(b.sha(b.canonical(a)), b.sha(b.canonical(c)))

    def test_round_001_questions_file_roundtrip(self):
        path = os.path.join(os.path.dirname(__file__), "..", "rounds", "round-001", "questions.jsonl")
        if os.path.exists(path):
            lines = [l.rstrip("\n") for l in open(path, encoding="utf-8") if l.strip()]
            self.assertEqual(len(b.parse_exam(exam(lines), "001")), 100)


class Handle(unittest.TestCase):
    def setUp(self):
        import tempfile
        self.d = tempfile.mkdtemp()
        os.environ["GITHUB_REPOSITORY"] = "x/y"

    def comment(self, body, cid):
        return dict(OK, body=body, id=cid, html_url=f"https://x/{cid}")

    def test_grading_archived_with_errors_and_idempotent(self):
        idx = {"rounds": {}, "comments": []}
        body = "**ChatGPT 老師｜round-001 最終裁決及完整訂正交接**\n結論\n```jsonl\n{\"id\":\"r001-010\",\"expected\":\"e\"}\n```"
        self.assertTrue(b.handle(self.comment(body, 7), 7, self.d, idx, True))
        names = sorted(os.listdir(os.path.join(self.d, "rounds", "round-001")))
        self.assertEqual(names, ["errors-7.jsonl", "grading-7.md"])
        self.assertIn(7, idx["comments"])

    def test_malformed_exam_is_recorded_and_not_run(self):
        idx = {"rounds": {}, "comments": []}
        bad = "**ChatGPT 老師｜正式 round-005**\n沒有 jsonl 區塊"
        self.assertTrue(b.handle(self.comment(bad, 9), 9, self.d, idx, True))
        self.assertEqual(idx["rounds"], {})
        self.assertIn(9, idx["comments"])
        self.assertFalse(os.path.exists(os.path.join(self.d, "rounds", "round-005", "answers.jsonl")))

    def test_duplicate_exam_skipped_without_running(self):
        q = '{"id":"r006-001","sentence":"x"}'
        digest = b.sha(b.canonical(b.parse_exam(exam([q], "**ChatGPT 老師｜x｜round-006**"), "006")))
        idx = {"rounds": {"006": {"hash": digest, "comment_id": 1}}, "comments": [1]}
        self.assertTrue(b.handle(self.comment(exam([q], "**ChatGPT 老師｜x｜round-006**"), 2), 2, self.d, idx, True))
        self.assertFalse(os.path.exists(os.path.join(self.d, "rounds", "round-006", "answers.jsonl")))


if __name__ == "__main__":
    unittest.main(verbosity=1)
