package com.termux.app.place;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.app.Application;
import android.os.Build;
import android.view.View;
import android.widget.FrameLayout;

import androidx.annotation.NonNull;

import com.termux.app.dock.DockStyle;
import com.termux.app.page.Page;
import com.termux.app.page.PageKind;
import com.termux.app.place.PlaceLayout.Edge;
import com.termux.app.place.PlaceLayout.RowPlacement;
import com.termux.app.wall.PageRef;
import com.termux.app.wall.PaneWallController;
import com.termux.app.wall.PaneWallLayout;
import com.termux.app.wall.WallFacts;
import com.termux.app.wall.WallPages;
import com.termux.shared.termux.settings.preferences.TermuxAppSharedPreferences.LayoutStyle;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.util.EnumSet;
import java.util.Set;

/**
 * Home's wall sliding to the AI page and back under a finger: the keyboard goes with the page that
 * has it, nothing on screen changes its layout until the landing, and a wall at rest writes nothing.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.P, application = Application.class)
public class PageSlideControllerTest {

    private static final int WIDTH = 1000;
    private static final int KEYBOARD_PX = 900;

    private static ResolvedArrangement arranged(PageRef page) {
        PlaceLayout layout = new PlaceLayout(Edge.TOP, RowPlacement.BOTTOM, false, Edge.BOTTOM,
            PlaceLayout.KeyboardMode.RESIZE, PlaceLayout.KeyboardForm.DOCKED, 4, 5);
        return ResolvedArrangement.of(layout, LayoutStyle.DOCKED, DockStyle.GLASS_TRAY, true, true,
            PlaceOrientation.PORTRAIT, page.isHome() ? LayoutVariant.HOME : LayoutVariant.NORMAL, page);
    }

    private static final ResolvedArrangement HOME = arranged(PageRef.HOME);
    private static final ResolvedArrangement AI = arranged(PageRef.ASSISTANT);

    /** The launcher round the slide: what it was told, and what rests where. */
    private final class Launcher implements PageSlideController.Host, PageSlide.Keyboard {
        final Set<PageKind> keyboardUp = EnumSet.noneOf(PageKind.class);
        boolean mayMove = true;
        boolean moved;
        int revision = 7;
        int begins;
        int writes;
        float inks = Float.NaN;
        float downPx;
        float progress;
        int direction;
        boolean sidesEnded;

        @Override public PaneWallController walls() { return walls; }
        @NonNull @Override public PageKind front() { return walls.currentPage(); }
        @Override public boolean mayMove() { return mayMove; }
        @Override public boolean moved() { return moved; }
        @Override public void setMoved() { moved = true; }
        @Override public boolean restsWithKeyboard(@NonNull PageKind page) { return keyboardUp.contains(page); }
        @Override public int keyboardPx() { return KEYBOARD_PX; }
        @Override public float keyboardDownPx() { return downPx; }
        @NonNull @Override public PageSlide.End endOf(@NonNull PageKind page) {
            return new PageSlide.End(PageRef.of(page), page == PageKind.HOME ? HOME : AI);
        }
        @Override public int arrangementRevision() { return revision; }
        @Override public void onBegan(@NonNull PageRef here, @NonNull PageRef there) { begins++; }
        @Override public void inks(float share) { inks = share; writes++; }

        @Override public void translate(float px) { downPx = px; writes++; }
        @Override public void sides(boolean fromHome, boolean toHome, float at, int leaves) {
            progress = at;
            direction = leaves;
            sidesEnded = false;
        }
        @Override public void endSides() { sidesEnded = true; }

        /** The landing, as the activity makes it. */
        boolean land() {
            moved = false;
            return slide.land(revision);
        }
    }

    private final Launcher launcher = new Launcher();
    private final PageSlide slide = new PageSlide(launcher);
    private PageSlideController controller;
    private PaneWallController walls;
    private PaneWallLayout wall;

    @Before
    public void aWallWithTheAiPageLeftOfHome() {
        Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        WallPages pages = WallPages.EMPTY.add(PageKind.HOME, WallPages.END, null).pages;
        PaneWallLayout layout = new PaneWallLayout(activity);
        View home = new FrameLayout(activity);
        layout.addView(home);
        walls = new PaneWallController(layout, new WallFacts() {
            @Override public boolean reducedMotion() { return true; }
            @Override public boolean aiPage() { return true; }
            @Override public WallPages wallPages() { return pages; }
            @NonNull @Override public com.termux.app.assistant.AssistantPageHost assistantPageHost() {
                return (context, host) -> new AiPage(new FrameLayout(context));
            }
        });
        walls.refreshPages();
        layout.setPageView(PageKind.HOME, home);
        layout.measure(View.MeasureSpec.makeMeasureSpec(WIDTH, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(1800, View.MeasureSpec.EXACTLY));
        layout.layout(0, 0, WIDTH, 1800);
        wall = walls.wall();
        walls.goHome(false);
        controller = new PageSlideController(slide, launcher);
        assertSame(PageKind.HOME, walls.currentPage());
    }

    private static final class AiPage implements Page {
        private final View view;
        AiPage(View view) { this.view = view; }
        @NonNull @Override public PageKind kind() { return PageKind.ASSISTANT; }
        @NonNull @Override public View view() { return view; }
        @NonNull @Override public com.termux.app.page.Rest rest(@NonNull com.termux.app.page.Rest.Inputs in) {
            return new com.termux.app.page.Rest(false, PageKind.ASSISTANT, false, PageKind.ASSISTANT);
        }
        @Override public void onFront() { }
        @Override public void offFront() { }
        @Override public boolean onBack() { return false; }
    }

    private void drag(float dxPx) {
        wall.dragTo(dxPx);
        controller.onWallMoved(wall.offsetPx());
    }

    /** Lets go at speed: the wall, with motion reduced, is on the page it lands on at once. */
    private void release(float velocity) {
        wall.endDrag(velocity);
        assertFalse(wall.isMoving());
        controller.onWallMoved(wall.offsetPx());
    }

    /** Home with its keyboard up: it rides out to the right with Home, and the AI page comes in. */
    @Test
    public void homesKeyboardLeavesWithHomeForTheAiPage() {
        launcher.keyboardUp.add(PageKind.HOME);
        controller.onWallMoved(0f);
        assertEquals("a wall at rest writes nothing", 0, launcher.writes);

        wall.beginPlainDrag();
        float last = 0f;
        for (int x = 50; x < WIDTH; x += 50) {
            drag(x);
            assertEquals(1, launcher.begins);
            assertEquals(x / (float) WIDTH, launcher.progress, 1e-3f);
            assertEquals(KeyboardRide.LEAVES_RIGHT, launcher.direction);
            assertTrue("it only goes down: " + launcher.downPx, launcher.downPx >= last);
            last = launcher.downPx;
            assertSame(HOME, slide.arrangement(AI));
            assertSame(AI, slide.heldArrangement(PageRef.ASSISTANT));
        }
        assertTrue("out of the way by the end: " + last, last > KEYBOARD_PX * 0.9f);
        assertTrue("the inks are the AI page's by then: " + launcher.inks, launcher.inks > 0.9f);

        release(3000f);
        assertSame(PageKind.ASSISTANT, walls.currentPage());
        assertSame("held until the landing", HOME, slide.arrangement(AI));
        assertFalse(launcher.land());
        assertSame(AI, slide.arrangement(AI));
        assertNull(slide.heldArrangement(PageRef.HOME));
        assertEquals(0f, launcher.downPx, 0f);
        assertTrue(launcher.sidesEnded);
        int writes = launcher.writes;
        controller.onWallMoved(0f);
        assertEquals("nor does the rest after it", writes, launcher.writes);
    }

    @Test
    public void aSwipeTakenBackLandsWhereItBegan() {
        launcher.keyboardUp.add(PageKind.ASSISTANT);
        wall.beginPlainDrag();
        drag(400f);
        float half = launcher.downPx;
        assertTrue(half > 0f && half < KEYBOARD_PX);
        drag(200f);
        assertTrue("it goes back down", launcher.downPx > half);
        drag(0f);
        assertEquals(KEYBOARD_PX, launcher.downPx, 0f);
        assertEquals(0f, launcher.inks, 0f);
        release(0f);
        assertSame(PageKind.HOME, walls.currentPage());
        assertEquals(1, launcher.begins);
        launcher.land();
        assertFalse(slide.running());
    }

    /** A layout stored under the slide waits for the landing, which is told to lay it out. */
    @Test
    public void aLayoutChangedMeanwhileIsTheLandingsToApply() {
        wall.beginPlainDrag();
        drag(300f);
        launcher.revision++;
        drag(500f);
        assertSame(HOME, slide.arrangement(AI));
        assertTrue(launcher.land());
        assertFalse("and only that one's", launcher.land());
    }

    /** A drag past the wall's outer edge, or a keyboard something else holds, is no slide. */
    @Test
    public void nothingBeginsWithNoPageBesideOrTheKeyboardHeld() {
        launcher.keyboardUp.add(PageKind.HOME);
        wall.beginPlainDrag();
        drag(-200f);
        assertFalse(slide.running());
        assertEquals(0f, launcher.downPx, 0f);
        launcher.mayMove = false;
        drag(300f);
        assertFalse(slide.running());
        assertEquals(0f, launcher.downPx, 0f);
    }
}
