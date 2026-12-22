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
        return page(recents, homeApp, java.util.Collections.emptyMap());
    }

    private static WallpaperPickerPage page(int recents, boolean homeApp, java.util.Map<String, File> trmx) {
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
        WallpaperPickerPage.Loaded loaded = new WallpaperPickerPage.Loaded(slots.read(), files, homeApp, false, trmx);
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
    public void atRestTheGridIsOneRowOfFourPicturesAndThePlusTile() {
        LinearLayout strip = strip(page(5, true));
        assertEquals("one row", 1, strip.getChildCount());
        LinearLayout row = (LinearLayout) strip.getChildAt(0);
        assertEquals(WallpaperPickerPage.GRID_COLUMNS, row.getChildCount());
        for (int i = 0; i < WallpaperPickerPage.GRID_COLUMNS - 1; i++) {
            assertNotNull("a picture", row.getChildAt(i).getContentDescription());
        }
        assertEquals("the plus tile is last", "Choose photo",
            ((ViewGroup) row.getChildAt(WallpaperPickerPage.GRID_COLUMNS - 1)).getChildAt(0)
                .getContentDescription());
    }

    @Test
    public void theRowStartsAtTheCardsEdgeAndTilesShareItEvenly() {
        LinearLayout row = (LinearLayout) strip(page(5, true)).getChildAt(0);
        row.measure(View.MeasureSpec.makeMeasureSpec(360, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));
        row.layout(0, 0, row.getMeasuredWidth(), row.getMeasuredHeight());
        assertEquals("the first tile starts at the edge", 0, row.getChildAt(0).getLeft());
        assertEquals("the last tile ends at the other edge", 360,
            row.getChildAt(row.getChildCount() - 1).getRight());
        int width = row.getChildAt(0).getWidth();
        int gap = row.getChildAt(1).getLeft() - row.getChildAt(0).getRight();
        for (int i = 1; i < row.getChildCount(); i++) {
            assertEquals("equal tiles", width, row.getChildAt(i).getWidth(), 1);
            assertEquals("equal gaps", gap, row.getChildAt(i).getLeft() - row.getChildAt(i - 1).getRight(), 1);
        }
    }

    @Test
    public void theGridsPanelHasNoSideMargin() {
        View panel = page(5, true).root().findViewById(R.id.wallpaper_picker_strip_card);
        ViewGroup.MarginLayoutParams lp = (ViewGroup.MarginLayoutParams) panel.getLayoutParams();
        lp.resolveLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        assertEquals(0, lp.leftMargin);
        assertEquals(0, lp.rightMargin);
        assertEquals(0, lp.getMarginStart());
        assertEquals(0, lp.getMarginEnd());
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
        ((android.widget.CompoundButton) row).setChecked(true);
        assertTrue(page.alsoPhone().isChecked());
        assertNull(page(2, true).alsoPhoneRow());
    }

    @Test
    public void theAppsOwnWallpapersStandInARowUnderThePhotosAndStayThere() {
        java.util.Map<String, File> trmx = new java.util.LinkedHashMap<>();
        for (String id : TrmxWallpapers.ids()) trmx.put(id, new File("/nonexistent/" + id + ".webp"));
        WallpaperPickerPage page = page(5, true, trmx);
        LinearLayout strip = strip(page);
        assertEquals("the photos and the app's own", 2, strip.getChildCount());
        View ridge = ((LinearLayout) strip.getChildAt(1)).getChildAt(0);
        assertEquals("Ridge", ridge.getContentDescription());
        ridge.performClick();
        assertEquals("a try takes no photo's place", 4, page.recentTileCount());

        // With few photos the row above is mostly empty cells, which leave the height to the row below.
        strip = strip(page(1, true, trmx));
        strip.measure(View.MeasureSpec.makeMeasureSpec(360, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(400, View.MeasureSpec.AT_MOST));
        assertEquals(strip.getChildAt(0).getMeasuredHeight(), strip.getChildAt(1).getMeasuredHeight());

        assertEquals("with no photos they stand beside the plus tile", 1,
            strip(page(0, true, trmx)).getChildCount());
    }
}
