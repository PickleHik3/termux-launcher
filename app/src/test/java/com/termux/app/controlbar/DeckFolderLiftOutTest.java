package com.termux.app.controlbar;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.app.Application;
import android.graphics.Rect;
import android.graphics.drawable.ColorDrawable;
import android.os.Build;
import android.os.Looper;
import android.os.SystemClock;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.PopupWindow;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.controlbar.dock.model.ControlBarTool;
import com.termux.app.launcher.AppShelf;
import com.termux.app.launcher.LauncherEntries;
import com.termux.app.launcher.data.LauncherAppDataProvider;
import com.termux.app.launcher.data.LauncherConfigRepository;
import com.termux.app.launcher.items.ItemTarget;
import com.termux.app.launcher.items.LegacyItemBackend;
import com.termux.app.launcher.items.Payload;
import com.termux.app.launcher.model.AppRef;
import com.termux.app.launcher.model.PinnedAppItem;
import com.termux.app.launcher.model.PinnedFolderItem;
import com.termux.app.launcher.model.PinnedItem;
import com.termux.app.launcher.widget.HomeAppDrop;
import com.termux.app.launcher.widget.IconCarry;
import com.termux.app.launcher.widget.LiftOverlay;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;
import org.robolectric.util.ReflectionHelpers;

