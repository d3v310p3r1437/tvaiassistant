#!/usr/bin/env python3
"""Compare Mongolian speech recognition on the same recordings: word error rate (WER),
character error rate (CER) and response time.

Runs on your own computer, not in the TV app. Standard library only (Python 3.9+).

    python3 stt_eval.py --manifest data/manifest.csv --backend gemini --out results/
    python3 stt_eval.py --manifest data/manifest.csv --backend chimege --out results/
    python3 stt_eval.py --manifest data/manifest.csv --backend file --hypotheses other.csv --out results/

manifest.csv columns: audio (path to a 16 kHz mono WAV, relative to the manifest), reference
(what was really said). Only use recordings of people who agreed to it.
"""
import argparse
import base64
import csv
import json
import os
import re
import statistics
import sys
import time
import unicodedata
import urllib.request

# ---------------------------------------------------------------- metrics


def normalize(text: str) -> str:
    """Lower-case, drop punctuation, fold whitespace. Keeps Cyrillic (incl. ө, ү) and digits."""
    text = unicodedata.normalize("NFC", text or "").lower()
    text = text.replace("ё", "е")
    text = re.sub(r"[^\w\s]", " ", text, flags=re.UNICODE)
    text = text.replace("_", " ")
    return " ".join(text.split())


def edit_distance(ref, hyp) -> int:
    """Levenshtein distance between two sequences (words or characters)."""
    prev = list(range(len(hyp) + 1))
    for i, r in enumerate(ref, 1):
        cur = [i]
        for j, h in enumerate(hyp, 1):
            cur.append(min(prev[j] + 1, cur[j - 1] + 1, prev[j - 1] + (r != h)))
        prev = cur
    return prev[-1]


def wer_counts(reference: str, hypothesis: str):
    ref = normalize(reference).split()
    hyp = normalize(hypothesis).split()
    return edit_distance(ref, hyp), len(ref)


def cer_counts(reference: str, hypothesis: str):
    ref = list(normalize(reference).replace(" ", ""))
    hyp = list(normalize(hypothesis).replace(" ", ""))
    return edit_distance(ref, hyp), len(ref)


def rate(errors: int, total: int) -> float:
    if total == 0:
        return 0.0 if errors == 0 else 1.0
    return errors / total


def percentile(values, p):
    if not values:
        return None
    ordered = sorted(values)
    k = (len(ordered) - 1) * p
    lo, hi = int(k), min(int(k) + 1, len(ordered) - 1)
    return ordered[lo] + (ordered[hi] - ordered[lo]) * (k - lo)


def summarize(rows):
    """rows: dicts with reference, hypothesis, latency_ms (or None). Corpus-level rates."""
    w_err = w_tot = c_err = c_tot = 0
    latencies = []
    failed = 0
    for row in rows:
        if row.get("error"):
            failed += 1
            continue
        e, n = wer_counts(row["reference"], row["hypothesis"])
        w_err, w_tot = w_err + e, w_tot + n
        e, n = cer_counts(row["reference"], row["hypothesis"])
        c_err, c_tot = c_err + e, c_tot + n
        if row.get("latency_ms") is not None:
            latencies.append(float(row["latency_ms"]))
    return {
        "files": len(rows),
        "failed": failed,
        "wer": round(rate(w_err, w_tot), 4),
        "cer": round(rate(c_err, c_tot), 4),
        "latency_mean_ms": round(statistics.mean(latencies)) if latencies else None,
        "latency_p50_ms": round(percentile(latencies, 0.5)) if latencies else None,
        "latency_p90_ms": round(percentile(latencies, 0.9)) if latencies else None,
    }


# ---------------------------------------------------------------- backends


def post(url, headers, body: bytes, timeout=60):
    req = urllib.request.Request(url, data=body, headers=headers, method="POST")
    with urllib.request.urlopen(req, timeout=timeout) as resp:
        return resp.read()


def gemini_transcribe(wav: bytes, model: str) -> str:
    """Gemini Developer API. The key is sent in a header, never in the URL."""
    key = os.environ.get("GEMINI_API_KEY")
    if not key:
        raise SystemExit("Set GEMINI_API_KEY (your own key, used only on this computer).")
    url = f"https://generativelanguage.googleapis.com/v1beta/models/{model}:generateContent"
    body = {
        "contents": [{
            "role": "user",
            "parts": [
                {"inline_data": {"mime_type": "audio/wav", "data": base64.b64encode(wav).decode()}},
                {"text": "Энэ бичлэгийн монгол яриаг үг үсгээр нь бич. Зөвхөн хэлсэн үгийг буцаа, тайлбар бүү нэм."},
            ],
        }]
    }
    raw = post(url, {"Content-Type": "application/json", "x-goog-api-key": key}, json.dumps(body).encode())
    data = json.loads(raw)
    parts = data.get("candidates", [{}])[0].get("content", {}).get("parts", [])
    return " ".join(p.get("text", "") for p in parts if not p.get("thought")).strip()


