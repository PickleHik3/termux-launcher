package com.termux.app.launcher.widget;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;
import static org.robolectric.Shadows.shadowOf;

import android.app.Activity;
import android.app.Application;
import android.graphics.Rect;
import android.os.Build;
import android.os.Bundle;
import android.os.Looper;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;

import androidx.annotation.NonNull;

import com.termux.app.chrome.WallpaperFrame;
import com.termux.app.chrome.WallpaperPan;
import com.termux.app.chrome.WallpaperParallax;
import com.termux.app.launcher.home.HomeWallSeam;
import com.termux.app.launcher.model.AppRef;
import com.termux.app.launcher.model.LauncherAppEntry;
import com.termux.app.look.WallPagesMigration;
import com.termux.app.page.PageKind;
import com.termux.app.terminal.TerminalPaneController;
import com.termux.app.tiling.HomePlacePolicy;
import com.termux.app.tiling.PaneKind;
import com.termux.app.tiling.Place;
import com.termux.app.tiling.StackAxis;
import com.termux.app.tiling.TilingDesktopStore;
import com.termux.app.tiling.TilingStack;
import com.termux.app.tiling.desktop.HomeRow;
import com.termux.app.tiling.desktop.TilingDesktop;
import com.termux.app.tiling.desktop.TilingPaneContent;
import com.termux.app.wall.PaneWallController;
import com.termux.app.wall.PaneWallLayout;
import com.termux.app.wall.WallFacts;
import com.termux.app.wall.WallLanding;
import com.termux.app.wall.WallPages;
import com.termux.app.wall.WallPagesStore;
import com.termux.terminal.TerminalSession;
import com.termux.view.TerminalView;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.util.ReflectionHelpers;
import org.robolectric.util.ReflectionHelpers.ClassParameter;

import java.io.File;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.function.Predicate;

