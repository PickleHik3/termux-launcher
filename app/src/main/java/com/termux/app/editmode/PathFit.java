package com.termux.app.editmode;

import androidx.annotation.NonNull;

/**
 * Fits the selection's path ({@code Home › Dock › Jump}) to the room the bar gives it: when it is
 * too wide whole parent names go from the left and a mark stands for them ({@code … › Dock › Jump}).
 * The current name is always kept whole; one that alone does not fit is cut by its own ellipsis.
 * Pure, in whatever unit the widths share.
 */
final class PathFit {

    private PathFit() {}

    /**
     * The index of the first name shown. {@code names[i]} is name i's width and {@code separator}
     * the width of the mark before a name (its padding included); {@code mark} is the width of the
     * "…" that stands for dropped parents. 0 when everything fits; the last index when only the
     * current name can stay.
     */
    static int firstShown(@NonNull float[] names, float separator, float mark, float available) {
        int last = names.length - 1;
        if (last <= 0) return 0;
        float total = names[0];
        for (int i = 1; i <= last; i++) total += separator + names[i];
        if (total <= available) return 0;
        // Dropping parents 0..k-1 leaves: mark, separator, name k, then the rest.
        float tail = names[last];
        int first = last;
        for (int k = last - 1; k >= 1; k--) {
            float with = tail + separator + names[k];
            if (mark + separator + with > available) break;
            tail = with;
            first = k;
        }
        return first;
    }

    /** The path as it reads when shown from {@code first}: for tests and screen readers. */
    @NonNull
    static String shown(@NonNull String[] names, int first, @NonNull String mark, @NonNull String separator) {
        StringBuilder out = new StringBuilder();
        if (first > 0) out.append(mark).append(separator);
        for (int i = first; i < names.length; i++) {
            if (i > first) out.append(separator);
            out.append(names[i]);
        }
        return out.toString();
    }
}
