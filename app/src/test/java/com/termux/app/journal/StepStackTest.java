package com.termux.app.journal;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class StepStackTest {

    @Test
    public void tokensOnlyGrowAndAreNeverReused() {
        StepStack<String> stack = new StepStack<>();
        long a = stack.push("a");
        stack.removeLast();
        long b = stack.push("b");
        assertTrue(b > a);
        assertFalse(stack.has(a));
        assertTrue(stack.has(b));
        assertEquals(b, stack.lastToken());
    }

    @Test
    public void forgetDropsOneStepAnywhere() {
        StepStack<String> stack = new StepStack<>();
        long a = stack.push("a");
        stack.push("b");
        assertTrue(stack.forget(a));
        assertFalse(stack.forget(a));
        assertEquals("b", stack.peekLast());
        stack.removeFirst();
        assertTrue(stack.isEmpty());
        assertNull(stack.removeLast());
        assertEquals(0, stack.lastToken());
    }
}
