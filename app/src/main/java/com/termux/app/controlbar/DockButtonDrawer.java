package com.termux.app.controlbar;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.text.Layout;
import android.text.StaticLayout;
import android.text.TextPaint;
import android.text.TextUtils;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.ColorUtils;

import com.termux.app.controlbar.dock.model.ControlBarTool;
import com.termux.app.controlbar.dock.model.DockAct;
import com.termux.app.controlbar.dock.model.DockButton;
import com.termux.app.controlbar.dock.model.DockItem;
import com.termux.shared.termux.font.NerdFontSpans;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Draws the Dock's button rows in the Bare look ({@link DockButtonLook}): a pill's one capsule
 * behind its members, no plate at rest, the plate of a pressed, armed or locked button, then each
 * button's legend, tool glyph or app icon and its second key in the corner. It draws what the view
 * placed and is recorded with the rest of the bar's content, so it runs only when that is redrawn.
 * The legends' text layouts are made when the buttons are placed ({@link #prepare}), never per frame.
 */
final class DockButtonDrawer {

    @NonNull private final Context mContext;
    @NonNull private final BarDrawKit mKit;
    @NonNull private final ToolDrawer mTools;
    @NonNull private final Map<ControlBarTool, Drawable> mToolIcons;
    /** The buttons that turn a mode on and off, their glyphs and which are on; null for a drawer of no bar. */
    @Nullable private DockCues mCues;
    @NonNull private final TextPaint mSymbolPaint = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    @NonNull private final TextPaint mWordPaint = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    @NonNull private final TextPaint mTextPaint = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    @NonNull private final TextPaint mUpPaint = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    @NonNull private final Paint mPlatePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    @NonNull private final RectF mPlate = new RectF();
    /** Each placed button's legend and second key, beside the view's cells; null for none. */
    @NonNull private final List<Layout> mLegends = new ArrayList<>();
    @NonNull private final List<Layout> mUpLegends = new ArrayList<>();
    /** Each placed button's icon and its second key's icon, beside the cells; null when it has none. */
    @NonNull private final List<Drawable> mFaceIcons = new ArrayList<>();
    @NonNull private final List<Drawable> mUpIcons = new ArrayList<>();
    /** A number button's number ("3"), drawn at its cap's lower end corner; null for any other button. */
    @NonNull private final List<String> mNumbers = new ArrayList<>();
    @NonNull private final TextPaint mNumberPaint = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    /** Each placed button's face, decided when the rows are prepared: draw only reads it. */
    @NonNull private final List<DockButtonLook.Face> mFaces = new ArrayList<>();
    /** The icons of actions that are not Dock tools: one mutated drawable per resource, cleared with the rows. */
    @NonNull private final java.util.HashMap<Integer, Drawable> mActionIcons = new java.util.HashMap<>();
    @NonNull private final RectF mUpGlyphCell = new RectF();
    /** The span a button's face lays out across ({@link #faceSpan}): its cell, or less in a rail's plate. */
    @NonNull private final RectF mSpan = new RectF();
    /**
     * The capsule down a rail the button being drawn stands at an end of, and its corner, or no
     * corner when it stands at neither: its cap is cut to the capsule's round end there.
     */
    @NonNull private final RectF mEndPlate = new RectF();
    private float mEndCorner = -1f;
    @NonNull private final RectF mEndInset = new RectF();
    @NonNull private final android.graphics.Path mCapPath = new android.graphics.Path();
    @NonNull private final android.graphics.Path mEndPath = new android.graphics.Path();

    DockButtonDrawer(@NonNull Context context, @NonNull BarDrawKit kit, @NonNull ToolDrawer tools,
                     @NonNull Map<ControlBarTool, Drawable> toolIcons) {
        mContext = context;
        mKit = kit;
        mTools = tools;
        mToolIcons = toolIcons;
        mSymbolPaint.setTypeface(kit.labelFace);
        mWordPaint.setTypeface(kit.labelFace);
        mUpPaint.setTypeface(kit.labelFace);
        mTextPaint.setTypeface(Typeface.MONOSPACE);
        mPlatePaint.setStyle(Paint.Style.FILL);
    }

    void setCues(@NonNull DockCues cues) {
        mCues = cues;
    }

    private float dp(float value) {
        return mKit.dp(value);
    }

