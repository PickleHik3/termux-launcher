package com.termux.app.launcher.widget;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.os.Build;
import android.os.SystemClock;
import android.os.UserHandle;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;

import androidx.annotation.NonNull;

import com.termux.app.launcher.folder.FolderRenameTitleView;
import com.termux.app.launcher.model.AppRef;
import com.termux.app.launcher.popup.AnchoredMenuTheme;
import com.termux.app.launcher.widget.LauncherWidgetRecord.FolderApp;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowLooper;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;

/**
 * An app held in an open Home folder: moved inside the panel it takes the slot under the finger
 * and the order is handed over on release; moved off the panel it is handed to Home's drag, the
 * popup hides and goes when the finger lifts.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.S, application = android.app.Application.class)
public class HomeFolderPopupDragTest {
    private static final int FOLDER_ID = -9;

    private static final AnchoredMenuTheme THEME = new AnchoredMenuTheme() {
        @Override public int textColor() { return 0xFFFFFFFF; }
        @Override public int selectedTextColor() { return 0xFFFFFFFF; }
        @Override public int opacityPercent() { return 85; }
        @Override public boolean blurEnabled() { return false; }
        @Override public int blurRadiusDp() { return 0; }
    };

    /** What the popup asked of Home. */
    private static final class Calls implements HomeFolderPopup.Callbacks {
        final List<String> moves = new ArrayList<>();
        String draggedOut;
        int outMoves;
        Boolean outEnd;
        boolean acceptOut = true;

        @Override public void onRemoveFromFolder(int folderId, @NonNull String stableId) { }
        @Override public void onBeginRename(int folderId, @NonNull String name,
                                            @NonNull FolderRenameTitleView title) { }
        @Override public void onPopupDismissed() { }
        @Override public boolean onMoveInFolder(int folderId, @NonNull String stableId,
                                                int toIndex) {
            moves.add(stableId + "@" + toIndex);
            return true;
        }
        @Override public boolean onDragOut(int folderId, @NonNull String stableId,
                                           @NonNull View cell, float rawX, float rawY) {
            if (!acceptOut) return false;
            draggedOut = stableId;
            return true;
        }
        @Override public void onDragOutMove(float rawX, float rawY) { outMoves++; }
        @Override public void onDragOutEnd(boolean canceled) { outEnd = canceled; }
        @Override public boolean reducedMotion() { return true; }
    }

    private FrameLayout pane;
    private HomeFolderPopup popup;
    private final Calls calls = new Calls();
    private final List<FolderApp> apps = new ArrayList<>();

    private static FolderApp app(String name) {
        return new FolderApp(new AppRef("com." + name, "com." + name + ".Main"), name);
    }

    @Before public void setUp() {
        Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        pane = new FrameLayout(activity);
        View anchor = new View(activity);
        FrameLayout.LayoutParams anchorParams = new FrameLayout.LayoutParams(200, 200);
        anchorParams.leftMargin = 440;
        anchorParams.topMargin = 1400;
        pane.addView(anchor, anchorParams);
        activity.setContentView(pane, new ViewGroup.LayoutParams(1080, 1920));
        layOut();
        HomeAppIconFactory icons = new HomeAppIconFactory(activity,
            new HomeAppIconFactory.Listener() {
                @Override public void onUnavailableAppTapped(int id) { }
                @Override public void onFolderTapped(int id, @NonNull View anchor) { }
                @Override public void onPackageRemoved(@NonNull String packageName,
                                                       @NonNull UserHandle user) { }
            });
        popup = new HomeFolderPopup(pane, THEME, icons, calls);
        for (String name : new String[] {"Maps", "Clock", "Mail", "Notes"}) apps.add(app(name));
        popup.show(LauncherWidgetRecord.folder(FOLDER_ID, "Tools", apps,
            new WidgetCellRect(0, 0, 1, 1), 0), anchor);
        layOut();
        // The panel's grow out of its folder plays out before any finger arrives.
        ShadowLooper.idleMainLooper(1, TimeUnit.SECONDS);
        layOut();
    }

    private void layOut() {
        pane.measure(View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(1920, View.MeasureSpec.EXACTLY));
        pane.layout(0, 0, 1080, 1920);
    }

    private static float[] centre(View view) {
        int[] at = new int[2];
        view.getLocationOnScreen(at);
        return new float[] {at[0] + view.getWidth() / 2f, at[1] + view.getHeight() / 2f};
    }

    private static void touch(View view, int action, float rawX, float rawY) {
        long now = SystemClock.uptimeMillis();
        MotionEvent event = MotionEvent.obtain(now, now, action, rawX, rawY, 0);
        view.dispatchTouchEvent(event);
        event.recycle();
    }

    /** Presses {@code cell} and holds it until the long press lifts its app. */
    private static float[] hold(View cell) {
        float[] at = centre(cell);
        touch(cell, MotionEvent.ACTION_DOWN, at[0], at[1]);
        assertTrue(cell.performLongClick());
        return at;
    }

    @Test public void movingInsideThePanelTakesTheSlotAndKeepsItOnRelease() {
        assertTrue(popup.isShowing());
        View maps = popup.cellAt(0);
        View mail = popup.cellAt(2);
        assertNotNull(maps);
        assertNotNull(mail);
        hold(maps);
        float[] to = centre(mail);
        touch(maps, MotionEvent.ACTION_MOVE, to[0], to[1]);
        assertEquals("Clock", popup.shownOrder().get(0).label);
        assertEquals("Maps", popup.shownOrder().get(2).label);
        assertTrue("the others are not asked to move yet", calls.moves.isEmpty());
        touch(maps, MotionEvent.ACTION_UP, to[0], to[1]);
        assertEquals(1, calls.moves.size());
        assertEquals(apps.get(0).stableId() + "@2", calls.moves.get(0));
        assertFalse(popup.isDragging());
        assertTrue(popup.isShowing());
        assertNull(calls.draggedOut);
    }

    @Test public void aCancelledMovePutsTheOrderBack() {
        View maps = popup.cellAt(0);
        hold(maps);
        float[] to = centre(popup.cellAt(3));
        touch(maps, MotionEvent.ACTION_MOVE, to[0], to[1]);
        touch(maps, MotionEvent.ACTION_CANCEL, to[0], to[1]);
        assertEquals("Maps", popup.shownOrder().get(0).label);
        assertTrue(calls.moves.isEmpty());
    }

    @Test public void leavingThePanelHandsTheAppToHomeAndClosesOnRelease() {
        View clock = popup.cellAt(1);
        hold(clock);
        touch(clock, MotionEvent.ACTION_MOVE, 40f, 60f);
        assertEquals(apps.get(1).stableId(), calls.draggedOut);
        assertTrue("the finger still has its cell", popup.isDragging());
        touch(clock, MotionEvent.ACTION_MOVE, 60f, 80f);
        assertEquals(1, calls.outMoves);
        touch(clock, MotionEvent.ACTION_UP, 60f, 80f);
        assertEquals(Boolean.FALSE, calls.outEnd);
        assertFalse(popup.isShowing());
        assertTrue("nothing moved inside the folder", calls.moves.isEmpty());
        ShadowLooper.idleMainLooper();
    }

    @Test public void dismissingWhileCarriedOutEndsHomesDragAsCancelled() {
        View clock = popup.cellAt(1);
        hold(clock);
        touch(clock, MotionEvent.ACTION_MOVE, 40f, 60f);
        popup.dismiss();
        assertEquals(Boolean.TRUE, calls.outEnd);
        assertFalse(popup.isShowing());
    }

    @Test public void homeRefusingTheAppKeepsItHeldInTheFolder() {
        calls.acceptOut = false;
        View clock = popup.cellAt(1);
        hold(clock);
        touch(clock, MotionEvent.ACTION_MOVE, 40f, 60f);
        assertNull(calls.draggedOut);
        assertTrue(popup.isShowing());
        touch(clock, MotionEvent.ACTION_UP, 40f, 60f);
        assertNull(calls.outEnd);
        assertEquals("it stays at the nearest slot", 1, calls.moves.size());
        assertEquals(apps.get(1).stableId() + "@0", calls.moves.get(0));
    }
}
