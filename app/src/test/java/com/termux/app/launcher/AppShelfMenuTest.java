package com.termux.app.launcher;

import android.app.Activity;
import android.app.Application;
import android.content.Context;
import android.graphics.Rect;
import android.graphics.drawable.ColorDrawable;
import android.os.Build;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.PopupWindow;

import com.termux.app.launcher.model.AppRef;
import com.termux.app.launcher.popup.AnchoredMenu;
import com.termux.app.launcher.popup.MenuRow;
import com.termux.app.launcher.model.LauncherAppEntry;
import com.termux.app.launcher.model.PinnedAppItem;
import com.termux.app.launcher.model.PinnedItem;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.Shadows;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.ConscryptMode;
import org.robolectric.util.ReflectionHelpers;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

/**
 * The App menu. First its shape: the drawer's menu is the one every surface opens, plus Hide, and it
 * finds for itself whether the app is on the Dock, so a pinned app is never offered "Pin" again.
 *
 * <p>Second, placement: a menu opens upward and is then clamped into the visible frame. An app in the
 * drawer's first row has nothing above it, and the clamp alone would park the menu on top of the icon
 * that opened it, so there it flips below; an icon low on the screen keeps the upward menu.
 */
@RunWith(RobolectricTestRunner.class)
// A real phone geometry: the placement question only exists on a screen tall enough for a menu to
// have room above a bottom anchor and none above a top one.
@Config(sdk = {Build.VERSION_CODES.P}, qualifiers = "w411dp-h891dp-xxhdpi", application = Application.class)
@ConscryptMode(ConscryptMode.Mode.OFF)
public class AppShelfMenuTest {

    private static final String PACKAGE = "com.example.drawerapp";
    private static final String ACTIVITY = "com.example.drawerapp.Main";

    private ActivityController<Activity> controller;
    private Activity activity;
    private FrameLayout host;
    private AppShelf shelf;

    @Before
    public void setUp() {
        controller = Robolectric.buildActivity(Activity.class).setup();
        activity = controller.get();
        host = new FrameLayout(activity);
        activity.setContentView(host, new ViewGroup.LayoutParams(720, 160));
        shelf = new AppShelf(host);
        shelf.setIconSizePx(dp(24));
        shelf.attach();
        idle();
    }

    @After
    public void tearDown() {
        if (controller != null) controller.close();
    }

    // -------------------------------------------------------------------- menu shape

    @Test
    public void anUnpinnedAppsMenu_offersPinWhereverItIsOpened() {
        LauncherAppEntry entry = entry();
        setPinnedItems(Collections.emptyList());

        List<String> fromDrawer = drawerMenu(entry);
        List<String> fromHome = homeMenu(entry);

        // The drawer adds Hide (drawer-only, any app); every other row is the shared menu's.
        assertTrue("expected Hide in the drawer, got " + fromDrawer, fromDrawer.contains("Hide"));
        assertFalse("Hide is the drawer's alone, got " + fromHome, fromHome.contains("Hide"));
        for (List<String> menu : java.util.Arrays.asList(fromDrawer, fromHome)) {
            assertTrue("expected the unpinned shape, got " + menu, menu.contains("Pin"));
            assertFalse("expected the unpinned shape, got " + menu, menu.contains("Unpin"));
            assertTrue("expected the unpinned shape, got " + menu, menu.contains("Change icon"));
        }
    }

    @Test
    public void aPinnedAppsMenu_offersUnpinInTheDrawerToo() {
        LauncherAppEntry entry = entry();
        // The drawer never says the app is pinned; the menu has to find it from the app itself.
        setPinnedItems(Collections.singletonList(new PinnedAppItem(entry.appRef)));

        List<String> fromDrawer = drawerMenu(entry);

        assertTrue("expected Hide in the drawer, got " + fromDrawer, fromDrawer.contains("Hide"));
        assertTrue("expected the pinned shape, got " + fromDrawer, fromDrawer.contains("Unpin"));
        assertFalse("expected the pinned shape, got " + fromDrawer, fromDrawer.contains("Pin"));
        assertTrue("expected the pinned shape, got " + fromDrawer, fromDrawer.contains("Change icon"));
    }

    // -------------------------------------------------------------------- placement

    @Test
    public void aTopAnchor_flipsTheMenuBelowItself() {
        int popupHeight = 420;
        Rect frame = visibleFrame();
        FixedAnchor anchor = new FixedAnchor(activity, frame.top);
        RecordingPopup popup = new RecordingPopup(activity, 300, popupHeight);

        showAt(popup, anchor);

        int gap = dp(4);
        assertEquals(clamp(frame.top + FixedAnchor.SIZE + gap, frame.top,
            Math.max(frame.top, frame.bottom - popupHeight)), popup.y);
        assertTrue("a top anchor must not be covered by its own menu",
            popup.y >= frame.top + FixedAnchor.SIZE);
    }

