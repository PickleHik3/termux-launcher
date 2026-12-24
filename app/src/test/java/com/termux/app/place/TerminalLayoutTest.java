package com.termux.app.place;

import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;

import com.termux.app.page.PageKind;
import com.termux.app.place.layout.LayoutKind;
import com.termux.app.place.layout.LayoutsJson;

import org.junit.Test;

/**
 * Terminal, Display and Assistant pages are one Terminal (ADR 0025): one layout document, whichever
 * scope a key names; each place keeps only its remembered keyboard.
 */
public class TerminalLayoutTest {

    @Test
    public void theRetiredScopesRouteToTheTerminalsDocument() {
        for (String scope : new String[]{"", "display.", "assistant."}) {
            LayoutDocumentPrefs.Route route =
                LayoutDocumentPrefs.route("layout." + scope + "portrait.bar_order");
            assertSame(scope, LayoutKind.TERMINAL, route.kind);
        }
        for (PageKind kind : new PageKind[]{PageKind.TERMINAL, PageKind.DISPLAY,
                PageKind.ASSISTANT}) {
            LayoutDocumentPrefs.Route route = LayoutDocumentPrefs.route(
                LayoutKeys.kindKey(kind, PlaceOrientation.PORTRAIT, Element.APPS));
            assertSame(kind.name(), LayoutKind.TERMINAL, route.kind);
        }
        assertSame(LayoutKind.HOME, LayoutDocumentPrefs.route(
            LayoutKeys.kindKey(PageKind.HOME, PlaceOrientation.PORTRAIT, Element.APPS)).kind);
    }

    @Test
    public void eachPlaceKeepsItsOwnRememberedKeyboard() {
        assertSame(LayoutKind.TERMINAL, LayoutDocumentPrefs.route(LayoutKeys.memoryKey(
            PageKind.TERMINAL, LayoutsJson.KEYBOARD_OPEN)).kind);
        assertNull(LayoutDocumentPrefs.route(LayoutKeys.memoryKey(
            PageKind.DISPLAY, LayoutsJson.KEYBOARD_OPEN)));
        assertNull(LayoutDocumentPrefs.route(LayoutKeys.memoryKey(
            PageKind.ASSISTANT, LayoutsJson.KEYBOARD_OPEN)));
    }

}
