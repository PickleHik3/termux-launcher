package com.termux.app.tiling.desktop;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertNull;

import com.termux.app.look.MemoryLookStore;
import com.termux.app.look.StoredTrmxLookStore;
import com.termux.app.look.TrmxGlass;
import com.termux.app.look.TrmxLookStore;
import com.termux.app.look.TrmxLooks;
import com.termux.app.look.TrmxSurface;

import org.junit.Test;

public class PaneGroundTintTest {

    private static final int GROUND = 0xFF101820;

    /** A mix that moves every channel by the amount, so a skipped or applied Tint shows. */
    private static final PaneGroundTint.Mix MIX = (hue, amount, background) ->
        (background & 0xFF000000) | Math.min(0xFFFFFF, (background & 0xFFFFFF) + amount * 0x010101);

    private final TrmxLookStore store = new StoredTrmxLookStore(new MemoryLookStore());

    private TrmxGlass.Worn panes(String tint) {
        store.pick(TrmxLooks.TINTED, true);
        store.setTint(tint);
        return TrmxGlass.resolve(TrmxSurface.WINDOWS, store);
    }

    @Test
    public void autoLeavesGroundsAloneEvenWhenThePresetHasATintAmount() {
        TrmxGlass.Worn auto = panes(TrmxLookStore.TINT_AUTO);
        assertNull(auto.tintHue);
        assertNotEquals("the preset carries an amount", 0, auto.tintAmountPercent);
        assertEquals(GROUND, PaneGroundTint.shell(auto, MIX, GROUND));
        assertEquals(GROUND, PaneGroundTint.flat(auto, MIX, GROUND));
    }

    @Test
    public void aNamedHueMovesBothGrounds() {
        TrmxGlass.Worn tinted = panes(TrmxLookStore.TINT_PRIMARY);
        assertNotEquals(GROUND, PaneGroundTint.flat(tinted, MIX, GROUND));
        // The shell moves by the Tint's difference over no Tint; the alpha stays the ground's.
        int shell = PaneGroundTint.shell(tinted, MIX, GROUND);
        assertEquals(GROUND & 0xFF000000, shell & 0xFF000000);
        assertEquals(PaneLook.withTintShift(GROUND, GROUND, GROUND + tinted.tintAmountPercent * 0x010101), shell);
    }

    @Test
    public void theLiveCollaboratorAnswersFromTheCurrentLookAndLeavesGroundsWithoutOne() {
        TrmxGlass.Worn auto = panes(TrmxLookStore.TINT_AUTO);
        assertEquals(GROUND, new PaneGroundTint(() -> auto, MIX).flat(GROUND));
        TrmxGlass.Worn tinted = panes(TrmxLookStore.TINT_PRIMARY);
        PaneGroundTint live = new PaneGroundTint(() -> tinted, MIX);
        assertEquals(PaneGroundTint.flat(tinted, MIX, GROUND), live.flat(GROUND));
        assertEquals(PaneGroundTint.shell(tinted, MIX, GROUND), live.shell(GROUND));
        PaneGroundTint none = new PaneGroundTint(() -> null, MIX);
        assertEquals(GROUND, none.flat(GROUND));
        assertEquals(GROUND, none.shell(GROUND));
    }
}
