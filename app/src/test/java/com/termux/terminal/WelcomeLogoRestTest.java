package com.termux.terminal;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.app.Application;
import android.graphics.Bitmap;

import com.termux.app.terminal.WelcomeLogo;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.util.ReflectionHelpers;

import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.Arrays;

/** The welcome's logo on the Standard engine: left while it still plays, it stands finished on the way back. */
@RunWith(RobolectricTestRunner.class)
@Config(application = Application.class)
public class WelcomeLogoRestTest {

    private static final int LOGO = WelcomeLogo.IMAGE;

    private static TerminalEmulator terminal() {
        TerminalEmulator terminal = new TerminalEmulator(new TerminalOutput() {
            @Override public void write(byte[] data, int offset, int count) { }
            @Override public void titleChanged(String oldTitle, String newTitle) { }
            @Override public void onCopyTextToClipboard(String text) { }
            @Override public void onPasteTextFromClipboard() { }
            @Override public void onBell() { }
            @Override public void onColorsChanged() { }
            @Override public void postTerminalUpdate(Runnable update) { update.run(); }
        }, false, 41, 10, 10, 20, 50, null);
        KittyGraphicsProtocol kitty = ReflectionHelpers.getField(terminal, "mKittyGraphics");
        kitty.decoder = Runnable::run;
        return terminal;
    }

    private static void show(TerminalEmulator terminal, String asset) throws Exception {
        byte[] bytes = Files.readAllBytes(Paths.get("src/main/assets/motd/" + asset));
        terminal.append(bytes, bytes.length);
    }

    private static int[] shown(TerminalEmulator terminal) {
        assertEquals(1, terminal.kittyPlacementsFor(LOGO).size());
        Bitmap bitmap = terminal.kittyPlacementsFor(LOGO).get(0).bitmap;
        int[] pixels = new int[bitmap.getWidth() * bitmap.getHeight()];
        bitmap.getPixels(pixels, 0, bitmap.getWidth(), 0, 0, bitmap.getWidth(), bitmap.getHeight());
        return pixels;
    }

    @Test public void aTerminalLeftWhileItPlaysComesBackToTheWholeLogo() throws Exception {
        TerminalEmulator terminal = terminal();
        terminal.setKittyAnimationsVisible(false);
        show(terminal, "play-dark");
        int[] opening = shown(terminal);
        KittyGraphicsProtocol kitty = ReflectionHelpers.getField(terminal, "mKittyGraphics");
        KittyImageStore store = ReflectionHelpers.getField(kitty, "store");
        KittyImageStore.Entry entry = store.get(LOGO);
        Bitmap last = KittyImageStore.frameBitmap(entry, KittyImageStore.frameCount(entry));
        int[] logo = new int[opening.length];
        last.getPixels(logo, 0, last.getWidth(), 0, 0, last.getWidth(), last.getHeight());
        assertFalse(Arrays.equals(opening, logo));

        assertTrue(terminal.keepLastFrame(LOGO, WelcomeLogo.FRAMES));
        assertEquals("the frames are gone", 1, KittyImageStore.frameCount(entry));
        terminal.setKittyAnimationsVisible(true);
        assertArrayEquals(logo, shown(terminal));
    }

    /** The same by the protocol's own command, whose first frame gives way to the next at the same number. */
    @Test public void aStoppedAnimationWhoseFirstFrameGoesShowsTheNext() throws Exception {
        TerminalEmulator terminal = terminal();
        terminal.setKittyAnimationsVisible(false);
        show(terminal, "play-dark");
        int[] opening = shown(terminal);
        byte[] delete = ("\033_Ga=d,d=f,r=1,q=2,i=" + LOGO + "\033\\").getBytes(java.nio.charset.StandardCharsets.US_ASCII);
        for (int i = 0; i < 20; i++) terminal.append(delete, delete.length);
        assertFalse(Arrays.equals(opening, shown(terminal)));
    }

    /** A shell that is slow to start prints its welcome late, and the logo still arrives in full. */
    @Test public void aWelcomeThatComesLateIsNotCutShort() throws Exception {
        TerminalSession session = new TerminalSession("sh", "/", new String[0], new String[0], 100, null);
        TerminalEmulator terminal = terminal();
        ReflectionHelpers.setField(session, "mEmulator", terminal);
        WelcomeLogo.rest(session, new android.os.Handler(android.os.Looper.getMainLooper()));
        pass(2800);
        show(terminal, "play-dark");
        byte[] prompt = "\r\n\n\n\n$ ".getBytes(java.nio.charset.StandardCharsets.US_ASCII);
        terminal.append(prompt, prompt.length);
        pass(1500);
        assertEquals("it still plays", WelcomeLogo.FRAMES, frames(terminal));
        pass(6000);
        assertEquals(1, frames(terminal));
    }

    private static void pass(long millis) {
        org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(millis));
    }

    private static int frames(TerminalEmulator terminal) {
        KittyGraphicsProtocol kitty = ReflectionHelpers.getField(terminal, "mKittyGraphics");
        KittyImageStore store = ReflectionHelpers.getField(kitty, "store");
        return KittyImageStore.frameCount(store.get(LOGO));
    }
}
