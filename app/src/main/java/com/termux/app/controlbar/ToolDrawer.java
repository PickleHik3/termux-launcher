package com.termux.app.controlbar;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;
import android.text.Layout;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.graphics.ColorUtils;

import com.termux.app.controlbar.dock.model.ControlBarTool;
import com.termux.app.launcher.LauncherEntries;
import com.termux.app.launcher.notifications.NotificationDots;

import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Draws the control bar's tool glyphs and the pinned apps' icons, and the one icon routine the
 * other drawers share ({@link #drawIcon}). It draws what the view placed; it never lays out.
 */
final class ToolDrawer {
    static final float TOOL_ICON_DP = 20f;
    static final float PINNED_ICON_DP = 30f;
    @NonNull private final BarDrawKit mKit;
    @NonNull private final Paint mFill;
    @NonNull private final Rect mIconBounds;
    @NonNull private final Map<ControlBarTool, Drawable> mToolIcons;
    @NonNull private final List<RectF> mToolCells;
    @NonNull private final List<ControlBarTool> mToolOrder;
    @NonNull private final Map<ControlBarTool, Layout> mToolLabels;
    @NonNull private final List<RectF> mPinnedCells;
    @NonNull private final float[] mDotXY = new float[2];
    private final RectF mDotRect = new RectF();
    @NonNull private final Paint mDotPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    @NonNull private final RectF mLit = new RectF();
    /** How far the lit tool's disc stands in from its cell: a capsule's cells fill its height. */
    private float mLitInsetPx;
    /** The groups' plates the tools may stand in ({@link #setPlates}); none until told. */
    @NonNull private List<RectF> mPlates = java.util.Collections.emptyList();
    @NonNull private final RectF mPlate = new RectF();
    @NonNull private final android.graphics.Path mLitPath = new android.graphics.Path();
    @NonNull private final android.graphics.Path mPlatePath = new android.graphics.Path();

    /** A drawer whose tools carry no Label: they draw their glyphs. */
    ToolDrawer(@NonNull BarDrawKit kit, @NonNull Map<ControlBarTool, Drawable> toolIcons,
               @NonNull List<RectF> toolCells, @NonNull List<ControlBarTool> toolOrder,
               @NonNull List<RectF> pinnedCells) {
        this(kit, toolIcons, toolCells, toolOrder, new java.util.EnumMap<>(ControlBarTool.class), pinnedCells);
    }

    ToolDrawer(@NonNull BarDrawKit kit, @NonNull Map<ControlBarTool, Drawable> toolIcons,
               @NonNull List<RectF> toolCells, @NonNull List<ControlBarTool> toolOrder,
               @NonNull Map<ControlBarTool, Layout> toolLabels,
               @NonNull List<RectF> pinnedCells) {
        mKit = kit;
        mFill = kit.fill;
        mIconBounds = kit.iconBounds;
        mToolIcons = toolIcons;
        mToolCells = toolCells;
        mToolOrder = toolOrder;
        mToolLabels = toolLabels;
        mPinnedCells = pinnedCells;
    }

    /** The names drawn under the glyphs, by tool; none until told. */
    @NonNull private Map<ControlBarTool, NameLine> mNames = java.util.Collections.emptyMap();

    void setNames(@NonNull Map<ControlBarTool, NameLine> names) {
        mNames = names;
    }

    /** How far the glyph stands between it and its name, dp. */
    static final float NAME_GAP_DP = 1f;

    /** The room a name keeps from the curve of what it stands on, dp. */
    static final float NAME_AIR_DP = 1f;
    /** The room a name leaves at each side of its cell. */
    private static final float NAME_SIDE_DP = 1.5f;
    /** The same from the sides of a cap, which are seen. */
    private static final float NAME_CAP_AIR_DP = 3f;
    @NonNull private final NameFit mFit = new NameFit();
    @NonNull private final Paint.FontMetrics mNameMetrics = new Paint.FontMetrics();
    @NonNull private final RectF mNamePlate = new RectF();

    /**
     * The scale {@code name} goes in at where {@link #drawNamed} would draw it. The Dock's names
     * are all drawn at the least of these, so none reads as smaller than its neighbours.
     */
    float nameScale(@NonNull RectF cell, float size, @NonNull NameLine name, @NonNull List<RectF> plates,
                    @Nullable RectF cap, float capCorner) {
        fitName(cell, size, name, plates, cap, capCorner);
        float least = NameFit.minScale(name.paint().getTextSize(), dp(NameFit.MIN_DP));
        return mFit.scaleOf(name.within(mFit.widest(least)).getLineWidth(0), least);
    }

    /** Sets {@link #mFit} to the room {@code name} has under its icon; returns the line its letters stand on. */
    private float fitName(@NonNull RectF cell, float size, @NonNull NameLine name, @NonNull List<RectF> plates,
                          @Nullable RectF cap, float capCorner) {
        Paint.FontMetrics metrics = mNameMetrics;
        name.paint().getFontMetrics(metrics);
        float height = metrics.descent - metrics.ascent;
        // The line the letters stand on, the glyph and the name centred as one.
        float baseline = cell.centerY() + (size + dp(NAME_GAP_DP) - height) / 2f - metrics.ascent;
        mFit.begin(cell);
        // Two names that fill their cells still read as two.
        mFit.keepIn(cell, 0f, baseline, dp(NAME_SIDE_DP));
        com.termux.app.chrome.RetroCaseSkin plastic = mKit.plastic();
        float air = dp(NAME_AIR_DP + (plastic == null ? 0f : (NAME_CAP_AIR_DP - NAME_AIR_DP) * plastic.toolCap()));
        if (cap != null) mFit.keepIn(cap, capCorner, baseline, air);
        float plate = DockButtonDrawer.plateOf(cell, plates, dp(DockButtonLook.PLATE_DP), mNamePlate);
        if (plate >= 0f) {
            // A case has no capsule round its tools: the name keeps to the piece's own corner.
            mFit.keepIn(mNamePlate, plastic == null ? plate : plastic.cornerPx(plate), baseline, air);
        }
        return baseline;
    }

    /**
     * {@code icon} in {@code cell} with {@code name} under it at {@code scale} ({@link #nameScale}), the two centred as one: in the cell, or
     * as far in from it as the name needs to keep inside the round end of the plate it stands in and
     * inside {@code cap}, the button's own ({@code capCorner} its corner), when it has one.
     */
    void drawNamed(@NonNull Canvas canvas, @Nullable Drawable icon, @NonNull RectF cell, float size, int color,
                   @NonNull NameLine name, @NonNull List<RectF> plates, @Nullable RectF cap, float capCorner,
                   float scale) {
        float baseline = fitName(cell, size, name, plates, cap, capCorner);
        float gap = dp(NAME_GAP_DP);
        float height = mNameMetrics.descent - mNameMetrics.ascent;
        Layout line = name.within(mFit.widest(NameFit.minScale(name.paint().getTextSize(), dp(NameFit.MIN_DP))));
        mFit.place(cell.centerX(), line.getLineWidth(0), scale);

        int save = canvas.save();
        canvas.translate(mFit.centre - cell.centerX(), -(height + gap) / 2f);
        drawIcon(canvas, icon, cell, size, color);
        canvas.restoreToCount(save);
        canvas.save();
        canvas.translate(mFit.centre, baseline);
        canvas.scale(mFit.scale, mFit.scale);
        canvas.translate(-line.getLineWidth(0) / 2f - line.getLineLeft(0), -line.getLineBaseline(0));
        name.paint().setColor(color);
        line.draw(canvas);
        canvas.restoreToCount(save);
    }

    private float dp(float value) {
        return mKit.dp(value);
    }

    /**
     * The groups' plates as the view places them: a lit tool standing in one is lit within the plate,
     * never past its sides or round its ends (a rail's cell is wider than its plate).
     */
    void setPlates(@NonNull List<RectF> plates) {
        mPlates = plates;
    }

    /** The lit disc's inset from its cell; the Workspace's capsules set it, every other form 0. */
    void setLitInset(float px) {
        mLitInsetPx = Math.max(0f, px);
    }

    /** The scale every tool's name fits at, 1 for none: names side by side are one size. */
    float namesScale() {
        float names = 1f;
        for (int i = 0; i < mToolCells.size(); i++) {
            if (!named(i)) continue;
            float corner = litShape(i, mLit);
            names = Math.min(names, nameScale(mToolCells.get(i), dp(TOOL_ICON_DP), mNames.get(mToolOrder.get(i)),
                mPlates, mLit, corner));
        }
        return names;
    }

    /** The most the names are drawn at: what the buttons beside the tools have room for. */
    private float mMostNames = 1f;

    void setMostNames(float scale) {
        mMostNames = scale;
    }

    /**
     * The tools (the lit ones in the accent, the one at {@code pressed} on the press plate; -1 for
     * none) and then the pinned apps, as the view placed them;
     * {@code pinnedToo} false leaves the pinned apps to Home's App deck ({@link DeckDrawer}). The
     * cells show the pins from {@code first} (the run's page in front).
     */
    void draw(@NonNull Canvas canvas, @NonNull Set<ControlBarTool> litTools, int pressed,
              @NonNull List<ControlBarView.PinnedApp> pinned, int first,
              @NonNull Set<String> dotPackages, boolean pinnedToo) {
        float names = Math.min(mMostNames, namesScale());
        for (int i = 0; i < mToolCells.size(); i++) {
            boolean lit = litTools.contains(mToolOrder.get(i));
            com.termux.app.chrome.RetroCaseSkin plastic = mKit.plastic();
            boolean glass = plastic == null || !plastic.hides();
            if (lit && glass) drawDisc(canvas, i, mKit.onGlass(ColorUtils.setAlphaComponent(mKit.litInk(), 51)));
            if (plastic != null) {
                shapeDisc(i);
                plastic.drawPiece(canvas, mLit, PIECE, lit, i == pressed, mKeyShape);
            } else if (i == pressed) {
                drawDisc(canvas, i, ColorUtils.setAlphaComponent(mKit.ink,
                    Math.round(255f * DockButtonLook.PRESSED_PLATE)));
            }
            // The ink of the buttons beside it.
            int ink = lit ? mKit.litInk() : mKit.ink;
            if (plastic != null) ink = plastic.printOn(PIECE, lit, ink);
            int printed = canvas.save();
            if (plastic != null) canvas.translate(0f, plastic.printShiftPx(PIECE, i == pressed));
            drawPrint(canvas, i, ink, names);
            canvas.restoreToCount(printed);
        }
        if (pinnedToo) drawApps(canvas, mPinnedCells, pinned, first, dotPackages);
    }

    /** What tool {@code i} shows, in {@code ink}: its label, or its icon with its name under it. */
    private void drawPrint(@NonNull Canvas canvas, int i, int ink, float names) {
        Layout label = mToolLabels.get(mToolOrder.get(i));
        if (label != null) {
            RectF cell = mToolCells.get(i);
            label.getPaint().setColor(ink);
            int save = canvas.save();
            canvas.translate(cell.centerX() - label.getWidth() / 2f, cell.centerY() - label.getHeight() / 2f);
            label.draw(canvas);
            canvas.restoreToCount(save);
            return;
        }
        NameLine name = mNames.get(mToolOrder.get(i));
        Drawable icon = mToolIcons.get(mToolOrder.get(i));
        if (name != null) {
            float corner = litShape(i, mLit);
            drawNamed(canvas, icon, mToolCells.get(i), dp(TOOL_ICON_DP), ink, name, mPlates, mLit, corner, names);
            return;
        }
        drawIcon(canvas, icon, mToolCells.get(i), dp(TOOL_ICON_DP), ink);
    }

    @NonNull private final GlyphInk mGlyphs = new GlyphInk();

    /** The apps of {@code pinned} from {@code first} on as plain icons with their dots, one in each of {@code cells}. */
    void drawApps(@NonNull Canvas canvas, @NonNull List<RectF> cells, @NonNull List<ControlBarView.PinnedApp> pinned,
                  int first, @NonNull Set<String> dotPackages) {
        for (int i = 0; i < cells.size() && first + i < pinned.size(); i++) {
            ControlBarView.PinnedApp app = pinned.get(first + i);
            Drawable icon = app.icon;
            if (icon == null) continue;
            RectF cell = cells.get(i);
            int size = Math.round(dp(PINNED_ICON_DP));
            int l = Math.round(cell.centerX() - size / 2f);
            int t = Math.round(cell.centerY() - size / 2f);
            icon.setBounds(l, t, l + size, t + size);
            if (LauncherEntries.wearsGlyph(app.entry)) {
                mGlyphs.set(mKit.ink);
                mGlyphs.draw(canvas, icon);
            } else {
                icon.draw(canvas);
            }
            if (NotificationDots.shows(true, app.packageName, dotPackages)) {
                float r = NotificationDots.radiusPx(size, mKit.density);
                NotificationDots.centre(l, t, l + size, t + size, mDotXY);
                com.termux.app.chrome.RetroCaseSkin plastic = mKit.plastic();
                if (plastic != null) {
                    mDotRect.set(mDotXY[0] - r, mDotXY[1] - r, mDotXY[0] + r, mDotXY[1] + r);
                    plastic.drawLampRim(canvas, mDotRect, r);
                }
                mDotPaint.setColor(mKit.accent);
                canvas.drawCircle(mDotXY[0], mDotXY[1], r, mDotPaint);
            }
        }
    }

    /**
     * The shape of the tool at {@code i}, into {@code out}: the disc it is lit in, the lit inset in
     * from its cell; returns its corner: half its smaller side, or a button's cap's when its name
     * stands under its glyph, as a disc has no room for the name. The lit tool is drawn by it and the Dock editor's ring frames a tool by it.
     */
    float litShape(int i, @NonNull RectF out) {
        RectF cell = mToolCells.get(i);
        float in = mLitInsetPx + (mKit.plastic() == null ? 0f : dp(KEY_GAP_DP));
        out.set(cell.left + in, cell.top + in, cell.right - in, cell.bottom - in);
        float disc = Math.min(out.width(), out.height()) / 2f;
        float corner = named(i) ? Math.min(disc, dp(DockButtonLook.PLATE_CORNER_DP)) : disc;
        return mKit.plastic() == null ? corner : mKit.plastic().cornerPx(corner);
    }

    /** Whether the tool at {@code i} carries its name under its glyph. */
    private boolean named(int i) {
        ControlBarTool tool = mToolOrder.get(i);
        return mToolLabels.get(tool) == null && mNames.get(tool) != null;
    }

    /** The shape of the lit or pressed tool at {@code i}, in {@code color}; cut to the plate it stands in. */
    private void drawDisc(@NonNull Canvas canvas, int i, int color) {
        shapeDisc(i);
        mFill.setColor(color);
        mKeyShape.draw(canvas, mFill);
    }

    @NonNull private static final com.termux.app.chrome.RetroCaseSkin.Piece PIECE =
        com.termux.app.chrome.RetroCaseSkin.Piece.TOOL;

    /** The air between two pieces, half of it each side of one, dp. */
    static final float KEY_GAP_DP = 1.5f;

    /** What {@link #shapeDisc} shaped last. */
    @NonNull private final com.termux.app.chrome.RetroCaseSkin.Shape mKeyShape =
        (canvas, paint) -> canvas.drawPath(mLitPath, paint);

    /** The lit shape at {@code i} into {@link #mLitPath} and {@link #mLit}, cut to its plate; a piece keeps its air from the next. */
    private void shapeDisc(int i) {
        RectF cell = mToolCells.get(i);
        float gapPx = mKit.plastic() == null ? 0f : dp(KEY_GAP_DP);
        float r = litShape(i, mLit);
        float plate = DockButtonDrawer.plateOf(cell, mPlates, dp(DockButtonLook.PLATE_DP), mPlate);
        if (plate >= 0f) {
            if (mKit.plastic() != null) plate = mKit.plastic().cornerPx(plate);
            // A key is rounded where it ends, not where its cell does: the plate is the lower of the two.
            if (gapPx > 0f) {
                mLit.top = Math.max(mLit.top, mPlate.top);
                mLit.bottom = Math.max(mLit.top, Math.min(mLit.bottom, mPlate.bottom));
                r = Math.min(r, mLit.height() / 2f);
            }
        }
        mLitPath.rewind();
        // A cap at the end of a side Dock runs with the bar's round end, as a button's does.
        if (gapPx > 0f && mKit.card.cornersAtRest(mLit, r)) mLitPath.set(mKit.card.path(mLit, 0f));
        else mLitPath.addRoundRect(mLit, r, r, android.graphics.Path.Direction.CW);
        if (plate < 0f) return;
        mPlatePath.rewind();
        mPlatePath.addRoundRect(mPlate, plate, plate, android.graphics.Path.Direction.CW);
        mLitPath.op(mPlatePath, android.graphics.Path.Op.INTERSECT);
        mLitPath.computeBounds(mLit, true);
    }

    void drawIcon(@NonNull Canvas canvas, @Nullable Drawable icon, @NonNull RectF cell,
                          float size, int color) {
        if (icon == null || size <= 0f) return;
        int s = Math.round(size);
        int l = Math.round(cell.centerX() - s / 2f);
        int t = Math.round(cell.centerY() - s / 2f);
        mIconBounds.set(l, t, l + s, t + s);
        icon.setBounds(mIconBounds);
        icon.setTint(color);
        icon.draw(canvas);
    }
}
