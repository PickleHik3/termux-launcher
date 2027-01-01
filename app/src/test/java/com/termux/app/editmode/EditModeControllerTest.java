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
import com.termux.app.look.StoredTrmxLookStore;
import com.termux.app.look.TrmxLookStore;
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
 * begun on a thing goes to that view, which moves the picture.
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

    @Before public void setUp() {
        Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        activity.setTheme(com.google.android.material.R.style.Theme_MaterialComponents_DayNight);
        layer = new FrameLayout(activity);
        activity.setContentView(layer);
        TrmxLookStore looks = new StoredTrmxLookStore(new MemoryLookStore());
        controller = new EditModeController(new EditModeController.Host() {
            @NonNull @Override public Context context() { return activity; }
            @Nullable @Override public ViewGroup editorLayer() { return layer; }
            @NonNull @Override public TrmxLookStore looks() { return looks; }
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

    @Test public void theCropGetsTwoFingersThatSetOffOnAThing() {
        View touch = controller.touchView();
        assertNotNull(touch);
        TwoFingerView crop = new TwoFingerView(layer.getContext());
        controller.setUnderTouch(crop);
        assertNotNull("the crop stands in edit mode's overlay", crop.getParent());
        pinchOnTheThing(touch, true);
        assertEquals("the crop got the gesture from its first finger", 1, crop.downs);
        assertEquals(1, crop.seconds);
        assertNotEquals("and the fingers' travel moved the frame", 0f, crop.lastSpan, 0f);
        assertEquals(60f, crop.lastSpan, 0.5f);

        // The crop goes, and gets nothing more.
        controller.setUnderTouch(null);
        pinchOnTheThing(touch, true);
        assertEquals(1, crop.downs);
        assertFalse("the crop left the overlay", crop.getParent() != null);
    }

    /** The window draws its first layout before the screen could be stood again: the sheet is in its place by then. */
    @Test public void theFirstLayoutHasTheSheetInItsPlace() {
        controller.leave();
        ShadowLooper.idleMainLooper();
        assertFalse(controller.isOpen());
        controller.open(null);
        ViewGroup overlay = (ViewGroup) layer.getChildAt(layer.getChildCount() - 1);
        int cards = 0;
        for (int i = 0; i < overlay.getChildCount(); i++) {
            View view = overlay.getChildAt(i);
            if (!(view instanceof android.widget.ScrollView) || view.getVisibility() != View.VISIBLE) continue;
            cards++;
            int top = ((FrameLayout.LayoutParams) view.getLayoutParams()).topMargin;
            assertTrue("the card stands in the lower part of the screen, not at " + top, top > layer.getHeight() / 3);
        }
        assertEquals("one card is up", 1, cards);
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
