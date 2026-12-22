package com.termux.app.setup;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import com.termux.app.launcher.model.AppRef;
import com.termux.app.launcher.model.PinnedAppItem;
import com.termux.app.launcher.model.PinnedItem;

import org.junit.Test;

import java.util.Arrays;
import java.util.List;

public class FlowPinsTest {

    private static final AppRef PHONE = new AppRef("phone", "phone.Main");
    private static final AppRef CAMERA = new AppRef("camera", "camera.Main");
    private static final AppRef FILES = new AppRef("files", "files.Main");

    private static String order(List<PinnedItem> pins) {
        StringBuilder order = new StringBuilder();
        for (PinnedItem pin : pins) order.append(((PinnedAppItem) pin).appRef.packageName).append(' ');
        return order.toString().trim();
    }

    @Test
    public void theStartingPinsLeaveOutWhatThePhoneLacksAndPinNothingTwice() {
        // One app can answer for two roles, and a tablet has no phone app.
        assertEquals("phone files", order(FlowPins.pinsOf(Arrays.asList(PHONE, null, PHONE, FILES))));
    }

    @Test
    public void everyPinCanMoveAndGoUntilNoneIsLeft() {
        FlowPicks picks = new FlowPicks();
        picks.pins = FlowPins.pinsOf(Arrays.asList(PHONE, CAMERA, FILES));
        assertFalse("the first has nowhere earlier to go", FlowPins.move(picks, 0, -1));
        assertFalse("looking changes nothing", picks.pinsChanged);
        assertTrue(FlowPins.move(picks, 2, -1));
        assertEquals("phone files camera", order(picks.pins));
        assertTrue(picks.pinsChanged);
        FlowPins.add(picks, PHONE);
        assertEquals("already there", 3, picks.pins.size());
        for (int i = 0; i < 3; i++) FlowPins.remove(picks, 0);
        assertTrue(picks.pins.isEmpty());
    }
}
