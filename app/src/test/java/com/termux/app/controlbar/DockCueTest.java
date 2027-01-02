package com.termux.app.controlbar;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.app.Application;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.os.Build;
import android.provider.Settings;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.view.accessibility.AccessibilityNodeInfoCompat;

import com.termux.app.controlbar.DockModes.Mode;
import com.termux.app.controlbar.dock.model.ControlBarTool;
import com.termux.app.controlbar.dock.model.DockAct;
import com.termux.app.controlbar.dock.model.DockButton;
import com.termux.app.controlbar.dock.model.DockItem;
import com.termux.app.controlbar.dock.model.DockLayout;
import com.termux.app.controlbar.dock.model.DockRow;
import com.termux.app.page.PaneKind;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowLooper;

import java.util.Arrays;
import java.util.Collections;
import java.util.concurrent.TimeUnit;

/** A Dock button that turns a mode on and off: what it shows of the mode, and the cue it plays once. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.P, application = Application.class, qualifiers = "w400dp-h800dp-mdpi")
public class DockCueTest {

    private static final long HERE = 7L;

    @Nullable private String shown;
    private final DockCue.Store store = new DockCue.Store() {
        @Nullable @Override public String read() { return shown; }
        @Override public void write(@NonNull String now) { shown = now; }
    };
    private Activity activity;
    private ControlBarView view;

    @Before public void setUp() {
        activity = Robolectric.buildActivity(Activity.class).setup().visible().get();
        view = new ControlBarView(activity, new ControlBarView.Listener() {
            @Override public void onMark(int index) { }
            @Override public void onTool(@NonNull ControlBarTool tool) { }
            @Override public void onPinnedApp(int index) { }
            @Override public boolean onCue(@NonNull DockCue cue) { return cue.take(store); }
        });
        view.setRows(ControlBarRows.of(ControlBarFront.workspace(1, PaneKind.SHELL,
            Collections.singletonList(new ControlBarFront.Pane(1, PaneKind.SHELL)), 1)));
        place("pane.fit", "workspace.auto_tile", "mouse_mode");
        activity.setContentView(view);
        int height = view.morphBoundsPx();
        view.measure(View.MeasureSpec.makeMeasureSpec(388, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY));
        view.layout(0, 0, 388, height);
        ShadowLooper.idleMainLooper();
        view.setModes(modes(HERE, true, true, false));
    }

    private void place(String... actions) {
        int cells = DockLayout.UNITS / 10;
        DockItem[] items = new DockItem[actions.length];
        for (int i = 0; i < actions.length; i++) {
            items[i] = DockItem.button(DockButton.of(DockAct.action(actions[i])), i * cells, cells);
        }
        view.setButtonRows(DockButtonRows.of(DockLayout.of(Collections.singletonList(
            DockRow.of(DockRow.Show.ALWAYS, true, Arrays.asList(items)))), ControlBarPlacement.Place.WORKSPACE));
    }

    private static DockModes modes(long place, boolean fit, boolean auto, boolean trackpad) {
        return new DockModes(place, fit, auto, false, trackpad);
    }

    private void drawAfter(long ms) {
        ShadowLooper.idleMainLooper(ms, TimeUnit.MILLISECONDS);
        view.draw(new Canvas(Bitmap.createBitmap(400, 200, Bitmap.Config.ARGB_8888)));
    }

    @Test public void aButtonHoldingTheTrackpadActionShowsTheMode() {
        DockAct act = DockAct.action("mouse.toggle");
        assertEquals(Boolean.FALSE, view.cues().on(act));
        view.setModes(modes(HERE, true, true, true));
        assertEquals(Boolean.TRUE, view.cues().on(act));
    }

    @Test public void eachWayOfAModePlaysOnceEver() {
        view.setModes(modes(HERE, false, true, false));
        assertEquals(Mode.FIT_PANES, view.cues().playing());
        drawAfter(0L);
        drawAfter(DockCues.PLAY_MS + 50L);
        assertNull("it ends by itself", view.cues().playing());

        view.setModes(modes(HERE, true, true, false));
        assertEquals("on is another cue", Mode.FIT_PANES, view.cues().playing());
        drawAfter(0L);
        drawAfter(DockCues.PLAY_MS + 50L);

        view.setModes(modes(HERE, false, true, false));
        assertNull("off was shown before", view.cues().playing());
        assertEquals("fit_off,fit_on", shown);
    }

    @Test public void turningItBackEndsTheCue() {
        view.setModes(modes(HERE, true, true, true));
        assertEquals(Mode.TRACKPAD, view.cues().playing());
        view.setModes(modes(HERE, true, true, false));
        assertNull(view.cues().playing());
    }

    /** Another Workspace has Fit panes off already: nobody turned it off just now. */
    @Test public void anotherPlaceInFrontPlaysNothingAndEndsWhatPlays() {
        view.setModes(modes(8L, false, true, false));
        assertNull(view.cues().playing());
        assertNull(shown);
        view.setModes(modes(8L, false, false, false));
        assertEquals(Mode.AUTO_TILE, view.cues().playing());
        view.setModes(new DockModes(0L, null, null, false, false));
        assertNull(view.cues().playing());
    }

    @Test public void aBarTakenOffTheScreenKeepsNoCue() {
        view.setModes(modes(HERE, false, true, false));
        ((android.view.ViewGroup) view.getParent()).removeView(view);
        assertNull(view.cues().playing());
    }

    /** The user has not seen what did not play: it is still to come once things move again. */
    @Test public void withAnimationsOffNothingPlaysAndNothingIsSpent() {
        Settings.Global.putFloat(activity.getContentResolver(), Settings.Global.ANIMATOR_DURATION_SCALE, 0f);
        view.setModes(modes(HERE, false, true, false));
        assertNull(view.cues().playing());
        assertNull(shown);
        assertEquals(Boolean.FALSE, view.cues().on(DockAct.action("pane.fit")));
    }

    @Test public void aModeWithNoButtonHereSpendsNothing() {
        place("pane.fit");
        view.setModes(modes(HERE, true, false, false));
        assertNull(view.cues().playing());
        assertNull(shown);
    }

    @Test public void aScreenReaderHearsWhetherTheModeIsOn() {
        view.setModes(modes(HERE, false, true, false));
        AccessibilityNodeInfoCompat fit = node(0);
        assertFalse(fit.isSelected());
        assertEquals("Off", fit.getStateDescription());
        AccessibilityNodeInfoCompat auto = node(1);
        assertTrue(auto.isSelected());
        assertEquals("On", auto.getStateDescription());
        view.setModes(new DockModes(0L, null, null, false, false));
        assertNull("Home has no such mode", node(0).getStateDescription());
    }

    private AccessibilityNodeInfoCompat node(int button) {
        AccessibilityNodeInfoCompat node = AccessibilityNodeInfoCompat.obtain();
        view.populateMarkNodeForTest(ControlBarView.BUTTON_BASE + button, node);
        return node;
    }
}
