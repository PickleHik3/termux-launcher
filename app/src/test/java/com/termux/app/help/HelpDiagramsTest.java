package com.termux.app.help;

import android.app.Activity;
import android.app.Application;
import android.graphics.drawable.Drawable;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import static org.junit.Assert.*;

/**
 * Every help topic that has a drawn diagram resolves it, and every drawable the table names
 * inflates. The topics about the 1.x layout carry none: a diagram of the old screen is worse than
 * no diagram.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28, application = Application.class)
public class HelpDiagramsTest {

    /** Topics whose old drawing showed the 1.x desktop and has not been redrawn for 2.0. */
    private static final java.util.Set<String> WITHOUT_A_DIAGRAM = new java.util.HashSet<>(
        java.util.Arrays.asList("places", "corners", "stats", "dock", "organize_apps", "widget",
            "pages", "hierarchy", "keyboard_swipe", "keyboard", "keys", "shortcuts", "space",
            "settings", "clipboard", "panes", "move_panes", "windows", "workspaces",
            "appearance_editor", "display_apps", "display_keys", "fix_keyboard", "fix_dock",
            "fix_stats", "voice", "fix_shortcuts"));

    private static boolean hasDiagram(HelpTopics.Entry entry) {
        return !WITHOUT_A_DIAGRAM.contains(entry.id);
    }

    @Test public void everyTopicIdResolvesToADrawableOrIsListedWithoutOne() {
        Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        for (HelpTopics.Entry entry : HelpTopics.all()) {
            int resource = HelpDiagrams.forTopic(entry.id);
            if (!hasDiagram(entry)) {
                assertEquals("a redrawn diagram belongs off the list: " + entry.id, 0, resource);
                continue;
            }
            assertNotEquals("no diagram for topic " + entry.id, 0, resource);
            String name = activity.getResources().getResourceEntryName(resource);
            assertTrue(entry.id + " -> " + name,
                name.equals("help_diagram_" + entry.id) || name.equals("help_anim_" + entry.id));
        }
    }

    @Test public void everyDrawableInflatesUnderTheAppTheme() {
        Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        activity.setTheme(com.google.android.material.R.style.Theme_Material3_DayNight_NoActionBar);
        for (HelpTopics.Entry entry : HelpTopics.all()) {
            if (!hasDiagram(entry)) continue;
            Drawable drawable = activity.getDrawable(HelpDiagrams.forTopic(entry.id));
            assertNotNull(entry.id, drawable);
            assertTrue(entry.id, drawable.getIntrinsicWidth() > 0 && drawable.getIntrinsicHeight() > 0);
        }
    }

    @Test public void aTopicWithoutADiagramIsReportedAsNone() {
        assertEquals(0, HelpDiagrams.forTopic("no_such_topic"));
        assertEquals(0, HelpDiagrams.forTopic(null));
    }

    @Test public void theRemovedTopicsHaveNoDiagram() {
        for (String gone : new String[] {"hold_terminal", "start", "setup", "base_values",
            "distro_apps"}) {
            assertEquals(gone, 0, HelpDiagrams.forTopic(gone));
        }
    }
}
