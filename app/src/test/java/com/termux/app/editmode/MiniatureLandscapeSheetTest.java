package com.termux.app.editmode;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assume.assumeTrue;

import android.app.Activity;
import android.app.Application;
import android.content.Context;
import android.graphics.RectF;
import android.os.Build;
import android.os.SystemClock;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.LinearLayout;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.look.MemoryLookStore;
import com.termux.app.look.StoredTrmxLookStore;
import com.termux.app.look.TrmxLookStore;
import com.termux.app.place.BottomInsetFrameLayout;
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
import java.util.concurrent.TimeUnit;

/**
 * Landscape: the miniature stands at the left, and the selected card fills the height under the
 * strip, beside it.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.P, application = Application.class, qualifiers = "w891dp-h411dp")
public class MiniatureLandscapeSheetTest {

    private EditModeController controller;
    private BottomInsetFrameLayout shell;
    private FrameLayout layer;
    private boolean palette;
    private boolean keyboard;
    private boolean held;
    private boolean clockHere = true;
    private int keyboardLowered;

    @Before public void setUp() {
        Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        activity.setTheme(com.google.android.material.R.style.Theme_MaterialComponents_DayNight);
        FrameLayout root = new FrameLayout(activity);
        shell = new BottomInsetFrameLayout(activity);
        root.addView(shell, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT));
        layer = new FrameLayout(activity);
        root.addView(layer, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT));
        activity.setContentView(root);
        TrmxLookStore looks = new StoredTrmxLookStore(new MemoryLookStore());
        controller = new EditModeController(new Host() {
            @NonNull @Override public Context context() { return activity; }
            @Nullable @Override public ViewGroup editorLayer() { return layer; }
            @NonNull @Override public TrmxLookStore looks() { return looks; }
            @Nullable @Override public View keyboardView() { return null; }
            @Override public boolean isKeyboardShown() { return keyboard; }
            @Override public boolean showKeyboard() {
                keyboard = true;
                return true;
            }
            // The editor's claim ends; a keyboard the user had stays (as on the device).
            @Override public void hideKeyboard() {
                keyboardLowered++;
                keyboard = false;
            }
            @Override public void previewKeyboard(boolean shown) { keyboard = shown; }
            @Override public void holdDesktop(boolean hold) { held = hold; }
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
            @Nullable @Override public BottomInsetFrameLayout shell() { return shell; }
            @Override public boolean paletteShown() { return palette; }
            @Override public void showPalette(boolean show) { palette = show; }
        });
        // A widget on the desktop, in desktop coordinates (where it stands at full size).
        Thing clock = new Thing("widget:7", ThingIds.WIDGET, ThingIds.HOME, "Clock",
            () -> new Thing.Box(100, 300, 300, 500));
        controller.registerProvider(new ThingProvider() {
            @Nullable @Override public Thing hitTest(float x, float y) {
                Thing.Box box = clock.onScreen();
                return box != null && box.contains(x, y) ? clock : null;
            }
            @Override public void things(@NonNull List<Thing> out) { if (clockHere) out.add(clock); }
        });
    }

    private interface Host extends EditModeController.MiniatureHost { }

    private void openAndLayOut() {
        controller.open(null);
        ShadowLooper.idleMainLooper();
    }

    @Test public void theCardStandsBesideTheMiniatureWithItsOwnWidth() throws Exception {
        openAndLayOut();
        controller.select(ThingIds.GLOBAL);
        ShadowLooper.idleMainLooper();
        MiniatureGeometry.Pose pose = controller.pose();
        assertNotNull(pose);
        assertTrue("a wide window", pose.paneLeft > layer.getWidth() / 4);
        java.lang.reflect.Method open = EditModeController.class.getDeclaredMethod("openCardView");
        open.setAccessible(true);
        View card = (View) open.invoke(controller);
        assertNotNull("a card is up", card);
        FrameLayout.LayoutParams params = (FrameLayout.LayoutParams) card.getLayoutParams();
        assertEquals("it starts at the pane", pose.paneLeft, params.leftMargin);
        assertTrue("it reaches the right edge, not as far in as it starts: " + params.rightMargin,
            params.rightMargin < layer.getWidth() / 4);
    }

    /** The ground covers the screen under the system's bars too: no strip of the desktop shows at an edge. */
    @Test public void theGroundReachesUnderTheSystemBars() {
        FrameLayout overlay = new FrameLayout(androidx.test.core.app.ApplicationProvider.getApplicationContext());
        MiniatureStage stage = new MiniatureStage(overlay.getContext());
        overlay.addView(stage);
        // What the overlay keeps its other views out of: the bars.
        overlay.setPadding(30, 0, 40, 20);
        overlay.measure(View.MeasureSpec.makeMeasureSpec(800, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(400, View.MeasureSpec.EXACTLY));
        overlay.layout(0, 0, 800, 400);
        assertEquals(0f, stage.getX(), 0f);
        assertEquals(800, stage.getWidth());
        assertEquals(400, stage.getHeight());
    }
}
