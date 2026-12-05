package com.termux.app.chrome.wallpaper;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.app.Application;
import android.view.ContextThemeWrapper;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.R;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;

import java.io.File;
import java.util.ArrayList;
import java.util.List;

/** The picker in edit mode's Wallpaper card: recents as a grid five across, a plus tile last, no progress line. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = {android.os.Build.VERSION_CODES.P}, qualifiers = "w411dp-h860dp-mdpi", application = Application.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class WallpaperPickerGridTest {

    private static WallpaperPickerPage page(int recents, boolean homeApp) {
        Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        ContextThemeWrapper themed = new ContextThemeWrapper(activity, R.style.Theme_TermuxActivity_DayNight_NoActionBar);
        WallpaperPickerPage.Slots slots = new WallpaperPickerPage.Slots() {
            @NonNull @Override public WallpaperSlots.State read() {
                return new WallpaperSlots.State(WallpaperSlots.Choice.photo(), WallpaperSlots.Choice.sameAsHome());
            }

            @Override public void apply(@NonNull WallpaperSlots.Slot slot, @NonNull WallpaperSlots.Choice choice,
                                        @Nullable WallpaperSlots.Callback cb) {
                if (cb != null) cb.onDone(true, null);
            }
        };
        List<File> files = new ArrayList<>();
        for (int i = 0; i < recents; i++) files.add(new File("/nonexistent/recent" + i + ".png"));
        WallpaperPickerPage.Loaded loaded = new WallpaperPickerPage.Loaded(slots.read(), files, homeApp, false);
        WallpaperPickerPage page = new WallpaperPickerPage(themed, slots, new WallpaperPickerPage.Listener() {
            @Override public void onPickPhoto(@NonNull WallpaperSlots.Slot slot,
                                              @NonNull WallpaperPickerPage.ReturnState back) { }
            @Override public void onApplied(@NonNull WallpaperSlots.Slot slot,
                                            @NonNull WallpaperSlots.Choice choice) { }
            @Override public void onOpenLook() { }
            @Override public void onOpenIcons() { }
        }, () -> { }, null, new WallpaperThumbs(), loaded, WallpaperPickerPage.Io.INLINE);
        page.forCard();
        return page;
    }

    private static LinearLayout strip(WallpaperPickerPage page) {
        return page.root().findViewById(R.id.wallpaper_picker_strip);
    }

    @Test
    public void emptyStateStartsWithThePlusTile() {
        LinearLayout strip = strip(page(0, true));
        assertEquals(1, strip.getChildCount());
        LinearLayout row = (LinearLayout) strip.getChildAt(0);
        assertEquals("the row keeps five columns", WallpaperPickerPage.GRID_COLUMNS, row.getChildCount());
        ViewGroup first = (ViewGroup) row.getChildAt(0);
        assertEquals("Choose photo", first.getChildAt(0).getContentDescription());
    }

    @Test
    public void fiveRecentsWrapAndThePlusTileIsLast() {
        LinearLayout strip = strip(page(5, true));
        assertEquals(2, strip.getChildCount());
        LinearLayout first = (LinearLayout) strip.getChildAt(0);
        LinearLayout second = (LinearLayout) strip.getChildAt(1);
        assertEquals(WallpaperPickerPage.GRID_COLUMNS, first.getChildCount());
        for (int i = 0; i < first.getChildCount(); i++) {
            assertNotNull(first.getChildAt(i).getContentDescription());
        }
        assertEquals("Choose photo", ((ViewGroup) second.getChildAt(0)).getChildAt(0).getContentDescription());
        assertTrue("padded cells keep the columns", second.getChildCount() == WallpaperPickerPage.GRID_COLUMNS);
    }

    @Test
    public void cardDropsTheChooseButtonHintAndProgress() {
        WallpaperPickerPage page = page(2, false);
        View root = page.root();
        assertEquals(View.GONE, ((View) root.findViewById(R.id.wallpaper_picker_photo).getParent()).getVisibility());
        assertEquals(View.GONE, root.findViewById(R.id.wallpaper_picker_glass_hint).getVisibility());
        assertEquals(View.GONE, root.findViewById(R.id.wallpaper_picker_progress).getVisibility());
        assertEquals(View.GONE, root.findViewById(R.id.wallpaper_picker_app_only_row).getVisibility());
        // App-only: the phone-wallpaper switch is handed to the card, one setting with the page's check.
        View row = page.alsoPhoneRow();
        assertNotNull(row);
        ((android.widget.Switch) row).setChecked(true);
        assertTrue(page.alsoPhone().isChecked());
        assertNull(page(2, true).alsoPhoneRow());
    }
}
