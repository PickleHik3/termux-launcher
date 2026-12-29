package com.termux.ai;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.app.Application;
import android.content.Context;

import androidx.test.core.app.ApplicationProvider;

import com.termux.shared.termux.settings.preferences.TermuxAppSharedPreferences;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

/** Who keeps Tidy dictation online when Automatic stops choosing the online model for it. */
@RunWith(RobolectricTestRunner.class)
@Config(application = Application.class)
public class TidyOnlineCarryOverTest {
    private Context context;
    private TermuxAppSharedPreferences prefs;

    @Before
    public void setUp() {
        context = ApplicationProvider.getApplicationContext();
        prefs = TermuxAppSharedPreferences.build(context);
        prefs.setInAppKeyboardVoicePolishEnabled(true);
    }

    private TaiRemoteSettings anOnlineModel() {
        TaiRemoteSettings online = new TaiRemoteSettings(context);
        online.setBaseUrl(TaiRemotePresets.GROQ.baseUrl);
        online.setModelId("gpt-x");
        return online;
    }

    private String pick() {
        return prefs.getInAppKeyboardVoicePolishModelId();
    }

    private boolean looked() {
        return prefs.getSharedPreferences().getBoolean(TidyOnlineCarryOver.KEY_DONE, false);
    }

    @Test
    public void onlineFirstOnAutomaticWentOnline() {
        assertTrue(TidyOnlineCarryOver.wentOnline(true, true, true, true, true));
        assertTrue(TidyOnlineCarryOver.wentOnline(true, true, true, true, false));
    }

    @Test
    public void localFirstWentOnlineOnlyWhereNoModelOnThePhoneTidies() {
        assertTrue(TidyOnlineCarryOver.wentOnline(true, true, true, false, false));
        assertFalse(TidyOnlineCarryOver.wentOnline(true, true, true, false, true));
    }

    @Test
    public void nothingIsKeptForASwitchThatIsOffAPickOrNoOnlineModel() {
        assertFalse("its switch is off", TidyOnlineCarryOver.wentOnline(false, true, true, true, false));
        assertFalse("a model was picked", TidyOnlineCarryOver.wentOnline(true, false, true, true, false));
        assertFalse("no online model", TidyOnlineCarryOver.wentOnline(true, true, false, true, false));
    }

    @Test
    public void anOnlineModelSetUpLaterIsNeverPicked() {
        TidyOnlineCarryOver.runOnce(context);
        assertTrue("it looked, and that is stored", looked());
        anOnlineModel();
        TidyOnlineCarryOver.runOnce(context);
        assertEquals("Automatic stays Automatic: nobody picked the online model", "", pick());
    }

    @Test
    public void tidyDictationThatWentOnlineKeepsItAsItsPickOnce() {
        anOnlineModel();
        TidyOnlineCarryOver.runOnce(context);
        assertEquals("remote/gpt-x", pick());
        assertTrue(looked());
        prefs.setInAppKeyboardVoicePolishModelId("");
        TidyOnlineCarryOver.runOnce(context);
        assertEquals("back on Automatic by the user's own choice: left alone", "", pick());
    }

    @Test
    public void rawTextOrASwitchThatIsOffKeepsNothing() {
        anOnlineModel();
        prefs.setInAppKeyboardVoicePolishModelId(TaiFunctionModels.VALUE_OFF);
        TidyOnlineCarryOver.runOnce(context);
        assertEquals(TaiFunctionModels.VALUE_OFF, pick());
        assertTrue(looked());
    }

    @Test
    public void aPickOfAModelThatIsGoneWasAutomaticAndKeepsTheOnlineModel() {
        TaiRemoteSettings online = anOnlineModel();
        prefs.setInAppKeyboardVoicePolishModelId("gemma-deleted-since");
        TidyOnlineCarryOver.lookAtInstalled(context, prefs, online, "gemma-deleted-since");
        assertEquals("remote/gpt-x", pick());
        assertTrue(looked());
    }

    @Test
    public void aChoiceMadeWhileTheModelsWereReadIsKept() {
        TaiRemoteSettings online = anOnlineModel();
        online.setRouting(TaiRemoteSettings.ROUTING_LOCAL_FIRST);
        prefs.setInAppKeyboardVoicePolishModelId(TaiFunctionModels.VALUE_OFF);
        TidyOnlineCarryOver.lookAtInstalled(context, prefs, online, "");
        assertEquals("the user's Raw text, chosen meanwhile", TaiFunctionModels.VALUE_OFF, pick());
        assertTrue(looked());
    }
}
