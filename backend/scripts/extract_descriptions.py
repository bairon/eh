#!/usr/bin/env python3
"""Migrate literal *.description values into a localization bundle.

Rule decks become language-neutral: every ``*.description`` value is replaced by a key
(``card.<deck>.<path>``) and the original prose is written to ``cards_<lang>.properties``.

Usage:
    python scripts/extract_descriptions.py --lang ru [--deck another] [--dry-run]

The script is idempotent: values that already look like keys are left alone.
"""
from __future__ import annotations

import argparse
import re
from pathlib import Path

RESOURCES = Path(__file__).resolve().parents[1] / "src" / "main" / "resources"

# Contact decks, mapped to the deck token used inside the localization key.
CONTACT_DECKS = {
    "another_contacts.properties": "another",
    "search_contacts.properties": "search",
    "special_contacts.properties": "special",
    "common_contacts.properties": "common",
    "america_contacts.properties": "america",
    "europe_contacts.properties": "europe",
    "asia_contacts.properties": "asia",
    "expedition_contacts.properties": "expedition",
}

KEY_PREFIX = "card."

# Matches "<ruleprefix>description=" (root, .pass, .fail) capturing the rule path.
DESC_RE = re.compile(r"^(?P<indent>\s*)(?P<path>[\w.]+?\.description)=")


def is_key(value: str) -> bool:
    v = value.strip()
    return (
        v.startswith(KEY_PREFIX)
        and " " not in v
        and "\t" not in v
        and "." in v[len(KEY_PREFIX):]
    )


def normalize_rule_path(path: str) -> str:
    """Turn a rule property path into a stable, deck-agnostic key segment."""
    p = path
    p = re.sub(r"\.description$", "", p)
    p = p.replace("search.rule.", "")
    p = re.sub(r"^rule\.", "", p)
    # Keep the ancient-one / region token: special decks share contact01..06 paths
    # between cthulhu and yog, so dropping it would collapse distinct texts.
    p = re.sub(r"^special\.([\w.]+?)\.rule\.", r"special.\1.", p)
    p = re.sub(r"^([\w.]+?)\.rule\.", r"\1.", p)
    return p


def key_for(deck: str, path: str) -> str:
    segment = normalize_rule_path(path).strip(".")
    return f"{KEY_PREFIX}{deck}.{segment}"


def extract_deck(path: Path, deck: str, lang: str, dry: bool):
    """Returns (new_lines, {key: text}) with descriptions replaced by keys."""
    raw = path.read_bytes().decode("utf-8")
    crlf = "\r\n" in raw
    lines = raw.replace("\r\n", "\n").split("\n")

    out, texts = [], {}
    for line in lines:
        m = DESC_RE.match(line)
        if not m:
            out.append(line)
            continue
        head, _, value = line.partition("=")
        value = value.strip()
        if not value or is_key(value):
            out.append(line)          # keep empties and already-migrated keys
            continue
        key = key_for(deck, m.group("path"))
        if key in texts and texts[key] != value:
            raise SystemExit(f"key collision in {path.name}: {key}")
        texts[key] = value
        out.append(f"{head}={key}")

    if not dry:
        data = "\n".join(out).encode("utf-8")
        data = data.replace(b"\r\n", b"\n")
        if crlf:
            data = data.replace(b"\n", b"\r\n")
        path.write_bytes(data)
    return out, texts


def load_existing_bundle(path: Path) -> dict[str, str]:
    """Existing bundle entries, so a partial migration never drops other decks' text."""
    if not path.exists():
        return {}
    out: dict[str, str] = {}
    for line in path.read_bytes().decode("utf-8").replace("\r\n", "\n").split("\n"):
        s = line.strip()
        if not s or s.startswith("#") or "=" not in s:
            continue
        k, _, v = s.partition("=")
        out[k.strip()] = v.strip()
    return out


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--lang", default="ru")
    ap.add_argument("--deck", default=None, help="single deck file name, e.g. another_contacts.properties")
    ap.add_argument("--dry-run", action="store_true")
    args = ap.parse_args()

    decks = {args.deck: CONTACT_DECKS[args.deck]} if args.deck else CONTACT_DECKS

    bundle_path = RESOURCES / f"cards_{args.lang}.properties"

    # Merge into any existing bundle: migrating one deck must not discard another's text.
    all_texts = load_existing_bundle(bundle_path)
    preexisting = len(all_texts)

    for name, deck in decks.items():
        p = RESOURCES / name
        if not p.exists():
            print(f"skip (missing): {name}")
            continue
        _, texts = extract_deck(p, deck, args.lang, args.dry_run)
        for k, v in texts.items():
            if k in all_texts and all_texts[k] != v:
                raise SystemExit(f"bundle conflict for {k}: existing text differs")
        all_texts.update(texts)
        print(f"{'would migrate' if args.dry_run else 'migrated'}: {name} -> {len(texts)} descriptions")

    header = (
        f"# Card text ({args.lang}). Managed by scripts/extract_descriptions.py\n"
        f"# Keys are referenced from rule decks via *.description=card.<deck>.<path>\n"
        f"# Encoding: UTF-8 (no BOM), CRLF.\n\n"
    )
    body = "\n".join(f"{k}={v}" for k, v in sorted(all_texts.items()))
    if not args.dry_run:
        bundle_path.write_bytes((header + body + "\n").encode("utf-8").replace(b"\n", b"\r\n"))
    print(f"{'would write' if args.dry_run else 'wrote'}: {bundle_path.name} "
          f"({len(all_texts)} keys, {preexisting} pre-existing)")


if __name__ == "__main__":
    main()