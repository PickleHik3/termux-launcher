package com.termux.app.tiling.desktop;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

/** Which shape the Workspace cursor takes from what lies under it (Workspace Trackpad mode). */
final class CursorShapePolicy {

    /** What a window shows, as far as the cursor cares. */
    enum Content { TERMINAL, LINUX, OTHER }

    private CursorShapePolicy() {}

    /**
     * @param part     the part under the cursor ({@link CursorTarget.Part})
     * @param onHandle over a header, whether the cursor is on its drag handle
     * @param content  the window's content, over a window
     * @param overLink over a terminal's body, whether a link lies under the cursor
     * @param client   over a Linux window, the shape its client asked for, or null
     * @param carrying a window is being carried
     * @param pressed  the left button is held
     */
    @NonNull
    static CursorShape choose(@NonNull CursorTarget.Part part, boolean onHandle, @NonNull Content content,
                              boolean overLink, @Nullable CursorShape client, boolean carrying, boolean pressed) {
        if (carrying) return CursorShape.GRABBING;
        CursorShape shape;
        switch (part) {
            case GAP_EW:
                return CursorShape.RESIZE_EW;
            case GAP_NS:
                return CursorShape.RESIZE_NS;
            case HEADER:
                shape = onHandle ? CursorShape.GRAB : CursorShape.DEFAULT;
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
