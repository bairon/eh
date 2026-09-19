#!/usr/bin/env python3
"""Append monster card localization keys to cards_ru.properties / cards_en.properties.

Monster cards previously carried no name or rules text at all, so the engine knew only a
machine name (``cultist``) and a handful of executable tokens. This script writes the
player-facing layer for both languages:

* ``monster.<machine>.name``  — display name
* ``monster.<machine>.text``  — the card's rules text

and the deck entries reference them via ``namekey`` / ``textkey``, so ``MonsterService``
resolves prose through ``MessageResolver`` exactly like every other card.

Idempotent: existing keys are replaced, never duplicated.
Encoding contract for these bundles: UTF-8, no BOM, CRLF line endings.
"""

from __future__ import annotations

import re
from pathlib import Path

RESOURCES = Path(__file__).resolve().parents[1] / "src" / "main" / "resources"

# Card text. Russian matches the scans shipped with the project; English mirrors it.
# "Special:" holds the passive ability, "Reckoning:" the Reckoning trigger, and
# "On defeat:" / "Spawn:" the remaining clauses, matching how the card is printed.
TEXT = {
    "byakhee": {
        "ru": "Особое: если вы побеждаете Бьякхи, вы можете потерять 1 рассудок, "
              "чтобы переместиться на 3 локации.",
        "en": "Special: if you defeat the Byakhee, you may lose 1 Sanity to move up to "
              "3 locations.",
    },
    "cthonian": {
        "ru": "Появление: переместите этого монстра в Африку.",
        "en": "Spawn: move this monster to Africa.",
    },
    "cultist": {
        "ru": "Используйте информацию в графе «Культисты» на листе Древнего.",
        "en": "Use the information in the Cultists box on the Ancient One sheet.",
    },
    "dark_young": {
        "ru": "Расплата: бросьте 1 кубик. При результате 1–2 повысьте безыходность на 1.",
        "en": "Reckoning: roll 1 die. On a 1–2, increase Doom by 1.",
    },
    "deep_one": {
        "ru": "Расплата: бросьте 1 кубик. При результате 1–2 повысьте безыходность на 1.",
        "en": "Reckoning: roll 1 die. On a 1–2, increase Doom by 1.",
    },
    "elder_thing": {
        "ru": "Появление: переместите этого монстра в Антарктиду.",
        "en": "Spawn: move this monster to Antarctica.",
    },
    "star_vampire": {
        "ru": "Появление: переместите этого монстра в Тунгуску. "
              "После проверки силы бросьте 1 кубик. Если выпало 5 или 6, вы победили этого монстра.",
        "en": "Spawn: move this monster to Tunguska. "
              "After the Strength test, roll 1 die. On a 5 or 6, you have defeated this monster.",
    },
    "ghoul": {
        "ru": "Особое: если вы теряете здоровье в бою с Гулем, возьмите состояние «Паранойя».",
        "en": "Special: if you lose Health while fighting the Ghoul, gain a Paranoia Condition.",
    },
    "gnoph-keh": {
        "ru": "Появление: переместите этого монстра в Гималаи. "
              "Расплата: все сыщики в текущей локации теряют 1 здоровье.",
        "en": "Spawn: move this monster to the Himalayas. "
              "Reckoning: each investigator in the current location loses 1 Health.",
    },
    "goat-spawn": {
        "ru": "При победе: вы можете взять состояние «Тёмная сделка», чтобы сбросить любого монстра.",
        "en": "On defeat: you may gain a Dark Pact Condition to discard any monster.",
    },
    "hound_of_tindalos": {
        "ru": "Расплата: бросьте 1 кубик. При результате 1–2 ближайший сыщик "
              "перемещается на 1 локацию ближе к этому монстру.",
        "en": "Reckoning: roll 1 die. On a 1–2, the nearest investigator moves 1 location "
              "closer to this monster.",
    },
    "lloigor": {
        "ru": "Расплата: все сыщики в текущей или соседней локации "
              "теряют 1 здоровье и 1 рассудок.",
        "en": "Reckoning: each investigator in the current or an adjacent location loses "
              "1 Health and 1 Sanity.",
    },
    "maniac": {
        "ru": "Особое: если вы провалили проверку силы, можете сбросить 1 актив-союзника "
              "вместо того, чтобы терять здоровье. "
              "Победив этого монстра в ходе боевого контакта, возьмите актив «Топор».",
        "en": "Special: if you fail a Strength test, you may discard an Ally asset instead of "
              "losing Health. On defeating this monster during a combat encounter, gain an Axe asset.",
    },
    "mi_go": {
        "ru": "Расплата: переместите этого монстра в ближайшую локацию с уликой и сбросьте эту улику. "
              "Победив этого монстра в ходе боевого контакта, возьмите 1 артефакт.",
        "en": "Reckoning: move this monster to the nearest location with a Clue and discard that Clue. "
              "On defeating this monster during a combat encounter, gain 1 Artifact.",
    },
    "mummy": {
        "ru": "Расплата: все сыщики в текущей локации теряют 1 рассудок.",
        "en": "Reckoning: each investigator in the current location loses 1 Sanity.",
    },
    "riot": {
        "ru": "Расплата: все сыщики в текущей локации теряют 1 здоровье.",
        "en": "Reckoning: each investigator in the current location loses 1 Health.",
    },
    "serpent_people": {
        "ru": "Расплата: бросьте 1 кубик. При результате 1–2 повысьте безыходность на 1.",
        "en": "Reckoning: roll 1 die. On a 1–2, increase Doom by 1.",
    },
    "shoggoth": {
        "ru": "Расплата: этот монстр восстанавливает всё своё здоровье.",
        "en": "Reckoning: this monster recovers all of its Health.",
    },
    "skeleton": {
        "ru": "Расплата: восстановите здоровье этого монстра до предела.",
        "en": "Reckoning: recover this monster's Health to its maximum.",
    },
    "star_spawn": {
        "ru": "Расплата: бросьте 1 кубик. При результате 1–2 повысьте безыходность на 1.",
        "en": "Reckoning: roll 1 die. On a 1–2, increase Doom by 1.",
    },
    "ghost": {
        "ru": "Расплата: все сыщики в текущей локации теряют 1 рассудок.",
        "en": "Reckoning: each investigator in the current location loses 1 Sanity.",
    },
    "wraith": {
        "ru": "Расплата: все сыщики в текущей или соседней локации "
              "теряют 1 здоровье и 1 рассудок.",
        "en": "Reckoning: each investigator in the current or an adjacent location loses "
              "1 Health and 1 Sanity.",
    },
    "gug": {
        "ru": "Расплата: все сыщики в текущей локации теряют 1 здоровье.",
        "en": "Reckoning: each investigator in the current location loses 1 Health.",
    },
    "witch": {
        "ru": "Расплата: каждый сыщик с состоянием «Проклятие» теряет 1 здоровье.",
        "en": "Reckoning: each investigator with a Cursed Condition loses 1 Health.",
    },
    "nightgaunt": {
        "ru": "Расплата: бросьте 1 кубик. При результате 1–2 Найтгаунт перемещается "
              "на 1 локацию ближе к ближайшему сыщику; иначе он восстанавливает здоровье.",
        "en": "Reckoning: roll 1 die. On a 1–2 the Nightgaunt moves 1 location closer to "
              "the nearest investigator; otherwise it recovers Health.",
    },
    "warloc": {
        "ru": "Особое: если вы проваливаете проверку воли, потеряйте 1 здоровье. "
              "Расплата: бросьте 1 кубик. При результате 1–2 ближайший сыщик получает "
              "состояние «Проклятие».",
        "en": "Special: if you fail a Will test, lose 1 Health. "
              "Reckoning: roll 1 die. On a 1–2, the nearest investigator gains a Cursed Condition.",
    },
    "vampire": {
        "ru": "Расплата: все сыщики в текущей локации теряют 1 здоровье.",
        "en": "Reckoning: each investigator in the current location loses 1 Health.",
    },
    "epic_cthulhu": {
        "ru": "Особое: потерянный рассудок повышает безыходность на листе Древнего. "
              "Устойчивость равна числу сыщиков +3.",
        "en": "Special: Sanity lost raises Doom on the Ancient One sheet. "
              "Toughness equals the number of investigators +3.",
    },
    "epic_spinner_of_webs": {
        "ru": "Особое: если вы проваливаете проверку воли, не проверяйте силу. "
              "Устойчивость равна числу сыщиков +2.",
        "en": "Special: if you fail a Will test, do not test Strength. "
              "Toughness equals the number of investigators +2.",
    },
    "epic_ctylla": {
        "ru": "Расплата: устроить засаду ближайшему сыщику у моря. "
              "Устойчивость равна числу сыщиков +2.",
        "en": "Reckoning: ambush the nearest investigator at sea. "
              "Toughness equals the number of investigators +2.",
    },
    "epic_zombie_horde": {
        "ru": "Особое: если вы теряете здоровье, сбросьте 1 союзника. "
              "Расплата: бросьте 1 кубик. При результате 1–2 повысьте безыходность на 1.",
        "en": "Special: if you lose Health, discard 1 Ally. "
              "Reckoning: roll 1 die. On a 1–2, increase Doom by 1.",
    },
    "epic_dunwich_horror": {
        "ru": "Расплата: бросьте 1 кубик. Если результат меньше числа сыщиков, откройте врата. "
              "Устойчивость равна числу сыщиков +2.",
        "en": "Reckoning: roll 1 die. If the result is less than the number of investigators, "
              "open a gate. Toughness equals the number of investigators +2.",
    },
    "epic_tick_tock_men": {
        "ru": "Особое: вы можете потратить 1 улику, чтобы перебросить кубик. "
              "Устойчивость равна числу сыщиков +2.",
        "en": "Special: you may spend 1 Clue to reroll a die. "
              "Toughness equals the number of investigators +2.",
    },
    "epic_nug": {
        "ru": "Расплата: породите Гуля в этой локации. "
              "Устойчивость равна числу сыщиков +2.",
        "en": "Reckoning: spawn a Ghoul in this location. "
              "Toughness equals the number of investigators +2.",
    },
    "epic_wind_walker": {
        "ru": "Особое: перед проверкой воли потратьте 1 улику или потеряйте 1 здоровье "
              "и 1 рассудок. Устойчивость равна числу сыщиков +2.",
        "en": "Special: before the Will test, spend 1 Clue or lose 1 Health and 1 Sanity. "
              "Toughness equals the number of investigators +2.",
    },
    "epic_shub_niggurath": {
        "ru": "Особое: неуязвим, пока не решены 3 тайны. "
              "Устойчивость равна числу сыщиков +3.",
        "en": "Special: invulnerable until 3 Mysteries have been solved. "
              "Toughness equals the number of investigators +3.",
    },
}

