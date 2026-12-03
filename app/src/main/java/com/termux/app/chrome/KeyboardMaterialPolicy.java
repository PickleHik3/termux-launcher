package com.termux.app.chrome;

import androidx.annotation.NonNull;

import com.termux.app.place.PlaceLayout.KeyboardForm;

/**
 * What material the in-app keyboard renders, given the form it is in, whether the place it is
 * on lets it lie over the content instead of shrinking it, and whether that place is Home.
 *
 * <p>The rule is one sentence: <em>overlays are solid, the
 * dock is glass, and Home is glass</em>. Anything lying over content is one opaque Material surface — no wallpaper
 * crop, no frost, no glass slice, no rim — and it ignores the Keyboard surface's opacity and its
 * scheme background colour, because both describe how much of the wallpaper shows through a
 * material that is no longer there. The terminal's docked keyboard resizes the terminal around
 * itself, shares the dock's material, and keeps every one of them. The split keyboard is the
 * docked one with its keys parted: the host paints it exactly as it paints the docked keyboard,
 * and the parting shows that material.
 *
 * <p>The floating card is the other exception: it is glass on every place, like the docked
 * keyboard, so under Terl the card over the windows wears the glass the docked keyboard wears
 * (the host paints it on the card's frame, handle row included, anchored at the card's place).
 *
 * <p>Home is the exception to the overlay rule. Its keyboard lies over the page too, but what it
 * lies over is the wallpaper and the widgets beneath it, not text someone is reading (a Home float
 * gives the keyboard its room), so it wears the glass the docked keyboard wears, with its opacity.
 *
 * <p>The table this implements, {@code form × overlays × home → material}:
 *
 * <pre>
 * DOCKED,   resizing      -> GLASS  opacity applies  the shared dock material, unchanged
 * DOCKED,   overlay       -> SOLID  opacity ignored  one opaque fill, capsule radius or square
 * DOCKED,   overlay, Home -> GLASS  opacity applies  the dock's glass over the wallpaper
 * SPLIT,    any           -> as DOCKED                only the keys part
 * FLOATING, always        -> GLASS  opacity applies  the card wears the keyboard's glass, on every place
 * DOCKED,   overlay, Display  -> GLASS  opacity applies  see-through over the live display,
 *           display under the whole bed                   frosted where the compositor can blur
 * DOCKED,   overlay, Display  -> GLASS  opacity applies  the wallpaper glass, as in resize mode
 *           rows over the keyboard
 * DOCKED,   resizing, Display -> GLASS  opacity applies  the wallpaper glass, as on the Terminal
 * </pre>
 *
 * <p>A Display page is the second exception to the overlay rule. In both modes the keyboard wears
 * the Keyboard card's Display-pages look (Opacity, Tint, Frost). What lies behind the bed decides
 * how that glass is drawn. In overlay mode with the display under the whole bed, the glass crops
 * no wallpaper, the display shows through, and the frost is a blur layer under the bed
 * ({@link DisplayKeyboardBlurPolicy}). Where the bed lies partly or wholly over the wallpaper it
 * wears the ordinary wallpaper glass, one material from its top to its bottom and shared with the
 * dock's rows above it: in resize mode, and in overlay mode while rows stand over the keyboard,
 * since those take their room below the display at rest and the keyboard's lower strip then lies
 * in front of that room. See-through there, the bed would show the display above the display's
 * bottom edge and the wallpaper below it, and the frost, clipped to the display, would stop at
 * that edge too: two materials in one keyboard.
 *
 * <p>Pure, so the answer can be read and tested without a window: the activity only applies it.
 */
public final class KeyboardMaterialPolicy {

    private KeyboardMaterialPolicy() {}

    /** What the keyboard's surface host paints behind the keys. */
    public enum Material {
        /** The dock's blurred-wallpaper-and-tint stack, shared or keyboard-local. */
        GLASS,
        /** One opaque fill in the overlay surface role, {@code colorSurfaceContainerHigh}. */
        SOLID,
        /** Nothing at all: something else in the form already paints the panel. */
        NONE
    }

    /** The material the keyboard's surface host paints for one arrangement. */
    @NonNull
    public static Material hostMaterial(@NonNull KeyboardForm form, boolean overlays,
                                        boolean home) {
        return hostMaterial(form, overlays, home, false);
    }

