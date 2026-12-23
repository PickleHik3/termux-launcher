package com.termux.app.controlbar;

import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.graphics.ColorUtils;

import com.termux.app.terminal.WindowStateMark;
import com.termux.app.tiling.PaneKind;
import com.termux.app.tiling.PaneMarkLook;

import java.util.Map;

/**
 * Draws a Workspace's window marks in the control bar on the Workspaces capsule's lit plate
 * ({@link WorkspaceCapsule}): a round pip per window shown, from the rows' {@code pipFirst}.
 * On one line with room a window is a tab: its pip, then its name or number; on a taller item a
 * card, its miniature over those words ({@link WindowPips#form}).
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
    @NonNull private final Map<PaneKind, Drawable> mKindIcons;
    @NonNull private final ToolDrawer mTools;
    /** Scratch for the track, a disc, the miniature's box and a tile, reused every frame. */
    @NonNull private final float[] mEdges = new float[4];
    @NonNull private final float[] mBox = new float[4];
    @NonNull private final float[] mTile = new float[4];
    @NonNull private final RectF mDisc = new RectF();

    WindowPipDrawer(@NonNull BarDrawKit kit, @NonNull Map<PaneKind, Drawable> kindIcons,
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
        draw(canvas, rows, strip, rows.pipFirst, stripStart, bandFrom, bandTo, rail, carried, chrome, litInk, Float.NaN);
    }

    /** The plate of the focused pip on its way between two, scratch. */
    @NonNull private final float[] mGlide = new float[2];

    /**
     * As above, the strip's first cell holding window {@code first}'s pip (a Dock item's own fold, {@link
     * WindowPips#fold}). {@code litSlot} is where the accent stands among the windows while it is between
     * two (the screen under a finger, {@link PillThumb}); a whole number or NaN stands it on the focused pip.
     */
    void draw(@NonNull Canvas canvas, @NonNull ControlBarRows rows, @NonNull MarkStrip strip, int first,
              float stripStart, float bandFrom, float bandTo, boolean rail, long carried, boolean chrome,
              float litInk, float litSlot) {
        int n = Math.min(strip.count(), rows.marks.size() - first);
        if (n <= 0) return;
        float density = mKit.density;
        WindowPips.Form form = rail ? WindowPips.Form.PIP
            : WindowPips.form(strip.cellWidth(), bandTo - bandFrom, density);
        if (form == WindowPips.Form.CARD) {
            drawCards(canvas, rows, strip, first, n, stripStart, bandFrom, bandTo, carried);
            return;
        }
        float height = PageSegments.heightPx(bandTo - bandFrom, density);
        float top = PageSegments.top((bandFrom + bandTo) / 2f, height);
        int idle = ColorUtils.setAlphaComponent(mKit.ink, Math.round(255f * PageSegments.IDLE_INK));
        int onAccent = WindowPips.onAccent(mKit.accent);
        boolean tab = form == WindowPips.Form.TAB;
        boolean glides = chrome && !Float.isNaN(litSlot) && litSlot != Math.rint(litSlot);
        if (glides) {
            PillThumb.edges(strip, litSlot - first, mGlide);
            WindowPips.lit(stripStart + mGlide[0], stripStart + mGlide[1], top, height, density, mEdges);
            set(mScratch, rail, mEdges[0], mEdges[1], mEdges[2], mEdges[3]);
            mFill.setStyle(Paint.Style.FILL);
            mFill.setColor(mKit.accent);
            float r = litCornerPx(mScratch, bandTo - bandFrom);
            canvas.drawRoundRect(mScratch, r, r, mFill);
        }
        for (int i = 0; i < n; i++) {
            ControlBarRows.Mark mark = rows.marks.get(first + i);
            float start = stripStart + strip.cellStart(i);
            float end = stripStart + strip.cellEnd(i);
            // A tab's picture stands in a pip's square near its start, clear of the lit fill's
            // edge by the tab's own air; its words take the rest.
            float pipEnd = tab ? Math.min(end, start + height) : end;
            if (tab) WindowPips.tabDisc(start, end, top, height, density, mEdges);
            else WindowPips.disc(start, pipEnd, top, height, density, mEdges);
            set(mDisc, rail, mEdges[0], mEdges[1], mEdges[2], mEdges[3]);
            float scale = WindowPips.scale(pipEnd - start, height, density);
            boolean carriedHere = mark.target == carried;
            if ((mark.lit && chrome && !glides) || (carriedHere && !mark.lit)) {
                mFill.setStyle(Paint.Style.FILL);
                mFill.setColor(mark.lit ? mKit.accent : ColorUtils.setAlphaComponent(mKit.accent, 110));
                WindowPips.lit(start, end, top, height, density, mEdges);
                set(mScratch, rail, mEdges[0], mEdges[1], mEdges[2], mEdges[3]);
                float r = litCornerPx(mScratch, bandTo - bandFrom);
                canvas.drawRoundRect(mScratch, r, r, mFill);
            }
            int ink = glides ? PillThumb.blend(idle, onAccent, Math.max(0f, 1f - Math.abs(litSlot - first - i)))
                : !mark.lit ? idle : chrome ? onAccent : PillThumb.blend(idle, onAccent, litInk);
            if (mark.dim) ink = ColorUtils.setAlphaComponent(ink, Math.round(Color.alpha(ink) * 0.45f));
            TileMiniature picture = mark.picture;
            if (picture == null || mark.tile < 0 || picture.alone()) {
                mTools.drawIcon(canvas, glyphOf(mark), mDisc, WindowPips.GLYPH_DP * density * scale, ink);
            } else {
                WindowPips.miniatureBox(mDisc.centerX(), mDisc.centerY(), scale, density, mBox);
                drawMiniature(canvas, picture, mark.tile, scale, ink, ink);
            }
            if (tab && mark.label != null) {
                float left = WindowPips.tabWordsStart(start, end, top, height, density);
                drawLabel(canvas, i, mark.label, left, WindowPips.tabWordsEnd(start, end, top, height, density),
                    top + height / 2f, ink, Paint.Align.LEFT);
            }
            if (PaneMarkLook.draws(mark.state)) drawStateMark(canvas, mark.state, mDisc, scale);
        }
        mFill.setStyle(Paint.Style.FILL);
    }

    /**
     * The corner of the piece the window tabs stand in, px (ControlBarPlacement#pieceCornerPx);
     * -1 before the bar sets it, when the lit fill is a capsule.
     */
    private float mPieceCornerPx = -1f;

    /** The Windows piece's corner as the bar now stands; whether it changed. */
    boolean setPieceCornerPx(float cornerPx) {
        if (cornerPx == mPieceCornerPx) return false;
        mPieceCornerPx = cornerPx;
        return true;
    }

    /**
     * The lit fill's corner, px: the Windows piece's corner less the fill's gap to the band's edge
     * across it, at least 4 dp and at most half its narrower side; a capsule before the bar sets
     * the piece corner.
     */
    private float litCornerPx(@NonNull RectF lit, float bandPx) {
        float across = Math.min(lit.width(), lit.height());
        if (mPieceCornerPx < 0f) return across / 2f;
        float gap = Math.max(0f, (bandPx - across) / 2f);
        return com.termux.app.chrome.ConcentricCorner.radiusPx(mPieceCornerPx, gap, across, mKit.density);
    }

    /**
     * What a tab for a window named {@code label} takes along a band {@code bandPx} across: its
     * picture's square, the gap, its words whole and the room after them, as {@link #draw} lays a
     * tab out. Measured on a change of the marks, never per draw.
     */
    float tabWantPx(@Nullable String label, float bandPx) {
        float density = mKit.density;
        float height = PageSegments.heightPx(bandPx, density);
        if (label == null || label.isEmpty()) return 0f;
        Paint text = mKit.text;
        float size = text.getTextSize();
        android.graphics.Typeface face = text.getTypeface();
        text.setTypeface(mKit.labelFace);
        text.setTextSize(mKit.sp(BarType.READING_SP) * 0.8f);
        float words = (float) Math.ceil(text.measureText(label));
        text.setTypeface(face);
        text.setTextSize(size);
        return WindowPips.tabWantPx(words, height, density);
    }

    /**
     * Each shown pane's own icon (a Linux app's), by the pane a mark targets; a mark without one
     * wears its kind's glyph. Set by the view when the rows or the icons change, never per frame.
     */
    @NonNull private java.util.Map<Long, Drawable> mPaneIcons = java.util.Collections.emptyMap();

    /** The panes' own icons now worn, by pane. */
    @NonNull
    java.util.Map<Long, Drawable> paneIcons() {
        return mPaneIcons;
    }

    /** The panes' own icons as they now stand; whether any changed. */
    boolean setPaneIcons(@NonNull java.util.Map<Long, Drawable> icons) {
        if (icons.equals(mPaneIcons)) return false;
        mPaneIcons = icons;
        return true;
    }

    /** The glyph a window of one pane wears: its pane's own icon, else its kind's. */
    @Nullable
    private Drawable glyphOf(@NonNull ControlBarRows.Mark mark) {
        Drawable own = mPaneIcons.isEmpty() ? null : mPaneIcons.get(mark.target);
        return own != null ? own : mKindIcons.get(mark.kind);
    }

    /** Around a card's miniature and between it and its words, dp. */
    private static final float CARD_PAD_DP = 5f;
    /** A card's miniature is never taller than this, dp. */
    private static final float CARD_MOST_PICTURE_DP = 54f;
    /** A card's outlines and tile gaps grow with its miniature only this far. */
    private static final float CARD_MOST_LINE_SCALE = 1.6f;

    /**
     * Two lines and taller: each window as its miniature with its name or number under it. The
     * window in front has its focused pane filled with the accent and its words in the full ink;
     * a window of one pane is a frame around its app glyph.
     */
    private void drawCards(@NonNull Canvas canvas, @NonNull ControlBarRows rows, @NonNull MarkStrip strip,
                           int first, int n, float stripStart, float bandFrom, float bandTo, long carried) {
        float density = mKit.density;
        float pad = CARD_PAD_DP * density;
        float size = mKit.sp(BarType.READING_SP) * 0.8f;
        Paint text = mKit.text;
        float was = text.getTextSize();
        text.setTextSize(size);
        text.getFontMetrics(mMetrics);
        text.setTextSize(was);
        float words = mMetrics.descent - mMetrics.ascent;
        float cell = strip.cellWidth();
        float boxHeight = Math.min(CARD_MOST_PICTURE_DP * density, bandTo - bandFrom - 2f * pad - words - pad);
        float boxWidth = Math.min(cell - 2f * pad, boxHeight * WindowPips.MINIATURE_WIDTH_DP / WindowPips.MINIATURE_HEIGHT_DP);
        boxHeight = Math.min(boxHeight, boxWidth * WindowPips.MINIATURE_HEIGHT_DP / WindowPips.MINIATURE_WIDTH_DP);
        if (boxHeight <= 0f) return;
        float scale = boxHeight / (WindowPips.MINIATURE_HEIGHT_DP * density);
        float top = (bandFrom + bandTo) / 2f - (boxHeight + pad + words) / 2f;
        int idle = ColorUtils.setAlphaComponent(mKit.ink, Math.round(255f * PageSegments.IDLE_INK));
        for (int i = 0; i < n; i++) {
            ControlBarRows.Mark mark = rows.marks.get(first + i);
            float cx = stripStart + strip.cellCentre(i);
            int ink = mark.lit ? mKit.ink : idle;
            if (mark.dim) ink = ColorUtils.setAlphaComponent(ink, Math.round(Color.alpha(ink) * 0.45f));
            int own = mark.lit || mark.target == carried ? mKit.accent : ink;
            mBox[0] = cx - boxWidth / 2f;
            mBox[1] = top;
            mBox[2] = cx + boxWidth / 2f;
            mBox[3] = top + boxHeight;
            mDisc.set(mBox[0], mBox[1], mBox[2], mBox[3]);
            TileMiniature picture = mark.picture;
            if (picture == null || mark.tile < 0 || picture.alone()) {
                // One pane: its frame, lit when in front, around the app's glyph.
                float stroke = WindowPips.OUTLINE_DP * density * Math.min(scale, CARD_MOST_LINE_SCALE);
                float corner = WindowPips.TILE_CORNER_DP * density * scale;
                mFill.setStyle(mark.lit ? Paint.Style.FILL : Paint.Style.STROKE);
                mFill.setStrokeWidth(stroke);
                mFill.setColor(mark.lit ? own : ColorUtils.setAlphaComponent(ink, Math.round(Color.alpha(ink) * WindowPips.OUTLINE_INK)));
                mScratch.set(mDisc.left + stroke / 2f, mDisc.top + stroke / 2f, mDisc.right - stroke / 2f, mDisc.bottom - stroke / 2f);
                canvas.drawRoundRect(mScratch, corner, corner, mFill);
                mFill.setStyle(Paint.Style.FILL);
                mTools.drawIcon(canvas, glyphOf(mark), mDisc, Math.min(boxHeight * 0.6f, WindowPips.GLYPH_DP * density * 1.4f),
                    mark.lit ? WindowPips.onAccent(mKit.accent) : ink);
            } else {
                drawMiniature(canvas, picture, mark.tile, Math.min(scale, CARD_MOST_LINE_SCALE), ink, own);
            }
            if (mark.label != null) {
                drawLabel(canvas, i, mark.label, cx - cell / 2f + pad / 2f, cx + cell / 2f - pad / 2f,
                    top + boxHeight + pad + words / 2f, ink, Paint.Align.CENTER);
            }
            if (PaneMarkLook.draws(mark.state)) drawStateMark(canvas, mark.state, mDisc, 1f);
        }
        mFill.setStyle(Paint.Style.FILL);
    }

    @NonNull private final Paint.FontMetrics mMetrics = new Paint.FontMetrics();
    /** Each shown window's words as last cut to their room, so a draw cuts none. */
    @NonNull private String[] mLabelFrom = new String[0];
    @NonNull private String[] mLabelShown = new String[0];
    @NonNull private float[] mLabelRoom = new float[0];

    /**
     * Window {@code slot}'s name or number between {@code from} and {@code to}, centred on
     * {@code centreY}: cut with an ellipsis where it does not fit, left out where even that does not.
     */
    private void drawLabel(@NonNull Canvas canvas, int slot, @NonNull String label, float from, float to,
                           float centreY, int ink, @NonNull Paint.Align align) {
        float room = to - from;
        if (room <= 0f) return;
        Paint text = mKit.text;
        float size = text.getTextSize();
        int colour = text.getColor();
        Paint.Align was = text.getTextAlign();
        android.graphics.Typeface face = text.getTypeface();
        text.setTypeface(mKit.labelFace);
        text.setTextSize(mKit.sp(BarType.READING_SP) * 0.8f);
        if (slot >= mLabelFrom.length) {
            int grown = Math.max(slot + 1, mLabelFrom.length * 2);
            mLabelFrom = java.util.Arrays.copyOf(mLabelFrom, grown);
            mLabelShown = java.util.Arrays.copyOf(mLabelShown, grown);
            mLabelRoom = java.util.Arrays.copyOf(mLabelRoom, grown);
        }
        if (!label.equals(mLabelFrom[slot]) || mLabelRoom[slot] != room) {
            mLabelFrom[slot] = label;
            mLabelRoom[slot] = room;
            String shown = label;
            if (text.measureText(label) > room) {
                String ellipsis = "\u2026";
                int kept = text.breakText(label, true, Math.max(0f, room - text.measureText(ellipsis)), null);
                shown = kept <= 0 ? "" : label.substring(0, kept).trim() + ellipsis;
            }
            mLabelShown[slot] = shown;
        }
        String shown = mLabelShown[slot];
        if (!shown.isEmpty()) {
            text.setColor(ink);
            text.setTextAlign(align);
            text.getFontMetrics(mMetrics);
            float x = align == Paint.Align.CENTER ? (from + to) / 2f : from;
            canvas.drawText(shown, x, centreY - (mMetrics.ascent + mMetrics.descent) / 2f, text);
        }
        text.setTypeface(face);
        text.setTextSize(size);
        text.setColor(colour);
        text.setTextAlign(was);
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
        canvas.drawCircle(cx, cy, r + PaneMarkLook.PIP_HALO_DP * density * scale, mFill);
        int colour = PaneMarkLook.pipColour(state);
        if (PaneMarkLook.pipSolid(state)) {
            mFill.setColor(colour);
            canvas.drawCircle(cx, cy, r, mFill);
        } else {
            float stroke = Math.min(r, PaneMarkLook.PIP_RING_DP * density * scale);
            mFill.setStyle(Paint.Style.STROKE);
            mFill.setStrokeWidth(stroke);
            mFill.setColor(colour);
            canvas.drawCircle(cx, cy, r - stroke / 2f, mFill);
            mFill.setStyle(Paint.Style.FILL);
        }
    }

    /**
     * The tiling in the box {@code mBox} holds: its own tile filled in {@code ownInk}, the others outlined
     * at {@link WindowPips#OUTLINE_INK} of it; past {@link TileMiniature#MOST_OUTLINED} tiles, the
     * tiling's frame outlined and its own tile filled at its place.
     */
    private void drawMiniature(@NonNull Canvas canvas, @NonNull TileMiniature tiles, int own, float scale,
                               int ink, int ownInk) {
        float density = mKit.density;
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
        mFill.setColor(ownInk);
        mScratch.set(mTile[0], mTile[1], mTile[2], mTile[3]);
        float r = Math.min(corner, Math.min(mScratch.width(), mScratch.height()) / 2f);
        canvas.drawRoundRect(mScratch, r, r, mFill);
    }
}
