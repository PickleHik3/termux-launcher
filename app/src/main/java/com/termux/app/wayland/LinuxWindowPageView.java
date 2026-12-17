package com.termux.app.wayland;

import android.content.Context;
import android.graphics.drawable.GradientDrawable;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputConnection;
import android.widget.FrameLayout;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.google.android.material.color.MaterialColors;
import com.termux.app.page.Page;
import com.termux.app.page.PageKind;
import com.termux.app.page.Rest;
import com.termux.app.terminal.PaneBorderStyle;
import com.termux.app.terminal.PaneContentFrame;
import com.termux.app.terminal.PaneGlass;
import com.termux.app.terminal.PaneGlassBackdropView;
import com.termux.app.terminal.PaneRim;
import com.termux.app.terminal.PaneSurfaceStyle;
import com.termux.app.terminal.inappkeyboard.TerminalKeyEventHandler;
import com.termux.app.terminal.inappkeyboard.TypingPage;
import com.termux.app.x11.DisplayScaleRail;
import com.termux.app.x11.DisplayScaleRailView;

/**
 * The one view every Linux window's page shows (spec #384), modelled on the Assistant page: a
 * glass pane dressed as the panes beside it, holding the bound window's {@code TextureView} (and
 * its dialogs, centred over it) below the status row's room. It has no controls of its own: Close,
 * Minimise, Maximise, Move and Scale are on the window's mark (a pane in a split has them on its
 * corner tab), and Scale brings out the scale rail here ({@link #showRail}). The wall stands it in the Terminal page's place while a Linux window is in front of the row
 * (#392); {@link LinuxWindowsController} fills its window slot.
 */
