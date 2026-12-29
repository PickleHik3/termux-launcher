package com.termux.app.controlbar;

import android.graphics.drawable.Drawable;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.view.WindowInsetsCompat;

/**
 * The keyboard's grab handle and its peek card (spec "The tiling wall", The keyboard; ADR 0048
 * §6), pure. On a Workspace the launcher keyboard wears a short glass bar at the top centre of its
 * own glass, in a thin band above its keys; with the keyboard down the same band peeks from the
 * screen's bottom as a card, above Android's home gesture, with a small keyboard drawn on it in
 * the bar's place ({@link KeyboardMark}). A tap on the handle hides the keyboard,
 * a tap on the card shows it; a drag on either moves the keyboard with the finger (#490). On Home
 * the keyboard has the same handle and leaves no card: a tap on a terminal or a field raises it.
 * A long swipe straight down over the keys is a drag on the handle too, wherever it began
 * ({@link KeyboardHandleTouch#take}).
 *
 * <p>A hide by the person (a tap, or a swipe down) puts the keyboard away for now: a tap on a
 * terminal or a field taking focus brings it back. Who raised the keyboard, and so who lowers it,
 * is {@code terminal/inappkeyboard/KeyboardOwner} (the keyboard model, 2026-12-03); nothing keeps
 * it down.
 */
public final class KeyboardHandle {

    /** What a released touch on the handle asks for. */
    public enum Swipe { UP, DOWN, NONE }

    /** Who hears the handle: its taps and swipes, and a drag the keyboard follows (#490). */
    public interface Listener {
        /** A released swipe or tap: up shows the launcher's keyboard, down puts it away for now. */
        void onSwiped(@NonNull Swipe swipe);

        /** A long swipe down over the keys was let go where the keyboard could not follow it: away with it. */
        default void onSwipedOverKeys() {
            onSwiped(Swipe.DOWN);
        }

        /**
         * A drag began, going up ({@code opening}) or down: the keyboard's height in px the finger
         * moves it over, or 0 where it cannot follow, and the release is then a swipe.
         */
        default int onDragBegin(boolean opening) { return 0; }

        /** The finger stands {@code dyPx} below where it went down (negative above). */
        default void onDrag(float dyPx) { }

        /** The finger let go {@code dyPx} from where it went down, at {@code vyPxPerSec}. */
        default void onDragEnd(float dyPx, float vyPxPerSec) { }

        /**
         * Whether the launcher keyboard can stand for a handle at all: on, docked (not floating),
         * and no hardware or phone keyboard in its place. Read on every ride; cheap.
         */
        default boolean applies() { return true; }

        /**
         * A long press on the handle in the keyboard ({@code owner}, the view it stands on): the
         * popup of {@link KeyboardHandle#popupActions}. Not sent from the peek card.
         */
        default void onLongPress(@NonNull View owner) { }

        /** The handle came or went ({@link ControlBar#keyboardHandleShown}): the keyboard's grip follows. */
        default void shownChanged() { }

        /** The keyboard's glass for the peek card {@code anchor}, as the glass service wears the keyboard's own; null for none. */
        @Nullable default Drawable glass(@NonNull View anchor) { return null; }

        /**
         * The peek card {@code anchor} cannot show on any frame now (the keyboard up at rest, or
         * no handle here): its glass lets its entry go, so a Live slot it held goes to a surface
         * on the screen. {@link #glass} wears it again before the card returns.
         */
        default void letGlassGo(@NonNull View anchor) { }

        /** A handle nobody hears. */
        Listener NONE = swipe -> { };
    }

    /** What the handle's long-press popup offers: close puts the keyboard away, the others switch its style. */
    public enum Action { CLOSE, FLOATING, DOCKED }

    private static final Action[] WHILE_DOCKED = {Action.CLOSE, Action.FLOATING};
    private static final Action[] WHILE_FLOATING = {Action.CLOSE, Action.DOCKED};
    private static final Action[] CLOSE_ONLY = {Action.CLOSE};

    /**
     * The pills the popup offers: close, and the other style (one at a time, by the keyboard's
     * state): Floating while docked, Docked while floating; only close while the drawer's sheet is
     * set on the keyboard. Shared arrays; not to be changed.
     */
    @NonNull
    public static Action[] popupActions(boolean floating, boolean sheetSet) {
        // The drawer's sheet is on the keyboard: a form change would move it under the drawer.
        if (sheetSet) return CLOSE_ONLY;
        return floating ? WHILE_FLOATING : WHILE_DOCKED;
    }

