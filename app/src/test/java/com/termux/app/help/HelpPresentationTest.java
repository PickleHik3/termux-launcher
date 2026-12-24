package com.termux.app.help;

import android.app.Activity;
import android.app.Application;
import android.graphics.Rect;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.TextView;
import com.termux.R;
import com.termux.app.AzScrubRowView;
import com.termux.app.launcher.widget.WidgetGridView;
import com.termux.app.page.PageKind;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import static org.junit.Assert.*;

/**
 * Help's overlay, drawn both ways: the curated overview help opens on — a few cards at once, the
 * launcher's own keys labelled, and the two buttons — and "Explore this screen", with a marker on
 * every measured control, one card at a time, a toolbar out of the card's way, and an explicit
 * answer when a control goes away or a card will not fit.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28, application = Application.class, qualifiers = "w400dp-h800dp")
public class HelpPresentationTest {
    private Activity activity;
    private FrameLayout root;
    private View wall;
    /** The A-Z row, standing in the top of the screen: the harness's control up there. */
    private View status;
    private View dock;
    private HelpOverlayView overlay;
    private HelpTargets.ViewFinder finder;

    /** The keyboard's own keys, by the name the targets ask for; empty = the keyboard is down. */
    private final java.util.Map<String, Rect> keyRects = new java.util.HashMap<>();

    private String read;
    private String gone;
    private String noSeat;
    private int backToHelp;
    private int closed;
    private int openedGuide;

    @Before public void setUp() {
        activity = Robolectric.buildActivity(Activity.class).setup().get();
        activity.setTheme(com.termux.R.style.Theme_TermuxActivity_DayNight_NoActionBar);
        root = new FrameLayout(activity);
        activity.setContentView(root);
        wall = new View(activity); wall.setId(R.id.terminal_pane_wall);
        root.addView(wall, new FrameLayout.LayoutParams(400, 500));
        status = new AzScrubRowView(activity);
        root.addView(status, new FrameLayout.LayoutParams(400, 40));
        dock = new View(activity); dock.setId(R.id.control_bar);
        root.addView(dock, new FrameLayout.LayoutParams(400, 100));
        finder = new HelpTargets.ViewFinder() {
            @Override public View findHelpView(int id) {
                return id == android.R.id.content ? root : root.findViewById(id);
            }
            @Override public int paneCount() { return 1; }
            @Override public boolean keyRectOnScreen(String name, Rect out) {
                Rect rect = keyRects.get(name);
                if (rect == null) return false;
                out.set(rect);
                return true;
            }
            @Override public boolean keyCornerRectOnScreen(String name, Rect out) {
                return keyRectOnScreen(name, out);
            }
        };
        overlay = new HelpOverlayView(activity, finder);
        overlay.setExploreListener(new HelpOverlayView.ExploreListener() {
            @Override public void onReadTopic(String topicId) { read = topicId; }
            @Override public void onOpenGuide() { openedGuide++; }
            @Override public void onBackToHelp() { backToHelp++; }
            @Override public void onCloseHelp() { closed++; }
            @Override public void onTargetGone(String topicId) { gone = topicId; }
            @Override public void onCardDoesNotFit(String topicId) { noSeat = topicId; }
        });
        root.addView(overlay, new FrameLayout.LayoutParams(400, 800));
        layout();
    }

    private void layout() {
        root.measure(View.MeasureSpec.makeMeasureSpec(400, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(800, View.MeasureSpec.EXACTLY));
        root.layout(0, 0, 400, 800);
        wall.layout(0, 60, 400, 560);
        status.layout(0, 0, 400, 40);
        dock.layout(0, 440, 400, 540);
        overlay.layout(0, 0, 400, 800);
    }

    /** The keyboard up, with the two prefix keys and the settings cog where help looks for them. */
    private void keyboardUp() {
        keyRects.put("ctrl", new Rect(0, 700, 60, 760));
        keyRects.put("alt", new Rect(64, 700, 124, 760));
        keyRects.put("config", new Rect(330, 700, 370, 740));
    }

    private void overview(PageKind place) {
        overlay.overview(place);
        layout();
        overlay.refresh();
        layout();
    }

    private void explore(PageKind place) {
        overlay.explore(place, null);
        layout();
        overlay.refresh();
        layout();
    }

    /** The marker dot for one control, tapped the way a finger or TalkBack taps it. */
    private void tapMarker(String targetId) {
        View marker = overlay.markerView(targetId);
        assertNotNull("no marker for " + targetId, marker);
        marker.performClick();
        layout();
    }

    private void tap(float x, float y) {
        MotionEvent down = MotionEvent.obtain(0, 0, MotionEvent.ACTION_DOWN, x, y, 0);
        MotionEvent up = MotionEvent.obtain(0, 1, MotionEvent.ACTION_UP, x, y, 0);
        assertTrue(overlay.dispatchTouchEvent(down));
        assertTrue(overlay.dispatchTouchEvent(up));
        down.recycle(); up.recycle();
        layout();
    }

    /** A finger that travelled: a swipe over the launcher under help, not a tap on help. */
    private void swipe(float fromX, float fromY, float toX, float toY) {
        MotionEvent down = MotionEvent.obtain(0, 0, MotionEvent.ACTION_DOWN, fromX, fromY, 0);
        MotionEvent move = MotionEvent.obtain(0, 1, MotionEvent.ACTION_MOVE, toX, toY, 0);
        MotionEvent up = MotionEvent.obtain(0, 2, MotionEvent.ACTION_UP, toX, toY, 0);
        assertTrue(overlay.dispatchTouchEvent(down));
        assertTrue(overlay.dispatchTouchEvent(move));
        assertTrue(overlay.dispatchTouchEvent(up));
        down.recycle(); move.recycle(); up.recycle();
        layout();
    }

    private java.util.List<TextView> texts() {
        java.util.List<TextView> found = new java.util.ArrayList<>();
        collect(overlay, found);
        return found;
    }
    private void collect(View view, java.util.List<TextView> out) {
        if (view instanceof TextView) out.add((TextView) view);
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) collect(group.getChildAt(i), out);
        }
    }
    private TextView exactly(String text) {
        for (TextView view : texts()) if (text.contentEquals(view.getText())) return view;
        return null;
    }
    private int countExactly(String text) {
        int count = 0;
        for (TextView view : texts()) if (text.contentEquals(view.getText())) count++;
        return count;
    }
    private View described(String description) {
        for (TextView view : texts()) {
            CharSequence had = view.getContentDescription();
            if (had != null && description.contentEquals(had)) return view;
        }
        return null;
    }
    private String string(int res) { return activity.getString(res); }

    private void assertClearOfEverything() {
        Rect card = overlay.cardBounds();
        assertNotNull("nothing is seated", card);
        Rect toolbar = overlay.toolbarBounds();
        assertNotNull(toolbar);
        assertFalse("the card is on the toolbar", Rect.intersects(card, toolbar));
        String topicId = overlay.selectedTopicId();
        HelpTopics.Entry entry = HelpTopics.entry(topicId);
        Rect target = overlay.measuredRect(entry.targetId);
        assertNotNull(target);
        assertFalse("the card covers the control it explains", Rect.intersects(card, target));
        assertFalse("the toolbar covers the control", Rect.intersects(toolbar, target));
        assertTrue("the card left the screen", card.left >= 0 && card.top >= 0
            && card.right <= 400 && card.bottom <= 800);
    }

    /** The curated controls this bare harness could measure, whatever else is on screen. */
    private java.util.SortedSet<String> curatedOnScreen(PageKind place) {
        java.util.SortedSet<String> ids = new java.util.TreeSet<>();
        for (String targetId : HelpPresentationModel.OVERVIEW_TARGET_IDS) {
            if (HelpTopics.forTarget(place, targetId) == null) continue;
            if (overlay.measuredRect(targetId) != null) ids.add(targetId);
        }
        return ids;
    }

    /** Every card on its own patch: off the other cards, off the boxed controls, off the buttons. */
    private void assertTheOverviewIsClear() {
        java.util.List<Rect> seen = new java.util.ArrayList<>();
        Rect buttons = overlay.buttonsBounds();
        assertNotNull(buttons);
        for (String id : overlay.overviewCardIds()) {
            Rect card = overlay.overviewCardBounds(id);
            assertNotNull("no card for " + id, card);
            assertTrue(id + "'s card left the screen", card.left >= 0 && card.top >= 0
                && card.right <= 400 && card.bottom <= 800);
            assertFalse(id + "'s card is on the buttons", Rect.intersects(card, buttons));
            for (Rect other : seen)
                assertFalse("two cards sit on each other", Rect.intersects(card, other));
            for (String boxed : overlay.overviewCardIds())
                assertFalse(id + "'s card covers " + boxed,
                    Rect.intersects(card, overlay.measuredRect(boxed)));
            seen.add(card);
        }
    }

    /** A point the overview has put nothing on, for a tap that must do nothing. */
    private float[] emptyPoint() {
        for (int y = 20; y < 800; y += 10) for (int x = 20; x < 400; x += 10) {
            boolean free = overlay.buttonsBounds() == null
                || !overlay.buttonsBounds().contains(x, y);
            for (String id : overlay.overviewCardIds())
                free &= !overlay.overviewCardBounds(id).contains(x, y);
            if (free) return new float[] {x, y};
        }
        throw new AssertionError("the overview covers the whole screen");
    }

    /**
     * Help opens on a handful of cards over the reader's own screen: the curated controls that
     * measured, each with its own card, and nothing else marked at all.
     */
    @Test public void theOverviewDrawsTheCuratedCardsAndNothingElse() {
        keyboardUp();
        overview(PageKind.TERMINAL);
        assertTrue(overlay.isShowing());
        assertTrue("the overview marks nothing", overlay.markerTargetIds().isEmpty());
        assertNull("the overview has no exploration toolbar", overlay.toolbarBounds());
        assertNull("no single card is seated", overlay.cardBounds());
        assertEquals("nothing was left out", java.util.Collections.emptyList(),
            overlay.unplacedOverviewIds());
        java.util.SortedSet<String> curated = curatedOnScreen(PageKind.TERMINAL);
        assertTrue("this test needs the keyboard's own controls", curated.contains("prefix"));
        assertTrue(curated.contains("settings"));
        assertEquals(curated, new java.util.TreeSet<>(overlay.overviewCardIds()));
        for (String id : overlay.overviewCardIds()) {
            HelpTopics.Entry entry = HelpTopics.forTarget(PageKind.TERMINAL, id);
            assertNotNull(id + "'s card is not its topic",
                exactly(string(entry.titleRes) + "\n" + string(entry.actionRes)));
        }
        assertTheOverviewIsClear();
    }

    /** With the keyboard down its own controls are not there, and they get no card. */
    @Test public void theOverviewDropsTheCardsWhoseControlsAreNotOnScreen() {
        overview(PageKind.TERMINAL);
        java.util.SortedSet<String> curated = curatedOnScreen(PageKind.TERMINAL);
        assertFalse("the keyboard is down in this test", curated.contains("prefix"));
        assertEquals(curated, new java.util.TreeSet<>(overlay.overviewCardIds()));
        assertTrue(overlay.overviewCardIds().contains("dock"));
        assertTheOverviewIsClear();
    }

    /** Every place opens on its own overview, and every one of them stays on one page. */
    @Test public void everyPlaceHasAnOverviewOfItsOwn() {
        for (PageKind place : PageKind.values()) {
            keyboardUp();
            overview(place);
            assertTrue(place.name(), overlay.isShowing());
            assertEquals(place.name(), java.util.Collections.emptyList(),
                overlay.unplacedOverviewIds());
            assertEquals(place.name(), curatedOnScreen(place),
                new java.util.TreeSet<>(overlay.overviewCardIds()));
            assertNotNull(place.name(), described(string(R.string.help_close_action)));
            assertNotNull(place.name(), described(string(R.string.help_overview_guide_action)));
            assertTheOverviewIsClear();
            overlay.dismiss();
        }
    }

    @Test public void theOverviewsButtonsOpenTheGuideAndCloseHelp() {
        overview(PageKind.TERMINAL);
        View guide = described(string(R.string.help_overview_guide_action));
        assertNotNull("no way into the guide", guide);
        assertTrue("the Guide button is too small for a thumb", guide.getHeight() >= 48);
        guide.performClick();
        assertEquals(1, openedGuide);
        described(string(R.string.help_close_action)).performClick();
        assertEquals(1, closed);
    }

    @Test public void aCardOnTheOverviewOpensItsTopic() {
        overview(PageKind.TERMINAL);
        View card = overlay.overviewCardView("dock");
        assertNotNull(card);
        card.performClick();
        assertEquals("dock", read);
    }

    /** Back on the overview is the launcher's to answer: it is where help opens. */
    @Test public void backOnTheOverviewIsNotConsumed() {
        overview(PageKind.TERMINAL);
        assertFalse(overlay.onBackPressed());
        assertTrue(overlay.isShowing());
        assertEquals(0, closed);
    }

    /** Nothing to put away on the overview, so the empty space around it is the way out. */
    @Test public void tappingEmptySpaceInTheOverviewClosesHelp() {
        overview(PageKind.TERMINAL);
        float[] point = emptyPoint();
        tap(point[0], point[1]);
        assertNull(read);
        assertEquals(1, closed);
    }

    /** A finger that travelled was a swipe over the launcher, not a tap on the empty space. */
    @Test public void aFingerThatMovedIsNotAWayOutOfTheOverview() {
        overview(PageKind.TERMINAL);
        float[] point = emptyPoint();
        swipe(point[0], point[1], point[0] + 300, point[1] + 300);
        assertTrue(overlay.isShowing());
        assertEquals(0, closed);
    }

    @Test public void everyPlaceMarksItsControlsAndSeatsNoCard() {
        for (PageKind place : PageKind.values()) {
            explore(place);
            assertTrue(place.name(), overlay.isShowing());
            assertFalse(place.name() + " marked nothing", overlay.markerTargetIds().isEmpty());
            assertNull(place.name() + " opened with a card up", overlay.cardBounds());
            assertNull(place.name(), overlay.selectedTopicId());
            assertNotNull(place.name(), overlay.toolbarBounds());
            assertNotNull(place.name(), described(string(R.string.help_explore_back)));
            assertNotNull(place.name(), described(string(R.string.help_close_action)));
            assertNull(place.name() + " read something", exactly(string(R.string.help_explore_read)));
            overlay.dismiss();
        }
    }

    /** A marker carries its number and its control's name, and no two sit on each other. */
    @Test public void everyMarkerIsNumberedNamedAndClearOfTheOthers() {
        explore(PageKind.TERMINAL);
        java.util.List<String> ids = overlay.markerTargetIds();
        assertTrue("the terminal marks more than one control", ids.size() > 1);
        java.util.List<Rect> seen = new java.util.ArrayList<>();
        for (int i = 0; i < ids.size(); i++) {
            View marker = overlay.markerView(ids.get(i));
            assertNotNull(marker);
            assertEquals("marker " + i + " is not numbered", String.valueOf(i + 1),
                ((TextView) marker).getText().toString());
            HelpTopics.Entry entry = HelpTopics.forTarget(PageKind.TERMINAL, ids.get(i));
            assertEquals("marker " + i + " is not named", string(entry.titleRes),
                marker.getContentDescription().toString());
            assertTrue("marker " + i + " is too small for a finger", marker.getWidth() >= 24);
            Rect bounds = new Rect(marker.getLeft(), marker.getTop(), marker.getRight(), marker.getBottom());
            for (Rect other : seen) assertFalse("two markers sit on each other",
                Rect.intersects(other, bounds));
            seen.add(bounds);
        }
    }

    @Test public void aMarkerTapSeatsOneCardClearOfEverything() {
        explore(PageKind.TERMINAL);
        tapMarker("az");
        assertEquals("az", overlay.selectedTopicId());
        assertClearOfEverything();
        HelpTopics.Entry entry = HelpTopics.entry("az");
        assertNotNull(exactly(string(entry.titleRes)));
        assertNotNull(exactly(string(entry.actionRes)));
        assertEquals("one card at a time", 1, countExactly(string(R.string.help_explore_read)));
    }

    @Test public void tappingTheControlItselfAlsoSeatsItsCard() {
        explore(PageKind.TERMINAL);
        tap(300, 20);
        assertEquals("az", overlay.selectedTopicId());
        assertClearOfEverything();
    }

    @Test public void tappingAnotherControlSwitchesTheOneCard() {
        explore(PageKind.TERMINAL);
        tapMarker("az");
        assertEquals("az", overlay.selectedTopicId());
        tapMarker("dock");
        assertEquals("dock", overlay.selectedTopicId());
        assertEquals("one card at a time", 1, countExactly(string(R.string.help_explore_read)));
        assertClearOfEverything();
    }

    @Test public void tappingEmptySpaceLeavesTheScreenMarkedWithNoCard() {
        explore(PageKind.TERMINAL);
        tapMarker("az");
        assertNotNull(overlay.cardBounds());
        tap(200, 400);
        assertNull(overlay.cardBounds());
        assertNull(overlay.selectedTopicId());
        assertTrue("the first outside tap only puts the card away", overlay.isShowing());
        assertEquals(0, closed);
        assertFalse(overlay.markerTargetIds().isEmpty());
    }

    /** With no card up there is nothing left to put away, so the next tap outside closes help. */
    @Test public void aSecondTapOnEmptySpaceClosesHelp() {
        explore(PageKind.TERMINAL);
        tapMarker("az");
        tap(200, 400);
        assertEquals(0, closed);
        tap(200, 400);
        assertEquals(1, closed);
    }

    @Test public void backPutsTheCardAwayFirstAndThenHandsBackToHelp() {
        explore(PageKind.TERMINAL);
        tapMarker("az");
        assertTrue("back with a card up is consumed", overlay.onBackPressed());
        assertNull(overlay.cardBounds());
        assertTrue(overlay.isShowing());
        assertFalse("back with nothing selected is the launcher's", overlay.onBackPressed());
        assertEquals(0, backToHelp);
    }

    @Test public void readTopicHandsTheTopicOver() {
        explore(PageKind.TERMINAL);
        tapMarker("az");
        TextView readTopic = exactly(string(R.string.help_explore_read));
        assertNotNull(readTopic);
        assertTrue(readTopic.getHeight() >= 48);
        readTopic.performClick();
        assertEquals("az", read);
    }

    @Test public void theToolbarLeadsBackAndOut() {
        explore(PageKind.HOME);
        described(string(R.string.help_explore_back)).performClick();
        assertEquals(1, backToHelp);
        described(string(R.string.help_close_action)).performClick();
        assertEquals(1, closed);
    }

    /** The toolbar goes to the edge farthest from the control, so the card keeps the near one. */
    @Test public void theToolbarSitsAtTheEdgeFarthestFromTheControl() {
        explore(PageKind.TERMINAL);
        tapMarker("az");
        Rect high = overlay.toolbarBounds();
        assertTrue("a control at the top leaves the toolbar at the bottom", high.top > 400);
        tapMarker("dock");
        Rect low = overlay.toolbarBounds();
        assertTrue("a control at the bottom lifts the toolbar to the top", low.bottom < 400);
        assertClearOfEverything();
    }

    /**
     * A control that goes away stops the demonstration and names its topic; the highlight is never
     * moved to some other control.
     */
    @Test public void aVanishedControlIsSaidRatherThanRedirected() {
        explore(PageKind.TERMINAL);
        tapMarker("dock");
        assertEquals("dock", overlay.selectedTopicId());
        dock.setVisibility(View.GONE);
        overlay.refresh();
        layout();
        assertEquals("dock", gone);
        assertNull(overlay.selectedTopicId());
        assertNull(overlay.cardBounds());
        assertFalse(overlay.markerTargetIds().contains("dock"));
        assertTrue(overlay.isShowing());
    }

    /** Asking for a control this screen does not have is answered, not silently dropped. */
    @Test public void showOnScreenForAControlThatIsNotThereIsSaid() {
        dock.setVisibility(View.GONE);
        overlay.explore(PageKind.TERMINAL, "dock");
        layout();
        overlay.refresh();
        layout();
        assertEquals("dock", gone);
        assertNull(overlay.cardBounds());
    }

    /** Too little room is an answer, not an excuse to shrink the text. */
    @Test public void aScreenWithNoSeatForTheCardSaysSo() {
        root.measure(View.MeasureSpec.makeMeasureSpec(200, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(200, View.MeasureSpec.EXACTLY));
        root.layout(0, 0, 200, 200);
        wall.layout(0, 40, 200, 200);
        status.layout(0, 0, 200, 30);
        dock.setVisibility(View.GONE);
        overlay.layout(0, 0, 200, 200);
        overlay.explore(PageKind.TERMINAL, null);
        overlay.refresh();
        tapMarker("az");
        assertEquals("az", noSeat);
        assertNull(overlay.cardBounds());
        assertNull(overlay.selectedTopicId());
    }

    /** The demonstration is the topic's own movement, traced over its control. */
    @Test public void aDemonstrationPlaysTheGestureTheTopicCarries() {
        overlay.demonstrate(PageKind.TERMINAL, "az");
        layout();
        overlay.refresh();
        layout();
        assertEquals("az", overlay.selectedTopicId());
        assertTrue(overlay.isShowingGesture());
        assertEquals(HelpGesture.SCRUB, overlay.playingGesture());
        assertEquals(HelpGesture.SCRUB, overlay.gestureFor(HelpTopics.entry("az"), null));
        assertEquals(HelpGesture.NONE, overlay.gestureFor(HelpTopics.entry("dock"), null));
    }

    @Test public void aTopicWithNoGesturePlaysNothingAndStillShowsItsCard() {
        HelpTopics.Entry dockTopic = HelpTopics.entry("dock");
        assertNull("this test is about a topic with no gesture", dockTopic.gesture);
        overlay.demonstrate(PageKind.TERMINAL, "dock");
        layout();
        overlay.refresh();
        layout();
        assertEquals("dock", overlay.selectedTopicId());
        assertFalse(overlay.isShowingGesture());
        assertNotNull(overlay.cardBounds());
    }

    /** A control that only moved must not cost the screen its markers: rebuilding them is the flash. */
    @Test public void aRemeasureThatOnlyMovedAControlKeepsTheSameMarkers() {
        explore(PageKind.TERMINAL);
        View before = overlay.markerView("az");
        assertNotNull(before);
        int children = overlay.getChildCount();
        status.layout(0, 6, 400, 46);
        overlay.refresh();
        assertSame(before, overlay.markerView("az"));
        assertSame(overlay, before.getParent());
        assertEquals(children, overlay.getChildCount());
    }

    @Test public void dismissTakesEverythingWithIt() {
        explore(PageKind.TERMINAL);
        tapMarker("az");
        overlay.dismiss();
        assertFalse(overlay.isShowing());
        assertEquals(0, overlay.getChildCount());
        assertNull(overlay.cardBounds());
        assertTrue(overlay.markerTargetIds().isEmpty());
    }

    @Test public void emptyWidgetRegionUsesGridMetrics() {
        WidgetGridView grid = new WidgetGridView(activity);
        grid.layout(0, 0, 400, 500);
        assertEquals(grid.metrics().contentBounds(), HelpTargets.largestEmptyRegion(grid));
        View occupied = new View(activity);
        grid.addView(occupied);
        occupied.layout(0, 0, 400, 500);
        assertNull(HelpTargets.largestEmptyRegion(grid));
    }
}
