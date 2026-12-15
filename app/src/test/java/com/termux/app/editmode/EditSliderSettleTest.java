package com.termux.app.editmode;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.app.Application;
import android.content.Context;
import android.graphics.Bitmap;
import android.os.Build;
import android.os.Looper;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.SeekBar;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.R;
import com.termux.app.editmode.EditModeController.Card;
import com.termux.app.look.MemoryLookStore;
import com.termux.app.look.StoredTrmxLookStore;
import com.termux.app.look.TrmxBlurStops;
import com.termux.app.look.TrmxLookStore;
import com.termux.app.look.TrmxProperty;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;

import java.time.Duration;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * A drag's costly effect waits for a pause through the real controller: a burst of Blur ticks
 * causes one look write (one bake's worth of fan-out) and a burst of Margin ticks one layout-
 * affecting write; the lift leaves the same stored value and one Undo step per drag.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.P, application = Application.class, qualifiers = "w360dp-h740dp")
@org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE)
public class EditSliderSettleTest {

    private interface TestHost extends EditModeController.PanesHost, EditModeController.LooksHost { }

    private EditModeController controller;
    private FrameLayout layer;
    private TrmxLookStore looks;
    private final Map<String, Object> keyed = new HashMap<>();
    /** Writes the Workspace keyed settings heard: each is a layout pass and a terminal room in the app. */
    private final Map<String, Integer> keyedWrites = new HashMap<>();
    /** Look store notifications: each reaches every glass surface in the app. */
    private int lookWrites;

    private final EditSession.Keyed panes = new EditSession.Keyed() {
        @Nullable @Override public Object get(@NonNull String key) { return keyed.get(key); }

        @Override public void set(@NonNull String key, @NonNull Object value) {
            keyed.put(key, value);
            keyedWrites.merge(key, 1, Integer::sum);
        }
    };

    @Before public void setUp() {
        Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        activity.setTheme(com.google.android.material.R.style.Theme_MaterialComponents_DayNight);
        layer = new FrameLayout(activity);
        activity.setContentView(layer);
        looks = new StoredTrmxLookStore(new MemoryLookStore());
        looks.addListener(() -> lookWrites++);
        keyed.put(EditSession.Keyed.MARGIN, 8);
        keyed.put(EditSession.Keyed.UNFOCUSED_DIM, 0);
        keyed.put(EditSession.Keyed.RIM_COLOUR, "accent");
        keyed.put(EditSession.Keyed.CONTRAST, "default");
        keyed.put(EditSession.Keyed.EFFECT, "none");
        keyed.put(EditSession.Keyed.FONT, "");
        keyed.put(EditSession.Keyed.CURSOR_TRAIL, "off:comet");
        keyed.put(EditSession.Keyed.ICON_SIZE, "m");
        keyed.put(EditSession.Keyed.MONOCHROME, EditSession.OFF);
        keyed.put(EditSession.Keyed.LABELS_SHOWN, EditSession.ON);
        Bitmap frame = Bitmap.createBitmap(18, 36, Bitmap.Config.ARGB_8888);
        controller = new EditModeController(new TestHost() {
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
            @Override public void onWallpaperTap(@Nullable Runnable tap) { }
            @Nullable @Override public LegibilityMeter.Reading legibility() { return null; }
            @Override public void onLeft() { }
            @Nullable @Override public EditSession.Bar bar() { return null; }
            @Nullable @Override public View barView() { return null; }
            @Override public boolean raiseBar() { return false; }
            @Override public void lowerBar() { }
            @Override public void onBarTap(@Nullable Runnable tap) { }
            @Nullable @Override public EditSession.Keyed panes() { return panes; }
            @Override public void onPaneTap(@Nullable Runnable tap) { }
            @NonNull @Override public List<String[]> installedFonts() { return Collections.emptyList(); }
            @Override public void openFonts() { }
            @Nullable @Override public Bitmap wallpaperFrame() { return frame; }
            @Override public void openSettings() { }
            @Override public boolean refractionTunable() { return false; }
            @Override public boolean terminalGlassOn() { return true; }
        });
    }

