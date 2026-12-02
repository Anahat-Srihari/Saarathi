"""Detect Besant (1922) verses attached to the wrong Sanskrit verse.

The Sanskrit comes from the 'Slokas Only' PDF (As It Is numbering). Besant numbers some chapters differently
(chapter 1 has 47 verses in Besant, 46 here) and the Wikisource parse dropped a few verse markers, so his
English can sit one verse off. The plain meanings in work/simple/out_*.json were written from each record's
Sanskrit, so they are the alignment reference.

For every record we score Besant's verses at offsets -2..+2 against the plain meaning with MiniLM and report
records where a neighbour fits clearly better than the stored one.
Usage: python align_besant.py            (report)
       python align_besant.py --write    (also write besant_alignment.json with the proposed mapping)
"""
from __future__ import annotations

import json
import sys
from pathlib import Path

import numpy as np

from embed import Embedder
from besant_resegment import resegment

HERE = Path(__file__).resolve().parent
WORK = HERE / "work"
MARGIN = 0.08


def main() -> None:
    verses = json.loads((WORK / "gita_verses.json").read_text(encoding="utf-8"))
    besant: dict[str, str] = json.loads((WORK / "besant.json").read_text(encoding="utf-8"))
    simple: dict[str, str] = {}
    for p in sorted((WORK / "simple").glob("out_*.json")):
        simple.update(json.loads(p.read_text(encoding="utf-8")))

    recut = resegment(besant)
    emb = Embedder()
    cache: dict[str, np.ndarray] = {}

    def vec(key: str, text: str) -> np.ndarray:
        if key not in cache:
            cache[key] = emb.embed(text)
        return cache[key]

    proposals: dict[str, list[str]] = {}
    flagged = []
    for v in verses:
        ref = v["ref"]
        if ref not in simple:
            continue
        c, a, b = v["chapter"], v["verse_start"], v["verse_end"]
        target = vec("s:" + ref, simple[ref])
        if ref in recut:   # re-cut by hand from Besant's own sentences: check it only against the plain meaning
            sim = float(target @ vec('r:' + ref, recut[ref]))
            if sim < 0.45:
                flagged.append((ref, f're-cut text only {sim:.2f}', None))
            continue
        scores = {}
        for off in range(-2, 3):
            keys = [f"{c}.{n + off}" for n in range(a, b + 1)]
            texts = [besant[k] for k in keys if k in besant]
            if not texts:
                continue
            joined = " ".join(dict.fromkeys(texts))
            scores[off] = (float(target @ vec("b:" + "|".join(keys), joined)), keys)
        if not scores:
            flagged.append((ref, "no besant text at any offset", None))
            continue
        best_off = max(scores, key=lambda o: scores[o][0])
        here = scores.get(0, (-1.0, []))[0]
        if best_off != 0 and scores[best_off][0] - here >= MARGIN:
            flagged.append((ref, f"offset {best_off:+d}: {scores[best_off][0]:.2f} vs stored {here:.2f}", scores[best_off][1]))
            proposals[ref] = scores[best_off][1]
        elif 0 not in scores:
            flagged.append((ref, "stored verse missing", scores[best_off][1]))
            proposals[ref] = scores[best_off][1]

    print(f"records checked: {sum(1 for v in verses if v['ref'] in simple)}; flagged: {len(flagged)}")
    for ref, why, keys in flagged:
        print(f"  {ref:9s} {why}  -> {keys}")
    if "--write" in sys.argv:
        (HERE / "besant_alignment.json").write_text(json.dumps(proposals, indent=1), encoding="utf-8")
        print("wrote besant_alignment.json")


if __name__ == "__main__":
    main()
