package com.termux.app.place;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import androidx.annotation.NonNull;

import com.termux.app.chrome.Dress;
import com.termux.app.chrome.DressResolver;
import com.termux.app.dock.DockStyle;
import com.termux.app.page.PageKind;
import com.termux.app.place.PlaceChromeTravel.Frame;
import com.termux.app.place.PlaceChromeTravel.Rest;
import com.termux.app.place.PlaceLayout.Edge;
import com.termux.app.wall.PageRef;
import com.termux.shared.termux.settings.preferences.TermuxAppSharedPreferences.LayoutStyle;

import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/**
 * One crossing of the seam between Home and the Terminal, read as frame sequences through the
 * crossing's own interface, the way the activity drives it: begin on the first frame that reaches
 * the other half, one frame call per wall frame (the arrangement stood and the bar ridden where the
 * answers say), land and end at settle. Each case is what the chrome did before the crossing was
 * one module (#94): slow, fast, and reversed mid-way.
 */
public class SeamCrossingTest {

    private static final float EPSILON = 1e-4f;
    private static final int WIDTH = 1000;
    /** A slow drag's step: one frame per 2% of the way. */
    private static final float SLOW = 0.02f;
    /** The steepest the look's curve climbs per unit of the wall's way (a smoothstep over SeamFade's stretch). */
    private static final float MAX_CURVE_SLOPE = 1.5f / (SeamFade.END - SeamFade.START);


    /** Home and the Terminal's window beside it: the two halves of the wall. */
    private static final List<PageKind> ROW =
        Arrays.asList(PageKind.HOME, PageKind.TERMINAL);

    /** The one Style, Corners and Margin both halves wear, a Home layout of its own too (#84). */
    private static final WallShape SHAPE = WallShape.of(LayoutStyle.DOCKED, 12, 8);

    /** Both directions across the seam: from the window, and from Home. */
    private static final PageKind[] BOTH = {PageKind.TERMINAL, PageKind.HOME};

    // ---- Layouts ----

    private static PlaceLayout layout(Map<Element, Slot> slots) {
        Map<Element, Slot> all = new EnumMap<>(Element.class);
        for (Element element : Element.values())
            all.put(element, Slot.on(Edge.BOTTOM, element).withHidden(true));
        all.putAll(slots);
        return new PlaceLayout(all, PlaceLayout.KeyboardMode.RESIZE,
            PlaceLayout.KeyboardForm.DOCKED, 4, 4);
    }

    /** The shipped Terminal: the bar on top, apps and index on the bottom. */
    private static PlaceLayout window() {
        Map<Element, Slot> slots = new EnumMap<>(Element.class);
        slots.put(Element.STATUS, Slot.on(Edge.TOP, Element.STATUS));
        slots.put(Element.APPS, Slot.on(Edge.BOTTOM, Element.APPS));
        slots.put(Element.AZ, Slot.on(Edge.BOTTOM, Element.AZ));
        return layout(slots);
    }

    /** Home on the one layout: the window's, the bar worn too (#90). */
    private static PlaceLayout home() {
        return window();
    }

    /** Home with a layout of its own that puts the bar away: the pinned apps and the index. */
    private static PlaceLayout homeWithoutBar() {
        return home().withSlot(Element.STATUS, Slot.on(Edge.TOP, Element.STATUS).withHidden(true));
    }

    /** The minimal layout a window wears with minimal mode on: the bar and the apps alone. */
    private static PlaceLayout minimalWindow() {
        Map<Element, Slot> slots = new EnumMap<>(Element.class);
        slots.put(Element.STATUS, Slot.on(Edge.TOP, Element.STATUS));
        slots.put(Element.APPS, Slot.on(Edge.BOTTOM, Element.APPS));
        return layout(slots);
    }

    // ---- Dresses, as the resolver answers them ----

    /** The Home page in front's own layout: what the old Home layout switch stood for. */
    private static final LayoutVariant HOME_PAGE =
        LayoutVariant.HOME;

