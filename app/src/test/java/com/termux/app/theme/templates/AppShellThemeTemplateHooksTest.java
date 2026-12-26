package com.termux.app.theme.templates;

import static org.junit.Assert.assertEquals;

import android.app.Application;
import android.os.Build;

import androidx.test.core.app.ApplicationProvider;

import com.termux.shared.termux.TermuxConstants;
import com.termux.shared.termux.shell.command.environment.TermuxShellEnvironment;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.io.File;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.P, application = Application.class)
public class AppShellThemeTemplateHooksTest {

    /** herdr's hook tells a running herdr to reload its colours; tlstore puts herdr in this folder. */
    @Test public void aHookFindsTheProgramsTlstoreInstalled() {
        File directory = new File(TermuxConstants.TERMUX_HOME_DIR_PATH, "theme");
        String path = new TermuxShellEnvironment().setupShellCommandEnvironment(
            ApplicationProvider.getApplicationContext(),
            AppShellThemeTemplateHooks.command(new File(directory, "apply.sh"), directory)).get("PATH");
        assertEquals(TermuxConstants.TERMUX_HOME_DIR_PATH + "/.local/bin", path.split(":")[0]);
    }
}
