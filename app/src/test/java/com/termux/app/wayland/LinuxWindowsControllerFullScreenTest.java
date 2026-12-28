package com.termux.app.wayland;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;
import static org.robolectric.Shadows.shadowOf;

import android.app.Application;
import android.content.ComponentName;
import android.os.Binder;
import android.os.Build;
import android.os.Looper;
import android.os.SystemClock;

import androidx.test.core.app.ApplicationProvider;

import com.termux.app.tiling.desktop.LinuxFullScreen;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.lang.reflect.Array;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/**
 * An app that asks for the whole screen (a video's button, a game as it starts): the window in use
 * gets it, the app hears when it ends, and nothing else of it is taken.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.P, application = Application.class)
public class LinuxWindowsControllerFullScreenTest {

    private static final long VIDEO = 8L;
    private static final long OTHER = 9L;

    private final Application app = ApplicationProvider.getApplicationContext();
    /** What the apps were told, "id state". */
    private final List<String> told = new ArrayList<>();
    private LinuxWindowsController controller;
    private ILinuxWindowsCallback callback;
    /** The desktop: the window in use, and the one with the whole screen; 0 for none. */
    private long inUse;
    private long full;

    private static Object zero(Class<?> type) {
        return type.isPrimitive() && type != void.class ? Array.get(Array.newInstance(type, 1), 0) : null;
    }

    @Before
    public void setUp() throws Exception {
        LinuxWindowsController.forgetFullScreen();
        attach();
    }

    /** An activity's controller, on the host the apps run in. */
    private void attach() throws Exception {
        Binder binder = new Binder();
        ILinuxWindows windows = (ILinuxWindows) Proxy.newProxyInstance(
            ILinuxWindows.class.getClassLoader(), new Class<?>[] {ILinuxWindows.class},
            (proxy, method, args) -> {
                if (method.getName().equals("addCallback")) callback = (ILinuxWindowsCallback) args[0];
                if (method.getName().equals("asBinder")) return binder;
                if (method.getName().equals("setFullscreen")) told.add(args[0] + " " + args[1]);
                return zero(method.getReturnType());
            });
        binder.attachInterface(windows, ILinuxWindows.DESCRIPTOR);
        shadowOf(app).setComponentNameAndServiceForBindService(
            new ComponentName(app, LinuxWindowsService.class), binder);
        LinuxWindowsController.Host host = (LinuxWindowsController.Host) Proxy.newProxyInstance(
            LinuxWindowsController.Host.class.getClassLoader(),
            new Class<?>[] {LinuxWindowsController.Host.class}, (proxy, method, args) -> {
                switch (method.getName()) {
                    case "iconLookup": return LinuxWindowIcons.Lookup.NONE;
                    case "fullScreen": return tiles;
                    default: return zero(method.getReturnType());
                }
            });
        controller = new LinuxWindowsController(app, host);
        controller.start();
        idle();
        assertNotNull(callback);
    }

    /** The desktop's own rule: only the window in use is made full screen, and every change lays out. */
    private final LinuxFullScreen tiles = new LinuxFullScreen() {
        @Override public boolean setLinuxFullScreen(long id, boolean on) {
            if (on ? id != inUse || full == id : full != id) return false;
            full = on ? id : 0L;
            controller.onTilesLaidOut();
            return true;
        }

        @Override public boolean isLinuxFullScreen(long id) { return full == id; }
    };

    private void idle() {
        shadowOf(Looper.getMainLooper()).idle();
    }

    private void open(long id, String title) throws Exception {
        callback.onWindowCreated(id, title, "app" + id, 1234, 0, 0L);
        idle();
    }

    private void use(long id) {
        assertNotNull(controller.takeIntoPane(id));
        inUse = id;
        controller.setPaneFocus(id);
        idle();
    }

    private void ask(long id, boolean on) throws Exception {
        callback.onFullscreenRequest(id, on);
        idle();
    }

    @Test
    public void theWindowInUseGetsTheScreenAndGivesItBack() throws Exception {
        open(VIDEO, "Video");
        use(VIDEO);

        ask(VIDEO, true);
        assertEquals(VIDEO, full);
        assertEquals(Collections.singletonList("8 true"), told);

        ask(VIDEO, false);
        assertEquals("its tile is as it was", 0L, full);
        assertEquals(Arrays.asList("8 true", "8 false"), told);
    }

    @Test
    public void anAppHearsThatTheUserLeftAndCannotTakeItStraightBack() throws Exception {
        open(VIDEO, "Video");
        use(VIDEO);
        ask(VIDEO, true);

        // Back, or another window taken into use.
        tiles.setLinuxFullScreen(VIDEO, false);
        assertEquals(Arrays.asList("8 true", "8 false"), told);
        ask(VIDEO, true);
        assertEquals("an app that asks again at once", 0L, full);

        SystemClock.setCurrentTimeMillis(SystemClock.uptimeMillis() + LinuxWindowsController.FULL_SCREEN_AGAIN_MS);
        ask(VIDEO, true);
        assertEquals("its button, pressed again", VIDEO, full);
    }

    @Test
    public void fullScreenYouMadeYourselfStaysWhenTheAppsEnds() throws Exception {
        open(VIDEO, "Browser");
        use(VIDEO);
        tiles.setLinuxFullScreen(VIDEO, true);
        assertTrue("the app keeps its own bars", told.isEmpty());

        ask(VIDEO, true);
        ask(VIDEO, false);

        assertEquals(Arrays.asList("8 true", "8 false"), told);
        assertEquals(VIDEO, full);
    }

    @Test
    public void anAppBesideTheOneInUseTakesNothing() throws Exception {
        open(VIDEO, "Video");
        open(OTHER, "Editor");
        use(VIDEO);
        use(OTHER);
        SystemClock.setCurrentTimeMillis(SystemClock.uptimeMillis() + 60_000L);

        ask(VIDEO, true);
        assertEquals(0L, full);
        use(VIDEO);

        assertEquals("nor later, when it is used again", 0L, full);
        assertEquals("an X window would go on taking itself for full screen",
            Collections.singletonList("8 false"), told);
    }

    @Test
    public void aGameThatAsksAsItOpensGetsItOnceItsWindowIsInUse() throws Exception {
        open(VIDEO, "Game");
        ask(VIDEO, true);
        assertEquals("it has no tile yet", 0L, full);

        use(VIDEO);

        assertEquals(VIDEO, full);
        assertEquals("told what it has each time", Arrays.asList("8 false", "8 true"), told);
    }

    @Test
    public void everyAskIsAnsweredAlsoWhenNothingChanges() throws Exception {
        open(VIDEO, "Video");
        use(VIDEO);
        ask(VIDEO, false);
        ask(VIDEO, true);
        ask(VIDEO, true);
        assertEquals(Arrays.asList("8 false", "8 true", "8 true"), told);
    }

    private void meetAgain(long id) throws Exception {
        callback.onWindowCreated(id, "Video", "video", 1234, ILinuxWindows.WINDOW_REPLAYED, 0L);
        idle();
    }

    @Test
    public void aWindowMetAgainAfterARestartIsToldItHasNoFullScreen() throws Exception {
        meetAgain(VIDEO);
        assertEquals(Collections.singletonList("8 false"), told);
    }

    @Test
    public void aVideoKeepsTheScreenWhenTheActivityIsBuiltAgain() throws Exception {
        open(VIDEO, "Video");
        use(VIDEO);
        ask(VIDEO, true);
        controller.stop();
        told.clear();

        attach();
        // Its tile comes back with the whole screen only as the replay ends.
        full = 0L;
        meetAgain(VIDEO);
        controller.onTilesLaidOut();
        full = VIDEO;
        callback.onReplayEnd();
        idle();
        assertEquals("told it still has it, never of an end", List.of(VIDEO + " true"), told);

        ask(VIDEO, false);
        assertEquals("its own way out still gives the screen back", 0L, full);
    }

    @Test
    public void aTileThatComesBackWithoutTheWholeScreenEndsTheAppsToo() throws Exception {
        open(VIDEO, "Video");
        use(VIDEO);
        ask(VIDEO, true);
        controller.stop();
        told.clear();

        attach();
        full = 0L;
        meetAgain(VIDEO);
        callback.onReplayEnd();
        idle();
        assertEquals("8 false", told.get(told.size() - 1));
    }

    @Test
    public void aDesktopKeepsItsTile() throws Exception {
        open(VIDEO, "Xwayland on :1");
        use(VIDEO);
        ask(VIDEO, true);
        assertEquals(0L, full);
    }
}
