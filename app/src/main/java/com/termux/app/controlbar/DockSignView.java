package com.termux.app.controlbar;

import android.graphics.Canvas;
import android.graphics.Rect;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.RelativeLayout;

import androidx.annotation.NonNull;

import com.termux.app.window.WindowLayers;

/**
 * The Assistant's sign in a bar's widget while the bar is at rest: a small view over the bar, so that a step of it draws
 * the sign and nothing else. In a node of its own inside the bar it is not enough: the bar is in the glass of others, and
 * any change in it has all of that made again (HTC, 1 Jan: 40 ms a picture). It follows the bar by translation alone and
 * takes no touch. Main thread.
 */
final class DockSignView extends View {

    interface Painter {
        /** Draws the sign with its middle at ({@code middle}, {@code middle}). */
        void paint(@NonNull Canvas canvas, float middle, long now);
    }

    /** The largest sign, and the dot beside its head. */
    private static final float SIDE_DP = 34f;

    @NonNull private final View bar;
    @NonNull private final Painter painter;
    @NonNull private final Runnable stand = this::stand;
    @NonNull private final Rect cut = new Rect();
    private final int side;
    /** The sign's middle in the bar, and whether it is this view that shows it. */
    private float x, y;
    private boolean shown;
    /** It was to be drawn while the bar was faded out. */
    private boolean due;

    DockSignView(@NonNull View bar, @NonNull Painter painter) {
        super(bar.getContext());
        this.bar = bar;
        this.painter = painter;
        side = (int) Math.ceil(SIDE_DP * getResources().getDisplayMetrics().density);
        setAlpha(0f);
        // The widget says it.
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
    }

    /** Whether it stands over the bar, laid out. */
    boolean stands() {
        return getWidth() > 0 && getParent() != null && getParent() == bar.getParent();
    }

    /** Stands it over the bar after this frame; the bar is then drawn again. */
    void standSoon() {
        bar.removeCallbacks(stand);
        bar.post(stand);
    }

    private void stand() {
        // Other parents would make room for it.
        if (!bar.isAttachedToWindow() || !(bar.getParent() instanceof RelativeLayout || bar.getParent() instanceof FrameLayout)) return;
        ViewGroup host = (ViewGroup) bar.getParent();
        if (getParent() == host) return;
        WindowLayers.standAbove(host, bar, this, new ViewGroup.LayoutParams(side, side));
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        bar.invalidate();
    }

    /** From the bar's own draw: it shows the sign, whose middle is at ({@code x}, {@code y}) in the bar. */
    void show(float x, float y) {
        this.x = x;
        this.y = y;
        shown = true;
        follow();
        step();
    }

    /** From the bar's own draw: the bar shows the sign itself, or has none. */
    void hide() {
        shown = false;
        follow();
    }

    /** The bar moved, faded or was cut. */
    void follow() {
        float alpha = shown ? bar.getAlpha() : 0f;
        if (alpha > 0f) {
            float left = x - side / 2f, top = y - side / 2f;
            float toX = bar.getX() + left - getLeft(), toY = bar.getY() + top - getTop();
            if (getTranslationX() != toX) setTranslationX(toX);
            if (getTranslationY() != toY) setTranslationY(toY);
            if (!bar.getClipBounds(cut)) {
                if (getClipBounds() != null) setClipBounds(null);
            } else {
                cut.offset(-Math.round(left), -Math.round(top));
                if (cut.intersect(0, 0, side, side)) setClipBounds(cut);
                else alpha = 0f;
            }
        }
        if (getAlpha() != alpha) setAlpha(alpha);
        if (due && alpha > 0f) step();
    }

    /** The sign looks another way now. */
    void step() {
        due = getAlpha() <= 0f;
        if (!due) invalidate();
    }

    @Override
    protected void onDraw(@NonNull Canvas canvas) {
        if (shown) painter.paint(canvas, side / 2f, android.view.animation.AnimationUtils.currentAnimationTimeMillis());
    }

    @Override
    public boolean hasOverlappingRendering() {
        return false;
    }
}
