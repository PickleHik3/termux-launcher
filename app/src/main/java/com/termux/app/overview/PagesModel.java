package com.termux.app.overview;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.tiling.Place;
import com.termux.app.tiling.StackAxis;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * The pinch pages view's cards (spec one-edit-mode, "Pinch in: pages"): Home's pages in order and
 * the Workspaces in order, read from {@link StackOverviewModel}. The waiting Workspace is no page
 * yet and has no card; the + after the Workspaces makes it one. Pure.
 */
public final class PagesModel {

    /** One card. */
    public static final class Item {
        /** A Home page; else a Workspace. */
        public final boolean home;
        /** A Home page's index from 0, a Workspace's number from 1. */
        public final int index;
        /** Its own name; null for none. */
        @Nullable public final String name;
        /** The place in front is this one (for Home, this page when Home is in front). */
        public final boolean front;
        /** A Workspace's windows; 0 for a Home page. */
        public final int windows;
        /** A Workspace's layout as a small picture; null for none and for Home. */
        @Nullable public final CardFacts.Workspace facts;
        /** The Display place's card (ADR 0055): it stands among the Workspaces and moves like one. */
        public final boolean display;
        /** The number a Workspace's card shows; 0 for a Home page and the Display place. */
        public final int shownNumber;

        Item(boolean home, int index, @Nullable String name, boolean front, int windows,
             @Nullable CardFacts.Workspace facts) {
            this(home, index, name, front, windows, facts, false, home ? 0 : index);
        }

        Item(boolean home, int index, @Nullable String name, boolean front, int windows,
             @Nullable CardFacts.Workspace facts, boolean display, int shownNumber) {
            this.display = display;
            this.shownNumber = shownNumber;
            this.home = home;
            this.index = index;
            this.name = name;
            this.front = front;
            this.windows = windows;
            this.facts = facts;
        }

        /** Where a tap on the card goes. */
        @NonNull
        public Place place() {
            return home ? Place.home(index) : Place.workspace(index);
        }
    }

    @NonNull private final List<Item> mHome;
    @NonNull private final List<Item> mWorkspaces;

    PagesModel(@NonNull List<Item> home, @NonNull List<Item> workspaces) {
        mHome = Collections.unmodifiableList(home);
        mWorkspaces = Collections.unmodifiableList(workspaces);
    }

    /** Home's pages, in order. */
    @NonNull
    public List<Item> homePages() {
        return mHome;
    }

    /** The Workspaces that hold something, in order; the waiting one is not among them. */
    @NonNull
    public List<Item> workspaces() {
        return mWorkspaces;
    }

    @NonNull
    public static PagesModel of(@NonNull StackOverviewModel stack) {
        List<Item> home = new ArrayList<>();
        List<Item> workspaces = new ArrayList<>();
        for (StackOverviewModel.Row row : stack.rows()) {
            if (row.isHome()) {
                for (int page = 0; page < row.homePages; page++) {
                    String name = page < row.pageNames.size() ? row.pageNames.get(page) : null;
                    home.add(new Item(true, page, name, row.front && row.place.homePage() == page, 0, null));
                }
            } else if (!row.waiting) {
                workspaces.add(new Item(false, row.place.workspaceNumber(), row.name, row.front,
                    row.cards.size(), row.layoutFacts, row.display, row.shownNumber));
            }
        }
        return new PagesModel(home, workspaces);
    }

    /**
     * Whether Home's pages and the Workspaces stand in one row: Beside, the stack is one sideways
     * strip; Below, the Workspaces stand in a row under Home's.
     */
    public static boolean oneRow(@NonNull StackAxis axis) {
        return axis.sideways();
    }

    /** The slot, from 0, whose centre is nearest {@code along}; -1 for no slots. */
    public static int slotAt(@NonNull float[] centres, int count, float along) {
        int best = -1;
        float nearest = Float.MAX_VALUE;
        for (int i = 0; i < count; i++) {
            float distance = Math.abs(centres[i] - along);
            if (distance < nearest) {
                nearest = distance;
                best = i;
            }
        }
        return best;
    }

    /**
     * As {@link #slotAt(float[], int, float)} on a row that wraps: the slot whose centre
     * ({@code xs}, {@code ys}) is nearest the point; a NaN {@code y} weighs only {@code x}.
     */
    public static int slotAt(@NonNull float[] xs, @NonNull float[] ys, int count, float x, float y) {
        if (Float.isNaN(y)) return slotAt(xs, count, x);
        int best = -1;
        float nearest = Float.MAX_VALUE;
        for (int i = 0; i < count; i++) {
            float dx = xs[i] - x;
            float dy = ys[i] - y;
            float distance = dx * dx + dy * dy;
            if (distance < nearest) {
                nearest = distance;
                best = i;
            }
        }
        return best;
    }

    /** Whether the Workspaces' row holds the Display place: the + then adds only Workspaces. */
    public boolean hasDisplayPlace() {
        for (Item item : mWorkspaces) if (item.display) return true;
        return false;
    }

    /** Whether a card can be dragged: it needs another card of its kind to change places with. */
    public boolean canMove(@NonNull Item item) {
        return (item.home ? mHome : mWorkspaces).size() > 1;
    }
}
