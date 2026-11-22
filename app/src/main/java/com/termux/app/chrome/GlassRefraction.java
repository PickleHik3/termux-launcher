package com.termux.app.chrome;

import android.graphics.BitmapShader;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.RuntimeShader;
import android.graphics.Shader;
import android.os.Build;

import androidx.annotation.ChecksSdkIntAtLeast;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.RequiresApi;

import com.termux.shared.logger.Logger;
import com.termux.shared.termux.settings.preferences.TermuxAppSharedPreferences;
import com.termux.shared.termux.settings.preferences.TermuxPreferenceConstants.TERMUX_APP;

import java.util.Arrays;

/**
 * The one AGSL glass every surface refracts through (API 33+).
 *
 * <p>What separates real glass from frosted polymer is that glass <em>bends</em> light at its
 * edges and catches a crisp highlight there, instead of only diffusing it. The program samples
 * the blurred wallpaper and, within a band along the surface's rounded-rect rim, pulls the sample
 * inward along the rim's own normal on Haze's edge profile: the whole bend at the rim, under a
 * third of it a quarter of the way in, under a tenth half way and nothing at the band's inner
 * edge, so the bend reads as a narrow ring round a face that samples exactly where it is. How far
 * the rim reaches in for its picture is held at half the surface's short side, Haze's plain cap,
 * so a small pane never shows the other edge's picture. Across the outermost dp the pull eases
 * back to nothing, as Haze's edge softness does, so the outline's own pixel shows the picture just
 * outside it and the glass is continuous with the wallpaper there.</p>
 * <p>The outline gathers the wallpaper's own light: the sample is brightened in proportion to
 * itself, most toward one key light up and to the left with a quarter share all round, over a
 * faintly darkened edge, fading inward over about a dp and a half, and less over a pale backdrop,
 * so the edge reads as the wallpaper's colour caught at the outline rather than a white line drawn
 * on it. That is the glass at rest, on every surface. Only while a slab is live does the light
 * gather into a sharp glint that travels with its pose, with a faint one facing away and a darker
 * edge ({@link #glintWeight}); it fades back to the rest look as the springs settle. The brightening
 * is held under the headroom the sample's brightest channel has left, so no channel clips and a
 * pale sky's edge stays blue rather than turning white or cyan. The light is fixed material, not
 * a knob, and every surface that runs the program wears it. Where a clearer picture of the wallpaper is handed in
 * ({@link Program#setClarityInput}), the band shows it through the bend in place of the frost,
 * growing clearer toward the rim, which is what a thick glass edge does to what is behind it.
 * Dispersion splits the bent picture into red and blue at the corners, in step with how far it is
 * bent there, the way a prism fans out white light; the middle of a straight edge takes none.
 * Through a frosted rim that split is blurred away, so the corners' gathered light is split as
 * well, red's a little further in than blue's, giving way as the rim's picture clears. That is
 * the Edge slider up to Glint, its 40; past it the outline's light splits all the way round, a
 * cool fringe on the outline itself and a warm one right against it inside, balanced so the edge
 * keeps its hue and strong enough to keep its own colours through the tint, on clear and frosted
 * glass alike. A
 * pressed extra key adds a lens that magnifies toward the key's centre and eases to nothing at its
 * pill rim, and a finger resting on the glass ({@link Program#setTouch}) lights the rim nearest
 * it, scatters a faint glow under it and draws the picture very slightly toward it.</p>
 * <p>Clear's face terms, each a Look field that is 0, and skipped, for every other Look. Face
 * clarity ({@code uFaceClarity}) shows the clearer picture through the face by that share, where
 * one is handed in, so the face is nearly the backdrop itself and the edge carries the glass. Dim
 * ({@code uDim}) tones the face after that: a bright backdrop is darkened toward black, up to 35%
 * over white, so white content stays legible, and a dark one is lifted a touch toward white, 6%
 * over black; both fade out with the surface's size, full at a short side of 200 dp or under and
 * gone at 320 dp, so a large content surface such as a terminal pane keeps its frost (Apple keeps
 * Clear for controls, not content). The rim's gathered light comes after the tone and is not toned. The tone is a wallpaper's, so it
 * runs only where a frame is the content ({@link Program#setInput}), never under a {@code RenderEffect},
 * whose content is the view's own icons and text. Size lens
 * ({@code uSizeLens}) scales the band and the bend by the surface's short side against 72 dp, from
 * three quarters to one and a half times, so a larger surface reads thicker; the half-short-side
 * cap still holds over the scaled band.</p>
 * <p>It used to live in the activity as the dock's own effect. It is one program now, with two
 * ways in: as a {@code RenderEffect} over a view's finished pixels, which is what the dock and
 * the under-pill strip still do (the content is the view, so the aim is identity), and as the
 * paint shader a {@link SharedFrameDrawable} or a pane slab draws the shared frame through, with
 * that frame's {@link BitmapShader} as the child input and the surface's aim — the same matrix
 * the plain draw uses — handed over as uniforms, so the frame is sampled at the surface's live
 * screen position and bent per pixel in one pass, with no offscreen layer per surface.</p>
 *
 * <p>Nothing here animates. Uniforms are written only when what they describe moved — the
 * surface, the parallax, a knob — so a surface at rest costs nothing; a slide costs one uniform
 * write per moved frame and no allocation. Living glass is the caller's animation as well: a pane
 * that moves writes {@code uLag} from its {@link GlassMotionLight} on the frames its spring moves,
 * which deforms the bend the program already draws; every term it adds is skipped at 0, and at
 * rest it is 0. A press deforms nothing: a rigid slab does not dent under a finger, and the dent
 * that once did read as a ripple (the user, 2026-10-20). A pane that tips as well — the wall's plank
 * under a dragging finger, a held border's press, a pane's own press rig — writes {@code uTilt}
 * ({@link Program#setTilt}): the picture through the face is carried toward the edge going away,
 * as a tilted slab displaces what is behind it, and the rim's lean takes the tilt on top of the
 * lag's. Flat, it is 0 and draws nothing new. While the slab is live the gathered light
 * narrows into a glint under a key light the tilt and the lag's lean turn ({@code uKeyLight},
 * {@link #keyLight}) as a light fixed in the world turns in the tipping plate's frame, so the
 * glint travels round the corners with the pose, and its rim clears toward the clearer frame
 * where it has one, so the bend has detail to move (glass-perception-research-2026-10-20). Both
 * fade with the springs, and a slab at rest wears the rest look exactly.</p>
 */
public final class GlassRefraction {

    private GlassRefraction() {}

    /**
     * The blur radius, in dp, of the clearer frame a surface hands in for the bent edge to show
     * ({@link Program#setClarityInput}): a touch of blur so the upscale does not alias, kept under
     * the pre-blur's 25 px script radius so the frame stays full size. A surface whose own frost
     * is this clear or clearer takes none.
     */
    public static final int CLARITY_RADIUS_DP = 2;

    /** True on phones that run an AGSL shader at all. Everything below is reachable only then. */
    @ChecksSdkIntAtLeast(api = Build.VERSION_CODES.TIRAMISU)
    public static boolean available() {
        return Build.VERSION.SDK_INT >= FancierGlassPolicy.MIN_SDK;
    }

    // ------------------------------------------------------------------------------ the look

    /**
     * A surface's glass as stored, as one value: how far the picture is bent under the rim, how
     * far in from the rim the bend reaches, how far the colours part at the corners, and how clear
     * the wallpaper shows through the bent edge. It also carries the stored edge light and
     * specular, which the program no longer reads: the edge's light is fixed material. Stored in
     * dp and percent so two reads compare equal whatever the screen's density; the program
     * converts when it is handed one.
     */
    public static final class Look {

        /** The numbers the dock's refraction always ran with; the default mode is exactly this. */
        @NonNull public static final Look DEFAULT = new Look(
            TERMUX_APP.DEFAULT_VALUE_FANCIER_GLASS_BEND,
            TERMUX_APP.DEFAULT_VALUE_FANCIER_GLASS_EDGE_WIDTH,
            TERMUX_APP.DEFAULT_VALUE_FANCIER_GLASS_EDGE_LIGHT);

        /**
         * The outermost width the pull eases in across: 1 dp and never under 2 px (Haze's edge
         * softness and its sample step), so the outline's own pixel shows the picture just
         * outside it. The program's {@code kRimDp} and {@code kMinRimPx}.
         */
        static final float RIM_WIDTH_DP = 1f;
        static final float MIN_RIM_WIDTH_PX = 2f;

        /**
         * The deepest the pull may reach at the rim, as a share of the band: one and a half times
         * it. Every Look the editor writes sits under it; it only holds an odd stored pair.
         */
        static final float MAX_PULL_SHARE = 1.5f;

        // The Edge slider, 0 to 100 over the stored dispersion. 0 is no fringe; 40 is Glint,
        // Clear's shipped edge, drawn exactly as it always was; past it the outline wears a
        // chromatic split all the way round, cool at the outline and warm just inside it (Glint
        // and Prism could not be told apart on pong, 2026-10-17, and the corner-only split was the
        // reason; the first bold edge, red reaching in and blue dropping out, read on a dark
        // wallpaper as a red band, not a split).

        /**
         * How far red and blue part from green at 100%, as a share of the local pull, at a corner;
         * nothing at the middle of a straight edge ({@link GlassRefraction#cornerWeight}). Up to
         * Glint's 40% the share grows along {@link #GLINT_SLOPE} (Clear's 40% is Haze Clear's
         * 0.02, a glint at the corners, not a rainbow); past it, on to 0.08 at 100%. The share
         * past Glint's also sets how strong the bold edge's two fringes are
         * ({@link GlassRefraction#boldShare}).
         */
        static final float MAX_DISPERSION_SHARE = 0.08f;
        /**
         * The share up to Glint's 40%, per whole of the percentage: the old cap's 0.05, so every
         * value up to Glint (0.02) draws exactly what it drew.
         */
        static final float GLINT_SLOPE = 0.05f;
        /** The Edge slider's Glint, percent: Clear's shipped edge, where the bold edge starts. */
        static final int GLINT_PERCENT = 40;
        /**
         * Glint's share, exactly as {@link #dispersion} gives it at {@link #GLINT_PERCENT} (a hair
         * over 0.02 in float), so the split on the gathered light can tell Glint's part from the
         * bold edge past it ({@code kGlintDisp}, written from this value).
         */
        static final float GLINT_SHARE = GLINT_PERCENT / 100f * GLINT_SLOPE;

        /** How much of the clearer picture the band shows at the rim at 100%: all of it. */
        static final float MAX_CLARITY = 1f;

        /**
         * Clear's face tone: the darkest share a white backdrop is dimmed by at dim 100 (Apple's
         * HIG 35% dimming layer), the luminance range it eases in across, and the lift toward
         * white over black. The program's {@code kDimMax}, {@code kDimFrom}, {@code kDimTo} and
         * {@code kFaceLift}.
         */
        static final float DIM_MAX = 0.35f;
        static final float DIM_FROM = 0.45f;
        static final float DIM_TO = 0.9f;
        static final float FACE_LIFT = 0.06f;
        /**
         * Size lens: the short side, dp, that scales nothing, and the least and most the band and
         * the bend are scaled by. The program's {@code kSizeRefDp}, {@code kSizeMin} and
         * {@code kSizeMax}.
         */
        static final float SIZE_REF_DP = 72f;
        /**
         * The short side, dp, up to which the face is wholly Clear's and from which it is wholly
         * the frost's again, smoothstep between ({@code kFadeFromDp}, {@code kFadeToDp}).
         */
        static final float FACE_FADE_FROM_DP = 200f;
        static final float FACE_FADE_TO_DP = 320f;
        static final float SIZE_MIN = 0.75f;
        static final float SIZE_MAX = 1.5f;

        /**
         * How far red's and blue's gathered light part at a corner at the full share, per unit
         * of Glint's part ({@code kRimSplitDp}): 25 dp per unit of share, so Glint (0.02) half a
         * dp at a corner, a glint, and nothing along a straight edge. The light fades over
         * {@link #GLOW_DP}, so Glint's half dp moves one channel's light by about two fifths
         * against green's at the corner.
         */
        static final float RIM_SPLIT_DP = 2f;

        /**
         * The bold edge past Glint, the outline's light split as a lens splits it
         * ({@code kBoldLobeDp}): a cool fringe on the outline's own pixels and a warm one right
         * against it on the inside, with no gap and no ring of its own, on the profile
         * {@code u exp((1 - u²) / 2)} across the depth ({@link GlassRefraction#boldProfile}), u in
         * this width from where the two meet. 0.3 dp is about four fifths of a px on pong
         * (420 dpi), so there the cool fringe is the outline's px and the warm one the px after
         * next, about 1.5 dp in all; never under {@link #BOLD_MIN_LOBE_PX}. The first bold edge's
         * 0.6 dp fringes, met 1.5 dp in, read on pong as a second line just inside the rim.
         */
        static final float BOLD_LOBE_DP = 0.3f;
        /** The narrowest a fringe gets on a low-density screen, in px ({@code kBoldMinPx}). */
        static final float BOLD_MIN_LOBE_PX = 0.75f;
        /**
         * Where the two fringes meet, in fringe widths in from the outline ({@code kBoldCentre}):
         * the cool fringe peaks one width outside that, 0.3 dp in, the warm one a width inside it,
         * 0.9 dp in. At 2 nearly nine tenths of the cool lobe is inside the glass, so the pair
         * stays near balanced.
         */
        static final float BOLD_CENTRE = 2f;
        /**
         * How far past the meeting point the split reaches at all, in fringe widths
         * ({@code kBoldReach}): the profile is under a four-hundredth there, under one 8-bit step
         * at the strongest mix, so pixels further in skip the term. 1.8 dp from the outline,
         * inside the gathered light's own reach ({@link #GLOW_REACH_DP}).
         */
        static final float BOLD_REACH = 4f;
        /**
         * How far each fringe's peak moves the picture toward its colour at 100%, before
         * {@code uEdgeGain} ({@code kBoldMix}): the pixel becomes {@code mix(col, colour, m)}.
         * The gain is {@code 0.9 / (1 - cover)} ({@link #edgeGainFor}), so the mix that survives
         * the tint drawn over it is about the same 0.36 on every surface up to 60% cover: the
         * fringe is divided by the tint's transmission in advance. It is a mix toward a full
         * colour, not light added to the picture, because the tint over it is added in its own
         * colour: a cyan lift under a gold tint read on pong as a yellow-green line. A pixel
         * pushed toward full cyan-blue still reads cyan-blue through 60% of gold.
         */
        static final float BOLD_MIX = 0.4f;
        /**
         * The most a fringe's pixel moves toward its colour ({@code kBoldMixMax}), what
         * {@link #BOLD_MIX} reaches at {@link #MAX_EDGE_GAIN}: the picture always shows through,
         * and a channel never reaches 0 or the alpha unless the picture's own already sat there.
         */
        static final float BOLD_MIX_MAX = 0.9f;
        /**
         * The warm fringe's colour, an orange ({@code kBoldWarm}), hue 27 degrees: a little
         * redder than mid orange, so through 60% of a cool tint it still reads orange (about 40
         * degrees), not yellow.
         */
        static final float[] BOLD_WARM = {1f, 0.45f, 0f};
        /**
         * The cool fringe's colour, an azure ({@code kBoldCool}), hue 213 degrees: the warm one's
         * mirror, so the two add to a near grey and the pair keeps the edge's hue. Through 60% of
         * a gold tint it reads cyan-blue (about 190 to 200 degrees), not green.
         */
        static final float[] BOLD_COOL = {0f, 0.45f, 1f};

        /**
         * The clarity at which the sharp picture carries Glint's fringe by itself, so the gathered
         * light's split up to Glint's share ({@link #GLINT_SHARE}) is gone ({@code kSharpClarity}):
         * Clear's 76%. Below it that part grows in as the rim's picture frosts over, all of it at
         * clarity 0. The bold edge past Glint is never faded.
         */
        static final float SHARP_CLARITY = 0.76f;

        // The gathered light, the edge every surface's outline wears. Each is the program's
        // constant of the same name.

        /** How fast the light fades inward, in dp: 1 at the outline, 1/e this far in. {@code kGlowDp}. */
        static final float GLOW_DP = 1.4f;
        /** The share every side gets, so the light follows the whole shape. {@code kAmbient}. */
        static final float AMBIENT = 0.25f;
        /**
         * The key light's falloff round the outline at rest, a wide lobe ({@code kKeyExp}): the
         * top-left corner gathers 0.97, the top edge 0.77, the left 0.48 and the bottom-right the
         * ambient 0.25. The rest look every surface wears, the dock's included, exactly as it was
         * before the travelling glint: that glint at rest, the narrow lobe below, read on pong as a
         * bright smear of wallpaper colour in the top-left corner of every glass surface ("it does
         * not look good when the glass slabs are static, should it not appear only when in
         * motion?", the user, 2026-10-20). So the narrow lobe is the live light only
         * ({@link GlassRefraction#glintWeight}).
         */
        static final float KEY_EXPONENT = 2f;
        /**
         * The key light's falloff round the outline while the slab is live
         * ({@code kLiveKeyExp}): a narrow lobe, the low end of Haze's 16 to 24, half its peak about
         * 17 degrees either side of the light. The wide lobe ({@link #KEY_EXPONENT}) is so wide
         * that a tilt only reweights the edges and the light never travels; at 16 a 3-degree tilt,
         * which turns the light by 6 ({@link GlassRefraction#keyLight}), moves it a third of its
         * width (glass-perception-research-2026-10-20, recommendation 1: Motoyoshi 2010, a sharp
         * highlight over a blurred body reads as transparent, a soft one as more frost). Mixed in
         * by {@link GlassRefraction#glintWeight}, so it is gone at rest.
         */
        static final float LIVE_KEY_EXPONENT = 16f;
        /**
         * The narrow lobe's peak, as a share of the wide lobe's ({@code kKeyPeak}): the light the
         * outline gathers round its whole length is the wide lobe's, gathered into a sharper and
         * brighter glint. The mean of {@code max(cos, 0)^n} round the circle is
         * {@code (n-1)!! / (2 n!!)} for even n: a quarter at 2, 0.0982 at 16, so 0.25 / 0.0982.
         * The ambient share is untouched. Strength "clearly noticeable", Schlüter & Faul 2014's
         * point where specular takes over from distortion; the headroom hold
         * ({@link GlassRefraction#heldK}) still keeps every channel under its alpha. Live only.
         */
        static final float KEY_PEAK = 2.546f;
        /**
         * The counter-lobe ({@code kCounter}): the narrow lobe, this much of it, on the rim facing
         * straight away from the key light, the light that entered at the lit rim caught again on
         * the inside of the far one. It turns with the key light, as everything the light draws
         * does. A faint fifth: at a whole glint the bottom-right corner gathers 0.53 where the rest
         * look gives it the ambient 0.25, and the slab reads as having an inside (research
         * recommendation 4; Ohara 2022, specular raises perceived thickness; Schlüter & Faul 2019,
         * mirror images from inside surfaces are a shape cue). Live only.
         */
        static final float COUNTER = 0.2f;
        /** How much of the glint a white backdrop takes away: over white a quarter is left. {@code kPaleCut}. */
        static final float PALE_CUT = 0.75f;
        /** How much the light brightens the backdrop's own colour. {@code kGain}. */
        static final float GAIN = 1.6f;
        /**
         * The cover the light's strength is tuned at: Clear's 10% tint. The light is drawn under a
         * surface's tint, which lets {@code 1 - cover} of it through, so a surface under
         * more cover has its light raised by {@code (1 - REFERENCE_COVER) / (1 - cover)}, never
         * lowered below the tuned strength and never above {@link #MAX_EDGE_GAIN}
         * ({@link #edgeGain}). {@code uEdgeGain}.
         */
        static final float REFERENCE_COVER = 0.10f;
        /**
         * The most the light is raised; set to 2.25 in pass 2. The headroom hold
         * ({@link GlassRefraction#heldK}) keeps any gain from clipping, but past its knee (half the
         * headroom) the light flattens toward a ceiling and the ring loses its falloff. At 2.25 the
         * ambient sides of a mid-grey backdrop (0.5) ask 0.35 against a knee of 0.29 and are held
         * to 0.34, a few percent flat, and a dark one's (0.2) stay well inside it (0.48 against
         * 1.03), so the ring keeps its shape on the backdrops glass mostly sits on; the key-light
         * corner of a mid backdrop is past the knee at any gain, as it was before. Dark Mist's 60%
         * asks exactly 2.25; Solid's 92% asks over eleven and gets 2.25.
         */
        static final float MAX_EDGE_GAIN = 2.25f;
        /** A little grey light, so a black wallpaper still shows an edge. {@code kLift}. */
        static final float LIFT = 0.07f;
        /** The faint dark under the light at rest, all round alike. {@code kEdgeShade}. */
        static final float EDGE_SHADE = 0.05f;
        /**
         * The dark edge under the light while the slab is live ({@code kLiveEdgeShade}), all
         * round but for under the narrow lobe, where it gives way
         * ({@link GlassRefraction#liveShadeShare}) and so turns with the light. 0.10 is the low
         * end of the 10 to 20 percent the research takes from Haze's 10 to 32 and Apple's 2027
         * "darkened edge" (recommendation 4): the slab's edge reads as glass with a thickness, not
         * a line drawn on the frost. Mixed in with the glint ({@link GlassRefraction#glintWeight});
         * at rest the edge keeps {@link #EDGE_SHADE}.
         */
        static final float LIVE_EDGE_SHADE = 0.10f;
        /**
         * Where the brightening starts to give way to the headroom the sample's brightest channel
         * has left: below half of it the light is exactly as asked, above it the light eases
         * toward that headroom without reaching it, on {@code 1 - 1 / (4 r)}, which meets the
         * straight line at a half with the same slope. Fixed by that join; named for the tests.
         * {@link GlassRefraction#heldK}.
         */
        static final float HEADROOM_KNEE = 0.5f;
        /**
         * How far in the light reaches at all, in dp: {@code exp(-10 / 1.4)} is under one 8-bit
         * step even at full gain, so pixels further in skip the term. {@code kGlowReachDp}.
         */
        static final float GLOW_REACH_DP = 10f;