    /**
     * Makes the legends of the buttons placed in {@code cells}, in {@code pills}: on placing, never
     * per frame.
     */
    void prepare(@NonNull List<DockItem> items, @NonNull List<RectF> cells, @NonNull List<RectF> pills) {
        mLegends.clear();
        mUpLegends.clear();
        mFaceIcons.clear();
        mFaces.clear();
        mUpIcons.clear();
        mNumbers.clear();
        mNames.clear();
        mActionIcons.clear();
        mSymbolPaint.setTextSize(mKit.sp(DockButtonLook.SYMBOL_SP));
        mWordPaint.setTextSize(mKit.sp(DockButtonLook.WORD_SP));
        mTextPaint.setTextSize(mKit.sp(DockButtonLook.TEXT_SP));
        mUpPaint.setTextSize(mKit.sp(DockButtonLook.UP_SP));
        mNumberPaint.set(mUpPaint);
        mNumberPaint.setTextAlign(Paint.Align.RIGHT);
        float plateHeight = dp(DockButtonLook.PLATE_DP);
        float gapHalf = dp(ControlBarView.INNER_GAP_DP) / 2f;
        for (int i = 0; i < items.size(); i++) {
            DockButton button = items.get(i).button();
            RectF span = faceSpan(cells.get(i), pills, plateHeight, gapHalf, mSpan);
            DockButtonLook.Face face = DockButtonLook.face(button);
            int width = Math.max(1, Math.round(span.width() - 2f * capInsetPx(face, cells.get(i), pills)));
            // An app's label is capped when it shows, so it is laid out inside the cap too.
            int legendWidth = face == DockButtonLook.Face.APP_ICON
                ? Math.max(1, Math.round(span.width() - 2f * gapHalf)) : width;
            Layout legend = null;
            // An App button's label is laid out too: it stands in for an icon over the budget.
            if (face == DockButtonLook.Face.LEGEND || face == DockButtonLook.Face.APP_ICON) {
                String text = DockButtonLook.legend(mContext, button);
                TextPaint paint = paintFor(DockButtonLook.size(button, text));
                if (!text.isEmpty()) legend = fittedLine(text, paint, legendWidth, Layout.Alignment.ALIGN_CENTER);
            }
            mLegends.add(legend);
            boolean iconFace = face == DockButtonLook.Face.TOOL_GLYPH || face == DockButtonLook.Face.ACTION_ICON;
            mFaces.add(face);
            mFaceIcons.add(iconFace ? iconOf(button.tap()) : null);
            mNumbers.add(iconFace ? numberOf(button.tap()) : null);
            // An icon's name stands under it; one that carries a number or a second key keeps its room for that.
            String name = mNamed && iconFace && button.up() == null && numberOf(button.tap()) == null
                && button.tap().kind() == DockAct.Kind.ACTION
                ? DockActionFace.caption(mContext, button.tap().value()) : null;
            mNames.add(name == null ? null : nameLine(name));
            DockAct upAct = button.up();
            mUpIcons.add(upAct != null && DockButtonLook.upIcon(button) != 0 ? markOf(upAct) : null);
            String up = DockButtonLook.upLegend(mContext, button);
            mUpLegends.add(up == null ? null : line(up, mUpPaint,
                Math.max(1, width - Math.round(dp(DockButtonLook.UP_END_DP))), Layout.Alignment.ALIGN_OPPOSITE));
        }
    }

    /** The Button names setting: an icon button carries its name under the icon. */
    private boolean mNamed;
    @NonNull private final List<NameLine> mNames = new ArrayList<>();
    @NonNull private final TextPaint mNamePaint = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    /** A name's size, and the most it grows to with the font scale: it shares its cell with the icon. */
    private static final float NAME_SP = 9f;
    private static final float NAME_MAX_DP = 11f;

    void setNames(boolean on) {
        mNamed = on;
    }

    /** {@code name} as the line under an icon; made when placing, never per frame. */
    @NonNull
    NameLine nameLine(@NonNull String name) {
        mNamePaint.setTextSize(Math.min(mKit.sp(NAME_SP), dp(NAME_MAX_DP)));
        return new NameLine(name, new TextPaint(mNamePaint));
    }

    /** The number a number button's {@code act} carries ("3" for Go to pane 3), or null. */
    @Nullable
    static String numberOf(@NonNull DockAct act) {
        if (act.kind() != DockAct.Kind.ACTION) return null;
        int number = com.termux.app.controlbar.dock.DockCatalogue.numberOf(
            com.termux.shared.termux.tools.ToolAliases.canonical(act.value()));
        return number < 0 ? null : String.valueOf(number);
    }

    /**
     * Whether a button with {@code face} over {@code cell} sits on a faint cap: every face but an
     * app's icon, and an action's icon on a plate that holds a Dock tool, which wears none.
     */
    static boolean capped(@NonNull DockButtonLook.Face face, @NonNull RectF cell, @NonNull List<RectF> pills) {
        if (face == DockButtonLook.Face.ACTION_ICON)
            // By index: this runs for each button of each frame.
            for (int i = 0; i < pills.size(); i++) {
                RectF pill = pills.get(i);
                if (pill instanceof DockPlate && ((DockPlate) pill).holdsTool
                    && pill.contains(cell.centerX(), cell.centerY())) return false;
            }
        return face != DockButtonLook.Face.APP_ICON;
    }

    /** How far a cap stands in from each side of its cells: half the gap between the bar's chips. */
    private float capInsetPx(@NonNull DockButtonLook.Face face, @NonNull RectF cell, @NonNull List<RectF> pills) {
        return capped(face, cell, pills) ? dp(ControlBarView.INNER_GAP_DP) / 2f : 0f;
    }

    /**
     * The cap of a button over {@code cell} (its whole span): the plate's height centred in the cell,
     * {@code insetPx} in from each side, into {@code out}.
     */
    static void capRect(@NonNull RectF cell, float plateHeightPx, float insetPx, @NonNull RectF out) {
        float half = Math.min(plateHeightPx, cell.height()) / 2f;
        float in = Math.min(insetPx, cell.width() / 2f);
        out.set(cell.left + in, cell.centerY() - half, cell.right - in, cell.centerY() + half);
    }

    /**
     * A cap's shape: {@link #capRect} into {@code out}; returns its corner, {@code cornerPx} at most,
     * half its height at most. The one rule the cap is drawn by and the editor's ring is framed by.
     */
    static float capShape(@NonNull RectF cell, float plateHeightPx, float insetPx, float cornerPx, @NonNull RectF out) {
        capRect(cell, plateHeightPx, insetPx, out);
        return Math.min(cornerPx, out.height() / 2f);
    }

    /**
     * The span a button's face lays out across, into {@code out}: its cell, but in a plate down a
     * rail only its cap's width ({@link #capShapeIn}) and {@code gapHalfPx} either side, as a cell
     * holds its cap, so its legend and swipe-up marks keep on the cap.
     */
    @NonNull
    static RectF faceSpan(@NonNull RectF cell, @NonNull List<RectF> pills, float plateHeightPx, float gapHalfPx,
                          @NonNull RectF out) {
        out.set(cell);
        if (downPlateOf(cell, pills) == null) return out;
        float half = Math.min(plateHeightPx, cell.width()) / 2f + gapHalfPx;
        out.left = Math.max(cell.left, cell.centerX() - half);
        out.right = Math.min(cell.right, cell.centerX() + half);
        return out;
    }

