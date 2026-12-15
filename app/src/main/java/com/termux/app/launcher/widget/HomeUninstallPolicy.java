package com.termux.app.launcher.widget;

/**
 * Whether an app's icon on Home goes when its package leaves, or stays greyed because the app is
 * expected back. Only an uninstall that nothing follows removes the icon: an update, an app on
 * unmounted storage, a disabled or suspended app, a paused profile and an archived app all keep
 * theirs.
 */
public final class HomeUninstallPolicy {

    public enum Event {
        /** The package was removed (a broadcast or the launcher-apps callback). */
        REMOVED,
        /** The package changed: enabled, disabled, updated. */
        CHANGED,
        /** The package became unavailable: suspended, unmounted storage, paused profile. */
        UNAVAILABLE,
        /** The launcher started and found the package behind a Home item. */
        STARTUP
    }

    public enum Decision { REMOVE, KEEP }

    private HomeUninstallPolicy() {}

    /**
     * {@code replacing}: an install follows the removal. {@code dataRemoved}: the uninstall took
     * the app's data too (a keep-data removal is how archiving works). {@code archived},
     * {@code installed} and {@code onUnmountedStorage} are what the package manager says now.
     */
    public static Decision decide(Event event, boolean replacing, boolean dataRemoved,
                                  boolean archived, boolean installed,
                                  boolean onUnmountedStorage) {
        if (archived || installed || onUnmountedStorage) return Decision.KEEP;
        switch (event) {
            case REMOVED: return !replacing && dataRemoved ? Decision.REMOVE : Decision.KEEP;
            case STARTUP: return Decision.REMOVE;
            case CHANGED:
            case UNAVAILABLE:
            default: return Decision.KEEP;
        }
    }
}