    /** How far a swipe travels to count, in dp (as the wall's keyboard swipe). */
    public static final float COMMIT_DP = 32f;
    /** How fast a shorter swipe is flicked to count, in dp per second. */
    public static final float FLING_DP_PER_SEC = 500f;

    /** How far back up a finger has to go to keep the keyboard ({@link #putsAway}), in dp: more than it wobbles. */
    static final float BACK_UP_DP = 12f;

    /** The handle's line: a hairline at rest, in dp. */
    public static final float BAR_WIDTH_DP = 44f;
    public static final float BAR_HEIGHT_DP = 2f;
    /** The line while a finger is on it: thicker, and lit in the accent. */
    public static final float BAR_PRESSED_HEIGHT_DP = 4f;
    /** How wide a touch around the bar belongs to the handle, in dp. */
    public static final float TOUCH_WIDTH_DP = 120f;
    /**
     * The band at the keyboard's top that holds the handle, in dp: the room above the keys, and
     * the peek card's height, so the card is the keyboard's top border to the pixel. Thin, so the
     * Dock and the keyboard under it read as one surface.
     */
    public static final float BAND_DP = 8f;

    /** The keyboard's mark on the peek card ({@link KeyboardMark}), in dp. */
    public static final float MARK_WIDTH_DP = 68f;
    public static final float MARK_HEIGHT_DP = 13f;
    /** The least room over and under the mark, in dp. */
    static final float MARK_AIR_DP = 3f;
    /** How high Android's gesture pill reaches over the screen's bottom, in dp. */
    static final float ANDROID_PILL_TOP_DP = 14f;

    /**
     * The swipe a release asks for, {@code dy} px travelled (positive down) at {@code vy} px per
     * second: one that went far enough, or was flicked on the same way; a flick back cancels.
     */
    @NonNull
    public static Swipe release(float dy, float vy, float density) {
        if (dy == 0f) return Swipe.NONE;
        boolean up = dy < 0f;
        float along = up ? -vy : vy;
        float fling = FLING_DP_PER_SEC * density;
        if (along <= -fling) return Swipe.NONE;
        if (Math.abs(dy) >= COMMIT_DP * density || along >= fling) return up ? Swipe.UP : Swipe.DOWN;
        return Swipe.NONE;
    }

    /**
     * Whether a swipe down over the keys, let go {@code dy} px from where the keyboard took it over
     * at {@code vy} px per second (both positive down), puts the keyboard away: it came the whole way
     * already, so only a finger that went back up, or was flicked up, keeps it.
     */
    public static boolean putsAway(float dy, float vy, float density) {
        return dy > -BACK_UP_DP * density && vy > -FLING_DP_PER_SEC * density;
    }

    /** What a tap asks for: on the peek card ({@code onPeek}) the keyboard up, on the handle down. */
    @NonNull
    public static Swipe tap(boolean onPeek) {
        return onPeek ? Swipe.UP : Swipe.DOWN;
    }

    /**
     * Whether a touch going down at {@code xPx}, {@code yPx} in a keyboard {@code widthPx} wide
     * starts on the handle: in the band above the keys, within the touch width round the centre.
     * A touch anywhere else belongs to the keys (their popups and corner swipes).
     */
    public static boolean onHandle(float xPx, float yPx, int widthPx, int bandPx, float density) {
        if (yPx < 0f || yPx >= bandPx) return false;
        float half = TOUCH_WIDTH_DP * density / 2f;
        return Math.abs(xPx - widthPx / 2f) <= half;
    }

    /**
     * The room the keyboard keeps above its keys with the handle in it: its own top rim
     * ({@code innerTopPx}) where that is already as tall as the band, else the band.
     */
    public static int keyboardTopPaddingPx(int innerTopPx, int bandPx) {
        return Math.max(Math.max(0, innerTopPx), Math.max(0, bandPx));
    }

    /** How far in from the screen's edge Android takes a swipe as its own, dp. */
    static final float ANDROID_SWIPE_DP = 24f;

