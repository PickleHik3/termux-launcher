package com.termux.app.place;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.page.PageKind;
import com.termux.app.wall.PaneWallPolicy;

import java.util.List;

/**
 * Which two pages of Home's wall are on screen on one frame, and how far the wall is between
 * them. Read off the pixels, not off the page the wall has committed to: the commit at release
 * moves the current cell and the offset together by one page, and the screen shows the same two
 * pages the same way on either side of it.
 */
public final class WallFrame {

    /** The page on the left; {@link #fraction} is counted from it. */
    @NonNull public final PageKind left;
    /** The page on the right; the same as {@link #left} at rest and past an outer edge. */
    @NonNull public final PageKind right;
    /** How far the screen is from {@link #left} toward {@link #right}, 0 to 1. */
    public final float fraction;

    private WallFrame(@NonNull PageKind left, @NonNull PageKind right, float fraction) {
        this.left = left;
        this.right = right;
        this.fraction = fraction;
    }

    /**
     * The wall standing {@code offsetPx} from the rest of its cell {@code currentIndex}. The
     * offset is the wall's own ({@code PaneWallLayout#offsetPx}): positive while the pages sit to
     * the right of where they land. A drag past an outer page has no neighbour and stays on it.
     *
     * @param cells one page kind per cell, from left to right
     */
    @NonNull
    public static WallFrame at(@NonNull List<PageKind> cells, int currentIndex, float offsetPx,
                               int widthPx) {
        PageKind current = cells.get(currentIndex);
        if (widthPx <= 0 || offsetPx == 0f || Float.isNaN(offsetPx))
            return new WallFrame(current, current, 0f);
        // A page r places away sits at r * width + offset, so it is centred when r = -offset / width.
        float position = -offsetPx / widthPx;
        int near = (int) Math.floor(position);
        return new WallFrame(PaneWallPolicy.neighbourAt(cells, currentIndex, near, current),
            PaneWallPolicy.neighbourAt(cells, currentIndex, near + 1, current), position - near);
    }

    /** The page on screen beside {@code page}; null while {@code page} is alone. */
    @Nullable
    public PageKind besides(@NonNull PageKind page) {
        return right != page ? right : left != page ? left : null;
    }

    /** How far the wall has gone from {@code page} into the other, 0 to 1. */
    public float leaving(@NonNull PageKind page) {
        if (left == right) return left == page ? 0f : 1f;
        return left == page ? fraction : 1f - fraction;
    }

    /** Which way {@code page} slides out ({@link KeyboardRide#LEAVES_LEFT} or its opposite). */
    public int leavesDirection(@NonNull PageKind page) {
        if (left == right) return KeyboardRide.LEAVES_UNKNOWN;
        return left == page ? KeyboardRide.LEAVES_LEFT : KeyboardRide.LEAVES_RIGHT;
    }

    @NonNull @Override
    public String toString() {
        return left + "->" + right + " @" + fraction;
    }
}
