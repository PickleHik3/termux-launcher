package com.termux.app.controlbar.dock;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.StringRes;

import com.termux.R;

import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Every reason the Dock model refuses an edit or a layout: one constant each, holding the plain
 * English the model's logs and tests read and the string the user is shown. The model names the
 * reason and its arguments; the editor turns them into words with {@link #res}. The English is a
 * {@link String#format} template with positional arguments, which may carry more (a block's title)
 * than the translated string takes ({@link #uses}).
 */
public enum DockRefusal {
    NO_LAYOUT("There is nothing to change.", R.string.dock_refusal_nothing),
    LINKED("Linux apps follows Terminal. Unlink it first to change it on its own.", R.string.dock_refusal_linked),
    ALREADY_LINKED("Linux apps already follows Terminal.", R.string.dock_refusal_already_linked),
    ALREADY_OWN("Linux apps already has its own arrangement.", R.string.dock_refusal_already_own),
    NO_ROW("That row is not there.", R.string.dock_refusal_no_row),
    NO_PAGE("That page is not there.", R.string.dock_refusal_no_page),
    NO_ITEM("There is nothing in that place.", R.string.dock_refusal_no_item),
    BLOCK_FIRST_PAGE("Blocks go on the first page.", R.string.dock_refusal_first_page),
    NO_ROOM("There is no room for it in that row: make a cell free or use another page.", R.string.dock_refusal_no_room),
    NO_ROOM_THERE("There is no room there: drop it on free cells, or on something as wide to swap places.",
        R.string.dock_refusal_no_room_there),
    NO_ROOM_WIDTH("There is no room to make it that wide.", R.string.dock_refusal_no_room_width),
    NO_ROOM_HEIGHT("There is no room to make it that tall.", R.string.dock_refusal_no_room_height),
    TOO_TALL_THERE("It is too tall to stand there: drop it higher, or make it shorter first.",
        R.string.dock_refusal_too_tall_there),
    ONE_ROW_LEAST("It must be at least one row tall.", R.string.dock_refusal_one_row_least),
    NO_ROW_UNDER("There is no row under it: add a row first.", R.string.dock_refusal_no_row_under),
    ROWS_SHOW_APART("It can reach only into a row that shows and turns like its own.", R.string.dock_refusal_rows_show_apart),
    /** Arguments: the block's title. */
    ONE_ROW_TALL("The %1$s is one row tall.", R.string.dock_refusal_one_row_tall, new int[0]),
    /** Arguments: the block's title, the most rows. */
    MOST_ROWS_TALL("The %1$s is at most %2$d rows tall.", R.string.dock_refusal_most_rows_tall, 1),
    /** Arguments: the block's title, its least cells. */
    BLOCK_WIDTH("The %1$s must be at least %2$d cells wide.", R.string.dock_refusal_block_width, 1),
    BUTTON_WIDTH("A button must be at least one cell wide.", R.string.dock_refusal_button_width),
    BUTTON_OR_BLOCK_WIDTH("A button or block must be at least one cell wide.", R.string.dock_refusal_button_width),
    /** Arguments: the row's cells. */
    ROW_WIDTH("It cannot be wider than the row: the row has %1$d cells.", R.string.dock_refusal_row_width, 0),
    /** Arguments: the row's number (1-based), the cells asked for. */
    CELLS_FIT("Row %1$d has something that would not fit in %2$d cells: move or shrink it first.",
        R.string.dock_refusal_cells_fit, 0, 1),
    /** Arguments: the least cells, the most. */
    CELLS_RANGE("The cells across must be from %1$d to %2$d.", R.string.dock_refusal_cells_range, 0, 1),
    /** Arguments: the least row height in dp, the most. */
    HEIGHT_RANGE("The row height must be from %1$d to %2$d dp.", R.string.dock_refusal_height_range, 0, 1),
    /** Arguments: the most rows. */
    ROWS_KEYBOARD_DOWN("At most %1$d rows can show with the keyboard down.", R.string.dock_refusal_rows_down, 0),
    /** Arguments: the most rows. */
    ROWS_TYPING("At most %1$d rows can show while typing.", R.string.dock_refusal_rows_typing, 0),
    GROUP_ROWS_APART("A group's rows must show together.", R.string.dock_refusal_group_rows),
    GROUP_NOT_THERE("That row takes no group.", R.string.dock_refusal_group_not_there),
    GROUPS_OVERLAP("Groups cannot overlap.", R.string.dock_refusal_groups_overlap),
    GROUP_TOO_SMALL("Drag across two cells or more to make a group.", R.string.dock_refusal_group_two),
    NOT_GROUPED("That is not in a group.", R.string.dock_refusal_not_grouped),
    BAD_GROUP("A group is a rectangle of cells inside its row, apart from other groups, holding each thing whole.",
        R.string.dock_refusal_group_shape),
    NO_DIVIDER_THERE("A divider goes on the line between two cells.", R.string.dock_refusal_divider),
    TOP_ONE_PAGE("The top row shows one page.", R.string.dock_refusal_top_one_page),
    BAD_TOP_ROW("The top row is one line on one page.", R.string.dock_refusal_top_row),
    TOO_BIG_FOR_TOP("Only a row one line tall on one page fits on top.", R.string.dock_refusal_too_big_for_top),
    PINS_NOT_ON_TOP("The pinned apps are too tall for the top row.", R.string.dock_refusal_pins_not_on_top),
    AZ_NOT_ON_TOP("The A-Z strip stands in the Dock or beside Home, not on top.", R.string.dock_refusal_az_not_on_top),
    BLOCK_TWICE_HERE("The A-Z strip is already in this layout.", R.string.dock_refusal_az_twice),
    AZ_NOT_ALONE("The A-Z strip is a row of its own, on one page.", R.string.dock_refusal_az_alone),
    BAD_SIDE_ROW("Only the A-Z strip stands beside Home, on one side.", R.string.dock_refusal_side_row),
    /** Arguments: the block's title, where it shows twice (a phrase). The translated words take none. */
    BLOCK_TWICE("The %1$s would show %2$s at once, and the Dock has one: keep it in one row, or show those rows at"
        + " different times or on different pages.", R.string.dock_refusal_block_twice, new int[0]),
    BUTTON_TWICE("That button already stands in the Dock.", R.string.dock_refusal_button_twice),
    BLOCK_TAP("A block has no tap to change.", R.string.dock_refusal_block_tap),
    ONE_PAGE("A row keeps at least one page.", R.string.dock_refusal_one_page),
    OUTSIDE_CELLS("It does not fit inside the cells of the row.", R.string.dock_refusal_outside),
    ITEMS_OVERLAP("Two things share a cell.", R.string.dock_refusal_overlap),
    BAD_LINES("A row is at least one line tall.", R.string.dock_refusal_bad_lines),
    BAD_ACT("What it does cannot be stored: a key is one word, and typed text and a label are one line, and a named"
        + " action is not a short name.", R.string.dock_refusal_bad_act),
    BAD_NAME("A button's name uses lower case letters, digits, _ and - and is not a block's name.",
        R.string.dock_refusal_bad_name),
    NAME_MISMATCH("A button's name is not defined as that button.", R.string.dock_refusal_name_mismatch),
    UNNAMED_BUTTON("A button with typed text, a second key, a label or an action of its own needs a name.",
        R.string.dock_refusal_unnamed_button),
    // What the editing session itself refuses.
    CHANGED_ELSEWHERE("The Dock was changed elsewhere. The editor now shows it.", R.string.dock_refusal_changed_elsewhere),
    NOT_SAVED("The Dock could not be saved. Nothing was changed.", R.string.dock_refusal_not_saved),
    NOTHING_TO_UNDO("There is nothing to undo.", R.string.dock_refusal_nothing_to_undo),
    NOT_ALLOWED("That change is not allowed.", R.string.dock_editor_not_allowed);

    private static final Pattern ARG = Pattern.compile("%(\\d+)\\$");

    /** The model's plain English: a {@link String#format} template. */
    @NonNull public final String english;
    /** The string the user is shown. */
    @StringRes public final int res;
    /** Which of the arguments (0-based) {@link #res} takes, in order; null: all of them. */
    @Nullable private final int[] mUses;

    DockRefusal(@NonNull String english, @StringRes int res) {
        this(english, res, (int[]) null);
    }

    DockRefusal(@NonNull String english, @StringRes int res, @Nullable int... uses) {
        this.english = english;
        this.res = res;
        mUses = uses;
    }

    /** The arguments {@link #res} takes, out of all those the model gave. */
    @NonNull
    public Object[] wordsArgs(@NonNull Object... args) {
        if (mUses == null) return args;
        Object[] out = new Object[mUses.length];
        for (int i = 0; i < mUses.length; i++) out[i] = args[mUses[i]];
        return out;
    }

    /** How many arguments {@link #english} takes. */
    public int argCount() {
        int most = 0;
        Matcher m = ARG.matcher(english);
        while (m.find()) most = Math.max(most, Integer.parseInt(m.group(1)));
        return most;
    }

    /** The English with {@code args}. */
    @NonNull
    public String say(@NonNull Object... args) {
        return String.format(Locale.ROOT, english, args);
    }

    /** The arguments {@link #res} takes, by index (the whole range when it takes them all). */
    @NonNull
    public int[] wordsUses() {
        if (mUses != null) return mUses.clone();
        int[] all = new int[argCount()];
        for (int i = 0; i < all.length; i++) all[i] = i;
        return all;
    }
}
