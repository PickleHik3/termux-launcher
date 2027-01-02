package com.termux.app.wall;

import com.termux.app.look.WallPagesMigration;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.os.Build;
import android.view.View;
import android.widget.FrameLayout;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import android.app.Application;
import com.termux.app.page.PageKind;
import com.termux.app.page.StartInPolicy;

/**
 * The wall as one cell per page (ADR 0015, ADR 0043): the AI page while it is on, then Home's
 * pages. The Home frame sits at the cell of the page it is bound to; other cells show a still of
 * their page; a landing binds the frame; a far jump slides one width from a stand-off. The
 * tests read what the user sees: the page landed on, the cells in order, which page is live.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.P, application = Application.class)
public class PaneWallCellsTest {

    private static final int WIDTH = 1080;
    /** The AI page's cell where the stored pages hold no Assistant page. */
    private static final int AI = PaneWallLayout.kindPageId(PageKind.ASSISTANT);

    private static final class Host implements WallFacts, WallHome {
        final WallLanding landing = new WallLanding() {
            @Override public void committed(PageKind page) {
                if (!constructed) callsWhileConstructing++;
                changes.add(page);
            }
        };
        WallPages pages;
        boolean reduced = true;
        boolean aiPage;
        int homePage;
        int homePress;
        final List<PageKind> changes = new ArrayList<>();
        /** False until the controller's constructor has returned. */
        boolean constructed = true;
        int callsWhileConstructing;

        @Override public int count() { return Math.max(1, pages.homePages().size()); }
        @Override public int index() { return homePage; }
        @Override public void show(int index) {
            if (!constructed) callsWhileConstructing++;
            homePage = index;
        }
        @Override public int pressPage() { return homePress; }
        @Override public float shiftFraction() { return 0f; }
        @Override public boolean reducedMotion() { return reduced; }
        @Override public boolean aiPage() { return aiPage; }
        @Override public com.termux.app.assistant.AssistantPageHost assistantPageHost() {
            return (context, host) -> new com.termux.app.page.Page() {
                final View view = new FrameLayout(context);
                @Override public PageKind kind() { return PageKind.ASSISTANT; }
                @Override public View view() { return view; }
                @Override public com.termux.app.page.Rest rest(com.termux.app.page.Rest.Inputs in) {
                    return new com.termux.app.page.Rest(false, PageKind.ASSISTANT, false,
                        PageKind.ASSISTANT);
                }
                @Override public void onFront() { }
                @Override public void offFront() { }
                @Override public boolean onBack() { return false; }
            };
        }
        @Override public WallPages wallPages() { return pages; }
    }

    private Activity activity;
    private Host host;
    private PaneWallController controller;
    private PaneWallLayout wall;
    private View widgets;

    @Before public void build() {
        FreshVelocityTrackers.drainPool();
        activity = Robolectric.buildActivity(Activity.class).setup().get();
        host = new Host();
    }

    /** {@code count} Home pages, ids from 1, and the Workspace page every stored list holds. */
    private static WallPages homes(int count) {
        return WallPagesMigration.seed("home", 0, "home", count);
    }

    private void start(WallPages pages) {
        host.pages = pages;
        PaneWallLayout layout = new PaneWallLayout(activity);
        View terminal = new FrameLayout(activity);
        widgets = new FrameLayout(activity);
        layout.addView(terminal);
        layout.addView(widgets);
        host.constructed = false;
        controller = new PaneWallController(layout, host);
        controller.setHome(host);
        controller.setLanding(host.landing);
        controller.refreshPages();
        host.constructed = true;
        controller.attachTerminalPage(terminal);
        layout.setPageView(PageKind.HOME, widgets);
        layOut(layout);
        wall = controller.wall();
    }

    private static void layOut(View layout) {
        layout.measure(View.MeasureSpec.makeMeasureSpec(WIDTH, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(1800, View.MeasureSpec.EXACTLY));
        layout.layout(0, 0, WIDTH, 1800);
    }

    /** [AI][Home 1][Home 2][Home 3], on Home 1, with the slides at full motion. */
    private void startWithTheAiPageAndThreeHomes() {
        host.aiPage = true;
        start(homes(3));
        controller.landOnColdStart(StartInPolicy.START_IN_HOME);
        assertEquals(Arrays.asList(AI, 1, 2, 3), cellIds());
        host.reduced = false;
        controller.refreshPages();
    }

    private List<Integer> cellIds() {
        List<Integer> out = new ArrayList<>();
        for (PaneWallLayout.Cell cell : wall.cells()) out.add(cell.pageId);
        return out;
    }

    private int on() {
        return wall.currentPageId();
    }

    /** A finger's swipe: positive brings in the page on the left. */
    private void swipe(float dxPx) {
        wall.beginPlainDrag();
        wall.dragTo(dxPx);
        wall.endDrag(dxPx > 0 ? 3000f : -3000f);
        idle();
    }

    private static void idle() {
        org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper())
            .idleFor(java.time.Duration.ofMillis(3000L));
    }

    // ---- the cells ---------------------------------------------------------------------------

    @Test public void buildingTheWallAnnouncesNothingAndAColdStartLandsOnHome() {
        // The layout starts on a kind-only cell; the real pages replace it while the controller is
        // still being built, when the activity cannot take a page change yet.
        start(homes(2));
        assertEquals(0, host.callsWhileConstructing);
        assertTrue(host.changes.isEmpty());
        controller.landOnColdStart(StartInPolicy.START_IN_HOME);
        assertEquals(1, on());
        assertTrue(wall.isLive(1));
    }

    @Test public void theWallIsHomesPagesAloneWhateverElseTheStoredPagesHold() {
        // A saved order of Home A, the Terminal, a Display page, Home B.
        WallPages pages = homes(1).add(PageKind.DISPLAY, WallPages.END, null).pages
            .add(PageKind.HOME, WallPages.END, null).pages;
        int homeB = pages.homePages().get(1).id;
        start(pages);
        controller.landOnColdStart(StartInPolicy.START_IN_TERMINAL);
        assertEquals(Arrays.asList(1, homeB), cellIds());
        assertEquals(PageKind.HOME, controller.currentPage());
        assertFalse(controller.goTo("terminal"));
        assertFalse(controller.goTo("display"));
        assertEquals(1, on());

        assertTrue("right steps over the pages the wall does not hold", controller.goTo("right"));
        idle();
        assertEquals(homeB, on());
        swipe(-600f);
        assertEquals("nothing past Home's last page", homeB, on());
        assertTrue(controller.goTo("left"));
        idle();
        assertEquals(1, on());
        assertFalse(controller.goTo("left"));
    }

    // ---- the AI page (ADR 0043) ----------------------------------------------------------------

    @Test public void theAiPageStandsLeftOfHome1WhereverTheStoredPagesHoldIt() {
        host.aiPage = true;
        // Home A, the Terminal, Home B, the Assistant page last.
        WallPages pages = homes(1).add(PageKind.HOME, WallPages.END, null).pages
            .add(PageKind.ASSISTANT, WallPages.END, null).pages;
        int assistant = pages.assistant().id;
        int homeB = pages.homePages().get(1).id;
        start(pages);
        controller.landOnColdStart(StartInPolicy.START_IN_HOME);

        assertEquals(Arrays.asList(assistant, 1, homeB), cellIds());
        assertEquals(1, on());
        assertTrue(controller.goTo("left"));
        idle();
        assertEquals(assistant, on());
        assertFalse(controller.goTo("left"));
        assertTrue(controller.goTo("right"));
        idle();
        assertEquals(1, on());
        assertTrue(controller.goToAssistantPage(false));
        assertEquals(assistant, on());
    }

    @Test public void theAiPageNeedsNoStoredPageAndLeavesWithItsSwitch() {
        host.aiPage = true;
        start(homes(1));
        controller.landOnColdStart(StartInPolicy.START_IN_HOME);
        assertEquals(Arrays.asList(AI, 1), cellIds());
        assertTrue(controller.goToAssistantPage(false));
        idle();
        assertEquals(PageKind.ASSISTANT, controller.currentPage());
        swipe(-600f);
        assertEquals("a swipe left is Home 1 again", 1, on());
        swipe(600f);
        assertEquals(PageKind.ASSISTANT, controller.currentPage());
        assertEquals("no page added to the stored list", null, host.pages.assistant());
        // Switched off while the wall stands on it: Home 1 takes its place.
        host.aiPage = false;
        controller.refreshPages();
        assertEquals(Arrays.asList(1), cellIds());
        assertEquals(1, on());
        assertFalse(controller.goToAssistantPage(false));
    }

    // ---- where the home press goes -------------------------------------------------------------

    @Test public void theHomePressAndTheHomeKeyGoToTheHomePressPage() {
        startWithTheAiPageAndThreeHomes();
        host.homePress = 1;
        assertTrue(controller.goToAssistantPage(false));
        controller.goHome(true);
        assertEquals("the frame shows the page before the slide, not a card", 1, host.homePage);
        assertTrue(wall.isLive(2));
        idle();
        assertEquals(2, on());
        assertTrue(controller.goToAssistantPage(false));
        assertTrue(controller.goTo("home"));
        idle();
        assertEquals(2, on());
        assertTrue(controller.goToAssistantPage(false));
        assertTrue(controller.goTo("widgets"));
        idle();
        assertEquals(2, on());
    }

    // ---- pages added and removed ---------------------------------------------------------------

    @Test public void addingAPageLeavesTheWallOnThePageItIsOn() {
        start(homes(2));
        controller.goToHomePageAt(1, false);
        assertEquals(2, on());
        host.changes.clear();
        host.pages = host.pages.add(PageKind.HOME, 1, null).pages;
        int added = host.pages.homePages().get(1).id;
        controller.refreshPages();
        assertEquals(Arrays.asList(1, added, 2), cellIds());
        assertEquals(2, on());
        assertTrue(host.changes.isEmpty());
    }

    @Test public void removingThePageTheWallIsOnHandsItToThePageOnItsLeft() {
        start(homes(3));
        controller.goToHomePageAt(1, false);
        assertEquals(2, on());
        host.pages = host.pages.remove(2).pages;
        controller.refreshPages();
        assertEquals(1, on());
        assertTrue(wall.isLive(1));
        assertEquals(0, host.homePage);
    }

    @Test public void removingTheNeighbourOfThePageArrivingMidSlideKeepsTheArrival() {
        startWithTheAiPageAndThreeHomes();
        assertTrue(controller.goToAssistantPage(false));
        assertTrue(controller.goTo("right"));
        assertTrue(wall.isMoving());
        host.pages = host.pages.remove(2).pages;
        controller.refreshPages();
        idle();
        assertEquals(1, on());
        assertEquals(Arrays.asList(AI, 1, 3), cellIds());
        assertTrue(wall.isLive(1));
    }

    // ---- the layout --------------------------------------------------------------------------

    @Test public void eachPageStandsAtItsCellTheBoundOneLiveAndTheOthersAsCards() {
        startWithTheAiPageAndThreeHomes();
        assertTrue(controller.goToAssistantPage(false));
        layOut(wall);
        assertEquals("Home 1 one cell right", WIDTH, widgets.getTranslationX(), 0.5f);
        assertEquals(1, wall.boundPageId(PageKind.HOME));
        PageCardView card = wall.cardOf(3);
        assertNotNull(card);
        assertEquals(3f * WIDTH, card.getTranslationX(), 0.5f);
        assertFalse(wall.isLive(3));
    }

    // ---- the far jump's stand-off never outlives its slide (ADR 0015) -------------

    /** From Home 3 to the AI page, two pages between, mid-slide. */
    private void farJumpToTheAiPageMidSlide() {
        startWithTheAiPageAndThreeHomes();
        assertTrue(controller.goToHomePageAt(2, false));
        idle();
        assertEquals(3, on());
        assertTrue(controller.goToAssistantPage(true));
        assertTrue(wall.isMoving());
    }

    /** At rest on the AI page, every cell at its own distance: Home 3's frame is three cells off. */
    private void assertRestingAtDistances() {
        assertEquals(AI, on());
        assertEquals(0f, wall.offsetPx(), 0.5f);
        assertFalse(wall.isMoving());
        assertEquals(0f, controller.assistantView().getTranslationX(), 0.5f);
        assertEquals(3f * WIDTH, widgets.getTranslationX(), 0.5f);
    }

    @Test public void aFarJumpSlidesOneWidthWithThePageItLeftWhereItWas() {
        farJumpToTheAiPageMidSlide();
        // One width, not three: the page left stands where it was as the slide starts.
        assertEquals(-WIDTH, wall.offsetPx(), 0.5f);
        assertEquals(0f, widgets.getTranslationX(), 0.5f);
        idle();
        assertRestingAtDistances();
        swipe(-600f);
        assertEquals("the page beside it, not the one the jump left", 1, on());
    }

    @Test public void aFarJumpCaughtByAFingerAndCancelledRestsAtTheDistances() {
        farJumpToTheAiPageMidSlide();
        wall.beginPlainDrag();
        wall.cancelDrag();
        idle();
        assertRestingAtDistances();
        swipe(-600f);
        assertEquals(1, on());
    }

    @Test public void aChangedListMidFarJumpDropsTheStandOff() {
        farJumpToTheAiPageMidSlide();
        host.pages = host.pages.add(PageKind.HOME, WallPages.END, null).pages;
        controller.refreshPages();
        assertEquals("the cells between come into the rest of the slide",
            wall.offsetPx() + 3f * WIDTH, widgets.getTranslationX(), 0.5f);
        idle();
        assertRestingAtDistances();
    }

    @Test public void aReducedMotionFarJumpRestsAtTheDistances() {
        startWithTheAiPageAndThreeHomes();
        host.reduced = true;
        controller.refreshPages();
        assertTrue(controller.goToHomePageAt(2, true));
        assertTrue(controller.goToAssistantPage(true));
        assertRestingAtDistances();
    }

    /** The chrome travels between the two pages the slide shows, not the ones the jump passes. */
    @Test public void aFarJumpReadsThePageItLeftBesideTheOneItGoesTo() {
        startWithTheAiPageAndThreeHomes();
        assertTrue(controller.goToAssistantPage(false));
        assertTrue(controller.goToHomePageAt(1, true));
        assertTrue(wall.isMoving());
        assertEquals(2, controller.currentCellIndex());
        assertEquals(PageKind.ASSISTANT, controller.slideCellKinds().get(1));
        assertEquals(PageKind.HOME, controller.cellKinds().get(1));
        idle();
        assertEquals(controller.cellKinds(), controller.slideCellKinds());
    }

    // ---- binding is the landing's ----------------------------------------------------------

    @Test public void theAiPagesNeighbourBindsTheFrameOnlyOnLanding() {
        startWithTheAiPageAndThreeHomes();
        assertTrue(controller.goToHomePageAt(1, false));
        assertTrue(controller.goToAssistantPage(false));
        assertTrue(controller.goTo("right"));
        assertTrue(wall.isMoving());
        assertEquals("the frame stays on the page it was on", 2, wall.boundPageId(PageKind.HOME));
        assertEquals(1, host.homePage);
        assertFalse("the arriving page shows its still", wall.isLive(1));
        assertNotNull(wall.cardOf(1));
        idle();
        assertEquals(1, on());
        assertTrue(wall.isLive(1));
        assertEquals(0, host.homePage);
    }

    @Test public void aSlideCaughtByADragThatRestsOnThePageItLeftLeavesTheBindings() {
        startWithTheAiPageAndThreeHomes();
        assertTrue(controller.goToHomePageAt(1, false));
        assertTrue(controller.goToAssistantPage(false));
        assertTrue(controller.goTo("right"));
        assertTrue(wall.isMoving());
        swipe(600f);
        assertEquals(AI, on());
        assertEquals(2, wall.boundPageId(PageKind.HOME));
        assertEquals(1, host.homePage);
        assertTrue(wall.isLive(2));
    }
}
