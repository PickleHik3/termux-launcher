package com.termux.shared.termux.settings.registry;

/**
 * What a {@link SettingDeclaration} asks the {@link SettingsApplier} to refresh after a save. Each
 * names one of today's mechanisms; the app's {@link SettingsApplier.Host} carries it out.
 */
public enum SettingRefresh {
    /** The launcher's styling reload, in place: the Settings rows' debounced styling sync. */
    RESTYLE,
    /** The app's night mode, then the styling reload with a recreate: the Theme row's refresh. */
    THEME,
    /** Every pane re-stamped at the font sizes now saved (terminal, Compact, scratchpad). */
    FONT_SIZE,
    /**
     * termux.properties read again and every terminal's cursor reset to it: its shape and its
     * blink, which the styling reload alone leaves as they were.
     */
    CURSOR,
    /**
     * A listener on the store refreshes this key, so the applier adds nothing: a part of {@code ScreenRefresh}, or one
     * of its own. {@code EverySettingReachesTheScreenTest} writes each and fails for one that nobody follows.
     */
    LISTENER,
    /** Nothing on the launcher's screen shows it: it is read when it is next used, or by nothing any more. */
    NONE;

    /** Whether the {@link SettingsApplier} has something to carry out after a save. */
    public boolean isCarriedOut() {
        return this != LISTENER && this != NONE;
    }
}
