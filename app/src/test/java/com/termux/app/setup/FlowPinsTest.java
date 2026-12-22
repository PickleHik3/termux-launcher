package com.termux.app.setup;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import com.termux.app.launcher.data.LauncherConfigRepository;
import com.termux.app.launcher.model.AppRef;
import com.termux.app.launcher.model.PinnedAppItem;
import com.termux.app.launcher.model.PinnedItem;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;

import java.util.Arrays;
import java.util.List;

@RunWith(RobolectricTestRunner.class)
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
    public void pinsReadAfterTheActivityWasRebuiltReachThePageThatIsUp() {
        FlowPicks picks = new FlowPicks();
        picks.pinsReading = true;
        StringBuilder told = new StringBuilder();
        // The rebuilt page asks while the first page's reading still runs.
        FlowPins.seed(null, picks, true, () -> told.append("old "));
        FlowPins.seed(null, picks, true, () -> told.append("new"));
        FlowPins.read(null, picks, FlowPins.pinsOf(Arrays.asList(PHONE)));
        assertEquals("new", told.toString());
        assertEquals("phone", order(picks.pins));
    }

    @Test
    public void aFlowThatEndsBeforeThePinsAreReadStillStoresThem() {
        android.content.Context context = RuntimeEnvironment.getApplication();
        FlowPicks picks = new FlowPicks();
        picks.pinsReading = true;
        FlowPins.save(context, picks);
        FlowPins.read(context, picks, FlowPins.pinsOf(Arrays.asList(PHONE, FILES)));
        assertEquals("phone files",
            order(LauncherConfigRepository.getInstance(context).loadPinnedItems()));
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
