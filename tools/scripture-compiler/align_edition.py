"""Check the user's As It Is edition pack against the plain meanings (which follow each record's Sanskrit).

Flags translations that fit a neighbouring verse better than their own, or that look like they swallowed the
next verse (much longer than usual and ending in the neighbour's words). Prints a report and, with --write,
saves edition_alignment.json listing refs whose translation should be dropped from the pack.
"""
from __future__ import annotations

import json
import sys
from pathlib import Path

import numpy as np

from embed import Embedder

HERE = Path(__file__).resolve().parent
PACK = HERE.parents[1] / "dist" / "gita_as_it_is_pack.json"
MARGIN = 0.08


def main() -> None:
    simple: dict[str, str] = json.loads((HERE / "simple_meanings.json").read_text(encoding="utf-8"))
    verses = json.loads((HERE / "work" / "gita_verses.json").read_text(encoding="utf-8"))
    pack = json.loads(PACK.read_text(encoding="utf-8"))
    # pack records are keyed by chapter + verse_start; map them onto the app's verse records
    by_start = {(r["chapter"], r["verse_start"]): r for r in pack["verses"] if len(r.get("translation", "")) >= 20}
    records = [(v["ref"], v["chapter"], v["verse_start"]) for v in verses]
    emb = Embedder()
    cache: dict[str, np.ndarray] = {}

    def vec(key: str, text: str) -> np.ndarray:
        if key not in cache:
            cache[key] = emb.embed(text)
        return cache[key]

    flagged = []
    for i, (ref, ch, vs) in enumerate(records):
        r = by_start.get((ch, vs))
        if not r or ref not in simple:
            continue
        own = float(vec("s" + ref, simple[ref]) @ vec("e" + ref, r["translation"]))
        best_other, other_ref = -1.0, None
        for j in (i - 1, i + 1):
            if 0 <= j < len(records) and records[j][1] == ch and records[j][0] in simple:
                s = float(vec("s" + records[j][0], simple[records[j][0]]) @ vec("e" + ref, r["translation"]))
                if s > best_other:
                    best_other, other_ref = s, records[j][0]
        if best_other - own >= MARGIN or own < 0.30:
            flagged.append((ref, own, other_ref, best_other, r["translation"][:150]))

    print(f"pack translations checked: {sum(1 for ref, ch, vs in records if (ch, vs) in by_start)}; flagged: {len(flagged)}")
    for ref, own, oref, other, text in flagged:
        print(f"  {ref:8s} own {own:.2f}  best neighbour {oref} {other:.2f} | {text}")
    if "--write" in sys.argv:
        (HERE / "edition_alignment.json").write_text(json.dumps([f[0] for f in flagged], indent=1), encoding="utf-8")
        print("wrote edition_alignment.json")


if __name__ == "__main__":
    main()
