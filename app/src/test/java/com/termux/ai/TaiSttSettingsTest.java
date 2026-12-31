package com.termux.ai;

import android.content.Context;
import android.content.SharedPreferences;

import androidx.test.core.app.ApplicationProvider;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import android.app.Application;
import org.robolectric.annotation.Config;

/** Speech-to-text settings: the model in use, the preferred window for downloads, idle-unload
 *  minutes, and the download that becomes the model in use once it succeeds. */
@RunWith(RobolectricTestRunner.class)
@Config(application = Application.class)
public class TaiSttSettingsTest {
    private SharedPreferences preferences;
    private TaiSettings settings;

    @Before
    public void setUp() {
        Context context = ApplicationProvider.getApplicationContext();
        preferences = context.getSharedPreferences(TaiSettings.PREFS_NAME, Context.MODE_PRIVATE);
        preferences.edit().clear().commit();
        settings = new TaiSettings(context);
    }

    @Test
    public void ownWordsAreOneALineTrimmedOnceEachAndAtMostTheLimit() {
        assertTrue(settings.getSttOwnWords().isEmpty());
        settings.setSttOwnWords("  Termux \n\nVajdan\r\nTermux\n two words ");
        assertEquals(java.util.Arrays.asList("Termux", "Vajdan", "two words"), settings.getSttOwnWords());
        StringBuilder many = new StringBuilder();
        for (int i = 0; i < TaiSettings.MAX_OWN_WORDS + 5; i++) many.append("word").append(i).append('\n');
        settings.setSttOwnWords(many.toString());
        assertEquals(TaiSettings.MAX_OWN_WORDS, settings.getSttOwnWords().size());
        settings.setSttOwnWords("");
        assertTrue(settings.getSttOwnWords().isEmpty());
    }

    @Test
    public void sttPendingDownload_isEmptyByDefaultAndClearsOnEmpty() {
        assertEquals("", settings.getSttPendingDownloadJson());
        settings.setSttPendingDownloadJson("{\"modelId\":\"whisper-acft-base-en\"}");
        assertEquals("{\"modelId\":\"whisper-acft-base-en\"}", settings.getSttPendingDownloadJson());
        settings.setSttPendingDownloadJson("");
        assertEquals("", settings.getSttPendingDownloadJson());
        assertFalse(preferences.contains(TaiSettings.KEY_STT_PENDING_DOWNLOAD));
        settings.setSttPendingDownloadJson(null);
        assertEquals("", settings.getSttPendingDownloadJson());
    }

    @Test
    public void sttIdleUnloadMinutes_defaultsTo2AndNeverGoesNegative() {
        assertEquals(TaiSettings.DEFAULT_STT_IDLE_UNLOAD_MINUTES, settings.getSttIdleUnloadMinutes());
        assertEquals(2, settings.getSttIdleUnloadMinutes());

        settings.setSttIdleUnloadMinutes(5);
        assertEquals(5, settings.getSttIdleUnloadMinutes());

        settings.setSttIdleUnloadMinutes(-3);
        assertEquals(0, settings.getSttIdleUnloadMinutes());
    }
}
