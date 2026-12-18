package com.termux.app.editmode.add;

import android.content.Context;
import android.graphics.drawable.Drawable;
import android.view.View;
import android.view.ViewGroup;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.google.android.material.button.MaterialButton;
import com.termux.app.surfaces.EditSurfaceLook;
import com.termux.app.things.AddItem;

import java.util.List;
import java.util.function.Consumer;
import java.util.function.Predicate;

/**
 * The Dock's table for a card that picks one entry (the key card): a chip per section, then the
 * section's tiles as the Layout tab draws them. A tap on a tile picks it. Shows one section at a
 * time; {@link #show} fills it again.
 */
public final class ActionTable {

    private static final int CHIP_GAP_DP = 8;
    private static final int CHIP_SIDE_PADDING_DP = 6;

    @NonNull private final LinearLayout mRoot;
    @NonNull private final LinearLayout mChips;
    @NonNull private final DockShelfFlow mFlow;
    @NonNull private final Consumer<AddItem> mPicked;
    @NonNull private List<AddItem> mItems = java.util.Collections.emptyList();
    @NonNull private Predicate<AddItem> mOffered = item -> true;
    @Nullable private String mSection;

    public ActionTable(@NonNull Context context, @NonNull Consumer<AddItem> picked) {
        mPicked = picked;
        mRoot = new LinearLayout(context);
        mRoot.setOrientation(LinearLayout.VERTICAL);
        HorizontalScrollView scroll = new HorizontalScrollView(context);
        scroll.setHorizontalScrollBarEnabled(false);
        mChips = new LinearLayout(context);
        mChips.setOrientation(LinearLayout.HORIZONTAL);
        scroll.addView(mChips);
        mRoot.addView(scroll, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT));
        mFlow = new DockShelfFlow(context);
        LinearLayout.LayoutParams flowAt = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT);
        flowAt.topMargin = dp(context, CHIP_GAP_DP);
        mRoot.addView(mFlow, flowAt);
    }

    @NonNull
    public View view() {
        return mRoot;
    }

    /** Shows {@code items} that {@code offered} lets through, in the section shown before when it still has one. */
    public void show(@NonNull List<AddItem> items, @NonNull Predicate<AddItem> offered) {
        mItems = items;
        mOffered = offered;
        fill();
    }

    private void fill() {
        Context context = mRoot.getContext();
        List<String> sections = DockShelf.sections(mItems, mOffered);
        mSection = DockShelf.shown(sections, mSection);
        mChips.removeAllViews();
        int gap = dp(context, CHIP_GAP_DP);
        for (String group : sections) {
            MaterialButton chip = new MaterialButton(context, null,
                com.google.android.material.R.attr.materialButtonOutlinedStyle);
            chip.setText(DockShelf.chipName(context, group));
            chip.setCheckable(true);
            chip.setMinWidth(0);
            chip.setMinimumWidth(0);
            int side = dp(context, CHIP_SIDE_PADDING_DP * 2);
            chip.setPaddingRelative(side, chip.getPaddingTop(), side, chip.getPaddingBottom());
            boolean chosen = group.equals(mSection);
            chip.setChecked(chosen);
            chip.setAlpha(chosen ? 1f : 0.7f);
            chip.setOnClickListener(view -> {
                mSection = group;
                fill();
            });
            LinearLayout.LayoutParams at = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
            if (mChips.getChildCount() > 0) at.setMarginStart(gap);
            mChips.addView(chip, at);
        }
        mFlow.removeAllViews();
        int ink = EditSurfaceLook.ink(context);
        for (DockTable.Cell cell : DockShelf.cells(mItems, mOffered, null, mSection)) {
            AddItem item = cell.item;
            if (item == null) continue;
            Drawable glyph = com.termux.app.controlbar.dock.editor.DockAddEntries.glyphOf(context, item);
            if (glyph != null) {
                glyph = glyph.mutate();
                glyph.setTint(ink);
            }
            View tile = DockShelfFlow.tile(context, glyph, item.label);
            tile.setContentDescription(item.label);
            tile.setOnClickListener(view -> mPicked.accept(item));
            mFlow.addView(tile);
        }
    }

    private static int dp(@NonNull Context context, int dp) {
        return Math.round(dp * context.getResources().getDisplayMetrics().density);
    }
}
