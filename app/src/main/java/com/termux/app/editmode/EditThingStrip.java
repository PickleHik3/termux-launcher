package com.termux.app.editmode;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.LayerDrawable;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.DrawableRes;
import androidx.annotation.IdRes;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.StringRes;

import com.termux.R;
import com.termux.app.surfaces.EditSurfaceLook;
import com.termux.app.things.ThingIds;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

/**
 * The strip under the miniature: the seven things edit mode changes (Global, Wallpaper, Home,
 * Workspace, Dock, Status, Keyboard), one row that scrolls sideways where it does not fit. A tap
 * selects that thing; the selected one is lit. Lit state is set only when it changes.
 */
@SuppressLint("ViewConstructor")
final class EditThingStrip extends HorizontalScrollView {

    /** The things in strip order, with their names and glyphs. */
    static final String[] THINGS = {ThingIds.GLOBAL, ThingIds.WALLPAPER, ThingIds.HOME,
        ThingIds.WORKSPACE, ThingIds.DOCK, ThingIds.KEYBOARD};
    @StringRes private static final int[] NAMES = {R.string.edit_mode_strip_global,
        R.string.edit_mode_wallpaper_chip, R.string.edit_mode_card_home, R.string.edit_mode_card_windows,
        R.string.edit_mode_card_control_bar, R.string.edit_mode_card_keyboard};
    @DrawableRes private static final int[] GLYPHS = {R.drawable.ic_ms_palette, R.drawable.ic_ms_wallpaper,
        R.drawable.ic_ms_home, R.drawable.ic_ms_desktop_windows, R.drawable.ic_ms_dock_to_bottom,
        R.drawable.ic_ms_keyboard};

    /** The entries' view ids, in strip order. */
    @IdRes static final int[] IDS = {R.id.edit_strip_global, R.id.edit_strip_wallpaper,
        R.id.edit_strip_home, R.id.edit_strip_workspace, R.id.edit_strip_dock,
        R.id.edit_strip_keyboard};

    /** A chip's width and height, dp: with its side margins six chips stand whole across a 411 dp screen. */
    static final int CHIP_WIDTH_DP = 60;
    /** The least a chip narrows to where the names need more than the row has, dp: a finger's width. */
    private static final int CHIP_LEAST_DP = 48;
    static final int CHIP_HEIGHT_DP = 56;
    /** The round button's diameter and the glyph in it, dp, and the name's alpha at rest. */
    private static final int CIRCLE_DP = 36;
    private static final int GLYPH_DP = 20;
    private static final int NAME_ALPHA = 0xBF;
    private static final int NAME_SP = 11;

    @NonNull private final List<TextView> mChips = new ArrayList<>();
    @Nullable private String mLit;
    private boolean mLitShown;

