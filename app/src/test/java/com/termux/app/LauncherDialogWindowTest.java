package com.termux.app;

import static org.junit.Assert.assertEquals;

import android.app.Activity;
import android.app.Application;
import android.app.Dialog;
import android.os.Build;
import android.view.WindowManager;

import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.termux.R;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

/**
 * A dialog on the launcher keeps clear of the system bars. The launcher's own window runs under
 * them, and a dialog that took that over drew the buttons of a long list below its own edge.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.P, application = Application.class)
public class LauncherDialogWindowTest {

    @Test
    @Config(qualifiers = "notnight")
    public void light() {
        assertKeepsClearOfTheBars();
    }

    @Test
    @Config(qualifiers = "night", sdk = Build.VERSION_CODES.S)
    public void darkOnApi31() {
        assertKeepsClearOfTheBars();
    }

    private static void assertKeepsClearOfTheBars() {
        int under = WindowManager.LayoutParams.FLAG_TRANSLUCENT_STATUS
            | WindowManager.LayoutParams.FLAG_TRANSLUCENT_NAVIGATION;
        for (int theme : new int[] {R.style.Theme_TermuxActivity_Wallpaper,
                R.style.Theme_TermuxActivity_DayNight_NoActionBar}) {
            Activity activity = Robolectric.buildActivity(Activity.class).get();
            activity.setTheme(theme);
            Dialog dialog = new MaterialAlertDialogBuilder(activity).setTitle("t").create();
            dialog.create();
            assertEquals(activity.getResources().getResourceEntryName(theme), 0,
                dialog.getWindow().getAttributes().flags & under);
        }
    }
}
