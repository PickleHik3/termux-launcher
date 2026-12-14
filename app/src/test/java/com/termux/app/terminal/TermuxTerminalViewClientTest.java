package com.termux.app.terminal;

import android.app.Application;
import android.os.Build;
import android.view.KeyEvent;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.shared.termux.settings.preferences.TermuxAppSharedPreferences;
import com.termux.view.TerminalView;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.io.IOException;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

/**
 * The view client against a {@link FakeTerminalHost}: what it reads out of properties, what it
 * latches from the volume keys, and what it does to the font size, with no activity in sight.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.P, application = Application.class)
public class TermuxTerminalViewClientTest {

    @Test
    public void modifiersAreUnlatchedWithoutAnExtraKeysRowOrAHeldVolumeKey() throws IOException {
        FakeTerminalHost host = host("volume-keys=virtual");
        TermuxTerminalViewClient client = client(host);

        assertFalse(client.readControlKey());
        assertFalse(client.readAltKey());
        assertFalse(client.readShiftKey());
        assertFalse(client.readFnKey());
    }

    @Test
    public void volumeKeysLatchCtrlAndFnWhileTheyActAsVirtualKeys() throws IOException {
        FakeTerminalHost host = host("volume-keys=virtual");
        TermuxTerminalViewClient client = client(host);

        assertTrue(client.onKeyDown(KeyEvent.KEYCODE_VOLUME_DOWN,
            new KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_VOLUME_DOWN), null));
        assertTrue(client.readControlKey());
        assertFalse(client.readFnKey());

        // Volume up latches the Fn key, which only the code point route reads: fn+k is the
        // writing mode toggle, and it consumes the character rather than writing it.
        assertTrue(client.onKeyDown(KeyEvent.KEYCODE_VOLUME_UP,
            new KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_VOLUME_UP), null));
        assertTrue(client.onCodePoint('k', false, null));
        assertEquals(1, host.toolbarToggles);
        // Alt and shift have no virtual key, so they stay unlatched.
        assertFalse(client.readAltKey());
        assertFalse(client.readShiftKey());

        assertTrue(client.onKeyUp(KeyEvent.KEYCODE_VOLUME_DOWN,
            new KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_VOLUME_DOWN)));
        assertFalse(client.readControlKey());
    }

    @Test
    public void volumeKeysAreLeftAloneWhenTheyControlVolume() throws IOException {
        FakeTerminalHost host = host("volume-keys=volume");
        TermuxTerminalViewClient client = client(host);

        assertFalse(client.onKeyDown(KeyEvent.KEYCODE_VOLUME_DOWN,
            new KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_VOLUME_DOWN), null));
        assertFalse(client.readControlKey());
    }

    @Test
    public void backButtonMappingFollowsTheBackKeyProperty() throws IOException {
        assertFalse(client(host("back-key=back")).shouldBackButtonBeMappedToEscape());
        assertTrue(client(host("back-key=escape")).shouldBackButtonBeMappedToEscape());
    }

    @Test
    public void passingCtrlSpaceToAndroidIsOffByDefaultAndFollowsTheSetting() throws IOException {
        FakeTerminalHost host = host();
        TermuxTerminalViewClient client = client(host);
        assertFalse(client.shouldPassCtrlSpaceToAndroid());

        host.preferences().setPassCtrlSpaceToAndroidEnabled(true);
        assertTrue(client.shouldPassCtrlSpaceToAndroid());
        // Independent of the ctrl-space-workaround property.
        assertFalse(client.shouldUseCtrlSpaceWorkaround());
    }

    @Test
    public void charBasedInputAndCtrlSpaceWorkaroundFollowTheirProperties() throws IOException {
        TermuxTerminalViewClient off = client(host());
        assertFalse(off.shouldEnforceCharBasedInput());
        assertFalse(off.shouldUseCtrlSpaceWorkaround());

        TermuxTerminalViewClient on = client(host(
            "enforce-char-based-input=true", "ctrl-space-workaround=true"));
        assertTrue(on.shouldEnforceCharBasedInput());
        assertTrue(on.shouldUseCtrlSpaceWorkaround());
    }

    @Test
    public void aModalSurfaceThatClaimsAStrokeEndsTheKeyPass() throws IOException {
        FakeTerminalHost host = host();
        host.overlaysConsume = true;
        TermuxTerminalViewClient client = client(host);

        assertTrue(client.onKeyDown(KeyEvent.KEYCODE_A,
            new KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_A), null));
        assertTrue(client.onKeyUp(KeyEvent.KEYCODE_A,
            new KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_A)));
        assertTrue(client.onCodePoint('a', false, null));
    }

    @Test
    public void copyModeRaisesTheSelectionLegendAndTakesItDownAgain() throws IOException {
        FakeTerminalHost host = host();
        TermuxTerminalViewClient client = client(host);

        client.copyModeChanged(true);
        assertEquals(com.termux.app.terminal.TerminalModeHintCard.Mode.SELECTION, host.modeHint);
        client.copyModeChanged(false);
        assertNull(host.modeHint);
    }

    @Test
    public void terminalIsSelectedWhenThereIsNoToolbarPagerToSelectIn() throws IOException {
        FakeTerminalHost host = host();
        host.hasToolbar = false;
        assertTrue(client(host).isTerminalViewSelected());
    }

    @Test
    public void aSizeSetInSettingsReachesEveryPaneNotJustTheFocusedOne() throws IOException {
        FakeTerminalHost host = host();

        client(host).applyGlobalFontSize();

        assertTrue(host.called("refreshPaneFontSizes"));
        assertEquals(1, host.flushDockRequests);
    }

    @Test
    public void pinchesInsideTheDeadZoneAreLeftToTheView() throws IOException {
        FakeTerminalHost host = host();
        TermuxTerminalViewClient client = client(host);
        int size = host.preferences.getFontSize();

        assertEquals(1.05f, client.onScale(1.05f), 0.0001f);
        assertEquals(0.95f, client.onScale(0.95f), 0.0001f);
        assertEquals(0, host.paneFontSize);
        assertEquals(size, host.preferences.getFontSize());
    }

    @Test
    public void pinchesOutsideTheDeadZoneStepTheFocusedPaneFontSize() throws IOException {
        FakeTerminalHost host = host();
        TermuxTerminalViewClient client = client(host);
        int expected = host.preferences.stepFontSize(host.preferences.getFontSize(), true);

        assertEquals(1.0f, client.onScale(1.4f), 0.0001f);
        assertEquals(expected, host.paneFontSize);
        assertTrue(host.flushDockRequests > 0);
    }

    @Test
    public void repeatedPinchesClampAtThePreferenceBounds() throws IOException {
        FakeTerminalHost host = host();
        TermuxTerminalViewClient client = client(host);

        for (int i = 0; i < 200; i++) client.onScale(1.4f);
        assertEquals(fixedPoint(host.preferences, true), host.paneFontSize);

        for (int i = 0; i < 400; i++) client.onScale(0.6f);
        assertEquals(fixedPoint(host.preferences, false), host.paneFontSize);
    }

    /** Where {@link TermuxAppSharedPreferences#stepFontSize} stops moving, i.e. the clamp. */
    private static int fixedPoint(@NonNull TermuxAppSharedPreferences preferences, boolean increase) {
        int size = preferences.getFontSize();
        for (int i = 0; i < 500; i++) {
            int next = preferences.stepFontSize(size, increase);
            if (next == size) return size;
            size = next;
        }
        throw new AssertionError("font size never settled");
    }

    // ---- What the Display page may claim ---------------------------------------------------

    private static KeyEvent ctrlAlt(int keyCode) {
        return new KeyEvent(0L, 0L, KeyEvent.ACTION_DOWN, keyCode, 0,
            KeyEvent.META_CTRL_ON | KeyEvent.META_CTRL_LEFT_ON
                | KeyEvent.META_ALT_ON | KeyEvent.META_ALT_LEFT_ON);
    }

    @Test
    public void aBoundCtrlAltStrokeIsTheLaunchers() throws IOException {
        TerminalKeyBindingResolver.installConfigForTesting(TerminalBindingConfig.parse(
            "map ctrl+alt+f11 send-text x\n",
            com.termux.launcherctl.LauncherToolRegistry.getInstance(), true));
        try {
            TermuxTerminalViewClient client = client(host());

            assertTrue(client.consumeLauncherChord(ctrlAlt(KeyEvent.KEYCODE_F11)));
        } finally {
            TerminalKeyBindingResolver.resetForTesting();
        }
    }

    @Test
    public void anUnboundCtrlAltStrokeIsLeftToTheDisplay() throws IOException {
        TerminalKeyBindingResolver.installConfigForTesting(TerminalBindingConfig.parse(
            "map ctrl+alt+f11 send-text x\n",
            com.termux.launcherctl.LauncherToolRegistry.getInstance(), true));
        try {
            TermuxTerminalViewClient client = client(host());
            KeyEvent stroke = ctrlAlt(KeyEvent.KEYCODE_F12);
            assertEquals("the stroke this test relies on being unbound",
                TerminalKeyBindingResolver.Step.Kind.NONE,
                TerminalKeyBindingResolver.getInstance().advance(stroke,
                    TerminalActionDispatcher.getInstance().actionContext()).kind);

            // The terminal swallows it (its historical contract); a desktop on the Display page
            // gets to see its own Ctrl+Alt+T.
            assertFalse(client.consumeLauncherChord(stroke));
        } finally {
            TerminalKeyBindingResolver.resetForTesting();
        }
    }

    /**
     * Over an app window (the Display, a Linux window) a stroke the user bound in their own file
     * is the launcher's whatever its shape; elsewhere the gate leaves it to the terminal's own
     * handling, and a stroke nobody bound goes to the app.
     */
    @Test
    public void aStrokeTheUserBoundIsTheLaunchersOverAnAppWindow() throws IOException {
        TerminalKeyBindingResolver.installConfigForTesting(TerminalBindingConfig.parse(
            "map ctrl+f11 send-text x\n",
            com.termux.launcherctl.LauncherToolRegistry.getInstance(), true));
        try {
            TermuxTerminalViewClient client = client(host());
            KeyEvent bound = new KeyEvent(0L, 0L, KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_F11, 0,
                KeyEvent.META_CTRL_ON | KeyEvent.META_CTRL_LEFT_ON);
            KeyEvent unbound = new KeyEvent(0L, 0L, KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_F12, 0,
                KeyEvent.META_CTRL_ON | KeyEvent.META_CTRL_LEFT_ON);

            assertTrue(client.consumeLauncherChord(bound, true));
            assertFalse("away from an app window the gate asks only the leader",
                client.consumeLauncherChord(bound, false));
            assertFalse(client.consumeLauncherChord(unbound, true));
        } finally {
            TerminalKeyBindingResolver.resetForTesting();
        }
    }

    @Test
    public void aStrokeWithoutBothModifiersIsNeverTheLaunchers() throws IOException {
        TermuxTerminalViewClient client = client(host());

        assertFalse(client.consumeLauncherChord(new KeyEvent(0L, 0L, KeyEvent.ACTION_DOWN,
            KeyEvent.KEYCODE_C, 0, KeyEvent.META_CTRL_ON | KeyEvent.META_CTRL_LEFT_ON)));
        assertFalse(client.consumeLauncherChord(new KeyEvent(0L, 0L, KeyEvent.ACTION_DOWN,
            KeyEvent.KEYCODE_TAB, 0, KeyEvent.META_ALT_ON | KeyEvent.META_ALT_LEFT_ON)));
    }

    @Test
    public void backsReleaseIsLeftToTheActivityWhenNoTerminalRuns() throws IOException {
        // A focused view with no emulator: Home before the Terminal was ever opened. The release
        // used to finish the activity here, ahead of the Back order that closes the drawer.
        FakeTerminalHost host = host();
        host.focusedView = new TerminalView(FakeTerminalHost.testContext(), null);
        TermuxTerminalViewClient client = client(host);

        assertFalse(client.onKeyUp(KeyEvent.KEYCODE_BACK,
            new KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_BACK)));
        assertFalse(host.calls.contains("finishActivityIfNotFinishing"));
    }

    private static TermuxTerminalViewClient client(@NonNull FakeTerminalHost host) {
        return new TermuxTerminalViewClient(FakeTerminalHost.testContext(), host, null);
    }

    private static FakeTerminalHost host(String... propertyLines) throws IOException {
        return new FakeTerminalHost(FakeTerminalHost.testContext(), FakeTerminalHost.testProperties(propertyLines));
    }

}
