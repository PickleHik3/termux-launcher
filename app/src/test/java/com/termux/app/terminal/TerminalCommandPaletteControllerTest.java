package com.termux.app.terminal;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.app.Application;
import android.os.Build;
import android.view.KeyEvent;
import android.widget.FrameLayout;
import android.widget.ImageView;

import com.termux.R;
import com.termux.launcherctl.LauncherToolRegistry;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.ConscryptMode;
import org.robolectric.util.ReflectionHelpers;

import java.util.Arrays;
import java.util.Collections;

/**
 * The command palette driven through its {@link TerminalCommandPaletteController.Host} alone: no
 * activity of ours behind it, only the three views it binds and a fake that counts what it was
 * asked.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.P, application = Application.class)
@ConscryptMode(ConscryptMode.Mode.OFF)
public class TerminalCommandPaletteControllerTest {

    @Test
    public void constructingAsksTheHostForNothingButItsContext() {
        FakeCommandPaletteHost host = hostWithViews();
        TerminalCommandPaletteController palette = new TerminalCommandPaletteController(host);

        assertFalse(palette.isOpen());
        assertEquals(Collections.emptyList(), host.interceptorCalls);
        assertEquals(0, host.cornersReads);
        assertEquals(0, host.floatingStyleReads);
        assertEquals(0, host.drawerCloses);
        assertEquals(0, host.sheetDismissals);
    }

    @Test
    public void openAndCollapseSwitchTheInterceptorOnceEach() {
        FakeCommandPaletteHost host = hostWithViews();
        TerminalCommandPaletteController palette =
            new TerminalCommandPaletteController(host, () -> "");

        palette.show();

        assertTrue(palette.isOpen());
        assertEquals(Collections.singletonList(true), host.interceptorCalls);
        assertEquals("the drawer yields to the palette", 1, host.drawerCloses);
        assertEquals("the sheets yield to the palette", 1, host.sheetDismissals);

        palette.collapse();

        assertFalse(palette.isOpen());
        assertEquals(Arrays.asList(true, false), host.interceptorCalls);
    }

    @Test
    public void backCollapsesAnOpenPalette() {
        FakeCommandPaletteHost host = hostWithViews();
        TerminalCommandPaletteController palette =
            new TerminalCommandPaletteController(host, () -> "");
        palette.show();

        assertTrue(palette.handleHardwareKey(KeyEvent.KEYCODE_BACK,
            new KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_BACK)));

        assertFalse(palette.isOpen());
        assertEquals(Arrays.asList(true, false), host.interceptorCalls);
    }

    /**
     * 2026-12-20, pre.11 tester report: a contact called often enough to earn a tile on the empty
     * palette crashed the palette on every open. Its call button was built with no icon, since
     * only a typed search loaded one, and drawing the button threw.
     */
    @Test
    public void aContactTileBeforeAnySearchCarriesItsCallIcon() {
        FakeCommandPaletteHost host = hostWithViews();
        new CommandPaletteActionStats(host.context()).recordRun(
            LauncherToolRegistry.TOOL_CONTACT_OPEN
                + " {\"contact_id\":7,\"lookup_key\":\"k7\",\"number\":\"+1 555\"}");
        org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper())
            .idleFor(java.time.Duration.ofSeconds(10));
        TerminalCommandPaletteController palette =
            new TerminalCommandPaletteController(host, () -> "");
        palette.show();
        // The contacts arrive as the loader hands them over, with access granted.
        ReflectionHelpers.setField(palette, "mContactsAccess", true);
        ReflectionHelpers.callInstanceMethod(palette, "onContactsLoaded",
            ReflectionHelpers.ClassParameter.from(java.util.List.class, Collections.singletonList(
                new CommandPaletteContacts.Contact("Ana", 7, "k7", false))));

        java.util.List<CommandPaletteView.Row> rows = ReflectionHelpers.getField(palette, "mRows");
        CommandPaletteView.Row tile = null;
        for (CommandPaletteView.Row row : rows) if ("Ana".equals(row.primary)) tile = row;
        assertTrue("the contact is a tile", tile != null);
        assertTrue("its call button", tile.action != null);
        assertTrue("draws a phone", tile.action.icon != null);
    }

    @Test
    public void theOpenRadiusFollowsTheHostsCornersAndStyle() {
        FakeCommandPaletteHost host = hostWithViews();
        host.cornersDp = 24;
        TerminalCommandPaletteController palette =
            new TerminalCommandPaletteController(host, () -> "");
        float density = host.context().getResources().getDisplayMetrics().density;

        palette.show();

        assertEquals(1, host.cornersReads);
        assertEquals(1, host.floatingStyleReads);
        assertEquals(24f * density, openRadiusPx(palette), 0.001f);

        palette.collapse();
        host.cornersDp = -1;
        host.floatingStyle = true;
        palette.show();

        assertEquals(2, host.cornersReads);
        assertEquals(2, host.floatingStyleReads);
        assertEquals(CommandPaletteShape.openRadiusDp(-1, true) * density,
            openRadiusPx(palette), 0.001f);
    }

    /**
     * Round 6 (emulator, 27): on the first open after an install the bar's search opened the
     * palette while the keyboard it raised was still being laid out, and the glass was placed on
     * a reading taken mid-way, its whole height off the top of the screen; nothing placed it again.
     * From the bar the glass is placed again, once the pass is over, whenever the bar it stands
     * above has moved since it was placed.
     */
    @Test
    public void fromTheBarTheGlassFollowsTheBarThatMovedAfterItOpened() {
        FakeCommandPaletteHost host = hostWithViews();
        TerminalCommandPaletteController palette =
            new TerminalCommandPaletteController(host, () -> "");
        android.view.View root = host.viewRoot;
        root.measure(android.view.View.MeasureSpec.makeMeasureSpec(400,
            android.view.View.MeasureSpec.EXACTLY), android.view.View.MeasureSpec.makeMeasureSpec(
            900, android.view.View.MeasureSpec.EXACTLY));
        root.layout(0, 0, 400, 900);
        int[] at = new int[2];
        root.getLocationOnScreen(at);
        // The bar read while the keyboard was laid out: high up the screen.
        android.graphics.Rect bar = new android.graphics.Rect(8, at[1] + 120, 392, at[1] + 220);
        palette.setTrmxHost(new CommandPaletteTrmxHost() {
            @Override public boolean barOnScreen(@androidx.annotation.NonNull android.graphics.Rect out) {
                out.set(bar);
                return true;
            }
        });

        palette.open();
        assertTrue(palette.isOpen());
        float high = anchorY(palette);

        // The keyboard settles; the bar stands where it rides it, lower down.
        bar.offset(0, 200);
        palette.onBarMoved();
        org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();

        assertEquals("the glass stands above the bar where it is now", high + 200f,
            anchorY(palette), 0.5f);
        // Nothing moved since: placed once.
        float placed = anchorY(palette);
        palette.onBarMoved();
        org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();
        assertEquals(placed, anchorY(palette), 0f);
    }

    /**
     * Office emulator, 12-17: with the keys up the palette grew from the space bar and shut back
     * into it, its card sliding across the keys and the Dock fading back in its place. A Dock in a
     * row is its seed: no frame, open or shutting, reaches below the Dock.
     */
    @Test
    public void overTheKeysTheGlassGrowsFromTheDockAndShutsBackIntoIt() {
        FakeCommandPaletteHost host = hostWithViews();
        TerminalCommandPaletteController palette =
            new TerminalCommandPaletteController(host, () -> "");
        org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();
        int[] at = new int[2];
        host.viewRoot.getLocationOnScreen(at);
        android.graphics.Rect bar = new android.graphics.Rect(8, at[1] + 600, 392, at[1] + 660);
        host.spaceBar = new android.graphics.Rect(120, at[1] + 840, 280, at[1] + 880);
        palette.setTrmxHost(new CommandPaletteTrmxHost() {
            @Override public boolean barOnScreen(@androidx.annotation.NonNull android.graphics.Rect out) {
                out.set(bar);
                return true;
            }
        });
        palette.open();
        long t = 1_000_000_000L;
        float dockFoot = 660f;
        for (int i = 0; i < 120; i++) {
            palette.doFrame(t += 16_000_000L);
            android.graphics.RectF frame = ReflectionHelpers.getField(palette, "mFrame");
            assertTrue("opening, frame " + i + " foot " + frame.bottom, frame.bottom <= dockFoot + 0.5f);
        }
        palette.collapse();
        for (int i = 0; i < 120; i++) {
            palette.doFrame(t += 16_000_000L);
            android.graphics.RectF frame = ReflectionHelpers.getField(palette, "mFrame");
            assertTrue("shutting, frame " + i + " foot " + frame.bottom, frame.bottom <= dockFoot + 0.5f);
        }
    }

    /**
     * Review P2, 12-17: a keyboard floating above a Dock in a row is the room's foot, the card
     * standing on the keys while the Dock fades below them. From the Dock it would grow up through
     * the keys and shut back down through them: it grows from the space bar, as before.
     */
    @Test
    public void overKeysFloatingAboveTheDockTheGlassKeepsOffTheDock() {
        FakeCommandPaletteHost host = hostWithViews();
        FrameLayout keys = new FrameLayout(host.context());
        keys.setId(R.id.inapp_keyboard_container);
        FrameLayout.LayoutParams params = new FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT, 200);
        params.topMargin = 300;
        ((FrameLayout) host.viewRoot).addView(keys, params);
        TerminalCommandPaletteController palette =
            new TerminalCommandPaletteController(host, () -> "");
        org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();
        int[] at = new int[2];
        host.viewRoot.getLocationOnScreen(at);
        android.graphics.Rect bar = new android.graphics.Rect(8, at[1] + 600, 392, at[1] + 660);
        host.spaceBar = new android.graphics.Rect(120, at[1] + 440, 280, at[1] + 480);
        palette.setTrmxHost(new CommandPaletteTrmxHost() {
            @Override public boolean barOnScreen(@androidx.annotation.NonNull android.graphics.Rect out) {
                out.set(bar);
                return true;
            }
        });
        palette.open();
        long t = 1_000_000_000L;
        float keysFoot = 500f;
        for (int i = 0; i < 120; i++) {
            palette.doFrame(t += 16_000_000L);
            android.graphics.RectF frame = ReflectionHelpers.getField(palette, "mFrame");
            assertTrue("opening, frame " + i + " foot " + frame.bottom, frame.bottom <= keysFoot + 0.5f);
        }
        palette.collapse();
        for (int i = 0; i < 120; i++) {
            palette.doFrame(t += 16_000_000L);
            android.graphics.RectF frame = ReflectionHelpers.getField(palette, "mFrame");
            assertTrue("shutting, frame " + i + " foot " + frame.bottom, frame.bottom <= keysFoot + 0.5f);
        }
    }

    /**
     * Review P1, 12-17: keys in the bottom stack ride under the Dock. Read where they settle while
     * the keyboard the palette raised slides in, they seemed to stand above it, and the card grew
     * from the space bar across them. Keys in the stack never take the Dock's place as the seed.
     */
    @Test
    public void keysInTheStackNeverTakeTheDocksPlaceAsTheSeed() {
        FakeCommandPaletteHost host = hostWithViews();
        FrameLayout stack = new FrameLayout(host.context());
        stack.setId(R.id.docked_keyboard_host);
        FrameLayout keys = new FrameLayout(host.context());
        keys.setId(R.id.inapp_keyboard_container);
        stack.addView(keys, new FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, 350));
        FrameLayout.LayoutParams params = new FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT, 350);
        // Mid-slide: the keys read higher than the Dock drawn over them.
        params.topMargin = 550;
        ((FrameLayout) host.viewRoot).addView(stack, params);
        TerminalCommandPaletteController palette =
            new TerminalCommandPaletteController(host, () -> "");
        org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();
        int[] at = new int[2];
        host.viewRoot.getLocationOnScreen(at);
        android.graphics.Rect bar = new android.graphics.Rect(8, at[1] + 600, 392, at[1] + 660);
        host.spaceBar = new android.graphics.Rect(120, at[1] + 840, 280, at[1] + 880);
        palette.setTrmxHost(new CommandPaletteTrmxHost() {
            @Override public boolean barOnScreen(@androidx.annotation.NonNull android.graphics.Rect out) {
                out.set(bar);
                return true;
            }
        });
        palette.open();
        long t = 1_000_000_000L;
        for (int i = 0; i < 120; i++) {
            palette.doFrame(t += 16_000_000L);
            android.graphics.RectF frame = ReflectionHelpers.getField(palette, "mFrame");
            assertTrue("frame " + i + " foot " + frame.bottom, frame.bottom <= 660f + 0.5f);
        }
    }

    /**
     * 2026-12-12: with a Dock of two rows over the keyboard the bar's palette grew up over the
     * Dock's top row. Its room starts under the top row while that shows, and no frame of the
     * glass rises above it; with no top row the room reaches up as before.
     */
    @Test
    public void fromTheBarTheGlassStopsUnderTheTopRow() {
        float[] topBar = {Float.NaN};
        float withoutTopRow = roomTopWithTopBar(topBar, null);
        FakeCommandPaletteHost host = hostWithViews();
        int[] at = new int[2];
        host.viewRoot.getLocationOnScreen(at);
        topBar[0] = at[1] + 150f;
        float[] lowest = new float[1];
        float withTopRow = roomTopWithTopBar(topBar, lowest);
        assertTrue("no top row: the room starts above where the top row would end", withoutTopRow < 150f);
        assertTrue("the room starts under the top row: " + withTopRow, withTopRow >= 150f);
        assertTrue("no frame above the top row: " + lowest[0], lowest[0] >= 150f - 0.5f);
    }

    /** A Trmx host that also knows where the Dock's top row ends, as the activity's does. */
    private interface BarUnderTopRow extends CommandPaletteTrmxHost, CommandPaletteTopRow { }

    /**
     * The bar palette's room top, in the host, with the top row's bottom on screen at
     * {@code topBar[0]} (NaN: no top row). {@code highestFrame}, when given, gets the highest top
     * any frame of the glass reached on its way open.
     */
    private float roomTopWithTopBar(float[] topBar, @androidx.annotation.Nullable float[] highestFrame) {
        FakeCommandPaletteHost host = hostWithViews();
        TerminalCommandPaletteController palette =
            new TerminalCommandPaletteController(host, () -> "");
        org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();
        int[] at = new int[2];
        host.viewRoot.getLocationOnScreen(at);
        android.graphics.Rect bar = new android.graphics.Rect(8, at[1] + 700, 392, at[1] + 760);
        palette.setTrmxHost(new BarUnderTopRow() {
            @Override public boolean barOnScreen(@androidx.annotation.NonNull android.graphics.Rect out) {
                out.set(bar);
                return true;
            }

            @Override public float topRowBottomOnScreen() {
                return topBar[0];
            }
        });
        palette.open();
        float highest = Float.MAX_VALUE;
        long t = 1_000_000_000L;
        for (int i = 0; i < 120; i++) {
            palette.doFrame(t += 16_000_000L);
            android.graphics.RectF frame = ReflectionHelpers.getField(palette, "mFrame");
            if (!frame.isEmpty()) highest = Math.min(highest, frame.top);
        }
        if (highestFrame != null) highestFrame[0] = highest;
        return ReflectionHelpers.<Float>getField(palette, "mBarRoomTop");
    }

    /**
     * Review of round 6: a keyboard raised under the open palette from the bar shrinks its room.
     * The anchor moved at once and the height caught up on its spring, a frame with the search
     * field above the screen; a room left shorter than the least height clipped the glass. On
     * every frame drawn after the raise the glass stays inside its room, and it settles at the
     * room's height when the room is short.
     */
    @Test
    public void aKeyboardThatShrinksTheRoomKeepsEveryFrameOfTheGlassOnScreen() {
        FakeCommandPaletteHost host = hostWithViews();
        TerminalCommandPaletteController palette =
            new TerminalCommandPaletteController(host, () -> "");
        org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();
        int[] at = new int[2];
        host.viewRoot.getLocationOnScreen(at);
        // The bar at the bottom of the room, the keyboard down.
        android.graphics.Rect bar = new android.graphics.Rect(8, at[1] + 400, 392, at[1] + 460);
        palette.setTrmxHost(new CommandPaletteTrmxHost() {
            @Override public boolean barOnScreen(@androidx.annotation.NonNull android.graphics.Rect out) {
                out.set(bar);
                return true;
            }
        });
        palette.open();
        long t = 1_000_000_000L;
        for (int i = 0; i < 120; i++) palette.doFrame(t += 16_000_000L);
        android.graphics.RectF frame = ReflectionHelpers.getField(palette, "mFrame");
        float tall = frame.height();

        // The keyboard rises: the bar rides it far up; the room left (down to the bar's foot, its
        // place the palette's while open) is shorter than the glass and than its old least height.
        bar.offsetTo(8, at[1] + 40);
        palette.onBarMoved();
        org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();
        float roomTop = ReflectionHelpers.<Float>getField(palette, "mBarRoomTop");
        float anchor = anchorY(palette);
        assertTrue("the room is shorter than the glass was: anchor " + anchor + ", room top "
            + roomTop + ", glass " + tall, anchor - roomTop < tall);
        assertTrue("and than the old least height", anchor - roomTop
            < 120f * host.context().getResources().getDisplayMetrics().density);
        for (int i = 0; i < 120; i++) {
            palette.doFrame(t += 16_000_000L);
            frame = ReflectionHelpers.getField(palette, "mFrame");
            assertTrue("frame " + i + " top " + frame.top + " above the room " + roomTop,
                frame.top >= roomTop - 0.5f);
            assertTrue("frame " + i + " on screen", frame.top >= 0f);
        }
        assertEquals("settled at the room's height", anchor - roomTop, frame.height(), 1f);
    }

    /**
     * Round 6 (pong, build 25dc7048d): opened from a Workspace, the palette stood above the
     * status bar, off the top of the screen. Places stand one under another: with a Workspace in
     * front, Home and the terminal host above it stand moved up by Home's height, and the bar's
     * palette took its room from that host. It is placed in the window's own coordinates, on the
     * bar as drawn, whatever the pages' vertical offsets.
     */
    @Test
    public void fromAWorkspaceWithThePlacesStackedTheGlassStaysOnScreen() {
        FakeCommandPaletteHost host = hostWithViews();
        // The terminal host, carried up with Home while a Workspace is in front.
        android.widget.FrameLayout terminal = new android.widget.FrameLayout(host.context());
        terminal.setId(R.id.terminal_surface_host);
        ((android.widget.FrameLayout) host.viewRoot).addView(terminal,
            new android.widget.FrameLayout.LayoutParams(
                android.widget.FrameLayout.LayoutParams.MATCH_PARENT,
                android.widget.FrameLayout.LayoutParams.MATCH_PARENT));
        terminal.setTranslationY(-2000f);
        TerminalCommandPaletteController palette =
            new TerminalCommandPaletteController(host, () -> "");
        org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();
        int[] at = new int[2];
        host.viewRoot.getLocationOnScreen(at);
        android.graphics.Rect bar = new android.graphics.Rect(8, at[1] + 400, 392, at[1] + 460);
        palette.setTrmxHost(new CommandPaletteTrmxHost() {
            @Override public boolean barOnScreen(@androidx.annotation.NonNull android.graphics.Rect out) {
                out.set(bar);
                return true;
            }
        });

        palette.open();
        long t = 1_000_000_000L;
        android.graphics.RectF frame = null;
        for (int i = 0; i < 120; i++) {
            palette.doFrame(t += 16_000_000L);
            frame = ReflectionHelpers.getField(palette, "mFrame");
            assertTrue("frame " + i + " top " + frame.top + " off the screen", frame.top >= 0f);
        }
        assertTrue("the room starts in the window", ReflectionHelpers.<Float>getField(palette,
            "mBarRoomTop") >= 0f);
        assertTrue("it stands in the Dock's place, never below its foot",
            frame.bottom <= bar.bottom - at[1]);
    }

    private static float anchorY(TerminalCommandPaletteController palette) {
        return ReflectionHelpers.<Float>getField(palette, "mAnchorY");
    }

    private static float openRadiusPx(TerminalCommandPaletteController palette) {
        return ReflectionHelpers.<Float>getField(palette, "mOpenRadiusPx");
    }

    /** A host over the three views the palette binds, in a plain activity's window. */
    private static FakeCommandPaletteHost hostWithViews() {
        FakeCommandPaletteHost host = hostInAWindow();
        if (host.viewRoot.getHeight() == 0) {
            // On a busy machine Robolectric now and then starts a test on a display of 0 by 0 (#552).
            org.robolectric.shadows.ShadowDisplay display =
                org.robolectric.Shadows.shadowOf(org.robolectric.shadows.ShadowDisplay.getDefaultDisplay());
            display.setWidth(320);
            display.setHeight(470);
            host = hostInAWindow();
        }
        return host;
    }

    private static FakeCommandPaletteHost hostInAWindow() {
        Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        FrameLayout root = new FrameLayout(activity);
        FrameLayout paletteHost = new FrameLayout(activity);
        paletteHost.setId(R.id.command_palette_host);
        FrameLayout glass = new FrameLayout(activity);
        glass.setId(R.id.command_palette_glass);
        ImageView blur = new ImageView(activity);
        blur.setId(R.id.command_palette_blur);
        paletteHost.addView(glass);
        paletteHost.addView(blur);
        root.addView(paletteHost);
        activity.setContentView(root);
        org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();
        FakeCommandPaletteHost host = new FakeCommandPaletteHost(activity);
        host.viewRoot = root;
        return host;
    }
}
