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

import org.junit.After;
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
    /** What the legibility meter reads, or null for no meter. */
    @Nullable private LegibilityMeter.Reading reading;

    private final EditSession.Keyed panes = new EditSession.Keyed() {
        @Nullable @Override public Object get(@NonNull String key) { return keyed.get(key); }

        @Override public void set(@NonNull String key, @NonNull Object value) {
            keyed.put(key, value);
            keyedWrites.merge(key, 1, Integer::sum);
        }
    };

    @After public void resetPace() {
        SliderPacing.resetForTest();
    }

    @Before public void setUp() {
        // These tests are of a drag that waits for the pause: the phone is seeded weak.
        SliderPacing.seedForTest(true);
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
        controller = new EditModeController(new HostImpl(activity, frame));
    }

    /** The host over this test's stores; no place chips. */
    private class HostImpl implements TestHost {
        private final Activity activity;
        private final Bitmap frame;

        HostImpl(Activity activity, Bitmap frame) {
            this.activity = activity;
            this.frame = frame;
        }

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
        @Nullable @Override public LegibilityMeter.Reading legibility() { return reading; }
        @Override public void onLeft() { }
        @Nullable @Override public EditSession.Bar bar() { return null; }
        @Nullable @Override public View barView() { return null; }
        @Override public boolean raiseBar() { return false; }
        @Override public void lowerBar() { }
        @Nullable @Override public EditSession.Keyed panes() { return panes; }
        @NonNull @Override public List<String[]> installedFonts() { return Collections.emptyList(); }
        @Override public void openFonts() { }
        @Nullable @Override public Bitmap wallpaperFrame() { return frame; }
        @Override public void openSettings() { }
        @Override public boolean refractionTunable() { return false; }
    }

    /** The same, with a front place the test moves between Home (0) and a Workspace. */
    private final class PlaceHostImpl extends HostImpl implements EditModeController.PlaceHost {
        int front;

        PlaceHostImpl(Activity activity, Bitmap frame) {
            super(activity, frame);
        }

        @Override public int frontPlace() { return front; }
        @Override public int lastWorkspace() { return front > 0 ? front : 1; }
        @Override public int workspaceCount() { return 2; }
        @Override public boolean workspaceHolds(int number, boolean terminal) { return true; }
        @Override public boolean goToPlace(int place) { front = place; return true; }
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

    private boolean meterShown() {
        LegibilityMeter.State state = LegibilityMeter.of(reading);
        String text = layer.getContext().getString(state.readable ? R.string.edit_mode_legible_ok : R.string.edit_mode_legible_poor,
            String.format(java.util.Locale.getDefault(), "%.1f", state.ratio));
        for (View view : allViews(layer)) {
            if (view instanceof android.widget.TextView && view.isShown()
                && text.contentEquals(((android.widget.TextView) view).getText())) return true;
        }
        return false;
    }

    /** The lift's own write comes back from the store a moment later: the amber meter and its Dim wallpaper stay for it. */
    @Test public void anAmberMeterStaysAfterTheLiftsOwnWrite() {
        android.os.Handler main = new android.os.Handler(Looper.getMainLooper());
        looks.addListener(() -> main.post(controller::refreshFromOutside));
        reading = new LegibilityMeter.Reading(0xFFFFFFFF, new int[] {0xFFBBBBBB}, 0);
        controller.open(Card.GLOBAL);
        idle();
        SeekBar blur = bar(layer, layer.getContext().getString(R.string.edit_mode_blur));
        assertNotNull(blur);
        SeekBar.OnSeekBarChangeListener drag = dragOf(blur);
        drag.onStartTrackingTouch(blur);
        drag.onProgressChanged(blur, TrmxBlurStops.TRACK_MAX, true);
        int before = lookWrites;
        drag.onStopTrackingTouch(blur);
        assertTrue("the lift wrote", lookWrites > before);
        assertTrue("amber at the lift", meterShown());
        pause(1000);
        assertTrue("and after its write came back", meterShown());
        LegibilityMeter.Reading poor = reading;
        reading = new LegibilityMeter.Reading(0xFFFFFFFF, new int[] {0xFF000000}, 0);
        controller.refreshFromOutside();
        pause(1000);
        assertTrue("a write from outside that makes it readable puts it away", !meterShown());
        reading = poor;
        assertTrue("and does not leave the old reading up", !meterShown());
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

    // ---------------------------------------------------------------- a drag that ends where it began

    private SeekBar.OnSeekBarChangeListener dragOf(@NonNull SeekBar bar) {
        return Shadows.shadowOf(bar).getOnSeekBarChangeListener();
    }

    private int windowsBlurShown() {
        return looks.value(com.termux.app.look.TrmxSurface.WINDOWS, TrmxProperty.BLUR);
    }

    @Test public void aTapOnAFollowingSurfacesBlurAtItsStopLeavesItFollowing() {
        controller.open(Card.WINDOWS);
        idle();
        com.termux.app.look.TrmxSurface windows = com.termux.app.look.TrmxSurface.WINDOWS;
        assertTrue("the surface follows Global to begin with", !looks.holdsOwn(windows, TrmxProperty.BLUR));
        SeekBar blur = bar(layer, layer.getContext().getString(R.string.edit_mode_blur));
        assertNotNull(blur);
        int steps = controller.journalSize();
        int stop = TrmxBlurStops.progressOf(windowsBlurShown());
        SeekBar.OnSeekBarChangeListener drag = dragOf(blur);
        drag.onStartTrackingTouch(blur);
        drag.onProgressChanged(blur, stop, true);
        drag.onProgressChanged(blur, stop, true);
        pause(500);
        drag.onStopTrackingTouch(blur);
        assertTrue("a tap leaves the surface following", !looks.holdsOwn(windows, TrmxProperty.BLUR));
        assertEquals("no Undo step", steps, controller.journalSize());
        pause(500);
        assertTrue(!looks.holdsOwn(windows, TrmxProperty.BLUR));
    }

    @Test public void aWiggleThatEndsOnTheStartingStopWritesNothingAndLeavesNoStep() {
        controller.open(Card.WINDOWS);
        idle();
        com.termux.app.look.TrmxSurface windows = com.termux.app.look.TrmxSurface.WINDOWS;
        SeekBar blur = bar(layer, layer.getContext().getString(R.string.edit_mode_blur));
        assertNotNull(blur);
        int steps = controller.journalSize();
        int start = windowsBlurShown();
        int stop = TrmxBlurStops.progressOf(start);
        int other = stop < TrmxBlurStops.TRACK_MAX / 2 ? TrmxBlurStops.TRACK_MAX : 0;
        SeekBar.OnSeekBarChangeListener drag = dragOf(blur);
        drag.onStartTrackingTouch(blur);
        drag.onProgressChanged(blur, other, true);
        drag.onProgressChanged(blur, stop, true);
        drag.onStopTrackingTouch(blur);
        assertTrue("the wiggle never left the surface's follow", !looks.holdsOwn(windows, TrmxProperty.BLUR));
        assertEquals(start, windowsBlurShown());
        assertEquals(steps, controller.journalSize());
    }

    @Test public void aTapOnAFollowingSurfacesOpacityLeavesItFollowingAndAWiggleToo() {
        controller.open(Card.WINDOWS);
        idle();
        com.termux.app.look.TrmxSurface windows = com.termux.app.look.TrmxSurface.WINDOWS;
        SeekBar opacity = bar(layer, layer.getContext().getString(R.string.edit_mode_opacity));
        assertNotNull(opacity);
        int steps = controller.journalSize();
        int start = looks.value(windows, TrmxProperty.OPACITY);
        int at = start - TrmxProperty.OPACITY.min;
        SeekBar.OnSeekBarChangeListener drag = dragOf(opacity);
        drag.onStartTrackingTouch(opacity);
        drag.onProgressChanged(opacity, at, true);
        pause(500);
        drag.onStopTrackingTouch(opacity);
        assertTrue("a tap leaves it following", !looks.holdsOwn(windows, TrmxProperty.OPACITY));
        assertEquals(steps, controller.journalSize());
        // Press, move, move back before the pause, lift.
        int away = at < 50 ? at + 9 : at - 9;
        drag.onStartTrackingTouch(opacity);
        drag.onProgressChanged(opacity, away, true);
        drag.onProgressChanged(opacity, at, true);
        drag.onStopTrackingTouch(opacity);
        assertTrue("a wiggle back to the start leaves it following", !looks.holdsOwn(windows, TrmxProperty.OPACITY));
        assertEquals(steps, controller.journalSize());
    }

    @Test public void aDragThatPausesAwayAndComesBackWritesTheStartValueBack() {
        controller.open(Card.WINDOWS);
        idle();
        com.termux.app.look.TrmxSurface windows = com.termux.app.look.TrmxSurface.WINDOWS;
        SeekBar opacity = bar(layer, layer.getContext().getString(R.string.edit_mode_opacity));
        assertNotNull(opacity);
        int start = looks.value(windows, TrmxProperty.OPACITY);
        int at = start - TrmxProperty.OPACITY.min;
        int away = at < 50 ? at + 9 : at - 9;
        SeekBar.OnSeekBarChangeListener drag = dragOf(opacity);
        drag.onStartTrackingTouch(opacity);
        drag.onProgressChanged(opacity, away, true);
        pause(SliderSettlePolicy.DELAY_MS + 10);
        assertEquals("the pause wrote the other value", away + TrmxProperty.OPACITY.min,
            looks.value(windows, TrmxProperty.OPACITY));
        drag.onProgressChanged(opacity, at, true);
        drag.onStopTrackingTouch(opacity);
        assertEquals("the lift writes the start value back", start, looks.value(windows, TrmxProperty.OPACITY));
    }

    // ---------------------------------------------------------------- a drag and what happens beside it

    @Nullable
    private static WidgetEditBar stripIn(@NonNull View view) {
        if (view instanceof WidgetEditBar) return (WidgetEditBar) view;
        if (!(view instanceof ViewGroup)) return null;
        for (int i = 0; i < ((ViewGroup) view).getChildCount(); i++) {
            WidgetEditBar found = stripIn(((ViewGroup) view).getChildAt(i));
            if (found != null) return found;
        }
        return null;
    }

    private static int margin(int progress) {
        return progress + com.termux.app.controlbar.ControlBarPlacement.MIN_MARGIN_DP;
    }

    private int storedMargin() {
        return (Integer) keyed.get(EditSession.Keyed.MARGIN);
    }

    /** A drag of Margin that paused on 20 (applied), after a key step of 10 gave Undo a step to take. */
    @Nullable
    private SeekBar marginDraggedAndSettledOn20() {
        shapeTab();
        SeekBar margin = bar(layer, layer.getContext().getString(R.string.edit_mode_margin));
        assertNotNull(margin);
        SeekBar.OnSeekBarChangeListener drag = dragOf(margin);
        drag.onProgressChanged(margin, 10, true);
        idle();
        drag.onStartTrackingTouch(margin);
        drag.onProgressChanged(margin, 20, true);
        pause(SliderSettlePolicy.DELAY_MS + 10);
        assertEquals(margin(20), storedMargin());
        return margin;
    }

    @Test public void undoMidDragEndsTheDragsMemoryAndTheLiftWritesTheHeldValueAgain() {
        SeekBar margin = marginDraggedAndSettledOn20();
        WidgetEditBar strip = stripIn(layer);
        assertNotNull(strip);
        SeekBar.OnSeekBarChangeListener drag = dragOf(margin);
        strip.undoButton().performClick();
        int afterUndo = storedMargin();
        assertTrue("Undo took a value away from the store", afterUndo != margin(20));
        drag.onProgressChanged(margin, 21, true);
        drag.onProgressChanged(margin, 20, true);
        drag.onStopTrackingTouch(margin);
        assertEquals("the lift keeps what the finger left, not what Undo put back", margin(20), storedMargin());
        pause(1000);
        assertEquals(margin(20), storedMargin());
    }

    @Test public void revertMidDragEndsTheDragsMemoryAndTheLiftWritesTheHeldValueAgain() {
        SeekBar margin = marginDraggedAndSettledOn20();
        WidgetEditBar strip = stripIn(layer);
        assertNotNull(strip);
        SeekBar.OnSeekBarChangeListener drag = dragOf(margin);
        strip.revertButton().performClick();
        assertEquals("Revert put the start back", 8, storedMargin());
        int writes = keyedWrites.get(EditSession.Keyed.MARGIN);
        pause(1000);
        assertEquals("nothing writes after Revert on its own", writes,
            keyedWrites.get(EditSession.Keyed.MARGIN).intValue());
        drag.onProgressChanged(margin, 21, true);
        drag.onProgressChanged(margin, 20, true);
        drag.onStopTrackingTouch(margin);
        assertEquals(margin(20), storedMargin());
    }

    @Test public void undoWithATickHeldWritesItFirstAndNothingFiresAfter() {
        shapeTab();
        SeekBar margin = bar(layer, layer.getContext().getString(R.string.edit_mode_margin));
        assertNotNull(margin);
        SeekBar.OnSeekBarChangeListener drag = dragOf(margin);
        drag.onProgressChanged(margin, 10, true);
        idle();
        drag.onStartTrackingTouch(margin);
        drag.onProgressChanged(margin, 20, true);
        WidgetEditBar strip = stripIn(layer);
        assertNotNull(strip);
        strip.undoButton().performClick();
        int writes = keyedWrites.get(EditSession.Keyed.MARGIN);
        pause(1000);
        assertEquals("nothing is left to fire", writes, keyedWrites.get(EditSession.Keyed.MARGIN).intValue());
    }

    @Test public void aCardLeftMidDragWritesTheHeldValueAndNothingFiresLater() {
        shapeTab();
        SeekBar margin = bar(layer, layer.getContext().getString(R.string.edit_mode_margin));
        assertNotNull(margin);
        SeekBar.OnSeekBarChangeListener drag = dragOf(margin);
        drag.onStartTrackingTouch(margin);
        drag.onProgressChanged(margin, 14, true);
        controller.openCard(Card.HOME);
        idle();
        assertEquals(1, keyedWrites.get(EditSession.Keyed.MARGIN).intValue());
        assertEquals(margin(14), storedMargin());
        pause(1000);
        assertEquals(1, keyedWrites.get(EditSession.Keyed.MARGIN).intValue());
    }

    @Test public void carryMidDragSavesTheHeldValue() {
        shapeTab();
        SeekBar margin = bar(layer, layer.getContext().getString(R.string.edit_mode_margin));
        assertNotNull(margin);
        SeekBar.OnSeekBarChangeListener drag = dragOf(margin);
        drag.onStartTrackingTouch(margin);
        drag.onProgressChanged(margin, 14, true);
        assertNotNull(controller.carry());
        assertEquals("the held Margin was written before the visit was saved", 1,
            keyedWrites.get(EditSession.Keyed.MARGIN).intValue());
        assertEquals(margin(14), storedMargin());
        pause(1000);
        assertEquals(1, keyedWrites.get(EditSession.Keyed.MARGIN).intValue());
    }

    @Test public void aRefreshMidDragKeepsTheDraggedThumbAndWords() {
        shapeTab();
        SeekBar margin = bar(layer, layer.getContext().getString(R.string.edit_mode_margin));
        assertNotNull(margin);
        SeekBar.OnSeekBarChangeListener drag = dragOf(margin);
        drag.onStartTrackingTouch(margin);
        margin.setProgress(14);
        drag.onProgressChanged(margin, 14, true);
        controller.refreshFromOutside();
        assertEquals("the thumb stays under the finger", 14, margin.getProgress());
        assertNotNull("the words still say the dragged number",
            textShown(layer, layer.getContext().getString(R.string.edit_mode_dp, margin(14))));
        assertEquals("the refresh wrote nothing", 0,
            keyedWrites.getOrDefault(EditSession.Keyed.MARGIN, 0).intValue());
    }

    @Nullable
    private static android.widget.TextView textShown(@NonNull View view, @NonNull String text) {
        if (view instanceof android.widget.TextView && view.isShown()
                && text.contentEquals(((android.widget.TextView) view).getText())) {
            return (android.widget.TextView) view;
        }
        if (!(view instanceof ViewGroup)) return null;
        for (int i = 0; i < ((ViewGroup) view).getChildCount(); i++) {
            android.widget.TextView found = textShown(((ViewGroup) view).getChildAt(i), text);
            if (found != null) return found;
        }
        return null;
    }

    @Test public void aSecondRowsDragSettlesTheFirstBeforeItBegins() {
        controller.open(Card.WINDOWS);
        idle();
        com.termux.app.look.TrmxSurface windows = com.termux.app.look.TrmxSurface.WINDOWS;
        SeekBar opacity = bar(layer, layer.getContext().getString(R.string.edit_mode_opacity));
        SeekBar dim = bar(layer, layer.getContext().getString(R.string.edit_mode_unfocused_dim));
        assertNotNull(opacity);
        assertNotNull(dim);
        int start = looks.value(windows, TrmxProperty.OPACITY);
        int to = start < 50 ? start + 7 : start - 7;
        SeekBar.OnSeekBarChangeListener first = dragOf(opacity);
        first.onStartTrackingTouch(opacity);
        first.onProgressChanged(opacity, to - TrmxProperty.OPACITY.min, true);
        assertEquals("held while it waits", start, looks.value(windows, TrmxProperty.OPACITY));
        SeekBar.OnSeekBarChangeListener second = dragOf(dim);
        second.onStartTrackingTouch(dim);
        assertEquals("the second drag's start lands the first's value", to,
            looks.value(windows, TrmxProperty.OPACITY));
        second.onProgressChanged(dim, 4, true);
        second.onStopTrackingTouch(dim);
        first.onStopTrackingTouch(opacity);
        assertEquals(to, looks.value(windows, TrmxProperty.OPACITY));
        assertEquals(20, keyed.get(EditSession.Keyed.UNFOCUSED_DIM));
    }

    @Test public void aPauseAndAnotherPauseInOneDragIsTwoWritesAndOneStepFromTheValueBeforeTheDrag() {
        shapeTab();
        SeekBar margin = bar(layer, layer.getContext().getString(R.string.edit_mode_margin));
        assertNotNull(margin);
        int steps = controller.journalSize();
        SeekBar.OnSeekBarChangeListener drag = dragOf(margin);
        drag.onStartTrackingTouch(margin);
        drag.onProgressChanged(margin, 12, true);
        pause(SliderSettlePolicy.DELAY_MS + 10);
        drag.onProgressChanged(margin, 18, true);
        pause(SliderSettlePolicy.DELAY_MS + 10);
        assertEquals("two pauses, two writes", 2, keyedWrites.get(EditSession.Keyed.MARGIN).intValue());
        drag.onStopTrackingTouch(margin);
        assertEquals("the lift added nothing", 2, keyedWrites.get(EditSession.Keyed.MARGIN).intValue());
        assertEquals("one step for the drag", steps + 1, controller.journalSize());
        WidgetEditBar strip = stripIn(layer);
        assertNotNull(strip);
        strip.undoButton().performClick();
        assertEquals("the step's before is the value from before the drag", 8, storedMargin());
    }

    // ---------------------------------------------------------------- a phone that keeps up

    @Test public void onAFastPhoneEveryTickWritesAtOnceAndTheDragIsStillOneStep() {
        SliderPacing.seedForTest(false);
        shapeTab();
        SeekBar margin = bar(layer, layer.getContext().getString(R.string.edit_mode_margin));
        assertNotNull(margin);
        int stepsBefore = controller.journalSize();
        SeekBar.OnSeekBarChangeListener drag = Shadows.shadowOf(margin).getOnSeekBarChangeListener();
        drag.onStartTrackingTouch(margin);
        drag.onProgressChanged(margin, 12, true);
        assertEquals("the first tick wrote with no pause", 1,
            keyedWrites.get(EditSession.Keyed.MARGIN).intValue());
        assertEquals(12 + com.termux.app.controlbar.ControlBarPlacement.MIN_MARGIN_DP,
            ((Integer) keyed.get(EditSession.Keyed.MARGIN)).intValue());
        drag.onProgressChanged(margin, 14, true);
        drag.onProgressChanged(margin, 14, true);
        assertEquals("a tick on what the row shows writes nothing", 2,
            keyedWrites.get(EditSession.Keyed.MARGIN).intValue());
        drag.onProgressChanged(margin, 16, true);
        assertEquals(3, keyedWrites.get(EditSession.Keyed.MARGIN).intValue());
        drag.onStopTrackingTouch(margin);
        assertEquals("the lift wrote nothing new", 3, keyedWrites.get(EditSession.Keyed.MARGIN).intValue());
        assertEquals("one step per drag", stepsBefore + 1, controller.journalSize());
        WidgetEditBar strip = stripIn(layer);
        assertNotNull(strip);
        strip.undoButton().performClick();
        assertEquals("Undo restores the drag's start", 8, keyed.get(EditSession.Keyed.MARGIN));
    }

    @Test public void onAFastPhoneATapWritesNothing() {
        SliderPacing.seedForTest(false);
        shapeTab();
        SeekBar margin = bar(layer, layer.getContext().getString(R.string.edit_mode_margin));
        assertNotNull(margin);
        int stepsBefore = controller.journalSize();
        SeekBar.OnSeekBarChangeListener drag = Shadows.shadowOf(margin).getOnSeekBarChangeListener();
        drag.onStartTrackingTouch(margin);
        drag.onProgressChanged(margin, 8 - com.termux.app.controlbar.ControlBarPlacement.MIN_MARGIN_DP, true);
        drag.onStopTrackingTouch(margin);
        assertEquals(0, keyedWrites.getOrDefault(EditSession.Keyed.MARGIN, 0).intValue());
        assertEquals(stepsBefore, controller.journalSize());
    }

    private static final EditSession.Setting MARGIN_SETTING =
        EditSession.Setting.keyedNumber(EditSession.Keyed.MARGIN);

    @Test public void aLiveDragThatStallsFallsMidDragAndTheLiftWritesTheLastValueOnce() {
        SliderPacing.seedForTest(false);
        shapeTab();
        SeekBar margin = bar(layer, layer.getContext().getString(R.string.edit_mode_margin));
        assertNotNull(margin);
        int stepsBefore = controller.journalSize();
        SeekBar.OnSeekBarChangeListener drag = Shadows.shadowOf(margin).getOnSeekBarChangeListener();
        drag.onStartTrackingTouch(margin);
        drag.onProgressChanged(margin, 12, true);
        assertEquals("live: the first tick wrote", 1, keyedWrites.get(EditSession.Keyed.MARGIN).intValue());
        SliderPacing.sharedForTest().sample(controller.paceKey(MARGIN_SETTING), SliderPace.STALL_MS);
        drag.onProgressChanged(margin, 14, true);
        drag.onProgressChanged(margin, 16, true);
        assertEquals("fallen mid-drag: the ticks wait", 1, keyedWrites.get(EditSession.Keyed.MARGIN).intValue());
        drag.onStopTrackingTouch(margin);
        assertEquals("the lift wrote the last value once", 2, keyedWrites.get(EditSession.Keyed.MARGIN).intValue());
        assertEquals(16 + com.termux.app.controlbar.ControlBarPlacement.MIN_MARGIN_DP,
            ((Integer) keyed.get(EditSession.Keyed.MARGIN)).intValue());
        assertEquals("one step per drag", stepsBefore + 1, controller.journalSize());
    }

    @Test public void aDockHeightVerdictAtHomeDoesNotSpeakForAWorkspace() {
        SliderPacing.seedForTest(false);
        Activity activity = (Activity) layer.getContext();
        PlaceHostImpl host = new PlaceHostImpl(activity, Bitmap.createBitmap(18, 36, Bitmap.Config.ARGB_8888));
        controller = new EditModeController(host);
        int home = controller.paceKey(MARGIN_SETTING);
        host.front = 1;
        int workspace = controller.paceKey(MARGIN_SETTING);
        assertTrue("the place is part of the key", home != workspace);
        SliderPace pace = SliderPacing.sharedForTest();
        pace.begin(workspace);
        pace.sample(workspace, 10);
        pace.begin(home);
        pace.sample(home, SliderPace.STALL_MS);
        assertTrue("Home fell", pace.verdictSettled(home));
        assertEquals("the Workspace keeps its own verdict", false, pace.verdictSettled(workspace));
    }
}
