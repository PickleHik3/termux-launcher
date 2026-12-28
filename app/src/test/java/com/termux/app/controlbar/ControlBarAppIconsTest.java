package com.termux.app.controlbar;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNotSame;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.app.Application;
import android.content.ComponentCallbacks2;
import android.graphics.Bitmap;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.Drawable;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.controlbar.dock.DockAct;
import com.termux.app.controlbar.dock.DockButton;
import com.termux.app.controlbar.dock.DockItem;
import com.termux.app.controlbar.dock.DockLayout;
import com.termux.app.controlbar.dock.DockLayoutDefaults;
import com.termux.app.controlbar.dock.DockTestHomes;
import com.termux.app.controlbar.dock.DockLayouts;
import com.termux.app.controlbar.dock.DockRow;
import com.termux.app.tiling.Place;
import com.termux.app.tiling.TilingPane;
import com.termux.app.tiling.desktop.TilingDesktop;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowLooper;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * App buttons' icons (ADR 0051; review P2s): read once the apps' catalogue has loaded, read again
 * when the artwork changes, held only for the App buttons placed now and given back on a trim.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.P, application = Application.class, qualifiers = "w400dp-h800dp-mdpi")
public class ControlBarAppIconsTest {

    /** One cell of the shipped ten-cell grid, in units. */
    private static final int C = com.termux.app.controlbar.dock.DockLayout.UNITS / 10;

    private static final String MAIL = "org.example.mail";

    private Activity activity;
    private ControlBar bar;
    private boolean loaded;
    @Nullable private Bitmap artwork;
    private final List<Runnable> waiting = new ArrayList<>();
    private int asked;
    /** The store holds an icon for every package, not only Mail's. */
    private boolean everyApp;

    @Before public void setUp() {
        activity = Robolectric.buildActivity(Activity.class).setup().get();
        bar = new ControlBar(activity, new FakeHost(), new FakeDesktop());
        artwork = Bitmap.createBitmap(8, 8, Bitmap.Config.ARGB_8888);
        // Loads run in turn and land through the main looper, as on the device but in order.
        ((ControlBarView) bar.view()).buttonArt().setExecutors(Runnable::run,
            work -> new Handler(Looper.getMainLooper()).post(work));
        // The store holds what it can give: a held icon is taken at once.
        bar.setAppIcons(new ControlBar.AppIcons() {
            @Nullable @Override public Drawable icon(@NonNull String packageName, @Nullable String activity) {
                return ControlBarAppIconsTest.this.icon(packageName);
            }

            @Nullable @Override public Drawable held(@NonNull String packageName, @Nullable String activity) {
                return ControlBarAppIconsTest.this.icon(packageName);
            }
        }, this::whenLoaded);
    }

    private void whenLoaded(@NonNull Runnable work) {
        asked++;
        if (loaded) work.run();
        else waiting.add(work);
    }

    /** The icon store: nothing until the catalogue has loaded (a cold start with no pins). */
    @Nullable
    private Drawable icon(@NonNull String packageName) {
        if (!loaded || (!everyApp && !MAIL.equals(packageName)) || artwork == null) return null;
        return new BitmapDrawable(activity.getResources(), artwork);
    }

    /** Home's shipped rows and a row holding one App button, shown in {@code show}. */
    private void showAppRow(@NonNull DockRow.Show show) {
        List<DockRow> rows = new ArrayList<>(DockTestHomes.home(true, false, false).rows());
        rows.add(DockRow.of(show, true, Collections.singletonList(
            DockItem.button(DockButton.of(DockAct.app(MAIL)), 0, C))));
        bar.onFrontChanged();
        bar.setDockLayouts(DockLayouts.linked(DockLayout.of(rows), DockLayoutDefaults.terminal()));
        lay();
    }

    private void lay() {
        View view = bar.view();
        int height = ((ControlBarView) view).morphBoundsPx();
        assertTrue("the bar has a room: " + height, height > 0);
        view.measure(View.MeasureSpec.makeMeasureSpec(388, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY));
        view.layout(0, 0, 388, height);
        ShadowLooper.idleMainLooper();
    }

    @Nullable
    private Drawable held() {
        return ((ControlBarView) bar.view()).buttonArt().icon(MAIL);
    }

