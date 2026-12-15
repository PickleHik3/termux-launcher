package com.termux.app.terminal;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import android.app.Application;
import android.content.Context;
import android.graphics.RectF;
import android.os.Build;
import android.os.Looper;
import android.view.LayoutInflater;
import android.view.MotionEvent;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.wall.PaneControlsView;
import com.termux.terminal.TerminalSession;
import com.termux.view.HoldTiming;
import com.termux.view.TerminalView;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;
import org.robolectric.util.ReflectionHelpers;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.TimeUnit;

/**
 * What a finger on a terminal pane's corner tab reaches. The tab is the same
 * {@link PaneControlsView} the Widgets and Display pages carry now, so this asks it the only way a
 * finger can: tap where a button is and see what ran.
 *
 * <p>Modelled on the Widgets page's tap test, with one extra question that page never had to ask —
 * whether a tab built from a list of any length still hands every one of its buttons to the right
 * action, five of them included, which is what the Widgets and Display pages' tabs carry now that
 * Layout has a button of its own.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.P, application = Application.class)
public class TerminalPaneCornerTabTapTest {

    private static final int WIDTH = 600;
    private static final int HEIGHT = 1000;

    /** What the pane's tab asked the launcher for, in order. */
    private static final class Calls implements TerminalPaneController.Host {
        final List<String> log = new ArrayList<>();
        @Override public TerminalSession createShell(String cwd) { return terminal(); }
        @Override public void configurePaneView(TerminalView view) {}
        @Override public void removeShell(TerminalSession session) {}
        @Override public void onActivePaneChanged() {}
        @Override public void onTreesChanged() {}
        @Override public String defaultCwd() { return "/"; }
        @Override public void showHelpOverlay() { log.add("help"); }
        @Override public void openSurfaceEditor() { log.add("appearance"); }
        @Override public void openSettings() { log.add("settings"); }
        @Override public void showMoreSheet() { log.add("more"); }
        @Override public void onAutoTilingChanged(boolean enabled) {
            log.add(enabled ? "tiling on" : "tiling off");
        }
        /** Minimal mode, as the launcher keeps it for the terminal place. */
        boolean minimal;
        /** What the launcher does with the toggle: it re-lays the place out around the panes. */
        @Nullable Runnable afterToggle;
        @Override public boolean isMinimalMode() { return minimal; }
        @Override public void toggleMinimalMode() {
            minimal = !minimal;
            log.add(minimal ? "minimal on" : "minimal off");
            if (afterToggle != null) afterToggle.run();
        }
    }

    // ---------------------------------------------------------------- the four actions




    /** The three buttons, and what each is called, as the policy asks for them. */
    @Test
    public void theSplitTabPolicyIsCloseMoveMaximiseAndDropsWhatCannotApply() {
        // Tiled: all three, close first.
        assertEquals(Arrays.asList(1, 0, 2), ids(TerminalPaneController.splitTabActions(false, false)));
        // Maximised: no neighbour to move onto.
        assertEquals(Arrays.asList(1, 2), ids(TerminalPaneController.splitTabActions(true, false)));
        assertEquals(Arrays.asList(2, 0, 1), ids(TerminalPaneController.splitTabActions(false, true)));
        for (boolean maximised : new boolean[] {false, true}) {
            for (int id : TerminalPaneController.splitTabActions(maximised, false)) {
                assertTrue("never an editor door: " + id, id != 3 && id != 5 && id != 8);
                assertTrue("never the minimal glyph: " + id, id != 9);
            }
        }
    }

    /** A Linux window's pane carries the window's controls in the order its mark shows them. */
    @Test
    public void aLinuxPanesTabIsMinimiseMaximiseMoveScaleCloseAndDropsWhatCannotApply() {
        // Minimise 11, Maximise 1, Move 0, Scale 12, Close 2: Close at the far end.
        assertEquals(Arrays.asList(11, 1, 0, 12, 2),
            ids(TerminalPaneController.splitTabActions(false, false, true, true)));
        assertEquals("no Scale for a window that takes none", Arrays.asList(11, 1, 0, 2),
            ids(TerminalPaneController.splitTabActions(false, false, true, false)));
        assertEquals("maximised: nothing to move onto", Arrays.asList(11, 1, 12, 2),
            ids(TerminalPaneController.splitTabActions(true, false, true, true)));
        assertEquals("right-to-left flips the order", Arrays.asList(2, 12, 0, 1, 11),
            ids(TerminalPaneController.splitTabActions(false, true, true, true)));
        assertEquals("a terminal's tab is untouched", Arrays.asList(1, 0, 2),
            ids(TerminalPaneController.splitTabActions(false, false, false, true)));
    }

    @NonNull
    private static List<Integer> ids(@NonNull int[] actions) {
        List<Integer> out = new ArrayList<>();
        for (int id : actions) out.add(id);
        return out;
    }





    // ---------------------------------------------------------------- a fifth button



    // ---------------------------------------------------------------- the gestures


    // ---------------------------------------------------------------- the corner hold






    // ---------------------------------------------------------------- fixture




    private static final class Fixture {
        final Calls host;
        final FrameLayout hostView;
        final TerminalPaneController controller;
        final TerminalPaneController.Window window;
        final View overlay;
        final PaneControlsView controls;
        final int width;
        final int height;

        Fixture(Calls host, FrameLayout hostView, TerminalPaneController controller,
                TerminalPaneController.Window window, int width, int height) {
            this.host = host;
            this.hostView = hostView;
            this.controller = controller;
            this.window = window;
            this.width = width;
            this.height = height;
            this.overlay = ReflectionHelpers.getField(controller, "mInteractionOverlay");
            this.controls = ReflectionHelpers.getField(overlay, "mControls");
        }

        /** Measure and lay the host out, so every pane frame has real bounds to hang a tab off. */
        void layout() {
            hostView.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY));
            hostView.layout(0, 0, width, height);
        }

        /** The tab's reveal and retract are 190 ms, and nothing on it answers mid-motion. */
        void idle() {
            Shadows.shadowOf(Looper.getMainLooper()).idleFor(400, TimeUnit.MILLISECONDS);
        }

        /** Wait out the hold, which is what a corner square now asks for before it answers. */
        void waitOutTheHold() {
            Shadows.shadowOf(Looper.getMainLooper())
                .idleFor(HoldTiming.holdTimeoutMs() + 20L, TimeUnit.MILLISECONDS);
        }

        void touch(int action, float x, float y) {
            MotionEvent event = MotionEvent.obtain(0L, 0L, action, x, y, 0);
            overlay.onTouchEvent(event);
            event.recycle();
        }

        void tap(float x, float y) {
            touch(MotionEvent.ACTION_DOWN, x, y);
            touch(MotionEvent.ACTION_UP, x, y);
            idle();
        }

        /** Down, still for the hold, up — what the corner asks for now. */
        void hold(float x, float y) {
            touch(MotionEvent.ACTION_DOWN, x, y);
            waitOutTheHold();
            touch(MotionEvent.ACTION_UP, x, y);
            idle();
        }

        /** The pane's own terminal, which the corner square hands its touches to. */
        TerminalView paneView() {
            TerminalView view = controller.getActivePaneView();
            assertNotNull("the pane has a terminal", view);
            return view;
        }

        /**
         * Every touch the corner forwarded to the terminal, in order. It replaces the controller's
         * own listener, which only focuses the pane — nothing this asks about.
         */
        List<Integer> recordForwardedTouches() {
            List<Integer> actions = new ArrayList<>();
            paneView().setOnTouchListener((v, ev) -> {
                actions.add(ev.getActionMasked());
                return false;
            });
            return actions;
        }

        /** A hold on the pane's top-trailing corner, which is where the tab comes out. */
        void showTab() {
            boolean lone = window.root instanceof TerminalPaneController.Leaf;
            hold(width - 2f, lone ? 2f : height - 2f);
            assertTrue("the corner hold should have dropped the tab", controls.isControlsShown());
        }

        /** Where the tab's buttons are, as the view itself laid them out. */
        RectF[] slots() {
            RectF tab = new RectF();
            controls.tabBounds(tab);
            return ReflectionHelpers.getField(controls, "mButtons");
        }

        void tapSlot(int slot) {
            RectF button = slots()[slot];
            tap(button.centerX(), button.centerY());
        }

        /**
         * The action each slot belongs to, read off the tab without tapping: a close button
         * puts the tab away, so a list that starts with one cannot be read by running it.
         */
        @NonNull
        List<Integer> actionsAtEverySlot() {
            List<Integer> ids = new ArrayList<>();
            for (RectF button : slots())
                ids.add(controls.actionAt(button.centerX(), button.centerY()));
            return ids;
        }

        /**
         * The id each slot hands over, read by tapping every one of them with the page's own
         * listener stood aside — the mapping from slot to action, which is the thing a fixed
         * four-slot tab used to get wrong as soon as there were three or five.
         */
        @NonNull
        List<Integer> idsAtEverySlot() {
            List<Integer> ran = new ArrayList<>();
            controls.setListener(ran::add);
            RectF[] buttons = slots();
            for (RectF button : buttons) {
                float x = button.centerX();
                float y = button.centerY();
                // The move grip is a drag handle: it never reaches the listener, so it is read
                // off the tab directly and put in the list where a tap on it would have gone.
                int id = controls.actionAt(x, y);
                if (id == 0) {
                    ran.add(id);
                    continue;
                }
                touch(MotionEvent.ACTION_DOWN, x, y);
                touch(MotionEvent.ACTION_UP, x, y);
            }
            return ran;
        }
    }

    private static TerminalSession terminal() {
        return new TerminalSession("/bin/sh", "/", new String[0], new String[0], 2000, null);
    }
}
