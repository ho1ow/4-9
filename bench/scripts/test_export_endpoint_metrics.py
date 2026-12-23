import json
import tempfile
import unittest
from pathlib import Path

from export_endpoint_metrics import collect_rows, latency


class ExportTests(unittest.TestCase):
    def test_preserves_run_and_missing_statistics(self):
        with tempfile.TemporaryDirectory() as directory:
            folder = Path(directory)
            (folder / "phase2_read_600_r1.json").write_text(json.dumps({"metrics": {
                "http_reqs": {"count": 100}, "list_rt": {"avg": 2.5, "p(95)": 5},
            }}), encoding="utf-8")
            rows = list(collect_rows(folder, 2))
            self.assertEqual(len(rows), 1)
            self.assertEqual(rows[0]["scenario"], "phase2_read_600_r1")
            self.assertEqual(rows[0]["p95_ms"], 5)
            self.assertEqual(rows[0]["p99_ms"], "")
            self.assertEqual(list(collect_rows(folder, 1)), [])

    def test_rejects_invalid_latency(self):
        for value in (-1, float("nan"), True, "12"):
            with self.assertRaises(ValueError):
                latency({"avg": value}, "avg")

    def test_rejects_incomplete_export(self):
        with tempfile.TemporaryDirectory() as directory:
            folder = Path(directory)
            (folder / "phase1_read_r1.json").write_text('{"metrics": {}}', encoding="utf-8")
            with self.assertRaisesRegex(ValueError, "Missing http_reqs"):
                list(collect_rows(folder, 1))


if __name__ == "__main__":
    unittest.main()
