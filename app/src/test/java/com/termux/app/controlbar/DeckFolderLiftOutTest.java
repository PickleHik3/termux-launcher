package com.termux.app.controlbar;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.app.Application;
import android.graphics.Rect;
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

import com.termux.app.launcher.AppShelf;
import com.termux.app.launcher.LauncherEntries;
import com.termux.app.launcher.data.LauncherAppDataProvider;
import com.termux.app.launcher.data.LauncherConfigRepository;
import com.termux.app.launcher.items.LegacyItemBackend;
import com.termux.app.launcher.model.PinnedAppItem;
import com.termux.app.launcher.model.PinnedFolderItem;
import com.termux.app.launcher.model.PinnedItem;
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
    private AppShelf shelf;
    private long t;

    @Before public void setUp() {
        LauncherAppDataProvider.resetForTest();
        ReflectionHelpers.setStaticField(LegacyItemBackend.class, "sDock", null);
        Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        FrameLayout root = new FrameLayout(activity);
        View tile = new View(activity);
        root.addView(tile, new FrameLayout.LayoutParams(48, 48, android.view.Gravity.BOTTOM));
        ControlBarView bar = new ControlBarView(activity, new ControlBarView.Listener() {
            @Override public void onMark(int index) { }
            @Override public void onTool(@NonNull ControlBarTool tool) { }
            @Override public void onPinnedApp(int index) { }
        });
        root.addView(bar, new FrameLayout.LayoutParams(360, 120, android.view.Gravity.BOTTOM));
        activity.setContentView(root);
        idle(0);

        LauncherConfigRepository pins = LauncherConfigRepository.getInstance(activity);
        PinnedFolderItem folder = new PinnedFolderItem("tools", "Tools");
        folder.apps.add(new PinnedAppItem(LauncherEntries.terminal()));
        folder.apps.add(new PinnedAppItem(LauncherEntries.assistant()));
        pins.savePinnedItems(Collections.<PinnedItem>singletonList(folder));
        shelf = new AppShelf(tile);
        shelf.attach();
        shelf.setConfigRepository(pins);

        DeckCarry deck = new DeckCarry(bar, () -> { }, new LiftOverlay.Place() {
            @Nullable @Override public Rect onScreen() { return null; }
            @Override public void onTargets(boolean up) { targets.add(up ? "up" : "gone"); }
        });
        deck.setHost(new DeckHost() {
            @Override public void dismissAppMenu() { shelf.dismissContextPopups(); }
        });
        assertTrue(shelf.showDockFolderFor(tile, "tools", deck));
        idle(500);
        t = SystemClock.uptimeMillis();
    }

    @Test public void theFingerCarriesTheAppOutOfTheFolderUntilItLetsGo() {
        PopupWindow popup = ReflectionHelpers.getField(shelf, "folderPopupWindow");
        View panel = popup.getContentView();
        View icon = described(panel, "Terminal");
        assertNotNull("the folder shows its apps", icon);
        int[] at = new int[2];
        icon.getLocationOnScreen(at);
        float x = at[0] + icon.getWidth() / 2f;
        float y = at[1] + icon.getHeight() / 2f;
        panel.getLocationOnScreen(at);
        float outside = at[1] + panel.getHeight() + 40f;

        touch(icon, MotionEvent.ACTION_DOWN, x, y);
        assertTrue("a hold opens the app's menu", icon.performLongClick());
        // Past the lift distance the menu goes and the app is held; past the panel's edge it is out.
        touch(icon, MotionEvent.ACTION_MOVE, x + 60f, y);
        touch(icon, MotionEvent.ACTION_MOVE, x, outside);
        assertEquals(Collections.singletonList("up"), targets);
        // The finger is still in the popup's window: without it the touches would end here.
        assertTrue("the popup's window stays while its finger is down", popup.isShowing());
        assertTrue(IconCarry.inProgress());

        touch(icon, MotionEvent.ACTION_MOVE, x, outside + 20f);
        touch(icon, MotionEvent.ACTION_UP, x, outside + 20f);
        idle(500);
        assertEquals("let go, nothing of the carry is left on screen", Arrays.asList("up", "gone"), targets);
        assertFalse(IconCarry.inProgress());
        assertFalse(popup.isShowing());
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
