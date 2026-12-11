package com.termux.app.launcher.popup;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.AnimatorSet;
import android.animation.ObjectAnimator;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Path;
import android.graphics.Rect;
import android.graphics.drawable.ColorDrawable;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.PopupWindow;
import android.widget.ScrollView;
import android.view.animation.Interpolator;
import android.view.animation.LinearInterpolator;
import android.view.animation.PathInterpolator;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.view.ViewCompat;

import com.termux.R;
import com.google.android.material.shape.MaterialShapeDrawable;
import com.termux.app.chrome.ChromeShade;
import com.termux.app.material.M3;

import java.util.Collections;
import java.util.List;

/**
 * One anchored glass panel: it builds the window from a {@link MenuSpec}, places it against an
 * anchor (or beside a sibling menu), tracks the rows it is showing, and takes it away again with the
 * theme's popup transitions.
 *
 * <p>An instance is a slot, not a window — it holds at most one live {@link PopupWindow} and a host
 * keeps one instance per menu it can show. All the sizing and placement arithmetic lives in
 * {@link AnchoredMenuGeometry}; the material (corner radius, glass rim, blur, elevation) and the
 * window flags live here, so every launcher popup is the same surface.
 *
 * <p>The App menu is the exception to that surface: {@link #showAppMenu} shows an
 * {@link AppMenuCard} (grouped rows in the palette's shades, an arrow to the icon, no glass) placed
 * by {@link AppMenuGeometry}, and {@link #dismiss()} runs its close before the window goes.
 */
public final class AnchoredMenu {

    /** Shortest a panel may be, in dp: a one-row menu still reads as a panel. */
    private static final int MIN_PANEL_HEIGHT_DP = 36;

    /** The App menu's motion, Launcher3's numbers: scale in from the arrow, rows fade in. */
    static final long APP_MENU_OPEN_MS = 200L;
    static final long APP_MENU_ROW_FADE_MS = 83L;
    static final long APP_MENU_CLOSE_MS = 233L;
    /** The card's scale at the start of the open and the end of the close. */
    static final float APP_MENU_REST_SCALE = 0.6f;
    private static final Interpolator EMPHASIZED_ACCELERATE =
        new PathInterpolator(0.3f, 0f, 0.8f, 0.15f);
    /** M3's emphasized decelerate, run a few percent past the end and back: the slight overshoot. */
    private static final Interpolator OPEN_SCALE_CURVE = new PathInterpolator(openScalePath());
    private static final Interpolator LINEAR = new LinearInterpolator();

    @NonNull private final View host;
    @NonNull private final AnchoredMenuTheme theme;

    @Nullable private PopupWindow window;
    @NonNull private List<MenuRow> rows = Collections.emptyList();
    /** The App menu's open, so a close that starts mid-open takes over from where it is. */
    @Nullable private Animator appMenuOpen;
    /** The open App menu's card and the box it points at, for {@link #refitAppMenu}. */
    @Nullable private AppMenuCard appMenuCard;
    @Nullable private Rect appMenuAnchor;
    /** The frame the open App menu was last fitted to, and the window bounds that gave. */
    @Nullable private Rect appMenuFittedFrame;
    @Nullable private Rect appMenuFittedBounds;

    public AnchoredMenu(@NonNull View host, @NonNull AnchoredMenuTheme theme) {
        this.host = host;
        this.theme = theme;
    }

    // ------------------------------------------------------------------ state

    /** The live window, or null between dismissal completing and the next show. */
    @Nullable
    public PopupWindow window() {
        return window;
    }

    public boolean isShowing() {
        return window != null && window.isShowing();
    }

    /** The rows of the menu currently on screen, top to bottom; empty for bespoke content. */
    @NonNull
    public List<MenuRow> rows() {
        return rows;
    }

    // ------------------------------------------------------------------ showing

    /** Builds the panel and places it against {@code anchor}, or bottom-centred if there is none. */
    @NonNull
    public PopupWindow show(@NonNull MenuSpec spec, @Nullable View anchor) {
        PopupWindow popup = build(spec, true);
        window = popup;
        rows = spec.rows;
        placeAtAnchor(popup, anchor, spec.animateEntry);
        return popup;
    }

    /**
     * Shows the App menu {@code card} against {@code anchor}: above the icon, or below it when
     * there is no room, its arrow on the edge facing the icon, scaling out of the arrow's point.
     * Closing (any {@link #dismiss()}, or a touch outside) runs the close before the window goes.
     */
    @NonNull
    public PopupWindow showAppMenu(@NonNull AppMenuCard card, @NonNull View anchor,
                                   @Nullable Runnable onDismiss) {
        int[] location = new int[2];
        anchor.getLocationOnScreen(location);
        Rect anchorRect = new Rect(location[0], location[1],
            location[0] + anchor.getWidth(), location[1] + anchor.getHeight());
        return showAppMenu(card, anchorRect, onDismiss,
            host.getResources().getString(R.string.app_menu_a11y_pane));
    }

