package com.termux.app.models;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import com.termux.R;
import com.termux.app.AppTools;

import org.junit.Test;

import java.io.File;
import java.lang.reflect.Field;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * The whole list of tools, line for line: its order is the command palette's, the key list's in Settings and
 * {@code launcherctl action list}'s, and each line has all that is registered of a tool. A feature that brings its own
 * tools must leave it as it was. After adding or changing a tool on purpose, {@code scripts/contract-tests.sh
 * --regenerate} writes {@code tool-list.txt} anew; read the difference before committing it.
 */
public class ToolListTest {

    private static final LauncherToolRegistry.ActionContext NOTHING = new LauncherToolRegistry.ActionContext() {
        @Override public boolean isSplitPanesEnabled() { return false; }
        @Override public boolean hasCurrentSession() { return false; }
        @Override public boolean hasSelectedText() { return false; }
    };

    @Test
    public void everyToolIsInItsPlaceAsItWas() throws Exception {
        AppTools.fill();
        Map<Integer, String> texts = new HashMap<>();
        texts.put(0, "-");
        for (Field f : R.string.class.getFields()) texts.put(f.getInt(null), f.getName());
        List<String> lines = new ArrayList<>();
        for (LauncherToolRegistry.ToolMetadata t : LauncherToolRegistry.getInstance().getTools())
            lines.add(String.join(" | ", t.name, String.valueOf(t.category), texts.get(t.titleRes),
                texts.get(t.descriptionRes), t.risk.label + (t.requiresConfirmation ? ", asks" : ""), t.executor.label,
                (t.terminalOnly ? "terminal " : "") + (t.workspaceOnly ? "workspace " : "") + (t.selfEvident ? "quiet" : ""),
                "needs " + texts.get(t.availabilityIn(NOTHING).reasonRes), t.defaultBindings.toString(),
                t.schema.toString(), t.description));
        File file = new File(new File("src").isDirectory() ? "." : "app", "src/test/resources/tool-list.txt");
        if (System.getenv("REGENERATE_TOOL_LIST") != null)
            Files.write(file.toPath(), (String.join("\n", lines) + "\n").getBytes(StandardCharsets.UTF_8));
        List<String> listed = Arrays.asList(new String(Files.readAllBytes(file.toPath()), StandardCharsets.UTF_8).split("\n"));
        for (int i = 0; i < Math.min(lines.size(), listed.size()); i++)
            assertEquals("line " + (i + 1) + " of tool-list.txt", listed.get(i), lines.get(i));
        assertEquals("tools", listed.size(), lines.size());
    }

    /** Nothing else fills the places on a phone, and a place nobody fills is only a shorter list. */
    @Test
    public void theApplicationFillsThePlacesAtItsStart() throws Exception {
        File file = new File(new File("src").isDirectory() ? "." : "app", "src/main/java/com/termux/app/TermuxApplication.java");
        String start = new String(Files.readAllBytes(file.toPath()), StandardCharsets.UTF_8);
        start = start.substring(start.indexOf("public void onCreate()"));
        assertTrue(start.indexOf("AppTools.fill();") > 0
            && start.indexOf("AppTools.fill();") < start.indexOf("isTaiRuntimeProcess(context)"));
    }
}
