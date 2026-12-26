package com.termux.app.place;

import androidx.annotation.NonNull;

import com.termux.app.page.PageKind;

/**
 * The room each page of Home's wall leaves under its content at rest: the docked keyboard's band
 * where the page has it up, the gap under it and the phone keyboard's lift. Read from the page's
 * own rest, so it is the same number whichever page is in front.
 */
public final class RestRoom {

    public interface Host {
        /** The page the wall is committed to. */
        @NonNull PageKind front();

        /** How the page on screen is laid out. */
        @NonNull PlaceLayout layout();

        /** The layout {@code page} rests in. */
        @NonNull PlaceLayout restLayout(@NonNull PageKind page);

        /** The gap under the keyboard's container in this Style. */
        int keyboardEdgeGapPx(boolean floating);

        /** The keyboard's height: as shown, or as last measured while it is down. */
        int keyboardHeightPx();

        int imeLiftPx();

        boolean homeKeyboardAlwaysOn();
    }

    @NonNull private final Host mHost;

    public RestRoom(@NonNull Host host) {
        mHost = host;
    }

    /** The room {@code page} leaves with its keyboard up or down. */
    public int px(@NonNull PageKind page, boolean keyboardUp) {
        PlaceLayout own = mHost.restLayout(page);
        KeyboardRoom.RestInput in = new KeyboardRoom.RestInput(
            mHost.keyboardEdgeGapPx(own.floating), own.home ? PageKind.HOME : PageKind.TERMINAL);
        in.imeLiftPx = mHost.imeLiftPx();
        in.homeKeyboardAlwaysOn = mHost.homeKeyboardAlwaysOn();
        in.keyboardShown = keyboardUp;
        in.keyboardHeightPx = Math.max(0, mHost.keyboardHeightPx());
        in.keyboardOverlays = KeyboardOverlayPolicy.overlays(page,
            page == mHost.front() ? mHost.layout() : own);
        return PageRoom.bottomInsetPx(in);
    }
}