        public final int bendDp;
        public final int edgeWidthDp;
        /**
         * The stored edge light, a percentage. Kept so a saved look loads and compares as it
         * was; the program ignores it: the edge is the gathered light, fixed material.
         */
        public final int edgeLightPercent;
        /**
         * The stored specular, a percentage. Kept so a saved look loads and compares as it was;
         * the program ignores it, as {@link #edgeLightPercent}.
         */
        public final int specularPercent;
        /** The chromatic split at the corners, a percentage; 0 samples r, g and b alike. */
        public final int dispersionPercent;
        /** How clear the wallpaper shows through the bent edge, a percentage; 0 keeps the frost. */
        public final int clarityPercent;
        /**
         * How much the layers drawn over this frost cover it, a percentage: the surface's tint. Not
         * stored; each surface states its own. 0 (as read
         * from the preferences) leaves the light at its tuned strength.
         */
        public final int coverPercent;
        /**
         * Clear's face terms, percentages, 0 for every other Look (the program skips them): how
         * much of the clearer picture the face shows, how far the face is dimmed over a bright
         * backdrop and lifted over a dark one, and how far the lensing scales with the surface's
         * size.
         */
        public final int faceClarityPercent;
        public final int dimPercent;
        public final int sizeLensPercent;
        /**
         * The glass sinks into the page instead of standing out of it: the program draws the
         * picture through the concave lens ({@link GlassRefraction#concavePullPx}) and nothing
         * else, none of the convex rim's bend, gathered light or colour split. Not stored; the
         * page bar asks for it ({@code PageBarGlassStyle}).
         */
        public final boolean concave;

        public Look(int bendDp, int edgeWidthDp, int edgeLightPercent) {
            this(bendDp, edgeWidthDp, edgeLightPercent, 0, 0, 0);
        }

        public Look(int bendDp, int edgeWidthDp, int edgeLightPercent,
                    int specularPercent, int dispersionPercent) {
            this(bendDp, edgeWidthDp, edgeLightPercent, specularPercent, dispersionPercent, 0);
        }

        public Look(int bendDp, int edgeWidthDp, int edgeLightPercent,
                    int specularPercent, int dispersionPercent, int clarityPercent) {
            this(bendDp, edgeWidthDp, edgeLightPercent, specularPercent, dispersionPercent,
                clarityPercent, 0);
        }

        private Look(int bendDp, int edgeWidthDp, int edgeLightPercent, int specularPercent,
                     int dispersionPercent, int clarityPercent, int coverPercent) {
            this(bendDp, edgeWidthDp, edgeLightPercent, specularPercent, dispersionPercent,
                clarityPercent, coverPercent, 0, 0, 0);
        }

        private Look(int bendDp, int edgeWidthDp, int edgeLightPercent, int specularPercent,
                     int dispersionPercent, int clarityPercent, int coverPercent,
                     int faceClarityPercent, int dimPercent, int sizeLensPercent) {
            this(bendDp, edgeWidthDp, edgeLightPercent, specularPercent, dispersionPercent,
                clarityPercent, coverPercent, faceClarityPercent, dimPercent, sizeLensPercent, false);
        }

        private Look(int bendDp, int edgeWidthDp, int edgeLightPercent, int specularPercent,
                     int dispersionPercent, int clarityPercent, int coverPercent,
                     int faceClarityPercent, int dimPercent, int sizeLensPercent, boolean concave) {
            this.concave = concave;
            this.faceClarityPercent = Math.max(0, Math.min(100, faceClarityPercent));
            this.dimPercent = Math.max(0, Math.min(100, dimPercent));
            this.sizeLensPercent = Math.max(0, Math.min(100, sizeLensPercent));
            this.bendDp = bendDp;
            this.edgeWidthDp = edgeWidthDp;
            this.edgeLightPercent = edgeLightPercent;
            this.specularPercent = specularPercent;
            this.dispersionPercent = dispersionPercent;
            this.clarityPercent = clarityPercent;
            this.coverPercent = Math.max(0, Math.min(100, coverPercent));
        }

        /**
         * This look on a surface whose tint covers the frost by {@code cover} (0..1): the
         * gathered light is raised to read through it ({@link #edgeGain}). Rounded to a percent,
         * so a surface re-dressed at the same opacity compares equal and writes nothing.
         */
        @NonNull
        public Look withCover(float cover) {
            int percent = Math.round(Math.max(0f, Math.min(1f, cover)) * 100f);
            if (percent == coverPercent) return this;
            return new Look(bendDp, edgeWidthDp, edgeLightPercent, specularPercent,
                dispersionPercent, clarityPercent, percent, faceClarityPercent, dimPercent,
                sizeLensPercent, concave);
        }

        /** This look sunk into the page ({@link #concave}), or standing out of it as every other glass. */
        @NonNull
        public Look withConcave(boolean concave) {
            if (concave == this.concave) return this;
            return new Look(bendDp, edgeWidthDp, edgeLightPercent, specularPercent,
                dispersionPercent, clarityPercent, coverPercent, faceClarityPercent, dimPercent,
                sizeLensPercent, concave);
        }

        /** This look with Clear's face terms set (percentages, 0 for none). */
        @NonNull
        public Look withFaceTerms(int faceClarity, int dim, int sizeLens) {
            Look next = new Look(bendDp, edgeWidthDp, edgeLightPercent, specularPercent,
                dispersionPercent, clarityPercent, coverPercent, faceClarity, dim, sizeLens, concave);
            return next.equals(this) ? this : next;
        }

        /**
         * {@code uEdgeGain}: what the gathered light's strength is multiplied by under this
         * look's cover, 1 at or under {@link #REFERENCE_COVER} and at most {@link #MAX_EDGE_GAIN}.
         * The program then holds the raised light under the headroom as ever, so no channel clips.
         */
        public float edgeGain() {
            return edgeGainFor(coverPercent / 100f);
        }

        /** {@link #edgeGain} for a cover of {@code cover}, 0..1. */
        static float edgeGainFor(float cover) {
            float through = Math.max(1f - Math.max(0f, Math.min(1f, cover)), 1e-3f);
            return Math.max(1f, Math.min(MAX_EDGE_GAIN, (1f - REFERENCE_COVER) / through));
        }

        /** The user's knobs, already clamped by their accessors. */
        @NonNull
        public static Look of(@NonNull TermuxAppSharedPreferences preferences) {
            return new Look(preferences.getFancierGlassBendDp(),
                preferences.getFancierGlassEdgeWidthDp(),
                preferences.getFancierGlassEdgeLightPercent(),
                preferences.getFancierGlassSpecularPercent(),
                preferences.getFancierGlassDispersionPercent(),
                preferences.getFancierGlassClarityPercent())
                .withFaceTerms(preferences.getFancierGlassFaceClarityPercent(),
                    preferences.getFancierGlassDimPercent(),
                    preferences.getFancierGlassSizeLensPercent());
        }

        /** A percentage as 0..1, clamped. */
        private static float share(int percent) {
            return Math.max(0, Math.min(100, percent)) / 100f;
        }

        /**
         * {@code uStrength}: how far a rim pixel's sample is pulled inward, in px: the bend, held
         * under {@link #MAX_PULL_SHARE} of the band. The program holds it again under half the
         * surface's short side.
         */
        public float strengthPx(float density) {
            return Math.max(0f, Math.min(bendDp * density, MAX_PULL_SHARE * bandPx(density)));
        }

        /** {@code uBand}: how far in from the rim the pull reaches, in px; never under a pixel. */
        public float bandPx(float density) {
            return Math.max(1f, edgeWidthDp * density);
        }

        /**
         * {@code uDisp}: how far red and blue part from green, as a share of the local pull at a
         * corner, 0..{@link #MAX_DISPERSION_SHARE}.
         */
        public float dispersion() {
            int percent = Math.max(0, Math.min(100, dispersionPercent));
            if (percent <= GLINT_PERCENT)
                return share(percent) * GLINT_SLOPE;
            float glint = share(GLINT_PERCENT) * GLINT_SLOPE;
            return glint + (percent - GLINT_PERCENT) / (float) (100 - GLINT_PERCENT)
                * (MAX_DISPERSION_SHARE - glint);
        }

        /**
         * How strong the bold edge's two fringes are, 0..1: nothing up to Glint, all of it at
         * 100% ({@link GlassRefraction#boldShare}).
         */
        public float boldShare() {
            return GlassRefraction.boldShare(dispersion());
        }

        /** {@code uClarity}: how much of the clearer picture the rim shows, 0..{@link #MAX_CLARITY}. */
        public float clarity() {
            return share(clarityPercent) * MAX_CLARITY;
        }

        /** {@code uFaceClarity}: how much of the clearer picture the face shows, 0..1. */
        public float faceClarity() {
            return share(faceClarityPercent);
        }

        /** {@code uDim}: the face tone's share, 0..1; 0 leaves the face as it is. */
        public float dim() {
            return share(dimPercent);
        }

        /** {@code uSizeLens}: how far the lensing follows the surface's size, 0..1. */
        public float sizeLens() {
            return share(sizeLensPercent);
        }

        /** The eased pull's width in px at {@code density}, as the program computes it; see {@link #RIM_WIDTH_DP}. */
        public static float rimWidthPx(float density) {
            return Math.max(MIN_RIM_WIDTH_PX, RIM_WIDTH_DP * density);
        }

        /**
         * How far in from the rim the gathered light and the eased pull reach, in px: what a seam
         * edge must be pushed past for neither to show along it, or a soft bright line shows
         * through one sheet of glass. The light reaches much the further.
         */
        public static float rimReachPx(float density) {
            return Math.max(rimWidthPx(density), GLOW_REACH_DP * density);
        }

        @Override
        public boolean equals(@Nullable Object other) {
            if (this == other) return true;
            if (!(other instanceof Look)) return false;
            Look that = (Look) other;
            return bendDp == that.bendDp && edgeWidthDp == that.edgeWidthDp
                && edgeLightPercent == that.edgeLightPercent
                && specularPercent == that.specularPercent
                && dispersionPercent == that.dispersionPercent
                && clarityPercent == that.clarityPercent
                && faceClarityPercent == that.faceClarityPercent
                && dimPercent == that.dimPercent
                && sizeLensPercent == that.sizeLensPercent
                && coverPercent == that.coverPercent
                && concave == that.concave;
        }

        @Override
        public int hashCode() {
            return (((((((((bendDp * 31 + edgeWidthDp) * 31 + edgeLightPercent) * 31 + specularPercent) * 31
                + dispersionPercent) * 31 + clarityPercent) * 31 + coverPercent) * 31
                + faceClarityPercent) * 31 + dimPercent) * 31 + sizeLensPercent) * 31
                + (concave ? 1 : 0);
        }

        @NonNull
        @Override
        public String toString() {
            return "Look{bend=" + bendDp + "dp, edge=" + edgeWidthDp + "dp, light=" + edgeLightPercent + "%, specular="
                + specularPercent + "%, dispersion=" + dispersionPercent + "%, clarity=" + clarityPercent
                + "%, cover=" + coverPercent + "%, face=" + faceClarityPercent + "%, dim=" + dimPercent
                + "%, sizeLens=" + sizeLensPercent + "%" + (concave ? ", concave" : "") + "}";
        }
    }

    // ----------------------------------------------------------------------------- the seams

    /** An edge of the surface another glass surface continues past, so it takes no rim and no bend. */
    public static final int SEAM_LEFT = 1;
    public static final int SEAM_TOP = 1 << 1;
    public static final int SEAM_RIGHT = 1 << 2;
    public static final int SEAM_BOTTOM = 1 << 3;

    /**
     * The rim rect for a surface whose bounds are {@code bounds}: the bounds themselves, pushed
     * out by {@code reachPx} on every seam side so that edge — and the corner arcs that would
     * have met it — lands past the visible surface and reads as interior glass. The keyboard
     * host over the under-pill strip and the status band over the window bar are the cases; a
     * rim drawn at their shared edge is a bright line through one sheet of glass.
     *
     * @param out {@code {left, top, right, bottom}}
     */
    public static void rimRect(@NonNull float[] out, @NonNull Rect bounds, float reachPx, int seams) {
        rimRect(out, bounds.left, bounds.top, bounds.right, bounds.bottom, reachPx, seams);
    }

    /** {@link #rimRect(float[], Rect, float, int)} for a surface drawn at fractional bounds: a corner tab mid-slide. */
    public static void rimRect(@NonNull float[] out, float left, float top, float right, float bottom,
                               float reachPx, int seams) {
        out[0] = left - ((seams & SEAM_LEFT) != 0 ? reachPx : 0f);
        out[1] = top - ((seams & SEAM_TOP) != 0 ? reachPx : 0f);
        out[2] = right + ((seams & SEAM_RIGHT) != 0 ? reachPx : 0f);
        out[3] = bottom + ((seams & SEAM_BOTTOM) != 0 ? reachPx : 0f);
    }

    /**
     * The corner radius the program draws a rim rect at: {@code cornerRadiusPx}, held to half the
     * rect's shorter side, the most a rounded rect can take. The program's distance field
     * ({@code sdRoundRect}) does not hold it itself, and past half the height it goes wrong in a
     * way that shows: the two ends' arcs cross into a point folding in from each end, and the
     * light creases along the centre line. A surface clipped as a capsule (a one-row band under
     * the keyboard, given the dock's Corners before its own height was known) is cut to the same
     * half-height, so the rim lands on its outline again.
     */
    public static float rectRadiusPx(float left, float top, float right, float bottom,
                                     float cornerRadiusPx) {
        float half = Math.min(Math.max(0f, right - left), Math.max(0f, bottom - top)) / 2f;
        return Math.max(0f, Math.min(cornerRadiusPx, half));
    }

    /**
     * How far a seam edge is pushed out: past the band (or the gathered light, where a narrow
     * band ends inside its reach; the bold edge's split lies inside the light's reach), the pull
     * and the corner arc, with a little to spare.
     */
    public static float seamReachPx(@NonNull Look look, float density, float cornerRadiusPx) {
        return seamReachPx(look, density, cornerRadiusPx, 0f);
    }

    /**
     * {@link #seamReachPx(Look, float, float)} for a surface wearing the dock's soft rim band
     * {@code softRimPx} wide ({@link Program#setDockSurface}): the band a seam edge must clear is
     * the wider of the look's and the soft one, so a soft band deeper than the look's never bends
     * the picture along a seam.
     */
    public static float seamReachPx(@NonNull Look look, float density, float cornerRadiusPx,
                                    float softRimPx) {
        return Math.max(Math.max(look.bandPx(density), Math.max(0f, softRimPx)),
            Look.rimReachPx(density))
            + look.strengthPx(density) + Math.max(0f, cornerRadiusPx) + 2f * density;
    }

    // ---------------------------------------------------------------------------- the program

