package com.termux.app.controlbar.dock;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.controlbar.dock.model.DockBlock;
import com.termux.app.controlbar.dock.model.DockDivider;
import com.termux.app.controlbar.dock.model.DockGroup;
import com.termux.app.controlbar.dock.model.DockItem;
import com.termux.app.controlbar.dock.model.DockLayout;
import com.termux.app.controlbar.dock.model.DockRow;
import com.termux.app.controlbar.dock.model.DockTrim;
import com.termux.app.controlbar.dock.model.MediaLook;

import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

/**
 * A layout as it stands while nothing plays: without the Now playing items that go away then
 * ({@link MediaLook#hides}), and with the room of each taken by what stands beside it. Pure, and only
 * for drawing: what is stored never changes, and every row keeps its index.
 */
public final class PlayerAway {

    private PlayerAway() {}

    /** Whether {@code layout} holds a Now playing item that goes away while nothing plays. */
    public static boolean asked(@Nullable DockLayout layout) {
        if (layout == null) return false;
        for (DockRow row : layout.rows()) if (asked(row)) return true;
        return false;
    }

    /** Whether {@code row} holds one. */
    public static boolean asked(@NonNull DockRow row) {
        for (List<DockItem> page : row.pages()) for (DockItem item : page) if (leaves(item)) return true;
        return false;
    }

    private static boolean leaves(@NonNull DockItem item) {
        return item.isBlock() && item.block() == DockBlock.MEDIA && item.media().hides();
    }

    /**
     * {@code layout} without them; the same layout when it holds none. A row left with nothing stays,
     * empty, which no Dock draws; a line left with nothing in a taller row closes.
     */
    @NonNull
    public static DockLayout without(@NonNull DockLayout layout) {
        if (!asked(layout)) return layout;
        List<DockRow> rows = new ArrayList<>(layout.rows().size());
        for (DockRow row : layout.rows()) rows.add(asked(row) ? without(row) : row);
        return layout.withRows(rows);
    }

    @NonNull
    private static DockRow without(@NonNull DockRow row) {
        List<List<DockItem>> pages = new ArrayList<>(row.pages().size());
        List<DockTrim> trims = new ArrayList<>(row.pages().size());
        for (int p = 0; p < row.pages().size(); p++) {
            List<DockItem> page = row.pages().get(p);
            Map<DockItem, DockItem> now = new IdentityHashMap<>();
            for (DockItem item : page) if (!leaves(item)) now.put(item, item);
            for (DockItem item : page) if (leaves(item)) now = roomGiven(item, page, row.trim(p), now);
            List<DockItem> left = new ArrayList<>(now.size());
            for (DockItem item : page) if (now.containsKey(item)) left.add(now.get(item));
            pages.add(left);
            trims.add(row.trim(p).isEmpty() ? row.trim(p)
                : DockTrim.of(groupsOver(row.trim(p), page, now), dividersOver(row.trim(p), left)));
        }
        DockRow out = new DockRow(pages, trims, row.show(), row.everyPage(), row.lines());
        for (int line = row.lines() - 1; line >= 0; line--) {
            if (!row.lineIsEmpty(line) && out.lineIsEmpty(line)) out = out.withoutLine(line);
        }
        return out;
    }

    /**
     * {@code now} with the room of {@code player} taken by what stands against it: the apps first, else its
     * left, else its right. A side whose group would then stand over somebody else's item gives way to the
     * other, and with neither the room stays free.
     */
    @NonNull
    private static Map<DockItem, DockItem> roomGiven(@NonNull DockItem player, @NonNull List<DockItem> page,
                                                     @NonNull DockTrim trim, @NonNull Map<DockItem, DockItem> now) {
        List<DockItem> left = beside(player, page, now, true);
        List<DockItem> right = beside(player, page, now, false);
        boolean rightFirst = holdsApps(right) && !holdsApps(left);
        for (int side = 0; side < 2; side++) {
            List<DockItem> takers = rightFirst == (side == 0) ? right : left;
            if (takers.isEmpty()) continue;
            Map<DockItem, DockItem> given = new IdentityHashMap<>(now);
            for (DockItem item : takers) {
                DockItem wide = now.get(item);
                int first = Math.min(wide.first(), player.first());
                given.put(item, wide.withFirst(first).withWidth(Math.max(wide.end(), player.end()) - first));
            }
            if (groupsStandClear(trim, page, given)) return given;
        }
        return now;
    }

