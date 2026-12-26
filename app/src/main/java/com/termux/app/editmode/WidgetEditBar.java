package com.termux.app.editmode;

import android.content.Context;
import android.graphics.drawable.Drawable;

import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.widget.TextView;

import androidx.annotation.DrawableRes;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.VisibleForTesting;

import com.google.android.material.color.MaterialColors;
import com.termux.R;

import java.util.Arrays;

/**
 * The edit bar while widgets are being edited (#506): the same strip as the rest of edit mode, with
 * the widget screen's own chips (Add widget, and the grid's size, which opens its wheels), a Help
 * glyph, the selected widget's own settings gear and bin (only while one is selected), and the Undo, Revert and Done glyphs. It replaces the square toolbar the Widgets page's corner used to
 * carry, so nothing that toolbar did is lost. The owner says what each does and how many changes
 * the session holds.
 */
public final class WidgetEditBar extends android.widget.FrameLayout {

    /** What the bar's chips and glyphs do. */
    public interface Actions {
        void onAddWidget();
        /** The grid chip: open the grid's size, hanging off {@code chip}. */
        void onGridSize(@NonNull View chip);
        /** Help: what the old toolbar's ? opened. */
        void onHelp();
        void onUndo();
        void onRevert();
        void onDone();
        /** The selected widget's bin. Never shown by a bar that does not call {@link #setWidgetActions}. */
        default void onRemoveWidget() { }
        /** The selected widget's settings gear. */
        default void onWidgetSettings() { }
        /**
         * A name in edit mode's selection path: a parent's selects that parent, the last opens the
         * list of everything. Only on a bar made {@link #forEditMode}.
         */
        default void onPathSegment(@NonNull com.termux.app.things.BarPath.Segment segment) { }
        /** The bar's Back glyph: what the system's Back does. Only on a bar made {@link #forEditMode}. */
        default void onBack() { }
    }

    /**
     * Edit mode's one bar: Back, the selection's path, Undo, Revert, Done (spec "One bar"). The grid
     * chip stays away and Help shows only on the Dock's board ({@link #showHelp}); {@link #setPath}
     * fills the middle. It offers no Add (developer, 2026-12-12): widgets come from Home's hold
     * menu, and each card keeps its own way to add or replace.
     */
    @NonNull
    public static WidgetEditBar forEditMode(@NonNull Context context, @NonNull Actions actions,
                                            @Nullable com.termux.app.surfaces.EditSurfaceLook.Glass glass) {
        com.termux.app.surfaces.EditSurfaceLook.StageLook stage =
            com.termux.app.surfaces.EditSurfaceLook.stageLook(context);
        WidgetEditBar bar = new WidgetEditBar(context, actions, glass, stage);
        bar.mActions = actions;
        bar.mGridChip.setVisibility(GONE);
        bar.mHelp.setVisibility(GONE);
        bar.mHelp.say(context.getString(R.string.dock_editor_card_help));
        bar.mAddChip.setText(R.string.edit_mode_add_chip);
        bar.mAddChip.setContentDescription(context.getString(R.string.edit_mode_add_label));
        bar.setAddShown(false);
        float density = context.getResources().getDisplayMetrics().density;
        // Back first, at the bar's start: it does what the system's Back does.
        EditGlyphButton back = new EditGlyphButton(context, R.drawable.ic_category_back_arrow, stage.ink,
            stage.accent, stage.onAccent);
        back.dim(true);
        back.say(context.getString(R.string.edit_mode_back));
        back.setOnClickListener(view -> actions.onBack());
        bar.mStrip.addView(back, 0);
        bar.mBack = back;
        PathRow path = new PathRow(context);
        path.setOrientation(android.widget.LinearLayout.HORIZONTAL);
        path.setGravity(Gravity.CENTER_VERTICAL);
        path.setMinimumHeight(dp(density, EditModeController.TOUCH_DP + 8));
        // Plain text on the stage, no pill: the parents fainter, the last name strong.
        int pad = dp(density, EditModeController.STRIP_PATH_PAD_DP);
        path.setPadding(pad, 0, pad, 0);
        bar.mStrip.addView(path, bar.mStrip.indexOfChild(bar.mAddChip) + 1);
        bar.mPath = path;
        bar.mStrip.bindFlexible(path);
        return bar;
    }

