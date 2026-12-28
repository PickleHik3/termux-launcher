package com.termux.app.wayland;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputConnection;
import android.widget.FrameLayout;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.terminal.PaneContentFrame;
import com.termux.app.terminal.PaneGlass;
import com.termux.app.terminal.PaneGlassBackdropView;
import com.termux.app.terminal.PaneSurfaceStyle;
import com.termux.app.terminal.WallCornerMask;
import com.termux.app.terminal.inappkeyboard.TerminalKeyEventHandler;
import com.termux.app.terminal.inappkeyboard.TypingPage;
import com.termux.app.tiling.desktop.AppGround;
import com.termux.app.x11.DisplayScaleRail;
import com.termux.app.x11.DisplayScaleRailView;

/**
 * What a Linux window's tile shows (spec #384, #419): the window's {@code TextureView} and its
 * dialogs, centred over it. It is square and wears nothing: the tile's frame rounds it, dresses it
 * and carries its title bar, and the window meets that bar with a straight edge. Scale brings out
 * the scale rail here ({@link #showRail}). {@link LinuxWindowsController} fills its window slot.
 */
public final class LinuxWindowPageView extends PaneContentFrame implements TypingPage, AppGround {

    /** What the frame asks of the controller. */
    public interface Host extends DisplayScaleRail.Host {
        boolean hasWindow();
        /** Whether the shown window takes a scale of its own (an X window shares the server's). */
        boolean windowScales();
        @NonNull TerminalKeyEventHandler.KeyValueInterceptor keys();
        /** Whether the window fills its slot; one of a fixed size stands in the middle of it. */
        default boolean fillsSlot() { return true; }
        /** The frame came on screen or left it. */
        default void shownChanged(boolean shown) {}
        /**
         * The phone keyboard's connection to the shown window's focused text field, filling
         * {@code out}; null while the window has no field served through the phone's keyboard.
         */
        @Nullable default InputConnection textInput(@NonNull View view, @NonNull EditorInfo out) { return null; }
    }

    /** The window's views; the controller adds and removes them. */
    private final FrameLayout slot;
    private final DisplayScaleRailView railView;
    private final DisplayScaleRail rail;
    @NonNull private final Host host;
    @Nullable private PaneSurfaceStyle style;

