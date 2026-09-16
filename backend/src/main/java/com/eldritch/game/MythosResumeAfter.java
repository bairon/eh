package com.eldritch.game;

import java.util.List;

/**
 * What to run after the current mythos text segment resumes.
 */
public enum MythosResumeAfter {
    NONE,
    /** After {@link MythosTextPhase#PROCESS_ON_ENTER} completes — apply ongoing text and place the process card. */
    PROCESS_ONGOING_AND_PLACE
}
