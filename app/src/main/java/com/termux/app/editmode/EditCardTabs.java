package com.termux.app.editmode;

import android.content.Context;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.view.ViewCompat;

import com.google.android.material.color.MaterialColors;
import com.termux.R;
import com.termux.app.surfaces.EditSurfaceLook;

/**
 * The one tab row of edit mode's cards: a segmented row directly under a card's title, one
 * rounded track holding a segment per tab, each tab a group of rows already built into the card. A tap shows that group and hides
 * the others, keeps the card's scroll at the top, and tells the owner which tab stands, so the
 * card is never rebuilt for a tab and the chosen tab can be carried over a rebuild
 * ({@link EditModeCarry}). The chosen segment is raised in the track; it also says "selected" aloud.
 */
public final class EditCardTabs {

    /** Told which tab stands after a tap, once the groups have switched. */
    public interface Listener {
        void tabChosen(int index);
    }

    private static final int TOUCH_DP = EditModeController.TOUCH_DP;
    /** The track's inset and the air between segments, and the corner radii (the prototype's 3, 13 and 10), dp. */
    private static final int TRACK_GAP_DP = 3;
    private static final int LABEL_SP = 13;
    private static final int LABEL_MIN_SP = 9;
    /** The track as drawn (the prototype's), dp; the row stands the touch height around it. */
    private static final int TRACK_DRAWN_DP = 36;
    private static final int TRACK_RADIUS_DP = 14;
    private static final int SEGMENT_RADIUS_DP = 11;
    /** A panel's corner radius, its side padding, and the air above and below it, dp. */
    static final int PANEL_RADIUS_DP = 15;
    private static final int PANEL_SIDE_DP = 12;
    private static final int PANEL_AIR_DP = 6;

    @NonNull private final LinearLayout mRow;
    @NonNull private final TextView[] mChips;
    @NonNull private final View[] mGroups;
    @Nullable private final Listener mListener;
    /** The stage's colours for a switch that stands on the dark ground, not on a sheet; null on a sheet. */
    @Nullable private final EditSurfaceLook.StageLook mStage;
    private int mSelected;
    private boolean mDressed;

    private EditCardTabs(@NonNull LinearLayout row, @NonNull TextView[] chips, @NonNull View[] groups,
                         @Nullable Listener listener, @Nullable EditSurfaceLook.StageLook stage) {
        mRow = row;
        mChips = chips;
        mGroups = groups;
        mListener = listener;
        mStage = stage;
    }

    /**
     * A switch of {@code labels} that stands on the stage's dark ground (the Layout tab's Home |
     * Terminal): the same row in the stage's colours, with no groups to show or hide.
     */
    @NonNull
    public static EditCardTabs buildOnStage(@NonNull Context context, @NonNull CharSequence[] labels,
                                            int selected, @Nullable Listener listener) {
        View[] groups = new View[labels.length];
        for (int i = 0; i < groups.length; i++) groups[i] = new View(context);
        return build(context, labels, groups, selected, listener, EditSurfaceLook.stageLook(context));
    }

    /** A card's tab row whose owner shows and hides the pages itself: no groups. */
    @NonNull
    static EditCardTabs buildAlone(@NonNull Context context, @NonNull int[] labels, @NonNull Listener listener) {
        CharSequence[] words = new CharSequence[labels.length];
        View[] groups = new View[labels.length];
        for (int i = 0; i < labels.length; i++) {
            words[i] = context.getString(labels[i]);
            groups[i] = new LinearLayout(context);
        }
        return build(context, words, groups, 0, listener);
    }

    /**
     * Builds the row for {@code labels}, one group each in {@code groups}, with {@code selected}
     * standing; the row is not added to any parent ({@link #row()}).
     */
    @NonNull
    public static EditCardTabs build(@NonNull Context context, @NonNull CharSequence[] labels,
                                     @NonNull View[] groups, int selected, @Nullable Listener listener) {
        return build(context, labels, groups, selected, listener, null);
    }