/**
 * Home's pages turned, added, moved and taken away from every side in any order: the grid, the wall's row and what is
 * drawn are always on one page, and a page stays in front until something turns Home or takes it away. The real store,
 * repository, grid and wall, joined as {@code TermuxActivity} joins them.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.S, application = Application.class)
public class HomePageMixTest {

    private static final class World extends WidgetDropSettleTest.Finger implements WallFacts {
        final Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        final WallPagesStore store = new WallPagesStore(new WallPagesStore.MemoryStorage());
        final LauncherWidgetRepository repository;
        final PaneWallController wall;
        final WidgetPaneController home;
        TilingDesktop desktop;
        boolean assistant;
        int icons;
        /** Whether things move, as on most phones, or land at once. */
        final boolean moves;
        /** The wallpaper, and every column of it that stood behind the place in front, in order. */
        final WallpaperPan picture = new WallpaperPan(new WallpaperParallax(), new Picture());
        final List<Float> stood = new ArrayList<>();

        World(int pages) { this(pages, false); }

        World(int pages, boolean moves) {
            this.moves = moves;
            activity.setTheme(com.termux.R.style.Theme_TermuxActivity_DayNight_NoActionBar);
            store.replace(WallPagesMigration.seed("home", 0, "home", pages));
            repository = new LauncherWidgetRepository(new Memory(), new Owner());
            for (int page = 0; page < pages; page++) icon(page);
            PaneWallLayout layout = new PaneWallLayout(activity);
            pane = new WidgetPaneView(activity);
            layout.addView(pane);
            activity.setContentView(layout);
            wall = new PaneWallController(layout, this);
            layout.setPageView(PageKind.HOME, pane);
            LauncherWidgetHostController widgets = new LauncherWidgetHostController(activity, repository,
                new WidgetTestFixtures.Platform(activity));
            home = new WidgetPaneController(pane, widgets, new WidgetPaneController.Host() {
                @Override public boolean reducedMotion() { return !moves; }
                @Override public void onHomePageShifted() { if (home != null) picture.follow(false); }
                @Override public boolean isWidgetSurfaceShowing() { return true; }
                @Override public void captureWidgetSurfaceOrigin() { }
                @Override public void restoreWidgetSurfaceOrigin() { }
                @Override public void onHomePageInFront(int id) { wall.onHomePageInFront(id); }
                @Override public void onWidgetPageRendered() {
                    if (desktop != null) desktop.onHomePagesChanged(home.isHomePageSettling());
                }
            });
            controller = home;
            wall.setHome(new HomeWallSeam(() -> home, store::current, repository::pageIds));
            wall.setLanding(new WallLanding() {
                @Override public void moved(float offsetPx) { picture.follow(true); }
            });
            store.addListener(new WallPagesStore.Listener() {
                @Override public void onChanged(@NonNull WallPages pages) {
                    repository.onHomePagesChanged();
                    wall.refreshPages();
                }
                @Override public void onRemoved(@NonNull WallPages.Page page) { repository.pageRemoved(page.id); }
            });
            wall.refreshPages();
            View root = activity.getWindow().getDecorView();
            root.measure(View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(2200, View.MeasureSpec.EXACTLY));
            root.layout(0, 0, 1080, 2200);
            wall.goHome(false);
            picture.follow(false);
            idle();
            ReflectionHelpers.callStaticMethod(TilingDesktop.class, "forgetProcessCopy");
            desktop = new TilingDesktop(activity, new DesktopHost(),
                new TilingDesktopStore(new File(activity.getCacheDir(), "tiling-" + System.nanoTime() + ".json")), true, HomePlacePolicy.StartIn.HOME);
            layout.addView(desktop.view());
            desktop.setHomeTurner(page -> wall.goToHomePageAt(page, false));
            desktop.onServiceConnected();
            desktop.onShellsReady();
            idle();
        }

        void end() {
            home.destroy();
            desktop.onDestroy();
        }

        TilingStack stack() { return ReflectionHelpers.callInstanceMethod(desktop, "stack"); }

        /** Home's row as the activity gives it: the pages of Home's grid and the one in front. */
        private final class DesktopHost implements TilingDesktop.Host, HomeRow {
            final TerminalPaneController panes = new TerminalPaneController(new TerminalPaneController.Host() {
                @Override public void configurePaneView(TerminalView view) { }
                @Override public void onActivePaneChanged() { }
            }, new FrameLayout(activity), LayoutInflater.from(activity));
            final FrameLayout floats = new FrameLayout(activity);
            final Map<String, TerminalSession> live = new HashMap<>();

            @Override public TerminalPaneController panes() { return panes; }
            @Override public boolean shellsReady() { return true; }
            @Override public TerminalSession liveShell(@NonNull String handle) { return live.get(handle); }
            @Override public TerminalSession createShell(String cwd, boolean welcome) {
                TerminalSession shell = new TerminalSession("/bin/sh", "/", new String[0], new String[0], 2000, null);
                shell.setSizeUpdateObserverForTests((columns, rows, cellWidth, cellHeight) -> true);
                live.put(shell.mHandle, shell);
                return shell;
            }
            @Override public void killShell(@NonNull TerminalSession shell) { live.remove(shell.mHandle); }
            @Override public void confirmClose(@NonNull TerminalSession shell, Rect over, @NonNull Runnable close) { close.run(); }
            @Override public boolean reducedMotion() { return true; }
            @Override public TilingPaneContent content(@NonNull PaneKind kind) { return null; }
            @NonNull @Override public HomeRow homeRow() { return this; }
            @Override public ViewGroup homeFloatLayer() { return floats; }
            @NonNull @Override public List<Integer> homePageIds() { return repository.pageIds(); }
            @Override public int homePageInFront() { return home.homePageIndex(); }
        }

        /** The activity's page owner over the same store. */
        private final class Owner implements LauncherWidgetRepository.HomePageOwner {
            @NonNull @Override public List<Integer> homePageIds() { return store.current().homePageIdsForRepository(); }
            @NonNull @Override public List<Integer> addHomePages(int count) {
                List<Integer> before = homePageIds();
                store.transform(pages -> pages.withHomeCount(before.size() + count));
                List<Integer> added = homePageIds();
                added.removeAll(before);
                return added;
            }
            @Override public void removeHomePages(@NonNull Collection<Integer> ids) {
                List<Integer> held = homePageIds();
                int[] mapping = new int[held.size()];
                int next = 0;
                for (int i = 0; i < mapping.length; i++) mapping[i] = ids.contains(held.get(i)) ? -1 : next++;
                store.transform(pages -> pages.withHomeMapping(mapping));
            }
            @Override public void reorderHomePages(@NonNull List<Integer> order) {
                List<Integer> held = homePageIds();
                int[] mapping = new int[held.size()];
                for (int i = 0; i < mapping.length; i++) mapping[i] = order.indexOf(held.get(i));
                store.transform(pages -> pages.withHomeMapping(mapping));
            }
        }

        /** Where the picture stands, as the activity reads it off the wall. */
        private final class Picture implements WallpaperPan.Host {
            @Override public float column() { return wall.rowPosition() - wall.homeRowStop(0); }
            @Override public float row() { return 0f; }
            @Override public int homePages() { return wall.rowCount() - wall.homeRowStop(0); }
            @NonNull @Override public WallpaperFrame frame() { return WallpaperFrame.of(0, 0, 1080, 2200, true, null, null, 0, 0); }
            @Override public int widthPx() { return 1080; }
            @Override public int heightPx() { return 2200; }
            @Override public boolean reducedMotion() { return !moves; }
            @Override public float springTime() { return 1f; }
            @Override public void placed(float column, float row) { stood.add(column); }
            @Override public void restsAt(float acrossPx, float downPx) { }
            @Override public void redraw(boolean pagesReaimed) { }
        }

        /** Time for a page's slide and a glide of the picture to end. */
        void pass() {
            for (int frame = 0; frame < 120; frame++) shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16));
        }

        @Override public boolean reducedMotion() { return !moves; }
        @Override public boolean aiPage() { return assistant; }
        @Override public WallPages wallPages() { return store.current(); }

        void idle() { shadowOf(Looper.getMainLooper()).idle(); }

        LauncherWidgetRecord icon(int page) {
            Bundle options = new Bundle();
            options.putString(LauncherWidgetRecord.APP_LABEL, "App");
            return repository.addAppAt(new AppRef("com.app" + icons++, "com.app.Main"), page,
                new WidgetCellRect(0, 0, 1, 1), options);
        }

        int count() { return repository.pageCount(); }

        /** The page the user is on, by the wall: -1 off Home. */
        int wallPage() { return wall.currentPage() == PageKind.HOME ? wall.wall().currentPageId() : -1; }

        void takeOff(int key) {
            ReflectionHelpers.callInstanceMethod(home, "removeFromHomeByMenu", ClassParameter.from(int.class, key));
        }

        void uninstalled(String name) {
            ReflectionHelpers.callInstanceMethod(home, "dropApps", ClassParameter.from(Predicate.class,
                (Predicate<AppRef>) ref -> name.equals(ref.packageName)));
        }

        /** Everything that holds or shows Home's page is on one page. */
        void agree(String after) {
            idle();
            // The frame that shows it.
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16));
            int id = home.homePageId();
            assertEquals(after + ": the pages", store.current().homePageIdsForRepository(), repository.pageIds());
            assertTrue(after + ": page " + id + " is one of " + repository.pageIds(), repository.pageIds().contains(id));
            if (wallPage() >= 0) assertEquals(after + ": the wall", id, wallPage());
            assertEquals(after + ": the wall's Home frame", id, wall.wall().boundPageId(PageKind.HOME));
            assertEquals(after + ": the page drawn", home.homePageIndex(), pane.currentPage());
            assertEquals(after + ": the desktop's pages", repository.pageIds(), stack().homePageIds());
            assertEquals(after + ": the desktop's page", home.homePageIndex(), stack().homePage());
            if (wallPage() >= 0) assertEquals(after + ": the wallpaper", home.homePageIndex(), stood.get(stood.size() - 1), 0.001f);
            for (LauncherWidgetRecord record : repository.recordsOnPage(home.homePageIndex())) {
                assertNotNull(after + ": icon " + record.appWidgetId + " is drawn", pane.grid().cellForId(record.appWidgetId));
            }
        }
    }

    private static final class Memory implements LauncherWidgetRepository.Storage {
        private String value;
        @Override public String read() { return value; }
        @Override public boolean write(@NonNull String state) { value = state; return true; }
    }

    /** Home with pages 1 to {@code pages}, an icon on each, page {@code front} in front. */
    private static World on(int pages, int front) {
        World world = new World(pages);
        world.home.setCurrentPage(front - 1);
        world.agree("page " + front);
        assertEquals(front, world.home.homePageId());
        return world;
    }

    private static void stands(World world, int page, String after) {
        world.agree(after);
        assertEquals(after, page, world.home.homePageId());
    }

    @Test
    public void anotherPageMovedOrTakenAwayLeavesTheUserWhereTheyAre() {
        World world = on(4, 3);
        world.store.edit(pages -> pages.moveHomePage(2, 0));
        stands(world, 3, "the page in front dragged to the start in Overview");
        world.store.edit(pages -> pages.moveHomePage(1, 3));
        stands(world, 3, "another page dragged past it");
        world.uninstalled("com.app1");
        stands(world, 3, "the only app of another page uninstalled");
        world.home.removePage(1);
        stands(world, 3, "another page removed in Overview");
    }

    @Test
    public void aPageAddedOnHomeIsTheOneTheUserIsOn() {
        World world = on(3, 2);
        world.home.menuAddPage();
        int added = world.repository.pageIdAt(3);
        stands(world, added, "the + on Home");
        assertTrue("Back leads to page 1", world.wall.goToHomePageOne(false));
        stands(world, 1, "Back");
    }

    @Test
    public void thePageInFrontRemovedInOverviewLeavesTheOneInItsPlace() {
        World world = on(4, 3);
        world.home.removePage(3);
        stands(world, 4, "the page now in its place");
        world.home.removePage(4);
        stands(world, 2, "the last page: the one before it");
        world.home.setCurrentPage(0);
        world.home.removePage(1);
        stands(world, 2, "the first page");
    }

    @Test
    public void theFirstPageRemovedDoesNotLeadToTheAssistant() {
        World world = on(3, 1);
        world.assistant = true;
        world.wall.refreshPages();
        world.home.removePage(1);
        stands(world, 2, "the first page removed with the Assistant beside it");
        assertEquals(PageKind.HOME, world.wall.currentPage());
    }

    /** The last icon of page 1 goes and the next page stands in its place: the wallpaper behind it has no reason to move. */
    @Test
    public void thePictureStandsStillWhenTheNextPageTakesTheFrontOnesPlace() {
        for (boolean assistant : new boolean[] {false, true}) {
            World world = new World(3, true);
            world.assistant = assistant;
            world.wall.refreshPages();
            world.wall.goHome(false);
            world.pass();
            assertEquals(1, world.home.homePageId());
            world.picture.follow(false);
            world.stood.clear();
            world.uninstalled("com.app0");
            world.pass();
            assertEquals(2, world.home.homePageId());
            for (float column : world.stood) assertEquals("by its last icon " + world.stood, 0f, column, 0.001f);
            world.stood.clear();
            world.home.removePage(2);
            world.pass();
            assertEquals(3, world.home.homePageId());
            for (float column : world.stood) assertEquals("in Overview " + world.stood, 0f, column, 0.001f);
            world.end();
        }
    }

    /** An icon carried past the last page: the new page slides in, and the wallpaper goes along with it, once. */
    @Test
    public void thePictureGoesOnceWithThePageADragMakes() {
        World world = new World(2, true);
        world.home.setCurrentPage(1);
        world.pass();
        world.picture.follow(false);
        int id = world.repository.recordsOnPage(1).get(0).appWidgetId;
        world.editAndHold(id);
        world.pass();
        world.stood.clear();
        world.turnRight();
        world.pass();
        assertEquals("the drag made a page", 3, world.count());
        assertEquals("the picture came to it", 2f, world.stood.get(world.stood.size() - 1), 0.001f);
        float at = 1f;
        for (float column : world.stood) {
            assertTrue("one way, from the page before: " + world.stood, column >= at - 0.001f && column <= 2.001f);
            at = column;
        }
        // Let go of nowhere, the icon goes back: the new page goes again and the old one slides in from the left.
        world.stood.clear();
        world.release(true);
        world.pass();
        assertEquals("the page the drag made went", 2, world.count());
        assertEquals("the picture came back", 1f, world.stood.get(world.stood.size() - 1), 0.001f);
        at = 2f;
        for (float column : world.stood) {
            assertTrue("one way, back: " + world.stood, column <= at + 0.001f && column >= 0.999f);
            at = column;
        }
        world.end();
    }

    /** An app goes from the phone while a finger holds an icon over the page that drag made: the page waits for the icon. */
    @Test
    public void thePageADragMadeStaysWhileAnotherAppGoes() {
        World world = on(3, 2);
        world.editAndHold(world.repository.recordsOnPage(1).get(0).appWidgetId);
        world.turnRight();
        world.turnRight();
        assertEquals("the drag made a page", 4, world.count());
        int made = world.home.homePageId();
        world.uninstalled("com.app0");
        world.idle();
        assertTrue("its page is there", world.repository.pageIds().contains(made));
        assertEquals("the finger is over it still", made, world.home.homePageId());
        world.release(false);
        world.idle();
        stands(world, made, "an app gone during a drag");
        assertEquals("the icon is on it", 1, world.repository.recordsOnPage(world.home.homePageIndex()).size());
    }

    /** The page goes in the middle of the drop: were the wall still on it, it would turn and draw Home there and then. */
    @Test
    public void aDropOverThePageItMadeSettlesOnItsOwnPage() {
        World world = on(3, 2);
        int id = world.repository.recordsOnPage(1).get(0).appWidgetId;
        world.editAndHold(id);
        world.turnRight();
        world.turnRight();
        assertEquals("the drag made a page", 4, world.count());
        assertEquals("the wall went along", world.home.homePageId(), world.wallPage());
        world.release(true);
        world.idle();
        assertEquals("the page the drag made went", 3, world.count());
        Object edit = ReflectionHelpers.getField(world.home, "edit");
        assertNotNull("the edit session is still open", edit);
        assertEquals("on the icon", id, (int) ReflectionHelpers.getField(edit, "appWidgetId"));
        stands(world, 2, "a cancelled drop");
    }

    /** In a Workspace, the page Home stood on goes: a pane sent to Home lands on the page Home shows. */
    @Test
    public void aPaneSentToHomeLandsOnThePageHomeShows() {
        World world = on(3, 2);
        assertTrue("a Workspace is in front", world.desktop.goTo(Place.workspace(1)));
        world.idle();
        assertTrue(world.desktop.isWorkspaceInFront());
        world.uninstalled("com.app1");
        world.idle();
        assertEquals("Home went to the page on its left", 1, world.home.homePageId());
        TilingStack stack = world.stack();
        long pane = stack.workspace(1).panes().get(0).id();
        // As the pane's menu does (PaneMenu.sendTo).
        assertTrue(world.desktop.movePane(pane, Place.home(stack.homePage())));
        world.idle();
        assertEquals("the Float is on the page Home shows", Place.home(world.home.homePageIndex()), stack.placeOf(pane));
        stands(world, 1, "the page behind the Workspace gone");
    }

    @Test
    public void inAnyOrderEveryHolderIsOnOnePage() {
        for (int seed = 0; seed < 60; seed++) {
            Random random = new Random(seed);
            World world = new World(1 + random.nextInt(4));
            if (seed % 3 == 0) world.desktop.setStackAxis(StackAxis.BESIDE);
            StringBuilder log = new StringBuilder("seed " + seed + ":");
            for (int step = 0; step < 25; step++) {
                int before = world.home.homePageId();
                boolean onHome = world.wallPage() >= 0;
                String did = step(world, random);
                log.append(' ').append(did).append(';');
                world.agree(log.toString());
                boolean turns = did.startsWith("turn") || did.startsWith("go");
                if (!turns && world.repository.pageIds().contains(before)) {
                    assertEquals(log + " the page in front stays", before, world.home.homePageId());
                }
                if (!turns && onHome) assertTrue(log + " still on Home", world.wallPage() >= 0);
            }
            world.end();
        }
    }

    /** One thing a user or the system does; its name starts with "turn" or "go" when it leads to a page. */
    private static String step(World world, Random random) {
        LauncherWidgetRepository repository = world.repository;
        int count = world.count();
        int page = random.nextInt(count);
        int id = repository.pageIdAt(page);
        switch (random.nextInt(19)) {
            case 0: case 1:
                ReflectionHelpers.<WidgetPaneView.Listener>getField(world.pane, "listener").onPageChangeRequested(page);
                return "turn by a swipe to " + id;
            case 2:
                if (count > 6) return "no page added";
                world.home.menuAddPage();
                return "turn to a page added with +";
            case 3:
                if (count > 6) return "no page added";
                world.home.addPage();
                return "page added in Overview";
            case 4: {
                int to = random.nextInt(count);
                world.store.edit(pages -> pages.moveHomePage(page, to));
                return "page " + id + " moved to place " + to;
            }
            case 5:
                world.home.removePage(id);
                return "page " + id + " removed in Overview";
            case 6:
                if (count < 2) return "Home keeps its last page";
                // The page in front, once put back, is one more page the user has left.
                boolean back = id != world.home.homePageId() && random.nextBoolean();
                world.store.edit(pages -> pages.remove(id));
                world.store.edit(pages -> back ? pages.undo(id) : pages.commitRemoval(id));
                return "page " + id + " removed on the wall" + (back ? " and put back" : "");
            case 7: {
                List<LauncherWidgetRecord> there = repository.recordsOnPage(page);
                if (there.isEmpty()) return "nothing to take off page " + id;
                world.takeOff(there.get(0).appWidgetId);
                return "an icon taken off page " + id;
            }
            case 8: {
                List<LauncherWidgetRecord> there = repository.recordsOnPage(page);
                if (there.isEmpty() || there.get(0).appRef() == null) return "nothing to uninstall on page " + id;
                world.uninstalled(there.get(0).appRef().packageName);
                return "the app on page " + id + " uninstalled";
            }
            case 9:
                world.home.addAppShowing(new LauncherAppEntry(new AppRef("com.new" + world.icons++, "com.new.Main"), "New", null));
                return "turn to an app added to Home";
            case 10:
                world.wall.goToHomePageAt(page, false);
                return "go to page " + id;
            case 11:
                world.wall.goHome(false);
                return "go Home";
            case 12:
                world.wall.goToHomePageOne(false);
                return "go back to page 1";
            case 15: case 16:
                if (world.desktop.isWorkspaceInFront()) return world.desktop.goTo(Place.home(world.stack().homePage())) ? "back to Home" : "no way Home";
                return world.desktop.goTo(Place.workspace(1)) ? "a Workspace opened" : "no Workspace";
            case 17:
                if (world.stack().workspace(1).panes().isEmpty()) return "no pane to send";
                world.desktop.movePane(world.stack().workspace(1).panes().get(0).id(), Place.home(world.stack().homePage()));
                return "a pane sent to Home";
            case 13: case 14: {
                if (world.desktop.isWorkspaceInFront()) return "no drag on Home behind a Workspace";
                List<LauncherWidgetRecord> here = repository.recordsOnPage(world.home.homePageIndex());
                if (here.isEmpty() || world.wallPage() < 0) return "nothing to drag";
                int item = here.get(0).appWidgetId;
                world.editAndHold(item);
                StringBuilder way = new StringBuilder("turn by a drag of ").append(item);
                for (int turns = random.nextInt(4); turns > 0; turns--) {
                    int direction = random.nextInt(3) == 0 ? -1 : 1;
                    if (count < 7 || direction < 0) way.append(world.turn(direction) ? direction < 0 ? " left" : " right" : " no further");
                }
                boolean dropped = random.nextBoolean();
                if (dropped) world.dragTo(WidgetDropSettleTest.cell(random.nextInt(4), 1 + random.nextInt(3)));
                world.release(!dropped);
                world.idle();
                assertNotNull(way + ": still on Home", repository.get(item));
                ReflectionHelpers.callInstanceMethod(world.home, "exitEditMode");
                return way + (dropped ? ", dropped" : ", cancelled");
            }
            default:
                if (!world.assistant || random.nextInt(3) == 0) {
                    world.assistant = !world.assistant;
                    world.wall.refreshPages();
                    return "go on with the Assistant " + (world.assistant ? "on" : "off");
                }
                world.wall.goToAssistantPage(false);
                return "go to the Assistant";
        }
    }
}