    /**
     * The AGSL. {@code content} is whatever the surface shows — the view's own pixels under a
     * {@code RenderEffect}, the frame's {@link BitmapShader} as a paint shader — and
     * {@code uFrameScale}/{@code uFrameOffset} are the aim that puts frame pixel {@code (0, 0)}
     * where the frame's rect begins, as {@link SharedFrameDrawable#aim} states it: identity under
     * a {@code RenderEffect}. {@code uLocalX}/{@code uLocalY}/{@code uLocalW} are the rows of
     * {@link GlassAnchor.Aim#local}, from the surface's own px to px from its origin on screen,
     * applied first with its perspective divide: identity everywhere but on a wall page that is
     * sunk or tipped, where it keeps the wallpaper fixed to the screen. {@link #framePx} is the
     * same mapping in Java.
     */
    static final String AGSL =
        "uniform shader content;\n" +
        // The same picture with less frost, aimed exactly as content is; bound to content itself
        // where there is none, so the mix below is then the identity.
        "uniform shader sharp;\n" +
        "uniform float2 uFrameScale;\n" +
        "uniform float2 uFrameOffset;\n" +
        "uniform float3 uLocalX;\n" +
        "uniform float3 uLocalY;\n" +
        "uniform float3 uLocalW;\n" +
        "uniform float2 uRectMin;\n" +
        "uniform float2 uRectMax;\n" +
        "uniform float uRadius;\n" +
        "uniform float uBand;\n" +
        "uniform float uStrength;\n" +
        "uniform float uDisp;\n" +
        "uniform float uClarity;\n" +
        "uniform float uFaceClarity;\n" +
        "uniform float uDim;\n" +
        "uniform float uSizeLens;\n" +
        "uniform float uDensity;\n" +
        // How much the gathered light is raised to read through the tint drawn over it;
        // 1 at Clear's cover. Look.edgeGain in Java.
        "uniform float uEdgeGain;\n" +
        // A finger on the glass: where it rests, how far its light reaches, and its 0..1 fade.
        "uniform float uTouchActive;\n" +
        "uniform float2 uTouch;\n" +
        "uniform float uTouchRadius;\n" +
        "uniform float uTouchLens;\n" +
        // Living glass (GlassMotionLight): how far the slab is ahead of its bend, px (the lag
        // spring's L). 0 at rest.
        "uniform float2 uLag;\n" +
        // How far the slab is tipped: the sine of its tilt about its own y axis and about its x
        // axis, as a vector in its own px axes pointing at the edge going away from the viewer.
        // (0, 0) flat, which is every surface but a tipping pane. tiltVector in Java.
        "uniform float2 uTilt;\n" +
        // The live glint's key light, a unit vector in the slab's own px axes: kKeyLight while
        // still, turned by the slab's pose (its tilt and its lag's lean) as a light fixed in the
        // world turns in a tipping plate's frame. keyLight in Java; never written by time, and
        // read only while the slab is live (glintW > 0).
        "uniform float2 uKeyLight;\n" +
        // Experiment (GlassMotionModel): the key light as a light standing in the room sees this
        // slab where it stands, a unit vector in its px axes; (0, 0), never written on the
        // shipped model, is kKeyLight, the light fixed to the slab. restKey reads it.
        "uniform float2 uRoomKey;\n" +
        // Experiment (GlassEdgeModel, debug.tl.glass_edge): 0 today's rim; 1 the thin edge; 2 the
        // thin edge with a clearer frame of its own bound as sharp.
        "uniform float uThinEdge;\n" +
        // Experiment (GlassRealOptics, debug.tl.glass_edge=real): x 1 on; y the picture's shift
        // through the turned slab, px; z the magnification; w the rim lines' width share. And the
        // glint: its centre from the slab's centre, px, its half width, px, and its white.
        "uniform float4 uReal;\n" +
        "uniform float4 uGlint;\n" +
        // How far toward the clearer picture the rim goes while the slab moves, at a whole lean:
        // LIVE_CLARITY while a clearer frame of its own is bound, 0 while sharp is the frost
        // itself (or nothing), so a live rim then reads no extra sample.
        "uniform float uLiveClarity;\n" +
        // The dock surface's own glass (DockSurfaceSpec), 0 on every other surface, which then
        // draws exactly as before: the soft rim band's width in px, how much of the lower shelf
        // the slab wears (0..1). SOFT_RIM_DP and setDockSurface in Java.
        "uniform float uSoftRim;\n" +
        "uniform float uShelf;\n" +
        // Lens beads (DockSurfaceSpec.LENS_BEADS): no slab, one round bead under each icon of the
        // row. uBead holds the row's centre line y, every bead's radius (0: no beads, the slab
        // as always) and half the icon's size, all in the surface's px; uBeadXA, uBeadXB and
        // uBeadXC the beads' centre x, twelve at most (a row at rest holds eight; a page swipe
        // carries the neighbouring page's in beside them), an unused one far off the surface so
        // it is never the nearest. setBeads and nearestBeadX in Java.
        "uniform float4 uBead;\n" +
        "uniform float4 uBeadXA;\n" +
        "uniform float4 uBeadXB;\n" +
        "uniform float4 uBeadXC;\n" +
        // The Search field's capsule under the beads (#84): its left, top, right and bottom in
        // the surface's px, a stadium (its corners half its height); right not past left is
        // none. One more shape of the beads' glass: a pixel is the capsule's where it stands
        // deeper in it than in its nearest bead, so a melt's swelling beads take it over.
        // setBeadCapsule in Java.
        "uniform float4 uBeadCap;\n" +
        // The A–Z row's letter beads under the icons' (com.termux.app.dock.AzBeadRow): uAzBead
        // the first centre x, the pitch, the count and the row's centre line y; uAzLift every
        // letter bead's radius (0: none), the finger's x and the lift's peak, px (up positive).
        // A letter bead rises by the raised cosine AzBeadRow.liftShare about the finger. One
        // more shape of the beads' glass, chosen as the capsule is. setAzBeads in Java.
        "uniform float4 uAzBead;\n" +
        "uniform float4 uAzLift;\n" +
        "const float kAzLiftReach = " + com.termux.app.dock.AzBeadRow.LIFT_REACH_SLOTS + ";\n" +
        // Active extra-key "lens": a rounded-rect that MAGNIFIES (bends) the backdrop strongest from
        // the middle and eases to nothing at its rim, so a pressed key reads as a thick glass pill
        // refracting the wallpaper that shows through the transparent key cell. uLensActive carries
        // the 0..1 fade intensity.
        "uniform float uLensActive;\n" +
        "uniform float2 uLensCenter;\n" +
        "uniform float2 uLensHalf;\n" +
        "uniform float uLensRadius;\n" +
        "uniform float uLensStrength;\n" +
        "uniform float uLensFeather;\n" +
        // The concave lens (Look.concave): x 1 to draw it, 0 for every other surface, which then
        // draws exactly as before; y the deepest its band reaches, px. setLook in Java.
        "uniform float2 uConcave;\n" +
        // Its band as the most of the short side, its pull as a share of the band, and the
        // steepest the pull may rise across the lip. CONCAVE_BAND_MAX_SHARE, CONCAVE_PULL_SHARE
        // and CONCAVE_LIP_MAX_SLOPE in Java.
        "const float kConcaveBandShare = " + GlassRefraction.CONCAVE_BAND_MAX_SHARE + ";\n" +
        "const float kConcavePullShare = " + GlassRefraction.CONCAVE_PULL_SHARE + ";\n" +
        "const float kConcaveLipSlope = " + GlassRefraction.CONCAVE_LIP_MAX_SLOPE + ";\n" +
        // The outermost width the pull eases in across, a dp never under two px.
        // Look.RIM_WIDTH_DP and MIN_RIM_WIDTH_PX in Java.
        "const float kRimDp = 1.0;\n" +
        "const float kMinRimPx = 2.0;\n" +
        // How fast Haze's edge profile decays into the band; EDGE_DECAY in Java.
        "const float kDecay = 0.225;\n" +
        // The pressed key's added glow at its centre; KEY_GLOW in Java.
        "const float kKeyGlow = 0.15;\n" +
        // The gathered light at rest: one key light up and to the left, how fast the light fades
        // inward and how far it reaches, the share every side gets, the key light's wide lobe,
        // how much a pale backdrop takes off the glint, how much it brightens the backdrop's own
        // colour, a little grey lift, and the faint dark under it. KEY_LIGHT_X, KEY_LIGHT_Y,
        // LUMA_R/G/B and Look.GLOW_DP, GLOW_REACH_DP, AMBIENT, KEY_EXPONENT, PALE_CUT, GAIN, LIFT
        // and EDGE_SHADE in Java. Then the live glint's (its key light is uKeyLight): the narrow
        // lobe, its peak, the counter-lobe's share of it and the darker edge under it.
        // Look.LIVE_KEY_EXPONENT, KEY_PEAK, COUNTER and LIVE_EDGE_SHADE in Java.
        "const float2 kKeyLight = float2(" + GlassRefraction.KEY_LIGHT_X + ", " + GlassRefraction.KEY_LIGHT_Y + ");\n" +
        "const float3 kLumaW = float3(0.2126, 0.7152, 0.0722);\n" +
        "const float kGlowDp = 1.4;\n" +
        "const float kGlowReachDp = 10.0;\n" +
        "const float kAmbient = 0.25;\n" +
        "const float kKeyExp = " + Look.KEY_EXPONENT + ";\n" +
        "const float kPaleCut = 0.75;\n" +
        "const float kGain = 1.6;\n" +
        "const float kLift = 0.07;\n" +
        "const float kEdgeShade = " + Look.EDGE_SHADE + ";\n" +
        "const float kLiveKeyExp = " + Look.LIVE_KEY_EXPONENT + ";\n" +
        "const float kKeyPeak = " + Look.KEY_PEAK + ";\n" +
        "const float kCounter = " + Look.COUNTER + ";\n" +
        "const float kLiveEdgeShade = " + Look.LIVE_EDGE_SHADE + ";\n" +
        // Dispersion on the gathered light: uDisp's full share, how far red's and blue's light
        // part at a corner per unit of Glint's part in dp, the clarity at which the sharp picture
        // carries that fringe by itself, and Glint's share, the part that clarity fades.
        // Look.MAX_DISPERSION_SHARE, RIM_SPLIT_DP, SHARP_CLARITY and GLINT_SHARE in Java
        // (kGlintDisp written from it, so the two match to the bit and Glint has nothing past it).
        "const float kMaxDisp = 0.08;\n" +
        "const float kGlintDisp = " + Look.GLINT_SHARE + ";\n" +
        "const float kRimSplitDp = 2.0;\n" +
        "const float kSharpClarity = 0.76;\n" +
        // Clear's face terms: Look.DIM_MAX, DIM_FROM, DIM_TO, FACE_LIFT, SIZE_REF_DP, SIZE_MIN and
        // SIZE_MAX in Java.
        "const float kDimMax = " + Look.DIM_MAX + ";\n" +
        "const float kDimFrom = " + Look.DIM_FROM + ";\n" +
        "const float kDimTo = " + Look.DIM_TO + ";\n" +
        "const float kFaceLift = " + Look.FACE_LIFT + ";\n" +
        "const float kSizeRefDp = " + Look.SIZE_REF_DP + ";\n" +
        "const float kSizeMin = " + Look.SIZE_MIN + ";\n" +
        "const float kFadeFromDp = " + Look.FACE_FADE_FROM_DP + ";\n" +
        "const float kFadeToDp = " + Look.FACE_FADE_TO_DP + ";\n" +
        "const float kSizeMax = " + Look.SIZE_MAX + ";\n" +
        // The bold edge past Glint, the outline's light split in two: each fringe's width in dp
        // and the least in px, where they meet and how far past it the split reaches in fringe
        // widths, how far a fringe's peak mixes toward its colour per unit of uEdgeGain and at
        // most, and the two colours. Look.BOLD_LOBE_DP, BOLD_MIN_LOBE_PX, BOLD_CENTRE, BOLD_REACH,
        // BOLD_MIX, BOLD_MIX_MAX, BOLD_WARM and BOLD_COOL in Java.
        "const float kBoldLobeDp = 0.3;\n" +
        "const float kBoldMinPx = 0.75;\n" +
        "const float kBoldCentre = 2.0;\n" +
        "const float kBoldReach = 4.0;\n" +
        "const float kBoldMix = 0.4;\n" +
        "const float kBoldMixMax = 0.9;\n" +
        "const float3 kBoldWarm = float3(1.0, 0.45, 0.0);\n" +
        "const float3 kBoldCool = float3(0.0, 0.45, 1.0);\n" +
        // Living glass: the lag that is a whole lean, dp; how much thicker the bend gets on the
        // edge the lag faces at a whole lean (and thinner behind), and how much deeper its band
        // reaches; and the least colour split a live bend takes, as a share of its extra bend.
        // GlassMotionLight.LAG_MAX_DP and LAG_BEND, LAG_BAND and LIVE_DISPERSION in Java.
        "const float kLagMaxDp = " + GlassMotionLight.LAG_MAX_DP + ";\n" +
        // The thin edge (GlassEdgeModel): its bevel, how far out the outline looks, the lines'
        // depth and width, their white and dark, and how a tilt moves them.
        "const float kThinBevelDp = " + GlassEdgeModel.BEVEL_DP + ";\n" +
        "const float kThinPull = " + GlassEdgeModel.PULL + ";\n" +
        "const float kThinTiltBevel = " + GlassEdgeModel.TILT_BEVEL + ";\n" +
        "const float kThinLineDp = " + GlassEdgeModel.LINE_DP + ";\n" +
        "const float kThinLineWDp = " + GlassEdgeModel.LINE_WIDTH_DP + ";\n" +
        "const float kThinLineMinPx = " + GlassEdgeModel.LINE_MIN_PX + ";\n" +
        "const float kThinTiltLine = " + GlassEdgeModel.TILT_LINE + ";\n" +
        "const float kThinBase = " + GlassEdgeModel.BASE + ";\n" +
        "const float kThinSpec = " + GlassEdgeModel.SPEC + ";\n" +
        "const float kThinDark = " + GlassEdgeModel.DARK + ";\n" +
        "const float kThinDarkAll = " + GlassEdgeModel.DARK_ALL + ";\n" +
        "const float kRealBevel = " + (float) Math.toRadians(GlassRealOptics.BEVEL_DEG) + ";\n" +
        "const float kRealF0 = " + GlassRealOptics.F0 + ";\n" +
        "const float kRealFresnelGain = " + GlassRealOptics.FRESNEL_GAIN + ";\n" +
        "const float kRealFresnelMax = " + GlassRealOptics.FRESNEL_MAX + ";\n" +
        "const float kRealFarDark = " + GlassRealOptics.FAR_DARK + ";\n" +
        "const float kLagBend = " + GlassRefraction.LAG_BEND + ";\n" +
        "const float kLagBand = " + GlassRefraction.LAG_BAND + ";\n" +
        "const float kLagLean = " + GlassRefraction.LAG_LEAN_GAIN + ";\n" +
        "const float kLiveDisp = " + GlassRefraction.LIVE_DISPERSION + ";\n" +
        // The live rim's clearer picture: how much further in the clear part of the band reaches
        // at a whole lean of liveness. LIVE_CLARITY_REACH in Java.
        "const float kLiveReach = " + GlassRefraction.LIVE_CLARITY_REACH + ";\n" +
        // The tilted slab: how far its face carries the picture at the tilt's asymptote, dp, and
        // the sine at which half of that is reached; how much it magnifies across the face per
        // unit of that share and the most that moves the picture, dp; how many times its sine an
        // edge's lean takes; and how much more of the gathered light an edge at a whole tilt lean
        // catches (less on the edge going away). TILT_SHIFT_DP, TILT_SOFT, TILT_MAG,
        // TILT_MAG_MAX_DP, TILT_LEAN_GAIN and TILT_LIGHT in Java.
        "const float kTiltShiftDp = " + GlassRefraction.TILT_SHIFT_DP + ";\n" +
        "const float kTiltSoft = " + GlassRefraction.TILT_SOFT + ";\n" +
        "const float kTiltMag = " + GlassRefraction.TILT_MAG + ";\n" +
        "const float kTiltMagMaxDp = " + GlassRefraction.TILT_MAG_MAX_DP + ";\n" +
        "const float kTiltLean = " + GlassRefraction.TILT_LEAN_GAIN + ";\n" +
        "const float kTiltLight = " + GlassRefraction.TILT_LIGHT + ";\n" +
        // The dock surface's glass: the soft band's most pull as a share of its width; how much
        // thicker the lower edge is per whole shelf; the lower lip's light and how fast it fades
        // inward, dp. SOFT_RIM_MAX_PULL_SHARE, SHELF_THICKEN, SHELF_LIP and SHELF_LIP_DP in Java.
        "const float kSoftPull = " + GlassRefraction.SOFT_RIM_MAX_PULL_SHARE + ";\n" +
        "const float kShelfThick = " + GlassRefraction.SHELF_THICKEN + ";\n" +
        "const float kShelfLip = " + GlassRefraction.SHELF_LIP + ";\n" +
        "const float kShelfLipDp = " + GlassRefraction.SHELF_LIP_DP + ";\n" +
        // The most of a bead's radius its rim band reaches; BEAD_BAND_SHARE in Java.
        "const float kBeadBandShare = " + GlassRefraction.BEAD_BAND_SHARE + ";\n" +
        "float sdRoundRect(float2 p, float2 b, float r) {\n" +
        "    float2 q = abs(p) - b + float2(r, r);\n" +
        "    return min(max(q.x, q.y), 0.0) + length(max(q, float2(0.0, 0.0))) - r;\n" +
        "}\n" +
        // The outward normal of the rounded rect: round the corner arc, straight out along an edge,
        // and on the inner rect, where no arc reaches, the axis of the nearer edge.
        "float2 rectNormal(float2 p, float2 b, float r) {\n" +
        "    float2 q = abs(p) - b + float2(r, r);\n" +
        "    float2 outside = max(q, float2(0.0, 0.0));\n" +
        "    float len = length(outside);\n" +
        "    float2 s = float2(p.x < 0.0 ? -1.0 : 1.0, p.y < 0.0 ? -1.0 : 1.0);\n" +
        "    if (len > 0.001) {\n" +
        "        return s * (outside / len);\n" +
        "    }\n" +
        "    float useX = step(q.y, q.x);\n" +
        "    return s * float2(useX, 1.0 - useX);\n" +
        "}\n" +
        // A surface pixel to the content's own pixel: the local matrix, then the aim undone. With
        // the local matrix at identity this is exactly the old (c - offset) / scale.
        "float2 framePx(float2 c) {\n" +
        "    float3 p = float3(c, 1.0);\n" +
        "    float3 h = float3(dot(uLocalX, p), dot(uLocalY, p), dot(uLocalW, p));\n" +
        "    return (h.xy / h.z - uFrameOffset) / uFrameScale;\n" +
        "}\n" +
        // The bend's share across the band, t 0 at the rim to 1 at the band's inner edge: Haze's
        // edge profile, 1 at the rim, falling off steeply and exactly 0 at t 1, so the bend is a
        // narrow ring and the face beyond it is untouched. edgeProfile in Java.
        "float edgeProfile(float t) {\n" +
        "    float u = 1.0 - t * t;\n" +
        "    return exp(-t / kDecay) * u * u;\n" +
        "}\n" +
        // The soft rim band's share of the bend, t 0 at the rim to 1 at the band's inner edge: one
        // less smootherstep, whole at the rim and gone at the inner edge with no step in its
        // slope or its curvature at either end, so the band fades into the face with no inner
        // ring (a kink in a gradient's slope is where a Mach band shows). softProfile in Java.
        // The centre x of the bead nearest x: twelve compares, no loop and no array, so the
        // program compiles everywhere AGSL does. nearestBeadX in Java.
        // The concave lens's pull at y px in from the rim, outward: up from nothing at the rim
        // across the lip cL on a smoothstep to cP, then down to nothing at the band's inner edge
        // cB on another. concavePullPx in Java.
        "float concavePull(float y, float cB, float cP, float cL) {\n" +
        "    if (y <= 0.0 || y >= cB) { return 0.0; }\n" +
        "    if (y < cL) { return cP * smoothstep(0.0, cL, y); }\n" +
        "    return cP * (1.0 - smoothstep(cL, cB, y));\n" +
        "}\n" +
        "float nearestBead(float x) {\n" +
        "    float bx = uBeadXA.x;\n" +
        "    float bd = abs(x - uBeadXA.x);\n" +
        "    float d = abs(x - uBeadXA.y);\n" +
        "    if (d < bd) { bd = d; bx = uBeadXA.y; }\n" +
        "    d = abs(x - uBeadXA.z);\n" +
        "    if (d < bd) { bd = d; bx = uBeadXA.z; }\n" +
        "    d = abs(x - uBeadXA.w);\n" +
        "    if (d < bd) { bd = d; bx = uBeadXA.w; }\n" +
        "    d = abs(x - uBeadXB.x);\n" +
        "    if (d < bd) { bd = d; bx = uBeadXB.x; }\n" +
        "    d = abs(x - uBeadXB.y);\n" +
        "    if (d < bd) { bd = d; bx = uBeadXB.y; }\n" +
        "    d = abs(x - uBeadXB.z);\n" +
        "    if (d < bd) { bd = d; bx = uBeadXB.z; }\n" +
        "    d = abs(x - uBeadXB.w);\n" +
        "    if (d < bd) { bd = d; bx = uBeadXB.w; }\n" +
        "    d = abs(x - uBeadXC.x);\n" +
        "    if (d < bd) { bd = d; bx = uBeadXC.x; }\n" +
        "    d = abs(x - uBeadXC.y);\n" +
        "    if (d < bd) { bd = d; bx = uBeadXC.y; }\n" +
        "    d = abs(x - uBeadXC.z);\n" +
        "    if (d < bd) { bd = d; bx = uBeadXC.z; }\n" +
        "    d = abs(x - uBeadXC.w);\n" +
        "    if (d < bd) { bd = d; bx = uBeadXC.w; }\n" +
        "    return bx;\n" +
        "}\n" +
        "float softProfile(float t) {\n" +
        "    return 1.0 - t * t * t * (t * (t * 6.0 - 15.0) + 10.0);\n" +
        "}\n" +
        // How much of the colour split a pixel at p (from the centre) of a surface of half size b
        // takes: nothing on the two axes, so nothing at the middle of a straight edge, all of it
        // at a corner (Kyant's and Haze's weight). cornerWeight in Java.
        "float cornerWeight(float2 p, float2 b) {\n" +
        "    return min(abs(p.x * p.y) / max(b.x * b.y, 1.0), 1.0);\n" +
        "}\n" +
        // How much of the gathered light the outline with outward normal n takes at rest: the
        // ambient share all round, the rest on the fixed key light's wide lobe. The rest look,
        // exactly as before the travelling glint. gatherShare in Java.
        "float gatherShare(float2 n) {\n" +
        "    float c = max(dot(n, kKeyLight), 0.0);\n" +
        "    return kAmbient + (1.0 - kAmbient) * (c > 0.0 ? pow(c, kKeyExp) : 0.0);\n" +
        "}\n" +
        // Experiment (GlassMotionModel): gatherShare's wide lobe under the room's light uRoomKey
        // instead of kKeyLight; read only while uRoomKey is written.
        "float roomGatherShare(float2 n) {\n" +
        "    float c = max(dot(n, uRoomKey), 0.0);\n" +
        "    return kAmbient + (1.0 - kAmbient) * (c > 0.0 ? pow(c, kKeyExp) : 0.0);\n" +
        "}\n" +
        // The live glint's narrow lobe on an outline facing uKeyLight by c, the cosine: nothing
        // facing away, and never past 1 (the resting light is a unit vector only to 1e-4, which
        // the 16th power would make 0.4%). liveKeyLobe in Java.
        "float liveKeyLobe(float c) {\n" +
        "    return c > 0.0 ? pow(min(c, 1.0), kLiveKeyExp) : 0.0;\n" +
        "}\n" +
        // How much of the gathered light the outline with outward normal n takes under the live
        // glint: the ambient share all round, the rest on the narrow lobe at its peak and the
        // counter-lobe's fifth of it facing straight away, both under the one light the pose
        // turns. liveGatherShare in Java.
        "float liveGatherShare(float2 n) {\n" +
        "    float c = dot(n, uKeyLight);\n" +
        "    return kAmbient + (1.0 - kAmbient) * kKeyPeak * (liveKeyLobe(c) + kCounter * liveKeyLobe(-c));\n" +
        "}\n" +
        // How much of the live dark edge the outline with outward normal n takes: all of it but
        // under the narrow lobe, so it turns with the light. liveShadeShare in Java.
        "float liveShadeShare(float2 n) {\n" +
        "    return 1.0 - liveKeyLobe(dot(n, uKeyLight));\n" +
        "}\n" +
        // The light's strength k held under kMax, the most the sample's brightest channel can take
        // before it clips: exactly k below half of kMax, then easing toward kMax on 1 - 1/(4r),
        // which meets the straight line there with the same slope and never reaches kMax. heldK in
        // Java.
        "float heldK(float k, float kMax) {\n" +
        "    float r = k / max(kMax, 0.000001);\n" +
        "    return r <= 0.5 ? k : kMax * (1.0 - 0.25 / r);\n" +
        "}\n" +
        // A tilted slab's face, for a pixel at p (from the centre) of a surface of half size b,
        // inside px in from the outline: the picture is carried toward the edge going away, as a
        // thick plate tipped under the eye displaces what is behind it, by a share of
        // kTiltShiftDp that grows as the sine and gives way toward the asymptote, so a press's
        // degree reads and a plank's 18 never tears. On it a gentle perspective: the half nearer
        // the viewer shows its picture a little larger, the half going away a little smaller, a
        // quadratic along the tilt that averages to nothing across the face and moves the picture
        // kTiltMagMaxDp at most. Both ease in from the outline over twice their own reach, so the
        // outline's pixel shows the picture just outside it, as the bend's does, and the picture
        // never folds back on itself however thin the rim. Only called tilted. tiltOffsetPx in
        // Java.
        "float2 tiltOffset(float2 p, float2 b, float inside, float rimW) {\n" +
        "    float s = length(uTilt);\n" +
        "    float2 dir = uTilt / s;\n" +
        "    float share = s / (s + kTiltSoft);\n" +
        "    float shift = kTiltShiftDp * uDensity * share;\n" +
        "    float h = max(abs(dir.x) * b.x + abs(dir.y) * b.y, 1.0);\n" +
        "    float m = min(kTiltMag * share, kTiltMagMaxDp * uDensity / h);\n" +
        "    float u = dot(p, dir);\n" +
        "    float ease = smoothstep(0.0, max(rimW, 2.0 * (shift + m * h)), inside);\n" +
        "    return dir * ((m * (u * u / h - h / 3.0) - shift) * ease);\n" +
        "}\n" +
        // The thin edge's key-light cosine (GlassEdgeModel), so main never reads uKeyLight itself.
        "float thinKeyCos(float2 n) {\n" +
        "    return dot(n, uKeyLight);\n" +
        "}\n" +
        // The far bevel's Fresnel gain over rest at a turn of sine s, facing away by along.
        // rimFresnel in GlassRealOptics.
        "float realFresnel(float s, float along) {\n" +
        "    if (along <= 0.0) { return 0.0; }\n" +
        "    float a = min(kRealBevel + asin(min(s, 1.0)) * along, 1.5707963);\n" +
        "    float m = 1.0 - cos(a);\n" +
        "    float m0 = 1.0 - cos(kRealBevel);\n" +
        "    float raw = kRealFresnelGain * max((1.0 - kRealF0) * (m * m * m * m * m - m0 * m0 * m0 * m0 * m0), 0.0);\n" +
        "    return kRealFresnelMax * (1.0 - exp(-raw / kRealFresnelMax));\n" +
        "}\n" +
        "half4 main(float2 fragCoord) {\n" +
        "    float2 center = (uRectMin + uRectMax) * 0.5;\n" +
        "    float2 b = (uRectMax - uRectMin) * 0.5;\n" +
        "    float cr = uRadius;\n" +
        // Lens beads: the surface is the bead nearest this pixel, a circle about its icon, and
        // everything below (the rim, its light, the shelf) is that bead's. A
        // pixel clear of every bead draws nothing and reads no sample.
        "    bool beads = uBead.y > 0.0;\n" +
        "    bool onCap = false;\n" +
        "    if (beads) {\n" +
        "        center = float2(nearestBead(fragCoord.x), uBead.x);\n" +
        "        b = float2(uBead.y, uBead.y);\n" +
        "        cr = uBead.y;\n" +
        "        if (uBeadCap.z > uBeadCap.x) {\n" +
        "            float2 capC = (uBeadCap.xy + uBeadCap.zw) * 0.5;\n" +
        "            float2 capB = (uBeadCap.zw - uBeadCap.xy) * 0.5;\n" +
        "            float capR = min(capB.x, capB.y);\n" +
        "            if (sdRoundRect(fragCoord - capC, capB, capR) < sdRoundRect(fragCoord - center, b, cr)) {\n" +
        "                center = capC;\n" +
        "                b = capB;\n" +
        "                cr = capR;\n" +
        "                onCap = true;\n" +
        "            }\n" +
        "        }\n" +
        // The letter bead nearest this pixel along the row (its slot), risen by its lift; it
        // takes the pixel where the pixel stands deeper in it than in the shape chosen so far.
        "        if (uAzLift.x > 0.0 && uAzBead.y > 0.0) {\n" +
        "            float ai = clamp(floor((fragCoord.x - uAzBead.x) / uAzBead.y + 0.5), 0.0, uAzBead.z - 1.0);\n" +
        "            float ax = uAzBead.x + ai * uAzBead.y;\n" +
        "            float ad = abs(ax - uAzLift.y) / uAzBead.y;\n" +
        "            float al = ad < kAzLiftReach ? uAzLift.z * (0.5 + 0.5 * cos(3.14159265 * ad / kAzLiftReach)) : 0.0;\n" +
        "            float2 aC = float2(ax, uAzBead.w - al);\n" +
        "            float2 aB = float2(uAzLift.x, uAzLift.x);\n" +
        "            if (sdRoundRect(fragCoord - aC, aB, uAzLift.x) < sdRoundRect(fragCoord - center, b, cr)) {\n" +
        "                center = aC;\n" +
        "                b = aB;\n" +
        "                cr = uAzLift.x;\n" +
        "                onCap = false;\n" +
        "            }\n" +
        "        }\n" +
        "    }\n" +
        "    float2 rMin = center - b;\n" +
        "    float2 rMax = center + b;\n" +
        "    float2 p = fragCoord - center;\n" +
        "    float inside = -sdRoundRect(p, b, cr);\n" +
        "    if (beads && inside < -1.0) {\n" +
        "        return half4(0.0);\n" +
        "    }\n" +
        // The light's normal eases round the corner on an arc wider than the drawn one (1.5x,
        // held under the half size), so the gathered light never snaps where two edges meet.
        "    float2 n = rectNormal(p, b, min(cr * 1.5, min(b.x, b.y)));\n" +
        // Whether the slab moves (its lag) or tips (its tilt); both 0 at rest. Asked here, before
        // the bend's normal, because a live band reaches deeper (see the live block below).
        "    bool tilted = uTilt.x != 0.0 || uTilt.y != 0.0;\n" +
        "    bool live = uLag.x != 0.0 || uLag.y != 0.0 || tilted;\n" +
        // Every band below is held at half the surface's short side, so a band shorter than its
        // look's Edge width (a lone one-row strip) still bends to nothing on its centre line:
        // the two halves' pulls point opposite ways there, and a pull left at the line tears the
        // picture into a seam. The bend's normal eases round each corner on an arc at least as
        // deep as the deepest band (bendNormalRadiusPx in Java), so wherever a pixel is still
        // pulled the pull turns smoothly; snapped round a small corner, it mitred into a crease
        // that ran in from each corner and met its twin at the centre line as a chevron.
        "    float hs = min(b.x, b.y);\n" +
        // The concave lens (a well, the page bar): each pixel shows the picture from further out
        // along the rim's normal, so the wallpaper is drawn in toward the centre line and pressed
        // together in the band; nothing on the face and nothing at the outline, which shows the
        // picture right there. The pull never rises faster than kConcaveLipSlope, so the sample
        // never passes the one before it (no fold, no stretch into streaks) and never leaves the
        // outline. One sample; none of the convex rim's light, split or motion. concaveOffset in
        // Java.
        "    if (uConcave.x > 0.0) {\n" +
        "        float cB = min(uConcave.y, kConcaveBandShare * 2.0 * hs);\n" +
        "        float cP = kConcavePullShare * cB;\n" +
        "        float cL = 1.5 * cP / kConcaveLipSlope;\n" +
        "        float2 cn = rectNormal(p, b, min(max(cr * 1.5, cB), hs));\n" +
        "        return content.eval(framePx(fragCoord + cn * concavePull(inside, cB, cP, cL)));\n" +
        "    }\n" +
        // Size lens (Clear): the band, the bend and the dock's soft band scale with the surface's
        // short side, a thicker slab bending more and reaching deeper; exactly 1 at 0, so the
        // other Looks multiply by one. The caps at hs below still hold. sizeLensK in Java.
        "    float sizeK = uSizeLens > 0.0\n" +
        "        ? mix(1.0, clamp(2.0 * hs / (kSizeRefDp * uDensity), kSizeMin, kSizeMax), uSizeLens) : 1.0;\n" +
        // How much of Clear's face the surface's size leaves it, 1 down to kFadeFromDp of short
        // side and 0 from kFadeToDp: the sharp face and the tone, which a large content surface
        // does not take. faceFade in Java.
        "    float faceFade = (uFaceClarity > 0.0 || uDim > 0.0)\n" +
        "        ? 1.0 - smoothstep(kFadeFromDp * uDensity, kFadeToDp * uDensity, 2.0 * hs) : 1.0;\n" +
        "    float faceMix = uFaceClarity * faceFade;\n" +
        "    float dimK = uDim * faceFade;\n" +
        "    float sBand = uBand * sizeK;\n" +
        "    float sStrength = uStrength * sizeK;\n" +
        "    float sSoft = uSoftRim * sizeK;\n" +
        "    float reach = max(sBand, sSoft) * (1.0 + kShelfThick * uShelf) * (live ? 1.0 + kLagBand : 1.0);\n" +
        "    float2 nb = rectNormal(p, b, min(max(cr * 1.5, reach), hs));\n" +
        // t runs 0 at the rim to 1 at the band's inner edge, and stays 1 across the face.
        "    float t = clamp(inside / min(sBand, hs), 0.0, 1.0);\n" +
        // The eased pull's width, and how far in from the outline this pixel is across it: 0 at
        // the outline, 1 from that width in.
        "    float rimW = max(kMinRimPx, kRimDp * uDensity);\n" +
        "    float edge = smoothstep(0.0, rimW, inside);\n" +
        // The pull: inward along the rim's normal by the profile's share of the bend, the bend held
        // at half the surface's short side (Haze's plain cap) so a small pane never reaches across
        // to the other edge's picture, and eased to nothing across the outermost dp (Haze's
        // edge softness) so the outline's pixel shows the picture just outside it. An offset that
        // vanishes at t 1: a face pixel samples exactly where it is. A seam edge lies past the band
        // (rimRect), so it takes none. pullPx in Java is the same arithmetic.
        "    float pull = edgeProfile(t) * min(sStrength, min(b.x, b.y)) * edge;\n" +
        // The dock surface's soft rim: the bend spread across a band of at least uSoftRim on the
        // soft profile, its pull held at kSoftPull of the band so the picture never folds back
        // (the profile's steepest slope is 15/8), and with the shelf the lower edge thicker,
        // its band and its bend grown together. softB 0 is every other surface, which keeps the
        // narrow ring above. softPullPx in Java.
        "    float softB = 0.0;\n" +
        "    float softS = 0.0;\n" +
        "    if (uSoftRim > 0.0) {\n" +
        "        float lower = uShelf > 0.0 ? max(nb.y, 0.0) * uShelf : 0.0;\n" +
        "        softB = max(sBand, sSoft) * (1.0 + kShelfThick * lower);\n" +
        // A bead's band is tight: its own width, or half the look's band when that is wider,
        // never past kBeadBandShare of the bead's radius, so the face keeps its middle. Its
        // pull is the same held share of that narrower band, which reads as the stronger lens.
        // beadSoftBandPx in Java.
        "        if (beads) {\n" +
        "            softB = min(max(sSoft, 0.5 * sBand), kBeadBandShare * cr) * (1.0 + kShelfThick * lower);\n" +
        "        }\n" +
        "        softB = min(softB, hs);\n" +
        "        softS = min(sStrength * (1.0 + kShelfThick * lower), kSoftPull * softB);\n" +
        "        t = clamp(inside / softB, 0.0, 1.0);\n" +
        "        pull = softProfile(t) * min(softS, min(b.x, b.y)) * edge;\n" +
        "    }\n" +
        // Living glass: the slab's bend lags it on a spring. The edge the lag faces is thicker,
        // bending more and reaching deeper; the edge behind it thinner; still held at half the
        // short side. bendV keeps how much further each pixel's picture moved than at rest, for
        // the colour split below. At rest uLag is 0 and none of this runs.
        // livePullPx in Java.
        // A tilted slab leans its rim the same way: the edge rising toward the viewer is the
        // thicker, the edge going away the thinner, by kTiltLean times the tilt's sine along the
        // edge's normal, summed with the lag's lean and held to a whole one. tiltLean keeps the
        // tilt's part alone, for the gathered light below. Flat, uTilt is 0 and the lean is the
        // lag's, expression for expression. liveLean and tiltLean in Java.
        "    float2 bendV = float2(0.0, 0.0);\n" +
        "    float tiltLean = 0.0;\n" +
        "    float liveK = 0.0;\n" +
        "    float glintW = 0.0;\n" +
        "    if (live) {\n" +
        // How live the slab is, 0..1: the most of a whole lean its lag or its tilt asks, so it
        // eases back with the springs as they settle. Pose only: a press counts by the tilt its
        // rig gives the pane. liveness in Java.
        "        liveK = clamp(max(kLagLean * length(uLag) / (kLagMaxDp * uDensity),\n" +
        "            kTiltLean * length(uTilt)), 0.0, 1.0);\n" +
        // How much of the live glint the gathered light takes, 0..1: liveK eased, so the glint
        // leaves as gently as the springs settle and the springs' last snap to rest (a dp or so of
        // lag, a twentieth of a degree of tilt) moves it by a few thousandths at most. At 0 the light below
        // is the rest look's, expression for expression. glintWeight in Java.
        "        glintW = smoothstep(0.0, 1.0, liveK);\n" +
        "        float lean = kLagLean * dot(nb, uLag) / (kLagMaxDp * uDensity);\n" +
        "        if (tilted) {\n" +
        "            tiltLean = clamp(-kTiltLean * dot(nb, uTilt), -1.0, 1.0);\n" +
        "            lean = lean + tiltLean;\n" +
        "        }\n" +
        "        lean = clamp(lean, -1.0, 1.0);\n" +
        "        float tl = clamp(inside / min(sBand * (1.0 + kLagBand * lean), hs), 0.0, 1.0);\n" +
        "        float bent = edgeProfile(tl) * min(sStrength * (1.0 + kLagBend * lean), min(b.x, b.y)) * edge;\n" +
        "        if (softB > 0.0) {\n" +
        "            float sl = min(softB * (1.0 + kLagBand * lean), hs);\n" +
        "            tl = clamp(inside / sl, 0.0, 1.0);\n" +
        "            bent = softProfile(tl) * min(min(softS * (1.0 + kLagBend * lean), kSoftPull * sl), min(b.x, b.y)) * edge;\n" +
        "        }\n" +
        "        bendV = nb * max(bent - pull, 0.0);\n" +
        "        pull = bent;\n" +
        "    }\n" +
        "    float2 sampleCoord = fragCoord - nb * pull;\n" +
        // The thin edge (GlassEdgeModel): no band, no bend, no lean; across a bevel of a few dp
        // the picture just outside the outline is pressed in (outwardOffsetPx), and a tilt grows
        // or shrinks the bevel a little. The face samples where it is, as today's beyond its band.
        "    bool thin = uThinEdge > 0.0 && !beads;\n" +
        "    float thinLean = 0.0;\n" +
        "    if (thin) {\n" +
        "        if (tilted) {\n" +
        "            thinLean = clamp(-kTiltLean * dot(nb, uTilt), -1.0, 1.0);\n" +
        "        }\n" +
        "        float tb = min(kThinBevelDp * uDensity * (1.0 + kThinTiltBevel * thinLean), hs);\n" +
        "        t = clamp(inside / max(tb, 0.001), 0.0, 1.0);\n" +
        "        float tu = 1.0 - t;\n" +
        "        pull = 0.0;\n" +
        "        bendV = float2(0.0, 0.0);\n" +
        "        sampleCoord = fragCoord + nb * (kThinPull * tb * tu * tu);\n" +
        "    }\n" +
        // The tilted slab's face (tiltOffset). It moves the whole face's picture alike, so it
        // takes no colour split of its own: split there, every edge in the wallpaper would wear a
        // fringe, and the face would read three samples instead of one. The rim's extra bend
        // above carries the colour, through bendV.
        "    if (tilted) {\n" +
        "        sampleCoord = sampleCoord + tiltOffset(p, b, inside, rimW);\n" +
        "    }\n" +
        // The real slab (GlassRealOptics): turned, the picture shifts by the slab's thickness
        // instead of the soft face shift; scaled, it is magnified a little. Flat and unscaled,
        // nothing.
        "    if (thin && uReal.x > 0.0) {\n" +
        "        if (tilted) {\n" +
        "            float2 rd = uTilt / length(uTilt);\n" +
        "            sampleCoord = sampleCoord - tiltOffset(p, b, inside, rimW) - rd * uReal.y;\n" +
        "        }\n" +
        "        if (uReal.z != 1.0 && uReal.z > 0.0) {\n" +
        "            sampleCoord = center + (sampleCoord - center) / uReal.z;\n" +
        "        }\n" +
        "    }\n" +
        // A finger on the glass: its reach, 1 under the fingertip and 0 at uTouchRadius. The
        // picture is drawn a little toward the touch (a shallow lens, uTouchLens of the distance
        // at most), and the glow and the rim light below reuse the same reach.
        "    float touchG = 0.0;\n" +
        "    if (uTouchActive > 0.001) {\n" +
        "        float2 tp = fragCoord - uTouch;\n" +
        "        touchG = (1.0 - smoothstep(0.0, max(uTouchRadius, 1.0), length(tp))) * uTouchActive;\n" +
        "        sampleCoord = sampleCoord - tp * (uTouchLens * touchG);\n" +
        "    }\n" +
        // Per-key lens: magnify the backdrop toward the key centre, fading out to the pill rim.
        "    float lensGlow = 0.0;\n" +
        "    if (uLensActive > 0.001) {\n" +
        "        float2 lp = fragCoord - uLensCenter;\n" +
        "        float ld = -sdRoundRect(lp, uLensHalf, uLensRadius);\n" +
        "        if (ld > 0.0) {\n" +
        "            float2 ln = float2(lp.x / max(uLensHalf.x, 1.0), lp.y / max(uLensHalf.y, 1.0));\n" +
        "            float rr = clamp(length(ln), 0.0, 1.0);\n" +
        "            float kFull = mix(1.0 - uLensStrength, 1.0, smoothstep(0.5, 1.0, rr));\n" +
        "            float k = mix(1.0, kFull, uLensActive);\n" +
        "            float fade = smoothstep(0.0, max(uLensFeather, 1.0), ld) * uLensActive;\n" +
        "            float2 lensCoord = uLensCenter + lp * k;\n" +
        "            float2 lensBent = lensCoord - nb * pull;\n" +
        "            sampleCoord = mix(sampleCoord, lensBent, fade);\n" +
        "            lensGlow = fade * (1.0 - rr);\n" +
        "        }\n" +
        "    }\n" +
        // How far the clearer picture takes over: easing in from the frost at the band's inner
        // edge, half way at the band's middle, uClarity under the rim. Zero on the face.
        "    float x = 1.0 - t;\n" +
        "    float clarityK = uClarity > 0.0 && x > 0.0 ? x * x * (3.0 - 2.0 * x) * uClarity : 0.0;\n" +
        // The soft band clears on the same smootherstep it bends on, so the clearer picture has
        // no inner edge either.
        "    if (softB > 0.0 && clarityK > 0.0) {\n" +
        "        clarityK = x * x * x * (x * (x * 6.0 - 15.0) + 10.0) * uClarity;\n" +
        "    }\n" +
        // While the slab moves, the rim's picture clears toward the clearer frame, so the bend
        // has detail to move (a bevel is thin glass, so less frosted than the face: de Rousiers
        // et al. 2011), and the clear part reaches a little further in; it eases back as liveK
        // does. Inside the band only: the face under the pane's text keeps its frost (Baudisch &
        // Gutwin 2004). At liveK 0 it is the resting term exactly. liveClarityK in Java.
        "    if (live && uLiveClarity > 0.0 && x > 0.0) {\n" +
        "        float xl = min(x * (1.0 + kLiveReach * liveK), 1.0);\n" +
        "        clarityK = xl * xl * (3.0 - 2.0 * xl) * mix(uClarity, 1.0, uLiveClarity * liveK);\n" +
        "    }\n" +
        // Clear's face: the clearer picture shows through by uFaceClarity everywhere, the band
        // included, where one is handed in (uFaceClarity is 0 where none is). At 0 nothing runs.
        // The thin edge's bevel shows the clearer frame, all of it at the outline, where one of
        // its own is bound; the frost bound in its place adds nothing.
        "    if (thin) {\n" +
        "        float xt = 1.0 - t;\n" +
        "        clarityK = uThinEdge > 1.5 ? xt * xt * (3.0 - 2.0 * xt) : 0.0;\n" +
        "    }\n" +
        "    if (faceMix > 0.0) {\n" +
        "        clarityK = mix(clarityK, 1.0, faceMix);\n" +
        "    }\n" +
        // The colour split, at the corners only and in step with the pull there: red reads the
        // picture bent a little less, blue a little more, green as bent (three taps, Haze's
        // Simple). Where a clearer picture shows through, it is split the same way, so the fringe
        // survives at the rim. A pixel with no split, every straight-edge middle and every face
        // pixel among them, takes the one sample.
        "    float split = uDisp > 0.0 ? pull * uDisp * cornerWeight(p, b) : 0.0;\n" +
        // Living glass parts the colours where it bends further than at rest, in step with that
        // extra bend and along it (the rim's inward), so the colour follows the glass. sn is the
        // split's way: the normal at rest.
        "    float2 sn = nb;\n" +
        "    if (live) {\n" +
        "        float2 sv = nb * split + bendV * max(uDisp, kLiveDisp);\n" +
        "        split = length(sv);\n" +
        "        sn = split > 0.0 ? sv / split : nb;\n" +
        "    }\n" +
        // The same split laid on the gathered light, which is sharp at the outline however frosted
        // the picture is: at the corners only, red's light as it stands a little further in and
        // blue's a little further out. A frosted rim (clarity 0, Mist and Tint) blurs the sampled
        // split away, so there this one carries the fringe. Up to Glint's share it gives way as
        // the clearer picture takes over and is gone at Clear's clarity, whose sampled fringe is
        // the glint already. Past Glint the bold edge below adds its own split all the way round.
        // rimSplitPx and boldShare in Java.
        "    float rimCw = uDisp > 0.0 ? cornerWeight(p, b) : 0.0;\n" +
        "    float boldS = uDisp > kGlintDisp ? (uDisp - kGlintDisp) / (kMaxDisp - kGlintDisp) : 0.0;\n" +
        "    float rimSplit = uDisp > 0.0 ? min(uDisp, kGlintDisp) / kMaxDisp * rimCw * kRimSplitDp * uDensity\n" +
        "        * (1.0 - clamp(uClarity / kSharpClarity, 0.0, 1.0)) : 0.0;\n" +
        // The thin edge parts no colours.
        "    if (thin) {\n" +
        "        split = 0.0;\n" +
        "        rimSplit = 0.0;\n" +
        "        boldS = 0.0;\n" +
        "    }\n" +
        "    half4 col = half4(0.0);\n" +
        "    if (split > 0.0) {\n" +
        "        float2 fr = framePx(sampleCoord + sn * split);\n" +
        "        float2 fg = framePx(sampleCoord);\n" +
        "        float2 fb = framePx(sampleCoord - sn * split);\n" +
        "        half4 g = content.eval(fg);\n" +
        "        col = half4(content.eval(fr).r, g.g, content.eval(fb).b, g.a);\n" +
        "        if (clarityK > 0.0) {\n" +
        "            half4 sg = sharp.eval(fg);\n" +
        "            half4 clear = half4(sharp.eval(fr).r, sg.g, sharp.eval(fb).b, sg.a);\n" +
        "            col = mix(col, clear, half(clarityK));\n" +
        "        }\n" +
        "    } else {\n" +
        "        float2 f = framePx(sampleCoord);\n" +
        "        col = content.eval(f);\n" +
        "        if (clarityK > 0.0) {\n" +
        "            col = mix(col, sharp.eval(f), half(clarityK));\n" +
        "        }\n" +
        "    }\n" +
        // Clear's face tone, before the rim's light so that stays the wallpaper's own: a bright
        // backdrop is darkened toward black by up to kDimMax, easing in across kDimFrom..kDimTo of
        // luminance, and the rest lifted toward white by kFaceLift of its darkness. All of it
        // scaled by uDim, so at 0 nothing runs. faceTone in Java.
        "    if (dimK > 0.0) {\n" +
        "        float ca = max(float(col.a), 0.001);\n" +
        "        float3 cc = float3(col.rgb) / ca;\n" +
        "        float cl = dot(cc, kLumaW);\n" +
        "        float dk = dimK * kDimMax * smoothstep(kDimFrom, kDimTo, cl);\n" +
        "        cc = cc * (1.0 - dk);\n" +
        "        cc = cc + (float3(1.0) - cc) * (dimK * kFaceLift * (1.0 - cl));\n" +
        "        col.rgb = half3(cc * ca);\n" +
        "    }\n" +
        // The gathered light: the backdrop's own colour brightened at the outline and fading
        // inward over kGlowDp, brightest toward the key light with the ambient share all round, a
        // finger's light added to it, and less of it over a pale backdrop; first the faint dark
        // edge. That is the rest look, and every surface at rest takes exactly it. While the slab
        // is live (glintW > 0) the share mixes toward the live glint, a sharp lobe where the
        // outline faces uKeyLight and a faint one where it faces straight away, and the dark edge
        // toward the darker one that gives way under the glint; all of it under uKeyLight, so a
        // tipping slab's glint travels round its corners as a fixed light's reflection does, and
        // nothing in it moves by itself. It multiplies the colour, so a blue wallpaper gives a
        // brighter blue edge; only kLift is grey. Its strength
        // is held under the headroom the brightest channel has left (heldK), so no channel clips
        // and the hue is kept: a pale sky's edge stays blue rather than going cyan or white. The
        // min under the alpha is only a guard. Pixels past kGlowReachDp skip it. gatheredLit in
        // Java.
        // The thin edge's light instead of the gathered light: a thin white line where the
        // outline faces the key light (uKeyLight, which a tilt turns) and a thin dark line all
        // round, darkest facing away; the same white on every channel, so no colour is added.
        // lineWeight, specShare, darkShare and lit in GlassEdgeModel.
        "    if (thin) {\n" +
        "        float tc = thinKeyCos(n);\n" +
        "        float tlc = kThinLineDp * uDensity * (1.0 + kThinTiltLine * thinLean);\n" +
        "        float tlw = max(kThinLineWDp * uDensity, kThinLineMinPx);\n" +
        "        if (uReal.x > 0.0 && uReal.w > 0.0) {\n" +
        "            tlw = tlw * uReal.w;\n" +
        "        }\n" +
        "        float td = (max(inside, 0.0) - tlc) / tlw;\n" +
        "        float tline = exp(-td * td);\n" +
        "        float tspec = kThinBase + (tc > 0.0 ? kThinSpec * tc * tc : 0.0);\n" +
        "        float tdark = kThinDark * (kThinDarkAll + (1.0 - kThinDarkAll) * (tc < 0.0 ? tc * tc : 0.0));\n" +
        // The real slab turned: the bevel facing away catches more light (Fresnel) and darkens a
        // little behind it (a longer path through the glass).
        "        if (uReal.x > 0.0 && tilted) {\n" +
        "            float rs = length(uTilt);\n" +
        "            float ra = dot(n, uTilt / rs);\n" +
        "            tspec = tspec + realFresnel(rs, ra);\n" +
        "            tdark = tdark + kRealFarDark * rs * max(ra, 0.0);\n" +
        "        }\n" +
        "        col.rgb = min(half3(col.a), col.rgb * half(1.0 - tdark * tline) + half3(tspec * tline) * col.a);\n" +
        // The real slab's glint: a soft streak across its travel, longer than wide, white.
        "        if (uReal.x > 0.0 && uGlint.w > 0.0 && tilted) {\n" +
        "            float2 gd = uTilt / length(uTilt);\n" +
        "            float2 gq = p - uGlint.xy;\n" +
        "            float ga = dot(gq, gd) / uGlint.z;\n" +
        "            float gc = dot(gq, float2(-gd.y, gd.x)) / (3.0 * uGlint.z);\n" +
        "            col.rgb = min(half3(col.a), col.rgb + half3(uGlint.w * exp(-ga * ga - gc * gc)) * col.a);\n" +
        "        }\n" +
        "    }\n" +
        "    if (!thin)\n" +
        "    if (inside < kGlowReachDp * uDensity) {\n" +
        "        float glow = exp(-max(inside, 0.0) / (kGlowDp * uDensity));\n" +
        "        float pale = dot(float3(col.rgb), kLumaW);\n" +
        "        float k = glow * (gatherShare(n) + 1.5 * touchG) * (1.0 - kPaleCut * pale) * uEdgeGain;\n" +
        "        if (glintW > 0.0) {\n" +
        "            k = glow * (mix(gatherShare(n), liveGatherShare(n), glintW) + 1.5 * touchG)\n" +
        "                * (1.0 - kPaleCut * pale) * uEdgeGain;\n" +
        "        }\n" +
        // Experiment (GlassMotionModel): under the room's light (uRoomKey written) the rest share
        // is that light's lobe, swapped in for the slab's own where the glint leaves it a part.
        // Never written on the shipped model, so this is skipped there.
        "        if (uRoomKey.x != 0.0 || uRoomKey.y != 0.0) {\n" +
        "            k = k + glow * (1.0 - glintW) * (roomGatherShare(n) - gatherShare(n))\n" +
        "                * (1.0 - kPaleCut * pale) * uEdgeGain;\n" +
        "        }\n" +
        // A tilted slab's edge rising toward the viewer catches more of the light, the edge going
        // away less, by kTiltLight per whole tilt lean; still held under the headroom below.
        // tiltLight in Java.
        "        if (tilted) {\n" +
        "            k = k * (1.0 + kTiltLight * tiltLean);\n" +
        "        }\n" +
        // The shelf's lip: the lower edge, where the light that came through the slab leaves it,
        // gathers a little more, over a slightly wider fade than the outline's own, and less over
        // a pale backdrop as the rest of the light does; held under the headroom below with it.
        // shelfLipK in Java.
        "        if (uShelf > 0.0 && n.y > 0.0) {\n" +
        "            k = k + exp(-max(inside, 0.0) / (kShelfLipDp * uDensity)) * kShelfLip * uShelf\n" +
        "                * smoothstep(0.2, 1.0, n.y) * (1.0 - kPaleCut * pale) * uEdgeGain;\n" +
        "        }\n" +
        "        if (glintW > 0.0) {\n" +
        "            col.rgb = col.rgb * half(1.0 - glow * mix(kEdgeShade, kLiveEdgeShade * liveShadeShare(n), glintW));\n" +
        "        } else {\n" +
        "            col.rgb = col.rgb * half(1.0 - glow * kEdgeShade);\n" +
        "        }\n" +
        "        float peak = float(max(col.r, max(col.g, col.b)));\n" +
        "        float kRaw = k;\n" +
        "        k = heldK(k, max(float(col.a) - peak, 0.0) / (kGain * peak + kLift));\n" +
        "        if (rimSplit > 0.0) {\n" +
        // Red's light as if its outline lay rimSplit further in, blue's as if it lay rimSplit
        // further out: each channel's glow moved along the same exponential, held as green's is.
        "            float kMax = max(float(col.a) - peak, 0.0) / (kGain * peak + kLift);\n" +
        "            float gs = kGlowDp * uDensity;\n" +
        "            float at = max(inside, 0.0);\n" +
        "            float kr = heldK(kRaw * exp((at - max(inside - rimSplit, 0.0)) / gs), kMax);\n" +
        "            float kb = heldK(kRaw * exp((at - max(inside + rimSplit, 0.0)) / gs), kMax);\n" +
        "            float3 kc = float3(kr, k, kb);\n" +
        "            col.rgb = min(half3(col.a), col.rgb * half3(1.0 + kGain * kc) + half3(kLift * kc));\n" +
        "        } else {\n" +
        "            col.rgb = min(half3(col.a), col.rgb * half(1.0 + kGain * k) + half3(kLift * k));\n" +
        "        }\n" +
        "    }\n" +
        // The bold edge past Glint: the outline's light split as a lens splits it, on every side
        // and at every clarity, as strong as boldS. Across the depth it follows
        // u exp((1 - u^2) / 2), u in fringe widths from where the two meet: a cool fringe on the
        // outline's own pixels (u < 0) and a warm one right against it inside (u > 0), mirror
        // images, so the edge as a whole keeps its hue, and nothing past 1.8 dp, so no second
        // ring. Each pixel is mixed toward its fringe's full colour, by a share divided by the
        // tint's transmission in advance (uEdgeGain), so what shows through the tint is about the
        // same on every surface and keeps its own hue over the tint's: a mix toward a full colour
        // outweighs the tint laid over it, where added light was recoloured by it. A mix of two
        // colours under the alpha never clips. Up to Glint boldS is 0 and nothing here runs.
        // boldFringe in Java.
        "    if (boldS > 0.0) {\n" +
        "        float bw = max(kBoldLobeDp * uDensity, kBoldMinPx);\n" +
        "        float bu = max(inside, 0.0) / bw - kBoldCentre;\n" +
        "        if (bu < kBoldReach) {\n" +
        "            float bs = bu * exp(0.5 * (1.0 - bu * bu));\n" +
        "            float bm = min(abs(bs) * boldS * kBoldMix * uEdgeGain, kBoldMixMax);\n" +
        "            float3 bt = (bs > 0.0 ? kBoldWarm : kBoldCool) * float(col.a);\n" +
        "            col.rgb = half3(mix(float3(col.rgb), bt, bm));\n" +
        "        }\n" +
        "    }\n" +
        // The pressed key's glow and the faint scatter under a finger stay small additive light.
        "    col.rgb = col.rgb + half3(lensGlow * kKeyGlow + 0.045 * touchG * touchG);\n" +
        // A bead's outline is its own: a pixel wide, anti-aliased, nothing outside it.
        "    if (beads) {\n" +
        "        col = col * half(clamp(inside + 0.5, 0.0, 1.0));\n" +
        "    }\n" +
        "    return col;\n" +
        "}\n";

