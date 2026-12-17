package com.termux.ai;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;

import androidx.test.core.app.ApplicationProvider;

import com.termux.app.activities.SettingsActivity;
import com.termux.app.launcher.data.LauncherCategoryPasteNotification;
import com.termux.app.launcher.data.LauncherCategorySortService;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.Shadows;

/**
 * The notifications that open Settings each lead where they say, whatever was posted meanwhile.
 * Android treats two PendingIntents with the same request code and target as one, so the model
 * download's tap (Settings on the Model Centre, posted with FLAG_UPDATE_CURRENT) used to send the
 * app sorting and on-device AI notifications to the Model Centre too, until a paste notice
 * stripped it again.
 */
@RunWith(RobolectricTestRunner.class)
public class SettingsNotificationTapTest {

    @Test public void theModelCentreTapLeavesTheOtherSettingsTapsPlain() {
        Context app = ApplicationProvider.getApplicationContext();
        PendingIntent sort = LauncherCategorySortService.settingsTap(app);
        PendingIntent runtime = TaiRuntimeService.settingsTap(app);
        PendingIntent paste = LauncherCategoryPasteNotification.settingsTap(app);
        PendingIntent modelCentre = TaiModelDownloadService.openModelCentre(app);

        for (PendingIntent plain : new PendingIntent[] {sort, runtime, paste}) {
            assertNull(opened(plain).getStringExtra(SettingsActivity.EXTRA_INITIAL_FRAGMENT));
        }
        // A paste notice posted later does not take the Model Centre away from the download's tap.
        LauncherCategoryPasteNotification.settingsTap(app);
        assertEquals(TaiModelDownloadService.MODEL_CENTRE_FRAGMENT,
            opened(modelCentre).getStringExtra(SettingsActivity.EXTRA_INITIAL_FRAGMENT));
    }

    private static Intent opened(PendingIntent tap) {
        return Shadows.shadowOf(tap).getSavedIntent();
    }
}
