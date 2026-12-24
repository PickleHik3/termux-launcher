package com.termux.app;

import android.graphics.Rect;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.R;
import com.termux.app.place.BottomInsets;
import com.termux.app.place.HomeKeyboardCover;
import com.termux.app.place.KeyboardRide;
import com.termux.app.place.KeyboardScene;
import com.termux.app.place.PlaceKeyboard;
import com.termux.app.terminal.inappkeyboard.KeyboardContainerLayout;
import com.termux.app.window.FrameGuards;
import com.termux.app.window.FramePipeline;
import com.termux.app.window.FrameStep;

/**
 * The one writer of where the in-app keyboard is drawn: its container's translation and clip, the
 * keyboard's own clip, its ride with a page across a crossing, and with them the cut of the flat
 * body surface and the slide of Home's letters on a side edge. The shares of the travel, the system
 * keyboard's lift, the crossing's ends and the pages' rests are handed in; a frame composes them
 * once ({@link KeyboardScene}) and writes what changed.
 */
public final class KeyboardRenderer {

    /** What the activity tells the renderer about the views and the keyboard. */
    public interface Views {
        @Nullable View view(int id);

        /** The height the keyboard measures at now, its foot included; 0 for none. */
        int keyboardDesiredHeightPx();

        /** Of that height, the foot below the keys ({@link BottomInsets#keyboardFootPx}). */
        default int keyboardFootPx() {
            return 0;
        }

        /** The keys' height the keyboard is laid out at while it is down; 0 while it is up or gone. */
        default int keyboardDownLaidOutPx() {
            return 0;
        }

        /** Whether the page in front is Home's. */
        default boolean frontIsHome() {
            return false;
        }

        /** Whether a surface over the pages (the drawer, an editor) moves the container itself. */
        default boolean othersOwnContainer() {
            return false;
        }

        /** The frame is written; the container is drawn {@code translationPx} below its layout. */
        default void drawn(float translationPx) {
        }
    }

    private static final int[] VIEW_IDS = {R.id.docked_keyboard_host, R.id.inapp_keyboard_container,
        R.id.terminal_background};
    private static final String[] VIEW_NAMES = {"docked_keyboard_host", "inapp_keyboard_container",
        "terminal_background"};

    @NonNull private final Views mViews;
    @Nullable private FramePipeline mFrames;
    @Nullable private FrameGuards.Writer mGuard;
    private int mGuardSlots;
    private boolean mLandingPending;

    private final KeyboardScene.Motion mMotion = new KeyboardScene.Motion();
    private final KeyboardScene.Motion mEffective = new KeyboardScene.Motion();
    private final KeyboardScene.Geometry mGeometry = new KeyboardScene.Geometry();
    private final KeyboardScene.Ends mEnds = new KeyboardScene.Ends();
    private final KeyboardScene.Frame mFrame = new KeyboardScene.Frame();

    /** A crossing's ends; at rest the page in front is both. */
    private boolean mCrosses;
    private boolean mFromHome;
    private boolean mToHome;
    private float mProgress;
    private int mLeavesDirection = KeyboardRide.LEAVES_UNKNOWN;

    /** Whether Home's rest and the other side's have their keyboard up, as the last pass read them. */
    private boolean mHomeUp;
    private boolean mWindowUp;
    /** What an end's own page says of its keyboard where that is not its side's rest. */
    private int mHomeLeavingPage = PlaceKeyboard.PAGE_REST;
    private int mHomeArrivingPage = PlaceKeyboard.PAGE_REST;
    private int mWindowPage = PlaceKeyboard.PAGE_REST;
    /** The Home page landed on, until its keyboard's show or hide is laid out ({@link #landHomePage}). */
    private int mRestPage = PlaceKeyboard.PAGE_REST;

    private int mHomeRoomPx;
    private int mWindowRoomPx;
    private boolean mHomeCovered;
    private int mSystemImeTakePx;

