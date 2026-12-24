package com.termux.app.place;

import androidx.annotation.NonNull;

import com.termux.app.chrome.Dress;
import com.termux.app.chrome.DressResolver;
import com.termux.app.page.PageKind;
import com.termux.app.place.PlaceLayout.KeyboardForm;

/**
 * The keyboard's options on one page, in the orientation the phone is in, as the keyboard's handle,
 * the surface popup and edit mode's Keyboard card change them: its type, and turning it off. The
 * caller arranges the chrome again after a write.
 */
public final class KeyboardOptions {

    @NonNull private final PlaceLayoutStore mStore;
    @NonNull private final PageKind mPage;
    @NonNull private final PlaceOrientation mOrientation;

    public KeyboardOptions(@NonNull PlaceLayoutStore store, @NonNull PageKind page,
                           @NonNull PlaceOrientation orientation) {
        mStore = store;
        mPage = page;
        mOrientation = orientation;
    }

    /** The type the keyboard wears; a stored Split is worn as Docked and never rewritten. */
    @NonNull
    public KeyboardForm form() {
        return KeyboardForm.worn(mStore.placeKeyboardForm(mOrientation));
    }

    public void setForm(@NonNull KeyboardForm form) {
        if (form != form()) mStore.setPlaceKeyboardForm(mOrientation, form);
    }

    /**
     * Turns the keyboard off: Home's always-on switch on a Home page, the layout's own switch,
     * which every window reads, anywhere else.
     */
    public void turnOff() {
        if (mPage == PageKind.HOME) {
            if (mStore.isHomeKeyboardAlwaysOn()) mStore.setHomeKeyboardAlwaysOn(false);
            return;
        }
        PlaceLayoutStore layout = mStore.forVariant(dress().layout());
        if (layout.isKeyboardShown()) layout.setKeyboardShown(false);
    }

    @NonNull
    private Dress dress() {
        return DressResolver.of(mStore).dressOf(mPage);
    }
}
