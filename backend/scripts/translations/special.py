# Stylized English translation: Special encounter deck (Cthulhu / Yog-Sothoth finales).
# Mechanical vocabulary kept literal: "place 1 Elder token on the current Mystery",
# "you are devoured", "increase Doom by 1", "discard 1 spell", minimum-dice rules.
# See america.py for the condition-name convention.

TRANSLATIONS = {
    "card.special.special.cthulhu.contact01.any":
        "At the very summit of the island you found a gigantic stone door bearing the image "
        "of a dreadful dragon-like being. Unfathomable symbols are carved along its edge. "
        "Some of them you have met before in books (lore-1).",

    "card.special.special.cthulhu.contact01.any.fail":
        "Somewhere beyond the enormous door there comes a deafening splash. The ground "
        "shakes beneath the tread of a colossal being: increase Doom by 1.",

    "card.special.special.cthulhu.contact01.any.pass":
        "Above the door you notice a stone that could come crashing down at any moment. You "
        "ask one of your companions to secure it carefully (influence-1). If you pass, he "
        "does as you ask: place 1 Elder token on the current Mystery. If you fail, the stone "
        "falls with a crash: go to the fail result.",

    "card.special.special.cthulhu.contact02.any":
        "Approaching an island that appears on no map, you hear a cannon shot and feel the "
        "deck shudder. Your ship is going down, and the only way to survive is to take the "
        "crew of the Alert, the yacht that fired on you, in a boarding action (strength-1).",

    "card.special.special.cthulhu.contact02.any.fail":
        "The crew of the Alert kills every sailor aboard your ship and beats you senseless. "
        "You are bound and locked in a tiny cabin on the lower deck: gain a Detained "
        "Condition.",

    "card.special.special.cthulhu.contact02.any.pass":
        "You have taken a ship whose crew consisted of cultists maniacally devoted to "
        "Cthulhu. You leaf through their records in search of information about the island "
        "(observation-1). If you pass, you find a folder containing everything you wanted to "
        "know: place 1 Elder token on the current Mystery.",

    "card.special.special.cthulhu.contact03.any":
        "Having reached the slime-coated rocks, you enter the dead city of R'lyeh. Stone "
        "buildings surround you, built of enormous green blocks laid at non-Euclidean "
        "angles. These incomprehensible structures threaten to damage your mind "
        "(observation-1).",

    "card.special.special.cthulhu.contact03.any.fail":
        "Until this moment your life was a dream from which you have finally woken. Now you "
        "understand clearly that your true purpose is to serve Cthulhu: lose 3 Sanity.",

    "card.special.special.cthulhu.contact03.any.pass":
        "Trying to ignore the dizzying architecture of this place, you set about deciphering "
        "the hieroglyphs covering the walls of the surrounding houses (lore-1). If you pass, "
        "place 1 Elder token on the current Mystery.",

    "card.special.special.cthulhu.contact04.any":
        "Enormous flying creatures descend from the clouds. They are star spawn! With "
        "immeasurable fury they hurl themselves at you (strength-1).",

    "card.special.special.cthulhu.contact04.any.fail":
        "The star spawn dash you against the rocks. You have no chance of withstanding such "
        "might: lose 3 Health.",

    "card.special.special.cthulhu.contact04.any.pass":
        "Having survived the attack, you hide in a small cave. You await your fate, "
        "listening to blood-curdling cries (will-1). If you pass, they finally fall silent: "
        "place 1 Elder token on the current Mystery. If you fail, the shrieks of the winged "
        "creatures fill your mind with dreadful images: gain a Hallucinations Condition.",

    "card.special.special.cthulhu.contact05.any":
        "Hundreds of Deep Ones rise from the water and crawl up the green stones. From "
        "cover you watch as their priest conducts an exotic rite (observation-1).",

    "card.special.special.cthulhu.contact05.any.fail":
        "From a loud croaking you realise that one of the Deep Ones has spotted you. "
        "Monstrous fish-like beings attack you from every side: lose 3 Health.",

    "card.special.special.cthulhu.contact05.any.pass":
        "Though you cannot make out the words, the rite reminds you of a ritual from human "
        "cults (lore-1). If you pass, you work out when all the creatures must close their "
        "eyes, and use the moment to escape: place 1 Elder token on the current Mystery. If "
        "you fail, you chose the wrong moment: go to the fail result.",

    "card.special.special.cthulhu.contact06.any":
        "You recognise the unearthly city from your dream: lose 1 Sanity. You recall the "
        "details of the dream to find your bearings (observation-1).",

    "card.special.special.cthulhu.contact06.any.fail":
        "You lose your way and tumble down a long stone slope: gain an Injury Condition. "
        "Getting to your feet, you realise that someone is here: spawn 1 monster in your "
        "location.",

    "card.special.special.cthulhu.contact06.any.pass":
        "You have found a hidden room whose walls are covered in hieroglyphs. Some of them "
        "seem familiar (lore-1). If you pass, you read of how the Elder Things imprisoned "
        "Cthulhu in this city: place 1 Elder token on the current Mystery. If you fail, the "
        "symbols eat into your subconscious: gain a Paranoia Condition.",

    "card.special.special.yog.contact01.any":
        "A mass of spheres, maws and tentacles bursts through the portal. A monstrous mind "
        "searches your soul for traces of corruption. If you have a Dark Pact Condition, you "
        "are devoured. Otherwise your mind fills with forbidden knowledge (lore-1).",

    "card.special.special.yog.contact01.any.fail":
        "Unable to contain the absolute knowledge of all places and all times, you dissolve "
        "into atoms in a blinding flash. You are devoured.",

    "card.special.special.yog.contact01.any.pass":
        "You keep command of your mind. Studying the images the Lurker revealed to you, you "
        "look for a way to imprison him between dimensions (lore). If you pass, you may "
        "discard 1 spell to place 1 Elder token on Yog-Sothoth's sheet. If you fail (or if "
        "you did not discard a spell), lose 3 Sanity.",

    "card.special.special.yog.contact02.any":
        "At the Last Gate stands a tall figure clothed in grey matter. It is Umr at-Tawil, "
        "avatar of Yog-Sothoth, and his thoughts thunder in your head. He warns you not to "
        "go on if you are afraid (will-1).",

    "card.special.special.yog.contact02.any.fail":
        "Umr at-Tawil raises a metal sphere radiating powerful beams of energy. The "
        "pulsations pierce you to the marrow, tearing your body apart. You are devoured.",

    "card.special.special.yog.contact02.any.pass":
        "Umr at-Tawil leads you to Yog-Sothoth (influence). You may spend any number of "
        "Clues to add 1 success to the check result for each. If you have 3 or more "
        "successes, you are released: place 1 Elder token on Yog-Sothoth's sheet. Otherwise "
        "the Lurker threatens to imprison you on the planet Yaddith: lose 3 Sanity.",

    "card.special.special.yog.contact03.any":
        "Kara Sanford stands on a mountain top in a vortex dimension of his own creation. He "
        "claims that the Silver Twilight Lodge made him a god by subjugating the power of "
        "Yog-Sothoth. You suspect, however, that most of what you see is illusion "
        "(observation-1).",

    "card.special.special.yog.contact03.any.fail":
        "You open your mouth to persuade Sanford to stop, but instead you speak a spell that "
        "binds you forever to the Silver Twilight Lodge. You are devoured.",

    "card.special.special.yog.contact03.any.pass":
        "You hurl yourself at Sanford (strength). You may spend any amount of Sanity to roll "
        "1 additional die for each Sanity spent. If you have 3 or more successes, you have "
        "overcome the sorcerer: place 1 Elder token on Yog-Sothoth's sheet. Otherwise he "
        "manages to defend himself: gain a Cursed Condition.",

    "card.special.special.yog.contact04.any":
        "You feel Yog-Sothoth trying to erase your identity, filling your mind with absolute "
        "knowledge. You resist the vortex of energy that draws you forward, into the gate "
        "(will-1).",

    "card.special.special.yog.contact04.any.fail":
        "You know the gate. You are the gate. You are the key and the guardian of the gate. "
        "Past, present and future all meet in you. You are devoured.",

    "card.special.special.yog.contact04.any.pass":
        "So as not to be swallowed by forbidden knowledge, you recite a spell that cleanses "
        "memory (will). If you pass, you may gain an Amnesia Condition to place 1 Elder "
        "token on Yog-Sothoth's sheet. If you fail (or if you did not gain Amnesia), lose 3 "
        "Sanity.",

    "card.special.special.yog.contact05.any":
        "Despite reports of her death, the mad albino woman is alive. She stands at the "
        "gate, waiting for her offspring, the abominable Dunwich Horror, to speak its "
        "father's name. Catching sight of you, she speaks a spell, and you surround yourself "
        "with a protective barrier (will-1).",

    "card.special.special.yog.contact05.any.fail":
        "You are unable to defend yourself against the powerful enchantments: gain a Cursed "
        "Condition, a madness Condition and an Injury Condition.",

    "card.special.special.yog.contact05.any.pass":
        "The witch is astonished by your defence. Hoping to disconcert her further, you tell "
        "her that she is the last of the Whateley clan (influence). Roll 1 fewer die for "
        "each cultist on the board (minimum 1 die). If you pass, place 1 Elder token on "
        "Yog-Sothoth's sheet. If you fail, she sees through your deception: increase Doom by "
        "1.",

    "card.special.special.yog.contact06.any":
        "You see a circle of stones covered in magical runes. You understand that this is "
        "some test of your occult knowledge (lore-1).",

    "card.special.special.yog.contact06.any.fail":
        "Yog-Sothoth does not acknowledge you as a sorcerer and casts you out of the gate: "
        "gain 2 spells and a Dark Pact Condition.",

    "card.special.special.yog.contact06.any.pass":
        "You touch the runes in turn, proving that you know magic. Suddenly Yog-Sothoth "
        "invades your mind, wishing to subjugate it (will). Roll 1 fewer die for each spell "
        "you have (minimum 1 die). If you pass, place 1 Elder token on Yog-Sothoth's sheet. "
        "If you fail, lose 3 Sanity.",
}