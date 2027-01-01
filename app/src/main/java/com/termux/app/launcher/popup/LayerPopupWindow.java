package com.termux.app.launcher.popup;

import android.annotation.SuppressLint;
import android.app.Activity;
import android.app.Application;
import android.content.Context;
import android.content.ContextWrapper;
import android.content.res.Configuration;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewParent;
import android.view.inputmethod.InputMethodManager;
import android.widget.FrameLayout;
import android.widget.PopupWindow;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.VisibleForTesting;

import com.termux.R;
import com.termux.app.window.WindowLayers;

/**
 * A {@link PopupWindow} that is not a window: under Trmx a launcher popup stands in the
 * {@link PopupGlassPolicy#LAYER} host of the launcher's own window, so the glass recorder reaches
 * what is beneath it (windows, the Dock, icons) and its glass is Live ({@link PopupGlass}). Every
 * caller keeps the {@code PopupWindow} it already drives (show, update, dismiss, the dismiss
 * listener, the touch interceptor, focusable and touchable); this class answers those calls with a
 * view in the layer instead of a window.
 *
 * <p>What a window did, it does here:</p>
 * <ul>
 *   <li><b>Place</b>: {@link #showAtLocation} and {@link #update} take the window's coordinates, as
 *   a popup's do; a move is the card's translation, never a layout. {@link #showAsDropDown} stands
 *   below its anchor.</li>
 *   <li><b>Touch</b>: a touch on the card is the card's. A touch elsewhere, on a popup that is not
 *   focusable, goes on to what is beneath, and an outside-touchable popup is told of it as
 *   {@link MotionEvent#ACTION_OUTSIDE} (its interceptor first, then dismissed). A focusable popup
 *   is modal: a press outside it is its own, and dismisses it, but for one it leaves to what is
 *   beneath ({@link #setBeneath}).</li>
 *   <li><b>Focus and keys</b>: the card's views take focus only while the popup is focusable; Back
 *   dismisses a focused popup. On dismissal the keyboard an editor in it raised goes and the focus
 *   goes back to the view that had it.</li>
 *   <li><b>Motion</b>: unless the caller animates the card itself (animation style 0), it fades in
 *   and out as the popup window did.</li>
 *   <li><b>Cleanup</b>: dismissal removes the card from the layer on every path: a caller's
 *   {@link #dismiss}, the activity pausing, a configuration change, and the window going away
 *   (which also tells the dismiss listener).</li>
 * </ul>
 */
public final class LayerPopupWindow extends PopupWindow {

    /** The fade a popup window gave a popup without its own motion. */
    static final long ENTER_MS = 150L;
    static final long EXIT_MS = 100L;

    private static final int GESTURE_NONE = 0;
    private static final int GESTURE_INSIDE = 1;
    private static final int GESTURE_SWALLOWED = 2;

    @NonNull private final View mOwner;
    /** The registry {@link #attach} added this popup to; {@link #finish} removes from the same one. */
    @Nullable private LayerPopups mRegistry;
    @NonNull private final Frame mFrame;
    @NonNull private final FrameLayout mSlot;
    @Nullable private OnDismissListener mDismissListener;
    @Nullable private View.OnTouchListener mInterceptor;
    private boolean mShowing;
    private int mGesture = GESTURE_NONE;
    private boolean mDispatching;
    /** Set while the window walks the frame's tree (detach, configuration): no removal inside it. */
    private boolean mInWalk;
    @Nullable private static Handler sMain;
    @Nullable private View mFocusBefore;
    @Nullable private Activity mActivity;
    @Nullable private Application.ActivityLifecycleCallbacks mLifecycle;
    private final int[] mAt = new int[2];
    /** The down an outside touch was last told for, so the window's ask and the frame's never repeat it. */
    private long mOutsideDownTime = -1L;
    @Nullable private Runnable mOnImeMoved;
    @Nullable private PressTest mBeneath;
    @Nullable private java.util.function.BooleanSupplier mOnBack;

