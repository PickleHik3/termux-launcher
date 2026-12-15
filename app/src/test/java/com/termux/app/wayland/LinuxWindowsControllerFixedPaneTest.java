package com.termux.app.wayland;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotSame;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;
import static org.robolectric.Shadows.shadowOf;

import android.app.Application;
import android.content.ComponentName;
import android.graphics.SurfaceTexture;
import android.os.Binder;
import android.os.Build;
import android.os.Looper;
import android.os.SystemClock;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.TextureView;
import android.view.View;
import android.widget.FrameLayout;

import androidx.test.core.app.ApplicationProvider;

import com.termux.app.page.Page;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.lang.reflect.Array;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * A fixed-size Linux window in a tile (a pane of the tiling desktop) is shown at its own size,
 * centred, and scaled down only when it is bigger than the tile; a resizable one fills its tile.
 * Seen on pong with gtk3-demo's Entry Buffer, stretched over a 1036x1240 tile.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.P, application = Application.class)
public class LinuxWindowsControllerFixedPaneTest {

    private static final int FIXED_FLAGS = ILinuxWindows.WINDOW_CLASS_FIXED << ILinuxWindows.WINDOW_CLASS_SHIFT;
    private static final int DIALOG_FLAGS = ILinuxWindows.WINDOW_CLASS_DIALOG << ILinuxWindows.WINDOW_CLASS_SHIFT;
    private static final int TILE_W = 1036;
    private static final int TILE_H = 1240;

    private final Application app = ApplicationProvider.getApplicationContext();
    private LinuxWindowsController controller;
    private ILinuxWindowsCallback callback;
    private LinuxWindowPageView frame;
    /** Every configure the host was sent: id, width, height, scale. */
    private final List<Object[]> configures = new ArrayList<>();
    /** The last setVisible per window. */
    private final Map<Long, Boolean> visible = new HashMap<>();
    /** The windows that were sent a touch. */
    private final List<Long> touched = new ArrayList<>();
    /** Every window the host was told to focus, in order. */
    private final List<Long> focused = new ArrayList<>();
    /** The windows that were sent a key. */
    private final List<Long> keyed = new ArrayList<>();
    /** The views the phone keyboard was shown for. */
    private final List<View> phoneShown = new ArrayList<>();
    private final com.termux.app.page.PageHost pageHost = new com.termux.app.page.PageHost() {
        @Override public void fieldFocusChanged(Page pg, boolean focused) {}

        @Override public void showPhoneKeyboard(View view) {
            phoneShown.add(view);
        }
    };

    private static Object zero(Class<?> type) {
        return type.isPrimitive() && type != void.class ? Array.get(Array.newInstance(type, 1), 0) : null;
    }

    @Before
    public void attach() {
        Binder binder = new Binder();
        ILinuxWindows windows = (ILinuxWindows) Proxy.newProxyInstance(
            ILinuxWindows.class.getClassLoader(), new Class<?>[] {ILinuxWindows.class},
            (proxy, method, args) -> {
                if (method.getName().equals("addCallback")) callback = (ILinuxWindowsCallback) args[0];
                if (method.getName().equals("configure")) configures.add(args.clone());
                if (method.getName().equals("setVisible")) visible.put((Long) args[0], (Boolean) args[1]);
                if (method.getName().equals("touch")) touched.add((Long) args[0]);
                if (method.getName().equals("key")) keyed.add((Long) args[0]);
                if (method.getName().equals("setFocus")) focused.add((Long) args[0]);
                if (method.getName().equals("asBinder")) return binder;
                return zero(method.getReturnType());
            });
        binder.attachInterface(windows, ILinuxWindows.DESCRIPTOR);
        shadowOf(app).setComponentNameAndServiceForBindService(
            new ComponentName(app, LinuxWindowsService.class), binder);
        LinuxWindowsController.Host host = (LinuxWindowsController.Host) Proxy.newProxyInstance(
            LinuxWindowsController.Host.class.getClassLoader(),
            new Class<?>[] {LinuxWindowsController.Host.class}, (proxy, method, args) -> {
                if (method.getName().equals("iconLookup")) return LinuxWindowIcons.Lookup.NONE;
                if (method.getName().equals("pageHost")) return pageHost;
                return zero(method.getReturnType());
            });
        controller = new LinuxWindowsController(app, host);
        controller.start();
        idle();
        assertNotNull("the controller listens to the host", callback);
    }

