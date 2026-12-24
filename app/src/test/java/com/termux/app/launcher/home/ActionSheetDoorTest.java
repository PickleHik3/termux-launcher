package com.termux.app.launcher.home;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.os.Looper;
import android.view.ContextThemeWrapper;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;

import androidx.annotation.NonNull;

import com.termux.R;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;

import java.time.Duration;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import android.app.Application;

/**
 * A row that opens the Appearance editor is handed to the activity only once the sheet has
 * slid away, so the editor's chrome never draws over the closing card; every other row still runs
 * at once, and a sheet put away without its slide drops the waiting row.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28, qualifiers = "w411dp-h918dp-420dpi", application = Application.class)
public class ActionSheetDoorTest {

    private ContextThemeWrapper themed;
    private FrameLayout content;
    private final List<Object> told = new ArrayList<>();

    @Before
    public void setUp() {
        Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        themed = new ContextThemeWrapper(activity, R.style.Theme_TermuxActivity_DayNight_NoActionBar);
        content = new FrameLayout(themed);
        activity.setContentView(content, new ViewGroup.LayoutParams(1080, 2412));
    }

    @Test
    public void onlyTheEditorsRowsWait() {
        assertTrue(TerminalActionsSheet.Action.APPEARANCE.opensEditor());
        assertTrue(TerminalActionsSheet.Action.SET_WALLPAPER.opensEditor());
        assertFalse(TerminalActionsSheet.Action.SETTINGS.opensEditor());
        assertFalse(TerminalActionsSheet.Action.STYLE.opensEditor());
    }

    @Test
    public void aRowThatOpensNoEditorRunsAtOnce() {
        ActionSheet sheet = openSheet();
        View row = sheet.rowFor(TerminalActionsSheet.Action.SETTINGS);
        assertNotNull(row);
        row.performClick();
        assertEquals(Arrays.<Object>asList(TerminalActionsSheet.Action.SETTINGS), told);
    }

    @Test
    public void onlyTheWallpaperDoorsPrepareThePicker() {
        assertTrue(TerminalActionsSheet.Action.SET_WALLPAPER.preparesWallpaper());
        assertFalse(TerminalActionsSheet.Action.APPEARANCE.preparesWallpaper());
    }

    @Test
    public void theWallpaperRowIsArmedAtTheTapAndTheSheetIsGoneOnlyAfterItsDoor() {
        ActionSheet sheet = openSheet();
        View row = sheet.rowFor(TerminalActionsSheet.Action.SET_WALLPAPER);
        assertNotNull(row);
        row.performClick();
        assertEquals("armed in the tap, while the card slides",
            Arrays.asList("armed SET_WALLPAPER"), steps);

        idle(2000);
        assertEquals(Arrays.asList("armed SET_WALLPAPER", "door SET_WALLPAPER", "gone"), steps);
    }

    @Test
    public void aSheetPutAwayWithoutItsSlideIsGoneWithNoDoor() {
        ActionSheet sheet = openSheet();
        View row = sheet.rowFor(TerminalActionsSheet.Action.SET_WALLPAPER);
        assertNotNull(row);
        row.performClick();
        sheet.closeImmediately();
        assertEquals(Arrays.asList("armed SET_WALLPAPER", "gone"), steps);
    }

    private final List<String> steps = new ArrayList<>();

    @NonNull
    private ActionSheet openSheet() {
        ActionSheet sheet = new ActionSheet(themed, new ActionSheet.Listener() {
            @Override public void onRowArmed(@NonNull ActionSheetRow row) {
                steps.add("armed " + row.token);
            }

            @Override public void onSheetGone() {
                steps.add("gone");
            }
        });
        content.addView(sheet, new FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        sheet.open("Terminal", TerminalActionsSheet.rows(themed, false, true, 7), row -> {
            told.add(row.token);
            steps.add("door " + row.token);
        });
        idle(2000);
        assertTrue(sheet.isOpen());
        steps.clear();
        return sheet;
    }

    private static void idle(long ms) {
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(ms));
    }

    @Test
    public void theWallpaperDoorOpensOnceTheSheetHasSettledHidden() {
        ActionSheet sheet = openSheet();
        View row = sheet.rowFor(TerminalActionsSheet.Action.SET_WALLPAPER);
        assertNotNull(row);
        row.performClick();
        assertFalse("the sheet is on its way down", sheet.isOpen());
        assertTrue("nothing opens over the closing card: " + told, told.isEmpty());

        idle(2000);
        assertEquals(View.GONE, sheet.getVisibility());
        assertEquals(Arrays.<Object>asList(TerminalActionsSheet.Action.SET_WALLPAPER), told);
    }

    @Test
    public void aSheetPutAwayWithoutItsSlideDropsTheWaitingDoor() {
        ActionSheet sheet = openSheet();
        View row = sheet.rowFor(TerminalActionsSheet.Action.APPEARANCE);
        assertNotNull(row);
        row.performClick();
        sheet.closeImmediately();
        idle(2000);
        assertTrue(told.toString(), told.isEmpty());
    }
}
