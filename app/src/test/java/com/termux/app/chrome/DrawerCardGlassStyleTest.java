package com.termux.app.chrome;

import static org.junit.Assert.assertEquals;

import com.termux.app.look.MemoryLookStore;
import com.termux.app.look.StoredTrmxLookStore;
import com.termux.app.look.TrmxLookStore;
import com.termux.app.look.TrmxLooks;
import com.termux.shared.termux.settings.preferences.LookGrid;

import org.junit.Test;

/** The drawer's section switch reads the sheets' look the drawer card reads: one number. */
public class DrawerCardGlassStyleTest {

    private final TrmxLookStore trmx = new StoredTrmxLookStore(new MemoryLookStore());
    private final ElementGlass v1 = SheetGlass.of(new LookGrid(new LookGrid.MemoryStore()));

    @Test
    public void underTrmxTheSwitchWearsTheCardsOpacity() {
        trmx.pick(TrmxLooks.SOLID, true);
        SheetLook.Look sheets = SheetLook.sheets(trmx, null);
        assertEquals(sheets.opacityPercent / 100f, DrawerCardGlassStyle.opacityOf(sheets), 0f);
        trmx.pick(TrmxLooks.CLEAR, true);
        SheetLook.Look clear = SheetLook.sheets(trmx, null);
        assertEquals(clear.opacityPercent / 100f, DrawerCardGlassStyle.opacityOf(clear), 0f);
    }

    @Test
    public void withTrmxOffTheSwitchWearsV1sSheetOpacity() {
        assertEquals(v1.tintAlpha(), DrawerCardGlassStyle.opacityOf(SheetLook.sheets(null, v1)), 0f);
        assertEquals(0.5f, DrawerCardGlassStyle.opacityOf(null), 0f);
    }
}
