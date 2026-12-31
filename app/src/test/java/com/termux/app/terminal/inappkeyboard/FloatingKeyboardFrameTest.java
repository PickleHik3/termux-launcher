package com.termux.app.terminal.inappkeyboard;

import android.app.Application;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Rect;
import android.os.Build;
import android.os.SystemClock;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.RelativeLayout;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.place.PlaceLayout.KeyboardForm;
import com.termux.app.place.PlaceLayoutStore;
import com.termux.app.place.PlaceOrientation;
import com.termux.shared.termux.settings.preferences.TermuxAppSharedPreferences;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.ConscryptMode;
import org.robolectric.annotation.Config;

import java.util.Collections;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

/**
 * The floating keyboard as it is hosted: the card collapses with the keyboard inside it, the handle
 * drags it and holds it inside the content, and the controller moves the keyboard's own container
 * between the accessory stack and the frame without rebuilding anything.
 *
 * <p>The bottom-left grip is here too: which touches it claims, that a drag on it resizes the card
 * while a drag on the pill only moves it, and that both are written on release.
 *
 * <p>The container here is a stand-in with a height the test owns, because what is being pinned is
 * the hosting and the placement rather than the keys. Two measure/layout passes are spelled out
 * where a device would take two frames: the frame's width is known before its height is.</p>
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.P, application = Application.class)
@ConscryptMode(ConscryptMode.Mode.OFF)
public class FloatingKeyboardFrameTest {

    private static final int HOST_WIDTH = 1000;
    private static final int HOST_HEIGHT = 1800;
    private static final int KEYBOARD_HEIGHT = 400;

    private Context context;
    private FrameLayout host;
    private RelativeLayout dock;
    private FixedHeightView container;
    private FakeHost fakeHost;
    private FloatingKeyboardController controller;
    private PlaceLayoutStore store;

    @Before
    public void setUp() {
        Application app = RuntimeEnvironment.getApplication();
        context = app;
        SharedPreferences prefs =
            app.getSharedPreferences("floating-keyboard-frame-test", Context.MODE_PRIVATE);
        prefs.edit().clear().commit();
        store = new PlaceLayoutStore(new TermuxAppSharedPreferences(app, prefs, null));

        host = new FrameLayout(context);
        dock = new RelativeLayout(context);
        // The keyboard's container is the dock's second child, so putting it back has an index to
        // put it back at.
        dock.addView(new View(context), new RelativeLayout.LayoutParams(HOST_WIDTH, 20));
        container = new FixedHeightView(context, KEYBOARD_HEIGHT);
        RelativeLayout.LayoutParams dockParams = new RelativeLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        dockParams.addRule(RelativeLayout.ALIGN_PARENT_BOTTOM);
        dock.addView(container, dockParams);

        fakeHost = new FakeHost();
        controller = new FloatingKeyboardController(fakeHost);
        layoutHost();
    }

    // ------------------------------------------------------------------- the card

    /** On a card in a screen effect's colours the resize mark is in their ink; without one, the theme's again. */
    @Test
    public void theResizeMarkIsInTheInkOfTheColoursTheCardWears() {
        FloatingKeyboardFrame frame = newHostedFrame();
        int theme = frame.gripColor();
        com.termux.app.chrome.RetroCase stone = com.termux.app.chrome.RetroCase.of(
            com.termux.app.terminal.PaneRetroStyle.CRT, com.termux.app.chrome.RetroCase.Finish.STONE, 0);
        frame.setScreenColours(ScreenColours.of(stone, 100));
        assertEquals(stone.ink, frame.gripColor());
        frame.setScreenColours(null);
        assertEquals(theme, frame.gripColor());
    }

    /** The handle stands in the card's top rim: the card is the keys and a 3dp rim, no row more. */
    @Test
    public void theHandleIsPartOfTheTopRimAndAddsNoHeight() {
        // Robolectric's default qualifiers are mdpi, so a dp is a pixel here.
        FloatingKeyboardFrame frame = newHostedFrame();
        assertEquals(3 + KEYBOARD_HEIGHT, frame.getMeasuredHeight());
        assertEquals("the keys start under the rim", 3, frame.contentHost().getChildAt(0).getTop()
            + frame.contentHost().getTop());
        assertEquals("the handle's band lies over the rim's top", 0, frame.grabHandle().getTop());
        assertEquals(8, frame.grabHandle().getMeasuredHeight());
    }

    /**
     * Through the card, as a finger reaches it: a press on the line in the band over the keys is
     * the handle's and the keys never see it; a press in the band away from the line and the
     * corners goes on to the keys, and never closes the keyboard.
     */
    @Test
    public void theHandleHearsTheBandBeforeTheKeysAndPassesTheRestOn() {
        FloatingKeyboardFrame frame = new FloatingKeyboardFrame(context);
        frame.setHandleArt(new com.termux.app.controlbar.KeyboardHandleDrawable(context),
            com.termux.app.controlbar.KeyboardHandle.TOUCH_WIDTH_DP,
            com.termux.app.controlbar.KeyboardHandle.BAR_WIDTH_DP);
        frame.setWidthScaleSource(() -> 1f);
        int[] keyDowns = new int[1];
        View keys = new FixedHeightView(context, KEYBOARD_HEIGHT);
        keys.setClickable(true);
        keys.setOnTouchListener((v, e) -> {
            if (e.getActionMasked() == MotionEvent.ACTION_DOWN) keyDowns[0]++;
            return false;
        });
        frame.contentHost().addView(keys, new FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        measure(frame, 600);
        frame.layout(0, 0, frame.getMeasuredWidth(), frame.getMeasuredHeight());
        handleTaps = 0;
        handlePopups = 0;
        frame.setHandleListener(new FloatingKeyboardFrame.HandleListener() {
            @Override public void onHandleTap() { handleTaps++; }
            @Override public void onHandleLongPress(@NonNull View owner) { handlePopups++; }
        });

        // y 4 is inside the 3dp rim's band and over the keys' top.
        dispatchToFrame(frame, MotionEvent.ACTION_DOWN, 300f, 4f);
        dispatchToFrame(frame, MotionEvent.ACTION_UP, 300f, 4f);
        assertEquals("the line's tap", 1, handleTaps);
        assertEquals("the keys never saw it", 0, keyDowns[0]);

        dispatchToFrame(frame, MotionEvent.ACTION_DOWN, 150f, 4f);
        dispatchToFrame(frame, MotionEvent.ACTION_UP, 150f, 4f);
        assertEquals("beside the line is no tap", 1, handleTaps);
        assertEquals(0, handlePopups);
        assertEquals("the keys got it", 1, keyDowns[0]);
    }

    /** A tap on the handle puts the keyboard away; the card stays where it is. */
    @Test
    public void aTapOnTheHandleIsATapAndMovesNothing() {
        FloatingKeyboardFrame frame = hostedFrameWithHandleListener();
        dispatch(frame, MotionEvent.ACTION_DOWN, 300f, 6f);
        assertTrue("it glows while held", ((com.termux.app.controlbar.KeyboardHandleDrawable) frame.handleDrawable()).pressed());
        dispatch(frame, MotionEvent.ACTION_UP, 300f, 6f);
        assertFalse(((com.termux.app.controlbar.KeyboardHandleDrawable) frame.handleDrawable()).pressed());
        assertEquals(1, handleTaps);
        assertEquals(0, handlePopups);
        assertEquals(100, frame.positionXPx());
        assertEquals(100, frame.positionYPx());
    }

    /** A drag moves the card and is no tap. */
    @Test
    public void aDragOnTheHandleMovesTheCardAndIsNoTap() {
        FloatingKeyboardFrame frame = hostedFrameWithHandleListener();
        dispatch(frame, MotionEvent.ACTION_DOWN, 300f, 6f);
        dispatch(frame, MotionEvent.ACTION_MOVE, 340f, 6f);
        dispatch(frame, MotionEvent.ACTION_UP, 340f, 6f);
        assertEquals(0, handleTaps);
        assertEquals(140, frame.positionXPx());
    }

    /** Held still, it opens the popup once; the release is neither a tap nor a move. */
    @Test
    public void aLongPressOnTheHandleOpensThePopupNotATap() {
        FloatingKeyboardFrame frame = hostedFrameWithHandleListener();
        dispatch(frame, MotionEvent.ACTION_DOWN, 300f, 6f);
        org.robolectric.shadows.ShadowLooper.idleMainLooper(
            android.view.ViewConfiguration.getLongPressTimeout() + 50L,
            java.util.concurrent.TimeUnit.MILLISECONDS);
        assertEquals(1, handlePopups);
        dispatch(frame, MotionEvent.ACTION_MOVE, 360f, 6f);
        dispatch(frame, MotionEvent.ACTION_UP, 360f, 6f);
        assertEquals(0, handleTaps);
        assertEquals("the card did not move", 100, frame.positionXPx());
    }

    /** Beside the drawn bar but inside the handle row's touch width a press only drags. */
    @Test
    public void aPressBesideTheBarInTheRowDragsAndNeverTapsOrOpensThePopup() {
        FloatingKeyboardFrame frame = hostedFrameWithHandleListener();
        dispatch(frame, MotionEvent.ACTION_DOWN, 350f, 6f);
        org.robolectric.shadows.ShadowLooper.idleMainLooper(
            android.view.ViewConfiguration.getLongPressTimeout() + 50L,
            java.util.concurrent.TimeUnit.MILLISECONDS);
        assertEquals(0, handlePopups);
        dispatch(frame, MotionEvent.ACTION_UP, 350f, 6f);
        assertEquals(0, handleTaps);
        assertTrue(FloatingKeyboardFrame.isOnBar(300f, 600, 44f, 8f));
        assertTrue(FloatingKeyboardFrame.isOnBar(330f, 600, 44f, 8f));
        assertFalse(FloatingKeyboardFrame.isOnBar(331f, 600, 44f, 8f));
    }

    /** An accessibility activation of the handle is its tap. */
    @Test
    public void anAccessibilityActivationOfTheHandleIsATap() {
        FloatingKeyboardFrame frame = hostedFrameWithHandleListener();
        assertTrue(frame.grabHandle().performAccessibilityAction(
            android.view.accessibility.AccessibilityNodeInfo.ACTION_CLICK, null));
        assertEquals(1, handleTaps);
    }

    /** A frame taken off its window while the finger is down raises no popup. */
    @Test
    public void aPressThatOutlivesItsWindowOpensNoPopup() {
        android.app.Activity activity =
            org.robolectric.Robolectric.buildActivity(android.app.Activity.class).setup().get();
        FrameLayout root = new FrameLayout(activity);
        activity.setContentView(root);
        FloatingKeyboardFrame frame = hostedFrameWithHandleListener();
        root.addView(frame);
        dispatch(frame, MotionEvent.ACTION_DOWN, 300f, 6f);
        root.removeView(frame);
        org.robolectric.shadows.ShadowLooper.idleMainLooper(
            android.view.ViewConfiguration.getLongPressTimeout() + 50L,
            java.util.concurrent.TimeUnit.MILLISECONDS);
        assertEquals(0, handlePopups);
    }

    private int handleTaps;
    private int handlePopups;

    @NonNull
    private FloatingKeyboardFrame hostedFrameWithHandleListener() {
        FloatingKeyboardFrame frame = newHostedFrame();
        frame.setTravelPx(400, 1000);
        frame.setPositionPx(100, 100);
        handleTaps = 0;
        handlePopups = 0;
        frame.setHandleListener(new FloatingKeyboardFrame.HandleListener() {
            @Override public void onHandleTap() { handleTaps++; }
            @Override public void onHandleLongPress(@NonNull View owner) { handlePopups++; }
        });
        return frame;
    }

    /** A frame with a keyboard inside it, measured and laid out once. */
    @NonNull
    private FloatingKeyboardFrame newHostedFrame() {
        FloatingKeyboardFrame frame = new FloatingKeyboardFrame(context);
        frame.setHandleArt(new com.termux.app.controlbar.KeyboardHandleDrawable(context),
            com.termux.app.controlbar.KeyboardHandle.TOUCH_WIDTH_DP,
            com.termux.app.controlbar.KeyboardHandle.BAR_WIDTH_DP);
        frame.setWidthScaleSource(() -> 1f);
        frame.contentHost().addView(new FixedHeightView(context, KEYBOARD_HEIGHT),
            new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        measure(frame, 600);
        frame.layout(0, 0, frame.getMeasuredWidth(), frame.getMeasuredHeight());
        return frame;
    }

    @Test
    public void theCardCollapsesWhileTheKeyboardInsideItIsGone() {
        FloatingKeyboardFrame frame = new FloatingKeyboardFrame(context);
        frame.setWidthScaleSource(() -> 1f);
        // Nothing hosted yet: a handle on its own is not a keyboard.
        measure(frame, 600);
        assertEquals(0, frame.getMeasuredHeight());

        FixedHeightView hosted = new FixedHeightView(context, KEYBOARD_HEIGHT);
        frame.contentHost().addView(hosted, new FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        measure(frame, 600);
        int rim = 3;
        assertTrue("the handle has to have a height to be grabbed",
            frame.grabHandle().getMeasuredHeight() > 0);
        assertEquals(rim + KEYBOARD_HEIGHT, frame.getMeasuredHeight());
        assertEquals(600, frame.getMeasuredWidth());

        // A closed keyboard takes its card with it rather than leaving a handle floating.
        hosted.setVisibility(View.GONE);
        measure(frame, 600);
        assertEquals(0, frame.getMeasuredHeight());

        // INVISIBLE still lays out: a keyboard that is only hidden keeps the card at its size.
        hosted.setVisibility(View.INVISIBLE);
        measure(frame, 600);
        assertEquals(rim + KEYBOARD_HEIGHT, frame.getMeasuredHeight());
    }

    @Test
    public void theHandleDragsTheCardAndHoldsItInsideTheContent() {
        FloatingKeyboardFrame frame = new FloatingKeyboardFrame(context);
        // The card takes hold by its corners and its pill, so it has to have a width for them
        // to be anywhere.
        frame.layout(0, 0, 600, 412);
        frame.setTravelPx(400, 1000);
        frame.setPositionPx(200, 1000);
        int[] last = new int[3];
        frame.setOnFrameMovedListener((x, y, committed) -> {
            last[0] = x;
            last[1] = y;
            last[2] = committed ? 1 : 0;
        });

        dispatch(frame, MotionEvent.ACTION_DOWN, 300, 6);
        dispatch(frame, MotionEvent.ACTION_MOVE, 260, -194);
        assertEquals(160f, frame.getTranslationX(), 0f);
        assertEquals(800f, frame.getTranslationY(), 0f);
        assertEquals(160, last[0]);
        assertEquals(800, last[1]);
        assertEquals("a frame in flight is not a place worth remembering", 0, last[2]);

        // Past the edge is held at the edge, in both directions.
        dispatch(frame, MotionEvent.ACTION_MOVE, -200, -894);
        assertEquals(0f, frame.getTranslationX(), 0f);
        assertEquals(100f, frame.getTranslationY(), 0f);
        dispatch(frame, MotionEvent.ACTION_MOVE, 4800, 4109);
        assertEquals(400f, frame.getTranslationX(), 0f);
        assertEquals(1000f, frame.getTranslationY(), 0f);

        dispatch(frame, MotionEvent.ACTION_UP, 500, 209);
        assertEquals(400, frame.positionXPx());
        assertEquals(1000, frame.positionYPx());
        assertEquals("the finger leaving the handle is what commits the place", 1, last[2]);
    }

    @Test
    public void aSecondFingerOnTheHandleDoesNotTakeTheCard() {
        FloatingKeyboardFrame frame = new FloatingKeyboardFrame(context);
        frame.layout(0, 0, 600, 412);
        frame.setTravelPx(400, 1000);
        frame.setPositionPx(200, 1000);
        int[] commits = new int[1];
        frame.setOnFrameMovedListener((x, y, committed) -> { if (committed) commits[0]++; });

        new com.termux.app.touch.Fingers(frame.grabHandle()).down(0, 300, 6).move(0, 260, -194)
            .down(1, 420, -190).up(0).move(1, 460, -100).up(1);
        assertEquals(160, frame.positionXPx());
        assertEquals(800, frame.positionYPx());
        assertEquals("placed once, where the first finger let go", 1, commits[0]);
    }

    // ---------------------------------------------------------------- the hosting

    @Test
    public void aFloatingTypeMovesTheKeyboardIntoTheCardAndBackAgain() {
        controller.onKeyboardVisibilityRequested(true);
        controller.onKeyboardFormResolved(KeyboardForm.FLOATING);

        FloatingKeyboardFrame frame = controller.frame();
        assertNotNull("floating has to build the card", frame);
        assertTrue(controller.isFloating());
        assertSame("the very same container is re-hosted, not a new one",
            frame.contentHost(), container.getParent());
        assertEquals(View.VISIBLE, host.getVisibility());
        assertEquals("the dock keeps its other rows", 1, dock.getChildCount());
        assertTrue(fakeHost.hostingChanges >= 1);

        controller.onKeyboardFormResolved(KeyboardForm.DOCKED);
        assertEquals(dock, container.getParent());
        assertEquals("back exactly where it came from", 1, dock.indexOfChild(container));
        assertEquals(View.GONE, host.getVisibility());
        assertEquals(0, frame.contentHost().getChildCount());
        assertTrue(container.getLayoutParams() instanceof RelativeLayout.LayoutParams);

        // And a docked keyboard is the stack's again: no reference, so it is measured and reserved
        // against the content root the way it always was.
        assertNull(controller.reference());
    }

    /** The card is reused across Docked, never rebuilt; only the activity's end drops it. */
    @Test
    public void floatingDockedFloatingLeavesNoStaleFrameAndDestroyLetsGo() {
        controller.onKeyboardVisibilityRequested(true);
        controller.onKeyboardFormResolved(KeyboardForm.FLOATING);
        FloatingKeyboardFrame first = controller.frame();
        controller.onKeyboardFormResolved(KeyboardForm.DOCKED);
        controller.onKeyboardFormResolved(KeyboardForm.FLOATING);
        assertSame("one card, reused", first, controller.frame());
        assertEquals(1, fakeHost.framesCreated);
        assertSame(first.contentHost(), container.getParent());
        assertEquals(0, fakeHost.framesDestroyed);

        controller.onDestroy();
        assertEquals(1, fakeHost.framesDestroyed);
        assertNull(controller.frame());
    }

    @Test
    public void aClosedKeyboardTakesItsCardOffTheScreen() {
        controller.onKeyboardVisibilityRequested(true);
        controller.onKeyboardFormResolved(KeyboardForm.FLOATING);
        assertEquals(View.VISIBLE, host.getVisibility());

        controller.onKeyboardVisibilityRequested(false);
        assertEquals(View.GONE, host.getVisibility());
        // Hidden, not un-hosted: re-opening must not have to rebuild anything.
        assertSame(controller.frame().contentHost(), container.getParent());

        controller.onKeyboardVisibilityRequested(true);
        assertEquals(View.VISIBLE, host.getVisibility());
    }

    @Test
    public void anUnmovedKeyboardStartsAlongTheBottomCentred() {
        floatAndLayout();

        FloatingKeyboardFrame frame = controller.frame();
        int widthPx = FloatingKeyboardFrame.frameWidthPx(context, HOST_WIDTH, 0.6f);
        assertEquals(600, widthPx);
        assertEquals(widthPx, frame.frameWidthPx(HOST_WIDTH));
        assertEquals(widthPx, frame.getWidth());
        assertEquals("centred sideways", (HOST_WIDTH - widthPx) / 2, frame.positionXPx());
        assertEquals("against the bottom", HOST_HEIGHT - frame.getHeight(), frame.positionYPx());
        // Nothing was written: an unmoved keyboard has no remembered place.
        assertEquals(PlaceLayoutStore.FLOAT_POSITION_UNSET,
            store.floatingKeyboardX(PlaceOrientation.LANDSCAPE), 0f);
    }

    @Test
    public void aDraggedPlaceIsRememberedForThatOrientationOnly() {
        floatAndLayout();
        FloatingKeyboardFrame frame = controller.frame();
        int travelY = HOST_HEIGHT - frame.getHeight();

        dispatch(frame, MotionEvent.ACTION_DOWN, 300, 6);
        dispatch(frame, MotionEvent.ACTION_UP, 300, 6 - travelY);

        assertEquals(0, frame.positionYPx());
        assertEquals(0f, store.floatingKeyboardY(PlaceOrientation.LANDSCAPE), 1e-6f);
        assertEquals(0.5f, store.floatingKeyboardX(PlaceOrientation.LANDSCAPE), 1e-6f);
        // The other orientation keeps its own memory, which is none.
        assertEquals(PlaceLayoutStore.FLOAT_POSITION_UNSET,
            store.floatingKeyboardY(PlaceOrientation.PORTRAIT), 0f);
        assertTrue("a moved frame needs its backdrop cropped again", fakeHost.frameMoves > 0);
    }

    @Test
    public void aRotationPutsTheFrameTheSameDistanceAlongTheNewRoom() {
        floatAndLayout();
        FloatingKeyboardFrame frame = controller.frame();

        // Parked a quarter of the way across and a quarter of the way down.
        store.setFloatingKeyboardPosition(PlaceOrientation.PORTRAIT,
            0.25f, 0.25f);
        fakeHost.landscape = false;
        fakeHost.widthScale = 0.9f;
        controller.onKeyboardFormResolved(KeyboardForm.FLOATING);
        layoutHost(600, 2000);
        layoutHost(600, 2000);

        int widthPx = FloatingKeyboardFrame.frameWidthPx(context, 600, 0.9f);
        assertEquals(540, widthPx);
        assertEquals("the width follows the orientation's own share", widthPx, frame.getWidth());
        assertEquals(Math.round(0.25f * (600 - widthPx)), frame.positionXPx());
        assertEquals(Math.round(0.25f * (2000 - frame.getHeight())), frame.positionYPx());
        assertEquals(widthPx, controller.reference().widthPx);
        assertEquals(2000, controller.reference().availableHeightPx);
    }

    // -------------------------------------------------------------------- the grip

    /**
     * The whole handle row used to move the card. It moves from its two top corners now, and from
     * the pill drawn between them — what is drawn has to answer — and the gap on either side of
     * that pill moves nothing, so the row above the keys is not one long grab band any more.
     */
    @Test
    public void theCardMovesFromItsTopCornersAndItsPill() {
        floatAndLayout();
        FloatingKeyboardFrame frame = controller.frame();
        int width = frame.getWidth();
        assertEquals(600, width);

        assertTrue("the leading corner", frame.isInMoveZone(0, 0));
        assertTrue("its far side", frame.isInMoveZone(32, 7));
        assertTrue("the trailing corner", frame.isInMoveZone(width, 2));
        assertTrue("its far side", frame.isInMoveZone(width - 32, 7));
        assertTrue("the pill", frame.isInMoveZone(width / 2f, 6));

        assertFalse("the gap between a corner and the pill", frame.isInMoveZone(150, 6));
        assertFalse("and on the other side of it", frame.isInMoveZone(450, 6));
        assertFalse("below the handle's band", frame.isInMoveZone(16, 40));
    }

    /** A touch in that gap is nobody's: the handle lets it go rather than moving the card. */
    @Test
    public void aDragFromTheGapInTheHandleRowMovesNothing() {
        floatAndLayout();
        FloatingKeyboardFrame frame = controller.frame();
        int before = frame.positionXPx();

        dispatch(frame, MotionEvent.ACTION_DOWN, 150, 6);
        dispatch(frame, MotionEvent.ACTION_MOVE, 50, 9);
        dispatch(frame, MotionEvent.ACTION_UP, 50, 9);

        assertEquals(before, frame.positionXPx());
    }

    @Test
    public void theGripIsTheBottomLeftCornerAndNowhereElse() {
        // mdpi, so a dp is a pixel: a 600 x 403 card with a 36dp grip and a 3dp top rim.
        FloatingKeyboardFrame frame = newHostedFrame();
        int height = frame.getHeight();
        assertEquals(403, height);

        assertTrue(frame.isInGripZone(0, height));
        assertTrue(frame.isInGripZone(18, height - 18));
        assertTrue(frame.isInGripZone(36, height - 36));
        // A pixel outside it in either direction is the keyboard's again.
        assertFalse(frame.isInGripZone(37, height - 18));
        assertFalse(frame.isInGripZone(18, height - 37));
        // Not the other three corners, and not the handle's band.
        assertFalse(frame.isInGripZone(frame.getWidth() - 4, height - 4));
        assertFalse(frame.isInGripZone(4, 4));
        assertFalse(frame.isInGripZone(frame.getWidth() - 4, 4));
        assertFalse(frame.isInGripZone(4, height / 2f));
    }

    @Test
    public void theGripGivesWayToTheHandleBandRatherThanGrowingIntoIt() {
        FloatingKeyboardFrame frame = new FloatingKeyboardFrame(context);
        frame.setWidthScaleSource(() -> 1f);
        frame.contentHost().addView(new FixedHeightView(context, 6),
            new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        measure(frame, 600);
        frame.layout(0, 0, frame.getMeasuredWidth(), frame.getMeasuredHeight());
        // 3 of rim and 6 of keyboard: the 36dp zone would swallow the handle's 8dp band, so it
        // stops at it.
        assertEquals(9, frame.getHeight());
        assertTrue(frame.isInGripZone(4, 8.5f));
        assertFalse(frame.isInGripZone(4, 7));
        // And a card with nothing in it has no corner to grip.
        assertFalse(new FloatingKeyboardFrame(context).isInGripZone(0, 0));
    }

    @Test
    public void aDownInTheGripIsTakenFromTheKeysUnderIt() {
        FloatingKeyboardFrame frame = newHostedFrame();
        assertTrue(intercepts(frame, MotionEvent.ACTION_DOWN, 8, 400));
        assertFalse(intercepts(frame, MotionEvent.ACTION_DOWN, 300, 200));
        assertFalse(intercepts(frame, MotionEvent.ACTION_MOVE, 8, 400));
    }

    @Test
    public void aGripDragWidensTheCardTowardTheFingerAndWritesBothScalesOnRelease() {
        floatAndLayout();
        FloatingKeyboardFrame frame = controller.frame();
        assertEquals(600, frame.getWidth());
        assertEquals(200, frame.positionXPx());

        // 100px out to the left: 100px of new width on a 1000px host, so 0.6 becomes 0.7, and the
        // right edge stays at 800 because the left edge came out to 100.
        dispatchToFrame(frame, MotionEvent.ACTION_DOWN, 8, 400);
        dispatchToFrame(frame, MotionEvent.ACTION_MOVE, -92, 400);
        assertTrue("a card being dragged has to be the size it is dragged to",
            frame.isResizing());
        assertEquals(0.7f, fakeHost.previewedWidthScale, 1e-6f);
        assertEquals("nothing is written while the finger is down", 0, fakeHost.resizeCommits);
        assertTrue(fakeHost.resizePreviews > 0);
        assertEquals(100, frame.positionXPx());
        layoutHost();
        assertEquals(700, frame.getWidth());
        assertEquals("the right edge did not move", 800,
            frame.positionXPx() + frame.getWidth());

        dispatchToFrame(frame, MotionEvent.ACTION_UP, -92, 400);
        assertFalse(frame.isResizing());
        assertEquals(1, fakeHost.resizeCommits);
        assertEquals(0.7f, fakeHost.widthScale, 1e-6f);
        assertEquals("a level drag leaves the height alone", 1f, fakeHost.heightScale, 1e-6f);
        // The card kept the width it was dragged to once the store took over from the preview.
        layoutHost();
        assertEquals(700, frame.getWidth());
        assertEquals(100f / 300f, store.floatingKeyboardX(PlaceOrientation.LANDSCAPE), 1e-6f);
    }

    /** The first finger's lift keeps the size it stood at; one still on the keys does not size the card. */
    @Test
    public void aSecondFingerOnTheKeysDoesNotTakeTheGrip() {
        floatAndLayout();
        FloatingKeyboardFrame frame = controller.frame();

        new com.termux.app.touch.Fingers(frame).down(0, 8, 400).move(0, -92, 400)
            .down(1, 400, 100).up(0).move(1, 410, 90).up(1);
        assertFalse(frame.isResizing());
        assertEquals(1, fakeHost.resizeCommits);
        assertEquals(0.7f, fakeHost.widthScale, 1e-6f);
        assertEquals(1f, fakeHost.heightScale, 1e-6f);
    }

    @Test
    public void theWidthDragStopsAtTheHostWidthAndAtTheKeyboardFloor() {
        floatAndLayout();
        FloatingKeyboardFrame frame = controller.frame();

        dispatchToFrame(frame, MotionEvent.ACTION_DOWN, 8, 400);
        dispatchToFrame(frame, MotionEvent.ACTION_UP, -5000, 400);
        assertEquals(1f, fakeHost.widthScale, 1e-6f);
        layoutHost();
        assertEquals("never wider than the room it floats in", HOST_WIDTH, frame.getWidth());
        assertEquals(0, frame.positionXPx());

        dispatchToFrame(frame, MotionEvent.ACTION_DOWN, 8, 400);
        dispatchToFrame(frame, MotionEvent.ACTION_UP, 5000, 400);
        // 0.35 of the room is 350px, which is above the 240dp keyboard floor, so it is the stop.
        assertEquals(0.35f, fakeHost.widthScale, 1e-6f);
        layoutHost();
        assertEquals(350, frame.getWidth());
    }

    @Test
    public void draggingTheGripUpwardsMakesTheRowsTaller() {
        floatAndLayout();
        FloatingKeyboardFrame frame = controller.frame();

        // A quarter of the keyboard's 400px is a quarter more row height — the direction the
        // dock's own height pill uses, and the only one a card along the bottom has room for.
        dispatchToFrame(frame, MotionEvent.ACTION_DOWN, 8, 400);
        dispatchToFrame(frame, MotionEvent.ACTION_MOVE, 8, 300);
        assertEquals(1.25f, fakeHost.previewedHeightScale, 1e-6f);
        dispatchToFrame(frame, MotionEvent.ACTION_UP, 8, 300);
        assertEquals(1.25f, fakeHost.heightScale, 1e-6f);
        assertEquals("a straight-up drag leaves the width alone",
            0.6f, fakeHost.widthScale, 1e-6f);

        // Both ends of the height range are reachable and neither is passed.
        layoutHost();
        int gripY = frame.getHeight() - 8;
        dispatchToFrame(frame, MotionEvent.ACTION_DOWN, 8, gripY);
        dispatchToFrame(frame, MotionEvent.ACTION_UP, 8, -5000);
        assertEquals(1.6f, fakeHost.heightScale, 1e-6f);
        layoutHost();
        gripY = frame.getHeight() - 8;
        dispatchToFrame(frame, MotionEvent.ACTION_DOWN, 8, gripY);
        dispatchToFrame(frame, MotionEvent.ACTION_UP, 8, 5000);
        assertEquals(0.6f, fakeHost.heightScale, 1e-6f);
    }

    @Test
    public void aHeightDragLeavesTheCardsBottomEdgeExactlyWhereItWas() {
        floatAndLayout();
        FloatingKeyboardFrame frame = controller.frame();
        assertEquals("parked along the bottom", HOST_HEIGHT,
            frame.positionYPx() + frame.getHeight());
        assertEquals(403, frame.getHeight());

        // 100px up out of a 400px keyboard: a quarter taller, and the keyboard answers with the
        // height that asks for, the way the real one does a layout later.
        dispatchToFrame(frame, MotionEvent.ACTION_DOWN, 8, 400);
        dispatchToFrame(frame, MotionEvent.ACTION_MOVE, 8, 300);
        assertEquals(1.25f, fakeHost.previewedHeightScale, 1e-6f);
        layoutHost();
        assertEquals("the card grew upward", 503, frame.getHeight());
        assertEquals("the bottom edge did not move", HOST_HEIGHT,
            frame.positionYPx() + frame.getHeight());

        dispatchToFrame(frame, MotionEvent.ACTION_UP, 8, 300);
        layoutHost();
        assertEquals(503, frame.getHeight());
        assertEquals(HOST_HEIGHT, frame.positionYPx() + frame.getHeight());
        assertEquals("and the place it came to rest is the one remembered", 1f,
            store.floatingKeyboardY(PlaceOrientation.LANDSCAPE), 1e-6f);
    }

    @Test
    public void aCardAgainstTheTopOfTheRoomHasNowhereLeftToGrowUpward() {
        floatAndLayout();
        FloatingKeyboardFrame frame = controller.frame();

        // Parked against the top, where the bottom edge is the one that has to give.
        dispatch(frame, MotionEvent.ACTION_DOWN, 300, 6);
        dispatch(frame, MotionEvent.ACTION_UP, 300, -1691);
        assertEquals(0, frame.positionYPx());

        dispatchToFrame(frame, MotionEvent.ACTION_DOWN, 8, 400);
        dispatchToFrame(frame, MotionEvent.ACTION_MOVE, 8, 300);
        layoutHost();
        assertEquals(503, frame.getHeight());
        assertEquals("held at the top of the room", 0, frame.positionYPx());
    }

    @Test
    public void aCancelledDragCommitsTheSizeItReachedRatherThanHalfOfIt() {
        floatAndLayout();
        FloatingKeyboardFrame frame = controller.frame();

        dispatchToFrame(frame, MotionEvent.ACTION_DOWN, 8, 400);
        dispatchToFrame(frame, MotionEvent.ACTION_MOVE, -92, 400);
        assertEquals("nothing is written while the finger is down", 0, fakeHost.resizeCommits);

        // The system taking the gesture away mid-drag is a release, not an undo.
        dispatchToFrame(frame, MotionEvent.ACTION_CANCEL, -92, 400);
        assertFalse(frame.isResizing());
        assertEquals(1, fakeHost.resizeCommits);
        assertEquals(0.7f, fakeHost.widthScale, 1e-6f);
        layoutHost();
        assertEquals(700, frame.getWidth());
    }

    @Test
    @Config(sdk = Build.VERSION_CODES.Q)
    public void theGripIsExcludedFromTheSystemGesturesThatWouldStealItsDrag() {
        floatAndLayout();
        FloatingKeyboardFrame frame = controller.frame();

        Rect grip = frame.gripRect();
        assertEquals(new Rect(0, frame.getHeight() - 36, 36, frame.getHeight()), grip);
        assertEquals("the grip, and nothing else of the card",
            Collections.singletonList(grip), frame.getSystemGestureExclusionRects());

        // The platform maps the rect through the card's translation when it is handed the rect,
        // so a move has to hand it over again.
        dispatch(frame, MotionEvent.ACTION_DOWN, 300, 6);
        dispatch(frame, MotionEvent.ACTION_UP, 200, -191);
        assertEquals(100, frame.positionXPx());
        assertEquals(Collections.singletonList(grip), frame.getSystemGestureExclusionRects());
        assertEquals(grip, frame.gripRect());
    }

    // ------------------------------------------------------------------- fixtures

    private void floatAndLayout() {
        controller.onKeyboardVisibilityRequested(true);
        controller.onKeyboardFormResolved(KeyboardForm.FLOATING);
        // Two passes: the first gives the frame its width, the second its height, which is what the
        // vertical travel is measured from.
        layoutHost();
        layoutHost();
    }

    private void layoutHost() {
        layoutHost(HOST_WIDTH, HOST_HEIGHT);
    }

    private void layoutHost(int width, int height) {
        host.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY));
        host.layout(0, 0, width, height);
    }

    private static void measure(@NonNull View view, int widthPx) {
        view.measure(View.MeasureSpec.makeMeasureSpec(widthPx, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(2000, View.MeasureSpec.AT_MOST));
    }

    private static void dispatch(@NonNull FloatingKeyboardFrame frame, int action,
                                 float rawX, float rawY) {
        MotionEvent event = motionEvent(action, rawX, rawY);
        frame.grabHandle().dispatchTouchEvent(event);
        event.recycle();
    }

    /** Straight at the card, which is where a touch on the grip lands. */
    private static void dispatchToFrame(@NonNull FloatingKeyboardFrame frame, int action,
                                        float x, float y) {
        MotionEvent event = motionEvent(action, x, y);
        frame.dispatchTouchEvent(event);
        event.recycle();
    }

    private static boolean intercepts(@NonNull FloatingKeyboardFrame frame, int action,
                                      float x, float y) {
        MotionEvent event = motionEvent(action, x, y);
        boolean intercepted = frame.onInterceptTouchEvent(event);
        event.recycle();
        return intercepted;
    }

    @NonNull
    private static MotionEvent motionEvent(int action, float x, float y) {
        long now = SystemClock.uptimeMillis();
        return MotionEvent.obtain(now, now, action, x, y, 0);
    }

    /** A stand-in for the keyboard's container: a height the test owns. */
    private static final class FixedHeightView extends View {

        private int mHeightPx;

        FixedHeightView(@NonNull Context context, int heightPx) {
            super(context);
            mHeightPx = heightPx;
        }

        void setHeightPx(int heightPx) {
            if (mHeightPx == heightPx) return;
            mHeightPx = heightPx;
            requestLayout();
        }

        @Override
        protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
            setMeasuredDimension(View.MeasureSpec.getSize(widthMeasureSpec), mHeightPx);
        }
    }

    private final class FakeHost implements FloatingKeyboardController.Host {

        boolean landscape = true;
        float widthScale = 0.6f;
        float heightScale = 1f;
        int hostingChanges;
        int frameMoves;

        int framesCreated;
        int framesDestroyed;

        @Override public void onFloatingFrameDestroyed() {
            framesDestroyed++;
        }

        @Override public void onFloatingFrameCreated(@NonNull FloatingKeyboardFrame frame) {
            framesCreated++;
            frame.setHandleArt(new com.termux.app.controlbar.KeyboardHandleDrawable(context),
                com.termux.app.controlbar.KeyboardHandle.TOUCH_WIDTH_DP,
            com.termux.app.controlbar.KeyboardHandle.BAR_WIDTH_DP);
        }
        int resizePreviews;
        int resizeCommits;
        float previewedHeightScale = Float.NaN;
        float previewedWidthScale = Float.NaN;

        @Nullable @Override public View floatingHost() {
            return host;
        }

        @Nullable @Override public View keyboardContainer() {
            return container;
        }

        @Override public float floatingKeyboardWidthScale() {
            return widthScale;
        }

        @Override public float floatingKeyboardHeightScale() {
            return heightScale;
        }

        @Nullable @Override public PlaceLayoutStore placeLayoutStore() {
            return store;
        }

        @NonNull @Override public PlaceOrientation orientation() {
            return landscape ? PlaceOrientation.LANDSCAPE : PlaceOrientation.PORTRAIT;
        }

        @Override public void onFloatingHostingChanged() {
            hostingChanges++;
        }

        @Override public void onFloatingFrameMoved(boolean committed) {
            frameMoves++;
        }

        /** Stands in for the two preferences: a committed drag is what the store would keep. */
        @Override public void onFloatingFrameResized(float newWidthScale, float newHeightScale,
                                                     boolean committed) {
            previewedWidthScale = newWidthScale;
            previewedHeightScale = newHeightScale;
            // The real keyboard is told the new row height and comes back taller on the next
            // layout; the stand-in does the same, which is what the bottom-edge pin answers to.
            container.setHeightPx(Math.round(KEYBOARD_HEIGHT * newHeightScale));
            if (committed) {
                resizeCommits++;
                widthScale = newWidthScale;
                heightScale = newHeightScale;
            } else {
                resizePreviews++;
            }
        }
    }
}