    // What was last written to each view (KeyboardScene.V_*), and to which view object.
    private final View[] mWrittenView = new View[KeyboardScene.V_COUNT];
    private final boolean[] mWrittenClipped = new boolean[KeyboardScene.V_COUNT];
    private final boolean[] mClipKnown = new boolean[KeyboardScene.V_COUNT];
    private final Rect[] mWrittenClip = new Rect[KeyboardScene.V_COUNT];
    private final Rect mTmpClip = new Rect();
    private final Rect mTmpGuard = new Rect();
    private boolean mApplied;
    private boolean mOthersWrote;

    /** How many view properties the renderer has written; the tests read it. */
    int mWriteCount;

    public KeyboardRenderer(@NonNull Views views) {
        mViews = views;
        for (int v = 0; v < KeyboardScene.V_COUNT; v++) mWrittenClip[v] = new Rect();
    }

    /** Runs the writes on the window's frame, and names the properties only this class may write. */
    public void attach(@NonNull FramePipeline frames) {
        if (mFrames == frames) return;
        mFrames = frames;
        frames.bind(FrameStep.STACK, this::apply);
        FrameGuards.Writer guard = frames.guards().writer("keyboard");
        guard.own("docked_keyboard_host.translationY", () -> {
            View view = mViews.view(R.id.docked_keyboard_host);
            return view == null ? 0f : view.getTranslationY();
        });
        for (int v = 0; v < KeyboardScene.V_COUNT; v++) {
            final int id = VIEW_IDS[v];
            guard.own(VIEW_NAMES[v] + ".clipBottom", () -> {
                View view = mViews.view(id);
                return view == null || !view.getClipBounds(mTmpGuard) ? -1f : mTmpGuard.bottom;
            });
        }
        mGuardSlots = 1 + KeyboardScene.V_COUNT;
        mGuard = guard;
    }

    private void requestApply() {
        FramePipeline frames = mFrames;
        if (frames != null) frames.requestFrame(FrameStep.STACK);
        else apply();
    }

    // ---- What is handed in -------------------------------------------------------------------

    /** The keyboard drawn {@code travelPx} below its layout, and the system keyboard's lift. */
    public void setTravel(float travelPx, float imeLiftPx) {
        // A share that has not moved still asks for the frame: a layout pass that moved the
        // container's bottom re-cuts the clips for it.
        mMotion.travelPx = travelPx;
        mMotion.imeLiftPx = imeLiftPx;
        requestApply();
    }

    /** The travel last handed in. */
    public float travelPx() {
        return mMotion.travelPx;
    }

    /**
     * A crossing's frame at {@code progress} from one side to the other, the leaving page sliding
     * out by {@code leavesDirection} ({@link KeyboardRide#LEAVES_LEFT} and its kin).
     */
    public void setEnds(boolean fromHome, boolean toHome, float progress, int leavesDirection) {
        if (mCrosses && mFromHome == fromHome && mToHome == toHome && mProgress == progress
            && mLeavesDirection == leavesDirection && mApplied) return;
        mCrosses = true;
        mFromHome = fromHome;
        mToHome = toHome;
        mProgress = progress;
        mLeavesDirection = leavesDirection;
        requestApply();
    }

    /** The crossing is over: the page in front is drawn at its rest. */
    public void clearEnds() {
        restPageKeyboards();
        if (!mCrosses) return;
        mCrosses = false;
        mLeavesDirection = KeyboardRide.LEAVES_UNKNOWN;
        requestApply();
    }

    /** The wall landed: this frame draws the page in front at its rest, and must change nothing. */
    public void onLanding() {
        mCrosses = false;
        restPageKeyboards();
        mLandingPending = true;
        requestApply();
    }

    /** Whether each side's rest has its keyboard up, from the geometry pass. */
    public void setRestKeyboards(boolean homeUp, boolean windowUp) {
        if (mHomeUp == homeUp && mWindowUp == windowUp) return;
        mHomeUp = homeUp;
        mWindowUp = windowUp;
        requestApply();
    }

    /**
     * Two Home pages keep a keyboard each, so a crossing between them carries the leaving page's on
     * one end and the arriving page's on the other ({@link PlaceKeyboard#pageKeyboard}).
     */
    public void setHomePageKeyboards(int leaving, int arriving) {
        if (mHomeLeavingPage == leaving && mHomeArrivingPage == arriving) return;
        mHomeLeavingPage = leaving;
        mHomeArrivingPage = arriving;
        requestApply();
    }

