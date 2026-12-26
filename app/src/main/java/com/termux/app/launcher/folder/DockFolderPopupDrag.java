package com.termux.app.launcher.folder;

import android.graphics.drawable.Drawable;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.widget.ImageView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.recyclerview.widget.RecyclerView;

import com.termux.app.haptics.Haptics;
import com.termux.app.launcher.model.AppRef;
import com.termux.app.launcher.model.LauncherAppEntry;
import com.termux.app.launcher.widget.HomeFolderPolicy;

import java.util.ArrayList;
import java.util.List;

/**
 * An app dragged in a dock folder's popup opened from Trmx's App deck. Inside the popup it follows
 * the finger and the others slide out of the slot under it ({@link FolderDragOrder}); let go there,
 * that is the folder's order. Dragged past the popup's edge, the popup closes and the app carries
 * on as a drag on the deck ({@link DockFolderDeck#liftOut}), the finger's stream still coming
 * through the popup's window, which stays up unseen until the finger lifts.
 */
public final class DockFolderPopupDrag {

    /** How long the other apps take to slide to their new slots, as Home's folder (160 ms). */
    static final long SLIDE_MS = 160L;

    @NonNull private final DockFolderDeck deck;
    @NonNull private final String folderId;
    @NonNull private final RecyclerView grid;
    @NonNull private final List<LauncherAppEntry> entries;
    private final int columns;
    /** A grid cell's size, read off the held cell: every cell of the grid is the same. */
    private int cellW = 1;
    private int cellH = 1;
    @NonNull private final View panel;
    @NonNull private final LauncherFolderPopupController popup;
    private final boolean reducedMotion;

    /** The held icon, its cell and its entry; null while nothing is held. */
    @Nullable private View held;
    @Nullable private View heldCell;
    @Nullable private LauncherAppEntry heldEntry;
    private int from = -1;
    private int to = -1;
    /** The finger from the held cell's corner when it was lifted. */
    private float grabX;
    private float grabY;
    /** Out of the popup: the deck carries it now. */
    private boolean out;
    /** Where the finger was last, for a carry the popup's dismissal ends. */
    private float lastRawX;
    private float lastRawY;
    private final int[] at = new int[2];

    public DockFolderPopupDrag(@NonNull DockFolderDeck deck, @NonNull String folderId,
                        @NonNull RecyclerView grid, @NonNull List<LauncherAppEntry> entries,
                        int columns, @NonNull View panel,
                        @NonNull LauncherFolderPopupController popup, boolean reducedMotion) {
        this.deck = deck;
        this.folderId = folderId;
        this.grid = grid;
        this.entries = entries;
        this.columns = Math.max(1, columns);
        this.panel = panel;
        this.popup = popup;
        this.reducedMotion = reducedMotion;
    }

    /** Whether {@code icon}'s finger belongs to this drag now. */
    public boolean holds(@NonNull View icon) {
        return held == icon;
    }

    /**
     * The hold on {@code icon} ({@code entry}) moved past the lift distance, the finger at
     * ({@code rawX}, {@code rawY}): the icon comes up and follows it. False when it is not in the
     * grid.
     */
    public boolean begin(@NonNull View icon, @NonNull LauncherAppEntry entry, float rawX, float rawY) {
        View cell = grid.findContainingItemView(icon);
        int position = cell == null ? RecyclerView.NO_POSITION : grid.getChildAdapterPosition(cell);
        if (cell == null || position == RecyclerView.NO_POSITION) return false;
        held = icon;
        heldCell = cell;
        heldEntry = entry;
        lastRawX = rawX;
        lastRawY = rawY;
        from = position;
        to = position;
        out = false;
        cellW = Math.max(1, cell.getWidth());
        cellH = Math.max(1, cell.getHeight());
        grid.getLocationOnScreen(at);
        grabX = rawX - at[0] - cell.getLeft();
        grabY = rawY - at[1] - cell.getTop();
        // The held cell draws over the others it passes.
        grid.setChildDrawingOrderCallback((count, i) -> {
            int heldAt = grid.indexOfChild(cell);
            if (heldAt < 0) return i;
            if (i == count - 1) return heldAt;
            return i >= heldAt ? i + 1 : i;
        });
        grid.invalidate();
        return true;
    }

