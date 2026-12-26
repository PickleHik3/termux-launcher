package com.termux.app.launcher.drawer;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.app.Application;
import android.content.pm.ApplicationInfo;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.ColorDrawable;
import android.os.Build;
import android.os.SystemClock;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.PopupWindow;

import androidx.annotation.NonNull;

import com.termux.app.launcher.AppShelf;
import com.termux.app.launcher.model.AppRef;
import com.termux.app.launcher.model.LauncherAppEntry;
import com.termux.app.launcher.widget.HomeAppDrop;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.ConscryptMode;

import java.util.Arrays;

/** An app held among the search results and moved is picked up for Home, in every drawer view. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.P, application = Application.class)
@ConscryptMode(ConscryptMode.Mode.OFF)
public class AppDrawerSearchPickupTest {

    private static final class Home implements HomeAppDrop.Target {
        boolean takes = true;
        HomeAppDrop taken;
        @Override public boolean canTakeAppDrop() { return takes; }
        @Override public void onAppDropStarted(@NonNull HomeAppDrop drop, float x, float y) {
            taken = drop;
        }
    }

    /** Types "bet"; then with a finger holds the one result and moves, else long-clicks it as TalkBack does. */
    private static void liftResult(AppDrawerViewType type, Home home, boolean finger) {
        Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        FrameLayout root = new FrameLayout(activity);
        activity.setContentView(root);
        AppDrawerSearchController search = new AppDrawerSearchController();
        search.setHost(new AppDrawerSearchController.Host() {
            @Override public boolean isSearchActive() { return true; }
            @Override public void onSearchCommitRequested() {}
            @Override public void onSearchDismissRequested() {}
        });
        AppDrawerContentView content = new AppDrawerContentView(activity);
        root.addView(content, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT));
        content.setShelf(new AppShelf(root));
        content.setHomeAppDropTarget(home);
        content.setViewType(type);
        content.setInteractive(true);
        content.bind(null, search);
        search.setCatalogue(Arrays.asList(app("alpha", "Alpha"), app("beta", "Beta")));
        search.replaceQuery("bet", 3);
        root.measure(View.MeasureSpec.makeMeasureSpec(360, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(640, View.MeasureSpec.EXACTLY));
        root.layout(0, 0, 360, 640);

        View cell = cellNamed(content, "Beta");
        assertNotNull(type + " shows the result", cell);
        // Icons are rendered off the main thread; this one is in.
        ((AppDrawerAppCellView) cell).icon.setImageDrawable(new BitmapDrawable(
            activity.getResources(), Bitmap.createBitmap(48, 48, Bitmap.Config.ARGB_8888)));
        if (!finger) {
            cell.performLongClick();
            return;
        }
        int[] at = new int[2];
        cell.getLocationInWindow(at);
        float x = at[0] + cell.getWidth() / 2f;
        float y = at[1] + cell.getHeight() / 2f;
        long down = SystemClock.uptimeMillis();
        touch(root, down, MotionEvent.ACTION_DOWN, x, y);
        cell.performLongClick();
        touch(root, down, MotionEvent.ACTION_MOVE, x, y - 200f);
    }

    @Test public void aHeldResultThatMovesGoesToHomeInEveryView() {
        for (AppDrawerViewType type : new AppDrawerViewType[]{AppDrawerViewType.VERTICAL,
            AppDrawerViewType.HORIZONTAL, AppDrawerViewType.CATEGORIES}) {
            Home home = new Home();
            liftResult(type, home, true);
            assertNotNull(type + " lifts its result", home.taken);
            assertEquals("Beta", home.taken.label);
        }
    }

    /** A locked Home: the menu stays, and no drag starts that could only end in nothing. */
    @Test public void aHomeThatTakesNothingIsHandedNothing() {
        Home home = new Home();
        home.takes = false;
        liftResult(AppDrawerViewType.VERTICAL, home, true);
        assertNull(home.taken);
        assertTrue(menuIsUp());
    }

    @Test public void aLongClickWithNoFingerOpensTheMenu() {
        liftResult(AppDrawerViewType.VERTICAL, new Home(), false);
        assertTrue(menuIsUp());
    }

    private static boolean menuIsUp() {
        PopupWindow menu = Shadows.shadowOf((Application) RuntimeEnvironment.getApplication()).getLatestPopupWindow();
        return menu != null && menu.isShowing();
    }

    private static void touch(View root, long down, int action, float x, float y) {
        MotionEvent event = MotionEvent.obtain(down, SystemClock.uptimeMillis(), action, x, y, 0);
        root.dispatchTouchEvent(event);
        event.recycle();
    }

    private static View cellNamed(View view, String label) {
        if (view instanceof AppDrawerAppCellView && view.getVisibility() == View.VISIBLE
            && label.contentEquals(((AppDrawerAppCellView) view).label.getText())) return view;
        if (!(view instanceof ViewGroup)) return null;
        ViewGroup group = (ViewGroup) view;
        for (int i = 0; i < group.getChildCount(); i++) {
            View found = cellNamed(group.getChildAt(i), label);
            if (found != null) return found;
        }
        return null;
    }

    private static LauncherAppEntry app(String pkg, String label) {
        return new LauncherAppEntry(new AppRef("com.example." + pkg, "Main"), label,
            new ColorDrawable(Color.RED), false, ApplicationInfo.CATEGORY_PRODUCTIVITY, 0);
    }
}
