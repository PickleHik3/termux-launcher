package com.termux.app.controlbar;

import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;

import androidx.annotation.NonNull;
import androidx.core.graphics.ColorUtils;

import com.termux.app.terminal.WindowStateMark;
import com.termux.app.tiling.WindowKind;
import com.termux.app.tiling.WindowMarkLook;

import java.util.Map;

/**
 * Draws a Workspace's window marks in the control bar on the Workspaces capsule's lit plate
 * ({@link WorkspaceCapsule}): a round pip per window (the code's bay) shown, from the rows' {@code pipFirst}.
 * A pip draws its window's split small ({@link ControlBarRows.Mark#picture}) with the pane in front
 * filled and the others as faint outlines; a window of one pane wears its app glyph instead. The
 * window holding the focused pane has its pip filled with the accent, its content in the ink that reads on it; the
 * carried one is tinted with the accent; a minimised one is dimmed. A window's state (#488) stands
 * on its pip's top right: a solid dot for needs attention, a ring for finished. Geometry is {@link WindowPips}'s;
 * nothing is allocated per frame.
 */
final class WindowPipDrawer {
    @NonNull private final BarDrawKit mKit;
    @NonNull private final Paint mFill;
    @NonNull private final RectF mScratch;
    @NonNull private final Map<WindowKind, Drawable> mKindIcons;
    @NonNull private final ToolDrawer mTools;
    /** Scratch for the track, a disc, the miniature's box and a tile, reused every frame. */
    @NonNull private final float[] mEdges = new float[4];
    @NonNull private final float[] mBox = new float[4];
    @NonNull private final float[] mTile = new float[4];
    @NonNull private final RectF mDisc = new RectF();

    WindowPipDrawer(@NonNull BarDrawKit kit, @NonNull Map<WindowKind, Drawable> kindIcons,
                    @NonNull ToolDrawer tools) {
        mKit = kit;
        mFill = kit.fill;
        mScratch = kit.scratch;
        mKindIcons = kindIcons;
        mTools = tools;
    }

    /** Sets {@code out} from a span along the strip and one across it. */
    private static void set(@NonNull RectF out, boolean rail, float alongFrom, float acrossFrom,
                            float alongTo, float acrossTo) {
        if (rail) out.set(acrossFrom, alongFrom, acrossTo, alongTo);
        else out.set(alongFrom, acrossFrom, alongTo, acrossTo);
    }

    /**
     * The pips, from the strip the view placed: from {@code stripStart} along it, in the band from
     * {@code bandFrom} to {@code bandTo} across it; down the rail ({@code rail}) the strip runs in y
     * and the band is in x, the miniatures still upright. {@code carried} is the held pip's window,
     * or -1.
     */
    void draw(@NonNull Canvas canvas, @NonNull ControlBarRows rows, @NonNull MarkStrip strip,
              float stripStart, float bandFrom, float bandTo, boolean rail, long carried) {
        draw(canvas, rows, strip, stripStart, bandFrom, bandTo, rail, carried, true, 1f);
    }

    /**
     * {@link #draw(Canvas, ControlBarRows, MarkStrip, float, float, float, boolean, long)}; the
     * plate behind the pips is the capsule's ({@link WorkspaceCapsuleDrawer}). Without
     * {@code chrome} the focused pip's accent disc is left to the caller (the dock's move between
     * Home and a Workspace draws one pill and one travelling thumb, {@link PlaceMorph}) and the
     * focused pip's content takes {@code litInk} (0..1) of the ink on the accent.
     */
    void draw(@NonNull Canvas canvas, @NonNull ControlBarRows rows, @NonNull MarkStrip strip,
              float stripStart, float bandFrom, float bandTo, boolean rail, long carried, boolean chrome,
              float litInk) {
        draw(canvas, rows, strip, rows.pipFirst, stripStart, bandFrom, bandTo, rail, carried, chrome, litInk);
    }

    /** As above, the strip's first cell holding window {@code first}'s pip (a Dock item's own fold, {@link WindowPips#fold}). */
    void draw(@NonNull Canvas canvas, @NonNull ControlBarRows rows, @NonNull MarkStrip strip, int first,
              float stripStart, float bandFrom, float bandTo, boolean rail, long carried, boolean chrome,
              float litInk) {
        int n = Math.min(strip.count(), rows.marks.size() - first);
        if (n <= 0) return;
        float density = mKit.density;
        float height = PageSegments.heightPx(bandTo - bandFrom, density);
        float top = PageSegments.top((bandFrom + bandTo) / 2f, height);
        int idle = ColorUtils.setAlphaComponent(mKit.ink, Math.round(255f * PageSegments.IDLE_INK));
        int onAccent = WindowPips.onAccent(mKit.accent);
        for (int i = 0; i < n; i++) {
            ControlBarRows.Mark mark = rows.marks.get(first + i);
            float start = stripStart + strip.cellStart(i);
            float end = stripStart + strip.cellEnd(i);
            WindowPips.disc(start, end, top, height, density, mEdges);
            set(mDisc, rail, mEdges[0], mEdges[1], mEdges[2], mEdges[3]);
            float scale = WindowPips.scale(end - start, height, density);
            boolean carriedHere = mark.target == carried;
            if ((mark.lit && chrome) || (carriedHere && !mark.lit)) {
                mFill.setStyle(Paint.Style.FILL);
                mFill.setColor(mark.lit ? mKit.accent : ColorUtils.setAlphaComponent(mKit.accent, 110));
                canvas.drawOval(mDisc, mFill);
            }
            int ink = !mark.lit ? idle : chrome ? onAccent : PillThumb.blend(idle, onAccent, litInk);
            if (mark.dim) ink = ColorUtils.setAlphaComponent(ink, Math.round(Color.alpha(ink) * 0.45f));
            TileMiniature picture = mark.picture;
            if (picture == null || mark.tile < 0 || picture.alone()) {
                mTools.drawIcon(canvas, mKindIcons.get(mark.kind), mDisc, WindowPips.GLYPH_DP * density * scale, ink);
            } else {
                drawMiniature(canvas, picture, mark.tile, scale, ink);
            }
            if (WindowMarkLook.draws(mark.state)) drawStateMark(canvas, mark.state, mDisc, scale);
        }
        mFill.setStyle(Paint.Style.FILL);
    }

