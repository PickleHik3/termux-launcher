package com.termux.app.controlbar;

import static org.junit.Assert.assertEquals;

import android.app.Application;
import android.graphics.RenderNode;
import android.os.Build;

import com.termux.app.controlbar.dock.model.ControlBarTool;
import com.termux.app.launcher.icon.AppDeckArt;
import com.termux.app.launcher.icon.AppDeckBead;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import org.robolectric.util.ReflectionHelpers;
import org.robolectric.util.ReflectionHelpers.ClassParameter;

/**
 * The deck's icon nodes after a carry: a lifted pin hides its node while it is carried, and once
 * the carry is over every node the deck keeps shows again, also one past the pins shown now (a
 * last pin moved to Home leaves its node there, and the move's Undo pins it back into it).
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.S, application = Application.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class DeckDrawerCarryTest {

    private static final int PINS = 3;
    private static final int LAST = PINS - 1;

    @Test public void aLastPinMovedOffTheDeckShowsAgainWhenItComesBack() {
        DeckDrawer drawer = new DeckDrawer(new BarDrawKit(1f));
        RenderNode[] nodes = new RenderNode[PINS];
        for (int i = 0; i < PINS; i++) nodes[i] = new RenderNode("icon" + i);
        ReflectionHelpers.setField(drawer, "mIconNodes", nodes);

        // The last pin is lifted: its node is hidden while it is carried.
        drawer.setCarry(new float[PINS], PINS, LAST);
        place(drawer, PINS);
        assertEquals(0f, nodes[LAST].getAlpha(), 0f);

        // It went to Home: the deck shows one pin fewer, and the carry is over.
        drawer.setCarry(null, 0, -1);
        place(drawer, LAST);

        // The move's Undo pins it back into the same node: it shows.
        assertEquals(1f, nodes[LAST].getAlpha(), 0f);
        for (int i = 0; i < PINS; i++) assertEquals(0f, nodes[i].getTranslationX(), 0f);
    }

    /** Icons rendered for a taller deck stand at this deck's size, in the middle of their place. */
    @Test public void iconsRenderedAtAnotherSizeAreDrawnToTheDecksOwn() {
        android.graphics.Bitmap plain = icon(34), big = icon(68);
        assertEquals(redBounds(plain), redBounds(big));
    }

    /** One of the launcher's own entries is a bare white glyph: it wears the bar's ink, any other icon its colours. */
    @Test public void aLaunchersOwnEntryIsDrawnInTheBarsInk() {
        BarDrawKit kit = new BarDrawKit(1f);
        kit.ownInk = 0xFF202124;
        ControlBarView.PinnedApp terminal = tile(com.termux.app.launcher.LauncherEntries.terminal());
        ControlBarView.PinnedApp other = tile(new com.termux.app.launcher.model.AppRef("a", "A"));
        for (AppDeckArt art : new AppDeckArt[] {art(icon(34)), null}) {
            assertEquals(0xFF202124, drawn(kit, terminal, art).getPixel(100, 30));
            assertEquals(0xFFFF0000, drawn(kit, other, art).getPixel(100, 30));
        }
        kit.ink = kit.ownInk;
        assertEquals("on a rail too", 0xFF202124, onRail(kit, terminal).getPixel(30, 30));
        assertEquals(0xFFFF0000, onRail(kit, other).getPixel(30, 30));
        assertEquals("the plain icon it was given keeps its colour", 0xFFFF0000,
            ((android.graphics.drawable.ColorDrawable) terminal.icon).getColor());
    }

    /** {@code app} alone on a rail, in a cell 60 px square. */
    private static android.graphics.Bitmap onRail(BarDrawKit kit, ControlBarView.PinnedApp app) {
        ToolDrawer rail = new ToolDrawer(kit, new java.util.EnumMap<>(ControlBarTool.class), new java.util.ArrayList<>(),
            new java.util.ArrayList<>(), new java.util.ArrayList<>());
        android.graphics.Bitmap out = android.graphics.Bitmap.createBitmap(60, 60, android.graphics.Bitmap.Config.ARGB_8888);
        rail.drawApps(new android.graphics.Canvas(out), java.util.Collections.singletonList(new android.graphics.RectF(0, 0, 60, 60)),
            java.util.Collections.singletonList(app), 0, java.util.Collections.emptySet());
        return out;
    }

    private static ControlBarView.PinnedApp tile(com.termux.app.launcher.model.AppRef ref) {
        return new ControlBarView.PinnedApp(new android.graphics.drawable.ColorDrawable(0xFFFF0000), "App",
            ref.packageName, new com.termux.app.launcher.model.LauncherAppEntry(ref, "App", null));
    }

    private static android.graphics.Bitmap icon(int px) {
        android.graphics.Bitmap icon = android.graphics.Bitmap.createBitmap(px, px, android.graphics.Bitmap.Config.ARGB_8888);
        icon.eraseColor(0xFFFF0000);
        return icon;
    }

    /** Where the deck draws {@code icon}: the red it leaves on a clear canvas. */
    private static android.graphics.Rect redBounds(android.graphics.Bitmap icon) {
        android.graphics.Bitmap out = drawn(new BarDrawKit(1f),
            tile(new com.termux.app.launcher.model.AppRef("a", "A")), art(icon));
        android.graphics.Rect bounds = new android.graphics.Rect();
        for (int y = 0; y < out.getHeight(); y++) {
            for (int x = 0; x < out.getWidth(); x++) {
                if (android.graphics.Color.alpha(out.getPixel(x, y)) > 200) bounds.union(x, y, x + 1, y + 1);
            }
        }
        org.junit.Assert.assertFalse("something is drawn", bounds.isEmpty());
        return bounds;
    }

    private static AppDeckArt art(android.graphics.Bitmap icon) {
        return ReflectionHelpers.callConstructor(AppDeckArt.class,
            ClassParameter.from(android.graphics.Bitmap.class, icon), ClassParameter.from(android.graphics.Bitmap.class, icon(1)),
            ClassParameter.from(android.graphics.Bitmap.class, null));
    }

    /** A deck of {@code app} alone, 200 by 60, its icon in the middle. */
    private static android.graphics.Bitmap drawn(BarDrawKit kit, ControlBarView.PinnedApp app, AppDeckArt art) {
        AppDeckLayout.Geometry g = new AppDeckLayout.Geometry();
        g.place(0f, 200f, 0f, 60f, 48f, 4f, 0, 0, 1, 1f, 0, 1);
        DeckDrawer drawer = new DeckDrawer(kit);
        drawer.setGeometry(g);
        android.graphics.Bitmap out = android.graphics.Bitmap.createBitmap(200, 60, android.graphics.Bitmap.Config.ARGB_8888);
        drawer.drawContent(new android.graphics.Canvas(out), g, new DeckDrawer.Source() {
            @Override public int appCount() { return 1; }
            @Override public ControlBarView.PinnedApp app(int index) { return app; }
            @Override public AppDeckArt art(int index) { return art; }
            @Override public android.graphics.Bitmap shadow() { return null; }
            @Override public AppDeckBead bead() { return null; }
            @Override public boolean dot(int index) { return false; }
            @Override public boolean reflections() { return false; }
        }, 0f, -1, 1f);
        return out;
    }

    private static void place(DeckDrawer drawer, int count) {
        ReflectionHelpers.callInstanceMethod(drawer, "placeCarried",
            ClassParameter.from(int.class, count));
    }
}