    /** Whether each group, over what it holds now, stands clear of the other groups and of items not its own. */
    private static boolean groupsStandClear(@NonNull DockTrim trim, @NonNull List<DockItem> page,
                                            @NonNull Map<DockItem, DockItem> now) {
        List<DockGroup> clear = new ArrayList<>();
        for (DockGroup group : trim.groups()) {
            DockGroup over = over(group, page, now);
            if (over == null) continue;
            for (DockItem item : page) {
                DockItem at = now.get(item);
                if (at != null && over.touches(at) && !group.holds(item)) return false;
            }
            for (DockGroup other : clear) if (over.overlaps(other)) return false;
            clear.add(over);
        }
        return true;
    }

    /** The items that touch {@code player} on that side; none when one of them reaches past its lines. */
    @NonNull
    private static List<DockItem> beside(@NonNull DockItem player, @NonNull List<DockItem> page,
                                         @NonNull Map<DockItem, DockItem> now, boolean onLeft) {
        List<DockItem> out = new ArrayList<>();
        for (DockItem item : page) {
            DockItem at = now.get(item);
            if (at == null || at.line() >= player.lineEnd() || at.lineEnd() <= player.line()) continue;
            if (onLeft ? at.end() != player.first() : at.first() != player.end()) continue;
            if (at.line() < player.line() || at.lineEnd() > player.lineEnd()) return new ArrayList<>();
            out.add(item);
        }
        return out;
    }

    private static boolean holdsApps(@NonNull List<DockItem> items) {
        for (DockItem item : items) {
            if (item.isBlock() && (item.block() == DockBlock.PINNED_APPS || item.block() == DockBlock.FREQUENT_APPS)) return true;
        }
        return false;
    }

    /** The groups over what they hold now; one that held only what went is gone. */
    @NonNull
    private static List<DockGroup> groupsOver(@NonNull DockTrim trim, @NonNull List<DockItem> page,
                                              @NonNull Map<DockItem, DockItem> now) {
        List<DockGroup> groups = new ArrayList<>();
        for (DockGroup group : trim.groups()) {
            DockGroup over = over(group, page, now);
            if (over != null) groups.add(over);
        }
        return groups;
    }

    /** {@code group} as tight as its own items stand now; null when none is left. */
    @Nullable
    private static DockGroup over(@NonNull DockGroup group, @NonNull List<DockItem> page,
                                  @NonNull Map<DockItem, DockItem> now) {
        DockGroup over = null;
        for (DockItem item : page) {
            DockItem at = now.get(item);
            if (at == null || !group.holds(item)) continue;
            over = over == null ? new DockGroup(at.line(), at.first(), at.height(), at.width()) : over.grownOver(at);
        }
        return over;
    }

    /** The dividers that still have an item on either side of them. */
    @NonNull
    private static List<DockDivider> dividersOver(@NonNull DockTrim trim, @NonNull List<DockItem> left) {
        List<DockDivider> dividers = new ArrayList<>();
        for (DockDivider divider : trim.withGroups(new ArrayList<>()).wrapping(left).dividers()) {
            boolean covered = false;
            for (DockItem item : left) {
                covered |= divider.line() >= item.line() && divider.line() < item.lineEnd()
                    && item.first() < divider.cell() && item.end() > divider.cell();
            }
            if (!covered) dividers.add(divider);
        }
        return dividers;
    }
}