    /**
     * {@link #showAppMenu(AppMenuCard, View, Runnable)} against a box on the screen rather than a
     * view: the surface popup points at the press on the bar it opened from.
     *
     * @param paneTitle what a screen reader announces as the card opens
     */
    @NonNull
    public PopupWindow showAppMenu(@NonNull AppMenuCard card, @NonNull Rect anchorRect,
                                   @Nullable Runnable onDismiss,
                                   @NonNull CharSequence paneTitle) {
        boolean layered = dressAppMenu(card);
        AppMenuGeometry.Placement placement = placeAppMenu(card, anchorRect, visibleFrame());
        AppMenuCardView content = card.view;

        PopupWindow popup = newWindow(content, placement.windowWidth, placement.windowHeight,
            layered);
        // No plate (under Terl the card's own glass slab, ahead): the window only holds the rows.
        popup.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
        popup.setElevation(0f);
        popup.setAnimationStyle(0);
        popup.setClippingEnabled(false);
        popup.setTouchable(true);
        popup.setOutsideTouchable(true);
        popup.setInputMethodMode(PopupWindow.INPUT_METHOD_NOT_NEEDED);
        popup.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_UNCHANGED);
        popup.setTouchInterceptor((v, event) -> {
            // A touch outside closes the card with its own motion rather than the window's cut.
            if (event.getActionMasked() != MotionEvent.ACTION_OUTSIDE) return false;
            if (window == popup) {
                dismiss();
            }
            return true;
        });
        popup.setOnDismissListener(() -> {
            if (window == popup) {
                window = null;
                rows = Collections.emptyList();
                appMenuCard = null;
                appMenuAnchor = null;
                appMenuFittedFrame = null;
                appMenuFittedBounds = null;
            }
            if (onDismiss != null) onDismiss.run();
        });
        window = popup;
        rows = card.rows;
        appMenuCard = card;
        appMenuAnchor = new Rect(anchorRect);
        appMenuFittedFrame = null;
        appMenuFittedBounds = null;
        // The window cannot take focus (the terminal and its keyboard keep it), so it is never the
        // active window; naming the pane is what makes a screen reader announce it and move in.
        ViewCompat.setImportantForAccessibility(content,
            ViewCompat.IMPORTANT_FOR_ACCESSIBILITY_YES);
        ViewCompat.setAccessibilityPaneTitle(content, paneTitle);
        showAtScreen(popup, placement.x, placement.y);
        animateAppMenuOpen(content, placement.pivotX, placement.pivotY);
        return popup;
    }

    /**
     * Shows the App menu {@code card} as the side menu of {@code mainMenu}'s open card: the same
     * rows and shades without the arrow, beside the card and centred on {@code rowAnchor}, to its
     * left when the right has no room.
     */
    @NonNull
    public PopupWindow showAppMenuBeside(@NonNull AppMenuCard card, @NonNull View rowAnchor,
                                         @NonNull AnchoredMenu mainMenu) {
        float density = host.getResources().getDisplayMetrics().density;
        Rect frame = visibleFrame();
        int shadowRoom = AnchoredMenuGeometry.dp(density, AppMenuGeometry.SHADOW_ROOM_DP);
        boolean[] scrolls = new boolean[1];
        int height = AppMenuGeometry.sideWindowHeight(card.measureContentHeight(), frame.height(),
            shadowRoom, AnchoredMenuGeometry.dp(density, AppMenuGeometry.EDGE_MARGIN_DP), scrolls);
        int width = card.width + 2 * shadowRoom;
        boolean layered = dressAppMenu(card);
        card.view.applySide(shadowRoom, scrolls[0]);

        PopupWindow popup = newWindow(card.view, width, height, layered);
        popup.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
        popup.setElevation(0f);
        popup.setAnimationStyle(0);
        popup.setClippingEnabled(false);
        popup.setTouchable(true);
        popup.setOutsideTouchable(true);
        popup.setInputMethodMode(PopupWindow.INPUT_METHOD_NOT_NEEDED);
        popup.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_UNCHANGED);
        popup.setOnDismissListener(() -> {
            if (window == popup) {
                window = null;
                rows = Collections.emptyList();
            }
        });
        window = popup;
        rows = card.rows;
        ViewCompat.setImportantForAccessibility(card.view,
            ViewCompat.IMPORTANT_FOR_ACCESSIBILITY_YES);
        ViewCompat.setAccessibilityPaneTitle(card.view,
            host.getResources().getString(R.string.app_menu_more_shortcuts));
        PopupWindow main = mainMenu.window;
        View mainRoot = main == null ? null : main.getContentView();
        int[] xy = new int[2];
        boolean grewRight = true;
        if (mainRoot == null) {
            int[] at = new int[2];
            rowAnchor.getLocationOnScreen(at);
            xy[0] = at[0];
            xy[1] = at[1];
        } else {
            int[] mainLoc = new int[2];
            int[] rowLoc = new int[2];
            mainRoot.getLocationOnScreen(mainLoc);
            rowAnchor.getLocationOnScreen(rowLoc);
            AnchoredMenuGeometry.sideAlignedPosition(mainLoc[0], main.getWidth(),
                rowLoc[1] + rowAnchor.getHeight() / 2, width, height,
                frame.right, frame.bottom, 0, xy);
            grewRight = xy[0] > mainLoc[0];
        }
        showAtScreen(popup, xy[0], xy[1]);
        animateAppMenuOpen(card.view, grewRight ? 0f : width, height / 2f);
        return popup;
    }

    private void animateAppMenuOpen(@NonNull View content, float pivotX, float pivotY) {
        content.setPivotX(pivotX);
        content.setPivotY(pivotY);
        content.setScaleX(APP_MENU_REST_SCALE);
        content.setScaleY(APP_MENU_REST_SCALE);
        content.setAlpha(0f);
        ObjectAnimator scaleX = ObjectAnimator.ofFloat(content, View.SCALE_X, 1f);
        ObjectAnimator scaleY = ObjectAnimator.ofFloat(content, View.SCALE_Y, 1f);
        scaleX.setDuration(APP_MENU_OPEN_MS);
        scaleY.setDuration(APP_MENU_OPEN_MS);
        scaleX.setInterpolator(OPEN_SCALE_CURVE);
        scaleY.setInterpolator(OPEN_SCALE_CURVE);
        ObjectAnimator fade = ObjectAnimator.ofFloat(content, View.ALPHA, 1f);
        fade.setDuration(APP_MENU_ROW_FADE_MS);
        fade.setInterpolator(LINEAR);
        AnimatorSet open = new AnimatorSet();
        open.playTogether(scaleX, scaleY, fade);
        appMenuOpen = open;
        open.start();
    }

    private void animateAppMenuClose(@NonNull PopupWindow popup, @NonNull View content) {
        if (appMenuOpen != null) {
            appMenuOpen.cancel();
            appMenuOpen = null;
        }
        ObjectAnimator scaleX = ObjectAnimator.ofFloat(content, View.SCALE_X, APP_MENU_REST_SCALE);
        ObjectAnimator scaleY = ObjectAnimator.ofFloat(content, View.SCALE_Y, APP_MENU_REST_SCALE);
        ObjectAnimator fade = ObjectAnimator.ofFloat(content, View.ALPHA, 0f);
        AnimatorSet close = new AnimatorSet();
        close.playTogether(scaleX, scaleY, fade);
        close.setDuration(APP_MENU_CLOSE_MS);
        close.setInterpolator(EMPHASIZED_ACCELERATE);
        close.addListener(new AnimatorListenerAdapter() {
            @Override public void onAnimationEnd(Animator animation) {
                try {
                    popup.dismiss();
                } catch (Exception ignored) {
                }
            }
        });
        close.start();
    }

    @NonNull
    private static Path openScalePath() {
        Path path = new Path();
        path.moveTo(0f, 0f);
        path.cubicTo(0.05f, 0.7f, 0.2f, 1.03f, 0.5f, 1.03f);
        path.cubicTo(0.7f, 1.03f, 0.85f, 1f, 1f, 1f);
        return path;
    }

    // ------------------------------------------------------------------ Terl glass

    /** Whether the launcher runs Terl now. */
    private boolean terl() {
        return PopupGlass.terlOn(host.getContext());
    }

    /** Whether a popup opened now stands in the launcher's window layer ({@link PopupGlassPolicy}). */
    private boolean hostedInLayer(boolean terl) {
        return PopupGlassPolicy.hostedInLayer(terl, com.termux.app.window.WindowLayers.layerOf(host));
    }

    /** The popup's window: a view in the layer when {@code layered}, else a window of its own. */
    @NonNull
    private PopupWindow newWindow(@NonNull View content, int width, int height, boolean layered) {
        return layered ? new LayerPopupWindow(host, content, width, height)
            : new PopupWindow(content, width, height, false);
    }

    /**
     * Under Terl the App menu stands on the Look's glass ({@link AppMenuCardView#wearGlass}), Live
     * where it is in the layer, the solid Tint card elsewhere. Whether it stands in the layer; false
     * with Terl off, where the card is as it always was.
     */
    private boolean dressAppMenu(@NonNull AppMenuCard card) {
        boolean terl = terl();
        boolean layered = hostedInLayer(terl);
        if (!terl || card.view.wearsGlass()) return layered;
        int tintBase = card.groupShades.length == 0 ? 0 : card.groupShades[0];
        PopupGlass.Look look = popupLook(tintBase, 0);
        PopupGlass glass = new PopupGlass(host.getContext(), host, look,
            PopupGlassPolicy.kind(true, layered, look.blurDp));
        card.view.wearGlass(glass.root());
        return layered;
    }

    /**
     * The sheets' glass of the Terl Look a popup wears: the theme's numbers when it carries Terl's
     * (its corners set), else the Look read afresh; {@code minimumOpacityPercent} floors it.
     */
    @NonNull
    private PopupGlass.Look popupLook(int tintBase, int minimumOpacityPercent) {
        float corner = theme.cornerRadiusPx();
        if (corner < 0f) {
            PopupGlass.Look terl = PopupGlass.terlLook(host.getContext(), tintBase);
            if (terl != null) {
                // The menu's own minimum lifts it as far as the worn Look lets its floors.
                return new PopupGlass.Look(AnchoredMenuGeometry.clamp(
                    com.termux.app.look.TerlGlass.lift(terl.opacityPercent, minimumOpacityPercent,
                        PopupGlass.terlFloorShare(host.getContext())), 0, 100),
                    terl.blurDp, terl.grainPercent, terl.cornerRadiusPx, terl.tintRgb);
            }
            corner = 0f;
        }
        int opacity = AnchoredMenuGeometry.clamp(
            Math.max(theme.opacityPercent(), minimumOpacityPercent), 0, 100);
        return new PopupGlass.Look(opacity, theme.blurEnabled() ? theme.blurRadiusDp() : 0,
            theme.grainPercent(), corner, theme.plateTint(tintBase));
    }

    /**
     * Lays {@code card} out against {@code anchorRect} in {@code frame}: above the box, or below
     * it when there is no room, its arrow on the edge facing it. The card's view takes the place.
     */
    @NonNull
    private AppMenuGeometry.Placement placeAppMenu(@NonNull AppMenuCard card, @NonNull Rect anchorRect,
                                                   @NonNull Rect frame) {
        float density = host.getResources().getDisplayMetrics().density;
        int shadowRoom = AnchoredMenuGeometry.dp(density, AppMenuGeometry.SHADOW_ROOM_DP);
        int arrowWidth = AnchoredMenuGeometry.dp(density, AppMenuGeometry.ARROW_WIDTH_DP);
        int arrowHeight = AnchoredMenuGeometry.dp(density, AppMenuGeometry.ARROW_HEIGHT_DP);
        // The arrow stays off the edge's rounding: the outer radius, or a lone row's pill end.
        int edgeRadius = Math.max(AppMenuGeometry.OUTER_RADIUS_DP, AppMenuGeometry.ROW_HEIGHT_DP / 2);
        int arrowInset = AnchoredMenuGeometry.dp(density, edgeRadius) + arrowWidth / 2;
        AppMenuGeometry.Placement placement = new AppMenuGeometry.Placement();
        AppMenuGeometry.place(anchorRect, frame, card.width, card.measureContentHeight(),
            arrowWidth, arrowHeight, shadowRoom,
            AnchoredMenuGeometry.dp(density, AppMenuGeometry.ANCHOR_GAP_DP),
            AnchoredMenuGeometry.dp(density, AppMenuGeometry.EDGE_MARGIN_DP), arrowInset, placement);
        card.view.applyPlacement(placement, shadowRoom, arrowWidth, arrowHeight,
            card.arrowShade(placement.arrowOnTop));
        return placement;
    }

    /**
     * The open App menu takes typing (#458, reply in place): its window becomes focusable and
     * asks for the keyboard, which a reply field in it then gets. False when no App menu is open.
     */
    public boolean takeAppMenuTyping() {
        PopupWindow popup = window;
        if (popup == null || !popup.isShowing() || appMenuCard == null
            || popup.getContentView() != appMenuCard.view) return false;
        if (!popup.isFocusable()) {
            popup.setFocusable(true);
            popup.setInputMethodMode(PopupWindow.INPUT_METHOD_NEEDED);
            popup.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE
                | WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_VISIBLE);
            popup.update();
        }
        return true;
    }

    /**
     * Lays the open App menu out again for what it holds now (a reply's composer in place of its
     * actions) and the frame {@code frameSource}'s window sees, the keyboard taken off: it stands
     * above the keyboard, its box held inside the frame ({@link AppMenuGeometry#anchorWithin}).
     * Moved and resized only when the place changed.
     */
    public void refitAppMenu(@NonNull View frameSource) {
        refit(frameSource, false);
    }

    /**
     * {@link #refitAppMenu}, whatever the frame: the card's content changed (a reply's composer in
     * place of its actions), so it is measured and placed again.
     */
    public void refitAppMenuNow(@NonNull View frameSource) {
        refit(frameSource, true);
    }

    private void refit(@NonNull View frameSource, boolean contentChanged) {
        PopupWindow popup = window;
        AppMenuCard card = appMenuCard;
        Rect anchor = appMenuAnchor;
        if (popup == null || card == null || anchor == null || !popup.isShowing()
            || popup.getContentView() != card.view) return;
        Rect frame = new Rect(visibleFrame());
        Rect seen = new Rect();
        frameSource.getWindowVisibleDisplayFrame(seen);
        if (!seen.isEmpty()) frame.bottom = Math.min(frame.bottom, seen.bottom);
        // An insets dispatch that moved nothing measures and lays out nothing.
        if (!contentChanged && frame.equals(appMenuFittedFrame)) return;
        appMenuFittedFrame = frame;
        AppMenuGeometry.Placement placement = placeAppMenu(card,
            AppMenuGeometry.anchorWithin(anchor, frame), frame);
        int[] origin = new int[2];
        host.getRootView().getLocationOnScreen(origin);
        Rect bounds = new Rect(AnchoredMenuGeometry.toWindowX(placement.x, origin[0]),
            AnchoredMenuGeometry.toWindowY(placement.y, origin[1]), 0, 0);
        bounds.right = bounds.left + placement.windowWidth;
        bounds.bottom = bounds.top + placement.windowHeight;
        if (bounds.equals(appMenuFittedBounds)) return;
        appMenuFittedBounds = bounds;
        refitUpdates++;
        popup.update(bounds.left, bounds.top, bounds.width(), bounds.height());
    }

    /** How many times the open App menu's window was moved or resized by a refit, for tests. */
    int refitUpdatesForTest() {
        return refitUpdates;
    }

    private int refitUpdates;

    /**
     * Shows {@code popup} at a position given in screen coordinates. showAtLocation takes the
     * parent window's coordinates, which differ from the screen's in split screen and freeform.
     */
    private void showAtScreen(@NonNull PopupWindow popup, int screenX, int screenY) {
        int[] origin = new int[2];
        host.getRootView().getLocationOnScreen(origin);
        popup.showAtLocation(host, Gravity.TOP | Gravity.LEFT,
            AnchoredMenuGeometry.toWindowX(screenX, origin[0]),
            AnchoredMenuGeometry.toWindowY(screenY, origin[1]));
    }

    @NonNull
    private Rect visibleFrame() {
        int screenW = host.getResources().getDisplayMetrics().widthPixels;
        int screenH = host.getResources().getDisplayMetrics().heightPixels;
        Rect visibleFrame = new Rect(0, 0, screenW, screenH);
        host.getWindowVisibleDisplayFrame(visibleFrame);
        if (visibleFrame.isEmpty()) {
            visibleFrame.set(0, 0, screenW, screenH);
        }
        View keys = host.getRootView().findViewById(R.id.inapp_keyboard_container);
        if (keys != null && keys.isShown() && keys.getHeight() > 0) {
            // The window's visible frame knows only the system keyboard; every menu reads the
            // in-app one here too, so none opens under the keys.
            keys.getLocationOnScreen(keyboardAt);
            AnchoredMenuGeometry.standOnKeyboard(visibleFrame, keyboardAt[1],
                keyboardAt[1] + keys.getHeight());
        }
        // A popup in the launcher's own layer is not resized for the system keyboard as a popup
        // window was: it stands above the keyboard's top, which the activity passes on.
        int imeTop = LayerPopups.imeTopInWindow(host);
        if (imeTop != Integer.MAX_VALUE) {
            host.getRootView().getLocationOnScreen(keyboardAt);
            visibleFrame.bottom = Math.max(visibleFrame.top,
                Math.min(visibleFrame.bottom, keyboardAt[1] + imeTop));
        }
        return visibleFrame;
    }

    private final int[] keyboardAt = new int[2];

    /**
     * Builds the panel and places it beside {@code mainMenu}, vertically centred on the row that
     * opened it. Falls back to plain anchoring when the main menu has no content view to align to.
     */
    @NonNull
    public PopupWindow showAlignedToRow(@NonNull MenuSpec spec, @NonNull View rowAnchor,
                                        @NonNull AnchoredMenu mainMenu) {
        PopupWindow popup = build(spec, true);
        window = popup;
        rows = spec.rows;
        PopupWindow main = mainMenu.window;
        View mainRoot = main == null ? null : main.getContentView();
        if (mainRoot == null) {
            placeAtAnchor(popup, rowAnchor, spec.animateEntry);
            return popup;
        }
        int screenW = host.getResources().getDisplayMetrics().widthPixels;
        int screenH = host.getResources().getDisplayMetrics().heightPixels;
        int[] mainLoc = new int[2];
        int[] rowLoc = new int[2];
        mainRoot.getLocationOnScreen(mainLoc);
        rowAnchor.getLocationOnScreen(rowLoc);
        int[] xy = new int[2];
        AnchoredMenuGeometry.sideAlignedPosition(mainLoc[0], main.getWidth(),
            rowLoc[1] + (rowAnchor.getHeight() / 2), popup.getWidth(), popup.getHeight(),
            screenW, screenH, dp(AnchoredMenuGeometry.GAP_DP), xy);
        showAtScreen(popup, xy[0], xy[1]);
        return popup;
    }

    /**
     * Builds the panel but hands the window over untracked, for a caller that runs its own window
     * lifecycle (the folder popup's spring transition and dim). Such a caller owns dismissal and
     * replaces the dismiss listener, so this menu deliberately keeps no reference to it.
     */
    @NonNull
    public PopupWindow buildDetached(@NonNull MenuSpec spec) {
        return build(spec, false);
    }

    /**
     * Places {@code popup} against {@code anchor}. Public so a detached owner can reuse the exact
     * placement policy the tracked path uses. {@code animate} is kept for callers' signatures: the
     * enter animation is the theme's popup transition, the same for every menu.
     */
    public void placeAtAnchor(@NonNull PopupWindow popup, @Nullable View anchor, boolean animate) {
        int screenW = host.getResources().getDisplayMetrics().widthPixels;
        Rect visibleFrame = visibleFrame();
        int gap = dp(AnchoredMenuGeometry.GAP_DP);
        if (anchor != null) {
            int[] location = new int[2];
            anchor.getLocationOnScreen(location);
            Rect anchorRect = new Rect(location[0], location[1],
                location[0] + anchor.getWidth(), location[1] + anchor.getHeight());
            int[] xy = new int[2];
            AnchoredMenuGeometry.anchoredPosition(anchorRect, popup.getWidth(), popup.getHeight(),
                screenW, visibleFrame, gap, xy);
            showAtScreen(popup, xy[0], xy[1]);
        } else {
            popup.showAtLocation(host, Gravity.CENTER_HORIZONTAL | Gravity.BOTTOM, 0,
                host.getHeight() + gap);
        }
    }

    /**
     * Places {@code popup}, already showing, against {@code anchor} again, by the same policy as
     * {@link #placeAtAnchor}: for an anchor that moved under it (the bar riding the keyboard). The
     * window moves only when its place changed.
     */
    public void moveToAnchor(@NonNull PopupWindow popup, @NonNull View anchor) {
        if (!popup.isShowing()) return;
        int screenW = host.getResources().getDisplayMetrics().widthPixels;
        Rect visibleFrame = visibleFrame();
        anchor.getLocationOnScreen(moveAt);
        moveAnchor.set(moveAt[0], moveAt[1], moveAt[0] + anchor.getWidth(),
            moveAt[1] + anchor.getHeight());
        AnchoredMenuGeometry.anchoredPosition(moveAnchor, popup.getWidth(), popup.getHeight(),
            screenW, visibleFrame, dp(AnchoredMenuGeometry.GAP_DP), moveXY);
        host.getRootView().getLocationOnScreen(moveAt);
        // PopupWindow.update leaves the window alone when nothing changed.
        popup.update(AnchoredMenuGeometry.toWindowX(moveXY[0], moveAt[0]),
            AnchoredMenuGeometry.toWindowY(moveXY[1], moveAt[1]), -1, -1);
    }

    private final int[] moveAt = new int[2];
    private final int[] moveXY = new int[2];
    private final Rect moveAnchor = new Rect();

    // ------------------------------------------------------------------ dismissing

    /**
     * Takes the panel away (the theme's popup exit transition), then releases the window.
     */
    public void dismiss() {
        rows = Collections.emptyList();
        PopupWindow popup = window;
        if (popup == null) return;
        View content = popup.getContentView();
        if (content instanceof AppMenuCardView && popup.isShowing()) {
            // The card is no longer this slot's menu the moment it starts closing, so a new one
            // can open over it and nothing highlights a row that is on its way out.
            window = null;
            animateAppMenuClose(popup, content);
            return;
        }
        dismissAnimated(popup, () -> {
            if (window == popup) window = null;
        });
    }

    /**
     * Hands the open panel's window to a drag that started on one of its rows (Launcher3 defers the
     * popup's removal the same way): the panel goes from sight at once, and this slot forgets it,
     * so menus that close or open meanwhile leave it alone. The window holds the dragging finger's
     * stream, so it stays until the caller dismisses it, once the finger has lifted. Null with no
     * panel open.
     */
    @Nullable
    public PopupWindow releaseForDrag() {
        PopupWindow popup = window;
        if (popup == null) return null;
        window = null;
        rows = Collections.emptyList();
        if (appMenuOpen != null) {
            appMenuOpen.cancel();
            appMenuOpen = null;
        }
        View content = popup.getContentView();
        if (content != null) content.setAlpha(0f);
        return popup;
    }

    /** Dismisses {@code popup}; the exit is the theme's popup transition. Shared with detached owners. */
    public void dismissAnimated(@NonNull PopupWindow popup, @Nullable Runnable onDone) {
        try {
            popup.dismiss();
        } catch (Exception ignored) {
        }
        if (onDone != null) onDone.run();
    }

    // ------------------------------------------------------------------ hit testing

    /** Squared distance from a raw screen point to this panel; {@code MAX_VALUE} when not showing. */
    public float squaredDistanceTo(float rawX, float rawY) {
        if (!isShowing()) return Float.MAX_VALUE;
        Rect bounds = new Rect();
        if (!screenRect(window.getContentView(), bounds)) return Float.MAX_VALUE;
        return AnchoredMenuGeometry.squaredDistanceTo(bounds, rawX, rawY);
    }

    /** The on-screen rect of {@code view}, or false when it has not been laid out. */
    public static boolean screenRect(@Nullable View view, @NonNull Rect outRect) {
        if (view == null || outRect == null || view.getWidth() <= 0 || view.getHeight() <= 0) {
            return false;
        }
        int[] loc = new int[2];
        view.getLocationOnScreen(loc);
        outRect.set(loc[0], loc[1], loc[0] + view.getWidth(), loc[1] + view.getHeight());
        return true;
    }

    public static boolean isRawInsideView(@Nullable View view, float rawX, float rawY) {
        Rect bounds = new Rect();
        if (!screenRect(view, bounds)) return false;
        return rawX >= bounds.left && rawX <= bounds.right
            && rawY >= bounds.top && rawY <= bounds.bottom;
    }

    // ------------------------------------------------------------------ construction

    @NonNull
    private PopupWindow build(@NonNull MenuSpec spec, boolean tracked) {
        View content = spec.content;
        float density = host.getResources().getDisplayMetrics().density;
        int screenW = host.getResources().getDisplayMetrics().widthPixels;
        int screenH = host.getResources().getDisplayMetrics().heightPixels;
        int maxWidth = AnchoredMenuGeometry.maxWidth(screenW, density);
        int minWidth = AnchoredMenuGeometry.minWidth(screenW, spec.tightWrap, density);
        int maxHeight = AnchoredMenuGeometry.maxHeight(screenH, density);
        int fixedWidth = spec.requestedWidth > 0
            ? AnchoredMenuGeometry.clamp(spec.requestedWidth, minWidth, maxWidth) : -1;

        // Measure the full vertical content before imposing the popup viewport. Measuring the
        // content itself with AT_MOST can clamp a LinearLayout before it enters the ScrollView,
        // leaving trailing action rows laid out beyond its reported bounds and therefore clipped.
        content.measure(
            fixedWidth > 0
                ? View.MeasureSpec.makeMeasureSpec(fixedWidth, View.MeasureSpec.EXACTLY)
                : View.MeasureSpec.makeMeasureSpec(maxWidth, View.MeasureSpec.AT_MOST),
            View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED)
        );
        int desiredWidth = fixedWidth > 0
            ? fixedWidth
            : AnchoredMenuGeometry.clamp(content.getMeasuredWidth(), minWidth, maxWidth);
        int desiredHeight = Math.max(dp(MIN_PANEL_HEIGHT_DP),
            Math.min(content.getMeasuredHeight(), maxHeight));

        ScrollView scrollView = new ScrollView(host.getContext());
        scrollView.setFillViewport(true);
        scrollView.setOverScrollMode(View.OVER_SCROLL_NEVER);
        scrollView.setVerticalScrollBarEnabled(spec.showVerticalScrollbar);
        scrollView.setScrollbarFadingEnabled(false);
        scrollView.setFadingEdgeLength(dp(18));
        scrollView.setVerticalFadingEdgeEnabled(true);
        scrollView.addView(content, new FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        boolean terl = terl();
        boolean layered = hostedInLayer(terl);
        PopupWindow popup = layered
            ? new LayerPopupWindow(host, null, desiredWidth, desiredHeight)
            : new PopupWindow(host.getContext());
        popup.setWidth(desiredWidth);
        popup.setHeight(desiredHeight);
        if (terl) {
            // Under Terl: the Look's glass, Live in the window's layer, else the solid Tint card.
            PopupGlass.Look look = popupLook(spec.tintBase, spec.minimumOpacityPercent);
            PopupGlass glass = new PopupGlass(host.getContext(), host, look,
                PopupGlassPolicy.kind(true, layered, look.blurDp));
            FrameLayout popupRoot = glass.root();
            popupRoot.addView(scrollView, new FrameLayout.LayoutParams(desiredWidth, desiredHeight));
            float elevation = host.getResources().getDimension(
                com.google.android.material.R.dimen.m3_comp_menu_container_elevation);
            // In the layer the slab casts its own shadow; a window casts it for its content.
            if (layered) popupRoot.setElevation(elevation);
            popup.setContentView(popupRoot);
            popup.setBackgroundDrawable(null);
            popup.setElevation(elevation);
        } else if (theme.blurEnabled() && theme.blurRadiusDp() > 0) {
            // The optional glass plate: a blur under a tinted medium-corner surface. The plain
            // path below is the stock menu surface.
            FrameLayout popupRoot = new FrameLayout(host.getContext());
            int alpha = AnchoredMenuGeometry.clamp(
                Math.max(theme.opacityPercent(), spec.minimumOpacityPercent), 0, 100);
            int overlayColor = (((int) (255f * (alpha / 100f))) << 24)
                | (theme.plateTint(spec.tintBase) & 0x00FFFFFF);
            MaterialShapeDrawable plate = M3.surface(host.getContext(),
                com.google.android.material.R.attr.shapeAppearanceCornerMedium, overlayColor);
            float corner = theme.cornerRadiusPx();
            // Under Terl the plate wears Terl's Corners.
            if (corner >= 0f) {
                plate.setShapeAppearanceModel(plate.getShapeAppearanceModel().withCornerSize(corner));
            }
            plate.setStroke(host.getResources().getDimension(
                    com.google.android.material.R.dimen.m3_comp_outlined_card_outline_width),
                ColorStateList.valueOf(ChromeShade.rim(M3.stateLayer(M3.onSurface(host.getContext()),
                    M3.STATE_DRAGGED))));
            popupRoot.setBackground(plate);
            popupRoot.setClipToOutline(true);
            // What the launcher's window draws beneath the menu, blurred once it is laid out
            // (a Snapshot: the menu is a window of its own, which the layered Live glass cannot serve). Where
            // nothing can be recorded the plate's tint stands alone.
            android.widget.ImageView blurView = new android.widget.ImageView(host.getContext());
            blurView.setScaleType(android.widget.ImageView.ScaleType.FIT_XY);
            blurView.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            popupRoot.addView(blurView, new FrameLayout.LayoutParams(desiredWidth, desiredHeight));
            com.termux.app.chrome.PanelBackdrop backdrop =
                new com.termux.app.chrome.PanelBackdrop(blurView, host,
                    "menu@" + Integer.toHexString(System.identityHashCode(blurView)));
            float blurRadiusPx = Math.max(0f, (float) dp(theme.blurRadiusDp()));
            // Taken each time the menu's window shows, and gone with it however it is dismissed,
            // its buffers with it.
            blurView.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener() {
                @Override public void onViewAttachedToWindow(@NonNull View v) {
                    if (!backdrop.open(blurRadiusPx)) backdrop.close();
                }

                @Override public void onViewDetachedFromWindow(@NonNull View v) {
                    backdrop.close();
                }
            });
            // The tint over the blur, as the old blur view laid it.
            View overlay = new View(host.getContext());
            overlay.setBackground(new android.graphics.drawable.ColorDrawable(overlayColor));
            popupRoot.addView(overlay, new FrameLayout.LayoutParams(desiredWidth, desiredHeight));
            // The dock's grain over the blur and under the rows, the same static tile every glass
            // surface lays (the plate's outline clips it).
            int grain = theme.grainPercent();
            if (grain > 0) {
                View grainView = new View(host.getContext());
                grainView.setBackground(com.termux.app.DockGlassRendering.createGrainLayer(
                    host.getResources(), grain));
                popupRoot.addView(grainView,
                    new FrameLayout.LayoutParams(desiredWidth, desiredHeight));
            }
            popupRoot.addView(scrollView, new FrameLayout.LayoutParams(desiredWidth, desiredHeight));
            popup.setContentView(popupRoot);
            popup.setBackgroundDrawable(null);
            popup.setElevation(host.getResources().getDimension(
                com.google.android.material.R.dimen.m3_comp_menu_container_elevation));
        } else {
            popup.setContentView(scrollView);
            M3.styleMenuPopup(host.getContext(), popup);
            // The plain surface honours the user's menu opacity preference too.
            android.graphics.drawable.Drawable surface = popup.getBackground();
            float plainCorner = theme.cornerRadiusPx();
            // Under Terl the plain plate wears Terl's Corners and Tint as the blur plate does.
            if (plainCorner >= 0f && surface instanceof MaterialShapeDrawable) {
                MaterialShapeDrawable plain = (MaterialShapeDrawable) surface;
                plain.setShapeAppearanceModel(
                    plain.getShapeAppearanceModel().withCornerSize(plainCorner));
                plain.setFillColor(ColorStateList.valueOf(
                    0xFF000000 | (theme.plateTint(spec.tintBase) & 0x00FFFFFF)));
            }
            if (surface != null) {
                int plainAlpha = AnchoredMenuGeometry.clamp(
                    Math.max(theme.opacityPercent(), spec.minimumOpacityPercent), 0, 100);
                surface.setAlpha(Math.round(255f * (plainAlpha / 100f)));
            }
        }
        popup.setFocusable(false);
        popup.setTouchable(true);
        popup.setOutsideTouchable(true);
        popup.setInputMethodMode(PopupWindow.INPUT_METHOD_NOT_NEEDED);
        popup.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_UNCHANGED);
        Runnable onDismiss = spec.onDismiss;
        popup.setOnDismissListener(() -> {
            if (tracked && window == popup && !popup.isShowing()) {
                window = null;
                rows = Collections.emptyList();
            }
            if (onDismiss != null) onDismiss.run();
        });
        return popup;
    }

    private int dp(int value) {
        return Math.round(value * host.getResources().getDisplayMetrics().density);
    }
}