# Display names, keyed by the machine name used in the deck files.
NAMES = {
    "byakhee": ("Бьякхи", "Byakhee"),
    "cthonian": ("Ктониец", "Cthonian"),
    "cultist": ("Культист", "Cultist"),
    "dark_young": ("Тёмный отпрыск", "Dark Young"),
    "deep_one": ("Глубинный житель", "Deep One"),
    "elder_thing": ("Древний", "Elder Thing"),
    "ghoul": ("Гуль", "Ghoul"),
    "gnoph-keh": ("Гноф-ке", "Gnoph-Keh"),
    "goat-spawn": ("Отпрыск козы", "Goat Spawn"),
    "hound_of_tindalos": ("Гончая Тиндалоса", "Hound of Tindalos"),
    "lloigor": ("Ллойгор", "Lloigor"),
    "maniac": ("Маньяк", "Maniac"),
    "mi_go": ("Ми-го", "Mi-Go"),
    "mummy": ("Мумия", "Mummy"),
    "riot": ("Бунт", "Riot"),
    "serpent_people": ("Змеелюди", "Serpent People"),
    "shoggoth": ("Шоггот", "Shoggoth"),
    "star_vampire": ("Сияние извне", "Star Vampire"),
    "skeleton": ("Скелет", "Skeleton"),
    "star_spawn": ("Звёздное отродье", "Star Spawn"),
    "ghost": ("Призрак", "Ghost"),
    "wraith": ("Дух", "Wraith"),
    "gug": ("Гуг", "Gug"),
    "witch": ("Ведьма", "Witch"),
    "nightgaunt": ("Найтгаунт", "Nightgaunt"),
    "warloc": ("Варлок", "Warlock"),
    "vampire": ("Вампир", "Vampire"),
    "epic_cthulhu": ("Ктулху", "Cthulhu"),
    "epic_spinner_of_webs": ("Атлаках-Нача", "Spinner of Webs"),
    "epic_ctylla": ("Ктилла", "Cthylla"),
    "epic_zombie_horde": ("Орда зомби", "Zombie Horde"),
    "epic_dunwich_horror": ("Данвичский ужас", "Dunwich Horror"),
    "epic_tick_tock_men": ("Люди-часы", "Tick-Tock Men"),
    "epic_nug": ("Нуг", "Nug"),
    "epic_wind_walker": ("Ходящий по ветру", "Wind-Walker"),
    "epic_shub_niggurath": ("Шуб-Ниггурат", "Shub-Niggurath"),
}