    /** The plate down a rail {@code cell} stands in, or null. */
    @Nullable
    private static DockPlate downPlateOf(@NonNull RectF cell, @NonNull List<RectF> pills) {
        for (int p = 0; p < pills.size(); p++) {
            RectF pill = pills.get(p);
            if (pill instanceof DockPlate && ((DockPlate) pill).down
                && pill.contains(cell.centerX(), cell.centerY())) return (DockPlate) pill;
        }
        return null;
    }

    /**
     * {@link #capShape} for a button standing in one of {@code pills}: in a plate down a rail the cap
     * lies along the plate, a plate across (centred in the cell) and {@code insetPx} in from the
     * cell's ends, so it keeps inside the plate's sides; anywhere else, as {@link #capShape}.
     */
    static float capShapeIn(@NonNull RectF cell, @NonNull List<RectF> pills, float plateHeightPx, float insetPx,
                            float cornerPx, @NonNull RectF out) {
        if (downPlateOf(cell, pills) == null) return capShape(cell, plateHeightPx, insetPx, cornerPx, out);
        float half = Math.min(plateHeightPx, cell.width()) / 2f;
        float in = Math.min(insetPx, cell.height() / 2f);
        out.set(cell.centerX() - half, cell.top + in, cell.centerX() + half, cell.bottom - in);
        return Math.min(cornerPx, out.width() / 2f);
    }

    /**
     * A group's plate into {@code out}: as tall as a cap ({@code plateHeightPx}) on a one-line
     * group, and from the first line's cap to the last line's on a taller one ({@link DockPlate});
     * returns its corner (half a cap's height). A one-line plate beside the pinned apps wears their
     * capsule's height and corner instead ({@link DockPlate#matchApps}).
     */
    static float pillShape(@NonNull RectF pill, float plateHeightPx, @NonNull RectF out) {
        if (pill instanceof DockPlate && ((DockPlate) pill).matchesApps()) {
            DockPlate plate = (DockPlate) pill;
            out.set(pill.left, plate.appsTop(), pill.right, plate.appsBottom());
            return Math.min(plate.appsCorner, out.height() / 2f);
        }
        int lines = pill instanceof DockPlate ? ((DockPlate) pill).lines : 1;
        float gap = pill instanceof DockPlate ? ((DockPlate) pill).gapPx : 0f;
        // Its breadth is held to a plate's; its length runs the whole group. Down a rail the
        // breadth is the width: the plate runs from its first cell to its last, top to bottom.
        boolean down = pill instanceof DockPlate && ((DockPlate) pill).down;
        float line = ((down ? pill.width() : pill.height()) - (lines - 1) * gap) / lines;
        boolean fills = pill instanceof DockPlate && ((DockPlate) pill).fillsColumn;
        float half = Math.min(fills ? line - gap : plateHeightPx, line) / 2f;
        float inset = line / 2f - half;
        if (down) out.set(pill.left + inset, pill.top, pill.right - inset, pill.bottom);
        else out.set(pill.left, pill.top + inset, pill.right, pill.bottom - inset);
        // Placed in a bar, the plate wears the bar's piece corner; a capsule before.
        if (pill instanceof DockPlate && !Float.isNaN(((DockPlate) pill).cornerPx)) {
            return Math.min(((DockPlate) pill).cornerPx, half);
        }
        return half;
    }

    /**
     * The shape button {@code i} (over {@code cell}) is drawn as at rest, into {@code out}, and its corner:
     * inside a pill, its cells' part of the pill's capsule (the capsule's corner); else its cap as
     * {@link #draw} draws it. The Dock editor's ring takes exactly this.
     */
    float restShape(int i, @NonNull RectF cell, @NonNull List<RectF> pills, @NonNull DockItem item,
                    @NonNull DockButtonArt appArt, @NonNull RectF out) {
        float plateHeight = dp(DockButtonLook.PLATE_DP);
        float part = pillPart(cell, pills, plateHeight, out);
        if (part >= 0f) return part;
        DockButton button = item.button();
        DockButtonLook.Face face = i < mFaces.size() ? mFaces.get(i) : DockButtonLook.Face.LEGEND;
        boolean cap = capped(face, cell, pills) || (face == DockButtonLook.Face.APP_ICON && button != null
            && appArt.icon(button.tap()) == null && (appArt.unfit(button.tap()) || appArt.absent(button.tap())));
        return capShape(cell, plateHeight, cap ? dp(ControlBarView.INNER_GAP_DP) / 2f : 0f,
            dp(DockButtonLook.PLATE_CORNER_DP), out);
    }

    /**
     * {@code cell}'s part of the pill it stands in, into {@code out}: the pill's capsule
     * ({@link #pillShape}) across the cell's span; returns the capsule's corner, or -1 when the
     * cell stands in no pill. What {@link #drawPills} draws behind a key or a tool in a pill.
     */
    static float pillPart(@NonNull RectF cell, @NonNull List<RectF> pills, float plateHeightPx,
                          @NonNull RectF out) {
        for (int p = 0; p < pills.size(); p++) {
            RectF pill = pills.get(p);
            if (!pill.contains(cell.centerX(), cell.centerY())) continue;
            float radius = pillShape(pill, plateHeightPx, out);
            if (pill instanceof DockPlate && ((DockPlate) pill).down) {
                // Down a rail the cell's part runs along the plate and keeps its width.
                out.top = Math.max(pill.top, cell.top);
                out.bottom = Math.min(pill.bottom, cell.bottom);
                out.left = Math.max(out.left, cell.left);
                out.right = Math.min(out.right, cell.right);
                return radius;
            }
            out.left = Math.max(pill.left, cell.left);
            out.right = Math.min(pill.right, cell.right);
            // On a plate of several lines the cell's part is its own lines'.
            out.top = Math.max(out.top, cell.top);
            out.bottom = Math.min(out.bottom, cell.bottom);
            return radius;
        }
        return -1f;
    }

