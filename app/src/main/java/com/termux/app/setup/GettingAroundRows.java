package com.termux.app.setup;

import androidx.annotation.NonNull;
import androidx.annotation.StringRes;

import com.termux.R;
import com.termux.app.wall.UseAs;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * What the Getting around card holds: its sections and rows for a layout, and for each row the
 * clips it can play (name, pill label) and the lines under each. Pure: the card draws the answer.
 */
final class GettingAroundRows {

    private GettingAroundRows() {}

    /** One demo clip of a row, the pill that picks it, and the lines read beside it. */
    static final class Clip {
        /** The asset name under {@code first-launch/demos/}, without ".mp4". */
        @NonNull final String name;
        /** The pill's label; 0 when the row has one clip and no pills. */
        @StringRes final int pill;
        @NonNull final int[] lines;

        Clip(@NonNull String name, @StringRes int pill, @NonNull int... lines) {
            this.name = name;
            this.pill = pill;
            this.lines = lines;
        }
    }

    static final class Row {
        @NonNull final String id;
        @StringRes final int title;
        @StringRes final int line;
        @NonNull final List<Clip> clips;

        Row(@NonNull String id, @StringRes int title, @StringRes int line, @NonNull Clip... clips) {
            this.id = id;
            this.title = title;
            this.line = line;
            List<Clip> list = new ArrayList<>();
            Collections.addAll(list, clips);
            this.clips = Collections.unmodifiableList(list);
        }

        boolean hasPills() {
            return clips.size() > 1;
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
            new Row("nav", R.string.fl_around_nav_title, R.string.fl_around_nav_line,
                new Clip("nav", 0, R.string.fl_around_nav_1, R.string.fl_around_nav_2)),
            new Row("keyboard", R.string.fl_around_keyboard_title, R.string.fl_around_keyboard_line,
                new Clip("keyboard", 0, R.string.fl_around_keyboard_1,
                    R.string.fl_around_keyboard_2))));
        if (hasHome(useAs)) {
            sections.add(new Section(R.string.fl_around_section_home,
                new Row("hold", R.string.fl_around_hold_title, R.string.fl_around_hold_line,
                    new Clip("hold-edit", R.string.fl_around_hold_edit_pill,
                        R.string.fl_around_hold_edit_1, R.string.fl_around_hold_edit_2),
                    new Clip("hold-float", R.string.fl_around_hold_float_pill,
                        R.string.fl_around_hold_float_1))));
        }
        sections.add(new Section(R.string.fl_around_section_workspace,
            new Row("places", R.string.fl_around_places_title, R.string.fl_around_places_line,
                new Clip("places", 0, R.string.fl_around_places_1, R.string.fl_around_places_2,
                    R.string.fl_around_places_3)),
            new Row("trmx-key", R.string.fl_around_key_title, R.string.fl_around_key_line,
                new Clip("trmx-key", 0, R.string.fl_around_key_1, R.string.fl_around_key_2,
                    R.string.fl_around_key_3)),
            new Row("overview", R.string.fl_around_overview_title, R.string.fl_around_overview_line,
                new Clip("overview", 0, R.string.fl_around_overview_1,
                    R.string.fl_around_overview_2, R.string.fl_around_overview_3,
                    R.string.fl_around_overview_4)),
            new Row("panes", R.string.fl_around_panes_title, R.string.fl_around_panes_line,
                new Clip("pane-split-close", R.string.fl_around_panes_split_pill,
                    R.string.fl_around_panes_split_1, R.string.fl_around_panes_split_2),
                new Clip("pane-minimise", R.string.fl_around_panes_minimise_pill,
                    R.string.fl_around_panes_minimise_1),
                new Clip("pane-stack", R.string.fl_around_panes_stack_pill,
                    R.string.fl_around_panes_stack_1, R.string.fl_around_panes_stack_2),
                new Clip("pane-move-resize", R.string.fl_around_panes_move_pill,
                    R.string.fl_around_panes_move_1, R.string.fl_around_panes_move_2))));
        sections.add(new Section(R.string.fl_around_section_search,
            new Row("palette", R.string.fl_around_palette_title, R.string.fl_around_palette_line,
                paletteClips(useAs))));
        return Collections.unmodifiableList(sections);
    }

    /** Terminal only has no Home page, so its palette row shows the Workspace way alone. */
    @NonNull
    private static Clip[] paletteClips(@NonNull UseAs useAs) {
        Clip workspace = new Clip("palette", R.string.fl_around_palette_workspace_pill,
            R.string.fl_around_palette_workspace_1, R.string.fl_around_palette_workspace_2);
        if (!hasHome(useAs)) return new Clip[] {workspace};
        return new Clip[] {workspace, new Clip("palette-home", R.string.fl_around_palette_home_pill,
            R.string.fl_around_palette_home_1, R.string.fl_around_palette_home_2)};
    }

    static boolean hasHome(@NonNull UseAs useAs) {
        return useAs != UseAs.TERMINAL;
    }
}