    public LinuxWindowPageView(@NonNull Context context, @NonNull Host host) {
        super(context);
        this.host = host;
        setClipChildren(true);
        slot = new FrameLayout(context);
        addView(slot, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT));
        railView = new DisplayScaleRailView(context);
        rail = new DisplayScaleRail(railView, host);
        addView(railView, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT));
        super.setPaneShape(0f, false);
    }

    /** Always square, whatever shape a pane is asked to wear: its tile's frame rounds it. */
    @Override
    public void setPaneShape(float requestedRadiusPx, boolean clipToShape) {
        super.setPaneShape(0f, false);
    }

    /** The mask a tile's frame paints its corners with over a promoted window; built on first ask. */
    @Nullable private PaneGlassBackdropView frameMask;

    /**
     * Why a tile's frame cannot paint the wall into its corners from this page's style, or null
     * when it can: it needs the wall's picture or an opaque wall colour.
     */
    @Nullable
    String frameCornerMaskNo() {
        return WallCornerMask.canPaint(style) ? null : LinuxLayerFrame.CORNERS_NO_WALL;
    }

    /**
     * The corner mask for a tile's frame of radius {@code radiusPx}: the wall behind the frame,
     * over a window on its own layer ({@link LinuxLayers}), which no outline reaches. Lays out on a
     * change; never from a draw.
     */
    @NonNull
    View frameCornerMask(float radiusPx) {
        PaneGlassBackdropView m = frameMask;
        if (m == null) {
            m = new PaneGlassBackdropView(getContext());
            m.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
            PaneGlass.followLayout(m);
            frameMask = m;
        }
        WallCornerMask.feedWindow(m, style, radiusPx);
        return m;
    }

    /** How long the app has to draw at a new size before the room it left goes back to the glass, ms. */
    private static final long DRAW_WAIT_MS = 1000L;
    /** From the host's word that the app drew to its picture being on screen, ms. */
    private static final long PICTURE_MS = 100L;

    /** The solid colour of the app's last row, 0 for none. */
    private int bottomRow;
    /** The size the app has drawn at while the page is bigger, px; 0 when nothing waits. */
    private int drawnWidth;
    private int drawnHeight;
    @NonNull private final Paint undrawn = new Paint();
    @NonNull private final Runnable drawn = () -> {
        drawnWidth = drawnHeight = 0;
        invalidate();
    };

    /** The app's last row is one solid opaque {@code colour}, or not (0). */
    void setBottomRow(int colour) {
        bottomRow = colour;
    }

    @Override public int appGround() {
        return bottomRow;
    }

    @Override public boolean fillsPane() {
        return host.fillsSlot();
    }

    /** The app drew at a new size: its picture is up in a moment. */
    void appDrew() {
        if (drawnWidth == 0) return;
        removeCallbacks(drawn);
        postDelayed(drawn, PICTURE_MS);
    }

    /** The app draws the room the page grew into a moment later: its own colour stands there until then. */
    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        if (oldw <= 0 || oldh <= 0) return;
        if (drawnWidth == 0) {
            if (bottomRow == 0 || w <= oldw && h <= oldh) return;
            undrawn.setColor(bottomRow);
            drawnWidth = oldw;
            drawnHeight = oldh;
        }
        removeCallbacks(drawn);
        postDelayed(drawn, DRAW_WAIT_MS);
    }

    @Override
    protected void dispatchDraw(Canvas canvas) {
        if (drawnWidth > 0) {
            int covered = Math.min(drawnHeight, getHeight());
            if (covered < getHeight()) canvas.drawRect(0f, covered, getWidth(), getHeight(), undrawn);
            if (drawnWidth < getWidth()) canvas.drawRect(drawnWidth, 0f, getWidth(), covered, undrawn);
        }
        super.dispatchDraw(canvas);
    }

    /** Where the controller puts the window's views. */
    @NonNull
    FrameLayout slot() {
        return slot;
    }

    /** The surface style the corner mask is painted from. */
    void applyStyle(@Nullable PaneSurfaceStyle style) {
        this.style = style;
    }

    /**
     * Brings out the scale rail for the shown window, as the window's Scale control asks; nothing
     * for a window that takes no scale of its own (an X window shares the server's).
     */
    void showRail() {
        if (host.windowScales()) rail.show();
    }

    /** Puts the rail away: the window behind it changed or went. */
    void dismissRail() {
        rail.dismiss();
    }

    @Override
    public boolean onInterceptTouchEvent(@Nullable MotionEvent event) {
        if (event == null || event.getActionMasked() != MotionEvent.ACTION_DOWN) return false;
        if (rail.down(event.getX(), event.getY())) return true;
        if (rail.isShown()) rail.dismiss();
        return false;
    }

    @Override
    public boolean onTouchEvent(@Nullable MotionEvent event) {
        if (rail.isPressed()) return rail.onTouch(event);
        super.onTouchEvent(event);
        // A touch beside a window smaller than its tile is still the tile's: nothing behind takes it.
        return true;
    }

    // ---- typing -------------------------------------------------------------------------------

    /** The launcher's keyboard types into the shown window whenever there is one. */
    @Override
    public boolean isTyping() {
        return host.hasWindow();
    }

    @NonNull
    @Override
    public TerminalKeyEventHandler.KeyValueInterceptor typingKeys() {
        return host.keys();
    }

    /** A text editor only while the window's field takes the phone's keyboard. */
    @Override
    public boolean onCheckIsTextEditor() {
        return isFocusable();
    }

    @Nullable
    @Override
    public InputConnection onCreateInputConnection(@NonNull EditorInfo out) {
        return host.textInput(this, out);
    }

    @Override
    public void onVisibilityAggregated(boolean isVisible) {
        super.onVisibilityAggregated(isVisible);
        host.shownChanged(isVisible);
    }

    @Override
    protected void onDetachedFromWindow() {
        super.onDetachedFromWindow();
        removeCallbacks(drawn);
        drawnWidth = drawnHeight = 0;
        rail.dismiss();
    }
}
