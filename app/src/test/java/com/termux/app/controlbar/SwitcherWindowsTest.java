package com.termux.app.controlbar;

import static org.junit.Assert.assertEquals;

import android.app.Activity;
import android.app.Application;
import android.os.Build;
import android.view.View;
import android.widget.FrameLayout;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.tiling.Windows;
import com.termux.app.tiling.Place;
import com.termux.app.tiling.StackWalk;
import com.termux.app.tiling.TilingStack;
import com.termux.app.tiling.PaneSpec;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * A flick moves the focus one pane through the host's own rule, the one the keys use, and never
 * opens a Workspace; the held map's sideways steps take the window as their unit (ADR 0048).
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.P, application = Application.class)
public class SwitcherWindowsTest {

    private final List<String> stepped = new ArrayList<>();
    private final TilingStack stack = TilingStack.empty(0);
    private long a, b, c, d;
    private Switcher switcher;
    private View bar;

    @Before public void setUp() {
        Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        bar = new FrameLayout(activity);
        activity.setContentView(bar);
        a = stack.openIn(Place.workspace(1), PaneSpec.shell("/a"), false);
        b = stack.openIn(Place.workspace(1), PaneSpec.shell("/b"), false);
        c = stack.openIn(Place.workspace(1), PaneSpec.shell("/c"), false);
        d = stack.openIn(Place.workspace(1), PaneSpec.shell("/d"), false);
        stack.goTo(Place.workspace(1));
        // A T whose bottom left was focused last, and the fourth pane alone, as the desktop keeps them.
        Windows.Metrics room = new Windows.Metrics(400f, 800f, 8f, 1f, 0f, 0f);
        List<long[]> tiles = new ArrayList<>();
        Windows.State windows = null;
        for (long id : new long[] {a, b, c, d}) {
            tiles.add(new long[] {id});
            windows = Windows.sync(tiles, windows, id, room);
        }
        windows = Windows.focus(windows, b);
        stack.setLayoutState(1, Windows.encode(windows));
        switcher = new Switcher(activity, new Switcher.Host() {
            @NonNull @Override public TilingStack stack() { return stack; }
            @Override public boolean goTo(@NonNull Place place) { return true; }
            @Override public boolean stepFocus(@NonNull JoystickSteps.Dir dir) {
                stepped.add("step " + dir);
                // The stack's own order stands in for the desktop's shape here.
                switch (dir) {
                    case LEFT: return stack.focusLeft();
                    case RIGHT: return stack.focusRight();
                    case UP: return StackWalk.up(stack);
                    case DOWN: return StackWalk.down(stack);
                    default: return false;
                }
            }
        });
    }

    @Test public void aFlickMovesTheFocusOnePaneByTheHostsRule() {
        stack.focusPane(d);
        switcher.flick(bar, JoystickSteps.Dir.LEFT);
        assertEquals(Collections.singletonList("step LEFT"), stepped);
        assertEquals(c, stack.focusedPaneId());
    }

    @Test public void aFlickPastTheLastWorkspaceOpensNoWorkspace() {
        int reachable = stack.reachableCount();
        switcher.flick(bar, JoystickSteps.Dir.DOWN);
        assertEquals(Collections.singletonList("step DOWN"), stepped);
        assertEquals(Place.workspace(1), stack.current());
        assertEquals(reachable, stack.reachableCount());
    }

    /** Beside, Home's last page borders Workspace 1: a flick back off it lands there, wherever Home was left. */
    @Test public void besideAFlickBackOffWorkspace1EntersHomesLastPage() {
        TilingStack home = TilingStack.empty(3);
        long pane = home.openIn(Place.workspace(1), PaneSpec.shell("/a"), false);
        home.goTo(Place.workspace(1));
        home.focusPane(pane);
        List<Place> went = new ArrayList<>();
        List<Integer> settled = new ArrayList<>();
        Switcher beside = new Switcher((Activity) bar.getContext(), new Switcher.Host() {
            @NonNull @Override public TilingStack stack() { return home; }
            @NonNull @Override public com.termux.app.tiling.StackAxis stackAxis() {
                return com.termux.app.tiling.StackAxis.BESIDE;
            }
            @Override public boolean goTo(@NonNull Place place) { went.add(place); return home.goTo(place); }
            @Override public boolean settleHomePage(int page) {
                went.add(Place.home(page));
                settled.add(page);
                return home.goTo(Place.home(page));
            }
            @Override public boolean stepFocus(@NonNull JoystickSteps.Dir dir) {
                // The desktop's step off Workspace 1 lands on the page Home was left on.
                return dir == JoystickSteps.Dir.LEFT && home.goTo(Place.home(0));
            }
        });

        beside.flick(bar, JoystickSteps.Dir.LEFT);

        assertEquals(Collections.singletonList(Place.home(2)), went);
        assertEquals("the page turns at once, not with a second slide", Collections.singletonList(2), settled);
    }

    /** From the Assistant beside a Workspace a flick goes by the desktop's rule, not to Home's page 1. */
    @Test public void aFlickFromTheAssistantBesideAWorkspaceGoesBackThere() {
        boolean[] front = {true};
        boolean[] beside = {true};
        List<Place> went = new ArrayList<>();
        List<CharSequence> said = new ArrayList<>();
        TilingStack home = TilingStack.empty(2);
        home.openIn(Place.workspace(1), PaneSpec.shell("/a"), false);
        home.goTo(Place.home(0));
        Activity activity = (Activity) bar.getContext();
        View speaking = new View(activity) {
            @Override public void announceForAccessibility(CharSequence text) { said.add(text); }
        };
        Switcher from = new Switcher(activity, new Switcher.Host() {
            @NonNull @Override public TilingStack stack() { return home; }
            @Override public boolean goTo(@NonNull Place place) { went.add(place); return home.goTo(place); }
            @NonNull @Override public com.termux.app.page.AiPageReach aiPage() {
                return new com.termux.app.page.AiPageReach() {
                    @Override public boolean shows() { return true; }
                    @Override public boolean inFront() { return front[0]; }
                    @Override public boolean behind() { return front[0]; }
                    @Override public boolean besideWorkspace() { return beside[0]; }
                    @Override public boolean show() { return true; }
                };
            }
            @Override public boolean stepFocus(@NonNull JoystickSteps.Dir dir) {
                stepped.add("step " + dir);
                front[0] = false;
                return home.goTo(Place.workspace(1));
            }
        });
        String assistant = activity.getString(com.termux.R.string.switcher_ai_page);
        from.sayFront(speaking);
        assertEquals("a finger that brought it says its name", Collections.singletonList(assistant), said);

        from.flick(speaking, JoystickSteps.Dir.RIGHT);
        assertEquals(Collections.singletonList("step RIGHT"), stepped);
        assertEquals(Place.workspace(1), home.current());
        assertEquals(Collections.emptyList(), went);

        front[0] = true;
        beside[0] = false;
        home.goTo(Place.home(0));
        from.flick(speaking, JoystickSteps.Dir.RIGHT);
        assertEquals("beside Home it is Home's first page", Collections.singletonList(Place.home(0)), went);
    }
}