    private static final class Stored implements DressResolver.Source {
        boolean minimal;
        boolean homeLayout;
        final java.util.Map<LayoutVariant, DockStyle> designs = new java.util.HashMap<>();
        final java.util.Map<LayoutVariant, Boolean> searchFields = new java.util.HashMap<>();

        Stored() {
            for (LayoutVariant variant : LayoutVariant.values()) {
                designs.put(variant, DockStyle.GLASS_TRAY);
                searchFields.put(variant, false);
            }
        }

        @Override public boolean minimal() { return minimal; }
        // homeLayout: the Home page in front (id 2) holds a page layout of its own.
        @Override public int pageIdOf(@NonNull PageKind page) {
            return page == PageKind.HOME ? 2 : 1;
        }
        @NonNull @Override public DockStyle dockDesign(@NonNull LayoutVariant variant) {
            return designs.getOrDefault(variant, DockStyle.GLASS_TRAY);
        }
        @Override public boolean searchField(@NonNull LayoutVariant variant) {
            return searchFields.getOrDefault(variant, false);
        }
        @Override public boolean drawerTile(@NonNull LayoutVariant variant) { return false; }
        @Override public boolean shows(@NonNull com.termux.app.page.PageKind kind,
                                       @NonNull Element element) {
            return true;
        }
        @NonNull @Override public WallShape shape() {
            // Linked: the preferences answer the Terminal's on either half.
            return SHAPE;
        }
        /** Home's own Margin, held per kind; null: the Terminal's. */
        @androidx.annotation.Nullable WallShape homeShape;
        @NonNull @Override public WallShape shape(
                @NonNull com.termux.app.page.PageKind kind) {
            return kind == com.termux.app.page.PageKind.HOME && homeShape != null
                ? homeShape : SHAPE;
        }
    }

    /** Each layout's sizes as a test sets them: the minimal layout's dock is shorter. */
    private static SeamDress.StackDress stackOf(@NonNull Dress dress) {
        float dock = dress.layout() == LayoutVariant.MINIMAL ? 0.8f : 1f;
        return SeamDress.StackDress.of(dress.shape(), dock, 1f, 0);
    }

    private static SeamCrossing.Endpoint half(@NonNull DressResolver dresses, @NonNull PageKind page,
                                          @NonNull PlaceLayout layout, boolean keyboardUp) {
        Dress dress = dresses.dressOf(page);
        return SeamCrossing.Endpoint.of(PageRef.of(page), dress, layout, stackOf(dress), keyboardUp);
    }

    // ---- The drive: the activity's frame protocol ----

    /** What one frame answered, copied out of the crossing's reused answers. */
    private static final class Step {
        float fraction, progress, dockReveal, keyboardReveal, frameKeyboardReveal;
        float fieldShare;
        float endShare;
        boolean active, rowsSink, relayout, restyle, restyleShape, bandsMoved;
        PageKind stackDressPage;
        PlaceLayout layout;
    }

    private static final class Drive {
        final SeamCrossing crossing = new SeamCrossing();
        final PageKind committed;
        final SeamCrossing.Endpoint here, there;
        final SeamCrossing.Stage stage;
        final PlaceChromeTravel.States states;
        final List<Step> steps = new ArrayList<>();
        int begins;

        Drive(@NonNull SeamCrossing.Endpoint here, @NonNull SeamCrossing.Endpoint there,
              @NonNull SeamCrossing.Stage stage) {
            this.here = here;
            this.there = there;
            this.stage = stage;
            this.committed = here.page.kind;
            boolean hereKeyboard = here.keyboardUp, thereKeyboard = there.keyboardUp;
            this.states = place -> new Rest(place == committed ? hereKeyboard : thereKeyboard,
                false, true);
        }

        /** The frame {@code fraction} of the way from the committed page to the other half. */
        Frame frameAt(float fraction) {
            float offset = committed == PageKind.HOME ? -fraction * WIDTH : fraction * WIDTH;
            return PlaceChromeTravel.at(ROW, committed, offset, WIDTH, states);
        }

