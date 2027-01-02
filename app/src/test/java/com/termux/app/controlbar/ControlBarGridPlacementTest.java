package com.termux.app.controlbar;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.app.Application;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;
import android.os.Build;
import android.os.SystemClock;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.accessibility.AccessibilityNodeInfo;
import android.view.accessibility.AccessibilityNodeProvider;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.controlbar.dock.DockLayoutDefaults;
import com.termux.app.controlbar.dock.DockTestHomes;
import com.termux.app.controlbar.dock.DockLayouts;
import com.termux.app.controlbar.dock.model.ControlBarTool;
import com.termux.app.controlbar.dock.model.ControlBarToolOrder;
import com.termux.app.controlbar.dock.model.DockAct;
import com.termux.app.controlbar.dock.model.DockBlock;
import com.termux.app.controlbar.dock.model.DockButton;
import com.termux.app.controlbar.dock.model.DockItem;
import com.termux.app.controlbar.dock.model.DockLayout;
import com.termux.app.controlbar.dock.model.DockRow;
import com.termux.app.controlbar.dock.model.MediaLook;
import com.termux.app.terminal.extrakeys.ExtraKeyModifiers;
import com.termux.app.tiling.Place;
import com.termux.app.tiling.TilingPane;
import com.termux.app.tiling.desktop.TilingDesktop;
import com.termux.shared.termux.extrakeys.ExtraKeyButton;
import com.termux.shared.termux.extrakeys.SpecialButton;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowLooper;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.TimeUnit;