    /** The local matrix's values, row-major as {@link Matrix#getValues} gives them, for none. */
    private static final float[] IDENTITY = {1f, 0f, 0f, 0f, 1f, 0f, 0f, 0f, 1f};

    /**
     * The program's own mapping from a surface pixel {@code (x, y)} to the content's pixel, into
     * {@code out}: {@code local} (a {@link Matrix}'s nine values) with its perspective divide,
     * then the aim undone. The plain draw's shader matrix ({@link GlassAnchor.Aim#shaderMatrix})
     * is its inverse, so the two draws sample the same wallpaper.
     */
    static void framePx(@NonNull float[] local, float scaleX, float scaleY, float offsetX,
                        float offsetY, float x, float y, @NonNull float[] out) {
        float hx = local[0] * x + local[1] * y + local[2];
        float hy = local[3] * x + local[4] * y + local[5];
        float hw = local[6] * x + local[7] * y + local[8];
        out[0] = (hx / hw - offsetX) / Math.max(1e-4f, scaleX);
        out[1] = (hy / hw - offsetY) / Math.max(1e-4f, scaleY);
    }

    /**
     * The gathered light's key light, {@code kKeyLight}: up and to the left, a unit vector in the
     * slab's own px axes (y down). The rest look's fixed light, and what {@code uKeyLight} holds
     * on a flat, still slab; {@link #keyLight} turns it with a pose for the live glint.
     */
    static final float KEY_LIGHT_X = -0.552f;
    static final float KEY_LIGHT_Y = -0.834f;