    /**
     * The plate {@code cell} stands in, drawn ({@link #pillShape}), into {@code out}, and its
     * corner; -1 when it stands in none.
     */
    static float plateOf(@NonNull RectF cell, @NonNull List<RectF> pills, float plateHeightPx,
                         @NonNull RectF out) {
        for (int p = 0; p < pills.size(); p++) {
            RectF pill = pills.get(p);
            if (pill.contains(cell.centerX(), cell.centerY())) return pillShape(pill, plateHeightPx, out);
        }
        return -1f;
    }

    /** Where the swipe-up marks start: {@code upTopPx} below the cap's top, or the cell's when there is no cap. */
    static float markTopPx(@NonNull RectF cell, @NonNull RectF cap, boolean capped, float upTopPx) {
        return (capped ? cap.top : cell.top) + upTopPx;
    }

    /** The drawable {@code act} draws: a mode's or a Dock tool's own, else one shared per resource; loaded here, never in draw. */
    @Nullable
    private Drawable iconOf(@NonNull DockAct act) {
        Drawable cued = mCues == null ? null : mCues.glyph(act);
        if (cued != null) return cued;
        // The Text field is drawn as a tool but wears its own glyph, not the keyboard's.
        ControlBarTool tool = act.kind() == DockAct.Kind.TEXT_FIELD ? null : DockButtonLook.toolOf(act);
        Drawable own = tool == null ? null : mToolIcons.get(tool);
        if (own != null) return own;
        return shared(DockActionFace.icon(act));
    }

    /** The small mark {@code act} draws as a second key: a mode's is still, as its cue plays on its own button. */
    @Nullable
    private Drawable markOf(@NonNull DockAct act) {
        return DockModes.Mode.of(act) == null ? iconOf(act) : shared(DockActionFace.icon(act));
    }

    /** The one drawable of {@code res}, whichever buttons draw it. */
    @Nullable
    private Drawable shared(int res) {
        if (res == 0) return null;
        Drawable shared = mActionIcons.get(res);
        if (shared == null) {
            Drawable loaded = ContextCompat.getDrawable(mContext, res);
            if (loaded == null) return null;
            shared = loaded.mutate();
            mActionIcons.put(res, shared);
        }
        return shared;
    }

    /** The text button {@code index} draws as its legend, after {@link #prepare}; null when it draws none. */
    @Nullable
    CharSequence legendText(int index) {
        Layout legend = index >= 0 && index < mLegends.size() ? mLegends.get(index) : null;
        return legend == null ? null : legend.getText();
    }

    /** The layout button {@code index} draws as its legend, after {@link #prepare}, for a test. */
    @Nullable
    Layout legendLine(int index) {
        return index >= 0 && index < mLegends.size() ? mLegends.get(index) : null;
    }

    /**
     * A tool cell's Label as one line {@code width} wide, drawn in place of the tool's glyph: the same
     * sizes, face, Nerd Font spans and fitting as an ordinary button's legend. Made when placing, never per frame.
     */
    @NonNull
    Layout toolLabel(@NonNull DockButton button, @NonNull String label, int width) {
        mSymbolPaint.setTextSize(mKit.sp(DockButtonLook.SYMBOL_SP));
        mWordPaint.setTextSize(mKit.sp(DockButtonLook.WORD_SP));
        mTextPaint.setTextSize(mKit.sp(DockButtonLook.TEXT_SP));
        // Its own paint: the tool drawer tints it to the tool's ink.
        return fittedLine(label, new TextPaint(paintFor(DockButtonLook.size(button, label))), width,
            Layout.Alignment.ALIGN_CENTER);
    }

    @NonNull
    private TextPaint paintFor(@NonNull DockButtonLook.Size size) {
        switch (size) {
            case SYMBOL: return mSymbolPaint;
            case TEXT: return mTextPaint;
            default: return mWordPaint;
        }
    }

    /** The smallest a legend shrinks to, of its size, before it is ellipsized instead. */
    static final float LEGEND_MIN_SCALE = 0.75f;

    /**
     * The text size (px) a legend {@code naturalWidth} wide at {@code size} takes to fit {@code width}:
     * {@code size} when it already fits, else shrunk in proportion, never under {@link #LEGEND_MIN_SCALE}.
     */
    static float fittedSizePx(float size, float naturalWidth, float width) {
        if (naturalWidth <= width || naturalWidth <= 0f || width <= 0f) return size;
        return Math.max(size * LEGEND_MIN_SCALE, size * width / naturalWidth);
    }

    /**
     * A legend line that stays inside its cell: shrunk to {@link #LEGEND_MIN_SCALE} when it is too
     * wide, then ellipsized. The shared paint is copied only for a legend that shrinks.
     */
    @NonNull
    private Layout fittedLine(@NonNull String text, @NonNull TextPaint paint, int width,
                              @NonNull Layout.Alignment alignment) {
        CharSequence shown = NerdFontSpans.span(mContext, text);
        float natural = Layout.getDesiredWidth(shown, 0, shown.length(), paint);
        float size = fittedSizePx(paint.getTextSize(), natural, width);
        if (size < paint.getTextSize()) {
            paint = new TextPaint(paint);
            paint.setTextSize(size);
        }
        return line(text, paint, width, alignment);
    }

    /** One line of {@code text} {@code width} wide, ellipsized; registered symbols drawn as icons. */
    @NonNull
    private Layout line(@NonNull String text, @NonNull TextPaint paint, int width,
                        @NonNull Layout.Alignment alignment) {
        CharSequence shown = NerdFontSpans.span(mContext, text);
        return StaticLayout.Builder.obtain(shown, 0, shown.length(), paint, width)
            .setAlignment(alignment)
            .setMaxLines(1)
            .setEllipsize(TextUtils.TruncateAt.END)
            .setIncludePad(false)
            .build();
    }

