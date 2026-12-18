package com.termux.app.terminal;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.app.Application;
import android.graphics.Rect;
import android.os.Build;
import android.os.Looper;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ImageView;

import androidx.annotation.NonNull;

import com.termux.R;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.ConscryptMode;
import org.robolectric.util.ReflectionHelpers;


/**
 * Under Trmx the palette floats on a card of its own: it wears the glass the host gives it, draws
 * its content only, and lets the glass go however it shuts.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.P, application = Application.class, qualifiers = "w411dp-h891dp")
@ConscryptMode(ConscryptMode.Mode.OFF)
public class CommandPaletteCardGlassTest {

    @Test
    public void theCardWearsTheHostsGlassAndLetsItGoAsItShuts() {
        Fixture f = new Fixture();
        f.trmx.material = new CommandPaletteTrmxHost.Material(0xFF202020, 20, 0, 26f);
        f.palette.toggle();
        long t = 1_000_000_000L;
        for (int i = 0; i < 90; i++) f.palette.doFrame(t += 16_000_000L);
        assertSame("the host's glass is the card's", f.trmx.glass, f.cardGlass.getBackground());
        assertEquals(View.VISIBLE, f.cardGlass.getVisibility());
        assertEquals("no panel picture of its own", View.GONE, f.blur.getVisibility());
        assertTrue("the palette draws its content only",
            ReflectionHelpers.<Boolean>getField(
                ReflectionHelpers.<CommandPaletteView>getField(f.palette, "mView"), "mOverHostGlass"));
        f.palette.toggle();
        for (int i = 0; i < 90; i++) f.palette.doFrame(t += 16_000_000L);
        assertEquals(View.GONE, f.cardGlass.getVisibility());
        assertEquals("let go as it shut", 1, f.trmx.released);
    }

    /** Review P2: a palette shut at once (edit mode's preview, a pause) lets the glass go too. */
    @Test
    public void aDismissLetsTheGlassGo() {
        Fixture f = new Fixture();
        f.trmx.material = new CommandPaletteTrmxHost.Material(0xFF202020, 20, 0, 26f);
        f.palette.toggle();
        f.palette.dismissImmediately();
        assertEquals(View.GONE, f.cardGlass.getVisibility());
        assertEquals(1, f.trmx.released);
    }

    @Test
    public void theDockLightsItsSearchWhileThePaletteIsOpen() {
        Fixture f = new Fixture();
        f.palette.toggle();
        assertEquals(java.util.Arrays.asList(true), f.trmx.shown);
        f.palette.toggle();
        assertEquals("from the start of the close", java.util.Arrays.asList(true, false), f.trmx.shown);
        f.palette.toggle();
        f.palette.dismissImmediately();
        assertEquals(java.util.Arrays.asList(true, false, true, false), f.trmx.shown);
    }

    /**
     * Opened from the Dock's search, the card keeps growing from the Dock when the keyboard it
     * raised comes up under it: placed again, its seed follows the Dock, not the space bar.
     */
    @Test
    public void aCardOpenedFromTheDockKeepsItsSeedOnTheDockAsTheKeyboardRises() {
        Fixture f = new Fixture();
        f.palette.toggle();
        int[] at = new int[2];
        f.paletteHost.getLocationOnScreen(at);
        f.trmx.bar.offset(0, -300);
        f.host.spaceBar = new Rect(at[0] + 10, f.trmx.bar.bottom + 100, at[0] + 110,
            f.trmx.bar.bottom + 160);
        f.palette.onBarMoved();
        Shadows.shadowOf(Looper.getMainLooper()).idle();

        android.graphics.RectF seed = ReflectionHelpers.getField(f.palette, "mSeed");
        assertEquals("on the Dock's middle", f.trmx.bar.exactCenterX() - at[0], seed.centerX(), 0.5f);
        assertTrue("on the Dock, above the keys", seed.bottom < f.trmx.bar.bottom - at[1] + 1f);
    }

    /** A host with a bar on screen and a glass to give, recording what it lets go. */
    private static final class GlassHost implements CommandPaletteTrmxHost, CommandPaletteGlass.Source {
        Rect bar;
        CommandPaletteTrmxHost.Material material;
        final android.graphics.drawable.Drawable glass =
            new android.graphics.drawable.ColorDrawable(0x40FFFFFF);
        int released;

        @Override public boolean barOnScreen(@NonNull Rect out) {
            out.set(bar);
            return true;
        }

        @Override public CommandPaletteTrmxHost.Material material() { return material; }

        @Override public android.graphics.drawable.Drawable cardGlass(@NonNull View anchor, float radiusPx) {
            return material == null ? null : glass;
        }

        @Override public void releaseCardGlass(@NonNull View anchor) { released++; }

        final java.util.List<Boolean> shown = new java.util.ArrayList<>();

        @Override public void paletteShown(boolean open) { shown.add(open); }
    }

    private static final class Fixture {
        final FakeCommandPaletteHost host;
        final TerminalCommandPaletteController palette;
        final GlassHost trmx = new GlassHost();
        final FrameLayout paletteHost;
        final FrameLayout glass;
        final ImageView blur;
        final View cardGlass;

        Fixture() {
            Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
            FrameLayout root = new FrameLayout(activity);
            paletteHost = new FrameLayout(activity);
            paletteHost.setId(R.id.command_palette_host);
            glass = new FrameLayout(activity);
            glass.setId(R.id.command_palette_glass);
            blur = new ImageView(activity);
            blur.setId(R.id.command_palette_blur);
            cardGlass = new View(activity);
            cardGlass.setId(R.id.command_palette_card_glass);
            cardGlass.setVisibility(View.GONE);
            glass.addView(cardGlass, new FrameLayout.LayoutParams(0, 0));
            paletteHost.addView(glass);
            paletteHost.addView(blur);
            root.addView(paletteHost, new FrameLayout.LayoutParams(-1, -1));
            activity.setContentView(root);
            Shadows.shadowOf(Looper.getMainLooper()).idle();
            host = new FakeCommandPaletteHost(activity);
            host.viewRoot = root;
            palette = new TerminalCommandPaletteController(host, () -> "");
            int[] at = new int[2];
            paletteHost.getLocationOnScreen(at);
            int barTop = at[1] + paletteHost.getHeight() - 300;
            trmx.bar = new Rect(at[0], barTop, at[0] + paletteHost.getWidth(), barTop + 200);
            palette.setTrmxHost(trmx);
        }
    }
}
