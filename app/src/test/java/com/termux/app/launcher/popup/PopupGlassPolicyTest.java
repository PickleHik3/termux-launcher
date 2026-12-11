package com.termux.app.launcher.popup;

import com.termux.app.window.WindowLayer;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

/** Where a popup stands under Terl and what it wears (decisions 9 and 10). */
public class PopupGlassPolicyTest {

    @Test
    public void withTerlOffEveryPopupKeepsItsWindow() {
        for (WindowLayer layer : WindowLayer.values()) {
            assertFalse(layer.name(), PopupGlassPolicy.hostedInLayer(false, layer));
        }
        assertFalse(PopupGlassPolicy.hostedInLayer(false, null));
    }

    @Test
    public void underTerlAPopupFromTheRecordedLayersStandsInTheSheets() {
        assertEquals(WindowLayer.SHEETS, PopupGlassPolicy.LAYER);
        assertTrue(PopupGlassPolicy.hostedInLayer(true, WindowLayer.GROUND));
        assertTrue(PopupGlassPolicy.hostedInLayer(true, WindowLayer.PAGES));
        assertTrue(PopupGlassPolicy.hostedInLayer(true, WindowLayer.CHROME));
        assertTrue(PopupGlassPolicy.hostedInLayer(true, WindowLayer.SHEETS));
    }

    @Test
    public void aPopupFromAboveTheSheetsOrFromNoLayerKeepsItsWindow() {
        // The editor and the notices stand over the sheets and beyond the recorder's root.
        assertFalse(PopupGlassPolicy.hostedInLayer(true, WindowLayer.EDITOR));
        assertFalse(PopupGlassPolicy.hostedInLayer(true, WindowLayer.NOTICES));
        assertFalse(PopupGlassPolicy.hostedInLayer(true, null));
    }

    @Test
    public void onlyAHostedPopupWithABlurAsksForLive() {
        assertTrue(PopupGlassPolicy.asksLive(true, true, 12));
        assertFalse("no blur: the solid card", PopupGlassPolicy.asksLive(true, true, 0));
        assertFalse("a window of its own: the solid card", PopupGlassPolicy.asksLive(true, false, 12));
        assertFalse(PopupGlassPolicy.asksLive(false, true, 12));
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
        assertEquals(PopupGlassPolicy.Kind.LIVE, PopupGlassPolicy.kind(true, true, 12));
        assertEquals(PopupGlassPolicy.Kind.CLEAR, PopupGlassPolicy.kind(true, true, 0));
        assertEquals(PopupGlassPolicy.Kind.SOLID, PopupGlassPolicy.kind(true, false, 0));
        assertEquals(PopupGlassPolicy.Kind.SOLID, PopupGlassPolicy.kind(true, false, 12));
        assertEquals(PopupGlassPolicy.Kind.SOLID, PopupGlassPolicy.kind(false, true, 0));
        assertTrue(PopupGlassPolicy.Kind.CLEAR.seesThrough());
        assertTrue(PopupGlassPolicy.Kind.LIVE.seesThrough());
        assertFalse(PopupGlassPolicy.Kind.SOLID.seesThrough());
    }
}
