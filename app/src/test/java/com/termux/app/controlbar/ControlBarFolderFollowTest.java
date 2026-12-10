package com.termux.app.controlbar;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.app.Application;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.os.Build;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.launcher.folder.DockFolderDeck;
import com.termux.app.tiling.Place;
import com.termux.app.tiling.TilingWindow;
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
 * Emulator 12-02: a dock folder's popup opened with the keyboard down stayed where it was when the
 * keyboard came up, over the raised bar and the keys. The popup follows its tile: every move of
 * the bar places it again over the tile's new place, and a tile gone from the bar closes it.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.P, application = Application.class, qualifiers = "w400dp-h800dp-mdpi")
public class ControlBarFolderFollowTest {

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
        pins.add(new ControlBarView.PinnedApp(new ColorDrawable(0xFF336699), "Folder", null, null,
            "f1"));
        view.setPinnedApps(pins);
        view.setRows(ControlBarRows.of(ControlBarFront.home(1, 0)));
        activity.setContentView(view, new ViewGroup.LayoutParams(WIDTH, HEIGHT));
        view.measure(View.MeasureSpec.makeMeasureSpec(WIDTH, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(HEIGHT, View.MeasureSpec.EXACTLY));
        view.layout(0, 0, WIDTH, HEIGHT);
    }

    private static int screenTop(@NonNull View anchor) {
        int[] at = new int[2];
        anchor.getLocationOnScreen(at);
        return at[1];
    }

    @Test public void theOpenPopupFollowsItsTileWhenTheBarRidesTheKeyboard() {
        bar.onPinnedApp(1);
        assertEquals("f1", deckHost.opened);
        View opened = deckHost.openedAnchor;
        assertNotNull(opened);
        int before = screenTop(opened);

        deckHost.open = true;
        bar.ride(-300f);

        assertNotNull("the popup is placed again", deckHost.moved);
        assertEquals("over the tile where the bar now stands", before - 300,
            screenTop(deckHost.moved));
        assertTrue("never below the bar's drawn top",
            screenTop(deckHost.moved) <= screenTop(view) + view.drawnTopPx());
    }

    @Test public void aClosedPopupIsLeftAlone() {
        bar.onPinnedApp(1);
        deckHost.open = false;
        bar.ride(-300f);
        assertNull(deckHost.moved);

        deckHost.open = true;
        bar.ride(0f);
        assertNull("forgotten once it closed", deckHost.moved);
    }

    @Test public void aTileGoneFromTheBarClosesThePopup() {
        bar.onPinnedApp(1);
        deckHost.open = true;
        view.setPinnedApps(Collections.singletonList(
            new ControlBarView.PinnedApp(new ColorDrawable(0xFF336699), "App", "app")));
        bar.ride(-300f);

        assertNull(deckHost.moved);
        assertEquals(1, deckHost.closed);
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
        @NonNull @Override public List<TilingWindow> frontWindows() { return Collections.emptyList(); }
        @Nullable @Override public TilingWindow frontMainWindow() { return null; }
        @Override public long frontFocusedWindowId() { return -1; }
        @Override public boolean focusWindow(long windowId) { return true; }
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