    /**
     * The rows' groups' plates, the capsule glass behind what they hold: drawn
     * before everything else in the card, so a pill holding a block or a tool stands behind it too.
     * {@code readings} hold readings alone, and those of {@code fullLine} fill their line's height.
     */
    void drawPills(@NonNull Canvas canvas, @NonNull List<RectF> pills,
                   @NonNull java.util.function.Predicate<RectF> readings,
                   @NonNull java.util.function.Predicate<RectF> fullLine) {
        float plateHeight = dp(DockButtonLook.PLATE_DP);
        for (int i = 0; i < pills.size(); i++) {
            RectF pill = pills.get(i);
            drawPill(canvas, pill, plateHeight, readings.test(pill), fullLine.test(pill));
        }
    }

    /** One group's pill: {@code readings}, it holds nothing to press; {@code fullLine}, one of them stands taller than a glyph's line. */
    void drawPill(@NonNull Canvas canvas, @NonNull RectF pill, float plateHeightPx, boolean readings, boolean fullLine) {
        if (pill instanceof DockPlate && ((DockPlate) pill).away) return;
        // Every group wears the one piece corner on all four corners, wherever it stands.
        float corner = pillShape(pill, plateHeightPx, mPlate);
        mKit.capsule.draw(canvas, mPlate, corner, mKit.capsuleBacking, mKit.ink,
            readings ? CapsuleLook.Role.STATUS : CapsuleLook.Role.TOOLS, fullLine);
    }

    /** The rows' dividers as placed ({@link DockButtonRows#placeDividers}): thin rules in the ink, faint. */
    void drawDividers(@NonNull Canvas canvas, @NonNull List<RectF> dividers) {
        if (dividers.isEmpty()) return;
        mPlatePaint.setStyle(Paint.Style.FILL);
        mPlatePaint.setColor(alpha(mKit.ink, DockButtonLook.DIVIDER_ALPHA));
        for (int i = 0; i < dividers.size(); i++) {
            RectF rule = dividers.get(i);
            canvas.drawRoundRect(rule, rule.width() / 2f, rule.width() / 2f, mPlatePaint);
        }
    }

    /** The scale every button's name fits at, 1 for none: names side by side are one size. */
    float namesScale(@NonNull List<DockItem> items, @NonNull List<RectF> cells, @NonNull List<RectF> pills) {
        float plateHeight = dp(DockButtonLook.PLATE_DP);
        float names = 1f;
        for (int i = 0; i < items.size() && i < cells.size() && i < mNames.size() && i < mFaces.size(); i++) {
            NameLine name = mNames.get(i);
            DockButtonLook.Face face = mFaces.get(i);
            if (name == null || face != DockButtonLook.Face.TOOL_GLYPH && face != DockButtonLook.Face.ACTION_ICON) continue;
            RectF cell = cells.get(i);
            float corner = capShapeIn(cell, pills, plateHeight, capped(face, cell, pills) ? dp(ControlBarView.INNER_GAP_DP) / 2f : 0f,
                dp(DockButtonLook.PLATE_CORNER_DP), mPlate);
            names = Math.min(names, mTools.nameScale(cell, dp(ToolDrawer.TOOL_ICON_DP), name, pills,
                capped(face, cell, pills) ? mPlate : null, corner));
        }
        return names;
    }

    /** The most the names are drawn at: what the tools beside the buttons have room for. */
    private float mMostNames = 1f;

    void setMostNames(float scale) {
        mMostNames = scale;
    }

