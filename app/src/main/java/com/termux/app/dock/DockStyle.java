package com.termux.app.dock;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.Arrays;
import java.util.Collections;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;

/**
 * The Dock's one design, the Glass tray: one glass slab under the pinned icons (ADR 0057). The
 * dock draws no other, and nothing offers a choice.
 *
 * <p>The type survives for the ids a layout document may still hold under {@code dock_design}.
 * {@link #storageValue} is that stored contract and is never renamed. Anything the store cannot
 * read, an absent key and the ids of designs that no longer exist included, is
 * {@link #GLASS_TRAY}. {@link #TASKBAR} and {@link #PROMPT_LINE} stay only so the store's
 * migration can turn them into the tray with a Drawer tile or a Search field.
 */
public enum DockStyle {
    /** The slab under the icons. The only design. */
    GLASS_TRAY("glass_tray"),
    /**
     * Once the tray with a tile that opens the drawer among the apps; the tile is the <b>Drawer
     * tile</b> toggle now, beside the tray (#97). Kept only so a stored id still parses: the
     * store's migration turns it into {@link #GLASS_TRAY} with the tile on at its place.
     */
    TASKBAR("taskbar"),
    /**
     * Once the apps above the command palette's field; the field is the <b>Search field</b>
     * toggle now, beside the tray (#96). Kept only so a stored id still parses: the store's
     * migration turns it into {@link #GLASS_TRAY} with the field on.
     */
    PROMPT_LINE("prompt_line");

    /**
     * What a new install's layouts hold: written once, by the layout store's first run on an
     * install that has none of the launcher's earlier state.
     */
    @NonNull
    public static final DockStyle NEW_INSTALL_DEFAULT = GLASS_TRAY;

    /** The styles the dock draws: the tray alone. */
    @NonNull
    public static final Set<DockStyle> BUILT = Collections.unmodifiableSet(EnumSet.of(GLASS_TRAY));

    /** The designs on offer: the tray alone. */
    @NonNull
    public static final List<DockStyle> CHOICES = Collections.unmodifiableList(Arrays.asList(
        GLASS_TRAY));

    @NonNull private final String mId;

    DockStyle(@NonNull String id) {
        mId = id;
    }

    /** The id the preference holds. Stable: never renamed. */
    @NonNull
    public String storageValue() {
        return mId;
    }

    /** The style a stored id names, or {@link #GLASS_TRAY} for an absent or unknown one. */
    @NonNull
    public static DockStyle parse(@Nullable String value) {
        if (value != null) {
            for (DockStyle style : values()) {
                if (style.mId.equals(value)) return style;
            }
        }
        return GLASS_TRAY;
    }

    /** What the dock draws for a stored choice: the choice where it is drawn, the glass tray otherwise. */
    @NonNull
    public static DockStyle effectiveStyle(@Nullable DockStyle stored, @NonNull Set<DockStyle> built) {
        return stored != null && built.contains(stored) ? stored : GLASS_TRAY;
    }

    /** {@link #effectiveStyle(DockStyle, Set)} against what is built today. */
    @NonNull
    public static DockStyle effectiveStyle(@Nullable DockStyle stored) {
        return effectiveStyle(stored, BUILT);
    }
}
