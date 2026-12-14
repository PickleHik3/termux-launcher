package com.termux.app.terminal;

import com.termux.launcherctl.LauncherToolRegistry;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

public class TerminalBindingConfigTest {

    private final LauncherToolRegistry registry = LauncherToolRegistry.getInstance();

    @Test
    public void parsesActionsConditionsAndEscapedText() {
        TerminalBindingConfig.Result result = TerminalBindingConfig.parse(
            "map ctrl+alt+space>s terminal.share_transcript\n"
                + "map --when=splits-on ctrl+alt+space>x pane.kill_focused\n"
                + "map ctrl+alt+space>t send-text \"echo hi\\n\"\n"
                + "map ctrl+alt+space>c send-key ctrl+c\n",
            registry, true);

        assertTrue(result.errors.toString(), result.errors.isEmpty());
        assertEquals(4, result.mappings.size());
        assertEquals("ctrl+alt+space>s", result.mappings.get(0).sequence);
        assertEquals(TerminalBindingConfig.ActionType.TOOL,
            result.mappings.get(0).actions.get(0).type);
        assertEquals(LauncherToolRegistry.BindingCondition.SPLITS_ON,
            result.mappings.get(1).condition);
        assertEquals("echo hi\n", result.mappings.get(2).actions.get(0).value);
        assertEquals("ctrl+c", result.mappings.get(3).actions.get(0).value);
    }

    @Test
    public void repeatedMapsCreateAnOrderedActionList() {
        TerminalBindingConfig.Result result = TerminalBindingConfig.parse(
            "map ctrl+alt+q terminal.font_size_increase\n"
                + "map ctrl+alt+q terminal.font_size_decrease\n",
            registry, true);
        assertTrue(result.errors.toString(), result.errors.isEmpty());
        assertEquals(1, result.mappings.size());
        assertEquals(2, result.mappings.get(0).actions.size());
        assertEquals("terminal.font_size_increase", result.mappings.get(0).actions.get(0).value);
        assertEquals("terminal.font_size_decrease", result.mappings.get(0).actions.get(1).value);
    }

    @Test
    public void inlineArgumentsFillRequiredPropertiesInOrder() {
        TerminalBindingConfig.Result result = TerminalBindingConfig.parse(
            "map ctrl+alt+shift+w app.launch com.whatsapp\n"
                + "map ctrl+alt+shift+g wall.go display\n"
                + "map ctrl+alt+shift+3 window.select 3\n"
                + "map ctrl+alt+shift+s workspace.save name=project overwrite=true\n",
            registry, true);

        assertTrue(result.errors.toString(), result.errors.isEmpty());
        assertEquals(4, result.mappings.size());
        assertEquals("com.whatsapp",
            result.mappings.get(0).actions.get(0).arguments.optString("query"));
        assertEquals("display", result.mappings.get(1).actions.get(0).arguments.optString("page"));
        assertEquals(3, result.mappings.get(2).actions.get(0).arguments.optInt("index"));
        assertEquals("project",
            result.mappings.get(3).actions.get(0).arguments.optString("name"));
        assertTrue(result.mappings.get(3).actions.get(0).arguments.optBoolean("overwrite"));
    }

    @Test
    public void argumentsTheWorkspaceToolsRetiredAreAcceptedAndIgnored() {
        TerminalBindingConfig.Result result = TerminalBindingConfig.parse(
            "map ctrl+alt+shift+s workspace.save name=project captureCommands=false\n"
                + "map ctrl+alt+shift+l workspace.load name=project runCommands=false\n",
            registry, true);

        assertTrue(result.errors.toString(), result.errors.isEmpty());
        assertEquals(2, result.mappings.size());
        org.json.JSONObject save = result.mappings.get(0).actions.get(0).arguments;
        assertEquals("project", save.optString("name"));
        assertFalse(save.has("captureCommands"));
        assertFalse(result.mappings.get(1).actions.get(0).arguments.has("runCommands"));
    }

