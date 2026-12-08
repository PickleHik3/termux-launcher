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
import com.termux.app.controlbar.dock.StatusPieces;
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
 * item's (the Button card, or a block's width), a row's, several items' (Group in pill / Ungroup)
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
        DockEdit.Spot single = selection.single();
        if (single != null) {
            DockItem item = controller.itemAt(single);
            if (item == null) return;
            ImageButton replaceGlyph = glyph(context, R.drawable.ic_ms_find_replace, R.string.dock_things_replace, replace);
            ImageButton removeGlyph = glyph(context, R.drawable.ic_rl_delete, R.string.dock_editor_remove,
                controller::removeSelected);
            if (arranging && !open) {
                strip(context, holder, item, hasForm(item), toggle, replaceGlyph, removeGlyph);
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
        boolean pill = controller.selectionIsOnePill();
        if (pill || controller.canGroupSelection()) {
            LinearLayout actions = new LinearLayout(context);
            column.addView(actions);
            DockEditorLook.chip(context, actions, context.getString(pill ? R.string.dock_editor_ungroup
                : R.string.dock_editor_group), false, v -> controller.groupOrUngroup());
        }
        head(holder, glyph(context, R.drawable.ic_rl_delete, R.string.dock_editor_remove, controller::removeSelected));
    }

    /**
     * Whether an item's form holds more than its size (which the board's corner sets): a button's
     * Tap, Swipe up and Label, a block's own options. Without it the strip has no chevron.
     */
    static boolean hasForm(@NonNull DockItem item) {
        if (!item.isBlock()) return true;
        DockBlock block = item.block();
        return block == DockBlock.PINNED_APPS || block == DockBlock.STATUS || block == DockBlock.READINGS;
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

    /** A block's card: its width in cells (it has no tap to change); the Readings block also which readings show. */
    private static void blockCard(@NonNull Context context, @NonNull ViewGroup holder,
                                  @NonNull DockEditorController controller, @NonNull DockEdit.Spot spot,
                                  @NonNull DockItem item, @NonNull DockThings.EditMode editMode) {
        LinearLayout column = DockEditorLook.card(context, holder, DockEditorCards.blockName(context, item.block()));
        int width = item.width();
        DockEditorCards.stepper(context, column, R.string.dock_things_width,
            context.getResources().getQuantityString(R.plurals.dock_editor_cells, width, width),
            width > StatusPieces.minCells(item),
            () -> controller.resize(spot, new DockEditorGestures.Span(item.first(), Math.max(1, width - 1))),
            () -> controller.resize(spot, new DockEditorGestures.Span(item.first(), width + 1)));
        if (DockLimits.mayBeTall(item.block())) height(context, column, controller, spot, item);
        if (item.block() == DockBlock.PINNED_APPS) azOption(context, column, controller, spot);
        if (item.block() == DockBlock.STATUS) {
            pieces(context, column, controller, spot, item);
            if (StatusPieces.has(item.pieces(), StatusPieces.READINGS)) readings(context, column, editMode);
        }
        if (item.block() == DockBlock.READINGS) readings(context, column, editMode);
    }

    /** The pieces' words on a Status card, in {@link #PIECES}' order. */
    private static final int[] PIECES = {StatusPieces.CHIP, StatusPieces.MARKS, StatusPieces.READINGS};
    private static final int[] PIECE_NAMES = {R.string.dock_status_place, R.string.dock_status_marks,
        R.string.dock_status_readings};

    /** A Status's card: one chip per piece, on while shown; the last piece shown stays on. */
    private static void pieces(@NonNull Context context, @NonNull LinearLayout column,
                               @NonNull DockEditorController controller, @NonNull DockEdit.Spot spot,
                               @NonNull DockItem item) {
        LinearLayout chips = new LinearLayout(context);
        chips.setOrientation(LinearLayout.HORIZONTAL);
        chips.setTag(Boolean.TRUE);
        column.addView(chips);
        for (int i = 0; i < PIECES.length; i++) {
            int piece = PIECES[i];
            boolean on = StatusPieces.has(item.pieces(), piece);
            DockEditorLook.chip(context, chips, context.getString(PIECE_NAMES[i]), on,
                v -> controller.setStatusPieces(spot, StatusPieces.toggled(item.pieces(), piece, !on)));
        }
    }

    /** The Apps row's A–Z option: on while the A–Z strip sits right under its row. */
    private static void azOption(@NonNull Context context, @NonNull LinearLayout column,
                                 @NonNull DockEditorController controller, @NonNull DockEdit.Spot spot) {
        if (spot.page != 0) return;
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

    /** The readings' names, in {@link BarReadingSwitches#SWITCHED}'s order. */
    private static final int[] READING_NAMES = {R.string.edit_mode_reading_processor,
        R.string.edit_mode_reading_memory, R.string.edit_mode_reading_battery,
        R.string.edit_mode_reading_weather, R.string.edit_mode_reading_media};

    /** The Readings block's Shows row: one chip per reading, any number on, each tap one step. */
    private static void readings(@NonNull Context context, @NonNull LinearLayout column,
                                 @NonNull DockThings.EditMode editMode) {
        String shown = editMode.readings();
        if (shown == null) return;
        column.addView(DockEditorLook.text(context, context.getString(R.string.dock_editor_shows), 15));
        HorizontalScrollView scroll = new HorizontalScrollView(context);
        scroll.setHorizontalScrollBarEnabled(false);
        LinearLayout chips = new LinearLayout(context);
        chips.setOrientation(LinearLayout.HORIZONTAL);
        scroll.addView(chips);
        column.addView(scroll);
        for (int i = 0; i < BarReadingSwitches.SWITCHED.length; i++) {
            ReadingKind kind = BarReadingSwitches.SWITCHED[i];
            DockEditorLook.chip(context, chips, context.getString(READING_NAMES[i]),
                BarReadingSwitches.listed(shown, kind), v -> {
                    // Read again: the card is built once per change, the store may have moved since.
                    String now = editMode.readings();
                    if (now == null) return;
                    editMode.setReadings(BarReadingSwitches.toggled(now, kind, !BarReadingSwitches.listed(now, kind)));
                });
        }
    }

    /**
     * The Dock card's section, one card with one title line: the Dock, the layout in front (small and
     * muted), the link, Add and Arrange's grid glyphs; then the tab row. Appearance: the look rows edit mode keeps
     * (Opacity, Blur), the Form segments, then Reflection. Layout: Cells across, Rows and Row height,
     * then the rows edit mode keeps (Apps per page, Frequent apps, Rail side, the Tools), and Reset
     * and Copy as quiet words. The tab stands in edit mode, so a rebuild keeps it.
     */
    static void dock(@NonNull ViewGroup holder, @NonNull DockEditorController controller,
                     @NonNull DockThings.EditMode editMode, @androidx.annotation.Nullable Runnable arrange) {
        Context context = holder.getContext();
        LinearLayout stack = new LinearLayout(context);
        stack.setOrientation(LinearLayout.VERTICAL);
        holder.addView(stack, new ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT));
        DockLayoutKind kind = controller.kind();
        // The link glyph is Terminal's and Linux apps' (Home has nothing to follow).
        View[] glyphs;
        // Add opens the one Add sheet; what is picked lands in the first free cell.
        View add = DockEditorLook.glyphButton(context, R.drawable.ic_rl_add, context.getString(R.string.dock_things_add),
            DockEditorLook.ink(context));
        // Add opens quick add's menu at the glyph; what is picked lands in the first free cell.
        add.setOnClickListener(v -> {
            int[] at = new int[2];
            v.getLocationOnScreen(at);
            controller.openMenuAt(null, at[0] + v.getWidth() / 2f, at[1] + v.getHeight() / 2f);
        });
        // The grid glyph after +: Arrange, as the Layout tab's "Arrange items" row opens it.
        View grid = arrange == null ? null
            : glyph(context, R.drawable.ic_ms_grid_view, R.string.dock_board_arrange, arrange);
        if (kind == DockLayoutKind.HOME) {
            glyphs = grid == null ? new View[] {add} : new View[] {add, grid};
        } else {
            boolean linked = controller.linked();
            View link = glyph(context, linked ? R.drawable.ic_ms_link : R.drawable.ic_ms_link_off,
                linked ? R.string.dock_editor_linked_label : R.string.dock_editor_unlinked_label,
                controller::tapLink);
            glyphs = grid == null ? new View[] {link, add} : new View[] {link, add, grid};
        }
        titleLine(context, stack, context.getString(R.string.edit_mode_card_control_bar),
            DockThings.layoutWords(context, kind), glyphs);
        // Appearance: Opacity and Blur, Form, then Reflection.
        LinearLayout appearance = group(context);
        moveInto(appearance, editMode.lookRows());
        form(context, appearance, editMode);
        moveInto(appearance, editMode.appearanceRows());
        // Layout: the grid, then the rows edit mode keeps, then Reset and Copy.
        LinearLayout layoutTab = group(context);
        // Arrange items first: the Dock as a board at full size, where its items are worked on.
        if (arrange != null) {
            LinearLayout arrangeRow = new LinearLayout(context);
            arrangeRow.setOrientation(LinearLayout.HORIZONTAL);
            arrangeRow.setGravity(Gravity.CENTER_VERTICAL);
            layoutTab.addView(arrangeRow);
            quiet(context, arrangeRow, R.string.dock_board_arrange, arrange, 0xFF);
        }
        DockLayout layout = controller.layout();
        DockEditorCards.slider(context, layoutTab, R.string.dock_editor_cells_across, DockLayout.MIN_CELLS,
            DockLayout.MAX_CELLS, 1, layout.cells(), String::valueOf, controller::setCells,
            () -> controller.layout().cells());
        ruled(layoutTab);
        // Rows × columns: the rows of the grid (lines), a row added at the bottom, the empty bottom one taken.
        DockEditorCards.stepper(context, layoutTab, R.string.dock_editor_rows, String.valueOf(controller.rowsShown()),
            controller.canStepRows(-1), controller.canStepRows(1), true, true,
            () -> controller.stepRows(-1), () -> controller.stepRows(1));
        ruled(layoutTab);
        DockEditorCards.slider(context, layoutTab, R.string.dock_editor_row_height, DockLayout.MIN_ROW_HEIGHT_DP,
            DockLayout.MAX_ROW_HEIGHT_DP, DockEditorController.ROW_HEIGHT_STEP_DP, layout.rowHeightDp(),
            dp -> context.getString(R.string.dock_editor_dp, dp), controller::setRowHeight,
            () -> controller.layout().rowHeightDp());
        ruled(layoutTab);
        moveInto(layoutTab, editMode.layoutRows());
        LinearLayout actions = new LinearLayout(context);
        actions.setOrientation(LinearLayout.HORIZONTAL);
        actions.setGravity(Gravity.CENTER_VERTICAL);
        layoutTab.addView(actions);
        EditSurfaceLook.ruleAbove(actions);
        quiet(context, actions, R.string.dock_editor_reset, controller::askReset, 0xB3);
        quiet(context, actions, R.string.dock_editor_copy, controller::copyAsConf, 0xB3);
        if (controller.extraKeysCardShown()) DockEditorCards.extraKeys(layoutTab, controller);
        // The tab row under the title line, then the two groups: a tap switches them in place.
        EditCardTabs tabs = EditCardTabs.build(context, new CharSequence[] {
            context.getString(R.string.edit_mode_tab_appearance), context.getString(R.string.edit_mode_tab_layout)},
            new View[] {appearance, layoutTab}, editMode.dockTab(), editMode::setDockTab);
        EditCardTabs.addTo(stack, stack.getChildCount(), tabs,
            DockEditorLook.dp(context, TAB_GAP_DP));
        stack.addView(appearance);
        stack.addView(layoutTab);
    }

    /** Puts the panel's hairline over the row just added to {@code group}. */
    private static void ruled(@NonNull LinearLayout group) {
        EditSurfaceLook.ruleAbove(group.getChildAt(group.getChildCount() - 1));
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
        TextView name = DockEditorLook.text(context, context.getString(R.string.dock_things_form), 15);
        name.setPadding(0, DockEditorLook.dp(context, 8), 0, DockEditorLook.dp(context, 4));
        EditSurfaceLook.ruleAbove(name);
        column.addView(name);
        LinearLayout controls = new LinearLayout(context);
        controls.setOrientation(LinearLayout.HORIZONTAL);
        controls.setTag(Boolean.TRUE);
        column.addView(controls);
        boolean floating = EditSession.Keyed.DOCK_FLOATING.equals(form);
        DockEditorLook.chip(context, controls, context.getString(R.string.appearance_form_docked), !floating,
            v -> editMode.setForm(EditSession.Keyed.DOCK_DOCKED));
        DockEditorLook.chip(context, controls, context.getString(R.string.appearance_form_floating), floating,
            v -> editMode.setForm(EditSession.Keyed.DOCK_FLOATING));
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
