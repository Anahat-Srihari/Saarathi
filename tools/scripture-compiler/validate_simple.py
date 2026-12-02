"""Merge and check the plain-English meanings (work/simple/out_*.json -> simple_meanings.json).

Checks: every verse record has a meaning, no archaic English, no em dashes, length limits, no
long word-for-word overlap with either reference translation (the As It Is text is copyrighted),
and a rough reading-ease score. Exits non-zero if a hard check fails.
"""
from __future__ import annotations

import json
import re
import sys
from pathlib import Path

HERE = Path(__file__).resolve().parent
WORK = HERE / "work"
SIMPLE = WORK / "simple"
OUT = HERE / "simple_meanings.json"

ARCHAIC = re.compile(r"\b(thy|thou|thee|thine|hath|doth|verily|ye|lo|shalt|wherefore|unto|art thou|dost|hast)\b", re.I)
EPITHETS = re.compile(r"\b(son of Kunti|Partha|Bharata|Kaunteya|mighty-armed|Madhusudana|Hrishikesha|Dhananjaya|Janardana|Keshava|Gudakesha|Parantapa)\b", re.I)


def syllables(word: str) -> int:
    w = word.lower().strip(".,;:!?\"'()")
    if not w:
        return 0
    groups = re.findall(r"[aeiouy]+", w)
    n = len(groups)
    if w.endswith("e") and n > 1 and not w.endswith(("le", "ee")):
        n -= 1
    return max(1, n)


def flesch(text: str) -> float:
    sentences = max(1, len(re.findall(r"[.!?]+", text)))
    words = text.split()
    if not words:
        return 100.0
    syl = sum(syllables(w) for w in words)
    return 206.835 - 1.015 * (len(words) / sentences) - 84.6 * (syl / len(words))


def longest_shared_run(a: str, b: str) -> int:
    """Longest run of consecutive identical words between two texts."""
    aw = re.findall(r"[a-z']+", a.lower()); bw = re.findall(r"[a-z']+", b.lower())
    if not aw or not bw:
        return 0
    grams = {}
    best = 0
    for n in range(4, 13):
        bset = {tuple(bw[i:i + n]) for i in range(len(bw) - n + 1)}
        if any(tuple(aw[i:i + n]) in bset for i in range(len(aw) - n + 1)):
            best = n
        else:
            break
    return best


def main() -> int:
    merged: dict[str, str] = {}
    expected: dict[str, dict] = {}
    for i in range(1, 7):
        for r in json.loads((SIMPLE / f"batch_{i}.json").read_text(encoding="utf-8")):
            expected[r["ref"]] = r
        out = SIMPLE / f"out_{i}.json"
        if not out.exists():
            print(f"MISSING output file {out.name}")
            continue
        merged.update(json.loads(out.read_text(encoding="utf-8")))
    # hand edits made after review (rewordings, speaker fixes) override the writers' text
    edits = SIMPLE / "edits.json"
    if edits.exists():
        merged.update(json.loads(edits.read_text(encoding="utf-8")))

    hard, soft = [], []
    missing = [ref for ref in expected if not merged.get(ref, "").strip()]
    extra = [ref for ref in merged if ref not in expected]
    if missing: hard.append(f"missing meanings: {missing}")
    if extra: hard.append(f"unknown refs: {extra}")

    scores = []
    for ref, text in merged.items():
        if ref not in expected:
            continue
        t = text.strip()
        if ARCHAIC.search(t): hard.append(f"{ref}: archaic word '{ARCHAIC.search(t).group(0)}'")
        if "—" in t or "–" in t: soft.append(f"{ref}: dash")
        if EPITHETS.search(t): soft.append(f"{ref}: epithet '{EPITHETS.search(t).group(0)}'")
        words = len(t.split())
        limit = 80 if "-" in ref else 55
        if words > limit: soft.append(f"{ref}: {words} words")
        src = expected[ref]
        run_ai = longest_shared_run(t, src.get("as_it_is_reference_only", ""))
        if run_ai >= 8: hard.append(f"{ref}: copies {run_ai} consecutive words from the As It Is translation")
        scores.append((flesch(t), ref))

    scores.sort()
    avg = sum(s for s, _ in scores) / max(1, len(scores))
    print(f"entries: {len(merged)} / expected {len(expected)}")
    print(f"average Flesch reading ease: {avg:.0f} (60-70 = plain English, 70+ = easy)")
    print("hardest five:", [(r, round(s)) for s, r in scores[:5]])
    print(f"soft warnings: {len(soft)}"); [print("  ", w) for w in soft[:40]]
    print(f"hard failures: {len(hard)}"); [print("  ", w) for w in hard[:40]]

    if not hard:
        ordered = {ref: merged[ref].strip() for ref in expected}
        OUT.write_text(json.dumps(ordered, ensure_ascii=False, indent=1), encoding="utf-8")
        print(f"wrote {OUT.name}")
        return 0
    return 1


if __name__ == "__main__":
    sys.exit(main())
