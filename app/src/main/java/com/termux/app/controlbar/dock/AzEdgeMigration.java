package com.termux.app.controlbar.dock;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Where the A-Z strip stands, as the Dock layout says it, and the one-time step that read
 * {@code home.az_edge} into it (spec az-engine-2026-12-10). Pure: a layout and a stored edge in,
 * the layout out.
 *
 * <p>The strip is a row of one A-Z item. Its row is shown in the Dock ({@code bottom}), or stands
 * on Home's {@code left} or {@code right} edge ({@link DockRow.Show#LEFT}, {@link DockRow.Show#RIGHT});
 * a layout without the row has {@code off}.
 */
public final class AzEdgeMigration {

    public static final String OFF = "off";
    public static final String LEFT = "left";
    public static final String RIGHT = "right";
    public static final String BOTTOM = "bottom";

    private AzEdgeMigration() {}

    /** Where {@code layout}'s strip stands: {@link #LEFT}, {@link #RIGHT}, {@link #BOTTOM} or {@link #OFF}. */
    @NonNull
    public static String placeOf(@NonNull DockLayout layout) {
        for (DockRow row : layout.rows()) {
            if (!row.isAzStrip()) continue;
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
        for (int i = rows.size() - 1; i >= 0; i--) if (rows.get(i).isAzStrip()) rows.remove(i);
        DockRow.Show show = LEFT.equals(edge) ? DockRow.Show.LEFT
            : RIGHT.equals(edge) ? DockRow.Show.RIGHT
            : BOTTOM.equals(edge) ? DockRow.Show.ALWAYS : null;
        if (show != null) {
            int end = 0;
            for (int i = 0; i < rows.size(); i++) if (!rows.get(i).isTop()) end = i + 1;
            rows.add(end, DockRow.of(show, true,
                Collections.singletonList(DockItem.block(DockBlock.AZ, 0, home.cells()))));
        }
        return home.withRows(rows);
    }
}