    @Test
    public void appButtonRefreshesAfterCatalogueLoad() {
        showAppRow(DockRow.Show.ALWAYS);
        assertEquals(1, ((ControlBarView) bar.view()).mButtonItems.size());
        // Cold start, no pins: the catalogue is not loaded, so the button asks for it, once.
        assertNull(held());
        assertEquals(1, asked);
        lay();
        assertEquals("asked once per set", 1, asked);

        // The scan lands: the icon is read with no layout change in between.
        loaded = true;
        for (Runnable work : new ArrayList<>(waiting)) work.run();
        Drawable first = held();
        assertNotNull(first);

        // The artwork is invalidated (an icon pack): the new artwork replaces it.
        artwork = Bitmap.createBitmap(8, 8, Bitmap.Config.ARGB_8888);
        bar.refreshButtonIcons();
        assertNotNull(held());
        assertNotSame(first, held());
    }

    @Test
    public void trimReleasesButtonArtwork() {
        loaded = true;
        showAppRow(DockRow.Show.ALWAYS);
        assertNotNull(held());

        // Pressure while the Dock is on screen keeps what it draws; the UI hidden gives it back.
        bar.onTrimMemory(ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW);
        assertNotNull(held());
        bar.onTrimMemory(ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN);
        assertTrue(((ControlBarView) bar.view()).buttonArt().icons().isEmpty());
        // Back on screen, the icon is read again from the store.
        bar.view().dispatchWindowVisibilityChanged(View.VISIBLE);
        assertNotNull(held());

        // A row not shown in the keyboard state keeps no icon: only placed buttons hold one.
        showAppRow(DockRow.Show.KEYBOARD_DOWN);
        assertNotNull(held());
        bar.setTyping(true);
        lay();
        assertTrue(((ControlBarView) bar.view()).buttonArt().icons().isEmpty());
        bar.setTyping(false);
        lay();
        assertNotNull(held());
    }

    /**
     * The system's word that the launcher was hidden can come once it is back in front: nothing
     * would read the icons again then, so the buttons would stand bare until it was left.
     */
    @Test
    public void aTrimHeardOnceTheWindowIsBackKeepsTheIcons() {
        loaded = true;
        showAppRow(DockRow.Show.ALWAYS);
        bar.view().dispatchWindowVisibilityChanged(View.VISIBLE);
        bar.onTrimMemory(ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN);
        assertNotNull(held());

        // Out of sight, the same word gives them back.
        bar.view().dispatchWindowVisibilityChanged(View.GONE);
        bar.onTrimMemory(ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN);
        assertTrue(((ControlBarView) bar.view()).buttonArt().icons().isEmpty());
    }

    @Test
    public void uncachedArtworkLoadsOffMainThread() throws Exception {
        loaded = true;
        final List<Runnable> work = new ArrayList<>();
        final Thread[] loadedOn = new Thread[1];
        ((ControlBarView) bar.view()).buttonArt().setExecutors(work::add,
            job -> new Handler(Looper.getMainLooper()).post(job));
        // Nothing held: every icon is a miss the store must load.
        bar.setAppIcons(new ControlBar.AppIcons() {
            @Nullable @Override public Drawable icon(@NonNull String packageName, @Nullable String activity) {
                loadedOn[0] = Thread.currentThread();
                return ControlBarAppIconsTest.this.icon(packageName);
            }
        }, this::whenLoaded);
        showAppRow(DockRow.Show.ALWAYS);
        assertNull("the main thread did not load it", loadedOn[0]);
        assertNull("drawn without its icon until it lands", held());
        assertEquals(1, work.size());

        Thread worker = new Thread(work.get(0));
        worker.start();
        worker.join();
        assertNotNull(loadedOn[0]);
        assertTrue("loaded on the worker", loadedOn[0] != Looper.getMainLooper().getThread());
        assertNull("published only on the main thread", held());
        ShadowLooper.idleMainLooper();
        assertNotNull(held());
    }

    @Test
    public void lateCatalogueCompletionDoesNotUndoTrim() {
        showAppRow(DockRow.Show.ALWAYS);
        assertEquals(1, waiting.size());
        bar.onTrimMemory(ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN);

        // The catalogue lands and the artwork changes while the launcher is hidden: nothing returns.
        loaded = true;
        for (Runnable job : new ArrayList<>(waiting)) job.run();
        ShadowLooper.idleMainLooper();
        assertTrue(((ControlBarView) bar.view()).buttonArt().icons().isEmpty());
        bar.refreshButtonIcons();
        lay();
        assertTrue(((ControlBarView) bar.view()).buttonArt().icons().isEmpty());

        // Back on screen, it is read again.
        bar.view().dispatchWindowVisibilityChanged(View.VISIBLE);
        ShadowLooper.idleMainLooper();
        assertNotNull(held());
    }

