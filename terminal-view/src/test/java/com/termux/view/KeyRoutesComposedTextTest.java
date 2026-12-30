package com.termux.view;

import static org.junit.Assert.assertEquals;

import android.view.KeyCharacterMap;
import android.view.KeyEvent;

import com.termux.terminal.CapturingSession;

import org.junit.After;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import org.robolectric.annotation.Implementation;
import org.robolectric.annotation.Implements;
import org.robolectric.annotation.RealObject;
import org.robolectric.shadows.ShadowKeyCharacterMap;

/**
 * Text a hardware keyboard's layout composes (Alt Gr characters, dead keys) reaches a program that
 * turned the kitty keyboard protocol on as text, and a chord still reaches it as a chord.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28, shadows = {KeyRoutesComposedTextTest.Layout.class, KeyRoutesComposedTextTest.DeadKeys.class})
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class KeyRoutesComposedTextTest {

    private static final char ACUTE = 0x00B4, TILDE = 0x02DC;
    private static final int ALT_GR = KeyEvent.META_ALT_ON | KeyEvent.META_ALT_RIGHT_ON;
    private static final int LEFT_ALT = KeyEvent.META_ALT_ON | KeyEvent.META_ALT_LEFT_ON;
    private static final int CTRL = KeyEvent.META_CTRL_ON | KeyEvent.META_CTRL_LEFT_ON;
    private static final int SHIFT = KeyEvent.META_SHIFT_ON | KeyEvent.META_SHIFT_LEFT_ON;
    /** Every set of flags a program can ask for, off included. */
    private static final int ALL_FLAGS = 31;

    /** Q is @ with Alt Gr (German), ' a dead acute with Alt Gr (US International), ` a dead tilde bare (ABNT2). */
    @Implements(KeyEvent.class)
    public static class Layout {
        @RealObject KeyEvent real;

        @Implementation
        protected int getUnicodeChar() {
            return getUnicodeChar(real.getMetaState());
        }

        @Implementation
        protected int getUnicodeChar(int meta) {
            boolean altGr = (meta & KeyEvent.META_ALT_RIGHT_ON) != 0;
            boolean shift = (meta & KeyEvent.META_SHIFT_ON) != 0;
            switch (real.getKeyCode()) {
                case KeyEvent.KEYCODE_Q: return altGr ? '@' : shift ? 'Q' : 'q';
                case KeyEvent.KEYCODE_A: return shift ? 'A' : 'a';
                case KeyEvent.KEYCODE_APOSTROPHE: return altGr ? ACUTE | KeyCharacterMap.COMBINING_ACCENT : '\'';
                case KeyEvent.KEYCODE_GRAVE: return TILDE | KeyCharacterMap.COMBINING_ACCENT;
                default: return 0;
            }
        }
    }

    @Implements(KeyCharacterMap.class)
    public static class DeadKeys extends ShadowKeyCharacterMap {
        @Implementation
        protected static int getDeadChar(int accent, int c) {
            if (accent == ACUTE) return c == 'a' ? 'á' : c == 'A' ? 'Á' : 0;
            return accent == TILDE && c == 'a' ? 'ã' : 0;
        }
    }

    @After
    public void restore() {
        CapturingSession.inputPropertyForTests(null);
    }

    private static KeyRouteRig rig(int flags) {
        KeyRouteRig rig = new KeyRouteRig(false, null);
        if (flags != 0) rig.feed("\033[>" + flags + "u");
        rig.drain();
        return rig;
    }

    /** Presses and lets go of {@code keyCode}; everything it sent. */
    private static String type(KeyRouteRig rig, int keyCode, int meta) {
        rig.view.onKeyDown(keyCode, KeyRouteRig.event(KeyEvent.ACTION_DOWN, keyCode, 0, meta));
        rig.view.onKeyUp(keyCode, KeyRouteRig.event(KeyEvent.ACTION_UP, keyCode, 0, meta));
        return rig.drain();
    }

    private static String utf8(String text) {
        return new String(text.getBytes(java.nio.charset.StandardCharsets.UTF_8), java.nio.charset.StandardCharsets.ISO_8859_1);
    }

    @Test
    public void altGrTypesItsCharacterWhateverTheProgramAskedFor() {
        for (int flags = 0; flags <= ALL_FLAGS; flags++)
            pressOnly(rig(flags), KeyEvent.KEYCODE_Q, ALT_GR, flags, "@");
    }

    @Test
    public void aDeadKeyComposesWithTheNextKeyWhateverTheProgramAskedFor() {
        for (int flags = 0; flags <= ALL_FLAGS; flags++) {
            KeyRouteRig rig = rig(flags);
            pressOnly(rig, KeyEvent.KEYCODE_APOSTROPHE, ALT_GR, flags, "");
            pressOnly(rig, KeyEvent.KEYCODE_A, 0, flags, "á");
            pressOnly(rig, KeyEvent.KEYCODE_APOSTROPHE, ALT_GR, flags, "");
            pressOnly(rig, KeyEvent.KEYCODE_A, SHIFT, flags, "Á");
            assertEquals("flags " + flags, "", type(rig, KeyEvent.KEYCODE_GRAVE, 0));
            pressOnly(rig, KeyEvent.KEYCODE_A, 0, flags, "ã");
        }
    }

    private static void pressOnly(KeyRouteRig rig, int keyCode, int meta, int flags, String expected) {
        rig.view.onKeyDown(keyCode, KeyRouteRig.event(KeyEvent.ACTION_DOWN, keyCode, 0, meta));
        assertEquals("flags " + flags, utf8(expected), rig.drain());
    }

    @Test
    public void aKeyLetGoWhileAnAccentWaitsIsStillReported() {
        KeyRouteRig rig = rig(2 | 8);
        rig.view.onKeyDown(KeyEvent.KEYCODE_A, KeyRouteRig.event(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_A, 0, 0));
        rig.drain();
        type(rig, KeyEvent.KEYCODE_GRAVE, 0);
        rig.view.onKeyUp(KeyEvent.KEYCODE_A, KeyRouteRig.event(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_A, 0, 0));
        assertEquals("\033[97;1:3u", rig.drain());
    }

    @Test
    public void chordsStayTheProtocols() {
        assertEquals("\033[113;3u", type(rig(1), KeyEvent.KEYCODE_Q, LEFT_ALT));
        assertEquals("\033[113;5u", type(rig(1), KeyEvent.KEYCODE_Q, CTRL));
        assertEquals("\033[113;7u", type(rig(1), KeyEvent.KEYCODE_Q, CTRL | ALT_GR));
        // A chord while an accent waits is the chord, and the accent goes on waiting.
        KeyRouteRig rig = rig(1);
        type(rig, KeyEvent.KEYCODE_GRAVE, 0);
        assertEquals("\033[97;5u", type(rig, KeyEvent.KEYCODE_A, CTRL));
        assertEquals("\033[27u", type(rig, KeyEvent.KEYCODE_ESCAPE, 0));
        assertEquals(utf8("ã"), type(rig, KeyEvent.KEYCODE_A, 0));
    }

    @Test
    public void altGrOnAKeyItMakesNothingOfIsStillAlt() {
        assertEquals("\033[97;3u", type(rig(1), KeyEvent.KEYCODE_A, ALT_GR));
    }
}