    /** The far end of a crossing from Home carries the arriving page's own keyboard. */
    public void setWindowEndKeyboard(boolean fromHome, boolean toHome,
                                     boolean arrivingRestKeyboardUp) {
        mWindowPage = PlaceKeyboard.windowEndKeyboard(fromHome, toHome, mWindowUp,
            arrivingRestKeyboardUp);
        requestApply();
    }

    private void restPageKeyboards() {
        mHomeLeavingPage = PlaceKeyboard.PAGE_REST;
        mHomeArrivingPage = PlaceKeyboard.PAGE_REST;
        mWindowPage = PlaceKeyboard.PAGE_REST;
    }

    /** How long a landed Home page draws its own keyboard before the laid-out one is trusted again. */
    private static final long PAGE_KEYBOARD_BACKSTOP_MS = 160L;
    private final Runnable mPageKeyboardBackstop = () -> {
        if (mRestPage == PlaceKeyboard.PAGE_REST) return;
        mRestPage = PlaceKeyboard.PAGE_REST;
        requestApply();
    };

    /**
     * A crossing between two Home pages landed on one whose keyboard is {@code pageKeyboard}: that is
     * drawn from here until its show or hide is laid out, so the landing moves nothing.
     */
    public void landHomePage(int pageKeyboard) {
        mCrosses = false;
        mLeavesDirection = KeyboardRide.LEAVES_UNKNOWN;
        restPageKeyboards();
        mRestPage = pageKeyboard;
        View container = mViews.view(R.id.docked_keyboard_host);
        if (container != null) {
            container.removeCallbacks(mPageKeyboardBackstop);
            if (pageKeyboard != PlaceKeyboard.PAGE_REST)
                container.postDelayed(mPageKeyboardBackstop, PAGE_KEYBOARD_BACKSTOP_MS);
        }
        requestApply();
    }

    /** How far above the window's bottom Home's page and the other side's leave off. */
    public void setRooms(int homePx, int windowPx) {
        if (mApplied && mHomeRoomPx == homePx && mWindowRoomPx == windowPx) return;
        mHomeRoomPx = homePx;
        mWindowRoomPx = windowPx;
        requestApply();
    }

    /**
     * Whether the keyboard comes up over Home instead of lifting it, and the part of the system
     * keyboard the window's own resize takes: covered, Home's container stays down under it.
     */
    public void setHomeCover(boolean covered, int systemImeTakePx) {
        int take = Math.max(0, systemImeTakePx);
        if (mHomeCovered == covered && mSystemImeTakePx == take) return;
        mHomeCovered = covered;
        mSystemImeTakePx = take;
        requestApply();
    }

    /** Whether another surface holds the container now. */
    public boolean held() {
        return mViews.othersOwnContainer();
    }

    /** A frame at rest, unless another surface holds the container. */
    public void applyAtRest() {
        if (!held()) requestApply();
    }

    /** The surface that held the container let go: the next frame writes every property again. */
    public void othersLetGo() {
        mOthersWrote = true;
        applyAtRest();
    }

    // ---- The frame ---------------------------------------------------------------------------

