package com.termux.app.terminal;

import android.app.Application;
import android.content.Context;
import android.content.Intent;
import android.os.Build;
import android.view.ContextThemeWrapper;

import com.termux.R;
import com.termux.app.assistant.PaletteGuide;
import com.termux.app.fragments.settings.trmx.PaletteSettings;

import org.junit.BeforeClass;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.ConscryptMode;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

/**
 * The index the palette loads from the app's own synonyms, settings and guide: the plain words a
 * person types reach the right rows, and each settings and guide row has somewhere to go.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.P, application = Application.class)
@ConscryptMode(ConscryptMode.Mode.OFF)
public class CommandPaletteExtraIndexTest {

    private final Context context = new ContextThemeWrapper(RuntimeEnvironment.getApplication(),
        R.style.Theme_TermuxApp_DayNight_NoActionBar);

    private List<CommandPaletteFilter.Entry> search(CommandPaletteExtras.Index index,
                                                    String query) {
        List<CommandPaletteFilter.Entry> actions =
            TerminalCommandPalette.buildToolEntries(context, false, false);
        return CommandPaletteExtras.extend(Collections.emptyList(), actions, index, query, false,
            new CommandPaletteExtras.Labels("Settings", "Edit mode", "Guide"),
            Collections.emptyMap());
    }

    private static List<String> titles(List<CommandPaletteFilter.Entry> rows) {
        List<String> titles = new ArrayList<>();
        for (CommandPaletteFilter.Entry row : rows) titles.add(row.title);
        return titles;
    }

    private static void assertFinds(List<CommandPaletteFilter.Entry> rows, String title) {
        assertTrue(title + " in " + titles(rows), titles(rows).contains(title));
    }

    @Test
    public void plainWordsReachActionsSettingsAndTheGuide() {
        CommandPaletteExtras.Index index = CommandPaletteExtraIndex.build(context,
            new com.termux.app.PaletteSearchSources());
        assertFinds(search(index, "side by side"), "Split pane");
        assertFinds(search(index, "open a new window"), "New window");
        assertFinds(search(index, "text too small"), "Increase font size");
        // A v1 page's row, found by its title.
        assertFinds(search(index, "glance in search"), "Glance in search");
        for (CommandPaletteFilter.Entry row : search(index, "leader")) {
            String target = row.arguments.optString(CommandPaletteExtras.ARG_TARGET);
            if (CommandPaletteExtras.TOOL_OPEN_SETTING.equals(row.toolName)) {
                Intent intent = PaletteSettings.intent(context, target);
                assertNotNull(row.title, intent);
            } else {
                assertNotNull(row.title, PaletteGuide.markdown(context, target));
            }
        }
        assertFinds(search(index, "leader"), "Leader");
        assertFinds(search(index, "leader"), "The leader");
        // The registry's complaint words, a control's everyday words beside its title, a plural.
        assertFinds(search(index, "dark mode"), "Theme");
        assertFinds(search(index, "see through dock"), "Dock opacity");
        assertFinds(search(index, "rounded corners"), "Corner radius");
        // A heading the query starts, however long it goes on.
        assertFinds(search(index, "my keyboard is missing"),
            "The keyboard is missing or the wrong keyboard opens");
    }
}
