package com.termux.app.controlbar.dock.editor;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.app.Application;
import android.os.Build;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.GridLayoutManager;

import com.termux.R;
import com.termux.app.controlbar.dock.DockLayoutKind;
import com.termux.app.controlbar.dock.DockNames;
import com.termux.app.controlbar.dock.edit.DockPickerCatalogue;
import com.termux.app.editmode.add.DockTable;
import com.termux.app.things.AddItem;
import com.termux.app.window.WindowLayer;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.util.ArrayList;
import java.util.List;

/** Quick add's Extra keys page: a search field above the Add sheet's table of key caps. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.P, application = Application.class, qualifiers = "w411dp-h891dp")
public class DockQuickKeysTableTest {

    private Activity activity;
    private FrameLayout root;
    private DockQuickMenuView menu;
    private List<DockPickerCatalogue.Entry> entries;
    private final List<DockPickerCatalogue.Entry> picked = new ArrayList<>();
    private int imeAsks;
    private final List<Boolean> searchFocus = new ArrayList<>();

    @Before
    public void setUp() {
        activity = Robolectric.buildActivity(Activity.class).setup().get();
        activity.setTheme(com.google.android.material.R.style.Theme_MaterialComponents_DayNight);
        root = new FrameLayout(activity);
        FrameLayout editor = new FrameLayout(activity);
        editor.setId(WindowLayer.EDITOR.hostId());
        root.addView(editor);
        activity.setContentView(root);
        entries = DockPickerCatalogue.quick(null,
            LauncherDockEditorHost.withFace(activity, DockNames.INSTANCE.actionIds()),
            DockLayoutKind.TERMINAL, null);
        menu = new DockQuickMenuView(activity, entries, 24f, new DockQuickMenuView.Listener() {
            @Override public void onPick(@NonNull DockPickerCatalogue.Entry entry) { picked.add(entry); }
            @Override public void onDismiss() { }
            @Override public void onSystemImeRequested() { imeAsks++; }
            @Override public void onSearchFocus(android.view.View editor) { searchFocus.add(editor != null); }
        });
        layout();
        assertTrue(menu.show(root, 300f, 300f));
        layout();
    }

    private void layout() {
        layout(1000);
    }

    private void layout(int width) {
        for (int i = 0; i < 2; i++) {
            root.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(2000, View.MeasureSpec.EXACTLY));
            root.layout(0, 0, width, 2000);
            org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();
        }
    }

    private int cardWidth() {
        return ((ViewGroup) menu.searchField().getParent()).getWidth();
    }

    private void openKeys() {
        assertTrue(menu.tapRow(activity.getString(R.string.dock_quick_extra_keys)));
        layout();
    }

    /** The caps on show: views of the table that carry a description. */
    private List<View> caps() {
        List<View> out = new ArrayList<>();
        for (int i = 0; i < menu.table().getChildCount(); i++) {
            View child = menu.table().getChildAt(i);
            if (child.getContentDescription() != null) out.add(child);
        }
        return out;
    }

    @NonNull
    private List<AddItem> items() {
        List<AddItem> items = new ArrayList<>();
        for (DockPickerCatalogue.Entry entry : entries) {
            items.add(new AddItem(AddItem.KIND_DOCK, entry.id, DockEditorCards.entryName(activity, entry), entry,
                entry.group.name()));
        }
        return items;
    }

    @Test
    public void extraKeysIsASearchFieldAboveATableNotRows() {
        int topWidth = cardWidth();
        assertEquals(View.GONE, menu.searchField().getVisibility());
        openKeys();
        assertEquals(DockPickerCatalogue.Page.KEYS, menu.page());
        assertEquals(View.VISIBLE, menu.searchField().getVisibility());
        assertEquals(View.VISIBLE, menu.table().getVisibility());
        // Back is the only row left; the keys are caps.
        assertEquals(1, menu.rowWords().size());
        assertEquals(activity.getString(R.string.dock_quick_back), menu.rowWords().get(0).toString());
        assertTrue("the card grew for the table", cardWidth() > topWidth);
        int columns = ((GridLayoutManager) menu.table().getLayoutManager()).getSpanCount();
        assertTrue("four caps or more across, got " + columns, columns >= 4);
        assertFalse(caps().isEmpty());
    }

    @Test
    public void tableHoldsTheCellsTheAddSheetShows() {
        openKeys();
        List<DockTable.Cell> cells = DockTable.pageCells(items(), "", DockTable.PAGE_KEYS);
        assertEquals(cells.size(), menu.table().getAdapter().getItemCount());
        int headers = 0;
        for (DockTable.Cell cell : cells) if (cell.isHeader()) headers++;
        assertEquals("Keys, Modifiers and Actions", 3, headers);
    }

    @Test
    public void typingFiltersAndNoMatchShowsOneLine() {
        openKeys();
        menu.searchField().setText("pgup");
        layout();
        assertEquals(1, caps().size());
        menu.searchField().setText("zzzzqq");
        layout();
        assertEquals(View.VISIBLE, menu.emptyLine().getVisibility());
        assertEquals(View.GONE, menu.table().getVisibility());
        assertEquals(activity.getString(R.string.add_dock_no_matches), menu.emptyLine().getText().toString());
        menu.searchField().setText("");
        layout();
        assertEquals(View.GONE, menu.emptyLine().getVisibility());
        assertFalse(caps().isEmpty());
    }

    @Test
    public void touchingTheFieldAsksTheHostForTheSystemKeyboardFirst() {
        openKeys();
        long now = android.os.SystemClock.uptimeMillis();
        menu.searchField().dispatchTouchEvent(android.view.MotionEvent.obtain(now, now,
            android.view.MotionEvent.ACTION_DOWN, 5f, 5f, 0));
        assertEquals(1, imeAsks);
    }

    @Test
    public void aCapTapPicksItsKeyAndClosesTheCard() {
        openKeys();
        menu.searchField().setText("pgup");
        layout();
        View cap = caps().get(0);
        assertNotNull(cap);
        assertTrue(cap.performClick());
        assertEquals(1, picked.size());
        assertEquals("key:pgup", picked.get(0).id);
        assertFalse(menu.isOpen());
    }

    @Test
    public void backReturnsToRowsAtTheShortWidth() {
        int topWidth = cardWidth();
        openKeys();
        assertTrue(menu.tapRow(activity.getString(R.string.dock_quick_back)));
        layout();
        assertEquals(DockPickerCatalogue.Page.TOP, menu.page());
        assertEquals(View.GONE, menu.searchField().getVisibility());
        assertEquals(View.GONE, menu.table().getVisibility());
        assertEquals(topWidth, cardWidth());
        assertTrue(menu.rowWords().size() > 1);
    }

    @Test
    public void shortImeViewportKeepsMatchingCapReachable() {
        openKeys();
        menu.searchField().setText("pgup");
        layout();
        // A keyboard that leaves only a short band of the host above it.
        View host = (View) menu.getParent();
        int[] at = new int[2];
        host.getLocationInWindow(at);
        int hostBottom = at[1] + host.getHeight();
        int band = 200;
        menu.onImeMoved((host.getHeight() - band) + (host.getRootView().getHeight() - hostBottom));
        layout();
        View card = menu.getChildAt(0);
        int[] tableAt = new int[2];
        menu.table().getLocationInWindow(tableAt);
        assertTrue("the table stays above the keyboard", tableAt[1] + menu.table().getHeight() <= at[1] + band);
        assertTrue("the table keeps room: " + menu.table().getHeight(), menu.table().getHeight() > 0);
        assertFalse("a matching cap is on show", caps().isEmpty());
        View cap = caps().get(0);
        assertTrue(cap.performClick());
        assertEquals("key:pgup", picked.get(0).id);
    }

    @Test
    public void dpadActivationRequestsImeBeforeShow() {
        openKeys();
        assertTrue("focus alone asks for nothing", searchFocus.isEmpty());
        assertTrue(menu.searchField().dispatchKeyEvent(new android.view.KeyEvent(android.view.KeyEvent.ACTION_DOWN,
            android.view.KeyEvent.KEYCODE_DPAD_CENTER)));
        assertEquals("the owner is asked (Hold first, then the show) on the centre key", 1, searchFocus.size());
        assertTrue(searchFocus.get(0));
    }

    @Test
    public void broadSearchMeasuresOnlyViewportRows() {
        openKeys();
        int total = menu.table().getAdapter().getItemCount();
        assertTrue("a long catalogue, got " + total, total > 40);
        assertTrue("only the rows in view are bound, got " + menu.table().getChildCount() + " of " + total,
            menu.table().getChildCount() < total / 2);
        menu.searchField().setText("a");
        layout();
        assertTrue(menu.table().getChildCount() < menu.table().getAdapter().getItemCount());
    }

    @Test
    @Config(qualifiers = "w411dp-h891dp-450dpi")
    public void fourColumnsAtFractionalDensity() {
        layout(1500);
        openKeys();
        layout(1500);
        int columns = ((GridLayoutManager) menu.table().getLayoutManager()).getSpanCount();
        assertEquals(4, columns);
    }

    @Test
    public void quickCapsDoNotExposeLongClick() {
        openKeys();
        assertFalse(caps().isEmpty());
        for (View cap : caps()) {
            assertFalse(cap.isLongClickable());
            android.view.accessibility.AccessibilityNodeInfo info = cap.createAccessibilityNodeInfo();
            for (android.view.accessibility.AccessibilityNodeInfo.AccessibilityAction action : info.getActionList()) {
                assertFalse(action.getId() == android.view.accessibility.AccessibilityNodeInfo.ACTION_LONG_CLICK);
            }
        }
    }
}