public final class LinuxWindowPageView extends PaneContentFrame
    implements Page, TypingPage, com.termux.app.wall.DressedPage {

    /** What the page asks of the controller. */
    public interface Host extends DisplayScaleRail.Host {
        boolean hasWindow();
        /** Whether the shown window takes a scale of its own (an X window shares the server's). */
        boolean windowScales();
        /** The page came in front, or left it. */
        void frontChanged(boolean front);
        @NonNull TerminalKeyEventHandler.KeyValueInterceptor keys();
        /** A Float's page was shown or hidden (it came on screen, was minimised, Home turned away). */
        default void shownChanged(boolean shown) {}
        /** Back while the shown window is full screen: it leaves; false when it is not full screen. */
        default boolean leaveFullscreen() { return false; }
        /**
         * The phone keyboard's connection to the shown window's focused text field, filling
         * {@code out}; null while the window has no field served through the phone's keyboard.
         */
        @Nullable default InputConnection textInput(@NonNull View view, @NonNull EditorInfo out) { return null; }
    }

    private final PaneGlassBackdropView glass;
    private final PaneRim rim = new PaneRim();
    /** The bound window's views; the controller adds and removes them. */
    private final FrameLayout slot;
    /**
     * Paints the page's corner arcs with what is behind the page, over a window on its own
     * layer ({@link LinuxLayers}), which no outline reaches: the Display page's mask
     * ({@code X11PaneFrame}), fed the same way. Shown only while a window is promoted.
     */
    private final PaneGlassBackdropView cornerMask;
    /** A promoted window shows: the mask paints the arcs and the page does not clip to its shape. */
    private boolean layerMask;
    private final DisplayScaleRailView railView;
    private final DisplayScaleRail rail;
    @NonNull private final Host host;
    @Nullable private PaneSurfaceStyle style;
    private float radiusPx;
    /** The page is a pane of a split: the pane controller shapes and rims it, as it does a terminal's. */
    private boolean embedded;
    /** The page wears no dress of its own ({@link #setBare}). */
    private boolean bare;
    /** The page is a Float on Home (#388): the Float's titlebar is its top, so nothing above the app. */
    private boolean floating;
    /** The status row's room at the top, as the Terminal's top pane holds it. */
    private int topInsetPx;

    public LinuxWindowPageView(@NonNull Context context, @NonNull Host host) {
        super(context);
        this.host = host;
        setClipChildren(true);
        glass = new PaneGlassBackdropView(context);
        glass.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        glass.setVisibility(GONE);
        addView(glass, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT));
        PaneGlass.followLayout(glass);
        slot = new FrameLayout(context);
        LayoutParams slotParams = new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT);
        slotParams.topMargin = slotTop();
        addView(slot, slotParams);
        cornerMask = new PaneGlassBackdropView(context);
        cornerMask.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        cornerMask.setVisibility(GONE);
        addView(cornerMask, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT));
        PaneGlass.followLayout(cornerMask);
        railView = new DisplayScaleRailView(context);
        rail = new DisplayScaleRail(railView, host);
        addView(railView, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT));
        applyStyle(null);
    }

    /**
     * Makes this page a pane of a split (#387): the pane controller gives it its shape and its
     * rim like any pane, and the page keeps its glass. Set once, before it shows.
     */
    /**
     * Under the Trmx desktop the window frame wears the glass: this page stands bare, so a
     * see-through app shows the frame's glass and nothing of v1's pane dress.
     */
    public void setBare(boolean bare) {
        if (this.bare == bare) return;
        this.bare = bare;
        super.setPaneShape(bare ? 0f : askedRadiusPx, !bare && askedClip);
        applyStyle(style);
    }

    /** The shape last asked for, worn again when the page stops being bare. */
    private float askedRadiusPx;
    private boolean askedClip;

    /**
     * A bare page is square and clips nothing: its window frame rounds the tile and carries the
     * title bar, and the window meets that bar with a straight edge. Whoever dresses panes (the
     * pane controller does, for every pane it holds) is remembered and not obeyed meanwhile.
     */
    @Override
    public void setPaneShape(float requestedRadiusPx, boolean clipToShape) {
        askedRadiusPx = requestedRadiusPx;
        askedClip = clipToShape;
        if (bare) super.setPaneShape(0f, false);
        else super.setPaneShape(requestedRadiusPx, clipToShape);
    }

    public void setEmbedded(boolean embedded) {
        if (this.embedded == embedded) return;
        this.embedded = embedded;
        applyStyle(style);
    }

    /**
     * Makes this page a Float's picture (#388): the Float's titlebar is its top, so the status
     * row's room above the app's pixels goes. Set before it shows, and back with {@code false}
     * when the window returns to a row or a split; compares first.
     */
    public void setFloating(boolean floating) {
        if (this.floating == floating) return;
        this.floating = floating;
        LayoutParams lp = (LayoutParams) slot.getLayoutParams();
        int top = slotTop();
        if (lp.topMargin != top) {
            lp.topMargin = top;
            slot.setLayoutParams(lp);
        }
    }

    /** Where the app's pixels start: below the status row's room, or the top of a Float's picture. */
    private int slotTop() {
        return floating ? 0 : LinuxWindowRow.slotTopPx(topInsetPx);
    }

    /**
     * Holds the app's slot {@code px} below the top, where the status bar
     * stands as the row in the pane (the room the Terminal's top pane holds: PaneRowPolicy
     * .paneTopInsetPx); 0 gives it back. Compares first; lays out only on a change.
     */
    public void setTopInsetPx(int px) {
        int inset = Math.max(0, px);
        if (inset == topInsetPx) return;
        topInsetPx = inset;
        LayoutParams lp = (LayoutParams) slot.getLayoutParams();
        int top = slotTop();
        if (lp.topMargin != top) {
            lp.topMargin = top;
            slot.setLayoutParams(lp);
        }
    }

    /** The slot's height on a page {@code pageHeight} px high: below the status row's room. */
    int slotHeightFor(int pageHeight) {
        return Math.max(0, pageHeight - LinuxWindowRow.slotTopPx(topInsetPx));
    }

    /**
     * The corner radius the page rounds its window with, for a window on its own layer, which
     * no outline reaches; -1 when the page is not its own (a pane of a split, or bare under the
     * desktop), where it cannot tell.
     */
    float layerCornerRadiusPx() {
        if (embedded || bare || floating) return -1f;
        return com.termux.app.terminal.PaneShape.radiusForBounds(radiusPx, getWidth(), getHeight());
    }

    /**
     * The page can paint its corners over a promoted window: it is its own page and has a
     * picture of what is behind it, the wallpaper or a wall colour (as the Display page's mask).
     */
    boolean cornerMaskReady() {
        PaneSurfaceStyle s = style;
        if (embedded || bare || floating || s == null) return false;
        return s.wallBehindFrame() != null || android.graphics.Color.alpha(s.wallBehindColor()) > 0;
    }

    /**
     * Shows ({@code on}) or takes away the corner mask over a promoted window; the page stops
     * clipping to its shape meanwhile. Lays out on a change, so never called from a draw.
     */
    void setLayerCornerMask(boolean on) {
        // Square, there are no corners to paint: a mask of radius 0 would be a whole glass slab.
        boolean want = on && cornerMaskReady() && layerCornerRadiusPx() > 0f;
        if (want == layerMask) return;
        layerMask = want;
        if (!embedded && !bare) setPaneShape(radiusPx, !want);
        if (want) feedCornerMask();
        cornerMask.setVisibility(want ? VISIBLE : GONE);
    }

    /** The mask's picture, radius and colour, as {@code X11PaneFrame.applyStyle} feeds its own. */
    private void feedCornerMask() {
        PaneSurfaceStyle s = style;
        float radius = layerCornerRadiusPx();
        cornerMask.setCornerMaskRadius(Math.max(0f, radius));
        if (s == null) return;
        if (cornerMask.setGlass(s.wallBehindFrame(), s.paneGlassBlurFrameRect(),
            android.graphics.Color.TRANSPARENT, null, 0, radiusPx, null)) {
            cornerMask.invalidateGlassPosition();
        }
        cornerMask.setParallax(s.wallpaperParallax());
        cornerMask.setCornerMaskFallbackColor(s.wallBehindColor());
    }

    /** True under the Trmx desktop: the tile's frame dresses and rounds this page. */
    boolean isBare() {
        return bare;
    }

    /** The mask a tile's frame paints its corners with over a promoted window; built on first ask. */
    @Nullable private PaneGlassBackdropView frameMask;

    /**
     * Why a tile's frame cannot paint the wall into its corners from this page's style, or null
     * when it can: it needs the wall's picture or an opaque wall colour, as the row page's mask.
     */
    @Nullable
    String frameCornerMaskNo() {
        PaneSurfaceStyle s = style;
        if (s == null || s.wallBehindFrame() == null && android.graphics.Color.alpha(s.wallBehindColor()) == 0) {
            return LinuxLayerFrame.CORNERS_NO_WALL;
        }
        return null;
    }

    /**
     * The corner mask for a tile's frame of radius {@code radiusPx}: the wall behind the frame,
     * fed as {@link #feedCornerMask} feeds this page's own. Lays out on a change; never from a draw.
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
        m.setCornerMaskRadius(Math.max(0f, radiusPx));
        PaneSurfaceStyle s = style;
        if (s != null) {
            if (m.setGlass(s.wallBehindFrame(), s.paneGlassBlurFrameRect(),
                android.graphics.Color.TRANSPARENT, null, 0, radiusPx, null)) {
                m.invalidateGlassPosition();
            }
            m.setParallax(s.wallpaperParallax());
            m.setCornerMaskFallbackColor(s.wallBehindColor());
        }
        return m;
    }

    /** Where the controller puts the bound window's views. */
    @NonNull
    FrameLayout slot() {
        return slot;
    }

    /** Dress the page from the surface style; run again on every style change. */
    @Override
    public void applyStyle(@Nullable PaneSurfaceStyle style) {
        this.style = style;
        if (bare) {
            PaneGlass.apply(null, this, glass, 0f);
            setBackground(null);
            return;
        }
        float density = getResources().getDisplayMetrics().density;
        radiusPx = style == null ? 24f * density : PaneGlass.radiusPx(style, density);
        boolean slab = PaneGlass.apply(style, this, glass, radiusPx);
        int surface = MaterialColors.getColor(this, com.termux.shared.R.attr.termuxColorSurfacePanelHigh,
            0xFF202020);
        // Glass off: a solid pane in the panel colour, as the Assistant page's.
        if (slab) setBackground(null);
        else {
            GradientDrawable fill = new GradientDrawable();
            fill.setColor(surface);
            fill.setCornerRadius(radiusPx);
            setBackground(fill);
        }
        if (!embedded) {
            // A promoted window's mask paints the arcs outside the outline: a clip would cut them.
            setPaneShape(radiusPx, !layerMask);
            if (layerMask) feedCornerMask();
            if (slab || PaneRim.plainBorderWanted(style)) rim.apply(this, slab, radiusPx, PaneBorderStyle.lone(), style);
            else rim.clear(this);
        }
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
        // It stands over the Terminal's pane host (#392): the terminal behind takes none of its touches.
        return true;
    }

    /** How much of the page's rim the wall's slide leaves showing. */
    @Override
    public void setOutlineTravelAlpha(float alpha) {
        rim.setTravelAlpha(alpha);
    }

    // ---- Page and TypingPage ------------------------------------------------------------------

    @NonNull @Override public PageKind kind() { return PageKind.LINUX; }

    @NonNull @Override public View view() { return this; }

    /** A Linux window rests as a terminal window does: the Terminal's keys, look and chips. */
    @NonNull
    @Override
    public Rest rest(@NonNull Rest.Inputs in) {
        boolean keyboardUp = !in.overviewPreviewing && in.keyboardRemembered && !in.minimal;
        return new Rest(keyboardUp, PageKind.TERMINAL, false, in.barShown, true, PageKind.TERMINAL);
    }

    @Override public void onFront() { host.frontChanged(true); }

    @Override public void offFront() {
        rail.dismiss();
        host.frontChanged(false);
    }

    @Override public boolean onBack() {
        if (host.leaveFullscreen()) return true;
        if (!rail.isShown()) return false;
        rail.dismiss();
        return true;
    }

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
        if (floating) host.shownChanged(isVisible);
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        applyStyle(style);
    }

    @Override
    protected void onDetachedFromWindow() {
        super.onDetachedFromWindow();
        rim.cancel();
        rail.dismiss();
    }
}