    /**
     * A window's state mark (#488) on its pip's top right ({@link WindowPips#cornerMark}): a solid
     * amber dot when it needs attention, a green ring when it finished, each in a halo of the bar's
     * backing so it stands off the pip's fill.
     */
    void drawStateMark(@NonNull Canvas canvas, @NonNull WindowStateMark state, @NonNull RectF disc, float scale) {
        float density = mKit.density;
        WindowPips.cornerMark(disc.left, disc.top, disc.right, disc.bottom, scale, density, mBox);
        float cx = (mBox[0] + mBox[2]) / 2f;
        float cy = (mBox[1] + mBox[3]) / 2f;
        float r = (mBox[2] - mBox[0]) / 2f;
        if (r <= 0f) return;
        int backing = ColorUtils.setAlphaComponent(mKit.capsuleBacking, 255);
        mFill.setStyle(Paint.Style.FILL);
        mFill.setColor(backing);
        canvas.drawCircle(cx, cy, r + WindowMarkLook.PIP_HALO_DP * density * scale, mFill);
        int colour = WindowMarkLook.pipColour(state);
        if (WindowMarkLook.pipSolid(state)) {
            mFill.setColor(colour);
            canvas.drawCircle(cx, cy, r, mFill);
        } else {
            float stroke = Math.min(r, WindowMarkLook.PIP_RING_DP * density * scale);
            mFill.setStyle(Paint.Style.STROKE);
            mFill.setStrokeWidth(stroke);
            mFill.setColor(colour);
            canvas.drawCircle(cx, cy, r - stroke / 2f, mFill);
            mFill.setStyle(Paint.Style.FILL);
        }
    }

    /**
     * The tiling small on the pip's disc: its own tile filled in {@code ink}, the others outlined
     * at {@link WindowPips#OUTLINE_INK} of it; past {@link TileMiniature#MOST_OUTLINED} tiles, the
     * tiling's frame outlined and its own tile filled at its place.
     */
    private void drawMiniature(@NonNull Canvas canvas, @NonNull TileMiniature tiles, int own, float scale,
                               int ink) {
        float density = mKit.density;
        WindowPips.miniatureBox(mDisc.centerX(), mDisc.centerY(), scale, density, mBox);
        float gap = WindowPips.TILE_GAP_DP * density * scale;
        float corner = WindowPips.TILE_CORNER_DP * density * scale;
        float stroke = WindowPips.OUTLINE_DP * density * scale;
        int faint = ColorUtils.setAlphaComponent(ink, Math.round(Color.alpha(ink) * WindowPips.OUTLINE_INK));
        mFill.setStyle(Paint.Style.STROKE);
        mFill.setStrokeWidth(stroke);
        mFill.setColor(faint);
        float half = stroke / 2f;
        if (tiles.outlined()) {
            for (int t = 0; t < tiles.count(); t++) {
                if (t == own) continue;
                tiles.placeTile(t, mBox[0], mBox[1], mBox[2], mBox[3], gap, mTile);
                // The stroke stays inside the tile's rect, so outlines and fill line up.
                mScratch.set(mTile[0] + half, mTile[1] + half, mTile[2] - half, mTile[3] - half);
                canvas.drawRoundRect(mScratch, corner, corner, mFill);
            }
            tiles.placeTile(own, mBox[0], mBox[1], mBox[2], mBox[3], gap, mTile);
        } else {
            mScratch.set(mBox[0] + half, mBox[1] + half, mBox[2] - half, mBox[3] - half);
            canvas.drawRoundRect(mScratch, corner, corner, mFill);
            tiles.placeOwn(own, mBox[0], mBox[1], mBox[2], mBox[3],
                WindowPips.LEAST_TILE_DP * density * scale, mTile);
        }
        mFill.setStyle(Paint.Style.FILL);
        mFill.setColor(ink);
        mScratch.set(mTile[0], mTile[1], mTile[2], mTile[3]);
        float r = Math.min(corner, Math.min(mScratch.width(), mScratch.height()) / 2f);
        canvas.drawRoundRect(mScratch, r, r, mFill);
    }
}