def append_block(path: Path, lines: list[str]) -> int:
    """Insert or replace ``lines`` in a bundle, keeping UTF-8/no-BOM/CRLF."""
    text = path.read_bytes().decode("utf-8-sig").replace("\r\n", "\n")
    text = text.rstrip("\n") + "\n"
    added = 0
    for line in lines:
        key = line.split("=", 1)[0]
        pattern = re.compile(r"^" + re.escape(key) + r"=.*$", re.MULTILINE)
        if pattern.search(text):
            text = pattern.sub(lambda _m, _l=line: _l, text)
        else:
            text += line + "\n"
            added += 1
    path.write_bytes((text.replace("\n", "\r\n")).encode("utf-8"))
    return added


def main() -> None:
    for lang, index in (("ru", 0), ("en", 1)):
        block: list[str] = ["", "# --- Monster cards ---"]
        for machine, names in sorted(NAMES.items()):
            block.append(f"monster.{machine}.name={names[index]}")
        for machine, texts in sorted(TEXT.items()):
            block.append(f"monster.{machine}.text={texts[lang]}")
        target = RESOURCES / f"cards_{lang}.properties"
        added = append_block(target, block)
        print(f"cards_{lang}.properties: {added} new, {len(block) - 1} total")


if __name__ == "__main__":
    main()