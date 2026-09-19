#!/usr/bin/env python3
"""Register ``namekey`` / ``textkey`` on every monster deck entry.

``monsters.properties`` and ``monsters_epic.properties`` hold machine data: a machine name
(``cultist``), the four statistics, and executable rule tokens. Prose lives in the language
bundles. This script wires the two together by adding, for every card:

    <prefix>.namekey=monster.<machine>.name
    <prefix>.textkey=monster.<machine>.text

Once present, ``MonsterService`` resolves the display name and card text through
``MessageResolver`` for the requested locale, so the same card reads Russian or English
without the rules file changing.

Idempotent and layout-preserving: lines are written in the same order and position as the
other fields, and existing keys are replaced rather than appended. UTF-8, no BOM, CRLF.
"""

from __future__ import annotations

import re
from pathlib import Path

RESOURCES = Path(__file__).resolve().parents[1] / "src" / "main" / "resources"
DECKS = ("monsters.properties", "monsters_epic.properties")


def machine_names(path: Path) -> dict[str, str]:
    """Map card prefix -> machine name, read from the deck itself."""
    text = path.read_bytes().decode("utf-8-sig")
    out: dict[str, str] = {}
    for match in re.finditer(r"^(monster\d+)\.name=(.*)$", text, re.MULTILINE):
        out[match.group(1)] = match.group(2).strip()
    return out


def wire(path: Path) -> int:
    raw = path.read_bytes()
    text = raw.decode("utf-8-sig").replace("\r\n", "\n")
    machine = machine_names(path)
    changed = 0

    for prefix, name in machine.items():
        if not name:
            continue
        lines = text.split("\n")
        out: list[str] = []
        inserted = 0
        for line in lines:
            out.append(line)
            if line.startswith(prefix + ".name="):
                for field, key in (("namekey", f"monster.{name}.name"),
                                   ("textkey", f"monster.{name}.text")):
                    wanted = f"{prefix}.{field}={key}"
                    if not any(l.startswith(prefix + f".{field}=") for l in lines):
                        out.append(wanted)
                        inserted += 1
        text = "\n".join(out)
        changed += inserted

    # Replace any existing namekey/textkey so a renamed card cannot keep a stale key.
    for prefix, name in machine.items():
        if not name:
            continue
        for field, key in (("namekey", f"monster.{name}.name"),
                           ("textkey", f"monster.{name}.text")):
            text = re.sub(r"^" + re.escape(prefix) + r"\." + field + r"=.*$",
                          f"{prefix}.{field}={key}", text, flags=re.MULTILINE)

    path.write_bytes(text.replace("\n", "\r\n").encode("utf-8"))
    return changed


def main() -> None:
    for deck in DECKS:
        path = RESOURCES / deck
        added = wire(path)
        count = len(machine_names(path))
        print(f"{deck}: {count} cards, {added} key line(s) added")


if __name__ == "__main__":
    main()