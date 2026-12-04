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
import com.termux.app.controlbar.dock.edit.DockEdit;
import com.termux.app.controlbar.dock.editor.DockEditorController.Card;
import com.termux.app.controlbar.dock.editor.DockEditorGestures.Selection;
import com.termux.app.editmode.EditSession;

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
                          @NonNull DockThings.EditMode editMode) {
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
            if (item.isBlock()) blockCard(context, holder, controller, single, item, editMode);
            else DockEditorCards.build(Card.BUTTON, holder, controller, apps);
            head(holder, glyph(context, R.drawable.ic_ms_swap_horiz, R.string.dock_things_replace, replace),
                glyph(context, R.drawable.ic_rl_delete, R.string.dock_editor_remove, controller::removeSelected));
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

    /** A block's card: its width in cells (it has no tap to change); the Readings block also which readings show. */
    private static void blockCard(@NonNull Context context, @NonNull ViewGroup holder,
                                  @NonNull DockEditorController controller, @NonNull DockEdit.Spot spot,
                                  @NonNull DockItem item, @NonNull DockThings.EditMode editMode) {
        LinearLayout column = DockEditorLook.card(context, holder, DockEditorCards.blockName(context, item.block()));
        int width = item.width();
        DockEditorCards.stepper(context, column, R.string.dock_things_width,
            context.getResources().getQuantityString(R.plurals.dock_editor_cells, width, width),
            () -> controller.resize(spot, new DockEditorGestures.Span(item.first(), Math.max(1, width - 1))),
            () -> controller.resize(spot, new DockEditorGestures.Span(item.first(), width + 1)));
        if (item.block() == DockBlock.READINGS) readings(context, column, editMode);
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

    /** The Dock card's section: the layout in front, its link and keyboard glyphs, the grid, reset and copy. */
    static void dock(@NonNull ViewGroup holder, @NonNull DockEditorController controller,
                     @NonNull DockThings.EditMode editMode) {
        Context context = holder.getContext();
        LinearLayout stack = new LinearLayout(context);
        stack.setOrientation(LinearLayout.VERTICAL);
        holder.addView(stack, new ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT));
        DockLayoutKind kind = controller.kind();
        LinearLayout column = DockEditorLook.card(context, stack, DockThings.layoutWords(context, kind));
        DockLayout layout = controller.layout();
        DockEditorCards.stepper(context, column, R.string.dock_editor_cells_across, String.valueOf(layout.cells()),
            () -> controller.stepCells(-1), () -> controller.stepCells(1));
        DockEditorCards.stepper(context, column, R.string.dock_editor_rows, String.valueOf(controller.rowsShown()),
            () -> controller.stepRows(-1), () -> controller.stepRows(1));
        DockEditorCards.stepper(context, column, R.string.dock_editor_row_height,
            context.getString(R.string.dock_editor_dp, layout.rowHeightDp()),
            () -> controller.stepRowHeight(-1), () -> controller.stepRowHeight(1));
        form(context, column, editMode);
        LinearLayout actions = new LinearLayout(context);
        actions.setOrientation(LinearLayout.HORIZONTAL);
        actions.setPadding(0, DockEditorLook.dp(context, 8), 0, 0);
        column.addView(actions);
        DockEditorLook.chip(context, actions, context.getString(R.string.dock_editor_reset), false,
            v -> controller.askReset());
        DockEditorLook.chip(context, actions, context.getString(R.string.dock_editor_copy), false,
            v -> controller.copyAsConf());
        // The keyboard glyph previews the rows that show while typing; the link glyph is Terminal's
        // and Linux apps' (Home has nothing to follow).
        boolean typing = controller.typing();
        View keyboard = glyph(context, typing ? R.drawable.ic_rl_keyboard : R.drawable.ic_rl_keyboard_hide,
            typing ? R.string.dock_editor_show_down : R.string.dock_editor_show_typing, controller::toggleTyping);
        if (kind == DockLayoutKind.HOME) {
            head(stack, keyboard);
        } else {
            boolean linked = controller.linked();
            head(stack, glyph(context, linked ? R.drawable.ic_ms_link : R.drawable.ic_ms_link_off,
                linked ? R.string.dock_editor_linked_label : R.string.dock_editor_unlinked_label,
                controller::tapLink), keyboard);
        }
        if (controller.extraKeysCardShown()) DockEditorCards.extraKeys(stack, controller);
    }

    /**
     * The Form row: Docked or Floating, the whole chrome's one style. Each keeps its own geometry
     * (Docked square at rest, Floating a card); this only picks which is worn.
     */
    private static void form(@NonNull Context context, @NonNull LinearLayout column,
                             @NonNull DockThings.EditMode editMode) {
        String form = editMode.form();
        if (form == null) return;
        LinearLayout controls = DockEditorLook.row(context, column, context.getString(R.string.dock_things_form), true);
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
