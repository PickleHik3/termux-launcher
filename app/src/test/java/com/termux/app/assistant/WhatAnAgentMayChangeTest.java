package com.termux.app.assistant;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import android.app.Application;
import android.content.Context;
import android.os.Build;

import androidx.annotation.NonNull;

import com.termux.app.assistant.agent.Risk;
import com.termux.app.assistant.agent.ToolContext;
import com.termux.app.assistant.agent.ToolResult;
import com.termux.app.controlbar.dock.DockLayoutText;
import com.termux.app.controlbar.dock.DockLayouts;
import com.termux.app.controlbar.dock.DockNames;
import com.termux.app.controlbar.dock.DockShippedLayouts;
import com.termux.app.controlbar.dock.model.DockBlock;
import com.termux.app.fragments.settings.trmx.TrmxSettings;
import com.termux.app.page.UseAs;
import com.termux.app.place.layout.LayoutKind;
import com.termux.app.place.layout.LayoutsJson;
import com.termux.app.settings.LauncherSettings;
import com.termux.shared.termux.settings.registry.SettingDeclaration;
import com.termux.shared.termux.settings.registry.SettingsRegistry;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.ConscryptMode;
import org.robolectric.util.ReflectionHelpers;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** An agent reaches every setting but the Assistant's own, and the guide's page on what there is to change says what is so. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.TIRAMISU, application = Application.class)
@ConscryptMode(ConscryptMode.Mode.OFF)
public class WhatAnAgentMayChangeTest {
    private Context context;
    private SettingsRegistry registry;
    private AssistantLauncherTool tool;

    @Before
    public void aRegistryOfThisTestsOwn() {
        ReflectionHelpers.setStaticField(LauncherSettings.class, "sRegistry", null);
        context = RuntimeEnvironment.getApplication();
        registry = TrmxSettings.registry(context);
        tool = new AssistantLauncherTool(() -> registry, LauncherSettings::applier, new AssistantCards(), null);
    }

    @NonNull
    private ToolResult sets(@NonNull String id, @NonNull String value) throws Exception {
        return tool.run(new JSONObject().put("action", "settings_set").put("changes", new JSONArray().put(new JSONObject().put("id", id).put("value", value))), call());
    }

    @NonNull
    private ToolContext call() {
        return new ToolContext(1, 7, context.getFilesDir(), context.getFilesDir(), () -> false, piece -> { }, new HashSet<>());
    }

    @Test
    public void everySettingIsOpenButTheAssistantsOwn() throws Exception {
        int open = 0;
        for (SettingsRegistry.Entry each : registry.list()) {
            SettingDeclaration d = each.declaration;
            String line = tool.run(new JSONObject().put("action", "settings_get").put("id", d.id), call()).text;
            assertEquals(line, d.id.startsWith("assistant."), line.contains("only the user can change"));
            if (!d.mayOffer && !d.id.startsWith("assistant.")) open++;
        }
        assertTrue("the small models are kept from some: " + open, open > 20);
        for (String[] each : new String[][] {{"windows.title_bar", "off"}, {"windows.gap", "20"}, {"bar.app_icon_size", "150"}, {"look", "prism"}, {"home.use_as", "terminal"}}) {
            ToolResult done = sets(each[0], each[1]);
            assertFalse(done.text, done.error);
            assertEquals(each[1], registry.get(each[0]));
        }
        ToolResult own = sets("assistant.ask_before", "deleting_only");
        assertTrue(own.text, own.error && own.text.contains("Only the user can change this one"));
        assertEquals("files_and_settings", registry.get("assistant.ask_before"));
    }

    @Test
    public void theLockOnHomeIsTakenOffOnAYesOfItsOwn() throws Exception {
        assertEquals(Risk.OVERWRITE, tool.risk(asks("home.lock_layout", "true"), call()));
        sets("home.lock_layout", "true");
        assertEquals(Risk.ALWAYS, tool.risk(asks("home.lock_layout", "false"), call()));
        assertEquals("one that is set already asks nothing", Risk.READ, tool.risk(asks("home.lock_layout", "true"), call()));
    }

    @NonNull
    private static JSONObject asks(@NonNull String id, @NonNull String value) throws Exception {
        return new JSONObject().put("action", "settings_set").put("id", id).put("value", value);
    }

