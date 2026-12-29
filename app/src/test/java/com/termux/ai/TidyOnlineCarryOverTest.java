package com.termux.ai;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/** Who keeps Tidy dictation online when Automatic stops choosing the online model for it. */
public class TidyOnlineCarryOverTest {

    @Test
    public void onlineFirstWithTidyOnAutomaticWentOnline() {
        assertTrue(TidyOnlineCarryOver.wentOnline(true, "", true, true, true));
        assertTrue(TidyOnlineCarryOver.wentOnline(true, null, true, true, false));
    }

    @Test
    public void localFirstWentOnlineOnlyWhereNoModelOnThePhoneTidies() {
        assertTrue(TidyOnlineCarryOver.wentOnline(true, "", true, false, false));
        assertFalse(TidyOnlineCarryOver.wentOnline(true, "", true, false, true));
    }

    @Test
    public void nothingIsKeptForASwitchThatIsOffAPickOrNoOnlineModel() {
        assertFalse("its switch is off", TidyOnlineCarryOver.wentOnline(false, "", true, true, false));
        assertFalse("a model was picked", TidyOnlineCarryOver.wentOnline(true, "gemma", true, true, false));
        assertFalse("Raw text was picked", TidyOnlineCarryOver.wentOnline(true, "off", true, true, false));
        assertFalse("no online model", TidyOnlineCarryOver.wentOnline(true, "", false, true, false));
    }
}
