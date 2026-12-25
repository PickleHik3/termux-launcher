package com.termux.app.glass;

import static org.junit.Assert.assertEquals;
import static org.robolectric.Shadows.shadowOf;

import android.app.Activity;
import android.os.Build;
import android.os.Looper;
import android.view.View;
import android.widget.FrameLayout;

import androidx.annotation.NonNull;

import com.termux.app.window.FramePipeline;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.time.Duration;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/**
 * With Live blur on over a still wallpaper, glass that follows what is beneath it draws the stored
 * frame (the parity route, no Live slot) while only the wallpaper is there, and goes live as soon
 * as other glass stands where its blur reads or a scene plays: coming in is seen at the next frame,
 * leaving at rest.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.S, qualifiers = "w800dp-h800dp-mdpi")
public class GlassServiceBeneathTest {

    private static final int BLUR = 20;

    private FrameLayout root;
    private GlassService glass;
    /** What the fake core says each surface records beneath it. */
    private final Map<View, Set<View>> beneath = new HashMap<>();
    private boolean wallMoving;

    @Before
    public void setUp() {
        Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        root = new FrameLayout(activity);
        activity.setContentView(root);
        // A real pipeline on the window: glass coming in is looked for by the glass commit, armed
        // before each drawn frame while a surface is on the stored frame.
        FramePipeline frames = new FramePipeline();
        frames.attach(activity.getWindow().getDecorView());
        glass = new GlassService(frames);
        GlassService.install(activity.getWindow().getDecorView(), glass);
        glass.setLiveOn(true);
        glass.setGroundStill(true);
        glass.setLiveCore(new GlassService.LiveCore() {
            @Override public boolean commitLive() {
                return false;
            }

            @Override public boolean recordsBeneath(@NonNull View surface, @NonNull View view) {
                Set<View> under = beneath.get(surface);
                return under != null && under.contains(view);
            }

            @Override public boolean moving() {
                return wallMoving;
            }
        });
    }

    private View surface(String element, int priority, int left, int top, int width, int height) {
        View view = new View(root.getContext());
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(width, height);
        lp.leftMargin = left;
        lp.topMargin = top;
        root.addView(view, lp);
        glass.register(new GlassEntry(element, view, GlassKind.LIVE, priority), null);
        return view;
    }

    /** The Dock along the bottom, following what is beneath it. */
    private View dock() {
        View dock = surface("dock", GlassEntry.PRIORITY_DOCK, 0, 700, 800, 100);
        route("dock", GlassRegistry.Routing.followingBeneath(GlassRoute.EFFECT, 80_000L, true,
            GlassRegistry.Routing.NO_GROUP, BLUR));
        return dock;
    }

    private final Map<String, GlassRegistry.Routing> routes = new HashMap<>();

    private void route(String element, GlassRegistry.Routing routing) {
        routes.put(element, routing);
        glass.setRoutes("test", new HashMap<>(routes));
    }

    /** {@code under} is drawn beneath {@code surface}. */
    private void under(View surface, View under) {
        beneath.computeIfAbsent(surface, k -> new HashSet<>()).add(under);
    }

    /** Lays the window out and lets it stand {@code ms}. */
    private void rest(long ms) {
        root.measure(View.MeasureSpec.makeMeasureSpec(800, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(800, View.MeasureSpec.EXACTLY));
        root.layout(0, 0, 800, 800);
        root.getViewTreeObserver().dispatchOnGlobalLayout();
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(ms));
    }

    private void rest() {
        rest(GlassRoutePolicy.QUIET_MS);
    }

    /** Lets the window stand {@code ms} more, with nothing laid out. */
    private void stand(long ms) {
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(ms));
    }

    @Test
    public void overTheWallpaperAloneTheDockDrawsTheStoredFrameOnceTheWindowRests() {
        dock();
        rest(GlassRoutePolicy.QUIET_MS - 1);
        assertEquals("not looked at before the window rests", GlassRoute.EFFECT, glass.route("dock"));
        stand(1);
        assertEquals(GlassRoute.PARITY, glass.route("dock"));
        assertEquals(GlassKind.LIVE, glass.granted("dock"));
        assertEquals("no Live slot taken", 0, glass.effectAreaPx());
    }

    @Test
    public void aFloatLeftWhereTheDocksBlurReadsMakesItLiveAndItsLeavingStoredAgain() {
        View dock = dock();
        // Ending just above the Dock, inside its blur's reach.
        View pane = surface("float", GlassEntry.PRIORITY_FLOAT, 100, 300, 300, 400 - BLUR / 2);
        under(dock, pane);
        rest();
        assertEquals(GlassRoute.EFFECT, glass.route("dock"));

        // Dragged up, out of the blur's reach.
        ((FrameLayout.LayoutParams) pane.getLayoutParams()).topMargin = 300 - BLUR;
        pane.requestLayout();
        rest();
        assertEquals(GlassRoute.PARITY, glass.route("dock"));
    }

    @Test
    public void aFloatDraggedIntoTheDocksReachMakesItLiveAtTheNextFrameNotAtRest() {
        View dock = dock();
        View pane = surface("float", GlassEntry.PRIORITY_FLOAT, 100, 100, 300, 300);
        under(dock, pane);
        rest();
        assertEquals(GlassRoute.PARITY, glass.route("dock"));
        // The frame that rest booked is drawn: the next one is asked by nothing but the drag.
        root.getViewTreeObserver().dispatchOnPreDraw();
        shadowOf(Looper.getMainLooper()).idle();

        // Dragged down by translation (no layout, as a drag moves it), into the blur's reach.
        pane.setTranslationY(700 - BLUR / 2 - 400);
        root.getViewTreeObserver().dispatchOnPreDraw();
        shadowOf(Looper.getMainLooper()).idle();
        assertEquals("live at the frame it enters, mid-gesture", GlassRoute.EFFECT, glass.route("dock"));
    }

    /** Full screen takes the Dock away and gives it back: it comes back as it went. */
    @Test
    public void aDockThatWasHiddenComesBackOnTheStoredFrameTillGlassReachesIt() {
        View dock = dock();
        View pane = surface("pane", GlassEntry.PRIORITY_TILE, 0, 0, 800, 700 - BLUR);
        under(dock, pane);
        rest();
        assertEquals(GlassRoute.PARITY, glass.route("dock"));

        dock.setVisibility(View.INVISIBLE);
        rest();
        dock.setVisibility(View.VISIBLE);
        root.getViewTreeObserver().dispatchOnPreDraw();
        shadowOf(Looper.getMainLooper()).idle();
        assertEquals("nothing beneath it", GlassRoute.PARITY, glass.route("dock"));

        dock.setVisibility(View.INVISIBLE);
        rest();
        pane.setTranslationY(BLUR);
        dock.setVisibility(View.VISIBLE);
        root.getViewTreeObserver().dispatchOnPreDraw();
        shadowOf(Looper.getMainLooper()).idle();
        assertEquals("the pane reaches it now", GlassRoute.EFFECT, glass.route("dock"));
    }

    /** A pane on its way is shown in a box smaller than it is laid out: only that box is there to see. */
    @Test
    public void aPaneShownShortOfTheDockLeavesItOnTheStoredFrameHoweverTallItIsLaidOut() {
        View dock = dock();
        int[] shown = {300};
        View pane = new BoxedView(root.getContext(), shown);
        root.addView(pane, new FrameLayout.LayoutParams(800, 600));
        glass.register(new GlassEntry("pane", pane, GlassKind.LIVE, GlassEntry.PRIORITY_TILE), null);
        under(dock, pane);
        rest();
        assertEquals(GlassRoute.PARITY, glass.route("dock"));

        // Moved down, it is laid out behind the Dock and shown to end above it.
        pane.setTranslationY(350);
        root.getViewTreeObserver().dispatchOnPreDraw();
        shadowOf(Looper.getMainLooper()).idle();
        assertEquals("nothing of it shows there", GlassRoute.PARITY, glass.route("dock"));

        shown[0] = 700 - BLUR / 2 - 350;
        root.getViewTreeObserver().dispatchOnPreDraw();
        shadowOf(Looper.getMainLooper()).idle();
        assertEquals("grown into the blur's reach", GlassRoute.EFFECT, glass.route("dock"));
    }

    private static final class BoxedView extends View implements GlassService.ShownBox {
        private final int[] shown;

        BoxedView(android.content.Context context, int[] shown) {
            super(context);
            this.shown = shown;
        }

        @Override public int shownWidthPx() {
            return getWidth();
        }

        @Override public int shownHeightPx() {
            return shown[0];
        }
    }

    @Test
    public void glassOffTheScreenBesideTheDockLeavesItOnTheStoredFrame() {
        View dock = dock();
        // A window on the place beside, one screen over: inside the Dock's blur reach past the
        // screen's edge, where nothing is drawn.
        View tile = surface("tile", GlassEntry.PRIORITY_TILE, 800 + BLUR / 2, 0, 800, 800);
        under(dock, tile);
        rest();
        assertEquals(GlassRoute.PARITY, glass.route("dock"));
    }

    @Test
    public void glassDrawnOverTheDockLeavesItOnTheStoredFrame() {
        dock();
        // A sheet over the Dock: in its blur's reach, but drawn above it, not beneath.
        surface("sheet", GlassEntry.PRIORITY_DOCK, 0, 600, 800, 200);
        rest();
        assertEquals(GlassRoute.PARITY, glass.route("dock"));
    }

    @Test
    public void overAPlayingSceneTheDockStaysLive() {
        dock();
        rest();
        glass.setGroundStill(false);
        assertEquals("live as soon as the scene goes up", GlassRoute.EFFECT, glass.route("dock"));
        glass.setGroundStill(true);
        assertEquals(GlassRoute.PARITY, glass.route("dock"));
    }

    @Test
    public void whileTheWallMovesNoRouteChangesTillItRests() {
        View dock = dock();
        rest();
        View pane = surface("float", GlassEntry.PRIORITY_FLOAT, 100, 300, 300, 400);
        under(dock, pane);
        wallMoving = true;
        rest(3 * GlassRoutePolicy.QUIET_MS);
        assertEquals(GlassRoute.PARITY, glass.route("dock"));
        wallMoving = false;
        rest();
        assertEquals(GlassRoute.EFFECT, glass.route("dock"));
    }

    @Test
    public void glassThatDoesNotFollowWhatIsBeneathKeepsItsOwnRoute() {
        surface("palette", GlassEntry.PRIORITY_DOCK, 0, 0, 800, 400);
        route("palette", new GlassRegistry.Routing(GlassRoute.EFFECT, 320_000L, true));
        rest();
        assertEquals(GlassRoute.EFFECT, glass.route("palette"));
    }

    @Test
    public void theLayoutsOfAWindowHandedOnNoLongerTellTheServiceBefore() {
        View dock = dock();
        under(dock, surface("card", GlassEntry.PRIORITY_DOCK, 0, 700, 800, 100));
        rest();
        assertEquals(GlassRoute.EFFECT, glass.route("dock"));
        // recreate() keeps the window: the next activity installs its own service in it.
        GlassService.install(root.getRootView(), new GlassService(null));
        beneath.clear();
        rest();
        assertEquals("the replaced service still looks at the window", GlassRoute.EFFECT, glass.route("dock"));
    }
}
