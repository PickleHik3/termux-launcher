package com.termux.app.wayland;

import static org.junit.Assert.assertEquals;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.x11.X11AppSettings;

import org.junit.Test;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Which touch mode a Linux window takes: its app's own, the display's, else Touch. */
public class LinuxTouchModesTest {

    private static final String TRACKPAD = X11AppSettings.TOUCH_TRACKPAD;
    private static final String TOUCH = X11AppSettings.TOUCH_TOUCH;
    private static final String DIRECT = X11AppSettings.TOUCH_DIRECT;

    private final Map<String, String> overrides = new HashMap<>();
    private final Map<String, String> classes = new HashMap<>();
    private final List<Runnable> queued = new ArrayList<>();
    private String global;
    private String desktop;

    private final LinuxTouchModes modes = new LinuxTouchModes(new LinuxTouchModes.Source() {
        @Nullable @Override public String globalMode() {
            return global;
        }

        @Nullable @Override public String overrideOf(@NonNull String appId) {
            return overrides.get(appId);
        }

        @Override public boolean followsDisplay(@NonNull String appId) {
            return appId.equals(desktop);
        }

        @Nullable @Override public String appIdFor(@NonNull String wmClass) {
            return classes.get(wmClass);
        }
    }, queued::add);

    private void runQueued() {
        List<Runnable> now = new ArrayList<>(queued);
        queued.clear();
        for (Runnable r : now) r.run();
    }

    @Test
    public void resolveTakesAValidOverrideThenAValidDisplayModeThenTouch() {
        assertEquals(DIRECT, LinuxTouchModes.resolve(TRACKPAD, DIRECT));
        assertEquals(DIRECT, LinuxTouchModes.resolve(TRACKPAD, null));
        assertEquals(DIRECT, LinuxTouchModes.resolve(TRACKPAD, "9"));
        assertEquals(TOUCH, LinuxTouchModes.resolve(null, null));
        assertEquals(TOUCH, LinuxTouchModes.resolve("bogus", ""));
        assertEquals(DIRECT, LinuxTouchModes.resolve(null, DIRECT));
    }

    @Test
    public void aStoredTrackpadReadsAsDirectAndIsNotRewritten() {
        assertEquals(DIRECT, LinuxTouchModes.resolve(TOUCH, TRACKPAD));
        assertEquals(DIRECT, LinuxTouchModes.resolve(TRACKPAD, null));
        global = TOUCH;
        overrides.put("app", TRACKPAD);
        assertEquals(DIRECT, modes.modeFor("app", ""));
        assertEquals(TRACKPAD, overrides.get("app"));
    }

    @Test
    public void aStartedAppsOverrideAppliesAtOnce() {
        global = TOUCH;
        overrides.put("herdr", DIRECT);
        assertEquals(DIRECT, modes.modeFor("herdr", "dev.herdr"));
        assertEquals(TOUCH, modes.modeFor("other", ""));
    }

    @Test
    public void theDisplaysModeIsReadLive() {
        global = TOUCH;
        assertEquals(TOUCH, modes.modeFor("app", ""));
        global = DIRECT;
        assertEquals(DIRECT, modes.modeFor("app", ""));
    }

    @Test
    public void aClassFollowsTheDisplayUntilItsAppIsFound() {
        global = TOUCH;
        classes.put("firefox", "firefox-app");
        overrides.put("firefox-app", DIRECT);
        assertEquals(TOUCH, modes.modeFor(null, "firefox"));
        runQueued();
        assertEquals(DIRECT, modes.modeFor(null, "firefox"));
    }

    @Test
    public void overridesAreKeptUntilInvalidated() {
        global = TOUCH;
        overrides.put("app", DIRECT);
        assertEquals(DIRECT, modes.modeFor("app", ""));
        overrides.put("app", TOUCH);
        assertEquals(DIRECT, modes.modeFor("app", ""));
        modes.invalidate();
        assertEquals(TOUCH, modes.modeFor("app", ""));
    }

    @Test
    public void aLateAnswerFromBeforeAnInvalidateIsDropped() {
        global = TOUCH;
        classes.put("c", "app");
        overrides.put("app", DIRECT);
        modes.modeFor(null, "c");
        modes.invalidate();
        runQueued();
        assertEquals(TOUCH, modes.modeFor(null, "c"));
    }

    @Test
    public void theRunningDesktopFollowsTheDisplay() {
        global = TRACKPAD;
        desktop = "xfce";
        overrides.put("xfce", DIRECT);
        assertEquals(TRACKPAD, modes.modeFor("xfce", ""));
    }
}
