package com.termux.app.terminal;

import android.app.Activity;
import android.app.Application;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.RectF;
import android.os.Build;
import android.os.Looper;
import android.os.SystemClock;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.widget.FrameLayout;
import android.widget.ImageView;

import androidx.annotation.NonNull;
import androidx.test.core.app.ApplicationProvider;

import com.termux.R;
import com.termux.app.launcher.drawer.DrawerSettings;
import com.termux.app.launcher.widget.builtin.BuiltinWidgetServices;
import com.termux.app.launcher.widget.builtin.GlanceReading;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.ConscryptMode;
import org.robolectric.annotation.GraphicsMode;
import org.robolectric.util.ReflectionHelpers;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

/**
 * The command palette's Glance line: one line under the search line while nothing is typed, the
 * most-used rows under it. It leaves at the first character, a tap opens what it is about, and a
 * hold offers to hide it.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.P, application = Application.class, qualifiers = "w411dp-h891dp-xxhdpi")
@ConscryptMode(ConscryptMode.Mode.OFF)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class CommandPaletteGlanceTest {

    private static final BuiltinWidgetServices.Host WIDGETS = new BuiltinWidgetServices.Host() {
        @Override public void requestCalendarPermission() { }
        @Override public boolean openCommandWindow(@NonNull List<String> command, String title) {
            return false;
        }
        @Override public android.graphics.Typeface monoTypeface() { return null; }
    };

    private final List<String> calls = new ArrayList<>();

    private final CommandPaletteView.Callbacks callbacks = new CommandPaletteView.Callbacks() {
        @Override public void onRowTapped(int index) { calls.add("row " + index); }
        @Override public void onRowActionTapped(int index) { calls.add("chip " + index); }
        @Override public void onRowLongPressed(int index) { calls.add("long " + index); }
        @Override public void onOutsideTapped() { calls.add("outside"); }
        @Override public void onGlanceTapped(boolean item) { calls.add("glance " + item); }
        @Override public void onGlanceLongPressed() { calls.add("glance long"); }
        @Override public void onGlanceHideTapped() { calls.add("glance hide"); }
    };

    private static GlanceReading.Line line(String item) {
        return new GlanceReading.Line("Tue, Dec 8", "24°", "", GlanceReading.Sky.SUN, item, "",
            false, "Tue, Dec 8, 24 degrees" + (item.isEmpty() ? "" : ", " + item));
    }

    private CommandPaletteView view() {
        CommandPaletteView view = new CommandPaletteView(ApplicationProvider.getApplicationContext());
        float d = view.getResources().getDisplayMetrics().density;
        view.setCallbacks(callbacks);
        view.setQuery("", "Search, or > for actions");
        view.setRows(Arrays.asList(
            CommandPaletteView.Row.entry("All apps", null, "", true),
            CommandPaletteView.Row.entry("Firefox", null, "", true)), 0);
        int width = Math.round(411f * d);
        int height = Math.round(640f * d);
        view.setModalBounds(new RectF(0f, 0f, width, height));
        view.setFrame(new RectF(14f * d, 200f * d, width - 14f * d, 560f * d), 26f * d, 1f, 1f);
        view.layout(0, 0, width, height);
        return view;
    }

    private static void draw(CommandPaletteView view) {
        view.draw(new Canvas(Bitmap.createBitmap(view.getWidth(), view.getHeight(),
            Bitmap.Config.ARGB_8888)));
    }

    private void tap(CommandPaletteView view, float x, float y) {
        long t = SystemClock.uptimeMillis();
        view.onTouchEvent(MotionEvent.obtain(t, t, MotionEvent.ACTION_DOWN, x, y, 0));
        view.onTouchEvent(MotionEvent.obtain(t, t + 40, MotionEvent.ACTION_UP, x, y, 0));
    }

    @Test
    public void theLineTakesItsOwnHeightOnTheCardsTopEdge() {
        CommandPaletteView view = view();
        float d = view.getResources().getDisplayMetrics().density;
        float bare = view.chromeHeight();

        view.setGlance(line("Standup in 25 min"), false, "Hide Glance");

        assertTrue(view.showsGlance());
        assertEquals(bare + 36f * d, view.chromeHeight(), 0.01f);
        RectF band = view.glanceBand();
        assertEquals("on the card's top edge", 200f * d, band.top, 0.01f);
        assertEquals(36f * d, band.height(), 0.01f);
        RectF field = view.filterBand();
        assertEquals("the search line keeps the bottom edge", bare, field.height(), 0.01f);
        assertTrue("under the line and the rows", field.top >= band.bottom);

        view.setGlance(null, false, "Hide Glance");
        assertEquals(bare, view.chromeHeight(), 0.01f);
    }

    /** Else the card stays as high as the results alone and the argument's line covers what it asks for. */
    @Test
    public void theLineAnActionAsksForTakesItsOwnHeightToo() {
        CommandPaletteView view = view();
        float d = view.getResources().getDisplayMetrics().density;
        float bare = view.chromeHeight();
        view.setArgumentMode(true, "name", "");
        assertEquals(bare + 30f * d, view.chromeHeight(), 0.01f);
        view.setArgumentMode(false, "", "");
        assertEquals(bare, view.chromeHeight(), 0.01f);
    }

    @Test
    public void aTapOnTheItemOpensItAndATapOnTheDateOpensTheCalendar() {
        CommandPaletteView view = view();
        view.setGlance(line("Standup in 25 min"), false, "Hide Glance");
        draw(view);
        RectF band = view.glanceBand();

        tap(view, band.right - 30f, band.centerY());
        tap(view, band.left + 30f, band.centerY());

        assertEquals(Arrays.asList("glance true", "glance false"), calls);
    }

    @Test
    public void withNoItemTheWholeLineOpensTheCalendar() {
        CommandPaletteView view = view();
        view.setGlance(line(""), false, "Hide Glance");
        draw(view);
        RectF band = view.glanceBand();

        tap(view, band.right - 30f, band.centerY());

        assertEquals(Arrays.asList("glance false"), calls);
    }

    @Test
    public void theOfferIsWhatATapOnTheLinesEndTakes() {
        CommandPaletteView view = view();
        view.setGlance(line("Standup in 25 min"), true, "Hide Glance");
        draw(view);
        RectF band = view.glanceBand();

        tap(view, band.right - 30f, band.centerY());

        assertEquals(Arrays.asList("glance hide"), calls);
    }

    @Test
    public void aTapUnderTheLineStillOpensARow() {
        CommandPaletteView view = view();
        view.setGlance(line("Standup in 25 min"), false, "Hide Glance");
        draw(view);
        float d = view.getResources().getDisplayMetrics().density;

        // The best match starts the row of chips under the band.
        tap(view, view.glanceBand().left + 20f * d, view.glanceBand().bottom
            + (CommandPaletteTiles.VERTICAL_PAD_DP + CommandPaletteTiles.TILE_H_DP / 2f) * d);

        assertEquals(Arrays.asList("row 0"), calls);
    }

    // ----- through the controller -----------------------------------------------------------

    @Test
    public void theLineStandsOverTheMostUsedRowsAndLeavesAtTheFirstCharacter() {
        FakeCommandPaletteHost host = hostWithViews();
        host.glance = new GlanceReading(host.context(),
            new BuiltinWidgetServices(host.context(), WIDGETS));
        DrawerSettings.setPaletteGlance(host.context(), true);
        TerminalCommandPaletteController palette = new TerminalCommandPaletteController(host, () -> "");

        palette.show();
        CommandPaletteView view = ReflectionHelpers.getField(palette, "mView");
        assertTrue("shown with nothing typed", view.showsGlance());

        palette.handleSoftKeyboardCodePoint('f', false);
        assertFalse("gone at the first character", view.showsGlance());

        palette.handleHardwareKey(KeyEvent.KEYCODE_DEL,
            new KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DEL));
        assertTrue("back when the search is cleared", view.showsGlance());
        palette.dismissImmediately();
    }

    @Test
    public void holdThenHideTurnsTheLineOffUntilSettingsTurnsItOn() {
        FakeCommandPaletteHost host = hostWithViews();
        host.glance = new GlanceReading(host.context(),
            new BuiltinWidgetServices(host.context(), WIDGETS));
        DrawerSettings.setPaletteGlance(host.context(), true);
        TerminalCommandPaletteController palette = new TerminalCommandPaletteController(host, () -> "");
        palette.show();
        CommandPaletteView view = ReflectionHelpers.getField(palette, "mView");

        palette.onGlanceLongPressed();
        assertTrue("the offer stands on the line", view.showsGlance());
        palette.onGlanceHideTapped();

        assertFalse(view.showsGlance());
        assertFalse(DrawerSettings.paletteGlance(host.context()));
        palette.dismissImmediately();

        palette.show();
        assertFalse("still off on the next open", view.showsGlance());
        palette.dismissImmediately();

        DrawerSettings.setPaletteGlance(host.context(), true);
        palette.show();
        assertTrue("on again from Settings", view.showsGlance());
        palette.dismissImmediately();
    }

    @Test
    public void dismissImmediatelyGivesTheReadingBack() {
        FakeCommandPaletteHost host = hostWithViews();
        host.glance = new GlanceReading(host.context(),
            new BuiltinWidgetServices(host.context(), WIDGETS));
        DrawerSettings.setPaletteGlance(host.context(), true);
        TerminalCommandPaletteController palette = new TerminalCommandPaletteController(host, () -> "");

        palette.show();
        assertTrue("started while open", ReflectionHelpers.getField(host.glance, "onChanged") != null);
        palette.dismissImmediately();

        assertTrue("stopped by the close that does not animate",
            ReflectionHelpers.getField(host.glance, "onChanged") == null);
    }

    @Test
    public void aSecondHoldStillEndsTheOfferInItsTime() {
        FakeCommandPaletteHost host = hostWithViews();
        host.glance = new GlanceReading(host.context(),
            new BuiltinWidgetServices(host.context(), WIDGETS));
        DrawerSettings.setPaletteGlance(host.context(), true);
        TerminalCommandPaletteController palette = new TerminalCommandPaletteController(host, () -> "");
        palette.show();

        palette.onGlanceLongPressed();
        palette.onGlanceLongPressed();
        assertTrue(ReflectionHelpers.<Boolean>getField(palette, "mGlanceOffer"));
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(4100));

        assertFalse(ReflectionHelpers.<Boolean>getField(palette, "mGlanceOffer"));
        palette.dismissImmediately();
    }

    @Test
    public void aHostWithNoWidgetsShowsNoLine() {
        FakeCommandPaletteHost host = hostWithViews();
        DrawerSettings.setPaletteGlance(host.context(), true);
        TerminalCommandPaletteController palette = new TerminalCommandPaletteController(host, () -> "");

        palette.show();

        CommandPaletteView view = ReflectionHelpers.getField(palette, "mView");
        assertFalse(view.showsGlance());
    }

    private static FakeCommandPaletteHost hostWithViews() {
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
        root.addView(paletteHost, new FrameLayout.LayoutParams(-1, -1));
        activity.setContentView(root);
        Shadows.shadowOf(Looper.getMainLooper()).idle();
        FakeCommandPaletteHost host = new FakeCommandPaletteHost(activity);
        host.viewRoot = root;
        return host;
    }
}