        Step step(float fraction) {
            Frame frame = frameAt(fraction);
            PageKind other = SeamTravel.otherHalfPage(frame, committed);
            if (other != null && other != crossing.other()) {
                begins++;
                crossing.begin(here, there, stage);
            }
            SeamCrossing.Answers answers = crossing.frame(frame, true, false, false);
            if (answers.relayout()) crossing.standLayout();
            Step step = new Step();
            step.fraction = fraction;
            step.active = crossing.other() != null;
            step.progress = SeamTravel.otherHalfProgress(frame, committed);
            step.dockReveal = answers.dockReveal();
            step.keyboardReveal = answers.keyboardReveal();
            step.frameKeyboardReveal = frame.keyboardReveal;
            step.endShare = answers.endShare();
            step.rowsSink = answers.rowsSink(100);
            step.relayout = answers.relayout();
            step.restyle = answers.restyle();
            step.restyleShape = answers.restyleShape();
            step.bandsMoved = answers.bandsMoved();
            step.stackDressPage = crossing.stackDressPage();
            step.layout = crossing.layout();
            step.fieldShare = crossing.searchFieldShare(here.dress.searchField() ? 1f : 0f);
            steps.add(step);
            return step;
        }

        Drive run(float... fractions) {
            for (float fraction : fractions) step(fraction);
            return this;
        }

        Drive slow(float from, float to) {
            int n = Math.round(Math.abs(to - from) / SLOW);
            for (int i = 0; i <= n; i++) step(from + (to - from) * i / n);
            return this;
        }

        int count(java.util.function.Predicate<Step> test) {
            int n = 0;
            for (Step step : steps) if (test.test(step)) n++;
            return n;
        }

        Step firstActive() {
            for (Step step : steps) if (step.active) return step;
            throw new AssertionError("the drive never reached the other half");
        }

        Step last() {
            return steps.get(steps.size() - 1);
        }

        /** The Terminal's end of a crossing that started on Home or not. */
        SeamCrossing.Endpoint window(boolean fromHome) {
            return fromHome ? there : here;
        }

        /** Home's end of it. */
        SeamCrossing.Endpoint home(boolean fromHome) {
            return fromHome ? here : there;
        }
    }

    private static Drive drive(@NonNull Stored stored, @NonNull PageKind from,
                               @NonNull PlaceLayout fromLayout, boolean fromKeyboard,
                               @NonNull PageKind to, @NonNull PlaceLayout toLayout,
                               boolean toKeyboard) {
        DressResolver dresses = new DressResolver(stored);
        return new Drive(half(dresses, from, fromLayout, fromKeyboard),
            half(dresses, to, toLayout, toKeyboard),
            SeamCrossing.Stage.of(true));
    }

    // ---- (a) Equal dresses: Home on the one layout ----

    private static Drive oneLayout(@NonNull PageKind from) {
        Stored stored = new Stored();
        return from == PageKind.HOME
            ? drive(stored, PageKind.HOME, home(), false, PageKind.TERMINAL, window(),
                false)
            : drive(stored, PageKind.TERMINAL, window(), false, PageKind.HOME, home(),
                false);
    }

    /**
     * Halves whose rows differ and stand them both keep the stack as it stands to the landing:
     * nothing is laid out, dressed or sunk on the way, the rows stay whole and the keyboard
     * follows the frame's own reveal.
     */
    private static void assertNothingStandsMidWay(@NonNull Drive drive) {
        for (Step step : drive.steps) {
            assertFalse("nothing to lay out at " + step.fraction, step.relayout);
            assertFalse("nothing to dress at " + step.fraction, step.restyle);
            assertFalse("nothing sinks at " + step.fraction, step.rowsSink);
            assertNull(step.layout);
            assertNull(step.stackDressPage);
            assertEquals("the rows stay whole at " + step.fraction, 1f, step.dockReveal, EPSILON);
            assertEquals("the keyboard keeps its own travel at " + step.fraction,
                step.frameKeyboardReveal, step.keyboardReveal, EPSILON);
        }
    }

