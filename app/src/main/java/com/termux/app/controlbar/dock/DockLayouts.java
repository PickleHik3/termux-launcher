package com.termux.app.controlbar.dock;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.controlbar.dock.model.DockButton;
import com.termux.app.controlbar.dock.model.DockItem;
import com.termux.app.controlbar.dock.model.DockLayout;
import com.termux.app.controlbar.dock.model.DockLayoutKind;
import com.termux.app.controlbar.dock.model.DockRow;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * The four Dock layouts and the named buttons their rows use. Immutable.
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
    @NonNull private final DockLayout mAssistant;
    @NonNull private final Map<String, DockButton> mButtons;

    /**
     * @param linuxApps its own arrangement, or null while it is linked to Terminal's
     * @param buttons the named buttons by name, in the order they are written
     */
    public DockLayouts(@NonNull DockLayout home, @NonNull DockLayout terminal,
                       @Nullable DockLayout linuxApps, @NonNull Map<String, DockButton> buttons) {
        this(home, terminal, linuxApps, shippedAssistant(buttons), buttons);
    }

    /** With the Assistant's page in {@code assistant}, not as it ships. */
    public DockLayouts(@NonNull DockLayout home, @NonNull DockLayout terminal, @Nullable DockLayout linuxApps,
                       @NonNull DockLayout assistant, @NonNull Map<String, DockButton> buttons) {
        mHome = home;
        mTerminal = terminal;
        mLinuxApps = linuxApps;
        mAssistant = assistant;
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
            case ASSISTANT: return mAssistant;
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
        return mLinuxApps != null ? this : new DockLayouts(mHome, mTerminal, mTerminal, mAssistant, mButtons);
    }

    /** These layouts with Linux apps following Terminal's again; its own arrangement is dropped. */
    @NonNull
    public DockLayouts link() {
        return mLinuxApps == null ? this : new DockLayouts(mHome, mTerminal, null, mAssistant, mButtons);
    }

    /**
     * These layouts with {@code layout} as {@code kind}'s own arrangement. Setting Linux apps' own
     * arrangement while it is linked splits it; set Terminal's to change both while linked.
     */
    @NonNull
    public DockLayouts with(@NonNull DockLayoutKind kind, @NonNull DockLayout layout) {
        switch (kind) {
            case HOME: return new DockLayouts(layout, mTerminal, mLinuxApps, mAssistant, mButtons);
            case TERMINAL: return new DockLayouts(mHome, layout, mLinuxApps, mAssistant, mButtons);
            case ASSISTANT: return new DockLayouts(mHome, mTerminal, mLinuxApps, layout, mButtons);
            default: return new DockLayouts(mHome, mTerminal, layout, mAssistant, mButtons);
        }
    }

    /** These layouts with {@code button}, which must be named, defined or redefined under its name. */
    @NonNull
    public DockLayouts withButton(@NonNull DockButton button) {
        String name = button.name();
        if (name == null) return this;
        Map<String, DockButton> buttons = new LinkedHashMap<>(mButtons);
        buttons.put(name, button);
        Map<String, DockButton> one = Collections.singletonMap(name, button);
        return new DockLayouts(refresh(mHome, one), refresh(mTerminal, one),
            mLinuxApps == null ? null : refresh(mLinuxApps, one), refresh(mAssistant, one), buttons);
    }

    /**
     * {@code layout} with every placed copy of a button named in {@code defined} replaced by that
     * definition, each staying where it is. Returns {@code layout} itself when nothing changes.
     */
    @NonNull
    static DockLayout refresh(@NonNull DockLayout layout, @NonNull Map<String, DockButton> defined) {
        List<DockRow> rows = new ArrayList<>();
        boolean changed = false;
        for (DockRow row : layout.rows()) {
            DockRow next = row;
            for (int p = 0; p < row.pages().size(); p++) {
                List<DockItem> items = new ArrayList<>();
                boolean pageChanged = false;
                for (DockItem item : row.pages().get(p)) {
                    DockButton placed = item.button();
                    DockButton current = placed == null || placed.name() == null ? null : defined.get(placed.name());
                    if (current != null && !current.equals(placed)) {
                        items.add(item.withButton(current));
                        pageChanged = true;
                    } else {
                        items.add(item);
                    }
                }
                if (pageChanged) next = next.withPage(p, items);
            }
            if (next != row) changed = true;
            rows.add(next);
        }
        return changed ? layout.withRows(rows) : layout;
    }

    /** The Assistant's Dock as it ships beside the user's {@code defined} buttons. */
    @NonNull
    static DockLayout shippedAssistant(@NonNull Map<String, DockButton> defined) {
        return beside(DockLayoutDefaults.assistant(), defined);
    }

    /**
     * {@code layout}, which none of the lines being read names, beside the {@code defined} buttons they do name: a
     * word they gave to a button of their own means that button here too, as it does in every row they wrote.
     */
    @NonNull
    static DockLayout beside(@NonNull DockLayout layout, @NonNull Map<String, DockButton> defined) {
        List<DockRow> rows = new ArrayList<>();
        for (DockRow row : refresh(layout, defined).rows()) {
            for (int p = 0; p < row.pages().size(); p++) {
                List<DockItem> items = new ArrayList<>();
                for (DockItem item : row.pages().get(p)) {
                    DockButton button = item.button();
                    DockButton own = button == null || button.name() != null ? null : defined.get(button.tap().value());
                    items.add(own == null ? item : item.withButton(own));
                }
                row = row.withPage(p, items);
            }
            rows.add(row);
        }
        return layout.withRows(rows);
    }

    @Override
    public boolean equals(Object other) {
        if (!(other instanceof DockLayouts)) return false;
        DockLayouts that = (DockLayouts) other;
        return mHome.equals(that.mHome) && mTerminal.equals(that.mTerminal)
            && Objects.equals(mLinuxApps, that.mLinuxApps) && mAssistant.equals(that.mAssistant) && mButtons.equals(that.mButtons);
    }

    @Override
    public int hashCode() {
        return Objects.hash(mHome, mTerminal, mLinuxApps, mAssistant, mButtons);
    }

    @Override
    public String toString() {
        return "DockLayouts{home=" + mHome + ", terminal=" + mTerminal + ", linuxApps="
            + (mLinuxApps == null ? "linked" : mLinuxApps) + ", assistant=" + mAssistant + ", buttons=" + mButtons.keySet() + "}";
    }
}