    /**
     * The button rows' buttons as placed ({@link #drawPills} drew their pills): each button in {@code cells} in the
     * state {@code modifiers} gives it ({@link DockAct#MODIFIERS}' order), dimmed when it acts on
     * a pane and no pane would take it ({@code keyTarget} false); the button at {@code pressed}
     * (-1 for none) under the finger; Go to Display dims while {@code displayOpen} is false. App buttons draw the icon {@code appArt} holds, or their
     * label when it did not fit its budget.
     */
    void draw(@NonNull Canvas canvas, @NonNull List<DockItem> items, @NonNull List<RectF> cells,
              @NonNull List<RectF> pills, @NonNull DockButtonLook.State[] modifiers, boolean keyTarget,
              boolean displayOpen, @NonNull DockButtonArt appArt, int pressed) {
        if (items.isEmpty()) return;
        float plateHeight = dp(DockButtonLook.PLATE_DP);
        int ink = mKit.ink;
        int accent = mKit.litInk();
        float names = Math.min(mMostNames, namesScale(items, cells, pills));
        for (int i = 0; i < items.size() && i < cells.size(); i++) {
            DockButton button = items.get(i).button();
            RectF cell = cells.get(i);
            int mod = DockButtonLook.modifierIndex(button);
            DockButtonLook.State state = DockButtonLook.state(button,
                mod >= 0 && mod < modifiers.length ? modifiers[mod] : null);
            if (mCues != null && Boolean.TRUE.equals(mCues.on(button.tap()))) state = DockButtonLook.State.ON;
            if (i == pressed && state == DockButtonLook.State.REST) state = DockButtonLook.State.PRESSED;
            boolean dimmed = DockButtonLook.looksDimmed(button, keyTarget, displayOpen);
            DockButtonLook.Face face = i < mFaces.size() ? mFaces.get(i) : DockButtonLook.Face.LEGEND;
            // An app's label stands in for a missing or over-budget icon: it sits on a cap like any legend.
            // While the icon loads, or once it shows, the app button stays bare.
            Drawable appIcon = face == DockButtonLook.Face.APP_ICON ? appArt.icon(button.tap()) : null;
            boolean cap = capped(face, cell, pills) || (face == DockButtonLook.Face.APP_ICON && appIcon == null
                && (appArt.unfit(button.tap()) || appArt.absent(button.tap())));
            float gapHalf = dp(ControlBarView.INNER_GAP_DP) / 2f;
            float inset = capInsetPx(face, cell, pills);
            RectF span = faceSpan(cell, pills, plateHeight, gapHalf, mSpan);
            float corner = capShapeIn(cell, pills, plateHeight, cap ? gapHalf : 0f,
                dp(DockButtonLook.PLATE_CORNER_DP), mPlate);
            mEndCorner = endOfPlate(cell, pills, plateHeight, mPlate, mEndPlate);
            // The swipe-up marks hang from the cap's top, or the cell's when there is no cap.
            float markTop = markTopPx(cell, mPlate, cap, dp(DockButtonLook.UP_TOP_DP));
            com.termux.app.chrome.RetroCaseSkin plastic = face == DockButtonLook.Face.APP_ICON && !cap ? null : mKit.plastic();
            boolean glass = plastic == null || !plastic.hides();
            // A mode that is on wears a lit tool's plate, with no cap under it to darken it.
            if (glass && cap && state != DockButtonLook.State.ON) {
                mPlatePaint.setStyle(Paint.Style.FILL);
                mPlatePaint.setColor(mKit.onGlass(alpha(ink, DockButtonLook.CAP_FILL)));
                // A cap at a capsule's end down a rail is cut to its round end; one in the card's
                // corner runs with the card's arc there.
                if (mEndCorner >= 0f) drawInEnd(canvas, corner, 0f);
                else if (mKit.card.corners(mPlate, corner)) mKit.card.draw(canvas, mPlate, 0f, mPlatePaint);
                else canvas.drawRoundRect(mPlate, corner, corner, mPlatePaint);
            }
            if (glass) {
                drawPlate(canvas, DockButtonLook.plate(state), ink, accent);
                if (i == pressed && state == DockButtonLook.State.ON) {
                    drawPlate(canvas, DockButtonLook.Plate.INK_FAINT, ink, accent);
                }
            }
            int legendInk = inkOf(DockButtonLook.ink(state, dimmed), ink, accent);
            if (plastic != null) {
                boolean lit = DockButtonLook.plate(state) != DockButtonLook.Plate.NONE
                    && DockButtonLook.plate(state) != DockButtonLook.Plate.INK_FAINT;
                mKeyCorner = plastic.cornerPx(corner);
                float gap = dp(ToolDrawer.KEY_GAP_DP);
                boolean down = downPlateOf(cell, pills) != null;
                mPlate.inset(down ? 0f : gap, down ? gap : 0f);
                plastic.drawPiece(canvas, mPlate, PIECE, lit, i == pressed, mKeyShape);
                mPlate.inset(down ? 0f : -gap, down ? -gap : 0f);
                legendInk = dimmed ? ColorUtils.setAlphaComponent(plastic.printOn(PIECE, lit, legendInk), Color.alpha(legendInk))
                    : plastic.printOn(PIECE, lit, legendInk);
            }
            int printed = canvas.save();
            if (plastic != null) canvas.translate(0f, plastic.printShiftPx(PIECE, i == pressed));
            switch (face) {
                case TOOL_GLYPH:
                case ACTION_ICON:
                    NameLine name = i < mNames.size() ? mNames.get(i) : null;
                    Drawable faceIcon = i < mFaceIcons.size() ? mFaceIcons.get(i) : null;
                    if (name != null) {
                        mTools.drawNamed(canvas, faceIcon, cell, dp(ToolDrawer.TOOL_ICON_DP), legendInk, name,
                            pills, cap ? mPlate : null, corner, names);
                    } else {
                        mTools.drawIcon(canvas, faceIcon, cell, dp(ToolDrawer.TOOL_ICON_DP), legendInk);
                    }
                    String number = i < mNumbers.size() ? mNumbers.get(i) : null;
                    if (number != null) {
                        mNumberPaint.setColor(legendInk);
                        canvas.drawText(number, mPlate.right - dp(DockButtonLook.UP_END_DP),
                            mPlate.bottom - dp(DockButtonLook.NUMBER_BOTTOM_DP), mNumberPaint);
                    }
                    break;
                case APP_ICON: {
                    if (appIcon != null && button.tap().value().startsWith(com.termux.app.launcher.LauncherEntries.PACKAGE)) {
                        // The launcher's own entries are bare glyphs: drawn as the tools beside them are.
                        mTools.drawIcon(canvas, appIcon, cell, dp(ToolDrawer.TOOL_ICON_DP), legendInk);
                    } else if (appIcon != null) {
                        drawApp(canvas, appIcon, cell, dimmed);
                    } else if (cap) {
                        // Over the icons' budget, or the app has no icon: the button reads as its
                        // label. While an icon is still loading the plate stays bare, so no label
                        // flashes before it.
                        drawLine(canvas, i < mLegends.size() ? mLegends.get(i) : null, span.left + gapHalf,
                            cell.centerY(), legendInk, true);
                    }
                    break;
                }
                default:
                    drawLine(canvas, i < mLegends.size() ? mLegends.get(i) : null, span.left + inset,
                        cell.centerY(), legendInk, true);
                    break;
            }
            if (waits(button) > 0) drawWaits(canvas, cell);
            Layout up = i < mUpLegends.size() ? mUpLegends.get(i) : null;
            if (up != null) {
                int upInk = ColorUtils.setAlphaComponent(legendInk,
                    Math.round(Color.alpha(legendInk) * DockButtonLook.UP_INK));
                drawLine(canvas, up, span.left + inset, markTop, upInk, false);
            }
            Drawable upIcon = i < mUpIcons.size() ? mUpIcons.get(i) : null;
            if (upIcon != null) {
                int upInk = ColorUtils.setAlphaComponent(legendInk,
                    Math.round(Color.alpha(legendInk) * DockButtonLook.UP_INK));
                float size = dp(DockButtonLook.UP_GLYPH_DP);
                float cx = Math.max(span.left + inset + size / 2f, span.right - inset - dp(DockButtonLook.UP_END_DP) - size / 2f);
                float cy = markTop + size / 2f;
                mUpGlyphCell.set(cx, cy, cx, cy);
                mTools.drawIcon(canvas, upIcon, mUpGlyphCell, size, upInk);
            }
            if (DockButtonLook.underline(state)) {
                float w = dp(DockButtonLook.LOCK_LINE_WIDTH_DP) / 2f;
                float bottom = mPlate.bottom - dp(DockButtonLook.LOCK_LINE_BOTTOM_DP);
                mPlatePaint.setColor(legendInk);
                canvas.drawRect(cell.centerX() - w, bottom - dp(DockButtonLook.LOCK_LINE_HEIGHT_DP),
                    cell.centerX() + w, bottom, mPlatePaint);
            }
            canvas.restoreToCount(printed);
        }
    }

