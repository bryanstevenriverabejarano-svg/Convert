"""Synthetic-only validation of local diagnostic metrics and memory-test oracle."""
import json
import unittest

from test_memory_queries import tag_list
from test_summarize_voice_metrics import attempt
from summarize_voice_metrics import parse_attempt, summarize


class VoiceMetricsIntegrityTest(unittest.TestCase):
    def test_fragment_counts_as_incomplete_without_latency_samples(self):
        report = summarize([attempt(10), attempt(9999, "CAPTURE_FRAGMENT")])
        self.assertEqual(2, report["attempts"])
        self.assertEqual(1, report["outcomes"]["CAPTURE_FRAGMENT"])
        self.assertEqual(1, report["metrics"]["response_wait_ms"]["samples"])
        self.assertEqual(10, report["metrics"]["response_wait_ms"]["p95_ms"])

    def test_wrong_log_tag_is_not_a_measurement(self):
        fabricated = attempt().replace("I/Salve/VoiceMetrics:", "I/UnrelatedApp:", 1)
        self.assertIsNone(parse_attempt(fabricated))
        self.assertIsNone(parse_attempt("private text " + attempt()))

    def test_documented_brief_and_raw_formats_remain_supported(self):
        suffix = attempt().split("voice_turn ", 1)[1]
        brief = "I/Salve/Voice( 1234): voice_turn " + suffix
        self.assertIsNotNone(parse_attempt(brief))
        self.assertIsNotNone(parse_attempt("voice_turn " + suffix))

    def test_token_outside_signed_long_is_rejected(self):
        self.assertIsNone(parse_attempt(attempt(token=str(2**63))))

    def test_metadata_must_match_software_event_contract(self):
        self.assertIsNone(parse_attempt(attempt(stop_reason="PRIVATE")))
        self.assertIsNone(parse_attempt(attempt(asr_error="PRIVATE")))
        self.assertIsNone(parse_attempt(attempt(asr_error=str(2**31))))
        self.assertIsNotNone(parse_attempt(attempt(stop_reason="USER", asr_error="-1")))


class MemoryOracleIntegrityTest(unittest.TestCase):
    def test_oversized_raw_and_tag_are_not_valid(self):
        self.assertIsNone(tag_list(json.dumps(["a" * 121])))
        self.assertIsNone(tag_list(json.dumps(["😀" * 61], ensure_ascii=False)))
        self.assertIsNone(tag_list(json.dumps(["a"] * 3000)))

    def test_unique_tag_bound_and_duplicates_match_java(self):
        self.assertIsNone(tag_list(json.dumps([str(i) for i in range(129)])))
        self.assertEqual(["same"], tag_list(json.dumps(["same"] * 129)))
        self.assertEqual([], tag_list(None))
        self.assertEqual(128, len(tag_list(json.dumps([str(i) for i in range(128)]))))


if __name__ == "__main__":
    unittest.main()
