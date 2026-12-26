package com.termux.app.theme.templates;

import static org.junit.Assert.assertEquals;

import android.app.Application;
import android.os.Build;

import androidx.test.core.app.ApplicationProvider;

import com.termux.shared.termux.TermuxConstants;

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
        ThemeTemplate herdr = new ThemeTemplate("herdr", "herdr", "", "in", "out", "apply.sh", null, null, null);
        String path = AppShellThemeTemplateHooks.environment(ApplicationProvider.getApplicationContext(),
            herdr, new File("herdr"), "dark").get("PATH");
        assertEquals(TermuxConstants.TERMUX_HOME_DIR_PATH + "/.local/bin:"
            + TermuxConstants.TERMUX_BIN_PREFIX_DIR_PATH, path);
    }
}