    /** Writes the frame for everything handed in so far. */
    public void apply() {
        View container = mViews.view(R.id.docked_keyboard_host);
        if (container == null) return;
        // Held, another surface writes these views too; the first frame after it lets go writes
        // every one whole rather than trusting what this writer last wrote.
        if (held()) {
            mOthersWrote = true;
        } else if (mOthersWrote) {
            mOthersWrote = false;
            java.util.Arrays.fill(mWrittenView, null);
        }
        mApplied = true;
        FrameGuards.Writer guard = mGuard;
        boolean landing = mLandingPending;
        mLandingPending = false;
        if (guard != null) guard.check();

        View keyboard = mViews.view(R.id.inapp_keyboard_container);
        View body = mViews.view(R.id.terminal_background);
        if (body != null) watchBody(body);
        readGeometry(container, keyboard, body);
        readEnds();
        readMotion();
        KeyboardScene.at(mEnds, mEffective, mGeometry, mFrame);
        cutLaidOutDown();

        // Home stands under the system keyboard while that covers it.
        float imeStand = KeyboardScene.homeShare(mEnds) * HomeKeyboardCover.imeStandPx(!mHomeCovered,
            mSystemImeTakePx, 0, mEffective.imeLiftPx);
        boolean moved = writeTranslationY(container, mFrame.containerTyPx + imeStand);
        moved |= writeClip(KeyboardScene.V_CONTAINER, container);
        // The keyboard's glass samples the wallpaper through this translation, and a transform alone
        // redraws nothing.
        if (moved) invalidateIfDressed(R.id.inapp_keyboard_view_host);
        writeKeyboard(keyboard);
        if (body != null) writeClip(KeyboardScene.V_BODY, body);
        writeLetters(container.getWidth());

        // Last, once this frame is written: what stands on the keyboard (the Dock) reads where it is
        // drawn, not where the last frame left it.
        mViews.drawn(container.getTranslationY());
        if (guard != null) {
            // On a landing frame every change is counted: the scene at progress 1 is the rest.
            FrameGuards guards = mFrames.guards();
            if (landing) guards.setLanding(true);
            for (int slot = 0; slot < mGuardSlots; slot++) guard.wrote(slot);
            if (landing) guards.setLanding(false);
        }
    }

    /** The crossing's two ends, or the page in front as both. */
    private void readEnds() {
        KeyboardScene.Ends e = mEnds;
        boolean front = mViews.frontIsHome();
        e.fromHome = mCrosses ? mFromHome : front;
        e.toHome = mCrosses ? mToHome : front;
        e.progress = mCrosses ? mProgress : 0f;
        e.fromUp = up(e.fromHome, mHomeLeavingPage);
        e.toUp = !mCrosses ? e.fromUp
            : up(e.toHome, e.fromHome && e.toHome ? mHomeArrivingPage : mHomeLeavingPage);
        e.fromRoomPx = e.fromHome ? mHomeRoomPx : mWindowRoomPx;
        e.toRoomPx = e.toHome ? mHomeRoomPx : mWindowRoomPx;
    }

    /** Whether an end has its keyboard up: its own page's word where it has one, else its side's. */
    private boolean up(boolean home, int homePage) {
        int page = home ? homePage : mWindowPage;
        if (page != PlaceKeyboard.PAGE_REST) return page == PlaceKeyboard.PAGE_UP;
        return home ? mHomeUp : mWindowUp;
    }

    /**
     * The travel for this frame. A crossing's carries the laid-out keyboard at the seam's reveal
     * already; at rest a down keyboard's own share tops it up, so what the last crossing frame still
     * holds of it is not counted twice.
     */
    private void readMotion() {
        mEffective.travelPx = mMotion.travelPx;
        mEffective.imeLiftPx = mMotion.imeLiftPx;
        mEffective.leavesDirection = mCrosses ? mLeavesDirection : KeyboardRide.LEAVES_UNKNOWN;
        int keysPx = mGeometry.dockedKeysPx();
        int downPx = mViews.keyboardDownLaidOutPx();
        int restPage = !mCrosses && mViews.frontIsHome() ? mRestPage : PlaceKeyboard.PAGE_REST;
        if (restPage != PlaceKeyboard.PAGE_REST
            && KeyboardScene.pageKeyboardLaidOut(restPage, downPx, keysPx)) {
            mRestPage = PlaceKeyboard.PAGE_REST;
            restPage = PlaceKeyboard.PAGE_REST;
        }
        if (mCrosses) return;
        mEffective.travelPx = Math.max(mEffective.travelPx,
            KeyboardScene.restKeyboardDownPx(restPage, downPx, keysPx));
    }

