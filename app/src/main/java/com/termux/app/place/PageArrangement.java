package com.termux.app.place;

import androidx.annotation.NonNull;

import com.termux.app.chrome.Dress;
import com.termux.app.chrome.DressResolver;
import com.termux.app.page.PageKind;
import com.termux.app.place.PlaceLayout.KeyboardForm;

/**
 * The layout one page wears, in the orientation the phone is in, as the keyboard's handle, the
 * surface popup and edit mode's Keyboard card change it: the keyboard's type, and putting the
 * keyboard or a bar away. The caller arranges the chrome again after a write.
 */
public final class PageArrangement {

    @NonNull private final PlaceLayoutStore mStore;
    @NonNull private final PageKind mPage;
    @NonNull private final PlaceOrientation mOrientation;

    public PageArrangement(@NonNull PlaceLayoutStore store, @NonNull PageKind page,
                           @NonNull PlaceOrientation orientation) {
        mStore = store;
        mPage = page;
        mOrientation = orientation;
    }

    /** The type the keyboard wears; a stored Split is worn as Docked and never rewritten. */
    @NonNull
    public KeyboardForm keyboardForm() {
        return KeyboardForm.worn(mStore.placeKeyboardForm(mOrientation));
    }

    public void setKeyboardForm(@NonNull KeyboardForm form) {
        if (form != keyboardForm()) mStore.setPlaceKeyboardForm(mOrientation, form);
    }

    /**
     * Turns the keyboard off: Home's always-on switch on a Home page, the layout's own switch,
     * which every window reads, anywhere else.
     */
    public void hideKeyboard() {
        if (mPage == PageKind.HOME) {
            if (mStore.isHomeKeyboardAlwaysOn()) mStore.setHomeKeyboardAlwaysOn(false);
            return;
        }
        PlaceLayoutStore layout = mStore.forVariant(dress().layout());
        if (layout.isKeyboardShown()) layout.setKeyboardShown(false);
    }

    /**
     * Puts {@code bar} away. It keeps the edge and the position it comes back to; a bar the page
     * does not wear is left as it is.
     */
    public void hide(@NonNull Element bar) {
        Dress dress = dress();
        if (!dress.wears(bar)) return;
        PlaceLayoutStore layout = mStore.forVariant(dress.layout());
        Slot slot = layout.resolve(mOrientation).slot(bar);
        if (!slot.hidden) layout.setSlot(mOrientation, bar, slot.withHidden(true));
    }

    @NonNull
    private Dress dress() {
        return DressResolver.of(mStore).dressOf(mPage);
    }
}
