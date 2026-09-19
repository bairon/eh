"""Validate translations before applying them.

Checks that catch the failures that actually matter for card text:

  1. key coverage    - every RU key in scope has a translation
  2. unknown keys    - no translation targets a key absent from cards_ru.properties
  3. mechanic parity - every skill check, number and named condition present in the
                       Russian sentence also appears in the English one

Check 3 is deliberately mechanical: it cannot judge prose, but it reliably catches a
dropped `will-1`, a changed "2 clues", or a missing Condition name.
"""
from __future__ import annotations

import importlib.util
import io
import re
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
RESOURCES = ROOT / "src" / "main" / "resources"
TRANS_DIR = Path(__file__).resolve().parent / "translations"

# Skill checks with optional modifier. Russian renderings vary: "(lore)", "(lore-1)",
# "(lore — 1)" with an em-dash, and "(strength − 1)" with a U+2212 MINUS SIGN. All the
# separator characters that actually occur in the card data are accepted.
CHECK_RE = re.compile(
    r"\((lore|will|observation|influence|strength|combat|agility)"
    r"\s*[-\u2014\u2013\u2212]?\s*([+-]?\d+)?\s*\)")

# Effect phrases in either language, capturing the count (absent => 1).
# Prose may use "a/an" in English where Russian implies a bare noun, so a missing digit
# normalises to 1 on both sides.
RU_EFFECT_RE = re.compile(
    r"(потеряйте|возьмите|получите|повысьте|улучшите|"
    r"потерять|взять|получить|повысить|улучшить)\s+"
    r"(эту|этот|это|ещё|еще|другую|другой)?\s*(\d+)?\s*"
    r"([а-яё-]+)",
    re.IGNORECASE)
# Effects that change game state. `discard`/`spend` are deliberately excluded: they name a
# *cost* ("discard 2 Item assets", "spend 1 Clue"), and pairing them with a distant noun
# produces false matches such as "discard 2 Item assets and move this Clue".
EN_EFFECT_RE = re.compile(
    r"\b(lose|gain|improve|increase|raise|take)\s+"
    r"(?:a|an|\d+)?\s*"
    r"(?:[A-Za-z][a-z]*\s+)*?"          # optional modifier words: Blessed, Incantation...
    r"(health|sanity|clue|clues|doom|spell|spells|skill|skills|condition|conditions)",
    re.IGNORECASE)

# Named cards give their type only after the name: "take the Fogs of R'lyeh spell",
# "take the Ruby of R'lyeh Artifact". Artifacts are not in EN_EFFECT_NOUNS because the
# Russian side counts them via «возьмите 1 артефакт» only when a count is stated.
EN_NAMED_CARD_RE = re.compile(
    r"\b(?:take|gain)\s+the\s+[A-Za-z' \-]+?\s+(spell|Artifact)\b",
    re.IGNORECASE)

# Russian effect nouns -> canonical English equivalents, so the two sides compare.
RU_EFFECT_MAP = {
    "здоровья": "health", "здоровье": "health",
    "рассудка": "sanity", "рассудок": "sanity",
    "улик": "clue", "улику": "clue", "улики": "clue",
    "безысходность": "doom", "безысходности": "doom", "безысходность": "doom",
    "заклинание": "spell", "заклинание-чары": "spell", "заклинание-ритуал": "spell",
    "заклинания": "spell",
    "навык": "skill", "навыки": "skill",
    "состояние": "condition",
    "состояние-безумие": "condition",
}

# Named cards: the type word appears right before the card's name. The Russian type word
# maps onto the same canonical noun the English side uses.
RU_NAMED_CARD_RE = re.compile(r"(?:взять|возьмите)\s+(заклинание|артефакт)")
RU_NAMED_CARD_MAP = {"заклинание": "spell", "артефакт": "artifact"}


# English nouns that count as a game effect, mapped onto the same canonical vocabulary.
EN_EFFECT_NOUNS = {
    "health", "sanity", "clue", "clues", "doom", "spell", "spells", "skill", "skills",
    "condition", "conditions",
}


def canonical_ru_effects(text):
    """Multiset of (count, canonical noun) effects stated in Russian."""
    low = text.lower()
    counted_spans = []
    out = []
    for m in RU_EFFECT_RE.finditer(low):
        noun = RU_EFFECT_MAP.get(m.group(4))
        if noun is None:
            continue
        out.append((int(m.group(3) or 1), noun))
        counted_spans.append(m.span())
    # Named cards put the type before the name («взять заклинание Туманы Релеха»). Skip
    # any already counted by the count-bearing pattern above, so nothing is double-counted.
    for m in RU_NAMED_CARD_RE.finditer(low):
        if any(s <= m.start() and m.end() <= e for s, e in counted_spans):
            continue
        out.append((1, RU_NAMED_CARD_MAP[m.group(1)]))
    return sorted(out)


