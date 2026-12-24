package com.termux.app.controlbar;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Rect;
import android.os.Bundle;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.graphics.ColorUtils;
import androidx.core.view.ViewCompat;
import androidx.core.view.accessibility.AccessibilityNodeInfoCompat;
import androidx.customview.widget.ExploreByTouchHelper;

import com.termux.R;
import com.termux.app.chrome.surface.PhysicalSurface;
import com.termux.app.chrome.surface.PhysicalSurfaceViews;
import com.termux.app.tiling.desktop.PanePill;

import java.util.Arrays;
import java.util.List;

/**
 * The minimised panes' pills above the Dock ({@link MinimisedPills}): each pane's titlebar pill in
 * its own colour; a tap on one, or a pull up from it, brings that pane back. A touch beside the
 * pills is not taken, so what stands under the band (Home's grabber, a pane) still gets it. Laid
 * out once along the host's bottom; the Dock moves it by its translation as it rides.
 */
@SuppressLint("ViewConstructor")
public final class MinimisedPillsView extends View {

    /** A pill was tapped: its pane comes back. */
    public interface Listener {
        void onPill(long paneId);
    }

    @NonNull private final Listener mListener;
    @NonNull private final Paint mPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    @NonNull private final PhysicalSurface.Spec mSpec;
    private final float mDensity;
    private final int mSlop;
    @NonNull private long[] mIds = new long[0];
    @NonNull private int[] mColours = new int[0];
    @NonNull private String[] mNames = new String[0];
    @NonNull private final Accessibility mAccessibility = new Accessibility(this);
    @NonNull private final float[] mPill = new float[4];
    /** The slot pressed, or -1. */
    private int mPressed = -1;
    private float mDownX;
    private float mDownY;
    private boolean mHidden;

    public MinimisedPillsView(@NonNull Context context, @NonNull Listener listener) {
        super(context);
        mListener = listener;
        mDensity = context.getResources().getDisplayMetrics().density;
        mSlop = ViewConfiguration.get(context).getScaledTouchSlop();
        mSpec = PhysicalSurfaceViews.spec(context, PhysicalSurface.Level.RAISED);
        setVisibility(GONE);
        setContentDescription(context.getString(R.string.minimised_pills_description));
        ViewCompat.setAccessibilityDelegate(this, mAccessibility);
        // The helper makes this focusable: Android's own highlight would grey the whole row.
        setDefaultFocusHighlightEnabled(false);
    }

    /**
     * The pills, one per pane of {@code ids} in its colour from {@code colours}, read out by its
     * pane's name from {@code names}; shown only while there is one. Redraws only when they changed.
     */
    public void setPills(@NonNull long[] ids, @NonNull int[] colours, @NonNull String[] names) {
        if (Arrays.equals(ids, mIds) && Arrays.equals(colours, mColours) && Arrays.equals(names, mNames)) return;
        mIds = ids.clone();
        mColours = colours.clone();
        mNames = names.clone();
        mAccessibility.invalidateRoot();
        mPressed = -1;
        syncVisibility();
        invalidate();
    }

    /**
     * The pills draw nothing ({@code hidden}) while what hides the Dock stands over their place
     * (the drawer's sheet, the palette), or show again; they keep their layout.
     */
    public void setHidden(boolean hidden) {
        if (mHidden == hidden) return;
        mHidden = hidden;
        syncVisibility();
    }

    private void syncVisibility() {
        int visibility = mIds.length == 0 ? GONE : mHidden ? INVISIBLE : VISIBLE;
        if (getVisibility() != visibility) setVisibility(visibility);
    }

    /** Whether a pill is waiting. */
    public boolean hasPills() {
        return mIds.length > 0;
    }

    /** The pills' ids, for tests. */
    @NonNull
    long[] ids() {
        return mIds.clone();
    }

    private int shownCount() {
        return MinimisedPills.fitting(mIds.length, getWidth(), mDensity);
    }

    @Override
    protected void onDraw(@NonNull Canvas canvas) {
        int count = shownCount();
        for (int i = 0; i < count; i++) {
            MinimisedPills.pill(i, count, getWidth(), getHeight(), mDensity, mPill);
            boolean pressed = i == mPressed;
            int fill = ColorUtils.setAlphaComponent(mColours[i], 0xFF);
            PanePill.draw(canvas, mPill[0], mPill[1], mPill[2], mPill[3], fill, pressed, mSpec,
                mDensity, mPaint);
        }
    }

    @Override
    protected boolean dispatchHoverEvent(@NonNull MotionEvent event) {
        return mAccessibility.dispatchHoverEvent(event) || super.dispatchHoverEvent(event);
    }

    @SuppressLint("ClickableViewAccessibility")
    @Override
    public boolean onTouchEvent(@NonNull MotionEvent event) {
        int count = shownCount();
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN: {
                int slot = MinimisedPills.slotAt(event.getX(), count, getWidth(), mDensity);
                // Beside the pills the touch goes on to what stands under the band.
                if (slot < 0) return false;
                mPressed = slot;
                mDownX = event.getX();
                mDownY = event.getY();
                invalidate();
                return true;
            }
            case MotionEvent.ACTION_MOVE: {
                if (mPressed < 0) return false;
                // A pull up brings it back at once; a slide sideways lets it go.
                if (mDownY - event.getY() > mSlop * 2) {
                    bringBack();
                } else if (Math.abs(event.getX() - mDownX) > mSlop * 2) {
                    mPressed = -1;
                    invalidate();
                }
                return true;
            }
            case MotionEvent.ACTION_UP:
                if (mPressed >= 0) {
                    performClick();
                    bringBack();
                }
                return true;
            case MotionEvent.ACTION_CANCEL:
                mPressed = -1;
                invalidate();
                return true;
            default:
                return mPressed >= 0;
        }
    }

    @Override
    public boolean performClick() {
        return super.performClick();
    }

    private void bringBack() {
        int slot = mPressed;
        mPressed = -1;
        invalidate();
        if (slot >= 0 && slot < mIds.length) mListener.onPill(mIds[slot]);
    }

    /** Each pill is a node a screen reader can step to and tap, named after its pane. */
    private final class Accessibility extends ExploreByTouchHelper {
        Accessibility(@NonNull View host) {
            super(host);
        }

        @Override protected int getVirtualViewAt(float x, float y) {
            int slot = MinimisedPills.slotAt(x, shownCount(), getWidth(), mDensity);
            return slot >= 0 ? slot : INVALID_ID;
        }

        @Override protected void getVisibleVirtualViews(List<Integer> ids) {
            for (int i = 0; i < shownCount(); i++) ids.add(i);
        }

        @Override protected void onPopulateNodeForVirtualView(int id,
                                                              @NonNull AccessibilityNodeInfoCompat node) {
            String name = id < mNames.length ? mNames[id] : "";
            node.setContentDescription(getContext().getString(R.string.minimised_pill_description, name));
            int count = shownCount();
            float left = MinimisedPills.slotLeft(id, Math.max(1, count), getWidth(), mDensity);
            node.setBoundsInParent(new Rect(Math.round(left), 0,
                Math.round(left + MinimisedPills.SLOT_DP * mDensity), getHeight()));
            node.addAction(AccessibilityNodeInfoCompat.ACTION_CLICK);
        }

        @Override protected boolean onPerformActionForVirtualView(int id, int action,
                                                                  @Nullable Bundle arguments) {
            if (action != AccessibilityNodeInfoCompat.ACTION_CLICK || id < 0 || id >= mIds.length) return false;
            mListener.onPill(mIds[id]);
            return true;
        }
    }
}