    /** {@link #gestureBottomPx(int, int, boolean, float)} for a window's {@code insets}. */
    public static int gestureBottomPx(@NonNull WindowInsetsCompat insets, float density) {
        return gestureBottomPx(insets.getInsets(WindowInsetsCompat.Type.mandatorySystemGestures()).bottom,
            insets.getInsets(WindowInsetsCompat.Type.tappableElement()).bottom,
            insets.isVisible(WindowInsetsCompat.Type.navigationBars()), density);
    }

    /**
     * The room at the screen's bottom that is Android's gesture: {@code mandatoryPx}. A button bar's
     * is as tall as its buttons ({@code tappablePx}, 0 with gesture navigation), also while Full
     * screen hides it; then only a swipe from the edge, which brings the buttons back, is Android's.
     */
    public static int gestureBottomPx(int mandatoryPx, int tappablePx, boolean navigationShown, float density) {
        if (navigationShown || tappablePx <= 0) return Math.max(0, mandatoryPx);
        return Math.min(Math.max(0, mandatoryPx), Math.round(ANDROID_SWIPE_DP * density));
    }

    /** What Android holds of the screen's bottom, px. */
    public static final class Navigation {
        public static final Navigation NONE = new Navigation(0, 0);

        /** How far its own gesture reaches up, which no app can claim ({@link #gestureBottomPx}). */
        public final int gesturePx;
        /** How high it draws there ({@link #navigationDrawnPx}). */
        public final int drawnPx;

        public Navigation(int gesturePx, int drawnPx) {
            this.gesturePx = gesturePx;
            this.drawnPx = drawnPx;
        }

        /** Read from a window's {@code insets}; {@code before} itself while nothing changed. */
        @NonNull
        public static Navigation of(@NonNull WindowInsetsCompat insets, float density, @NonNull Navigation before) {
            int gesture = gestureBottomPx(insets, density);
            int drawn = navigationDrawnPx(insets.getInsets(WindowInsetsCompat.Type.navigationBars()).bottom,
                insets.getInsets(WindowInsetsCompat.Type.tappableElement()).bottom,
                insets.isVisible(WindowInsetsCompat.Type.navigationBars()), density);
            return gesture == before.gesturePx && drawn == before.drawnPx ? before : new Navigation(gesture, drawn);
        }
    }

    /**
     * How high Android draws at the screen's bottom: its buttons ({@code tappablePx}), else its
     * gesture pill inside {@code navigationPx}; 0 while the navigation is hidden.
     */
    public static int navigationDrawnPx(int navigationPx, int tappablePx, boolean navigationShown, float density) {
        if (!navigationShown) return 0;
        if (tappablePx > 0) return tappablePx;
        return Math.min(Math.max(0, navigationPx), Math.round(ANDROID_PILL_TOP_DP * density));
    }

    /**
     * The least foot ({@link #peekBottomPx}) that leaves the mark its room between the card's top
     * and what Android draws ({@code drawnPx}): under a gesture pill the foot has it already, over
     * buttons the card grows by it.
     */
    public static int markFootPx(int drawnPx, float density) {
        return Math.max(0, drawnPx) + Math.round((MARK_HEIGHT_DP + 2f * MARK_AIR_DP - BAND_DP) * density);
    }

    /**
     * The mark's middle above the screen's bottom: halfway between what Android draws and the
     * card's top. Over Android's buttons it stands on their bar's edge: they are drawn well below
     * it, so halfway would look pushed up against the card's top.
     */
    static float markCenterPx(int drawnPx, int peekTopPx, float density) {
        int drawn = Math.max(0, drawnPx);
        if (drawn > Math.round(ANDROID_PILL_TOP_DP * density)) return drawn + (MARK_HEIGHT_DP / 2f + 1f) * density;
        return drawn + Math.max(0, peekTopPx - drawn) / 2f;
    }

    /**
     * How much of the hairline the card shows in place of the mark: none until the keyboard's top
     * ({@code keyboardTopAbovePx}, negative for none) reaches the card's band, all of it at the
     * band's top, where the keyboard's own hairline takes over.
     */
    static float lineShare(float keyboardTopAbovePx, int peekBottomPx, int bandPx) {
        if (bandPx <= 0) return 0f;
        return Math.max(0f, Math.min(1f, (keyboardTopAbovePx - Math.max(0, peekBottomPx)) / bandPx));
    }

