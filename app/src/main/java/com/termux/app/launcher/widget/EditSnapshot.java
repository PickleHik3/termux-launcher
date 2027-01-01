package com.termux.app.launcher.widget;

import androidx.annotation.NonNull;

import com.termux.app.launcher.widget.builtin.BuiltinWidgetRows;
import com.termux.app.launcher.widget.builtin.WidgetOwnGlass;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.IntUnaryOperator;

/**
 * The layout at one moment of the edit session: where it began (Revert puts it back), and
 * before each change since (Undo puts back the last).
 */
final class EditSnapshot {
    @NonNull final List<LauncherWidgetRecord> records;
    /** Its pages by wall id: one can be moved, taken away or put back under a new one since. */
    @NonNull final List<Integer> pageIds;
    /** Which of those pages were the user's own empty ones, so the cross puts them back too. */
    @NonNull final Set<Integer> freshPages;
    /** What a Revert put away: going back to it brings back what the visit had added. */
    boolean beforeRevert;
    EditSnapshot(@NonNull List<LauncherWidgetRecord> records, @NonNull List<Integer> pageIds,
                 @NonNull Set<Integer> freshPages) {
        this.records = records;
        this.pageIds = pageIds;
        this.freshPages = freshPages;
    }

    /** These pages by the ids they have now ({@code idNow}): a page that was put back has a new one. */
    @NonNull List<Integer> pageIds(@NonNull IntUnaryOperator idNow) {
        List<Integer> now = new ArrayList<>(pageIds.size());
        for (int id : pageIds) now.add(idNow.applyAsInt(id));
        return now;
    }

    /** The id page {@code page} has now; -1 for none. */
    int pageId(int page, @NonNull IntUnaryOperator idNow) {
        if (page < 0 || page >= pageIds.size()) return -1;
        return idNow.applyAsInt(pageIds.get(page));
    }

    /** The pages with nothing on them: the user's own, and the one a bare Home has. */
    @NonNull Set<Integer> emptyPages() {
        Set<Integer> empty = new HashSet<>();
        for (int page = 0; page < pageIds.size(); page++) empty.add(page);
        for (LauncherWidgetRecord record : records) empty.remove(record.page);
        return empty;
    }

    /** Whether every widget here holds the settings its card changes as in {@code other}. */
    boolean sameSettings(@NonNull EditSnapshot other) {
        Map<Integer, LauncherWidgetRecord> theirs = new HashMap<>();
        for (LauncherWidgetRecord record : other.records) theirs.put(record.appWidgetId, record);
        for (LauncherWidgetRecord mine : records) {
            LauncherWidgetRecord their = theirs.get(mine.appWidgetId);
            if (their != null && settingsDiffer(mine, their)) return false;
        }
        return true;
    }

    /** Whether {@code other} holds every widget on the same page and cells, and the same pages. */
    boolean sameLayout(@NonNull EditSnapshot other) {
        if (!pageIds.equals(other.pageIds) || records.size() != other.records.size()) return false;
        Map<Integer, LauncherWidgetRecord> theirs = new HashMap<>();
        for (LauncherWidgetRecord record : other.records) theirs.put(record.appWidgetId, record);
        for (LauncherWidgetRecord mine : records) {
            LauncherWidgetRecord their = theirs.get(mine.appWidgetId);
            if (their == null || their.page != mine.page || !their.cell.equals(mine.cell)) {
                return false;
            }
        }
        return true;
    }

    /** Whether two records of one widget differ in what its card changes: its Opacity and its own settings. */
    static boolean settingsDiffer(@NonNull LauncherWidgetRecord a, @NonNull LauncherWidgetRecord b) {
        if (!a.isBuiltin() || !b.isBuiltin()) return false;
        return WidgetOwnGlass.opacityOf(a.sizeOptions()) != WidgetOwnGlass.opacityOf(b.sizeOptions())
            || BuiltinWidgetRows.differ(a.sizeOptions(), b.sizeOptions());
    }
}
