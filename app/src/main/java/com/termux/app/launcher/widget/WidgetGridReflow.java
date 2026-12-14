package com.termux.app.launcher.widget;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The rule for a wall whose grid changed: where each item lands on the new columns and rows. Pure,
 * so the Home card's Columns and Rows steppers, Settings and the keyboard's rows all lay out the
 * same way, and so it is tested without a device.
 *
 * <p>Items are taken in order. Each one, in turn:
 * <ol>
 *   <li>keeps its cell when it still fits as it is;</li>
 *   <li>otherwise moves inward: the span is cut to the grid (never below one cell) and the cell
 *   pushed in to the nearest edge, kept if that spot is free;</li>
 *   <li>otherwise takes the first free spot on its own page, at that cut span;</li>
 *   <li>otherwise a new page after the last, where it always fits.</li>
 * </ol>
 * No item is dropped: the one failure is a grid with no cell at all, which is refused (null).
 */
public final class WidgetGridReflow {

    private WidgetGridReflow() {}

    /**
     * Lays {@code source} out on {@code next}. {@code pages} carries the page count in and out
     * (a page added at the end raises it). Returns null only when an item cannot be placed even
     * on an empty page.
     */
    @Nullable
    public static LinkedHashMap<Integer, LauncherWidgetRecord> reflow(
            @NonNull Map<Integer, LauncherWidgetRecord> source,
            @NonNull WidgetGridDefinition next, @NonNull int[] pages) {
        LinkedHashMap<Integer, LauncherWidgetRecord> relaid = new LinkedHashMap<>();
        for (LauncherWidgetRecord record : source.values()) {
            WidgetCellRect cell = record.cell;
            int columnSpan = Math.min(cell.columnSpan(), next.columns);
            int rowSpan = Math.min(cell.rowSpan(), next.rows);
            int left = Math.max(0, Math.min(cell.left, next.columns - columnSpan));
            int top = Math.max(0, Math.min(cell.top, next.rows - rowSpan));
            WidgetCellRect kept = new WidgetCellRect(left, top, left + columnSpan, top + rowSpan);
            int page = record.page;
            if (WidgetGridPlacementPolicy.canPlace(next, onPage(relaid, page), kept,
                WidgetGridPlacementPolicy.IGNORE_NONE)) {
                relaid.put(record.appWidgetId, record.withCell(kept));
                continue;
            }
            WidgetGridPlacementPolicy.Result placement;
            placement = WidgetGridPlacementPolicy.findPlacement(next, onPage(relaid, page),
                columnSpan, rowSpan);
            if (placement.outcome != WidgetGridPlacementPolicy.Outcome.PLACED) {
                page = pages[0]++;
                placement = WidgetGridPlacementPolicy.findPlacement(next,
                    Collections.emptyList(), columnSpan, rowSpan);
            }
            if (placement.rect == null) return null;
            relaid.put(record.appWidgetId, record.withPage(page).withCell(placement.rect));
        }
        return relaid;
    }

    private static List<LauncherWidgetRecord> onPage(
            @NonNull Map<Integer, LauncherWidgetRecord> values, int page) {
        ArrayList<LauncherWidgetRecord> out = new ArrayList<>();
        for (LauncherWidgetRecord record : values.values()) if (record.page == page) out.add(record);
        return out;
    }
}
