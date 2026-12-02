package com.termux.app.launcher.items;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.launcher.folder.FolderDragOrder;
import com.termux.app.launcher.model.PinnedFolderItem;
import com.termux.app.launcher.widget.HomeFolderPolicy;

import java.util.List;

/**
 * What may go where, for every container at once. The rules are today's, gathered from the
 * surface policies (Home's {@code HomeFolderPolicy}, the dock's {@code DeckPins} and
 * {@code LauncherFolderMutator}, {@code LiftDropPolicy}); nothing new is invented except what the
 * developer decided for the one model:
 *
 * <ul>
 *   <li>Widgets and shortcuts stand on Home pages only, their whole span free.</li>
 *   <li>A folder stands on a Home page or the dock and moves between them; never inside a folder.
 *   A folder dropped on a pin or a folder is refused (folders don't nest).</li>
 *   <li>The drawer's folders are a set of their own: nothing moves between them and Home or the
 *   dock (an app taken from the drawer is added, not moved).</li>
 *   <li>Apps stand anywhere a folder's members or a page's icons do.</li>
 *   <li>A folder holds the same app once, up to its container's capacity (Home's setting; the
 *   dock's and the drawer's {@link PinnedFolderItem#MAX_APPS}); fewer than two members dissolve
 *   it.</li>
 *   <li>App onto app makes a folder in the target's place, the target first; app onto a folder
 *   joins at the end.</li>
 * </ul>
 */
public final class ItemRules {

    /** The answer to "may this happen". */
    public enum Verdict {
        OK,
        /** A Home cell the item needs is taken. */
        NO_ROOM,
        /** The folder, or a folder carried to a container, is over that container's capacity. */
        FOLDER_FULL,
        /** The model never allows it. */
        NOT_ALLOWED,
        /** The item, or the folder it would go into, is not there. */
        GONE
    }

    /** Which folder set an item belongs to. */
    public enum FolderSet {
        /** Home pages, the dock and their folders: one set, folders move between them. */
        HOME_AND_DOCK,
        /** The app drawer's own folders and their members. */
        DRAWER
    }

    /** What a merge makes. */
    public enum MergeKind { CREATE_FOLDER, ADD_TO_FOLDER }

    /** A merge's answer: the verdict and, when OK, what it makes. */
    public static final class Merge {
        @NonNull public final Verdict verdict;
        @Nullable public final MergeKind kind;

        Merge(@NonNull Verdict verdict, @Nullable MergeKind kind) {
            this.verdict = verdict;
            this.kind = kind;
        }
    }

    /** The most members one folder holds, per container it stands in. */
    public static final class Capacities {
        public static final Capacities DEFAULT = new Capacities(HomeFolderPolicy.MAX_APPS,
            PinnedFolderItem.MAX_APPS, PinnedFolderItem.MAX_APPS);

        public final int homeFolder;
        public final int dockFolder;
        public final int drawerFolder;

        public Capacities(int homeFolder, int dockFolder, int drawerFolder) {
            this.homeFolder = homeFolder;
            this.dockFolder = dockFolder;
            this.drawerFolder = drawerFolder;
        }

        /** Home's cap from its setting (Settings › Home › Folders › Max folder size). */
        @NonNull
        public static Capacities withHomeSetting(int homeCap) {
            return new Capacities(HomeFolderPolicy.clampCapacity(homeCap),
                PinnedFolderItem.MAX_APPS, PinnedFolderItem.MAX_APPS);
        }
    }

    private ItemRules() {}

    /** The fewest members a folder keeps; fewer dissolve it. */
    public static final int MIN_FOLDER_MEMBERS = 2;

    /** Whether a folder left with {@code members} dissolves (one left takes the folder's place). */
    public static boolean dissolves(int members) {
        return members < MIN_FOLDER_MEMBERS;
    }

    /** The folder set {@code item} belongs to. */
    @NonNull
    public static FolderSet setOf(@NonNull LauncherItem item, @NonNull ItemSnapshot snapshot) {
        if (item.place instanceof Place.DrawerOnly) return FolderSet.DRAWER;
        if (item.place instanceof Place.Folder) {
            LauncherItem folder = snapshot.get(((Place.Folder) item.place).folderId);
            return folder != null && folder.place instanceof Place.DrawerOnly
                ? FolderSet.DRAWER : FolderSet.HOME_AND_DOCK;
        }
        return FolderSet.HOME_AND_DOCK;
    }

