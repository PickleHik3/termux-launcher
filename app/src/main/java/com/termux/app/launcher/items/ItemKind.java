package com.termux.app.launcher.items;

/**
 * What a placed thing is. A built-in widget and an app widget are both {@link #WIDGET} (Home's
 * {@code BUILTIN} and {@code APP_WIDGET}); the dock's launcher entries (the Terminal entry, the
 * Drawer tile, New terminal) are {@link #APP} with their {@code launcher:entry} reference.
 */
public enum ItemKind {
    APP,
    FOLDER,
    SHORTCUT,
    WIDGET
}