    @Test
    public void aSearchFindsThemAndTheDocksLines() throws Exception {
        String bars = tool.run(new JSONObject().put("action", "settings_search").put("query", "hide the title bars"), call()).text;
        assertTrue(bars, bars.contains("windows.title_bar | Title bar") && bars.contains("one of: top, bottom, off"));
        String dock = tool.run(new JSONObject().put("action", "settings_search").put("query", "Home Dock row"), call()).text;
        assertTrue(dock, dock.contains("bar.home.row.1 |"));
        assertFalse("what it takes is said: " + dock, dock.contains("one of:  "));
        String own = tool.run(new JSONObject().put("action", "settings_search").put("query", "ask before the assistant does it"), call()).text;
        assertFalse(own, own.contains("assistant.ask_before"));
    }

    @Test
    public void aTextKeepsItsCapitals() throws Exception {
        ToolResult done = sets("bar.button.mail", "app com.android.chrome, label \"Mail\"");
        assertFalse(done.text, done.error);
        assertEquals("app com.android.chrome, label \"Mail\"", registry.get("bar.button.mail"));
        ToolResult key = sets("bar.home.row.1.page.2", "up");
        assertFalse("a key, and no step: " + key.text, key.error);
    }

    // ---- the page ----

    @NonNull
    private static String page() throws Exception {
        for (String prefix : new String[] {"", "../"}) {
            File file = new File(prefix + "docs/en/" + AssistantAgent.CHANGES);
            if (file.isFile()) return new String(Files.readAllBytes(file.toPath()), StandardCharsets.UTF_8);
        }
        throw new AssertionError("no page");
    }

    @Test
    public void thePageNamesEveryItemOfTheDock() throws Exception {
        String page = page();
        for (DockBlock each : DockBlock.values()) assertTrue(each.id(), page.contains("`" + each.id() + "`"));
    }

    /** Every example of a Dock line is one the Dock reads. */
    @Test
    public void theDockReadsThePagesLines() throws Exception {
        DockLayouts shipped = DockShippedLayouts.derive(UseAs.HOME, null, false, false);
        int read = 0;
        Matcher fence = Pattern.compile("```\n(bar\\..*?)```", Pattern.DOTALL).matcher(page());
        while (fence.find()) {
            Map<String, String> lines = new LinkedHashMap<>();
            for (String line : fence.group(1).split("\n")) lines.put(line.substring(0, line.indexOf('=')).trim(), line.substring(line.indexOf('=') + 1).trim());
            // A button alone is not on a row, and is read all the same.
            DockLayoutText.Result result = DockLayoutText.parse(lines, shipped, DockNames.INSTANCE);
            assertTrue(lines + ": " + result.problems(), result.ok());
            read += lines.size();
        }
        assertTrue(String.valueOf(read), read >= 9);
        for (String word : new String[] {"search", "navigation", "keyboard", "new", "mouse", "menu", "action:overview.toggle", "app:com.android.chrome", "esc", "tab",
            "ctrl", "left", "f5", "ctrl+c", "/", "field", "media:title+bars+hide"}) {
            Map<String, String> line = new LinkedHashMap<>();
            line.put("bar.home.row.1", word);
            DockLayoutText.Result result = DockLayoutText.parse(line, shipped, DockNames.INSTANCE);
            assertTrue(word + ": " + result.problems(), result.ok());
        }
    }

    /** Every setting it names is there, and every field of a layout is one. */
    @Test
    public void whatThePageNamesIsThere() throws Exception {
        List<String> missing = new ArrayList<>();
        Matcher named = Pattern.compile("`((?:bar|dock|terminal|look|home|windows)\\.[a-z_.0-9-]+)`").matcher(page());
        while (named.find()) {
            String id = named.group(1);
            if (!id.matches("bar\\.(home|terminal|linux_apps|assistant)(\\..*)?") && registry.declaration(id) == null) missing.add(id);
        }
        assertEquals("[]", missing.toString());
        assertEquals(null, LayoutsJson.validate(LayoutKind.HOME, "{\"version\":1,\"portrait\":{\"widget_columns\":5,\"widget_rows\":8}}"));
        assertEquals(null, LayoutsJson.validateSizes("{\"version\":1,\"icon_size\":\"xl\",\"portrait\":{\"keyboard_height\":0.5,\"keyboard_chin\":48}}"));
        assertNotNull(LayoutsJson.validateSizes("{\"version\":1,\"icon_size\":\"xxl\"}"));
        assertTrue(AssistantAgent.docs(new File("/guide"), false).contains(AssistantAgent.CHANGES));
    }
}
