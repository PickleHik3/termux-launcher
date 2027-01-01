package com.termux.app.terminal.inappkeyboard.voice;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

/**
 * What becomes of a dictation when a phrase could not be turned into text: one missed phrase leaves
 * the words that were certain while it was spoken and {@link VoiceTextSanitizer#GAP}, and the dictation
 * goes on; a second in a row, or a refusal that would come again, ends it. Used from the session's
 * single STT thread; {@link #toTell} is read when that thread has nothing left to do.
 */
final class VoiceMissedPhrase {
    /** The phrase before this one failed, and nothing has been heard since. */
    private boolean open;
    private boolean ends;
    /** The gap is still to be marked: there was no text for it to stand after. */
    private boolean owed;
    private boolean anyText;
    /** A failure the text shows nothing of, or that nothing has followed. */
    @Nullable private volatile VoiceInputSession.Failure untold;

    /** The text for a phrase that failed: {@code certain}, the words of it that were, and the gap. {@link #ends} is asked next. */
    @NonNull
    String missed(@NonNull VoiceInputSession.Failure failure, @NonNull String certain) {
        ends = open || failure.lasting;
        open = true;
        untold = failure;
        if (certain.isEmpty() && (ends || !anyText)) {
            owed = !anyText;
            return "";
        }
        String text = lead() + certain;
        owed = false;
        anyText = true;
        return ends ? text : certain.isEmpty() ? VoiceTextSanitizer.GAP : text + " " + VoiceTextSanitizer.GAP;
    }

    /** Whether the phrase that was just missed is the end of the dictation. */
    boolean ends() {
        return ends;
    }

    /** {@code text} of a phrase that was heard (empty when it was no speech), with the gap it follows. */
    @NonNull
    String heard(@NonNull String text) {
        open = false;
        if (text.isEmpty()) {
            if (!owed) untold = null;
            return text;
        }
        String whole = lead() + text;
        untold = null;
        owed = false;
        anyText = true;
        return whole;
    }

    /** What the card shows before the words that come next: the gap that is not in the text yet, with its space. */
    @NonNull
    String lead() {
        return owed ? VoiceTextSanitizer.GAP + " " : "";
    }

    /** The failure to tell of when the dictation is over: the last phrase's, or one that left no mark. */
    @Nullable
    VoiceInputSession.Failure toTell() {
        return untold;
    }
}