    /**
     * At rest with the keyboard laid out down, none of it shows. The scene cuts it whole only where
     * its share reaches the keys' height read from the measure, and the pass that laid it out down
     * counted its keys from its own measure and foot; a few pixels apart, the top row stood in the
     * band under the pill.
     */
    private void cutLaidOutDown() {
        int downPx = mViews.keyboardDownLaidOutPx();
        if (!mCrosses && downPx > 0 && mGeometry.keyboardPresent && mGeometry.keyboardDocked
            && mEffective.travelPx >= downPx && mGeometry.keyboardHeightPx > 0) {
            KeyboardScene.cutKeyboard(mGeometry, mGeometry.keyboardHeightPx, mFrame);
        }
    }

    private void readGeometry(@NonNull View container, @Nullable View keyboard, @Nullable View body) {
        KeyboardScene.Geometry g = mGeometry;
        android.util.DisplayMetrics metrics = container.getResources().getDisplayMetrics();
        g.displayWidthPx = metrics.widthPixels;
        g.displayHeightPx = metrics.heightPixels;
        g.containerWidthPx = container.getWidth();
        // The height it is about to be laid out at: the pass has just written it, and the traversal
        // that applies it runs before this frame draws.
        ViewGroup.LayoutParams params = container.getLayoutParams();
        g.containerHeightPx = params != null && params.height > 0 ? params.height
            : Math.max(0, container.getHeight());
        g.keyboardPresent = keyboard != null && keyboard.getVisibility() != View.GONE;
        g.keyboardDocked = g.keyboardPresent && keyboard.getParent() == container;
        g.keyboardWidthPx = keyboard == null ? 0 : keyboard.getWidth();
        int measured = mViews.keyboardDesiredHeightPx();
        g.keyboardHeightPx = measured > 0 ? measured
            : keyboard == null ? 0 : Math.max(0, keyboard.getHeight());
        g.keyboardFootPx = Math.min(g.keyboardHeightPx, Math.max(0, mViews.keyboardFootPx()));
        readBody(g, body);
    }

    /** The body surface at the size it is about to be laid out at: its parent's less its margins. */
    private void readBody(@NonNull KeyboardScene.Geometry g, @Nullable View body) {
        g.bodyWidthPx = 0;
        g.bodyHeightPx = 0;
        g.bodyLaidOutRoomPx = 0;
        if (body == null || !(body.getParent() instanceof View)
            || !(body.getLayoutParams() instanceof ViewGroup.MarginLayoutParams)) return;
        View parent = (View) body.getParent();
        ViewGroup.MarginLayoutParams margins = (ViewGroup.MarginLayoutParams) body.getLayoutParams();
        g.bodyWidthPx = Math.max(0, parent.getWidth() - parent.getPaddingLeft()
            - parent.getPaddingRight() - margins.leftMargin - margins.rightMargin);
        // The parent's height with the top margin it was laid out with, never one written since: a
        // margin moves at once and the parent's height on the next layout, so the two read together
        // are off for the frame between. The bottom is the room's, written before the layout it asks
        // for.
        int top = parent == mBodyParent && mBodyParentTopMarginPx >= 0
            ? mBodyParentTopMarginPx : margins.topMargin;
        g.bodyHeightPx = Math.max(0, parent.getHeight() - parent.getPaddingTop()
            - parent.getPaddingBottom() - top - margins.bottomMargin);
        g.bodyLaidOutRoomPx = margins.bottomMargin;
    }

    @Nullable private View mWatchedBody;
    /** The body surface laid out at another size: its cut is for the old one. */
    private final View.OnLayoutChangeListener mBodyLayout =
        (v, l, t, r, b, ol, ot, or, ob) -> {
            if (r - l != or - ol || b - t != ob - ot) requestApply();
        };

    @Nullable private View mBodyParent;
    private int mBodyParentTopMarginPx = -1;
    private final View.OnLayoutChangeListener mBodyParentLayout =
        (v, l, t, r, b, ol, ot, or, ob) -> {
            View body = mWatchedBody;
            if (body == null || body.getParent() != v
                || !(body.getLayoutParams() instanceof ViewGroup.MarginLayoutParams)) return;
            int top = ((ViewGroup.MarginLayoutParams) body.getLayoutParams()).topMargin;
            if (top == mBodyParentTopMarginPx && b - t == ob - ot) return;
            mBodyParentTopMarginPx = top;
            requestApply();
        };