    @NonNull
    private static EditCardTabs build(@NonNull Context context, @NonNull CharSequence[] labels,
                                      @NonNull View[] groups, int selected, @Nullable Listener listener,
                                      @Nullable EditSurfaceLook.StageLook stage) {
        if (labels.length != groups.length) throw new IllegalArgumentException("one group per tab");
        LinearLayout row = new LinearLayout(context);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setBaselineAligned(false);
        ChipFit.even(row, true);
        TextView[] chips = new TextView[labels.length];
        EditCardTabs tabs = new EditCardTabs(row, chips, groups, listener, stage);
        float density = context.getResources().getDisplayMetrics().density;
        // One rounded track with the segments standing in it, equal widths.
        int inset = Math.round(TRACK_GAP_DP * density);
        // The track is drawn TRACK_DRAWN_DP tall inside the touch-tall row; the segments are touch-tall.
        row.setBackground(new android.graphics.drawable.InsetDrawable(
            stage != null ? EditSurfaceLook.stagePill(stage.ink, TRACK_RADIUS_DP * density)
                : EditSurfaceLook.segmentTrack(context, TRACK_RADIUS_DP * density),
            0, trackInset(density), 0, trackInset(density)));
        // After the background: a drawable with insets replaces the view's padding when it is set.
        row.setPadding(inset, 0, inset, 0);
        if (stage == null) for (View group : groups) dressPanel(group, density);
        for (int i = 0; i < labels.length; i++) {
            final int index = i;
            TextView chip = new TextView(context);
            chip.setText(labels[i]);
            chip.setTextSize(TypedValue.COMPLEX_UNIT_SP, LABEL_SP);
            chip.setTextColor(MaterialColors.getColor(context,
                com.google.android.material.R.attr.colorOnSurface, 0xFFFFFFFF));
            chip.setGravity(Gravity.CENTER);
            chip.setMinHeight(Math.round(TOUCH_DP * density));
            chip.setMinWidth(0);
            chip.setPadding(Math.round(4 * density), 0, Math.round(4 * density), 0);
            chip.setSingleLine(true);
            chip.setEllipsize(android.text.TextUtils.TruncateAt.END);
            chip.setContentDescription(labels[i]);
            chip.setOnClickListener(view -> tabs.choose(index, true));
            ChipFit.apply(chip, LABEL_MIN_SP, LABEL_SP);
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(0,
                Math.round(TOUCH_DP * density), 1f);
            if (i > 0) params.leftMargin = Math.round(TRACK_GAP_DP * density);
            row.addView(chip, params);
            chips[i] = chip;
        }
        tabs.show(Math.max(0, Math.min(selected, labels.length - 1)));
        return tabs;
    }

    /** The segmented row, to put under the card's title. */
    @NonNull
    public View row() {
        return mRow;
    }

