package com.termux.app.controlbar;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.StringRes;

import com.termux.R;
import com.termux.app.controlbar.dock.model.DockAct;
import com.termux.app.tiling.PaneOutcome;
import com.termux.app.tiling.SplitOutcome;
import com.termux.app.tiling.TilingInput;
import com.termux.shared.termux.tools.ToolAliases;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/**
 * What a held button's hint shows of it: one picture, or two side by side where the button is easily
 * taken for another (Split and New window) or turns a mode on and off. Made from what the button would
 * do now, so a split shows the way it would go. A picture is a {@link DockScene}'s sample panes:
 * showing it runs nothing, and a button of the user's own never shows its text, keys or app.
 */
final class DockPreview {

    /** One picture, and the name under it when there are two. */
    static final class Picture {
        @NonNull final DockScene scene;
        @StringRes final int name;
        /** The held button's own, or the way the mode is now. */
        final boolean chosen;

        private Picture(@NonNull DockScene scene, @StringRes int name, boolean chosen) {
            this.scene = scene;
            this.name = name;
            this.chosen = chosen;
        }
    }

    /** What Split does now; {@code otherWay}: Split the other way. */
    interface Split {
        @NonNull SplitOutcome outcome(boolean otherWay);
    }

    /** What Float, Pop out, Maximise or Full screen does now to the pane in front. */
    interface Front {
        @NonNull PaneOutcome outcome(@NonNull TilingInput.Command command);
    }

    /** One or two pictures; none where the line says it all. */
    @NonNull final List<Picture> pictures;
    /** What the button does, in the hint's line; 0 for the button's usual one. */
    @StringRes final int line;

    private DockPreview(@StringRes int line, @NonNull Picture... pictures) {
        this.line = line;
        this.pictures = Collections.unmodifiableList(Arrays.asList(pictures));
    }

    /** The preview of {@code act}, or null for one its words say enough about. */
    @Nullable
    static DockPreview of(@NonNull DockAct act, @NonNull DockModes modes, @NonNull Split split, @NonNull Front front,
                          boolean beside) {
        switch (act.kind()) {
            case TEXT: return one(0, DockScene.TYPES);
            case KEYS: return one(0, DockScene.PRESSES);
            case APP: return one(0, DockScene.OPENS_APP);
            case ACTION: break;
            default: return null;
        }
        DockModes.Mode mode = DockModes.Mode.of(act);
        if (mode != null) return ofMode(mode, modes.on(mode), beside);
        String id = ToolAliases.canonical(act.value());
        switch (id == null ? "" : id) {
            case "split":
            case "pane.split": return ofSplit(split.outcome(false));
            case "pane.split_other": return ofSplit(split.outcome(true));
            case "window.new": return ofNewWindow(split.outcome(false));
            case "pane.float": return ofFloat(true, front.outcome(TilingInput.Command.FLOAT));
            case "pane.pop_out": return ofFloat(false, front.outcome(TilingInput.Command.POP_OUT));
            case "pane.maximise": return ofMaximise(true, front.outcome(TilingInput.Command.MAXIMISE));
            case "pane.fullscreen": return ofMaximise(false, front.outcome(TilingInput.Command.TOGGLE_FULLSCREEN));
            default: return null;
        }
    }

    @NonNull
    private static DockPreview one(@StringRes int line, @NonNull DockScene scene) {
        return new DockPreview(line, new Picture(scene, 0, false));
    }

    @NonNull
    private static DockPreview ofMode(@NonNull DockModes.Mode mode, @Nullable Boolean on, boolean beside) {
        DockCue whenOn = DockCue.of(mode, true);
        DockCue whenOff = DockCue.of(mode, false);
        int line = mode == DockModes.Mode.FIT_PANES ? R.string.dock_hint_fit
            : mode == DockModes.Mode.AUTO_TILE ? R.string.dock_hint_auto_tile : 0;
        DockScene scene = whenOn == null ? DockScene.NAVIGATION : whenOn.scene(beside);
        if (whenOff == null) return one(line, scene);
        return new DockPreview(line,
            new Picture(scene, R.string.dock_editor_on, Boolean.TRUE.equals(on)),
            new Picture(whenOff.scene(beside), R.string.dock_editor_off, Boolean.FALSE.equals(on)));
    }