def canonical_en_effects(text):
    """Multiset of (count, canonical noun) effects stated in English."""
    out = []
    counted_spans = []
    for m in EN_EFFECT_RE.finditer(text):
        noun = m.group(2).lower()
        if noun.endswith("s") and noun[:-1] in EN_EFFECT_NOUNS:
            noun = noun[:-1]                       # clues -> clue
        digit = re.search(r"\d+", m.group(0))
        out.append((int(digit.group()) if digit else 1, noun))
        counted_spans.append(m.span())
    # Named cards ("take the Ruby of R'lyeh Artifact") are skipped when already counted.
    for m in EN_NAMED_CARD_RE.finditer(text):
        if any(s <= m.start() and m.end() <= e for s, e in counted_spans):
            continue
        noun = m.group(1).lower()
        out.append((1, "spell" if noun == "spell" else "artifact"))
    return sorted(out)

# Canonical condition `name=` values from conditions.properties. Card prose must use
# these, or the text and the UI will disagree about what the player just gained.
CANONICAL_CONDITIONS = {
    "amnesia", "back_injury", "bless", "cursed", "dark_pact", "debt", "detained",
    "hallucinations", "injury", "internal_injury", "paranoia",
}

# «возьмите состояние-БЕЗУМИЕ» names the *madness classification*, not one card, so the
# English text says "a madness Condition". Accepted on both sides as a category name.
CONDITION_CATEGORIES = {"madness"}

# Russian condition names in card prose -> canonical English name.
RU_CONDITION_MAP = {
    "благословение": "bless",
    "паранойя": "paranoia",
    "галлюцинации": "hallucinations",
    "заключение": "detained",
    "амнезия": "amnesia",
    "долг": "debt",
    # Specific injury cards come first; the generic «травма» must not shadow them.
    "травма ноги": "injury",
    "травма спины": "back_injury",
    "внутренняя травма": "internal_injury",
    "травма": "injury",
    "травму": "injury",
    "травмы": "injury",
    "увечье": "injury",
    "проклятие": "cursed",
    "тёмная сделка": "dark_pact",
    "тёмную сделку": "dark_pact",
    "тёмной сделки": "dark_pact",
    "безумие": "madness",
}


# «задержан» / «задержаны» / «вы задержаны» is the Detained state expressed as a verb.
# The engine maps `delayed` -> `detained` (GAP-DELAYED), so prose and card agree.
RU_DETAINED_VERB_RE = re.compile(r"(?<![а-яё])задержан\w*(?![а-яё])")


def ru_conditions(text):
    """Canonical names of every condition the Russian text names.

    Matching is word-bounded so that prose does not create false positives — notably
    «слишком долго» ("too long") must not read as «Долг» (debt).
    """
    low = text.lower()
    found = set()
    # Longest phrase first, so «травма спины» is not also read as the generic «травма».
    for ru in sorted(RU_CONDITION_MAP, key=len, reverse=True):
        canon = RU_CONDITION_MAP[ru]
        if any(canon != other and canon in other for other in found):
            continue
        # \b does not work with Cyrillic in Python's re, so bound on non-letters.
        if re.search(rf"(?<![а-яё]){re.escape(ru)}(?![а-яё])", low):
            found.add(canon)
    if RU_DETAINED_VERB_RE.search(low):
        found.add("detained")
    return found


# The same state as prose rather than as a card name.
EN_DETAINED_VERB_RE = re.compile(r"\b(?:are|is|am|was|were|be)\s+detained\b", re.IGNORECASE)


def load_props(path):
    out = {}
    for line in path.read_bytes().decode("utf-8").replace("\r\n", "\n").split("\n"):
        s = line.strip()
        if s and not s.startswith("#") and "=" in s:
            k, _, v = s.partition("=")
            out[k.strip()] = v.strip()
    return out


def load_translations(deck):
    path = TRANS_DIR / f"{deck}.py"
    if not path.exists():
        return {}
    spec = importlib.util.spec_from_file_location(f"tr_{deck}", path)
    mod = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(mod)
    return dict(getattr(mod, "TRANSLATIONS", {}))


