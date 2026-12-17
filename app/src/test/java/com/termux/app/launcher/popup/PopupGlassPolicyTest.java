package com.termux.app.launcher.popup;

import com.termux.app.window.WindowLayer;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

/** Where a popup stands and what it wears (decisions 9 and 10). */
public class PopupGlassPolicyTest {

    @Test
    public void aPopupFromTheRecordedLayersStandsInTheSheets() {
        assertEquals(WindowLayer.SHEETS, PopupGlassPolicy.LAYER);
        assertTrue(PopupGlassPolicy.hostedInLayer(WindowLayer.GROUND));
        assertTrue(PopupGlassPolicy.hostedInLayer(WindowLayer.PAGES));
        assertTrue(PopupGlassPolicy.hostedInLayer(WindowLayer.CHROME));
        assertTrue(PopupGlassPolicy.hostedInLayer(WindowLayer.SHEETS));
    }

    @Test
    public void aPopupFromAboveTheSheetsOrFromNoLayerKeepsItsWindow() {
        // The editor and the notices stand over the sheets and beyond the recorder's root.
        assertFalse(PopupGlassPolicy.hostedInLayer(WindowLayer.EDITOR));
        assertFalse(PopupGlassPolicy.hostedInLayer(WindowLayer.NOTICES));
        assertFalse(PopupGlassPolicy.hostedInLayer(null));
    }

    @Test
    public void onlyAHostedPopupWithABlurAsksForLive() {
        assertTrue(PopupGlassPolicy.asksLive(true, 12));
        assertFalse("no blur: the solid card", PopupGlassPolicy.asksLive(true, 0));
        assertFalse("a window of its own: the solid card", PopupGlassPolicy.asksLive(false, 12));
    }

    @Test
    public void withoutALivePictureTheFillIsSolid() {
        assertEquals(255, PopupGlassPolicy.fillAlpha(false, 60));
        assertEquals(255, PopupGlassPolicy.fillAlpha(false, 0));
        assertEquals(0xFF123456, PopupGlassPolicy.fillColor(0x00123456, false, 60));
        assertEquals("the Tint colour's alpha is ignored",
            0xFF123456, PopupGlassPolicy.fillColor(0x80123456, false, 60));
    }

    @Test
    public void overALivePictureTheFillIsTheLooksOpacity() {
        assertEquals(153, PopupGlassPolicy.fillAlpha(true, 60));
        assertEquals(255, PopupGlassPolicy.fillAlpha(true, 100));
        assertEquals(0, PopupGlassPolicy.fillAlpha(true, -5));
        assertEquals(255, PopupGlassPolicy.fillAlpha(true, 140));
        assertEquals(0x99123456, PopupGlassPolicy.fillColor(0xFF123456, true, 60));
    }

    /** 2026-12-11: a Look with no Blur (Prism) made every popup a solid card; in the layer it is clear. */
    @Test
    public void aHostedPopupWithNoBlurIsTheLooksFillOverWhatIsBeneath() {
        assertEquals(PopupGlassPolicy.Kind.LIVE, PopupGlassPolicy.kind(true, 12));
        assertEquals(PopupGlassPolicy.Kind.CLEAR, PopupGlassPolicy.kind(true, 0));
        assertEquals(PopupGlassPolicy.Kind.SOLID, PopupGlassPolicy.kind(false, 0));
        assertEquals(PopupGlassPolicy.Kind.SOLID, PopupGlassPolicy.kind(false, 12));
        assertTrue(PopupGlassPolicy.Kind.CLEAR.seesThrough());
        assertTrue(PopupGlassPolicy.Kind.LIVE.seesThrough());
        assertFalse(PopupGlassPolicy.Kind.SOLID.seesThrough());
    }

    @Test
    public void aPopupOnGlassIsAFillAndElsewhereWearsTheLook() {
        assertTrue("from a sheet, on its glass", PopupGlassPolicy.standsOnGlass(WindowLayer.SHEETS, false));
        assertTrue("glass under its middle", PopupGlassPolicy.standsOnGlass(WindowLayer.CHROME, true));
        assertFalse("off the bar over the wallpaper", PopupGlassPolicy.standsOnGlass(WindowLayer.CHROME, false));
        assertFalse(PopupGlassPolicy.standsOnGlass(WindowLayer.PAGES, false));

        assertEquals(85, PopupGlassPolicy.fillFloorPercent(true, 20));
        assertEquals("a denser Look is kept", 92, PopupGlassPolicy.fillFloorPercent(true, 92));
        assertEquals("off glass the Look is worn", 20, PopupGlassPolicy.fillFloorPercent(false, 20));
    }
}