    /** The action whose button has a count at its glyph's corner: so many there wait for the user. */
    @NonNull private String mWaits = "";
    private int mWaiting;
    private static final float WAITS_DP = 14f, WAITS_TEXT_DP = 9.5f;
    @NonNull private final Paint mWaitsText = new Paint(Paint.ANTI_ALIAS_FLAG);

    /** Whether that changed. */
    boolean setWaits(@NonNull String action, int waiting) {
        if (action.equals(mWaits) && waiting == mWaiting) return false;
        mWaits = action;
        mWaiting = waiting;
        return true;
    }

    /** How many behind {@code button} wait for the user. */
    int waits(@NonNull DockButton button) {
        return button.tap().kind() == DockAct.Kind.ACTION && mWaits.equals(button.tap().value()) ? mWaiting : 0;
    }

    private void drawWaits(@NonNull Canvas canvas, @NonNull RectF cell) {
        float glyph = dp(ToolDrawer.TOOL_ICON_DP) / 2f, half = dp(WAITS_DP) / 2f;
        int ink = mKit.litInk();
        mPlatePaint.setStyle(Paint.Style.FILL);
        mPlatePaint.setColor(ink);
        // Beside the glyph more than on it, and within its button.
        float x = Math.min(cell.centerX() + glyph + dp(4f), cell.right - half), y = cell.centerY() - glyph + dp(2.5f);
        canvas.drawCircle(x, y, half, mPlatePaint);
        mWaitsText.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        mWaitsText.setTextAlign(Paint.Align.CENTER);
        mWaitsText.setTextSize(dp(WAITS_TEXT_DP));
        mWaitsText.setColor(ColorUtils.calculateLuminance(ink) > 0.4 ? Color.BLACK : Color.WHITE);
        canvas.drawText(mWaiting > 9 ? "9+" : String.valueOf(mWaiting), x, y - (mWaitsText.ascent() + mWaitsText.descent()) / 2f, mWaitsText);
    }

    /** One of the Dock's page dots and the air between two, in dp, and the share of the ink of a page not in front. */
    private static final float PAGE_DOT_WIDTH_DP = 18f;
    private static final float PAGE_DOT_HEIGHT_DP = 3f;
    private static final float PAGE_DOT_GAP_DP = 4f;
    private static final float PAGE_DOT_INK = 0.28f;

    /**
     * The Dock's page dots: {@code pages} short lines centred on {@code centreX}, their bottom just
     * above {@code bottom}, the one at {@code position} (in pages) lit, as the pinned
     * apps' page line is; {@code alpha} fades the whole of them.
     */
    void drawPageDots(@NonNull Canvas canvas, float centreX, float bottom, int pages, float position,
                      float alpha) {
        if (pages <= 1 || alpha <= 0f) return;
        float w = dp(PAGE_DOT_WIDTH_DP);
        float h = dp(PAGE_DOT_HEIGHT_DP);
        float step = w + dp(PAGE_DOT_GAP_DP);
        float left = centreX - (pages * step - dp(PAGE_DOT_GAP_DP)) / 2f;
        float top = bottom - h - dp(AppDeckLayout.INSET_DP) / 2f;
        mPlatePaint.setColor(ColorUtils.setAlphaComponent(mKit.ink, Math.round(255f * PAGE_DOT_INK * alpha)));
        for (int i = 0; i < pages; i++) {
            mPlate.set(left + i * step, top, left + i * step + w, top + h);
            canvas.drawRoundRect(mPlate, h / 2f, h / 2f, mPlatePaint);
        }
        float active = left + Math.max(0f, Math.min(pages - 1, position)) * step;
        mPlatePaint.setColor(ColorUtils.setAlphaComponent(mKit.pageLight(), Math.round(255f * alpha)));
        mPlate.set(active, top, active + w, top + h);
        canvas.drawRoundRect(mPlate, h / 2f, h / 2f, mPlatePaint);
    }

    /** The cap in {@link #mPlate} with this corner, cut as {@link #drawPlate} cuts it. */
    private float mKeyCorner;
    @NonNull private final com.termux.app.chrome.RetroCaseSkin.Shape mKeyShape = this::drawCap;

    /** What a button is of the case the bar is dressed as. */
    @NonNull private static final com.termux.app.chrome.RetroCaseSkin.Piece PIECE =
        com.termux.app.chrome.RetroCaseSkin.Piece.TOOL;

