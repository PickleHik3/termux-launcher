package com.termux.app.controlbar;

import android.content.Context;
import android.graphics.Rect;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.RelativeLayout;

import androidx.annotation.NonNull;

import com.termux.app.ReducedMotion;
import com.termux.app.window.WindowLayers;

/**
 * The view a page lends its Dock ({@link com.termux.app.page.PageDock}), standing over the bar at the top of its
 * card. It is as tall as it asks to be and the card grows by that; it fades with the Dock's own items as its page
 * comes and goes, and it moves by translation alone, so a keyboard's ride lays nothing out.
 */
final class DockFieldHolder extends FrameLayout implements ControlBarView.FieldOver {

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

    @Override
    public void edgeMoved() {
        place();
    }

    @Override
    public int heightPx() {
        return getChildCount() == 0 ? 0 : getHeight();
    }

    @Override
    public float shown() {
        return getVisibility() == VISIBLE ? getAlpha() : 0f;
    }

    /** The bar draws its plate, as far as it shows. */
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
        if (h != oldh) post(bar::fieldSized);
        view.invalidate();
        place();
    }

    /** Its Dock came in front or went ({@code stands}); {@code barShown}: what the bar's own visibility is. */
    void show(boolean stands, int barShown, boolean aside) {
        boolean moved = stands != this.stands;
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
        if (!isAttachedToWindow() || ms <= 0L || !android.animation.ValueAnimator.areAnimatorsEnabled()) {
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
        // Taller than the card is yet, it comes out from under its plate's edge.
        int over = Math.max(0, (int) Math.ceil(view.fieldEdgePx() - top - 0.5f));
        if (over == 0) {
            if (getClipBounds() != null) setClipBounds(null);
        } else if (cut.top != over || cut.right != getWidth() || cut.bottom != getHeight() || getClipBounds() == null) {
            cut.set(0, over, getWidth(), getHeight());
            setClipBounds(cut);
        }
    }

    @Override
    public boolean dispatchTouchEvent(android.view.MotionEvent event) {
        // Faded out it is not there for a finger either.
        return stands && !aside && super.dispatchTouchEvent(event);
    }
}
