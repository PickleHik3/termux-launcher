package com.termux.app.controlbar.dock;

import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import android.app.Application;
import android.content.Context;
import android.os.Build;

import androidx.test.core.app.ApplicationProvider;

import com.termux.app.controlbar.dock.editor.DockRefusals;
import com.termux.app.controlbar.dock.model.DockBlock;
import com.termux.app.controlbar.dock.model.DockLayoutKind;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

/**
 * Every reason the limits give names a refusal, with the arguments its strings take: a reason left
 * unmapped would leave the editor's carry words blank, and one with too few arguments would throw
 * mid-drag (review of feat/dock-refusals).
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.P, application = Application.class)
public class DockLimitsReasonsTest {

    private final Context mContext = ApplicationProvider.getApplicationContext();

    @Test public void everyReasonNamesARefusalWithItsArguments() {
        String[] names = {null, "esc", DockBlock.CLOCK.id(), DockBlock.TEXT_SIZE.id(), DockBlock.PINNED_APPS.id()};
        for (DockLimits.Reason reason : DockLimits.Reason.values()) {
            if (reason == DockLimits.Reason.NONE) continue;
            for (String name : names) {
                DockLimits.Problem problem = new DockLimits.Problem(DockLayoutKind.TERMINAL, reason, 0, 0, 0, name);
                DockRefusal refusal = problem.refusal();
                assertNotNull(reason + " names a refusal", refusal);
                Object[] args = problem.args();
                assertTrue(reason + " (" + name + ") gives " + args.length + " of " + refusal.argCount(),
                    args.length >= refusal.argCount());
                String said = DockRefusals.say(mContext, refusal, args);
                assertTrue(reason + " is said", !said.isEmpty() && !said.contains("%"));
            }
        }
    }
}
