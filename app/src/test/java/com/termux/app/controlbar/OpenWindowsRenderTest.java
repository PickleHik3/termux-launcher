package com.termux.app.controlbar;

import android.app.Activity;
import android.app.Application;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.os.Build;
import android.os.Looper;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.assistant.cursor.BubbleSign;
import com.termux.app.controlbar.DockAssistant.State;
import com.termux.app.controlbar.dock.model.ControlBarTool;
import com.termux.app.controlbar.dock.model.DockBlock;
import com.termux.app.controlbar.dock.model.DockItem;
import com.termux.app.controlbar.dock.model.DockLayout;
import com.termux.app.controlbar.dock.model.DockRow;
import com.termux.app.page.PaneKind;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;

import java.io.File;
import java.io.FileOutputStream;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** Open windows with the Assistant's sign in each of its states, on Home and in a Workspace with one window to five: one picture, to look at. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.TIRAMISU, application = Application.class, qualifiers = "w411dp-h891dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class OpenWindowsRenderTest {
    private static final float D = 3f;
    private static final int WIDE = 250, HIGH = 96;
    /** From this one on the item is two lines tall. */
    private static final int TALL = 6;

    private static ControlBarFront workspace(int count) {
        List<ControlBarFront.Pane> panes = new ArrayList<>();
        for (int i = 0; i < count; i++) panes.add(new ControlBarFront.Pane(i + 1, PaneKind.SHELL));
        return ControlBarFront.workspace(2, PaneKind.SHELL, panes, 1).withAiPage(true);
    }

    private void sheet(@NonNull String name, int ground, int ink, int accent) throws Exception {
        com.termux.app.testing.ReportRenders.assumeRequested();
        Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        DockAssistant[] states = {DockAssistant.REST, new DockAssistant(State.WORKS, false), new DockAssistant(State.ASKS, false),
            new DockAssistant(State.REST, true), new DockAssistant(State.DONE, false), new DockAssistant(State.DONE, true), new DockAssistant(State.FAILED, false)};
        ControlBarFront[] fronts = {workspace(1), workspace(2), workspace(5), workspace(12), ControlBarFront.home(2, 0, true, false),
            ControlBarFront.home(2, 0, true, true), workspace(1), workspace(3)};
        Bitmap sheet = Bitmap.createBitmap(Math.round(WIDE * D * fronts.length), Math.round(HIGH * D * states.length), Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(sheet);
        canvas.drawColor(ground);
        for (int s = 0; s < states.length; s++) {
            for (int f = 0; f < fronts.length; f++) {
                ControlBarView view = new ControlBarView(activity, new ControlBarView.Listener() {
                    @Override public void onMark(int index) { }
                    @Override public void onTool(@NonNull ControlBarTool tool) { }
                    @Override public void onPinnedApp(int index) { }
                    @Nullable @Override public DockAssistantSign assistantSign() { return new BubbleSign(); }
                });
                view.setInks(ink, accent);
                view.setButtonRows(DockButtonRows.of(DockLayout.of(Collections.singletonList(DockRow.of(DockRow.Show.ALWAYS, true,
                    Collections.singletonList(DockItem.block(DockBlock.MARKS, 0, DockLayout.UNITS).withHeight(f < TALL ? 1 : 2))).withLines(f < TALL ? 1 : 2))), ControlBarPlacement.Place.of(fronts[f].home)));
                view.setRows(ControlBarRows.of(fronts[f]));
                view.setAssistant(states[s]);
                view.measure(View.MeasureSpec.makeMeasureSpec(Math.round(WIDE * D), View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec(Math.round(HIGH * D), View.MeasureSpec.EXACTLY));
                view.layout(0, 0, view.getMeasuredWidth(), view.getMeasuredHeight());
                // A new state's shape comes in over a moment.
                view.draw(new Canvas(Bitmap.createBitmap(view.getWidth(), view.getHeight(), Bitmap.Config.ARGB_8888)));
                Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(3_250L));
                canvas.save();
                canvas.translate(f * WIDE * D, s * HIGH * D);
                view.draw(canvas);
                canvas.restore();
            }
        }
        File out = new File("build/reports/open-windows/" + name + ".png");
        out.getParentFile().mkdirs();
        try (FileOutputStream to = new FileOutputStream(out)) {
            sheet.compress(Bitmap.CompressFormat.PNG, 100, to);
        }
    }

    @Test
    public void dark() throws Exception {
        sheet("dark", 0xFF1B2126, 0xFFE6EAEE, 0xFFB0C6FF);
    }

    @Test
    public void light() throws Exception {
        sheet("light", 0xFFF1F1F4, 0xFF1A2224, 0xFF475D92);
    }
}
