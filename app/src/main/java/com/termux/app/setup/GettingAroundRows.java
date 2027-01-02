package com.termux.app.setup;

import androidx.annotation.NonNull;
import androidx.annotation.StringRes;

import com.termux.R;
import com.termux.app.page.UseAs;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** What Getting around holds: its sections and rows for a layout, and the lines each row opens to. */
final class GettingAroundRows {

    private GettingAroundRows() {}

    static final class Row {
        @StringRes final int title;
        @StringRes final int line;
        /** What the open row says, one sentence or two a line. */
        @NonNull final int[] lines;

        Row(@StringRes int title, @StringRes int line, @NonNull int... lines) {
            this.title = title;
            this.line = line;
            this.lines = lines;
        }
    }

    static final class Section {
        @StringRes final int name;
        @NonNull final List<Row> rows;

        Section(@StringRes int name, @NonNull Row... rows) {
            this.name = name;
            List<Row> list = new ArrayList<>();
            Collections.addAll(list, rows);
            this.rows = Collections.unmodifiableList(list);
        }
    }

    /** The sections in order; the Home screen section is left out when the layout has no Home page. */
    @NonNull
    static List<Section> forLayout(@NonNull UseAs useAs) {
        List<Section> sections = new ArrayList<>();
        sections.add(new Section(R.string.fl_around_section_basics,
            new Row(R.string.fl_around_nav_title, R.string.fl_around_nav_line,
                R.string.fl_around_nav_1, R.string.fl_around_nav_2),
            new Row(R.string.fl_around_keyboard_title, R.string.fl_around_keyboard_line,
                R.string.fl_around_keyboard_1, R.string.fl_around_keyboard_2)));
        if (hasHome(useAs)) {
            sections.add(new Section(R.string.fl_around_section_home,
                new Row(R.string.fl_around_hold_title, R.string.fl_around_hold_line,
                    R.string.fl_around_hold_edit_1, R.string.fl_around_hold_edit_2,
                    R.string.fl_around_hold_float_1)));
        }
        sections.add(new Section(R.string.fl_around_section_workspace,
            new Row(R.string.fl_around_places_title, R.string.fl_around_places_line,
                R.string.fl_around_places_1, R.string.fl_around_places_2,
                R.string.fl_around_places_3),
            new Row(R.string.fl_around_key_title, R.string.fl_around_key_line,
                R.string.fl_around_key_1, R.string.fl_around_key_2, R.string.fl_around_key_3),
            new Row(R.string.fl_around_overview_title, R.string.fl_around_overview_line,
                R.string.fl_around_overview_1, R.string.fl_around_overview_2,
                R.string.fl_around_overview_3, R.string.fl_around_overview_4),
            new Row(R.string.fl_around_panes_title, R.string.fl_around_panes_line,
                paneLines(useAs))));
        sections.add(new Section(R.string.fl_around_section_search,
            new Row(R.string.fl_around_palette_title, R.string.fl_around_palette_line,
                paletteLines(useAs))));
        return Collections.unmodifiableList(sections);
    }

    /** Minimise is for a pane floating on Home, so Terminal only does not name it. */
    @NonNull
    private static int[] paneLines(@NonNull UseAs useAs) {
        if (!hasHome(useAs)) return new int[] {R.string.fl_around_panes_split_1,
            R.string.fl_around_panes_split_2, R.string.fl_around_panes_stack_1,
            R.string.fl_around_panes_stack_2, R.string.fl_around_panes_move_1,
            R.string.fl_around_panes_move_2};
        return new int[] {R.string.fl_around_panes_split_1, R.string.fl_around_panes_split_2,
            R.string.fl_around_panes_minimise_1, R.string.fl_around_panes_stack_1,
            R.string.fl_around_panes_stack_2, R.string.fl_around_panes_move_1,
            R.string.fl_around_panes_move_2};
    }

    /** Terminal only has no Home page, so its palette row says the Workspace way alone. */
    @NonNull
    private static int[] paletteLines(@NonNull UseAs useAs) {
        if (!hasHome(useAs)) return new int[] {R.string.fl_around_palette_workspace,
            R.string.fl_around_palette_run};
        return new int[] {R.string.fl_around_palette_workspace, R.string.fl_around_palette_home,
            R.string.fl_around_palette_run};
    }

    static boolean hasHome(@NonNull UseAs useAs) {
        return useAs != UseAs.TERMINAL;
    }
}