    @Test
    public void aContactIsBoundByItsLookupKeyWithItsIdAsAHint() {
        TerminalBindingConfig.Result result = TerminalBindingConfig.parse(
            "map --label \"Ana Silva\" ctrl+alt+shift+a contact.open 0r12-3A4B5C contact_id=42\n"
                + "map ctrl+alt+shift+b contact.open 3189i7d2a9\n",
            registry, true);

        assertTrue(result.errors.toString(), result.errors.isEmpty());
        assertEquals(2, result.mappings.size());
        TerminalBindingConfig.Action ana = result.mappings.get(0).actions.get(0);
        assertEquals(LauncherToolRegistry.TOOL_CONTACT_OPEN, ana.value);
        assertEquals("0r12-3A4B5C", ana.arguments.optString("lookup_key"));
        assertEquals(42L, ana.arguments.optLong("contact_id", -1));
        assertEquals("Ana Silva", result.mappings.get(0).label);
        assertFalse(result.mappings.get(1).actions.get(0).arguments.has("contact_id"));
    }

    @Test
    public void inlineArgumentsAreValidatedAgainstTheSchema() {
        TerminalBindingConfig.Result result = TerminalBindingConfig.parse(
            "map ctrl+alt+shift+g wall.go sideways\n"
                + "map ctrl+alt+shift+w window.select 900\n"
                + "map ctrl+alt+shift+e pane.maximise extra\n",
            registry, true);

        assertEquals(3, result.errors.size());
        assertTrue(result.mappings.isEmpty());
    }

    @Test
    public void aRetiredDirectionalLineBecomesItsDirectionsAction() {
        TerminalBindingConfig.Result result = TerminalBindingConfig.parse(
            "map ctrl+alt+shift+h pane.focus_direction left\n"
                + "map ctrl+alt+shift+k pane.move_to_edge edge=up\n"
                + "map ctrl+alt+shift+l window.wider\n",
            registry, true);

        assertTrue(result.errors.toString(), result.errors.isEmpty());
        assertEquals("pane.focus_left", result.mappings.get(0).actions.get(0).value);
        assertEquals(0, result.mappings.get(0).actions.get(0).arguments.length());
        assertEquals("pane.move_up", result.mappings.get(1).actions.get(0).value);
        assertEquals("pane.width_increase", result.mappings.get(2).actions.get(0).value);
        assertEquals("window.wider", result.mappings.get(2).actions.get(0).written);
    }

    @Test
    public void unmapOverridesADefaultWithoutCreatingAMapping() {
        TerminalBindingConfig.Result result = TerminalBindingConfig.parse(
            "unmap ctrl+alt+v\n", registry, true);
        assertTrue(result.errors.isEmpty());
        assertEquals(0, result.mappings.size());
        assertEquals("ctrl+alt+v", result.overriddenSequences.get(0));
    }

    @Test
    public void badLinesAreReportedButValidLinesSurvive() {
        TerminalBindingConfig.Result result = TerminalBindingConfig.parse(
            "wat ctrl+x no\n"
                + "map nope terminal.reset\n"
                + "map ctrl+alt+q not.a.tool\n"
                + "map ctrl+alt+z terminal.reset\n",
            registry, true);
        assertEquals(3, result.errors.size());
        assertEquals(1, result.mappings.size());
        assertEquals("ctrl+alt+z", result.mappings.get(0).sequence);
    }

    @Test
    public void labelNamesTheBindingAndTheFirstOneWins() {
        TerminalBindingConfig.Result result = TerminalBindingConfig.parse(
            "map --label WhatsApp ctrl+alt+w app.launch com.whatsapp\n"
                + "map --label=\"Work mail\" ctrl+alt+m app.launch com.mail\n"
                + "map ctrl+alt+j send-text \"cd ~/src\\n\"\n"
                + "map --label Repo ctrl+alt+j send-text \"git status\\n\"\n"
                + "map --label Ignored ctrl+alt+j send-text \"git log\\n\"\n",
            registry, true);

        assertTrue(result.errors.toString(), result.errors.isEmpty());
        assertEquals(3, result.mappings.size());
        assertEquals("WhatsApp", result.mappings.get(0).label);
        assertEquals("Work mail", result.mappings.get(1).label);
        // One binding of three actions, named by the first line that named it.
        assertEquals(3, result.mappings.get(2).actions.size());
        assertEquals("Repo", result.mappings.get(2).label);
    }