    /** Asked of a press at a point of the screen. */
    public interface PressTest {
        boolean at(float rawX, float rawY);
    }

    /**
     * @param owner a view in the launcher's window (the popup's host): the layer is found through
     *              its window
     */
    public LayerPopupWindow(@NonNull View owner, @Nullable View content, int width, int height) {
        super(owner.getContext());
        mOwner = owner;
        setWidth(width);
        setHeight(height);
        if (content != null) setContentView(content);
        Context context = owner.getContext();
        mFrame = new Frame(context);
        mFrame.setClipChildren(false);
        mFrame.setClipToPadding(false);
        mSlot = new FrameLayout(context);
        mSlot.setClipChildren(false);
        mSlot.setClipToPadding(false);
    }

    /** The card's holder in the layer, for tests. */
    @VisibleForTesting
    @NonNull
    View slotForTest() {
        return mSlot;
    }

    // ------------------------------------------------------------------ state

    @Override
    public boolean isShowing() {
        return mShowing;
    }

    @Override
    public void setOnDismissListener(@Nullable OnDismissListener listener) {
        super.setOnDismissListener(listener);
        mDismissListener = listener;
    }

    @Override
    public void setTouchInterceptor(@Nullable View.OnTouchListener interceptor) {
        super.setTouchInterceptor(interceptor);
        mInterceptor = interceptor;
    }

    /**
     * Runs {@code relayout} whenever the system keyboard comes, goes or changes height while the
     * popup shows ({@link LayerPopups#onImeMoved}): the popup places itself against the frame the
     * keyboard leaves. Null for none.
     */
    public void setOnImeMoved(@Nullable Runnable relayout) {
        mOnImeMoved = relayout;
    }

    /**
     * Presses that a focusable popup leaves to what is beneath it: those on the launcher's own keyboard while it types
     * into the popup's field. Any other press outside the card closes it still. Null for none.
     */
    public void setBeneath(@Nullable PressTest beneath) {
        mBeneath = beneath;
    }

    /** Asked before Back closes the popup: true when it had a step of its own to take. Null for none. */
    public void setOnBack(@Nullable java.util.function.BooleanSupplier step) {
        mOnBack = step;
    }

    /** Back is this popup's: a step in it, or it closes. */
    void back() {
        if (mOnBack == null || !mOnBack.getAsBoolean()) dismiss();
    }

    /** Whether a press there, off the card, is what is beneath's, though the popup is focusable. */
    boolean leaves(float rawX, float rawY) {
        PressTest beneath = mBeneath;
        return beneath != null && beneath.at(rawX, rawY);
    }

    void imeMoved() {
        Runnable relayout = mOnImeMoved;
        if (mShowing && relayout != null) relayout.run();
    }

    // ------------------------------------------------------------------ showing

    @Override
    public void showAtLocation(@NonNull View parent, int gravity, int x, int y) {
        if (mShowing) return;
        View content = getContentView();
        ViewGroup host = WindowLayers.host(parent.getRootView()::findViewById, PopupGlassPolicy.LAYER);
        if (content == null || host == null) return;
        attach(host, content);
        placeByGravity(gravity, x, y);
        enter();
    }

    @Override
    public void showAsDropDown(@NonNull View anchor) {
        showAsDropDown(anchor, 0, 0);
    }

    @Override
    public void showAsDropDown(@NonNull View anchor, int xoff, int yoff) {
        showAsDropDown(anchor, xoff, yoff, Gravity.TOP | Gravity.START);
    }

    @Override
    public void showAsDropDown(@NonNull View anchor, int xoff, int yoff, int gravity) {
        if (mShowing) return;
        View content = getContentView();
        ViewGroup host = WindowLayers.host(anchor.getRootView()::findViewById, PopupGlassPolicy.LAYER);
        if (content == null || host == null) return;
        attach(host, content);
        dropBelow(anchor, xoff, yoff, gravity);
        enter();
    }

