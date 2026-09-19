"""Create cards_en.properties with the exact key set of cards_ru.properties.

Text is NOT invented: each key gets an explicit English placeholder so the file is
structurally complete and passes key-parity checks, while making it obvious that the
prose still needs to be supplied from the official English cards.

Usage:
    python scripts/create_en_bundle.py            # write cards_en.properties
    python scripts/create_en_bundle.py --report   # show key count only
"""
import argparse
import io
import sys
from pathlib import Path

RESOURCES = Path(__file__).resolve().parents[1] / "src" / "main" / "resources"
SOURCE_LANG = "ru"
TARGET_LANG = "en"

# Prefix on every untranslated value so the gap is visible in-game and greppable in bulk.
PLACEHOLDER = "[EN] "


def load_bundle(lang):
    p = RESOURCES / f"cards_{lang}.properties"
    out = {}
    for line in p.read_bytes().decode("utf-8").replace("\r\n", "\n").split("\n"):
        s = line.strip()
        if not s or s.startswith("#") or "=" not in s:
            continue
        k, _, v = s.partition("=")
        out[k.strip()] = v.strip()
    return out


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--report", action="store_true", help="only print stats")
    args = ap.parse_args()

    ru = load_bundle(SOURCE_LANG)
    if not ru:
        sys.exit("cards_ru.properties is empty; nothing to mirror")

    if args.report:
        print(f"keys in cards_{SOURCE_LANG}.properties: {len(ru)}")
        return

    # Preserve existing translations on re-run; only fill in what is missing.
    target_path = RESOURCES / f"cards_{TARGET_LANG}.properties"
    existing = load_bundle(TARGET_LANG) if target_path.exists() else {}
    reused = 0

    values = {}
    for key in sorted(ru):
        if key in existing and not existing[key].startswith(PLACEHOLDER):
            values[key] = existing[key]      # already translated, keep it
            reused += 1
        else:
            values[key] = PLACEHOLDER + key  # placeholder, awaits official text

    header = (
        f"# Card text ({TARGET_LANG}). Keys mirror cards_{SOURCE_LANG}.properties 1:1.\n"
        "#\n"
        f"# Values prefixed with '{PLACEHOLDER.strip()}' are NOT translated yet: they carry the key\n"
        "# itself so an untranslated card is obvious in-game and findable with:\n"
        f"#     findstr /C:\"{PLACEHOLDER.strip()}\" cards_{TARGET_LANG}.properties\n"
        "#\n"
        "# Replace each placeholder with the official English card text. Keys, ordering and the\n"
        "# numbering inside mechanic-bearing sentences (e.g. will-1, +2 clues) must match the\n"
        "# physical card exactly - do not paraphrase those.\n"
        "# Encoding: UTF-8 (no BOM), CRLF.\n\n"
    )
    body = "\n".join(f"{k}={v}" for k, v in values.items())
    data = (header + body + "\n").encode("utf-8").replace(b"\r\n", b"\n").replace(b"\n", b"\r\n")
    target_path.write_bytes(data)

    todo = sum(1 for v in values.values() if v.startswith(PLACEHOLDER))
    print(f"wrote: {target_path.name}")
    print(f"keys           : {len(values)}")
    print(f"already done   : {reused}")
    print(f"needs text     : {todo}")


if __name__ == "__main__":
    main()