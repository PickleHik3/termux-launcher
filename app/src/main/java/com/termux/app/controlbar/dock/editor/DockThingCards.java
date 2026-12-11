package com.termux.app.controlbar.dock.editor;

import android.content.Context;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.HorizontalScrollView;
import android.widget.ImageButton;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.DrawableRes;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.R;
import com.termux.app.controlbar.BarReadingSwitches;
import com.termux.app.controlbar.ReadingKind;
import com.termux.app.controlbar.dock.DockBlock;
import com.termux.app.controlbar.dock.DockItem;
import com.termux.app.controlbar.dock.DockLayout;
import com.termux.app.controlbar.dock.DockLayoutKind;
import com.termux.app.controlbar.dock.DockLimits;
import com.termux.app.controlbar.dock.edit.DockEdit;
import com.termux.app.controlbar.dock.editor.DockEditorController.Card;
import com.termux.app.controlbar.dock.editor.DockEditorGestures.Selection;
import com.termux.app.editmode.EditCardTabs;
import com.termux.app.editmode.EditSession;
import com.termux.app.surfaces.EditSurfaceLook;

/**
 * The cards of the Dock's things in edit mode, built into a holder from the Dock editor's model: an
 * item's (the Button card, or a block's width), a row's, a group's (Ungroup), several items'
 * and the Dock card's grid section. Glyphs in the head: replace and bin, as on a widget's card.
 */
final class DockThingCards {

    private DockThingCards() {}

    /** The card of what is selected in the Dock: one item, one row, or several items. */
    static void selection(@NonNull ViewGroup holder, @NonNull DockEditorController controller,
                          @NonNull DockEditorApps apps, @NonNull Runnable replace,
                          @NonNull DockThings.EditMode editMode, boolean arranging, boolean open,
                          @NonNull Runnable toggle) {
        Context context = holder.getContext();
        Selection selection = controller.selection();
        if (selection.row >= 0) {
            DockEditorCards.build(Card.ROW, holder, controller, apps);
            head(holder, glyph(context, R.drawable.ic_rl_delete, R.string.dock_editor_remove,
                controller::removeSelected));
            return;
        }
        if (selection.group != null) {
            com.termux.app.controlbar.dock.DockGroup group = controller.groupAt(selection.group);
            if (group == null) return;
            groupStrip(context, holder, group, controller::ungroup);
            return;
        }
        DockEdit.Spot single = selection.single();
        if (single != null) {
            DockItem item = controller.itemAt(single);
            if (item == null) return;
            ImageButton replaceGlyph = glyph(context, R.drawable.ic_ms_find_replace, R.string.dock_things_replace, replace);
            ImageButton removeGlyph = glyph(context, R.drawable.ic_rl_delete, R.string.dock_editor_remove,
                controller::removeSelected);
            if (arranging && !open) {
                // A group packed full has no free cell to take it by: its items offer Ungroup.
                if (controller.groupAt(single) != null) {
                    strip(context, holder, item, hasForm(item), toggle, glyph(context, R.drawable.ic_dk_ungroup,
                        R.string.dock_editor_ungroup, controller::ungroup), replaceGlyph, removeGlyph);
                } else {
                    strip(context, holder, item, hasForm(item), toggle, replaceGlyph, removeGlyph);
                }
                return;
            }
            if (item.isBlock()) blockCard(context, holder, controller, single, item, editMode);
            else DockEditorCards.build(Card.BUTTON, holder, controller, apps);
            if (arranging) {
                // The form's title line is the strip again: a tap on it closes the form.
                ImageButton chevron = chevron(context, true, toggle);
                head(holder, chevron, replaceGlyph, removeGlyph);
                LinearLayout column = firstColumn(holder);
                if (column != null && column.getChildAt(0) instanceof LinearLayout) {
                    column.getChildAt(0).setOnClickListener(v -> toggle.run());
                }
            } else {
                head(holder, replaceGlyph, removeGlyph);
            }
            return;
        }
        if (selection.items.isEmpty()) return;
        int count = selection.items.size();
        LinearLayout column = DockEditorLook.card(context, holder,
            context.getResources().getQuantityString(R.plurals.dock_editor_selected, count, count));
        head(holder, glyph(context, R.drawable.ic_rl_delete, R.string.dock_editor_remove, controller::removeSelected));
    }

