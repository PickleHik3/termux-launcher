package com.termux.app.place;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.shared.termux.settings.preferences.TermuxAppSharedPreferences.LayoutStyle;

/**
 * Tells the held arrangements when the wall's Style moved. The Style is a preference, not a part
 * of the layouts' revision, so a write to it (the Dock card's Form, an Undo of it) left the held
 * arrangements wearing the old one and the Dock drew as before. Allocation free.
 */
public final class ArrangementStyleWatch {

    @Nullable private LayoutStyle mSeen;

    /** True when {@code style} is not the one last seen; remembers it either way. */
    public boolean moved(@NonNull LayoutStyle style) {
        boolean moved = mSeen != style;
        mSeen = style;
        return moved;
    }
}
