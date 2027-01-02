package com.termux.app.controlbar.dock;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.controlbar.dock.model.DockBlock;
import com.termux.app.controlbar.dock.model.DockGroup;
import com.termux.app.controlbar.dock.model.DockItem;
import com.termux.app.controlbar.dock.model.DockLayout;
import com.termux.app.controlbar.dock.model.DockRow;
import com.termux.app.controlbar.dock.model.DockTrim;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Where the A-Z strip stands, as the Dock layout says it, and the one-time step that read
 * {@code home.az_edge} into it. Pure: a layout and a stored edge in,
 * the layout out.
 *
 * <p>The A-Z item stands in a Dock row ({@code bottom}: any row, among other items or alone), or its
 * row, holding only it, stands on Home's {@code left} or {@code right} edge ({@link DockRow.Show#LEFT},
 * {@link DockRow.Show#RIGHT}); a layout without the item has {@code off}.
 */
public final class AzEdgeMigration {

    public static final String OFF = "off";
    public static final String LEFT = "left";
    public static final String RIGHT = "right";
    public static final String BOTTOM = "bottom";

    private AzEdgeMigration() {}

    /** The value a chip writes: one of the four; anything else is {@link #OFF}. */
    @NonNull
    public static String valueOf(@Nullable String chip) {
        return LEFT.equals(chip) || RIGHT.equals(chip) || BOTTOM.equals(chip) ? chip : OFF;
    }

    /** Where {@code layout}'s strip stands: {@link #LEFT}, {@link #RIGHT}, {@link #BOTTOM} or {@link #OFF}. */
    @NonNull
    public static String placeOf(@NonNull DockLayout layout) {
        for (DockRow row : layout.rows()) {
            if (!row.holds(DockBlock.AZ)) continue;
            if (row.show() == DockRow.Show.LEFT) return LEFT;
            if (row.show() == DockRow.Show.RIGHT) return RIGHT;
            return BOTTOM;
        }
        return OFF;
    }

    /**
     * The one-time step: the stored edge {@code edge} read into {@code home}. A layout that
     * carries the strip already keeps it where it stands (existing installs keep what they see);
     * one without it gets the strip where the setting put it. Off, and a value this version does not
     * know, change nothing.
     */
    @NonNull
    public static DockLayout migrate(@NonNull DockLayout home, @Nullable String edge) {
        if (!OFF.equals(edge) && !LEFT.equals(edge) && !RIGHT.equals(edge) && !BOTTOM.equals(edge)) return home;
        if (OFF.equals(edge) || !OFF.equals(placeOf(home))) return home;
        return place(home, edge);
    }

    /**
     * {@code home} with its strip standing at {@code edge}: the strip's row taken away and, unless
     * {@code edge} is {@link #OFF}, put back there. The Home card's A-Z letters choice.
     */
    @NonNull
    public static DockLayout place(@NonNull DockLayout home, @Nullable String edge) {
        // Already there: the row keeps the place the user gave it in the editor.
        if (placeOf(home).equals(edge)) return home;
        List<DockRow> rows = new ArrayList<>(home.rows());
        for (int i = rows.size() - 1; i >= 0; i--) {
            if (rows.get(i).holdsOnlyAz()) rows.remove(i);
            else if (rows.get(i).holds(DockBlock.AZ)) {
                DockRow left = withoutAzItem(rows.get(i));
                if (left.isEmpty() && !left.hasTrim()) rows.remove(i);
                else rows.set(i, left);
            }
        }
        DockRow.Show show = LEFT.equals(edge) ? DockRow.Show.LEFT
            : RIGHT.equals(edge) ? DockRow.Show.RIGHT
            : BOTTOM.equals(edge) ? DockRow.Show.ALWAYS : null;
        if (show != null) {
            int end = 0;
            for (int i = 0; i < rows.size(); i++) if (!rows.get(i).isTop()) end = i + 1;
            rows.add(end, DockRow.of(show, true,
                Collections.singletonList(DockItem.block(DockBlock.AZ, 0, DockLayout.UNITS))));
        }
        return home.withRows(rows);
    }

    /** {@code row} without its A-Z item and without any group that touched it. */
    @NonNull
    private static DockRow withoutAzItem(@NonNull DockRow row) {
        DockRow out = row;
        for (int page = 0; page < row.pages().size(); page++) {
            List<DockItem> kept = new ArrayList<>();
            DockItem gone = null;
            for (DockItem item : row.itemsOf(page)) {
                if (item.block() == DockBlock.AZ) gone = item;
                else kept.add(item);
            }
            if (gone == null) continue;
            out = out.withPage(page, kept);
            DockTrim trim = out.trim(page);
            List<DockGroup> groups = new ArrayList<>();
            for (DockGroup group : trim.groups()) if (!group.touches(gone)) groups.add(group);
            if (groups.size() != trim.groups().size()) out = out.withTrim(page, trim.withGroups(groups));
        }
        return out;
    }
}