    /** A selected group's line: its name, its size in cells, and Ungroup. */
    private static void groupStrip(@NonNull Context context, @NonNull ViewGroup holder,
                                   @NonNull com.termux.app.controlbar.dock.DockGroup group, @NonNull Runnable ungroup) {
        LinearLayout line = new LinearLayout(context);
        line.setOrientation(LinearLayout.HORIZONTAL);
        line.setGravity(Gravity.CENTER_VERTICAL);
        int pad = DockEditorLook.dp(context, 16);
        line.setPadding(pad, DockEditorLook.dp(context, 4), DockEditorLook.dp(context, 4), DockEditorLook.dp(context, 4));
        TextView title = DockEditorLook.text(context, context.getString(R.string.dock_editor_group), STRIP_NAME_SP);
        title.setSingleLine(true);
        title.setEllipsize(android.text.TextUtils.TruncateAt.END);
        line.addView(title, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        TextView dims = DockEditorLook.text(context, context.getString(R.string.dock_editor_size_tag, group.width(),
            group.lines()), Math.round(STRIP_NAME_SP * STRIP_SIZE_SCALE));
        dims.setTextColor(com.google.android.material.color.MaterialColors.getColor(context,
            com.google.android.material.R.attr.colorOnSurfaceVariant, 0xFFFFFFFF));
        LinearLayout.LayoutParams dimsParams = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
            ViewGroup.LayoutParams.WRAP_CONTENT);
        dimsParams.setMarginStart(DockEditorLook.dp(context, 12));
        dimsParams.setMarginEnd(DockEditorLook.dp(context, 12));
        line.addView(dims, dimsParams);
        DockEditorLook.chip(context, line, context.getString(R.string.dock_editor_ungroup), false, v -> ungroup.run());
        holder.addView(line, new ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT));
    }

    /**
     * Whether an item's form holds more than its size (which the board's corner sets): a button's
     * Tap, Swipe up and Label, a block's own options. Without it the strip has no chevron.
     */
    static boolean hasForm(@NonNull DockItem item) {
        if (!item.isBlock()) return true;
        DockBlock block = item.block();
        return block == DockBlock.PINNED_APPS
            // A clock two rows tall wears a face, picked in its form.
            || (block == DockBlock.CLOCK && item.height() > 1);
    }

    /** The chevron that says the strip opens its form (down), or closes it (up). */
    @NonNull
    private static ImageButton chevron(@NonNull Context context, boolean up, @NonNull Runnable toggle) {
        ImageButton button = DockEditorLook.glyphButton(context, R.drawable.ic_editor_expand_more,
            context.getString(up ? R.string.dock_board_form_close : R.string.dock_board_form_open),
            DockEditorLook.ink(context));
        button.setRotation(up ? 180f : 0f);
        button.setOnClickListener(v -> toggle.run());
        return button;
    }

    /**
     * Arrange's strip for one selected item, one line: its name, its size in muted type, a chevron
     * where a form lies beyond the size, then the Replace and Remove glyphs. A tap on the line opens the form.
     */
    private static void strip(@NonNull Context context, @NonNull ViewGroup holder, @NonNull DockItem item,
                              boolean form, @NonNull Runnable toggle, @NonNull View... glyphs) {
        LinearLayout line = new LinearLayout(context);
        line.setOrientation(LinearLayout.HORIZONTAL);
        line.setGravity(Gravity.CENTER_VERTICAL);
        int pad = DockEditorLook.dp(context, 16);
        line.setPadding(pad, DockEditorLook.dp(context, 4), DockEditorLook.dp(context, 4), DockEditorLook.dp(context, 4));
        String name = DockThings.nameOf(context, item);
        String size = context.getString(R.string.dock_editor_size_tag, item.width(), item.height());
        int muted = com.google.android.material.color.MaterialColors.getColor(context,
            com.google.android.material.R.attr.colorOnSurfaceVariant, 0xFFFFFFFF);
        // The name gives way to a long label; the size has a view of its own and keeps its words.
        TextView title = DockEditorLook.text(context, name, STRIP_NAME_SP);
        title.setSingleLine(true);
        title.setEllipsize(android.text.TextUtils.TruncateAt.END);
        line.addView(title, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        TextView dims = DockEditorLook.text(context, size, Math.round(STRIP_NAME_SP * STRIP_SIZE_SCALE));
        dims.setTextColor(muted);
        dims.setEllipsize(null);
        LinearLayout.LayoutParams dimsParams = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
            ViewGroup.LayoutParams.WRAP_CONTENT);
        dimsParams.setMarginStart(DockEditorLook.dp(context, 12));
        line.addView(dims, dimsParams);
        int touch = DockEditorLook.dp(context, DockEditorLook.TOUCH_DP);
        if (form) line.addView(chevron(context, false, toggle), new LinearLayout.LayoutParams(touch, touch));
        for (View glyph : glyphs) line.addView(glyph, new LinearLayout.LayoutParams(touch, touch));
        if (form) {
            line.setOnClickListener(v -> toggle.run());
            line.setContentDescription(name + ", " + size);
        }
        holder.addView(line, new ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT));
    }

    /** The strip's name, sp, and its size's scale of that. */
    private static final int STRIP_NAME_SP = 16;
    private static final float STRIP_SIZE_SCALE = 0.85f;

    /** A block's card: its width in cells (it has no tap to change). */
    private static void blockCard(@NonNull Context context, @NonNull ViewGroup holder,
                                  @NonNull DockEditorController controller, @NonNull DockEdit.Spot spot,
                                  @NonNull DockItem item, @NonNull DockThings.EditMode editMode) {
        LinearLayout column = DockEditorLook.card(context, holder, DockEditorCards.blockName(context, item.block()));
        int width = item.width();
        DockEditorCards.stepper(context, column, R.string.dock_things_width,
            context.getResources().getQuantityString(R.plurals.dock_editor_cells, width, width),
            width > item.block().minCells(),
            () -> controller.resize(spot, new DockEditorGestures.Span(item.first(), Math.max(1, width - 1))),
            () -> controller.resize(spot, new DockEditorGestures.Span(item.first(), width + 1)));
        if (DockLimits.mayBeTall(item.block())) height(context, column, controller, spot, item);
        if (item.block() == DockBlock.CLOCK && item.height() > 1) clockFace(context, column, editMode);
        // On the top row the pins are one line on one page: no A-Z strip, no apps per page, no
        // Frequent apps, so their controls stay off the card.
        if (item.block() == DockBlock.PINNED_APPS && !onTop(controller, spot)) {
            azOption(context, column, controller, spot);
            moveInto(column, editMode.appsRows());
        }
    }

    /**
     * The clock's Face row, once it stands two rows tall and so wears one: the Clock widget's eight
     * faces on one line that scrolls sideways under the label. A pick is one step of the visit.
     */
    private static void clockFace(@NonNull Context context, @NonNull LinearLayout column,
                                  @NonNull DockThings.EditMode editMode) {
        String chosen = editMode.clockFace();
        if (chosen == null) return;
        android.widget.HorizontalScrollView scroll = new android.widget.HorizontalScrollView(context);
        scroll.setHorizontalScrollBarEnabled(false);
        scroll.setOverScrollMode(View.OVER_SCROLL_NEVER);
        LinearLayout chips = new LinearLayout(context);
        chips.setOrientation(LinearLayout.HORIZONTAL);
        scroll.addView(chips);
        View picked = null;
        for (String key : com.termux.shared.termux.settings.preferences.TermuxPreferenceConstants.TERMUX_APP
                .TERL_DOCK_CLOCK_FACES) {
            com.termux.app.launcher.widget.builtin.ClockFace face =
                com.termux.app.launcher.widget.builtin.ClockFace.fromKey(key);
            if (face == null) continue;
            View chip = DockEditorLook.chip(context, chips, context.getString(face.label), key.equals(chosen),
                v -> editMode.setClockFace(key));
            if (key.equals(chosen)) picked = chip;
        }
        // Eight faces never fit beside the label: they fold into a menu showing the face worn.
        oneLine(context, column, context.getString(R.string.dock_clock_face), scroll, false);
        // The chosen face is in view when the card opens, however far along the line it is.
        View show = picked;
        if (show != null) scroll.post(() -> scroll.requestChildRectangleOnScreen(chips,
            new android.graphics.Rect(show.getLeft(), 0, show.getRight(), show.getHeight()), true));
    }

    /** Whether {@code spot} is on the layout's top row. */
    private static boolean onTop(@NonNull DockEditorController controller, @NonNull DockEdit.Spot spot) {
        java.util.List<com.termux.app.controlbar.dock.DockRow> rows = controller.layout().rows();
        return spot.row >= 0 && spot.row < rows.size() && rows.get(spot.row).isTop();
    }

    /**
     * The Pinned apps' A–Z option: on while the layout holds an A–Z anywhere. Only Home's layout
     * offers it; the A-Z item is refused on Terminal and Linux apps, so a chip there could only
     * show a refusal.
     */
    private static void azOption(@NonNull Context context, @NonNull LinearLayout column,
                                 @NonNull DockEditorController controller, @NonNull DockEdit.Spot spot) {
        if (spot.page != 0 || controller.kind() != com.termux.app.controlbar.dock.DockLayoutKind.HOME) return;
        LinearLayout chips = new LinearLayout(context);
        chips.setOrientation(LinearLayout.HORIZONTAL);
        chips.setTag(Boolean.TRUE);
        column.addView(chips);
        boolean on = controller.hasAzStrip(spot.row);
        DockEditorLook.chip(context, chips, context.getString(R.string.dock_apps_az), on,
            v -> controller.setAzStrip(spot.row, !on));
    }

    /**
     * The Height stepper of a button's or the Pinned apps' card: rows tall. Reaching down joins the
     * row under it when that row shows and turns like its own; the refusal says so otherwise.
     */
    static void height(@NonNull Context context, @NonNull LinearLayout column,
                       @NonNull DockEditorController controller, @NonNull DockEdit.Spot spot, @NonNull DockItem item) {
        int height = item.height();
        DockEditorCards.stepper(context, column, R.string.dock_things_height,
            context.getResources().getQuantityString(R.plurals.dock_editor_rows_tall, height, height),
            height > 1, controller.canSetHeight(spot, height + 1), false, true,
            () -> controller.setHeight(spot, Math.max(1, height - 1)),
            () -> controller.setHeight(spot, height + 1));
    }

    /**
     * The Dock card's section, one card with one title line: the Dock and the layout in front (small
     * and muted); then the tab row. Appearance: the look rows edit mode keeps (Opacity, Blur), the
     * Form segments, then the Dock's side in landscape. Layout has no rows here: choosing it stands the
     * board and its sheet in this card's place (edit mode's Layout tab).
     */
    static void dock(@NonNull ViewGroup holder, @NonNull DockEditorController controller,
                     @NonNull DockThings.EditMode editMode) {
        Context context = holder.getContext();
        LinearLayout stack = new LinearLayout(context);
        stack.setOrientation(LinearLayout.VERTICAL);
        holder.addView(stack, new ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT));
        titleLine(context, stack, context.getString(R.string.edit_mode_card_control_bar),
            DockThings.layoutWords(context, controller.kind()));
        LinearLayout appearance = group(context);
        moveInto(appearance, editMode.lookRows());
        form(context, appearance, editMode);
        moveInto(appearance, editMode.appearanceRows());
        LinearLayout layoutTab = group(context);
        // The tab row under the title line: Layout is answered by edit mode, which stands the board.
        EditCardTabs tabs = EditCardTabs.build(context, new CharSequence[] {
            context.getString(R.string.edit_mode_tab_appearance), context.getString(R.string.edit_mode_tab_layout)},
            new View[] {appearance, layoutTab}, editMode.dockTab(), editMode::setDockTab);
        EditCardTabs.addTo(stack, stack.getChildCount(), tabs,
            DockEditorLook.dp(context, TAB_GAP_DP));
        stack.addView(appearance);
        stack.addView(layoutTab);
    }

    /** The gap under the title line before the tab row, as under every card's title. */
    private static final int TAB_GAP_DP = 12;

    @NonNull
    private static LinearLayout group(@NonNull Context context) {
        LinearLayout group = new LinearLayout(context);
        group.setOrientation(LinearLayout.VERTICAL);
        return group;
    }

    /** Moves {@code view} (kept by edit mode between rebuilds) into {@code group}; none is fine. */
    private static void moveInto(@NonNull LinearLayout group, @Nullable View view) {
        if (view == null) return;
        if (view.getParent() instanceof ViewGroup) ((ViewGroup) view.getParent()).removeView(view);
        group.addView(view, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT));
    }

    /** The size of the muted word after a card's title. */
    private static final int ASIDE_SP = 12;

    /** A title line: the title, a small muted word after it on the title's baseline, and {@code glyphs} at the end. */
    private static void titleLine(@NonNull Context context, @NonNull LinearLayout column,
                                  @NonNull CharSequence title, @NonNull CharSequence aside, @NonNull View... glyphs) {
        LinearLayout line = new LinearLayout(context);
        line.setOrientation(LinearLayout.HORIZONTAL);
        line.setGravity(Gravity.CENTER_VERTICAL);
        // The title and its aside share a baseline; the line centres the pair beside the glyphs.
        LinearLayout words = new LinearLayout(context);
        words.setOrientation(LinearLayout.HORIZONTAL);
        TextView name = DockEditorLook.text(context, title, 18);
        words.addView(name, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
            ViewGroup.LayoutParams.WRAP_CONTENT));
        TextView small = DockEditorLook.text(context, aside, ASIDE_SP);
        small.setTextColor(DockEditorLook.withAlpha(DockEditorLook.ink(context), 0xB3));
        small.setSingleLine(true);
        small.setEllipsize(android.text.TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams smallParams = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        smallParams.leftMargin = DockEditorLook.dp(context, 8);
        words.addView(small, smallParams);
        line.addView(words, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        int touch = DockEditorLook.dp(context, DockEditorLook.TOUCH_DP);
        for (View glyph : glyphs) line.addView(glyph, new LinearLayout.LayoutParams(touch, touch));
        column.addView(line);
    }

    /** A quiet word-action: plain muted text at the touch height, no pill. */
    /**
     * The rows that end the Layout tab: the extra keys card while it is offered, then Copy as
     * terl.conf as a quiet word (Reset stands in the tab's head). Built again only when the card comes or goes.
     */
    static void layoutFooter(@NonNull ViewGroup holder, @NonNull DockEditorController controller) {
        Boolean keys = controller.extraKeysCardShown();
        if (keys.equals(holder.getTag()) && holder.getChildCount() > 0) return;
        holder.setTag(keys);
        holder.removeAllViews();
        Context context = holder.getContext();
        LinearLayout column = new LinearLayout(context);
        column.setOrientation(LinearLayout.VERTICAL);
        holder.addView(column, new ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT));
        if (keys) DockEditorCards.extraKeys(column, controller);
        LinearLayout actions = new LinearLayout(context);
        actions.setOrientation(LinearLayout.HORIZONTAL);
        actions.setGravity(Gravity.CENTER_VERTICAL);
        column.addView(actions);
        quiet(context, actions, R.string.dock_editor_copy, controller::copyAsConf, 0xB3);
    }

    private static void quiet(@NonNull Context context, @NonNull LinearLayout row, int label,
                              @NonNull Runnable act, int inkAlpha) {
        TextView word = DockEditorLook.text(context, context.getString(label), 14);
        word.setTextColor(DockEditorLook.withAlpha(DockEditorLook.ink(context), inkAlpha));
        word.setGravity(Gravity.CENTER_VERTICAL);
        word.setMinHeight(DockEditorLook.dp(context, DockEditorLook.TOUCH_DP));
        word.setPadding(0, 0, DockEditorLook.dp(context, 20), 0);
        word.setOnClickListener(v -> act.run());
        row.addView(word);
    }

    /**
     * The Form row: Docked or Floating, the whole chrome's one style. Each keeps its own geometry
     * (Docked square at rest, Floating a card); this only picks which is worn.
     */
    private static void form(@NonNull Context context, @NonNull LinearLayout column,
                             @NonNull DockThings.EditMode editMode) {
        String form = editMode.form();
        if (form == null) return;
        LinearLayout controls = new LinearLayout(context);
        controls.setOrientation(LinearLayout.HORIZONTAL);
        controls.setTag(Boolean.TRUE);
        boolean floating = EditSession.Keyed.DOCK_FLOATING.equals(form);
        DockEditorLook.chip(context, controls, context.getString(R.string.appearance_form_docked), !floating,
            v -> editMode.setForm(EditSession.Keyed.DOCK_DOCKED));
        DockEditorLook.chip(context, controls, context.getString(R.string.appearance_form_floating), floating,
            v -> editMode.setForm(EditSession.Keyed.DOCK_FLOATING));
        oneLine(context, column, context.getString(R.string.dock_things_form), controls, true);
    }

    /** A segment's chip side padding when it reckons the width it wants beside its label, dp. */
    private static final int SEGMENT_SIDE_DP = 12;

    /**
     * {@code label} and its choices {@code controls} as one line, as edit mode's rows have them
     * ({@link LabelRow}): the choices at the row's end where they fit, folded into a menu showing
     * the one in force where they do not. A {@code segment}'s chips are as wide as its longest word.
     */
    private static void oneLine(@NonNull Context context, @NonNull LinearLayout column,
                                @NonNull String label, @NonNull View controls, boolean segment) {
        TextView name = DockEditorLook.text(context, label, 15);
        name.setSingleLine(false);
        name.setMaxLines(2);
        int touch = DockEditorLook.dp(context, DockEditorLook.TOUCH_DP);
        com.termux.app.editmode.LabelRow row = new com.termux.app.editmode.LabelRow(context, name, controls,
            DockEditorLook.dp(context, 12), touch + DockEditorLook.dp(context, 8),
            DockEditorLook.dp(context, EditSurfaceLook.ROW_GAP_DP), DockEditorLook.dp(context, 4));
        if (segment && controls instanceof ViewGroup) {
            android.graphics.Paint paint = new android.graphics.Paint();
            float textPx = android.util.TypedValue.applyDimension(android.util.TypedValue.COMPLEX_UNIT_SP, 14,
                context.getResources().getDisplayMetrics());
            int side = DockEditorLook.dp(context, SEGMENT_SIDE_DP);
            row.setNatural(() -> com.termux.app.editmode.LabelRow.segmentNaturalPx((ViewGroup) controls, paint,
                textPx, side, touch));
        }
        com.termux.app.editmode.ChoiceMenu.offer(row, controls);
        column.addView(row, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT));
    }

    @NonNull
    private static ImageButton glyph(@NonNull Context context, @DrawableRes int icon, int say,
                                     @NonNull Runnable act) {
        ImageButton button = DockEditorLook.glyphButton(context, icon, context.getString(say),
            DockEditorLook.ink(context));
        button.setOnClickListener(v -> act.run());
        return button;
    }

    /** Puts {@code glyphs} at the end of the first card's title line in {@code holder}. */
    private static void head(@NonNull ViewGroup holder, @NonNull View... glyphs) {
        LinearLayout column = firstColumn(holder);
        if (column == null || column.getChildCount() == 0) return;
        View title = column.getChildAt(0);
        Context context = holder.getContext();
        column.removeViewAt(0);
        LinearLayout line = new LinearLayout(context);
        line.setOrientation(LinearLayout.HORIZONTAL);
        line.setGravity(Gravity.CENTER_VERTICAL);
        line.addView(title, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        if (title instanceof TextView) {
            ((TextView) title).setSingleLine(true);
            ((TextView) title).setEllipsize(android.text.TextUtils.TruncateAt.END);
        }
        int touch = DockEditorLook.dp(context, DockEditorLook.TOUCH_DP);
        for (View glyph : glyphs) line.addView(glyph, new LinearLayout.LayoutParams(touch, touch));
        column.addView(line, 0);
    }

    /** The column of the first card {@link DockEditorLook#card} put in {@code holder}. */
    @Nullable
    private static LinearLayout firstColumn(@NonNull ViewGroup holder) {
        View child = holder.getChildCount() == 0 ? null : holder.getChildAt(0);
        if (child instanceof android.widget.ScrollView && ((ViewGroup) child).getChildCount() > 0
            && ((ViewGroup) child).getChildAt(0) instanceof LinearLayout) {
            return (LinearLayout) ((ViewGroup) child).getChildAt(0);
        }
        return null;
    }
}