import java.time.Duration;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/**
 * An app dragged out of a dock folder's popup, with the shelf that owns the popup and the Dock's
 * carry joined as the launcher joins them: the finger that lifted it carries it until it lets go.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.P, application = Application.class, qualifiers = "w400dp-h800dp-mdpi")
public class DeckFolderLiftOutTest {

    /** When the Remove and Uninstall targets came up and went. */
    private final List<String> targets = new ArrayList<>();
    private Activity activity;
    private ControlBarView bar;
    private DeckCarry deck;
    private LauncherConfigRepository pins;
    private AppShelf shelf;
    /** Home, for a test that carries the app there. */
    @Nullable private HomeAppDrop.Target home;
    private long t;

    @Before public void setUp() {
        LauncherAppDataProvider.resetForTest();
        ReflectionHelpers.setStaticField(LegacyItemBackend.class, "sDock", null);
        activity = Robolectric.buildActivity(Activity.class).setup().get();
        FrameLayout root = new FrameLayout(activity);
        View tile = new View(activity);
        root.addView(tile, new FrameLayout.LayoutParams(48, 48, android.view.Gravity.BOTTOM));
        bar = new ControlBarView(activity, new ControlBarView.Listener() {
            @Override public void onMark(int index) { }
            @Override public void onTool(@NonNull ControlBarTool tool) { }
            @Override public void onPinnedApp(int index) { }
            @NonNull @Override public ItemTarget.Dropped onDeckDrop(@NonNull Payload p,
                                                                    @NonNull ItemTarget.Landing landing) {
                return deck.drop(p, landing);
            }
        });
        bar.setPinnedApps(Arrays.asList(
            new ControlBarView.PinnedApp(new ColorDrawable(0xFF336699), "Tools", null, null, "tools"),
            new ControlBarView.PinnedApp(new ColorDrawable(0xFF336699), "More", null, null, "more")));
        DockTestRows.setRows(bar, ControlBarRows.of(ControlBarFront.home(3, 0)));
        root.addView(bar, new FrameLayout.LayoutParams(360, 120, android.view.Gravity.BOTTOM));
        activity.setContentView(root);
        idle(0);

        pins = LauncherConfigRepository.getInstance(activity);
        PinnedFolderItem folder = new PinnedFolderItem("tools", "Tools");
        folder.apps.add(new PinnedAppItem(LauncherEntries.terminal()));
        folder.apps.add(new PinnedAppItem(LauncherEntries.assistant()));
        PinnedFolderItem more = new PinnedFolderItem("more", "More");
        more.apps.add(new PinnedAppItem(new AppRef("org.maps", "org.maps.Main")));
        more.apps.add(new PinnedAppItem(new AppRef("org.clock", "org.clock.Main")));
        pins.savePinnedItems(Arrays.<PinnedItem>asList(folder, more));
        shelf = new AppShelf(tile);
        shelf.attach();
        shelf.setConfigRepository(pins);

        deck = new DeckCarry(bar, () -> { }, new LiftOverlay.Place() {
            @Nullable @Override public Rect onScreen() { return null; }
            @Override public void onTargets(boolean up) { targets.add(up ? "up" : "gone"); }
        });
        deck.setHost(new DeckHost() {
            @Override public void dismissAppMenu() { shelf.dismissContextPopups(); }
            @Nullable @Override public HomeAppDrop.Target homeAppDropTarget() { return home; }
        });
        assertTrue(shelf.showDockFolderFor(tile, "tools", deck));
        idle(500);
        t = SystemClock.uptimeMillis();
    }

    @Test public void theFingerCarriesTheAppOutOfTheFolderUntilItLetsGo() {
        PopupWindow popup = ReflectionHelpers.getField(shelf, "folderPopupWindow");
        View icon = dragTerminalOut();
        assertEquals(Collections.singletonList("up"), targets);
        // The finger is still in the popup's window: without it the touches would end here.
        assertTrue("the popup's window stays while its finger is down", popup.isShowing());
        assertTrue(IconCarry.inProgress());
        // Home coming forward under the drag can take the folder's tile off the bar.
        shelf.closeFolderWithoutTile();
        assertTrue("and while its tile is off the bar", popup.isShowing());

        letGo(icon, 200f, 300f);
        assertEquals("let go, nothing of the carry is left on screen", Arrays.asList("up", "gone"), targets);
        assertFalse(IconCarry.inProgress());
        assertFalse(popup.isShowing());
        assertEquals("nothing took it", "[Terminal, Assistant] [maps, clock]", dock());
    }

    @Test public void letGoInAGapOfTheDeckItLeavesTheFolderForThatPlace() {
        View icon = dragTerminalOut();
        AppDeckLayout.Geometry slots = bar.deckGeometry();
        letGo(icon, slots.slotLeft(1) + slots.targetPx * 0.05f, deckY());
        // Two apps were in the folder: the one left stands in its place.
        assertEquals("Assistant Terminal [maps, clock]", dock());
    }

    @Test public void restedOnItsOwnFolderItGetsAPlaceBesideIt() {
        View icon = dragTerminalOut();
        AppDeckLayout.Geometry slots = bar.deckGeometry();
        float x = slots.slotLeft(0) + slots.targetPx / 2f;
        touch(icon, MotionEvent.ACTION_MOVE, x, deckY());
        idle(1500);
        letGo(icon, x, deckY());
        assertEquals("the folder it left makes room beside it", "Assistant Terminal [maps, clock]", dock());
    }

    @Test public void putOnHomeItsUndoPutsItBackInTheFolder() {
        HomeAppDrop[] taken = new HomeAppDrop[1];
        home = new HomeAppDrop.Target() {
            @Override public boolean canTakeAppDrop() { return true; }
            @Override public void onAppDropStarted(@NonNull HomeAppDrop drop, float rawX, float rawY) {
                taken[0] = drop;
                drop.follow(new HomeAppDrop.Follower() {
                    @Override public void moveTo(float x, float y) { }
                    @Override public boolean releaseAt(float x, float y) { return true; }
                });
            }
        };
        View icon = dragTerminalOut();
        letGo(icon, 200f, 300f);
        assertEquals("Assistant [maps, clock]", dock());

        assertNotNull("Home has a way back to offer", taken[0].appUndone());
        Runnable outAgain = taken[0].appUndone().putBack();
        assertEquals("[Terminal, Assistant] [maps, clock]", dock());
        assertNotNull(outAgain);
        outAgain.run();
        assertEquals("Assistant [maps, clock]", dock());
    }

    @Test public void aCarryBegunWhileAnotherFliesBackIsStillTheFingers() {
        ColorDrawable picture = new ColorDrawable(0xFF336699);
        assertTrue(deck.lift(1, picture, 48, -24f, -24f, 200f, 300f));
        assertTrue(deck.liftOut("tools", LauncherEntries.terminal(), "Terminal", picture, 48, -24f, -24f,
            200f, 300f));
        idle(500);
        targets.clear();
        deck.drop(200f, 300f, true);
        idle(500);
        assertEquals("its targets go when it lets go", Collections.singletonList("gone"), targets);
        assertFalse(IconCarry.inProgress());
    }

    /** Terminal, held in the open popup until its menu is up, then dragged past the panel's edge. */
    @NonNull
    private View dragTerminalOut() {
        PopupWindow popup = ReflectionHelpers.getField(shelf, "folderPopupWindow");
        View panel = popup.getContentView();
        View icon = described(panel, "Terminal");
        assertNotNull("the folder shows its apps", icon);
        int[] at = new int[2];
        icon.getLocationOnScreen(at);
        float x = at[0] + icon.getWidth() / 2f;
        float y = at[1] + icon.getHeight() / 2f;
        panel.getLocationOnScreen(at);
        touch(icon, MotionEvent.ACTION_DOWN, x, y);
        assertTrue("a hold opens the app's menu", icon.performLongClick());
        // Past the lift distance the menu goes and the app is held; past the panel's edge it is out.
        touch(icon, MotionEvent.ACTION_MOVE, x + 60f, y);
        touch(icon, MotionEvent.ACTION_MOVE, x, at[1] + panel.getHeight() + 40f);
        return icon;
    }

    private void letGo(@NonNull View icon, float rawX, float rawY) {
        touch(icon, MotionEvent.ACTION_MOVE, rawX, rawY);
        touch(icon, MotionEvent.ACTION_UP, rawX, rawY);
        idle(500);
    }

    /** The middle of the deck's row, on screen. */
    private float deckY() {
        int[] at = new int[2];
        bar.getLocationOnScreen(at);
        AppDeckLayout.Geometry slots = bar.deckGeometry();
        return at[1] + bar.contentTopPx() + (slots.deckTop + slots.deckBottom) / 2f;
    }

    /** The pins as stored: an app's name, a folder's in brackets. */
    @NonNull
    private String dock() {
        List<String> out = new ArrayList<>();
        for (PinnedItem item : pins.loadPinnedItems()) {
            if (item instanceof PinnedFolderItem) {
                List<String> in = new ArrayList<>();
                for (PinnedAppItem app : ((PinnedFolderItem) item).apps) in.add(name(app.appRef));
                out.add(in.toString());
            } else {
                out.add(name(((PinnedAppItem) item).appRef));
            }
        }
        return String.join(" ", out);
    }

    @NonNull
    private static String name(@NonNull AppRef app) {
        if (app.stableId().equals(LauncherEntries.terminal().stableId())) return "Terminal";
        if (app.stableId().equals(LauncherEntries.assistant().stableId())) return "Assistant";
        return app.packageName.substring(app.packageName.lastIndexOf('.') + 1);
    }

    private void touch(View view, int action, float rawX, float rawY) {
        t += 16;
        view.dispatchTouchEvent(MotionEvent.obtain(t, t, action, rawX, rawY, 0));
    }

    @Nullable
    private static View described(@NonNull View view, @NonNull String description) {
        if (description.contentEquals(view.getContentDescription() == null ? "" : view.getContentDescription())) {
            return view;
        }
        if (!(view instanceof ViewGroup)) return null;
        ViewGroup group = (ViewGroup) view;
        for (int i = 0; i < group.getChildCount(); i++) {
            View found = described(group.getChildAt(i), description);
            if (found != null) return found;
        }
        return null;
    }

    private static void idle(long ms) {
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(ms));
    }
}
