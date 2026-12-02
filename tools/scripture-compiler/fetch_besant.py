"""Download Annie Besant's public-domain Bhagavad-Gita translation (4th ed., 1922) from
Wikisource and save work/besant.json as {"2.47": "text", ...}.

Besant died in 1933; the text is public domain in India and the US. It is bundled in the
app as the default English rendering, clearly labelled, so the APK contains no copyrighted
translation. Requires network once, at compile time only.
"""
from __future__ import annotations

import html
import json
import re
import sys
import time
import urllib.request
from pathlib import Path

from bs4 import BeautifulSoup

OUT = Path(__file__).resolve().parent / "work" / "besant.json"
URL = "https://en.wikisource.org/api/rest_v1/page/html/Bhagavad-Gita_(Besant_4th)%2FDiscourse_{n}"
UA = "SaarathiScriptureCompiler/0.1 (offline Android app build tool)"
VERSES_PER_CHAPTER = {1: 47, 2: 72, 3: 43, 4: 42, 5: 29, 6: 47, 7: 30, 8: 28, 9: 34, 10: 42,
                      11: 55, 12: 20, 13: 35, 14: 27, 15: 20, 16: 24, 17: 28, 18: 78}


CACHE = Path(__file__).resolve().parent / "work" / "besant_html"


def fetch(n: int) -> str:
    CACHE.mkdir(parents=True, exist_ok=True)
    cached = CACHE / f"discourse_{n}.html"
    if cached.exists() and cached.stat().st_size > 10_000:
        return cached.read_text(encoding="utf-8")
    req = urllib.request.Request(URL.format(n=n), headers={"User-Agent": UA})
    with urllib.request.urlopen(req, timeout=60) as r:
        doc = r.read().decode("utf-8")
    cached.write_text(doc, encoding="utf-8")
    return doc


NUMBER_RE = re.compile(r"^(.*?)\s*\((\d+)(?:\s*[-–,]\s*(\d+))?\)?\s*$")


def _clean(body: str) -> str:
    body = re.sub(r"\s+([,.;:!?])", r"\1", body.strip())
    # leftovers of a broken verse number such as "… is of darkness. 32)"
    return re.sub(r"\s*\(?\s*\d{1,2}\s*\)\s*$", "", body).strip()


def parse_chapter(doc: str) -> dict[int, str]:
    """Assign verse paragraphs to numbers in sequence.

    The Wikisource text has typos in its own verse numbers ("(20)" printed for 17.19, "(15)" for 18.14),
    numbers without the closing bracket ("(42"), and a few verses with no number at all (10.31, 11.8).
    Trusting each number on its own pushed text onto the wrong verse, so paragraphs are walked in order:
    an unnumbered verse paragraph fills the gap before the next number, and a number that repeats on the
    following paragraph belongs to the verse that is due.
    """
    soup = BeautifulSoup(doc, "html.parser")
    paras: list[tuple[str, int | None, int | None]] = []
    for p in soup.find_all("p"):
        if p.find_parent("div", attrs={"lang": "sa"}) is not None:  # Sanskrit block
            continue
        for sup in p.find_all("sup"):
            sup.decompose()
        text = html.unescape(p.get_text(" ", strip=True)).replace("​", "")
        # a few Sanskrit half-lines sit outside the Sanskrit block (e.g. before 1.28); keep only the English
        text = re.sub(r"[ऀ-ॿ᳐-᳿꣠-ꣿ]+", " ", text)
        text = re.sub(r"\s+", " ", text).strip()
        if not text or (len(text) < 40 and text.endswith("said:")) or text.startswith("Thus in the glorious"):
            continue
        m = NUMBER_RE.match(text)
        if m and re.search(r"\(\d+(?:\s*[-–,]\s*\d+)?\)?\s*$", text):
            paras.append((_clean(m.group(1)), int(m.group(2)), int(m.group(3) or m.group(2))))
        else:
            paras.append((_clean(text), None, None))

    verses: dict[int, str] = {}
    expected = 1
    pending: list[str] = []
    numbered = [i for i, p in enumerate(paras) if p[1] is not None]
    for idx, (body, first, last) in enumerate(paras):
        if first is None:
            if expected > 1:          # text before verse 1 is the chapter heading, not a verse
                pending.append(body)
            continue
        nxt = next((paras[j][1] for j in numbered if j > idx), None)
        if pending and first == expected + len(pending):
            for k, t in enumerate(pending):
                verses.setdefault(expected + k, t)
            expected += len(pending)
        elif first > expected and nxt == first and not pending:
            first = last = expected   # typo: the next paragraph carries this same number
        elif pending and first == expected:
            # a page break split this verse: the unnumbered paragraph is its first half
            body = " ".join(pending + [body])
        pending = []
        for num in range(first, last + 1):
            if body:
                verses.setdefault(num, body)
        expected = max(expected, last + 1)
    return verses


def main() -> None:
    result: dict[str, str] = {}
    for ch in range(1, 19):
        for attempt in range(5):
            try:
                doc = fetch(ch)
                break
            except Exception as e:  # noqa: BLE001
                wait = 15 * (attempt + 1)
                print(f"chapter {ch}: fetch failed ({e}), retrying in {wait}s", file=sys.stderr)
                time.sleep(wait)
        else:
            raise SystemExit(f"could not fetch chapter {ch}")
        verses = parse_chapter(doc)
        expected = VERSES_PER_CHAPTER[ch]
        missing = [v for v in range(1, expected + 1) if v not in verses]
        print(f"chapter {ch:2d}: {len(verses)} verses (expected {expected}) missing {missing}")
        for v, t in verses.items():
            result[f"{ch}.{v}"] = t
        time.sleep(4)
    OUT.parent.mkdir(parents=True, exist_ok=True)
    OUT.write_text(json.dumps(result, ensure_ascii=False, indent=1), encoding="utf-8")
    print("total verses:", len(result))
    print("sample 2.47:", result.get("2.47"))


if __name__ == "__main__":
    main()