    /**
     * How high the key light stands over the glass, as the tangent of its elevation: 1, 45
     * degrees. The program's light is a direction round the outline; turning it about a tilt axis
     * needs it in three dimensions, and this is the one number that lifts it there. It changes
     * nothing at rest. At 45 degrees a tilt across the light turns the glint round the outline by
     * {@code atan(sin 2θ)}: 6 degrees at 3 of tilt, 30 at 18.
     */
    static final float KEY_LIGHT_RISE = 1f;
    /**
     * The most of a tilt the light is turned by, as a sine: 20 degrees, so 40 of turn. The
     * plank's 18 plus a lag's whole lean (about 5) would pass it. Held there, a light standing
     * at {@link #KEY_LIGHT_RISE} never crosses the slab's normal, where its direction round the
     * outline would flip to the far side in one frame.
     */
    static final float KEY_LIGHT_MAX_SINE = 0.342f;

    /**
     * {@code uKeyLight}: the key light as the slab's pose turns it, into {@code out}, a unit
     * vector in the slab's own px axes. A light fixed in the world, seen in the frame of a plate
     * tipped by θ, turns about the tilt axis; its reflection turns twice that (the law of
     * reflection), so the light is turned by 2θ about that axis, toward the edge rising toward
     * the viewer: 6 degrees at 3 degrees of tilt and 36 at 18 (glass-perception research,
     * recommendation 1; Doerschner et al. 2011 rocked their stimuli ±15 degrees, the same scale).
     * The pose is the tilt ({@link #tiltVector}) and the lag's lean, which the bend already takes
     * as a tilt would ({@link #liveLean}): its whole lean, held to one, counts as the tilt that
     * leans an edge a whole one ({@link #TILT_LEAN_GAIN}), toward the edge the lag faces, so the
     * glint, the counter-lobe and the dark edge stay with the bend and the slab's shape (Kim et
     * al. 2011: any misalignment between a highlight and its shape costs gloss). Nothing else
     * moves it, and nothing on a timer. Exactly {@link #KEY_LIGHT_X}, {@link #KEY_LIGHT_Y} flat
     * and still.
     */
    static void keyLight(float tiltX, float tiltY, float lagXPx, float lagYPx, float density,
                         @NonNull float[] out) {
        keyLight(KEY_LIGHT_X, KEY_LIGHT_Y, tiltX, tiltY, lagXPx, lagYPx, density, out);
    }

    /**
     * {@link #keyLight(float, float, float, float, float, float[])} turning the key light
     * {@code (baseX, baseY)}, a unit vector, instead of the fixed one: the room's light
     * ({@link GlassMotionModel#roomKeyLight}) on the experimental motion models.
     */
    static void keyLight(float baseX, float baseY, float tiltX, float tiltY, float lagXPx,
                         float lagYPx, float density, @NonNull float[] out) {
        out[0] = baseX;
        out[1] = baseY;
        float gain = LAG_LEAN_GAIN / (GlassMotionLight.LAG_MAX_DP * Math.max(density, 1e-3f));
        float leanX = lagXPx * gain, leanY = lagYPx * gain;
        float lean = (float) Math.hypot(leanX, leanY);
        if (lean > 1f) {
            leanX /= lean;
            leanY /= lean;
        }
        float px = tiltX - leanX / TILT_LEAN_GAIN;
        float py = tiltY - leanY / TILT_LEAN_GAIN;
        float s = (float) Math.hypot(px, py);
        if (!(s > 0f)) return;
        float dx = px / s, dy = py / s;
        s = Math.min(s, KEY_LIGHT_MAX_SINE);
        // 2θ from sin θ: no trigonometry.
        float cos2 = 1f - 2f * s * s;
        float sin2 = 2f * s * (float) Math.sqrt(1f - s * s);
        // The light (KEY_LIGHT, KEY_LIGHT_RISE) over its in-plane length: along the tilt it turns
        // with the rise toward -d; across it, it is unmoved.
        float along = baseX * dx + baseY * dy;
        float turned = along * cos2 - KEY_LIGHT_RISE * sin2;
        float lx = baseX + dx * (turned - along);
        float ly = baseY + dy * (turned - along);
        float length = (float) Math.hypot(lx, ly);
        if (!(length > 1e-4f)) return;
        out[0] = lx / length;
        out[1] = ly / length;
    }

    /** Rec. 709's luma weights, {@code kLumaW}: how pale a sample is. */
    static final float LUMA_R = 0.2126f;
    static final float LUMA_G = 0.7152f;
    static final float LUMA_B = 0.0722f;

    /** The program's {@code kDecay}: Haze's edge profile's decay length, as a share of the band. */
    static final float EDGE_DECAY = 0.225f;

    /** The program's {@code kKeyGlow}: the white a pressed key adds at its centre. */
    static final float KEY_GLOW = 0.15f;

    /** AGSL's {@code smoothstep}. */
    static float smoothstep(float edge0, float edge1, float x) {
        float t = Math.max(0f, Math.min(1f, (x - edge0) / (edge1 - edge0)));
        return t * t * (3f - 2f * t);
    }

    /**
     * The program's {@code edgeProfile}: the bend's share across the band, {@code t} 0 at the rim
     * to 1 at the band's inner edge, Haze's {@code exp(-t / 0.225) (1 - t²)²}.
     */
    static float edgeProfile(float t) {
        float u = 1f - t * t;
        return (float) Math.exp(-t / EDGE_DECAY) * u * u;
    }

    /**
     * The program's pull, in px, for a pixel {@code insidePx} in from the rim of a surface whose
     * half short side is {@code halfShortPx}: the profile across the band times the strength held
     * at that half side, eased to nothing across the outermost {@code rimWidthPx}. The band is
     * held at the half short side too ({@link #heldBandPx}), so the pull is gone by the centre
     * line however short the surface.
     */
    static float pullPx(float insidePx, float bandPx, float strengthPx, float halfShortPx, float rimWidthPx) {
        float t = Math.max(0f, Math.min(1f, insidePx / heldBandPx(bandPx, halfShortPx)));
        return edgeProfile(t) * Math.min(strengthPx, halfShortPx) * smoothstep(0f, rimWidthPx, insidePx);
    }

    // ------------------------------------------------------------------------ the concave lens

    /**
     * Which way the picture is pulled along the rim's outward normal: a convex rim samples from
     * further in ({@code -n * pull}, the picture swells out to the rim), the concave lens from
     * further out ({@code +n * pull}, the picture is drawn in toward the centre line).
     */
    public static final int CONVEX_SIGN = -1;
    public static final int CONCAVE_SIGN = 1;
    /** How deep the concave band reaches at most, dp: the program's {@code uConcave.y}. */
    public static final float CONCAVE_BAND_DP = 12f;
    /**
     * The most of the surface's short side the concave band takes ({@code kConcaveBandShare}).
     * Under a half, so the top and bottom bands never meet: on a 30 dp slab they leave the middle
     * fifth untouched.
     */
    public static final float CONCAVE_BAND_MAX_SHARE = 0.4f;
    /** The deepest pull, as a share of the band ({@code kConcavePullShare}). */
    public static final float CONCAVE_PULL_SHARE = 0.2f;
    /**
     * The steepest the pull rises across the lip, px per px ({@code kConcaveLipSlope}). Under 1,
     * so a pixel's sample never passes its outer neighbour's: the picture is never folded back,
     * and never stretched by more than {@code 1 / (1 - slope)}, where a steeper bend smears one
     * row of the backdrop down a column (the old convex bend on this slab, whose pull fell
     * 2.7 px per px). At a half the outermost px are stretched at most twice and every sample
     * stays inside the outline ({@link #concavePullPx}).
     */
    public static final float CONCAVE_LIP_MAX_SLOPE = 0.5f;

    /** The concave band on a surface whose short side is {@code shortSidePx}: {@link #CONCAVE_BAND_DP}, held at {@link #CONCAVE_BAND_MAX_SHARE} of it. */
    public static float concaveBandPx(float density, float shortSidePx) {
        return Math.max(0f, Math.min(CONCAVE_BAND_DP * density,
            CONCAVE_BAND_MAX_SHARE * Math.max(0f, shortSidePx)));
    }

    /** The deepest pull in a concave band {@code bandPx} deep. */
    public static float concavePeakPx(float bandPx) {
        return CONCAVE_PULL_SHARE * bandPx;
    }

    /**
     * How far in the pull rises to its peak: just wide enough that a smoothstep's steepest slope
     * (1.5 times its mean) stays at {@link #CONCAVE_LIP_MAX_SLOPE}. Three fifths of the band.
     */
    public static float concaveLipPx(float bandPx) {
        return 1.5f * concavePeakPx(bandPx) / CONCAVE_LIP_MAX_SLOPE;
    }

    /**
     * The program's {@code concavePull}: how far out, px, a pixel {@code insidePx} in from the
     * rim of a concave band {@code bandPx} deep takes its picture from. Nothing at the outline,
     * rising across the lip ({@link #concaveLipPx}) to the peak, then falling to nothing at the
     * band's inner edge, both on a smoothstep, so the pull and its slope are continuous
     * everywhere. Its rise is at most {@link #CONCAVE_LIP_MAX_SLOPE} px per px, so the sample
     * {@code insidePx - pull} only ever moves inward with the pixel (no fold), and since the
     * pull is at most 0.375 of {@code insidePx} the sample stays inside the outline.
     */
    public static float concavePullPx(float insidePx, float bandPx) {
        if (!(insidePx > 0f) || insidePx >= bandPx) return 0f;
        float peak = concavePeakPx(bandPx);
        float lip = concaveLipPx(bandPx);
        if (insidePx < lip) return peak * smoothstep(0f, lip, insidePx);
        return peak * (1f - smoothstep(lip, bandPx, insidePx));
    }

    /**
     * Where a pixel at {@code (px, py)} (from the centre) of a surface of half size
     * {@code (bx, by)} and corner {@code cr} samples from under the concave lens, as an offset
     * into {@code out}: {@code CONCAVE_SIGN * n * pull} along the same eased normal the convex
     * bend uses. The program's concave branch in Java; allocates nothing.
     */
    public static void concaveOffset(@NonNull float[] out, float px, float py, float bx, float by,
                                     float cr, float density) {
        float hs = Math.min(bx, by);
        float band = concaveBandPx(density, 2f * hs);
        float inside = insidePx(px, py, bx, by, cr);
        rectNormal(out, px, py, bx, by, Math.min(Math.max(1.5f * cr, band), hs));
        float pull = CONCAVE_SIGN * concavePullPx(inside, band);
        out[0] *= pull;
        out[1] *= pull;
    }

    /**
     * How far in a band reaches on a surface whose half short side is {@code halfShortPx}: its
     * own width, held at that half side (the program's {@code min(uBand, hs)} and its soft and
     * live bands alike). The two halves of a surface pull opposite ways across its centre line,
     * so a band reaching past it leaves a pull there and tears the picture into a seam: a lone
     * one-row band under a look whose Edge width, or the dock's 24 dp soft rim, is deeper than
     * half the row. Never under a pixel.
     */
    static float heldBandPx(float bandPx, float halfShortPx) {
        return Math.max(1f, Math.min(bandPx, Math.max(0f, halfShortPx)));
    }

    /**
     * The deepest band the program can draw on a surface, before the half-side hold: the look's
     * band or the soft rim, whichever is wider, grown by a whole shelf and, while the slab is
     * live, by a whole lean ({@link #LAG_BAND}). The program's {@code reach}.
     */
    static float bendReachPx(float bandPx, float softRimPx, float shelf, boolean live) {
        return Math.max(bandPx, Math.max(0f, softRimPx)) * (1f + SHELF_THICKEN * Math.max(0f, shelf))
            * (live ? 1f + LAG_BAND : 1f);
    }

    /**
     * The radius the bend's normal eases round a corner on: half again the drawn corner, or the
     * deepest band ({@code reachPx}) where that is more, held at the half short side. The normal
     * only snaps from one edge's to the other's on the rect inside this radius, and every pixel
     * there is at least this far in, past every band, so it is never pulled where the normal
     * snaps. Eased only round the drawn corner, a 3 dp Corners under a 24 dp band snapped across
     * a 45 degree line from each corner while the pull was still strong: a crease that, on a
     * one-row band, met its twin at the centre line as a chevron. The program's
     * {@code min(max(cr * 1.5, reach), hs)}; the gathered light keeps its own, round the drawn
     * corner.
     */
    static float bendNormalRadiusPx(float cornerRadiusPx, float reachPx, float halfShortPx) {
        return Math.min(Math.max(1.5f * Math.max(0f, cornerRadiusPx), reachPx),
            Math.max(0f, halfShortPx));
    }

    /**
     * The program's {@code sdRoundRect}, negated: how far {@code (px, py)} (from the centre) is
     * inside a rounded rect of half size {@code (bx, by)} and corner {@code r}; negative outside.
     */
    static float insidePx(float px, float py, float bx, float by, float r) {
        float qx = Math.abs(px) - bx + r;
        float qy = Math.abs(py) - by + r;
        float outside = (float) Math.hypot(Math.max(qx, 0f), Math.max(qy, 0f));
        return -(Math.min(Math.max(qx, qy), 0f) + outside - r);
    }

    /**
     * The program's {@code rectNormal} into {@code out}: round the corner arc of radius {@code r},
     * straight out along an edge, and on the inner rect, where no arc reaches, the axis of the
     * nearer edge.
     */
    static void rectNormal(@NonNull float[] out, float px, float py, float bx, float by, float r) {
        float qx = Math.abs(px) - bx + r;
        float qy = Math.abs(py) - by + r;
        float ox = Math.max(qx, 0f), oy = Math.max(qy, 0f);
        float len = (float) Math.hypot(ox, oy);
        float sx = px < 0f ? -1f : 1f, sy = py < 0f ? -1f : 1f;
        if (len > 0.001f) {
            out[0] = sx * ox / len;
            out[1] = sy * oy / len;
            return;
        }
        float useX = qx >= qy ? 1f : 0f;
        out[0] = sx * useX;
        out[1] = sy * (1f - useX);
    }

