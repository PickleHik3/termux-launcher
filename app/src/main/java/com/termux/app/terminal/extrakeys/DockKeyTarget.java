package com.termux.app.terminal.extrakeys;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.page.PageKind;

/**
 * Where the Dock's keys type, followed so that a CTRL or ALT armed on the Dock is dropped once the
 * keys go somewhere else: another place, or on Home a floating terminal taking or giving back the
 * focus. The first look only notes it.
 */
public final class DockKeyTarget {

    @Nullable private PageKind mTarget;

    /** Notes where the keys go now, clearing {@code modifiers} when that moved. */
    public void sync(@Nullable PageKind settledPlace, boolean homeFloatFocused,
                     @NonNull ExtraKeyModifiers modifiers) {
        PageKind target = of(settledPlace, homeFloatFocused);
        if (mTarget != null && target != mTarget) modifiers.clear();
        mTarget = target;
    }

    /** Display, Assistant and Home keep their own; the rest, a focused Home terminal too, is the Terminal's. */
    @NonNull
    static PageKind of(@Nullable PageKind settledPlace, boolean homeFloatFocused) {
        if (settledPlace == null) return PageKind.TERMINAL;
        switch (settledPlace) {
            case DISPLAY:
            case ASSISTANT:
                return settledPlace;
            case HOME:
                return homeFloatFocused ? PageKind.TERMINAL : PageKind.HOME;
            default:
                return PageKind.TERMINAL;
        }
    }
}
