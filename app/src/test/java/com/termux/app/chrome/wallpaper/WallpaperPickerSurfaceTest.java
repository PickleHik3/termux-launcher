package com.termux.app.chrome.wallpaper;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.Dialog;
import android.content.Context;
import android.content.DialogInterface;
import android.os.Build;
import android.os.Looper;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.R;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowDialog;

import java.time.Duration;
import java.util.function.Consumer;

/**
 * The first launch's wallpaper picker: Done applies and closes, Back goes up a level, then asks
 * about a pending choice, then closes, and a relaunch brings it back where it stood. However it
 * goes, whoever opened it is told once, so the first launch always comes back.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.P, application = android.app.Application.class)
public class WallpaperPickerSurfaceTest {

    private Activity activity;
    private FakeHost host;
    private WallpaperPickerSurface picker;

    @Before public void setUp() {
        activity = Robolectric.buildActivity(Activity.class).setup().get();
        activity.setTheme(R.style.Theme_TermuxActivity_DayNight_NoActionBar);
        activity.setContentView(new FrameLayout(activity), new ViewGroup.LayoutParams(1080, 2000));
        host = new FakeHost();
        picker = new WallpaperPickerSurface(host);
    }

    @Test public void doneAppliesTheChoiceAndRidesThePickerDown() {
        open();
        host.page.pending = true;
        host.navigator.done();
        assertTrue("it stays up while the wallpaper is set", picker.isOpen());
        assertTrue("and Back waits for it", picker.onBack());
        assertNull(ShadowDialog.getLatestDialog());

        View view = view();
        host.page.applied.run();
        assertFalse(picker.isOpen());
        assertEquals(1, host.closes);
        assertFalse("the page is still on its way down", host.page.released);
        boolean[] touched = {false};
        host.page.root.setOnTouchListener((v, e) -> touched[0] = true);
        assertTrue(view.dispatchTouchEvent(MotionEvent.obtain(0, 0, MotionEvent.ACTION_DOWN, 10, 10, 0)));
        assertFalse("nothing on a leaving picker answers a touch", touched[0]);

        idle(3000);
        assertNull(view.getParent());
        assertTrue(host.page.released);
        assertEquals("told once", 1, host.closes);
    }

    @Test public void aFailedApplyLeavesThePickerUp() {
        open();
        host.page.pending = true;
        host.navigator.done();
        host.page.failed.run();
        assertTrue(picker.isOpen());
        host.page.pending = false;
        host.navigator.done();
        assertFalse("Done works again", picker.isOpen());
    }

    @Test public void backGoesUpALevelThenAsksThenLeaves() {
        open();
        host.page.levels = 1;
        assertTrue(picker.onBack());
        assertTrue(picker.isOpen());

        host.page.pending = true;
        picker.onBack();
        button(DialogInterface.BUTTON_NEUTRAL);
        assertTrue("Keep editing", picker.isOpen());

        picker.onBack();
        button(DialogInterface.BUTTON_NEGATIVE);
        assertFalse("Discard leaves", picker.isOpen());
        assertNull("and applies nothing", host.page.applied);
        assertEquals(1, host.closes);
        assertTrue("told only once what was tried is undone", host.undoneWhenTold);
        assertFalse("a Back with no picker is someone else's", picker.onBack());
    }

    @Test public void savingOnTheWayOutAppliesFirst() {
        open();
        host.page.pending = true;
        int[] left = {0};
        picker.askBeforeLeaving(() -> left[0]++, () -> left[0] = -100);
        button(DialogInterface.BUTTON_POSITIVE);
        assertEquals(0, left[0]);
        host.page.applied.run();
        idle(100);
        assertEquals("Home goes on once the wallpaper is set", 1, left[0]);
    }

    @Test public void aRelaunchBringsThePickerBackWhereItStood() {
        open();
        host.page.side = "LIVE";
        host.page.scrollY = 40;
        WallpaperPickerSurface.Carried carried = picker.carry();
        FakePage old = host.page;
        picker.onHostDestroyed();
        assertTrue(old.released);
        assertEquals("the next activity carries on: nothing has closed", 0, host.closes);

        WallpaperPickerSurface next = new WallpaperPickerSurface(host);
        int[] shown = {0};
        assertNotNull(carried);
        assertTrue(next.reopen(carried, () -> shown[0]++));
        idle(0);
        assertEquals("LIVE", host.page.side);
        assertEquals(40, host.page.scrollY);
        assertEquals("up at once, nothing rising", 0f, host.page.root.getTranslationY(), 0f);
        assertEquals("the window may draw", 1, shown[0]);
    }

    @Test public void aReopenThatClosesFirstStillLetsTheWindowDraw() {
        host.hold = true;
        int[] shown = {0};
        assertTrue(picker.reopen(new WallpaperPickerSurface.Carried("PHOTO", 0, 0), () -> shown[0]++));
        picker.closeNow();
        assertEquals(1, shown[0]);
        host.answer();
        assertTrue("a page built for a picker that is gone lets go", host.page.released);
    }

    @Test public void aPageThatNeverSaysItIsReadyStillComesUp() {
        host.ready = false;
        picker.open();
        assertEquals(View.INVISIBLE, host.page.root.getVisibility());
        idle(WallpaperPickerSurface.READY_WAIT_MS + 1000);
        assertEquals(View.VISIBLE, host.page.root.getVisibility());
        assertEquals(0f, host.page.root.getTranslationY(), 0f);
    }

    @Test public void anApplyOutlivesTheActivityThatStartedIt() {
        open();
        host.page.pending = true;
        host.navigator.done();
        assertNull("Done was pressed: the next activity does not open it again", picker.carry());
        picker.onHostDestroyed();
        assertFalse("the lock screen's half may still be on its way", host.page.released);
        host.page.applied.run();
        assertTrue(host.page.released);
        assertEquals(0, host.closes);
    }

    @Test public void androidsStatusIconsReadOnThePickerAndGoBackWithIt() {
        assertEquals("a wallpaper under them", 0, host.underStatusBar);
        open();
        assertTrue("the picker's light ground",
            androidx.core.graphics.ColorUtils.calculateLuminance(host.underStatusBar) > 0.5);
        picker.closeNow();
        assertEquals(0, host.underStatusBar);
    }

    private void open() {
        picker.open();
        idle(3000);
        assertEquals(View.VISIBLE, host.page.root.getVisibility());
    }

    private View view() {
        View view = activity.findViewById(R.id.wallpaper_picker_surface);
        assertNotNull(view);
        return view;
    }

    private static void button(int which) {
        Dialog dialog = ShadowDialog.getLatestDialog();
        assertNotNull(dialog);
        if (dialog instanceof AlertDialog) ((AlertDialog) dialog).getButton(which).performClick();
        else ((androidx.appcompat.app.AlertDialog) dialog).getButton(which).performClick();
        idle(100);
    }

    private static void idle(long ms) {
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(ms));
    }

    private final class FakePage implements PickerPage {
        final View root = new View(activity);
        boolean pending;
        boolean undone;
        boolean released;
        int levels;
        String side = "PHOTO";
        int scrollY;
        @Nullable Runnable applied;
        @Nullable Runnable failed;

        @NonNull @Override public View root() { return root; }
        @Override public void onShown() { }
        @Override public void onHidden() { }
        @Override public void onLeaving() { undone = true; }
        @Override public void release() { released = true; }
        @Override public void whenReady(@NonNull Runnable ready) { if (host.ready) ready.run(); }
        @Override public boolean hasPendingChanges() { return pending; }
        @Override public boolean consumeBack() { return levels-- > 0; }
        @Override public String shownSide() { return side; }
        @Override public int sideScrollY() { return scrollY; }

        @Override public void restoreSide(@NonNull String to, int x, int y) {
            side = to;
            scrollY = y;
        }

        @Override public void commit(@NonNull Runnable done, @NonNull Runnable onFailed) {
            applied = done;
            failed = onFailed;
        }
    }

    private final class FakeHost implements WallpaperPickerSurface.Host {
        boolean ready = true;
        /** The build answers only on {@link #answer}. */
        boolean hold;
        int closes;
        int underStatusBar;
        boolean undoneWhenTold;
        FakePage page;
        PickerNavigator navigator;
        private Consumer<PickerPage> mReady;

        @NonNull @Override public Context context() { return activity; }
        @Override public ViewGroup content() { return activity.findViewById(android.R.id.content); }
        @Override public void holdPaneWall(boolean held) { }
        @Override public void groundUnderStatusBar(int ground) { underStatusBar = ground; }
        @Override public void onClosed() {
            closes++;
            undoneWhenTold = page != null && page.undone;
        }

        @Override public void build(@NonNull PickerNavigator to, @NonNull Consumer<PickerPage> built) {
            navigator = to;
            mReady = built;
            if (!hold) answer();
        }

        void answer() {
            page = new FakePage();
            mReady.accept(page);
        }
    }
}
