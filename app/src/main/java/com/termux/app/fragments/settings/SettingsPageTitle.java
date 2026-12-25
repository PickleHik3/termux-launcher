package com.termux.app.fragments.settings;

import androidx.annotation.Nullable;

/**
 * A settings screen whose title says what it holds now (the install screen: what is installed), not
 * only which screen it is. Settings asks it whenever it writes the title itself, so the screen's own
 * is not written over as the back stack settles.
 */
public interface SettingsPageTitle {

    /** The title now; null for the one the screen was opened with. */
    @Nullable CharSequence settingsPageTitle();
}
