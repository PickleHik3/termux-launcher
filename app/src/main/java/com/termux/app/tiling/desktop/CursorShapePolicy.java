package com.termux.app.tiling.desktop;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

/**
 * Which shape the Workspace cursor takes from what lies under it (Workspace Trackpad mode), read
 * from the same {@link CursorTarget} answer a press goes by: the resize arrows over gaps and a
 * Float's corner, the move cross over a Float's strip and edges, the open hand over what a press
 * picks up (a pill, a tab, a tab bar's free space) and the closed one while it is held or carried.
 */
final class CursorShapePolicy {

    /** What a window shows, as far as the cursor cares. */
    enum Content { TERMINAL, LINUX, OTHER }

    private CursorShapePolicy() {}

    /**
     * @param part      the part under the cursor ({@link CursorTarget.Part})
     * @param grabbable over a header, whether a press there picks up (a tab or the grip: the pill, the bar's free space)
     * @param content   the window's content, over a window
     * @param overLink  over a terminal's body, whether a link lies under the cursor
     * @param client    over a Linux window, the shape its client asked for, or null
     * @param carrying  a window is being carried
     * @param pressed   the left button is held
     */
    @NonNull
    static CursorShape choose(@NonNull CursorTarget.Part part, boolean grabbable, @NonNull Content content,
                              boolean overLink, @Nullable CursorShape client, boolean carrying, boolean pressed) {
        if (carrying) return CursorShape.GRABBING;
        CursorShape shape;
        switch (part) {
            case GAP_EW:
                return CursorShape.RESIZE_EW;
            case GAP_NS:
                return CursorShape.RESIZE_NS;
            case FLOAT_CORNER:
                return CursorShape.RESIZE_NWSE;
            case FLOAT_EDGE:
                return CursorShape.MOVE;
            case HEADER:
                if (grabbable) return pressed ? CursorShape.GRABBING : CursorShape.GRAB;
                shape = CursorShape.DEFAULT;
                break;
            case BODY:
                if (content == Content.TERMINAL) shape = overLink ? CursorShape.LINK : CursorShape.TEXT;
                else if (content == Content.LINUX && client != null) shape = client;
                else shape = CursorShape.DEFAULT;
                break;
            default:
                shape = CursorShape.DEFAULT;
                break;
        }
        return pressed && shape == CursorShape.DEFAULT ? CursorShape.PRESSED : shape;
    }
}