    private void attach(@NonNull ViewGroup host, @NonNull View content) {
        ViewParent old = content.getParent();
        if (old instanceof ViewGroup && old != mSlot) ((ViewGroup) old).removeView(content);
        if (content.getParent() == null) {
            mSlot.addView(content, new FrameLayout.LayoutParams(
                getWidth() < 0 ? ViewGroup.LayoutParams.WRAP_CONTENT : ViewGroup.LayoutParams.MATCH_PARENT,
                getHeight() < 0 ? ViewGroup.LayoutParams.WRAP_CONTENT : ViewGroup.LayoutParams.MATCH_PARENT));
        }
        mSlot.setBackground(getBackground());
        mFrame.animate().cancel();
        mFrame.setAlpha(1f);
        if (mSlot.getParent() == null) {
            mFrame.addView(mSlot, new FrameLayout.LayoutParams(slotSize(getWidth()), slotSize(getHeight()),
                Gravity.TOP | Gravity.LEFT));
        } else {
            applySize(getWidth(), getHeight());
        }
        ViewParent was = mFrame.getParent();
        if (was instanceof ViewGroup && was != host) ((ViewGroup) was).removeView(mFrame);
        if (mFrame.getParent() == null) {
            int at = insertIndex(host);
            host.addView(mFrame, at, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        }
        mFrame.setVisibility(View.VISIBLE);
        mShowing = true;
        mGesture = GESTURE_NONE;
        applyFocusability();
        watchLifecycle();
        LayerPopups popups = LayerPopups.of(mOwner);
        mRegistry = popups;
        if (popups != null) popups.add(this);
        announceIfModal();
    }

    /**
     * Where a popup joins its layer: on top of everything there (-1, appended), except that the
     * rename chip, when it is the last child, stays over the popup (a rename started in the popup
     * stands over it). A view added after the chip (Overview) is below the popup. The order is
     * fixed when the popup shows: a view added to the layer later stands over it.
     */
    static int insertIndex(@NonNull ViewGroup host) {
        View chip = host.findViewById(R.id.terminal_rename_chip_host);
        if (chip == null || chip.getParent() != host) return -1;
        int index = host.indexOfChild(chip);
        return index == host.getChildCount() - 1 ? index : -1;
    }

    private void enter() {
        if (getAnimationStyle() == 0) return;
        // The frame, so a dim behind the card comes and goes with it.
        mFrame.setAlpha(0f);
        mFrame.animate().alpha(1f).setDuration(ENTER_MS).start();
    }

    private static int slotSize(int size) {
        return size < 0 ? ViewGroup.LayoutParams.WRAP_CONTENT : size;
    }

    /** Places the card from a popup's gravity and offsets, in the window's coordinates. */
    private void placeByGravity(int gravity, int x, int y) {
        View root = mFrame.getRootView();
        int windowW = root != null && root.getWidth() > 0 ? root.getWidth()
            : mOwner.getResources().getDisplayMetrics().widthPixels;
        int windowH = root != null && root.getHeight() > 0 ? root.getHeight()
            : mOwner.getResources().getDisplayMetrics().heightPixels;
        int w = cardWidth();
        int h = cardHeight();
        int absolute = Gravity.getAbsoluteGravity(gravity, mOwner.getLayoutDirection());
        int left;
        switch (absolute & Gravity.HORIZONTAL_GRAVITY_MASK) {
            case Gravity.RIGHT: left = windowW - w - x; break;
            case Gravity.CENTER_HORIZONTAL: left = (windowW - w) / 2 + x; break;
            default: left = x; break;
        }
        int top;
        switch (absolute & Gravity.VERTICAL_GRAVITY_MASK) {
            case Gravity.BOTTOM: top = windowH - h - y; break;
            case Gravity.CENTER_VERTICAL: top = (windowH - h) / 2 + y; break;
            default: top = y; break;
        }
        moveTo(left, top);
    }

    private void dropBelow(@NonNull View anchor, int xoff, int yoff, int gravity) {
        anchor.getLocationInWindow(mAt);
        int absolute = Gravity.getAbsoluteGravity(gravity, anchor.getLayoutDirection());
        int left = (absolute & Gravity.HORIZONTAL_GRAVITY_MASK) == Gravity.RIGHT
            ? mAt[0] + anchor.getWidth() - cardWidth() + xoff : mAt[0] + xoff;
        moveTo(left, mAt[1] + anchor.getHeight() + yoff);
    }

    /** The card's width: as set, or measured when it wraps its content. */
    private int cardWidth() {
        if (getWidth() >= 0) return getWidth();
        measureCard();
        return mSlot.getMeasuredWidth();
    }

    private int cardHeight() {
        if (getHeight() >= 0) return getHeight();
        measureCard();
        return mSlot.getMeasuredHeight();
    }

    private void measureCard() {
        View root = mFrame.getRootView();
        int w = root != null && root.getWidth() > 0 ? root.getWidth()
            : mOwner.getResources().getDisplayMetrics().widthPixels;
        int h = root != null && root.getHeight() > 0 ? root.getHeight()
            : mOwner.getResources().getDisplayMetrics().heightPixels;
        mSlot.measure(spec(getWidth(), w), spec(getHeight(), h));
    }

    private static int spec(int size, int room) {
        return size >= 0 ? View.MeasureSpec.makeMeasureSpec(size, View.MeasureSpec.EXACTLY)
            : View.MeasureSpec.makeMeasureSpec(room, View.MeasureSpec.AT_MOST);
    }

    /** Stands the card at {@code (windowX, windowY)} of the window: a translation, no layout. */
    private void moveTo(int windowX, int windowY) {
        mFrame.getLocationInWindow(mAt);
        ViewParent parent = mFrame.getParent();
        if (!mFrame.isAttachedToWindow() && parent instanceof View) {
            // Not attached yet: the frame fills its host, so it stands where the host does.
            ((View) parent).getLocationInWindow(mAt);
        }
        float x = windowX - mAt[0];
        float y = windowY - mAt[1];
        if (mSlot.getTranslationX() != x) mSlot.setTranslationX(x);
        if (mSlot.getTranslationY() != y) mSlot.setTranslationY(y);
    }

    // ------------------------------------------------------------------ updating

    @Override
    public void update() {
        if (!mShowing) return;
        if (!isTouchable()) cancelGesture();
        applyFocusability();
    }

    @Override
    public void update(int width, int height) {
        if (width >= 0) setWidth(width);
        if (height >= 0) setHeight(height);
        if (mShowing) applySize(getWidth(), getHeight());
    }

    @Override
    public void update(int x, int y, int width, int height) {
        update(x, y, width, height, false);
    }

    @Override
    public void update(int x, int y, int width, int height, boolean force) {
        if (width >= 0) setWidth(width);
        if (height >= 0) setHeight(height);
        if (!mShowing) return;
        applySize(getWidth(), getHeight());
        moveTo(x, y);
        applyFocusability();
    }

    @Override
    public void update(@NonNull View anchor, int width, int height) {
        update(anchor, 0, 0, width, height);
    }

    @Override
    public void update(@NonNull View anchor, int xoff, int yoff, int width, int height) {
        if (width >= 0) setWidth(width);
        if (height >= 0) setHeight(height);
        if (!mShowing) return;
        applySize(getWidth(), getHeight());
        dropBelow(anchor, xoff, yoff, Gravity.TOP | Gravity.START);
    }

    /** Resizes the card only when its size changed: a layout only then. */
    private void applySize(int width, int height) {
        ViewGroup.LayoutParams params = mSlot.getLayoutParams();
        if (params == null) return;
        int w = slotSize(width);
        int h = slotSize(height);
        if (params.width == w && params.height == h) return;
        params.width = w;
        params.height = h;
        mSlot.setLayoutParams(params);
    }

    private void applyFocusability() {
        int want = isFocusable() ? ViewGroup.FOCUS_AFTER_DESCENDANTS
            : ViewGroup.FOCUS_BLOCK_DESCENDANTS;
        if (want == ViewGroup.FOCUS_AFTER_DESCENDANTS && mFocusBefore == null) {
            View root = mOwner.getRootView();
            View focused = root == null ? null : root.findFocus();
            if (focused != null && !isInCard(focused)) mFocusBefore = focused;
        }
        if (mFrame.getDescendantFocusability() != want) mFrame.setDescendantFocusability(want);
        boolean focusable = want == ViewGroup.FOCUS_AFTER_DESCENDANTS;
        if (mFrame.isFocusableInTouchMode() != focusable) {
            mFrame.setFocusable(focusable);
            mFrame.setFocusableInTouchMode(focusable);
        }
        // A focusable popup holds the window's focus, so its keys and Back reach it.
        if (focusable && !mFrame.hasFocus()) mFrame.requestFocus();
    }

    /** A gesture the card was taking ends with a cancel: it stopped being touchable mid-stream. */
    private void cancelGesture() {
        if (mGesture != GESTURE_INSIDE) return;
        mGesture = GESTURE_NONE;
        long now = android.os.SystemClock.uptimeMillis();
        MotionEvent cancel = MotionEvent.obtain(now, now, MotionEvent.ACTION_CANCEL, 0f, 0f, 0);
        mSlot.dispatchTouchEvent(cancel);
        cancel.recycle();
    }

    /** A modal popup tells a screen reader it opened, as a window's pane would. */
    private void announceIfModal() {
        if (!isFocusable()) return;
        View content = getContentView();
        CharSequence title = content == null ? null
            : androidx.core.view.ViewCompat.getAccessibilityPaneTitle(content);
        if (title == null) title = mOwner.getResources().getString(R.string.layer_popup_a11y_pane);
        androidx.core.view.ViewCompat.setAccessibilityPaneTitle(mFrame, title);
        mFrame.announceForAccessibility(title);
    }

    private boolean isInCard(@NonNull View view) {
        ViewParent at = view.getParent();
        while (at != null) {
            if (at == mFrame) return true;
            at = at.getParent();
        }
        return false;
    }

    // ------------------------------------------------------------------ dismissing

    @Override
    public void dismiss() {
        if (!mShowing) return;
        finish(true);
    }

    /** Takes the card away: out of the layer, focus and keyboard given back, the listener told. */
    private void finish(boolean animate) {
        mShowing = false;
        mGesture = GESTURE_NONE;
        unwatchLifecycle();
        LayerPopups popups = mRegistry;
        mRegistry = null;
        if (popups != null) popups.remove(this);
        giveBackFocus();
        if (animate && getAnimationStyle() != 0 && mFrame.isAttachedToWindow()) {
            mFrame.animate().cancel();
            mFrame.animate().alpha(0f).setDuration(EXIT_MS).withEndAction(this::removeFrame).start();
        } else {
            removeFrame();
        }
        OnDismissListener listener = mDismissListener;
        if (listener != null) listener.onDismiss();
    }

    private void removeFrame() {
        if (mShowing) return;   // shown again while the exit ran
        ViewParent parent = mFrame.getParent();
        if (!(parent instanceof ViewGroup)) return;
        if (mDispatching || mInWalk) {
            // Never from inside the frame's own dispatch or a walk of its host's children: once
            // they return. A handler of its own, so a detached frame still goes.
            mFrame.setVisibility(View.INVISIBLE);
            if (sMain == null) sMain = new Handler(Looper.getMainLooper());
            sMain.post(this::removeFrame);
            return;
        }
        mFrame.animate().cancel();
        ((ViewGroup) parent).removeView(mFrame);
        mFrame.setVisibility(View.VISIBLE);
    }

    private void giveBackFocus() {
        View before = mFocusBefore;
        mFocusBefore = null;
        if (!mFrame.hasFocus()) {
            mFrame.setDescendantFocusability(ViewGroup.FOCUS_BLOCK_DESCENDANTS);
            return;
        }
        View focused = mFrame.findFocus();
        if (focused != null && focused.onCheckIsTextEditor()) {
            InputMethodManager imm = (InputMethodManager)
                mOwner.getContext().getSystemService(Context.INPUT_METHOD_SERVICE);
            if (imm != null) imm.hideSoftInputFromWindow(focused.getWindowToken(), 0);
        }
        // Blocked first, so the cleared focus is not handed straight back to a view in the card.
        mFrame.setDescendantFocusability(ViewGroup.FOCUS_BLOCK_DESCENDANTS);
        if (focused != null) focused.clearFocus();
        if (mFrame.isFocused()) mFrame.clearFocus();
        if (before != null && before.isAttachedToWindow()) before.requestFocus();
    }

    // ------------------------------------------------------------------ lifecycle

    private void watchLifecycle() {
        if (mLifecycle != null) return;
        Activity activity = activityOf(mOwner.getContext());
        if (activity == null) return;
        mActivity = activity;
        mLifecycle = new Application.ActivityLifecycleCallbacks() {
            @Override public void onActivityPaused(@NonNull Activity a) {
                if (a == mActivity) dismissNow();
            }
            @Override public void onActivityDestroyed(@NonNull Activity a) {
                if (a == mActivity) dismissNow();
            }
            @Override public void onActivityCreated(@NonNull Activity a, @Nullable Bundle b) { }
            @Override public void onActivityStarted(@NonNull Activity a) { }
            @Override public void onActivityResumed(@NonNull Activity a) { }
            @Override public void onActivityStopped(@NonNull Activity a) { }
            @Override public void onActivitySaveInstanceState(@NonNull Activity a, @NonNull Bundle b) { }
        };
        activity.getApplication().registerActivityLifecycleCallbacks(mLifecycle);
    }

    private void unwatchLifecycle() {
        Application.ActivityLifecycleCallbacks callbacks = mLifecycle;
        Activity activity = mActivity;
        mLifecycle = null;
        mActivity = null;
        if (callbacks != null && activity != null) {
            activity.getApplication().unregisterActivityLifecycleCallbacks(callbacks);
        }
    }

    /** Gone at once, no exit motion: the activity pausing, the configuration changing. */
    void dismissNow() {
        if (mShowing) finish(false);
    }

    @Nullable
    private static Activity activityOf(@Nullable Context context) {
        Context at = context;
        while (at instanceof ContextWrapper) {
            if (at instanceof Activity) return (Activity) at;
            Context base = ((ContextWrapper) at).getBaseContext();
            if (base == at) break;
            at = base;
        }
        return null;
    }

    // ------------------------------------------------------------------ touch

    /** Whether {@code (x, y)}, in the frame, is on the card. */
    private boolean onCard(float x, float y) {
        float left = mSlot.getX();
        float top = mSlot.getY();
        return x >= left && x < left + mSlot.getWidth() && y >= top && y < top + mSlot.getHeight();
    }

    /** Whether {@code (x, y)} of the window is on the card. */
    boolean onCardInWindow(float x, float y) {
        if (!mFrame.isAttachedToWindow()) return false;
        mSlot.getLocationInWindow(mAt);
        return x >= mAt[0] && x < mAt[0] + mSlot.getWidth() && y >= mAt[1]
            && y < mAt[1] + mSlot.getHeight();
    }

    /** Whether the screen point {@code (rawX, rawY)} is on the card. */
    boolean onCardOnScreen(float rawX, float rawY) {
        if (!mFrame.isAttachedToWindow()) return false;
        mSlot.getLocationOnScreen(mAt);
        return rawX >= mAt[0] && rawX < mAt[0] + mSlot.getWidth() && rawY >= mAt[1]
            && rawY < mAt[1] + mSlot.getHeight();
    }

    /**
     * A press off the card that the window took before the layer saw it ({@link LayerPopups}):
     * told as an outside touch, once, as the window's watch-outside flag told a popup window.
     */
    void outsideWindowDown(@NonNull MotionEvent windowEvent) {
        if (isFocusable() || !isOutsideTouchable()) return;
        if (windowEvent.getDownTime() == mOutsideDownTime) return;
        mOutsideDownTime = windowEvent.getDownTime();
        mFrame.getLocationInWindow(mAt);
        MotionEvent inFrame = MotionEvent.obtain(windowEvent);
        inFrame.offsetLocation(-mAt[0], -mAt[1]);
        outside(inFrame, true);
        inFrame.recycle();
    }

    /** An outside press, told to the interceptor as a window's would be; dismisses unless it took it. */
    private void outside(@NonNull MotionEvent event, boolean asOutside) {
        View.OnTouchListener interceptor = mInterceptor;
        boolean taken = false;
        if (interceptor != null) {
            MotionEvent told = MotionEvent.obtain(event);
            if (asOutside) told.setAction(MotionEvent.ACTION_OUTSIDE);
            told.offsetLocation(-mSlot.getX(), -mSlot.getY());
            taken = interceptor.onTouch(mSlot, told);
            told.recycle();
        }
        if (!taken) dismiss();
    }

    /** The layer frame: fills the layer, holds the card, and answers touches as a window would. */
    @SuppressLint("ViewConstructor")
    private final class Frame extends FrameLayout {

        Frame(@NonNull Context context) {
            super(context);
        }

        @Override
        public boolean dispatchTouchEvent(@NonNull MotionEvent event) {
            if (!mShowing || !LayerPopupWindow.this.isTouchable()) return false;
            int action = event.getActionMasked();
            if (action == MotionEvent.ACTION_DOWN) {
                if (onCard(event.getX(), event.getY())) {
                    mGesture = GESTURE_INSIDE;
                } else if (LayerPopupWindow.this.isFocusable() && leaves(event.getRawX(), event.getRawY())) {
                    mGesture = GESTURE_NONE;
                    return false;
                } else if (LayerPopupWindow.this.isFocusable()) {
                    // Modal: the press is the popup's, and closes it.
                    mGesture = GESTURE_SWALLOWED;
                    outside(event, false);
                    return true;
                } else {
                    mGesture = GESTURE_NONE;
                    if (LayerPopupWindow.this.isOutsideTouchable()
                        && event.getDownTime() != mOutsideDownTime) {
                        mOutsideDownTime = event.getDownTime();
                        outside(event, true);
                    }
                    return false;
                }
            }
            boolean ends = action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL;
            if (mGesture == GESTURE_SWALLOWED) {
                if (ends) mGesture = GESTURE_NONE;
                return true;
            }
            if (mGesture != GESTURE_INSIDE) return false;
            if (ends) mGesture = GESTURE_NONE;
            float dx = mSlot.getX();
            float dy = mSlot.getY();
            event.offsetLocation(-dx, -dy);
            mDispatching = true;
            try {
                View.OnTouchListener interceptor = mInterceptor;
                if (interceptor == null || !interceptor.onTouch(mSlot, event)) {
                    mSlot.dispatchTouchEvent(event);
                }
            } finally {
                mDispatching = false;
                event.offsetLocation(dx, dy);
            }
            return true;
        }

        @Override
        public boolean dispatchKeyEvent(@NonNull KeyEvent event) {
            if (mShowing && LayerPopupWindow.this.isFocusable() && event.getKeyCode() == KeyEvent.KEYCODE_BACK
                && hasFocus()) {
                if (event.getAction() == KeyEvent.ACTION_UP && !event.isCanceled()) back();
                return true;
            }
            return super.dispatchKeyEvent(event);
        }

        @Override
        protected void onConfigurationChanged(@NonNull Configuration config) {
            super.onConfigurationChanged(config);
            mInWalk = true;
            try {
                dismissNow();
            } finally {
                mInWalk = false;
            }
        }

        @Override
        protected void onDetachedFromWindow() {
            super.onDetachedFromWindow();
            // The window or the host went with the card still up: told as a dismissal.
            mInWalk = true;
            try {
                dismissNow();
            } finally {
                mInWalk = false;
            }
        }
    }
}
