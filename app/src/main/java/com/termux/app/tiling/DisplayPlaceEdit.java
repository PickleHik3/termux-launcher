package com.termux.app.tiling;

/**
 * Adds and takes away the Display place (ADR 0055): the tiling desktop's, asked by the Overviews.
 * The place stands in the stack as {@link TilingStack#addDisplayPlace} puts it.
 */
public interface DisplayPlaceEdit {

    /** Adds the Display place at {@code number}; its number, or 0 when there is one already. */
    int addDisplayPlace(int number);

    /** Takes the Display place away; nothing closes. False when there is none. */
    boolean removeDisplayPlace();
}
