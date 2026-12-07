package com.termux.app.controlbar.dock.editor;

import androidx.annotation.NonNull;

import com.termux.app.controlbar.DockPages;
import com.termux.app.controlbar.dock.DockCells;
import com.termux.app.controlbar.dock.DockItem;
import com.termux.app.controlbar.dock.DockLayout;
import com.termux.app.controlbar.dock.DockRow;

import java.util.List;

/**
 * Arrange's meter line under the board: how many cells of the Dock in front are free. Counted from
 * the layout's own occupancy ({@link DockCells}), on the rows that show now (keyboard down, or
 * typing while the Keyboard preview is on) at the page in front; the A–Z strip has no cells.
 */
public final class DockBoardMeter {

    private DockBoardMeter() {}

    /**
     * Row {@code row}'s number on Arrange's board (left, top, right, bottom into {@code out}): its own
     * gutter left of the row's cells, ending where the leftmost cell begins so it never reaches into
     * cell 0, {@code targetPx} wide where the room from {@code leftLimit} allows, and at least
     * {@code targetPx} tall about the row's middle. The number is drawn centred in it; a tap in it
     * selects the row.
     */
    public static void numberBox(@NonNull DockEditorStage.Row row, float leftLimit, float targetPx,
                                 @NonNull float[] out) {
        float right = row.bounds.left;
        for (int i = 0; i < row.cells.size(); i++) right = Math.min(right, row.cells.get(i).left);
        float left = Math.min(right, Math.max(leftLimit, right - targetPx));
        float middle = (row.bounds.top + row.bounds.bottom) / 2f;
        float half = Math.max(row.bounds.bottom - row.bounds.top, targetPx) / 2f;
        out[0] = left;
        out[1] = middle - half;
        out[2] = right;
        out[3] = middle + half;
    }

    /**
     * The row whose number box ({@link #numberBox}) holds ({@code x}, {@code y}), the one whose
     * middle is nearest where two tall boxes meet; -1 for none.
     */
    public static int numberAt(@NonNull DockEditorStage.Geometry geometry, float leftLimit, float targetPx,
                               float x, float y, @NonNull float[] scratch) {
        int found = -1;
        float nearest = Float.MAX_VALUE;
        for (DockEditorStage.Row row : geometry.rows) {
            numberBox(row, leftLimit, targetPx, scratch);
            if (x < scratch[0] || x >= scratch[2] || y < scratch[1] || y >= scratch[3]) continue;
            float off = Math.abs(y - (scratch[1] + scratch[3]) / 2f);
            if (off < nearest) {
                nearest = off;
                found = row.index;
            }
        }
        return found;
    }

    /** The free cells of {@code layout}'s rows shown {@code typing} or not, at page {@code page}. */
    public static int freeCells(@NonNull DockLayout layout, boolean typing, int page) {
        int free = 0;
        int cells = layout.cells();
        for (DockRow row : layout.rowsShown(typing)) {
            if (row.isAzStrip()) continue;
            List<DockItem> items = row.itemsOf(DockPages.rowPage(row, page));
            int lines = Math.max(1, row.lines());
            for (int line = 0; line < lines; line++) {
                for (int cell = 0; cell < cells; cell++) {
                    if (DockCells.isFree(items, line, cell)) free++;
                }
            }
        }
        return free;
    }
}