    /** The picture of a split as it would go, or null where nothing would split. */
    @Nullable
    private static DockScene splitScene(@NonNull SplitOutcome outcome) {
        return outcome == SplitOutcome.BESIDE ? DockScene.JOIN_BESIDE
            : outcome == SplitOutcome.BELOW ? DockScene.JOIN_BELOW : null;
    }

    @NonNull
    private static DockPreview ofSplit(@NonNull SplitOutcome outcome) {
        DockScene scene = splitScene(outcome);
        if (scene != null) {
            return new DockPreview(outcome == SplitOutcome.BESIDE ? R.string.dock_hint_split_beside
                : R.string.dock_hint_split_below, new Picture(scene, R.string.tool_pane_split, true),
                new Picture(DockScene.NEW_WINDOW, R.string.tool_window_new, false));
        }
        if (outcome == SplitOutcome.NEW_WINDOW) return one(R.string.dock_hint_new_window, DockScene.NEW_WINDOW);
        return new DockPreview(outcome == SplitOutcome.NO_ROOM ? R.string.dock_hint_split_no_room
            : R.string.dock_hint_tool_new_terminal);
    }

    @NonNull
    private static DockPreview ofNewWindow(@NonNull SplitOutcome outcome) {
        DockScene scene = splitScene(outcome);
        if (scene == null) return one(R.string.dock_hint_new_window, DockScene.NEW_WINDOW);
        return new DockPreview(R.string.dock_hint_new_window,
            new Picture(DockScene.NEW_WINDOW, R.string.tool_window_new, true),
            new Picture(scene, R.string.tool_pane_split, false));
    }

    /** Float and Pop out; words alone where the pane would go back, or stay as it is. */
    @NonNull
    private static DockPreview ofFloat(boolean held, @NonNull PaneOutcome outcome) {
        switch (outcome) {
            case PUTS_BACK: return new DockPreview(R.string.dock_hint_float_back);
            case NO_CHANGE: return new DockPreview(R.string.dock_hint_popped_out_already);
            case REFUSED: return new DockPreview(R.string.dock_hint_cannot_float);
            case NO_PANE: return new DockPreview(R.string.dock_hint_no_target);
            default: return pair(held, R.string.dock_hint_float, DockScene.FLOAT, R.string.tool_pane_float,
                R.string.dock_hint_pop_out, DockScene.POP_OUT, R.string.tool_pane_pop_out);
        }
    }

    /** Maximise and Full screen, as {@link #ofFloat}. */
    @NonNull
    private static DockPreview ofMaximise(boolean held, @NonNull PaneOutcome outcome) {
        switch (outcome) {
            case PUTS_BACK: return new DockPreview(held ? R.string.dock_hint_maximise_back
                : R.string.dock_hint_full_screen_back);
            case NO_CHANGE:
            case REFUSED: return new DockPreview(R.string.dock_hint_maximise_floating);
            case NO_PANE: return new DockPreview(R.string.dock_hint_no_target);
            default: return pair(held, R.string.dock_hint_maximise, DockScene.MAXIMISE, R.string.tool_pane_maximise,
                R.string.dock_hint_full_screen, DockScene.FULL_SCREEN, R.string.tool_pane_fullscreen);
        }
    }

    /** Two buttons alike, always in one order; {@code first}: the first is the one held. */
    @NonNull
    private static DockPreview pair(boolean first, @StringRes int line, @NonNull DockScene scene, @StringRes int name,
                                    @StringRes int otherLine, @NonNull DockScene other, @StringRes int otherName) {
        return new DockPreview(first ? line : otherLine, new Picture(scene, name, first),
            new Picture(other, otherName, !first));
    }
}