    /**
     * The one layout with its bottom rows in another order, outermost first: the window's, and
     * Home's less the extra keys.
     */
    private static PlaceLayout windowStacking(Element... outermostFirst) {
        PlaceLayout layout = window();
        for (int order = 0; order < outermostFirst.length; order++) {
            Element element = outermostFirst[order];
            layout = layout.withSlot(element, Slot.on(Edge.BOTTOM, element).withOrder(order));
        }
        return layout;
    }

    private static PlaceLayout homeOf(@NonNull PlaceLayout window) {
        return window;
    }

    // ---- (b) Home's own layout on: the sizes and the shape linked to the shared layout (#84) ----
    //
    // A Home layout of its own differs from the shared one only in which rows it stands, their
    // order and edge, its Dock design and its toggles: the stack's dress (Style, Corners, Margin,
    // the dock's and the keyboard's sizes) is one on both halves. So the rows cross by how they
    // differ, a swap while they are hidden, a fold or nothing, and the stack is never dressed
    // again mid-slide; a Dock design crosses by its bands, which follow the page.



    /** Home's own layout with the index put away: only the window stands the A-Z row. */
    private static Stored homeLayoutOn() {
        Stored stored = new Stored();
        stored.homeLayout = true;
        return stored;
    }

    /** Home's own layout with the pinned apps put away: the index alone on its dock. */
    private static PlaceLayout homeWithoutApps() {
        return home().withSlot(Element.APPS, Slot.on(Edge.BOTTOM, Element.APPS).withHidden(true));
    }

    private static PlaceLayout homeWithoutAz() {
        return home().withSlot(Element.AZ, Slot.on(Edge.BOTTOM, Element.AZ).withHidden(true));
    }

    /** A crossing between the window and Home's own {@code homeLayout}, from {@code from}. */
    private static Drive homeOwn(@NonNull Stored stored, @NonNull PageKind from,
                                 @NonNull PlaceLayout homeLayout, boolean windowKeyboard) {
        return from == PageKind.HOME
            ? drive(stored, PageKind.HOME, homeLayout, false, PageKind.TERMINAL,
                window(), windowKeyboard)
            : drive(stored, PageKind.TERMINAL, window(), windowKeyboard, PageKind.HOME,
                homeLayout, false);
    }




    /** The bands and the Search field the other half rests with, drawn by the last frame. */
    private static void assertBandsLandOnTheOtherHalfsRest(@NonNull Drive drive) {
        Step last = drive.last();
        assertEquals(1f, last.progress, EPSILON);
        assertEquals("all of the rows showing", 1f, last.dockReveal, EPSILON);
        assertEquals("the Search field as the other half rests",
            drive.there.dress.searchField() ? 1f : 0f, last.fieldShare, EPSILON);
        assertEquals("the stack is dressed alike on both halves", drive.here.stack,
            drive.there.stack);
    }

    @Test
    public void homesOwnWithoutTheAppsRowKeepsTheStackToTheLandingBothWays() {
        // The rows differ and both halves stand them: they swap at the landing, not on the way.
        for (PageKind from : BOTH) {
            Drive drive = homeOwn(homeLayoutOn(), from, homeWithoutApps(), false).slow(0f, 1f);
            assertNothingStandsMidWay(drive);
            assertBandsLandOnTheOtherHalfsRest(drive);
            SeamCrossing.Landing landing = drive.crossing.land();
            assertFalse("the rows are laid out by the landing's own pass", landing.laidOut());
            drive.crossing.end();
            assertFalse(landing.redressesBack(PageKind.TERMINAL));
            assertFalse(landing.redressesBack(PageKind.HOME));
        }
    }

    @Test
    public void homesOwnWithoutTheAppsRowAndTheWindowsKeyboardSinkNothing() {
        for (PageKind from : BOTH) {
            Drive drive = homeOwn(homeLayoutOn(), from, homeWithoutApps(), true).slow(0f, 1f);
            assertNothingStandsMidWay(drive);
            assertBandsLandOnTheOtherHalfsRest(drive);
        }
    }