    @Test
    public void twoActivitiesOfOnePackageShowAndSayTheirOwnEntry() {
        final Bitmap inbox = Bitmap.createBitmap(8, 8, Bitmap.Config.ARGB_8888);
        final Bitmap compose = Bitmap.createBitmap(9, 9, Bitmap.Config.ARGB_8888);
        final Bitmap app = Bitmap.createBitmap(10, 10, Bitmap.Config.ARGB_8888);
        final List<String> asked = new ArrayList<>();
        bar.setAppIcons(new ControlBar.AppIcons() {
            @Nullable @Override public Drawable icon(@NonNull String packageName, @Nullable String activity) {
                if (!MAIL.equals(packageName)) return null;
                Bitmap art = activity == null ? app : activity.endsWith("Inbox") ? inbox : compose;
                asked.add(activity == null ? "default" : activity);
                return new BitmapDrawable(activity().getResources(), art);
            }

            @Nullable @Override public Drawable held(@NonNull String packageName, @Nullable String activity) {
                return icon(packageName, activity);
            }

            @Nullable @Override public CharSequence label(@NonNull String packageName, @Nullable String activity) {
                return activity == null ? "Mail" : activity.endsWith("Inbox") ? "Inbox" : "Compose";
            }
        }, this::whenLoaded);
        DockAct inboxAct = DockAct.app(MAIL, MAIL + ".Inbox");
        DockAct composeAct = DockAct.app(MAIL, MAIL + ".Compose");
        DockAct appAct = DockAct.app(MAIL);
        List<DockRow> rows = new ArrayList<>(DockTestHomes.home(true, false, false).rows());
        List<DockItem> items = new ArrayList<>();
        items.add(DockItem.button(DockButton.of(inboxAct), 0, C));
        items.add(DockItem.button(DockButton.of(composeAct), C, C));
        items.add(DockItem.button(DockButton.of(appAct), 2 * C, C));
        rows.add(DockRow.of(DockRow.Show.ALWAYS, true, items));
        bar.onFrontChanged();
        bar.setDockLayouts(DockLayouts.linked(DockLayout.of(rows), DockLayoutDefaults.terminal()));
        lay();

        DockButtonArt art = ((ControlBarView) bar.view()).buttonArt();
        assertEquals(3, art.icons().size());
        assertNotNull(art.icon(inboxAct));
        assertNotNull(art.icon(composeAct));
        assertNotSame(art.icon(inboxAct), art.icon(composeAct));
        assertEquals(java.util.Arrays.asList(MAIL + ".Inbox", MAIL + ".Compose", "default"), asked);
        assertEquals("Inbox", String.valueOf(art.label(inboxAct)));
        assertEquals("Compose", String.valueOf(art.label(composeAct)));
        assertEquals("Mail", String.valueOf(art.label(appAct)));
    }

    @Test
    public void appButtonArtworkStaysWithinItsBudget() {
        loaded = true;
        everyApp = true;
        // The store's artwork is larger than a button draws it (an adaptive icon's 108 dp layers).
        artwork = Bitmap.createBitmap(300, 300, Bitmap.Config.ARGB_8888);
        DockButtonArt art = ((ControlBarView) bar.view()).buttonArt();
        int px = DockButtonArt.iconPx(activity.getResources().getDisplayMetrics().density);
        int one = px * px * 4;
        // The stated budget: every cell of the most rows shown at once, each icon at its drawn size.
        assertEquals(48, DockButtonArt.MAX_APP_BUTTONS);
        assertEquals(DockButtonArt.MAX_APP_BUTTONS * one, art.budgetBytes());

        // Three App buttons: each held as its own copy at the drawn size, not the store's pixels.
        DockAct a = DockAct.app("org.example.a");
        DockAct b = DockAct.app("org.example.b");
        DockAct c = DockAct.app("org.example.c");
        showApps(a, b, c);
        assertEquals(3, art.icons().size());
        assertEquals(3 * one, art.heldBytes());
        assertNotSame(artwork, ((BitmapDrawable) art.icon(a)).getBitmap());

        // Room for two: the third is not held and draws its label; what is held stays in budget.
        art.setBudgetBytes(2 * one);
        ShadowLooper.idleMainLooper();
        assertEquals(2, art.icons().size());
        assertTrue(art.heldBytes() <= art.budgetBytes());
        assertTrue(art.unfit(c));
        assertNull(art.icon(c));
        // The row still draws (the label in place of the icon) without failing.
        ((ControlBarView) bar.view()).draw(new android.graphics.Canvas(
            Bitmap.createBitmap(388, 400, Bitmap.Config.ARGB_8888)));

        // A held icon goes: the one that did not fit takes its room.
        showApps(b, c);
        assertEquals(2, art.icons().size());
        assertTrue(!art.unfit(c));
        assertNotNull(art.icon(c));
        assertTrue(art.heldBytes() <= art.budgetBytes());
    }

