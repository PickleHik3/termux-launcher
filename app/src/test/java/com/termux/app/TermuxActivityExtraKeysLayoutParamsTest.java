package com.termux.app;

import android.app.Application;
import android.os.Build;
import android.view.View;
import android.view.ViewGroup;

import com.termux.R;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.ConscryptMode;
import org.robolectric.annotation.Config;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = {Build.VERSION_CODES.P}, application = Application.class)
@ConscryptMode(ConscryptMode.Mode.OFF)
public class TermuxActivityExtraKeysLayoutParamsTest {

    /**
     * The status strip, the window bar, the off-dock plank and the A–Z host wear the Wallpaper
     * backdrop kind and nothing else: each glass sheet holds its frost and no view of its own
     * that captures the window. A capturing blur view cost a per-frame pre-draw callback on the
     * decor and a whole-window software draw.
     */
    @Test
    public void wallpaperKindBarsCarryOnlyTheirFrost() {
        TermuxActivity activity = Robolectric.buildActivity(TermuxActivity.class).get();
        activity.setContentView(R.layout.activity_termux);

        int[][] sheets = {
            {R.id.terminal_status_bar_background, R.id.terminal_status_bar_glass_surface},
            {R.id.terminal_window_bar_host, R.id.terminal_window_bar_background},
            {R.id.place_az_bar_host_glass, R.id.place_az_bar_host_frost},
            {R.id.place_off_dock_plank_glass, R.id.place_off_dock_plank_frost},
        };
        for (int[] sheet : sheets) {
            ViewGroup glass = activity.findViewById(sheet[0]);
            View frost = activity.findViewById(sheet[1]);
            // The bars' glass views hold their own frost; the others have an ImageView for it.
            assertTrue(frost instanceof android.widget.ImageView
                || frost instanceof com.termux.app.chrome.BarGlassView);
            assertSame(glass, frost.getParent());
            for (int i = 0; i < glass.getChildCount(); i++) {
                String name = glass.getChildAt(i).getClass().getName();
                assertFalse(name, name.contains("Blur"));
            }
        }
    }

}
