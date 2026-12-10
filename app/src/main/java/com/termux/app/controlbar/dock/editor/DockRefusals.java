package com.termux.app.controlbar.dock.editor;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.StringRes;

import com.termux.R;
import com.termux.app.controlbar.dock.edit.DockEdit;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The Dock model's refusals ({@code DockEdit}, {@code DockLimits}) in the user's language. The model
 * speaks plain English so it stays pure; this maps each of its sentences to a translatable string
 * and the numbers it carries. A sentence this does not know is shown as the model said it.
 */
public final class DockRefusals {

    private DockRefusals() {}

    /** A string resource and its arguments. */
    public static final class Words {
        @StringRes public final int res;
        @NonNull public final Object[] args;

        Words(@StringRes int res, @NonNull Object... args) {
            this.res = res;
            this.args = args;
        }
    }

    /** What an edit of a place that holds nothing is told. */
    public static final String NO_ITEM = "There is nothing in that place.";

    private static final Object[][] FIXED = {
        {"Linux apps follows Terminal. Unlink it first to change it on its own.", R.string.dock_refusal_linked},
        {"There is nothing to change.", R.string.dock_refusal_nothing},
        {"That row is not there.", R.string.dock_refusal_no_row},
        {"That page is not there.", R.string.dock_refusal_no_page},
        {NO_ITEM, R.string.dock_refusal_no_item},
        {"Blocks go on the first page.", R.string.dock_refusal_first_page},
        {"There is no room for it in that row: make a cell free or use another page.", R.string.dock_refusal_no_room},
        {"There is no room there: drop it on free cells, or on something as wide to swap places.",
            R.string.dock_refusal_no_room_there},
        {"There is no room to make it that wide.", R.string.dock_refusal_no_room_width},
        {"A button must be at least one cell wide.", R.string.dock_refusal_button_width},
        {"A button or block must be at least one cell wide.", R.string.dock_refusal_button_width},
        {DockEdit.GROUP_TOO_SMALL, R.string.dock_refusal_group_two},
        {DockEdit.GROUP_ROWS_APART, R.string.dock_refusal_group_rows},
        {DockEdit.GROUPS_OVERLAP, R.string.dock_refusal_groups_overlap},
        {DockEdit.GROUP_NOT_THERE, R.string.dock_refusal_group_not_there},
        {DockEdit.NOT_GROUPED, R.string.dock_refusal_not_grouped},
        {DockEdit.NO_DIVIDER_THERE, R.string.dock_refusal_divider},
        {"A divider goes on the line between two cells.", R.string.dock_refusal_divider},
        {"A group is a rectangle of cells inside its row, apart from other groups, holding each thing whole.", R.string.dock_refusal_group_shape},
        {"A block has no tap to change.", R.string.dock_refusal_block_tap},
        {"A row keeps at least one page.", R.string.dock_refusal_one_page},
        {"Linux apps already follows Terminal.", R.string.dock_refusal_already_linked},
        {"It does not fit inside the cells of the row.", R.string.dock_refusal_outside},
        {"Two things share a cell.", R.string.dock_refusal_overlap},
        {"The A-Z strip is a row of its own, on one page.", R.string.dock_refusal_az_alone},
        {"The top row is one line on one page.", R.string.dock_refusal_top_row},
        {"That button already stands in the Dock.", R.string.dock_refusal_button_twice},
        {DockEdit.TOP_ONE_PAGE, R.string.dock_refusal_top_one_page},
        {DockEdit.TOO_BIG_FOR_TOP, R.string.dock_refusal_too_big_for_top},
        {DockEdit.PINS_NOT_ON_TOP, R.string.dock_refusal_pins_not_on_top},
        {DockEdit.TOO_TALL_THERE, R.string.dock_refusal_too_tall_there},
        {DockEdit.ROWS_SHOW_APART, R.string.dock_refusal_rows_show_apart},
        {DockEdit.NO_ROW_UNDER, R.string.dock_refusal_no_row_under},
        {"There is no room to make it that tall.", R.string.dock_refusal_no_room_height},
        {"It must be at least one row tall.", R.string.dock_refusal_one_row_least},
    };

    private static final Pattern BLOCK_WIDTH = Pattern.compile("^The .+ must be at least (\\d+) cells wide\\.$");
    private static final Pattern ROW_WIDTH = Pattern.compile("^It cannot be wider than the row: the row has (\\d+) cells\\.$");
    private static final Pattern CELLS_FIT = Pattern.compile("^Row (\\d+) has something that would not fit in (\\d+) cells.*");
    private static final Pattern CELLS_RANGE = Pattern.compile("^The cells across must be from (\\d+) to (\\d+)\\.$");
    private static final Pattern HEIGHT_RANGE = Pattern.compile("^The row height must be from (\\d+) to (\\d+) dp\\.$");
    private static final Pattern ROWS_DOWN = Pattern.compile("^At most (\\d+) rows can show with the keyboard down\\.$");
    private static final Pattern ROWS_TYPING = Pattern.compile("^At most (\\d+) rows can show while typing\\.$");
    private static final Pattern MOST_ROWS_TALL = Pattern.compile("^The .+ is at most (\\d+) rows tall\\.$");

    /** The words for {@code message}, or null when it is not one of the model's known sentences. */
    @Nullable
    public static Words of(@Nullable String message) {
        if (message == null) return null;
        for (Object[] fixed : FIXED) if (fixed[0].equals(message)) return new Words((Integer) fixed[1]);
        Matcher m;
        if ((m = BLOCK_WIDTH.matcher(message)).matches()) return new Words(R.string.dock_refusal_block_width, num(m, 1));
        if ((m = ROW_WIDTH.matcher(message)).matches()) return new Words(R.string.dock_refusal_row_width, num(m, 1));
        if ((m = CELLS_FIT.matcher(message)).matches()) {
            return new Words(R.string.dock_refusal_cells_fit, num(m, 1), num(m, 2));
        }
        if ((m = CELLS_RANGE.matcher(message)).matches()) {
            return new Words(R.string.dock_refusal_cells_range, num(m, 1), num(m, 2));
        }
        if ((m = HEIGHT_RANGE.matcher(message)).matches()) {
            return new Words(R.string.dock_refusal_height_range, num(m, 1), num(m, 2));
        }
        if ((m = ROWS_DOWN.matcher(message)).matches()) return new Words(R.string.dock_refusal_rows_down, num(m, 1));
        if ((m = ROWS_TYPING.matcher(message)).matches()) return new Words(R.string.dock_refusal_rows_typing, num(m, 1));
        if (message.startsWith("What it does cannot be stored")) return new Words(R.string.dock_refusal_bad_act);
        if (message.startsWith("The A-Z strip needs")) return new Words(R.string.dock_refusal_az_needs_apps);
        if (message.startsWith("The ") && message.endsWith(" is one row tall.")) return new Words(R.string.dock_refusal_one_row_tall);
        java.util.regex.Matcher tall = MOST_ROWS_TALL.matcher(message);
        if (tall.matches()) return new Words(R.string.dock_refusal_most_rows_tall, Integer.parseInt(tall.group(1)));
        if (message.contains(" would show ") && message.contains("the Dock has one")) {
            return new Words(R.string.dock_refusal_block_twice);
        }
        return null;
    }

    /** {@code message} in the user's language: the translated words, else the model's own. */
    @NonNull
    public static String say(@NonNull android.content.Context context, @NonNull String message) {
        Words words = of(message);
        return words == null ? message : context.getString(words.res, words.args);
    }

    private static Integer num(@NonNull Matcher m, int group) {
        return Integer.valueOf(m.group(group));
    }
}
