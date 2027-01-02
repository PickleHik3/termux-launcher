package com.termux.app.place;

import androidx.annotation.NonNull;

/**
 * Whose layout a stored {@code layout.*} key belongs to, as the scope in its name. Pages wear
 * Home's ({@link #HOME}) or the Terminal's ({@link #NORMAL}); the others name what older releases
 * kept, for the upgrade and for a downgrade.
 */
final class LayoutVariant {

    /** The Terminal's, worn by every page but Home's. It has no scope. */
    static final LayoutVariant NORMAL = new LayoutVariant("");
    /** What minimal mode stood in, until 2.0. */
    static final LayoutVariant MINIMAL = new LayoutVariant("minimal.");
    static final LayoutVariant HOME = new LayoutVariant("home.");
    /** The Display's in older releases: its keys route to the Terminal's document. */
    static final LayoutVariant DISPLAY = new LayoutVariant("display.");
    /** The Assistant's in older releases, routed as the Display's. */
    static final LayoutVariant ASSISTANT = new LayoutVariant("assistant.");

    /** The layouts older releases held, in the order the upgrade walks them. */
    private static final LayoutVariant[] HELD = {NORMAL, MINIMAL, HOME};

    @NonNull private final String mKeyScope;

    private LayoutVariant(@NonNull String keyScope) {
        mKeyScope = keyScope;
    }

    /** The layouts older releases held: the Terminal's, minimal mode's and Home's. */
    @NonNull
    static LayoutVariant[] values() {
        return HELD.clone();
    }

    /** The layout page {@code pageId} held of its own (ADR 0015, retired by ADR 0020). */
    @NonNull
    static LayoutVariant page(int pageId) {
        return new LayoutVariant("page" + pageId + ".");
    }

    /** The part of a key that names this layout: empty for the Terminal's. */
    @NonNull
    String keyScope() {
        return mKeyScope;
    }

    @NonNull
    @Override
    public String toString() {
        return "layout." + mKeyScope;
    }
}
