package com.termux.app.terminal;

import static org.junit.Assert.assertEquals;

import android.app.Application;
import android.os.Build;

import com.termux.R;
import com.termux.app.TermuxActivity;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.ConscryptMode;
import org.robolectric.util.ReflectionHelpers;

/**
 * Overview's one door, {@code toggleOverview} (the overview.toggle tool, whose old ids
 * session.panel, session.browser, workspace.picker and workspace.save_prompt resolve to it, and
 * the DRAWER key): it opens Overview, and the same door again closes it.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = {Build.VERSION_CODES.P}, application = Application.class)
@ConscryptMode(ConscryptMode.Mode.OFF)
public class OverviewDoorsRoutingTest {

    @Test
    public void theOverviewDoorTogglesOverview() {
        TermuxActivity activity = laidOutActivity();

        ReflectionHelpers.callInstanceMethod(activity, "toggleOverview");
        assertEquals(Boolean.TRUE,
            ReflectionHelpers.callInstanceMethod(activity, "isSessionsPanelShowing"));

        ReflectionHelpers.callInstanceMethod(activity, "toggleOverview");
        assertEquals(Boolean.FALSE,
            ReflectionHelpers.callInstanceMethod(activity, "isSessionsPanelShowing"));
    }

    @Test
    public void theOldDoorIdsAreOverviews() {
        for (String old : new String[] {"session.panel", "session.browser", "workspace.picker",
            "workspace.save_prompt", "app.open_drawer"}) {
            assertEquals(old, com.termux.launcherctl.LauncherToolRegistry.TOOL_OVERVIEW_TOGGLE,
                com.termux.shared.termux.tools.ToolAliases.canonical(old));
        }
    }

    private static TermuxActivity laidOutActivity() {
        TermuxActivity activity = Robolectric.buildActivity(TermuxActivity.class).get();
        activity.setContentView(R.layout.activity_termux);
        return activity;
    }
}
