package com.termux.app;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

/** An empty Home page as it was before the Undo of its add took it away, to be made again. */
final class KeptHomePage {
    @Nullable final String name;
    @NonNull final java.util.Map<String, Object> look;

    KeptHomePage(@Nullable String name, @NonNull java.util.Map<String, Object> look) {
        this.name = name;
        this.look = look;
    }
}