    @Test
    public void anUnlabelledMappingHasNoLabelAndAnUnusableOneIsRefused() {
        TerminalBindingConfig.Result result = TerminalBindingConfig.parse(
            "map ctrl+alt+w app.launch com.whatsapp\n"
                + "map --label \"\" ctrl+alt+m app.launch com.mail\n"
                + "map --label 012345678901234567890123456789012 ctrl+alt+t app.launch com.chat\n",
            registry, true);

        assertEquals(2, result.errors.size());
        assertEquals(1, result.mappings.size());
        assertNull(result.mappings.get(0).label);
    }

    @Test
    public void commentsAndEmptyQuotedTextAreAccepted() {
        TerminalBindingConfig.Result result = TerminalBindingConfig.parse(
            "# comment\nmap ctrl+alt+q send-text \"\" # discard by writing nothing\n",
            registry, true);
        assertTrue(result.errors.toString(), result.errors.isEmpty());
        assertEquals("", result.mappings.get(0).actions.get(0).value);
        assertFalse(result.overriddenSequences.isEmpty());
    }

    @Test
    public void sendKeyEncoderHandlesTextControlAndTerminalModes() {
        assertEquals("A", TerminalBindingKeyEncoder.encode("shift+a", false, false));
        assertEquals("\003", TerminalBindingKeyEncoder.encode("ctrl+c", false, false));
        assertEquals("\033x", TerminalBindingKeyEncoder.encode("alt+x", false, false));
        assertEquals("\033[A", TerminalBindingKeyEncoder.encode("up", false, false));
        assertEquals("\033OA", TerminalBindingKeyEncoder.encode("up", true, false));
    }

    @Test
    public void parsesModalMapsAndPolicies() {
        TerminalBindingConfig.Result result = TerminalBindingConfig.parse(
            "map --new-mode panes --timeout 5 --on-unknown passthrough --on-action keep ctrl+alt+g\n"
                + "map --mode panes h send-text left\n"
                + "map --mode=panes escape pop-mode\n",
            registry, true);
        assertTrue(result.errors.toString(), result.errors.isEmpty());
        assertEquals(1, result.modes.size());
        TerminalBindingConfig.Mode mode = result.modes.get("panes");
        assertEquals(5000L, mode.timeoutMillis);
        assertEquals(TerminalBindingConfig.UnknownKeyPolicy.PASSTHROUGH, mode.onUnknown);
        assertFalse(mode.endOnAction);
        assertEquals(TerminalBindingConfig.ActionType.PUSH_MODE,
            result.mappings.get(0).actions.get(0).type);
        assertEquals("panes", result.mappings.get(1).mode);
        assertEquals(TerminalBindingConfig.ActionType.POP_MODE,
            result.mappings.get(2).actions.get(0).type);
    }

    @Test
    public void invalidOrUndefinedModesAreNonFatalDiagnostics() {
        TerminalBindingConfig.Result result = TerminalBindingConfig.parse(
            "map --mode missing h send-text nope\n"
                + "map --new-mode bad/name ctrl+alt+b\n"
                + "map --new-mode once --on-unknown wat ctrl+alt+o\n"
                + "map ctrl+alt+q send-text ok\n",
            registry, true);
        assertEquals(3, result.errors.size());
        assertEquals(1, result.mappings.size());
        assertEquals("ctrl+alt+q", result.mappings.get(0).sequence);
    }

    @Test
    public void restartActionsCannotBeBoundToAKey() {
        for (String tool : new String[]{"device.restart", "device.restart_recovery",
                "device.restart_bootloader"}) {
            TerminalBindingConfig.Result result = TerminalBindingConfig.parse(
                "map ctrl+alt+q " + tool + "\n", registry, true);
            assertTrue(tool, result.mappings.isEmpty());
            assertEquals(tool, 1, result.errors.size());
            assertTrue(tool, result.errors.get(0).contains("cannot be bound"));
        }
    }

    @Test
    public void restartActionsStayInThePaletteWithAConfirmation() {
        for (String tool : new String[]{"device.restart", "device.restart_recovery",
                "device.restart_bootloader"}) {
            assertTrue(tool, LauncherToolRegistry.isPaletteOnly(tool));
            LauncherToolRegistry.ToolMetadata metadata = registry.getTool(tool);
            assertTrue(tool, metadata.requiresConfirmation);
            assertTrue(tool, registry.getUiToolsByCategory().get(metadata.category).contains(metadata));
        }
        assertFalse(LauncherToolRegistry.isPaletteOnly("pane.split"));
        assertFalse(LauncherToolRegistry.isPaletteOnly(null));
    }
}