def chimege_transcribe(wav: bytes) -> str:
    """Chimege STT. Endpoint, header name and token come from Chimege's own API manual
    (docs.api.chimege.com); nothing is assumed here."""
    url = os.environ.get("CHIMEGE_STT_URL")
    header = os.environ.get("CHIMEGE_TOKEN_HEADER")
    token = os.environ.get("CHIMEGE_TOKEN")
    if not (url and header and token):
        raise SystemExit("Set CHIMEGE_STT_URL, CHIMEGE_TOKEN_HEADER and CHIMEGE_TOKEN from Chimege's API manual.")
    raw = post(url, {"Content-Type": "application/octet-stream", header: token}, wav)
    text = raw.decode("utf-8", errors="replace").strip()
    # Some APIs answer with JSON; take the first text-like field if so.
    try:
        data = json.loads(text)
        if isinstance(data, dict):
            for k in ("text", "transcript", "result"):
                if isinstance(data.get(k), str):
                    return data[k]
    except ValueError:
        pass
    return text


def load_manifest(path):
    base = os.path.dirname(os.path.abspath(path))
    with open(path, newline="", encoding="utf-8") as f:
        rows = list(csv.DictReader(f))
    for row in rows:
        if "audio" not in row or "reference" not in row:
            raise SystemExit("manifest.csv needs the columns: audio, reference")
        row["path"] = os.path.join(base, row["audio"])
    return rows


def load_hypotheses(path):
    with open(path, newline="", encoding="utf-8") as f:
        return {r["audio"]: r for r in csv.DictReader(f)}


def run(args):
    items = load_manifest(args.manifest)
    hyps = load_hypotheses(args.hypotheses) if args.backend == "file" else {}
    rows = []
    for item in items:
        row = {"audio": item["audio"], "reference": item["reference"], "hypothesis": "", "latency_ms": None, "error": ""}
        try:
            if args.backend == "file":
                h = hyps.get(item["audio"])
                if h is None:
                    raise KeyError("no hypothesis for this file")
                row["hypothesis"] = h.get("hypothesis", "")
                row["latency_ms"] = float(h["latency_ms"]) if h.get("latency_ms") else None
            else:
                with open(item["path"], "rb") as f:
                    wav = f.read()
                start = time.monotonic()
                if args.backend == "gemini":
                    row["hypothesis"] = gemini_transcribe(wav, args.model)
                else:
                    row["hypothesis"] = chimege_transcribe(wav)
                row["latency_ms"] = round((time.monotonic() - start) * 1000)
        except SystemExit:
            raise
        except Exception as e:  # keep going; failures are counted in the summary
            row["error"] = str(e)[:200]
        if not row["error"]:
            e, n = wer_counts(row["reference"], row["hypothesis"])
            row["wer"] = round(rate(e, n), 4)
        rows.append(row)
        print(f"{item['audio']}: {row.get('wer', 'error')}", file=sys.stderr)

    os.makedirs(args.out, exist_ok=True)
    name = args.backend if args.backend != "gemini" else f"gemini-{args.model}"
    with open(os.path.join(args.out, f"{name}.csv"), "w", newline="", encoding="utf-8") as f:
        w = csv.DictWriter(f, fieldnames=["audio", "reference", "hypothesis", "wer", "latency_ms", "error"])
        w.writeheader()
        for r in rows:
            w.writerow({k: r.get(k, "") for k in w.fieldnames})
    summary = summarize(rows)
    summary["backend"] = name
    with open(os.path.join(args.out, f"{name}.summary.json"), "w", encoding="utf-8") as f:
        json.dump(summary, f, ensure_ascii=False, indent=2)
    print(json.dumps(summary, ensure_ascii=False, indent=2))


def main(argv=None):
    p = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    p.add_argument("--manifest", required=True)
    p.add_argument("--backend", choices=["gemini", "chimege", "file"], required=True)
    p.add_argument("--model", default="gemini-3.8-flash", help="Gemini model id (try gemini-3.5-transcribe too)")
    p.add_argument("--hypotheses", help="CSV with audio, hypothesis[, latency_ms] for --backend file")
    p.add_argument("--out", default="results")
    args = p.parse_args(argv)
    if args.backend == "file" and not args.hypotheses:
        p.error("--backend file needs --hypotheses")
    run(args)


if __name__ == "__main__":
    main()
