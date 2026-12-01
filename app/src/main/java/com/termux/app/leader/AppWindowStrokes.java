package com.termux.app.leader;

import android.view.KeyEvent;

import androidx.annotation.NonNull;

import com.termux.app.terminal.TerminalActionDispatcher;
import com.termux.app.terminal.TerminalKeyBindingResolver;

/**
 * Whether a stroke belongs to the launcher while an app window (the X11 Display or a Linux
 * window) has the keys, rather than to the app. The app keeps its whole keyboard but for two
 * kinds of stroke:
 *
 * <ul>
 *   <li>a stroke typed under the leader (the Terl key, Ctrl+Alt on a hardware keyboard, or a
 *       Custom leader), or the next key of a sequence the leader started, which the binding table
 *       then takes only when it is bound (ADR 0042);
 *   <li>a stroke the user bound in their own bindings file, whatever its shape: they asked for it.
 * </ul>
 *
 * Any other default binding and every unbound stroke go to the app. The hardware key path (the
 * activity's leader gate, and the Display view's own key path when it reads keys before the
 * activity) and the launcher keyboard's chords over an app window all ask here.
 */
public final class AppWindowStrokes {

    private AppWindowStrokes() {}

    /**
     * @param leaderStroke the stroke is typed under the leader, or continues a pending sequence
     * @param overAppWindow an app window (the Display or a Linux window) has the keys
     * @param userBound the user's bindings file binds the stroke (a binding or a sequence's first
     *     stroke) and it holds now
     * @return whether the stroke is offered to the binding table before the app sees it
     */
    public static boolean offeredToLauncher(boolean leaderStroke, boolean overAppWindow,
                                            boolean userBound) {
        if (leaderStroke) return true;
        return overAppWindow && userBound;
    }

    /**
     * A chord from the launcher's keyboard while an app window has the keys: whether it goes to
     * the binding table first. Only with the Terl desktop on; off it the app keeps every chord,
     * as it always has.
     */
    public static boolean launcherKeyboardChordOffered(@NonNull KeyEvent chord) {
        if (!TerminalKeyBindingResolver.terlTableInForce()) return false;
        TerminalKeyBindingResolver resolver = TerminalKeyBindingResolver.getInstance();
        return offeredToLauncher(resolver.isLeaderStroke(chord), true,
            resolver.userBinds(chord, TerminalActionDispatcher.getInstance().actionContext()));
    }
}