    @Nullable private Actions mActions;
    /** The stage's colours when the bar stands on edit mode's stage; null on the widget editor's glass bar. */
    @Nullable private final com.termux.app.surfaces.EditSurfaceLook.StageLook mStage;
    /** Edit mode's Back glyph, at the bar's start; null on the widget editor's bar. */
    @Nullable private EditGlyphButton mBack;

    /** Edit mode's Back glyph, for a test; null on the widget editor's bar. */
    @androidx.annotation.VisibleForTesting
    @Nullable
    View backButton() {
        return mBack;
    }
    @Nullable private PathRow mPath;
    /** The path the bar shows, as one line, so it is rebuilt only when it changed. */
    @NonNull private String mPathShown = "";

    /** What stands in the path's place while one page has a choice of its own there ({@link #setCentre}). */
    @Nullable private View mCentre;

    /**
     * Puts {@code centre} (Edit Dock's Home, Terminal, Display) in the path's place, between Back and
     * Undo; Revert goes with the path, Undo alone takes steps back there. Null brings both back.
     */
    public void setCentre(@Nullable View centre) {
        if (centre == mCentre || mPath == null) return;
        if (mCentre != null) mCentre.setVisibility(GONE);
        mCentre = centre;
        if (centre != null) {
            if (centre.getParent() != mStrip) {
                mStrip.addView(centre, mStrip.indexOfChild(mPath) + 1, new android.view.ViewGroup.LayoutParams(
                    android.view.ViewGroup.LayoutParams.MATCH_PARENT, android.view.ViewGroup.LayoutParams.WRAP_CONTENT));
            }
            centre.setVisibility(VISIBLE);
        }
        mPath.setVisibility(centre == null ? VISIBLE : GONE);
        mRevert.setVisibility(centre == null ? VISIBLE : GONE);
        mStrip.bindFlexible(centre == null ? mPath : centre);
        mStrip.requestLayout();
    }

    /** Shows or hides the Add chip (edit mode's bar has none); compares first. */
    public void setAddShown(boolean shown) {
        int wanted = shown ? VISIBLE : GONE;
        if (mAddChip.getVisibility() != wanted) mAddChip.setVisibility(wanted);
    }

    /** Whether the Add chip shows, for a test. */
    @androidx.annotation.VisibleForTesting
    public boolean addShown() {
        return mAddChip.getVisibility() == VISIBLE;
    }

    /**
     * Shows the selection's path ({@code Home › Clock}); each name is a button. Set only when it
     * changed, so a refresh never lays the bar out again for nothing.
     */
    public void setPath(@NonNull java.util.List<com.termux.app.things.BarPath.Segment> segments) {
        PathRow path = mPath;
        Actions actions = mActions;
        if (path == null || actions == null) return;
        Context context = getContext();
        String separator = context.getString(R.string.edit_mode_path_separator);
        String key = com.termux.app.things.BarPath.spoken(segments, "\u0000");
        if (key.equals(mPathShown) && path.getChildCount() > 0) return;
        mPathShown = key;
        path.removeAllViews();
        // The path stands on the stage: names take its ink, parents at a lower emphasis.
        int ink = mStage != null ? mStage.ink
            : MaterialColors.getColor(context, com.google.android.material.R.attr.colorOnSurface, 0xFFFFFFFF);
        int faint = parentInk(ink);
        // The mark that stands for parents the row had no room for; the row measures it to nothing
        // while every name fits.
        TextView mark = new TextView(context);
        mark.setText(R.string.edit_mode_path_dropped);
        mark.setTextColor(faint);
        mark.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        mark.setSingleLine(true);
        mark.setGravity(Gravity.CENTER_VERTICAL);
        mark.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        path.addView(mark);
        for (int i = 0; i < segments.size(); i++) {
            com.termux.app.things.BarPath.Segment segment = segments.get(i);
            if (i > 0) {
                TextView cut = new TextView(context);
                cut.setText(separator.trim());
                cut.setTextColor(faint);
                cut.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
                cut.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
                cut.setPadding(dp(context.getResources().getDisplayMetrics().density, 4), 0,
                    dp(context.getResources().getDisplayMetrics().density, 4), 0);
                path.addView(cut);
            }
            TextView name = new TextView(context);
            name.setText(segment.label);
            name.setSingleLine(true);
            name.setEllipsize(android.text.TextUtils.TruncateAt.END);
            name.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
            name.setTextColor(segment.last ? ink : faint);
            if (segment.last) name.setTypeface(null, android.graphics.Typeface.BOLD);
            name.setMinHeight(dp(context.getResources().getDisplayMetrics().density, EditModeController.TOUCH_DP));
            name.setGravity(Gravity.CENTER_VERTICAL);
            name.setContentDescription(segment.last
                ? context.getString(R.string.edit_mode_path_list_label, segment.label)
                : context.getString(R.string.edit_mode_path_parent_label, segment.label));
            name.setOnClickListener(view -> actions.onPathSegment(segment));
            path.addView(name);
        }
    }

