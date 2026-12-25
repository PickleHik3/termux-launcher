package com.termux.app.x11;

import static org.junit.Assert.assertEquals;
import static org.robolectric.Shadows.shadowOf;

import android.app.Activity;
import android.app.Application;
import android.content.Context;
import android.hardware.input.InputManager;
import android.os.Build;
import android.os.Looper;

import com.termux.x11.LorieHost;
import com.termux.x11.LorieView;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.util.ReflectionHelpers;
import org.robolectric.util.ReflectionHelpers.ClassParameter;

import java.time.Duration;
import java.util.List;

/** Android's InputManager lives as long as the process: a handler left in it kept each reloaded activity. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.P, application = Application.class, instrumentedPackages = {"com.termux.x11"})
public class LorieHostInputHandlerTest {

    private final Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
    private final LorieHost host = new LorieHost(activity, new LorieHost.Callbacks() { });

    private int listening() {
        InputManager manager = (InputManager) activity.getSystemService(Context.INPUT_SERVICE);
        List<?> listeners = ReflectionHelpers.getField(manager, "mInputDeviceListeners");
        return listeners.size();
    }

    @Test
    public void theHandlerStopsListeningWithItsHost() {
        int before = listening();
        host.setLorieView(new LorieView(activity, null));
        int one = listening() - before;
        host.setLorieView(new LorieView(activity, null));
        assertEquals("a second view replaces the first one's handler", one, listening() - before);
        host.release();
        assertEquals(before, listening());
    }

    @Test
    public void theHandlerStopsListeningWhenThePageGoes() {
        int before = listening();
        host.setLorieView(new LorieView(activity, null));
        host.setLorieView(null);
        assertEquals(before, listening());
    }

    /** The end of a pinch waits a moment for the X server: a reload in that moment closed the launcher. */
    @Test
    public void aPinchThatEndsAsThePageGoesIsLetGo() {
        LorieView view = new LorieView(activity, null);
        host.setLorieView(view);
        // The server's reply to the serial a handler starts with.
        ReflectionHelpers.callInstanceMethod(view, "onSyncReply", ClassParameter.from(int.class, -1));
        host.release();
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(100));
    }
}
