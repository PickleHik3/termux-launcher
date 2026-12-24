package com.termux.app.launcher.home;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class HomeLayoutLockTest {

    @Test
    public void unlockedEveryEditGoesAhead() {
        for (HomeLayoutLock.Edit edit : HomeLayoutLock.Edit.values()) {
            assertTrue(edit.name(), HomeLayoutLock.allows(false, edit));
        }
    }

    @Test
    public void lockedEveryEditIsRefused() {
        for (HomeLayoutLock.Edit edit : HomeLayoutLock.Edit.values()) {
            assertFalse(edit.name(), HomeLayoutLock.allows(true, edit));
        }
    }
}