    EditThingStrip(@NonNull Context context, @NonNull Consumer<String> tap) {
        super(context);
        setHorizontalScrollBarEnabled(false);
        setFillViewport(false);
        setClipToPadding(false);
        float density = context.getResources().getDisplayMetrics().density;
        LinearLayout row = new Row(context);
        row.setOrientation(LinearLayout.HORIZONTAL);
        int gap = Math.round(4 * density);
        row.setPadding(gap, 0, gap, 0);
        for (int i = 0; i < THINGS.length; i++) {
            String thing = THINGS[i];
            TextView chip = new TextView(context);
            chip.setText(NAMES[i]);
            chip.setTextSize(TypedValue.COMPLEX_UNIT_SP, NAME_SP);
            chip.setSingleLine(true);
            chip.setEllipsize(TextUtils.TruncateAt.END);
            chip.setGravity(Gravity.CENTER);
            chip.setMinWidth(Math.round(CHIP_LEAST_DP * density));
            chip.setMinimumWidth(Math.round(CHIP_LEAST_DP * density));
            chip.setMinHeight(Math.round(CHIP_HEIGHT_DP * density));
            chip.setPadding(gap / 2, gap, gap / 2, gap);
            chip.setCompoundDrawablePadding(Math.round(4 * density));
            chip.setTag(GLYPHS[i]);
            chip.setId(IDS[i]);
            chip.setOnClickListener(view -> tap.accept(thing));
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            params.setMargins(gap / 2, 0, gap / 2, 0);
            row.addView(chip, params);
            mChips.add(chip);
            dress(chip, false);
        }
        addView(row, new LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT));
    }

    /** The chips side by side, each as wide as {@link #widths} says. */
    private static final class Row extends LinearLayout {
        Row(@NonNull Context context) {
            super(context);
        }

        @Override
        protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
            // A sideways scroller says its own width as the size of an unspecified measure.
            int room = MeasureSpec.getSize(widthMeasureSpec) - getPaddingLeft() - getPaddingRight();
            int free = MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED);
            int[] own = new int[getChildCount()];
            for (int i = 0; i < own.length; i++) {
                View chip = getChildAt(i);
                chip.measure(free, free);
                own[i] = chip.getMeasuredWidth();
                LayoutParams params = (LayoutParams) chip.getLayoutParams();
                room -= params.leftMargin + params.rightMargin;
            }
            int full = Math.round(CHIP_WIDTH_DP * getResources().getDisplayMetrics().density);
            int[] widths = widths(room, own, full);
            for (int i = 0; i < widths.length; i++) getChildAt(i).getLayoutParams().width = widths[i];
            super.onMeasure(widthMeasureSpec, heightMeasureSpec);
        }
    }

    /**
     * The chips' widths in {@code room}: {@code full} each, or its own where its name is wider. Where
     * they do not all fit, the chips with short names give up what they have to spare, in equal
     * measure, so a long name does not push the last chip off the edge. {@code own} is the least each
     * takes; where that is still too much the row keeps its full widths and scrolls. Pure.
     */
    @NonNull
    static int[] widths(int room, @NonNull int[] own, int full) {
        int[] out = new int[own.length];
        int over = -room;
        int spare = 0;
        for (int i = 0; i < own.length; i++) {
            out[i] = Math.max(full, own[i]);
            over += out[i];
            spare += out[i] - own[i];
        }
        if (room <= 0 || over <= 0 || spare < over) return out;
        float give = over / (float) spare;
        for (int i = 0; i < own.length; i++) out[i] -= (int) Math.ceil((out[i] - own[i]) * give);
        return out;
    }

    /** Lights {@code thing}'s chip (one of {@link #THINGS}), or none for null or any other id. */
    void setLit(@Nullable String thing) {
        if (mLitShown && TextUtils.equals(thing, mLit)) return;
        mLitShown = true;
        mLit = thing;
        for (int i = 0; i < THINGS.length; i++) {
            TextView chip = mChips.get(i);
            boolean lit = THINGS[i].equals(thing);
            if (chip.isSelected() == lit && chip.getCompoundDrawables()[1] != null) continue;
            dress(chip, lit);
        }
        // The lit chip into sight after the layout its new dress asks for (the bold name can widen
        // it); with no layout due, on the next turn.
        mRevealPending = true;
        removeCallbacks(mReveal);
        post(mReveal);
    }

    @NonNull private final Runnable mReveal = () -> revealLit(false);
    /** A selection changed and its chip was not yet brought into sight (no layout yet). */
    private boolean mRevealPending;

    @Override
    protected void onLayout(boolean changed, int left, int top, int right, int bottom) {
        super.onLayout(changed, left, top, right, bottom);
        // A layout keeps the scroll where it was, except to bring a newly lit chip whole into sight.
        revealLit(true);
    }

    /**
     * Scrolls the least that shows the lit chip whole; a chip already in sight leaves the strip where
     * it stands (the user's own scroll is kept).
     */
    private void revealLit(boolean laidOut) {
        if (!mRevealPending) return;
        // A layout still due will move the chip: wait for it (onLayout comes back here).
        if (!laidOut && isLayoutRequested()) return;
        int index = indexOf(mLit);
        if (index < 0) {
            mRevealPending = false;
            return;
        }
        if (getChildCount() == 0 || getWidth() <= 0) return;
        TextView chip = mChips.get(index);
        if (chip.getWidth() <= 0) return;
        mRevealPending = false;
        View row = getChildAt(0);
        int margin = chip.getLeft() - (index == 0 ? row.getPaddingLeft() : mChips.get(index - 1).getRight());
        int chipLeft = row.getLeft() + chip.getLeft() - Math.max(0, margin);
        int chipRight = row.getLeft() + chip.getRight() + Math.max(0, margin);
        int scroll = getScrollX();
        int width = getWidth() - getPaddingLeft() - getPaddingRight();
        int to = scroll;
        if (chipLeft < scroll) to = chipLeft;
        else if (chipRight > scroll + width) to = chipRight - width;
        if (to != scroll) scrollTo(Math.max(0, to), getScrollY());
    }

    private static int indexOf(@Nullable String thing) {
        if (thing == null) return -1;
        for (int i = 0; i < THINGS.length; i++) if (THINGS[i].equals(thing)) return i;
        return -1;
    }

    /** The lit thing, or null. */
    @Nullable
    String lit() {
        return mLit;
    }

    /**
     * One entry: a round button with the thing's glyph, its name under it, no box round the pair.
     * The lit one's circle is filled and its name stronger. They stand on the stage, so they take
     * its colours.
     */
    private void dress(@NonNull TextView chip, boolean lit) {
        Context context = chip.getContext();
        float density = context.getResources().getDisplayMetrics().density;
        EditSurfaceLook.StageLook stage = EditSurfaceLook.stageLook(context);
        chip.setSelected(lit);
        chip.setTextColor(lit ? stage.ink : EditSurfaceLook.withAlpha(stage.ink, NAME_ALPHA));
        chip.setTypeface(null, lit ? Typeface.BOLD : Typeface.NORMAL);
        if (chip.getBackground() == null) {
            chip.setBackgroundResource(EditModeController.selectableBorderless(context));
        }
        int circle = Math.round(CIRCLE_DP * density);
        Drawable glyph = androidx.core.content.ContextCompat.getDrawable(context, (int) chip.getTag());
        Drawable face = EditSurfaceLook.disc(lit ? stage.accent
            : EditSurfaceLook.withAlpha(stage.ink, EditSurfaceLook.STAGE_FACE_ALPHA), circle);
        Drawable entry = face;
        if (glyph != null) {
            glyph = glyph.mutate();
            glyph.setTint(lit ? stage.onAccent : stage.ink);
            LayerDrawable layers = new LayerDrawable(new Drawable[] {face, glyph});
            int size = Math.round(GLYPH_DP * density);
            layers.setLayerSize(1, size, size);
            layers.setLayerGravity(1, Gravity.CENTER);
            entry = layers;
        }
        entry.setBounds(0, 0, circle, circle);
        chip.setCompoundDrawables(null, entry, null, null);
    }
}