    /**
     * Each segment as wide as its word asks: with more of them than equal ones would let read. Large text gives way
     * down to what the smallest word is at the usual size, so none is cut.
     */
    void shareByWords() {
        float pad = 2 * 4 * mRow.getResources().getDisplayMetrics().density;
        float scale = Math.max(1f, mRow.getResources().getConfiguration().fontScale);
        for (TextView chip : mChips) {
            ChipFit.apply(chip, (int) (LABEL_MIN_SP / scale), LABEL_SP);
            android.text.TextPaint bold = new android.text.TextPaint(chip.getPaint());
            bold.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
            bold.setTextSize(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, LABEL_SP, chip.getResources().getDisplayMetrics()));
            ((LinearLayout.LayoutParams) chip.getLayoutParams()).weight = bold.measureText(chip.getText().toString()) + pad;
        }
        mRow.requestLayout();
    }

    /** The tab standing now. */
    public int selected() {
        return mSelected;
    }

    /** How many tabs the row has. */
    public int count() {
        return mChips.length;
    }

    /** The tab whose rows hold {@code view}, or -1. */
    int holding(@NonNull View view) {
        for (int i = 0; i < mGroups.length; i++) if (EditModeController.isUnder(view, mGroups[i])) return i;
        return -1;
    }

    /** The tab that reads {@code words}, or -1. */
    int named(@NonNull String words) {
        for (int i = 0; i < mChips.length; i++) if (words.contentEquals(mChips[i].getText())) return i;
        return -1;
    }

    /** Shows tab {@code index} without telling the listener (a restore). */
    public void select(int index) {
        show(Math.max(0, Math.min(index, mChips.length - 1)));
    }

    /** A tap on tab {@code index}: switches, scrolls the card to its top, tells the listener. */
    void choose(int index, boolean tapped) {
        if (index == mSelected) return;
        show(index);
        if (tapped) scrollToTop();
        if (mListener != null) mListener.tabChosen(index);
    }

    private void show(int index) {
        mSelected = index;
        Context context = mRow.getContext();
        String selectedWord = context.getString(R.string.edit_mode_tab_selected);
        float density = context.getResources().getDisplayMetrics().density;
        float radius = SEGMENT_RADIUS_DP * density;
        for (int i = 0; i < mChips.length; i++) {
            boolean chosen = i == index;
            TextView chip = mChips[i];
            if (!mDressed || chip.isSelected() != chosen) {
                chip.setSelected(chosen);
                EditSurfaceLook.StageLook stage = mStage;
                chip.setBackground(chosen ? new android.graphics.drawable.InsetDrawable(
                    stage != null ? EditSurfaceLook.stageChosen(stage.accent, radius)
                        : EditSurfaceLook.segmentChosen(context, radius),
                    0, segmentInset(density), 0, segmentInset(density)) : null);
                chip.setTypeface(null, chosen ? android.graphics.Typeface.BOLD : android.graphics.Typeface.NORMAL);
                if (stage != null) chip.setTextColor(chosen ? stage.onAccent : stage.ink);
                else chip.setTextColor(chosen ? EditSurfaceLook.segmentChosenInk(context) : EditSurfaceLook.ink(context));
            }
            ViewCompat.setStateDescription(chip, chosen ? selectedWord : null);
            int wanted = chosen ? View.VISIBLE : View.GONE;
            if (mGroups[i].getVisibility() != wanted) mGroups[i].setVisibility(wanted);
        }
        mDressed = true;
    }

    private static int trackInset(float density) {
        return Math.round((TOUCH_DP - TRACK_DRAWN_DP) / 2f * density);
    }

    private static int segmentInset(float density) {
        return trackInset(density) + Math.round(TRACK_GAP_DP * density);
    }

    /**
     * The rows of one tab: each its own capsule ({@link RowCapsules}), with air above and below
     * the run. A view that is not a layout of rows (the Layout tab's scrolling list) stands in one
     * inset panel, a rounded wash.
     */
    static void dressPanel(@NonNull View group, float density) {
        if (group instanceof LinearLayout
            && ((LinearLayout) group).getOrientation() == LinearLayout.VERTICAL) {
            RowCapsules.dress((LinearLayout) group);
            airAround(group, density);
        } else {
            dressWash(group, density);
        }
    }

    /** One inset panel, a rounded wash with air above and below: the Layout tab's list and Grid box. */
    static void dressWash(@NonNull View group, float density) {
        group.setBackground(EditSurfaceLook.panel(group.getContext(), PANEL_RADIUS_DP * density));
        int side = Math.round(PANEL_SIDE_DP * density);
        group.setPadding(side, 0, side, 0);
        airAround(group, density);
    }

    private static void airAround(@NonNull View group, float density) {
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        params.topMargin = Math.round(PANEL_AIR_DP * density);
        params.bottomMargin = Math.round(PANEL_AIR_DP * density);
        group.setLayoutParams(params);
    }

    private void scrollToTop() {
        for (android.view.ViewParent parent = mRow.getParent(); parent != null; parent = parent.getParent()) {
            if (parent instanceof ScrollView) {
                ((ScrollView) parent).scrollTo(0, 0);
                return;
            }
        }
    }

    /** Adds {@code tabs} to {@code card} at {@code index} with the gap every first control has under a title. */
    public static void addTo(@NonNull LinearLayout card, int index, @NonNull EditCardTabs tabs, int gapPx) {
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        params.topMargin = gapPx;
        card.addView(tabs.row(), index, params);
    }
}
