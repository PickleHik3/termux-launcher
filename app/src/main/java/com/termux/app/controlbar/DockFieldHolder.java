package com.termux.app.controlbar;

import android.content.Context;
import android.graphics.Rect;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.RelativeLayout;

import androidx.annotation.NonNull;

import com.termux.app.ReducedMotion;
import com.termux.app.window.AtOnce;
import com.termux.app.window.WindowLayers;

/**
 * The view a page lends its Dock ({@link com.termux.app.page.PageDock}), or the line of what the Assistant does in every
 * other place ({@link com.termux.app.page.PlaceLine}), standing over the bar at the top of its card. It is as tall as it
 * asks to be and the card grows by that; it fades with the Dock's own items as its page comes and goes, and it moves by
 * translation alone, so a keyboard's ride lays nothing out.
 */
final class DockFieldHolder extends FrameLayout {

    /** The bar it stands in. */
    interface Bar {
        /** It asks for another height than the card keeps for it. */
        void fieldSized();
    }

    @NonNull private final ControlBarView view;
    @NonNull private final Bar bar;
    @NonNull private final Rect cut = new Rect();
    /** Its Dock is in front; and what the bar itself is, on screen, hidden or gone. */
    private boolean stands;
    private boolean aside;

    DockFieldHolder(@NonNull Context context, @NonNull ControlBarView view, @NonNull Bar bar) {
        super(context);
        this.view = view;
        this.bar = bar;
        setVisibility(INVISIBLE);
        setAlpha(0f);
    }

    /** The card's edge is somewhere else on this frame. */
    void edgeMoved() {
        place();
    }

    /** Its height, px; 0 with nothing lent. */
    int heightPx() {
        return getChildCount() == 0 ? 0 : getHeight();
    }

    /** Whether a page lent it something. */
    boolean isLent() {
        return getChildCount() > 0;
    }

    /** How far it shows, 0 to 1. */
    float shown() {
        return getVisibility() == VISIBLE ? getAlpha() : 0f;
    }

    /** The bar draws a page's field its plate, as far as that shows. */
    @Override
    public void setAlpha(float alpha) {
        if (alpha == getAlpha()) return;
        super.setAlpha(alpha);
        view.invalidate();
    }

    @Override
    public void setVisibility(int visibility) {
        if (visibility == getVisibility()) return;
        super.setVisibility(visibility);
        if (view != null) view.invalidate();
    }