def main():
    decks = sys.argv[1:] or [p.stem for p in sorted(TRANS_DIR.glob("*.py"))]
    ru = load_props(RESOURCES / "cards_ru.properties")

    total = 0
    problems = 0

    for deck in decks:
        tr = load_translations(deck)
        if not tr:
            print(f"{deck}: no translations")
            continue

        # A search_<ancientone> file still belongs to the `search` deck scope.
        scope_name = "search" if deck.startswith("search_") else deck
        scope = {k: v for k, v in ru.items() if k.startswith(f"card.{scope_name}.")}
        print(f"\n=== {deck}: {len(tr)}/{len(scope)} keys ===")

        missing = sorted(set(scope) - set(tr))
        if missing and deck == scope_name:
            print(f"  missing {len(missing)}: {[m.split('.',2)[-1] for m in missing[:6]]}")
            problems += len(missing)

        unknown = sorted(set(tr) - set(ru))
        if unknown:
            print(f"  UNKNOWN keys: {unknown}")
            problems += len(unknown)

        for key, en in tr.items():
            if key not in scope:
                continue
            src = scope[key]

            # Skill checks must match exactly, modifier included.
            src_checks = sorted(CHECK_RE.findall(src.lower()))
            en_checks = sorted(CHECK_RE.findall(en.lower()))
            if src_checks != en_checks:
                print(f"  CHECK MISMATCH {key}")
                print(f"     ru={src_checks}")
                print(f"     en={en_checks}")
                problems += 1

            # Game-state numbers must match as a multiset (count + kind of effect).
            src_eff = canonical_ru_effects(src)
            en_eff = canonical_en_effects(en)
            if src_eff != en_eff:
                print(f"  EFFECT MISMATCH {key}")
                print(f"     ru={src_eff}")
                print(f"     en={en_eff}")
                problems += 1

            # Named conditions must be the canonical ones, and every one the Russian
            # names must appear in the English.
            src_cond = ru_conditions(src)
            # Word-bound the English side too: "you are detained" is prose, and must not
            # be read as the Detained Condition card.
            en_cond = set()
            # Multi-word canonical names appear in prose with spaces ("Dark Pact"), so the
            # candidates are both the raw name and its space-separated rendering. The
            # longest name wins, so "Back Injury" does not also register the generic
            # `injury` card it contains.
            for c in sorted((CANONICAL_CONDITIONS | CONDITION_CATEGORIES),
                            key=len, reverse=True):
                if any(c != other and c in other for other in en_cond):
                    continue
                for spelling in (c, c.replace("_", " ")):
                    for m in re.finditer(rf"(?<![A-Za-z]){re.escape(spelling)}(?![A-Za-z])",
                                         en, re.IGNORECASE):
                        # Quoted text is excluded, because an inscription reading
                        # "Cursed be he..." is prose, not a card.
                        start = en.rfind('"', 0, m.start())
                        end = en.find('"', m.start())
                        if not (start != -1 and end != -1):
                            en_cond.add(c)
                            break
                    if c in en_cond:
                        break
            if EN_DETAINED_VERB_RE.search(en):
                en_cond.add("detained")
            if src_cond != en_cond:
                print(f"  CONDITION MISMATCH {key}: ru={sorted(src_cond)} en={sorted(en_cond)}")
                problems += 1
            else:
                # Flag condition names that are not canonical. A multi-word name such as
                # "Leg Injury" must be caught too, so scan the whole capitalised run.
                for m in re.finditer(r"((?:[A-Z][A-Za-z_]*\s+)+)Condition\b", en):
                    phrase = m.group(1).strip()
                    words = [w.lower() for w in phrase.split()]
                    if len(words) == 1 and words[0] in ("a", "an", "the"):
                        continue
                    # Compare the whole phrase with underscores flattened, so the canonical
                    # `back_injury` / `dark_pact` / `internal_injury` names accept their
                    # natural prose renderings "Back Injury", "Dark Pact", "Internal Injury".
                    normalized = phrase.lower().replace("_", " ").strip()
                    allowed = {c.replace("_", " ") for c in
                               (CANONICAL_CONDITIONS | CONDITION_CATEGORIES)}
                    if normalized not in allowed:
                        print(f"  NON-CANONICAL condition name in {key}: '{phrase}'")
                        problems += 1

            # Cyrillic left in the English text is always a bug.
            if re.search(r"[\u0400-\u04ff]", en):
                print(f"  CYRILLIC IN EN {key}")
                problems += 1

            total += 1

    print(f"\nchecked {total} translations, {problems} problem(s)")
    return 1 if problems else 0


if __name__ == "__main__":
    sys.exit(main())