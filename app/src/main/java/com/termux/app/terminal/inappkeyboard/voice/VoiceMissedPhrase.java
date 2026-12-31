package com.termux.app.terminal.inappkeyboard.voice;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

/**
 * What becomes of a dictation when a phrase could not be turned into text: one missed phrase leaves
 * {@link VoiceTextSanitizer#GAP} in the text and the dictation goes on; a second in a row, or a refusal
 * that would come again, ends it. Used from the session's single STT thread; {@link #open} is read when
 * that thread has nothing left to do.
 */
final class VoiceMissedPhrase {
    /** The phrase before this one failed, and nothing has been heard since. */
    @Nullable private volatile VoiceInputSession.Failure open;
    /** The gap is still to be marked: there was no text for it to stand after. */
    private boolean owed;
    private boolean anyText;

    /** What to put in the text for a phrase that failed, or null when the dictation has to end. */
    @Nullable
    String missed(@NonNull VoiceInputSession.Failure failure) {
        boolean again = open != null || failure.lasting;
        open = failure;
        if (again) return null;
        if (anyText) return VoiceTextSanitizer.GAP;
        owed = true;
        return "";
    }

    /** {@code text} of a phrase that was heard (empty when it was no speech), with the gap it follows. */
    @NonNull
    String heard(@NonNull String text) {
        open = null;
        if (text.isEmpty()) return text;
        anyText = true;
        if (!owed) return text;
        owed = false;
        return VoiceTextSanitizer.GAP + " " + text;
    }

    /** The failure of the last phrase, if that is how it ended. */
    @Nullable
    VoiceInputSession.Failure open() {
        return open;
    }
}
