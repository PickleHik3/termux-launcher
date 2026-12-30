package com.termux.app.assistant;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import com.termux.app.assistant.phone.PhoneControl.State;

import org.junit.Test;

/** When Stop stands over the apps. */
public class AssistantPhoneTest {
    @Test
    public void stopStandsOverEveryAppButTheChatsOwnPage() {
        for (State state : State.values()) for (boolean asks : new boolean[] {false, true}) for (boolean seen : new boolean[] {false, true}) {
            assertFalse(state + " over another app", AssistantPhone.isTold(state, asks, false, seen));
        }
        assertTrue(AssistantPhone.isTold(State.WORKS, false, true, true));
        assertFalse("another page of the launcher has no Stop for it", AssistantPhone.isTold(State.WORKS, false, true, false));
        assertFalse("the chat has no Continue", AssistantPhone.isTold(State.PAUSED, false, true, true));
        assertTrue("the Dock has what is finished", AssistantPhone.isTold(State.DONE, false, true, false));
        assertTrue("one question at a time on the screen", AssistantPhone.isTold(State.WORKS, true, true, false));
    }
}
