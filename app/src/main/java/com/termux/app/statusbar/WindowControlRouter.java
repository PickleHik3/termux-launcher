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
        /**
         * Closes the row's window at {@code place}: a Terminal window at once when it is idle,
         * asking first while a pane runs something ({@link #asksBeforeClose}); a Linux window
         * closes its app.
         */
        void closeRowWindow(int place);

        /** Closes the Display page {@code pageId}, asking first while its desktop runs. */
        void closeDisplay(int pageId);

        /** Takes the row's window at {@code place} out of the row; it waits in Overview. */
        void minimiseRowWindow(int place);

        /** Goes to {@code target} and fills the whole screen with it; again restores. */
        void toggleMaximise(@NonNull PageBarModel.Target target);

        /**
         * Lifts the Linux window at {@code place} into the finger still down at ({@code rawX},
         * {@code rawY}) on screen, pointer {@code pointerId}, to carry it between windows or beside a pane.
         */
        void moveLinuxWindow(int place, float rawX, float rawY, int pointerId);

        /**
         * Brings the Linux window at {@code place} in front and puts out the Scale rail for it,
         * the one the rim tab's Scale opened.
         */
        void scaleLinuxWindow(int place);

        /**
         * Whether the Linux window at {@code place} takes a scale of its own (an X window and a
         * Wayland desktop's window do not).
         */
        boolean linuxWindowScales(int place);

        /**
         * Whether the Linux window at {@code place} is a desktop's (spec #394): its Maximise takes
         * the whole screen ({@link #fullScreenLinuxWindow}) instead of the launcher's page Maximise.
         */
        boolean linuxWindowIsDesktop(int place);

        /** Brings the desktop's Linux window at {@code place} in front and gives it the whole screen. */
        void fullScreenLinuxWindow(int place);
    }

    @NonNull private final Actions mActions;

    public WindowControlRouter(@NonNull Actions actions) {
        mActions = actions;
    }

    @Override
    public boolean scales(@NonNull PageBarModel.Entry entry) {
        return entry.kind != PageKind.LINUX || entry.target.index < 0
            || mActions.linuxWindowScales(entry.target.index);
    }

    @Override
    public void onWindowControl(@NonNull PageBarModel.Entry entry,
                                @NonNull MarkControls.Control control, float rawX, float rawY,
                                int pointerId) {
        act(entry.kind, entry.target, control, rawX, rawY, pointerId);
    }

    /**
     * {@code control} on the window of {@code kind} at {@code target} (a row place in
     * {@link PageBarModel.Target#index} for a Terminal or Linux window, a page id for a Display
     * page); the finger for Move. The Glyphs look's chips come here with their row place.
     */
    public void act(@NonNull PageKind kind, @NonNull PageBarModel.Target target,
                    @NonNull MarkControls.Control control, float rawX, float rawY,
                    int pointerId) {
        PageBarModel.Target t = target;
        int place = t.index;
        boolean rowWindow = (kind == PageKind.TERMINAL || kind == PageKind.LINUX) && place >= 0;
        boolean display = kind == PageKind.DISPLAY;
        if (!rowWindow && !display) return;
        switch (control) {
            case CLOSE:
                if (display) mActions.closeDisplay(t.pageId);
                else mActions.closeRowWindow(place);
                break;
            case MINIMISE:
                if (rowWindow) mActions.minimiseRowWindow(place);
                break;
            case MAXIMISE:
                if (kind == PageKind.LINUX && rowWindow && mActions.linuxWindowIsDesktop(place)) {
                    mActions.fullScreenLinuxWindow(place);
                } else {
                    mActions.toggleMaximise(t);
                }
                break;
            case MOVE:
                if (kind == PageKind.LINUX && rowWindow) {
                    mActions.moveLinuxWindow(place, rawX, rawY, pointerId);
                }
                break;
            case SCALE:
                if (kind == PageKind.LINUX && rowWindow) mActions.scaleLinuxWindow(place);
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
