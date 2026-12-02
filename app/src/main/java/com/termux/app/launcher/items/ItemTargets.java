package com.termux.app.launcher.items;

import androidx.annotation.NonNull;

import java.util.ArrayList;
import java.util.List;

/**
 * What each {@link ItemTarget} takes (spec section 4.3), as one table. A stack goes to the dock
 * as its apps and folders in pick order; its widgets and shortcuts fly back.
 */
public final class ItemTargets {

    /** The targets of the table. */
    public enum Kind { HOME_PAGE, DOCK, OPEN_FOLDER, REMOVE, UNINSTALL, V1_DOCK }

    private ItemTargets() {}

    /** Whether target {@code target} takes {@code p} at all (a stack: any of it). */
    public static boolean takes(@NonNull Kind target, @NonNull Payload p) {
        if (p instanceof Payload.Stack) {
            Payload.Stack stack = (Payload.Stack) p;
            switch (target) {
                case HOME_PAGE: return !stack.items.isEmpty();
                case OPEN_FOLDER: return stack.onlyApps();
                case REMOVE:
                case UNINSTALL: return false;
                default: return !takenOf(target, stack).isEmpty();
            }
        }
        return takes(target, p.kind());
    }

    /** Whether target {@code target} takes a single item of kind {@code kind} at all. */
    public static boolean takes(@NonNull Kind target, @NonNull Payload.Kind kind) {
        switch (kind) {
            case APP: return true;
            case FOLDER:
                return target == Kind.HOME_PAGE || target == Kind.DOCK || target == Kind.REMOVE;
            case SHORTCUT:
            case WIDGET:
                return target == Kind.HOME_PAGE || target == Kind.REMOVE;
            default:
                return false;
        }
    }

    /**
     * The items of {@code stack} target {@code target} takes, in pick order: on the dock its apps
     * and folders, on v1's dock its apps. The rest fly back.
     */
    @NonNull
    public static List<Payload> takenOf(@NonNull Kind target, @NonNull Payload.Stack stack) {
        List<Payload> taken = new ArrayList<>(stack.items.size());
        for (Payload item : stack.items) {
            if (takes(target, item)) taken.add(item);
        }
        return taken;
    }

    /**
     * Whether a hover of {@code p} may arm a merge on an icon: a single app, or a stack of apps
     * over a target that is not a dock. A folder never goes into a folder, and a stack over the
     * dock only parts the row, so it lands there in pick order.
     */
    public static boolean armsMerge(@NonNull Kind target, @NonNull Payload p) {
        if (p.kind() == Payload.Kind.APP) return true;
        return p instanceof Payload.Stack && ((Payload.Stack) p).onlyApps()
            && target != Kind.DOCK && target != Kind.V1_DOCK;
    }
}