    /** The most members a folder standing at {@code place} holds. */
    public static int folderCapacity(@NonNull Place place, @NonNull Capacities caps) {
        if (place instanceof Place.HomePage) return caps.homeFolder;
        if (place instanceof Place.DrawerOnly) return caps.drawerFolder;
        return caps.dockFolder;
    }

    /** Whether item {@code id} may move to {@code to}. */
    @NonNull
    public static Verdict canMove(@NonNull ItemSnapshot snapshot, int id, @NonNull Place to,
                                  @NonNull Capacities caps) {
        LauncherItem item = snapshot.get(id);
        if (item == null) return Verdict.GONE;
        return canPlace(snapshot, item, setOf(item, snapshot), to, caps);
    }

    /**
     * Whether a new {@code item} (from the drawer, a widget pick, a shortcut) may be added at
     * {@code to}. A drawer folder is added only to the drawer's set; everything else joins Home
     * and the dock's.
     */
    @NonNull
    public static Verdict canAdd(@NonNull ItemSnapshot snapshot, @NonNull LauncherItem item,
                                 @NonNull Place to, @NonNull Capacities caps) {
        FolderSet set = to instanceof Place.DrawerOnly
            || (to instanceof Place.Folder && inDrawer(snapshot, ((Place.Folder) to).folderId))
            ? FolderSet.DRAWER : FolderSet.HOME_AND_DOCK;
        return canPlace(snapshot, item, set, to, caps);
    }

    @NonNull
    private static Verdict canPlace(@NonNull ItemSnapshot snapshot, @NonNull LauncherItem item,
                                    @NonNull FolderSet set, @NonNull Place to,
                                    @NonNull Capacities caps) {
        switch (item.kind) {
            case WIDGET:
            case SHORTCUT:
                if (!(to instanceof Place.HomePage)) return Verdict.NOT_ALLOWED;
                return homeRoom(snapshot, item.id, (Place.HomePage) to);
            case FOLDER: {
                if (to instanceof Place.Folder) return Verdict.NOT_ALLOWED;
                boolean drawerPlace = to instanceof Place.DrawerOnly;
                if (drawerPlace != (set == FolderSet.DRAWER)) return Verdict.NOT_ALLOWED;
                if (snapshot.members(item.id).size() > folderCapacity(to, caps)) {
                    return Verdict.FOLDER_FULL;
                }
                return to instanceof Place.HomePage
                    ? homeRoom(snapshot, item.id, (Place.HomePage) to) : Verdict.OK;
            }
            case APP: {
                if (to instanceof Place.DrawerOnly) return Verdict.NOT_ALLOWED;
                if (to instanceof Place.Folder) {
                    int folderId = ((Place.Folder) to).folderId;
                    LauncherItem folder = snapshot.get(folderId);
                    if (folder == null || folder.kind != ItemKind.FOLDER) return Verdict.GONE;
                    if (set != (folder.place instanceof Place.DrawerOnly
                        ? FolderSet.DRAWER : FolderSet.HOME_AND_DOCK)) return Verdict.NOT_ALLOWED;
                    return canJoin(snapshot, item, folder, caps);
                }
                if (set == FolderSet.DRAWER) return Verdict.NOT_ALLOWED;
                return to instanceof Place.HomePage
                    ? homeRoom(snapshot, item.id, (Place.HomePage) to) : Verdict.OK;
            }
            default:
                return Verdict.NOT_ALLOWED;
        }
    }

    /** Whether {@code app} may join {@code folder}: not there yet, and room left. */
    @NonNull
    private static Verdict canJoin(@NonNull ItemSnapshot snapshot, @NonNull LauncherItem app,
                                   @NonNull LauncherItem folder, @NonNull Capacities caps) {
        List<LauncherItem> members = snapshot.members(folder.id);
        int others = 0;
        for (LauncherItem member : members) {
            if (member.id == app.id) continue;
            others++;
            if (member.appKey() != null && member.appKey().equals(app.appKey())) {
                return Verdict.NOT_ALLOWED;
            }
        }
        return others >= folderCapacity(folder.place, caps) ? Verdict.FOLDER_FULL : Verdict.OK;
    }

