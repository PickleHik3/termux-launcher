package com.termux.app.controlbar.dock;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;

/**
 * The three Dock layouts and the named buttons their rows use. Immutable.
 *
 * <p>Linux apps may be <em>linked</em>: it has no arrangement of its own and
 * {@link #of(DockLayoutKind)} answers Terminal's. {@link #split()} gives it a copy of Terminal's to
 * change, {@link #link()} drops its own.
 *
 * <p>{@link #buttons()} holds every definition of {@code bar.button.<name>}, the placed ones and
 * spare ones alike; a named button in a row must equal the definition of its name
 * ({@link DockLimits.Reason#NAME_MISMATCH}), which {@link #withButton} keeps in step.
 */
public final class DockLayouts {

    @NonNull private final DockLayout mHome;
    @NonNull private final DockLayout mTerminal;
    @Nullable private final DockLayout mLinuxApps;
    @NonNull private final Map<String, DockButton> mButtons;

    /**
     * @param linuxApps its own arrangement, or null while it is linked to Terminal's
     * @param buttons the named buttons by name, in the order they are written
     */
    public DockLayouts(@NonNull DockLayout home, @NonNull DockLayout terminal,
                       @Nullable DockLayout linuxApps, @NonNull Map<String, DockButton> buttons) {
        mHome = home;
        mTerminal = terminal;
        mLinuxApps = linuxApps;
        mButtons = Collections.unmodifiableMap(new LinkedHashMap<>(buttons));
    }

    /** Linked Linux apps and no named buttons. */
    @NonNull
    public static DockLayouts linked(@NonNull DockLayout home, @NonNull DockLayout terminal) {
        return new DockLayouts(home, terminal, null, Collections.<String, DockButton>emptyMap());
    }

    /** The arrangement the Dock draws for {@code kind}: Terminal's for a linked Linux apps. */
    @NonNull
    public DockLayout of(@NonNull DockLayoutKind kind) {
        switch (kind) {
            case HOME: return mHome;
            case TERMINAL: return mTerminal;
            default: return mLinuxApps != null ? mLinuxApps : mTerminal;
        }
    }

    /** Whether Linux apps follows Terminal's arrangement. */
    public boolean isLinked() {
        return mLinuxApps == null;
    }

    /** Linux apps' own arrangement, or null while it is linked. */
    @Nullable
    public DockLayout ownLinuxApps() {
        return mLinuxApps;
    }

    /** The named buttons by name, in written order. */
    @NonNull
    public Map<String, DockButton> buttons() {
        return mButtons;
    }

    /** These layouts with Linux apps starting from a copy of Terminal's; unchanged when split. */
    @NonNull
    public DockLayouts split() {
        return mLinuxApps != null ? this : new DockLayouts(mHome, mTerminal, mTerminal, mButtons);
    }

    /** These layouts with Linux apps following Terminal's again; its own arrangement is dropped. */
    @NonNull
    public DockLayouts link() {
        return mLinuxApps == null ? this : new DockLayouts(mHome, mTerminal, null, mButtons);
    }

    /**
     * These layouts with {@code layout} as {@code kind}'s own arrangement. Setting Linux apps' own
     * arrangement while it is linked splits it; set Terminal's to change both while linked.
     */
    @NonNull
    public DockLayouts with(@NonNull DockLayoutKind kind, @NonNull DockLayout layout) {
        switch (kind) {
            case HOME: return new DockLayouts(layout, mTerminal, mLinuxApps, mButtons);
            case TERMINAL: return new DockLayouts(mHome, layout, mLinuxApps, mButtons);
            default: return new DockLayouts(mHome, mTerminal, layout, mButtons);
        }
    }

    /** These layouts with {@code button}, which must be named, defined or redefined under its name. */
    @NonNull
    public DockLayouts withButton(@NonNull DockButton button) {
        String name = button.name();
        if (name == null) return this;
        Map<String, DockButton> buttons = new LinkedHashMap<>(mButtons);
        buttons.put(name, button);
        return new DockLayouts(mHome, mTerminal, mLinuxApps, buttons);
    }

    @Override
    public boolean equals(Object other) {
        if (!(other instanceof DockLayouts)) return false;
        DockLayouts that = (DockLayouts) other;
        return mHome.equals(that.mHome) && mTerminal.equals(that.mTerminal)
            && Objects.equals(mLinuxApps, that.mLinuxApps) && mButtons.equals(that.mButtons);
    }

    @Override
    public int hashCode() {
        return Objects.hash(mHome, mTerminal, mLinuxApps, mButtons);
    }

    @Override
    public String toString() {
        return "DockLayouts{home=" + mHome + ", terminal=" + mTerminal + ", linuxApps="
            + (mLinuxApps == null ? "linked" : mLinuxApps) + ", buttons=" + mButtons.keySet() + "}";
    }
}