    @Test
    public void homesOwnWithoutTheAppsRowReversedMidWayComesBackAsItLeft() {
        for (PageKind from : BOTH) {
            Drive drive = homeOwn(homeLayoutOn(), from, homeWithoutApps(), false)
                .slow(0f, 0.7f).slow(0.7f, 0f);
            assertNothingStandsMidWay(drive);
            assertNull(drive.last().layout);
            assertNull(drive.last().stackDressPage);
            assertEquals(1f, drive.last().dockReveal, EPSILON);
            SeamCrossing.Landing landing = drive.crossing.land();
            assertFalse(landing.laidOut());
            drive.crossing.end();
            assertFalse(landing.redressesBack(from));
        }
    }

    @Test
    public void homesOwnFlingThatSkipsTheWayBackLaysNothingOutAtSettle() {
        // The drawer or reduced motion took the frames back: the settle has nothing to put back,
        // for the crossing laid nothing out and dressed nothing.
        for (PageKind from : BOTH) {
            Drive drive = homeOwn(homeLayoutOn(), from, homeWithoutApps(), false)
                .run(0f, 0.3f, 0.9f);
            assertEquals(0, drive.count(s -> s.restyle));
            SeamCrossing.Landing landing = drive.crossing.land();
            assertFalse(landing.laidOut());
            drive.crossing.end();
            assertFalse(landing.redressesBack(from));
            assertNull(drive.crossing.stackDressPage());
        }
    }

    @Test
    public void homesOwnWithoutTheAzRowKeepsTheStackToTheLandingBothWays() {
        for (PageKind from : BOTH) {
            Drive drive = homeOwn(homeLayoutOn(), from, homeWithoutAz(), false).slow(0f, 1f);
            assertNothingStandsMidWay(drive);
            assertBandsLandOnTheOtherHalfsRest(drive);
            Drive back = homeOwn(homeLayoutOn(), from, homeWithoutAz(), false)
                .slow(0f, 0.7f).slow(0.7f, 0f);
            assertNothingStandsMidWay(back);
            assertNull(back.last().layout);
        }
    }

    @Test
    public void homesOwnWithOnlyTheExtraKeysApartStandsStillAsTheSharedLayoutDoes() {
        for (PageKind from : BOTH) {
            Drive drive = homeOwn(homeLayoutOn(), from, home(), false).slow(0f, 1f);
            assertNothingStandsMidWay(drive);
            assertBandsLandOnTheOtherHalfsRest(drive);
            Drive fling = homeOwn(homeLayoutOn(), from, home(), false).run(0f, 0.3f, 0.9f, 1f);
            assertNothingStandsMidWay(fling);
            assertBandsLandOnTheOtherHalfsRest(fling);
            Drive back = homeOwn(homeLayoutOn(), from, home(), false)
                .slow(0f, 0.6f).slow(0.6f, 0f);
            assertNothingStandsMidWay(back);
        }
    }

    private static float clamp01(float value) {
        return value < 0f ? 0f : value > 1f ? 1f : value;
    }

    // ---- (c) Minimal mode on in a window ----

    @Test
    public void minimalWindowReversedMidWayComesBackDressedAsItLeft() {
        Stored stored = new Stored();
        stored.minimal = true;
        // The window's minimal layout dresses the stack apart from Home's (its sizes): the
        // stack is neither laid out nor dressed on the way, out or back.
        Drive drive = drive(stored, PageKind.TERMINAL, minimalWindow(), true,
            PageKind.HOME, home(), false).slow(0f, 0.8f).slow(0.8f, 0f);
        assertNothingStandsMidWay(drive);
        assertEquals(1f, drive.last().keyboardReveal, EPSILON);
        assertEquals(1f, drive.last().dockReveal, EPSILON);
        assertNull(drive.last().stackDressPage);
        assertFalse(drive.crossing.land().redressesBack(PageKind.HOME));
    }

