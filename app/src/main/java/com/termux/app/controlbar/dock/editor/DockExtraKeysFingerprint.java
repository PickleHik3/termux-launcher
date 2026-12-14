package com.termux.app.controlbar.dock.editor;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.controlbar.dock.DockExtraKeysSource;
import com.termux.shared.termux.extrakeys.ExtraKeyButton;
import com.termux.shared.termux.extrakeys.ExtraKeysInfo;

/**
 * A stable fingerprint of the extra keys the user wrote: the same lines always give the same text,
 * and a changed key, label or popup gives another. The editor remembers it to keep the "Your extra
 * keys" card hidden until the lines change. Pure.
 */
final class DockExtraKeysFingerprint {

    private DockExtraKeysFingerprint() {}

    /** The fingerprint of {@code pages}, or null when there are none. */
    @Nullable
    static String of(@Nullable DockExtraKeysSource.Pages pages) {
        if (pages == null) return null;
        StringBuilder text = new StringBuilder();
        append(text, pages.page1);
        text.append('#');
        append(text, pages.page2);
        return Integer.toHexString(text.toString().hashCode()) + "-" + text.length();
    }

    private static void append(@NonNull StringBuilder text, @Nullable ExtraKeysInfo page) {
        if (page == null) return;
        for (ExtraKeyButton[] row : page.getMatrix()) {
            for (ExtraKeyButton button : row) {
                append(text, button);
                text.append(',');
            }
            text.append(';');
        }
    }

    private static void append(@NonNull StringBuilder text, @Nullable ExtraKeyButton button) {
        if (button == null) return;
        text.append(button.getKey()).append(button.isMacro() ? "!" : "").append('|').append(button.getDisplay());
        ExtraKeyButton popup = button.getPopup();
        if (popup != null) {
            text.append('^');
            append(text, popup);
        }
    }
}
