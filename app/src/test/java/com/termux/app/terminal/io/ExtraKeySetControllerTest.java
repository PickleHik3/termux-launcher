package com.termux.app.terminal.io;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotSame;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.view.View;
import android.widget.FrameLayout;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.launcher.home.HomePageTransition;
import com.termux.app.page.PageKind;
import com.termux.app.terminal.extrakeys.ExtraKeyModifiers;
import com.termux.app.terminal.extrakeys.ExtraKeysBarView;
import com.termux.app.terminal.extrakeys.ExtraKeysBarView.Transition;
import com.termux.app.terminal.extrakeys.ExtraKeysPageView;
import com.termux.shared.termux.extrakeys.ExtraKeysConstants;
import com.termux.shared.termux.extrakeys.ExtraKeysInfo;
import com.termux.shared.termux.extrakeys.SpecialButton;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.ConscryptMode;
import org.robolectric.annotation.Config;

import java.util.HashMap;
import java.util.Map;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = {android.os.Build.VERSION_CODES.P}, application = android.app.Application.class)
@ConscryptMode(ConscryptMode.Mode.OFF)
public class ExtraKeySetControllerTest {

    private static final int WIDTH = 500;

    private ExtraKeysBarView bar;
    private ExtraKeysPageView edge;
    private final ExtraKeyModifiers modifiers = new ExtraKeyModifiers();
    private final Map<String, String> lines = new HashMap<>();
    private PageKind place = PageKind.TERMINAL;
    private boolean shown = true;
    private int edgeChanged;
    private ExtraKeySetController controller;

    @Before
    public void setUp() {
        Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        FrameLayout root = new FrameLayout(activity);
        activity.setContentView(root);
        bar = new ExtraKeysBarView(activity, null);
        bar.setModifiers(modifiers);
        root.addView(bar);
        bar.setRowMetrics(100, 1f);
        edge = new ExtraKeysPageView(activity, null);
        controller = new ExtraKeySetController(new ExtraKeySetController.Host() {
            @NonNull @Override public PageKind settledPlace() { return place; }
            @Override public boolean homeFloatFocused() { return false; }
            @Override public boolean homeFloatIsDisplay() { return false; }
            @Nullable @Override public String rawLine(@NonNull String key) { return lines.get(key); }
            @Nullable @Override public ExtraKeysInfo parsePage(@NonNull String value,
                                                               @NonNull String fallback, int page) {
                return info(value);
            }
            @Nullable @Override public ExtraKeysBarView bar() { return bar; }
            @Nullable @Override public ExtraKeysPageView edgePage() { return edge; }
            @Override public boolean barShown() { return shown; }
            @NonNull @Override public ExtraKeyModifiers modifiers() { return modifiers; }
            @Override public void onEdgeKeysChanged() { edgeChanged++; }
        });
    }

