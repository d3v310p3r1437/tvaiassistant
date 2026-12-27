import csv
import json
import os
import tempfile
import unittest

import stt_eval


class MetricsTest(unittest.TestCase):
    def test_normalize(self):
        self.assertEqual(stt_eval.normalize("  Дууг 30 болго!  "), "дууг 30 болго")
        self.assertEqual(stt_eval.normalize("Өнөө орой, MNB-ээр юу гарах вэ?"), "өнөө орой mnb ээр юу гарах вэ")

    def test_wer(self):
        self.assertEqual(stt_eval.wer_counts("дууг 30 болго", "дууг 30 болго"), (0, 3))
        self.assertEqual(stt_eval.wer_counts("дууг 30 болго", "дууг 13 болго"), (1, 3))
        self.assertEqual(stt_eval.wer_counts("YouTube нээ", ""), (2, 2))
        self.assertEqual(stt_eval.wer_counts("нээ", "youtube нээ"), (1, 1))

    def test_cer(self):
        self.assertEqual(stt_eval.cer_counts("нээ", "нэ"), (1, 3))

    def test_summary_is_corpus_level(self):
        rows = [
            {"reference": "a b c d", "hypothesis": "a b c d", "latency_ms": 400},
            {"reference": "a b", "hypothesis": "a x", "latency_ms": 1200},
            {"reference": "c", "hypothesis": "", "latency_ms": None, "error": "timeout"},
        ]
        s = stt_eval.summarize(rows)
        self.assertEqual(s["files"], 3)
        self.assertEqual(s["failed"], 1)
        self.assertAlmostEqual(s["wer"], 1 / 6, places=4)
        self.assertEqual(s["latency_mean_ms"], 800)
        self.assertEqual(s["latency_p50_ms"], 800)

    def test_file_backend_end_to_end(self):
        with tempfile.TemporaryDirectory() as d:
            with open(os.path.join(d, "manifest.csv"), "w", newline="", encoding="utf-8") as f:
                w = csv.writer(f)
                w.writerow(["audio", "reference"])
                w.writerow(["a.wav", "дууг хаа"])
                w.writerow(["b.wav", "YouTube нээ"])
            with open(os.path.join(d, "hyp.csv"), "w", newline="", encoding="utf-8") as f:
                w = csv.writer(f)
                w.writerow(["audio", "hypothesis", "latency_ms"])
                w.writerow(["a.wav", "дууг хаа", "350"])
                w.writerow(["b.wav", "ютуб нээ", "500"])
            out = os.path.join(d, "out")
            stt_eval.main(["--manifest", os.path.join(d, "manifest.csv"), "--backend", "file",
                           "--hypotheses", os.path.join(d, "hyp.csv"), "--out", out])
            with open(os.path.join(out, "file.summary.json"), encoding="utf-8") as f:
                s = json.load(f)
            self.assertEqual(s["wer"], 0.25)
            self.assertEqual(s["latency_mean_ms"], 425)


if __name__ == "__main__":
    unittest.main()
