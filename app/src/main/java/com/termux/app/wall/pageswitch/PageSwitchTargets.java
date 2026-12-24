package com.termux.app.wall.pageswitch;

import androidx.annotation.NonNull;

/**
 * Turns the target of a chosen cell into one call on the host. The mapping lives here so it is
 * tested once; the activity only implements the calls.
 */
public final class PageSwitchTargets {

    /** What the host can do for a chosen cell. */
    public interface Navigator {
        void goToPage(int pageId);
    }

    private PageSwitchTargets() {
    }

    public static void carryOut(@NonNull PageBarModel.Target target, @NonNull Navigator nav) {
        if (target.action == PageBarModel.Action.GO_PAGE) nav.goToPage(target.pageId);
    }
}
