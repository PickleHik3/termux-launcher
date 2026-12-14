package com.termux.app.controlbar;

/**
 * The capsule material (control bar refinement, "Capsules"), pure: the denser glass every capsule
 * of the bar wears (the Home pill, the Workspace chip and its bottom capsules, the status capsule,
 * Home's tools pill). A tint over the bar's glass, a fine border at a fifth of the ink and a faint
 * sheen in the top band, inside the outline. The numbers live here once; {@link CapsuleGlass}
 * draws them.
 */
public final class CapsuleLook {

    private CapsuleLook() {}

    /** The capsule's tint over the bar's glass, 52% of 255. */
    public static final int TINT_ALPHA = 133;
    /** The border's width, in dp. */
    public static final float BORDER_DP = 0.6f;
    /** The border's share of the ink's opacity. */
    public static final float BORDER_INK = 0.20f;
    /** The sheen's depth from the capsule's top, in dp (at most half the capsule's height). */
    public static final float SHEEN_BAND_DP = 12f;

    /** Which capsule: the status capsule's sheen is a little fainter than the others'. */
    public enum Role {
        PLACE(0.05f),
        TOOLS(0.05f),
        STATUS(0.04f);

        /** The sheen's opacity of white at its top edge. */
        public final float sheen;

        Role(float sheen) {
            this.sheen = sheen;
        }
    }

    /** The sheen's white at the top edge, of 255; none when {@code sheenOn} is false. */
    public static int sheenAlpha(Role role, boolean sheenOn) {
        return sheenOn ? Math.round(255f * role.sheen) : 0;
    }

    /** The border's opacity, of 255. */
    public static int borderAlpha() {
        return Math.round(255f * BORDER_INK);
    }

    /** The sheen's depth on a capsule {@code heightPx} tall at {@code density}. */
    public static float sheenBandPx(float heightPx, float density) {
        return Math.max(0f, Math.min(SHEEN_BAND_DP * density, heightPx / 2f));
    }

    /**
     * Whether the sheen is drawn: not under battery saver or the system's high-contrast asks
     * (outline text and the contrast level, as the deck's reflections take them), which keep the
     * border and the tint.
     */
    public static boolean sheenWanted(boolean batterySaver, boolean outlineText,
                                      boolean highContrast) {
        return !(batterySaver || outlineText || highContrast);
    }
}
