package com.termux.app.controlbar;

import static org.junit.Assert.assertEquals;

import android.app.Activity;
import android.app.Application;
import android.graphics.drawable.Drawable;
import android.os.Build;
import android.view.View;
import android.widget.FrameLayout;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.tiling.Bays;
import com.termux.app.tiling.Place;
import com.termux.app.tiling.TilingStack;
import com.termux.app.tiling.WindowSpec;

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
 * opens a Workspace; the held map's sideways steps take the bay as their unit (ADR 0048).
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.P, application = Application.class)
public class SwitcherBaysTest {

    private final List<String> focused = new ArrayList<>();
    private final List<String> stepped = new ArrayList<>();
    private final TilingStack stack = TilingStack.empty(0);
    private long a, b, c, d;
    private Switcher switcher;
    private View bar;

    @Before public void setUp() {
        Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        bar = new FrameLayout(activity);
        activity.setContentView(bar);
        a = stack.openIn(Place.workspace(1), WindowSpec.shell("/a"), false);
        b = stack.openIn(Place.workspace(1), WindowSpec.shell("/b"), false);
        c = stack.openIn(Place.workspace(1), WindowSpec.shell("/c"), false);
        d = stack.openIn(Place.workspace(1), WindowSpec.shell("/d"), false);
        stack.goTo(Place.workspace(1));
        // A T whose bottom left was focused last, and the fourth window alone, as the desktop keeps them.
        Bays.Metrics room = new Bays.Metrics(400f, 800f, 8f, 1f, 0f, 0f);
        List<long[]> tiles = new ArrayList<>();
        Bays.State bays = null;
        for (long id : new long[] {a, b, c, d}) {
            tiles.add(new long[] {id});
            bays = Bays.sync(tiles, bays, id, room);
        }
        bays = Bays.focus(bays, b);
        stack.setLayoutState(1, Bays.encode(bays));
        switcher = new Switcher(activity, new Switcher.Host() {
            @NonNull @Override public TilingStack stack() { return stack; }
            @Override public boolean goTo(@NonNull Place place) { return true; }
            @Override public boolean focusWindow(long windowId) {
                focused.add("focus " + windowId);
                stack.focusWindow(windowId);
                return true;
            }
            @Override public boolean stepFocus(@NonNull JoystickSteps.Dir dir) {
                stepped.add("step " + dir);
                // The stack's own order stands in for the desktop's shape here.
                switch (dir) {
                    case LEFT: return stack.focusLeft();
                    case RIGHT: return stack.focusRight();
                    case UP: return stack.focusUp();
                    case DOWN: return stack.focusDown();
                    default: return false;
                }
            }
            @Override public int accent() { return 0xFF00FF00; }
            @Nullable @Override public Drawable appIcon(@NonNull String appId) { return null; }
        });
    }

    @Test
    public void aPickOnTheWaitingRowOpensANewWorkspaceAndOnAnyOtherRowGoes() {
        List<com.termux.app.overview.StackOverviewModel.Row> rows = com.termux.app.overview.StackOverviewModel.of(TilingStack.firstStart(2, "/home"), id -> null).rows();
        com.termux.app.overview.StackOverviewModel.Row waiting = rows.get(rows.size() - 1);
        com.termux.app.overview.StackOverviewModel.Row other = rows.get(rows.size() - 2);
        assertEquals(Switcher.Pick.NEW_WORKSPACE, Switcher.pickOf(waiting, -1));
        assertEquals(Switcher.Pick.NEW_WORKSPACE, Switcher.pickOf(waiting, 0));
        assertEquals(Switcher.Pick.GO, Switcher.pickOf(other, -1));
    }

    @Test public void aFlickMovesTheFocusOnePaneByTheHostsRule() {
        stack.focusWindow(d);
        switcher.flick(bar, false, JoystickSteps.Dir.LEFT, 10f, 10f);
        assertEquals(Collections.singletonList("step LEFT"), stepped);
        assertEquals(c, stack.focusedWindowId());
        assertEquals("the host moved it, not the Switcher", Collections.emptyList(), focused);
    }

    @Test public void aFlickPastTheLastWorkspaceOpensNoWorkspace() {
        int reachable = stack.reachableCount();
        switcher.flick(bar, false, JoystickSteps.Dir.DOWN, 10f, 10f);
        assertEquals(Collections.singletonList("step DOWN"), stepped);
        assertEquals(Place.workspace(1), stack.current());
        assertEquals(reachable, stack.reachableCount());
    }

    /** Beside, Home's last page borders Workspace 1: a flick back off it lands there, wherever Home was left. */
    @Test public void besideAFlickBackOffWorkspace1EntersHomesLastPage() {
        TilingStack home = TilingStack.empty(3);
        long window = home.openIn(Place.workspace(1), WindowSpec.shell("/a"), false);
        home.goTo(Place.workspace(1));
        home.focusWindow(window);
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
            @Override public boolean focusWindow(long windowId) { return true; }
            @Override public boolean stepFocus(@NonNull JoystickSteps.Dir dir) {
                // The desktop's step off Workspace 1 lands on the page Home was left on.
                return dir == JoystickSteps.Dir.LEFT && home.goTo(Place.home(0));
            }
            @Override public int accent() { return 0xFF00FF00; }
            @Nullable @Override public Drawable appIcon(@NonNull String appId) { return null; }
        });

        beside.flick(bar, false, JoystickSteps.Dir.LEFT, 10f, 10f);

        assertEquals(Collections.singletonList(Place.home(2)), went);
        assertEquals("the page turns at once, not with a second slide", Collections.singletonList(2), settled);
    }
}
