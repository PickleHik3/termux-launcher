package com.termux.app.editmode;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.app.Application;
import android.content.Context;
import android.os.Build;
import android.os.SystemClock;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.look.MemoryLookStore;
import com.termux.app.look.StoredTerlLookStore;
import com.termux.app.look.TerlLookStore;
import com.termux.app.things.Thing;
import com.termux.app.things.ThingIds;
import com.termux.app.things.ThingProvider;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowLooper;

import java.util.Collections;
import java.util.List;

/**
 * Edit mode's touch owner with a view under it (the wallpaper's crop): a two-finger gesture
 * begun on a thing goes to that view, which moves the picture, and no pinch opens the pages
 * view meanwhile; without such a view a pinch on a thing still opens it.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.P, application = Application.class, qualifiers = "w411dp-h891dp")
public class EditModeControllerTest {

    /** Stands for the crop's view: counts the two-finger gestures it gets and how far they spread. */
    private static final class TwoFingerView extends View {
        int downs;
        int seconds;
        float lastSpan;

        TwoFingerView(Context context) {
            super(context);
        }

        @Override public boolean onTouchEvent(MotionEvent event) {
            switch (event.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    downs++;
                    break;
                case MotionEvent.ACTION_POINTER_DOWN:
                    seconds++;
                    break;
                case MotionEvent.ACTION_MOVE:
                    if (event.getPointerCount() > 1) lastSpan = Math.abs(event.getX(0) - event.getX(1));
                    break;
                default:
            }
            return true;
        }
    }

    private EditModeController controller;
    private FrameLayout layer;
    private int pagesOpened;

    @Before public void setUp() {
        Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        activity.setTheme(com.google.android.material.R.style.Theme_MaterialComponents_DayNight);
        layer = new FrameLayout(activity);
        activity.setContentView(layer);
        TerlLookStore looks = new StoredTerlLookStore(new MemoryLookStore());
        controller = new EditModeController(new EditModeController.Host() {
            @NonNull @Override public Context context() { return activity; }
            @Nullable @Override public ViewGroup editorLayer() { return layer; }
            @NonNull @Override public TerlLookStore looks() { return looks; }
            @Nullable @Override public View keyboardView() { return null; }
            @Override public boolean isKeyboardShown() { return false; }
            @Override public boolean showKeyboard() { return false; }
            @Override public void hideKeyboard() { }
            @Nullable @Override public EditSession.Launcher launcher() { return null; }
            @NonNull @Override public List<com.termux.app.launcher.data.IconPackChoices.Entry> iconPacks() {
                return Collections.emptyList();
            }
            @Override public void warmIconPack(@NonNull String pack) { }
            @Nullable @Override public EditSession.Wallpaper wallpaper() { return null; }
            @Nullable @Override public EditSession.Home home() { return null; }
            @Override public void onWallpaperTap(@Nullable Runnable tap) { }
            @Nullable @Override public LegibilityMeter.Reading legibility() { return null; }
            @Override public void onLeft() { }
        });
        Thing clock = new Thing("widget:7", ThingIds.WIDGET, ThingIds.HOME, "Clock",
            () -> new Thing.Box(100, 100, 400, 300));
        controller.registerProvider(new ThingProvider() {
            @Nullable @Override public Thing hitTest(float x, float y) {
                return clock.onScreen().contains(x, y) ? clock : null;
            }
            @Override public void things(@NonNull List<Thing> out) { out.add(clock); }
        });
        controller.setPagesView(() -> pagesOpened++);
        controller.open(null);
        ShadowLooper.idleMainLooper();
    }

    /** Two fingers on the thing at (200, 200), spreading from 60 px to 160 px apart, then lifting. */
    private void pinchOnTheThing(@NonNull View touch, boolean closing) {
        long t = SystemClock.uptimeMillis();
        float near = 30f;
        float far = 80f;
        float from = closing ? far : near;
        float to = closing ? near : far;
        touch.dispatchTouchEvent(MotionEvent.obtain(t, t, MotionEvent.ACTION_DOWN, 200f - from, 200f, 0));
        touch.dispatchTouchEvent(two(t, t + 10, MotionEvent.ACTION_POINTER_DOWN | (1 << MotionEvent.ACTION_POINTER_INDEX_SHIFT),
            200f - from, 200f + from));
        for (int i = 1; i <= 5; i++) {
            float d = from + (to - from) * i / 5f;
            touch.dispatchTouchEvent(two(t, t + 10 + 16 * i, MotionEvent.ACTION_MOVE, 200f - d, 200f + d));
        }
        touch.dispatchTouchEvent(two(t, t + 200, MotionEvent.ACTION_POINTER_UP | (1 << MotionEvent.ACTION_POINTER_INDEX_SHIFT),
            200f - to, 200f + to));
        touch.dispatchTouchEvent(MotionEvent.obtain(t, t + 210, MotionEvent.ACTION_UP, 200f - to, 200f, 0));
    }

    @NonNull
    private static MotionEvent two(long down, long at, int action, float x0, float x1) {
        MotionEvent.PointerProperties[] props = new MotionEvent.PointerProperties[2];
        MotionEvent.PointerCoords[] coords = new MotionEvent.PointerCoords[2];
        for (int i = 0; i < 2; i++) {
            props[i] = new MotionEvent.PointerProperties();
            props[i].id = i;
            props[i].toolType = MotionEvent.TOOL_TYPE_FINGER;
            coords[i] = new MotionEvent.PointerCoords();
            coords[i].x = i == 0 ? x0 : x1;
            coords[i].y = 200f;
            coords[i].pressure = 1f;
            coords[i].size = 1f;
        }
        return MotionEvent.obtain(down, at, action, 2, props, coords, 0, 0, 1f, 1f, 0, 0, 0, 0);
    }

    @Test public void cropPinchOverThingDoesNotOpenPages() {
        View touch = controller.touchView();
        assertNotNull(touch);
        // Without a crop, a pinch in on a thing is the pages view's door.
        pinchOnTheThing(touch, true);
        assertEquals(1, pagesOpened);

        TwoFingerView crop = new TwoFingerView(layer.getContext());
        controller.setUnderTouch(crop);
        assertNotNull("the crop stands in edit mode's overlay", crop.getParent());
        pinchOnTheThing(touch, true);
        assertEquals("no pages view while the crop is on", 1, pagesOpened);
        assertEquals("the crop got the gesture from its first finger", 1, crop.downs);
        assertEquals(1, crop.seconds);
        assertNotEquals("and the fingers' travel moved the frame", 0f, crop.lastSpan, 0f);
        assertEquals(60f, crop.lastSpan, 0.5f);

        // The crop goes: the door is back.
        controller.setUnderTouch(null);
        pinchOnTheThing(touch, true);
        assertEquals(2, pagesOpened);
        assertFalse("the crop left the overlay", crop.getParent() != null);
    }

    /** A card opened from another card's door: Back goes up to that card, a mode it opened folds first. */
    @Test public void backGoesUpOneCardFromANestedCard() {
        final boolean[] mode = {true};
        Thing inner = new Thing("inner", "inner", ThingIds.HOME, "Inner", () -> null);
        controller.registerProvider(new ThingProvider() {
            @Nullable @Override public Thing hitTest(float x, float y) { return null; }
            @Override public void things(@NonNull List<Thing> out) { out.add(inner); }
            @Nullable @Override public String backTo(@NonNull Thing thing) {
                return "inner".equals(thing.id) ? "widget:7" : null;
            }
            @Override public boolean back() {
                if (!mode[0]) return false;
                mode[0] = false;
                return true;
            }
        });
        controller.select("inner");
        ShadowLooper.idleMainLooper();
        assertTrue(controller.onBack());
        assertEquals("the mode folds first", "inner", controller.selection().primary());
        assertTrue(controller.onBack());
        assertEquals("then up one card", "widget:7", controller.selection().primary());
    }
}
