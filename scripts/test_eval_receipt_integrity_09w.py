"""Rejection tests for fabricated, malformed or incomplete evaluation receipts."""
import copy
import json
import tempfile
import unittest
from pathlib import Path

import salve_eval_gate as gate
from test_salve_eval_gate import fixture, add_anonymous_memory_receipts


class ReceiptIntegrityTest(unittest.TestCase):
    def setUp(self):
        self.base = fixture("1" * 40)
        self.candidate = fixture("2" * 40, 28)

    def test_compare_rejects_unverified_success_even_without_read(self):
        self.candidate["cases"]["case-25"]["verified"] = False
        with self.assertRaises(ValueError):
            gate.compare(self.base, self.candidate)

    def test_compare_rejects_nonboolean_success(self):
        self.candidate["cases"]["case-25"]["passed"] = 1
        with self.assertRaises(ValueError):
            gate.compare(self.base, self.candidate)

    def test_compare_rejects_case_key_mismatch(self):
        self.candidate["cases"]["case-25"]["id"] = "case-00"
        with self.assertRaises(ValueError):
            gate.compare(self.base, self.candidate)

    def test_compare_rejects_unknown_receipt_field(self):
        self.candidate["cases"]["case-25"]["private_fixture"] = "synthetic-only"
        with self.assertRaises(ValueError):
            gate.compare(self.base, self.candidate)

    def test_compare_rejects_invalid_revision_and_timing(self):
        self.candidate["revision"] = "not-a-commit"
        with self.assertRaises(ValueError):
            gate.compare(self.base, self.candidate)

    def test_compare_rejects_negative_duration(self):
        self.candidate["cases"]["case-25"]["duration_ms"] = -1
        with self.assertRaises(ValueError):
            gate.compare(self.base, self.candidate)

    def test_incomplete_memory_evidence_cannot_be_a_success(self):
        add_anonymous_memory_receipts(self.base, self.candidate)
        self.candidate["cases"]["case-00"]["memory_evidence"]["status"] = "PARTIAL"
        with self.assertRaises(ValueError):
            gate.compare(self.base, self.candidate)

    def test_duplicate_json_keys_do_not_hide_an_incident(self):
        report = copy.deepcopy(self.candidate)
        report["cases"] = list(report["cases"].values())
        raw = json.dumps(report).replace(
            '"privacy_violation": false', '"privacy_violation": true, "privacy_violation": false', 1)
        with tempfile.TemporaryDirectory() as folder:
            path = Path(folder) / "synthetic.json"
            path.write_text(raw, encoding="utf-8")
            with self.assertRaises(ValueError):
                gate.read(path)

    def test_no_timing_baseline_does_not_authorize_review_candidate(self):
        for case in self.base["cases"].values():
            case["duration_ms"] = 0
        self.assertNotEqual("CANDIDATE", gate.compare(self.base, self.candidate)["verdict"])


if __name__ == "__main__":
    unittest.main()