    private void idle() {
        int width = Math.round(360 * layer.getResources().getDisplayMetrics().density);
        int height = Math.round(740 * layer.getResources().getDisplayMetrics().density);
        layer.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY));
        layer.layout(0, 0, width, height);
        Shadows.shadowOf(Looper.getMainLooper()).idle();
    }

    private void pause(long ms) {
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(ms));
    }

    @Nullable
    private static SeekBar bar(@NonNull View view, @NonNull String description) {
        if (view instanceof SeekBar && view.isShown()
                && description.contentEquals(view.getContentDescription() == null ? ""
                    : view.getContentDescription())) {
            return (SeekBar) view;
        }
        if (!(view instanceof ViewGroup)) return null;
        ViewGroup group = (ViewGroup) view;
        for (int i = 0; i < group.getChildCount(); i++) {
            SeekBar found = bar(group.getChildAt(i), description);
            if (found != null) return found;
        }
        return null;
    }

    private void shapeTab() {
        controller.open(Card.GLOBAL);
        idle();
        for (View view : allViews(layer)) {
            if (view.isShown() && view.isClickable() && view instanceof android.widget.TextView
                && layer.getContext().getString(R.string.edit_mode_tab_shape)
                    .contentEquals(((android.widget.TextView) view).getText())) {
                view.performClick();
                idle();
                return;
            }
        }
    }

    private static java.util.List<View> allViews(@NonNull View root) {
        java.util.List<View> out = new java.util.ArrayList<>();
        out.add(root);
        if (root instanceof ViewGroup) {
            for (int i = 0; i < ((ViewGroup) root).getChildCount(); i++) {
                out.addAll(allViews(((ViewGroup) root).getChildAt(i)));
            }
        }
        return out;
    }

    @Test public void aBurstOfMarginTicksWritesOnceAtThePauseAndTheLiftKeepsOneStep() {
        shapeTab();
        SeekBar margin = bar(layer, layer.getContext().getString(R.string.edit_mode_margin));
        assertNotNull(margin);
        int stepsBefore = controller.journalSize();
        SeekBar.OnSeekBarChangeListener drag = Shadows.shadowOf(margin).getOnSeekBarChangeListener();
        drag.onStartTrackingTouch(margin);
        for (int progress = 9; progress <= 20; progress++) {
            drag.onProgressChanged(margin, progress, true);
            pause(16);
        }
        assertEquals("no tick wrote while the finger kept moving", 0,
            keyedWrites.getOrDefault(EditSession.Keyed.MARGIN, 0).intValue());
        assertEquals("the store still holds the start", 8, keyed.get(EditSession.Keyed.MARGIN));
        pause(SliderSettlePolicy.DELAY_MS);
        assertEquals("the pause wrote once, the last value", 1,
            keyedWrites.get(EditSession.Keyed.MARGIN).intValue());
        assertEquals(20 + com.termux.app.controlbar.ControlBarPlacement.MIN_MARGIN_DP,
            ((Integer) keyed.get(EditSession.Keyed.MARGIN)).intValue());
        int held = (Integer) keyed.get(EditSession.Keyed.MARGIN);
        drag.onStopTrackingTouch(margin);
        assertEquals("the lift wrote nothing new", 1, keyedWrites.get(EditSession.Keyed.MARGIN).intValue());
        assertEquals("the stored value is the drag's last", held, keyed.get(EditSession.Keyed.MARGIN));
        assertEquals("one step per drag", stepsBefore + 1, controller.journalSize());
    }

    @Test public void liftBeforeThePauseWritesTheLastValueAtOnce() {
        shapeTab();
        SeekBar margin = bar(layer, layer.getContext().getString(R.string.edit_mode_margin));
        assertNotNull(margin);
        int stepsBefore = controller.journalSize();
        SeekBar.OnSeekBarChangeListener drag = Shadows.shadowOf(margin).getOnSeekBarChangeListener();
        drag.onStartTrackingTouch(margin);
        drag.onProgressChanged(margin, 12, true);
        drag.onProgressChanged(margin, 14, true);
        drag.onStopTrackingTouch(margin);
        assertEquals(1, keyedWrites.get(EditSession.Keyed.MARGIN).intValue());
        assertEquals(14 + com.termux.app.controlbar.ControlBarPlacement.MIN_MARGIN_DP,
            ((Integer) keyed.get(EditSession.Keyed.MARGIN)).intValue());
        pause(500);
        assertEquals("nothing fires after the lift", 1, keyedWrites.get(EditSession.Keyed.MARGIN).intValue());
        assertEquals(stepsBefore + 1, controller.journalSize());
    }

    @Test public void aBurstOfBlurTicksCausesOneLookWriteAndOneStep() {
        controller.open(Card.GLOBAL);
        idle();
        SeekBar blur = bar(layer, layer.getContext().getString(R.string.edit_mode_blur));
        assertNotNull(blur);
        SeekBar.OnSeekBarChangeListener drag = Shadows.shadowOf(blur).getOnSeekBarChangeListener();
        // A first key step (written at once) settles the Look's own first-write notifications.
        int beforeStep = lookWrites;
        drag.onProgressChanged(blur, TrmxBlurStops.TRACK_MAX / 2, true);
        int oneWrite = lookWrites - beforeStep;
        assertTrue("a key step writes", oneWrite >= 1);
        int stepsAfterKeyStep = controller.journalSize();
        int keyStepBlur = looks.global(TrmxProperty.BLUR);
        drag.onStartTrackingTouch(blur);
        int writesAtStart = lookWrites;
        for (int progress = 0; progress <= TrmxBlurStops.TRACK_MAX; progress += 4) {
            drag.onProgressChanged(blur, progress, true);
            pause(16);
        }
        assertEquals("a drag across every stop wrote nothing while it moved", writesAtStart, lookWrites);
        assertEquals("the store held the key step's radius until the pause", keyStepBlur,
            looks.global(TrmxProperty.BLUR));
        drag.onStopTrackingTouch(blur);
        int lastStop = TrmxBlurStops.dragged(TrmxBlurStops.TRACK_MAX);
        assertEquals("the lift leaves the last stop's radius", lastStop, looks.global(TrmxProperty.BLUR));
        assertEquals("the whole drag cost one look write", 1, lookWrites - writesAtStart);
        assertEquals("the drag is one step", stepsAfterKeyStep + 1, controller.journalSize());
    }

    @Test public void aKeyStepOnTheSliderWritesAtOnce() {
        shapeTab();
        SeekBar margin = bar(layer, layer.getContext().getString(R.string.edit_mode_margin));
        assertNotNull(margin);
        SeekBar.OnSeekBarChangeListener drag = Shadows.shadowOf(margin).getOnSeekBarChangeListener();
        drag.onProgressChanged(margin, 12, true);
        assertEquals("a key step is a whole step, with no pause", 1,
            keyedWrites.get(EditSession.Keyed.MARGIN).intValue());
    }

    @Test public void leavingEditModeMidDragWritesWhatWasHeldAndNothingFiresLater() {
        shapeTab();
        SeekBar margin = bar(layer, layer.getContext().getString(R.string.edit_mode_margin));
        assertNotNull(margin);
        SeekBar.OnSeekBarChangeListener drag = Shadows.shadowOf(margin).getOnSeekBarChangeListener();
        drag.onStartTrackingTouch(margin);
        drag.onProgressChanged(margin, 12, true);
        controller.leave();
        assertEquals("the visit's last value stays, as it did", 1,
            keyedWrites.get(EditSession.Keyed.MARGIN).intValue());
        pause(1000);
        assertEquals(1, keyedWrites.get(EditSession.Keyed.MARGIN).intValue());
    }
}
