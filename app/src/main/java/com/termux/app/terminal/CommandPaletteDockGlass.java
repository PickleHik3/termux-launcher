package com.termux.app.terminal;

import android.graphics.RectF;
import android.graphics.drawable.Drawable;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

/**
 * Where the Dock's glass stands under a palette that opens apart from the Dock (beside a rail):
 * the palette is the Dock's extension, so it wears the Dock's own glass (its Opacity, Blur, Tint
 * and rim; not its bend, whose pass would not fit a palette-sized picture's share of the Live
 * budget), on a view of its own clipped to the palette's animated frame.
 *
 * <p>The glass's bounds are not the frame: a glass whose bounds move re-plans its picture and its
 * bend, so they move only as a motion starts and ends. At rest they are the resting frame. While
 * the palette moves they hold every frame it passes through, opening and shutting alike (see
 * {@link #place}). Pure.</p>
 */
public final class CommandPaletteDockGlass {

    private CommandPaletteDockGlass() {}

    /**
     * Where the Dock's glass comes from: a palette host that has a Dock implements it beside
     * {@link CommandPaletteTrmxHost}, as {@link CommandPaletteTopRow} is.
     */
    public interface Source {
        /** The Dock's own glass for {@code anchor}, cut to {@code radiusPx}; null where there is none. */
        @Nullable
        Drawable dockGlass(@NonNull View anchor, float radiusPx);

        /** Lets go of the glass {@link #dockGlass} gave {@code anchor}. */
        void releaseDockGlass(@NonNull View anchor);
    }

    /**
     * The glass's bounds for this frame, into {@code held} (what it stood at, empty before the
     * first): {@code rest} once the palette has settled there ({@code atRest}); else what it held
     * grown to take in {@code rest} and the {@code frame} drawn now, and the {@code seed} it grows
     * from and shrinks to while it opens or shuts ({@code sprouting}). A motion's frames are blends
     * of those, so the box is laid out as the motion starts and again as it settles, and grows
     * past that only by a spring's overshoot. A height change alone leaves the seed out: the rim
     * stands at the box's edge, which must stay the palette's own. True when they changed.
     */
    static boolean place(@NonNull RectF held, @NonNull RectF frame, @NonNull RectF rest,
                         @NonNull RectF seed, boolean sprouting, boolean atRest) {
        float left = held.left;
        float top = held.top;
        float right = held.right;
        float bottom = held.bottom;
        // Whole pixels, nearest: a fraction of a spring never moves them.
        if (atRest || held.isEmpty()) {
            held.set(whole(rest));
        } else {
            held.union(whole(rest));
        }
        if (!atRest) {
            if (sprouting) held.union(whole(seed));
            held.union(whole(frame));
        }
        return held.left != left || held.top != top || held.right != right || held.bottom != bottom;
    }

    @NonNull
    private static RectF whole(@NonNull RectF rect) {
        return new RectF(Math.round(rect.left), Math.round(rect.top), Math.round(rect.right),
            Math.round(rect.bottom));
    }
}
