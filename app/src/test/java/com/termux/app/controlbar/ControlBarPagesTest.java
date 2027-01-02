package com.termux.app.controlbar;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.app.Application;
import android.graphics.RectF;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.os.Build;
import android.os.SystemClock;
import android.view.MotionEvent;
import android.view.View;
import android.view.accessibility.AccessibilityNodeInfo;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.R;
import com.termux.app.controlbar.dock.DockLayoutDefaults;
import com.termux.app.controlbar.dock.DockLayouts;
import com.termux.app.controlbar.dock.model.ControlBarTool;
import com.termux.app.controlbar.dock.model.ControlBarToolOrder;
import com.termux.app.controlbar.dock.model.DockAct;
import com.termux.app.controlbar.dock.model.DockBlock;
import com.termux.app.controlbar.dock.model.DockButton;
import com.termux.app.controlbar.dock.model.DockItem;
import com.termux.app.controlbar.dock.model.DockLayout;
import com.termux.app.controlbar.dock.model.DockLayoutKind;
import com.termux.app.controlbar.dock.model.DockRow;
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
 * The Dock's pages (ADR 0051): a sideways swipe on the button rows turns the rows that are not
 * marked "every page"; those stay. At mdpi a dp is a pixel.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.P, application = Application.class, qualifiers = "w400dp-h800dp-mdpi")
public class ControlBarPagesTest {

    /** One cell of the shipped ten-cell grid, in units. */
    private static final int C = DockLayout.UNITS / 10;

    private Activity activity;
    private ControlBar bar;
    private ControlBarView view;
    private final ExtraKeyModifiers modifiers = new ExtraKeyModifiers();
    private final List<String> sent = new ArrayList<>();
    private long at;
    private int searches;
    /** The pins the host gives the bar. */
    private final List<ControlBarView.PinnedApp> pins = new ArrayList<>();