    private void watchBody(@NonNull View body) {
        if (mWatchedBody == body) return;
        if (mWatchedBody != null) mWatchedBody.removeOnLayoutChangeListener(mBodyLayout);
        if (mBodyParent != null) mBodyParent.removeOnLayoutChangeListener(mBodyParentLayout);
        mWatchedBody = body;
        body.addOnLayoutChangeListener(mBodyLayout);
        mBodyParent = body.getParent() instanceof View ? (View) body.getParent() : null;
        mBodyParentTopMarginPx = -1;
        if (mBodyParent != null) mBodyParent.addOnLayoutChangeListener(mBodyParentLayout);
    }

    // ---- Writes ------------------------------------------------------------------------------

    /** The keyboard's ride and cut, and which touches it takes. */
    private void writeKeyboard(@Nullable View keyboard) {
        boolean floats = mGeometry.keyboardPresent && !mGeometry.keyboardDocked;
        writeTranslationX(mViews.view(R.id.floating_keyboard_host), floats ? mFrame.keyboardTxPx : 0f);
        if (keyboard == null) return;
        writeTranslationX(keyboard, floats ? 0f : mFrame.keyboardTxPx);
        writeTranslationY(keyboard, floats ? 0f : mFrame.keyboardHoldPx);
        writeClip(KeyboardScene.V_KEYBOARD, keyboard);
        if (!(keyboard instanceof KeyboardContainerLayout)) return;
        // A down keyboard takes no touch: its translation leaves a strip of it on the screen. While it
        // is up its box is its own on every page: no touch of it falls through to what it covers.
        int downPx = mViews.keyboardDownLaidOutPx();
        ((KeyboardContainerLayout) keyboard).setTouchRefused(downPx > 0);
        ((KeyboardContainerLayout) keyboard).setCoversBelow(KeyboardContainerLayout.ownsItsBox(downPx));
    }

    /** Home's letters on a side edge leave over that edge as Home slides away. */
    private void writeLetters(int widthPx) {
        View letters = mViews.view(R.id.place_az_bar_host);
        if (letters == null) return;
        boolean leaves = mCrosses && mFromHome && !mToHome;
        boolean right = letters.getParent() instanceof View
            && ((View) letters.getParent()).getId() == R.id.place_edge_stack_right;
        float walls = leaves ? Math.max(0f, Math.min(1f, mProgress)) : 0f;
        writeTranslationX(letters, (right ? walls : -walls) * widthPx);
    }

    private boolean writeTranslationY(@NonNull View view, float ty) {
        if (view.getTranslationY() == ty) return false;
        view.setTranslationY(ty);
        mWriteCount++;
        return true;
    }

    private void writeTranslationX(@Nullable View view, float tx) {
        if (view == null || view.getTranslationX() == tx) return;
        view.setTranslationX(tx);
        mWriteCount++;
    }

    private boolean writeClip(int v, @NonNull View view) {
        if (mWrittenView[v] != view) {
            mWrittenView[v] = view;
            mClipKnown[v] = false;
        }
        if (!mFrame.clipped[v]) {
            if (mClipKnown[v] && !mWrittenClipped[v]) return false;
            mClipKnown[v] = true;
            mWrittenClipped[v] = false;
            if (view.getClipBounds() == null) return false;
            view.setClipBounds(null);
            mWriteCount++;
            return true;
        }
        mTmpClip.set(mFrame.clipLeft[v], mFrame.clipTop[v], mFrame.clipRight[v], mFrame.clipBottom[v]);
        if (mClipKnown[v] && mWrittenClipped[v] && mWrittenClip[v].equals(mTmpClip)) return false;
        mClipKnown[v] = true;
        mWrittenClipped[v] = true;
        mWrittenClip[v].set(mTmpClip);
        view.setClipBounds(mTmpClip);
        mWriteCount++;
        return true;
    }

    private void invalidateIfDressed(int id) {
        View view = mViews.view(id);
        if (view != null && view.getBackground() != null) view.invalidate();
    }
}
