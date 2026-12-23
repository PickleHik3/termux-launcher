package com.termux.app.launcher;

import android.app.Application;
import android.content.Context;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.os.Build;

import com.termux.app.launcher.icon.DockIconCache;
import com.termux.app.launcher.model.AppRef;
import com.termux.app.launcher.model.LauncherAppEntry;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.ConscryptMode;
import org.robolectric.annotation.Config;
import org.robolectric.util.ReflectionHelpers;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

/**
 * Wiring only: the byte budgeting, eviction and normalization live in
 * {@link com.termux.app.launcher.icon.DockIconCacheTest}. What matters here is that the shelf owns
 * one {@link DockIconCache}, hands every surface the same instances, and drops them when the artwork
 * changes.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = {Build.VERSION_CODES.P}, application = Application.class)
@ConscryptMode(ConscryptMode.Mode.OFF)
public class AppShelfIconsTest {

    private AppShelf shelf;
    private DockIconCache iconCache;

    @Before
    public void setUp() {
        Context context = RuntimeEnvironment.getApplication().getApplicationContext();
        shelf = new AppShelf(new android.view.View(context));
        iconCache = ReflectionHelpers.getField(shelf, "iconCache");
    }

    private static LauncherAppEntry entry(String id) {
        return new LauncherAppEntry(new AppRef("com.example." + id, "Main"), id,
            new ColorDrawable(0xFF00FF00));
    }

    @Test
    public void everySurfaceSharesOneRenderedIcon() {
        LauncherAppEntry app = entry("a");

        Drawable rendered = shelf.getRenderedIcon(app, 48);

        assertSame(rendered, shelf.getRenderedIcon(app, 48));
        assertTrue(iconCache.sizeBytes() > 0);
    }

    @Test
    public void theExposedBudget_isTheLiveCacheBudget() {
        assertEquals(iconCache.budgetBytes(), shelf.getRenderedIconCacheBudgetBytes());
        assertTrue(iconCache.budgetBytes() >= 8 * 1024 * 1024);
        assertTrue(iconCache.budgetBytes() <= 32 * 1024 * 1024);
    }

    @Test
    public void newArtwork_evictsRenderedIconBitmaps() {
        shelf.getRenderedIcon(entry("a"), 48);
        assertTrue(iconCache.sizeBytes() > 0);

        ReflectionHelpers.callInstanceMethod(shelf, "invalidateIconArtwork");

        assertEquals(0, iconCache.sizeBytes());
    }

}