    /** Stands it in {@code host} over the bar, as wide as the bar's rows. */
    boolean standIn(@NonNull ViewGroup host) {
        RelativeLayout.LayoutParams at = new RelativeLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT);
        at.addRule(RelativeLayout.ALIGN_LEFT, view.getId());
        at.addRule(RelativeLayout.ALIGN_RIGHT, view.getId());
        at.addRule(RelativeLayout.ALIGN_BOTTOM, view.getId());
        int side = px(ControlBarView.SIDE_PAD_DP);
        at.leftMargin = side;
        at.rightMargin = side;
        return WindowLayers.standAbove(host, view, this, at);
    }

    private int px(float dp) {
        return Math.round(dp * getResources().getDisplayMetrics().density);
    }

    /** The room the card keeps for it, dp; 0 before it was measured or with nothing lent. */
    float roomDp() {
        return getChildCount() == 0 ? 0f : getHeight() / getResources().getDisplayMetrics().density;
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        // The card's height is asked for after this pass, which it would lay out again.
        if (h != oldh) AtOnce.post(this, bar::fieldSized);
        view.invalidate();
        place();
    }

    private boolean staged;

    /** The bar shows a layout being edited: the field is there to see. */
    void setStaged(boolean staged) {
        this.staged = staged;
        setImportantForAccessibility(staged ? IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS : IMPORTANT_FOR_ACCESSIBILITY_AUTO);
    }

    /** Its Dock came in front or went ({@code stands}); {@code barShown}: what the bar's own visibility is. */
    void show(boolean stands, int barShown, boolean aside) {
        // Both ways: a search may end after the page came in front, with the bar out of sight until then.
        boolean moved = stands != this.stands || stands && aside != this.aside;
        this.stands = stands;
        this.aside = aside;
        if (barShown != VISIBLE) {
            animate().cancel();
            setAlpha(stands && !aside ? 1f : 0f);
            setVisibility(INVISIBLE);
            return;
        }
        if (stands) setVisibility(VISIBLE);
        if (moved) fade(stands && !aside ? 1f : 0f, stands ? PlaceMorph.IN_MS : PlaceMorph.OUT_MS);
        place();
    }

    /** What it said is said elsewhere from now on: it is gone at once, before it says anything else. */
    void cut() {
        stands = false;
        animate().cancel();
        setAlpha(0f);
        setVisibility(INVISIBLE);
    }

    /** The bar steps aside for the palette or a search, or comes back, over {@code ms}. */
    void stepAside(boolean aside, long ms) {
        if (this.aside == aside) return;
        this.aside = aside;
        if (stands && getVisibility() == VISIBLE) fade(aside ? 0f : 1f, ms);
    }

    private void fade(float to, long ms) {
        animate().cancel();
        Runnable end = () -> {
            if (!stands) setVisibility(INVISIBLE);
        };
        if (!isAttachedToWindow() || ms <= 0L || com.termux.app.window.AtOnce.on() || !android.animation.ValueAnimator.areAnimatorsEnabled()) {
            setAlpha(to);
            end.run();
            return;
        }
        // Its plate is the bar's to draw.
        animate().alpha(to).setDuration(ReducedMotion.isEnabled(getContext()) ? PlaceMorph.FADE_MS : ms)
            .setUpdateListener(a -> view.invalidate()).withEndAction(end).start();
    }

    /** Follows the card: its top edge, its place on the screen. */
    void place() {
        if (getHeight() <= 0 || view.getHeight() <= 0) return;
        float top = view.fieldTopPx(getHeight());
        // Laid out on the bar's foot.
        float y = view.getTranslationY() + top - (view.getHeight() - getHeight());
        if (getTranslationY() != y) setTranslationY(y);
        if (getTranslationX() != view.getTranslationX()) setTranslationX(view.getTranslationX());
        // Taller than the card is yet, it comes out from under its plate's edge, or over its foot when it hangs from that edge.
        int over = Math.max(0, (int) Math.ceil(view.fieldEdgePx() - top - 0.5f));
        if (getChildCount() > 0 && getChildAt(0) instanceof com.termux.app.page.PlaceLine.Rises)
            ((com.termux.app.page.PlaceLine.Rises) getChildAt(0)).setOverEdgePx(over);
        int foot = Math.max(over, getHeight() - Math.max(0, (int) Math.ceil(top + getHeight() - view.fieldFootMostPx() - 0.5f)));
        if (over == 0 && foot == getHeight()) {
            if (getClipBounds() != null) setClipBounds(null);
        } else if (cut.top != over || cut.right != getWidth() || cut.bottom != foot || getClipBounds() == null) {
            cut.set(0, over, getWidth(), foot);
            setClipBounds(cut);
        }
    }

    @Override
    public boolean dispatchTouchEvent(MotionEvent event) {
        // Faded out it is not there for a finger either.
        return stands && !aside && !staged && super.dispatchTouchEvent(event);
    }

    /** Where the finger went down, until its way is clear. */
    @androidx.annotation.Nullable private MotionEvent down;

    /**
     * A swipe is the Dock's from its field too ({@link DockSwipePolicy}): the bar gets it from where it began,
     * unless what it began on scrolls that way or is text being edited, where a finger moves the caret.
     */
    @Override
    public boolean onInterceptTouchEvent(MotionEvent event) {
        int action = event.getActionMasked();
        if (action == MotionEvent.ACTION_DOWN) {
            forget();
            down = MotionEvent.obtain(event);
            return false;
        }
        if (down == null) return false;
        if (action != MotionEvent.ACTION_MOVE) {
            forget();
            return false;
        }
        float dx = event.getX() - down.getX(), dy = event.getY() - down.getY();
        JoystickSteps.Dir way = DockSwipePolicy.intentOf(dx, dy, ViewConfiguration.get(getContext()).getScaledTouchSlop());
        if (way == JoystickSteps.Dir.NONE) return false;
        boolean sideways = DockSwipePolicy.sideways(way);
        boolean bars = !keeps(this, down.getX(), down.getY(), sideways, (sideways ? dx : dy) < 0 ? 1 : -1);
        if (bars) toBar(down);
        forget();
        return bars;
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        // Only what was taken above comes here past the press.
        if (event.getActionMasked() == MotionEvent.ACTION_DOWN) return true;
        toBar(event);
        return true;
    }

    private void toBar(@NonNull MotionEvent event) {
        float dx = getX() - view.getX(), dy = getY() - view.getY();
        event.offsetLocation(dx, dy);
        view.onTouchEvent(event);
        event.offsetLocation(-dx, -dy);
    }

    private void forget() {
        if (down != null) down.recycle();
        down = null;
    }

    private static boolean keeps(@NonNull ViewGroup in, float x, float y, boolean sideways, int toward) {
        for (int i = in.getChildCount() - 1; i >= 0; i--) {
            View child = in.getChildAt(i);
            float cx = x + in.getScrollX() - child.getX(), cy = y + in.getScrollY() - child.getY();
            if (child.getVisibility() != VISIBLE || cx < 0 || cy < 0 || cx >= child.getWidth() || cy >= child.getHeight()) continue;
            if (sideways ? child.canScrollHorizontally(toward) : child.canScrollVertically(toward)) return true;
            if (child instanceof EditText && child.isFocused() && ((EditText) child).length() > 0) return true;
            if (child instanceof ViewGroup && keeps((ViewGroup) child, cx, cy, sideways, toward)) return true;
        }
        return false;
    }
}