    /**
     * The chrome wears one look on every page (ADR 0031): a crossing between Home and the
     * Terminal carries its end share in steps with the wall, to the landed end, for what differs
     * by page and not by look (the inks over each page's ground, the keyboard toward a page where
     * it is down); nothing is dressed again mid-slide for it.
     */
    @Test
    public void aCrossingBetweenKindsCarriesItsEndShareInSteps() {
        for (PageKind from : BOTH) {
            for (boolean comesBack : new boolean[] {false, true}) {
                Drive drive = oneLayout(from);
                drive.slow(0f, 1f);
                if (comesBack) drive.slow(1f, 0f);
                String why = "from " + from + (comesBack ? ", back" : "");
                float last = Float.NaN;
                for (Step step : drive.steps) {
                    assertFalse(why + ": nothing dressed again mid-slide", step.restyle);
                    if (!step.active) continue;
                    assertFalse(why + ": an end share", Float.isNaN(step.endShare));
                    assertEquals(why + ": in steps", 0f,
                        step.endShare * SeamCrossing.END_STEPS
                            - Math.round(step.endShare * SeamCrossing.END_STEPS), EPSILON);
                    last = step.endShare;
                }
                assertEquals(why + ": the last frame stands on the landed end", comesBack ? 0f : 1f,
                    last, EPSILON);
            }
        }
    }

    // ---- Rest ----

    @Test
    public void aFrameThatNeverReachesTheOtherHalfAnswersTheTravelsOwnReveals() {
        SeamCrossing crossing = new SeamCrossing();
        Frame frame = PlaceChromeTravel.rest(PageKind.TERMINAL, new Rest(true, false));
        SeamCrossing.Answers answers = crossing.frame(frame, true, false, false);
        assertEquals(frame.dockReveal, answers.dockReveal(), EPSILON);
        assertEquals(frame.keyboardReveal, answers.keyboardReveal(), EPSILON);
        assertFalse(answers.relayout());
        assertFalse(answers.moved());
        assertNull(crossing.layout());
        assertNull(crossing.other());
    }

    // ---- The rows the seam stands wear their own half's design ----

    /** The Terminal with the pinned apps alone along the bottom and the bar on top. */
    private static PlaceLayout appsOnlyWindow() {
        return window()
            .withSlot(Element.AZ, Slot.on(Edge.BOTTOM, Element.AZ).withHidden(true));
    }

    // ---- The dock's foot under the gesture pill ----


    /** The foot's keyboard over a drive's frames, the live keyboard up throughout. */
    private static List<Boolean> footKeyboards(@NonNull Drive drive, float... fractions) {
        List<Boolean> out = new ArrayList<>();
        Boolean previous = null;
        for (float fraction : fractions) {
            Step step = drive.step(fraction);
            boolean keyboard = drive.crossing.footKeyboardUp(true);
            // The foot is laid out by the geometry pass, which runs on the seam's relayout
            // frames: it changes only there, never on a frame of its own.
            if (previous != null && previous != keyboard)
                assertTrue("the foot changes on a relayout frame, " + fraction, step.relayout);
            if (previous != null && previous != keyboard)
                assertTrue("out of sight, " + fraction, step.dockReveal
                    <= 2f * SLOW * MAX_CURVE_SLOPE + EPSILON);
            previous = keyboard;
            out.add(keyboard);
        }
        return out;
    }

    private static float[] slowWay(float from, float to) {
        int n = Math.round(Math.abs(to - from) / SLOW);
        float[] out = new float[n + 1];
        for (int i = 0; i <= n; i++) out[i] = from + (to - from) * i / n;
        return out;
    }

