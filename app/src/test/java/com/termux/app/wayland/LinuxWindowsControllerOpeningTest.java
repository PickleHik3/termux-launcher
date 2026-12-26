package com.termux.app.wayland;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;
import static org.robolectric.Shadows.shadowOf;

import android.app.Activity;
import android.app.Application;
import android.content.ComponentName;
import android.os.Binder;
import android.os.Build;
import android.os.Looper;

import androidx.test.core.app.ApplicationProvider;

import com.termux.app.notice.AppNotice;
import com.termux.app.notice.AppNoticeItem;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.lang.reflect.Array;
import java.lang.reflect.Proxy;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/** Where the user is taken as an app they opened comes up, seconds after its tap. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.P, application = Application.class)
public class LinuxWindowsControllerOpeningTest {

    private static final long ID = 1L;
    private static final int PID = 4321;

    private final Application app = ApplicationProvider.getApplicationContext();
    private Activity activity;
    private ILinuxWindowsCallback callback;
    private LinuxWindowsController controller;
    /** What the desktop was asked, in order. */
    private final List<String> asked = new ArrayList<>();
    private int moves;
    /** The window fills a tile out of sight, as a saved Workspace's does, and nobody moves. */
    private boolean fillsATileElsewhere;

    private static Object zero(Class<?> type) {
        return type.isPrimitive() && type != void.class ? Array.get(Array.newInstance(type, 1), 0) : null;
    }

    @Before
    public void attach() {
        Binder binder = new Binder();
        ILinuxWindows windows = (ILinuxWindows) Proxy.newProxyInstance(ILinuxWindows.class.getClassLoader(),
            new Class<?>[] {ILinuxWindows.class}, (proxy, method, args) -> {
                if (method.getName().equals("addCallback")) callback = (ILinuxWindowsCallback) args[0];
                return method.getName().equals("asBinder") ? binder : zero(method.getReturnType());
            });
        binder.attachInterface(windows, ILinuxWindows.DESCRIPTOR);
        shadowOf(app).setComponentNameAndServiceForBindService(
            new ComponentName(app, LinuxWindowsService.class), binder);
        activity = Robolectric.buildActivity(Activity.class).setup().get();
        controller = new LinuxWindowsController(activity, (LinuxWindowsController.Host) Proxy.newProxyInstance(
            LinuxWindowsController.Host.class.getClassLoader(),
            new Class<?>[] {LinuxWindowsController.Host.class}, (proxy, method, args) -> {
                switch (method.getName()) {
                    case "iconLookup": return LinuxWindowIcons.Lookup.NONE;
                    case "pageHost": return com.termux.app.page.PageHost.NONE;
                    case "moves": return moves;
                    case "addWindow": asked.add("open " + args[0]); if (!fillsATileElsewhere) moves++; return null;
                    case "addWindowAside": asked.add("aside " + args[0]); ((Runnable) args[3]).run(); return null;
                    case "goToWindow": asked.add("go to " + args[0]); moves++; return null;
                    default: return zero(method.getReturnType());
                }
            }));
        controller.start();
        idle();
        WaylandAppRunner.shared(app).processStarted("firefox", PID);
        controller.appOpening("firefox", "Firefox");
    }

    private void idle() {
        shadowOf(Looper.getMainLooper()).idle();
    }

    private void windowOpens() throws Exception {
        windowOpens(ID, PID);
    }

    private void windowOpens(long id, int pid) throws Exception {
        callback.onWindowCreated(id, "New Tab", "firefox-default", pid, 0, 0L);
        idle();
    }

    private void appAsksForItsWindow() throws Exception {
        callback.onActivationRequest(ID);
        idle();
    }

    @Test public void aUserWhoWaitsIsTakenToIt() throws Exception {
        windowOpens();
        assertEquals(Arrays.asList("open 1"), asked);
    }

    /** Away and back at the place of the tap: they went on with something else. */
    @Test public void aUserWhoWentElsewhereStaysThereAndIsTold() throws Exception {
        moves += 2;
        windowOpens();
        appAsksForItsWindow();
        assertEquals(Arrays.asList("aside 1"), asked);
        assertTrue("its mark asks for the user", controller.asksForUser(ID));
        AppNoticeItem notice = AppNotice.hostFor(activity).activeItem();
        assertEquals("Firefox is open", notice.title.toString());
        notice.onActivate.run();
        assertEquals("go to 1", asked.get(asked.size() - 1));
    }

    @Test public void aUserWhoLeavesTheNewWindowIsNotPulledBackByIt() throws Exception {
        windowOpens();
        moves++;
        appAsksForItsWindow();
        assertEquals(Arrays.asList("open 1"), asked);
    }

    /** A saved Workspace opening at start, the user on Home: Firefox's own request pulled them to it. */
    @Test public void aWindowThatFilledATileElsewhereTakesNobodyThere() throws Exception {
        fillsATileElsewhere = true;
        windowOpens();
        appAsksForItsWindow();
        assertEquals(Arrays.asList("open 1"), asked);
    }

    /** Both tapped, and waited for: going to the first is the launcher's doing. */
    @Test public void aSecondAppTappedIsGoneToAfterTheFirst() throws Exception {
        WaylandAppRunner.shared(app).processStarted("gimp", PID + 1);
        controller.appOpening("gimp", "GIMP");
        windowOpens();
        windowOpens(2L, PID + 1);
        assertEquals(Arrays.asList("open 1", "open 2"), asked);
    }

    /** It never came up from that tap; a shell starts it now, and its user waits for it. */
    @Test public void aTapThatOpenedNothingIsForgotten() throws Exception {
        moves++;
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(LinuxOpenings.WAIT_MS));
        windowOpens();
        assertEquals(Arrays.asList("open 1"), asked);
    }

    /** A second `firefox URL` long after: the running one asks, and its window comes in front. */
    @Test public void anAppThatAsksLaterIsBroughtInFront() throws Exception {
        windowOpens();
        moves++;
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(LinuxOpenings.OPENING_MS));
        appAsksForItsWindow();
        assertEquals(Arrays.asList("open 1", "go to 1"), asked);
    }
}