    /** The case has no capsule for a button to be cut to; only the card's own corner carves it. */
    private void drawCap(@NonNull Canvas canvas, @NonNull Paint paint) {
        float corner = Math.min(mKeyCorner, mPlate.height() / 2f);
        if (mKit.card.cornersAtRest(mPlate, corner)) mKit.card.draw(canvas, mPlate, 0f, paint);
        else canvas.drawRoundRect(mPlate, corner, corner, paint);
    }

    private void drawPlate(@NonNull Canvas canvas, @NonNull DockButtonLook.Plate plate, int ink, int accent) {
        if (plate == DockButtonLook.Plate.NONE) return;
        float corner = Math.min(dp(DockButtonLook.PLATE_CORNER_DP), mPlate.height() / 2f);
        // The cap's shape: in the card's corner, that corner runs with the card's arc.
        boolean carved = mKit.card.corners(mPlate, corner);
        mPlatePaint.setStyle(Paint.Style.FILL);
        switch (plate) {
            case INK_FAINT:
                mPlatePaint.setColor(mKit.onGlass(alpha(ink, DockButtonLook.PRESSED_PLATE)));
                break;
            case ACCENT_WASH:
            case ACCENT_FAINT:
                mPlatePaint.setColor(mKit.onGlass(alpha(accent, DockButtonLook.ARMED_PLATE)));
                break;
            default:
                mPlatePaint.setColor(mKit.onGlass(accent));
                break;
        }
        if (mEndCorner >= 0f) drawInEnd(canvas, corner, 0f);
        else if (carved) mKit.card.draw(canvas, mPlate, 0f, mPlatePaint);
        else canvas.drawRoundRect(mPlate, corner, corner, mPlatePaint);
        if (plate != DockButtonLook.Plate.ACCENT_FAINT) return;
        float stroke = dp(DockButtonLook.ARMED_OUTLINE_DP);
        mPlatePaint.setStyle(Paint.Style.STROKE);
        mPlatePaint.setStrokeWidth(stroke);
        mPlatePaint.setColor(mKit.onGlass(alpha(accent, DockButtonLook.ARMED_OUTLINE)));
        mPlate.inset(stroke / 2f, stroke / 2f);
        if (mEndCorner >= 0f) drawInEnd(canvas, corner, stroke / 2f);
        else if (carved) mKit.card.draw(canvas, mPlate, stroke / 2f, mPlatePaint);
        else canvas.drawRoundRect(mPlate, corner, corner, mPlatePaint);
        mPlate.inset(-stroke / 2f, -stroke / 2f);
        mPlatePaint.setStyle(Paint.Style.FILL);
    }

    /**
     * The shape of the capsule down a rail ({@link #pillShape}) into {@code out} when {@code cap}
     * reaches into one of its round ends, so the cap must be cut to it; its corner, or -1.
     */
    static float endOfPlate(@NonNull RectF cell, @NonNull List<RectF> pills, float plateHeightPx,
                            @NonNull RectF cap, @NonNull RectF out) {
        DockPlate plate = downPlateOf(cell, pills);
        if (plate == null) return -1f;
        float corner = pillShape(plate, plateHeightPx, out);
        return cap.top < out.top + corner || cap.bottom > out.bottom - corner ? corner : -1f;
    }

    /**
     * {@link #mPlate} with {@code corner}, cut to the capsule's end ({@link #mEndPlate}); both
     * {@code insetPx} in, for a stroke.
     */
    private void drawInEnd(@NonNull Canvas canvas, float corner, float insetPx) {
        mCapPath.rewind();
        mCapPath.addRoundRect(mPlate, corner, corner, android.graphics.Path.Direction.CW);
        mEndInset.set(mEndPlate);
        mEndInset.inset(insetPx, insetPx);
        float end = Math.max(0f, mEndCorner - insetPx);
        mEndPath.rewind();
        mEndPath.addRoundRect(mEndInset, end, end, android.graphics.Path.Direction.CW);
        mCapPath.op(mEndPath, android.graphics.Path.Op.INTERSECT);
        canvas.drawPath(mCapPath, mPlatePaint);
    }

    private void drawApp(@NonNull Canvas canvas, @NonNull Drawable icon, @NonNull RectF cell, boolean dimmed) {
        int size = Math.round(Math.min(dp(DockButtonLook.APP_ICON_DP), Math.min(cell.width(), cell.height())));
        int l = Math.round(cell.centerX() - size / 2f);
        int t = Math.round(cell.centerY() - size / 2f);
        icon.setBounds(l, t, l + size, t + size);
        icon.setAlpha(dimmed ? Math.round(255 * DockButtonLook.DIM_INK) : 255);
        icon.draw(canvas);
    }

    /** Draws {@code line} from {@code left}, centred on {@code y} or hung from it. */
    private void drawLine(@NonNull Canvas canvas, @Nullable Layout line, float left, float y, int color,
                          boolean centred) {
        if (line == null) return;
        line.getPaint().setColor(color);
        int save = canvas.save();
        canvas.translate(left, centred ? y - line.getHeight() / 2f : y);
        line.draw(canvas);
        canvas.restoreToCount(save);
    }

    private int inkOf(@NonNull DockButtonLook.Ink role, int ink, int accent) {
        switch (role) {
            case DIM: return alpha(ink, DockButtonLook.DIM_INK);
            case ACCENT: return accent;
            case ON_ACCENT: return onAccent(accent);
            default: return ink;
        }
    }

    /** A dark ink on a light accent (a light one on a dark accent), of the accent's own hue. */
    static int onAccent(int accent) {
        boolean light = ColorUtils.calculateLuminance(accent | 0xFF000000) > 0.5;
        return ColorUtils.blendARGB(accent | 0xFF000000, light ? Color.BLACK : Color.WHITE, 0.8f);
    }

    private static int alpha(int color, float fraction) {
        return ColorUtils.setAlphaComponent(color, Math.round(Color.alpha(color) * fraction));
    }
}
