package com.termux.app.controlbar;

import android.graphics.Path;
import android.os.Build;

import androidx.annotation.NonNull;

/**
 * The outline of one of two sheets that make one card: a top bar and the title line joined under it
 * ({@link TitleLine}). Where the line draws in shorter than the card's corner, the corner's arc runs
 * on into the bar, so each is the card's own round shape, cut where the two meet.
 */
final class JoinedCorner {

    private JoinedCorner() {}

    /** Whether Android cuts a view to such a shape (13 and later). */
    static final boolean CUTS = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU;

    /**
     * Writes into {@code out} the part from {@code top} to {@code bottom} of a card {@code width} wide
     * that runs from {@code cardTop} to {@code cardBottom} with corners of {@code radius}. {@code room}
     * is scratch.
     */
    static void cardPart(@NonNull Path out, @NonNull Path room, float width, float top, float bottom,
                         float cardTop, float cardBottom, float radius) {
        out.reset();
        out.addRoundRect(0f, cardTop, width, cardBottom, radius, radius, Path.Direction.CW);
        if (cardTop == top && cardBottom == bottom) return;
        room.reset();
        room.addRect(0f, top, width, bottom, Path.Direction.CW);
        out.op(room, Path.Op.INTERSECT);
    }
}