    /** The held icon's finger: it moves the icon, or the carry on the deck once it is out. */
    public void onTouch(@NonNull MotionEvent event) {
        int action = event.getActionMasked();
        float rawX = event.getRawX();
        float rawY = event.getRawY();
        lastRawX = rawX;
        lastRawY = rawY;
        if (action == MotionEvent.ACTION_MOVE) {
            move(rawX, rawY);
        } else if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
            release(rawX, rawY, action == MotionEvent.ACTION_CANCEL);
        }
    }

    private void move(float rawX, float rawY) {
        if (out) {
            deck.carry(rawX, rawY);
            return;
        }
        View cell = heldCell;
        if (cell == null) return;
        if (!insidePanel(rawX, rawY)) {
            goOut(rawX, rawY);
            return;
        }
        grid.getLocationOnScreen(at);
        float x = rawX - at[0];
        float y = rawY - at[1];
        cell.setTranslationX(x - grabX - cell.getLeft());
        cell.setTranslationY(y - grabY - cell.getTop());
        // Slots count from the grid's first row, scrolled or not.
        int slot = HomeFolderPolicy.slotAt(x, y + grid.computeVerticalScrollOffset(), cellW,
            cellH, columns, entries.size());
        if (slot == to) return;
        to = slot;
        Haptics.tick(grid, HapticFeedbackConstants.CLOCK_TICK);
        placeOthers(!reducedMotion);
    }

    /** Every cell but the held one stands at the slot it shows in while the held one is over {@link #to}. */
    private void placeOthers(boolean animate) {
        for (int i = 0; i < grid.getChildCount(); i++) {
            View child = grid.getChildAt(i);
            if (child == heldCell) continue;
            int index = grid.getChildAdapterPosition(child);
            if (index == RecyclerView.NO_POSITION) continue;
            int slot = FolderDragOrder.shownSlot(index, from, to);
            float tx = (slot % columns - index % columns) * (float) cellW;
            float ty = (slot / columns - index / columns) * (float) cellH;
            child.animate().cancel();
            if (animate) {
                child.animate().translationX(tx).translationY(ty).setDuration(SLIDE_MS).start();
            } else {
                child.setTranslationX(tx);
                child.setTranslationY(ty);
            }
        }
    }

    private boolean insidePanel(float rawX, float rawY) {
        panel.getLocationOnScreen(at);
        return rawX >= at[0] && rawX < at[0] + panel.getWidth()
            && rawY >= at[1] && rawY < at[1] + panel.getHeight();
    }

    /** Past the popup's edge: the popup goes and the deck carries the app from here. */
    private void goOut(float rawX, float rawY) {
        View icon = held;
        LauncherAppEntry entry = heldEntry;
        if (icon == null || entry == null) return;
        Drawable picture = icon instanceof ImageView ? ((ImageView) icon).getDrawable() : null;
        icon.getLocationOnScreen(at);
        float dx = at[0] - rawX;
        float dy = at[1] - rawY;
        int size = Math.max(1, icon.getWidth());
        to = from;
        settle();
        out = true;
        popup.hideForCarry();
        if (picture == null || !deck.liftOut(folderId, entry.appRef,
                entry.label == null ? "" : entry.label, picture, size, dx, dy, rawX, rawY)) {
            // Nothing to carry it: the drag is over and the app stays in the folder.
            finish();
            popup.dismissImmediate();
        } else if (held == null) {
            // The popup went while the deck took the app, and the finger with it: nothing would
            // ever end the carry, so it ends here.
            deck.drop(rawX, rawY, true);
        }
    }

    private void release(float rawX, float rawY, boolean canceled) {
        if (out) {
            deck.drop(rawX, rawY, canceled);
            finish();
            popup.dismissImmediate();
            return;
        }
        LauncherAppEntry entry = heldEntry;
        int target = canceled ? from : to;
        int source = from;
        settle();
        finish();
        if (entry == null || target == source) return;
        // The popup shows the new order at once; the deck writes it and draws the tile again.
        if (FolderDragOrder.move(entries, source, target)) {
            RecyclerView.Adapter<?> adapter = grid.getAdapter();
            if (adapter != null) adapter.notifyItemMoved(source, target);
        }
        List<AppRef> shown = new ArrayList<>(entries.size());
        for (LauncherAppEntry app : entries) shown.add(app.appRef);
        deck.reorder(folderId, entry.appRef, shown);
    }

    /**
     * The popup went while an app was held: a carry on the deck ends as cancelled (the app stays in
     * the folder), and a drag inside it leaves the order as it was.
     */
    public void abandon() {
        if (held == null) return;
        if (out) deck.drop(lastRawX, lastRawY, true);
        settle();
        finish();
    }

    /** Every cell back in its own slot, at once. */
    private void settle() {
        for (int i = 0; i < grid.getChildCount(); i++) {
            View child = grid.getChildAt(i);
            child.animate().cancel();
            child.setTranslationX(0f);
            child.setTranslationY(0f);
        }
    }

    private void finish() {
        held = null;
        heldCell = null;
        heldEntry = null;
        from = -1;
        to = -1;
        out = false;
        grid.setChildDrawingOrderCallback(null);
    }
}