    /** {@link #hostMaterial(KeyboardForm, boolean, boolean)} on a place that may be a Display page. */
    @NonNull
    public static Material hostMaterial(@NonNull KeyboardForm form, boolean overlays,
                                        boolean home, boolean display) {
        // The floating card is glass wherever it is parked: it lies over the windows, and its
        // glass is the docked keyboard's, not an opaque panel.
        if (form == KeyboardForm.FLOATING) return Material.GLASS;
        return overlays && !home && !display ? Material.SOLID : Material.GLASS;
    }

    /**
     * Whether the host's glass is the Display page's: see-through over the live display, with no
     * wallpaper frame of its own. Only in overlay mode with the display behind the whole bed
     * ({@code displayUnderWholeBed}, {@code KeyboardOverlayPolicy.contentUnderWholeBed}); in
     * resize mode, or with rows standing over the keyboard, the bed lies at least partly over the
     * wallpaper and wears the wallpaper glass from top to bottom. Only the docked and split
     * keyboard; a floating card wears its own glass over the wallpaper on a Display page too.
     */
    public static boolean seesThroughToDisplay(@NonNull KeyboardForm form, boolean overlays,
                                               boolean display, boolean displayUnderWholeBed) {
        return display && overlays && displayUnderWholeBed && form != KeyboardForm.FLOATING
            && hostMaterial(form, true, false, true) == Material.GLASS;
    }

    /**
     * Whether the Keyboard surface's opacity — and the scheme background colour that rides with
     * it — decides how this arrangement is painted. Only the glass does: an overlay is opaque by
     * definition, so a slider that says how much wallpaper shows through has nothing to say
     * about it. The side gap is not on this list; it applies to every form.
     */
    public static boolean opacityApplies(@NonNull KeyboardForm form, boolean overlays,
                                         boolean home) {
        return opacityApplies(form, overlays, home, false);
    }

    /** {@link #opacityApplies(KeyboardForm, boolean, boolean)} on a place that may be a Display page. */
    public static boolean opacityApplies(@NonNull KeyboardForm form, boolean overlays,
                                         boolean home, boolean display) {
        return hostMaterial(form, overlays, home, display) == Material.GLASS;
    }

    /**
     * Whether a {@link Material#SOLID} fill takes the capsule's corner. It follows the surface
     * shape exactly as the glass did: rounded while the shape is the capsule, square otherwise,
     * so switching a place to overlay mode never changes the keyboard's outline.
     */
    public static boolean solidFillIsRounded(@NonNull KeyboardForm form, boolean overlays,
                                             boolean home, boolean capsule) {
        return hostMaterial(form, overlays, home) == Material.SOLID && capsule;
    }

    /** A material that is not blending between two places: the host paints one of the table's rows. */
    public static final float NO_TRAVEL = -1f;

    /**
     * How solid the docked or split keyboard's host is while the wall stands {@code fraction} of the way
     * from one place to the next with the keyboard up on both: 0 is the glass, 1 the opaque panel,
     * and the panel's alpha in between. {@code from} and {@code toward} are the two places'
     * {@link #hostMaterial}s. At {@code fraction} 0 or 1 this is exactly the material the place at
     * rest paints, so the settle that follows changes nothing visible; the swap used to land whole
     * at settle, an opaque panel appearing over the glass in one frame.
     *
     * <p>{@link #NO_TRAVEL} when there is nothing to blend: the two places paint the same
     * material (a floating card is glass on every place), or one of them has the keyboard down
     * (it travels in or out as a whole, in the material of the place that has it up).</p>
     */
    public static float travelSolidness(@NonNull Material from, @NonNull Material toward,
                                        boolean fromKeyboardUp, boolean towardKeyboardUp,
                                        float fraction) {
        if (!fromKeyboardUp || !towardKeyboardUp) return NO_TRAVEL;
        if (from == toward || from == Material.NONE || toward == Material.NONE) return NO_TRAVEL;
        float clamped = fraction < 0f ? 0f : fraction > 1f ? 1f : fraction;
        float a = from == Material.SOLID ? 1f : 0f;
        float b = toward == Material.SOLID ? 1f : 0f;
        return a + (b - a) * clamped;
    }

    /**
     * Whether the keyboard host is dressed as a shown keyboard: the live keyboard, or, under
     * Floating, a crossing toward a rest that shows it ({@code arrivesAtKeyboard}), so the host
     * wears the arriving rest's own card through the travel and the landing finds it in place.
     * Docked keeps the live answer: its keyboard stands on the frame or the unified glass.
     */
    public static boolean dressedShown(boolean liveShown, boolean arrivesAtKeyboard,
                                       boolean floating) {
        return liveShown || (floating && arrivesAtKeyboard);
    }
}
