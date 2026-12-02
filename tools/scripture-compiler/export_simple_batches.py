"""Split the Gita verse records into chapter-aligned batches for writing plain-English meanings.

Each batch file lists, per verse record: ref (exactly as stored, e.g. "1.21-22"), chapter, speaker,
IAST Sanskrit, Annie Besant's 1922 translation (public domain) and, as a second reference only,
the user's own Bhagavad-gita As It Is translation (copyrighted: used to understand the verse, never copied).
"""
from __future__ import annotations

import json
from pathlib import Path

HERE = Path(__file__).resolve().parent
WORK = HERE / "work"
OUT = WORK / "simple"
PACK = HERE.parents[1] / "dist" / "gita_as_it_is_pack.json"

BATCHES = [(1, 2), (3, 5), (6, 8), (9, 11), (12, 15), (16, 18)]


def main() -> None:
    verses = json.loads((WORK / "gita_verses.json").read_text(encoding="utf-8"))
    besant = json.loads((WORK / "besant.json").read_text(encoding="utf-8"))
    pack = json.loads(PACK.read_text(encoding="utf-8")) if PACK.exists() else {"verses": []}
    edition: dict[str, str] = {}
    for r in pack["verses"]:
        for v in range(r["verse_start"], r["verse_end"] + 1):
            if r.get("translation"):
                edition.setdefault(f"{r['chapter']}.{v}", r["translation"])

    OUT.mkdir(parents=True, exist_ok=True)
    for i, (lo, hi) in enumerate(BATCHES, start=1):
        rows = []
        for v in verses:
            if not (lo <= v["chapter"] <= hi):
                continue
            nums = range(v["verse_start"], v["verse_end"] + 1)
            bes = " ".join(dict.fromkeys(besant[f"{v['chapter']}.{n}"] for n in nums if f"{v['chapter']}.{n}" in besant))
            ed = " ".join(dict.fromkeys(edition[f"{v['chapter']}.{n}"] for n in nums if f"{v['chapter']}.{n}" in edition))
            rows.append({
                "ref": v["ref"], "chapter": v["chapter"], "chapter_title": v.get("chapter_title", ""),
                "speaker": v.get("speaker", ""), "sanskrit_iast": " / ".join(v["iast"]),
                "besant_1922": bes, "as_it_is_reference_only": ed,
            })
        path = OUT / f"batch_{i}.json"
        path.write_text(json.dumps(rows, ensure_ascii=False, indent=1), encoding="utf-8")
        print(f"{path.name}: chapters {lo}-{hi}, {len(rows)} records")


if __name__ == "__main__":
    main()
