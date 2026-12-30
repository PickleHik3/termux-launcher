package com.termux.app.assistant;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;

import org.junit.Test;

import java.lang.reflect.Method;
import java.util.Arrays;
import java.util.TreeSet;

/** What the chat's cards ask for reaches the page's controller. */
public final class AssistantPageActionsTest {

    /** They do nothing where they are not taken up, so that a button would be dead without a word. */
    @Test
    public void thePagePassesOnAllThatACardCanAsk() throws Exception {
        Class<?> passesOn = null;
        for (int i = 1; passesOn == null; i++) {
            Class<?> each = Class.forName(AssistantPageView.class.getName() + "$" + i, false, getClass().getClassLoader());
            if (Arrays.asList(each.getInterfaces()).contains(AssistantThreadAdapter.Actions.class)) passesOn = each;
        }
        assertNotNull(passesOn);
        TreeSet<String> missing = new TreeSet<>();
        for (Method asked : AssistantThreadAdapter.Actions.class.getDeclaredMethods()) {
            if (asked.isSynthetic()) continue;
            try {
                passesOn.getDeclaredMethod(asked.getName(), asked.getParameterTypes());
            } catch (NoSuchMethodException e) {
                missing.add(asked.getName());
            }
        }
        assertEquals("not passed on", new TreeSet<String>(), missing);
    }
}
