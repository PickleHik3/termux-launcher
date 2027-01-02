package com.termux.app;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;

import android.app.Application;
import android.content.ComponentName;
import android.content.pm.PackageManager;
import android.os.Build;

import com.termux.shared.termux.TermuxConstants;
import com.termux.shared.termux.TermuxConstants.TERMUX_APP;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** The Trmx edition has an id of its own, and its classes are where the other's are: a name made from the id finds none. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.P, application = Application.class)
public class TrmxClassNamesTest {

    @Test
    public void everyClassNamedByItsFullNameIsThere() {
        List<String> missing = new ArrayList<>();
        for (String name : new String[]{TERMUX_APP.BUILD_CONFIG_CLASS_NAME, TERMUX_APP.TERMUX_ACTIVITY_NAME,
            TERMUX_APP.TERMUX_SETTINGS_ACTIVITY_NAME, TERMUX_APP.TERMUX_SERVICE_NAME, TERMUX_APP.RUN_COMMAND_SERVICE_NAME}) {
            try {
                Class.forName(name, false, getClass().getClassLoader());
            } catch (ClassNotFoundException e) {
                missing.add(name);
            }
        }
        assertEquals(Collections.emptyList(), missing);
    }

    /** termux.properties can turn them off, by these names. They are the manifest's, and no class has them. */
    @Test
    public void theScreensThatTakeSharedFilesCanBeTurnedOff() throws Exception {
        PackageManager packages = RuntimeEnvironment.getApplication().getPackageManager();
        for (String name : new String[]{TERMUX_APP.FILE_SHARE_RECEIVER_ACTIVITY_CLASS_NAME, TERMUX_APP.FILE_VIEW_RECEIVER_ACTIVITY_CLASS_NAME})
            assertNotNull(packages.getActivityInfo(new ComponentName(TermuxConstants.TERMUX_PACKAGE_NAME, name), 0));
    }

    @Test
    public void itsFilesAndActionsAreUnderItsOwnId() {
        assertEquals("io.trmx.tl", TermuxConstants.TERMUX_PACKAGE_NAME);
        assertEquals("/data/data/io.trmx.tl/files/usr", TermuxConstants.TERMUX_PREFIX_DIR_PATH);
        assertEquals("io.trmx.tl.RUN_COMMAND", TERMUX_APP.RUN_COMMAND_SERVICE.ACTION_RUN_COMMAND);
    }
}
