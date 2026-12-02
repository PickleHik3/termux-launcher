package com.termux.app.tiling.desktop;

import android.graphics.Rect;
import android.os.Bundle;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.view.accessibility.AccessibilityNodeInfoCompat;
import androidx.customview.widget.ExploreByTouchHelper;

import com.termux.R;
import com.termux.app.tiling.WindowKind;

import java.util.List;

/**
 * A window header's parts for a screen reader (spec section 07): the header is drawn, so each tab,
 * the grip and each button is a virtual view. A tab reads as "Terminal 2 of 3, ~/src", selected or
 * not, with its full folder; it is clicked to show it, and offers Move tab left, Move tab right
 * and Move to its own window, so grouping needs no drag.
 */
final class WindowHeaderAccess extends ExploreByTouchHelper {

    /** The header the frame wears now; null when it wears none. */
    interface Source {
        @Nullable TilingTabStrip header();
    }

    private static final int GRIP = 1000;
    private static final int CONTROL = 2000;
    private static final int ACTION_LEFT = R.id.tiling_header_action_move_left;
    private static final int ACTION_RIGHT = R.id.tiling_header_action_move_right;
    private static final int ACTION_DETACH = R.id.tiling_header_action_detach;
    /** The window's moves ({@link WindowMove}), one action id each from here, clear of the framework's ids. */
    static final int ACTION_MOVE_BASE = 0x01000400;
    static final int ACTION_MOVE_MAX = 64;

    @NonNull private final View mHost;
    @NonNull private final Source mSource;
    @NonNull private final Rect mBounds = new Rect();

    WindowHeaderAccess(@NonNull View host, @NonNull Source source) {
        super(host);
        mHost = host;
        mSource = source;
    }

    @Override
    protected int getVirtualViewAt(float x, float y) {
        TilingTabStrip header = mSource.header();
        if (header == null || y >= header.heightPx()) return INVALID_ID;
        for (int i = 0; i < header.tabCount(); i++) {
            header.tabBounds(i, mBounds);
            if (mBounds.contains((int) x, (int) y)) return i;
        }
        for (int k = 0; k < header.controlCount(); k++) {
            header.controlBounds(k, mBounds);
            if (mBounds.contains((int) x, (int) y)) return CONTROL + k;
        }
        return GRIP;
    }

    @Override
    protected void getVisibleVirtualViews(List<Integer> ids) {
        TilingTabStrip header = mSource.header();
        if (header == null) return;
        for (int i = 0; i < header.tabCount(); i++) ids.add(i);
        ids.add(GRIP);
        for (int k = 0; k < header.controlCount(); k++) ids.add(CONTROL + k);
    }

    @Override
    protected void onPopulateNodeForVirtualView(int id, @NonNull AccessibilityNodeInfoCompat node) {
        TilingTabStrip header = mSource.header();
        if (header == null) {
            node.setContentDescription("");
            node.setBoundsInParent(new Rect(0, 0, 1, 1));
            return;
        }
        if (id >= CONTROL) {
            int k = id - CONTROL;
            header.controlBounds(k, mBounds);
            node.setClassName(android.widget.Button.class.getName());
            node.setContentDescription(mHost.getResources().getString(controlName(header.control(k), header.maximised())));
            node.addAction(AccessibilityNodeInfoCompat.ACTION_CLICK);
        } else if (id == GRIP) {
            node.setContentDescription(mHost.getResources().getString(R.string.tiling_header_grip_description));
            int top = Math.round(header.heightPx());
            mBounds.set(0, 0, mHost.getWidth(), Math.max(1, top));
            if (header.tabCount() > 0) addMoves(node, header, header.tab(header.shownIndex()).windowId);
        } else if (id < header.tabCount()) {
            TilingTabStrip.Tab tab = header.tab(id);
            header.tabBounds(id, mBounds);
            if (mBounds.isEmpty()) mBounds.set(0, 0, 1, 1);
            String kind = mHost.getResources().getString(kindName(tab.kind));
            String what = tab.path != null ? tab.path : tab.name;
            node.setClassName("android.widget.TabWidget");
            node.setContentDescription(mHost.getResources().getString(R.string.tiling_header_tab_description,
                kind, id + 1, header.tabCount(), what));
            node.setSelected(id == header.shownIndex());
            node.addAction(AccessibilityNodeInfoCompat.ACTION_CLICK);
            if (id > 0) node.addAction(new AccessibilityNodeInfoCompat.AccessibilityActionCompat(ACTION_LEFT,
                mHost.getResources().getString(R.string.tiling_header_move_left)));
            if (id < header.tabCount() - 1) node.addAction(new AccessibilityNodeInfoCompat.AccessibilityActionCompat(
                ACTION_RIGHT, mHost.getResources().getString(R.string.tiling_header_move_right)));
            if (header.tabCount() > 1) node.addAction(new AccessibilityNodeInfoCompat.AccessibilityActionCompat(
                ACTION_DETACH, mHost.getResources().getString(R.string.tiling_header_detach)));
            if (id == header.shownIndex()) addMoves(node, header, tab.windowId);
        } else {
            mBounds.set(0, 0, 1, 1);
            node.setContentDescription("");
        }
        node.setBoundsInParent(mBounds);
    }

