package com.termux.app.controlbar;

import android.graphics.drawable.Drawable;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

/**
 * The keyboard's grab handle and its peek card (spec "The tiling wall", The keyboard; ADR 0048
 * §6), pure. On a Workspace the launcher keyboard wears a short glass bar at the top centre of its
 * own glass, in a thin band above its keys; with the keyboard down the same band peeks from the
 * screen's bottom as a card, above Android's home gesture. A tap on the handle hides the keyboard,
 * a tap on the card shows it; a drag on either moves the keyboard with the finger (#490).
 *
 * <p>A hide by the person (a tap, or a swipe down) is the person putting the keyboard away on
 * purpose: it is then <b>kept down</b>, and taps on a terminal no longer raise it, across every
 * window, bay and Workspace, until a show from the handle or the card, or the launcher restarts
 * (the state is held in memory only). The keyboard going down for any other reason (the drawer
 * scrolling, Home coming to the front) never starts it: only {@link #swiped} does.
 */
public final class KeyboardHandle {

    /** What a released touch on the handle asks for. */
    public enum Swipe { UP, DOWN, NONE }

    /** Who hears the handle: its taps and swipes, and a drag the keyboard follows (#490). */
    public interface Listener {
        /** A released swipe or tap: up shows the launcher's keyboard, down puts it away and keeps it down. */
        void onSwiped(@NonNull Swipe swipe);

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

    /** The handle's bar, as the window pill's at rest, in dp. */
    public static final float BAR_WIDTH_DP = 44f;
    public static final float BAR_HEIGHT_DP = 5f;
    /** How wide a touch around the bar belongs to the handle, in dp. */
    public static final float TOUCH_WIDTH_DP = 120f;
    /**
     * The band at the keyboard's top that holds the handle, in dp: the room above the keys, and
     * the peek card's height, so the card is the keyboard's top border to the pixel.
     */
    public static final float BAND_DP = 16f;

    private boolean mKeptDown;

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

    /**
     * The peek card's foot above the screen's bottom: on Android's navigation
     * ({@code keptBottomPx}) and never inside its home gesture ({@code gestureBottomPx}).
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
     * stands where the keyboard's band does, so the hand-off moves nothing. Exactly one of this and
     * {@link #gripOwnsStrip} holds where a handle stands.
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

    /** The keyboard's glass and its handle own the strip: the handle stands and the card does not own it. */
    public static boolean gripOwnsStrip(boolean handleShown, boolean peekRides, float peekRideTyPx) {
        return handleShown && !peekOwnsStrip(handleShown, peekRides, peekRideTyPx);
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

    /** The person swiped or tapped the handle: down keeps the keyboard down, up frees it. */
    public void swiped(@NonNull Swipe swipe) {
        if (swipe == Swipe.DOWN) mKeptDown = true;
        else if (swipe == Swipe.UP) mKeptDown = false;
    }

    public boolean keptDown() {
        return mKeptDown;
    }

    /** Whether a tap on a terminal raises the keyboard. */
    public boolean tapRaises() {
        return !mKeptDown;
    }
}
