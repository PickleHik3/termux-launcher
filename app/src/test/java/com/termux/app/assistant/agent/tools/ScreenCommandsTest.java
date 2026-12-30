package com.termux.app.assistant.agent.tools;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import com.termux.app.assistant.agent.Risk;
import com.termux.app.assistant.agent.ToolContext;

import org.junit.After;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.File;
import java.util.HashSet;

/** Phone control's work done by hand in a shell. */
public class ScreenCommandsTest {
    @Rule public final TemporaryFolder folder = new TemporaryFolder();
    private static final String[] BY_HAND = {
        "rish -c 'input tap 500 500'", "su -c \"input text hello\"", "echo 'input swipe 1 2 3 4' | rish", "sudo screencap -p /sdcard/a.png",
        "rish -c 'uiautomator dump'", "su 2000 -c 'input -d 0 keyevent 26'", "launcherctl root input tap 1 2", "rish -c 'monkey -p a.b 500'", "rish -c 'monkey -p a.b -c android.intent.category.LAUNCHER 100'",
        "su -c 'am instrument -w a.b/c'", "/system/bin/su -c 'sendevent /dev/input/event1 1 330 1'"};
    private static final String[] OTHERS = {
        "rish -c 'pm list packages'", "rish -c 'monkey -p a.b -c android.intent.category.LAUNCHER 1'", "su -c \"monkey -p a.b -c 'android.intent.category.LAUNCHER' 1\"", "su -c 'settings put system screen_brightness 40'", "input tap 1 2", "grep -rn 'input text' src",
        "cat notes/su.md && echo input", "rish -c 'dumpsys battery'", "python su.py --input text"};

    /** The way there may have been opened a line before. */
    @Test
    public void inAnOpenShellOfAdbsTheCommandAloneIsEnough() {
        assertNotNull(ScreenCommands.refusal("input tap 1 2", true));
        assertNull(ScreenCommands.refusal("input tap 1 2", false));
        assertNull(ScreenCommands.refusal("pm list packages", true));
    }

    @After
    public void tearDown() {
        ScreenCommands.allowedBy(() -> false);
    }

    @Test
    public void onlyTheScreenThroughShizukuOrRootIsMeant() {
        for (String command : BY_HAND) assertTrue(command, ScreenCommands.in(command));
        for (String command : OTHERS) assertFalse(command, ScreenCommands.in(command));
    }

    @Test
    public void refusedWhileSwitchedOffAndAskedAboutWhileOn() throws Exception {
        File work = folder.newFolder();
        ToolContext context = new ToolContext(1, 2, work, work, () -> false, said -> { }, new HashSet<>());
        for (String command : BY_HAND) assertNotNull(command, ScreenCommands.refusal(command));
        for (String command : OTHERS) assertNull(command, ScreenCommands.refusal(command));
        ScreenCommands.allowedBy(() -> true);
        for (String command : BY_HAND) {
            assertNull(command, ScreenCommands.refusal(command));
            assertEquals(command, Risk.ALWAYS, BashRisk.of(command, true, context));
        }
    }
}