    /** Whether the cells {@code to} covers are free of everything but item {@code selfId}. */
    @NonNull
    private static Verdict homeRoom(@NonNull ItemSnapshot snapshot, int selfId,
                                    @NonNull Place.HomePage to) {
        if (to.spanX < 1 || to.spanY < 1 || to.cellX < 0 || to.cellY < 0) return Verdict.NOT_ALLOWED;
        for (LauncherItem other : snapshot.children(to.container())) {
            if (other.id == selfId) continue;
            if (to.overlaps((Place.HomePage) other.place)) return Verdict.NO_ROOM;
        }
        return Verdict.OK;
    }

    /**
     * What dropping item {@code draggedId} on item {@code targetId} makes: an app onto another app
     * makes a folder, an app onto a folder with room joins it. Only top-level items of Home and
     * the dock merge; a folder never merges into anything (folders don't nest), and nothing merges
     * into a widget or a shortcut.
     */
    @NonNull
    public static Merge canMerge(@NonNull ItemSnapshot snapshot, int draggedId, int targetId,
                                 @NonNull Capacities caps) {
        LauncherItem dragged = snapshot.get(draggedId);
        LauncherItem target = snapshot.get(targetId);
        if (dragged == null || target == null) return new Merge(Verdict.GONE, null);
        if (draggedId == targetId || dragged.kind != ItemKind.APP) {
            return new Merge(Verdict.NOT_ALLOWED, null);
        }
        if (setOf(dragged, snapshot) != FolderSet.HOME_AND_DOCK) return new Merge(Verdict.NOT_ALLOWED, null);
        if (!(target.place instanceof Place.HomePage || target.place instanceof Place.Dock)) {
            return new Merge(Verdict.NOT_ALLOWED, null);
        }
        if (target.kind == ItemKind.APP) {
            if (target.appKey() != null && target.appKey().equals(dragged.appKey())) {
                return new Merge(Verdict.NOT_ALLOWED, null);
            }
            if (folderCapacity(target.place, caps) < MIN_FOLDER_MEMBERS) {
                return new Merge(Verdict.FOLDER_FULL, null);
            }
            return new Merge(Verdict.OK, MergeKind.CREATE_FOLDER);
        }
        if (target.kind == ItemKind.FOLDER) {
            Verdict join = canJoin(snapshot, dragged, target, caps);
            return new Merge(join, join == Verdict.OK ? MergeKind.ADD_TO_FOLDER : null);
        }
        return new Merge(Verdict.NOT_ALLOWED, null);
    }

    /**
     * The member order of a folder made by dropping {@code dragged} on {@code target}: the target
     * first (the dock's {@code DeckPins.merge}). Home's {@code HomeFolderPolicy.merge} puts the
     * dropped app first; that difference is open with the developer (spec 1.3, ItemRulesTest).
     */
    @NonNull
    public static <T> List<T> mergedOrder(@NonNull T dragged, @NonNull T target) {
        List<T> order = new java.util.ArrayList<>(2);
        order.add(target);
        order.add(dragged);
        return order;
    }

    /**
     * The top-level dock pin that leaves when {@code app} joins a folder at {@code to}: today's
     * {@code DeckPins.merge} rule, so an app stands once at the dock's top level and once per dock
     * folder. Null when none leaves (Home keeps an app that is also on the dock).
     */
    @Nullable
    public static LauncherItem dockPinDisplacedBy(@NonNull ItemSnapshot snapshot,
                                                  @NonNull LauncherItem app, @NonNull Place to) {
        if (app.kind != ItemKind.APP || !(to instanceof Place.Folder)) return null;
        LauncherItem folder = snapshot.get(((Place.Folder) to).folderId);
        if (folder == null || !(folder.place instanceof Place.Dock)) return null;
        for (LauncherItem pin : snapshot.children(Container.DOCK)) {
            if (pin.kind == ItemKind.APP && app.appKey() != null && app.appKey().equals(pin.appKey())) {
                return pin;
            }
        }
        return null;
    }

    /**
     * Moves the member at {@code from} to {@code to}, the ones between closing up: the one order
     * rule for a folder on Home and on the dock ({@code FolderDragOrder}, {@code HomeFolderPolicy.move}).
     */
    public static <T> boolean reorder(@NonNull List<T> members, int from, int to) {
        return FolderDragOrder.move(members, from, to);
    }

    private static boolean inDrawer(@NonNull ItemSnapshot snapshot, int folderId) {
        LauncherItem folder = snapshot.get(folderId);
        return folder != null && folder.place instanceof Place.DrawerOnly;
    }
}