    /**
     * The peek card's band's foot above the screen's bottom: on Android's navigation
     * ({@code keptBottomPx}) and never inside its home gesture ({@code gestureBottomPx}). The card's
     * glass runs on below it to the screen's edge ({@link #peekCardHeightPx}); its handle and touch
     * stay above it.
     */
    public static int peekBottomPx(int keptBottomPx, int gestureBottomPx) {
        return Math.max(Math.max(0, keptBottomPx), Math.max(0, gestureBottomPx));
    }

    /**
     * The peek card's top above the screen's bottom: what a Workspace's bar stands on with the
     * keyboard down. One owner for the card's place and the bar's floor.
     */
    public static int peekTopPx(int keptBottomPx, int gestureBottomPx, int bandPx) {
        return peekBottomPx(keptBottomPx, gestureBottomPx) + Math.max(0, bandPx);
    }

    /**
     * How far the peek card rides up from its rest while the keyboard rises past it: its top on
     * the keyboard's drawn top ({@code keyboardTopAbovePx} above the screen's bottom, negative when
     * none is drawn), so the card covers the keyboard's own band and the two read as one surface.
     * 0 or negative (up).
     */
    public static float peekRideTyPx(float keyboardTopAbovePx, int peekTopPx) {
        if (keyboardTopAbovePx < 0f) return 0f;
        return -Math.max(0f, keyboardTopAbovePx - peekTopPx);
    }

    /**
     * Whether the peek card shows: where the handle does ({@code handleShown}) and the keyboard is
     * not standing up at rest; while it moves ({@code keyboardUp} with the stack still
     * {@code stackTranslationPx} below its up rest) the card rides on it.
     */
    public static boolean peekShown(boolean handleShown, boolean keyboardUp, float stackTranslationPx) {
        return handleShown && (!keyboardUp || stackTranslationPx > 0.5f);
    }

    /**
     * Who draws the strip while the keyboard moves: the peek card owns it only while the keyboard's
     * glass top is at or below the card's rest ({@code peekRideTyPx} 0, a half pixel of slack),
     * where the card is all the strip there is; once the keyboard has risen past it, the keyboard's
     * own glass and the handle in it own the strip and the card is out. At the switch the card
     * stands where the keyboard's band does, so the hand-off moves nothing.
     */
    public static boolean peekOwnsStrip(boolean handleShown, boolean peekRides, float peekRideTyPx) {
        return handleShown && peekRides && peekRideTyPx > -0.5f;
    }

    /**
     * How much of the keyboard's glass top is not drawn, in px, while the peek card owns the strip
     * ({@code peekOwns}): the part standing above the card's foot ({@code peekBottomPx} above the
     * screen's bottom) with the keyboard's glass top {@code keyboardTopAbovePx} above it, at most
     * the band. The card is the keyboard's top border: while the keyboard's own top passes through
     * the card's band, only the card draws there and the keyboard's glass meets the card's foot,
     * so no row of the screen carries the glass twice and none between them carries none. At the
     * hand-off the cut is the whole band, which the keyboard then draws where the card stood.
     * 0 where the card does not own the strip or the keyboard's top is below the card's foot.
     */
    public static int glassCutPx(boolean peekOwns, float keyboardTopAbovePx, int peekBottomPx, int bandPx) {
        if (!peekOwns) return 0;
        float over = keyboardTopAbovePx - Math.max(0, peekBottomPx);
        if (over <= 0f) return 0;
        return Math.round(Math.min(over, Math.max(0, bandPx)));
    }

    /**
     * The peek card's height, laid out from the screen's bottom edge: it runs down under Android's
     * navigation (the gesture pill or the button bar) so it reads as a card peeking from the edge,
     * not a pill floating over it. Its top is {@link #peekTopPx} (the bar's floor, unchanged); the
     * part under {@link #peekBottomPx} is its foot, which only wears the glass: the handle and the
     * touch stay in the band above it.
     */
    public static int peekCardHeightPx(int keptBottomPx, int gestureBottomPx, int bandPx) {
        return peekTopPx(keptBottomPx, gestureBottomPx, bandPx);
    }

    /**
     * The peek card's top-corner radius, px: {@code radiusPx} fitted to its band as it was before
     * the card ran on under the navigation, so the foot below never rounds the top any further.
     */
    public static float peekTopRadiusPx(float radiusPx, int cardHeightPx, float bandPx) {
        return Math.max(0f, Math.min(radiusPx, Math.min(cardHeightPx, bandPx) / 2f));
    }

