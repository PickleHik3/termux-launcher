package com.termux.app.chrome;

/**
 * The edges of a glass surface, as the {@link GlassRefraction} seam bits, so a set of them can be
 * handed to a frost or a stack as it is.
 */
public final class ChromeEdgeRule {

    private ChromeEdgeRule() {}

    public static final int NONE = 0;
    public static final int LEFT = GlassRefraction.SEAM_LEFT;
    public static final int TOP = GlassRefraction.SEAM_TOP;
    public static final int RIGHT = GlassRefraction.SEAM_RIGHT;
    public static final int BOTTOM = GlassRefraction.SEAM_BOTTOM;
    public static final int ALL = LEFT | TOP | RIGHT | BOTTOM;
}
