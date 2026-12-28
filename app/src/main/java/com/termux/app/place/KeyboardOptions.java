package com.termux.app.place;

import androidx.annotation.NonNull;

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

    /** The type the keyboard wears. */
    @NonNull
    public KeyboardForm form() {
        return mStore.placeKeyboardForm(mOrientation);
    }

    public void setForm(@NonNull KeyboardForm form) {
        if (form != form()) mStore.setPlaceKeyboardForm(mOrientation, form);
    }

    /**
     * Turns the keyboard off with the layout's own switch, which every window reads. Home has no
     * switch: its keyboard only goes down.
     */
    public void turnOff() {
        if (mPage == PageKind.HOME) return;
        if (mStore.isKeyboardShown()) mStore.setKeyboardShown(false);
    }
}