    @Test
    public void everyPageOfATurningRowHasItsIconsWantedBeforeAnySwipe() {
        loaded = true;
        everyApp = true;
        final List<String> asked = new ArrayList<>();
        bar.setAppIcons(new ControlBar.AppIcons() {
            @Nullable @Override public Drawable icon(@NonNull String packageName, @Nullable String activity) {
                asked.add(packageName);
                return ControlBarAppIconsTest.this.icon(packageName);
            }

            @Nullable @Override public Drawable held(@NonNull String packageName, @Nullable String activity) {
                asked.add(packageName);
                return ControlBarAppIconsTest.this.icon(packageName);
            }
        }, this::whenLoaded);
        DockRow row = DockRow.of(DockRow.Show.ALWAYS, false, Collections.singletonList(
            DockItem.button(DockButton.of(DockAct.app("org.example.a")), 0, C)))
            .withPage(1, Collections.singletonList(DockItem.button(DockButton.of(DockAct.app("org.example.b")), 0, C)));
        List<DockRow> rows = new ArrayList<>(DockTestHomes.home(true, false, false).rows());
        rows.add(row);
        bar.onFrontChanged();
        bar.setDockLayouts(DockLayouts.linked(DockLayout.of(rows), DockLayoutDefaults.terminal()));
        lay();
        DockButtonArt art = ((ControlBarView) bar.view()).buttonArt();
        assertTrue("page two's icon was asked for: " + asked, asked.contains("org.example.b"));
        assertNotNull(art.icon(DockAct.app("org.example.b")));
        assertNotNull(art.icon(DockAct.app("org.example.a")));

        // Mid-swipe both pages stand in the turning lists: neither icon is let go.
        ControlBarView view = (ControlBarView) bar.view();
        android.graphics.RectF cell = null;
        for (int i = 0; i < view.mButtonItems.size(); i++) {
            DockItem item = view.mButtonItems.get(i);
            if (!item.isBlock() && item.button().tap().kind() == DockAct.Kind.APP) cell = view.mButtonCells.get(i);
        }
        assertNotNull(cell);
        float x = cell.centerX();
        float y = cell.centerY() + view.contentTopPx();
        long down = android.os.SystemClock.uptimeMillis();
        android.view.MotionEvent press = android.view.MotionEvent.obtain(down, down,
            android.view.MotionEvent.ACTION_DOWN, x, y, 0);
        android.view.MotionEvent move = android.view.MotionEvent.obtain(down, down + 40,
            android.view.MotionEvent.ACTION_MOVE, x - 60f, y, 0);
        view.dispatchTouchEvent(press);
        view.dispatchTouchEvent(move);
        ShadowLooper.idleMainLooper();
        assertTrue(view.dockTurning());
        assertNotNull("the page in front keeps its icon mid-swipe", art.icon(DockAct.app("org.example.a")));
        assertNotNull(art.icon(DockAct.app("org.example.b")));
        android.view.MotionEvent cancel = android.view.MotionEvent.obtain(down, down + 60,
            android.view.MotionEvent.ACTION_CANCEL, x - 60f, y, 0);
        view.dispatchTouchEvent(cancel);
        press.recycle();
        move.recycle();
        cancel.recycle();
    }