    @Override
    protected boolean onPerformActionForVirtualView(int id, int action, @Nullable Bundle arguments) {
        TilingTabStrip header = mSource.header();
        if (header == null) return false;
        if (id >= CONTROL) {
            if (action != AccessibilityNodeInfoCompat.ACTION_CLICK) return false;
            int k = id - CONTROL;
            header.press(header.control(k), k);
            return true;
        }
        if (action >= ACTION_MOVE_BASE && action < ACTION_MOVE_BASE + ACTION_MOVE_MAX && header.tabCount() > 0
                && (id == GRIP || id == header.shownIndex())) {
            return runMove(header, header.tab(header.shownIndex()).windowId, action - ACTION_MOVE_BASE);
        }
        if (id == GRIP || id < 0 || id >= header.tabCount()) return false;
        long window = header.tab(id).windowId;
        if (action == AccessibilityNodeInfoCompat.ACTION_CLICK) {
            header.listener().onTabPressed(window);
            return true;
        }
        if (action == ACTION_LEFT || action == ACTION_RIGHT) {
            header.listener().onTabMove(window, action == ACTION_LEFT ? -1 : 1);
            return true;
        }
        if (action == ACTION_DETACH) {
            header.listener().onTabDetach(window);
            return true;
        }
        return false;
    }

    /**
     * The window's moves a gesture makes (drag the pill, a gap handle, a Float), each an action of
     * its own, offered only where it acts ({@link TilingDesktop#windowMoves}).
     */
    private void addMoves(@NonNull AccessibilityNodeInfoCompat node, @NonNull TilingTabStrip header, long window) {
        List<WindowMove> moves = header.listener().windowMoves(window);
        for (int i = 0; i < moves.size() && i < ACTION_MOVE_MAX; i++) {
            node.addAction(new AccessibilityNodeInfoCompat.AccessibilityActionCompat(ACTION_MOVE_BASE + i,
                moves.get(i).label(mHost.getResources())));
        }
    }

    /** Runs move {@code index} of the window's list as offered, and says what it did. */
    @SuppressWarnings("deprecation")
    private boolean runMove(@NonNull TilingTabStrip header, long window, int index) {
        List<WindowMove> moves = header.listener().windowMoves(window);
        if (index < 0 || index >= moves.size()) return false;
        WindowMove move = moves.get(index);
        if (!header.listener().onWindowMove(window, move)) return false;
        mHost.announceForAccessibility(move.done(mHost.getResources()));
        return true;
    }

    private static int controlName(@NonNull TilingTabStrip.Button button, boolean maximised) {
        switch (button) {
            case MINIMISE: return R.string.tiling_header_minimise;
            case MAXIMISE: return maximised ? R.string.tiling_header_restore : R.string.tiling_header_maximise;
            case CLOSE: return R.string.tiling_header_close;
            case MORE:
            default: return R.string.tiling_header_more;
        }
    }

    private static int kindName(@NonNull WindowKind kind) {
        switch (kind) {
            case LINUX_APP: return R.string.control_bar_kind_linux_app;
            case DISPLAY: return R.string.control_bar_kind_display;
            case ASSISTANT: return R.string.control_bar_kind_assistant;
            case SHELL:
            default: return R.string.control_bar_kind_terminal;
        }
    }
}
