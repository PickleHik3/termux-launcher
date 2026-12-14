package com.termux.app.wall;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.terminal.PaneSurfaceStyle;

/**
 * The wall's fan-out to its {@link DressedPage}s. Each call takes the frames the wall holds
 * (null and non-dressed entries are skipped) and reaches every distinct one once: Home pages
 * share a frame, and a second dress of it would only measure again. Allocates nothing.
 */
final class DressedPages {

    private DressedPages() {}

    static void applyStyle(@NonNull Object[] frames, @Nullable PaneSurfaceStyle style) {
        for (int i = 0; i < frames.length; i++) {
            DressedPage page = firstTime(frames, i);
            if (page != null) page.applyStyle(style);
        }
    }

    static void setOutlineTravelAlpha(@NonNull Object[] frames, float alpha) {
        for (int i = 0; i < frames.length; i++) {
            DressedPage page = firstTime(frames, i);
            if (page != null) page.setOutlineTravelAlpha(alpha);
        }
    }

    /** {@code frames[i]} as a dressed page, or null when it is not one or an earlier entry is it. */
    @Nullable
    private static DressedPage firstTime(@NonNull Object[] frames, int i) {
        Object frame = frames[i];
        if (!(frame instanceof DressedPage)) return null;
        for (int j = 0; j < i; j++) if (frames[j] == frame) return null;
        return (DressedPage) frame;
    }
}
