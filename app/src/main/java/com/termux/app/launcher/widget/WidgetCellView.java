package com.termux.app.launcher.widget;

import android.appwidget.AppWidgetHostView;
import android.content.Context;
import android.graphics.Canvas;
import android.content.res.Resources;
import android.os.Build;
import android.graphics.RectF;
import android.graphics.Path;
import android.graphics.Rect;
import android.os.SystemClock;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
import android.view.ViewParent;
import android.view.ViewTreeObserver;
import android.widget.EditText;
import android.widget.FrameLayout;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.view.ViewCompat;
import com.termux.app.haptics.Haptics;

/** Hard visual and hit boundary around one provider-owned host view. */
public final class WidgetCellView extends FrameLayout
        implements com.termux.app.chrome.CaptureStandIn.Routed {
    public enum DownRegion { LAUNCHER_GUTTER, NON_INTERACTIVE_PROVIDER,
        INTERACTIVE_PROVIDER, SCROLLING_PROVIDER }

    /**
     * Launcher-owned long-press handler. When the long press fires the provider's stream is
     * cancelled and the remainder of the gesture is delivered here as an edit drag, matching
     * standard launcher widget behavior (the provider must never treat it as a tap).
     */
    public interface LongPressListener {
        void onWidgetLongPress(float rawX, float rawY);
        default void onEditDragMove(float rawX, float rawY) { }
        default void onEditDragEnd(boolean canceled) { }
    }

    /** Focus relay for provider text editors, so the launcher can arrange the system IME. */
    public interface EditorFocusListener {
        /** @param editor the focused text-editor descendant, or null when it lost focus. */
        void onEditorFocusChanged(@Nullable View editor);
    }

    private final int gutter;
    private final int touchSlop;
    /** The Look's Corners in px, as the built-ins use; capped at the system radius by {@link WidgetCornerPolicy}. */
    private float cornerRadius;
    private final Path clipPath = new Path();
    private final RectF clipRect = new RectF();
    /** True when the provider's own background opted out of clipping; see {@link WidgetCornerPolicy}. */
    private boolean clipNothing;
    private boolean touchStreamAccepted;
    @Nullable private LongPressListener longPressListener;
    @Nullable private EditorFocusListener editorFocusListener;
    @Nullable private View focusedEditor;
    private final Runnable longPressFire = this::fireLongPress;
    private boolean longPressPending;
    /** Whether a pane corner may still claim the finger that is down; see {@link #setHoldExempt}. */
    private boolean holdExempt;
    private boolean streamTakenOver;
    private float longPressDownX, longPressDownY;
    private float lastRawX, lastRawY;

    public WidgetCellView(@NonNull Context context) {
        super(context);
        gutter = gutterPx(getResources());
        touchSlop = ViewConfiguration.get(context).getScaledTouchSlop();
        cornerRadius = lookRadius(context);
        setPadding(gutter, gutter, gutter, gutter);
        setClipChildren(true);
        setClipToPadding(true);
        setWillNotDraw(false);
        // Provider text inputs must be able to take tap focus; the cell never wants it itself.
        setDescendantFocusability(FOCUS_AFTER_DESCENDANTS);
        setFocusable(false);
    }

    public void setLongPressListener(@Nullable LongPressListener listener) {
        longPressListener = listener;
        if (listener == null) cancelLongPressWatch();
    }

    /**
     * A press that landed in one of the page's corner squares is the corner's to claim, so the
     * cell leaves the long press alone until the corner has given it back. The grid relays this
     * from the page's frame.
     */
    public void setHoldExempt(boolean exempt) {
        holdExempt = exempt;
        if (exempt) cancelLongPressWatch();
    }

    public void setEditorFocusListener(@Nullable EditorFocusListener listener) {
        editorFocusListener = listener;
    }

    /**
     * Focus loss has no per-subtree ancestor hook (clearChildFocus fires only on an explicit
     * clearFocus, not when focus moves to another subtree), so the cell watches the window's
     * global focus stream while attached. A text editor (an EditText or any view answering
     * onCheckIsTextEditor) is reported so the activity can hand it the system IME despite the
     * terminal's custom IME orchestration; leaving the subtree reports null.
     */
    private final ViewTreeObserver.OnGlobalFocusChangeListener globalFocusWatch =
        (oldFocus, newFocus) -> {
            boolean editor = newFocus != null && isDescendant(newFocus)
                && (newFocus instanceof EditText || newFocus.onCheckIsTextEditor());
            View next = editor ? newFocus : null;
            if (next != focusedEditor) {
                focusedEditor = next;
                if (editorFocusListener != null) editorFocusListener.onEditorFocusChanged(next);
            }
        };

    private boolean isDescendant(@NonNull View view) {
        ViewParent current = view.getParent();
        while (current != null) {
            if (current == this) return true;
            current = current.getParent();
        }
        return false;
    }

    @Override protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        getViewTreeObserver().addOnGlobalFocusChangeListener(globalFocusWatch);
        // The Look may have changed while this cell was off screen.
        cornerRadius = lookRadius(getContext());
        refreshCornerClip();
    }

    /**
     * The Look's Corners, fed by the page on its dress pass as the built-ins are, a Corners
     * slider's every tick included: the clip is re-cut in place, nothing is laid out. A feed of
     * the corner the cell already wears (within a quarter pixel) does nothing.
     */
    public void setLookCornerRadius(float radiusPx) {
        if (!com.termux.app.launcher.widget.builtin.BuiltinWidgetGlass.cornersMoved(cornerRadius,
                radiusPx)) {
            return;
        }
        cornerRadius = radiusPx;
        refreshCornerClip();
        invalidate();
    }

    /** The corner this cell clips at now, before {@link WidgetCornerPolicy} caps it; for tests. */
    @androidx.annotation.VisibleForTesting
    float cornerRadiusPx() { return cornerRadius; }

    @Override protected void onDetachedFromWindow() {
        getViewTreeObserver().removeOnGlobalFocusChangeListener(globalFocusWatch);
        if (focusedEditor != null) {
            focusedEditor = null;
            if (editorFocusListener != null) editorFocusListener.onEditorFocusChanged(null);
        }
        super.onDetachedFromWindow();
    }

    public void setContent(@NonNull View child) {
        removeAllViews();
        if (child.getParent() instanceof ViewGroup) ((ViewGroup) child.getParent()).removeView(child);
        addView(child, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));
        refreshCornerClip();
    }

    /** The gutter every cell keeps between its edge and the provider's view. */
    public static int gutterPx(@NonNull Resources resources) {
        return Math.max(1, Math.round(2f * resources.getDisplayMetrics().density));
    }

    /**
     * The width the provider really draws into. The framework's host view pads every widget on
     * its own ({@code AppWidgetHostView.setAppWidget}), and that padding is space the provider
     * never gets — so a size reported from the cell alone told wide widgets they had more room
     * than they did, and their edges went under the clip.
     */
    public int providerContentWidth() {
        int width = getWidth() - getPaddingLeft() - getPaddingRight();
        View content = getChildCount() == 1 ? getChildAt(0) : null;
        if (content instanceof AppWidgetHostView) {
            width -= content.getPaddingLeft() + content.getPaddingRight();
        }
        return Math.max(1, width);
    }

    /** The height the provider really draws into; see {@link #providerContentWidth()}. */
    public int providerContentHeight() {
        int height = getHeight() - getPaddingTop() - getPaddingBottom();
        View content = getChildCount() == 1 ? getChildAt(0) : null;
        if (content instanceof AppWidgetHostView) {
            height -= content.getPaddingTop() + content.getPaddingBottom();
        }
        return Math.max(1, height);
    }

    @NonNull public DownRegion classifyDown(float x, float y) {
        if (x < gutter || y < gutter || x >= getWidth() - gutter || y >= getHeight() - gutter) {
            return DownRegion.LAUNCHER_GUTTER;
        }
        View hit = findDeepest(this, x, y);
        if (hit == null || hit == this) return DownRegion.NON_INTERACTIVE_PROVIDER;
        View current = hit;
        boolean interactive = false;
        while (current != null && current != this) {
            if (ViewCompat.isNestedScrollingEnabled(current)) {
                return DownRegion.SCROLLING_PROVIDER;
            }
            interactive |= current.isClickable() || current.isLongClickable() || current.isFocusable();
            ViewParent parent = current.getParent();
            current = parent instanceof View ? (View) parent : null;
        }
        return interactive ? DownRegion.INTERACTIVE_PROVIDER : DownRegion.NON_INTERACTIVE_PROVIDER;
    }

    /**
     * The radius the platform hands widgets for their own backgrounds, so a widget that draws
     * its corners and one that does not end up the same shape; 16dp where the platform has no
     * say (before Android 12).
     */
    private static float systemWidgetRadius(@NonNull Context context) {
        float density = context.getResources().getDisplayMetrics().density;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            try {
                return context.getResources().getDimension(
                    android.R.dimen.system_app_widget_background_radius);
            } catch (Resources.NotFoundException ignored) {
                // Fall through to the fixed radius.
            }
        }
        return 16f * density;
    }

    /** The Look's Corners, or the system radius where the preferences cannot be read. */
    private static float lookRadius(@NonNull Context context) {
        try {
            return com.termux.app.launcher.widget.builtin.BuiltinWidgetStyle.lookCornerRadiusPx(context);
        } catch (RuntimeException e) {
            return systemWidgetRadius(context);
        }
    }

    @Override protected void onSizeChanged(int width, int height, int oldWidth, int oldHeight) {
        super.onSizeChanged(width, height, oldWidth, oldHeight);
        refreshCornerClip();
    }

    @Override protected void onLayout(boolean changed, int left, int top, int right, int bottom) {
        super.onLayout(changed, left, top, right, bottom);
        // The provider's own background child is only positioned once this layout pass has run;
        // onSizeChanged alone would miss a content swap or a reflow that keeps this cell's own
        // size the same.
        refreshCornerClip();
    }

    /**
     * Recomputes what this cell clips to: the provider's own {@code android:id/background} child
     * when there is one, nothing when that child has already opted itself out, or this cell's
     * whole rectangle when there is no such child to defer to. See {@link WidgetCornerPolicy}.
     */
    private void refreshCornerClip() {
        int width = getWidth(), height = getHeight();
        View content = getChildCount() == 1 ? getChildAt(0) : null;
        View background = content == null ? null
            : content.findViewById(android.R.id.background);
        WidgetCornerPolicy.BackgroundChild backgroundChild = background == null ? null
            : new WidgetCornerPolicy.BackgroundChild(background.getClipToOutline(),
                boundsRelativeToThis(background));
        WidgetCornerPolicy.Decision decision = WidgetCornerPolicy.decide(backgroundChild,
            new Rect(0, 0, width, height), cornerRadius, systemWidgetRadius(getContext()));
        clipNothing = decision.clip == null;
        if (clipNothing) {
            setClipBounds(null);
            return;
        }
        setClipBounds(new Rect(0, 0, width, height));
        clipRect.set(decision.clip);
        clipPath.reset();
        clipPath.addRoundRect(clipRect, decision.radius, decision.radius, Path.Direction.CW);
    }

    /** {@code view}'s bounds translated into this cell's own coordinate space. */
    @NonNull private Rect boundsRelativeToThis(@NonNull View view) {
        int left = 0, top = 0;
        View current = view;
        while (current != null && current != this) {
            left += current.getLeft();
            top += current.getTop();
            ViewParent parent = current.getParent();
            current = parent instanceof View ? (View) parent : null;
        }
        return new Rect(left, top, left + view.getWidth(), top + view.getHeight());
    }

    /** A page-layer capture draws a live slab in here as its still frame (CaptureStandIn). */
    @Override protected boolean drawChild(@NonNull Canvas canvas, @NonNull View child,
                                          long drawingTime) {
        if (com.termux.app.chrome.CaptureStandIn.drawChild(canvas, this, child)) return false;
        return super.drawChild(canvas, child, drawingTime);
    }

    @Override protected void dispatchDraw(@NonNull Canvas canvas) {
        if (clipNothing) {
            super.dispatchDraw(canvas);
            return;
        }
        int save = canvas.save();
        if (clipPath.isEmpty()) canvas.clipRect(0, 0, getWidth(), getHeight());
        else canvas.clipPath(clipPath);
        super.dispatchDraw(canvas);
        canvas.restoreToCount(save);
    }

    @Override public boolean dispatchTouchEvent(@NonNull MotionEvent event) {
        float x = event.getX(), y = event.getY();
        int action = event.getActionMasked();
        lastRawX = event.getRawX(); lastRawY = event.getRawY();
        if (streamTakenOver) {
            switch (action) {
                case MotionEvent.ACTION_MOVE:
                    if (longPressListener != null) {
                        longPressListener.onEditDragMove(event.getRawX(), event.getRawY());
                    }
                    break;
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL:
                    streamTakenOver = false;
                    touchStreamAccepted = false;
                    if (longPressListener != null) {
                        longPressListener.onEditDragEnd(action == MotionEvent.ACTION_CANCEL);
                    }
                    break;
                default:
                    break;
            }
            return true;
        }
        watchLongPress(event, action, x, y);
        if (action == MotionEvent.ACTION_DOWN) {
            touchStreamAccepted = x >= 0 && y >= 0 && x < getWidth() && y < getHeight();
            if (!touchStreamAccepted) return false;
        } else if (!touchStreamAccepted) {
            return false;
        }
        boolean handled = super.dispatchTouchEvent(event);
        // If the provider ignores DOWN, retain only this otherwise-unowned stream so its pending
        // long press can be cancelled on UP. A provider that accepted it keeps the normal result.
        if (longPressListener != null && touchStreamAccepted) handled = true;
        if (action == MotionEvent.ACTION_DOWN && !handled) touchStreamAccepted = false;
        if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
            touchStreamAccepted = false;
        }
        return handled;
    }

    private void watchLongPress(@NonNull MotionEvent event, int action, float x, float y) {
        if (longPressListener == null) return;
        switch (action) {
            case MotionEvent.ACTION_DOWN:
                longPressDownX = x; longPressDownY = y;
                if (holdExempt) break;
                longPressPending = true;
                postDelayed(longPressFire,
                    ViewConfiguration.getLongPressTimeout());
                break;
            case MotionEvent.ACTION_MOVE:
                if (longPressPending && Math.hypot(x - longPressDownX, y - longPressDownY)
                    > touchSlop) cancelLongPressWatch();
                break;
            case MotionEvent.ACTION_POINTER_DOWN:
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                cancelLongPressWatch();
                break;
        }
    }

    private void cancelLongPressWatch() {
        longPressPending = false;
        removeCallbacks(longPressFire);
    }

    private void fireLongPress() {
        if (!longPressPending || longPressListener == null) return;
        longPressPending = false;
        // Takeover: the provider's stream ends with CANCEL so its click/long-click can never
        // fire; the rest of this gesture belongs to the launcher as an edit drag.
        streamTakenOver = true;
        long now = SystemClock.uptimeMillis();
        MotionEvent cancel = MotionEvent.obtain(now, now, MotionEvent.ACTION_CANCEL,
            longPressDownX, longPressDownY, 0);
        super.dispatchTouchEvent(cancel);
        cancel.recycle();
        Haptics.tick(this, HapticFeedbackConstants.LONG_PRESS);
        longPressListener.onWidgetLongPress(lastRawX, lastRawY);
    }

    private static View findDeepest(View view, float x, float y) {
        if (!(view instanceof ViewGroup)) return view;
        ViewGroup group = (ViewGroup) view;
        for (int i = group.getChildCount() - 1; i >= 0; i--) {
            View child = group.getChildAt(i);
            float cx = x - child.getLeft() + child.getScrollX();
            float cy = y - child.getTop() + child.getScrollY();
            if (child.getVisibility() == VISIBLE && cx >= 0 && cy >= 0
                && cx < child.getWidth() && cy < child.getHeight()) {
                return findDeepest(child, cx, cy);
            }
        }
        return view;
    }
}
