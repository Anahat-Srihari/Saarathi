"""Re-cut Besant's 1922 sentences to match the verse division of the Sanskrit edition the app uses.

Besant divides chapter 1 into 47 verses (the Slokas PDF has 46) and from about verse 26 his sentences run half a
verse, then a whole verse, ahead of the Sanskrit. At 4.29-31 his sentences straddle the verse boundaries too.
His wording is kept exactly; only the cut points move. Each override is built by splitting his text at a quoted
substring, and the build fails loudly if the source text ever changes so a split point is no longer found.
"""
from __future__ import annotations


def _split(text: str, marker: str) -> tuple[str, str]:
    """Split before `marker`; both halves stripped. Raises if the marker is missing."""
    i = text.find(marker)
    if i < 0:
        raise ValueError(f"resegment marker not found: {marker!r} in {text[:80]!r}")
    return text[:i].strip(), text[i:].strip()


def _join(*parts: str) -> str:
    """Join Besant fragments; a fragment continuing a sentence (after , ; or a dash) loses its verse-initial capital."""
    out = ""
    for part in parts:
        part = part.strip()
        if not part:
            continue
        if out and out[-1] in ",;—" and part[0].isupper() and not part.startswith(("I ", "O ", "Krishna", "Arjuna", "Gândîva")):
            part = part[0].lower() + part[1:]
        out = f"{out} {part}" if out else part
    return out


def resegment(b: dict[str, str]) -> dict[str, str]:
    """Return {slokas_ref: besant_text} for records whose Besant text must be re-cut."""
    o: dict[str, str] = {}

    # ---- chapter 1 -----------------------------------------------------------------------------
    # Besant 1.21 begins with the tail of Sanskrit 1.20 ("And spake this word to Hrishikesha ...")
    b21_head, b21_rest = _split(b["1.21"], "In the midst")
    o["1.20"] = _join(b['1.20'], b21_head)
    o["1.21-22"] = _join(b21_rest, b['1.22'])
    # 1.26 ends with the fathers-in-law and friends that Besant puts at the start of his 1.27
    b27_head, b27_rest = _split(b["1.27"], "seeing all these kinsmen")
    o["1.26"] = _join(b['1.26'], b27_head)
    # Besant 1.28 begins with the end of Sanskrit 1.27 ("Deeply moved to pity, thus uttered in sadness:")
    b28_head, b28_rest = _split(b["1.28"], "Seeing these my kinsmen")
    o["1.27"] = _join(b27_rest, b28_head)
    b29_head, b29_rest = _split(b["1.29"], "my body quivers")
    o["1.28"] = _join(b28_rest, b29_head)
    b30_head, b30_rest = _split(b["1.30"], "I am not able to stand")
    o["1.29"] = _join(b29_rest, b30_head)
    b31_head, b31_rest = _split(b["1.31"], "Nor do I foresee")
    o["1.30"] = _join(b30_rest, b31_head)
    b32_head, b32_rest = _split(b["1.32"], "what is kingdom to us")
    o["1.31"] = _join(b31_rest, b32_head)
    b36_head, b36_rest = _split(b["1.36"], "Killing these desperadoes")
    o["1.32-35"] = _join(b32_rest, b["1.33"], b["1.34"], b["1.35"], b36_head)
    o["1.36"] = _join(b36_rest, b['1.37'])
    o["1.37-38"] = _join(b['1.38'], b['1.39'])
    for n in range(39, 47):          # from here Besant is exactly one verse ahead
        o[f"1.{n}"] = b[f"1.{n + 1}"]

    # ---- chapter 6: Besant ends 6.23 with the line that opens Sanskrit 6.24 --------------------------
    b623_head, b623_rest = _split(b["6.23"], "This yoga must be clung to")
    o["6.20-23"] = _join(b["6.20"], b["6.21"], b["6.22"], b623_head)
    o["6.24"] = _join(b623_rest, b["6.24"])

    # ---- chapter 4, verses 29-31 -----------------------------------------------------------------
    b430_head, b430_rest = _split(b["4.30"], "All these are knowers")
    b431_head, b431_rest = _split(b["4.31"], "This world is not")
    o["4.29"] = _join(b['4.29'], b430_head)
    o["4.30"] = _join(b430_rest, b431_head)
    o["4.31"] = b431_rest
    # a card that now starts mid-sentence still starts with a capital
    return {ref: text[:1].upper() + text[1:] for ref, text in o.items()}


if __name__ == "__main__":
    import json
    from pathlib import Path
    besant = json.loads((Path(__file__).resolve().parent / "work" / "besant.json").read_text(encoding="utf-8"))
    for ref, text in resegment(besant).items():
        print(f"{ref:8s} {text}")