    /**
     * The developer's crossing: the Terminal with its keyboard up and the pinned apps alone, Home
     * with the pinned apps and the index, keyboard down. Both stand rows, so no other rows are
     * stood on the way and the foot answers the live keyboard throughout.
     */
    private static Drive footDrive(@NonNull PageKind from) {
        Stored stored = homeLayoutOn();
        return from == PageKind.HOME
            ? drive(stored, PageKind.HOME, home(), false, PageKind.TERMINAL,
                appsOnlyWindow(), true)
            : drive(stored, PageKind.TERMINAL, appsOnlyWindow(), true, PageKind.HOME,
                home(), false);
    }

    /** A Terminal with no dock rows at all, the bar alone: Home's rows slide in over it. */
    private static PlaceLayout rowlessWindow() {
        return window()
            .withSlot(Element.APPS, Slot.on(Edge.BOTTOM, Element.APPS).withHidden(true))
            .withSlot(Element.AZ, Slot.on(Edge.BOTTOM, Element.AZ).withHidden(true));
    }

    /** The slide in: Home's rows rise over a window that stands none, keyboard down on Home. */
    private static Drive slideInDrive() {
        return drive(new Stored(), PageKind.TERMINAL, rowlessWindow(), false,
            PageKind.HOME, home(), false);
    }

    @Test
    public void theFootAnswersTheLiveKeyboardThroughoutWhenNoRowsAreStood() {
        for (PageKind from : BOTH) {
            Drive drive = footDrive(from);
            List<Boolean> keyboards = footKeyboards(drive, slowWay(0f, 1f));
            assertSame(SeamTravel.DockPlan.NONE,
                SeamTravel.dockPlan(drive.here.layout, drive.there.layout));
            for (int i = 0; i < keyboards.size(); i++) assertTrue("at " + i, keyboards.get(i));
            // The settle reads the live keyboard, as it is then, and finds nothing held.
            drive.crossing.land(across(from));
            assertFalse(drive.crossing.footKeyboardUp(false));
            assertTrue(drive.crossing.footKeyboardUp(true));
            drive.crossing.end();
        }
    }

    private static PageKind across(PageKind page) {
        return page == PageKind.HOME ? PageKind.TERMINAL : PageKind.HOME;
    }

    @Test
    public void aSlideInStandsTheFootOfTheArrivingHalfFromItsFirstFrame() {
        Drive drive = slideInDrive();
        List<Boolean> keyboards = footKeyboards(drive, slowWay(0f, 1f));
        assertSame(SeamTravel.DockPlan.SLIDE_IN,
            SeamTravel.dockPlan(drive.here.layout, drive.there.layout));
        assertTrue("short of the other half the live keyboard answers", keyboards.get(0));
        assertFalse("Home's rows own the foot by the end", keyboards.get(keyboards.size() - 1));
        // Parity: the settle on Home reads the live keyboard, down there, and finds the same.
        boolean travelled = keyboards.get(keyboards.size() - 1);
        drive.crossing.land();
        assertEquals(travelled, drive.crossing.footKeyboardUp(drive.there.keyboardUp));
        drive.crossing.end();
    }

    @Test
    public void aSlideInThatFallsBackPutsTheFootBackWithTheCommittedRows() {
        Drive drive = slideInDrive();
        float[] out = slowWay(0f, 0.7f);
        float[] back = slowWay(0.7f, 0f);
        float[] way = new float[out.length + back.length + 1];
        System.arraycopy(out, 0, way, 0, out.length);
        System.arraycopy(back, 0, way, out.length, back.length);
        way[way.length - 1] = 0f;
        List<Boolean> keyboards = footKeyboards(drive, way);
        assertTrue("Home's rows had it on the way", keyboards.contains(false));
        assertTrue("the live keyboard again", keyboards.get(keyboards.size() - 1));
        drive.crossing.land();
        assertTrue(drive.crossing.footKeyboardUp(true));
        drive.crossing.end();
    }

