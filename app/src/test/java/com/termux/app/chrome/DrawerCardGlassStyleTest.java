package com.termux.app.chrome;

import static org.junit.Assert.assertEquals;

import com.termux.app.look.MemoryLookStore;
import com.termux.app.look.StoredTerlLookStore;
import com.termux.app.look.TerlLookStore;
import com.termux.app.look.TerlLooks;
import com.termux.shared.termux.settings.preferences.LookGrid;

import org.junit.Test;

/** The drawer's section switch reads the sheets' look the drawer card reads: one number. */
public class DrawerCardGlassStyleTest {

    private final TerlLookStore terl = new StoredTerlLookStore(new MemoryLookStore());
    private final ElementGlass v1 = SheetGlass.of(new LookGrid(new LookGrid.MemoryStore()));

    @Test
    public void underTerlTheSwitchWearsTheCardsOpacity() {
        terl.pick(TerlLooks.SOLID, true);
        SheetLook.Look sheets = SheetLook.sheets(terl, null);
        assertEquals(sheets.opacityPercent / 100f, DrawerCardGlassStyle.opacityOf(sheets), 0f);
        terl.pick(TerlLooks.CLEAR, true);
        SheetLook.Look clear = SheetLook.sheets(terl, null);
        assertEquals(clear.opacityPercent / 100f, DrawerCardGlassStyle.opacityOf(clear), 0f);
    }

    @Test
    public void withTerlOffTheSwitchWearsV1sSheetOpacity() {
        assertEquals(v1.tintAlpha(), DrawerCardGlassStyle.opacityOf(SheetLook.sheets(null, v1)), 0f);
        assertEquals(0.5f, DrawerCardGlassStyle.opacityOf(null), 0f);
    }
}
