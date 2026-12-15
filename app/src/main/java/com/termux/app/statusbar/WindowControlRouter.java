package com.termux.app.statusbar;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.page.PageKind;
import com.termux.app.wall.pageswitch.MarkControls;
import com.termux.app.wall.pageswitch.PageBarModel;

/**
 * Where a window's controls go once a finger lifts on one: the mark's entry names the window (a
 * row place for a Terminal or a Linux window, a page id for a Display page) and the control says
 * what happens to it. The activity does the work through {@link Actions}; this keeps the rules.
 */
public final class WindowControlRouter implements MarksLineView.WindowControls {

    /** What the controls do, by window. */
    public interface Actions {
        /** Closes the Display page {@code pageId}, asking first while its desktop runs. */
        void closeDisplay(int pageId);

        /** Goes to {@code target} and fills the whole screen with it; again restores. */
        void toggleMaximise(@NonNull PageBarModel.Target target);
    }

    @NonNull private final Actions mActions;

    public WindowControlRouter(@NonNull Actions actions) {
        mActions = actions;
    }

    @Override
    public void onWindowControl(@NonNull PageBarModel.Entry entry,
                                @NonNull MarkControls.Control control, float rawX, float rawY,
                                int pointerId) {
        act(entry.kind, entry.target, control);
    }

    /**
     * {@code control} on the window of {@code kind} at {@code target} (a row place in
     * {@link PageBarModel.Target#index} for a Terminal or Linux window, a page id for a Display
     * page). Only Close on a Display page and Maximise reach anything: Trmx's windows take their
     * controls from its own pills and bar.
     */
    public void act(@NonNull PageKind kind, @NonNull PageBarModel.Target target,
                    @NonNull MarkControls.Control control) {
        boolean rowWindow = (kind == PageKind.TERMINAL || kind == PageKind.LINUX) && target.index >= 0;
        boolean display = kind == PageKind.DISPLAY;
        if (!rowWindow && !display) return;
        switch (control) {
            case CLOSE:
                if (display) mActions.closeDisplay(target.pageId);
                break;
            case MAXIMISE:
                mActions.toggleMaximise(target);
                break;
            default:
                break;
        }
    }

    /**
     * The name a pane's close question asks about: the program running in it, as the window chips
     * name it ("Close sleep?"), else the shell's title; null with neither. The title is the shell's
     * own line, which carries the folder after the command ("sleep 600 ~", pong 2026-12-12).
     */
    @Nullable
    public static String closeAskName(@Nullable String program, @Nullable String title) {
        if (program != null && !program.isEmpty()) return program;
        return title == null || title.isEmpty() ? null : title;
    }

    /**
     * Whether closing a Terminal window asks first: some pane runs something other than its shell.
     * Per pane, whether it is idle at its shell prompt; null is unknown, read as idle, so a window
     * whose processes cannot be read closes at once.
     */
    public static boolean asksBeforeClose(@Nullable Boolean[] idlePerPane) {
        if (idlePerPane == null) return false;
        for (Boolean idle : idlePerPane) {
            if (idle != null && !idle) return true;
        }
        return false;
    }
}