    /**
     * Pong round 12: the crossing landed on Home and ended, and the settle's first geometry pass
     * still read the Terminal's keyboard up, so the foot dropped for a pass before the keyboard's
     * state caught up. The travelled answer holds through the landing until the live keyboard
     * agrees, for a few passes at most.
     */
    @Test
    public void theFootHoldsThroughTheLandingUntilTheKeyboardStateLands() {
        Drive drive = slideInDrive();
        List<Boolean> keyboards = footKeyboards(drive, slowWay(0f, 1f));
        boolean travelled = keyboards.get(keyboards.size() - 1);
        assertFalse(travelled);
        drive.crossing.land(PageKind.HOME);
        // Landed, then ended: the page's commit has run, the keyboard has not yet gone.
        assertEquals("through the commit", travelled, drive.crossing.footKeyboardUp(true));
        drive.crossing.end();
        assertEquals("crossing just ended, keyboard state not yet committed", travelled,
            drive.crossing.footKeyboardUp(true));
        // The keyboard's state lands: the live answer, the same, and the hold is gone.
        assertEquals(travelled, drive.crossing.footKeyboardUp(false));
        assertTrue("nothing held after", drive.crossing.footKeyboardUp(true));
    }

    @Test
    public void aKeyboardThatNeverLandsGivesTheFootBackAfterAFewPasses() {
        Drive drive = slideInDrive();
        footKeyboards(drive, slowWay(0f, 1f));
        drive.crossing.land(PageKind.HOME);
        drive.crossing.end();
        for (int i = 0; i < SeamCrossing.LANDED_FOOT_READS; i++)
            assertFalse("held, pass " + i, drive.crossing.footKeyboardUp(true));
        assertTrue("the fail-safe lets go", drive.crossing.footKeyboardUp(true));
    }

    @Test
    public void aSlideThatFallsBackHoldsNothingAtItsLanding() {
        Drive drive = slideInDrive();
        footKeyboards(drive, slowWay(0f, 0.7f));
        footKeyboards(drive, slowWay(0.7f, 0.6f));
        // The wall went back to the Terminal without a frame under the swap to undo it.
        drive.crossing.land(PageKind.TERMINAL);
        drive.crossing.end();
        assertTrue(drive.crossing.footKeyboardUp(true));
    }

    @Test
    public void atRestTheLiveKeyboardAnswers() {
        SeamCrossing crossing = new SeamCrossing();
        assertTrue(crossing.footKeyboardUp(true));
        assertFalse(crossing.footKeyboardUp(false));
    }

    // ---- Between two Home pages (#173 slice E) ----

    private static final PageRef HOME_2 = PageRef.of(PageKind.HOME, 2);
    private static final PageRef HOME_3 = PageRef.of(PageKind.HOME, 3);

    /** A Home page's end, on the one dress both pages wear. */
    private static SeamCrossing.Endpoint homePage(@NonNull Stored stored, @NonNull PageRef page,
                                                  @NonNull PlaceLayout layout) {
        Dress dress = new DressResolver(stored).dressOf(PageKind.HOME);
        return SeamCrossing.Endpoint.of(page, dress, layout, stackOf(dress), false);
    }

    /** Home's pager {@code fraction} of the way from page {@code from} to page {@code toward}. */
    private static Frame pagerAt(int from, int toward, float fraction) {
        return PlaceChromeTravel.homePages(new Rest(false, false, true), from, toward,
            -fraction * WIDTH, WIDTH);
    }

    /** One Home layout (ADR 0020 §1): two Home pages are dressed alike, so a swipe is a plain flip. */
    @Test
    public void twoHomePagesWearOneLayoutSoTheyNeverMorph() {
        for (PlaceLayout layout : new PlaceLayout[] {home(), homeWithoutBar()}) {
            Stored stored = new Stored();
            assertFalse("dressed alike: a plain flip", SeamCrossing.crosses(
                homePage(stored, HOME_2, layout), homePage(stored, HOME_3, layout)));
        }
        Stored stored = new Stored();
        // Home and the Terminal still cross.
        assertTrue(SeamCrossing.crosses(homePage(stored, HOME_2, homeWithoutBar()),
            half(new DressResolver(stored), PageKind.TERMINAL, window(), false)));
    }

}
