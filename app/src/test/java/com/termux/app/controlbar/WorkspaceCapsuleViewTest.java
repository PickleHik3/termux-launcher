package com.termux.app.controlbar;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.app.Application;
import android.os.Build;
import android.view.View;

import androidx.annotation.NonNull;

import com.termux.app.terminal.WindowStateMark;
import com.termux.app.tiling.WindowKind;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/** The Workspaces capsule as the view places it: the plate belongs to the front, always. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.P, application = Application.class, qualifiers = "w400dp-h800dp-mdpi")
public class WorkspaceCapsuleViewTest {

    private static final int WIDTH = 360;
    private static final int HEIGHT = 56;
    private final List<Integer> heard = new ArrayList<>();
    private ControlBarView view;

    @Before public void setUp() {
        Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        view = new ControlBarView(activity, new ControlBarView.Listener() {
            @Override public void onMark(int index) { }
            @Override public void onTool(@NonNull ControlBarTool tool) { }
            @Override public void onPinnedApp(int index) { }
            @Override public void onPinnedAppHeld(int index, @NonNull android.graphics.Rect cell) { }
            @Override public void onBarHeld() { }
            @Override public void onWorkspace(int number) { heard.add(number); }
        });
        view.setForm(ControlBarForm.ONE_ROW);
    }

    private void show(int front, Integer... listed) {
        List<ControlBarFront.Workspace> all = new ArrayList<>();
        for (int number : listed) all.add(new ControlBarFront.Workspace(number, WindowStateMark.NONE));
        ControlBarFront.Window window = new ControlBarFront.Window(1, WindowKind.SHELL, null, false,
            WindowStateMark.NONE);
        view.setRows(ControlBarRows.of(ControlBarFront.workspace(front, WindowKind.SHELL,
            Collections.singletonList(window), 1).withWorkspaces(all)));
        view.measure(View.MeasureSpec.makeMeasureSpec(WIDTH, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(HEIGHT, View.MeasureSpec.EXACTLY));
        view.layout(0, 0, WIDTH, HEIGHT);
    }

    private int workspaceNodes() {
        int count = 0;
        for (int x = 0; x < WIDTH; x++) {
            int id = view.virtualViewAt(x, HEIGHT / 2f);
            if (id >= ControlBarView.WORKSPACE_BASE && id < ControlBarView.WORKSPACE_BASE + ControlBarView.NODE_SPAN) {
                count++;
            }
        }
        return count;
    }

    @Test public void aFrontNotInTheListShowsItsOwnNumberAndNoOtherWorkspaceTapsThroughItsPlate() {
        show(3, 1, 2);
        assertTrue(view.zoneBounds(ControlBarRows.Zone.PLACE).width() > 0f);
        assertEquals("no plain number stands: the capsule is the front's alone", 0, workspaceNodes());
        assertTrue(heard.isEmpty());
    }

    @Test public void aListedFrontLeavesTheOthersTappable() {
        show(2, 1, 2, 3);
        assertTrue(workspaceNodes() > 0);
        assertFalse(view.zoneBounds(ControlBarRows.Zone.PLACE).isEmpty());
    }
}