    /**
     * Where a resting pixel at {@code (px, py)} (from the centre) of a surface of half size
     * {@code (bx, by)} and corner {@code cr} samples from, as an offset into {@code out}: the pull
     * along the bend's normal, the program's {@code -nb * pull}. {@code softRimPx} and
     * {@code shelf} are the dock surface's ({@link Program#setDockSurface}); 0 and 0 is the
     * narrow ring every other surface wears.
     */
    static void restBendOffset(@NonNull float[] out, float px, float py, float bx, float by,
                               float cr, float bandPx, float strengthPx, float softRimPx,
                               float shelf, float rimWidthPx) {
        float hs = Math.min(bx, by);
        float inside = insidePx(px, py, bx, by, cr);
        float[] n = new float[2];
        rectNormal(n, px, py, bx, by,
            bendNormalRadiusPx(cr, bendReachPx(bandPx, softRimPx, shelf, false), hs));
        float pull;
        if (softRimPx > 0f) {
            float lower = shelf > 0f ? Math.max(n[1], 0f) * shelf : 0f;
            pull = softPullPx(inside, bandPx, softRimPx, strengthPx, hs, rimWidthPx, lower);
        } else {
            pull = pullPx(inside, bandPx, strengthPx, hs, rimWidthPx);
        }
        out[0] = -n[0] * pull;
        out[1] = -n[1] * pull;
    }

    /** The program's {@code cornerWeight}, for a pixel at {@code (px, py)} from the centre of a surface of half size {@code (bx, by)}. */
    static float cornerWeight(float px, float py, float bx, float by) {
        return Math.min(Math.abs(px * py) / Math.max(bx * by, 1f), 1f);
    }

    /**
     * The program's {@code gatherShare}, the rest look: how much of the gathered light the outline
     * with outward normal {@code (nx, ny)} takes, {@link Look#AMBIENT} all round and the rest on
     * the fixed key light's wide lobe. Exactly the arithmetic from before the travelling glint.
     */
    static float gatherShare(float nx, float ny) {
        float c = Math.max(nx * KEY_LIGHT_X + ny * KEY_LIGHT_Y, 0f);
        float key = c > 0f ? (float) Math.pow(c, Look.KEY_EXPONENT) : 0f;
        return Look.AMBIENT + (1f - Look.AMBIENT) * key;
    }

    /**
     * The program's {@code liveKeyLobe}: the live glint's narrow lobe on an outline facing its
     * key light by the cosine {@code c}, 0..1.
     */
    static float liveKeyLobe(float c) {
        return c > 0f ? (float) Math.pow(Math.min(c, 1f), Look.LIVE_KEY_EXPONENT) : 0f;
    }

    /**
     * The program's {@code liveGatherShare}, the live glint under the key light {@code (lx, ly)}
     * ({@link #keyLight}): {@link Look#AMBIENT} all round and the rest on the narrow lobe at
     * {@link Look#KEY_PEAK}, plus {@link Look#COUNTER} of it facing straight away.
     */
    static float liveGatherShare(float nx, float ny, float lx, float ly) {
        float c = nx * lx + ny * ly;
        return Look.AMBIENT + (1f - Look.AMBIENT) * Look.KEY_PEAK
            * (liveKeyLobe(c) + Look.COUNTER * liveKeyLobe(-c));
    }

    /**
     * The program's {@code liveShadeShare}: how much of the live dark edge
     * ({@link Look#LIVE_EDGE_SHADE}) the outline with outward normal {@code (nx, ny)} takes under
     * the key light {@code (lx, ly)}: all of it but under the narrow lobe, where it gives way to
     * the glint.
     */
    static float liveShadeShare(float nx, float ny, float lx, float ly) {
        return 1f - liveKeyLobe(nx * lx + ny * ly);
    }

    /** AGSL's {@code mix}: {@code x (1 - a) + y a}. */
    static float mix(float x, float y, float a) {
        return x * (1f - a) + y * a;
    }

    /**
     * The share the program's gathered light takes for a slab at glint weight {@code glintW}
     * ({@link #glintWeight}) under the key light {@code (lx, ly)}: the rest look's
     * {@link #gatherShare} at 0, by the same expression the program runs there, and mixed toward
     * {@link #liveGatherShare} as the slab is live.
     */
    static float gatherShare(float nx, float ny, float lx, float ly, float glintW) {
        float rest = gatherShare(nx, ny);
        if (!(glintW > 0f)) return rest;
        return mix(rest, liveGatherShare(nx, ny, lx, ly), glintW);
    }

    /**
     * The dark edge's strength the program lays under the light at glint weight {@code glintW}:
     * exactly {@link Look#EDGE_SHADE} at 0, mixed toward {@link Look#LIVE_EDGE_SHADE} times
     * {@link #liveShadeShare} as the slab is live.
     */
    static float edgeShade(float nx, float ny, float lx, float ly, float glintW) {
        if (!(glintW > 0f)) return Look.EDGE_SHADE;
        return mix(Look.EDGE_SHADE, Look.LIVE_EDGE_SHADE * liveShadeShare(nx, ny, lx, ly), glintW);
    }

    /**
     * The program's {@code glow}: 1 at the outline, 1/e {@link Look#GLOW_DP} in, and nothing from
     * {@link Look#GLOW_REACH_DP} in, where the program skips the term.
     */
    static float glow(float insidePx, float density) {
        if (insidePx >= Look.GLOW_REACH_DP * density) return 0f;
        return (float) Math.exp(-Math.max(insidePx, 0f) / (Look.GLOW_DP * density));
    }

    /**
     * The program's {@code k}, with no finger on the glass: the gathered light's strength at a
     * pixel {@code insidePx} in from the outline, whose outline faces the light by
     * {@code share} ({@link #gatherShare}), over a sample of luma {@code luma}.
     */
    static float gatherK(float insidePx, float density, float share, float luma) {
        return glow(insidePx, density) * share * (1f - Look.PALE_CUT * luma);
    }

    /**
     * The program's {@code heldK}: the light's strength {@code k} held under {@code kMax}, the
     * most the sample's brightest channel takes before it clips. Exactly {@code k} up to
     * {@link Look#HEADROOM_KNEE} of {@code kMax}; past it {@code kMax (1 - 1 / (4 r))} with
     * {@code r = k / kMax}, which joins the straight line there with the same slope and only
     * nears {@code kMax}.
     */
    static float heldK(float k, float kMax) {
        float r = k / Math.max(kMax, 1e-6f);
        return r <= Look.HEADROOM_KNEE ? k : kMax * (1f - Look.HEADROOM_KNEE * Look.HEADROOM_KNEE / r);
    }

    /**
     * The headroom {@link #heldK} holds the light under, for a premultiplied sample whose
     * brightest channel is {@code peak} at alpha {@code a}: the {@code k} at which that channel,
     * brightened by {@link Look#GAIN} and lifted by {@link Look#LIFT}, would reach the alpha.
     */
    static float headroomK(float peak, float a) {
        return Math.max(a - peak, 0f) / (Look.GAIN * peak + Look.LIFT);
    }

    /**
     * The program's gathered light on a premultiplied sample {@code (r, g, b, a)}, with no finger
     * on the glass and the slab at rest, into {@code out}: darkened by {@link Look#EDGE_SHADE} on
     * the glow, brightened
     * in proportion to itself by {@link Look#GAIN} plus {@link Look#LIFT} of grey, both times
     * {@code k} held under the brightest channel's headroom ({@link #heldK}), and held under the
     * alpha as a guard.
     */
    static void gatheredLit(float r, float g, float b, float a, float insidePx, float density,
                            float nx, float ny, @NonNull float[] out) {
        gatheredLit(r, g, b, a, insidePx, density, nx, ny, 1f, out);
    }

    /** {@link #gatheredLit(float, float, float, float, float, float, float, float, float[])} raised by {@code edgeGain} ({@code uEdgeGain}). */
    static void gatheredLit(float r, float g, float b, float a, float insidePx, float density,
                            float nx, float ny, float edgeGain, @NonNull float[] out) {
        float luma = r * LUMA_R + g * LUMA_G + b * LUMA_B;
        float k = gatherK(insidePx, density, gatherShare(nx, ny), luma) * edgeGain;
        float shade = 1f - glow(insidePx, density) * Look.EDGE_SHADE;
        float sr = r * shade, sg = g * shade, sb = b * shade;
        if (k > 0f) k = heldK(k, headroomK(Math.max(sr, Math.max(sg, sb)), a));
        float gain = 1f + Look.GAIN * k;
        float lift = Look.LIFT * k;
        out[0] = Math.min(a, sr * gain + lift);
        out[1] = Math.min(a, sg * gain + lift);
        out[2] = Math.min(a, sb * gain + lift);
    }

    /**
     * The program's {@code faceFade}: how much of Clear's sharp face and tone a surface whose short
     * side is {@code shortSidePx} keeps: 1 at {@link Look#FACE_FADE_FROM_DP} or under, 0 at
     * {@link Look#FACE_FADE_TO_DP} or over, smoothstep between.
     */
    static float faceFade(float shortSidePx, float density) {
        float d = Math.max(density, 1e-4f);
        float u = Math.max(0f, Math.min(1f, (shortSidePx / d - Look.FACE_FADE_FROM_DP)
            / (Look.FACE_FADE_TO_DP - Look.FACE_FADE_FROM_DP)));
        return 1f - u * u * (3f - 2f * u);
    }

    /**
     * The program's {@code sizeK}: what the band and the bend are scaled by for a surface whose
     * short side is {@code shortSidePx}, at {@code sizeLens} (0..1): 1 at 0, otherwise the short
     * side over {@link Look#SIZE_REF_DP} held to {@link Look#SIZE_MIN}..{@link Look#SIZE_MAX},
     * mixed in by {@code sizeLens}.
     */
    static float sizeLensK(float shortSidePx, float density, float sizeLens) {
        if (!(sizeLens > 0f)) return 1f;
        float k = Math.max(Look.SIZE_MIN, Math.min(Look.SIZE_MAX,
            shortSidePx / (Look.SIZE_REF_DP * Math.max(density, 1e-4f))));
        return 1f + (k - 1f) * sizeLens;
    }

    /**
     * The program's face tone on an opaque sample of luminance {@code luma} (0..1) at {@code dim}
     * (0..1): the share the sample is darkened by toward black, {@code out[0]}, and the share of
     * its distance to white it is lifted by after, {@code out[1]}. Both 0 at dim 0.
     */
    static void faceTone(float luma, float dim, @NonNull float[] out) {
        float u = Math.max(0f, Math.min(1f, (luma - Look.DIM_FROM) / (Look.DIM_TO - Look.DIM_FROM)));
        out[0] = dim * Look.DIM_MAX * (u * u * (3f - 2f * u));
        out[1] = dim * Look.FACE_LIFT * (1f - luma);
    }

    /**
     * The program's {@code rimSplit}: how far red's and blue's gathered light part, in px, at a
     * pixel taking {@code cornerWeight} of the split ({@link #cornerWeight}), for the look's
     * {@code dispersion} ({@code uDisp}) and the {@code clarity} the program is given
     * ({@code uClarity}). Nothing without dispersion. The part up to Glint's share
     * ({@link Look#GLINT_SHARE}) lives at the corners and fades to nothing at
     * {@link Look#SHARP_CLARITY}, where the sampled fringe carries Glint by itself; past it the
     * light's split stays Glint's, and the bold edge is its own term ({@link #boldFringe}). At or
     * under Glint the arithmetic is the old one term for term.
     */
    static float rimSplitPx(float dispersion, float clarity, float cornerWeight, float density) {
        if (dispersion <= 0f) return 0f;
        float sharp = Math.max(0f, Math.min(1f, clarity / Look.SHARP_CLARITY));
        return Math.min(dispersion, Look.GLINT_SHARE) / Look.MAX_DISPERSION_SHARE * cornerWeight
                * Look.RIM_SPLIT_DP * density * (1f - sharp);
    }

    /**
     * How much of the bold edge a share {@code dispersion} ({@code uDisp}) asks: 0 up to Glint's
     * share, 1 at {@link Look#MAX_DISPERSION_SHARE}, in proportion between.
     */
    static float boldShare(float dispersion) {
        if (dispersion <= Look.GLINT_SHARE) return 0f;
        return (dispersion - Look.GLINT_SHARE) / (Look.MAX_DISPERSION_SHARE - Look.GLINT_SHARE);
    }

    /**
     * {@link #gatheredLit(float, float, float, float, float, float, float, float, float, float[])}
     * with the light split by {@code splitPx} ({@link #rimSplitPx}): red's light as it stands that
     * far further in, blue's that far further out, each held under the same headroom as green's.
     * A split of 0 is the unsplit light exactly.
     */
    static void gatheredLitSplit(float r, float g, float b, float a, float insidePx, float density,
                                 float nx, float ny, float edgeGain, float splitPx,
                                 @NonNull float[] out) {
        gatheredLit(r, g, b, a, insidePx, density, nx, ny, edgeGain, out);
        if (splitPx <= 0f || insidePx >= Look.GLOW_REACH_DP * density) return;
        float luma = r * LUMA_R + g * LUMA_G + b * LUMA_B;
        float kRaw = gatherK(insidePx, density, gatherShare(nx, ny), luma) * edgeGain;
        float shade = 1f - glow(insidePx, density) * Look.EDGE_SHADE;
        float sr = r * shade, sb = b * shade;
        float kMax = headroomK(Math.max(sr, Math.max(g * shade, sb)), a);
        float gs = Look.GLOW_DP * density;
        float at = Math.max(insidePx, 0f);
        float kr = heldK(kRaw * (float) Math.exp((at - Math.max(insidePx - splitPx, 0f)) / gs), kMax);
        float kb = heldK(kRaw * (float) Math.exp((at - Math.max(insidePx + splitPx, 0f)) / gs), kMax);
        out[0] = Math.min(a, sr * (1f + Look.GAIN * kr) + Look.LIFT * kr);
        out[2] = Math.min(a, sb * (1f + Look.GAIN * kb) + Look.LIFT * kb);
    }

    /**
     * The program's bold edge's profile across the depth, {@code u exp((1 - u²) / 2)} with
     * {@code u} in fringe widths ({@link Look#BOLD_LOBE_DP}, never under
     * {@link Look#BOLD_MIN_LOBE_PX}) from where the two fringes meet ({@link Look#BOLD_CENTRE}):
     * -1 at the cool fringe's peak, 1 at the warm one's, 0 from {@link Look#BOLD_REACH} past the
     * meeting point, where the program skips the term.
     */
    static float boldProfile(float insidePx, float density) {
        float w = Math.max(Look.BOLD_LOBE_DP * density, Look.BOLD_MIN_LOBE_PX);
        float u = Math.max(insidePx, 0f) / w - Look.BOLD_CENTRE;
        if (u >= Look.BOLD_REACH) return 0f;
        return u * (float) Math.exp(0.5f * (1f - u * u));
    }

    /**
     * The program's {@code bm}: how far the bold edge mixes a pixel {@code insidePx} in toward
     * its fringe's colour, 0..{@link Look#BOLD_MIX_MAX}: the profile's size
     * ({@link #boldProfile}) times {@code boldS} ({@link #boldShare}), {@link Look#BOLD_MIX} and
     * {@code edgeGain}.
     */
    static float boldMix(float insidePx, float density, float boldS, float edgeGain) {
        return Math.min(Math.abs(boldProfile(insidePx, density)) * boldS * Look.BOLD_MIX * edgeGain,
            Look.BOLD_MIX_MAX);
    }

    /**
     * The program's bold edge, on a premultiplied colour {@code rgb} (already lit) at alpha
     * {@code a}, in place: at {@code boldS} ({@link #boldShare}) of its strength, a pixel
     * {@code insidePx} in from the outline is mixed toward the cool fringe's colour or the warm
     * one's ({@link Look#BOLD_COOL}, {@link Look#BOLD_WARM}, premultiplied by {@code a}) by
     * {@link #boldMix}. A mix of two colours under the alpha stays under it. Nothing at
     * {@code boldS} 0.
     */
    static void boldFringe(@NonNull float[] rgb, float a, float insidePx, float density,
                           float boldS, float edgeGain) {
        if (boldS <= 0f) return;
        float s = boldProfile(insidePx, density);
        float m = boldMix(insidePx, density, boldS, edgeGain);
        float[] colour = s > 0f ? Look.BOLD_WARM : Look.BOLD_COOL;
        for (int i = 0; i < 3; i++) rgb[i] = rgb[i] * (1f - m) + colour[i] * a * m;
    }

    /**
     * The program's whole edge with no finger on the glass: the gathered light split by
     * {@code splitPx} ({@link #gatheredLitSplit}), then the bold edge at {@code boldS}
     * ({@link #boldFringe}). At {@code boldS} 0 it is {@link #gatheredLitSplit} exactly.
     */
    static void edgeLit(float r, float g, float b, float a, float insidePx, float density,
                        float nx, float ny, float edgeGain, float splitPx, float boldS,
                        @NonNull float[] out) {
        gatheredLitSplit(r, g, b, a, insidePx, density, nx, ny, edgeGain, splitPx, out);
        boldFringe(out, a, insidePx, density, boldS, edgeGain);
    }

    /** The key lens's own strength and feather, which no knob reaches: the press reads the same in both modes. */
    private static final float LENS_STRENGTH = 0.20f;
    private static final float LENS_FEATHER_DP = 10f;

    /**
     * How far the picture is drawn toward a resting finger, as a share of the distance to it at
     * the touch's centre: a shallow lens, a few px at most on a phone, so the glass answers the
     * finger without the picture swimming.
     */
    static final float TOUCH_LENS = 0.10f;

    // Living glass ({@link GlassMotionLight}); each is the program's constant of the matching
    // name, written from these. It deforms the bend the glass already has, so it reads as glass.

    /**
     * How much thicker the bend is on the edge a whole lag faces, as a share of its strength:
     * twice it at a whole lean; the edge behind it thins to flat. {@code kLagBend}.
     */
    static final float LAG_BEND = 1.0f;
    /** How much deeper the band reaches on that edge, and shallower behind it. {@code kLagBand}. */
    static final float LAG_BAND = 0.8f;
    /**
     * How many times its share of {@link GlassMotionLight#LAG_MAX_DP} a lag leans the bend: the
     * whole lean at a quarter of the clamp, so an ordinary slide shows. {@code kLagLean}.
     */
    static final float LAG_LEAN_GAIN = 4f;
    /**
     * The least colour split a live bend takes, as a share of how much further it bends than at
     * rest: the Edge slider's own share where that is more. {@code kLiveDisp}.
     */
    static final float LIVE_DISPERSION = 0.15f;

    /**
     * How far toward the clearer frame the rim's picture goes at a whole lean of liveness
     * ({@link #liveness}), from the look's own clarity: all the way ({@code uLiveClarity} when a
     * clearer frame is bound). A bend seen through frost is a blur moving over a blur. Through
     * the clearer frame ({@link #CLARITY_RADIUS_DP}) it has detail to move: research
     * recommendation 2 asks the bend's change to pass the blur of the frame it samples (Levi &
     * Klein 1990, spatial thresholds about σ above the eye's own blur), and the lag's or tilt's
     * lean moves a Clear rim's picture by about 5 dp at the press rig's 1.1 degrees and by its
     * whole bend at a whole lean, against the clearer frame's 2 dp. A look with no clarity
     * clears its rim only while it moves; the face never does.
     */
    static final float LIVE_CLARITY = 1f;
    /**
     * How much further in the clear part of the band reaches at a whole lean of liveness, as a
     * share of how far it reaches at rest ({@code kLiveReach}): half again, so the outer third of
     * the band, where the bend lives (Haze's profile puts a third of it a quarter of the way
     * in), is wholly clear, and the band's inner part keeps the rest look's frost. Never the face:
     * the share is held at the band.
     */
    static final float LIVE_CLARITY_REACH = 0.5f;

    /**
     * The program's {@code liveK}: how live the slab is, 0..1, the most of a whole lean its lag
     * ({@link #lagLean}'s gain over the lag's length) or its tilt ({@link #TILT_LEAN_GAIN} over
     * the tilt's sine) asks. It is pose, not time: it falls back with the springs as they settle
     * and is 0 at rest. A press counts only by the tilt its rig gives the pane; there is no dent.
     */
    static float liveness(float lagXPx, float lagYPx, float tiltX, float tiltY, float density) {
        float lag = LAG_LEAN_GAIN * (float) Math.hypot(lagXPx, lagYPx)
            / (GlassMotionLight.LAG_MAX_DP * density);
        float tilt = TILT_LEAN_GAIN * (float) Math.hypot(tiltX, tiltY);
        return Math.max(0f, Math.min(1f, Math.max(lag, tilt)));
    }

    /**
     * The program's {@code glintW}: how much of the live glint (the narrow lobe, its counter-lobe
     * and the darker edge, {@link Look#LIVE_KEY_EXPONENT}, {@link Look#LIVE_EDGE_SHADE}) the
     * gathered light takes for a slab {@code liveK} live ({@link #liveness}): {@code liveK} eased
     * by a smoothstep. The glint is a sign of motion, not of glass at rest: at rest it read as a
     * bright smear in every surface's top-left corner (the user, 2026-10-20), so a still slab
     * takes the rest look exactly. It rides the same pose the live rim does, so the glint and the
     * clearer rim arrive and leave together (Kim et al. 2011: a highlight out of step with its
     * shape costs gloss), and it is pose, never time: the lag and the tilt, each 0 exactly at rest
     * ({@link GlassMotionLight}'s rest snap, {@link #TILT_REST_DEG}). The ease makes those snaps
     * invisible: the last dp or so of lag (a fortieth of a lean) and the last twentieth of a degree
     * of tilt (a hundredth of one) step the weight by under a two-hundredth where a straight line
     * would step it by the lean itself, and the glint fades out as the springs settle instead of
     * leaving on a slope. Its scale is the lean's: about 0.13 at the press rig's 1.1 degrees, 0.7
     * at 3, whole from about 5 (a held border, a wall page's plank) and at a quarter of the lag's
     * clamp (a flick).
     */
    static float glintWeight(float liveK) {
        return smoothstep(0f, 1f, liveK);
    }

