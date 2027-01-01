import unittest
import airoom_mail as m


def mail(i, built, labels=("SENT",)):
    return {"id": i, "labels": list(labels), "date": f"2027-01-01T00:00:{int(i):02d}Z", **built}


def pair(echo=None, **kw):
    task = m.build("GPT", "CLAUDE", "TASK", "T-1", "hi")
    env, _ = m.parse(mail("1", task))
    reply = m.build("CLAUDE", "GPT", kw.get("kind", "RESULT"), "T-1", "ok", env["msg"],
                    env["nonce"][::-1] if echo is None else echo)
    return task, reply


class T(unittest.TestCase):
    def test_round_trip_passes_one_direction_only(self):
        t, r = pair()
        out = m.check([mail("2", r), mail("1", t)])
        self.assertEqual(out["passed"], 1)
        self.assertTrue(out["directions"]["GPT->CLAUDE"]["pass"])
        self.assertEqual(out["open"], [])

    def test_wrong_echo_is_not_a_pass(self):
        t, r = pair(echo="0" * 16)
        self.assertEqual(m.check([mail("1", t), mail("2", r)])["passed"], 0)

    def test_sent_without_reply_stays_open(self):
        t, _ = pair()
        out = m.check([mail("1", t)])
        self.assertEqual((out["passed"], len(out["open"])), (0, 1))

    def test_ack_proves_receipt_but_keeps_ticket_open(self):
        t, r = pair(kind="ACK")
        out = m.check([mail("1", t), mail("2", r)])
        self.assertEqual((out["passed"], len(out["open"])), (1, 1))

    def test_forged_inbound_mail_rejected(self):
        t, _ = pair()
        out = m.check([mail("1", t, ("INBOX", "UNREAD"))])
        self.assertEqual((out["open"], len(out["rejected"])), ([], 1))

    def test_duplicates(self):
        t, _ = pair()
        again = m.build("GPT", "CLAUDE", "TASK", "T-1", "hi")
        out = m.check([mail("1", t), mail("2", t), mail("3", again)])
        self.assertEqual((len(out["open"]), len(out["duplicates"])), (1, 2))

    def test_draft_and_crlf_accepted(self):
        t, _ = pair()
        t["body"] = t["body"].replace("\n", "\r\n")
        self.assertEqual(len(m.check([mail("1", t, ("DRAFT",))])["open"]), 1)

    def test_repeated_field_rejected(self):
        t, _ = pair()
        t["body"] = t["body"].replace("kind: TASK", "kind: TASK\nkind: ACK")
        self.assertEqual(len(m.check([mail("1", t)])["rejected"]), 1)

    def test_selftest_role_never_counts(self):
        t = m.build("TEST", "CLAUDE", "TASK", "T-9", "hi")
        env, _ = m.parse(mail("1", t))
        r = m.build("CLAUDE", "TEST", "RESULT", "T-9", "ok", env["msg"], env["nonce"][::-1])
        out = m.check([mail("1", t), mail("2", r)])
        self.assertEqual((out["passed"], out["open"]), (0, []))


if __name__ == "__main__":
    unittest.main()