    /**
     * How much of the card's foot draws on this frame, px up from the screen's bottom: the rows
     * under the keyboard's drawn bottom ({@code keyboardBottomAbovePx}), where the keyboard draws
     * no glass of its own. With no keyboard drawn ({@code keyboardTopAbovePx} not above its bottom,
     * or negative for none) the whole foot ({@code peekBottomPx}). A keyboard that wears the band
     * under the pill as its own foot reveals it from the inset line down as it rises:
     * the card's foot yields to it row by row and
     * is gone once the keyboard reaches the edge, so no row carries the glass twice and none under
     * the pill is left bare. A keyboard that never reaches the edge (a capsule) leaves the foot
     * whole until it stands up at rest. 0 while the card does not ride ({@code rides}).
     */
    public static int peekFootDrawnPx(boolean rides, float keyboardTopAbovePx,
                                      float keyboardBottomAbovePx, int peekBottomPx) {
        if (!rides) return 0;
        int foot = Math.max(0, peekBottomPx);
        if (!keyboardDrawn(keyboardTopAbovePx, keyboardBottomAbovePx)) return foot;
        return Math.round(Math.max(0f, Math.min(foot, keyboardBottomAbovePx)));
    }

    /**
     * Where the card's band starts drawing on this frame, px up from the screen's bottom: the card
     * draws its rows from here to its top ({@link #peekTopPx}). While the card owns the strip
     * ({@code peekOwns}) that is the keyboard's drawn top, held to the card's foot line
     * ({@code peekBottomPx}) and not below its drawn foot ({@code footDrawnPx}): between the foot
     * and the band the keyboard draws its own glass, cut at the foot line ({@link #glassCutPx}).
     * With no keyboard drawn the band meets the foot, so the card is whole. Where the card does not
     * own the strip its band draws nothing ({@code peekTopPx}): the keyboard's grip has it.
     */
    public static int peekBandFromPx(boolean peekOwns, float keyboardTopAbovePx,
                                     float keyboardBottomAbovePx, int footDrawnPx,
                                     int peekBottomPx, int peekTopPx) {
        if (!peekOwns) return Math.max(0, peekTopPx);
        int foot = Math.max(0, footDrawnPx);
        if (!keyboardDrawn(keyboardTopAbovePx, keyboardBottomAbovePx)) return foot;
        int line = Math.max(0, peekBottomPx);
        return Math.round(Math.max(foot, Math.min(line, keyboardTopAbovePx)));
    }

    /**
     * The keyboard's top on a frame where its rounded top corners show under the card's band, px up
     * from the screen's bottom, else 0: the card fills what they leave open ({@code KeyboardPeekView}),
     * which nothing drew, two dark notches under the band as the keyboard went. Its corners are
     * {@code radiusPx} round; standing further than that over the card's foot line ({@code
     * peekBottomPx}) they are above the cut ({@link #glassCutPx}).
     */
    public static int peekCornersTopPx(boolean peekOwns, float keyboardTopAbovePx,
                                       float keyboardBottomAbovePx, float radiusPx, int peekBottomPx) {
        if (!peekOwns || radiusPx <= 0f || !keyboardDrawn(keyboardTopAbovePx, keyboardBottomAbovePx)) return 0;
        return keyboardTopAbovePx - radiusPx >= Math.max(0, peekBottomPx) ? 0 : Math.round(keyboardTopAbovePx);
    }

    /** Whether the keyboard draws any glass above the screen's bottom on this frame. */
    private static boolean keyboardDrawn(float topAbovePx, float bottomAbovePx) {
        return topAbovePx > 0f && topAbovePx > Math.max(0f, bottomAbovePx);
    }

    /**
     * Whether the launcher keyboard can stand for a handle: enabled, and neither a hardware nor
     * the phone's keyboard in its place, docked or floating alike (a floating keyboard wears its
     * own handle in its card; the peek card stands for it put away). A keyboard turned off still does: its peek card stays
     * so that showing it (tap or pull up) turns the keyboard back on ({@code onSwiped(UP)}).
     */
    public static boolean applies(boolean present, boolean enabled, boolean yieldsToHardware,
                                  boolean imeVisible) {
        return present && enabled && !yieldsToHardware && !imeVisible;
    }
}
