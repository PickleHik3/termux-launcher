package com.termux.app.controlbar;

import static org.junit.Assert.assertEquals;

import android.app.Activity;
import android.app.Application;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.os.Build;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.controlbar.dock.model.DockBlock;
import com.termux.app.controlbar.dock.model.DockItem;
import com.termux.app.controlbar.dock.model.DockLayout;
import com.termux.app.controlbar.dock.model.DockRow;
import com.termux.app.controlbar.dock.model.PinnedLook;
import com.termux.app.launcher.folder.DockFolderDeck;
import com.termux.app.tiling.Place;
import com.termux.app.tiling.TilingPane;
import com.termux.app.tiling.desktop.TilingDesktop;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * A popover or menu opens from the view that asked for it, never from whichever view was touched
 * last: a screen reader's long-click on the Dock, after the top row was touched, opens from the Dock.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.P, application = Application.class, qualifiers = "w400dp-h800dp-mdpi")
public class ControlBarAnchorTest {

    private static final int WIDTH = 400;
    private static final int HEIGHT = 120;

    private ControlBar bar;
    private ControlBarView view;
    private final FakeDeckHost deckHost = new FakeDeckHost();

    @Before public void setUp() {
        Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        bar = new ControlBar(activity, new FakeHost(), new FakeDesktop());
        DockTestRows.installShipped(bar);
        bar.setDeckHost(deckHost);
        view = (ControlBarView) bar.view();
        List<ControlBarView.PinnedApp> pins = new ArrayList<>();
        pins.add(new ControlBarView.PinnedApp(new ColorDrawable(0xFF336699), "App", "app"));
        pins.add(new ControlBarView.PinnedApp(new ColorDrawable(0xFF336699), "Folder", null, null, "f1"));
        view.setPinnedApps(pins);
        view.setRows(ControlBarRows.of(ControlBarFront.home(1, 0)));
        FrameLayout root = new FrameLayout(activity);
        activity.setContentView(root, new ViewGroup.LayoutParams(WIDTH, 800));
        root.addView(view, new FrameLayout.LayoutParams(WIDTH, HEIGHT));
        FrameLayout layer = new FrameLayout(activity);
        root.addView(layer, new FrameLayout.LayoutParams(WIDTH, 40));
        bar.attachTopBar(layer);
        bar.topBarView().setVisibility(View.VISIBLE);
        view.measure(View.MeasureSpec.makeMeasureSpec(WIDTH, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(HEIGHT, View.MeasureSpec.EXACTLY));
        view.layout(0, 0, WIDTH, HEIGHT);
    }

    /**
     * Pinned apps in the top row stand in the top spot's own view: the Pinned apps item's Icon
     * size and Spacing reach it as they reach the Dock, or the live top row would keep the old look.
     */
    @Test public void theTopSpotsDeckWearsTheIconSizeAndSpacing() {
        bar.setAppIconLook(120, 8);

        AppDeckLayout.Geometry top = bar.topBar().deckGeometry();
        assertEquals(1.2f, top.iconScale, 1e-4f);
        assertEquals(8, top.gapDp);
        assertEquals(8, view.deckGeometry().gapDp);
    }

    /** Android's clock stands on a Docked top row, so it is told what that lays over the wallpaper; never of a Floating one. */
    @Test public void onlyADockedTopRowStandsBehindAndroidsStatusIcons() {
        int[] glass = {0x80F0F0F0};
        int[] heard = {1};
        bar.setTopBarForm(false, 8);
        bar.setBehindStatusBar(() -> glass[0], told -> heard[0] = told);
        assertEquals("Floating", 0, heard[0]);

        bar.setTopBarForm(true, 0);
        assertEquals("Docked", 0x80F0F0F0, heard[0]);
        glass[0] = 0xFFF0F0F0;
        bar.reink();
        assertEquals("another Opacity", 0xFFF0F0F0, heard[0]);

        com.termux.app.chrome.RetroCaseSkin skin = new com.termux.app.chrome.RetroCaseSkin(1f);
        com.termux.app.chrome.RetroCase worn = com.termux.app.chrome.RetroCase.of(
            com.termux.app.terminal.PaneRetroStyle.CRT, com.termux.app.chrome.RetroCase.Finish.STONE, 0);
        bar.setRetroCase(skin);
        skin.setCase(worn);
        skin.setShare(1f);
        bar.retroCaseTurned();
        assertEquals("a CRT's plastic hides the glass", worn.bed, heard[0]);

        bar.topBar().topSpot().show(false);
        org.robolectric.shadows.ShadowLooper.runUiThreadTasksIncludingDelayedTasks();
        assertEquals("gone, as on Home", 0, heard[0]);
    }

    /** Reflection and Background switched off reach the top row's apps too: its icons take the room they leave. */
    @Test public void theTopSpotsDeckFollowsReflectionAndOutline() {
        DockLayout bare = DockLayout.of(
            java.util.Collections.singletonList(DockRow.of(
                DockRow.Show.ALWAYS, false, java.util.Collections.singletonList(
                    DockItem.block(DockBlock.PINNED_APPS,
                        0, DockLayout.UNITS)))))
            .withLook(PinnedLook.of(false, false));
        bar.setDockLayouts(com.termux.app.controlbar.dock.DockLayouts.linked(bare, bare));

        AppDeckLayout.Geometry top = bar.topBar().deckGeometry();
        assertEquals(false, top.reflection);
        assertEquals(false, top.container);
    }

    @Test public void aScreenReadersClickOnTheDockAfterTheTopRowWasTouchedOpensFromTheDock() {
        View top = bar.topBarView();
        long t = android.os.SystemClock.uptimeMillis();
        top.dispatchTouchEvent(MotionEvent.obtain(t, t, MotionEvent.ACTION_DOWN, 5f, 5f, 0));
        top.dispatchTouchEvent(MotionEvent.obtain(t, t + 10, MotionEvent.ACTION_CANCEL, 5f, 5f, 0));

        android.view.accessibility.AccessibilityNodeProvider provider = view.getAccessibilityNodeProvider();
        assertEquals(true, provider.performAction(ControlBarView.APP_BASE + 1,
            android.view.accessibility.AccessibilityNodeInfo.ACTION_CLICK, null));
        assertEquals("the Dock's folder tile opened, not the top row's nothing", "f1", deckHost.opened);
    }

    private static final class FakeDeckHost implements DeckHost {
        @Nullable String opened;
        @Nullable View openedAnchor;
        @Nullable View moved;
        boolean open;
        int closed;

        @Override public void openFolder(@NonNull String folderId, @NonNull View anchor,
                                         @NonNull DockFolderDeck deck) {
            opened = folderId;
            openedAnchor = anchor;
        }

        @Override public boolean isFolderOpen(@NonNull String folderId) {
            return open && folderId.equals(opened);
        }

        @Override public void folderMoved(@NonNull View anchor) {
            moved = anchor;
        }

        @Override public void closeFolder() {
            closed++;
        }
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