    /**
     * The program's {@code clarityK}: how much of the clearer picture a pixel at {@code t} across
     * the band (0 at the rim, 1 at its inner edge and on the face) shows, for the look's
     * {@code clarity} ({@code uClarity}), how far a live rim may clear ({@code uLiveClarity}, 0
     * with no clearer frame of its own) and how live the slab is ({@link #liveness}). At liveness
     * 0 it is the resting term; on the face it is 0 always.
     */
    static float liveClarityK(float t, float clarity, float liveClarity, float liveK) {
        float x = 1f - Math.max(0f, Math.min(1f, t));
        if (x <= 0f) return 0f;
        if (liveK > 0f && liveClarity > 0f) {
            float xl = Math.min(x * (1f + LIVE_CLARITY_REACH * liveK), 1f);
            float c = clarity + (1f - clarity) * liveClarity * liveK;
            return xl * xl * (3f - 2f * xl) * c;
        }
        return clarity > 0f ? x * x * (3f - 2f * x) * clarity : 0f;
    }

    /**
     * The program's {@code lean}: how much of a whole lag an edge with outward normal
     * {@code (nx, ny)} takes for a lag of {@code (lagX, lagY)} px, -1 (behind) to 1 (facing it).
     */
    static float lagLean(float nx, float ny, float lagXPx, float lagYPx, float density) {
        float lean = LAG_LEAN_GAIN * (nx * lagXPx + ny * lagYPx) / (GlassMotionLight.LAG_MAX_DP * density);
        return Math.max(-1f, Math.min(1f, lean));
    }

    /**
     * {@link #pullPx} on an edge at {@code lean}: the strength thickened by {@link #LAG_BEND} of
     * itself and the band deepened by {@link #LAG_BAND} of itself per whole lean (thinned and
     * shallowed behind), still held at the half short side. At lean 0 it is {@link #pullPx}.
     */
    static float livePullPx(float insidePx, float bandPx, float strengthPx, float halfShortPx,
                            float rimWidthPx, float lean) {
        if (lean == 0f) return pullPx(insidePx, bandPx, strengthPx, halfShortPx, rimWidthPx);
        return pullPx(insidePx, bandPx * (1f + LAG_BAND * lean),
            strengthPx * (1f + LAG_BEND * lean), halfShortPx, rimWidthPx);
    }

    // The tilted slab. A pane that tips — the wall's plank under a dragging finger (up to
    // PlankTilt.MAX_TILT_DEG, 18), a held side border's press (PlankTilt.HOLD_TILT_DEG, 6), a
    // terminal pane's own press rig (about a degree) — is a plate of glass tipped under the eye.
    // Its sample is aimed past the whole transform, so without these the wallpaper in it looked
    // exactly as if it lay flat. Each is the program's constant of the matching name.

    /**
     * How far the face carries the picture toward the edge going away, in dp, at the asymptote
     * of {@link #tiltShare} ({@code kTiltShiftDp}). A slab of thickness {@code h} and index
     * {@code n} tipped by {@code θ} displaces what is behind it by about
     * {@code h sin θ (1 - 1/n)}: in proportion to the sine at a press's degree or two, giving way
     * as the tip deepens. Held here under {@code shift(s) = 9 s / (s + 0.10)} dp of sine
     * {@code s}: about 1.45 dp (4 px on pong) at the pane rig's 1.1 degrees, 3.1 at 3, 4.6 at the
     * held border's 6, and 6.8 at the plank's 18, never past 8.2 at any tilt. It was
     * {@code 14 s / (s + 0.12)}, 10.1 dp at 18. A whole face moving alike carries no
     * distortion (Fleming et al. 2011: the cue is the displacement's divergence), and a picture
     * moving further than the pane itself reads as the picture moving, a snapshot hovering
     * (Tamura & Nakauchi 2018). So the shift is kept, a picture moving against the pane is
     * glass's signature, but held at the outline's own motion under the tilt, about 7 dp for a
     * 150 dp half-height at 18 (research recommendation 3), and the gradient below carries the
     * rest. A straight line through the same 7 dp at 18 would leave 0.4 dp at the press rig, a
     * pixel, which nobody sees through a blurred wallpaper.
     */
    static final float TILT_SHIFT_DP = 9f;
    /** The sine at which the face shift is half its asymptote ({@code kTiltSoft}); see {@link #TILT_SHIFT_DP}. */
    static final float TILT_SOFT = 0.10f;
    /**
     * How much the face magnifies across itself per unit of {@link #tiltShare} ({@code kTiltMag}):
     * the picture's scale runs from {@code 1 - 2m} on the edge rising toward the viewer to
     * {@code 1 + 2m} on the edge going away, the perspective of a lens plate, with
     * {@code m = TILT_MAG * share}: ±2.1% at 1.1 degrees, ±4.4% at 3, ±6.5% at 6 and ±9.7% at 18,
     * until {@link #TILT_MAG_MAX_DP} holds it. Was 0.028 (±4% at 18): the gradient is the only
     * thing on the face with divergence, pooled over the whole face, so it is Fleming's cue
     * where the uniform shift is none, and magnification reads as curvature (Schlüter & Faul
     * 2019). At 0.064 a pane from about 250 dp across the tilt's half extent reaches the cap at
     * 18. The picture never folds while {@code m} stays under an eighth ({@link #tiltOffsetPx}),
     * and it peaks at {@code TILT_MAG / (1 + TILT_SOFT)}, 0.058.
     */
    static final float TILT_MAG = 0.064f;
    /**
     * The most the magnification moves the picture across the face, in dp
     * ({@code kTiltMagMaxDp}): {@code m} is held under this over the half extent along the tilt,
     * so a whole-screen pane, whose ends are far from its middle, tips no further than a mid-sized
     * one. Two thirds of it shows at the ends against the face's mean, the quadratic averaging to
     * nothing: 8 dp at the plank's 18, the research's starting size (about 0.24 degrees at 30 cm,
     * the scale of Kawabe et al. 2015's deformations; recommendation 3). Was 4.
     */
    static final float TILT_MAG_MAX_DP = 12f;
    /**
     * How many times the tilt's sine along an edge's normal leans that edge's bend
     * ({@code kTiltLean}), on the same lean the lag drives ({@link #LAG_BEND}, {@link #LAG_BAND}):
     * a whole lean at about 5 degrees. 0.23 at the pane rig's 1.1 degrees, so the edge the finger
     * is not on visibly gathers a quarter more bend; 0.63 at 3; whole at the held border's 6 and
     * the plank's 18. Summed with the lag's lean and held at a whole one, so a slab that slides
     * and tips at once still never bends more than a whole lean.
     */
    static final float TILT_LEAN_GAIN = 12f;
    /**
     * How much more of the gathered light an edge at a whole tilt lean catches
     * ({@code kTiltLight}): 1.4 times it on the edge rising toward the viewer, 0.6 times on the
     * edge going away. Not light added: the light the outline already gathers, shared between
     * the edges by which way the plate faces, and held under the headroom as ever.
     */
    static final float TILT_LIGHT = 0.4f;
    /**
     * A tilt under this, in degrees, is flat ({@link #tiltVector}): a press rig's spring settles
     * toward 0 without ever landing on it, and well under a tenth of a degree shifts the face by
     * a tenth of a dp, so the slab is called flat there and draws the resting look exactly.
     */
    static final float TILT_REST_DEG = 0.05f;

    /**
     * {@code uTilt} for a slab whose transforms on the way up add to {@code rotationXDeg} and
     * {@code rotationYDeg}, as {@code View.setRotationX}/{@code setRotationY} take them, into
     * {@code out}: the sines, as a vector in the slab's own px axes (y down) pointing at the edge
     * going away from the viewer. A positive rotationY takes the right edge away (as
     * {@code PlankTilt} writes it), a positive rotationX the top edge (as the press rig's
     * {@code -(ny - 0.5)} leans the pressed bottom away). Exactly {@code (0, 0)} under
     * {@link #TILT_REST_DEG}, or for a non-finite angle.
     */
    public static void tiltVector(float rotationXDeg, float rotationYDeg, @NonNull float[] out) {
        out[0] = 0f;
        out[1] = 0f;
        if (!Float.isFinite(rotationXDeg) || !Float.isFinite(rotationYDeg)) return;
        float x = (float) Math.sin(Math.toRadians(rotationYDeg));
        float y = (float) -Math.sin(Math.toRadians(rotationXDeg));
        if (Math.hypot(x, y) < Math.sin(Math.toRadians(TILT_REST_DEG))) return;
        out[0] = x;
        out[1] = y;
    }

    /** How much of its asymptote a tilt of sine {@code s} carries the face: {@code s / (s + TILT_SOFT)}. */
    static float tiltShare(float sine) {
        float s = Math.abs(sine);
        return s / (s + TILT_SOFT);
    }

    /** How far the face carries the picture at a tilt of sine {@code s}, px, before its ease and magnification. */
    static float tiltShiftPx(float sine, float density) {
        return TILT_SHIFT_DP * density * tiltShare(sine);
    }

    /**
     * The program's {@code tiltOffset}: how far the sample of a pixel at {@code (px, py)} from the
     * centre of a surface of half size {@code (bx, by)}, {@code insidePx} in from its outline,
     * moves for a tilt {@code (tiltX, tiltY)} ({@link #tiltVector}), into {@code out}. Toward the
     * edge rising toward the viewer, so the picture shows carried toward the edge going away.
     * Nothing flat.
     *
     * <p>It never folds the picture (Schlüter & Faul 2019: once rays cross, the distortion stops
     * reading as shape). Along the tilt the offset is {@code D(u) e}, {@code D} the quadratic less
     * the shift and {@code e} the ease, a smoothstep over {@code L = 2 (shift + m h)}. Walking in
     * by one px moves the sample by at least {@code 1 - 2m - |D| e'}: {@code |D|} is at most
     * {@code shift + 2mh/3 < L/2} and {@code e'} at most {@code 1.5 / L}, so the step is over
     * {@code 1/4 - 2m}, positive while {@code m} stays under an eighth. {@link #TILT_MAG} peaks
     * at 0.058.</p>
     */
    static void tiltOffsetPx(float px, float py, float bx, float by, float insidePx,
                             float rimWidthPx, float tiltX, float tiltY, float density,
                             @NonNull float[] out) {
        out[0] = 0f;
        out[1] = 0f;
        float s = (float) Math.hypot(tiltX, tiltY);
        if (s == 0f) return;
        float dx = tiltX / s, dy = tiltY / s;
        float share = tiltShare(s);
        float shift = TILT_SHIFT_DP * density * share;
        float h = Math.max(Math.abs(dx) * bx + Math.abs(dy) * by, 1f);
        float m = Math.min(TILT_MAG * share, TILT_MAG_MAX_DP * density / h);
        float u = px * dx + py * dy;
        float ease = smoothstep(0f, Math.max(rimWidthPx, 2f * (shift + m * h)), insidePx);
        float along = (m * (u * u / h - h / 3f) - shift) * ease;
        out[0] = dx * along;
        out[1] = dy * along;
    }

    /**
     * The program's {@code tiltLean}: how much of a whole lean an edge with outward normal
     * {@code (nx, ny)} takes for a tilt {@code (tiltX, tiltY)}, 1 for the edge rising toward the
     * viewer, -1 for the edge going away.
     */
    static float tiltLean(float nx, float ny, float tiltX, float tiltY) {
        float lean = -TILT_LEAN_GAIN * (nx * tiltX + ny * tiltY);
        return Math.max(-1f, Math.min(1f, lean));
    }

    /**
     * The program's {@code lean} once living: the lag's ({@link #lagLean} before its hold) and
     * the tilt's ({@link #tiltLean}) summed, held to a whole lean. With no tilt it is
     * {@link #lagLean} exactly.
     */
    static float liveLean(float nx, float ny, float lagXPx, float lagYPx, float tiltX, float tiltY,
                          float density) {
        float lean = LAG_LEAN_GAIN * (nx * lagXPx + ny * lagYPx) / (GlassMotionLight.LAG_MAX_DP * density);
        if (tiltX != 0f || tiltY != 0f) lean += tiltLean(nx, ny, tiltX, tiltY);
        return Math.max(-1f, Math.min(1f, lean));
    }

    /** The program's gathered light's strength on an edge at tilt lean {@code tiltLean}, as a factor; 1 flat. */
    static float tiltLight(float tiltLean) {
        return 1f + TILT_LIGHT * tiltLean;
    }

    // The dock surface's glass (com.termux.app.dock.DockSurfaceSpec): what a Home dock style turns
    // on through {@link Program#setDockSurface}. Every other
    // surface leaves them off, and the program then draws exactly what it drew before. Each is
    // the program's constant of the matching name. The numbers are the Home dock styles spec's
    // shared rules and the research's R10 and R11 (home-dock-ux-research-2026-10-20).

    /**
     * The soft rim band's width, dp ({@code uSoftRim} once converted): "about 24 dp", the low end
     * of the research's 24 to 28 dp budget for a monotone bend (R11). A look whose own band is
     * wider keeps its own; the Edge width knob still reaches past this.
     */
    public static final float SOFT_RIM_DP = 24f;
    /**
     * The most the soft band's bend pulls the picture, as a share of the band
     * ({@code kSoftPull}). The soft profile's steepest slope is 15/8 of the band, so at a half the
     * picture moves at most 15/16 of a px per px walked in and never folds back on itself (R11:
     * monotone, no fold). The Bend knob still sets the pull under this.
     */
    static final float SOFT_RIM_MAX_PULL_SHARE = 0.5f;
    /**
     * How much thicker the slab's lower edge is at a whole shelf ({@code kShelfThick}): its band
     * and its bend grow by this share on the edge facing straight down and by less round the
     * lower corners, so the slab reads as thick glass seen a little from above.
     */
    static final float SHELF_THICKEN = 0.35f;
    /**
     * The lower lip's extra light at a whole shelf ({@code kShelfLip}), as a share of the
     * gathered light, on an edge facing straight down: the light that came through the slab
     * leaving it at the lower edge. The bottom edge at rest gathers only the ambient quarter; the
     * lip lifts it to about the top edge's at the outline.
     */
    static final float SHELF_LIP = 0.55f;
    /** How fast the lip fades inward, dp ({@code kShelfLipDp}): a little wider than the outline's 1.4. */
    static final float SHELF_LIP_DP = 2.4f;

    /**
     * A Lens bead's own soft rim band, dp ({@code uSoftRim} for a bead): tight, a little under a
     * third of a 70 dp bead's radius, so the bead reads as a small lens with a stronger pull than
     * the tray's 24 dp band. Half the look's Edge width counts when it is wider, so the knob still
     * reaches the beads.
     */
    public static final float BEAD_SOFT_RIM_DP = 10f;
    /** The most of a bead's radius its rim band reaches ({@code kBeadBandShare}). */
    static final float BEAD_BAND_SHARE = 0.4f;
    /** Where {@link Program#setBeads} parks a bead slot it does not use: never the nearest. */
    static final float BEAD_UNUSED_X = -1.0e6f;

    /**
     * The program's soft band for a bead, px, before the shelf thickens it: the bead's own band
     * or half the look's, whichever is wider, held under {@link #BEAD_BAND_SHARE} of its radius.
     */
    static float beadSoftBandPx(float softRimPx, float lookBandPx, float beadRadiusPx) {
        return Math.min(Math.max(softRimPx, 0.5f * lookBandPx), BEAD_BAND_SHARE * beadRadiusPx);
    }

    /** The program's {@code nearestBead}: the centre in {@code centers} nearest {@code x}, the first on a tie. */
    static float nearestBeadX(float x, @NonNull float[] centers) {
        float bx = centers[0];
        float bd = Math.abs(x - centers[0]);
        for (int i = 1; i < centers.length; i++) {
            float d = Math.abs(x - centers[i]);
            if (d < bd) {
                bd = d;
                bx = centers[i];
            }
        }
        return bx;
    }

    /** How many bead centres the program reads ({@code uBeadXA}, {@code uBeadXB}, {@code uBeadXC}). */
    public static final int BEAD_SLOTS = 12;

    /**
     * The twelve bead slots the program reads ({@code uBeadXA}, {@code uBeadXB}, then
     * {@code uBeadXC}) for {@code count} centres: each centre in order, the rest parked at
     * {@link #BEAD_UNUSED_X}.
     */
    @NonNull
    static float[] beadSlots(@NonNull float[] centers, int count) {
        float[] slots = new float[BEAD_SLOTS];
        Arrays.fill(slots, BEAD_UNUSED_X);
        for (int i = 0; i < Math.min(BEAD_SLOTS, Math.min(count, centers.length)); i++)
            slots[i] = centers[i];
        return slots;
    }

    /** The program's {@code softProfile}: one less smootherstep, 1 at the rim, 0 at the band's inner edge. */
    static float softProfile(float t) {
        float c = Math.max(0f, Math.min(1f, t));
        return 1f - c * c * c * (c * (c * 6f - 15f) + 10f);
    }

    /**
     * The program's soft pull, in px, at rest: a pixel {@code insidePx} in from the rim of a
     * surface whose half short side is {@code halfShortPx}, for the look's band and bend, the
     * soft band {@code softRimPx} and {@code lower} of the shelf's thickening (the shelf times
     * how far the edge faces down, 0..1).
     */
    static float softPullPx(float insidePx, float bandPx, float softRimPx, float strengthPx,
                            float halfShortPx, float rimWidthPx, float lower) {
        float band = heldBandPx(Math.max(bandPx, softRimPx) * (1f + SHELF_THICKEN * lower),
            halfShortPx);
        float strength = Math.min(strengthPx * (1f + SHELF_THICKEN * lower),
            SOFT_RIM_MAX_PULL_SHARE * band);
        float t = Math.max(0f, Math.min(1f, insidePx / band));
        return softProfile(t) * Math.min(strength, halfShortPx) * smoothstep(0f, rimWidthPx, insidePx);
    }

    /**
     * The program's lip, the extra gathered light's share before the gain and the headroom hold,
     * for an outline whose normal faces down by {@code ny}, {@code insidePx} in, over a sample of
     * luma {@code luma}, at {@code shelf} (0..1).
     */
    static float shelfLipK(float ny, float insidePx, float density, float luma, float shelf) {
        if (!(shelf > 0f) || !(ny > 0f)) return 0f;
        return (float) Math.exp(-Math.max(insidePx, 0f) / (SHELF_LIP_DP * density)) * SHELF_LIP
            * shelf * smoothstep(0.2f, 1f, ny) * (1f - Look.PALE_CUT * luma);
    }


    /**
     * One compiled program and the uniforms it was last given. Every setter compares before it
     * writes, so a draw that re-states an unmoved surface pushes nothing to the GPU. Held only on
     * API 33+; the outer class keeps no field of this type, so a phone below that never loads it.
     */
    @RequiresApi(Build.VERSION_CODES.TIRAMISU)
    public static final class Program {

        @NonNull private final RuntimeShader mShader;
        private final float mDensity;
        private float mScaleX = Float.NaN, mScaleY, mOffsetX, mOffsetY;
        /** The local matrix last written, and scratch to read the next one into. */
        private final float[] mLocal = new float[9];
        private final float[] mLocalNext = new float[9];
        private boolean mLocalWritten;
        private float mLeft = Float.NaN, mTop, mRight, mBottom, mRadius;
        @Nullable private Look mLook;
        private boolean mLensOn;
        private float mLensCx, mLensCy, mLensHx, mLensHy, mLensRadius, mLensIntensity;
        /** Whether {@code sharp} has a shader bound: only then may the program read it. */
        private boolean mSharpBound;
        private float mClarityWritten = Float.NaN;
        private float mFaceClarityWritten = Float.NaN;
        private float mDimWritten = Float.NaN;
        /**
         * Whether {@link #setInput} bound a wallpaper frame as the content: false under a
         * {@code RenderEffect}, where the content is the view's own pixels (icons, text) and the
         * face tone must not touch them.
         */
        private boolean mInputBound;
        private boolean mTouchOn;
        private float mTouchX, mTouchY, mTouchRadius, mTouchIntensity;
        private float mLagX = Float.NaN, mLagY;
        private float mTiltX = Float.NaN, mTiltY;
        /** {@code uKeyLight} as last written, and scratch for the next. */
        private float mKeyX = Float.NaN, mKeyY;
        /** {@code uRoomKey} as last written; (0, 0) is the light fixed to the slab. */
        private float mRoomX, mRoomY;
        /** {@code uThinEdge} as last written ({@link GlassEdgeModel}); 0 is today's rim. */
        private float mThinEdge;
        /** Whether the edge switch asks for the real slab ({@link GlassRealOptics}), its scale, and {@code uReal}/{@code uGlint} as written and next. */
        private boolean mRealMode;
        private float mRealScale = 1f;
        private final float[] mReal = new float[4];
        private final float[] mRealNext = new float[4];
        private final float[] mGlint = new float[4];
        private final float[] mGlintNext = new float[4];
        private final float[] mKeyNext = new float[2];
        /** Whether {@code sharp} is a clearer frame of its own, not the frost bound in its place. */
        private boolean mSharpDistinct;
        private float mLiveClarityWritten = Float.NaN;
        /** The dock surface's glass as last written: {@code uSoftRim} in px and {@code uShelf}. */
        private float mSoftRimWritten = Float.NaN, mShelfWritten = Float.NaN;
        /**
         * The beads as last written: {@code uBead}, the twelve slots and {@code uBeadCap};
         * radius 0 is none.
         */
        private final float[] mBeadWritten = new float[3 + BEAD_SLOTS + 4];
        private boolean mBeadWrittenValid;
        private final float[] mBeadNext = new float[3 + BEAD_SLOTS + 4];
        /** The letter beads as last written ({@code uAzBead}, then {@code uAzLift}), and next. */
        private final float[] mAzWritten = new float[7];
        private final float[] mAzNext = new float[7];
        private boolean mAzWrittenValid;

        private Program(float density) {
            mShader = new RuntimeShader(AGSL);
            mDensity = density;
            mShader.setFloatUniform("uDensity", density);
            mShader.setFloatUniform("uLensStrength", LENS_STRENGTH);
            mShader.setFloatUniform("uLensFeather", density * LENS_FEATHER_DP);
            mShader.setFloatUniform("uTouchLens", TOUCH_LENS);
            setAim(1f, 1f, 0f, 0f);
            setLocal(null);
            setLook(Look.DEFAULT);
            mLensOn = true; // so the clear below is a write, not a skip
            clearLens();
            mTouchOn = true;
            clearTouch();
            clearMotion();
            setDockSurface(0f, 0f);
            clearBeads();
        }

