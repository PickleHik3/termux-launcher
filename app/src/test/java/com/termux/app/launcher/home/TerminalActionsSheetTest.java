package com.termux.app.launcher.home;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.view.ContextThemeWrapper;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.annotation.NonNull;

import com.termux.R;
import com.termux.app.launcher.home.TerminalActionsSheet.Action;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import android.app.Application;
import android.content.res.Configuration;
import android.graphics.Rect;

/** The terminal's More menu: its rows, and the sheet that draws them. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28, qualifiers = "w411dp-h918dp-420dpi", application = Application.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class TerminalActionsSheetTest {

    private ContextThemeWrapper themed;

    @Before
    public void setUp() {
        Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        themed = new ContextThemeWrapper(activity, R.style.Theme_TermuxActivity_DayNight_NoActionBar);
    }

    @NonNull
    private ActionSheet sheet() {
        return new ActionSheet(themed, new ActionSheet.Listener() { });
    }

    private static List<Object> tokens(List<ActionSheetRow> rows) {
        List<Object> out = new ArrayList<>();
        for (ActionSheetRow row : rows) out.add(row.token);
        return out;
    }

    @Test public void rowsStandInTwoGroupsInOrderWithStyleWhenInstalled() {
        List<ActionSheetRow> rows = TerminalActionsSheet.rows(themed, false, true, 4242);
        assertEquals(Arrays.<Object>asList(Action.COMMAND_PALETTE, Action.SELECT_URL,
            Action.SHARE_TRANSCRIPT, Action.RESET, Action.KILL_PROCESS, Action.APPEARANCE,
            Action.SET_WALLPAPER, Action.SHOW_WALLPAPER, Action.STYLE, Action.SETTINGS),
            tokens(rows));
        for (ActionSheetRow row : rows) {
            assertEquals(row.token.toString(), ((Action) row.token).group, row.group);
        }
        assertEquals(0, rows.get(4).group);
        assertEquals(1, rows.get(5).group);
    }

    @Test public void styleIsLeftOutWithoutTheCompanion() {
        assertEquals(Arrays.<Object>asList(Action.COMMAND_PALETTE, Action.SELECT_URL,
            Action.SHARE_TRANSCRIPT, Action.RESET, Action.KILL_PROCESS, Action.APPEARANCE,
            Action.SET_WALLPAPER, Action.SHOW_WALLPAPER, Action.SETTINGS),
            tokens(TerminalActionsSheet.rows(themed, false, false, 1)));
    }

    @Test public void wallpaperOpensThePickerAndReadsApartFromTheSwitch() {
        assertEquals("Wallpaper", themed.getString(R.string.terminal_actions_wallpaper));
        assertEquals("Show wallpaper", themed.getString(R.string.action_enable_background_image));
        assertEquals("Hide wallpaper", themed.getString(R.string.action_disable_background_image));
        assertNotNull(Action.SET_WALLPAPER.door());
        assertTrue(Action.SET_WALLPAPER.door().opensWallpaperPicker());
        assertNull("the switch opens nothing", Action.SHOW_WALLPAPER.door());
        // No Home page is needed: the item stands whatever the sheet is given.
        assertTrue(tokens(TerminalActionsSheet.rows(themed, false, false, 1))
            .contains(Action.SET_WALLPAPER));
    }

    @Test public void theSheetDrawsTheRowsUnderItsTitleAndHandsBackTheTappedOne() {
        ActionSheet sheet = sheet();
        List<Object> picked = new ArrayList<>();
        sheet.open("Terminal", TerminalActionsSheet.rows(themed, false, true, 7),
            row -> picked.add(row.token));
        assertEquals("Terminal", ((TextView) sheet.findViewById(R.id.action_sheet_title)).getText().toString());
        assertTrue(sheet.isOpen());
        View reset = sheet.rowFor(Action.RESET);
        assertNotNull(reset);
        reset.performClick();
        assertEquals(Arrays.<Object>asList(Action.RESET), picked);
        assertEquals(false, sheet.isOpen());
    }

    @Test public void theLastRowIsReachedByScrollingInLandscape() {
        ActionSheet sheet = sheet();
        sheet.open("Terminal", TerminalActionsSheet.rows(themed, false, true, 7), row -> { });
        sheet.measure(View.MeasureSpec.makeMeasureSpec(2274, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(1006, View.MeasureSpec.EXACTLY));
        sheet.layout(0, 0, 2274, 1006);
        ViewGroup card = sheet.findViewById(R.id.action_sheet_card);
        View last = sheet.rowFor(Action.SETTINGS);
        assertNotNull(last);
        last.requestRectangleOnScreen(new Rect(0, 0, last.getWidth(), last.getHeight()), true);
        Rect inCard = new Rect(0, 0, last.getWidth(), last.getHeight());
        card.offsetDescendantRectToMyCoords(last, inCard);
        assertTrue("a whole row: " + last.getHeight(), last.getHeight() >= last.getMinimumHeight());
        assertTrue("inside the card: " + inCard + " of " + card.getHeight(),
            inCard.bottom <= card.getHeight() - card.getPaddingBottom());
    }

    @Test public void everyLabelIsWholeInItsRowWithLargeText() {
        Configuration large = new Configuration(themed.getResources().getConfiguration());
        large.fontScale = 2f;
        themed = new ContextThemeWrapper(themed.createConfigurationContext(large),
            R.style.Theme_TermuxActivity_DayNight_NoActionBar);
        ActionSheet sheet = sheet();
        sheet.open("Terminal", TerminalActionsSheet.rows(themed, false, true, 13452), row -> { });
        sheet.measure(View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(2264, View.MeasureSpec.EXACTLY));
        sheet.layout(0, 0, 1080, 2264);
        for (Action action : Action.values()) {
            View row = sheet.rowFor(action);
            assertNotNull(action.name(), row);
            TextView label = row.findViewById(R.id.action_sheet_row_label);
            assertEquals(action + " is cut short", 0,
                label.getLayout().getEllipsisCount(label.getLineCount() - 1));
            assertTrue(action + " fills its row: " + label.getHeight() + " of " + row.getHeight(),
                label.getHeight() < row.getHeight());
        }
        assertEquals("two rows on a line stand equally tall",
            sheet.rowFor(Action.SHARE_TRANSCRIPT).getHeight(), sheet.rowFor(Action.RESET).getHeight());
    }

    /** "Prozess beenden (15523)" stood in three lines beside an empty half. */
    @Test @org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE)
    public void aRowAloneOnItsLineHasTheWholeLineForItsWords() {
        Configuration german = new Configuration(themed.getResources().getConfiguration());
        german.setLocale(java.util.Locale.GERMAN);
        themed = new ContextThemeWrapper(themed.createConfigurationContext(german),
            R.style.Theme_TermuxActivity_DayNight_NoActionBar);
        ActionSheet sheet = sheet();
        sheet.open("Terminal", TerminalActionsSheet.rows(themed, false, true, 15523), row -> { });
        sheet.measure(View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(2264, View.MeasureSpec.EXACTLY));
        TextView label = sheet.rowFor(Action.KILL_PROCESS).findViewById(R.id.action_sheet_row_label);
        assertEquals(label.getText().toString(), 1, label.getLineCount());
    }

    @Test public void theWallpaperRowSaysWhatTheTapWillDo() {
        assertEquals(themed.getString(R.string.action_disable_background_image),
            TerminalActionsSheet.rows(themed, true, true, 1).get(7).label.toString());
        assertEquals(themed.getString(R.string.action_enable_background_image),
            TerminalActionsSheet.rows(themed, false, true, 1).get(7).label.toString());
    }
}
