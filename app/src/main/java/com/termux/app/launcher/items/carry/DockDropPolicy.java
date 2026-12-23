package com.termux.app.launcher.items.carry;

import androidx.annotation.NonNull;

import com.termux.app.launcher.drawer.DrawerHandOverPolicy;
import com.termux.app.launcher.widget.WidgetPaneController;

/**
 * An app icon carried onto the dock's pinned row from somewhere else (a Home icon lifted off its
 * page) or lifted out of the row itself: where it lands in the pin list, what a page that was
 * already full gives up to the next one, what a rest at either end of the row does, and what a
 * release over an icon makes. Launcher3's hotseat, on a dock that pages and has no limit: the
 * icon takes the slot under the finger on the page in view, and the last icon of a full page
 * moves on to the start of the next page (and so on down the pages, since the pins are one list).
 * Pure, so all of it is testable without a view.
 */
public final class DockDropPolicy {

    /**
     * How long a carried icon rests in the band at either end of the row before the row turns a
     * page, and again before each turn after it: twice Home's edge hold, since the row's ends sit
     * where an icon is put at the end of a page, so a turn has to be meant.
     */
    public static final long EDGE_HOLD_MS = 2L * WidgetPaneController.EDGE_FLIP_DELAY_MS;
    /** That band's width, measured in from each end of the row: Home's edge band. */
    public static final int EDGE_BAND_DP = WidgetPaneController.EDGE_BAND_DP;

    /**
     * The middle share of an icon's slot, as a fraction of its width, where a rest can arm a
     * folder (or joining the folder there) rather than going beside it.
     */
    static final float FOLDER_BAND_START = 0.28f;
    static final float FOLDER_BAND_END = 0.72f;

    private DockDropPolicy() {}

    /**
     * Whether a finger at {@code dropXRatio} across an icon's slot is on the icon itself, where a
     * rest can arm a folder, rather than beside it.
     */
    public static boolean onIcon(float dropXRatio) {
        return dropXRatio >= FOLDER_BAND_START && dropXRatio <= FOLDER_BAND_END;
    }

    /**
     * Where in the pin list an icon released while page {@code page} is in view goes: {@code wanted}
     * (the slot under the finger, or the one after it), kept on that page. A full page cannot grow,
     * so a release past its last icon takes the last slot and that icon moves on; a page with room
     * (only ever the last) takes it at the end.
     *
     * @param perPage how many pins one page holds
     * @param count   how many pins there are before the insert
     */
    public static int insertIndex(int page, int perPage, int count, int wanted) {
        int size = Math.max(1, perPage);
        int total = Math.max(0, count);
        int first = Math.max(0, page) * size;
        if (first >= total) return total;
        int last = Math.min(total, first + size - 1);
        return Math.max(first, Math.min(last, wanted));
    }

    /**
     * The pin, by its index once the insert is made, that the insert at {@code insertIndex} pushed
     * from the end of its page onto the start of the next: the page held {@code perPage} pins
     * already. -1 when the page had room and nothing moved on.
     */
    public static int pushedToNextPage(int insertIndex, int perPage, int countBefore) {
        int size = Math.max(1, perPage);
        int page = Math.max(0, insertIndex) / size;
        int nextStart = (page + 1) * size;
        return countBefore >= nextStart ? nextStart : -1;
    }

    /** The page an icon inserted at {@code insertIndex} is on. */
    public static int pageOf(int insertIndex, int perPage) {
        return Math.max(0, insertIndex) / Math.max(1, perPage);
    }

    /**
     * Which way a rest at {@code x} along a row {@code width} wide turns its page: -1 to the page
     * before in the leading band, +1 to the page after in the trailing band, 0 elsewhere, at either
     * end of the run (a carried icon does not wrap round), or on a row too narrow for two bands.
     */
    public static int edgeDirection(float x, float width, float bandPx, int page, int pageCount) {
        if (width <= 2f * bandPx || pageCount <= 1) return 0;
        if (x <= bandPx) return page > 0 ? -1 : 0;
        if (x >= width - bandPx) return page < pageCount - 1 ? 1 : 0;
        return 0;
    }

    /**
     * Whether an icon lifted out of the row, now at ({@code x}, {@code y}) on screen, has left the
     * row ({@code left}, {@code top}, {@code right}, {@code bottom}) far enough to be Home's: as an
     * icon leaves the drawer, a finger {@link DrawerHandOverPolicy#CROSS_DP} above or below it. A
     * finger that only wanders off the row while reordering it does not turn the wall to Home,
     * and neither does one beside the row: the row stops short of the screen's edge, and an icon
     * carried to that edge is being put at the row's end, not taken off it.
     */
    public static boolean handsOverToHome(float x, float y, float left, float top, float right,
                                          float bottom, float density) {
        float outside = Math.max(top - y, y - bottom);
        return outside >= DrawerHandOverPolicy.CROSS_DP * density;
    }

    /**
     * Whether an icon carried at screen height {@code y} is still over the row
     * ({@code top}..{@code bottom}) for a drop: anywhere it has not left far enough to be Home's
     * ({@link #handsOverToHome}), so the band either side of the row reorders rather than sending
     * the icon back. The row itself may move under the finger as the lift plays.
     */
    public static boolean carriedOverRow(float y, float top, float bottom, float density) {
        return !handsOverToHome(0f, y, 0f, top, 0f, bottom, density);
    }

    /**
     * Where an unpinned icon goes back to on Undo: the index it had, or the end of the row when
     * the row has since got shorter than that.
     */
    public static int restoreIndex(int index, int count) {
        return Math.max(0, Math.min(Math.max(0, count), index));
    }
}
