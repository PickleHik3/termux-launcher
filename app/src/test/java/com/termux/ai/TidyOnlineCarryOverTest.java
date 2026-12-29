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
    public void automaticWentOnlineWhereOnlineWentFirstOrNoModelOnThePhoneTidies() {
        assertTrue(TidyOnlineCarryOver.wentOnline(true, true, true));
        assertTrue(TidyOnlineCarryOver.wentOnline(true, true, false));
        assertTrue(TidyOnlineCarryOver.wentOnline(true, false, false));
        assertFalse("local first, and a model on the phone tidies", TidyOnlineCarryOver.wentOnline(true, false, true));
        assertFalse("a model was picked", TidyOnlineCarryOver.wentOnline(false, true, false));
    }

    @Test
    public void theOnlineModelKeepsStandingInOnlyWhereLocalWentFirstWithAModelOnThePhone() {
        assertTrue(TidyOnlineCarryOver.keepsStandIn(true, false, true));
        assertFalse("online went first: it is the pick now", TidyOnlineCarryOver.keepsStandIn(true, true, true));
        assertFalse("no model on the phone: it is the pick now", TidyOnlineCarryOver.keepsStandIn(true, false, false));
        assertFalse("a model picked by name never had a stand-in", TidyOnlineCarryOver.keepsStandIn(false, false, true));
    }

    @Test
    public void localFirstWithAModelOnThePhoneKeepsTheStandInAndNoPick() {
        TaiRemoteSettings online = anOnlineModel();
        online.setRouting(TaiRemoteSettings.ROUTING_LOCAL_FIRST);
        TidyOnlineCarryOver.keep(context, prefs, online, "", true, true);
        assertEquals(TaiFunctionModels.STAND_IN_KEPT,
            new TaiSettings(context).getFunctionValue(TaiFunctionModels.KEY_TIDY_ONLINE_STAND_IN));
        assertEquals("the phone's model stays the one that tidies", "", pick());
        assertTrue(looked());
    }

    @Test
    public void onlineFirstKeepsThePickAndNoStandIn() {
        TaiRemoteSettings online = anOnlineModel();
        TidyOnlineCarryOver.keep(context, prefs, online, "", true, true);
        assertEquals("remote/gpt-x", pick());
        assertEquals("", new TaiSettings(context).getFunctionValue(TaiFunctionModels.KEY_TIDY_ONLINE_STAND_IN));
    }

    @Test
    public void removingTheOnlineModelPutsTidyDictationBackOnAutomatic() {
        prefs.setInAppKeyboardVoicePolishModelId("remote/gpt-x");
        new TaiSettings(context).setFunctionValue(TaiFunctionModels.KEY_TIDY_ONLINE_STAND_IN, TaiFunctionModels.STAND_IN_KEPT);
        TaiFunctionModels.onlineModelRemoved(context);
        assertEquals("another service set up later is not picked for the user", "", pick());
        assertEquals("", new TaiSettings(context).getFunctionValue(TaiFunctionModels.KEY_TIDY_ONLINE_STAND_IN));
        prefs.setInAppKeyboardVoicePolishModelId("gemma-on-the-phone");
        TaiFunctionModels.onlineModelRemoved(context);
        assertEquals("a model on the phone stays picked", "gemma-on-the-phone", pick());
    }

    @Test
    public void aSwitchThatIsOffKeepsNothing() {
        prefs.setInAppKeyboardVoicePolishEnabled(false);
        anOnlineModel();
        TidyOnlineCarryOver.runOnce(context);
        assertEquals("turned on later, it is not online by itself", "", pick());
        assertTrue(looked());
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
    public void rawTextKeepsNothing() {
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
