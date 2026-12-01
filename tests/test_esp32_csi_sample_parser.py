import sys
import tempfile
import unittest
from pathlib import Path

PROJECT_ROOT = Path(__file__).resolve().parents[1]
sys.path.insert(0, str(PROJECT_ROOT / "analysis" / "scripts"))

from parse_esp32_csi_sample import parse_esp32_csv


class Esp32CsiCsvParserTests(unittest.TestCase):
    def test_splits_metadata_and_unquoted_csi_tail_and_retains_zero(self):
        contents = (
            "timestamp,sample,rssi,length,csi_data\n"
            "2026-11-18T22:08:19.978286,1,-62,4,0,-2,3,4\n"
            "2026-11-18T22:08:20.011659,2,-62,3,5,not-an-integer\n"
        )
        with tempfile.TemporaryDirectory() as directory:
            path = Path(directory) / "sample.csv"
            path.write_text(contents, encoding="utf-8", newline="")

            metadata, csi, quality, expected_count = parse_esp32_csv(path)

        self.assertEqual(expected_count, 4)
        self.assertEqual(len(metadata), 2)
        self.assertEqual(metadata.loc[0, "timestamp"], "2026-11-18T22:08:19.978286")
        self.assertEqual(int(metadata.loc[0, "sample"]), 1)
        self.assertEqual([int(csi.loc[0, f"csi_{i}"]) for i in range(4)], [0, -2, 3, 4])
        self.assertEqual(len(csi), 2)
        self.assertTrue(bool(quality.loc[0, "parse_valid"]))
        self.assertFalse(bool(quality.loc[1, "parse_valid"]))
        self.assertIn("csi_count_length_mismatch", quality.loc[1, "parse_issue_codes"])
        self.assertIn("non_integer_csi_value", quality.loc[1, "parse_issue_codes"])


if __name__ == "__main__":
    unittest.main()