    private void idle() {
        shadowOf(Looper.getMainLooper()).idle();
    }

    /** Opens window {@code id} with {@code flags} and takes it into a tile laid out at the tile's size. */
    private FrameLayout tileOf(long id, int flags) throws Exception {
        callback.onWindowCreated(id, "Entry Buffer", "gtk3-demo", 1234, flags, 0L);
        idle();
        frame = controller.takeIntoPane(id, true);
        assertNotNull(frame);
        layOut(frame);
        return frame.slot();
    }

    /** Opens Main window {@code id} in a split's tile, laid out, with the Terminal page shown. */
    private FrameLayout splitTileOf(long id) throws Exception {
        callback.onWindowCreated(id, "Demo", "gtk3-demo", 1234, 0, 0L);
        idle();
        controller.setTerminalShown(true);
        frame = controller.takeIntoPane(id, false);
        assertNotNull(frame);
        layOut(frame);
        return frame.slot();
    }

    private void layOut(View frame) {
        layOut(frame, TILE_W);
    }

    private void layOut(View frame, int width) {
        frame.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(TILE_H, View.MeasureSpec.EXACTLY));
        frame.layout(0, 0, width, TILE_H);
        idle();
    }

    /** The view drawn on top of {@code slot}: a dialog is added after its parent's. */
    private static View top(FrameLayout slot) {
        return slot.getChildAt(slot.getChildCount() - 1);
    }

    /** The texture of {@code v} became available, as the framework says once the view is drawn. */
    private static void textureCame(View v) {
        TextureView t = (TextureView) v;
        t.getSurfaceTextureListener().onSurfaceTextureAvailable(new SurfaceTexture(0), t.getWidth(), t.getHeight());
    }

    /** The last configure window {@code id} was sent: id, width, height, scale; null for none. */
    private Object[] lastConfigure(long id) {
        for (int i = configures.size() - 1; i >= 0; i--) {
            if ((Long) configures.get(i)[0] == id) return configures.get(i);
        }
        return null;
    }

    private float density() {
        return app.getResources().getDisplayMetrics().density;
    }

    private static FrameLayout.LayoutParams lp(FrameLayout slot) {
        return (FrameLayout.LayoutParams) slot.getChildAt(0).getLayoutParams();
    }

    @Test
    public void aFixedWindowInATileIsCentredAtItsOwnSize() throws Exception {
        FrameLayout slot = tileOf(5L, FIXED_FLAGS);
        callback.onWindowChanged(5L, "Entry Buffer", "gtk3-demo", 954, 396);
        idle();
        View v = slot.getChildAt(0);
        assertEquals(954, lp(slot).width);
        assertEquals(396, lp(slot).height);
        assertEquals(Gravity.CENTER, lp(slot).gravity);
        assertEquals(1f, v.getScaleX(), 0f);
        assertEquals(1f, v.getScaleY(), 0f);
    }

    @Test
    public void aFixedWindowBiggerThanItsTileIsScaledDownWhole() throws Exception {
        FrameLayout slot = tileOf(5L, FIXED_FLAGS);
        int w = slot.getWidth() * 2;
        callback.onWindowChanged(5L, "Entry Buffer", "gtk3-demo", w, 100);
        idle();
        View v = slot.getChildAt(0);
        assertEquals(w, lp(slot).width);
        assertEquals(0.5f, v.getScaleX(), 0.001f);
        assertEquals(0.5f, v.getScaleY(), 0.001f);
    }

    /**
     * gtk3-demo --run=entry_buffer on pong (12-04): the dialog of a window already in a tile is
     * drawn over it at its own size, centred, told to draw (the host draws only a visible window;
     * the Linux page is not in front under the tiling desktop) and takes touches.
     */
    @Test
    public void aDialogOverAParentInATileIsShownAtItsOwnSize() throws Exception {
        FrameLayout slot = splitTileOf(6L);
        View parentView = slot.getChildAt(0);
        callback.onWindowCreated(7L, "Entry Buffer", "gtk3-demo", 1234, DIALOG_FLAGS, 6L);
        idle();
        callback.onWindowChanged(7L, "Entry Buffer", "gtk3-demo", 600, 400);
        idle();
        assertEquals(2, slot.getChildCount());
        assertSame(parentView, slot.getChildAt(0));
        View dialog = top(slot);
        FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) dialog.getLayoutParams();
        assertEquals(600, lp.width);
        assertEquals(400, lp.height);
        assertEquals(Gravity.CENTER, lp.gravity);
        assertEquals(FrameLayout.LayoutParams.MATCH_PARENT, lp(slot).width);
        layOut(frame);
        textureCame(dialog);
        assertEquals(Boolean.TRUE, visible.get(7L));
        long now = SystemClock.uptimeMillis();
        MotionEvent down = MotionEvent.obtain(now, now, MotionEvent.ACTION_DOWN, 10f, 10f, 0);
        dialog.dispatchTouchEvent(down);
        down.recycle();
        assertTrue("the dialog takes the touch", touched.contains(7L));
    }

    /**
     * A dialog wider than its parent's tile but not taller: scaled down whole about its centre,
     * the same on both axes, its view kept at its drawn size; never squeezed on one axis.
     */
    @Test
    public void oversizedParentedDialogScalesUniformly() throws Exception {
        FrameLayout slot = splitTileOf(6L);
        callback.onWindowCreated(7L, "Entry Buffer", "gtk3-demo", 1234, DIALOG_FLAGS, 6L);
        idle();
        int w = slot.getWidth() * 2;
        callback.onWindowChanged(7L, "Entry Buffer", "gtk3-demo", w, 100);
        idle();
        View dialog = top(slot);
        FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) dialog.getLayoutParams();
        assertEquals(w, lp.width);
        assertEquals(100, lp.height);
        assertEquals(Gravity.CENTER, lp.gravity);
        assertEquals(0.5f, dialog.getScaleX(), 0.001f);
        assertEquals(0.5f, dialog.getScaleY(), 0.001f);
        // It is still told the width that fits, so a dialog that can resize needs no scaling.
        Object[] told = lastConfigure(7L);
        assertNotNull(told);
        assertEquals(slot.getWidth(), ((Integer) told[1]).intValue());
        assertEquals(100, ((Integer) told[2]).intValue());
    }

    /**
     * gtk3-demo's message box is a dialog of a demo window that is itself a dialog of the main
     * window. It shows in the main window's tile, above the first dialog; seen on a phone, it
     * waited for a place its parent never gets and stayed invisible while holding the input.
     */
    @Test
    public void aDialogOfADialogShowsInTheSameTile() throws Exception {
        FrameLayout slot = splitTileOf(6L);
        callback.onWindowCreated(7L, "Dialogs", "gtk3-demo", 1234, DIALOG_FLAGS, 6L);
        callback.onWindowChanged(7L, "Dialogs", "gtk3-demo", 300, 200);
        idle();
        View first = top(slot);
        callback.onWindowCreated(8L, "Information", "gtk3-demo", 1234, DIALOG_FLAGS, 7L);
        callback.onWindowChanged(8L, "Information", "gtk3-demo", 200, 100);
        idle();
        View second = top(slot);
        assertNotSame(first, second);
        assertNotNull(second.getParent());
        FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) second.getLayoutParams();
        assertEquals(200, lp.width);
        assertEquals(100, lp.height);
        // The first dialog closes: the second keeps its place over the main window.
        callback.onWindowDestroyed(7L);
        idle();
        assertSame(second, top(slot));
    }

    private static void tap(View v) {
        long now = SystemClock.uptimeMillis();
        MotionEvent down = MotionEvent.obtain(now, now, MotionEvent.ACTION_DOWN, 10f, 10f, 0);
        v.dispatchTouchEvent(down);
        down.recycle();
    }

    private long lastFocus() {
        return focused.isEmpty() ? 0L : focused.get(focused.size() - 1);
    }

    /** A dialog that opens over the window the user is in takes the keys; closing it gives them back. */
    @Test
    public void aDialogOverTheFocusedParentTakesFocusAndGivesItBack() throws Exception {
        FrameLayout slot = splitTileOf(6L);
        tap(slot.getChildAt(0));
        assertEquals(6L, lastFocus());
        callback.onWindowCreated(7L, "Message", "gtk3-demo", 1234, DIALOG_FLAGS, 6L);
        callback.onWindowChanged(7L, "Message", "gtk3-demo", 300, 200);
        idle();
        assertEquals(7L, lastFocus());
        callback.onWindowDestroyed(7L);
        idle();
        assertEquals(6L, lastFocus());
    }

    /** Opens dialog 7 over 6 at 300x200. */
    private void openDialog() throws Exception {
        callback.onWindowCreated(7L, "Message", "gtk3-demo", 1234, DIALOG_FLAGS, 6L);
        callback.onWindowChanged(7L, "Message", "gtk3-demo", 300, 200);
        idle();
    }

    /** The keys of a focused dialog in a pane go to the dialog, not the parent or nowhere. */
    @Test
    public void focusedDialogReceivesKeys() throws Exception {
        FrameLayout slot = splitTileOf(6L);
        tap(slot.getChildAt(0));
        openDialog();
        assertEquals(7L, lastFocus());
        android.view.KeyEvent down = new android.view.KeyEvent(
            android.view.KeyEvent.ACTION_DOWN, android.view.KeyEvent.KEYCODE_A);
        assertTrue(controller.hardwareKey(down));
        assertEquals(java.util.Collections.singletonList(7L), keyed);
    }

    /** Moving to a terminal takes the keys off the dialog, and its closing does not give them back. */
    @Test
    public void switchingToTerminalClearsDialogFocus() throws Exception {
        FrameLayout slot = splitTileOf(6L);
        tap(slot.getChildAt(0));
        openDialog();
        assertTrue(controller.setPaneFocus(0L));
        assertEquals(0L, lastFocus());
        int calls = focused.size();
        callback.onWindowDestroyed(7L);
        idle();
        assertEquals(calls, focused.size());
        assertEquals(0L, lastFocus());
    }

    /** The split activating a pane whose window has a dialog leaves the keys with the dialog. */
    @Test
    public void tappingInactivePaneWithDialogKeepsDialogFocused() throws Exception {
        controller.setPaneHost(new LinuxPaneHost() {
            @Override public void paneTouched(long id) {
                controller.setPaneFocus(id);
            }
        });
        FrameLayout slot = splitTileOf(6L);
        tap(slot.getChildAt(0));
        openDialog();
        callback.onWindowCreated(9L, "Other", "gtk3-demo", 1234, 0, 0L);
        idle();
        LinuxWindowPageView other = controller.takeIntoPane(9L, false);
        assertNotNull(other);
        layOut(other);
        tap(other.slot().getChildAt(0));
        assertEquals(9L, lastFocus());
        tap(slot.getChildAt(0));
        assertEquals(7L, lastFocus());
    }

    /** A dialog opened while its row window is off screen takes the keys when the window comes forward. */
    @Test
    public void returningToRowFocusesItsDialog() throws Exception {
        controller.frontChanged(true);
        callback.onWindowCreated(6L, "Demo", "gtk3-demo", 1234, 0, 0L);
        idle();
        openDialog();
        assertEquals(0L, lastFocus());
        controller.setNearFront(true);
        controller.bind(6L);
        idle();
        assertEquals(7L, lastFocus());
    }

    /** A dialog of a full-screen window cannot be seen, so it takes no keys from the window that is. */
    @Test
    public void fullscreenParentDoesNotFocusAnUnattachedDialog() throws Exception {
        callback.onWindowCreated(6L, "Demo", "gtk3-demo", 1234, 0, 0L);
        idle();
        controller.bind(6L);
        controller.setNearFront(true);
        controller.setInFront(true);
        controller.fullScreenWindow(6L);
        idle();
        openDialog();
        assertTrue("the window in view keeps the keys", !focused.contains(7L));
        // Coming to the front again does not send the keys to a dialog nobody can see.
        controller.frontChanged(true);
        assertTrue("an unattached dialog is no focus target", !focused.contains(7L));
        assertEquals(6L, lastFocus());
        // Leaving full screen shows the dialog, and it takes the keys the window held.
        assertTrue(controller.leaveFullscreen());
        idle();
        assertEquals(7L, lastFocus());
    }

    /** A dialog already holding the keys is covered when its parent goes full screen, and gets them back on leaving. */
    @Test
    public void fullscreenParentWithFocusedDialog() throws Exception {
        callback.onWindowCreated(6L, "Demo", "gtk3-demo", 1234, 0, 0L);
        idle();
        controller.bind(6L);
        controller.setNearFront(true);
        controller.setInFront(true);
        idle();
        openDialog();
        assertEquals(7L, lastFocus());
        controller.fullScreenWindow(6L);
        idle();
        assertEquals("keys go to the window in view", 6L, lastFocus());
        assertTrue(controller.leaveFullscreen());
        idle();
        assertEquals("the dialog is shown again and takes the keys", 7L, lastFocus());
    }

    /** A dialog opening in a split the Terminal page does not show, or in a hidden Float, takes no keys. */
    @Test
    public void dialogOpeningInHiddenPaneDoesNotTakeFocus() throws Exception {
        FrameLayout slot = splitTileOf(6L);
        tap(slot.getChildAt(0));
        assertEquals(6L, lastFocus());
        controller.setTerminalShown(false);
        openDialog();
        assertTrue("a hidden split's dialog takes no keys", !focused.contains(7L));
        callback.onWindowDestroyed(7L);
        callback.onWindowDestroyed(6L);
        idle();
        FrameLayout floatSlot = tileOf(8L, 0);
        tap(floatSlot.getChildAt(0));
        assertEquals(8L, lastFocus());
        callback.onWindowCreated(9L, "Message", "gtk3-demo", 1234, DIALOG_FLAGS, 8L);
        callback.onWindowChanged(9L, "Message", "gtk3-demo", 300, 200);
        idle();
        assertTrue("a hidden Float's dialog takes no keys", !focused.contains(9L));
    }

    /** A text field in a pane's dialog shows the phone keyboard on the pane, not the Linux page. */
    @Test
    public void paneDialogUsesPaneForPhoneIme() throws Exception {
        FrameLayout slot = splitTileOf(6L);
        android.app.Activity activity = org.robolectric.Robolectric.buildActivity(android.app.Activity.class)
            .setup().get();
        activity.setContentView(frame);
        layOut(frame);
        tap(slot.getChildAt(0));
        openDialog();
        callback.onTextInput(7L, true, 0, 0);
        idle();
        assertEquals(java.util.Collections.singletonList(frame), phoneShown);
    }

    /** Tapping the dialog itself tells the split its parent's pane became active. */
    @Test
    public void tappingDialogActivatesItsOwningPane() throws Exception {
        List<Long> touchedPanes = new ArrayList<>();
        controller.setPaneHost(new LinuxPaneHost() {
            @Override public void paneTouched(long id) {
                touchedPanes.add(id);
            }
        });
        FrameLayout slot = splitTileOf(6L);
        tap(slot.getChildAt(0));
        openDialog();
        touchedPanes.clear();
        tap(top(slot));
        assertEquals(java.util.Collections.singletonList(6L), touchedPanes);
        assertEquals(7L, lastFocus());
    }

    /** A pane that is released or minimised takes the keys off its dialog, and the dialog's closing keeps them off. */
    @Test
    public void removingPaneClearsDialogFocus() throws Exception {
        for (boolean release : new boolean[] {true, false}) {
            focused.clear();
            FrameLayout slot = splitTileOf(6L);
            tap(slot.getChildAt(0));
            openDialog();
            assertEquals(7L, lastFocus());
            if (release) controller.releasePane(6L, false);
            else controller.minimisePaneWindow(6L);
            idle();
            assertEquals(0L, lastFocus());
            int calls = focused.size();
            callback.onWindowDestroyed(7L);
            callback.onWindowDestroyed(6L);
            idle();
            assertEquals(calls, focused.size());
        }
    }

    /** A dialog over a window the user is not in leaves the keys where they are. */
    @Test
    public void aDialogOverAnUnfocusedParentDoesNotTakeFocus() throws Exception {
        FrameLayout slot = splitTileOf(6L);
        callback.onWindowCreated(9L, "Other", "gtk3-demo", 1234, 0, 0L);
        idle();
        LinuxWindowPageView other = controller.takeIntoPane(9L, false);
        assertNotNull(other);
        layOut(other);
        tap(other.slot().getChildAt(0));
        assertEquals(9L, lastFocus());
        callback.onWindowCreated(7L, "Message", "gtk3-demo", 1234, DIALOG_FLAGS, 6L);
        idle();
        assertEquals(9L, lastFocus());
        // Closing it does not move the keys either.
        callback.onWindowDestroyed(7L);
        idle();
        assertEquals(9L, lastFocus());
    }

    /** A dialog of a dialog hands the keys to the first dialog when it closes, then to the window. */
    @Test
    public void closingADialogOfADialogFocusesTheFirstDialog() throws Exception {
        FrameLayout slot = splitTileOf(6L);
        tap(slot.getChildAt(0));
        callback.onWindowCreated(7L, "Dialogs", "gtk3-demo", 1234, DIALOG_FLAGS, 6L);
        callback.onWindowChanged(7L, "Dialogs", "gtk3-demo", 300, 200);
        idle();
        callback.onWindowCreated(8L, "Information", "gtk3-demo", 1234, DIALOG_FLAGS, 7L);
        callback.onWindowChanged(8L, "Information", "gtk3-demo", 200, 100);
        idle();
        assertEquals(8L, lastFocus());
        callback.onWindowDestroyed(8L);
        idle();
        assertEquals(7L, lastFocus());
        callback.onWindowDestroyed(7L);
        idle();
        assertEquals(6L, lastFocus());
    }

    /** A touch on the window under a dialog leaves the keys with the dialog. */
    @Test
    public void aTouchBesideADialogKeepsFocusOnTheDialog() throws Exception {
        FrameLayout slot = splitTileOf(6L);
        tap(slot.getChildAt(0));
        callback.onWindowCreated(7L, "Message", "gtk3-demo", 1234, DIALOG_FLAGS, 6L);
        callback.onWindowChanged(7L, "Message", "gtk3-demo", 300, 200);
        idle();
        tap(slot.getChildAt(0));
        assertEquals(7L, lastFocus());
    }

    /**
     * The launcher takes a new window into a tile a moment after it is announced: its dialog, and
     * a size it said before the tile was laid out, wait for the tile and appear in it.
     */
    @Test
    public void aDialogOfAParentNotYetInATileAppearsOnceTheTileIsLaidOut() throws Exception {
        callback.onWindowCreated(6L, "Demo", "gtk3-demo", 1234, 0, 0L);
        callback.onWindowCreated(7L, "Entry Buffer", "gtk3-demo", 1234, DIALOG_FLAGS, 6L);
        callback.onWindowChanged(7L, "Entry Buffer", "gtk3-demo", 600, 400);
        idle();
        controller.setTerminalShown(true);
        frame = controller.takeIntoPane(6L, false);
        assertNotNull(frame);
        idle();
        layOut(frame);
        FrameLayout slot = frame.slot();
        assertEquals(2, slot.getChildCount());
        FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) top(slot).getLayoutParams();
        assertEquals(600, lp.width);
        assertEquals(400, lp.height);
        layOut(frame);
        textureCame(top(slot));
        assertEquals(Boolean.TRUE, visible.get(7L));
    }

    /** A dialog whose parent is unknown opens over the page in front, at its own size, drawing. */
    @Test
    public void aParentlessDialogOpensOverThePageInFront() throws Exception {
        LinuxWindowPageView page = controller.page();
        layOut(page);
        callback.onWindowCreated(8L, "Entry Buffer", "gtk3-demo", 1234, DIALOG_FLAGS, 99L);
        idle();
        callback.onWindowChanged(8L, "Entry Buffer", "gtk3-demo", 600, 400);
        idle();
        assertEquals(Boolean.TRUE, visible.get(8L));
        View dialog = top(page.slot());
        assertNotNull(dialog);
        FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) dialog.getLayoutParams();
        assertEquals(600, lp.width);
        assertEquals(400, lp.height);
    }

    /** A dialog over a tile draws at the tile's scale, so its text matches its parent's. */
    @Test
    @Config(qualifiers = "xhdpi")
    public void parentedDialogUsesTileScale() throws Exception {
        FrameLayout slot = splitTileOf(6L);
        float tileScale = LinuxDisplayScale.windowScale(null, density(), slot.getWidth());
        float ownScale = LinuxDisplayScale.windowScale(null, density(), 600);
        assertNotEquals("the case needs widths at different stops", tileScale, ownScale, 0f);
        callback.onWindowCreated(7L, "Entry Buffer", "gtk3-demo", 1234, DIALOG_FLAGS, 6L);
        idle();
        callback.onWindowChanged(7L, "Entry Buffer", "gtk3-demo", 600, 400);
        idle();
        Object[] c = lastConfigure(7L);
        assertNotNull(c);
        assertEquals(600, c[1]);
        assertEquals(400, c[2]);
        assertEquals(tileScale, (Float) c[3], 0f);
    }

    /**
     * The tile crosses to a higher scale stop with room to spare: the dialog is told the same
     * logical size at the new scale (its pixels grow with it), never fewer pixels that the host
     * would divide into a smaller logical size.
     */
    @Test
    @Config(qualifiers = "xhdpi")
    public void parentedDialogKeepsLogicalSizeWhenTileScaleIncreases() throws Exception {
        FrameLayout slot = splitTileOf(6L);
        callback.onWindowCreated(7L, "Entry Buffer", "gtk3-demo", 1234, DIALOG_FLAGS, 6L);
        idle();
        callback.onWindowChanged(7L, "Entry Buffer", "gtk3-demo", 600, 400);
        idle();
        float before = LinuxDisplayScale.windowScale(null, density(), slot.getWidth());
        Object[] c = lastConfigure(7L);
        assertNotNull(c);
        assertEquals(before, (Float) c[3], 0f);
        layOut(frame, 1600);
        float after = LinuxDisplayScale.windowScale(null, density(), slot.getWidth());
        assertTrue("the case needs the tile to cross to a higher stop", after > before);
        c = lastConfigure(7L);
        assertEquals(after, (Float) c[3], 0f);
        double logicalBefore = 600 / before;
        assertTrue("sent " + c[1] + "px at " + after + " must hold " + logicalBefore + " logical",
            ((Integer) c[1]) / after >= logicalBefore - 1);
        assertTrue(((Integer) c[1]) <= slot.getWidth());
    }

    /**
     * Only the tile changes size and crosses a scale stop: the Fixed window is told the new scale
     * at its unchanged drawn size; the same layout again sends nothing.
     */
    @Test
    @Config(qualifiers = "xhdpi")
    public void fixedWindowReconfiguresWhenTileCrossesScaleStop() throws Exception {
        FrameLayout slot = tileOf(5L, FIXED_FLAGS);
        callback.onWindowChanged(5L, "Entry Buffer", "gtk3-demo", 954, 396);
        idle();
        float before = LinuxDisplayScale.windowScale(null, density(), slot.getWidth());
        Object[] c = lastConfigure(5L);
        assertNotNull(c);
        assertEquals(before, (Float) c[3], 0f);
        layOut(frame, 1600);
        float after = LinuxDisplayScale.windowScale(null, density(), slot.getWidth());
        assertNotEquals("the case needs the tile to cross a stop", before, after, 0f);
        c = lastConfigure(5L);
        assertEquals(954, c[1]);
        assertEquals(396, c[2]);
        assertEquals(after, (Float) c[3], 0f);
        int sent = configures.size();
        layOut(frame, 1600);
        callback.onWindowChanged(5L, "Entry Buffer", "gtk3-demo", 954, 396);
        idle();
        assertEquals(sent, configures.size());
    }

    /** What must not change: a resizable window fills its tile whatever it drew. */
    @Test
    public void aMainWindowInATileFillsIt() throws Exception {
        FrameLayout slot = tileOf(6L, 0);
        callback.onWindowChanged(6L, "Demo", "gtk3-demo", 954, 396);
        idle();
        assertEquals(FrameLayout.LayoutParams.MATCH_PARENT, lp(slot).width);
        assertEquals(FrameLayout.LayoutParams.MATCH_PARENT, lp(slot).height);
        assertEquals(1f, slot.getChildAt(0).getScaleX(), 0f);
    }
}
