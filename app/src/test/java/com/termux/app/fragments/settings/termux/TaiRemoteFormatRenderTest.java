package com.termux.app.fragments.settings.termux;

import static org.robolectric.Shadows.shadowOf;

import android.app.Application;
import android.app.Dialog;
import android.content.Intent;
import android.os.Build;
import android.os.Looper;

import androidx.preference.PreferenceFragmentCompat;

import com.termux.R;
import com.termux.ai.TaiRemoteSettings;
import com.termux.app.activities.SettingsActivity;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.ConscryptMode;
import org.robolectric.annotation.GraphicsMode;
import org.robolectric.shadows.ShadowDialog;

/** Pictures of the Format picker and of the Address dialog's note in the longest languages (-Preports.renders). */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.TIRAMISU, application = Application.class)
@ConscryptMode(ConscryptMode.Mode.OFF)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class TaiRemoteFormatRenderTest {

    private static final String DIR = "build/reports/online-format/";

    @Before
    public void onlyWhenReportsAreRequested() {
        com.termux.app.testing.ReportRenders.assumeRequested();
    }

    private void shoot(String language, String night, float fontScale) throws java.io.IOException {
        RuntimeEnvironment.setQualifiers(language + "-w360dp-h740dp-" + night + "-xxhdpi");
        RuntimeEnvironment.setFontScale(fontScale);
        Application app = RuntimeEnvironment.getApplication();
        new TaiRemoteSettings(app).useAddress("https://models.example.org/v1");
        Intent intent = SettingsActivity.createFragmentIntent(app, TaiRemotePreferencesFragment.class, R.string.tai_remote_screen_title);
        ActivityController<SettingsActivity> controller = Robolectric.buildActivity(SettingsActivity.class, intent)
            .create().start().resume().visible();
        SettingsActivity activity = controller.get();
        activity.getSupportFragmentManager().executePendingTransactions();
        shadowOf(Looper.getMainLooper()).idle();
        PreferenceFragmentCompat page = (PreferenceFragmentCompat) activity.getSupportFragmentManager().findFragmentById(R.id.settings);
        String name = language + (fontScale > 1 ? "-large" : "") + (night.equals("night") ? "-dark" : "-light");
        capture(activity.getWindow().getDecorView(), name + "-page");
        for (String key : new String[] {"tai_remote_format_row", "tai_remote_base_url"}) {
            page.findPreference(key).performClick();
            shadowOf(Looper.getMainLooper()).idle();
            Dialog dialog = ShadowDialog.getLatestDialog();
            capture(dialog.getWindow().getDecorView(), name + (key.endsWith("row") ? "-picker" : "-address"));
            dialog.dismiss();
            shadowOf(Looper.getMainLooper()).idle();
        }
        controller.pause().stop().destroy();
    }

    /** Drawn by hand: a dialog's window is none Roborazzi finds. */
    private static void capture(android.view.View view, String name) throws java.io.IOException {
        android.graphics.Bitmap bitmap = android.graphics.Bitmap.createBitmap(view.getWidth(), view.getHeight(),
            android.graphics.Bitmap.Config.ARGB_8888);
        view.draw(new android.graphics.Canvas(bitmap));
        java.io.File file = new java.io.File(DIR, name + ".png");
        //noinspection ResultOfMethodCallIgnored
        file.getParentFile().mkdirs();
        try (java.io.FileOutputStream out = new java.io.FileOutputStream(file)) {
            bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, out);
        }
    }

    @Test public void german() throws Exception {
        shoot("de", "notnight", 1f);
        shoot("de", "night", 1.5f);
    }

    @Test public void french() throws Exception {
        shoot("fr", "night", 1f);
        shoot("fr", "notnight", 1.5f);
    }

    @Test public void russian() throws Exception {
        shoot("ru", "notnight", 1f);
        shoot("ru", "night", 1.5f);
    }
}
