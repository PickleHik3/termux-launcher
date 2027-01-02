package com.termux.app.launcher.data;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.app.Application;
import android.content.Context;
import android.os.Build;

import com.termux.app.launcher.LauncherEntries;
import com.termux.app.launcher.model.AppRef;
import com.termux.app.launcher.model.LauncherAppEntry;
import com.termux.app.launcher.model.X11Apps;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.ConscryptMode;
import org.robolectric.util.ReflectionHelpers;

/**
 * The dock prunes pins that no longer resolve (an uninstalled app). The Terminal entry is in
 * every catalogue, so it must resolve whatever state the catalogue is in, or the prune takes the
 * way back to the Terminal off the dock for good: its once-only pin never comes back.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.P, application = Application.class)
@ConscryptMode(ConscryptMode.Mode.OFF)
public class LauncherAppDataProviderTerminalEntryTest {
    private Context context;

    @Before public void setUp() {
        context = RuntimeEnvironment.getApplication();
        LauncherAppDataProvider.resetForTest();
    }

    @Test public void terminalResolvesBeforeAnyCatalogueIsLoaded() {
        LauncherAppDataProvider provider = LauncherAppDataProvider.getInstance(context);
        assertFalse(provider.hasLoadedApps());

        LauncherAppEntry entry = provider.findByRef(LauncherEntries.terminal());

        assertNotNull(entry);
        assertEquals(LauncherEntries.terminal().stableId(), entry.appRef.stableId());
        assertEquals(context.getString(com.termux.R.string.launcher_entry_terminal), entry.label);
    }

    @Test public void terminalStillResolvesAfterTheCatalogueIsInvalidated() {
        LauncherAppDataProvider provider = LauncherAppDataProvider.getInstance(context);
        assertTrue(contains(provider, LauncherEntries.terminal()));

        provider.invalidate();

        assertNotNull(provider.findByRef(LauncherEntries.terminal()));
    }

    @Test public void displayAndUnknownAppsDoNotResolveWithoutACatalogue() {
        LauncherAppDataProvider provider = LauncherAppDataProvider.getInstance(context);
        assertNull(provider.findByRef(LauncherEntries.display()));
        assertNull(provider.findByRef(new AppRef("com.example.gone", "com.example.gone.Main")));
    }

    @Test public void theAssistantEntryIsListedResolvesAndIsSearchableByItsName() {
        LauncherAppDataProvider provider = LauncherAppDataProvider.getInstance(context);
        assertNotNull(provider.findByRef(LauncherEntries.assistant()));
        assertTrue(contains(provider, LauncherEntries.assistant()));

        LauncherAppEntry entry = provider.findByRef(LauncherEntries.assistant());
        assertEquals("Assistant", entry.label);
        java.util.List<LauncherAppEntry> found = LauncherRankingEngine.filterAndRank(
            provider.getAllAppsBlocking(), "Assistant", 70);
        assertFalse(found.isEmpty());
        assertEquals(LauncherEntries.assistant().stableId(), found.get(0).appRef.stableId());
        found = LauncherRankingEngine.filterAndRank(provider.getAllAppsBlocking(), "assist", 70);
        boolean listed = false;
        for (LauncherAppEntry e : found) {
            listed |= LauncherEntries.assistant().stableId().equals(e.appRef.stableId());
        }
        assertTrue(listed);
    }

    /** White on the Dock's light picker (the hub, 2026-12-28): a list's glyph wears the list's ink. */
    @Test @org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE)
    public void anEntrysGlyphWearsTheInkOfTheListItStandsIn() {
        LauncherAppDataProvider provider = LauncherAppDataProvider.getInstance(context);
        LauncherAppEntry entry = provider.findByRef(LauncherEntries.assistant());
        int before = strongestColour(LauncherAppDataProvider.artworkFor(context, entry));

        assertEquals(0xFF202124, strongestColour(LauncherAppDataProvider.artworkFor(context, entry, 0xFF202124)));

        assertEquals("the shared icon is left alone", before,
            strongestColour(LauncherAppDataProvider.artworkFor(context, entry)));
    }

    /** A Linux app that brings no icon was a bare white glyph, lost on a light drawer. */
    @Test @org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE)
    public void aLinuxAppWithoutAnIconStandsOnAColouredPlate() {
        AppRef ref = X11Apps.ref("brings-no-icon");
        android.graphics.drawable.Drawable icon = LauncherAppDataProvider.artworkFor(context,
            new LauncherAppEntry(ref, "No icon", null));

        assertTrue("cut to the phone's icon shape: " + icon,
            icon instanceof android.graphics.drawable.AdaptiveIconDrawable);
        float[] plate = new float[3];
        android.graphics.Color.colorToHSV(strongestColour(icon), plate);
        assertTrue("dark enough for its white mark: " + plate[2], plate[2] < 0.9f);
    }

    /** The colour of {@code icon}'s first fully opaque pixel; 0 when it has none. */
    private static int strongestColour(android.graphics.drawable.Drawable icon) {
        android.graphics.Bitmap drawn = android.graphics.Bitmap.createBitmap(48, 48,
            android.graphics.Bitmap.Config.ARGB_8888);
        icon.setBounds(0, 0, 48, 48);
        icon.draw(new android.graphics.Canvas(drawn));
        for (int y = 0; y < 48; y++) for (int x = 0; x < 48; x++)
            if (drawn.getPixel(x, y) >>> 24 == 0xFF) return drawn.getPixel(x, y);
        return 0;
    }

    @Test public void onlyTerminalAndAssistantAreAlwaysListed() {
        assertTrue(LauncherEntries.isAlwaysListed(LauncherEntries.assistant()));
        assertTrue(LauncherEntries.isAlwaysListed(LauncherEntries.terminal()));
        assertFalse(LauncherEntries.isAlwaysListed(LauncherEntries.display()));
        assertFalse(LauncherEntries.isAlwaysListed(new AppRef("com.example", "terminal")));
        assertFalse(LauncherEntries.isAlwaysListed(null));
    }

    private static boolean contains(LauncherAppDataProvider provider, AppRef ref) {
        for (LauncherAppEntry entry : provider.getAllAppsBlocking()) {
            if (ref.stableId().equals(entry.appRef.stableId())) return true;
        }
        return false;
    }
}
