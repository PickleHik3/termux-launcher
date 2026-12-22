package com.termux.app;

import static org.junit.Assert.assertEquals;

import android.app.Application;
import android.os.Build;
import android.view.LayoutInflater;
import android.widget.FrameLayout;

import com.termux.app.terminal.TerminalPaneController;
import com.termux.terminal.TerminalSession;
import com.termux.view.TerminalView;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.ConscryptMode;
import org.robolectric.util.ReflectionHelpers;

import java.util.Collections;
import java.util.Map;

/** The panes a changed font, palette or contrast is handed to. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.P, application = Application.class)
@ConscryptMode(ConscryptMode.Mode.OFF)
public class TermuxActivityPaneViewsTest {

    @Test
    public void aPaneOutOfViewIsAmongThem() {
        Application context = RuntimeEnvironment.getApplication();
        TerminalPaneController panes = new TerminalPaneController(
            ReflectionHelpers.createNullProxy(TerminalPaneController.Host.class),
            new FrameLayout(context), LayoutInflater.from(context));
        TerminalView pane = new TerminalView(context, null);
        Map<TerminalSession, TerminalView> views = ReflectionHelpers.getField(panes, "mPaneViews");
        views.put(null, pane);
        TermuxActivity activity = Robolectric.buildActivity(TermuxActivity.class).get();
        ReflectionHelpers.setField(activity, "mPaneController", panes);

        assertEquals(Collections.singletonList(pane), activity.getTerminalPaneViews());
    }
}
