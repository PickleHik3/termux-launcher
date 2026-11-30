package com.termux.app.tiling.desktop;

/**
 * Workspace Trackpad mode's state (ADR 0046): on or off for the Workspaces, and set aside while
 * Home is in front, a sheet is open or navigation mode is on. Set aside, the cursor hides and every
 * touch is direct while the bar's tool stays lit; the mode resumes when the reason goes. Off at
 * start: nothing of it is saved.
 */
public final class TrackpadMode {

    private boolean mOn;
    private boolean mHome;
    private boolean mSheet;
    private boolean mNavigation;

    /** The bar's tool or {@code mouse.toggle}; returns whether it is on now. */
    boolean toggle() {
        mOn = !mOn;
        return mOn;
    }

    /** Turns it off (Esc Esc); true when it was on. */
    boolean turnOff() {
        boolean was = mOn;
        mOn = false;
        return was;
    }

    void setHome(boolean home) {
        mHome = home;
    }

    /**
     * Whether a layer is up over the desktop: a registered overlay is open, or the sheets layer
     * holds a visible view (a window menu, quick reply, the Switcher: none is an overlay).
     */
    public static boolean sheetUp(boolean overlayOpen, int visibleSheetChildren) {
        return overlayOpen || visibleSheetChildren > 0;
    }

    void setSheet(boolean open) {
        mSheet = open;
    }

    void setNavigation(boolean on) {
        mNavigation = on;
    }

    /** Whether the bar's tool is lit. */
    boolean isOn() {
        return mOn;
    }

    /** Whether the cursor shows and takes the Workspace's touches now. */
    boolean isActive() {
        return mOn && !mHome && !mSheet && !mNavigation;
    }
}
