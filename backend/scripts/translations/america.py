# Stylized English translation: America contact deck.
#
# Mechanics preserved verbatim: skill checks and their modifiers, "gain N <token>",
# "lose N Sanity/Health", named Conditions, and "close this gate".
# `lore`/`will`/`observation`/`influence`/`strength` are the check types.
#
# Condition names follow the canonical `name=` values in conditions.properties:
#   amnesia, back_injury, bless, cursed, dark_pact, debt, detained,
#   hallucinations, injury, internal_injury, paranoia
# «Травма ноги» is an `injury` card; the shorthand leg_injury aliases onto it
# (ConditionService.CONDITION_NAME_ALIASES), so the prose names the real card.

TRANSLATIONS = {
    "card.america.contact01.arkham":
        "In the closed stacks of the Miskatonic University library you study an occult "
        "volume: gain 1 Incantation spell. You try to decipher the marginalia (lore). If "
        "you fail, the notes trigger strange visions: gain a Hallucinations Condition.",

    "card.america.contact01.buenosaires":
        "In an ancient catacomb you examine the devices the serpent people used in their "
        "scientific and magical experiments (lore). If you pass, you test the instruments "
        "on yourself: gain a Bless Condition. If you fail, the devices remain alien to "
        "your mind: lose 2 Sanity.",

    "card.america.contact01.sanfrancisco":
        "Inspector Jack Manion is gathering information about the secret societies of "
        "Chinatown. If you help him, he will teach you the fundamentals of police work in "
        "return: you may spend 1 Clue to improve (observation).",

    "card.america.contact02.arkham":
        "You dream of the old witch Cassia Mason sharing her power with you: gain 1 "
        "Incantation spell. In the morning you are gripped by the fear that one day the "
        "sinister crone will ask a favour in return (will+1). If you fail, gain a Paranoia "
        "Condition.",

    "card.america.contact02.buenosaires":
        "Having slipped into the sanctuary, you listen to the guttural chanting of the Deep "
        "Ones. Something in those chants sounds familiar (lore). If you pass, gain 1 Ritual "
        "spell. If you fail, it is nothing more than sinister noise: lose 1 Sanity.",

    "card.america.contact02.sanfrancisco":
        "In the tunnel you found the husk of a squid-like creature. The very sight of it "
        "makes you shudder (will-1). If you pass, you realise it is a chthonic horror, and "
        "scientists vie with one another to help you study it: improve 1 skill of your "
        "choice. If you fail, you flee down the tunnel without looking where you are going: "
        "gain an Injury Condition.",

    "card.america.contact03.arkham":
        "To test your knowledge, the members of the Silver Twilight Lodge invite you to "
        "solve a pair of riddles (lore+1). If you pass, they share their secrets with you: "
        "gain 1 spell.",

    "card.america.contact03.buenosaires":
        "The curator of the museum shows you a gold ornament raised from the seabed. "
        "Judging by the symbols covering the treasure, something is hidden inside it "
        "(lore+1). If you pass, you find a small scroll within: gain 1 spell. If you fail, "
        "you damage the exhibit and must cover the cost: gain a Debt Condition.",

    "card.america.contact03.sanfrancisco":
        "Meeting Hammett, a former Pinkerton detective, on the tram, you persuade him to "
        "share his experience with you (influence). If you pass, he agrees: improve "
        "(observation). If you fail, Hammett is too preoccupied with his financial troubles, "
        "and you decide to help his family: gain a Debt Condition.",

    "card.america.contact04.arkham":
        "A nameless patient at the sanatorium begs you to share what you have learned. You "
        "may spend 1 Clue. If you do, the patient unexpectedly begins to sing in a "
        "long-forgotten tongue: gain 1 Incantation spell.",

    "card.america.contact04.buenosaires":
        "A student who has worked with the university's copy of the Necronomicon offers to "
        "trade occult knowledge with you. You may spend 1 Clue to gain 1 Ritual spell.",

    "card.america.contact04.sanfrancisco":
        "On Alcatraz Island you speak with an inmate, a former soldier. He tells of how he "
        "deserted after an encounter with a dreadful creature (will). If you pass, he thanks "
        "you for believing him and blesses you: gain a Bless Condition. If you fail, his "
        "story is so terrible that you suffer a hysterical fit, and the guards isolate you: "
        "gain a Detained Condition.",

    "card.america.contact05.arkham":
        "Some ritual was performed in the Black Cave, but the cultists who carried it out "
        "are long gone. You search the cave for traces they left behind (observation). If "
        "you pass, you find scraps of parchment: gain 1 Incantation spell. If you fail, lose "
        "1 Health after striking a rock in the dark.",

    "card.america.contact05.buenosaires":
        "Aboard a ship laden with stolen antiquities, you study an ancient stone tablet: "
        "gain 1 Ritual spell. As you memorise the words of the spell, you feel yourself "
        "sinking into a trance (will). If you fail, you wake in the jail they threw you into "
        "for theft: gain a Detained Condition.",

    "card.america.contact05.sanfrancisco":
        "Accepting an invitation to Hearst Castle, you step into a world of comfort and "
        "luxury. You may stay a while to lodge here for a few days. If you do, you discover "
        "astonishing talents in yourself: improve 1 skill of your choice.",

    "card.america.contact06.arkham":
        "In the Old Magic Shoppe you discuss the finer points of the occult with Miriam "
        "Beecher (lore). If you pass, your knowledge impresses her, and she shows you a rare "
        "text: gain 1 Incantation spell. If you fail, you lose track of time and cannot "
        "rightly recall when you left: gain an Amnesia Condition.",

    "card.america.contact06.buenosaires":
        "The old woman warns that you have angered Yig, and teaches you protective chants: "
        "gain 1 Ritual spell. Taking the warning to heart, you begin gathering information "
        "about the ancient serpent god (lore). If you fail, you learn nothing: gain a "
        "Paranoia Condition.",

    "card.america.contact06.sanfrancisco":
        "Patrolling Chinatown, you have learned to notice the slightest signs of cultist "
        "activity. Improve (observation). You find their sanctuary, but to enter you must "
        "dispel the spell laid upon the door (lore). If you fail, the magic drains your "
        "strength: lose 1 Health and 1 Sanity.",

    "card.america.contact07.arkham":
        "The staff of the Arkham Historical Society take the trouble to show you their "
        "extensive collection of historical documents. You may stay a while to gain 2 "
        "spells.",

    "card.america.contact07.buenosaires":
        "At the hospital you met a bald old man with peeling skin and a hideous flat face. "
        "He speaks very slowly, but his tales of the days when he was a priest of the "
        "Father of Serpents captivate you. You may stay a while to gain 2 spells.",

    "card.america.contact07.sanfrancisco":
        "On assignment for the Examiner you spend the night in the mysterious Winchester "
        "House. Experts skilled at detecting the supernatural assist you: improve "
        "(observation). The legends about the building's history and its bizarre "
        "architecture put your nerves on edge (will-1). If you fail, lose 2 Sanity.",

    "card.america.contact08.arkham":
        "A fortune teller on Independence Square warns you of coming misfortune. You try to "
        "understand what she means (lore). If you pass, you become certain that you will "
        "ultimately survive: gain a Bless Condition. If you fail, you dread your own "
        "death: gain a Paranoia Condition.",

    "card.america.contact08.buenosaires":
        "The University of Buenos Aires holds a copy of the Necronomicon, but the librarian "
        "says he cannot release it at present. You try to convince him that you badly need "
        "the book (influence). If you pass, he relents and lets you glance through it: gain "
        "1 Ritual spell.",

    "card.america.contact08.sanfrancisco":
        "A writer by the name of Smith offers to let you read his work. His stories disturb "
        "you (will). If you pass, you grasp how the invisible world remains hidden from "
        "human eyes: improve (observation). If you fail, you are badly frightened: gain a "
        "madness Condition.",
}