/**
 * A layout the user changed stands on its grid (ADR 0051, {@link DockPlacement}): its rows top to
 * bottom at their heights, buttons at their cells taking presses; an empty layout is no Dock at
 * all, and comes back when a row is added.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.P, application = Application.class, qualifiers = "w400dp-h800dp-mdpi")
public class ControlBarGridPlacementTest {

    /** One cell of the shipped ten-cell grid, in units. */
    private static final int C = DockLayout.UNITS / 10;

    private Activity activity;
    private ControlBar bar;
    private ControlBarView view;
    private final ExtraKeyModifiers modifiers = new ExtraKeyModifiers();
    private final List<String> sent = new ArrayList<>();
    private final List<String> heard = new ArrayList<>();

    @Before public void setUp() {
        activity = Robolectric.buildActivity(Activity.class).setup().get();
        bar = new ControlBar(activity, new FakeHost(), new FakeDesktop());
        view = (ControlBarView) bar.view();
        bar.setModifiers(modifiers);
        bar.setHomeKeyTarget(() -> true);
        bar.setDockSender(new ControlBar.DockSender() {
            @Override public void sendKey(@NonNull ExtraKeyButton key) {
                sent.add("key " + key.getKey());
            }

            @Override public void openApp(@NonNull String packageName, @Nullable String activity) {
                sent.add("app " + packageName);
            }
        });
    }

    private void show(@NonNull List<DockRow> rows) {
        DockLayouts shipped = DockLayoutDefaults.shipped(true, false, false);
        bar.onFrontChanged();
        bar.setDockLayouts(DockLayouts.linked(DockLayout.of(rows), DockLayoutDefaults.terminal()));
        lay();
    }

    private void lay() {
        int height = view.morphBoundsPx();
        view.measure(View.MeasureSpec.makeMeasureSpec(388, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(Math.max(0, height), View.MeasureSpec.EXACTLY));
        view.layout(0, 0, 388, Math.max(0, height));
        ShadowLooper.idleMainLooper();
    }

    private long downTime;

    private boolean touch(int action, float x, float y) {
        long now = SystemClock.uptimeMillis();
        if (action == MotionEvent.ACTION_DOWN) downTime = now;
        MotionEvent event = MotionEvent.obtain(downTime, now, action, x, y + view.contentTopPx(), 0);
        boolean taken = view.dispatchTouchEvent(event);
        event.recycle();
        return taken;
    }

    private static DockRow keys(String... names) {
        List<DockItem> items = new ArrayList<>();
        for (int i = 0; i < names.length; i++) items.add(DockItem.button(DockButton.of(DockAct.key(names[i])), i * C, C));
        return DockRow.of(DockRow.Show.ALWAYS, true, items);
    }

    @Test
    public void aKeyRowBetweenHomesRowsStandsOnTheGridAndTakesItsPress() {
        List<DockRow> rows = new ArrayList<>(DockTestHomes.home(true, false, false).rows());
        rows.add(1, keys("esc", "tab"));
        show(rows);
        assertEquals(DockPlacement.Case.CHANGED, view.placement());
        float density = activity.getResources().getDisplayMetrics().density;
        // Status (32), keys (44), apps (68) inside the padding: the room is the grid's.
        assertEquals(8 + 32 + 44 + 68, bar.layoutDp(false), 0f);
        // Esc and Tab are buttons; the apps row's Navigation and Search are the tools' own cells.
        assertEquals(2, view.mButtonItems.size());
        assertEquals("esc", view.mButtonItems.get(0).button().tap().value());
        assertTrue(view.zoneBounds(ControlBarRows.Zone.SEARCH).top >= (4 + 32 + 44) * density - 1f);
        RectF esc = view.mButtonCells.get(0);
        // The key row is the second row: under the status row's 32 dp, after the 4 dp padding.
        assertEquals((4 + 32) * density, esc.top, 1f);
        assertEquals((4 + 32 + 44) * density, esc.bottom, 1f);
        touch(MotionEvent.ACTION_DOWN, esc.centerX(), esc.centerY());
        touch(MotionEvent.ACTION_UP, esc.centerX(), esc.centerY());
        assertEquals(Collections.singletonList("key ESC"), sent);
    }

    /**
     * The strip stands where its row stands: between two rows it takes
     * a band there, the rows under it move down by it, and the letters' view is laid over it.
     */
    @Test
    public void anAzStripStandsWhereItsRowStandsNotAlwaysAtTheFoot() {
        View row = new View(activity);
        bar.setAzRow(row);
        float density = activity.getResources().getDisplayMetrics().density;
        List<DockRow> rows = new ArrayList<>(DockTestHomes.home(true, false, false).rows());
        show(new ArrayList<>(rows));
        float appsTopWithout = view.zoneBounds(ControlBarRows.Zone.SEARCH).top;
        int topRow = 0;
        while (topRow < rows.size() && rows.get(topRow).isTop()) topRow++;
        rows.add(topRow, DockRow.of(DockRow.Show.ALWAYS, true, Collections.singletonList(
            DockItem.block(DockBlock.AZ, 0, DockLayout.UNITS))));
        show(rows);
        assertTrue(bar.azRowAsked());
        float band = ControlBarPlacement.AZ_ROW_DP * density;
        // The strip is the first row: it stands at the padding, and the apps row moved down by it.
        float air = DockButtonRows.ITEM_AIR_DP * density;
        assertEquals(ControlBarPlacement.PAD_DP * density + air, view.azItem().top, 1f);
        assertEquals(band - 2 * air, view.azItem().height(), 1f);
        assertEquals(appsTopWithout + band, view.zoneBounds(ControlBarRows.Zone.SEARCH).top, 2f);
        // The letters' view follows the row: laid out at the foot, it is moved up to the strip.
        // (the letters' view is as tall as the item, which stands the air in from the band).
        float footTop = view.getHeight() - ControlBarPlacement.PAD_DP * density - view.azItem().height();
        assertEquals(view.azItem().top - footTop, row.getTranslationY(), 1f);
    }

    /**
     * The A-Z item is an item like any other: in a row with buttons
     * it stands in its own cells, a line tall like them, and the letters' view is placed over those
     * cells and nowhere else.
     */
    @Test
    public void anAzItemSharingARowStandsInItsOwnCellsAsTallAsTheRow() {
        View row = new View(activity);
        row.setLayoutParams(new android.widget.FrameLayout.LayoutParams(1, 1));
        bar.setAzRow(row);
        float density = activity.getResources().getDisplayMetrics().density;
        List<DockRow> rows = new ArrayList<>(DockTestHomes.home(true, false, false).rows());
        List<DockItem> items = new ArrayList<>();
        items.add(DockItem.button(DockButton.of(DockAct.key("esc")), 0, C));
        items.add(DockItem.block(DockBlock.AZ, 3 * C, 6 * C));
        rows.add(1, DockRow.of(DockRow.Show.ALWAYS, true, items));
        show(rows);
        assertTrue(bar.azRowAsked());
        RectF item = view.azItem();
        assertFalse("the item is placed", item.isEmpty());
        RectF esc = view.mButtonCells.get(0);
        // The row's own height (the layout's row height), not the letters' thin band.
        float air = DockButtonRows.ITEM_AIR_DP * density;
        assertEquals(esc.height() - 2 * air, item.height(), 1f);
        assertEquals(esc.top + air, item.top, 1f);
        // Its cells: to the right of the button, six cells wide of ten.
        assertTrue(item.left > esc.right);
        assertEquals(0.6f, item.width() / (view.getWidth() - 2 * ControlBarView.SIDE_PAD_DP * density), 0.08f);
        assertEquals(View.VISIBLE, row.getVisibility());
        // The press band still holds the row (the item is not a thin band apart from it).
        assertEquals(item.left, row.getTranslationX(), 1f);
        // Sized in the same pass that placed it, with no posted layout waiting: its bounds are the cells.
        assertEquals(Math.round(item.width()), row.getWidth());
        assertEquals(Math.round(item.height()), row.getHeight());
        assertEquals(Math.round(item.width()), row.getLayoutParams().width);
    }

    @Test
    public void searchMovedIntoAKeyRowIsTheSearchTool() {
        List<DockItem> items = new ArrayList<>();
        items.add(DockItem.button(DockButton.of(DockAct.key("esc")), 0, C));
        items.add(DockItem.button(DockButton.of(DockAct.action(ControlBarToolOrder.id(ControlBarTool.SEARCH))), C, C));
        show(Collections.singletonList(DockRow.of(DockRow.Show.ALWAYS, true, items)));
        assertEquals(DockPlacement.Case.CHANGED, view.placement());
        assertEquals(1, view.mButtonItems.size());
        RectF search = view.zoneBounds(ControlBarRows.Zone.SEARCH);
        assertFalse(search.isEmpty());
        // Beside Esc, in the same row: the second cell.
        assertEquals(view.mButtonCells.get(0).right, search.left, 1f);
        touch(MotionEvent.ACTION_DOWN, search.centerX(), search.centerY());
        touch(MotionEvent.ACTION_UP, search.centerX(), search.centerY());
        assertEquals(Collections.singletonList("search"), heard);
        assertTrue(sent.isEmpty());
    }

    @Test
    public void changedHomeAzFollowsTheBlockNotTheLegacySetting() {
        View row = new View(activity);
        bar.setAzRow(row);
        // The A–Z setting is off (or on a side): it does not want the letters at the bottom.
        List<DockRow> rows = new ArrayList<>(DockTestHomes.home(true, false, false).rows());
        rows.add(1, keys("esc"));
        rows.add(DockRow.of(DockRow.Show.KEYBOARD_DOWN, true, Collections.singletonList(
            DockItem.block(DockBlock.AZ, 0, DockLayout.UNITS))));
        show(rows);
        assertEquals(DockPlacement.Case.CHANGED, view.placement());
        assertTrue(bar.azFollowsGrid());
        assertTrue("the layout's A–Z row shows", bar.azRowAsked());
        assertEquals(View.VISIBLE, row.getVisibility());

        // While typing the A–Z row is hidden: so are the letters.
        bar.setTyping(true);
        lay();
        assertFalse(bar.azRowAsked());
        assertEquals(View.GONE, row.getVisibility());

        // A layout with no A–Z row carries no letters, whatever the setting says.
        bar.setTyping(false);
        show(new ArrayList<>(DockTestHomes.home(true, false, false).rows()));
        assertTrue(bar.azFollowsGrid());
        assertFalse(bar.azRowAsked());
    }

    /**
     * The developer's report (12-09): turning the A–Z row on and off in the Dock editor moved the
     * status items. A strip on the derived layout is one more row of the grid; the layout, not the
     * setting, says whether the letters show.
     */
    @Test
    public void anAzStripIsARowOfTheGridAndTheLayoutSaysWhetherTheLettersShow() {
        View row = new View(activity);
        bar.setAzRow(row);
        show(new ArrayList<>(DockTestHomes.home(true, false, false).rows()));
        RectF before = new RectF(view.zoneBounds(ControlBarRows.Zone.PLACE));

        show(new ArrayList<>(DockTestHomes.home(true, false, true).rows()));
        assertEquals(DockPlacement.Case.CHANGED, view.placement());
        assertTrue(bar.azFollowsGrid());
        assertTrue("the layout's strip shows the letters", bar.azRowAsked());
        assertEquals(View.VISIBLE, row.getVisibility());
        assertEquals("the status row stays where it stood", before.left,
            view.zoneBounds(ControlBarRows.Zone.PLACE).left, 0.01f);

        show(new ArrayList<>(DockTestHomes.home(true, false, false).rows()));
        assertEquals(DockPlacement.Case.CHANGED, view.placement());
        assertFalse(bar.azRowAsked());
        assertEquals(View.GONE, row.getVisibility());
        assertEquals(before, view.zoneBounds(ControlBarRows.Zone.PLACE));

        // A strip shown with the keyboard down only: the thickness predicted for typing has no letters.
        List<DockRow> rows = new ArrayList<>(DockTestHomes.home(true, false, false).rows());
        rows.add(DockRow.of(DockRow.Show.KEYBOARD_DOWN, true, Collections.singletonList(
            DockItem.block(DockBlock.AZ, 0, DockLayout.UNITS))));
        show(rows);
        assertEquals(DockPlacement.Case.CHANGED, view.placement());
        assertTrue(bar.azRowAsked(false));
        assertFalse(bar.azRowAsked(true));
    }

    @Test
    public void anEmptyDockHasNoRoomTakesNoTouchAndComesBack() {
        show(Collections.<DockRow>emptyList());
        assertEquals(DockPlacement.Case.EMPTY, view.placement());
        assertEquals(0f, bar.layoutDp(false), 0f);
        assertFalse(touch(MotionEvent.ACTION_DOWN, 10f, 10f));

        // A row is added (the store's listener): the Dock is back, no restart.
        show(Collections.singletonList(keys("esc")));
        assertEquals(DockPlacement.Case.CHANGED, view.placement());
        assertEquals(8 + 44, bar.layoutDp(false), 0f);
        RectF esc = view.mButtonCells.get(0);
        touch(MotionEvent.ACTION_DOWN, esc.centerX(), esc.centerY());
        touch(MotionEvent.ACTION_UP, esc.centerX(), esc.centerY());
        assertEquals(Collections.singletonList("key ESC"), sent);
    }

    private final class FakeDesktop implements ControlBar.Desktop {
        @Override public void setFrontListener(@Nullable TilingDesktop.FrontListener listener) { }
        @NonNull @Override public Place front() { return Place.home(0); }
        @NonNull @Override public List<TilingPane> frontPanes() { return Collections.emptyList(); }
        @Nullable @Override public TilingPane frontMainPane() { return null; }
        @Override public long frontFocusedPaneId() { return -1; }
        @Override public boolean focusPane(long paneId) { return true; }
        @Override public void split() { }
        @Override public void newTerminal() { heard.add("new terminal"); }
        @Override public boolean toggleFrontKeyboard() { return false; }
        @Override public boolean toggleFrontMouseMode() { return false; }
        @Override public boolean frontFullScreen() { return false; }
        @Override public boolean setFrontFullScreen(boolean value) { return false; }
    }

    private final class FakeHost implements ControlBar.Host {
        @Override public int homePageCount() { return 1; }
        @Override public int homePageInFront() { return 0; }
        @Override public void showHomePage(int page) { }
        @NonNull @Override public List<ControlBarView.PinnedApp> pinnedApps() { return Collections.emptyList(); }
        @Override public void openPinnedApp(int index) { }
        @Override public void holdPinnedApp(int index, @NonNull View anchor) { }
        @Override public void openSearch() { heard.add("search"); }
        @Override public void openDrawer() { }
        @Override public void openOverview() { }
        @Override public boolean drawerToolShown() { return false; }
        @Nullable @Override public Drawable glass(float radiusPx, @NonNull View anchor) { return null; }
        @Override public float cornerRadiusPx() { return 0f; }
        @Override public int ink() { return 0xFFFFFFFF; }
        @Override public int accent() { return 0xFF00FF00; }
    }

    /** Everything the feed tells outlives the activity: a bar still told keeps its activity for good. */
    @Test public void aReleasedBarNoLongerFollowsWhatPlays() {
        java.util.Collection<?> told = org.robolectric.util.ReflectionHelpers.getStaticField(
            com.termux.app.statusbar.TopPaneFeed.class, "OBSERVERS");
        int before = told.size();
        DockItem player = DockItem.block(DockBlock.MEDIA, 0, 5 * C)
            .withMedia(MediaLook.ADDED.withHides(true));
        DockLayout home = DockLayout.of(Collections.singletonList(
            DockRow.of(DockRow.Show.ALWAYS, true, Collections.singletonList(player))));
        DockLayouts layouts = new DockLayouts(home, home, home, Collections.<String, DockButton>emptyMap());
        bar.setDockLayouts(layouts);
        assertEquals("it follows while the item may go", before + 1, told.size());
        bar.releaseReadings();
        assertEquals(before, told.size());
        // A change of settings may still be on its way.
        bar.setDockLayouts(layouts);
        assertEquals(before, told.size());
    }
}
