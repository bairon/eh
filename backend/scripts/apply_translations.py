"""Apply stylized English translations to cards_en.properties.

Translations live in ``scripts/translations/en_<deck>.py`` as a dict mapping the
localization key to its English text. This script:

  * applies them onto cards_en.properties, preserving every other entry,
  * refuses to invent keys not present in cards_ru.properties,
  * reports which keys are still untranslated,
  * writes UTF-8 / no BOM / CRLF, matching the other resource files.

Usage:
    python scripts/apply_translations.py --deck america [--dry-run]
    python scripts/apply_translations.py --all
"""
from __future__ import annotations

import argparse
import importlib.util
import io
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
RESOURCES = ROOT / "src" / "main" / "resources"
TRANS_DIR = Path(__file__).resolve().parent / "translations"

BUNDLE = RESOURCES / "cards_en.properties"
SOURCE = RESOURCES / "cards_ru.properties"
PLACEHOLDER = "[EN] "

DECKS = ["america", "another", "asia", "common", "europe", "expedition", "search", "special"]

# The search deck is split by Ancient One so each batch stays reviewable; the files are
# still applied as one deck because the keys all live under card.search.*.
SEARCH_PARTS = ["search_azathoth", "search_cthulhu", "search_shub", "search_yog"]


def load_props(path: Path) -> dict[str, str]:
    out: dict[str, str] = {}
    for line in path.read_bytes().decode("utf-8").replace("\r\n", "\n").split("\n"):
        s = line.strip()
        if s and not s.startswith("#") and "=" in s:
            k, _, v = s.partition("=")
            out[k.strip()] = v.strip()
    return out


def load_translations(deck: str) -> dict[str, str]:
    """Import scripts/translations/<deck>.py and return its TRANSLATIONS dict."""
    path = TRANS_DIR / f"{deck}.py"
    if not path.exists():
        return {}
    spec = importlib.util.spec_from_file_location(f"tr_{deck}", path)
    mod = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(mod)
    return dict(getattr(mod, "TRANSLATIONS", {}))


def write_bundle(values: dict[str, str]) -> None:
    header = (
        "# Card text (en). Keys mirror cards_ru.properties 1:1.\n"
        "#\n"
        "# Stylized English translation. Verify mechanics-bearing sentences against the\n"
        "# physical cards: check names, check types, and every number that changes game state.\n"
        "#\n"
        f"# Entries still prefixed with '{PLACEHOLDER.strip()}' are untranslated:\n"
        f"#     findstr /C:\"{PLACEHOLDER.strip()}\" cards_en.properties\n"
        "#\n"
        "# Encoding: UTF-8 (no BOM), CRLF.\n\n"
    )
    body = "\n".join(f"{k}={v}" for k, v in sorted(values.items()))
    data = (header + body + "\n").encode("utf-8").replace(b"\r\n", b"\n").replace(b"\n", b"\r\n")
    BUNDLE.write_bytes(data)


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--deck", action="append", default=None)
    ap.add_argument("--all", action="store_true")
    ap.add_argument("--dry-run", action="store_true")
    args = ap.parse_args()

    source = load_props(SOURCE)
    bundle = load_props(BUNDLE)

    decks = DECKS if args.all else (args.deck or [])
    # `--deck search` means all four Ancient One parts of the search deck.
    expanded: list[str] = []
    for deck in decks:
        expanded.extend(SEARCH_PARTS if deck == "search" else [deck])

    applied = unknown = 0
    for deck in expanded:
        tr = load_translations(deck)
        if not tr:
            print(f"  {deck:<11} no translation file yet")
            continue
        deck_applied = 0
        for key, text in tr.items():
            if key not in source:
                print(f"  !! unknown key (not in cards_ru): {key}")
                unknown += 1
                continue
            if not text.strip():
                print(f"  !! empty translation: {key}")
                unknown += 1
                continue
            bundle[key] = text
            deck_applied += 1
        applied += deck_applied
        print(f"  {deck:<11} applied {deck_applied}")

    if args.dry_run:
        print(f"\n[dry-run] would apply {applied} translations (unknown: {unknown})")
        return

    if applied:
        write_bundle(bundle)
        print(f"\nwrote {BUNDLE.name}")

    todo = sum(1 for v in bundle.values() if v.startswith(PLACEHOLDER))
    done = len(bundle) - todo
    print(f"translated : {done}/{len(bundle)}")
    print(f"remaining  : {todo}")
    if unknown:
        print(f"rejected   : {unknown}")


if __name__ == "__main__":
    main()