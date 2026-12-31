package com.termux.app.chrome;

import android.content.Context;
import android.content.SharedPreferences;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.ReducedMotion;
import com.termux.app.chrome.scene.ShaderStore;
import com.termux.app.chrome.wallpaper.LayeredPhotoWallpaper;
import com.termux.app.wall.LayeredPhotoLayers;
import com.termux.app.wall.WallCanvas;
import com.termux.shared.termux.settings.preferences.TermuxAppSharedPreferences;

/**
 * How a wallpaper's stored framing is shown (ADR 0047, ADR 0097): which margins its canvas needs, and how a photo gets
 * the room that every place needs beside and below its home view. Home, the Layered cut and the framing step ask here,
 * so they cannot disagree about a picture.
 *
 * <p>What is stored stays as the user framed it; the shown view is worked out from it each time ({@link #shown}),
 * for a photo with layers as for one without. So neither the Parallax switch nor an update has to write it anew.</p>
 */
public final class HomeViewPolicy {

    /** What the wallpaper on Home is, as far as its framing goes. */
    public enum Kind {
        /** A photo. */
        PLAIN_PHOTO,
        /** A photo with layers (Depth effects): its room has margins for them too. */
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

    /** The kind of the wallpaper that {@code prefs}, the app's default preferences, say is Home's. */
    @NonNull
    public static Kind kindOf(@NonNull SharedPreferences prefs) {
        return kindOf(!LayeredPhotoWallpaper.activeId(prefs).isEmpty(), ShaderStore.readMotion(prefs).moves());
    }

    /**
     * Whether Home's wallpaper moves with the places while the phone is upright: Parallax is on, and Android's
     * animations are too. For whoever cuts a picture away from Home, which holds the same two answers itself.
     */
    public static boolean moves(@NonNull Context context) {
        TermuxAppSharedPreferences prefs = TermuxAppSharedPreferences.build(context, false);
        return (prefs == null || prefs.isWallpaperParallaxEnabled()) && !ReducedMotion.isEnabled(context);
    }

    /** The margins the canvas keeps for {@code kind}'s layers; null when it keeps none. */
    @Nullable
    public static WallCanvas.MarginRule marginRule(@NonNull Kind kind) {
        return kind == Kind.LAYERED_PHOTO ? LAYERED_MARGINS : null;
    }

    /**
     * {@code record}, the framing as it is stored, as Home shows it: with the room every place needs
     * ({@link WallCanvas#roomInto}), for a photo that {@code moves} (Parallax on, the screen upright). The part its
     * first page showed stands in for a missing one. The same instance (null included) where nothing changes. What is
     * stored stays the user's: where it does not move it is shown as they framed it, and so is one they framed while
     * it moved ({@link WallCanvasRecord#roomChosen}), but for the margins its layers need. A still has its own room.
     */
    @Nullable
    public static WallCanvasRecord shown(@NonNull Kind kind, boolean moves, @Nullable WallCanvasRecord record,
                                         int width, int height, int screenShortPx, int screenLongPx) {
        if (kind == Kind.STILL || !moves || width <= 0 || height <= 0) return record;
        boolean chosen = record != null && record.roomChosen;
        if (chosen && kind == Kind.PLAIN_PHOTO) return record;
        int[] home = new int[4];
        if (record != null) {
            System.arraycopy(record.home, 0, home, 0, 4);
        } else {
            WallCanvas.legacyHomeInto(width, height, screenShortPx, screenLongPx, new float[4], home);
        }
        int[] roomy = new int[4];
        if (chosen ? !WallCanvas.marginsInto(width, height, home, LAYERED_MARGINS, roomy)
            : !WallCanvas.roomInto(width, height, home, marginRule(kind), roomy)) return record;
        WallCanvasRecord next = record == null ? new WallCanvasRecord(width, height, roomy, 0, 0, null)
            : new WallCanvasRecord(record.pictureWidth, record.pictureHeight, roomy, record.photoWidth,
                record.photoHeight, record.source, chosen);
        return next.fits(width, height) ? next : record;
    }
}