        /**
         * Lens beads: no slab, one round bead under each icon. {@code centersX} holds
         * {@code count} bead centres ({@link #BEAD_SLOTS} at most; more is not drawn as beads by
         * the caller),
         * all on the line {@code centerY}, each of {@code radiusPx}, around icons
         * {@code 2 * iconHalfPx} tall, in the surface's own coordinates. The rect set by
         * {@link #setRect} is then not read. Written only on a change.
         */
        public void setBeads(@NonNull float[] centersX, int count, float centerY, float radiusPx,
                             float iconHalfPx) {
            if (count <= 0 || !(radiusPx > 0f)) {
                clearBeads();
                return;
            }
            float[] slots = beadSlots(centersX, count);
            mBeadNext[0] = centerY;
            mBeadNext[1] = radiusPx;
            mBeadNext[2] = Math.max(0f, iconHalfPx);
            System.arraycopy(slots, 0, mBeadNext, 3, BEAD_SLOTS);
            writeBeads();
        }

        /**
         * The Search field's glass capsule under the beads (#84): a stadium at {@code left..right}
         * by {@code top..bottom} in the surface's own coordinates, drawn as one more of the
         * beads' shapes, with their rim, shelf and light.
         * Read only while beads are on; {@link #clearBeads} and {@link #clearBeadCapsule} take it
         * off. Written only on a change.
         */
        public void setBeadCapsule(float left, float top, float right, float bottom) {
            if (!(right > left) || !(bottom > top)) {
                clearBeadCapsule();
                return;
            }
            int at = 3 + BEAD_SLOTS;
            mBeadNext[at] = left;
            mBeadNext[at + 1] = top;
            mBeadNext[at + 2] = right;
            mBeadNext[at + 3] = bottom;
            writeBeads();
        }

        /** No capsule under the beads. */
        public void clearBeadCapsule() {
            Arrays.fill(mBeadNext, 3 + BEAD_SLOTS, mBeadNext.length, 0f);
            writeBeads();
        }

        /** No beads: the slab, as every surface always drew. */
        public void clearBeads() {
            Arrays.fill(mBeadNext, 0f);
            System.arraycopy(beadSlots(new float[0], 0), 0, mBeadNext, 3, BEAD_SLOTS);
            writeBeads();
            clearAzBeads();
        }

        /**
         * The A–Z row's letter beads under the icons' ({@code com.termux.app.dock.AzBeadRow}):
         * {@code count} beads of {@code radiusPx}, the first centred at {@code firstCenterX},
         * {@code pitchPx} apart, on the line {@code centerY}, each risen by the lift about
         * {@code fingerX} (far off every bead for none) at {@code peakPx}. Read only while beads
         * are on. Written only on a change; a lift's frame writes one uniform.
         */
        public void setAzBeads(float firstCenterX, float pitchPx, int count, float centerY,
                               float radiusPx, float fingerX, float peakPx) {
            if (count <= 0 || !(radiusPx > 0f) || !(pitchPx > 0f)) {
                clearAzBeads();
                return;
            }
            float finger = Float.isNaN(fingerX) ? BEAD_UNUSED_X : fingerX;
            float peak = Float.isNaN(peakPx) ? 0f : peakPx;
            mAzNext[0] = firstCenterX;
            mAzNext[1] = pitchPx;
            mAzNext[2] = count;
            mAzNext[3] = centerY;
            mAzNext[4] = radiusPx;
            mAzNext[5] = finger;
            mAzNext[6] = peak;
            writeAzBeads();
        }

        /** No letter beads. */
        public void clearAzBeads() {
            Arrays.fill(mAzNext, 0f);
            writeAzBeads();
        }

        private void writeAzBeads() {
            float[] n = mAzNext;
            float[] w = mAzWritten;
            boolean row = !mAzWrittenValid || n[0] != w[0] || n[1] != w[1] || n[2] != w[2]
                || n[3] != w[3];
            boolean lift = !mAzWrittenValid || n[4] != w[4] || n[5] != w[5] || n[6] != w[6];
            mAzWrittenValid = true;
            if (row) mShader.setFloatUniform("uAzBead", n[0], n[1], n[2], n[3]);
            if (lift) mShader.setFloatUniform("uAzLift", n[4], n[5], n[6], 0f);
            System.arraycopy(n, 0, w, 0, n.length);
        }

        /** Whether beads are on: the dock draws one lens per icon rather than its slab. */
        public boolean hasBeads() {
            return mBeadWrittenValid && mBeadWritten[1] > 0f;
        }

        private void writeBeads() {
            if (mBeadWrittenValid && Arrays.equals(mBeadNext, mBeadWritten)) return;
            mBeadWrittenValid = true;
            System.arraycopy(mBeadNext, 0, mBeadWritten, 0, mBeadNext.length);
            float[] n = mBeadNext;
            mShader.setFloatUniform("uBead", n[0], n[1], n[2], 0f);
            mShader.setFloatUniform("uBeadXA", n[3], n[4], n[5], n[6]);
            mShader.setFloatUniform("uBeadXB", n[7], n[8], n[9], n[10]);
            mShader.setFloatUniform("uBeadXC", n[11], n[12], n[13], n[14]);
            mShader.setFloatUniform("uBeadCap", n[15], n[16], n[17], n[18]);
        }

        /**
         * The dock surface's own glass ({@code com.termux.app.dock.DockSurfaceSpec}): a soft rim
         * band at least {@code softRimDp} wide (0 keeps the narrow ring every other surface
         * wears) and {@code shelf} of the lower shelf, 0..1: the thicker lower edge and the
         * brighter lip along it. 0, 0 is the program as it always was. Written only on a change.
         */
        public void setDockSurface(float softRimDp, float shelf) {
            float soft = softRimDp > 0f ? softRimDp * mDensity : 0f;
            float lower = Math.max(0f, Math.min(1f, Float.isNaN(shelf) ? 0f : shelf));
            if (soft != mSoftRimWritten) {
                mSoftRimWritten = soft;
                mShader.setFloatUniform("uSoftRim", soft);
            }
            if (lower != mShelfWritten) {
                mShelfWritten = lower;
                mShader.setFloatUniform("uShelf", lower);
            }
        }

        /**
         * Compiles the program, or answers null when this phone's driver refuses it — every
         * caller then draws the frame plain, which is the default look.
         */
        @Nullable
        public static Program create(float density) {
            try {
                return new Program(density);
            } catch (Throwable t) {
                Logger.logStackTraceWithMessage("GlassRefraction", "Glass refraction shader failed; drawing plain", t);
                return null;
            }
        }

        /** The shader, for {@code RenderEffect.createRuntimeShaderEffect(shader, "content")}. */
        @NonNull
        public RuntimeShader shader() {
            return mShader;
        }

        /**
         * Makes {@code paint} draw through this program. Here rather than at the caller so that a
         * drawable that runs from API 26 never names {@code RuntimeShader} in its own code.
         */
        public void applyTo(@NonNull Paint paint) {
            paint.setShader(mShader);
        }

        public float density() {
            return mDensity;
        }

        /**
         * The frame this program samples, drawn as a paint shader. The child is sampled by its own
         * pixels — the aim is a uniform, see {@link #setAim} — so its local matrix is cleared, and
         * it is filtered, since the frame is held at blur resolution and scaled up here. Always
         * written: the program captures the child as it is now, and a matrix the plain path set
         * since would otherwise be baked in.
         */
        public void setInput(@NonNull Shader content) {
            content.setLocalMatrix(null);
            if (content instanceof BitmapShader) {
                ((BitmapShader) content).setFilterMode(BitmapShader.FILTER_MODE_LINEAR);
            }
            mShader.setInputShader("content", content);
            mInputBound = true;
            // The clearer picture is the frost itself until a caller hands one in, so the mix
            // reads back what it was given; the clarity term is then free to be written.
            mShader.setInputShader("sharp", content);
            mSharpBound = true;
            mSharpDistinct = false;
            syncClarity();
        }

        /**
         * A clearer picture of the same wallpaper, captured for the same frame rect as the
         * content but held at its own resolution: {@code pxScaleX}/{@code pxScaleY} are its
         * pixels per content pixel (its width over the content's), so the program, which reads
         * everything in content pixels, lands on the same spot in it. Null hands the content back
         * as its own clear picture, which is no clarity at all. Under a {@code RenderEffect},
         * where the content is the view and nothing can be bound here, the clarity term stays at
         * zero, so the program never reads an unbound shader.
         */
        public void setClarityInput(@Nullable Shader sharp, float pxScaleX, float pxScaleY) {
            if (sharp == null) {
                mSharpBound = false;
                mSharpDistinct = false;
                syncClarity();
                return;
            }
            Matrix toSharp = new Matrix();
            toSharp.setScale(1f / Math.max(1e-4f, pxScaleX), 1f / Math.max(1e-4f, pxScaleY));
            sharp.setLocalMatrix(toSharp);
            if (sharp instanceof BitmapShader) {
                ((BitmapShader) sharp).setFilterMode(BitmapShader.FILTER_MODE_LINEAR);
            }
            mShader.setInputShader("sharp", sharp);
            mSharpBound = true;
            mSharpDistinct = true;
            syncClarity();
        }

        /** True once a shader is bound as the clearer picture, by {@link #setInput} or {@link #setClarityInput}. */
        public boolean hasClarityInput() {
            return mSharpBound;
        }

        /**
         * {@code uClarity}: the look's clarity while a sharp shader is bound, zero otherwise; and
         * {@code uLiveClarity}: {@link #LIVE_CLARITY} while that shader is a clearer frame of its
         * own, zero while it is the frost bound in its place, where clearing toward it would read
         * a second sample of the same picture.
         */
        private void syncClarity() {
            syncThinEdge();
            Look look = mLook;
            float clarity = look != null && mSharpBound ? look.clarity() : 0f;
            if (clarity != mClarityWritten) {
                mClarityWritten = clarity;
                mShader.setFloatUniform("uClarity", clarity);
            }
            // The face shows the clearer picture only where one is handed in, a distinct frame:
            // under a RenderEffect, or with the frost bound in its place, it stays 0.
            float face = look != null && mSharpBound && mSharpDistinct ? look.faceClarity() : 0f;
            if (face != mFaceClarityWritten) {
                mFaceClarityWritten = face;
                mShader.setFloatUniform("uFaceClarity", face);
            }
            // The face tone is a wallpaper's: only where a frame is the content, never under a
            // RenderEffect, whose content is the view's own icons and text.
            float dim = look != null && mInputBound ? look.dim() : 0f;
            if (dim != mDimWritten) {
                mDimWritten = dim;
                mShader.setFloatUniform("uDim", dim);
            }
            float live = mSharpBound && mSharpDistinct ? LIVE_CLARITY : 0f;
            if (live != mLiveClarityWritten) {
                mLiveClarityWritten = live;
                mShader.setFloatUniform("uLiveClarity", live);
            }
        }

        /**
         * Where the content's pixel {@code (0, 0)} lands and how big its pixels are, in the
         * coordinates the surface draws in: the {@link SharedFrameDrawable#aim} matrix as four
         * numbers. Identity under a {@code RenderEffect}, where the content is the view itself.
         */
        public void setAim(float scaleX, float scaleY, float offsetX, float offsetY) {
            syncThinEdge();
            if (mScaleX == scaleX && mScaleY == scaleY && mOffsetX == offsetX && mOffsetY == offsetY) return;
            mScaleX = scaleX;
            mScaleY = scaleY;
            mOffsetX = offsetX;
            mOffsetY = offsetY;
            mShader.setFloatUniform("uFrameScale", Math.max(1e-4f, scaleX), Math.max(1e-4f, scaleY));
            mShader.setFloatUniform("uFrameOffset", offsetX, offsetY);
        }

        /**
         * What the surface's transform does past {@link #setAim}, from its own px to px from its
         * origin on screen: {@link GlassAnchor.Aim#local}, a scale or a perspective on a wall page
         * that is sunk or tipped. Null, the default, is identity — every surface but the wall's,
         * and the wall's at rest, which then samples exactly as it did before there was one.
         */
        public void setLocal(@Nullable Matrix local) {
            float[] next = mLocalNext;
            if (local == null) System.arraycopy(IDENTITY, 0, next, 0, IDENTITY.length);
            else local.getValues(next);
            if (mLocalWritten && Arrays.equals(next, mLocal)) return;
            mLocalWritten = true;
            System.arraycopy(next, 0, mLocal, 0, next.length);
            mShader.setFloatUniform("uLocalX", next[0], next[1], next[2]);
            mShader.setFloatUniform("uLocalY", next[3], next[4], next[5]);
            mShader.setFloatUniform("uLocalW", next[6], next[7], next[8]);
        }

        /** The rounded rect the rim runs along, in the surface's own coordinates. */
        public void setRect(float left, float top, float right, float bottom, float cornerRadiusPx) {
            if (mLeft == left && mTop == top && mRight == right && mBottom == bottom && mRadius == cornerRadiusPx) return;
            mLeft = left;
            mTop = top;
            mRight = right;
            mBottom = bottom;
            mRadius = cornerRadiusPx;
            float drawnRight = Math.max(left + 1f, right);
            float drawnBottom = Math.max(top + 1f, bottom);
            mShader.setFloatUniform("uRectMin", left, top);
            mShader.setFloatUniform("uRectMax", drawnRight, drawnBottom);
            mShader.setFloatUniform("uRadius",
                rectRadiusPx(left, top, drawnRight, drawnBottom, cornerRadiusPx));
        }

        /** The knobs, converted at this program's density. The gathered light is fixed and takes none. */
        public void setLook(@NonNull Look look) {
            if (look.equals(mLook)) return;
            mLook = look;
            mShader.setFloatUniform("uBand", look.bandPx(mDensity));
            mShader.setFloatUniform("uStrength", look.strengthPx(mDensity));
            mShader.setFloatUniform("uDisp", look.dispersion());
            mShader.setFloatUniform("uEdgeGain", look.edgeGain());
            mShader.setFloatUniform("uSizeLens", look.sizeLens());
            mShader.setFloatUniform("uConcave", look.concave ? 1f : 0f,
                CONCAVE_BAND_DP * mDensity);
            syncClarity();
        }

        /**
         * A finger resting on the glass at {@code (x, y)} in the surface's own coordinates: its
         * light reaches {@code radiusPx}, at {@code intensity} (0..1, the press's fade). Written
         * on every move and every fade frame, so a caller animates it; the program itself never
         * does.
         */
        public void setTouch(float x, float y, float radiusPx, float intensity) {
            radiusPx = Math.max(1f, radiusPx);
            if (mTouchOn && mTouchX == x && mTouchY == y && mTouchRadius == radiusPx
                && mTouchIntensity == intensity) return;
            mTouchOn = true;
            mTouchX = x;
            mTouchY = y;
            mTouchRadius = radiusPx;
            mTouchIntensity = intensity;
            mShader.setFloatUniform("uTouchActive", intensity);
            mShader.setFloatUniform("uTouch", x, y);
            mShader.setFloatUniform("uTouchRadius", radiusPx);
        }

        /** No finger on the glass: the resting look, which is every surface nobody is touching. */
        public void clearTouch() {
            if (!mTouchOn) return;
            mTouchOn = false;
            mTouchIntensity = 0f;
            mShader.setFloatUniform("uTouchActive", 0f);
            mShader.setFloatUniform("uTouch", 0f, 0f);
            mShader.setFloatUniform("uTouchRadius", 1f);
        }

        /**
         * Living glass's lag ({@link GlassMotionLight#lagXPx}): how far the slab is ahead of its
         * bend, px. 0 is the resting look.
         */
        public void setLag(float xPx, float yPx) {
            if (Float.isNaN(xPx)) xPx = 0f;
            if (Float.isNaN(yPx)) yPx = 0f;
            if (mLagX == xPx && mLagY == yPx) return;
            mLagX = xPx;
            mLagY = yPx;
            mShader.setFloatUniform("uLag", xPx, yPx);
            syncKeyLight();
        }

        /** What {@code light} has now, or the resting look for none; nothing written when unchanged. */
        public void setMotionLight(@Nullable GlassMotionLight light) {
            if (light == null) {
                clearMotion();
                return;
            }
            setLag(light.lagXPx(), light.lagYPx());
        }

        /**
         * How far the slab is tipped ({@link GlassRefraction#tiltVector}): the sines of its tilt
         * about its own y and x axes, pointing at the edge going away. (0, 0) is flat, the resting
         * look; the caller hands it only while Living glass may move.
         */
        public void setTilt(float x, float y) {
            if (Float.isNaN(x)) x = 0f;
            if (Float.isNaN(y)) y = 0f;
            if (mTiltX == x && mTiltY == y) return;
            mTiltX = x;
            mTiltY = y;
            mShader.setFloatUniform("uTilt", x, y);
            syncKeyLight();
            syncReal();
        }

        /**
         * {@code uKeyLight} for the pose written so far ({@link GlassRefraction#keyLight}): the
         * resting light until a tilt or a lag turns it, and written only when it moved, so a
         * still slab and every surface that never moves pay nothing. The program reads it only
         * while the slab is live; at rest the light is the fixed {@code kKeyLight}.
         */
        private void syncKeyLight() {
            float tiltX = Float.isNaN(mTiltX) ? 0f : mTiltX;
            float tiltY = Float.isNaN(mTiltX) ? 0f : mTiltY;
            float lagX = Float.isNaN(mLagX) ? 0f : mLagX;
            float lagY = Float.isNaN(mLagX) ? 0f : mLagY;
            float[] key = mKeyNext;
            if (mRoomX == 0f && mRoomY == 0f) keyLight(tiltX, tiltY, lagX, lagY, mDensity, key);
            else keyLight(mRoomX, mRoomY, tiltX, tiltY, lagX, lagY, mDensity, key);
            if (mKeyX == key[0] && mKeyY == key[1]) return;
            mKeyX = key[0];
            mKeyY = key[1];
            mShader.setFloatUniform("uKeyLight", key[0], key[1]);
        }

        /** No lag and no tilt: the resting look, which is every surface at rest. */
        /**
         * Experiment ({@link GlassMotionModel}): the key light a light standing in the room casts
         * on this slab where it stands ({@link GlassMotionModel#roomKeyLight}), a unit vector;
         * (0, 0) is the shipped light fixed to the slab. Written only on a change.
         */
        public void setRoomKey(float x, float y) {
            if (Float.isNaN(x) || Float.isNaN(y)) {
                x = 0f;
                y = 0f;
            }
            if (mRoomX == x && mRoomY == y) return;
            mRoomX = x;
            mRoomY = y;
            mShader.setFloatUniform("uRoomKey", x, y);
            syncKeyLight();
        }

        /**
         * Experiment ({@link GlassEdgeModel}): {@code uThinEdge} from {@code debug.tl.glass_edge}
         * and whether a clearer frame of its own is bound; written only on a change. Asked on each
         * {@link #setAim} and each clarity change.
         */
        private void syncThinEdge() {
            float want = GlassEdgeModel.thinNow() ? (mSharpBound && mSharpDistinct ? 2f : 1f) : 0f;
            mRealMode = GlassEdgeModel.realNow();
            if (want != mThinEdge) {
                mThinEdge = want;
                mShader.setFloatUniform("uThinEdge", want);
            }
            syncReal();
        }

        /**
         * Experiment: the page's scale the slab stands at (1 unscaled), for the real slab's
         * magnification and lines ({@link GlassRealOptics}). Written only on a change.
         */
        public void setRealScale(float scale) {
            if (!(scale > 0f)) scale = 1f;
            if (scale == mRealScale) return;
            mRealScale = scale;
            syncReal();
        }

        /** {@code uReal} and {@code uGlint} for the pose so far; written only when they moved. */
        private void syncReal() {
            float[] r = mRealNext;
            float[] g = mGlintNext;
            if (mThinEdge > 0f && mRealMode) {
                float tiltX = Float.isNaN(mTiltX) ? 0f : mTiltX;
                float tiltY = Float.isNaN(mTiltX) ? 0f : mTiltY;
                r[0] = 1f;
                r[1] = GlassRealOptics.shiftPx((float) Math.hypot(tiltX, tiltY), mDensity);
                r[2] = GlassRealOptics.magnify(mRealScale);
                r[3] = GlassRealOptics.lineScale(mRealScale);
                GlassRealOptics.glint(tiltX, tiltY, mDensity, g);
            } else {
                r[0] = 0f;
                r[1] = 0f;
                r[2] = 0f;
                r[3] = 0f;
                g[0] = 0f;
                g[1] = 0f;
                g[2] = 0f;
                g[3] = 0f;
            }
            if (!java.util.Arrays.equals(r, mReal)) {
                System.arraycopy(r, 0, mReal, 0, 4);
                mShader.setFloatUniform("uReal", r[0], r[1], r[2], r[3]);
            }
            if (!java.util.Arrays.equals(g, mGlint)) {
                System.arraycopy(g, 0, mGlint, 0, 4);
                mShader.setFloatUniform("uGlint", g[0], g[1], g[2], g[3]);
            }
        }

        public void clearMotion() {
            setLag(0f, 0f);
            setTilt(0f, 0f);
            setRoomKey(0f, 0f);
        }

        /**
         * The pressed extra key's lens, in the surface's own coordinates: a stadium pill at
         * {@code (cx, cy)} with half extents {@code (hx, hy)}, held at {@code intensity} (0..1).
         */
        public void setLens(float cx, float cy, float hx, float hy, float cornerRadiusPx, float intensity) {
            hx = Math.max(1f, hx);
            hy = Math.max(1f, hy);
            if (mLensOn && mLensCx == cx && mLensCy == cy && mLensHx == hx && mLensHy == hy
                && mLensRadius == cornerRadiusPx && mLensIntensity == intensity) return;
            mLensOn = true;
            mLensCx = cx;
            mLensCy = cy;
            mLensHx = hx;
            mLensHy = hy;
            mLensRadius = cornerRadiusPx;
            mLensIntensity = intensity;
            mShader.setFloatUniform("uLensActive", intensity);
            mShader.setFloatUniform("uLensCenter", cx, cy);
            mShader.setFloatUniform("uLensHalf", hx, hy);
            mShader.setFloatUniform("uLensRadius", cornerRadiusPx);
        }

        /** No lens: the rim and the bend alone, which is every surface but a dock under a pressed key. */
        public void clearLens() {
            if (!mLensOn) return;
            mLensOn = false;
            mLensIntensity = 0f;
            mShader.setFloatUniform("uLensActive", 0f);
            mShader.setFloatUniform("uLensCenter", 0f, 0f);
            mShader.setFloatUniform("uLensHalf", 1f, 1f);
            mShader.setFloatUniform("uLensRadius", 0f);
        }
    }
}
