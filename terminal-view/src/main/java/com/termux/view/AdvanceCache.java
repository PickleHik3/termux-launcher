package com.termux.view;

/**
 * The width each character draws at in each face, remembered so that a row is not measured again
 * for every cell. ASCII has a table of its own in the renderer; this holds everything else.
 *
 * <p>A fixed table with one place per slot: a character that lands on another's slot replaces it,
 * so it never grows and a screen's worth of any script stays in it. A renderer is rebuilt whenever
 * its faces or size change, so nothing here goes stale.
 */
final class AdvanceCache {

    /** The most faces a key can tell apart; a face past it is measured every time. */
    static final int MAX_FACES = 256;

    private static final int BITS = 10;

    /** A code point and a face, plus one so that zero marks an empty slot. */
    private final int[] mKeys = new int[1 << BITS];
    private final float[] mAdvances = new float[1 << BITS];

    private static int key(int face, int codePoint) {
        return codePoint * MAX_FACES + face + 1;
    }

    private static int slot(int key) {
        return (key * 0x9E3779B1) >>> (32 - BITS);
    }

    /** The remembered advance, or NaN when there is none. */
    float get(int face, int codePoint) {
        if (face < 0 || face >= MAX_FACES) return Float.NaN;
        final int key = key(face, codePoint);
        final int slot = slot(key);
        return mKeys[slot] == key ? mAdvances[slot] : Float.NaN;
    }

    void put(int face, int codePoint, float advance) {
        if (face < 0 || face >= MAX_FACES) return;
        final int key = key(face, codePoint);
        final int slot = slot(key);
        mKeys[slot] = key;
        mAdvances[slot] = advance;
    }

}
