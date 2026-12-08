package com.termux.app.editmode;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Rect;
import android.graphics.RectF;
import android.os.Bundle;
import android.view.MotionEvent;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.view.ViewCompat;
import androidx.core.view.accessibility.AccessibilityNodeInfoCompat;
import androidx.customview.widget.ExploreByTouchHelper;

import java.util.ArrayList;
import java.util.List;

/**
 * The miniature's surfaces for TalkBack: while the desktop is drawn scaled its own views are hidden
 * from accessibility (their bounds are the full-size ones), and this view, over the miniature,
 * offers each named surface (the Dock, the status row, the keyboard, each window and widget, Home,
 * the wallpaper) as a node at the box the miniature draws it in; a click selects it. It takes no
 * touch of its own: presses go to the views under it.
 */
@SuppressLint("ViewConstructor")
final class MiniatureTargetsView extends View {

    /** One named surface: its thing id, its name, and its box in this view's px. */
    static final class Target {
        @NonNull final String id;
        @NonNull final String name;
        @NonNull final RectF box = new RectF();

        Target(@NonNull String id, @NonNull String name) {
            this.id = id;
            this.name = name;
        }
    }

    /** Where the targets come from and where a click goes. */
    interface Source {
        /** Fills {@code out} with the surfaces as the miniature draws them, in {@code view}'s px. */
        void targets(@NonNull View view, @NonNull List<Target> out);

        /** Selects thing {@code id}. */
        void select(@NonNull String id);
    }

    @NonNull private final Source mSource;
    @NonNull private final List<Target> mTargets = new ArrayList<>();
    @NonNull private final Helper mHelper;

    MiniatureTargetsView(@NonNull Context context, @NonNull Source source) {
        super(context);
        mSource = source;
        mHelper = new Helper(this);
        ViewCompat.setAccessibilityDelegate(this, mHelper);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_YES);
    }

    /** The miniature moved or the things changed: the nodes are read again. */
    void refresh() {
        mHelper.invalidateRoot();
    }

    @Override
    protected boolean dispatchHoverEvent(@NonNull MotionEvent event) {
        return mHelper.dispatchHoverEvent(event) || super.dispatchHoverEvent(event);
    }

    @SuppressLint("ClickableViewAccessibility")
    @Override
    public boolean onTouchEvent(@NonNull MotionEvent event) {
        return false;
    }

    /** The targets as read now, for a test. */
    @NonNull
    List<Target> targets() {
        read();
        return mTargets;
    }

    private void read() {
        mTargets.clear();
        mSource.targets(this, mTargets);
    }

    private final class Helper extends ExploreByTouchHelper {
        @NonNull private final Rect mRect = new Rect();

        Helper(@NonNull View host) {
            super(host);
        }

        boolean click(int id) {
            return onPerformActionForVirtualView(id, AccessibilityNodeInfoCompat.ACTION_CLICK, null);
        }

        @Override
        protected int getVirtualViewAt(float x, float y) {
            read();
            // The smallest box under the point: a widget or a window before Home or the wallpaper.
            int found = INVALID_ID;
            float area = Float.MAX_VALUE;
            for (int i = 0; i < mTargets.size(); i++) {
                RectF box = mTargets.get(i).box;
                if (!box.contains(x, y)) continue;
                float a = box.width() * box.height();
                if (a < area) {
                    area = a;
                    found = i;
                }
            }
            return found;
        }

        @Override
        protected void getVisibleVirtualViews(@NonNull List<Integer> ids) {
            read();
            for (int i = 0; i < mTargets.size(); i++) ids.add(i);
        }

        @Override
        protected void onPopulateNodeForVirtualView(int id, @NonNull AccessibilityNodeInfoCompat node) {
            Target target = id >= 0 && id < mTargets.size() ? mTargets.get(id) : null;
            if (target == null) {
                node.setContentDescription("");
                node.setBoundsInParent(new Rect());
                return;
            }
            node.setContentDescription(target.name);
            target.box.roundOut(mRect);
            node.setBoundsInParent(mRect);
            node.addAction(AccessibilityNodeInfoCompat.ACTION_CLICK);
            node.setClickable(true);
        }

        @Override
        protected boolean onPerformActionForVirtualView(int id, int action, @Nullable Bundle arguments) {
            if (action != AccessibilityNodeInfoCompat.ACTION_CLICK || id < 0 || id >= mTargets.size()) return false;
            mSource.select(mTargets.get(id).id);
            invalidateVirtualView(id);
            return true;
        }
    }

    /** Clicks target {@code index} as TalkBack would, for a test. */
    boolean clickTarget(int index) {
        read();
        return mHelper.click(index);
    }
}
