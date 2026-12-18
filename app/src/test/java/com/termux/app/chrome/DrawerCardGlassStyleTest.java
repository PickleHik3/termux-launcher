package com.termux.app.chrome;

import static org.junit.Assert.assertEquals;

import com.termux.app.look.MemoryLookStore;
import com.termux.app.look.StoredTrmxLookStore;
import com.termux.app.look.TrmxLookStore;
import com.termux.app.look.TrmxLooks;

import org.junit.Test;

/** The drawer's section switch reads the sheets' look the drawer card reads: one number. */
public class DrawerCardGlassStyleTest {

    private final TrmxLookStore trmx = new StoredTrmxLookStore(new MemoryLookStore());

    @Test
    public void underTrmxTheSwitchWearsTheCardsOpacity() {
        trmx.pick(TrmxLooks.SOLID, true);
        com.termux.app.look.TrmxGlass.Worn sheets = SheetLook.sheets(trmx);
        assertEquals(sheets.opacityPercent / 100f, DrawerCardGlassStyle.opacityOf(sheets), 0f);
        trmx.pick(TrmxLooks.CLEAR, true);
        com.termux.app.look.TrmxGlass.Worn clear = SheetLook.sheets(trmx);
        assertEquals(clear.opacityPercent / 100f, DrawerCardGlassStyle.opacityOf(clear), 0f);
    }

    @Test
    public void withNoLookTheSwitchWearsHalf() {
        assertEquals(0.5f, DrawerCardGlassStyle.opacityOf(null), 0f);
    }
}
