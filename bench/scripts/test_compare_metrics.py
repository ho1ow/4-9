"""Offline tests for the k6 comparison formatter."""

import tempfile
import unittest
from pathlib import Path

from compare_metrics import load_runs, median_metric, reduction_percent, render


class ComparisonTests(unittest.TestCase):
    def test_reduction_handles_regression_and_missing_baseline(self):
        self.assertEqual(reduction_percent(100, 25), "75.00%")
        self.assertEqual(reduction_percent(100, 125), "-25.00%")
        self.assertEqual(reduction_percent(0, 1), "N/A")
        self.assertEqual(reduction_percent(None, 1), "N/A")

    def test_median_ignores_missing_values(self):
        runs = [{"http_reqs": {"rate": 10}}, {}, {"http_reqs": {"rate": 30}}]
        self.assertEqual(median_metric(runs, "http_reqs", "rate"), 20)
        self.assertIsNone(median_metric(runs, "missing", "avg"))

    def test_report_preserves_missing_phase_and_endpoint(self):
        report = render([{"read": [{"list_rt": {"avg": 2}}]}, {}])
        self.assertIn("| read | P2 | 0 | N/A", report)
        self.assertIn("| read | Auction list | P1 | 2.00 | N/A", report)
        self.assertIn("| read | Auction list | P2 | N/A", report)

    def test_rejects_incomplete_exports(self):
        with tempfile.TemporaryDirectory() as directory:
            path = Path(directory)
            (path / "phase1_read_r1.json").write_text('{"metrics": {}}', encoding="utf-8")
            with self.assertRaisesRegex(ValueError, "Missing http_reqs"):
                load_runs(path, "phase1")


if __name__ == "__main__":
    unittest.main()
