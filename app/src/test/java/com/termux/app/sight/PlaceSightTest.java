package com.termux.app.sight;

import android.app.Activity;
import android.app.Application;
import android.content.Context;
import android.graphics.Canvas;
import android.os.Looper;
import android.view.View;
import android.widget.EditText;
import android.widget.FrameLayout;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.window.AtOnce;
import com.termux.terminal.TerminalSession;
import com.termux.view.TerminalView;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;
import org.robolectric.util.ReflectionHelpers;

import java.time.Duration;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.function.Predicate;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

/** A look at a place, with a launcher of two places that says what it is asked for. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = {28, 34}, application = Application.class)
public class PlaceSightTest {
    private static final SightPlace FRONT = SightPlace.of("front"), THERE = SightPlace.of("home:1"), NOWHERE = SightPlace.of("home:9");

    private final List<String> log = new ArrayList<>();
    private FrameLayout root, here, there;
    private EditText field;
    private View secret, beside;
    private Two launcher;

    /** Says when it is drawn, and what is to be seen of the secret then. */
    private final class Ground extends View {
        private final String name;

        Ground(Context context, String name) {
            super(context);
            this.name = name;
        }

        @Override
        protected void onDraw(@NonNull Canvas canvas) {
            log.add("draw " + name + (shownOf(secret) > 0f ? " with its text" : ""));
        }
    }

    private static float shownOf(View view) {
        return view.getAlpha() * (android.os.Build.VERSION.SDK_INT >= 29 ? view.getTransitionAlpha() : 1f);
    }

    private final class Two implements PlaceSight.Launcher {
        @Nullable String busy, covered, inFront;
        java.util.function.BooleanSupplier comes = () -> false;
        int asksForLayout;

        @Override public View root() { return root; }
        @Override public String busy() { return busy; }
        @Override public boolean comes() { return comes.getAsBoolean(); }
        @Override public String covered(@NonNull SightPlace place) { return place.kind == SightPlace.Kind.FRONT ? inFront : covered; }

        @Override
        public boolean go(@NonNull SightPlace place) {
            if (place.number == 9) return false;
            assertTrue(AtOnce.on());
            log.add("go");
            stands(there);
            if (asksForLayout > 0) AtOnce.post(root, this::again);
            return true;
        }

        private void again() {
            log.add("placed");
            root.requestLayout();
            if (--asksForLayout > 0) AtOnce.post(root, this::again);
        }

        private void stands(View in) {
            here.setVisibility(in == here ? View.VISIBLE : View.GONE);
            there.setVisibility(in == there ? View.VISIBLE : View.GONE);
        }

        @NonNull @Override
        public PlaceSight.Stand stand() {
            log.add("stand");
            return new PlaceSight.Stand() {
                @Override public void back() {
                    log.add("back");
                    stands(here);
                }

                @Override public void landed() {
                    log.add("landed " + (root.isLayoutRequested() ? "too soon" : "laid out"));
                }
            };
        }

        @Override public void settle() { log.add("settle"); }
        @Override public void glassAnew() { log.add("glass"); }

        @NonNull @Override
        public Collection<View> unread(@NonNull Predicate<TerminalSession> mayRead) {
            return mayRead.test(null) ? new ArrayList<>() : Arrays.asList(secret, beside);
        }
    }

    @Before
    public void setUp() {
        Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        root = new FrameLayout(activity);
        here = new FrameLayout(activity);
        there = new FrameLayout(activity);
        here.addView(new Ground(activity, "here"));
        there.addView(new Ground(activity, "there"));
        field = new EditText(activity);
        here.addView(field, new FrameLayout.LayoutParams(200, 60));
        secret = new View(activity);
        there.addView(secret, new FrameLayout.LayoutParams(200, 60));
        beside = new View(activity);
        beside.setTranslationX(5000f);
        root.addView(beside, new FrameLayout.LayoutParams(200, 60));
        root.addView(here);
        root.addView(there);
        activity.setContentView(root);
        launcher = new Two();
        launcher.stands(here);
        Shadows.shadowOf(Looper.getMainLooper()).idle();
        // There is no graphics chip here: the picture is drawn as on a phone without one.
        ReflectionHelpers.setField(ReflectionHelpers.getField(root, "mAttachInfo"), "mHardwareAccelerated", false);
        PlaceSight.set(launcher);
    }

    @After
    public void tearDown() {
        PlaceSight.drop(launcher);
    }

    private PlaceSight.Seen look(SightPlace place, boolean mayRead) throws Exception {
        CompletableFuture<PlaceSight.Seen> seen = new CompletableFuture<>();
        log.clear();
        PlaceSight.look(root.getContext(), place, session -> mayRead, seen::complete);
        Shadows.shadowOf(Looper.getMainLooper()).idle();
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(5));
        return seen.get(5, TimeUnit.SECONDS);
    }

    private void onlyDraws(String what) {
        List<String> draws = new ArrayList<>();
        for (String each : log) if (each.startsWith("draw")) draws.add(each);
        assertEquals(log.toString(), Arrays.asList(what), draws);
    }

    @Test
    public void anotherPlaceIsPicturedWithoutItsTextAndTheUserIsBack() throws Exception {
        PlaceSight.Seen seen = look(THERE, false);
        assertNotNull(seen.problem, seen.picture);
        assertTrue(seen.picture.isFile());
        assertTrue(seen.width > 0 && seen.height > 0);
        assertTrue(seen.leftOut);
        onlyDraws("draw there");
        assertEquals(View.VISIBLE, here.getVisibility());
        assertEquals(View.GONE, there.getVisibility());
        assertEquals("the text is there again", 1f, shownOf(secret), 0f);
        assertEquals("the sizes are let go of once all is laid out again", "landed laid out", log.get(log.size() - 1));
        assertTrue(log.indexOf("back") < log.size() - 1);
    }

    @Test
    public void aTerminalThatMayBeReadIsSeen() throws Exception {
        PlaceSight.Seen seen = look(THERE, true);
        assertFalse(seen.leftOut);
        onlyDraws("draw there with its text");
    }

    /** Glass kept a copy of the text under it: it is to take that anew before the picture, and again after it. */
    @Test
    public void glassIsTakenAnewAsTheTextGoesAndAsItReturns() throws Exception {
        launcher.stands(there);
        PlaceSight.Seen seen = look(FRONT, false);
        assertTrue(seen.leftOut);
        assertEquals(Arrays.asList("glass", "settle", "draw there", "glass", "settle"), log);
        assertEquals(1f, shownOf(secret), 0f);
    }

    @Test
    public void whatWaitsBesideTheScreenIsNotSaidToBeLeftOut() throws Exception {
        assertFalse(look(FRONT, false).leftOut);
        onlyDraws("draw here");
    }

    @Test
    public void whoeverTypesGoesOnTyping() throws Exception {
        field.requestFocus();
        List<Boolean> told = new ArrayList<>();
        look(THERE, false);
        assertSame(field, root.findFocus());
        field.setOnFocusChangeListener((view, has) -> told.add(AtOnce.on()));
        look(THERE, false);
        assertSame(field, root.findFocus());
        for (boolean during : told) assertTrue("whoever listens can tell that it is only for a look", during);
    }

    @Test
    public void whatOneLayoutAsksForIsDoneBeforeThePicture() throws Exception {
        launcher.asksForLayout = 3;
        look(THERE, false);
        int drawn = log.indexOf("draw there"), placed = 0;
        for (int i = 0; i < log.size(); i++) if (log.get(i).equals("placed")) {
            placed++;
            assertTrue(log.toString(), i < drawn);
        }
        assertEquals(3, placed);
        launcher.asksForLayout = 1000;
        assertNotNull("one that never ends is not waited for", look(THERE, false).picture);
    }

    @Test
    public void whereThereIsNoPictureItIsSaidWhy() throws Exception {
        PlaceSight.Seen seen = look(NOWHERE, false);
        assertNull(seen.picture);
        assertFalse(seen.problem.isEmpty());
        assertTrue("and the user is back", log.contains("back"));

        launcher.covered = "The app drawer is open.";
        assertEquals("The app drawer is open.", look(THERE, false).problem);
        assertNotNull("what covers the places is in front itself", look(FRONT, false).picture);

        log.clear();
        launcher.inFront = "Overview is open.";
        assertEquals("its cards are pictures of every terminal", "Overview is open.", look(FRONT, false).problem);
        assertTrue(log.isEmpty());

        launcher.busy = "The user is moving something.";
        assertEquals("The user is moving something.", look(FRONT, false).problem);
        assertTrue(log.isEmpty());

        PlaceSight.drop(launcher);
        assertFalse(look(FRONT, false).problem.isEmpty());
    }

    @Test
    public void aLauncherBuiltAnewIsPicturedOnceItIsThere() throws Exception {
        int[] asked = new int[1];
        launcher.comes = () -> {
            log.add("comes");
            return ++asked[0] < 4;
        };
        assertNotNull(look(THERE, false).picture);
        assertEquals(log.toString(), 3, log.indexOf("comes") + log.lastIndexOf("comes"));
        assertTrue(log.toString(), log.indexOf("draw there") > log.lastIndexOf("comes"));
        launcher.comes = () -> true;
        assertNotNull("one that never ends is not waited for", look(THERE, false).picture);
    }

    /** One in a widget on Home stands in no pane. */
    @Test
    public void aTerminalAnywhereInTheWindowIsFound() {
        TerminalView inWidget = new TerminalView(root.getContext(), null);
        here.addView(inWidget);
        Set<View> found = new LinkedHashSet<>();
        LauncherSight.addTerminals(root, session -> true, found);
        assertEquals("one with no shell is nobody's to read", new LinkedHashSet<View>(Arrays.asList(inWidget)), found);
    }
}