    @Test
    public void anAppButtonDrawsItsLabelOnlyWhenTheAppHasNoIcon() {
        showAppRow(DockRow.Show.ALWAYS);
        ControlBarView view = (ControlBarView) bar.view();
        DockButtonArt art = view.buttonArt();
        DockAct mail = DockAct.app(MAIL);
        // The label is ready either way; whether it is drawn is the icons' answer.
        view.mButtonDrawer.prepare(view.mButtonItems, view.mButtonCells, view.mButtonPills);
        assertEquals("mail", String.valueOf(view.mButtonDrawer.legendText(0)));

        // Cold start: the icon may still come, so the plate stays bare (no label flashes first).
        assertNull(held());
        assertTrue("still waiting on the catalogue", !art.absent(mail));
        view.draw(new android.graphics.Canvas(Bitmap.createBitmap(388, 400, Bitmap.Config.ARGB_8888)));

        // The catalogue loads and the app has no icon: now the button reads as its label.
        artwork = null;
        loaded = true;
        for (Runnable work : new ArrayList<>(waiting)) work.run();
        ShadowLooper.idleMainLooper();
        assertNull(held());
        assertTrue("no icon to wait for", art.absent(mail));
        view.draw(new android.graphics.Canvas(Bitmap.createBitmap(388, 400, Bitmap.Config.ARGB_8888)));

        // It stays the label across a new placement, with no bare frame in between.
        bar.setTyping(true);
        lay();
        bar.setTyping(false);
        lay();
        assertTrue(art.absent(mail));

        // The app's artwork appears: the icon replaces the label.
        artwork = Bitmap.createBitmap(8, 8, Bitmap.Config.ARGB_8888);
        bar.refreshButtonIcons();
        ShadowLooper.idleMainLooper();
        assertNotNull(held());
        assertTrue(!art.absent(mail));
    }

    @Test
    public void anIconThatLoadsLateNeverShowsTheLabelFirst() {
        loaded = true;
        // The store does not hold the icon: it loads on the worker and lands through the looper.
        bar.setAppIcons(new ControlBar.AppIcons() {
            @Nullable @Override public Drawable icon(@NonNull String packageName, @Nullable String activity) {
                return ControlBarAppIconsTest.this.icon(packageName);
            }
        }, this::whenLoaded);
        // The main looper runs only when idled: until then the load has not landed.
        List<DockRow> rows = new ArrayList<>(DockTestHomes.home(true, false, false).rows());
        rows.add(DockRow.of(DockRow.Show.ALWAYS, true, Collections.singletonList(
            DockItem.button(DockButton.of(DockAct.app(MAIL)), 0, C))));
        bar.onFrontChanged();
        bar.setDockLayouts(DockLayouts.linked(DockLayout.of(rows), DockLayoutDefaults.terminal()));
        View view = bar.view();
        int height = ((ControlBarView) view).morphBoundsPx();
        view.measure(View.MeasureSpec.makeMeasureSpec(388, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY));
        view.layout(0, 0, 388, height);
        DockButtonArt art = ((ControlBarView) view).buttonArt();
        DockAct mail = DockAct.app(MAIL);
        assertNull(held());
        assertTrue(!art.absent(mail));
        assertTrue(!art.unfit(mail));
        ShadowLooper.idleMainLooper();
        assertNotNull(held());
        assertTrue(!art.absent(mail));
    }

    /** Home's shipped rows and one row of App buttons for {@code apps}. */
    private void showApps(DockAct... apps) {
        List<DockRow> rows = new ArrayList<>(DockTestHomes.home(true, false, false).rows());
        List<DockItem> items = new ArrayList<>();
        for (int i = 0; i < apps.length; i++) items.add(DockItem.button(DockButton.of(apps[i]), i * C, C));
        rows.add(DockRow.of(DockRow.Show.ALWAYS, true, items));
        bar.onFrontChanged();
        bar.setDockLayouts(DockLayouts.linked(DockLayout.of(rows), DockLayoutDefaults.terminal()));
        lay();
    }

    private Activity activity() {
        return activity;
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

    private static final class FakeHost implements ControlBar.Host {
        @Override public int homePageCount() { return 1; }
        @Override public int homePageInFront() { return 0; }
        @Override public void showHomePage(int page) { }
        @NonNull @Override public List<ControlBarView.PinnedApp> pinnedApps() { return Collections.emptyList(); }
        @Override public void openPinnedApp(int index) { }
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
}