    private void layout() {
        bar.measure(View.MeasureSpec.makeMeasureSpec(WIDTH, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(300, View.MeasureSpec.EXACTLY));
        bar.layout(0, 0, WIDTH, 300);
    }

    private static ExtraKeysInfo info(String rows) {
        try {
            return new ExtraKeysInfo(rows, ExtraKeysConstants.EXTRA_KEY_DISPLAY_MAPS.DEFAULT_CHAR_DISPLAY,
                ExtraKeysConstants.CONTROL_CHARS_ALIASES);
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    @Test
    public void firstApplyIsAReloadAndAnUnchangedRefreshDoesNothing() {
        controller.refresh(true);
        assertEquals(Transition.RELOAD, controller.lastTransition());
        ExtraKeysPageView page = bar.keyPage(0);
        controller.refresh(true);
        assertSame(page, bar.keyPage(0));
    }

    @Test
    public void aTargetChangeClearsArmedModifiers() {
        controller.refresh(false);
        modifiers.tap(SpecialButton.CTRL);
        place = PageKind.ASSISTANT;
        controller.refresh(false);
        assertEquals(ExtraKeyModifiers.State.OFF, modifiers.state(SpecialButton.CTRL));
    }

    @Test
    public void transitionsFollowMotionAndTheBarBeingShown() {
        controller.refresh(true);
        layout();
        ExtraKeysPageView front = bar.keyPage(0);
        place = PageKind.ASSISTANT;
        controller.refresh(true);
        assertEquals(Transition.MORPH, controller.lastTransition());
        assertSame(front, bar.keyPage(0));

        place = PageKind.TERMINAL;
        shown = false;
        controller.refresh(true);
        assertEquals(Transition.SWAP, controller.lastTransition());

        shown = true;
        place = PageKind.ASSISTANT;
        controller.refresh(false);
        assertEquals(Transition.SWAP, controller.lastTransition());

        controller.reload();
        assertEquals(Transition.RELOAD, controller.lastTransition());
    }

    @Test
    public void pageTwoIsAbsentWhenEmptyAndPresentWhenItHasKeys() {
        lines.put("extra-keys", "[['A']]");
        lines.put("extra-keys2", "[]");
        controller.refresh(false);
        assertEquals(1, bar.keyPageCount());
        assertEquals(1, controller.pages().length);

        lines.put("extra-keys2", "[['B']]");
        controller.reload();
        assertEquals(2, bar.keyPageCount());
        assertEquals(2, controller.pages().length);
    }

    @Test
    public void theEdgePageGetsPageOneAndTheBarGetsTheScale() {
        lines.put("extra-keys", "[['A','B'],['C','D']]");
        lines.put("terminal-toolbar-height", "1.5");
        controller.refresh(false);
        assertEquals(2, edge.rowCount());
        assertEquals(1, edgeChanged);
        assertEquals(1.5f, bar.committedScale(), 0.001f);
        assertEquals(1.5f, controller.scale(), 0.001f);
        controller.reload();
        assertEquals(1, edgeChanged);
    }

    @Test
    public void aReloadClearsALockedModifierWhoseKeyIsGoneAndKeepsOneWhoseKeyStays() {
        lines.put("extra-keys", "[['CTRL','ALT']]");
        controller.refresh(false);
        modifiers.hold(SpecialButton.CTRL);
        modifiers.hold(SpecialButton.ALT);
        controller.reload();
        assertEquals(ExtraKeyModifiers.State.LOCKED, modifiers.state(SpecialButton.CTRL));

        lines.put("extra-keys", "[['ESC','ALT']]");
        controller.reload();
        assertEquals(ExtraKeyModifiers.State.OFF, modifiers.state(SpecialButton.CTRL));
        assertEquals(ExtraKeyModifiers.State.LOCKED, modifiers.state(SpecialButton.ALT));
    }

    // ---- Riding with a page slide ----

    private void ownAssistantKeys() {
        lines.put("extra-keys", "[['A','B']]");
        lines.put("extra-keys-assistant", "[['X'],['Y']]");
    }

    @Test
    public void aLandedSlideCarriesTheArrivingRowInWithNothingPlayedAtTheSettle() {
        ownAssistantKeys();
        controller.refresh(true);
        layout();
        ExtraKeysPageView leaving = bar.keyPage(0);

        controller.ride(PageKind.TERMINAL, PageKind.ASSISTANT, 0.3f, WIDTH,
            HomePageTransition.SLIDE);
        assertTrue(bar.riding());
        assertEquals(ExtraKeysTarget.ASSISTANT, controller.rideTarget());
        assertEquals(-150f, leaving.getTranslationX(), 0.01f);
        assertEquals(350f, controller.ridePose().arrivingTx, 0.01f);
        // Dragged back a little: the rows follow the finger.
        controller.ride(PageKind.TERMINAL, PageKind.ASSISTANT, 0.1f, WIDTH,
            HomePageTransition.SLIDE);
        assertEquals(-50f, leaving.getTranslationX(), 0.01f);
        // The landed frame, after the wall's commit moved its current page.
        controller.ride(PageKind.ASSISTANT, PageKind.ASSISTANT, 0f, WIDTH,
            HomePageTransition.SLIDE);
        assertEquals(-WIDTH, leaving.getTranslationX(), 0.01f);
        assertEquals(0f, controller.ridePose().arrivingTx, 0.01f);

        place = PageKind.ASSISTANT;
        controller.refresh(true);
        assertEquals(Transition.CARRIED, controller.lastTransition());
        assertFalse(bar.riding());
        ExtraKeysPageView landed = bar.keyPage(0);
        assertNotSame(leaving, landed);
        assertEquals(2, landed.rowCount());
        assertEquals(0f, landed.getTranslationX(), 0.01f);
        assertEquals(1f, landed.getAlpha(), 0.001f);
        assertEquals(1, bar.getChildCount());
        assertEquals(ExtraKeysTarget.ASSISTANT, controller.target());

        // The settle's second refresh finds nothing to change.
        controller.refresh(true);
        assertSame(landed, bar.keyPage(0));
    }

    @Test
    public void aCancelledSlideLeavesTheOriginalSetWithNoSwap() {
        ownAssistantKeys();
        controller.refresh(true);
        layout();
        ExtraKeysPageView front = bar.keyPage(0);
        Transition before = controller.lastTransition();

        controller.ride(PageKind.ASSISTANT, PageKind.TERMINAL, 0.6f, WIDTH,
            HomePageTransition.FADE);
        assertTrue(bar.riding());
        controller.ride(PageKind.TERMINAL, PageKind.TERMINAL, 0f, WIDTH,
            HomePageTransition.FADE);
        assertEquals(0f, front.getTranslationX(), 0.01f);

        controller.refresh(true);
        assertFalse(bar.riding());
        assertSame(front, bar.keyPage(0));
        assertSame(before, controller.lastTransition());
        assertEquals(0f, front.getTranslationX(), 0.01f);
        assertEquals(1f, front.getAlpha(), 0.001f);
        assertEquals(1, bar.getChildCount());
        assertEquals(ExtraKeysTarget.TERMINAL, controller.target());
    }

    @Test
    public void theSameKeysUnderAnotherTargetDoNotRide() {
        lines.put("extra-keys", "[['A','B']]");
        controller.refresh(true);
        layout();
        controller.ride(PageKind.TERMINAL, PageKind.ASSISTANT, 0.5f, WIDTH,
            HomePageTransition.SLIDE);
        assertFalse(bar.riding());
        assertEquals(0f, bar.keyPage(0).getTranslationX(), 0.01f);
    }

    @Test
    public void homesCrossingsAreNotRidden() {
        lines.put("extra-keys", "[['A','B']]");
        lines.put("extra-keys-home", "[['H']]");
        controller.refresh(true);
        layout();
        controller.ride(PageKind.HOME, PageKind.TERMINAL, 0.5f, WIDTH, HomePageTransition.SLIDE);
        assertFalse(bar.riding());
    }

    @Test
    public void aHiddenBarDoesNotRideAndTheSettleSwapsAsBefore() {
        ownAssistantKeys();
        controller.refresh(true);
        layout();
        shown = false;
        controller.ride(PageKind.TERMINAL, PageKind.ASSISTANT, 0.5f, WIDTH,
            HomePageTransition.SLIDE);
        assertFalse(bar.riding());
        place = PageKind.ASSISTANT;
        controller.refresh(true);
        assertEquals(Transition.SWAP, controller.lastTransition());
    }
}
