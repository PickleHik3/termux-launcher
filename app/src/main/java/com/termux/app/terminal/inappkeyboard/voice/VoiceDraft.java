package com.termux.app.terminal.inappkeyboard.voice;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

/**
 * The words of the phrase still being spoken, heard again every half second while it grows. The start
 * that two hearings in a row agree on is taken as settled; the rest may still change. Used from the
 * session's single STT thread.
 */
final class VoiceDraft {
    /** From this much of a phrase on, the language its words were heard in is kept until the phrase closes. */
    static final int SURE_MS = 2_000;

    private int phrase = -1;
    @NonNull private String text = "";
    private int settled;
    @Nullable private String voice;

    /** The one voice to hear {@code phrase} with, or null to listen for every language. */
    @Nullable
    String voiceFor(int phrase) {
        return this.phrase == phrase ? voice : null;
    }

    /** {@code now} was heard, in {@code voice}, in the first {@code ms} of {@code phrase}; returns how much of it is settled. */
    int heard(int phrase, @NonNull String now, @Nullable String voice, long ms) {
        String before = this.phrase == phrase ? text : "";
        this.phrase = phrase;
        text = now;
        this.voice = ms >= SURE_MS ? voice : null;
        settled = agreed(before, now);
        return settled;
    }

    /** The words of {@code phrase} that are settled, for when the phrase itself cannot be heard. */
    @NonNull
    String settledOf(int phrase) {
        return this.phrase == phrase ? text.substring(0, settled).trim() : "";
    }

    /** The length of the start {@code before} and {@code now} share, cut back to whole words where words have spaces. */
    static int agreed(@NonNull String before, @NonNull String now) {
        int end = 0;
        int most = Math.min(before.length(), now.length());
        while (end < most && before.charAt(end) == now.charAt(end)) end++;
        if (end > 0 && end < now.length() && Character.isHighSurrogate(now.charAt(end - 1))) end--;
        if (end == now.length() || end == 0 || Character.isWhitespace(now.charAt(end))) return end;
        for (int at = end; at > 0; at--) {
            char c = now.charAt(at - 1);
            if (Character.isWhitespace(c)) return at - 1;
            if (writtenWithoutSpaces(c)) return at;
        }
        return 0;
    }

    private static boolean writtenWithoutSpaces(char c) {
        switch (Character.UnicodeScript.of(c)) {
            case HAN: case HIRAGANA: case KATAKANA: case THAI: case LAO: case KHMER: case MYANMAR: return true;
            default: return false;
        }
    }
}
