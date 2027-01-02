package com.termux.app.controlbar.dock.edit;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.controlbar.dock.DockButtonNaming;
import com.termux.app.controlbar.dock.DockLayouts;
import com.termux.app.controlbar.dock.StatusItems;
import com.termux.app.controlbar.dock.model.DockBlock;
import com.termux.app.controlbar.dock.model.DockButton;
import com.termux.app.controlbar.dock.model.DockItem;
import com.termux.app.controlbar.dock.model.DockLayout;
import com.termux.app.controlbar.dock.model.DockLayoutKind;
import com.termux.app.controlbar.dock.model.DockRow;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Whether a widget may still go into a Dock, whatever room is free. The Dock shows a widget once at a
 * time, so one that stands in a row that hides while you type may stand once more in a row that shows
 * only then, and the other way round. Each layout counts its own. The editor's list greys a widget
 * or a button only when nothing here lets it in. Pure.
 */
public final class DockPlaces {

    private DockPlaces() {}

    /** Whether {@code block} may go into the layout of {@code kind} once more. */
    public static boolean open(@NonNull DockLayouts layouts, @NonNull DockLayoutKind kind, @NonNull DockBlock block) {
        DockLayout layout = layouts.of(kind);
        if (block == DockBlock.AZ) return !DockEdit.hasAzStrip(layout, 0);
        if (!DockPickerCatalogue.placed(layout, block)) return true;
        DockRow.Show free = freeState(layout, block);
        if (free == null) return false;
        for (DockRow row : layout.rows()) if (row.show() == free && layout.standsOnBoard(row)) return true;
        return DockEdit.addRowBefore(layouts, kind, 0, free, 1, 0).isOk();
    }

    /** Whether {@code button} may go into the layout of {@code kind}: as often as wanted, unless it stands on the top row. */
    public static boolean open(@NonNull DockLayouts layouts, @NonNull DockLayoutKind kind, @NonNull DockButton button) {
        return !buttonsOnTop(layouts.of(kind)).contains(asPlaced(layouts, button));
    }

    /** {@code button} as the layouts hold it once placed: under the name of the definition that does the same. */
    @NonNull
    public static DockButton asPlaced(@NonNull DockLayouts layouts, @NonNull DockButton button) {
        return DockButtonNaming.named(layouts, button).button;
    }

    @NonNull
    public static List<DockButton> buttonsOnTop(@NonNull DockLayout layout) {
        List<DockButton> out = new ArrayList<>();
        int top = StatusItems.topIndex(layout);
        if (top < 0) return out;
        for (DockItem item : layout.rows().get(top).itemsOf(0)) if (item.button() != null) out.add(item.button());
        return out;
    }

    /**
     * When a row made for {@code block} (null: a button) may show, best first: always, else in the
     * keyboard state {@code typing}. For a widget that stands already, the one state it is missing from.
     */
    @NonNull
    public static List<DockRow.Show> rowShows(@NonNull DockLayout layout, @Nullable DockBlock block, boolean typing) {
        if (block != null && DockPickerCatalogue.placed(layout, block)) {
            DockRow.Show free = block == DockBlock.AZ ? null : freeState(layout, block);
            return free == null ? Collections.<DockRow.Show>emptyList() : Collections.singletonList(free);
        }
        List<DockRow.Show> shows = new ArrayList<>(2);
        shows.add(DockRow.Show.ALWAYS);
        shows.add(typing ? DockRow.Show.TYPING : DockRow.Show.KEYBOARD_DOWN);
        return shows;
    }

    /** The rows a placed {@code block} is in none of: those of one keyboard state; null when it shows in both. */
    @Nullable
    private static DockRow.Show freeState(@NonNull DockLayout layout, @NonNull DockBlock block) {
        boolean down = false;
        boolean typing = false;
        for (DockRow row : layout.rows()) {
            if (!DockPickerCatalogue.placed(row, block)) continue;
            down |= row.isTop() || row.shows(false);
            typing |= row.isTop() || row.shows(true);
        }
        // A Dock that stands still shows no typing row, so nothing can be put in one.
        if (!typing) return layout.steady() ? null : DockRow.Show.TYPING;
        return down ? null : DockRow.Show.KEYBOARD_DOWN;
    }
}
