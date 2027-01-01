package com.termux.app.place;

import androidx.annotation.NonNull;

import com.termux.app.place.PlaceLayout.KeyboardForm;

/**
 * The keyboard's type in the orientation the phone is in, one for every page, as the keyboard's
 * handle, the surface popup and edit mode's Keyboard card change it. The caller arranges the chrome
 * again after a write.
 */
public final class KeyboardOptions {

    @NonNull private final PlaceLayoutStore mStore;
    @NonNull private final PlaceOrientation mOrientation;

    public KeyboardOptions(@NonNull PlaceLayoutStore store, @NonNull PlaceOrientation orientation) {
        mStore = store;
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
}
