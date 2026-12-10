package com.termux.app.controlbar;

import static org.junit.Assert.assertEquals;

import android.app.Application;
import android.content.Context;
import android.os.Build;

import com.termux.app.overview.StackOverviewModel;
import com.termux.app.tiling.TilingStack;
import com.termux.app.tiling.WindowSpec;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

import java.util.List;

/** The Switcher map's pills name the Display place and number the Workspaces as they are shown (ADR 0055). */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.P, application = Application.class)
public class SwitcherFaceTextTest {

    @Test
    public void theDisplayPillIsNamedAndTheWorkspacesAfterItKeepTheirNumbers() {
        Context context = RuntimeEnvironment.getApplication();
        TilingStack stack = TilingStack.firstStart(1, "/home");
        stack.openInNewWorkspace(WindowSpec.shell("/tmp"));
        stack.addDisplayPlace(2);
        stack.renameWorkspace(3, "Build");
        List<StackOverviewModel.Row> rows = StackOverviewModel.of(stack).rows();

        assertEquals("1", SwitcherView.faceText(context, rows.get(1)));
        assertEquals("Display", SwitcherView.faceText(context, rows.get(2)));
        assertEquals("2 Build", SwitcherView.faceText(context, rows.get(3)));
    }
}
