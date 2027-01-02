package com.termux.app.controlbar;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;
import static org.robolectric.Shadows.shadowOf;

import android.app.Activity;
import android.app.Application;
import android.graphics.RectF;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.os.Build;
import android.os.Looper;
import android.os.SystemClock;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.controlbar.dock.DockLayouts;
import com.termux.app.controlbar.dock.model.DockBlock;
import com.termux.app.controlbar.dock.model.DockItem;
import com.termux.app.controlbar.dock.model.DockLayout;
import com.termux.app.controlbar.dock.model.DockLayoutKind;
import com.termux.app.controlbar.dock.model.DockRow;
import com.termux.app.controlbar.dock.model.FrequentShow;
import com.termux.app.launcher.data.LauncherConfigRepository;
import com.termux.app.launcher.items.LegacyItemBackend;
import com.termux.app.launcher.model.AppRef;
import com.termux.app.launcher.model.LauncherAppEntry;
import com.termux.app.launcher.model.PinnedAppItem;
import com.termux.app.launcher.model.PinnedItem;
import com.termux.app.tiling.desktop.TilingDesktop;
import com.termux.app.tiling.Place;
import com.termux.app.tiling.TilingPane;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.util.ReflectionHelpers;

import java.time.Duration;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;

/** The Dock's Frequent apps item, in a row over the pinned apps: its places, its taps and its carry onto them. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.P, application = Application.class, qualifiers = "w400dp-h800dp-mdpi")
public class ControlBarFrequentAppsTest {

    private static final int WIDTH = 360;
    /** As tall as its two rows, so the content starts at the view's top. */
    private static final int HEIGHT = 144;
    private final List<String> heard = new ArrayList<>();
    private final Set<String> asked = new TreeSet<>();
    private List<LauncherAppEntry> ranked = apps("a", "b", "c", "d", "e", "f", "g", "h", "i", "j");
    private Activity activity;
    private ControlBar bar;
    private ControlBarView view;
    private LauncherConfigRepository pins;
    private long t;

    @Before public void setUp() {
        activity = Robolectric.buildActivity(Activity.class).setup().get();
        pins = LauncherConfigRepository.getInstance(activity);
        // The process's one backend holds the store of whichever test asked for it first.
        ReflectionHelpers.setStaticField(LegacyItemBackend.class, "sDock", null);
        pins.savePinnedItems(Arrays.<PinnedItem>asList(new PinnedAppItem(ref("p")), new PinnedAppItem(ref("q"))));
        bar = new ControlBar(activity, new FakeHost(), new FakeDesktop());
        bar.setFrequentHost(new FakeFrequentHost());
        view = (ControlBarView) bar.view();
        view.setRows(ControlBarRows.of(ControlBarFront.home(1, 0)));
        bar.refreshPinnedApps();
        activity.setContentView(view, new ViewGroup.LayoutParams(WIDTH, HEIGHT));
        bar.setDockLayouts(DockLayouts.linked(frequentOver(DockBlock.PINNED_APPS), frequentOver(DockBlock.PLACE)));
        lay();
        t = SystemClock.uptimeMillis();
    }

    private static DockLayout frequentOver(DockBlock below) {
        return DockLayout.of(Arrays.asList(row(DockBlock.FREQUENT_APPS), row(below)));
    }

    private static DockRow row(DockBlock block) {
        return DockRow.of(DockRow.Show.ALWAYS, false,
            Collections.singletonList(DockItem.block(block, 0, DockLayout.UNITS)));
    }

    private void lay() {
        view.measure(View.MeasureSpec.makeMeasureSpec(WIDTH, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(HEIGHT, View.MeasureSpec.EXACTLY));
        view.layout(0, 0, WIDTH, HEIGHT);
    }

    private static AppRef ref(String name) {
        return new AppRef(name, "Main");
    }

    private static List<LauncherAppEntry> apps(String... names) {
        List<LauncherAppEntry> apps = new ArrayList<>();
        for (String name : names) apps.add(new LauncherAppEntry(ref(name), name, null));
        return apps;
    }

    private List<String> shown() {
        List<String> labels = new ArrayList<>();
        for (ControlBarView.PinnedApp app : view.mFrequent.shown()) labels.add(app.label.toString());
        return labels;
    }

    /**
     * The pins as saved. The process's one repository keeps what it read, and an earlier test's art
     * thread asking for it under its own context leaves {@link #pins} holding an old copy.
     */
    private List<PinnedItem> storedPins() {
        return new LauncherConfigRepository(com.termux.shared.termux.settings.preferences
            .TermuxAppSharedPreferences.build(activity, false)).loadPinnedItems();
    }

    private void touch(int action, float x, float y, long at) {
        view.onTouchEvent(MotionEvent.obtain(t, t + at, action, x, y, 0));
    }

    private RectF icon(int index) {
        return view.mFrequent.cells.get(index);
    }

    /** The palette makes room by what the Dock in front offers: the pins stand on Home's here, not on a terminal's. */
    @Test public void theAppsInFrontAreTheOnesThisDockOffers() {
        Set<String> onShow = new TreeSet<>();
        for (ControlBarView.PinnedApp app : view.mFrequent.shown()) onShow.add(((LauncherAppEntry) app.entry).appRef.stableId());
        assertFalse(onShow.isEmpty());
        Set<String> home = new TreeSet<>(onShow);
        home.add(ref("p").stableId());
        home.add(ref("q").stableId());
        assertEquals(home, new TreeSet<>(bar.appsInFront()));

        ReflectionHelpers.setField(bar, "mDockKind", DockLayoutKind.TERMINAL);
        assertFalse(bar.appsInFront().contains(ref("p").stableId()));
    }

    /** Drawing the item for Edit Dock's list leaves the standing item's icons as they are. */
    @Test public void itsPictureForTheListRendersNoStandingIconAnew() {
        DockLayout tall = DockLayout.of(Collections.singletonList(DockRow.of(DockRow.Show.ALWAYS, false,
            Collections.singletonList(DockItem.block(DockBlock.FREQUENT_APPS, 0, DockLayout.UNITS).withHeight(2))).withLines(2)));
        bar.setAppIconLook(200, AppDeckLayout.GAP_AUTO);
        bar.setDockLayouts(DockLayouts.linked(tall, tall));
        com.termux.app.controlbar.dock.editor.DockEditorStage stage = bar.editorStage();
        stage.setBoard(true);
        stage.show(DockLayoutKind.HOME, false, 0);
        lay();
        Object feed = ReflectionHelpers.getField(view.mFrequent, "mFeed");
        float density = ReflectionHelpers.<Float>getField(feed, "mDensity");
        assertTrue("bigger icons: " + density, density > activity.getResources().getDisplayMetrics().density);
        int size = ReflectionHelpers.<Integer>getField(feed, "mSize");
        assertNotNull(stage.picture(DockBlock.FREQUENT_APPS, DockBlock.FREQUENT_APPS.addWidth()));
        assertEquals("nothing rendered again", size, (int) ReflectionHelpers.<Integer>getField(feed, "mSize"));
    }

    @Test public void oneRowOfAsManyAsFitWithNoPagesAndATapOpensTheOneTapped() {
        int fits = shown().size();
        assertTrue("fits " + fits, fits > 3 && fits < ranked.size());
        assertEquals(fits, view.mFrequent.cells.size());
        assertEquals("a", shown().get(0));
        touch(MotionEvent.ACTION_DOWN, icon(2).centerX(), icon(2).centerY(), 0);
        touch(MotionEvent.ACTION_UP, icon(2).centerX(), icon(2).centerY(), 50L);
        assertEquals(Collections.singletonList("open c"), heard);
    }

    @Test public void aNewRankingLeavesTheIconsWhereTheyAreAndANewcomerTakesTheEmptyPlace() {
        List<String> before = shown();
        String last = before.get(before.size() - 1);
        List<LauncherAppEntry> turned = apps(before.toArray(new String[0]));
        Collections.reverse(turned);
        ranked = turned;
        bar.refreshFrequentApps();
        assertEquals("the same apps, used in another order", before, shown());
        ranked = Collections.emptyList();
        bar.refreshFrequentApps();
        assertTrue("the catalogue is read again", shown().isEmpty());
        ranked = turned;
        bar.refreshFrequentApps();
        assertEquals("back where they stood", before, shown());
        turned = new ArrayList<>(turned);
        turned.removeIf(app -> app.label.equals("b"));
        turned.add(0, apps("new").get(0));
        ranked = turned;
        bar.refreshFrequentApps();
        before.set(1, "new");
        assertEquals(before, shown());
        assertEquals(last, shown().get(before.size() - 1));
    }

    @Test public void onlyADockWithThePinnedAppsLeavesThemOut() {
        assertEquals("[all beside pins, linux]", asked.toString());
    }

    /** What the whole item is for: an app opened often is dragged down among the pins, and stays there. */
    @Test public void aHeldIconCarriedOntoThePinsIsPinnedWhereItWasLetGo() {
        AppDeckLayout.Geometry deck = view.deckGeometry();
        float x = icon(0).centerX(), y = icon(0).centerY();
        touch(MotionEvent.ACTION_DOWN, x, y, 0);
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(ViewConfiguration.getLongPressTimeout() + 50L));
        assertEquals(Collections.singletonList("menu a"), heard);
        // In a full run the wait above now and then lays the window out at no size, and a lift needs one.
        View window = view.getRootView();
        if (window.getWidth() == 0) window.layout(0, 0, WIDTH, HEIGHT);
        lay();
        // To the right of the last pin: after it.
        float toX = deck.slotLeft(1) + deck.targetPx * 0.98f, toY = deck.iconCentreY;
        for (int i = 1; i <= 8; i++) touch(MotionEvent.ACTION_MOVE, x + (toX - x) * i / 8f, y + (toY - y) * i / 8f, 600L + 16L * i);
        touch(MotionEvent.ACTION_UP, toX, toY, 800L);
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(1000L));
        List<String> pinned = new ArrayList<>();
        for (PinnedItem item : storedPins()) pinned.add(((PinnedAppItem) item).appRef.packageName);
        // A refused lift leaves the pins alone too: it needs the bar in a window that has a size.
        assertEquals("attached " + view.isAttachedToWindow() + ", " + window + " " + window.getWidth() + "x"
            + window.getHeight(), Arrays.asList("p", "q", "a"), pinned);
        assertEquals("not opened as well", Collections.singletonList("menu a"), heard);
    }

    private void asPage() {
        DockLayout paged = DockLayout.of(Collections.singletonList(DockRow.of(DockRow.Show.ALWAYS, false,
            Collections.singletonList(DockItem.block(DockBlock.PINNED_APPS, 0, DockLayout.UNITS).withFrequentPage(true)))));
        bar.setDockLayouts(DockLayouts.linked(paged, paged));
        lay();
        // The Dock settles at one row less.
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(1000L));
        lay();
        t = SystemClock.uptimeMillis();
    }

    /** As a page of the pinned apps they are reached by the same swipe, and only there can they be touched. */
    @Test public void asThePinsLastPageTheyAnswerOnlyInFront() {
        asPage();
        assertEquals("the pins' page and theirs", 2, view.appPageCount());
        assertEquals(0, view.appPage());
        assertTrue(view.mFrequent.cells.isEmpty());
        view.setAppPage(1, false);
        assertTrue(shown().size() > 3);
        assertEquals(shown().size(), view.mFrequent.cells.size());
        touch(MotionEvent.ACTION_DOWN, icon(2).centerX(), icon(2).centerY(), 0);
        touch(MotionEvent.ACTION_UP, icon(2).centerX(), icon(2).centerY(), 50L);
        assertEquals(Collections.singletonList("open c"), heard);
    }

    /** With no app opened yet there is no empty page to swipe to; it comes with the first one, and stays in front. */
    @Test public void thePageComesWithTheFirstAppAndStaysInFrontAsThePinsPagesChange() {
        List<LauncherAppEntry> all = ranked;
        ranked = Collections.emptyList();
        bar.refreshFrequentApps();
        asPage();
        assertEquals(1, view.appPageCount());
        ranked = all;
        bar.refreshFrequentApps();
        assertEquals(2, view.appPageCount());
        view.setAppPage(1, false);
        List<PinnedItem> many = new ArrayList<>();
        for (int i = 0; i < 12; i++) many.add(new PinnedAppItem(ref("pin" + i)));
        new LauncherConfigRepository(com.termux.shared.termux.settings.preferences
            .TermuxAppSharedPreferences.build(activity, false)).savePinnedItems(many);
        bar.refreshPinnedApps();
        lay();
        assertTrue("" + view.appPageCount(), view.appPageCount() > 2);
        assertEquals("still theirs", view.appPageCount() - 1, view.appPage());
        assertTrue(!view.mFrequent.cells.isEmpty());
    }

    /** An app carried off their page finds the pins under it, to be dropped among them. */
    @Test public void anIconCarriedOverTheDeckTurnsToThePinsAndBackWhenItLeaves() {
        asPage();
        view.setAppPage(1, false);
        view.beginFrequentLift(0);
        AppDeckLayout.Geometry deck = view.deckGeometry();
        int[] at = new int[2];
        view.getLocationOnScreen(at);
        float top = at[1] + view.contentTopPx();
        assertTrue(view.hoverLiftedApp(at[0] + deck.deckRight / 2f, top + deck.iconCentreY));
        assertEquals("the pins", 0, view.appPage());
        assertTrue(!view.hoverLiftedApp(at[0] + deck.deckRight / 2f, top + deck.deckTop - 400f));
        assertEquals("back", 1, view.appPage());
        view.endDeckCarry();
    }

    /** Held for its menu and drifting a little, an icon is let go where it stood: nothing is pinned, no page turns. */
    @Test public void anIconStillOverItsOwnPlaceIsNotOverTheDeck() {
        asPage();
        view.setAppPage(1, false);
        RectF own = new RectF(icon(1));
        view.beginFrequentLift(1);
        int[] at = new int[2];
        view.getLocationOnScreen(at);
        float top = at[1] + view.contentTopPx();
        assertTrue(!view.hoverLiftedApp(at[0] + own.centerX() + own.width() / 3f, top + own.centerY()));
        assertEquals("theirs stays in front", 1, view.appPage());
        assertTrue("past it the pins take it", view.hoverLiftedApp(at[0] + own.right + own.width() / 2f, top + own.centerY()));
        assertEquals(0, view.appPage());
        view.endDeckCarry();
    }

    private static ControlBarView.PinnedApp tileOf(LauncherAppEntry entry) {
        return new ControlBarView.PinnedApp(new ColorDrawable(0xFF336699), entry.label, entry.appRef.packageName, entry);
    }

    private final class FakeFrequentHost implements ControlBar.FrequentHost {
        @NonNull @Override public List<LauncherAppEntry> apps(@NonNull FrequentShow show, boolean besidePins) {
            asked.add(show.id() + (besidePins ? " beside pins" : ""));
            return ranked;
        }
        @NonNull @Override public ControlBarView.PinnedApp tile(@NonNull LauncherAppEntry entry) { return tileOf(entry); }
        @Override public void open(@NonNull LauncherAppEntry entry) { heard.add("open " + entry.label); }
        @Override public void hold(@NonNull LauncherAppEntry entry, @NonNull View anchor) {
            heard.add("menu " + entry.label);
        }
    }

    private final class FakeHost implements ControlBar.Host {
        @Override public int homePageCount() { return 1; }
        @Override public int homePageInFront() { return 0; }
        @Override public void showHomePage(int page) { }
        @NonNull @Override public List<ControlBarView.PinnedApp> pinnedApps() {
            List<ControlBarView.PinnedApp> out = new ArrayList<>();
            for (PinnedItem item : storedPins()) {
                AppRef app = ((PinnedAppItem) item).appRef;
                out.add(tileOf(new LauncherAppEntry(app, app.packageName, null)));
            }
            return out;
        }
        @Override public void openPinnedApp(int index) { heard.add("pin " + index); }
        @Override public void holdPinnedApp(int index, @NonNull View anchor) { }
        @Override public void openSearch() { }
        @Override public void openDrawer() { }
        @Override public void openOverview() { }
        @Override public boolean drawerToolShown() { return false; }
        @Nullable @Override public Drawable glass(float radiusPx, @NonNull View anchor) { return null; }
        @Override public float cornerRadiusPx() { return 0f; }
        @Override public int ink() { return 0xFFFFFFFF; }
        @Override public int accent() { return 0xFF00FF00; }
    }

    private static final class FakeDesktop implements ControlBar.Desktop {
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
}
