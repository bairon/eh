#!/usr/bin/env python3
"""Insert empty *.description= keys into rule config properties files."""

from __future__ import annotations

import re
from pathlib import Path

RESOURCES = Path(__file__).resolve().parents[1] / "src" / "main" / "resources"

RULE_FIELDS = {
    "description",
    "skill",
    "diceBonus",
    "successesRequired",
    "preRoll",
    "skipCheck",
    "optionalOffer",
    "optionalDecline",
    "optionalAcceptExtra",
    "onSuccess",
    "onFailure",
    "requiredSpace",
}

CONTACT_PREFIXES = (
    "rule.",
    "search.rule.",
    "special.",
)
CONTACT_SUFFIX = re.compile(
    r"^((?:search\.rule\.|special\.[\w.]+\.rule\.|(?:[\w.]+\.)?rule\.)[\w.]+?)\."
    r"(description(?:\.(?:pass|fail))?|"
    + "|".join(sorted(RULE_FIELDS - {"description"}, key=len, reverse=True))
    + r")="
)

MYTH_PREFIX = re.compile(r"^(myth\d{2})\.(id|name|description|intro)=")
MYST_PREFIX = re.compile(r"^(myst\d{2})\.(id|description|onplay)=")
COND_PREFIX = re.compile(r"^(condition\d{2})\.(id|description|name|classification)=")


def rule_prefix(key: str) -> str | None:
    m = CONTACT_SUFFIX.match(key)
    if not m:
        return None
    prefix, field = m.group(1), m.group(2)
    if field.startswith("description."):
        return None
    if field == "description":
        return prefix + "."
    if ".pass." in key or key.endswith(".pass." + field + "="):
        idx = key.index(".pass.")
        return key[: idx + len(".pass.")] 
    if ".fail." in key:
        idx = key.index(".fail.")
        return key[: idx + len(".fail.")]
    return prefix + "."


def parse_key_line(line: str) -> tuple[str, str] | None:
    s = line.strip()
    if not s or s.startswith("#") or "=" not in s:
        return None
    key, _, _ = s.partition("=")
    return key, line


def insert_contact_descriptions(lines: list[str]) -> list[str]:
    keys = set()
    for line in lines:
        parsed = parse_key_line(line)
        if parsed:
            keys.add(parsed[0])

    prefixes: set[str] = set()
    for key in keys:
        p = rule_prefix(key + "=")
        if p:
            prefixes.add(p)

    existing = {k for k in keys if k.endswith(".description") or ".description." in k}
    out: list[str] = []
    inserted: set[str] = set()

    for line in lines:
        parsed = parse_key_line(line)
        if parsed:
            key, _ = parsed
            p = rule_prefix(key + "=")
            if p and p not in inserted:
                desc_key = p.rstrip(".") + ".description"
                legacy_pass = p.rstrip(".") + ".description.pass"
                legacy_fail = p.rstrip(".") + ".description.fail"
                has_desc = (
                    desc_key in keys
                    or (p.endswith("pass.") and legacy_pass in keys)
                    or (p.endswith("fail.") and legacy_fail in keys)
                )
                if not has_desc:
                    indent = line[: len(line) - len(line.lstrip())]
                    out.append(f"{indent}{desc_key}=\n")
                    inserted.add(p)
        out.append(line)
    return out


def insert_numbered_descriptions(lines: list[str], pattern: re.Pattern[str], after_field: str) -> list[str]:
    keys = {parse_key_line(line)[0] for line in lines if parse_key_line(line)}
    out: list[str] = []
    pending: dict[str, bool] = {}

    for line in lines:
        parsed = parse_key_line(line)
        if parsed:
            key, _ = parsed
            m = pattern.match(key + "=")
            if m:
                block = m.group(1)
                field = m.group(2)
                if field == "description":
                    pending[block] = True
                elif field == after_field and block not in pending:
                    desc_key = f"{block}.description"
                    if desc_key not in keys:
                        indent = line[: len(line) - len(line.lstrip())]
                        out.append(f"{indent}{desc_key}=\n")
                    pending[block] = True
        out.append(line)
    return out


def process_file(path: Path, mode: str) -> bool:
    original = path.read_text(encoding="utf-8")
    lines = original.splitlines(keepends=True)
    if mode == "contact":
        updated = insert_contact_descriptions(lines)
    elif mode == "myth":
        updated = insert_numbered_descriptions(lines, MYTH_PREFIX, "name")
    elif mode == "myst":
        updated = insert_numbered_descriptions(lines, MYST_PREFIX, "id")
    elif mode == "cond":
        updated = insert_numbered_descriptions(lines, COND_PREFIX, "id")
    else:
        raise ValueError(mode)
    new_text = "".join(updated)
    if new_text != original:
        path.write_text(new_text, encoding="utf-8")
        return True
    return False


def main() -> None:
    contact_files = [
        "america_contacts.properties",
        "europe_contacts.properties",
        "asia_contacts.properties",
        "common_contacts.properties",
        "another_contacts.properties",
        "special_contacts.properties",
    ]
    changed = []
    for name in contact_files:
        p = RESOURCES / name
        if p.exists() and process_file(p, "contact"):
            changed.append(name)
    for name in ["mythos_green.properties", "mythos_yellow.properties", "mythos_blue.properties"]:
        p = RESOURCES / name
        if p.exists() and process_file(p, "myth"):
            changed.append(name)
    for name in ["mysteries.properties", "conditions.properties"]:
        p = RESOURCES / name
        if p.exists() and process_file(p, mode="myst" if "mysteries" in name else "cond"):
            changed.append(name)
    print("Updated:", ", ".join(changed) if changed else "(none)")


if __name__ == "__main__":
    main()
