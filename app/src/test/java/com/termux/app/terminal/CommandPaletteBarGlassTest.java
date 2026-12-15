package com.termux.app.terminal;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.app.Application;
import android.graphics.Rect;
import android.graphics.RectF;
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

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;

/**
 * The palette in the control bar's own glass: it asks the bar's morph for its height and wears no
 * glass, shadow or strip of its own; typing retargets the morph and closing hands it back.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.P, application = Application.class, qualifiers = "w411dp-h891dp")
@ConscryptMode(ConscryptMode.Mode.OFF)
public class CommandPaletteBarGlassTest {

    @Test
    public void openingAsksTheBarForTheWantedHeightAndWearsNoGlassOfItsOwn() {
        Fixture f = new Fixture();
        f.palette.toggle();

        assertTrue(f.palette.isOpen());
        assertEquals("one request on open", 1, f.trmx.asked.size());
        assertTrue("the wanted height, at least the query line", f.trmx.asked.get(0) > 0f);
        assertTrue("the view draws content only", overBarGlass(f.palette));
        assertEquals("no panel glass", View.INVISIBLE, f.glass.getVisibility());
        assertEquals("no blur", View.GONE, f.blur.getVisibility());
        RectF frame = ReflectionHelpers.getField(f.palette, "mFrame");
        assertEquals("the frame ends on the bar's row", f.trmx.bar.top, frame.bottom, 0.5f);
        assertTrue("the content stands inside the outline's sides",
            frame.left > f.trmx.bar.left && frame.right < f.trmx.bar.right);
    }

    @Test
    public void theContentFollowsTheBarsRowWhenItSettlesAfterTheOpen() {
        Fixture f = new Fixture();
        f.palette.toggle();
        // Opened from a Workspace: the bar settles from its two rows into the one row, its row
        // top a row lower than when the palette placed itself.
        int row = Math.round(52f * f.paletteHost.getResources().getDisplayMetrics().density);
        f.trmx.bar.offset(0, row);
        long t = 1_000_000_000L;
        f.palette.doFrame(t += 16_000_000L);

        RectF frame = ReflectionHelpers.getField(f.palette, "mFrame");
        int[] at = new int[2];
        f.paletteHost.getLocationOnScreen(at);
        assertEquals("the frame still ends on the bar's row", f.trmx.bar.top - at[1], frame.bottom, 0.5f);
        assertEquals("and starts at the outline's top, inside its inset",
            f.trmx.bar.top - at[1] - f.trmx.drawn
                + ReflectionHelpers.<Float>getField(f.palette, "mBarInsetPx"),
            frame.top, 0.5f);
    }

    @Test
    public void typingRetargetsTheBarWithoutAskingMoreThanOncePerChange() {
        Fixture f = new Fixture();
        f.palette.toggle();
        int before = f.trmx.asked.size();
        float opened = f.trmx.last();

        for (char c : "zzzz".toCharArray()) {
            int calls = f.trmx.asked.size();
            f.palette.handleSoftKeyboardCodePoint(c, false);
            assertTrue("at most one retarget per keystroke", f.trmx.asked.size() - calls <= 1);
        }
        assertTrue("the results changed the height", f.trmx.asked.size() > before
            || f.trmx.last() == opened);
        assertTrue("the palette never lays the bar out itself", f.trmx.layouts == 0);
        assertTrue("still open in the bar", f.trmx.last() > 0f);
    }

    @Test
    public void closingSendsZeroAndNothingStaysDrawnOnceItLands() {
        Fixture f = new Fixture();
        f.palette.toggle();
        f.palette.collapse();

        assertEquals("the close is the morph back", 0f, f.trmx.last(), 0f);
        long t = 1_000_000_000L;
        for (int i = 0; i < 10; i++) f.palette.doFrame(t += 16_000_000L);
        assertEquals("settled shut", View.INVISIBLE, f.paletteHost.getVisibility());
    }

    @Test
    public void aMorphThatNeverLandsStillShutsAtTheBackstop() {
        Fixture f = new Fixture();
        f.palette.toggle();
        f.trmx.holdDrawn = true;
        f.palette.collapse();
        long t = 1_000_000_000L;
        f.palette.doFrame(t += 16_000_000L);
        assertEquals("still drawn before the backstop", View.VISIBLE, f.paletteHost.getVisibility());

        Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(800));
        f.palette.doFrame(t += 16_000_000L);
        assertEquals("shut at the backstop", View.INVISIBLE, f.paletteHost.getVisibility());
        assertEquals(0f, f.trmx.last(), 0f);
    }

    @Test
    public void theBarHoldingNoPaletteKeepsItsOwnGlass() {
        Fixture f = new Fixture();
        f.trmx.holds = false;
        f.palette.toggle();
        assertFalse(overBarGlass(f.palette));
        assertTrue("the bar was never asked", f.trmx.asked.isEmpty());
    }

    /**
     * Beside a rail the bar holds no palette, but under Trmx the palette is still the Dock's
     * extension: it wears the Dock's glass on its own view, draws its content only, and lets the
     * glass go as it shuts (the developer, 2026-12-13).
     */
    @Test
    public void besideARailThePaletteWearsTheDocksGlass() {
        Fixture f = new Fixture();
        f.trmx.holds = false;
        f.trmx.material = new CommandPaletteTrmxHost.Material(0xFF202020, 20, 0, 26f);
        f.palette.toggle();
        long t = 1_000_000_000L;
        for (int i = 0; i < 90; i++) f.palette.doFrame(t += 16_000_000L);
        assertSame("the Dock's glass is the palette's", f.trmx.dockGlass, f.dockGlass.getBackground());
        assertEquals(View.VISIBLE, f.dockGlass.getVisibility());
        assertEquals("no panel picture of its own", View.GONE, f.blur.getVisibility());
        assertTrue("the palette draws its content only",
            ReflectionHelpers.<Boolean>getField(
                ReflectionHelpers.<CommandPaletteView>getField(f.palette, "mView"), "mOverBarGlass"));
        f.palette.toggle();
        for (int i = 0; i < 90; i++) f.palette.doFrame(t += 16_000_000L);
        assertEquals(View.GONE, f.dockGlass.getVisibility());
        assertEquals("let go as it shut", 1, f.trmx.released);
    }

    /** Review P2: a palette shut at once (edit mode's preview, a pause) lets the Dock's glass go too. */
    @Test
    public void besideARailADismissLetsTheDocksGlassGo() {
        Fixture f = new Fixture();
        f.trmx.holds = false;
        f.trmx.material = new CommandPaletteTrmxHost.Material(0xFF202020, 20, 0, 26f);
        f.palette.toggle();
        f.palette.dismissImmediately();
        assertEquals(View.GONE, f.dockGlass.getVisibility());
        assertEquals(1, f.trmx.released);
    }

    private static boolean overBarGlass(TerminalCommandPaletteController palette) {
        return ReflectionHelpers.<Boolean>getField(palette, "mBarGlass");
    }

    /** A bar that holds the palette and morphs instantly, recording what it is asked. */
    private static final class BarHost implements CommandPaletteTrmxHost, CommandPaletteDockGlass.Source {
        Rect bar;
        boolean holds = true;
        boolean holdDrawn;
        float drawn;
        int layouts;
        final List<Float> asked = new ArrayList<>();

        float last() {
            return asked.isEmpty() ? -1f : asked.get(asked.size() - 1);
        }

        @Override public boolean barOnScreen(@NonNull Rect out) {
            out.set(bar);
            return true;
        }

        @Override public boolean barHoldsPalette() { return holds; }

        @Override public void setBarPalette(float px) {
            if (!asked.isEmpty() && asked.get(asked.size() - 1) == px) return;
            asked.add(px);
            if (!holdDrawn) drawn = px;
        }

        @Override public float barPaletteDrawnPx() { return drawn; }

        @Override public float barCornerPx() { return 26f; }

        CommandPaletteTrmxHost.Material material;
        final android.graphics.drawable.Drawable dockGlass =
            new android.graphics.drawable.ColorDrawable(0x40FFFFFF);
        int released;

        @Override public CommandPaletteTrmxHost.Material material() { return material; }

        @Override public android.graphics.drawable.Drawable dockGlass(@NonNull View anchor, float radiusPx) {
            return material == null ? null : dockGlass;
        }

        @Override public void releaseDockGlass(@NonNull View anchor) { released++; }
    }

    private static final class Fixture {
        final FakeCommandPaletteHost host;
        final TerminalCommandPaletteController palette;
        final BarHost trmx = new BarHost();
        final FrameLayout paletteHost;
        final FrameLayout glass;
        final ImageView blur;
        final View dockGlass;

        Fixture() {
            Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
            FrameLayout root = new FrameLayout(activity);
            paletteHost = new FrameLayout(activity);
            paletteHost.setId(R.id.command_palette_host);
            glass = new FrameLayout(activity);
            glass.setId(R.id.command_palette_glass);
            blur = new ImageView(activity);
            blur.setId(R.id.command_palette_blur);
            dockGlass = new View(activity);
            dockGlass.setId(R.id.command_palette_dock_glass);
            dockGlass.setVisibility(View.GONE);
            glass.addView(dockGlass, new FrameLayout.LayoutParams(0, 0));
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
