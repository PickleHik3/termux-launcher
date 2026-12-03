package com.termux.app.controlbar.dock.editor;

import androidx.annotation.NonNull;

import java.util.List;

/**
 * The words said after "Add them to the Dock": how many keys came over and, when some did not or
 * there was no room, that and why. The sentences come from the host's {@link Phrases} (the
 * strings); this picks and joins them. Pure.
 */
final class DockEditorImportNotice {

    /** How many left-out keys are named before the list ends with an ellipsis. */
    static final int MAX_LISTED = 6;

    /** The sentences, from the app's strings. */
    interface Phrases {
        /** "Added 12 keys to the Terminal layout." */
        @NonNull String added(int count);
        /** "Left out, the Dock has no button for: %s." */
        @NonNull String leftOut(@NonNull String keys);
        /** "The Terminal layout has no room for another row. Nothing was added." */
        @NonNull String noRoom();
        /** "There were no keys to add." */
        @NonNull String nothing();
    }

    private DockEditorImportNotice() {}

    @NonNull
    static String of(@NonNull Phrases phrases, int added, @NonNull List<String> leftOut, boolean noRoom) {
        if (noRoom) return phrases.noRoom();
        StringBuilder out = new StringBuilder();
        if (added > 0) out.append(phrases.added(added));
        if (!leftOut.isEmpty()) {
            if (out.length() > 0) out.append(' ');
            out.append(phrases.leftOut(listed(leftOut)));
        }
        return out.length() == 0 ? phrases.nothing() : out.toString();
    }

    @NonNull
    private static String listed(@NonNull List<String> keys) {
        StringBuilder out = new StringBuilder();
        for (int i = 0; i < keys.size() && i < MAX_LISTED; i++) {
            if (i > 0) out.append(", ");
            out.append(keys.get(i));
        }
        if (keys.size() > MAX_LISTED) out.append(", …");
        return out.toString();
    }
}