    /** Parents' emphasis on the pill, of the on-colour's own alpha. */
    static final float PARENT_ALPHA = 0.7f;

    /** {@code ink} at the parents' lower emphasis (its alpha scaled, the hue kept). */
    @androidx.annotation.ColorInt
    static int parentInk(@androidx.annotation.ColorInt int ink) {
        int alpha = Math.round(android.graphics.Color.alpha(ink) * PARENT_ALPHA);
        return (ink & 0x00FFFFFF) | (alpha << 24);
    }

    /**
     * The selection's path on one line: when the row is narrower than its names, whole parent names
     * go from the left, a "…" standing for them ({@link PathFit}); the last name, the thing
     * selected, stays whole, and one that alone is too long is ended with an ellipsis. Children are
     * the mark, then name, separator, name, separator, name.
     */
    private static final class PathRow extends android.widget.LinearLayout {
        PathRow(@NonNull Context context) {
            super(context);
        }

        @Override
        protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
            super.onMeasure(MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED), heightMeasureSpec);
            int count = getChildCount();
            if (count < 2) return;
            View mark = getChildAt(0);
            int padding = getPaddingLeft() + getPaddingRight();
            int height = MeasureSpec.makeMeasureSpec(getMeasuredHeight(), MeasureSpec.AT_MOST);
            int names = count / 2;
            int total = padding;
            boolean limited = MeasureSpec.getMode(widthMeasureSpec) != MeasureSpec.UNSPECIFIED;
            int available = limited ? MeasureSpec.getSize(widthMeasureSpec) - padding : Integer.MAX_VALUE;
            // Child 1 + 2n is name n; child 2n is the separator before name n.
            float[] widths = new float[names];
            for (int n = 0; n < names; n++) widths[n] = getChildAt(1 + 2 * n).getMeasuredWidth();
            float separator = count > 2 ? getChildAt(2).getMeasuredWidth() : 0f;
            int first = limited
                ? PathFit.firstShown(widths, separator, mark.getMeasuredWidth(), available) : 0;
            if (first == 0) mark.measure(MeasureSpec.makeMeasureSpec(0, MeasureSpec.EXACTLY), height);
            int used = first == 0 ? 0 : mark.getMeasuredWidth();
            for (int i = 1; i < count; i++) {
                View child = getChildAt(i);
                boolean separatorChild = (i & 1) == 0;
                int n = separatorChild ? i / 2 : (i - 1) / 2;
                // Dropped: the names before the first shown and their separators; the first shown
                // keeps its own separator, which follows the mark.
                boolean dropped = n < first;
                if (dropped) {
                    child.measure(MeasureSpec.makeMeasureSpec(0, MeasureSpec.EXACTLY), height);
                } else {
                    used += child.getMeasuredWidth();
                }
            }
            if (limited && used > available) {
                // Only the current name is left and it alone is too long: it ends with an ellipsis.
                View lastName = getChildAt(count - 1);
                int room = Math.max(0, lastName.getMeasuredWidth() - (used - available));
                lastName.measure(MeasureSpec.makeMeasureSpec(room, MeasureSpec.EXACTLY), height);
                used = available;
            }
            total += used;
            setMeasuredDimension(limited ? Math.min(total, MeasureSpec.getSize(widthMeasureSpec)) : total,
                getMeasuredHeight());
        }
    }

    /** The path's names as they stand, for a test. */
    @VisibleForTesting @Nullable public android.view.ViewGroup pathView() { return mPath; }

    @NonNull private final EditStripLayout mStrip;
    @NonNull private final TextView mAddChip;
    @NonNull private final TextView mGridChip;
    @NonNull private final EditGlyphButton mSettings;
    @NonNull private final EditGlyphButton mBin;
    @NonNull private final EditGlyphButton mHelp;
    @NonNull private final EditGlyphButton mUndo;
    @NonNull private final EditGlyphButton mRevert;
    @NonNull private final EditGlyphButton mDone;
    private int mChanges = -1;
    /** The strip wears the sheets' glass only while the bar is VISIBLE (it is kept GONE between sessions). */
    @NonNull private final com.termux.app.surfaces.EditSurfaceLook.Dresser mLook;

    /** Dresses or releases the strip's glass by the bar's visibility; the owner calls it after changing it. */
    public void syncLook() {
        mLook.sync(mStrip);
    }

    /** The Look changed: a strip wearing glass asks for it again. */
    public void redressLook() {
        mLook.redress();
    }

    @Override
    protected void onVisibilityChanged(@NonNull View changed, int visibility) {
        super.onVisibilityChanged(changed, visibility);
        if (changed == this && mLook != null) mLook.sync(mStrip);
    }

    public WidgetEditBar(@NonNull Context context, @NonNull Actions actions) {
        this(context, actions, null);
    }

    /** {@code glass}: the sheets' glass the strip wears; null wears the solid sheet fill. */
    public WidgetEditBar(@NonNull Context context, @NonNull Actions actions,
                         @Nullable com.termux.app.surfaces.EditSurfaceLook.Glass glass) {
        this(context, actions, glass, null);
    }

    /**
     * {@code stage}: the colours of edit mode's stage when the bar stands on it, bare, with no
     * glass; null for the glass sheet the widget editor's bar wears.
     */
    private WidgetEditBar(@NonNull Context context, @NonNull Actions actions,
                          @Nullable com.termux.app.surfaces.EditSurfaceLook.Glass glass,
                          @Nullable com.termux.app.surfaces.EditSurfaceLook.StageLook stage) {
        super(context);
        mStage = stage;
        float density = context.getResources().getDisplayMetrics().density;
        mStrip = new EditStripLayout(context);
        mStrip.setPadding(dp(density, stage != null ? 4 : 16), dp(density, 4), dp(density, 4), dp(density, 4));
        mLook = new com.termux.app.surfaces.EditSurfaceLook.Dresser(glass);
        if (stage == null) {
            mLook.track(mStrip, dp(density, EditModeController.TOUCH_DP));
            mLook.sync(mStrip);
        }
        mStrip.setClickable(true);
        addView(mStrip, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));
        int ink = stage != null ? stage.ink
            : MaterialColors.getColor(context, com.google.android.material.R.attr.colorOnSurface, 0xFFFFFFFF);
        int accent = stage != null ? stage.accent
            : MaterialColors.getColor(context, androidx.appcompat.R.attr.colorPrimary, 0xFF6750A4);
        int onAccent = stage != null ? stage.onAccent
            : MaterialColors.getColor(context, com.google.android.material.R.attr.colorOnPrimary, 0xFFFFFFFF);

        mAddChip = chip(context, R.drawable.ic_rl_add, ink, density, stage != null);
        mAddChip.setText(R.string.widget_edit_add_chip);
        mAddChip.setContentDescription(context.getString(R.string.widget_add));
        mAddChip.setOnClickListener(view -> actions.onAddWidget());
        mStrip.addView(mAddChip);
        mGridChip = chip(context, R.drawable.ic_rl_grid, ink, density, stage != null);
        mGridChip.setOnClickListener(view -> actions.onGridSize(view));
        mStrip.addView(mGridChip);

        // The selected widget's own actions, the bin in the warning tint. They flow with the chips,
        // not with Undo/Revert/Done, so a narrow pane wraps them onto a line rather than clipping.
        mSettings = new EditGlyphButton(context, R.drawable.ic_rl_settings, ink, accent, onAccent);
        mSettings.dim(true);
        mSettings.say(context.getString(R.string.widget_edit_settings_label));
        mSettings.setOnClickListener(view -> actions.onWidgetSettings());
        mSettings.setVisibility(GONE);
        mStrip.addView(mSettings);
        int error = MaterialColors.getColor(context, androidx.appcompat.R.attr.colorError, 0xFFB3261E);
        mBin = new EditGlyphButton(context, R.drawable.ic_rl_delete, error, accent, onAccent);
        mBin.dim(true);
        mBin.say(context.getString(R.string.widget_edit_remove_label));
        mBin.setOnClickListener(view -> actions.onRemoveWidget());
        mBin.setVisibility(GONE);
        mStrip.addView(mBin);

        mHelp = new EditGlyphButton(context, R.drawable.ic_rl_help, ink, accent, onAccent);
        mHelp.dim(true);
        mHelp.say(context.getString(R.string.widget_edit_help_label));
        mHelp.setOnClickListener(view -> actions.onHelp());
        mStrip.addView(mHelp);
        mUndo = new EditGlyphButton(context, R.drawable.ic_edit_bar_undo, ink, accent, onAccent);
        mUndo.setOnClickListener(view -> actions.onUndo());
        mStrip.addView(mUndo);
        mRevert = new EditGlyphButton(context, R.drawable.ic_edit_bar_revert, ink, accent, onAccent);
        mRevert.setOnClickListener(view -> actions.onRevert());
        mStrip.addView(mRevert);
        mDone = new EditGlyphButton(context, R.drawable.ic_edit_bar_done, ink, accent, onAccent);
        mDone.setOnClickListener(view -> actions.onDone());
        mStrip.addView(mDone);
        mStrip.bind(Arrays.asList(mHelp, mUndo, mRevert, mDone), null);
        setChanges(0);
    }

    /**
     * The selected widget's actions: the bin while {@code selected}, the gear too when that widget
     * {@code hasSettings}. Visibility is set only when it changes.
     */
    public void setWidgetActions(boolean selected, boolean hasSettings) {
        show(mBin, selected);
        show(mSettings, selected && hasSettings);
    }

    /**
     * Cancels a bin or gear press under way: the selection moved to another widget, and the
     * press must not act on that one when the finger lifts.
     */
    public void cancelWidgetPresses() {
        cancelPress(mBin);
        cancelPress(mSettings);
    }

    /** How far past the bin's own button a carried widget still counts as over it, in dp. */
    private static final int BIN_SLOP_DP = 12;
    /** The bin grows under a carried widget until its disc fills the room its button has, and no more. */
    private static final float BIN_HOT_SCALE =
        (EditGlyphButton.CIRCLE_DP + 2f * EditGlyphButton.GAP_DP) / EditGlyphButton.CIRCLE_DP;
    private static final long BIN_HOT_MS = 120L;
    private final int[] mBinAt = new int[2];
    private boolean mBinHot;

    /** Whether a widget carried by a finger at ({@code rawX}, {@code rawY}) on screen is over the bin. */
    public boolean isOverBin(float rawX, float rawY) {
        if (!mBin.isShown() || mBin.getWidth() <= 0) return false;
        mBin.getLocationOnScreen(mBinAt);
        int slop = dp(getResources().getDisplayMetrics().density, BIN_SLOP_DP);
        // Read off its middle, which stays put while the bin grows.
        float x = mBinAt[0] + mBin.getWidth() * mBin.getScaleX() / 2f;
        float y = mBinAt[1] + mBin.getHeight() * mBin.getScaleY() / 2f;
        return Math.abs(rawX - x) <= mBin.getWidth() / 2f + slop
            && Math.abs(rawY - y) <= mBin.getHeight() / 2f + slop;
    }

    /** The bin lit while a carried widget is over it: letting go there removes the widget. */
    public void lightBin(boolean lit, boolean animate) {
        if (mBinHot == lit) return;
        mBinHot = lit;
        if (lit) {
            mBin.hot(MaterialColors.getColor(getContext(), androidx.appcompat.R.attr.colorError, 0xFFB3261E),
                MaterialColors.getColor(getContext(), com.google.android.material.R.attr.colorOnError, 0xFFFFFFFF));
        } else {
            mBin.dim(true);
        }
        float scale = lit ? BIN_HOT_SCALE : 1f;
        mBin.animate().cancel();
        if (animate) mBin.animate().scaleX(scale).scaleY(scale).setDuration(BIN_HOT_MS).start();
        else {
            mBin.setScaleX(scale);
            mBin.setScaleY(scale);
        }
    }

    private static void cancelPress(@NonNull View view) {
        long now = android.os.SystemClock.uptimeMillis();
        android.view.MotionEvent cancel = android.view.MotionEvent.obtain(now, now,
            android.view.MotionEvent.ACTION_CANCEL, 0f, 0f, 0);
        view.onTouchEvent(cancel);
        cancel.recycle();
    }

    private static void show(@NonNull View view, boolean visible) {
        int want = visible ? VISIBLE : GONE;
        if (view.getVisibility() != want) view.setVisibility(want);
    }

    /** The grid chip reads the grid's size: columns by rows. */
    public void setGrid(int columns, int rows) {
        Context context = getContext();
        String text = context.getString(R.string.widget_grid_size_tab, columns, rows);
        if (text.contentEquals(mGridChip.getText())) return;
        mGridChip.setText(text);
        mGridChip.setContentDescription(
            context.getString(R.string.widget_edit_grid_chip_label, columns, rows));
    }

    /**
     * How many changes the session holds: Undo and Revert are live from the first, and Done fills
     * and counts them, as edit mode's own bar does.
     */
    public void setChanges(int changes) {
        setChanges(changes, changes > 0, changes > 0);
    }

    /**
     * As {@link #setChanges(int)} for a session whose Undo and Revert do not follow Done's count:
     * {@code changes} is what Done would keep, {@code canUndo} and {@code canRevert} say which glyphs are live.
     */
    public void setChanges(int changes, boolean canUndo, boolean canRevert) {
        int key = changes * 4 + (canUndo ? 2 : 0) + (canRevert ? 1 : 0);
        if (key == mChanges) return;
        mChanges = key;
        android.content.res.Resources res = getResources();
        boolean any = changes > 0;
        mUndo.dim(canUndo);
        mUndo.say(res.getString(canUndo ? R.string.edit_mode_undo_label : R.string.edit_mode_undo_label_none));
        mRevert.dim(canRevert);
        mRevert.say(canRevert ? res.getQuantityString(R.plurals.edit_mode_revert_label, changes, changes)
            : res.getString(R.string.edit_mode_revert_label_none));
        // Nothing to keep: on edit mode's stage Done rests as a soft disc like Back, the accent kept
        // for when there is something; the widget editor's bar keeps its ring.
        if (any) mDone.fill(); else if (mStage != null) mDone.dim(true); else mDone.ring(false);
        mDone.badge(changes);
        mDone.say(any ? res.getQuantityString(R.plurals.edit_mode_done_label, changes, changes)
            : res.getString(R.string.edit_mode_done_label_none));
    }

    @VisibleForTesting @NonNull public View addChip() { return mAddChip; }
    @VisibleForTesting @NonNull public TextView gridChip() { return mGridChip; }
    @VisibleForTesting @NonNull public View settingsButton() { return mSettings; }
    @VisibleForTesting @NonNull public View binButton() { return mBin; }
    @VisibleForTesting @NonNull public View helpButton() { return mHelp; }
    @VisibleForTesting @NonNull public View undoButton() { return mUndo; }
    @VisibleForTesting @NonNull public View revertButton() { return mRevert; }
    @VisibleForTesting @NonNull public View doneButton() { return mDone; }

    /** Whether Undo and Revert are live. */
    @VisibleForTesting public boolean canUndo() { return mUndo.isEnabled(); }

    /** Done's badge, "" while there is nothing to count. */
    @VisibleForTesting @NonNull public CharSequence doneBadge() { return mDone.badgeText(); }

    /** A plain strip chip, as edit mode's own: a glyph and a word in a pill of the ink's faint fill. */
    @NonNull
    private static TextView chip(@NonNull Context context, @DrawableRes int glyph, int ink,
                                 float density, boolean onStage) {
        TextView chip = new TextView(context);
        chip.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        chip.setTextColor(ink);
        chip.setGravity(Gravity.CENTER);
        chip.setSingleLine(true);
        chip.setMinHeight(dp(density, EditModeController.TOUCH_DP + 8));
        Drawable icon = context.getDrawable(glyph);
        if (icon != null) {
            icon = icon.mutate();
            icon.setTint(ink);
            int size = dp(density, 16);
            icon.setBounds(0, 0, size, size);
            chip.setCompoundDrawablesRelative(icon, null, null, null);
            chip.setCompoundDrawablePadding(dp(density, 6));
        }
        float pillRadius = dp(density, EditModeController.STRIP_PILL_DP) / 2f;
        Drawable pill = onStage
            ? com.termux.app.surfaces.EditSurfaceLook.stagePill(ink, pillRadius)
            : com.termux.app.surfaces.EditSurfaceLook.raisedPill(context, false, pillRadius);
        int vertical = Math.max(0, (dp(density, EditModeController.TOUCH_DP + 8)
            - dp(density, EditModeController.STRIP_PILL_DP)) / 2);
        int gap = dp(density, EditModeController.STRIP_CHIP_GAP_DP);
        chip.setBackground(com.termux.app.surfaces.EditSurfaceLook.chipBackground(pill,
            (ink & 0x00FFFFFF) | (0x33 << 24), gap, vertical));
        // A background with insets puts its own padding on the view: the text keeps the pill's room.
        int pad = gap + dp(density, EditModeController.STRIP_CHIP_PAD_DP);
        chip.setPadding(pad, 0, pad, 0);
        return chip;
    }

    private static int dp(float density, int value) {
        return Math.round(value * density);
    }
}