    @Before public void setUp() {
        ControlBar.resetDockPages();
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

    private static DockItem key(String name, int cell) {
        return DockItem.button(DockButton.of(DockAct.key(name)), cell * C, C);
    }

    /** A row that stays on every page: Ctrl and Esc. */
    private static DockRow stays() {
        return DockRow.of(DockRow.Show.ALWAYS, true, Arrays.asList(
            DockItem.button(DockButton.of(DockAct.modifier("ctrl")), 0, C), key("esc", 1)));
    }

    /** A turning row: Tab on page 1, and F1 on page 2 when it has two. */
    private static DockRow turning(int pages) {
        DockRow row = DockRow.of(DockRow.Show.ALWAYS, false, Collections.singletonList(key("tab", 0)));
        if (pages > 1) row = row.withPage(1, Collections.singletonList(key("f1", 0)));
        return row;
    }

    @Nullable
    private RectF cellOf(String name) {
        for (int i = 0; i < view.mButtonItems.size(); i++) {
            if (view.mButtonItems.get(i).button().tap().value().equals(name)) return new RectF(view.mButtonCells.get(i));
        }
        return null;
    }

    private void event(int action, float x, float y, long time) {
        if (action == MotionEvent.ACTION_DOWN) at = SystemClock.uptimeMillis();
        MotionEvent event = MotionEvent.obtain(at, at + time, action, x, y + view.contentTopPx(), 0);
        view.dispatchTouchEvent(event);
        event.recycle();
    }

    /** A Dock of fewer pages that is only drawn, for a picture, leaves the user's on the page it is on. */
    @Test public void aDockThatIsOnlyDrawnTurnsNoPage() {
        show(Arrays.asList(turning(2), stays()));
        swipe(300, cellOf("tab").centerY(), -250, 100);
        assertNotNull("on page 2", cellOf("f1"));
        com.termux.app.window.AtOnce.run(() -> {
            show(Arrays.asList(turning(1), stays()));
            assertNull(cellOf("f1"));
            show(Arrays.asList(turning(2), stays()));
        });
        lay();
        assertNotNull("still on page 2", cellOf("f1"));
    }

    /** A swipe of {@code dx} from ({@code x}, {@code y}) over {@code ms}; then the rows settle. */
    private void swipe(float x, float y, float dx, long ms) {
        event(MotionEvent.ACTION_DOWN, x, y, 0);
        event(MotionEvent.ACTION_MOVE, x + dx / 3f, y, ms / 3);
        event(MotionEvent.ACTION_MOVE, x + dx, y, ms / 2);
        event(MotionEvent.ACTION_UP, x + dx, y, ms);
        ShadowLooper.idleMainLooper(1000L, TimeUnit.MILLISECONDS);
    }

    private void tapAt(@NonNull RectF cell) {
        event(MotionEvent.ACTION_DOWN, cell.centerX(), cell.centerY(), 0);
        event(MotionEvent.ACTION_UP, cell.centerX(), cell.centerY(), 30);
        ShadowLooper.idleMainLooper();
    }

    @Test
    public void aSwipeOnATwoPageRowShowsPageTwoAndTheRowThatStaysDoesNotMove() {
        show(Arrays.asList(stays(), turning(2)));
        assertEquals(DockPlacement.Case.CHANGED, view.placement());
        assertEquals(2, view.dockPages());
        RectF esc = cellOf("esc");
        RectF tab = cellOf("tab");
        assertNotNull(tab);
        // Mid-swipe: the turning row's pages move together and nothing of it is pressable.
        event(MotionEvent.ACTION_DOWN, tab.centerX(), tab.centerY(), 0);
        event(MotionEvent.ACTION_MOVE, tab.centerX() - 60f, tab.centerY(), 40);
        assertTrue(view.dockTurning());
        assertNull(cellOf("tab"));
        assertEquals(esc, cellOf("esc"));
        assertEquals(2, view.turnItems().size());
        event(MotionEvent.ACTION_MOVE, tab.centerX() - 200f, tab.centerY(), 80);
        event(MotionEvent.ACTION_UP, tab.centerX() - 200f, tab.centerY(), 120);
        ShadowLooper.idleMainLooper(1000L, TimeUnit.MILLISECONDS);
        assertFalse(view.dockTurning());
        assertEquals(1, view.dockPage());
        assertEquals(1, bar.dockPage(DockLayoutKind.HOME));
        assertNull(cellOf("tab"));
        RectF f1 = cellOf("f1");
        assertEquals(tab, f1);
        assertEquals(esc, cellOf("esc"));
        // A row is as tall on every page: the bar's thickness did not move.
        assertEquals(8 + 44 + 44, bar.layoutDp(false), 0f);
        tapAt(f1);
        assertEquals(Collections.singletonList("key F1"), sent);
    }

    @Test
    public void aHeldArrowRepeatsAndTurnsNoPageHoweverTheFingerDrifts() {
        DockRow row = DockRow.of(DockRow.Show.ALWAYS, false, Collections.singletonList(key("left", 0)));
        show(Arrays.asList(stays(), row.withPage(1, Collections.singletonList(key("f1", 0)))));
        RectF left = cellOf("left");
        event(MotionEvent.ACTION_DOWN, left.centerX(), left.centerY(), 0);
        long held = android.view.ViewConfiguration.getLongPressTimeout();
        ShadowLooper.idleMainLooper(held, TimeUnit.MILLISECONDS);
        event(MotionEvent.ACTION_MOVE, left.centerX() - 60f, left.centerY(), held);
        assertFalse(view.dockTurning());
        ShadowLooper.idleMainLooper(80L * 2, TimeUnit.MILLISECONDS);
        event(MotionEvent.ACTION_UP, left.centerX() - 60f, left.centerY(), held + 160);
        assertEquals(0, view.dockPage());
        assertEquals(Arrays.asList("key LEFT", "key LEFT", "key LEFT"), sent);
    }

    @Test
    public void aShortSlowDragSettlesBack() {
        show(Arrays.asList(stays(), turning(2)));
        RectF tab = cellOf("tab");
        swipe(tab.centerX(), tab.centerY(), -20f, 800L);
        assertEquals(0, view.dockPage());
        assertEquals(tab, cellOf("tab"));
        assertTrue(sent.isEmpty());
    }

    @Test
    public void aOnePageLayoutTakesNoSwipeAndOffersNoPageActions() {
        show(Arrays.asList(stays(), turning(1)));
        assertEquals(1, view.dockPages());
        RectF tab = cellOf("tab");
        event(MotionEvent.ACTION_DOWN, tab.centerX(), tab.centerY(), 0);
        event(MotionEvent.ACTION_MOVE, tab.centerX() - 200f, tab.centerY(), 40);
        assertFalse(view.dockTurning());
        event(MotionEvent.ACTION_UP, tab.centerX() - 200f, tab.centerY(), 80);
        assertEquals(0, view.dockPage());
        assertEquals(-1, actionId(R.string.dock_next_page));
        assertEquals(-1, actionId(R.string.dock_previous_page));
    }

    @Test
    public void aSwipeStartingOnTheDeckTurnsTheDeckNotTheRows() {
        for (int i = 0; i < 24; i++) pins.add(new ControlBarView.PinnedApp(new ColorDrawable(0xFF336699), "App " + i, "app" + i));
        view.setPinnedApps(pins);
        DockRow deck = DockRow.of(DockRow.Show.ALWAYS, true, Collections.singletonList(
            DockItem.block(DockBlock.PINNED_APPS, 0, 10 * C)));
        show(Arrays.asList(turning(2), deck));
        assertTrue(view.appPageCount() > 1);
        RectF pin = view.zoneBounds(ControlBarRows.Zone.TOOLS);
        swipe(pin.centerX(), pin.centerY(), -250f, 120L);
        assertEquals(1, view.appPage());
        assertEquals(0, view.dockPage());
    }

    @Test
    public void thePageGoesBackToOneWhenItsPageIsRemoved() {
        show(Arrays.asList(stays(), turning(2)));
        RectF tab = cellOf("tab");
        swipe(tab.centerX(), tab.centerY(), -250f, 120L);
        assertEquals(1, view.dockPage());
        show(Arrays.asList(stays(), turning(1)));
        assertEquals(0, view.dockPage());
        assertEquals(0, bar.dockPage(DockLayoutKind.HOME));
        assertNotNull(cellOf("tab"));
    }

    @Test
    public void aScreenReaderTurnsThePageWithNextAndPrevious() {
        show(Arrays.asList(stays(), turning(2)));
        assertEquals(-1, actionId(R.string.dock_previous_page));
        int next = actionId(R.string.dock_next_page);
        assertTrue(next != -1);
        assertTrue(view.performAccessibilityAction(next, null));
        assertEquals(1, view.dockPage());
        assertNotNull(cellOf("f1"));
        assertEquals(-1, actionId(R.string.dock_next_page));
        int previous = actionId(R.string.dock_previous_page);
        assertTrue(previous != -1);
        assertTrue(view.performAccessibilityAction(previous, null));
        assertEquals(0, view.dockPage());
        // The Dock editor's setter and counts, for the layout in front.
        bar.setDockPage(DockLayoutKind.HOME, 1);
        assertEquals(1, view.dockPage());
        assertEquals(2, bar.dockPageCount(DockLayoutKind.HOME));
        assertEquals(1, bar.dockRowPageCount(DockLayoutKind.HOME, 0));
        assertEquals(2, bar.dockRowPageCount(DockLayoutKind.HOME, 1));
    }

    @Test
    public void hiddenRowsDoNotAddPages() {
        DockRow down = DockRow.of(DockRow.Show.KEYBOARD_DOWN, false, Collections.singletonList(key("tab", 0)))
            .withPage(1, Collections.singletonList(key("f1", 0))).withPage(2, Collections.singletonList(key("f2", 0)));
        DockRow typing = DockRow.of(DockRow.Show.TYPING, false, Collections.singletonList(key("home", 0)));
        show(Arrays.asList(down, typing));
        assertEquals(3, view.dockPages());
        swipe(cellOf("tab").centerX(), cellOf("tab").centerY(), -250f, 120L);
        assertEquals(1, view.dockPage());
        bar.setTyping(true);
        lay();
        assertEquals(1, view.dockPages());
        assertEquals(0, view.dockPage());
        assertEquals(-1, actionId(R.string.dock_next_page));
        assertEquals(-1, actionId(R.string.dock_previous_page));
        RectF home = cellOf("home");
        assertNotNull(home);
        event(MotionEvent.ACTION_DOWN, home.centerX(), home.centerY(), 0);
        event(MotionEvent.ACTION_MOVE, home.centerX() - 200f, home.centerY(), 40);
        assertFalse(view.dockTurning());
        event(MotionEvent.ACTION_UP, home.centerX() - 200f, home.centerY(), 80);
        assertEquals(0, view.dockPage());
        bar.setTyping(false);
        lay();
        assertEquals(3, view.dockPages());
        assertTrue(actionId(R.string.dock_next_page) != -1);
    }

    @Test
    public void aSettleInFlightDoesNotRunAfterTheViewDetaches() {
        show(Arrays.asList(stays(), turning(2)));
        RectF tab = cellOf("tab");
        event(MotionEvent.ACTION_DOWN, tab.centerX(), tab.centerY(), 0);
        event(MotionEvent.ACTION_MOVE, tab.centerX() - 100f, tab.centerY(), 40);
        event(MotionEvent.ACTION_MOVE, tab.centerX() - 250f, tab.centerY(), 80);
        event(MotionEvent.ACTION_UP, tab.centerX() - 250f, tab.centerY(), 120);
        view.onDetachedFromWindow();
        ShadowLooper.idleMainLooper(1000L, TimeUnit.MILLISECONDS);
        // The listener never heard the turn: the bar's kept page is still the first.
        assertEquals(0, bar.dockPage(DockLayoutKind.HOME));
        assertEquals(0, view.dockPage());
        assertFalse(view.dockTurning());
    }

    @Test
    public void aPressThatCatchesASettlingTurnHitsTheToolOnThePageThatArrived() {
        DockRow tools = DockRow.of(DockRow.Show.ALWAYS, false, Collections.singletonList(key("tab", 0)))
            .withPage(1, Collections.singletonList(DockItem.button(
                DockButton.of(DockAct.action(ControlBarToolOrder.id(ControlBarTool.SEARCH))), 0, C)));
        show(Arrays.asList(stays(), tools));
        RectF tab = cellOf("tab");
        event(MotionEvent.ACTION_DOWN, tab.centerX(), tab.centerY(), 0);
        event(MotionEvent.ACTION_MOVE, tab.centerX() - 100f, tab.centerY(), 40);
        event(MotionEvent.ACTION_MOVE, tab.centerX() - 250f, tab.centerY(), 80);
        event(MotionEvent.ACTION_UP, tab.centerX() - 250f, tab.centerY(), 120);
        // The settle has not run: the press lands in it, where the Search tool will stand.
        assertTrue(view.dockTurning());
        long t = SystemClock.uptimeMillis();
        float y = tab.centerY() + view.contentTopPx();
        view.dispatchTouchEvent(MotionEvent.obtain(t, t, MotionEvent.ACTION_DOWN, tab.centerX(), y, 0));
        view.dispatchTouchEvent(MotionEvent.obtain(t, t + 30, MotionEvent.ACTION_UP, tab.centerX(), y, 0));
        ShadowLooper.idleMainLooper(1000L, TimeUnit.MILLISECONDS);
        assertEquals(1, view.dockPage());
        assertEquals(1, searches);
    }

    @Test
    public void anArmedCtrlSurvivesAPageTurn() {
        show(Arrays.asList(stays(), turning(2)));
        tapAt(cellOf("ctrl"));
        assertEquals(ExtraKeyModifiers.State.ARMED, modifiers.state(SpecialButton.CTRL));
        RectF tab = cellOf("tab");
        swipe(tab.centerX(), tab.centerY(), -250f, 120L);
        assertEquals(1, view.dockPage());
        assertEquals(ExtraKeyModifiers.State.ARMED, modifiers.state(SpecialButton.CTRL));
    }

    /** The id of the view's accessibility action labelled {@code label}; -1 for none. */
    private int actionId(int label) {
        AccessibilityNodeInfo info = view.createAccessibilityNodeInfo();
        String text = activity.getString(label);
        for (AccessibilityNodeInfo.AccessibilityAction action : info.getActionList()) {
            if (action.getLabel() != null && text.contentEquals(action.getLabel())) return action.getId();
        }
        return -1;
    }

    private final class FakeDesktop implements ControlBar.Desktop {
        @Override public void setFrontListener(@Nullable TilingDesktop.FrontListener listener) { }
        @NonNull @Override public Place front() { return Place.home(0); }
        @NonNull @Override public List<TilingPane> frontPanes() { return Collections.emptyList(); }
        @Nullable @Override public TilingPane frontMainPane() { return null; }
        @Override public long frontFocusedPaneId() { return -1; }
        @Override public boolean focusPane(long paneId) { return true; }
        @Override public void split() { }
        @Override public void newTerminal() { }
        @Override public boolean toggleFrontKeyboard() { return false; }
        @Override public boolean toggleFrontMouseMode() { return false; }
        @Override public boolean frontFullScreen() { return false; }
        @Override public boolean setFrontFullScreen(boolean value) { return false; }
    }

    private final class FakeHost implements ControlBar.Host {
        @Override public int homePageCount() { return 1; }
        @Override public int homePageInFront() { return 0; }
        @Override public void showHomePage(int page) { }
        @NonNull @Override public List<ControlBarView.PinnedApp> pinnedApps() { return pins; }
        @Override public void openPinnedApp(int index) { }
        @Override public void holdPinnedApp(int index, @NonNull View anchor) { }
        @Override public void openSearch() { searches++; }
        @Override public void openDrawer() { }
        @Override public void openOverview() { }
        @Override public boolean drawerToolShown() { return false; }
        @Nullable @Override public Drawable glass(float radiusPx, @NonNull View anchor) { return null; }
        @Override public float cornerRadiusPx() { return 0f; }
        @Override public int ink() { return 0xFFFFFFFF; }
        @Override public int accent() { return 0xFF00FF00; }
    }
}
