package com.termux.app.controlbar;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.launcherctl.LauncherToolRegistry;

import java.util.Objects;

/**
 * The modes a Dock button turns on and off, as the desktop has them now, and the place in front they
 * belong to. Read after the desktop changed, whoever changed it (a button, a shortcut, a menu), so a
 * button shows what is so and never what was asked for.
 */
final class DockModes {

    /** A button that turns a mode on and off, and the action it is placed as. */
    enum Mode {
        FIT_PANES("pane.fit"),
        AUTO_TILE("workspace.auto_tile"),
        NAVIGATION("navigation"),
        TRACKPAD("mouse_mode");

        @NonNull final String action;

        Mode(@NonNull String action) {
            this.action = action;
        }

        /** The mode {@code act} turns on and off, or null; {@code mouse.toggle} is Trackpad's action. */
        @Nullable
        static Mode of(@NonNull com.termux.app.controlbar.dock.DockAct act) {
            if (act.kind() != com.termux.app.controlbar.dock.DockAct.Kind.ACTION) return null;
            String id = com.termux.shared.termux.tools.ToolAliases.canonical(act.value());
            if (LauncherToolRegistry.TOOL_MOUSE_TOGGLE.equals(id)) return TRACKPAD;
            for (Mode mode : values()) if (mode.action.equals(id)) return mode;
            return null;
        }
    }

    /** Nothing read yet. */
    static final DockModes NONE = new DockModes(-1L, null, null, false, false);

    /** Who the Workspace in front is, across renumbering; 0 on Home. */
    final long place;
    @Nullable private final Boolean mFit;
    @Nullable private final Boolean mAuto;
    private final boolean mNavigation;
    private final boolean mTrackpad;

    /** {@code fit} and {@code auto} are the Workspace's own; null on Home, which has neither. */
    DockModes(long place, @Nullable Boolean fit, @Nullable Boolean auto, boolean navigation, boolean trackpad) {
        this.place = place;
        mFit = fit;
        mAuto = auto;
        mNavigation = navigation;
        mTrackpad = trackpad;
    }

    /** Whether {@code mode} is on; null where the place in front has no such mode. */
    @Nullable
    Boolean on(@NonNull Mode mode) {
        switch (mode) {
            case FIT_PANES: return mFit;
            case AUTO_TILE: return mAuto;
            case NAVIGATION: return mNavigation;
            default: return mTrackpad;
        }
    }

    /**
     * The mode that was turned on or off between {@code before} and this, or null: another place in
     * front has modes of its own, which nobody just changed.
     */
    @Nullable
    Mode changedFrom(@NonNull DockModes before) {
        if (before.place != place) return null;
        for (Mode mode : Mode.values()) if (!Objects.equals(before.on(mode), on(mode))) return mode;
        return null;
    }

    @Override
    public boolean equals(@Nullable Object other) {
        if (!(other instanceof DockModes)) return false;
        DockModes that = (DockModes) other;
        return place == that.place && Objects.equals(mFit, that.mFit) && Objects.equals(mAuto, that.mAuto)
            && mNavigation == that.mNavigation && mTrackpad == that.mTrackpad;
    }

    @Override
    public int hashCode() {
        return Objects.hash(place, mFit, mAuto, mNavigation, mTrackpad);
    }
}
