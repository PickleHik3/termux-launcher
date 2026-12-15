package com.termux.app.chrome;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.wall.LayeredPhotoLayers;
import com.termux.app.wall.WallCanvas;

/**
 * The one rule for the reach a home view keeps and the margins around it (ADR 0047): for a
 * wallpaper kind and whether the Workspaces are below Home, how much picture is kept below the
 * home view, which margins its canvas needs, and whether a stored framing is re-fitted. The
 * framing step, edit mode's framer, the load-time re-fit, the Layered cut and the scene's drift
 * ask here instead of deciding for themselves, so they cannot disagree about a picture.
 *
 * <p>Pure: the caller reads the kind (which wallpaper is active) and whether the Workspaces are
 * below Home ({@code StackAxis#wallpaperDriftsDown}) and passes them in; the policy imports no
 * Workspaces package.</p>
 */
public final class HomeViewPolicy {

    /** What the wallpaper on Home is, as far as its framing goes. */
    public enum Kind {
        /** A photo shown as stored; the only kind that is re-fitted. */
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

    /**
     * The reach below the home view, in screens. A plain photo keeps the standard one while the
     * Workspaces are below Home (the wallpaper drifts down through it) and none beside. A Layered
     * photo's canvas keeps its own margins and no stack reach, and a still's framing is its own.
     */
    public static float reachBelow(@NonNull Kind kind, boolean workspacesBelow) {
        return kind == Kind.PLAIN_PHOTO && workspacesBelow
            ? WallCanvas.STANDARD_REACH_BELOW : 0f;
    }

    /** Whether a framing step gives its photo reach below the home view. */
    public static boolean framesReachBelow(boolean workspacesBelow) {
        return reachBelow(Kind.PLAIN_PHOTO, workspacesBelow) > 0f;
    }

    /**
     * The reach a shader drifts through when the stack moves it down, in screens. Only asked while
     * the drift is on, which is while the Workspaces are below Home.
     */
    public static float driftReachBelow() {
        return reachBelow(Kind.PLAIN_PHOTO, true);
    }

    /** The margins the canvas keeps for {@code kind}'s layers; null when it keeps none. */
    @Nullable
    public static WallCanvas.MarginRule marginRule(@NonNull Kind kind) {
        return kind == Kind.LAYERED_PHOTO ? LAYERED_MARGINS : null;
    }

    /**
     * Whether a stored framing of {@code kind} is re-fitted to the standard reach below: only a
     * plain photo, only while the Workspaces are below Home. Beside there is no reach below to
     * make room for, so a photo stays as it was framed; a Layered photo and a still are never
     * re-fitted, whichever way the Workspaces stand.
     */
    public static boolean refits(@NonNull Kind kind, boolean workspacesBelow) {
        return reachBelow(kind, workspacesBelow) > 0f;
    }

    /**
     * {@code record} as it should be shown: re-fitted when {@link #refits}, else the same
     * instance (null included).
     */
    @Nullable
    public static WallCanvasRecord shown(@NonNull Kind kind, boolean workspacesBelow,
                                         @Nullable WallCanvasRecord record, int width, int height,
                                         int screenShortPx, int screenLongPx,
                                         @NonNull float[] scratch) {
        if (!refits(kind, workspacesBelow)) return record;
        return WallCanvasRecord.refitted(record, width, height, screenShortPx, screenLongPx,
            scratch);
    }
}
