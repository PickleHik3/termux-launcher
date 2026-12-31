package com.termux.app.chrome;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.wall.LayeredPhotoLayers;
import com.termux.app.wall.WallCanvas;

/**
 * How a wallpaper's stored framing is shown (ADR 0047, ADR 0097): which margins its canvas needs, and how a photo gets
 * the room that every place needs beside and below its home view. Home, the Layered cut and the framing step ask here,
 * so they cannot disagree about a picture.
 *
 * <p>Pure: the caller reads the kind (which wallpaper is active) and whether the wallpaper moves, and passes them in.</p>
 */
public final class HomeViewPolicy {

    /** What the wallpaper on Home is, as far as its framing goes. */
    public enum Kind {
        /** A photo; the only kind that is given room. */
        PLAIN_PHOTO,
        /** A photo cut into layers for its own canvas; its framing is the cut's. */
        LAYERED_PHOTO,
        /** A video's or a shader's still: its framing is its own. */
        STILL
    }

    private static final WallCanvas.MarginRule LAYERED_MARGINS = LayeredPhotoLayers::marginsInto;

    private HomeViewPolicy() {}

    /**
     * The kind of the wallpaper in use: a Layered photo when one is active, a still when a shader
     * or video moves, else a plain photo.
     */
    @NonNull
    public static Kind kindOf(boolean layeredPhotoActive, boolean sceneMoves) {
        if (layeredPhotoActive) return Kind.LAYERED_PHOTO;
        return sceneMoves ? Kind.STILL : Kind.PLAIN_PHOTO;
    }

    /** The margins the canvas keeps for {@code kind}'s layers; null when it keeps none. */
    @Nullable
    public static WallCanvas.MarginRule marginRule(@NonNull Kind kind) {
        return kind == Kind.LAYERED_PHOTO ? LAYERED_MARGINS : null;
    }

    /**
     * {@code record}, the framing as it is stored, as Home shows it: with the room every place needs
     * ({@link WallCanvas#roomInto}), for a plain photo that {@code moves} (Parallax on, the screen upright). The part its first page showed
     * stands in for a missing one. The same instance (null included) where nothing changes. What is stored stays the
     * user's: where it does not move it is shown as they framed it. A Layered photo is cut with its room, and a still has its own.
     */
    @Nullable
    public static WallCanvasRecord shown(@NonNull Kind kind, boolean moves, @Nullable WallCanvasRecord record,
                                         int width, int height, int screenShortPx, int screenLongPx) {
        if (kind != Kind.PLAIN_PHOTO || !moves || width <= 0 || height <= 0) return record;
        int[] home = new int[4];
        if (record != null) {
            System.arraycopy(record.home, 0, home, 0, 4);
        } else {
            WallCanvas.legacyHomeInto(width, height, screenShortPx, screenLongPx, new float[4], home);
        }
        int[] roomy = new int[4];
        if (!WallCanvas.roomInto(width, height, home, roomy)) return record;
        WallCanvasRecord next = record == null ? new WallCanvasRecord(width, height, roomy, 0, 0, null)
            : new WallCanvasRecord(record.pictureWidth, record.pictureHeight, roomy, record.photoWidth,
                record.photoHeight, record.source);
        return next.fits(width, height) ? next : record;
    }
}
