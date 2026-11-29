package com.termux.app.tiling.desktop;

import androidx.annotation.NonNull;

/**
 * How a tab group's tabs share the width of its window's top bar. Pure: the bar applies the
 * answer, and asks again whenever the width, the tabs or the shown one change (a resize drag, a
 * halve, a column added).
 *
 * <p>As the width shrinks: every tab shows its glyph and title, the tabs sharing the width
 * equally ({@link Mode#FULL}); then glyphs only, still sharing it, the shown tab keeping its title
 * while the others' glyphs leave it room ({@link Mode#GLYPH}); then the shown tab and its
 * neighbours as glyphs and a "+N" tab for the rest, which opens the group's tab list
 * ({@link Mode#HIDDEN} for those left out).
 */
final class TabStripLayout {

    enum Mode {
        /** Glyph and title, the title on one line and cut short with an ellipsis. */
        FULL,
        /** Glyph alone. */
        GLYPH,
        /** Not in the bar: reached through the "+N" tab's list. */
        HIDDEN
    }

    /** The narrowest tab that holds its glyph, in dp. */
    static final float GLYPH_TAB_DP = 32f;
    /** The least room a title needs beside its glyph to show a few letters, in dp at 1× text. */
    static final float TITLE_ROOM_DP = 40f;
    /** A tab's title size, in sp. */
    static final float TEXT_SP = 12f;
    /** The largest a title grows with the font scale, in sp: past it the bar's height would cut it. */
    static final float TEXT_CAP_SP = 14f;

    /** One answer: each tab's mode and width, the tabs shown, and the "+N" tab. */
    static final class Fit {
        @NonNull final Mode[] modes;
        /** Each tab's width in px; 0 for a hidden tab. They and {@link #moreWidth} fill the width. */
        @NonNull final float[] widths;
        /** The first and last tab shown; first > last when there are none. */
        final int first;
        final int last;
        /** How many tabs the "+N" tab stands for; 0 when every tab shows. */
        final int more;
        /** The "+N" tab's width in px, after the last shown tab; 0 without it. */
        final float moreWidth;

        Fit(@NonNull Mode[] modes, @NonNull float[] widths, int first, int last, int more, float moreWidth) {
            this.modes = modes;
            this.widths = widths;
            this.first = first;
            this.last = last;
            this.more = more;
            this.moreWidth = moreWidth;
        }
    }

    private TabStripLayout() {}

    /** The title's scale against {@link #TEXT_SP}: the font scale, up to {@link #TEXT_CAP_SP}. */
    static float textScale(float fontScale) {
        float scale = fontScale > 0f ? fontScale : 1f;
        return Math.min(scale, TEXT_CAP_SP / TEXT_SP);
    }

    /**
     * The fit of {@code count} tabs, tab {@code shown} the one shown, in {@code widthPx} at
     * {@code density} and {@code fontScale}.
     */
    @NonNull
    static Fit of(float widthPx, int count, int shown, float density, float fontScale) {
        int n = Math.max(0, count);
        Mode[] modes = new Mode[n];
        float[] widths = new float[n];
        if (n == 0) return new Fit(modes, widths, 0, -1, 0, 0f);
        int lit = Math.max(0, Math.min(n - 1, shown));
        float width = Math.max(0f, widthPx);
        float glyph = GLYPH_TAB_DP * density;
        float full = glyph + TITLE_ROOM_DP * density * textScale(fontScale);
        float each = width / n;
        if (each >= full) {
            for (int i = 0; i < n; i++) {
                modes[i] = Mode.FULL;
                widths[i] = each;
            }
            return new Fit(modes, widths, 0, n - 1, 0, 0f);
        }
        if (each >= glyph || n == 1) {
            float rest = width - (n - 1) * glyph;
            boolean titled = n > 1 && rest >= full;
            for (int i = 0; i < n; i++) {
                if (titled) {
                    modes[i] = i == lit ? Mode.FULL : Mode.GLYPH;
                    widths[i] = i == lit ? rest : glyph;
                } else {
                    modes[i] = Mode.GLYPH;
                    widths[i] = each;
                }
            }
            return new Fit(modes, widths, 0, n - 1, 0, 0f);
        }
        // Too narrow for every glyph: the shown tab and its neighbours, and "+N" for the rest.
        float moreWidth = Math.min(width, glyph * Math.max(1f, textScale(fontScale)));
        int shownCount = (int) Math.floor((width - moreWidth) / glyph);
        shownCount = Math.max(1, Math.min(n - 1, shownCount));
        int first = Math.max(0, Math.min(n - shownCount, lit - (shownCount - 1) / 2));
        int last = first + shownCount - 1;
        float share = Math.max(0f, width - moreWidth) / shownCount;
        for (int i = 0; i < n; i++) {
            boolean in = i >= first && i <= last;
            modes[i] = in ? Mode.GLYPH : Mode.HIDDEN;
            widths[i] = in ? share : 0f;
        }
        return new Fit(modes, widths, first, last, n - shownCount, moreWidth);
    }
}
