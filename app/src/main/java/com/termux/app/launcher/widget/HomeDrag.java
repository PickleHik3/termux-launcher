package com.termux.app.launcher.widget;

import android.graphics.Rect;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.launcher.items.Payload;

import java.util.List;

/**
 * What a finger carries over Home, from the moment it is picked up until it is let go: something that stands on Home
 * ({@link Item}), a widget out of the picker ({@link NewWidget}) or an app from the drawer or the Dock ({@link NewApp}).
 *
 * <p>{@code WidgetPaneController.inHand} is the one place it is kept, so there is never more than one, and everything that is
 * true only while something is carried is a field here: it goes with the drag and nobody has to put it back. The edit session
 * (which item is selected, how far it can be resized) is another thing. It is there without a drag, and it begins anew each
 * time Home draws itself, while the finger goes on carrying.
 */
abstract class HomeDrag {
    /** Resting in the pane's edge band turns the page, whatever is carried. */
    final Turn turn = new Turn();
    /** Where the finger last was, on screen. */
    float lastRawX, lastRawY;
    /** The Dock has opened a gap for it: the page offers nothing meanwhile. */
    boolean overDock;
    /** What the Dock is shown while it hovers there, made once. */
    @Nullable Payload payload;

    HomeDrag(float rawX, float rawY) {
        lastRawX = rawX;
        lastRawY = rawY;
        turn.startRawX = rawX;
    }

    void at(float rawX, float rawY) {
        lastRawX = rawX;
        lastRawY = rawY;
    }

    /** The turns at the pane's edge that bring what is carried to another page. */
    static final class Turn {
        /** Which edge band the finger is resting in: -1 the leading one, +1 the trailing one. */
        int edgeDirection;
        /** The page this drag made past the end of the run, or -1: one drag makes at most one. */
        int createdPage = -1;
        /**
         * Whether the edge bands count yet. A drag that starts inside a band (a picker card held
         * near the pane's edge, a widget sitting at the grid's edge) arms them only once the
         * finger has been outside a band or has travelled a band's width from where the hold
         * began; otherwise the page turns 350 ms after the hold with the finger never having moved.
         */
        boolean armed;
        float startRawX;
    }

    /** A widget, icon, folder or shortcut of Home on its way to another place. */
    static final class Item extends HomeDrag {
        final int id;
        /** Where the finger began, and where the item's cell stood then (in the grid). */
        float startRawX, startRawY;
        @NonNull Rect startBounds;
        /** The place the page under it would give it; null where the page offers none. */
        @Nullable WidgetEditPolicy.Candidate candidate;
        /** More items picked up with it, or null. */
        @Nullable HomeMultiPick stack;
        /** How many {@link #payload} was made for. */
        int payloadStack = -1;

        /** The item is out of the grid: the pane's drag layer draws it and its cell is hidden. */
        boolean lifted;
        /** The window's overlay draws it, over the Dock and the targets, in place of its cell or of the drag layer. */
        boolean inOverlay;

        /**
         * The icon or folder it rests over, or 0 for none ({@link HomeFolderPolicy}): let go there
         * after the hover, the two merge. No real key is 0.
         */
        int mergeTargetId;
        /** When the rest over {@link #mergeTargetId} began, in uptime milliseconds. */
        long mergeSince;

        /** The Remove and Uninstall targets were asked for: once per drag, also in a window with no room for them. */
        boolean targetsAsked;
        /** Where they are, on screen, and which they are; null while none are up. */
        @Nullable HomeDropTargets.Layout targetsAt;
        @Nullable List<HomeDropTargets.Target> targets;
        /** Which of them the finger is over, -1 for none. */
        int overTarget = -1;
        /** It is over the edit bar's bin, which takes it off Home when let go. */
        boolean overBin;
        /**
         * The finger has been clear of the bin, and of the targets: until then one that came up
         * under it is not on offer, or picking an item up there would take it off Home.
         */
        boolean clearOfBin, clearOfTargets;

        /** For an app carried out of an open folder: the popup's cell, whose picture it is and which the finger is on. */
        @Nullable View outOf;
        /** The way back into that folder. */
        @Nullable WidgetPaneController.FolderReturn back;

        Item(int id, float rawX, float rawY, @NonNull Rect startBounds) {
            super(rawX, rawY);
            this.id = id;
            startRawX = rawX;
            startRawY = rawY;
            this.startBounds = startBounds;
        }

        float travelX() { return lastRawX - startRawX; }

        float travelY() { return lastRawY - startRawY; }

        boolean travelled() { return travelX() != 0f || travelY() != 0f; }

        /** The item's own box under the finger, in the grid. */
        @NonNull Rect box() {
            Rect box = new Rect(startBounds);
            box.offset(Math.round(travelX()), Math.round(travelY()));
            return box;
        }

        /** The item's cell now stands at {@code bounds}: measured from there, with the item still under the finger. */
        void standsAt(@NonNull Rect bounds) {
            startRawX += bounds.left - startBounds.left;
            startRawY += bounds.top - startBounds.top;
            startBounds = bounds;
        }
    }

    /** A widget on its way from a picker card to the cell the finger is choosing for it. */
    static final class NewWidget extends HomeDrag {
        @NonNull final WidgetProviderItem item;
        @NonNull final WidgetCellRect span;
        /** The picture's size in grid pixels: the cell the widget will take, not the card. */
        final int width, height;
        @Nullable WidgetEditPolicy.Candidate candidate;

        NewWidget(@NonNull WidgetProviderItem item, @NonNull WidgetCellRect span, int width, int height,
                  float rawX, float rawY) {
            super(rawX, rawY);
            this.item = item;
            this.span = span;
            this.width = width;
            this.height = height;
        }
    }

    /**
     * An app icon on its way from the drawer or the Dock to the cell the finger is choosing for it. The drawer started the
     * platform drag and went; from here the pane follows it exactly as it follows a widget out of the picker: the same drag
     * layer, edge bands, page turns and ghost.
     */
    static final class NewApp extends HomeDrag {
        @NonNull final HomeAppDrop drop;
        /** The free cell nearest the finger on the page under it; null off the grid or when full. */
        @Nullable WidgetCellRect cell;
        /** The cell the finger was over when {@link #cell} was last worked out, to skip repeats. */
        int lastColumn = -1, lastRow = -1, lastPage = -1;

        NewApp(@NonNull HomeAppDrop drop, float rawX, float rawY) {
            super(rawX, rawY);
            this.drop = drop;
        }
    }
}
