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
import com.termux.app.controlbar.ControlBarTool;
import com.termux.app.controlbar.ControlBarToolOrder;
import com.termux.app.controlbar.ReadingKind;
import com.termux.app.controlbar.dock.DockBlock;
import com.termux.app.controlbar.dock.DockItem;
import com.termux.app.controlbar.dock.FrequentShow;
import com.termux.app.controlbar.dock.DockLayout;
import com.termux.app.controlbar.dock.DockLayoutKind;
import com.termux.app.controlbar.dock.DockLimits;
import com.termux.app.controlbar.dock.edit.DockEdit;
import com.termux.app.controlbar.dock.editor.DockEditorController.Card;
import com.termux.app.controlbar.dock.editor.DockEditorGestures.Selection;
import com.termux.app.editmode.EditCardTabs;
import com.termux.app.launcher.data.LauncherAppDataProvider;
import com.termux.app.launcher.model.LauncherAppEntry;
import com.termux.app.surfaces.EditSurfaceLook;
import com.termux.shared.termux.settings.preferences.TermuxPreferenceConstants.TERMUX_APP;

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
                          @NonNull DockThings.EditMode editMode, boolean arranging,
                          @NonNull Runnable close) {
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
            groupStrip(context, holder, group, glyph(context, R.drawable.ic_ms_edit, R.string.dock_editor_group_edit,
                controller::editGroup), glyph(context, R.drawable.ic_rl_delete, R.string.dock_editor_group_delete,
                controller::ungroup));
            return;
        }
        DockEdit.Spot single = selection.single();
        if (single != null) {
            DockItem item = controller.itemAt(single);
            if (item == null) return;
            ImageButton replaceGlyph = glyph(context, R.drawable.ic_ms_find_replace, R.string.dock_things_replace, replace);
            ImageButton removeGlyph = glyph(context, R.drawable.ic_rl_delete, R.string.dock_editor_remove,
                controller::removeSelected);
            if (item.isBlock()) blockCard(context, holder, controller, single, item, editMode);
            else {
                DockEditorCards.build(Card.BUTTON, holder, controller, apps);
                if (isNavigation(item)) navigationLook(context, holder, editMode);
            }
            if (arranging) {
                // The picked item's card stands alone in the sheet; Close lets it go and the table is back.
                ImageButton closeGlyph = glyph(context, R.drawable.ic_rl_close, R.string.dock_board_close, close);
                head(holder, replaceGlyph, removeGlyph, closeGlyph);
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

    /** Whether {@code item} is the navigation button, which draws its glyph itself. */
    private static boolean isNavigation(@NonNull DockItem item) {
        com.termux.app.controlbar.dock.DockButton button = item.button();
        return button != null && button.label() == null
            && button.tap().kind() == com.termux.app.controlbar.dock.DockAct.Kind.ACTION
            && ControlBarToolOrder.tool(button.tap().value()) == ControlBarTool.NAVIGATION;
    }

    /** The navigation button's Look, first under its title: the four arrows, or a line. */
    private static void navigationLook(@NonNull Context context, @NonNull ViewGroup holder,
                                       @NonNull DockThings.EditMode editMode) {
        String chosen = editMode.navigationLook();
        LinearLayout column = firstColumn(holder);
        if (chosen == null || column == null || column.getChildCount() == 0) return;
        LinearLayout look = new LinearLayout(context);
        look.setOrientation(LinearLayout.VERTICAL);
        LinearLayout segment = DockEditorLook.row(context, look, context.getString(R.string.dock_navigation_look), true);
        navigationChoice(context, segment, R.string.dock_navigation_arrows,
            TERMUX_APP.TRMX_DOCK_NAVIGATION_ARROWS, chosen, editMode);
        navigationChoice(context, segment, R.string.dock_navigation_line,
            TERMUX_APP.TRMX_DOCK_NAVIGATION_LINE, chosen, editMode);
        column.addView(look, 1, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT));
    }

    private static void navigationChoice(@NonNull Context context, @NonNull LinearLayout segment, int words,
                                         @NonNull String look, @NonNull String chosen,
                                         @NonNull DockThings.EditMode editMode) {
        DockEditorLook.chip(context, segment, context.getString(words), look.equals(chosen),
            v -> editMode.setNavigationLook(look));
    }

    /** A selected group's line: its name, its size in cells, Edit (its items one by one) and Delete (the plate, not the items). */
    private static void groupStrip(@NonNull Context context, @NonNull ViewGroup holder,
                                   @NonNull com.termux.app.controlbar.dock.DockGroup group, @NonNull View... glyphs) {
        LinearLayout line = new LinearLayout(context);
        line.setOrientation(LinearLayout.HORIZONTAL);
        line.setGravity(Gravity.CENTER_VERTICAL);
        int pad = DockEditorLook.dp(context, 16);
        line.setPadding(pad, DockEditorLook.dp(context, 4), DockEditorLook.dp(context, 4), DockEditorLook.dp(context, 4));
        TextView title = DockEditorLook.text(context, context.getString(R.string.dock_editor_group), STRIP_NAME_SP);
        title.setSingleLine(true);
        title.setEllipsize(android.text.TextUtils.TruncateAt.END);
        line.addView(title, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        TextView dims = DockEditorLook.text(context, context.getString(R.string.dock_editor_size_tag,
            sharePercent(group.width()), group.lines()), Math.round(STRIP_NAME_SP * STRIP_SIZE_SCALE));
        dims.setTextColor(com.google.android.material.color.MaterialColors.getColor(context,
            com.google.android.material.R.attr.colorOnSurfaceVariant, 0xFFFFFFFF));
        LinearLayout.LayoutParams dimsParams = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
            ViewGroup.LayoutParams.WRAP_CONTENT);
        dimsParams.setMarginStart(DockEditorLook.dp(context, 12));
        dimsParams.setMarginEnd(DockEditorLook.dp(context, 12));
        line.addView(dims, dimsParams);
        for (View glyph : glyphs) line.addView(glyph);
        holder.addView(line, new ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT));
    }

    /** {@code units} as a whole percent of the Dock's width, as its card shows a width. */
    static int sharePercent(int units) {
        return Math.round(100f * units / com.termux.app.controlbar.dock.DockLayout.UNITS);
    }

    /** The strip's name, sp, and its size's scale of that. */
    private static final int STRIP_NAME_SP = 16;
    private static final float STRIP_SIZE_SCALE = 0.85f;

    /**
     * A block's card: its Size (the width as a share of the line, stepped a twelfth at a time, and
     * the height where it may be tall; the corners size it freely), then the Pinned apps' Apps
     * group. Each group's rows are capsules under a quiet heading. It has no tap to change.
     */
    private static void blockCard(@NonNull Context context, @NonNull ViewGroup holder,
                                  @NonNull DockEditorController controller, @NonNull DockEdit.Spot spot,
                                  @NonNull DockItem item, @NonNull DockThings.EditMode editMode) {
        LinearLayout column = DockEditorLook.card(context, holder, DockEditorCards.blockName(context, item.block()));
        int width = item.width();
        int step = com.termux.app.controlbar.dock.DockLayout.LEAST_WIDTH;
        int share = sharePercent(width);
        groupLabel(context, column, R.string.dock_card_group_size);
        LinearLayout size = DockEditorLook.capsuleRows(context, column);
        DockEditorCards.stepper(context, size, R.string.dock_things_width,
            context.getString(R.string.dock_editor_width_share, share),
            width > item.block().leastWidth(),
            () -> controller.resize(spot, new DockEditorGestures.Span(item.first(),
                Math.max(item.block().leastWidth(), width - step))),
            () -> controller.resize(spot, new DockEditorGestures.Span(item.first(), width + step)));
        if (DockLimits.mayBeTall(item.block())) height(context, size, controller, spot, item);
        if (item.block() == DockBlock.CLOCK && item.height() > 1) {
            clockFace(context, DockEditorLook.capsuleRows(context, column), editMode);
        }
        // On the top row the pins are one line on one page: no A-Z strip and no apps per page, so
        // their group stays off the card.
        if (item.block() == DockBlock.PINNED_APPS && !onTop(controller, spot)) {
            groupLabel(context, column, R.string.dock_card_group_apps);
            LinearLayout apps = DockEditorLook.capsuleRows(context, column);
            moveInto(apps, editMode.appsRows(item.height()));
            azOption(context, apps, controller, spot);
        }
        if (item.block() == DockBlock.FREQUENT_APPS) frequentApps(context, column, controller);
        // The deck draws its plane and reflections on any row, the top one included.
        if (item.block() == DockBlock.PINNED_APPS) {
            groupLabel(context, column, R.string.dock_card_group_look);
            lookOptions(context, DockEditorLook.capsuleRows(context, column), controller);
        }
    }

    /** The Frequent apps' own rows: which apps it shows, then the hidden ones, each a tap from coming back. */
    private static void frequentApps(@NonNull Context context, @NonNull LinearLayout column,
                                     @NonNull DockEditorController controller) {
        groupLabel(context, column, R.string.dock_card_group_apps);
        LinearLayout segment = DockEditorLook.row(context, DockEditorLook.capsuleRows(context, column),
            context.getString(R.string.dock_frequent_show), true);
        for (FrequentShow show : FrequentShow.values()) {
            DockEditorLook.chip(context, segment, context.getString(show == FrequentShow.LINUX
                ? R.string.dock_frequent_show_linux : R.string.dock_frequent_show_all),
                show == controller.frequentShow(), v -> controller.setFrequentShow(show));
        }
        LauncherAppDataProvider catalogue = LauncherAppDataProvider.getInstance(context);
        LinearLayout group = null;
        // One no longer installed is not listed; it is still hidden should it come back.
        for (LauncherAppEntry entry : catalogue.getAllApps()) {
            String id = entry.appRef.stableId();
            if (entry.label == null || !catalogue.frequentHiddenApps().isHidden(id)) continue;
            if (group == null) {
                groupLabel(context, column, R.string.dock_frequent_hidden);
                group = DockEditorLook.capsuleRows(context, column);
            }
            LinearLayout rows = group;
            View heading = column.getChildAt(column.indexOfChild(group) - 1);
            LinearLayout end = DockEditorLook.row(context, group, entry.label, false);
            ImageButton show = DockEditorLook.glyphButton(context, R.drawable.ic_rl_eye,
                context.getString(R.string.dock_frequent_show_again, entry.label), DockEditorLook.ink(context));
            int touch = DockEditorLook.dp(context, DockEditorLook.TOUCH_DP);
            end.addView(show, new LinearLayout.LayoutParams(touch, touch));
            View row = (View) end.getParent();
            show.setOnClickListener(v -> {
                catalogue.frequentHiddenApps().setHidden(id, false);
                rows.removeView(row);
                if (rows.getChildCount() == 0) column.removeView(heading);
            });
        }
    }

    /** A group's heading on an item's card: smaller and quieter than a row, with no capsule of its own. */
    private static void groupLabel(@NonNull Context context, @NonNull LinearLayout column, int words) {
        TextView label = DockEditorLook.text(context, context.getString(words), GROUP_LABEL_SP);
        label.setTextColor(com.google.android.material.color.MaterialColors.getColor(context,
            com.google.android.material.R.attr.colorOnSurfaceVariant, 0xFFFFFFFF));
        label.setPadding(DockEditorLook.dp(context, GROUP_LABEL_INSET_DP), DockEditorLook.dp(context, GROUP_LABEL_TOP_DP),
            0, DockEditorLook.dp(context, 2));
        androidx.core.view.ViewCompat.setAccessibilityHeading(label, true);
        com.termux.app.editmode.RowCapsules.header(label);
        column.addView(label);
    }

    /** A group heading's text, sp, its air above, and its inset to stand over the rows' text, dp. */
    private static final int GROUP_LABEL_SP = 13;
    private static final int GROUP_LABEL_TOP_DP = 14;
    private static final int GROUP_LABEL_INSET_DP = 4;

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
                .TRMX_DOCK_CLOCK_FACES) {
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
     * The Pinned apps' A–Z row, a switch: on while the layout holds an A–Z anywhere, in every
     * layout; on adds the A–Z row under the apps, off takes it away.
     */
    private static void azOption(@NonNull Context context, @NonNull LinearLayout group,
                                 @NonNull DockEditorController controller, @NonNull DockEdit.Spot spot) {
        if (spot.page != 0) return;
        switchRow(context, group, R.string.dock_apps_az, controller.hasAzStrip(spot.row), (button, checked) -> {
            // A refused change (the layout's row limit) leaves the layout as it was: the switch follows it.
            if (!controller.setAzStrip(spot.row, checked)) button.setChecked(controller.hasAzStrip(spot.row));
        });
    }

    /** A switch row on an item's card: its words, then the switch at the row's end. */
    private static void switchRow(@NonNull Context context, @NonNull LinearLayout group, int words, boolean on,
                                  @NonNull android.widget.CompoundButton.OnCheckedChangeListener changed) {
        LinearLayout row = new LinearLayout(context);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setMinimumHeight(DockEditorLook.dp(context, DockEditorLook.TOUCH_DP + 8));
        String said = context.getString(words);
        row.addView(DockEditorLook.text(context, said, 15),
            new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        com.google.android.material.materialswitch.MaterialSwitch toggle = EditSurfaceLook.newSwitch(context);
        toggle.setChecked(on);
        toggle.setContentDescription(said);
        toggle.setOnCheckedChangeListener(changed);
        row.addView(toggle, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
            ViewGroup.LayoutParams.WRAP_CONTENT));
        group.addView(row, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT));
    }

    /**
     * The Pinned apps' Reflection and Outline switches, kept for the layout edited
     * ({@link com.termux.app.controlbar.dock.PinnedLook}). Each change reads the look as it stands,
     * so flipping one keeps the other's last change.
     */
    private static void lookOptions(@NonNull Context context, @NonNull LinearLayout group,
                                    @NonNull DockEditorController controller) {
        com.termux.app.controlbar.dock.PinnedLook look = controller.pinnedLook();
        switchRow(context, group, R.string.dock_apps_reflection, look.reflection(), (button, checked) ->
            controller.setPinnedLook(controller.pinnedLook().withReflection(checked)));
        switchRow(context, group, R.string.dock_apps_outline, look.outline(), (button, checked) ->
            controller.setPinnedLook(controller.pinnedLook().withOutline(checked)));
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
     * and muted); then the tab row. Appearance: the look rows edit mode keeps (Opacity, Blur),
     * then the Dock's side in landscape (Form stands on Global). Layout has no rows here: choosing it stands the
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
        moveInto(appearance, editMode.appearanceRows());
        // What stands on the Dock is its own page's: one row opens it, first on the card.
        LinearLayout.LayoutParams under = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT);
        under.topMargin = DockEditorLook.dp(context, ROW_GAP_DP);
        stack.addView(doorRow(context, context.getString(R.string.dock_edit_page), null, editMode::openEditDock), under);
        stack.addView(appearance, new LinearLayout.LayoutParams(under));
    }

    /** The gap between a card's title line, its rows and its groups of rows. */
    private static final int ROW_GAP_DP = 12;

    /** A row that opens something: its label, {@code value} muted at the end, and a chevron. */
    @NonNull
    static LinearLayout doorRow(@NonNull Context context, @NonNull CharSequence label, @Nullable CharSequence value,
                                @NonNull Runnable open) {
        LinearLayout row = new LinearLayout(context);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setMinimumHeight(DockEditorLook.dp(context, DockEditorLook.TOUCH_DP + 8));
        TextView name = DockEditorLook.text(context, label, 15);
        row.addView(name, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        if (value != null) {
            TextView says = DockEditorLook.text(context, value, 14);
            says.setTextColor(DockEditorLook.withAlpha(DockEditorLook.ink(context), 0xB3));
            says.setSingleLine(true);
            says.setEllipsize(android.text.TextUtils.TruncateAt.END);
            row.addView(says, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        }
        android.widget.ImageView chevron = new android.widget.ImageView(context);
        chevron.setImageResource(R.drawable.ic_editor_chevron_right);
        chevron.setImageTintList(android.content.res.ColorStateList.valueOf(DockEditorLook.ink(context)));
        chevron.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        int size = DockEditorLook.dp(context, 20);
        row.addView(chevron, new LinearLayout.LayoutParams(size, size));
        row.setContentDescription(value == null ? label : label + ", " + value);
        android.util.TypedValue ripple = new android.util.TypedValue();
        if (context.getTheme().resolveAttribute(android.R.attr.selectableItemBackground, ripple, true)) {
            row.setBackgroundResource(ripple.resourceId);
        }
        row.setOnClickListener(v -> open.run());
        return row;
    }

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
     * The rows that end the Layout tab: the extra keys card while it is offered (Reset this layout
     * and Copy as terl.conf are on the head's Help). Built again only when the card comes or goes.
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
        TextView reset = DockEditorLook.text(context, context.getString(R.string.dock_editor_reset), 14);
        reset.setTextColor(DockEditorLook.withAlpha(DockEditorLook.ink(context), 0xB3));
        reset.setGravity(Gravity.CENTER_VERTICAL);
        reset.setMinHeight(DockEditorLook.dp(context, DockEditorLook.TOUCH_DP));
        reset.setOnClickListener(v -> controller.resetNow());
        LinearLayout.LayoutParams at = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
            ViewGroup.LayoutParams.WRAP_CONTENT);
        at.topMargin = DockEditorLook.dp(context, ROW_GAP_DP);
        column.addView(reset, at);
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
