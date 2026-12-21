package com.termux.app.tiling.desktop;

import android.graphics.Rect;
import android.graphics.RectF;
import android.view.View;

import androidx.annotation.ColorInt;
import androidx.annotation.NonNull;

import com.termux.app.chrome.GlassAnchor;

/**
 * How far a shell pane's ground is lifted where it stands: the Windows Opacity's alpha, raised by
 * the contrast floor ({@link PaneInkFloor}) where Trmx holds the panes to pale ink, as far as the
 * worn Look lets the floor lift it. The window's ink engine answers it for every pane
 * ({@code GlassService#paneGroundAlpha}).
 *
 * <p>A pane is measured through its glass's own matrix, so a pane in a scrolled Workspace column
 * is measured where it stands. A pane dressed before its first layout keeps the Opacity's alpha;
 * once it is laid out, {@link #generation} moves and the panes are dressed again, once, posted, so
 * it never loops a layout.</p>
 *
 * <p>Main thread. Asked when a pane is dressed, never per frame.</p>
 */
public final class PaneLift {

    /** What the lift is measured on. */
    public interface Ground {
        /**
         * The opaque wallpaper under {@code screenRect}, under the launcher's dim, through the ink
         * engine's per-rect memo; transparent while nothing can be read there.
         */
        @ColorInt int windowWallpaper(@NonNull Rect screenRect);

        /** Moves whenever every wallpaper reading is stale (new frames, a new wallpaper). */
        int generation();

        /** How far the worn Look lets the floor lift a ground, percent; 0 for none (Clear, Prism). */
        int floorShare();

        /** Whether the app is in its night mode. */
        boolean night();
    }

    @NonNull private final Ground mGround;
    @NonNull private final Runnable mRedress;
    private int mEpoch;
    private boolean mRedressPosted;
    @NonNull private final GlassAnchor.Placement mPlace = new GlassAnchor.Placement();
    @NonNull private final RectF mBounds = new RectF();
    @NonNull private final Rect mRect = new Rect();

    /** @param redress dresses the panes again (after a pane's first layout) */
    public PaneLift(@NonNull Ground ground, @NonNull Runnable redress) {
        mGround = ground;
        mRedress = redress;
    }

    /**
     * The alpha (0 to 255) the shell pane in {@code frame} wears its ground in. {@code lookAlpha}
     * is the Windows Opacity's, {@code ground} the ground's colour, {@code foreground} the
     * palette's ink.
     */
    public int groundAlpha(@NonNull View frame, int lookAlpha, @ColorInt int ground,
                           @ColorInt int foreground) {
        if (lookAlpha >= 255) return lookAlpha;
        // A Look that owns no floor (Clear, Prism) keeps its Opacity: nothing to measure.
        int floorShare = mGround.floorShare();
        if (floorShare <= 0) return lookAlpha;
        if (!com.termux.app.terminal.TerminalSurfacePolicy.holdsPaleInk(mGround.night()))
            return lookAlpha;
        if (frame.getWidth() <= 0 || frame.getHeight() <= 0) {
            redressAfterLayout(frame);
            return lookAlpha;
        }
        GlassAnchor.place(frame, mPlace);
        mBounds.set(0f, 0f, frame.getWidth(), frame.getHeight());
        mPlace.toScreen.mapRect(mBounds);
        mRect.set(Math.round(mBounds.left), Math.round(mBounds.top), Math.round(mBounds.right),
            Math.round(mBounds.bottom));
        return PaneInkFloor.groundAlpha(true, lookAlpha, mGround.windowWallpaper(mRect), ground,
            foreground, floorShare);
    }

    /** Moves when something a lift was measured on has moved, so open panes are dressed again. */
    public int generation() {
        return mGround.generation() + mEpoch;
    }

    private void redressAfterLayout(@NonNull View frame) {
        frame.addOnLayoutChangeListener(new View.OnLayoutChangeListener() {
            @Override public void onLayoutChange(View v, int l, int t, int r, int b,
                                                 int ol, int ot, int or, int ob) {
                if (r - l <= 0 || b - t <= 0) return;
                v.removeOnLayoutChangeListener(this);
                if (mRedressPosted) return;
                mRedressPosted = true;
                v.post(() -> {
                    mRedressPosted = false;
                    mEpoch++;
                    mRedress.run();
                });
            }
        });
    }
}