    @Test
    public void aBottomAnchor_keepsTheUpwardPlacement() {
        int popupHeight = 420;
        Rect frame = visibleFrame();
        int anchorTop = frame.bottom - FixedAnchor.SIZE;
        FixedAnchor anchor = new FixedAnchor(activity, anchorTop);
        RecordingPopup popup = new RecordingPopup(activity, 300, popupHeight);

        showAt(popup, anchor);

        int gap = dp(4);
        assertEquals(anchorTop - popupHeight - gap, popup.y);
        assertTrue("the menu still opens upward", popup.y < anchorTop);
    }

    @Test
    public void anAnchorWithExactlyEnoughRoomAbove_doesNotFlip() {
        // The boundary case that decides whether the flip can ever fire for a low icon: the menu
        // fits above by exactly the gap, so the guard must not trigger.
        int popupHeight = 420;
        Rect frame = visibleFrame();
        int gap = dp(4);
        int anchorTop = frame.top + popupHeight + gap;
        FixedAnchor anchor = new FixedAnchor(activity, anchorTop);
        RecordingPopup popup = new RecordingPopup(activity, 300, popupHeight);

        showAt(popup, anchor);

        assertEquals(frame.top, popup.y);
    }

    // -------------------------------------------------------------------- helpers

    private List<String> drawerMenu(LauncherAppEntry entry) {
        return menuRowsFor(anchor -> {
            shelf.bindDrawerAppContextLongPress(anchor, entry, null, null);
            assertTrue("the long press was not consumed", anchor.performLongClick());
        });
    }

    private List<String> homeMenu(LauncherAppEntry entry) {
        return menuRowsFor(anchor -> shelf.showHomeAppContextPopup(anchor, entry, () -> { }));
    }

    /** Opens a menu on a fresh anchor and reads back the rows the popup was built from. */
    private List<String> menuRowsFor(java.util.function.Consumer<View> open) {
        View anchor = new View(activity);
        host.addView(anchor, new FrameLayout.LayoutParams(120, 120));
        idle();
        open.accept(anchor);
        idle();

        List<String> labels = new ArrayList<>();
        AnchoredMenu menu = ReflectionHelpers.getField(shelf, "appContextMenu");
        for (MenuRow menuRow : menu.rows()) {
            labels.add(String.valueOf(menuRow.rowView.getText()));
        }
        ReflectionHelpers.callInstanceMethod(shelf, "dismissAppContextPopup");
        idle();
        host.removeView(anchor);
        return labels;
    }

    private void showAt(PopupWindow popup, View anchor) {
        new AnchoredMenu(host, shelf.menuTheme())
            .placeAtAnchor(popup, anchor, false);
    }

    private Rect visibleFrame() {
        Rect frame = new Rect();
        host.getWindowVisibleDisplayFrame(frame);
        if (frame.isEmpty()) {
            frame.set(0, 0,
                activity.getResources().getDisplayMetrics().widthPixels,
                activity.getResources().getDisplayMetrics().heightPixels);
        }
        return frame;
    }

    private static int clamp(int value, int min, int max) {
        return Math.max(min, Math.min(max, value));
    }

    private int dp(int value) {
        return Math.round(value * activity.getResources().getDisplayMetrics().density);
    }

    private void setPinnedItems(List<PinnedItem> items) {
        ReflectionHelpers.setField(shelf, "pinnedItems", new ArrayList<>(items));
    }

    private LauncherAppEntry entry() {
        return new LauncherAppEntry(new AppRef(PACKAGE, ACTIVITY), "Drawer App",
            new ColorDrawable(0xFF223344));
    }

    private void idle() {
        Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();
    }

    /** An anchor with a screen position we control, so placement is arithmetic rather than layout. */
    private static final class FixedAnchor extends View {
        static final int SIZE = 150;

        private final int screenTop;

        FixedAnchor(Context context, int screenTop) {
            super(context);
            this.screenTop = screenTop;
            layout(0, screenTop, SIZE, screenTop + SIZE);
        }

        @Override
        public void getLocationOnScreen(int[] outLocation) {
            outLocation[0] = 0;
            outLocation[1] = screenTop;
        }
    }

    /** Records the placement instead of asking the window manager for a real window. */
    private static final class RecordingPopup extends PopupWindow {
        int x = Integer.MIN_VALUE;
        int y = Integer.MIN_VALUE;

        RecordingPopup(Context context, int width, int height) {
            super(context);
            setWidth(width);
            setHeight(height);
        }

        @Override
        public void showAtLocation(View parent, int gravity, int x, int y) {
            this.x = x;
            this.y = y;
        }
    }
}
