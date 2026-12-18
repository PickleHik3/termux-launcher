package com.termux.app.terminal;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.app.Application;
import android.view.KeyEvent;

import com.termux.app.leader.Leader;
import com.termux.launcherctl.LauncherToolRegistry;
import com.termux.shared.termux.tools.ToolAliases;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.util.Map;

/**
 * A bindings file written before the action set was renamed (action-set-2026-12-08.md) keeps
 * working: every old id it names resolves to the action that replaced it, with the switch on or
 * off, and nothing the resolver, the hint card or the palette shows is an old id.
 */
@RunWith(RobolectricTestRunner.class)
@Config(application = Application.class)
public class OldActionIdsInBindingsTest {

    private static final int CTRL_ALT = KeyEvent.META_CTRL_ON | KeyEvent.META_ALT_ON;
    private static final LauncherToolRegistry.ActionContext SPLITS_ON =
        new LauncherToolRegistry.ActionContext() {
            @Override public boolean isSplitPanesEnabled() { return true; }
            @Override public boolean hasCurrentSession() { return true; }
            @Override public boolean hasSelectedText() { return false; }
        };

    /** A file of old ids, as one written before the rename holds them. */
    private static final String OLD_FILE =
        "map ctrl+alt+v pane.split_vertical\n"
            + "map ctrl+alt+h window.wider\n"
            + "map ctrl+alt+b session.next\n"
            + "map ctrl+alt+x pane.focus_direction left\n"
            + "map ctrl+alt+g app.launch com.example\n";

    @Before public void setUp() { TerminalKeyBindingResolver.resetForTesting(); }
    @After public void tearDown() { TerminalKeyBindingResolver.resetForTesting(); }

    private static KeyEvent key(int keyCode, int meta) {
        return new KeyEvent(0, 0, KeyEvent.ACTION_DOWN, keyCode, 0, meta);
    }

    private static TerminalKeyBindingResolver install(String file) {
        TerminalKeyBindingResolver.getInstance();
        if (file != null) {
            TerminalBindingConfig.Result config = TerminalBindingConfig.parse(file,
                LauncherToolRegistry.getInstance(), true);
            assertTrue(config.errors.toString(), config.errors.isEmpty());
            TerminalKeyBindingResolver.installConfigForTesting(config);
        }
        TerminalKeyBindingResolver.setLeader(Leader.TRMX_KEY);
        return TerminalKeyBindingResolver.getInstance();
    }

    private static String hardware(TerminalKeyBindingResolver resolver, int keyCode) {
        TerminalKeyBindingResolver.Match match = resolver.resolve(key(keyCode, CTRL_ALT), SPLITS_ON);
        resolver.cancelPendingSequence();
        return match == null ? null : match.toolName;
    }

    private static String trmxKey(TerminalKeyBindingResolver resolver, int keyCode) {
        TerminalKeyBindingResolver.Step step = resolver.advanceLeaderKey(key(keyCode, 0), SPLITS_ON);
        resolver.cancelPendingSequence();
        return step.kind == TerminalKeyBindingResolver.Step.Kind.MATCH ? step.match.toolName : null;
    }

    @Test
    public void aFreshInstallUnderTrmxOpensAPaneOnLeaderEnterAndAWindowOnShiftEnter() {
        TerminalKeyBindingResolver resolver = install(null);
        assertEquals("pane.new", hardware(resolver, KeyEvent.KEYCODE_ENTER));
        assertEquals("pane.new", trmxKey(resolver, KeyEvent.KEYCODE_ENTER));
        TerminalKeyBindingResolver.Match shifted = resolver.resolve(
            key(KeyEvent.KEYCODE_ENTER, CTRL_ALT | KeyEvent.META_SHIFT_ON), SPLITS_ON);
        resolver.cancelPendingSequence();
        assertEquals("window.new", shifted == null ? null : shifted.toolName);
        assertNull(hardware(resolver, KeyEvent.KEYCODE_H));
    }

    @Test
    public void anOldFilesIdsResolveToTheirSuccessorsUnderTrmx() {
        TerminalKeyBindingResolver resolver = install(OLD_FILE);
        // The classic wall's Ctrl+Alt+V split gives way to Trmx's own V (Float).
        assertEquals("pane.float", hardware(resolver, KeyEvent.KEYCODE_V));
        assertEquals("pane.width_increase", hardware(resolver, KeyEvent.KEYCODE_H));
        assertEquals("workspace.next", hardware(resolver, KeyEvent.KEYCODE_B));
        assertEquals("pane.focus_left", hardware(resolver, KeyEvent.KEYCODE_X));
        // The file's other lines are still the user's.
        assertEquals("app.launch", hardware(resolver, KeyEvent.KEYCODE_G));
    }

    @Test
    public void aLineNamingTheOldNewLeftOpensAWindow() {
        int shiftCtrlAlt = CTRL_ALT | KeyEvent.META_SHIFT_ON;
        TerminalKeyBindingResolver resolver = install(
            "map ctrl+alt+shift+enter window.new_left\n");
        TerminalKeyBindingResolver.Match match = resolver.resolve(
            key(KeyEvent.KEYCODE_ENTER, shiftCtrlAlt), SPLITS_ON);
        resolver.cancelPendingSequence();
        assertEquals("window.new", match == null ? null : match.toolName);
    }

    @Test
    public void theHintCardNamesNoOldId() {
        TerminalKeyBindingResolver resolver = install(OLD_FILE);
        Map<String, TerminalKeyBindingResolver.Hint> hints = resolver.hintsForPrefix(
            TerminalKeyBindingResolver.LEADER_HINT_PREFIX, SPLITS_ON);
        assertEquals("pane.new", hints.get("enter").toolName);
        assertEquals("pane.float", hints.get("v").toolName);
        for (TerminalKeyBindingResolver.Hint hint : hints.values())
            assertFalse(hint.toolName, ToolAliases.isRetired(hint.toolName));
    }

    @Test
    public void thePaletteOffersSplitAndNoOldId() {
        LauncherToolRegistry registry = LauncherToolRegistry.getInstance();
        boolean split = false;
        for (LauncherToolRegistry.ToolMetadata tool : registry.getUiTools()) {
            split |= LauncherToolRegistry.TOOL_PANE_SPLIT.equals(tool.name);
            assertFalse(tool.name, ToolAliases.isRetired(tool.name));
        }
        assertTrue("pane.split is listed", split);
    }

}
