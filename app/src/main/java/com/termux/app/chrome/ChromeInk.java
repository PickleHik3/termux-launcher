package com.termux.app.chrome;

import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.Rect;
import android.view.View;

import androidx.annotation.ColorInt;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.VisibleForTesting;

import com.termux.R;
import com.termux.app.terminal.MaterialTerminalColorScheme;

import java.util.EnumMap;
import java.util.Map;

/**
 * The one way to ask what colour a piece of chrome should be drawn in.
 *
 * <p>{@link OnGlass} is the arithmetic and {@link GlassBackdropCache} is the memory; this is the
 * owner that holds both, feeds them the wallpaper and the launcher's own glass, and answers the
 * question every chrome view actually has: <em>given where I am on screen, what ink do I use and
 * what does the band under me have to become?</em> One instance, owned by {@link ChromeRenderer};
 * everything else calls {@link #onGlass}.</p>
 *
 * <h3>The coherence rule</h3>
 * <p>The arithmetic alone resolves every band independently, and on a wallpaper that happens to sit
 * near the crossover that produces opposite answers on adjacent chrome — a veiled status bar in
 * dark ink a few hundred pixels above a bare A&ndash;Z strip in pale ink. Nobody asked for that. So
 * the launcher's chrome shares <em>one ink polarity per mode</em>, decided here once from what the
 * bands are collectively drawn on, and each band then spends only as much veil as it needs to make
 * that one polarity read. Callers cannot opt out: {@link #onGlass} takes the two candidate inks and
 * picks between them itself, and never passes an alternate to {@link OnGlass#resolve}, so no band
 * can flip on its own.</p>
 *
 * <p>The polarity is deliberately not a per-band coin flip. It is decided from the mean of every
 * band's flat glass (wallpaper, the launcher's dim, the band's own base layer — no light model, so
 * the vote does not depend on which ink is asking), and it only changes when the losing ink beats
 * the winner by {@link #POLARITY_FLIP_MARGIN}. The A&ndash;Z strip on the reporting device resolves
 * within a hundredth of its 3.0 target, which is a coin flip between two samples of the same
 * wallpaper; the margin is roughly &plusmn;0.016 of absolute luminance around the crossover, far
 * more than a blurred wash moves between samples and far less than one wallpaper differs from
 * another. The decision also survives {@link #invalidate()}, so re-sampling the same wallpaper
 * cannot oscillate.</p>
 *
 * <h3>Where a veil is drawn</h3>
 * <p>A resolved veil is the band's own base colour at the smallest alpha that works, and it is
 * drawn by {@link GlassSurfaceFactory} as a pane <em>over</em> the light model — which is where
 * {@link OnGlass} measured it. Folding it into the base layer instead would have put it under the
 * model, so the black foot would land on top of the thing meant to guarantee the ratio, and it
 * would also have quietly overridden the user's own opacity slider. Drawn where it was measured,
 * the foot is inside the promise: {@link GlassLightModel#worstLightModelStop} finds the row of
 * the band where the model works hardest against the ink, and that row is what the veil search was
 * run against.</p>
 *
 * <h3>Panes, and bands that share one</h3>
 * <p>A band is a question; a pane is a sheet of glass. They are usually the same thing, and twice
 * in this app they are not: the status strip's content and the window chips both stand on
 * {@code terminal_window_bar_background}, at different targets and in different hues. One pane can
 * only wear one veil, so the pane wears the stronger of the two demands and both bands are then
 * toned against that — see {@link #resolveBand}. The strip of glass behind the system status bar is
 * the other half of the same fact: it continues the pane's material but carries no content, so it
 * is nobody's band and asks for no veil of its own.</p>
 *
 * <h3>Bands whose ink is not the chrome's</h3>
 * <p>Two bands stand outside the ink half of all this: the terminal pane
 * ({@link GlassBackdropCache.Band#TERMINAL_PANE}) and the in-app keyboard
 * ({@link GlassBackdropCache.Band#KEYBOARD}). The terminal's foreground belongs to its palette and a
 * key label to its keyboard theme, and neither is re-toned to suit a wallpaper, so these bands are
 * answered with a veil alone ({@link OnGlass#resolveFixedInk}), up to the opaque ground their ink
 * was authored for. They still vote: the polarity is decided from what <em>every</em> band stands
 * on, and a terminal filling most of the screen is most of what the chrome is seen against. They
 * never take the polarity back, because they have no ink to flip. A split window is several rects
 * of the one pane band, each memoised here on its own rect ({@link #terminalPane}); the band's vote
 * is the mean of its panes, so a split cannot outvote the rest of the chrome.</p>
 *
 * <h3>Home widgets</h3>
 * <p>Each Home widget is a rect of {@link GlassBackdropCache.Band#WIDGET}, memoised here like a
 * terminal pane ({@link #widget}). Its inks are its card's roles on the chrome's polarity, held by
 * a veil of the card's colour over its glass body; it takes the polarity and casts no vote, since
 * its card's light or dark follows the polarity it would vote on.</p>
 *
 * <h3>How hard, and where</h3>
 * <p>Every target a band asks at is scaled by the user's one legibility control,
 * {@link LegibilityLevel} (the "Terminal contrast" choice: body text at 3.0, 4.5 or 7.0), before
 * anything is resolved. Callers keep asking in {@link OnGlass}'s tiers; the level is applied here,
 * once, so no band can forget it.</p>
 *
 * <p>A band's rect is kept in the root container's own untransformed space, not on screen. The
 * editor shows the launcher scaled down inside a frame by scaling {@code terminal_root_container},
 * which carries the wallpaper backdrop with it, so a band drawn at three quarters size is still
 * over the wallpaper pixels it covers at full size. {@link #onGlass} and {@link #backdropUnder}
 * take the screen rects their callers have always passed and map them back through the root's
 * scale and translation ({@link #mapIntoRoot}); the new bands pass laid-out rects, which already
 * ignore every transform. Either way the memo is keyed on the root-space rect, so a scale animation
 * does not re-sample every frame.</p>
 *
 * <p>Main thread only, like the rest of the chrome renderer.</p>
 */
public final class ChromeInk {

    /**
     * Which of the two inks the launcher's chrome is using right now. Not a mode: the light theme
     * over a dark wallpaper is {@link #PALE_INK}, which is the whole point — the user keeps their
     * wallpaper instead of getting a light slab laid over it.
     */
    public enum Polarity {
        /** The on-light ink: the mode's dark role colour, for chrome standing on a light band. */
        DARK_INK,
        /** The on-dark ink: the mode's pale role colour, for chrome standing on a dark band. */
        PALE_INK,
    }

    /**
     * How much better the losing ink has to read before the whole chrome changes polarity.
     *
     * <p>1.15 puts the dead band at roughly 0.164&ndash;0.195 relative luminance around the
     * black/white crossover at 0.179. A blurred band re-sampled from the same wallpaper moves by a
     * unit or two of RGB, nowhere near that; two different wallpapers differ by far more.</p>
     */
    public static final double POLARITY_FLIP_MARGIN = 1.15d;

    /**
     * The standing question a band's content has asked: which two inks, at which target, and where
     * the band was when it asked. Kept so {@link #bandVeil} can answer the surface builder with the
     * same resolution {@link #onGlass} would return, in whichever order the two are called.
     */
    private static final class Contract {
        @NonNull final Rect rect = new Rect();
        int darkInk;
        int paleInk;
        double target;
        /** The veil the band last derived; only for noticing a change worth a repaint. */
        int veil = Color.TRANSPARENT;
        boolean seen;
        /**
         * True for a band whose ink is fixed ({@link #onFixedInk}): {@link #darkInk} is its ink,
         * {@link #secondInk} a second ink held to the same target, {@link #cap} what stands
         * between the veil and both.
         */
        boolean fixedInk;
        int secondInk;
        int cap = Color.TRANSPARENT;
        /** What {@link #secondInk} stands on; {@link #cap} again when both share one cap. */
        int secondCap = Color.TRANSPARENT;
        /**
         * A fixed-ink band whose content can draw either tone ({@link #onFixedInkEitherTone}):
         * {@link #darkInk} and {@link #secondInk} are the dark pair, {@link #paleInk} and
         * {@link #secondPaleInk} the pale one, and the tone is chosen on the bare face.
         */
        boolean eitherTone;
        int secondPaleInk;
        /** The tone last chosen ({@link #TONE_DARK}, {@link #TONE_PALE}), or 0 before any. */
        int tone;
        /** The last fixed-ink answer and every input it was searched from; null when stale. */
        @Nullable OnGlass.Resolution fixedAnswer;
        int fixedBackdrop;
        int fixedSecondBackdrop;
        int fixedVeilColor;
        int fixedCap;
        int fixedSecondCap;
        int fixedInkAsked;
        int fixedSecondInkAsked;
        double fixedTarget;
    }

    /** One terminal pane's standing answer, remembered for the pane that asked and the rect it asked at. */
    private static final class PaneAnswer {
        /** The root-space rect this answer was measured at. */
        @NonNull Rect rect = new Rect();
        /** Detached: kept for its return at the same rect, but not counted in the band. */
        boolean parked;
        int wallpaper;
        boolean sampled;
        int dim;
        int tint;
        int veilColor;
        int ink;
        int dimInk;
        double target;
        int flat;
        /** The plain mean flat glass, the polarity's input; {@link #flat} is the band's worst end when even-out is on. */
        int meanFlat;
        /** The pane's lightness statistics, read once per wallpaper, or null (none read, or switch off). */
        @Nullable GlassBackdropCache.Lightness lightness;
        /** The even-out matrix this pane is drawn with, or null for none; see {@link #evenOutMatrix}. */
        @Nullable android.graphics.ColorMatrix evenOut;
        /** The polarity and policy the matrix was built for. */
        @Nullable Polarity evenOutPolarity;
        @Nullable EvenOutPolicy evenOutPolicy;
        /**
         * Whether the even-out measured this pane (its lightness was read under a policy): only a
         * measured pane votes on the band's ink. An unread pane's zeros below mean nothing.
         */
        boolean measured;
        /** How far each ink's side misses on the ground it would draw; see {@link PaneSide}. */
        double shortPale;
        double shortDark;
        /** Each side's body-text ratio over its target on that ground; see {@link PaneSide}. */
        double marginPale;
        double marginDark;
        @NonNull OnGlass.Resolution resolution;

        PaneAnswer(@NonNull OnGlass.Resolution resolution) {
            this.resolution = resolution;
        }

        boolean matches(int dim, int tint, int veilColor, int ink, int dimInk, double target) {
            return this.dim == dim && this.tint == tint && this.veilColor == veilColor
                && this.ink == ink && this.dimInk == dimInk
                && Double.compare(this.target, target) == 0;
        }
    }

    /**
     * What the even-out stage needs from the terminal palette's side, handed in by whoever owns
     * the palette ({@link #setEvenOutPolicy}): the Contrast level, the ground limit for each ink
     * polarity (from the recipe palette, never the band-solved one, so the palette cannot feed
     * back into the band it is solved against), and the polarity the palette wears now, the
     * hysteresis input of the polarity choice.
     */
    public static final class EvenOutPolicy {
        @NonNull public final com.termux.shared.termux.settings.preferences.TerminalContrastLevel level;
        @NonNull public final EvenOut.Ceiling pale;
        @NonNull public final EvenOut.Ceiling dark;
        @NonNull public final Polarity current;
        /**
         * How much of the even-out is drawn, in whole percent: the terminal Opacity over its
         * default 34%, clamped to 0..100. Part of the stage's identity.
         */
        public final int strengthPercent;

        public EvenOutPolicy(
                @NonNull com.termux.shared.termux.settings.preferences.TerminalContrastLevel level,
                @NonNull EvenOut.Ceiling pale, @NonNull EvenOut.Ceiling dark,
                @NonNull Polarity current) {
            this(level, pale, dark, current, 100);
        }

        public EvenOutPolicy(
                @NonNull com.termux.shared.termux.settings.preferences.TerminalContrastLevel level,
                @NonNull EvenOut.Ceiling pale, @NonNull EvenOut.Ceiling dark,
                @NonNull Polarity current, int strengthPercent) {
            this.strengthPercent = Math.max(0, Math.min(100, strengthPercent));
            this.level = level;
            this.pale = pale;
            this.dark = dark;
            this.current = current;
        }

        boolean sameStage(@Nullable EvenOutPolicy other) {
            return other != null && level == other.level && pale == other.pale && dark == other.dark
                && strengthPercent == other.strengthPercent;
        }

        /** Same stage and same current polarity: nothing a pane's answer depends on differs. */
        boolean sameAs(@Nullable EvenOutPolicy other) {
            return sameStage(other) && current == other.current;
        }
    }

    /**
     * The even-out strength for a terminal Opacity percent (the slider stays the user's): 0% is
     * clear glass and no even-out, 34% (the default) and above is full, linear between.
     */
    public static int evenOutStrengthPercent(int opacityPercent) {
        double k = Math.max(0d, Math.min(1d, opacityPercent / 34d));
        return (int) Math.round(k * 100d);
    }

    /** Null while nobody owns a palette or the terminal Opacity is 0%: today's mean ground. */
    @Nullable private EvenOutPolicy mEvenOutPolicy;

    /**
     * The stage the palette's owner keeps even while the panes draw none (terminal Opacity 0):
     * what a surface with an Opacity of its own (the widget glass) evens out at. Null falls back
     * to {@link #mEvenOutPolicy}.
     */
    @Nullable private EvenOutPolicy mEvenOutStage;

    /** Sets {@link #mEvenOutStage}; the widgets re-derive on their next dress pass. */
    public void setEvenOutStage(@Nullable EvenOutPolicy stage) {
        mEvenOutStage = stage;
    }

    /**
     * Turns the even-out stage on for terminal panes (a policy) or off (null). Off is today's
     * behaviour exactly: no statistics are read, no matrix is built, the pane band's ground is the
     * mean of its panes. A change of stage re-measures every pane and tells the ground listener so
     * the palette is rebuilt; a change of only the current polarity does neither.
     */
    public void setEvenOutPolicy(@Nullable EvenOutPolicy policy) {
        EvenOutPolicy previous = mEvenOutPolicy;
        if (previous == null ? policy == null : previous.sameAs(policy)) return;
        mEvenOutPolicy = policy;
        boolean sameStage = previous == null ? policy == null : previous.sameStage(policy);
        if (sameStage) return;
        mEvenOutGeneration++;
        mPanes.clear();
        if (mOnPaneGroundChanged != null) mOnPaneGroundChanged.run();
    }

    /** The ink the pane band must take whatever its panes vote, or null to let them decide. */
    @Nullable private Polarity mForcedPaneInk;

    /**
     * Holds the pane band to {@code ink} (null lets the panes vote again): Trmx's windows in the
     * dark theme are pale ink on dark glass (round 5). The band then evens out, veils and
     * publishes its worst ground for that ink (for pale ink the brightest pane), so the palette's
     * pale text is solved where it reads worst, not on the ground the dark vote would have chosen.
     * Every pane is measured again on a change.
     */
    public void setForcedPaneInk(@Nullable Polarity ink) {
        if (ink == mForcedPaneInk) return;
        mForcedPaneInk = ink;
        mEvenOutGeneration++;
        mPanes.clear();
        if (mOnPaneGroundChanged != null) mOnPaneGroundChanged.run();
    }

    /**
     * The even-out matrix for the pane laid out at {@code rootRect}, or null when the stage is off,
     * the pane is not measured or its mapping is the identity. Read only: {@link #terminalPane}
     * builds it. The caller composes it ahead of the frost filter.
     */
    @Nullable
    public android.graphics.ColorMatrix evenOutMatrix(@NonNull Rect rootRect) {
        return evenOutMatrix(rootRect, new Rect(rootRect));
    }

    /**
     * {@link #evenOutMatrix(Rect)} for the pane {@code key} names; null when that pane's answer
     * was measured at another rect (it is stale until the pane asks again).
     */
    @Nullable
    public android.graphics.ColorMatrix evenOutMatrix(@NonNull Rect rootRect, @NonNull Object key) {
        if (mEvenOutPolicy == null) return null;
        PaneAnswer answer = mPanes.get(key);
        return answer == null || !answer.rect.equals(rootRect) ? null : answer.evenOut;
    }

    /**
     * Forgets the answer of the pane {@code key} for good (its slab stopped being measured or the
     * pane closed), and re-publishes the band's ground from the panes that remain.
     */
    public void forgetPane(@NonNull Object key) {
        PaneAnswer gone = mPanes.remove(key);
        if (gone == null || mPanes.isEmpty()) return;
        publishPaneBand(gone.tint);
    }

    /**
     * Parks or unparks the pane {@code key}: a detached pane keeps its answer but stops counting in
     * the band (means, polarity, ground, count); unparked it counts again with no new measure. The
     * band's ground is re-published, and tells its listener only if the published values moved.
     */
    public void parkPane(@NonNull Object key, boolean parked) {
        PaneAnswer answer = mPanes.get(key);
        if (answer == null || answer.parked == parked) return;
        answer.parked = parked;
        if (liveCount() > 0) publishPaneBand(answer.tint);
    }

    private int liveCount() {
        int n = 0;
        for (PaneAnswer pane : mPanes.values()) if (!pane.parked) n++;
        return n;
    }

    /** Panes a window can hold at once, and then some; an older rect is dropped, not an error. */
    static final int MAX_PANE_ANSWERS = 8;

    /**
     * What a band's glass is, as far as measuring it goes: opacity, foot, the slice it draws, the
     * base colour its tint is really drawn in (the Look's ink with the Tint control's accent mixed
     * in).
     */
    private static final class BandGlass {
        float opacity;
        boolean withFoot = true;
        float sliceStart;
        float sliceEnd = 1f;
        /** Whether {@link #baseColor} was told; until then the mode's untinted base stands in. */
        boolean tinted;
        @ColorInt int baseColor;
        /**
         * The blur the band's glass is drawn at, dp ({@link #noteBandBlur}); -1 until told, when
         * its rows are read off the frame the status bar or the dock is drawn at.
         */
        int blurRadiusDp = -1;
        /**
         * The band's frame (its own opaque cut of the blurred wallpaper) is up ({@link
         * #noteBandFrame}): it is drawn over the page's dim, so its content stands on no dim.
         */
        boolean framed;
        /**
         * Prototype #283: the band's glass draws the page's ground over its frame
         * ({@link GlassGround#drawsGround}), so its content stands on the page's dim framed or not.
         */
        boolean groundDrawn;
    }

    /**
     * The dim under a band's rows ({@link #bandFaces}, the keyboard's tone): the wall-wide dim, or
     * a probe's page ground ({@link #probeEitherToneUnderGlass} with one), none under a frame that
     * draws no ground.
     */
    @ColorInt
    private int rowDim(@NonNull BandGlass glass) {
        if (dimHidden(glass)) return Color.TRANSPARENT;
        if (mProbing) return mProbeGround;
        // A glass that draws the page's ground stands on the ground under its own rect.
        return glass.groundDrawn ? mRowGround : mDimColor;
    }

    /**
     * The page's ground under the rect a fixed-ink band's rows are being measured on, set where
     * that measure begins ({@link #resolveFixedAt}, {@link #bandFaces}); read by {@link #rowDim}.
     */
    @ColorInt private int mRowGround;

    /** Whether the page's dim is off {@code glass}'s face: a frame covers it and draws no ground. */
    private static boolean dimHidden(@NonNull BandGlass glass) {
        return glass.framed && !glass.groundDrawn;
    }

    /**
     * The dim a band's content really stands on: none where the band draws its own frame, which
     * covers the page's dim (measured 2026-10-28: under the dock and the keyboard the 45% page dim
     * is not on screen); the page's ground dim where the band has no frame and the wallpaper
     * shows through it dimmed.
     */
    @ColorInt
    static int groundDim(boolean framed, @ColorInt int pageDim) {
        return framed ? Color.TRANSPARENT : pageDim;
    }

    /** {@link #groundDim} for {@code band} under {@code rootRect}. */
    @ColorInt
    private int bandDim(@NonNull GlassBackdropCache.Band band, @NonNull Rect rootRect) {
        if (dimHidden(glassFor(band))) return Color.TRANSPARENT;
        return mProbing ? mProbeGround : dimUnder(band, rootRect);
    }

    /** A probe runs ({@link #probeOnGlass}): the ground is {@link #mProbeGround}, no vote counts. */
    private boolean mProbing;
    @ColorInt private int mProbeGround;
    /** The votes a probe's bands would cast over its page's ground; cleared per probe. */
    @NonNull private final Map<GlassBackdropCache.Band, Integer> mProbeVotes =
        new java.util.EnumMap<>(GlassBackdropCache.Band.class);

    /** {@link #meanVote} of the votes with the probe's in place of the bands it measured. */
    @ColorInt
    private int probedMeanVote() {
        long red = 0, green = 0, blue = 0;
        int count = 0;
        for (GlassBackdropCache.Band band : GlassBackdropCache.Band.values()) {
            Integer vote = mProbeVotes.get(band);
            if (vote == null) vote = mVotes.get(band);
            if (vote == null) continue;
            red += Color.red(vote);
            green += Color.green(vote);
            blue += Color.blue(vote);
            count++;
        }
        count = Math.max(1, count);
        return Color.rgb((int) (red / count), (int) (green / count), (int) (blue / count));
    }

    /** The probe's own contract, so a band's real one is never written by a probe. */
    @NonNull private final Contract mProbeContract = new Contract();

    /**
     * What {@link #onGlass} would answer for {@code band} at {@code screenRect} if the page's ground
     * under it were {@code pageGround}, recording nothing: no contract, no veil, no polarity vote,
     * so nothing redraws and the chrome's polarity stays the one it has (a crossing casts no vote
     * either, so it is the polarity the page lands with). For the page a crossing will arrive on,
     * read as the crossing begins, so the band's inks blend toward the ones the landing measures
     * (#283: the glass shows the ground beneath it). Its co-tenants' veils floor it as in
     * {@link #resolveBand}, each measured over the same ground.
     */
    @NonNull
    public OnGlass.Resolution probeOnGlass(@NonNull GlassBackdropCache.Band band,
                                           @NonNull Rect screenRect, @ColorInt int darkInk,
                                           @ColorInt int paleInk, double target,
                                           @ColorInt int pageGround) {
        readMode();
        Contract probe = mProbeContract;
        toRootSpace(screenRect, probe.rect);
        probe.darkInk = darkInk;
        probe.paleInk = paleInk;
        probe.target = target;
        probe.fixedInk = false;
        probe.seen = true;
        mProbing = true;
        mProbeGround = pageGround;
        mProbeVotes.clear();
        try {
            OnGlass.Resolution own = resolveAt(band, probe, 0);
            int floor = Color.alpha(own.veil);
            for (GlassBackdropCache.Band other : GlassBackdropCache.Band.values()) {
                if (other == band || paneOf(other) != paneOf(band)) continue;
                Contract co = mContracts.get(other);
                // A fixed-ink co-tenant measures its even-out on the way: left out of a probe.
                if (co == null || !co.seen || co.fixedInk) continue;
                floor = Math.max(floor, Color.alpha(resolveAt(other, co, 0).veil));
            }
            return floor == Color.alpha(own.veil) ? own : resolveAt(band, probe, floor);
        } finally {
            mProbing = false;
        }
    }

    /**
     * Tells the ink whether {@code band}'s own frame is up (the keyboard's stack, the dock's
     * backdrop). A frame covers the page's dim, so the band's ink, vote and even-out are then
     * measured with no dim under them. Says whether that moved; a move asks for a redraw.
     */
    public boolean noteBandFrame(@NonNull GlassBackdropCache.Band band, boolean framed) {
        BandGlass glass = glassFor(band);
        if (glass.framed == framed) return false;
        glass.framed = framed;
        askApply("Ink.askApply.bandFrame");
        return true;
    }

    /** Whether {@code band}'s own frame is up ({@link #noteBandFrame}). */
    public boolean bandFramed(@NonNull GlassBackdropCache.Band band) {
        return glassFor(band).framed;
    }

    /** The base colour {@code glass}'s tint is drawn in: the tinted one it told, or the mode's. */
    @ColorInt
    private int baseOf(@NonNull BandGlass glass) {
        return glass.tinted ? glass.baseColor : mBaseColor;
    }

    @NonNull private final ChromeRenderer.Surfaces mSurfaces;
    @NonNull private final WallpaperBlurCache mBlurCache;
    @NonNull private final GlassBackdropCache mCache = new GlassBackdropCache();
    /** The glass service's store of corrections; told what makes them stale and when a sample is read. */
    @Nullable private com.termux.app.glass.LegibilityStore mLegibility;

    /**
     * The tint sampler is the glass service's legibility store (ADR 0029 section 9): this keeps
     * measuring through {@link GlassBackdropCache}, and tells {@code store} when its corrections
     * are stale (the wallpaper, the palette, light or dark) and when it reads the wallpaper, which
     * the store counts as a guard if a crossing is running.
     */
    public void attachLegibility(@Nullable com.termux.app.glass.LegibilityStore store) {
        mLegibility = store;
    }

    /**
     * Nothing reads the wallpaper while {@code freeze} says so (a crossing measures nothing, ADR
     * 0029 section 9): every read goes through {@link GlassBackdropCache}, which then answers from
     * what it holds. Asked of the crossing itself at each read, so it cannot stick.
     */
    public void setMeasureFreeze(@Nullable GlassBackdropCache.Freeze freeze) {
        mMeasureFreeze = freeze;
    }

    @Nullable private GlassBackdropCache.Freeze mMeasureFreeze;

    /** The glass store's crossing, or the freeze set by {@link #setMeasureFreeze}. */
    private boolean measuringStopped() {
        if (mLegibility != null && mLegibility.crossing()) return true;
        return mMeasureFreeze != null && mMeasureFreeze.frozen();
    }
    /** Run when a band's veil demand changes, so the surface that draws it is rebuilt. */
    @Nullable private final Runnable mOnVeilChanged;

    /**
     * Runs {@link #mOnVeilChanged} inside a section naming why ({@code Ink.askApply.<why>}): each
     * one books a whole apply of the chrome, so a trace says which change booked it.
     */
    private void askApply(@NonNull String section) {
        if (mOnVeilChanged == null) return;
        android.os.Trace.beginSection(section);
        try {
            mOnVeilChanged.run();
        } finally {
            android.os.Trace.endSection();
        }
    }

    @NonNull private final Map<GlassBackdropCache.Band, BandGlass> mGlass =
        new EnumMap<>(GlassBackdropCache.Band.class);
    /**
     * What each band's content asked for, so the band's veil can be re-derived by whoever needs it
     * next instead of being handed across a render pass. See {@link #bandVeil}.
     */
    @NonNull private final Map<GlassBackdropCache.Band, Contract> mContracts =
        new EnumMap<>(GlassBackdropCache.Band.class);
    /** Each band's flat glass, its vote in the polarity decision. Cleared by {@link #invalidate}. */
    @NonNull private final Map<GlassBackdropCache.Band, Integer> mVotes =
        new EnumMap<>(GlassBackdropCache.Band.class);

    /** Each terminal pane's answer by its root-space rect, eldest first. Cleared by {@link #invalidate}. */
    @NonNull private final java.util.LinkedHashMap<Object, PaneAnswer> mPanes =
        new java.util.LinkedHashMap<>(MAX_PANE_ANSWERS, 0.75f, true);

    @Nullable private Polarity mPolarity;
    /** Home's own votes, written only while Home is in front at rest. Kept by {@link #invalidate}. */
    @NonNull private final Map<GlassBackdropCache.Band, Integer> mHomeVotes =
        new EnumMap<>(GlassBackdropCache.Band.class);
    @Nullable private Polarity mHomePolarity;
    @Nullable private java.util.function.BooleanSupplier mFrontHome;
    @Nullable private Runnable mOnWidgetPolarityChanged;
    /**
     * The pane band's mean flat glass as last measured; survives {@link #invalidate} so a
     * re-sample replaces it instead of leaving a gap. Transparent until a pane is measured.
     */
    @ColorInt private int mPaneGround = Color.TRANSPARENT;
    /**
     * The pane band's mean veiled glass as last measured: {@link #mPaneGround} with each pane's
     * veil over it. Transparent until a pane is measured.
     */
    @ColorInt private int mPaneSurface = Color.TRANSPARENT;
    /** Told when {@link #mPaneGround} moves; see {@link #setOnTerminalPaneGroundChanged}. */
    @Nullable private Runnable mOnPaneGroundChanged;
    /** The user's legibility control as last read; every target is scaled by it. */
    @NonNull private LegibilityLevel mLevel = LegibilityLevel.DEFAULT;
    @ColorInt private int mBaseColor;
    @ColorInt private int mAccentColor;
    @ColorInt private int mDimColor;
    /** {@link ChromeRenderer.Surfaces#wallpaperHintColor} as last read. */
    @ColorInt private int mHintColor;
    private boolean mModeRead;

    @NonNull private final Rect mTmpSampleRect = new Rect();
    @NonNull private final Rect mTmpLightnessRegion = new Rect();

    /** Adaptive legibility as {@link #readMode} last read it: each item measures its own rect. */
    private boolean mAdaptive;
    @Nullable private Rect mWholePictureOverride;

    /** Stands in for the resident frame's rect as the whole picture; tests only. */
    @VisibleForTesting
    void setWholePictureForTest(@Nullable Rect whole) {
        mWholePictureOverride = whole == null ? null : new Rect(whole);
        mCache.forgetWholePicture();
    }
    @NonNull private final int[] mTmpLocation = new int[2];
    @NonNull private final int[] mTmpRootLocation = new int[2];
    @NonNull private final int[] mTmpRootScratch = new int[2];
    @NonNull private final Rect mTmpRootRect = new Rect();

    ChromeInk(@NonNull ChromeRenderer.Surfaces surfaces, @NonNull WallpaperBlurCache blurCache,
              @Nullable Runnable onVeilChanged) {
        mSurfaces = surfaces;
        mBlurCache = blurCache;
        mOnVeilChanged = onVeilChanged;
        mCache.setFreeze(this::measuringStopped);
        mCache.setScope(new GlassBackdropCache.Scope() {
            @Override public boolean adaptive() {
                return mAdaptive;
            }

            @NonNull @Override public Rect wholePicture() {
                return mWholePictureOverride != null ? mWholePictureOverride
                    : mBlurCache.frameRectRef();
            }
        });
        mCache.setSampler(new GlassBackdropCache.Sampler() {
            @Override public int sampleWallpaper(@NonNull Rect screenRect) {
                return ChromeInk.this.sampleWallpaper(screenRect, DEFAULT_FRAME);
            }

            @Override public int sampleWallpaper(@NonNull Rect screenRect, int blurRadiusDp) {
                return ChromeInk.this.sampleWallpaper(screenRect, Math.max(0, blurRadiusDp));
            }

            @Nullable @Override
            public GlassBackdropCache.Lightness sampleLightness(@NonNull Rect screenRect) {
                return ChromeInk.this.sampleWallpaperLightness(screenRect);
            }
        });
    }

    // ------------------------------------------------------------------ the accessor

    /**
     * What to draw {@code band}'s content in, and what the band has to become for it to read.
     *
     * <p>This is the one entry point. Hand it the band, where that band is on screen, the two
     * candidate inks and the contrast tier the content belongs to, and it returns the whole answer:
     * {@link OnGlass.Resolution#ink} is the colour to draw with, {@link OnGlass.Resolution#surface}
     * is the opaque colour that content is effectively standing on, and
     * {@link OnGlass.Resolution#veil} is the veil this band will be drawn with — already recorded
     * here, so no caller has to draw it or even look at it.</p>
     *
     * <p>A band carries several contrast tiers at once — the status strip has body labels, glyphs
     * and 6&nbsp;px separator dots — and a band can only have one veil. So resolve the band
     * <em>once</em>, at its strictest tier (normally {@link OnGlass#TARGET_BODY_TEXT}), keep the
     * {@link OnGlass.Resolution}, and get every other ink on the same band from
     * {@link #inkOn(OnGlass.Resolution, int, int, double)} at its own looser tier. Calling this a
     * second time for the same band at a looser target would ask for a second veil and the last
     * caller in the frame would win.</p>
     *
     * @param band which chrome band the content sits on
     * @param screenRect that band's rect in screen coordinates; a change re-samples the wallpaper.
     *     Mapped into the root container's untransformed space here ({@link #toRootSpace}), so a
     *     scaled root is sampled over the wallpaper it really shows
     * @param darkInk the on-light ink for this content — the mode's dark role colour
     * @param paleInk the on-dark ink for it — the other role colour, for a band standing on a dark
     *     backdrop. Pass the same colour twice for content whose hue carries meaning of its own.
     * @param target one of {@link OnGlass#TARGET_BODY_TEXT}, {@link OnGlass#TARGET_LARGE_TEXT},
     *     {@link OnGlass#TARGET_DECORATION}, at the Default level; {@link LegibilityLevel} scales it
     */
    @NonNull
    public OnGlass.Resolution onGlass(@NonNull GlassBackdropCache.Band band,
                                      @NonNull Rect screenRect,
                                      @ColorInt int darkInk, @ColorInt int paleInk,
                                      double target) {
        readMode();
        Contract contract = contractFor(band);
        toRootSpace(screenRect, contract.rect);
        contract.darkInk = darkInk;
        contract.paleInk = paleInk;
        contract.target = target;
        contract.fixedInk = false;
        contract.seen = true;
        return resolveBand(band, contract);
    }

    /**
     * {@link #onGlass} for a band whose ink is not the chrome's to choose: the in-app keyboard,
     * whose key labels are its theme's and stand on its theme's key caps. The answer is a veil for
     * the band's glass and nothing else — {@link OnGlass.Resolution#ink} is whichever given ink
     * reads worst on it, never a re-toned one — and it is recorded exactly as {@link #onGlass}'s
     * is, so {@link GlassSurfaceFactory} draws it from {@link #bandVeil} over the light model. The
     * band still votes in the chrome's polarity; it just never takes one.
     *
     * @param rootRect the band's rect in the root container's untransformed space — a laid-out
     *     rect, as {@link GlassAnchor#layoutOriginOnScreen} gives it; a change re-samples
     * @param ink the band's ink (the key labels')
     * @param secondInk a second ink held to the same target; {@code ink} again for none
     * @param cap what stands between the band's glass and the ink — the key cap, alpha and all —
     *     or {@link Color#TRANSPARENT}
     * @param target an {@link OnGlass} tier at the Default level; {@link LegibilityLevel} scales it
     */
    @NonNull
    public OnGlass.Resolution onFixedInk(@NonNull GlassBackdropCache.Band band,
                                         @NonNull Rect rootRect, @ColorInt int ink,
                                         @ColorInt int secondInk, @ColorInt int cap,
                                         double target) {
        return onFixedInk(band, rootRect, ink, cap, secondInk, cap, target);
    }

    /**
     * {@link #onFixedInk(GlassBackdropCache.Band, Rect, int, int, int, double)} with the second
     * ink on a cap of its own: the keyboard's function legends (Ctrl, Alt, Fn, the arrows) stand on
     * a chip that lets more glass through than a letter key's. Each ink is measured on its own cap
     * over the row of the band where it reads worst, and the band wears the larger of the two
     * veils, so the veil rises for whichever legend no tone can carry.
     */
    @NonNull
    public OnGlass.Resolution onFixedInk(@NonNull GlassBackdropCache.Band band,
                                         @NonNull Rect rootRect, @ColorInt int ink,
                                         @ColorInt int cap, @ColorInt int secondInk,
                                         @ColorInt int secondCap, double target) {
        readMode();
        Contract contract = contractFor(band);
        contract.rect.set(rootRect);
        contract.darkInk = ink;
        contract.paleInk = ink;
        contract.secondInk = secondInk;
        contract.cap = cap;
        contract.secondCap = secondCap;
        contract.target = target;
        contract.fixedInk = true;
        contract.eitherTone = false;
        contract.seen = true;
        return resolveBand(band, contract);
    }

    /** {@link Contract#tone}: dark legends. */
    public static final int TONE_DARK = 1;
    /** {@link Contract#tone}: pale legends. */
    public static final int TONE_PALE = 2;
    /**
     * How much better, as a ratio of margins, the other tone must read on the bare face before a
     * band that has chosen one switches: a face near the line keeps its legends instead of
     * flipping on every pass as the sample moves by a step.
     */
    static final double TONE_HYSTERESIS = 1.1d;

    /**
     * {@link #onFixedInk(GlassBackdropCache.Band, Rect, int, int, int, int, double)} for content
     * that draws whichever tone reads: the keyboard's legends. The tone is chosen on the bare face
     * (the glass as composed, no veil), for the letter and the second legend together: the one
     * that clears {@code target} there, or the one that reads better when both or neither do. A
     * veil is bought only when the chosen tone still misses, and only as much as it needs (none
     * where a veil of the band's base would not help it). The answer depends on the face alone,
     * never on which legends were drawn before, so a launch and a live edit land on the same
     * one; a band that has chosen keeps its tone until the other reads clearly better
     * ({@link #TONE_HYSTERESIS}). The content then picks its legends on the faces
     * ({@link #bandFaces}), which carry the veil when there is one.
     *
     * <p>Asked with dark legends drawn, a fixed-ink band used to buy a light veil under which
     * they read (about 54% over dark grass at Opacity 10) where pale legends read bare: a milky
     * keyboard that then kept its dark legends because they read on it.</p>
     *
     * @param darkInk the letter legend's dark tone; {@code paleInk} its pale one
     * @param secondDarkInk the second legend (as drawn) in the dark tone; {@code secondPaleInk}
     *     in the pale one
     */
    @NonNull
    public OnGlass.Resolution onFixedInkEitherTone(@NonNull GlassBackdropCache.Band band,
                                                   @NonNull Rect rootRect,
                                                   @ColorInt int darkInk, @ColorInt int paleInk,
                                                   @ColorInt int cap,
                                                   @ColorInt int secondDarkInk,
                                                   @ColorInt int secondPaleInk,
                                                   @ColorInt int secondCap, double target) {
        readMode();
        Contract contract = contractFor(band);
        contract.rect.set(rootRect);
        contract.darkInk = darkInk;
        contract.paleInk = paleInk;
        contract.secondInk = secondDarkInk;
        contract.secondPaleInk = secondPaleInk;
        contract.cap = cap;
        contract.secondCap = secondCap;
        contract.target = target;
        contract.fixedInk = true;
        contract.eitherTone = true;
        contract.seen = true;
        return resolveBand(band, contract);
    }

    /**
     * One terminal pane's answer: the veil its slab is drawn with so the palette's foreground
     * reads at the body-text target and its dim foreground at the large-text target (both scaled
     * by the legibility level), over the pane's own tint and in addition to it.
     *
     * <p>The pane has no light model — its glass is the frost, the terminal tint at the user's
     * opacity, and grain — so what is measured is the wallpaper under the launcher's dim with the
     * tint over it, and the veil moves that toward the terminal's own background. The foreground
     * is never moved: it is the palette's, and the palette holds it to its own contrast against
     * the opaque background this veil is allowed to climb to. The veil is drawn by
     * {@code PaneGlassBackdropView} over the tint and under the rim.</p>
     *
     * <p>Memoised on the pane's rect, one entry per pane, so a split window's panes do not take
     * turns re-sampling each other's wallpaper; any input moving, the rect moving, or
     * {@link #invalidate} re-derives it. A pane asked about before the wallpaper is readable is
     * answered on the mode's nominal glass and asks again next time, like every band. What it
     * reads is the measured rect: the whole picture, or the pane's own rect while Adaptive
     * legibility is on.</p>
     *
     * @param rootRect the pane's laid-out rect, in the root container's untransformed space
     * @param tint the pane's tint as drawn, alpha included (the user's terminal opacity); may be
     *     transparent
     * @param veilColor the terminal's own background, which the veil moves toward
     * @param ink the palette's default foreground
     * @param dimInk the same foreground dimmed, as the renderer draws faint text; held to the
     *     large-text tier
     */
    @NonNull
    public OnGlass.Resolution terminalPane(@NonNull Rect rootRect, @ColorInt int tint,
                                           @ColorInt int veilColor, @ColorInt int ink,
                                           @ColorInt int dimInk) {
        return terminalPane(rootRect, new Rect(rootRect), tint, veilColor, ink, dimInk);
    }

    /**
     * {@link #terminalPane(Rect, int, int, int, int)} for the pane {@code key} names: one stable
     * object per pane (its slab), equal to itself for as long as the pane lives. The key keeps one
     * answer; asking at a new rect replaces that pane's own answer and touches no other pane's,
     * so a float over a tiled pane does not evict it.
     */
    @NonNull
    public OnGlass.Resolution terminalPane(@NonNull Rect rootRect, @NonNull Object key,
                                           @ColorInt int tint, @ColorInt int veilColor,
                                           @ColorInt int ink, @ColorInt int dimInk) {
        android.os.Trace.beginSection("Ink.terminalPane");
        try {
            return terminalPaneImpl(rootRect, key, tint, veilColor, ink, dimInk);
        } finally {
            android.os.Trace.endSection();
        }
    }

    /** {@link GlassBackdropCache#sampleLightnessUncached}, named in traces. */
    @Nullable
    private GlassBackdropCache.Lightness sampleLightnessTraced(@NonNull Rect rootRect) {
        android.os.Trace.beginSection("Ink.terminalPane.lightness");
        try {
            return mCache.sampleLightnessUncached(rootRect);
        } finally {
            android.os.Trace.endSection();
        }
    }

    private OnGlass.Resolution terminalPaneImpl(@NonNull Rect rootRect, @NonNull Object key,
                                       @ColorInt int tint,
                                       @ColorInt int veilColor, @ColorInt int ink,
                                       @ColorInt int dimInk) {
        readMode();
        int dim = paneDim(rootRect);
        double target = mLevel.target(OnGlass.TARGET_BODY_TEXT);
        PaneAnswer answer = mPanes.get(key);
        if (answer != null && !answer.rect.equals(rootRect)) {
            // The same pane at a new rect: its old answer is replaced, nobody else's is touched.
            mPanes.remove(key);
            answer = null;
        }
        if (answer != null && answer.sampled
                && answer.matches(dim, tint, veilColor, ink, dimInk, target)
                && sameStage(answer.evenOutPolicy, mEvenOutPolicy) && !polarityMoved(answer)) {
            if (answer.parked) parkPane(key, false);
            return answer.resolution;
        }
        int wallpaper;
        boolean sampled;
        if (answer != null && answer.sampled) {
            wallpaper = answer.wallpaper;
            sampled = true;
        } else {
            int read;
            android.os.Trace.beginSection("Ink.terminalPane.sample");
            try {
                read = mCache.sampleUncached(rootRect);
            } finally {
                android.os.Trace.endSection();
            }
            sampled = Color.alpha(read) != 0;
            wallpaper = sampled ? read : mCache.fallbackWallpaper();
        }
        int meanFlat = OnGlass.backdrop(wallpaper, dim, tint);
        int flat = meanFlat;
        // Even-out (ADR 0014, wave 2): measured here so the veil, the ground and the palette all
        // see the band that is drawn. A pane that cannot be read keeps the mean, as does the
        // switch being off. A bare pane (no slab) draws no frame, so it never has a matrix and
        // keeps today's mean ground.
        EvenOutPolicy policy = mEvenOutPolicy;
        GlassBackdropCache.Lightness lightness = null;
        android.graphics.ColorMatrix evenOut = null;
        Polarity evenOutPolarity = null;
        boolean measured = false;
        PaneSide paleSide = null;
        PaneSide darkSide = null;
        double largeTarget = mLevel.target(OnGlass.TARGET_LARGE_TEXT);
        // The normal foreground is body text; the dim one is text a program asked to recede, and
        // is held to the large-text tier, scaled by the same level. The veil is held to
        // veilCeiling255 (none today): a pane the user made thin stays glass.
        int cap255 = veilCeiling255(tint);
        if (policy != null && sampled) {
            lightness = answer != null && answer.lightness != null
                ? answer.lightness : sampleLightnessTraced(rootRect);
            if (lightness != null) {
                // Each side is judged on the ground it would draw (#228): the matrix at its
                // strength, then frost, dim and tint, the same ground the ink is resolved on.
                paleSide = paneSide(lightness, policy, Polarity.PALE_INK, dim, tint, target,
                    largeTarget, cap255);
                darkSide = paneSide(lightness, policy, Polarity.DARK_INK, dim, tint, target,
                    largeTarget, cap255);
                measured = true;
                // One polarity for the whole band: every measured pane votes, this pane's fresh
                // sides included (its old answer, if any, is replaced).
                evenOutPolarity = bandPolarity(key, paleSide, darkSide);
                mBandPolarity = evenOutPolarity;
                PaneSide chosen = evenOutPolarity == Polarity.PALE_INK ? paleSide : darkSide;
                evenOut = chosen.matrix;
                flat = chosen.ground;
            }
        }
        android.os.Trace.beginSection("Ink.terminalPane.resolve");
        OnGlass.Resolution resolution;
        try {
            resolution = resolvePane(flat, ink, target, dimInk, largeTarget, veilColor, cap255);
        } finally {
            android.os.Trace.endSection();
        }
        if (answer == null) {
            answer = new PaneAnswer(resolution);
            if (mPanes.size() >= MAX_PANE_ANSWERS) {
                java.util.Iterator<Object> eldest = mPanes.keySet().iterator();
                eldest.next();
                eldest.remove();
            }
            answer.rect.set(rootRect);
            mPanes.put(key, answer);
        }
        answer.parked = false;
        answer.resolution = resolution;
        answer.wallpaper = wallpaper;
        answer.sampled = sampled;
        answer.dim = dim;
        answer.tint = tint;
        answer.veilColor = veilColor;
        answer.ink = ink;
        answer.dimInk = dimInk;
        answer.target = target;
        answer.flat = flat;
        answer.meanFlat = meanFlat;
        answer.lightness = lightness;
        answer.evenOut = evenOut;
        answer.evenOutPolarity = evenOutPolarity;
        answer.evenOutPolicy = policy;
        answer.measured = measured;
        answer.shortPale = measured ? paleSide.shortfall : 0d;
        answer.shortDark = measured ? darkSide.shortfall : 0d;
        answer.marginPale = measured ? paleSide.margin : 0d;
        answer.marginDark = measured ? darkSide.margin : 0d;
        mEvenOutGeneration++;
        publishPaneBand(tint);
        return resolution;
    }

    /** Votes and publishes the pane band's ground and surface from every live pane's answer. */
    private void publishPaneBand(@ColorInt int tint) {
        EvenOutPolicy policy = mEvenOutPolicy;
        // The chrome's vote stays the mean (the keyboard, dock and status bar are not evened out
        // yet); the palette's ground is the worst end across panes when the stage is on.
        vote(GlassBackdropCache.Band.TERMINAL_PANE, meanPaneVote(tint, true));
        int ground = policy != null ? worstPaneGround(tint, mBandPolarity != null
            ? mBandPolarity : policy.current) : meanPaneVote(tint, true);
        int surface = meanPaneSurface(tint);
        if (ground != mPaneGround || surface != mPaneSurface) {
            mPaneGround = ground;
            mPaneSurface = surface;
            if (mOnPaneGroundChanged != null) mOnPaneGroundChanged.run();
        }
    }

    /**
     * What the terminal's text stands on across the pane band: the mean of the panes' flat glass —
     * wallpaper, the launcher's dim, each pane's tint — opaque. Read only, never samples: before
     * any pane has been measured it is the ground {@link #seedPaneGround} carried over from the
     * last run, and failing that the mode's nominal glass under {@code tint}, the same guess every
     * band starts from. Independent of the palette, so a palette built on it cannot feed
     * back into it.
     *
     * @param tint the pane's tint as drawn, alpha included, for the nominal answer
     */
    @ColorInt
    public int terminalPaneGround(@ColorInt int tint) {
        readMode();
        if (Color.alpha(mPaneGround) != 0) return mPaneGround;
        return OnGlass.backdrop(mCache.fallbackWallpaper(), mDimColor, tint);
    }

    /**
     * What the terminal's text really stands on across the pane band: {@link #terminalPaneGround}
     * with each pane's veil laid over it, the mean of the panes, opaque. This, not the ground, is
     * what text is held to its contrast floor against — the veil is drawn under it. Read only,
     * never samples; until a pane is measured it is the ground itself.
     *
     * @param tint the pane's tint as drawn, alpha included, for the nominal answer
     */
    @ColorInt
    public int terminalPaneSurface(@ColorInt int tint) {
        if (Color.alpha(mPaneSurface) != 0) return mPaneSurface;
        return terminalPaneGround(tint);
    }

    /**
     * The ground a previous run measured, answered by {@link #terminalPaneGround} until a pane is
     * measured in this one, so a launch does not start from the nominal glass. Ignored once a pane
     * has been measured, and for a transparent {@code ground}. Tells no listener: nothing was
     * measured.
     */
    public void seedPaneGround(@ColorInt int ground) {
        if (Color.alpha(mPaneGround) != 0 || Color.alpha(ground) == 0) return;
        mPaneGround = OnGlass.opaque(ground);
    }

    /**
     * Runs {@code listener} each time {@link #terminalPaneGround} or {@link #terminalPaneSurface}
     * moves — only when a pane is
     * measured anew (a wallpaper, dim, tint or rect change), never for a memoised answer. It runs
     * inside whatever pass asked about the pane, a draw included, so it must only post. Null
     * removes it.
     */
    public void setOnTerminalPaneGroundChanged(@Nullable Runnable listener) {
        mOnPaneGroundChanged = listener;
    }

    /**
     * The ink the pane band chose on its last measurement, weighing every live pane's shortfall
     * for both inks ({@link #decideBand}); null before a
     * pane is measured or while the even-out stage is off. The palette wears this ink outright:
     * the ground it is handed ({@link #terminalPaneGround}) is the band's worst end for this ink,
     * and judging the ink again there would send it to the other side.
     */
    @Nullable
    public Polarity bandPolarity() {
        if (mEvenOutPolicy == null) return null;
        return mForcedPaneInk != null ? mForcedPaneInk : mBandPolarity;
    }

    /** The band's polarity as last chosen, for tests. */
    @Nullable Polarity bandPolarityForTests() {
        return mBandPolarity;
    }

    /** Terminal panes remembered right now, for tests. */
    int paneAnswerCountForTests() {
        return liveCount();
    }

    // ------------------------------------------------------------------ the widget band

    /** Widgets a wall's pages hold at once, and then some; an older rect is dropped, not an error. */
    static final int MAX_WIDGET_ANSWERS = 32;

    /** One widget's standing answer, remembered on its own rect. */
    private static final class WidgetAnswer {
        int wallpaper;
        boolean sampled;
        int dim;
        boolean answered;
        int body;
        int veilColor;
        int textInk;
        int graphicInk;
        double textTarget;
        double graphicTarget;
        /** The even-out stage the card was solved on, null for none; part of the answer's identity. */
        @Nullable EvenOutPolicy stage;
        int strength;
        @Nullable Polarity current;
        /** The correction the card's glass is drawn through, null for none. */
        @Nullable android.graphics.ColorMatrix evenOut;
        @Nullable OnGlass.Resolution resolution;
    }

    /** Each widget's answer by its root-space rect, eldest first. Cleared by {@link #invalidate}. */
    @NonNull private final java.util.LinkedHashMap<Rect, WidgetAnswer> mWidgets =
        new java.util.LinkedHashMap<>(MAX_WIDGET_ANSWERS, 0.75f, true);

    /** Windows remembered at once: a split, a resize or the keyboard each make a rect; the eldest goes. */
    static final int MAX_WINDOW_ANSWERS = 8;
    /** Raised cards remembered at once ({@link #raisedInk}): the few that can be open together. */
    static final int MAX_RAISED_ANSWERS = 8;
    @NonNull private final java.util.LinkedHashMap<Rect, WidgetAnswer> mRaised =
        new java.util.LinkedHashMap<>(MAX_RAISED_ANSWERS, 0.75f, true);

    /** Each window's wallpaper by its rect, apart from the widgets' so a window never evicts a widget. */
    @NonNull private final java.util.LinkedHashMap<Rect, WidgetAnswer> mWindows =
        new java.util.LinkedHashMap<>(MAX_WINDOW_ANSWERS, 0.75f, true);

    /**
     * One Home widget's answer ({@link GlassBackdropCache.Band#WIDGET}): the veil its card lays
     * over its body so the card's inks read on the wallpaper measured for it (the whole picture, or the rect behind
     * this widget while Adaptive legibility is on), at 4.5:1 for body and
     * label and 3:1 for hero numerals and graphics, both scaled by the legibility level
     * ({@link OnGlass#resolveWidget}).
     *
     * <p>The inks are the card's roles on the page's one polarity ({@link #polarity}), the one the
     * dock and the bars are drawn in, so a widget never reads as the opposite of the dock beside
     * it; that is also why the band casts no vote. Memoised on the widget's rect like a terminal
     * pane: asked again with the same inputs, nothing is sampled or searched, and only a widget
     * that moved, a new wallpaper, dim, palette or level ({@link #invalidate}) re-derives it. A
     * widget asked about before the wallpaper is readable is answered on the mode's nominal glass
     * and samples again next time.</p>
     *
     * @param rootRect the widget's laid-out rect, in the root container's untransformed space
     * @param body what the widget draws over the wallpaper, alpha included: the Look's slab tint
     *     with the body's lift on glass, the opaque card on the solid one
     * @param veilColor the card's colour on the page's polarity, which the veil moves toward
     * @param textInk the card's weakest text ink (its on-surface-variant role)
     * @param graphicInk the ink of its hero numerals and graphics (its accent)
     */
    @NonNull
    public OnGlass.Resolution widget(@NonNull Rect rootRect, @ColorInt int body,
                                     @ColorInt int veilColor, @ColorInt int textInk,
                                     @ColorInt int graphicInk) {
        return widget(rootRect, body, veilColor, textInk, graphicInk, 0);
    }

    /**
     * {@link #widget(Rect, int, int, int, int)} for a card whose glass has an Opacity of its own:
     * with the terminal's even-out stage on and a strength above 0 at that Opacity
     * ({@link #evenOutStrengthPercent}), the glass is drawn through the same legibility
     * correction a terminal pane has (ceilings solved at the body-text target, the page's
     * polarity as the side to keep), the veil is solved on the corrected wallpaper, and the matrix
     * is kept in the answer for {@link #widgetEvenOutMatrix}. The shorter form is 0: no
     * correction, the answer of a caller that does not draw one.
     */
    @NonNull
    public OnGlass.Resolution widget(@NonNull Rect rootRect, @ColorInt int body,
                                     @ColorInt int veilColor, @ColorInt int textInk,
                                     @ColorInt int graphicInk, int ownOpacityPercent) {
        readMode();
        int dim = dimUnder(rootRect);
        double textTarget = mLevel.target(OnGlass.TARGET_BODY_TEXT);
        double graphicTarget = mLevel.target(OnGlass.TARGET_LARGE_TEXT);
        WidgetAnswer answer = widgetSample(rootRect);
        // The stage as the palette's owner keeps it, so a terminal at Opacity 0 (whose panes draw
        // none) leaves the widgets on their own Opacity, as it leaves a band with its own.
        EvenOutPolicy terminal = mEvenOutStage != null ? mEvenOutStage : mEvenOutPolicy;
        int strength = terminal == null ? 0 : evenOutStrengthPercent(ownOpacityPercent);
        Polarity current = strength > 0 ? polarity() : null;
        boolean samePolicy = strength == answer.strength && current == answer.current
            && (strength == 0 || terminal.sameStage(answer.stage));
        if (answer.answered && answer.resolution != null && answer.dim == dim && samePolicy
                && answer.body == body && answer.veilColor == veilColor
                && answer.textInk == textInk && answer.graphicInk == graphicInk
                && Double.compare(answer.textTarget, textTarget) == 0
                && Double.compare(answer.graphicTarget, graphicTarget) == 0) {
            return answer.resolution;
        }
        android.graphics.ColorMatrix matrix = null;
        if (strength > 0) {
            double target = LegibilityLevel.of(terminal.level).target(OnGlass.TARGET_BODY_TEXT);
            matrix = mapEvenOut(null, new EvenOutPolicy(terminal.level,
                EvenOut.ceilingForTarget(target, Polarity.PALE_INK),
                EvenOut.ceilingForTarget(target, Polarity.DARK_INK), current, strength),
                rootRect, dim, body, false);
        }
        int wallpaper = matrix == null || Color.alpha(answer.wallpaper) == 0 ? answer.wallpaper
            : EvenOutMatrix.applyTo(matrix, answer.wallpaper);
        int under = OnGlass.backdrop(wallpaper, dim, Color.TRANSPARENT);
        OnGlass.Resolution resolution = OnGlass.resolveWidget(under, body, textInk, textTarget,
            graphicInk, graphicTarget, veilColor);
        // Answered for good only once the wallpaper was really read; a nominal answer asks again.
        answer.answered = answer.sampled;
        answer.resolution = resolution;
        answer.stage = strength > 0 ? terminal : null;
        answer.strength = strength;
        answer.current = current;
        answer.evenOut = matrix;
        answer.dim = dim;
        answer.body = body;
        answer.veilColor = veilColor;
        answer.textInk = textInk;
        answer.graphicInk = graphicInk;
        answer.textTarget = textTarget;
        answer.graphicTarget = graphicTarget;
        return resolution;
    }

    /**
     * The legibility correction the widget at {@code rootRect} was last answered with
     * ({@link #widget(Rect, int, int, int, int, int)}), measuring nothing; null while it has none.
     * A slab draws its frame through it; the veil was solved on the same corrected wallpaper.
     */
    @Nullable
    public android.graphics.ColorMatrix widgetEvenOutMatrix(@NonNull Rect rootRect) {
        WidgetAnswer answer = mWidgets.get(rootRect);
        return answer == null ? null : answer.evenOut;
    }

    /**
     * What a Home widget at {@code rootRect} stands on before its own card: the measured
     * wallpaper (the whole picture unless Adaptive legibility is on, then the rect's own) under
     * Home's ground, opaque. Shares the widget's one sample with {@link #widget}; the card's rim
     * is decided against it ({@link OnGlass#cardShowsEdge}) and a Bare widget's ink on it.
     * Home's ground, never the ground under the rect now: the rect is where the widget is laid
     * out with the slide left out, so with the Terminal in front it lies on the Terminal's dim,
     * and a Bare clock dressed there kept a pale ink on Home's bright wallpaper.
     */
    @ColorInt
    public int widgetWallpaper(@NonNull Rect rootRect) {
        readMode();
        return OnGlass.backdrop(widgetSample(rootRect).wallpaper, mSurfaces.homeGround(),
            Color.TRANSPARENT);
    }

    /**
     * The wallpaper under a Trmx window at {@code rootRect} under the dim there, opaque: what the
     * window's contrast floor is measured on ({@code PaneInkFloor}). Memoised on the rect beside
     * the widgets' answers, so a window dressed again where it stood samples nothing; a new
     * wallpaper, dim or palette ({@link #invalidate}) reads it afresh. {@link Color#TRANSPARENT}
     * while nothing can be read there.
     */
    @ColorInt
    public int windowWallpaper(@NonNull Rect rootRect) {
        readMode();
        WidgetAnswer answer = sampleIn(mWindows, MAX_WINDOW_ANSWERS, rootRect);
        if (!answer.sampled) return Color.TRANSPARENT;
        return OnGlass.backdrop(answer.wallpaper, windowDimUnder(rootRect), Color.TRANSPARENT);
    }

    /**
     * {@link #windowWallpaper} without a dim: what every window in {@code rootRect} stands on, as
     * the Workspace's dim leaves the windows out, whichever page is in front. While nothing can be
     * read there (a live wallpaper, a frame still being prepared) it is the system's description
     * of the wallpaper; always opaque.
     */
    @ColorInt
    public int wallpaperBehindWindows(@NonNull Rect rootRect) {
        readMode();
        WidgetAnswer answer = sampleIn(mWindows, MAX_WINDOW_ANSWERS, rootRect);
        return OnGlass.backdrop(answer.wallpaper, Color.TRANSPARENT, Color.TRANSPARENT);
    }

    /**
     * The ink for text on raised glass whose card stands at {@code screenRect} (a popup, the
     * palette, a card, a Float's title bar), as the Dock's ink is chosen: {@code themeInk} where it
     * reads, else the nearest tone that does, on the face the glass shows (the wallpaper there
     * under its own tint at {@code opacity}), held to the user's Contrast. No ground is mixed in:
     * a framed card stands on the stored frame and lays none, a popup's glass has none, and a
     * Float is a hole in the Workspace tint. The wallpaper is read through the legibility
     * scope (the whole picture's unless Adaptive legibility is on, then the rect's own) and
     * remembered per rect beside the windows' answers. {@code themeInk} while nothing can be read.
     */
    @ColorInt
    public int raisedInk(@NonNull Rect screenRect, float opacity, @ColorInt int tintBase,
                         @ColorInt int themeInk) {
        int face = raisedFace(screenRect, opacity, tintBase);
        if (Color.alpha(face) == 0) return themeInk;
        return GlassInk.faceInk(face, themeInk, mLevel.target(OnGlass.TARGET_BODY_TEXT));
    }

    /**
     * The ink for text on a popup at {@code screenRect} (a menu, a card off the status bar): as
     * {@link #raisedInk}, but a popup's glass shows what is beneath it, Home's band ground and the
     * Workspace tint included, so its face is measured over the ground as drawn there: none over a
     * window, which is a hole in the tint.
     */
    @ColorInt
    public int popupInk(@NonNull Rect screenRect, float opacity, @ColorInt int tintBase,
                        @ColorInt int themeInk) {
        int face = face(screenRect, opacity, tintBase, true);
        if (Color.alpha(face) == 0) return themeInk;
        return GlassInk.faceInk(face, themeInk, mLevel.target(OnGlass.TARGET_BODY_TEXT));
    }

    /**
     * The face raised glass shows at {@code screenRect}, as {@link #raisedInk} measures it, opaque:
     * for a surface that solves its own inks against it (the command palette).
     * {@link Color#TRANSPARENT} while nothing can be read there.
     */
    @ColorInt
    public int raisedFace(@NonNull Rect screenRect, float opacity, @ColorInt int tintBase) {
        return face(screenRect, opacity, tintBase, false);
    }

    /** The face at {@code screenRect}: the wallpaper, under the ground drawn there if {@code ground}, under the glass's tint. */
    @ColorInt
    private int face(@NonNull Rect screenRect, float opacity, @ColorInt int tintBase, boolean ground) {
        readMode();
        Rect root = new Rect();
        toRootSpace(screenRect, root);
        WidgetAnswer answer = sampleIn(mRaised, MAX_RAISED_ANSWERS, root);
        if (!answer.sampled) return Color.TRANSPARENT;
        float clamped = opacity < 0f ? 0f : (opacity > 1f ? 1f : opacity);
        return WallpaperInk.faceOf(answer.wallpaper, ground ? windowDimUnder(root) : Color.TRANSPARENT,
            tintBase, clamped);
    }

    /**
     * The wallpaper under {@code rootRect} under the launcher's dim, opaque, read afresh through
     * the one sampler; {@link Color#TRANSPARENT} while nothing can be read there. For text drawn
     * straight on the wallpaper (editor-redesign §8: Home's labels, the page dots, the empty
     * page's hint), which keeps its own answer against {@link #wallpaperGeneration} rather than
     * crowding the widgets' memo. Read through the legibility scope ({@link LegibilityScope}):
     * the one cached whole-picture measurement unless Adaptive legibility is on, then the rect's own.
     */
    @ColorInt
    public int wallpaperSample(@NonNull Rect rootRect) {
        readMode();
        int read = mCache.sampleUncached(rootRect);
        if (Color.alpha(read) == 0) return Color.TRANSPARENT;
        return OnGlass.backdrop(read, windowDimUnder(rootRect), Color.TRANSPARENT);
    }

    /** What {@link #wallpaperSample} stands for while it reads nothing: the fallback, under the dim. */
    @ColorInt
    public int wallpaperFallback() {
        readMode();
        return OnGlass.backdrop(mCache.fallbackWallpaper(), mDimColor, Color.TRANSPARENT);
    }

    /**
     * Moves only when the shared pre-blurred frames go ({@link #framesCleared}): the wallpaper
     * itself changed. Unlike {@link #wallpaperGeneration}, a page change, whose new ground
     * invalidates every answer, leaves it where it was, so what a page's rest kept can be
     * recognised when the wall comes back to it.
     */
    public int framesGeneration() {
        return mFramesGeneration;
    }

    /** The shared frames went: everything measured from them is stale. */
    public void framesCleared() {
        mFramesGeneration++;
        mCache.forgetWholePicture();
        invalidate();
        if (mOnFramesCleared != null) mOnFramesCleared.run();
    }

    @Nullable private Runnable mOnFramesCleared;

    /**
     * Runs {@code listener} each time the wallpaper's frames go ({@link #framesCleared}), possibly
     * inside a draw pass: it must only post.
     */
    public void setOnFramesCleared(@Nullable Runnable listener) {
        mOnFramesCleared = listener;
    }

    private int mFramesGeneration;

    /** Moves on every {@link #invalidate}: a new wallpaper, palette, dim or mode. */
    public int wallpaperGeneration() {
        readMode();
        return mCache.generation();
    }

    /** The widget's remembered entry at {@code rootRect}, sampled when it has not been read yet. */
    @NonNull
    private WidgetAnswer widgetSample(@NonNull Rect rootRect) {
        return sampleIn(mWidgets, MAX_WIDGET_ANSWERS, rootRect);
    }

    @NonNull
    private WidgetAnswer sampleIn(@NonNull java.util.LinkedHashMap<Rect, WidgetAnswer> memo, int cap,
                                  @NonNull Rect rootRect) {
        WidgetAnswer answer = memo.get(rootRect);
        if (answer == null) {
            answer = new WidgetAnswer();
            if (memo.size() >= cap) {
                java.util.Iterator<Rect> eldest = memo.keySet().iterator();
                eldest.next();
                eldest.remove();
            }
            memo.put(new Rect(rootRect), answer);
        }
        if (!answer.sampled) {
            int read = mCache.sampleUncached(rootRect);
            answer.sampled = Color.alpha(read) != 0;
            int wallpaper = answer.sampled ? read : mCache.fallbackWallpaper();
            if (wallpaper != answer.wallpaper) answer.answered = false;
            answer.wallpaper = wallpaper;
        }
        return answer;
    }

    /** Widgets remembered right now, for tests. */
    int widgetAnswerCountForTests() {
        return mWidgets.size();
    }

    /** Windows remembered right now, for tests. */
    int windowAnswerCountForTests() {
        return mWindows.size();
    }

    /**
     * The pane band's one vote: the mean of its panes' flat glass, over the panes measured under
     * {@code tint} and the dim as they are now. Every pane wears the one tint, and every dress
     * pass re-asks each live pane, so an answer under another tint is a rect no pane is laid out
     * at any more (the window before the keyboard rose, the editor opened, a split closed): kept
     * for its sample, never counted. Counted, it held the ground on the glass as it was, and a
     * terminal taken to a white opacity 100 kept the pale ink of the opacity 0 it came from.
     */
    @ColorInt
    private int meanPaneVote(@ColorInt int tint) {
        return meanPaneVote(tint, false);
    }

    /** {@link #meanPaneVote(int)}, optionally of the plain mean glass rather than the band's end. */
    @ColorInt
    private int meanPaneVote(@ColorInt int tint, boolean plainMean) {
        long red = 0, green = 0, blue = 0;
        int count = 0;
        for (PaneAnswer pane : mPanes.values()) {
            if (pane.parked || pane.tint != tint || pane.dim != paneDim(pane.rect)) continue;
            int flat = plainMean ? pane.meanFlat : pane.flat;
            red += Color.red(flat);
            green += Color.green(flat);
            blue += Color.blue(flat);
            count++;
        }
        count = Math.max(1, count);
        return Color.rgb((int) (red / count), (int) (green / count), (int) (blue / count));
    }

    /**
     * The ground the palette is solved against with the stage on: the worst band end across the
     * panes counted as in {@link #meanPaneVote} — the lightest for pale ink, the darkest for dark.
     */
    @ColorInt
    private int worstPaneGround(@ColorInt int tint, @NonNull Polarity polarity) {
        boolean pale = polarity == Polarity.PALE_INK;
        int worst = Color.TRANSPARENT;
        double worstLuma = 0d;
        for (PaneAnswer pane : mPanes.values()) {
            if (pane.parked || pane.tint != tint || pane.dim != paneDim(pane.rect)) continue;
            if (pane.evenOutPolarity != polarity) continue;
            double luma = com.google.android.material.color.utilities.ColorUtils.lstarFromArgb(pane.flat);
            if (Color.alpha(worst) == 0 || (pale ? luma > worstLuma : luma < worstLuma)) {
                worst = pane.flat;
                worstLuma = luma;
            }
        }
        return Color.alpha(worst) == 0 ? meanPaneVote(tint, true) : worst;
    }

    private static boolean samePolicy(@Nullable EvenOutPolicy a, @Nullable EvenOutPolicy b) {
        return a == null ? b == null : a.sameAs(b);
    }

    /** The polarity the band was last mapped on, or null before the first measured pane. */
    @Nullable private Polarity mBandPolarity;

    /**
     * Whether two policies agree on everything a pane's answer depends on. The pane band's ink
     * does not read {@link EvenOutPolicy#current} (#228), so a scheme arriving after the first
     * pane, which only moves {@code current}, re-measures nothing.
     */
    private static boolean sameStage(@Nullable EvenOutPolicy a, @Nullable EvenOutPolicy b) {
        return a == null ? b == null : a.sameStage(b);
    }

    /** Whether the polarity this pane's matrix was built for is no longer the band's choice. */
    private boolean polarityMoved(@NonNull PaneAnswer pane) {
        if (mEvenOutPolicy == null || !pane.measured || pane.evenOutPolarity == null) return false;
        Polarity band = bandPolarity(null, null, null);
        return band != null && pane.evenOutPolarity != band;
    }

    /** What one ink side would draw on a pane, and how its body text reads there. */
    @VisibleForTesting
    static final class PaneSide {
        @NonNull final Polarity polarity;
        /** The mapping at the stage's strength, and the matrix that draws it. */
        @NonNull final EvenOut.Mapping mapping;
        @NonNull final android.graphics.ColorMatrix matrix;
        /** The band's worst end for this ink as drawn, opaque: what the palette is solved on. */
        @ColorInt final int ground;
        /** {@link EvenOut#shortfall}: whether a band with room can be placed on this side. */
        final double placement;
        /** {@link EvenOut#overshoot} of {@link #ground}: whether the drawn band is on this side. */
        final double overshoot;
        /** The larger of the two, in tone; 0 means this side reaches its limit as drawn. */
        final double shortfall;
        /**
         * The side's most extreme body ink ({@link EvenOut.Ceiling#inkTone}) resolved on
         * {@link #ground} by {@link #resolvePane}, the call the pane's own ink is resolved with.
         */
        @NonNull final OnGlass.Resolution reference;
        /** {@link #reference}'s ratio over its target: 1 or more reads. */
        final double margin;

        PaneSide(@NonNull Polarity polarity, @NonNull EvenOut.Mapping mapping,
                 @NonNull android.graphics.ColorMatrix matrix, @ColorInt int ground,
                 double placement, double overshoot, @NonNull OnGlass.Resolution reference) {
            this.polarity = polarity;
            this.mapping = mapping;
            this.matrix = matrix;
            this.ground = ground;
            this.placement = placement;
            this.overshoot = overshoot;
            this.shortfall = Math.max(placement, overshoot);
            this.reference = reference;
            this.margin = reference.ratio / reference.target;
        }
    }

    /**
     * The terminal pane's ink resolved on {@code flat}: the one call both the pane's reported
     * ratio and each side's {@link PaneSide#reference} go through, so the shortfall the band votes
     * on and the ratio the pane reports are measured the same way.
     */
    @NonNull
    @VisibleForTesting
    static OnGlass.Resolution resolvePane(@ColorInt int flat, @ColorInt int ink, double target,
                                          @ColorInt int dimInk, double largeTarget,
                                          @ColorInt int veilColor, int cap255) {
        return OnGlass.resolveFixedInk(flat, Color.TRANSPARENT, ink, target, dimInk, largeTarget,
            veilColor, cap255);
    }

    /**
     * One ink side of a pane, measured on the ground it would draw (#228): the side's mapping at
     * the stage's strength, its matrix, the band's worst end through matrix, frost, the dim and
     * the tint, and how far that ground misses the side's limit. The shortfall used to be read on
     * the chain before the matrix and its strength, so a side could report room it never drew
     * (dark ink at 1.37:1 against a 4.5 target). Pure.
     */
    @NonNull
    @VisibleForTesting
    static PaneSide paneSide(@NonNull GlassBackdropCache.Lightness lightness,
                             @NonNull EvenOutPolicy policy, @NonNull Polarity side,
                             @ColorInt int dim, @ColorInt int tint, double target,
                             double largeTarget, int cap255) {
        boolean pale = side == Polarity.PALE_INK;
        EvenOut.Ceiling ceiling = pale ? policy.pale : policy.dark;
        EvenOut.Chain chain = compositeChain(lightness.meanColor, dim, tint);
        double placement = EvenOut.shortfall(lightness, ceiling, side, policy.level, chain);
        EvenOut.Mapping mapping = EvenOut.mapThrough(lightness, ceiling, side, policy.level, chain)
            .toward(policy.strengthPercent / 100d);
        android.graphics.ColorMatrix matrix = EvenOutMatrix.of(mapping);
        int ground = EvenOut.worstEnd(bandEnds(mapping, matrix, dim, tint), side);
        double overshoot = EvenOut.overshoot(
            com.google.android.material.color.utilities.ColorUtils.lstarFromArgb(ground),
            ceiling, side);
        int reference = com.google.android.material.color.utilities.Hct.from(0d, 0d,
            ceiling.inkTone).toInt();
        OnGlass.Resolution resolved = resolvePane(ground, reference, target, reference,
            largeTarget, pale ? Color.BLACK : Color.WHITE, cap255);
        return new PaneSide(side, mapping, matrix, ground, placement, overshoot, resolved);
    }

    /**
     * The band's one polarity from every live, measured pane ({@link #decideBand}); a pane being
     * measured ({@code fresh}, with its new sides) replaces any stored answer of that pane, and a
     * pane with no measurement does not vote. Null when nobody votes. Never reads the palette's
     * current ink, so the same panes give the same answer whatever was worn before (#228).
     */
    @Nullable
    private Polarity bandPolarity(@Nullable Object fresh, @Nullable PaneSide freshPale,
                                  @Nullable PaneSide freshDark) {
        double totalPale = 0d, totalDark = 0d;
        double worstPale = 0d, worstDark = 0d;
        double marginPale = Double.POSITIVE_INFINITY, marginDark = Double.POSITIVE_INFINITY;
        boolean any = false;
        if (fresh != null && freshPale != null && freshDark != null) {
            totalPale = worstPale = freshPale.shortfall;
            totalDark = worstDark = freshDark.shortfall;
            marginPale = freshPale.margin;
            marginDark = freshDark.margin;
            any = true;
        }
        for (java.util.Map.Entry<Object, PaneAnswer> e : mPanes.entrySet()) {
            PaneAnswer pane = e.getValue();
            if (pane.parked || (fresh != null && e.getKey().equals(fresh))) continue;
            if (!pane.measured) continue;
            totalPale += pane.shortPale;
            totalDark += pane.shortDark;
            worstPale = Math.max(worstPale, pane.shortPale);
            worstDark = Math.max(worstDark, pane.shortDark);
            marginPale = Math.min(marginPale, pane.marginPale);
            marginDark = Math.min(marginDark, pane.marginDark);
            any = true;
        }
        if (!any) return null;
        if (mForcedPaneInk != null) return mForcedPaneInk;
        return decideBand(worstPale, worstDark, totalPale, totalDark, marginPale, marginDark);
    }

    /**
     * The pane band's ink from its voters' sides: the side every pane reaches as drawn when only
     * one does; when both do, or neither, the one with the least total shortfall; on a tie the
     * one whose body text reads better on the worst pane (the higher {@link PaneSide#margin});
     * pale ink when even that is equal. A function of what is drawn only (#228).
     */
    @NonNull
    @VisibleForTesting
    static Polarity decideBand(double worstPale, double worstDark, double totalPale,
                               double totalDark, double marginPale, double marginDark) {
        boolean paleReaches = worstPale <= 0d;
        boolean darkReaches = worstDark <= 0d;
        if (paleReaches != darkReaches) return paleReaches ? Polarity.PALE_INK : Polarity.DARK_INK;
        if (totalPale != totalDark) {
            return totalPale < totalDark ? Polarity.PALE_INK : Polarity.DARK_INK;
        }
        return marginDark > marginPale ? Polarity.DARK_INK : Polarity.PALE_INK;
    }

    /** Bumped whenever a pane is measured anew or the stage changes; panes poll it to re-dress. */
    private int mEvenOutGeneration;

    /** A cheap token that moves when any pane's even-out matrix may have; see PaneSurfaceStyle. */
    public int evenOutGeneration() {
        return mEvenOutGeneration;
    }

    // ------------------------------------------------------------------ even-out, chrome bands

    /**
     * Whether {@code band} is drawn by a surface with an Opacity of its own (a
     * {@code TermuxAppSharedPreferences.SurfaceSlot}): the dock, the keyboard and the top pane the
     * status strip stands on. Card widgets and the nav strip have none and always take the
     * terminal's even-out.
     */
    static boolean hasOpacitySlot(@Nullable GlassBackdropCache.Band band) {
        if (band == null) return false;
        switch (band) {
            case DOCK:
            case KEYBOARD:
            case STATUS_BAR:
            case WINDOW_BAR:
                return true;
            default:
                return false;
        }
    }

    /**
     * The even-out a chrome band draws with (ADR 0014, wave 2c; decided 2026-10-28), or null for
     * none. {@code terminal} is the terminal pane's stage as the Developer switch and the Contrast
     * level make it, at the terminal Opacity's strength — null while the switch is off, which
     * turns every band off. By default a band copies it: the terminal palette's ceilings and the
     * terminal's strength (the same instance, so a band and the panes are seen to share it). A band
     * whose Opacity does not follow Global ({@code inheritsOpacity} false, a band with a slot only)
     * keeps its own: the ceiling solved from its own body-text target at the Contrast level
     * ({@link EvenOut#ceilingForTarget}), its strength from its own Opacity through
     * {@link #evenOutStrengthPercent}. A strength of 0 is off for that band. Pure.
     */
    @Nullable
    public static EvenOutPolicy bandEvenOutPolicy(@Nullable GlassBackdropCache.Band band,
                                                  boolean inheritsOpacity, int ownOpacityPercent,
                                                  @Nullable EvenOutPolicy terminal) {
        if (terminal == null) return null;
        if (inheritsOpacity || !hasOpacitySlot(band)) {
            return terminal.strengthPercent > 0 ? terminal : null;
        }
        int strength = evenOutStrengthPercent(ownOpacityPercent);
        if (strength <= 0) return null;
        double target = LegibilityLevel.of(terminal.level).target(OnGlass.TARGET_BODY_TEXT);
        return new EvenOutPolicy(terminal.level,
            EvenOut.ceilingForTarget(target, Polarity.PALE_INK),
            EvenOut.ceilingForTarget(target, Polarity.DARK_INK), terminal.current, strength);
    }

    /** One chrome band's even-out as last measured, kept for its rect, the frame and its inputs. */
    private static final class BandEvenOut {
        @NonNull final Rect rect = new Rect();
        int generation = -1;
        boolean measured;
        @Nullable EvenOutPolicy policy;
        int dim;
        int tint;
        @Nullable android.graphics.ColorMatrix matrix;
        /** The side last mapped on; the next measure keeps it while it can still be reached. */
        @Nullable Polarity polarity;
        /** Moves each time {@link #matrix} does, and only then ({@link #bandEvenOutChanges}). */
        int changes;
        /** {@link #rowWallpapers} through {@link #matrix}; scratch, rewritten on every ask. */
        @NonNull final int[] rows = new int[FACE_ROWS];
    }

    @NonNull private final Map<GlassBackdropCache.Band, EvenOutPolicy> mBandEvenOutPolicies =
        new EnumMap<>(GlassBackdropCache.Band.class);
    @NonNull private final Map<GlassBackdropCache.Band, BandEvenOut> mBandEvenOut =
        new EnumMap<>(GlassBackdropCache.Band.class);
    @NonNull private final Rect mTmpEvenOutRect = new Rect();

    /**
     * Sets {@code band}'s even-out ({@link #bandEvenOutPolicy}); null is today's drawing and today's
     * ink exactly. A change re-measures the band on its next ask. Cheap when nothing moved.
     */
    public void setBandEvenOutPolicy(@NonNull GlassBackdropCache.Band band,
                                     @Nullable EvenOutPolicy policy) {
        if (samePolicy(mBandEvenOutPolicies.get(band), policy)) return;
        if (policy == null) mBandEvenOutPolicies.remove(band);
        else mBandEvenOutPolicies.put(band, policy);
        BandEvenOut memo = mBandEvenOut.get(band);
        if (memo != null) {
            memo.measured = false;
            if (policy == null && memo.matrix != null) {
                memo.matrix = null;
                memo.changes++;
                changedEvenOut();
            }
        }
    }

    /**
     * The even-out matrix {@code band}'s glass draws its frame through, ahead of the frost filter
     * ({@link GlassFilters#withEvenOut}), measured on the band's own rect: {@code screenRect} where
     * the drawing site knows it (the dock's backdrop), else the rect the band's content last asked
     * about (the keyboard's host). Null when the band has no even-out, is not measured yet, or its
     * mapping is the identity. Memoised: re-measured only when the rect, the frame, the launcher's
     * dim, the band's tint or the policy moved, so a dress pass that changes nothing costs a few
     * compares. The band's ink is then solved on the same evened ground ({@link #evened}).
     */
    @Nullable
    public android.graphics.ColorMatrix bandEvenOutMatrix(@NonNull GlassBackdropCache.Band band,
                                                          @Nullable Rect screenRect) {
        EvenOutPolicy policy = mBandEvenOutPolicies.get(band);
        if (policy == null) return null;
        readMode();
        Rect root;
        if (screenRect != null) {
            toRootSpace(screenRect, mTmpEvenOutRect);
            root = mTmpEvenOutRect;
        } else {
            Contract contract = mContracts.get(band);
            if (contract == null || !contract.seen) return null;
            root = contract.rect;
        }
        BandEvenOut memo = mBandEvenOut.get(band);
        if (memo == null) {
            memo = new BandEvenOut();
            mBandEvenOut.put(band, memo);
        }
        return measureEvenOut(band, memo, policy, root, glassFor(band), dimHidden(glassFor(band)));
    }

    /**
     * {@link #bandEvenOutMatrix} as {@code band} would measure it under {@code screenRect} standing
     * on {@code pageGround}, another page's ground: the even-out the dock wears at the page a
     * crossing is arriving on, worked out as the crossing begins. Measures past a hold
     * ({@link #holdEvenOut}) and past the crossing's freeze, which is already on by then (a read
     * blocked by it answered null, and the dock blended toward the frost alone: pong r4), and
     * keeps nothing: the band's own matrix, side and inks are untouched. Null as
     * {@link #bandEvenOutMatrix} is.
     */
    @Nullable
    public android.graphics.ColorMatrix bandEvenOutMatrixOver(
            @NonNull GlassBackdropCache.Band band, @NonNull Rect screenRect,
            @ColorInt int pageGround) {
        EvenOutPolicy policy = mBandEvenOutPolicies.get(band);
        if (policy == null) return null;
        readMode();
        toRootSpace(screenRect, mTmpEvenOutRect);
        BandGlass glass = glassFor(band);
        int dim = dimHidden(glass) ? Color.TRANSPARENT : pageGround;
        int tint = OnGlass.withAlpha(baseOf(glass), ChromePolicy.dockGlassBaseAlpha(glass.opacity));
        return mapEvenOut(mBandEvenOut.get(band), policy, mTmpEvenOutRect, dim, tint, true);
    }

    /**
     * A token that moves when {@code band}'s own even-out matrix does, and never for another
     * band's: what a surface that bakes this band's matrix into its glass keys its build on.
     * {@link #evenOutGeneration} moves for every band, so a landing where only the dock was
     * measured again read as a new keyboard glass.
     */
    public int bandEvenOutChanges(@NonNull GlassBackdropCache.Band band) {
        BandEvenOut memo = mBandEvenOut.get(band);
        return memo == null ? 0 : memo.changes;
    }

    /**
     * {@code band} stands on {@link #bandEvenOutMatrixOver}'s answer from here: the even-out its
     * glass wears at the page a crossing arrives on, worked out past the crossing's freeze over
     * {@code pageGround} where the band is laid out, and kept as the band's own matrix. It is kept
     * against the ground under the band now, so the reads until the landing (the travel's hold
     * keeps it too) find it; the settle after the landing measures the band where it rests and
     * moves it only if that differs. Books nothing: the caller builds the glass next. Nothing is
     * kept when the wallpaper there reads nothing.
     */
    public void standBandEvenOutOver(@NonNull GlassBackdropCache.Band band,
                                     @NonNull Rect screenRect, @ColorInt int pageGround) {
        EvenOutPolicy policy = mBandEvenOutPolicies.get(band);
        if (policy == null) return;
        readMode();
        toRootSpace(screenRect, mTmpEvenOutRect);
        BandGlass glass = glassFor(band);
        boolean framed = dimHidden(glass);
        int tint = OnGlass.withAlpha(baseOf(glass), ChromePolicy.dockGlassBaseAlpha(glass.opacity));
        BandEvenOut memo = mBandEvenOut.get(band);
        if (memo == null) {
            memo = new BandEvenOut();
            mBandEvenOut.put(band, memo);
        }
        android.graphics.ColorMatrix matrix = mapEvenOut(memo, policy, mTmpEvenOutRect,
            framed ? Color.TRANSPARENT : pageGround, tint, true);
        Polarity mapped = mMappedPolarity;
        if (mapped == null) return;
        boolean moved = !java.util.Arrays.equals(matrix == null ? null : matrix.getArray(),
            memo.matrix == null ? null : memo.matrix.getArray());
        memo.polarity = mapped;
        memo.rect.set(mTmpEvenOutRect);
        memo.generation = mCache.generation();
        memo.measured = true;
        memo.policy = policy;
        memo.dim = groundDim(framed, dimUnder(band, mTmpEvenOutRect));
        memo.tint = tint;
        memo.matrix = matrix;
        if (moved) memo.changes++;
    }

    /** Whether {@code band} has an even-out to draw through ({@link #setBandEvenOutPolicy}). */
    public boolean hasBandEvenOut(@NonNull GlassBackdropCache.Band band) {
        return mBandEvenOutPolicies.containsKey(band);
    }

    /**
     * {@code band}'s matrix as last measured, measuring nothing: a Glass drag's tick keeps it
     * until the release's pass re-measures. Null while the band has no even-out.
     */
    @Nullable
    public android.graphics.ColorMatrix lastBandEvenOutMatrix(
            @NonNull GlassBackdropCache.Band band) {
        if (!mBandEvenOutPolicies.containsKey(band)) return null;
        BandEvenOut memo = mBandEvenOut.get(band);
        return memo == null ? null : memo.matrix;
    }

    @Nullable
    private android.graphics.ColorMatrix measureEvenOut(@NonNull GlassBackdropCache.Band band,
                                                        @NonNull BandEvenOut memo,
                                                        @NonNull EvenOutPolicy policy,
                                                        @NonNull Rect rootRect,
                                                        @NonNull BandGlass glass, boolean framed) {
        int dim = groundDim(framed, dimUnder(band, rootRect));
        int tint = OnGlass.withAlpha(baseOf(glass), ChromePolicy.dockGlassBaseAlpha(glass.opacity));
        boolean sameDress = memo.measured && memo.tint == tint && samePolicy(memo.policy, policy);
        if (sameDress && memo.generation == mCache.generation() && memo.rect.equals(rootRect)
                && memo.dim == dim) {
            return memo.matrix;
        }
        // Held (holdEvenOut): only the ground under the band moved, as it does every frame the
        // chrome travels over the wallpaper. It keeps the matrix it stands on and is measured once
        // on release. A new dress (tint, policy) still measures: that is a frame the chrome is
        // dressed whole anyway.
        if (mEvenOutHeld && sameDress) {
            mEvenOutHeldMoved = true;
            return memo.matrix;
        }
        android.graphics.ColorMatrix matrix = mapEvenOut(memo, policy, rootRect, dim, tint, false);
        Polarity mapped = mMappedPolarity;
        if (mapped != null) memo.polarity = mapped;
        boolean moved = !java.util.Arrays.equals(matrix == null ? null : matrix.getArray(),
            memo.matrix == null ? null : memo.matrix.getArray());
        memo.rect.set(rootRect);
        memo.generation = mCache.generation();
        memo.measured = mapped != null;
        memo.policy = policy;
        memo.dim = dim;
        memo.tint = tint;
        memo.matrix = matrix;
        if (moved) {
            memo.changes++;
            changedEvenOut();
        }
        return matrix;
    }

    /**
     * The even-out of a band over {@code rootRect} standing on {@code dim} wearing {@code tint},
     * seeded with the side {@code memo} was last mapped on. Writes nothing but
     * {@link #mMappedPolarity}: the side it mapped on, null when the wallpaper there is unread
     * (and the answer null). {@code pastFreeze} reads the wallpaper while a crossing has the
     * cache frozen.
     */
    @Nullable
    private android.graphics.ColorMatrix mapEvenOut(@Nullable BandEvenOut memo,
                                                    @NonNull EvenOutPolicy policy,
                                                    @NonNull Rect rootRect, @ColorInt int dim,
                                                    @ColorInt int tint, boolean pastFreeze) {
        mMappedPolarity = null;
        GlassBackdropCache.Lightness lightness = pastFreeze
            ? mCache.sampleLightnessPastFreeze(rootRect) : mCache.sampleLightnessUncached(rootRect);
        if (lightness == null) return null;
        // As the pane does: the limit is met on the composited ground (frost, dim, the band's
        // base layer at its opacity), and a side the chain cannot reach is not chosen over one
        // it can. One band, one voter; it keeps the side it was mapped on while that reaches.
        EvenOut.Chain chain = compositeChain(lightness.meanColor, dim, tint);
        double shortPale = EvenOut.shortfall(lightness, policy.pale, Polarity.PALE_INK,
            policy.level, chain);
        double shortDark = EvenOut.shortfall(lightness, policy.dark, Polarity.DARK_INK,
            policy.level, chain);
        // The side it was mapped on is kept only while the palette wears the same ink: a band
        // first measured before the scheme loaded must not hold that launch's guess (#228).
        boolean sameInk = memo != null && memo.policy != null
            && memo.policy.current == policy.current;
        Polarity polarity = onePolarity(sameInk && memo.polarity != null ? memo.polarity
            : policy.current, shortPale, shortDark);
        boolean pale = polarity == Polarity.PALE_INK;
        EvenOut.Mapping mapping = EvenOut.mapThrough(lightness,
            pale ? policy.pale : policy.dark, polarity, policy.level, chain);
        mMappedPolarity = polarity;
        return EvenOutMatrix.of(mapping.toward(policy.strengthPercent / 100d));
    }

    /** The side {@link #mapEvenOut} last mapped on; scratch, main thread only. */
    @Nullable private Polarity mMappedPolarity;

    /**
     * A band's polarity on its own: {@code current} when it can reach its limit with room, else the
     * other side when that can, else the side with the smaller shortfall ({@code current} on a
     * tie). {@link #bandPolarity} with one voter.
     */
    @NonNull
    @VisibleForTesting
    static Polarity onePolarity(@NonNull Polarity current, double shortPale, double shortDark) {
        boolean paleCurrent = current == Polarity.PALE_INK;
        double own = paleCurrent ? shortPale : shortDark;
        double other = paleCurrent ? shortDark : shortPale;
        if (own <= 0d) return current;
        Polarity flipped = paleCurrent ? Polarity.DARK_INK : Polarity.PALE_INK;
        if (other <= 0d || other < own) return flipped;
        return current;
    }

    /**
     * Holds every chrome band's even-out (and the nav strip's) on the matrix it was last measured
     * with, while the chrome travels across the seam: each frame of that travel moves the band over
     * new wallpaper, and every re-measure that moved the matrix asked for a whole apply of the
     * chrome in that frame (pong 2026-11-03: 19-28 ms on every drag frame). A band that was never
     * measured, or whose dress changes, is still measured.
     */
    public void holdEvenOut() {
        mEvenOutHeld = true;
    }

    /**
     * Lets a {@link #holdEvenOut} go. Says whether any band was asked for while held from ground
     * other than the one it was measured on, so the caller books the one pass that settles it.
     */
    public boolean releaseEvenOut() {
        boolean moved = mEvenOutHeldMoved;
        mEvenOutHeld = false;
        mEvenOutHeldMoved = false;
        return moved;
    }

    /** Whether {@link #holdEvenOut} is in force. */
    public boolean isEvenOutHeld() {
        return mEvenOutHeld;
    }

    private boolean mEvenOutHeld;
    private boolean mEvenOutHeldMoved;

    /** A band's matrix moved: its frame is re-dressed and its ink re-solved on the next pass. */
    private void changedEvenOut() {
        mEvenOutGeneration++;
        askApply("Ink.askApply.evenOut");
    }

    /**
     * {@code wallpaper}, a sample from under {@code band}, as the band's even-out draws it: what
     * the band's ink is solved on. The sample already carries the frost's arithmetic and the
     * matrix is applied after it rather than before, which moves a band end by at most a few
     * 8-bit steps (the frost is near the identity in lightness). Unchanged while the band has no
     * even-out, and for an unreadable sample.
     */
    @ColorInt
    private int evened(@NonNull GlassBackdropCache.Band band, @ColorInt int wallpaper) {
        if (mBandEvenOutPolicies.isEmpty() || Color.alpha(wallpaper) == 0) return wallpaper;
        if (!mBandEvenOutPolicies.containsKey(band)) return wallpaper;
        BandEvenOut memo = mBandEvenOut.get(band);
        if (memo == null || memo.matrix == null) return wallpaper;
        return EvenOutMatrix.applyTo(memo.matrix, wallpaper);
    }

    /** {@link #rowWallpapers} through {@link #evened}; the cached rows themselves are kept raw. */
    @NonNull
    private int[] evenedRows(@NonNull GlassBackdropCache.Band band, @NonNull int[] rows) {
        if (!mBandEvenOutPolicies.containsKey(band)) return rows;
        BandEvenOut memo = mBandEvenOut.get(band);
        if (memo == null || memo.matrix == null) return rows;
        for (int i = 0; i < rows.length && i < memo.rows.length; i++)
            memo.rows[i] = evened(band, rows[i]);
        return memo.rows;
    }

    /**
     * What frost, the launcher's dim and the pane's tint do to the tone of a pane colour: the mean
     * colour's hue and chroma at {@code tone}, through the frost arithmetic, then
     * {@link OnGlass#backdrop}. Exactly the chain {@link #bandEnds} measures, as a function.
     */
    @NonNull
    @VisibleForTesting
    public static EvenOut.Chain compositeChain(@ColorInt int meanColor, @ColorInt int dim,
                                               @ColorInt int tint) {
        com.google.android.material.color.utilities.Hct mean =
            com.google.android.material.color.utilities.Hct.fromInt(meanColor);
        double hue = mean.getHue();
        double chroma = mean.getChroma();
        return tone -> com.google.android.material.color.utilities.ColorUtils.lstarFromArgb(
            OnGlass.backdrop(frostColor(com.google.android.material.color.utilities.Hct.from(hue,
                chroma, Math.max(0d, Math.min(100d, tone))).toInt()), dim, tint));
    }

    /**
     * The mapped band's two ends as the matrix really draws them: the mean colour's hue and chroma
     * at the p2 and p98 tones, through the matrix, then the frost filter's arithmetic, then the
     * dim and tint as {@link OnGlass#backdrop} lays them. The palette is solved against these, so
     * what is on screen and what is measured cannot drift apart.
     */
    @NonNull
    private static EvenOut.BandEnds bandEnds(@NonNull EvenOut.Mapping mapping,
                                             @Nullable android.graphics.ColorMatrix matrix,
                                             @ColorInt int dim, @ColorInt int tint) {
        com.google.android.material.color.utilities.Hct mean =
            com.google.android.material.color.utilities.Hct.fromInt(mapping.meanColor);
        int low = OnGlass.backdrop(frostColor(EvenOutMatrix.applyTo(matrix,
            com.google.android.material.color.utilities.Hct.from(mean.getHue(), mean.getChroma(),
                mapping.srcLo).toInt())), dim, tint);
        int high = OnGlass.backdrop(frostColor(EvenOutMatrix.applyTo(matrix,
            com.google.android.material.color.utilities.Hct.from(mean.getHue(), mean.getChroma(),
                mapping.srcHi).toInt())), dim, tint);
        return com.google.android.material.color.utilities.ColorUtils.lstarFromArgb(low) <= com.google.android.material.color.utilities.ColorUtils.lstarFromArgb(high)
            ? new EvenOut.BandEnds(low, high) : new EvenOut.BandEnds(high, low);
    }

    /**
     * {@link #meanPaneVote} of each pane's veiled surface rather than its bare glass, weighted by
     * the area each pane covers: moving a divider trades area between panes over the same
     * wallpaper, so it must not move the mean, and a count-weighted mean drifted with it.
     */
    @ColorInt
    private int meanPaneSurface(@ColorInt int tint) {
        int[] surfaces = new int[mPanes.size()];
        long[] areas = new long[mPanes.size()];
        int n = 0;
        for (PaneAnswer pane : mPanes.values()) {
            Rect rect = pane.rect;
            if (pane.parked || pane.tint != tint || pane.dim != paneDim(rect)) continue;
            long area = (long) Math.max(0, rect.width()) * Math.max(0, rect.height());
            if (area == 0) continue;
            surfaces[n] = pane.resolution.surface;
            areas[n] = area;
            n++;
        }
        return areaWeightedMean(surfaces, areas, n);
    }

    /** The mean of {@code colors[0..n)} weighted by {@code areas}; black when nothing counts. */
    @VisibleForTesting
    @ColorInt
    static int areaWeightedMean(@NonNull int[] colors, @NonNull long[] areas, int n) {
        double red = 0, green = 0, blue = 0, total = 0;
        for (int i = 0; i < n; i++) {
            red += (double) Color.red(colors[i]) * areas[i];
            green += (double) Color.green(colors[i]) * areas[i];
            blue += (double) Color.blue(colors[i]) * areas[i];
            total += areas[i];
        }
        if (total == 0) return Color.rgb(0, 0, 0);
        return Color.rgb((int) Math.round(red / total), (int) Math.round(green / total),
            (int) Math.round(blue / total));
    }

    /** The user's legibility control as this answers by it. */
    @NonNull
    public LegibilityLevel legibility() {
        readMode();
        return mLevel;
    }

    /**
     * {@code tier} at the user's legibility level: what a band asking at that tier is really held
     * to. For a caller that measures something on a band itself and must promise what the band
     * promises.
     */
    public double target(double tier) {
        readMode();
        return mLevel.target(tier);
    }

    /**
     * What {@code band} is drawn on before its own glass, from a screen rect — the one-call read
     * for a band with no glass of its own (the A&ndash;Z strip). Mapped into root space exactly as
     * {@link #onGlass} maps it, so the two share one sample instead of taking turns.
     *
     * @see GlassBackdropCache#backdropUnder
     */
    @ColorInt
    public int backdropUnder(@NonNull GlassBackdropCache.Band band, @NonNull Rect screenRect,
                             @ColorInt int dim, @ColorInt int glassTint) {
        readMode();
        toRootSpace(screenRect, mTmpRootRect);
        return mCache.backdropUnder(band, mTmpRootRect, dim, glassTint);
    }

    /**
     * The band's whole answer, from its standing {@link Contract}. Every path — the content asking
     * for its ink, the surface builder asking what to veil with — comes through here, so the two
     * cannot disagree and neither has to run before the other.
     *
     * <p>This is also where the pane's one veil is settled. A pane is drawn once, so the veil it
     * wears is one number, and two bands standing on it ask for two. The answer is the stronger
     * demand — derived here from every co-tenant's own resolution rather than left to whichever of
     * them resolved last — and this band is then resolved again against it, so what comes back is
     * toned on the surface that is really under it and not on the veil it would have bought
     * alone.</p>
     */
    /**
     * The most veil a surface may buy: none (2026-10-10). Every surface, the terminal included, is
     * exactly the glass its Look and sliders say, so the terminal never stands darker than the
     * keyboard; legibility is the ink's job (its polarity here, the terminal palette's Contrast
     * level for the panes), and a user who wants a darker ground raises Darkness.
     */
    static int veilCeiling255(@ColorInt int tint) {
        return 0;
    }

    @NonNull
    private OnGlass.Resolution resolveBand(@NonNull GlassBackdropCache.Band band,
                                           @NonNull Contract contract) {
        OnGlass.Resolution own = resolveAt(band, contract, 0);
        int floor = Color.alpha(own.veil);
        for (GlassBackdropCache.Band other : GlassBackdropCache.Band.values()) {
            if (other == band || paneOf(other) != paneOf(band)) continue;
            Contract co = mContracts.get(other);
            if (co == null || !co.seen) continue;
            floor = Math.max(floor, Color.alpha(resolveAt(other, co, 0).veil));
        }
        OnGlass.Resolution resolved =
            floor == Color.alpha(own.veil) ? own : resolveAt(band, contract, floor);
        if (contract.veil != resolved.veil) {
            contract.veil = resolved.veil;
            // The band's material has to change, and the surface that draws it may already have
            // been built this pass. Ask for an apply before this frame is drawn rather than for a
            // plain render pass: a render pass can decline to run a successor when nothing it
            // tracks went dirty, and a veil dirties none of it — which is how a resolved veil used
            // to be resolved every pass and drawn in none of them.
            askApply("Ink.askApply.veil");
        }
        return resolved;
    }

    /**
     * This band alone, with {@code floorAlpha} of its base colour taken as already drawn: the veil
     * search may ask for more, never for less. A floor of 0 is the band's own unconstrained demand,
     * which is what {@link #resolveBand} compares the co-tenants by.
     */
    @NonNull
    private OnGlass.Resolution resolveAt(@NonNull GlassBackdropCache.Band band,
                                         @NonNull Contract contract, int floorAlpha) {
        Rect screenRect = contract.rect;
        double target = mLevel.target(contract.target);
        if (contract.fixedInk) return resolveFixedAt(band, contract, target);
        BandGlass glass = glassFor(band);
        int baseAlpha = ChromePolicy.dockGlassBaseAlpha(glass.opacity);
        // The colour the base layer is really drawn in: the tint the surface told, accent and all,
        // so no Tint amount can carry a band past the promise unmeasured.
        int baseColor = baseOf(glass);
        // What the band's own glass is laid on, and nothing of the glass itself: the base layer is
        // part of the tint that gets composited over this, so counting it here too would apply it
        // twice and pick the worst row off a band a shade lighter than the one being drawn.
        // Through the band's even-out where it has one: the ink is solved on the ground drawn.
        int wallpaper = evened(band, mCache.wallpaperUnder(band, screenRect));
        int under = OnGlass.backdrop(wallpaper, bandDim(band, screenRect), Color.TRANSPARENT);
        // The band's flat glass: wallpaper, the launcher's dim, the base layer in its tinted
        // colour. No light model, so the polarity vote is the same number whichever ink is
        // asking.
        int flat = OnGlass.composite(OnGlass.withAlpha(baseColor, baseAlpha), under);
        vote(band, flat);
        int ink = polarity() == Polarity.DARK_INK ? contract.darkInk : contract.paleInk;

        int top = GlassLightModel.topSheenAlpha(glass.opacity);
        int mid = GlassLightModel.midSheenAlpha(glass.opacity);
        int foot = GlassLightModel.footAlpha(glass.opacity, glass.withFoot);

        // The row of the band the promise has to be made at depends on the ink, and a resolve can
        // change the ink: over a mid backdrop the seed's own polarity runs out of veil, the ink is
        // re-toned to the other one, and the row that was worst for the seed (the accent sheen, for
        // a pale ink) is no longer the row that is worst for what will be drawn (the black foot,
        // for a dark one). Measured at the seed's row alone the band came out 0.03 short at the
        // foot — a per-pixel promise broken by the one layer that was always able to break it. So
        // the row is re-checked against the ink that came back, and a second pass settles it: that
        // pass measures at the resolved ink's own worst row, and a dark ink's worst row is the
        // foot, which is the extreme of the model.
        float worst = GlassLightModel.worstLightModelStop(ink, under, baseColor, baseAlpha,
            mAccentColor, top, mid, foot, glass.sliceStart, glass.sliceEnd);
        OnGlass.Resolution resolved = resolveAtStop(band, screenRect, worst, under, baseColor,
            baseAlpha, top, mid, foot, ink, target, floorAlpha);
        for (int pass = 0; pass < 2; pass++) {
            float again = GlassLightModel.worstLightModelStop(resolved.ink, under, baseColor,
                baseAlpha, mAccentColor, top, mid, foot, glass.sliceStart, glass.sliceEnd);
            if (again == worst) break;
            worst = again;
            resolved = resolveAtStop(band, screenRect, worst, under, baseColor, baseAlpha, top,
                mid, foot, ink, target, floorAlpha);
        }
        return resolved;
    }

    /**
     * A fixed-ink band ({@link #onFixedInk}) measured on its own glass at the row where the model
     * works hardest against its ink, and veiled toward its own base colour until the ink clears
     * {@code target} on the cap over that. Nothing shares such a pane, so there is no floor, and
     * the ink never moves, so there is no second pass: the row is the ink's own worst.
     */
    @NonNull
    private OnGlass.Resolution resolveFixedAt(@NonNull GlassBackdropCache.Band band,
                                              @NonNull Contract contract, double target) {
        BandGlass glass = glassFor(band);
        int baseAlpha = ChromePolicy.dockGlassBaseAlpha(glass.opacity);
        int baseColor = baseOf(glass);
        // The keyboard's glass is measured on the rect its legends asked about (GlassStack reads
        // the same), so the matrix is current before the face is: the legends are chosen on the
        // evened ground, as the pane's palette is.
        bandEvenOutMatrix(band, null);
        mRowGround = mProbing ? mProbeGround : dimUnder(band, contract.rect);
        int wallpaper = evened(band, mCache.wallpaperUnder(band, contract.rect));
        int under = OnGlass.backdrop(wallpaper, bandDim(band, contract.rect), Color.TRANSPARENT);
        vote(band, OnGlass.composite(OnGlass.withAlpha(baseColor, baseAlpha), under));
        int top = GlassLightModel.topSheenAlpha(glass.opacity);
        int mid = GlassLightModel.midSheenAlpha(glass.opacity);
        int foot = GlassLightModel.footAlpha(glass.opacity, glass.withFoot);
        // Measured row by row, not on the band's mean: a keyboard's bottom row can stand on
        // wallpaper far darker (or paler) than the band's average, and a promise made on the mean
        // is broken there. The veil is bought on the row where the ink reads worst on its cap.
        int[] rows = evenedRows(band, rowWallpapers(band, contract.rect));
        boolean ownCaps = contract.secondCap != contract.cap;
        int ink = contract.darkInk;
        int secondInk = contract.secondInk;
        if (contract.eitherTone) {
            // The tone is the bare face's choice, never the legends drawn last: the margin each
            // pair reaches there, letter and second legend together, with no veil at all.
            double dark = bareMargin(glass, rows, contract.darkInk, contract.secondInk, contract,
                ownCaps, baseColor, baseAlpha, top, mid, foot, target);
            double pale = bareMargin(glass, rows, contract.paleInk, contract.secondPaleInk,
                contract, ownCaps, baseColor, baseAlpha, top, mid, foot, target);
            contract.tone = chooseTone(contract.tone, dark, pale);
            if (contract.tone == TONE_PALE) {
                ink = contract.paleInk;
                secondInk = contract.secondPaleInk;
            }
        }
        int backdrop = worstRowSurface(glass, rows, ink, contract.cap, baseColor,
            baseAlpha, top, mid, foot);
        int secondBackdrop = ownCaps ? worstRowSurface(glass, rows, secondInk,
            contract.secondCap, baseColor, baseAlpha, top, mid, foot) : backdrop;
        OnGlass.Resolution known = contract.fixedAnswer;
        if (known != null && contract.fixedBackdrop == backdrop
                && contract.fixedSecondBackdrop == secondBackdrop
                && contract.fixedVeilColor == baseColor && contract.fixedCap == contract.cap
                && contract.fixedSecondCap == contract.secondCap
                && contract.fixedInkAsked == ink
                && contract.fixedSecondInkAsked == secondInk
                && Double.compare(contract.fixedTarget, target) == 0) {
            return known;
        }
        OnGlass.Resolution resolved;
        if (!ownCaps) {
            resolved = OnGlass.resolveFixedInk(backdrop, contract.cap, ink,
                secondInk, baseColor, target);
        } else {
            OnGlass.Resolution first = OnGlass.resolveFixedInk(backdrop, contract.cap,
                ink, ink, baseColor, target);
            OnGlass.Resolution second = OnGlass.resolveFixedInk(secondBackdrop,
                contract.secondCap, secondInk, secondInk, baseColor, target);
            // One veil for the band: the one the harder of the two legends needs.
            resolved = Color.alpha(second.veil) > Color.alpha(first.veil) ? second : first;
        }
        contract.fixedAnswer = resolved;
        contract.fixedBackdrop = backdrop;
        contract.fixedSecondBackdrop = secondBackdrop;
        contract.fixedVeilColor = baseColor;
        contract.fixedCap = contract.cap;
        contract.fixedSecondCap = contract.secondCap;
        contract.fixedInkAsked = ink;
        contract.fixedSecondInkAsked = secondInk;
        contract.fixedTarget = target;
        return resolved;
    }

    /**
     * The lower of the two legends' margins (contrast over {@code target}) on the bare face: each
     * on its cap over the row where it reads worst, no veil. 1 or more clears both.
     */
    private double bareMargin(@NonNull BandGlass glass, @NonNull int[] rows, @ColorInt int ink,
                              @ColorInt int secondInk, @NonNull Contract contract,
                              boolean ownCaps, @ColorInt int baseColor, int baseAlpha, int top,
                              int mid, int foot, double target) {
        int backdrop = worstRowSurface(glass, rows, ink, contract.cap, baseColor, baseAlpha, top,
            mid, foot);
        int secondBackdrop = ownCaps ? worstRowSurface(glass, rows, secondInk, contract.secondCap,
            baseColor, baseAlpha, top, mid, foot) : backdrop;
        double first = OnGlass.ratio(ink, OnGlass.opaque(OnGlass.composite(contract.cap, backdrop)));
        double second = OnGlass.ratio(secondInk,
            OnGlass.opaque(OnGlass.composite(contract.secondCap, secondBackdrop)));
        return Math.min(first, second) / target;
    }

    /**
     * The tone for bare margins {@code dark} and {@code pale}: the one that clears the floor (1),
     * else the one with the larger margin when both or neither do. A band that has chosen
     * ({@code previous}) keeps its tone unless the other's margin is more than
     * {@link #TONE_HYSTERESIS} times its own.
     */
    static int chooseTone(int previous, double dark, double pale) {
        int fresh;
        if ((dark >= 1d) != (pale >= 1d)) fresh = dark >= 1d ? TONE_DARK : TONE_PALE;
        else fresh = pale > dark ? TONE_PALE : TONE_DARK;
        if (previous == 0 || previous == fresh) return fresh;
        double kept = previous == TONE_DARK ? dark : pale;
        double other = previous == TONE_DARK ? pale : dark;
        return other > kept * TONE_HYSTERESIS ? fresh : previous;
    }

    /**
     * The glass surface under the row of {@code rows} (and the light model's stop within it) where
     * {@code ink} reads worst on {@code cap}: the row a fixed ink's promise has to be made at.
     */
    @ColorInt
    private int worstRowSurface(@NonNull BandGlass glass, @NonNull int[] rows, @ColorInt int ink,
                                @ColorInt int cap, @ColorInt int baseColor, int baseAlpha,
                                int top, int mid, int foot) {
        int worst = 0;
        double worstRatio = Double.MAX_VALUE;
        for (int i = 0; i < rows.length; i++) {
            int rowUnder = OnGlass.backdrop(rows[i], rowDim(glass),
                Color.TRANSPARENT);
            float stop = GlassLightModel.worstLightModelStop(ink, rowUnder, baseColor,
                baseAlpha, mAccentColor, top, mid, foot, rowPosition(glass, i),
                rowPosition(glass, i + 1));
            int surface = GlassLightModel.glassSurfaceAt(stop, rowUnder, baseColor, baseAlpha,
                mAccentColor, top, mid, foot);
            double ratio = OnGlass.ratio(ink, OnGlass.opaque(OnGlass.composite(cap, surface)));
            if (ratio < worstRatio) {
                worstRatio = ratio;
                worst = surface;
            }
        }
        return worst;
    }

    /**
     * The band resolved with its glass measured at one model row: a veil of its own base colour
     * when that moves the surface toward {@code ink} at all, and a moved ink when it does not.
     *
     * <p>{@code floorAlpha} is what the pane is drawn with whatever this band asks — a co-tenant's
     * stronger demand. Nothing here can spend less than that, because less than that is not what
     * is on screen; a band whose own answer was bare is re-toned on the veiled surface instead.</p>
     */
    @NonNull
    private OnGlass.Resolution resolveAtStop(@NonNull GlassBackdropCache.Band band,
                                             @NonNull Rect screenRect, float stop,
                                             @ColorInt int under, @ColorInt int baseColor,
                                             int baseAlpha, int top, int mid, int foot,
                                             @ColorInt int ink, double target, int floorAlpha) {
        // Composed the way the LayerDrawable composes it, layer by layer, so the measurement and
        // the draw cannot round apart.
        int backdrop = GlassLightModel.glassSurfaceAt(stop, under, baseColor, baseAlpha,
            mAccentColor, top, mid, foot);
        // Whichever rung the ladder ends on, a moved ink stays on the chrome's own side of the
        // band: the polarity is one decision for the whole chrome and a single band re-toning
        // across it would undo exactly what that decision is for.
        boolean pale = polarity() == Polarity.PALE_INK;
        if (OnGlass.ratio(ink, OnGlass.opaque(baseColor)) > OnGlass.ratio(ink, backdrop)) {
            OnGlass.Resolution own =
                mCache.resolveOn(band, screenRect, backdrop, ink, ink, baseColor, target, pale,
                    veilCeiling255(OnGlass.withAlpha(baseColor, baseAlpha)));
            if (Color.alpha(own.veil) >= floorAlpha) return own;
            return OnGlass.resolveUnder(backdrop, OnGlass.withAlpha(baseColor, floorAlpha), ink,
                target, pale);
        }
        // Veiling toward this band's own base colour would move the surface the wrong way for the
        // ink the chrome has settled on. Leave the wallpaper alone and move the ink — unless a
        // co-tenant of the same pane has already bought a veil, in which case the wallpaper is not
        // there to be left alone and the ink is toned on what is.
        if (floorAlpha <= 0) return OnGlass.resolveBare(backdrop, ink, target, pale);
        return OnGlass.resolveUnder(backdrop, OnGlass.withAlpha(baseColor, floorAlpha), ink,
            target, pale);
    }

    /**
     * A second ink on a band already resolved by {@link #onGlass}: legible at {@code target} on the
     * surface that band ended up with, without asking for any more veil, and in the chrome's own
     * polarity so it cannot read as the opposite of the label beside it.
     */
    @ColorInt
    public int inkOn(@NonNull OnGlass.Resolution resolved, @ColorInt int darkInk,
                     @ColorInt int paleInk, double target) {
        return inkOn(resolved, resolved.surface, darkInk, paleInk, target);
    }

    /**
     * {@link #inkOn(OnGlass.Resolution, int, int, double)} on a ground of the caller's own.
     *
     * <p>Content that draws a wash between itself and the band — a chip, a pill, a card — stands on
     * the wash, not on the band, and a ratio measured against {@code resolved.surface} is then a
     * ratio nobody sees. Such a caller composes what its content really stands on and passes it as
     * {@code ground}; the band is still what decides the polarity, which is the whole point of
     * coming through here rather than to {@link OnGlass} directly.</p>
     *
     * <p>On a ground of the caller's own the chrome's polarity is a <em>preference</em>, not the
     * mandate it is on the band. The polarity exists so that two things a few hundred pixels apart
     * on the same glass do not read as opposites; something that draws its own container has
     * already said it is not on that glass any more, and a container light enough to invert
     * locally — the session chip is one — has to be allowed its dark label. So the walk runs on the
     * chrome's side first and falls back to the legible answer when no tone on that side can clear
     * the target at all. The contrast floor is never the thing that gives way.</p>
     *
     * @param ground the opaque colour the content is really drawn on, the band's own surface with
     *     whatever the caller draws between
     */
    @ColorInt
    public int inkOn(@NonNull OnGlass.Resolution resolved, @ColorInt int ground,
                     @ColorInt int darkInk, @ColorInt int paleInk, double target) {
        return inkOnGround(ground, darkInk, paleInk, target);
    }

    /**
     * {@link #inkOn(OnGlass.Resolution, int, int, int, double)} for content that draws its own
     * ground and stands on no measured band at all — a float's titlebar, whose readings take
     * their ink by the status bar's rule on the strip's own surface. The chrome's polarity is the
     * preference it is there, and the contrast floor still never gives way.
     */
    @ColorInt
    public int inkOnGround(@ColorInt int ground, @ColorInt int darkInk, @ColorInt int paleInk,
                           double target) {
        boolean pale = polarity() == Polarity.PALE_INK;
        // Asked in the Default level's tiers like every band, held to the user's level.
        target = mLevel.target(target);
        int opaqueGround = OnGlass.opaque(ground);
        // The answer is a function of these five and nothing else, and every chrome pass asks the
        // same questions again for every widget on the bar: remember them rather than re-walk the
        // tones. The polarity is part of the question, so nothing here can go stale.
        InkQuestion question = new InkQuestion(pale, opaqueGround, darkInk, paleInk, target);
        Integer known = mInkAnswers.get(question);
        if (known != null) return known;
        int ink = pale ? paleInk : darkInk;
        int answer = OnGlass.inkOnGround(opaqueGround, ink, ink, target, pale);
        if (OnGlass.ratio(answer, opaqueGround) < target)
            answer = OnGlass.inkOnGround(opaqueGround, darkInk, paleInk, target, null);
        if (mInkAnswers.size() >= MAX_INK_ANSWERS) mInkAnswers.clear();
        mInkAnswers.put(question, answer);
        return answer;
    }

    /** A bar asks a few dozen distinct questions; a new wallpaper or palette asks a new set. */
    static final int MAX_INK_ANSWERS = 64;
    @NonNull private final java.util.Map<InkQuestion, Integer> mInkAnswers = new java.util.HashMap<>();

    /** Number of remembered answers, for tests. */
    int inkAnswerCountForTests() {
        return mInkAnswers.size();
    }

    /** Everything {@link #inkOnGround} answers from. */
    private static final class InkQuestion {
        final boolean pale;
        final int ground;
        final int darkInk;
        final int paleInk;
        final long target;

        InkQuestion(boolean pale, int ground, int darkInk, int paleInk, double target) {
            this.pale = pale;
            this.ground = ground;
            this.darkInk = darkInk;
            this.paleInk = paleInk;
            this.target = Double.doubleToLongBits(target);
        }

        @Override public boolean equals(Object other) {
            if (!(other instanceof InkQuestion)) return false;
            InkQuestion that = (InkQuestion) other;
            return pale == that.pale && ground == that.ground && darkInk == that.darkInk
                && paleInk == that.paleInk && target == that.target;
        }

        @Override public int hashCode() {
            int hash = pale ? 1 : 0;
            hash = hash * 31 + ground;
            hash = hash * 31 + darkInk;
            hash = hash * 31 + paleInk;
            return hash * 31 + Long.hashCode(target);
        }
    }

    /**
     * The band's settled answer, without asking a question of your own — the read every consumer
     * that is <em>not</em> the band's owner should use.
     *
     * <p>A band has one veil, so it can only have one question: {@link #onGlass} records the ink
     * pair and the target its caller asked about, and the veil follows from those. Two consumers
     * calling {@code onGlass} on one band with different ink pairs is therefore two different
     * veils for one strip of glass, and which one it wears comes down to which of them drew last —
     * which is precisely what happened to the status bar, where the stats' own hues and the window
     * chips' neutrals each resolved it. So exactly one consumer per band calls {@link #onGlass},
     * and every other reads this and derives its own ink with
     * {@link #inkOn(OnGlass.Resolution, int, int, int, double)}.</p>
     *
     * <p>Null until the band's owner has asked; a consumer that finds null waits for the next pass
     * rather than resolving the band itself.</p>
     */
    @Nullable
    public OnGlass.Resolution resolution(@NonNull GlassBackdropCache.Band band) {
        readMode();
        Contract contract = mContracts.get(band);
        if (contract == null || !contract.seen) return null;
        return resolveBand(band, contract);
    }

    /** The polarity the whole chrome is drawing in; for a caller that tints an icon to match. */
    @NonNull
    public Polarity polarity() {
        readMode();
        // A probe answers the polarity its page would land with: the votes as they stand, the
        // probed bands' own over their page's ground, decided from the polarity there is now.
        if (mProbing && !mProbeVotes.isEmpty()) {
            Polarity now = mPolarity;
            return decide(now, probedMeanVote());
        }
        if (mVotes.isEmpty()) {
            return mPolarity != null ? mPolarity : Polarity.DARK_INK;
        }
        mPolarity = decide(mPolarity, meanVote(mVotes));
        return mPolarity;
    }

    /** The hysteresis both polarities share: {@code current} holds until the other wins by the margin. */
    @NonNull
    private static Polarity decide(@Nullable Polarity current, @ColorInt int mean) {
        double dark = OnGlass.ratio(Color.BLACK, mean);
        double pale = OnGlass.ratio(Color.WHITE, mean);
        if (current == null) return dark >= pale ? Polarity.DARK_INK : Polarity.PALE_INK;
        if (current == Polarity.DARK_INK && pale > dark * POLARITY_FLIP_MARGIN) return Polarity.PALE_INK;
        if (current == Polarity.PALE_INK && dark > pale * POLARITY_FLIP_MARGIN) return Polarity.DARK_INK;
        return current;
    }

    /** Says whether Home is the page in front, so its votes are kept apart; set once by the activity. */
    public void setFrontHome(@Nullable java.util.function.BooleanSupplier frontHome) {
        mFrontHome = frontHome;
    }

    /** Run once each time Home's own polarity moves, so the widget cards are dressed again. */
    public void setOnWidgetPolarityChanged(@Nullable Runnable listener) {
        mOnWidgetPolarityChanged = listener;
    }

    /**
     * The polarity Home's widget cards wear: Home's own, from the votes cast while Home was in
     * front at rest, so the Terminal's look in a crossing cannot flip them. Before Home has voted
     * it is {@link #polarity()}.
     */
    @NonNull
    public Polarity widgetPolarity() {
        readMode();
        if (mHomeVotes.isEmpty() || mHomePolarity == null) return polarity();
        return mHomePolarity;
    }

    // ------------------------------------------------------------------ for the surface builder

    /**
     * What {@code band}'s glass is, told by the surface that draws it so a measurement can include
     * it. Called from {@link GlassSurfaceFactory}; nothing else needs it.
     */
    void noteBandGlass(@NonNull GlassBackdropCache.Band band, float opacity, boolean withFoot,
                       float sliceStart, float sliceEnd) {
        BandGlass glass = glassFor(band);
        glass.opacity = opacity < 0f ? 0f : (opacity > 1f ? 1f : opacity);
        glass.withFoot = withFoot;
        glass.sliceStart = sliceStart;
        glass.sliceEnd = sliceEnd;
        glass.tinted = false;
    }

    /**
     * {@link #noteBandGlass(GlassBackdropCache.Band, float, boolean, float, float)} with the colour
     * the band's base layer is really drawn in ({@code baseColor}, the tinted one; its alpha is
     * ignored, the opacity says it). It is an input of every answer's search, so the next ask
     * measures what is now drawn.
     *
     * @return whether the band's face moved: its opacity or tinted base differ from what was told
     *     before
     */
    boolean noteBandGlass(@NonNull GlassBackdropCache.Band band, float opacity, boolean withFoot,
                          float sliceStart, float sliceEnd, @ColorInt int baseColor) {
        BandGlass glass = glassFor(band);
        float opacityBefore = glass.opacity;
        boolean tintedBefore = glass.tinted;
        int baseBefore = glass.baseColor;
        noteBandGlass(band, opacity, withFoot, sliceStart, sliceEnd);
        glass.tinted = true;
        glass.baseColor = baseColor;
        return !tintedBefore || Float.compare(opacityBefore, glass.opacity) != 0
            || baseBefore != baseColor;
    }

    /**
     * The blur {@code band}'s glass is drawn at, in dp: its rows ({@link #bandFaces}, the fixed-ink
     * veil) are then read off the wallpaper as blurred at that radius, the frame that band really
     * shows, rather than the status bar's or the dock's. The keyboard is the case: Look › Custom
     * gives it a Glass of its own, and at 20 (7 dp) its bottom row stood on near-black grass while
     * the dock's 25 dp frame, which the rows were read off, had blurred the bright grass above
     * into it, so its legends were chosen dark on a face the screen never showed. Arithmetic
     * only; the frame is the one the band draws, already resident.
     *
     * @return whether the radius moved
     */
    public boolean noteBandBlur(@NonNull GlassBackdropCache.Band band, int blurRadiusDp) {
        BandGlass glass = glassFor(band);
        int radius = Math.max(-1, blurRadiusDp);
        if (glass.blurRadiusDp == radius) return false;
        glass.blurRadiusDp = radius;
        return true;
    }

    /**
     * The opaque face {@code band}'s content stands on, under {@code screenRect}: the wallpaper,
     * the launcher's dim, and the band's base layer in its tinted colour at its opacity
     * ({@link #noteBandGlass}). The same flat glass the band votes with; no light model, so it is
     * one colour whichever ink asks. For content whose ink is chosen on its own face rather than
     * through {@link #onGlass}: the extra keys. Asks nothing and votes nothing.
     */
    @ColorInt
    public int faceUnder(@NonNull GlassBackdropCache.Band band, @NonNull Rect screenRect) {
        readMode();
        toRootSpace(screenRect, mTmpRootRect);
        return flatFace(band, mTmpRootRect);
    }

    /**
     * The face {@code band}'s content would stand on under {@code screenRect} wearing a glass that
     * is not the one the band was told ({@link #noteBandGlass}): {@code opacity} (0..1) of
     * {@code tintBase}, over the wallpaper and the dim. For the page a crossing will arrive on,
     * measured at rest so the crossing only blends it. Reads and tells the band nothing; transparent
     * until the wallpaper under the band has been sampled.
     */
    @ColorInt
    public int faceUnderGlass(@NonNull GlassBackdropCache.Band band, @NonNull Rect screenRect,
                              float opacity, @ColorInt int tintBase) {
        readMode();
        toRootSpace(screenRect, mTmpRootRect);
        return faceUnderGlassOn(band, opacity, tintBase, bandDim(band, mTmpRootRect));
    }

    /**
     * Prototype #283: {@link #faceUnderGlass} over {@code pageGround}, another page's ground, for
     * a band whose glass shows the page's ground: the face the band will show at that page's rest,
     * measured from here, so a crossing toward it lands on the face it drifted to.
     */
    @ColorInt
    public int faceUnderGlass(@NonNull GlassBackdropCache.Band band, @NonNull Rect screenRect,
                              float opacity, @ColorInt int tintBase, @ColorInt int pageGround) {
        readMode();
        toRootSpace(screenRect, mTmpRootRect);
        int dim = dimHidden(glassFor(band)) ? Color.TRANSPARENT : pageGround;
        return faceUnderGlassOn(band, opacity, tintBase, dim);
    }

    @ColorInt
    private int faceUnderGlassOn(@NonNull GlassBackdropCache.Band band, float opacity,
                                 @ColorInt int tintBase, @ColorInt int dim) {
        int wallpaper = mCache.wallpaperUnder(band, mTmpRootRect);
        if (!mCache.hasSample(band)) return Color.TRANSPARENT;
        float clamped = opacity < 0f ? 0f : (opacity > 1f ? 1f : opacity);
        return WallpaperInk.faceOf(evened(band, wallpaper), dim, tintBase, clamped);
    }

    /**
     * {@link #faceUnder} at the rect the band's content last asked about ({@link #onGlass},
     * {@link #onFixedInk}); {@link Color#TRANSPARENT} before it has asked. The keyboard's caps
     * stand on this.
     */
    @ColorInt
    public int bandFace(@NonNull GlassBackdropCache.Band band) {
        readMode();
        Contract contract = mContracts.get(band);
        if (contract == null || !contract.seen) return Color.TRANSPARENT;
        return flatFace(band, contract.rect);
    }

    /**
     * Horizontal rows a fixed-ink band's face is measured in, top to bottom. A keyboard's rows of
     * keys stand on different wallpaper (bright grass under the top row, near-black blades under
     * Ctrl and Alt), and one mean over the whole band passes a legend that the bottom row then
     * cannot show.
     */
    public static final int FACE_ROWS = 4;

    /** One band's wallpaper per row, kept for its rect, its blur and the cache's generation. */
    private static final class RowSamples {
        @NonNull final Rect rect = new Rect();
        @NonNull final int[] wallpaper = new int[FACE_ROWS];
        int generation = -1;
        int blurRadiusDp = -1;
        boolean sampled;
        /**
         * The band noted a radius ({@link #noteBandBlur}) whose frame was not resident, so its
         * rows were read off another frame (a stand-in): {@link #onBlurFrameReady} names the band
         * once that frame lands.
         */
        boolean standIn;
        /** {@link #onBlurFrameReady} has named the band for this stand-in reading already. */
        boolean reported;
    }

    @NonNull private final Map<GlassBackdropCache.Band, RowSamples> mRows =
        new EnumMap<>(GlassBackdropCache.Band.class);
    @NonNull private final Rect mTmpRowRect = new Rect();

    /**
     * A pre-blurred frame has landed ({@link WallpaperBlurCache}'s frame-ready, or a held drag's
     * release). The bands whose rows ({@link #bandFaces}, the fixed-ink veil) were read off a
     * stand-in for want of the frame they noted, and whose frame is now readable: their rows are
     * read again on the next ask, so the caller re-pushes what it chose from them (the keyboard's
     * legends). A Glass edit is the case: the keyboard asks for a radius nothing has baked, its
     * rows are read off the dock's frame meanwhile, and nothing else would re-judge its legends
     * once its own frame is there.
     *
     * <p>Each stand-in reading is named once: a band named here is not named again until its rows
     * have been read afresh and fallen back once more. One probe per such band; nothing per frame
     * and nothing asked of the blur cache, so a re-dress this starts cannot bring itself back.</p>
     *
     * @return the bands to re-judge; empty for none
     */
    @NonNull
    public java.util.Set<GlassBackdropCache.Band> onBlurFrameReady() {
        java.util.Set<GlassBackdropCache.Band> due =
            java.util.EnumSet.noneOf(GlassBackdropCache.Band.class);
        for (Map.Entry<GlassBackdropCache.Band, RowSamples> entry : mRows.entrySet()) {
            RowSamples rows = entry.getValue();
            if (!rows.standIn || rows.reported || rows.blurRadiusDp < 0 || rows.rect.isEmpty())
                continue;
            if (glassFor(entry.getKey()).blurRadiusDp != rows.blurRadiusDp) continue;
            if (Color.alpha(mCache.sampleUncached(rows.rect, rows.blurRadiusDp)) == 0) continue;
            rows.reported = true;
            due.add(entry.getKey());
        }
        if (mOnWallpaperMoved != null) mOnWallpaperMoved.run();
        return due;
    }

    /**
     * The legend tone {@code band} chose on its bare face ({@link #onFixedInkEitherTone}):
     * {@link #TONE_DARK} or {@link #TONE_PALE}, or 0 before it has asked that way. Read after
     * {@link #bandFaces}, which settles it for the faces it returns.
     */
    public int bandTone(@NonNull GlassBackdropCache.Band band) {
        Contract contract = mContracts.get(band);
        return contract == null || !contract.eitherTone ? 0 : contract.tone;
    }

    /**
     * The ink {@code band}'s legends were given on the tone it chose ({@link #bandTone}), or
     * {@link Color#TRANSPARENT} before it has asked that way. What edit mode's legibility meter
     * holds against {@link #bandFaces}.
     */
    @ColorInt
    public int bandInk(@NonNull GlassBackdropCache.Band band) {
        Contract contract = mContracts.get(band);
        if (contract == null || !contract.eitherTone) return Color.TRANSPARENT;
        return contract.tone == TONE_PALE ? contract.paleInk : contract.darkInk;
    }

    /**
     * The opaque face under each of {@link #FACE_ROWS} rows of {@code band}, top to bottom, at the
     * rect its content last asked about ({@link #onFixedInk}): the wallpaper under that row, the
     * launcher's dim, the base layer in its tinted colour at its opacity, the light
     * model at that row, and the veil the band is drawn with over all of it. The keyboard's legends
     * are chosen so they read on every one. Empty before the band has asked. Sampled once per rect
     * and wallpaper generation; the rest is arithmetic on a dress pass, never per frame.
     */
    @NonNull
    public int[] bandFaces(@NonNull GlassBackdropCache.Band band) {
        readMode();
        Contract contract = mContracts.get(band);
        if (contract == null || !contract.seen) return new int[0];
        int veil = resolveBand(band, contract).veil;
        BandGlass glass = glassFor(band);
        mRowGround = dimUnder(band, contract.rect);
        int[] rows = evenedRows(band, rowWallpapers(band, contract.rect));
        return facesOn(glass, veil, rows);
    }

    /** {@link #bandFaces}'s arithmetic for {@code glass} and the veil drawn over it. */
    @NonNull
    private int[] facesOn(@NonNull BandGlass glass, int veil, @NonNull int[] rows) {
        int baseAlpha = ChromePolicy.dockGlassBaseAlpha(glass.opacity);
        int baseColor = baseOf(glass);
        int top = GlassLightModel.topSheenAlpha(glass.opacity);
        int mid = GlassLightModel.midSheenAlpha(glass.opacity);
        int foot = GlassLightModel.footAlpha(glass.opacity, glass.withFoot);
        int[] faces = new int[rows.length];
        for (int i = 0; i < rows.length; i++) {
            int under = OnGlass.backdrop(rows[i], rowDim(glass),
                Color.TRANSPARENT);
            float centre = (rowPosition(glass, i) + rowPosition(glass, i + 1)) / 2f;
            int surface = GlassLightModel.glassSurfaceAt(centre, under, baseColor, baseAlpha,
                mAccentColor, top, mid, foot);
            faces[i] = OnGlass.opaque(OnGlass.composite(veil, surface));
        }
        return faces;
    }

    /**
     * What an either-tone fixed-ink band (the keyboard's legends) would settle on if it wore a
     * glass that is not the one it was told: {@code opacity} (0..1) of {@code tintBase}. The rows,
     * the tone on the bare face and the veil are worked out as {@link #onFixedInkEitherTone} and
     * {@link #bandFaces} work them out, on a copy of the band's glass, so the band, its tone, its
     * veil and its polarity vote are left as they were and nothing redraws. For the page a crossing
     * will arrive on, measured at rest, so the crossing blends and measures nothing.
     *
     * @param facesOut receives {@link #FACE_ROWS} faces
     * @return the tone ({@link #TONE_DARK} or {@link #TONE_PALE}), or 0 when the band has not
     *     asked either-tone yet or its wallpaper is not sampled
     */
    public int probeEitherToneUnderGlass(@NonNull GlassBackdropCache.Band band, float opacity,
                                         @ColorInt int tintBase, @NonNull int[] facesOut) {
        readMode();
        return eitherToneUnderGlass(band, opacity, tintBase, facesOut);
    }

    /**
     * {@link #probeEitherToneUnderGlass(GlassBackdropCache.Band, float, int, int[])} over
     * {@code pageGround}, the page's ground the arriving page's band will stand on (#283: its
     * glass shows the ground beneath it), so a crossing's legends blend toward what the landing
     * measures there. Records nothing, as the probe without a ground.
     */
    public int probeEitherToneUnderGlass(@NonNull GlassBackdropCache.Band band, float opacity,
                                         @ColorInt int tintBase, @NonNull int[] facesOut,
                                         @ColorInt int pageGround) {
        readMode();
        mProbing = true;
        mProbeGround = pageGround;
        mProbeVotes.clear();
        try {
            return eitherToneUnderGlass(band, opacity, tintBase, facesOut);
        } finally {
            mProbing = false;
        }
    }

    private int eitherToneUnderGlass(@NonNull GlassBackdropCache.Band band, float opacity,
                                     @ColorInt int tintBase, @NonNull int[] facesOut) {
        Contract c = mContracts.get(band);
        if (c == null || !c.seen || !c.fixedInk || !c.eitherTone || !mCache.hasSample(band)) return 0;
        BandGlass real = glassFor(band);
        if (!mProbing) mRowGround = dimUnder(band, c.rect);
        BandGlass g = new BandGlass();
        g.opacity = opacity < 0f ? 0f : (opacity > 1f ? 1f : opacity);
        g.withFoot = real.withFoot;
        g.sliceStart = real.sliceStart;
        g.sliceEnd = real.sliceEnd;
        g.tinted = true;
        g.baseColor = tintBase;
        g.blurRadiusDp = real.blurRadiusDp;
        g.framed = real.framed;
        g.groundDrawn = real.groundDrawn;
        double target = mLevel.target(c.target);
        int baseAlpha = ChromePolicy.dockGlassBaseAlpha(g.opacity);
        int baseColor = baseOf(g);
        int top = GlassLightModel.topSheenAlpha(g.opacity);
        int mid = GlassLightModel.midSheenAlpha(g.opacity);
        int foot = GlassLightModel.footAlpha(g.opacity, g.withFoot);
        int[] rows = evenedRows(band, rowWallpapers(band, c.rect));
        boolean ownCaps = c.secondCap != c.cap;
        double dark = bareMargin(g, rows, c.darkInk, c.secondInk, c, ownCaps, baseColor, baseAlpha,
            top, mid, foot, target);
        double pale = bareMargin(g, rows, c.paleInk, c.secondPaleInk, c, ownCaps, baseColor,
            baseAlpha, top, mid, foot, target);
        int tone = chooseTone(0, dark, pale);
        int ink = tone == TONE_PALE ? c.paleInk : c.darkInk;
        int secondInk = tone == TONE_PALE ? c.secondPaleInk : c.secondInk;
        int backdrop = worstRowSurface(g, rows, ink, c.cap, baseColor, baseAlpha, top, mid, foot);
        OnGlass.Resolution resolved;
        if (!ownCaps) {
            resolved = OnGlass.resolveFixedInk(backdrop, c.cap, ink, secondInk, baseColor, target);
        } else {
            int secondBackdrop = worstRowSurface(g, rows, secondInk, c.secondCap, baseColor,
                baseAlpha, top, mid, foot);
            OnGlass.Resolution first = OnGlass.resolveFixedInk(backdrop, c.cap, ink, ink, baseColor,
                target);
            OnGlass.Resolution second = OnGlass.resolveFixedInk(secondBackdrop, c.secondCap,
                secondInk, secondInk, baseColor, target);
            resolved = Color.alpha(second.veil) > Color.alpha(first.veil) ? second : first;
        }
        int[] faces = facesOn(g, resolved.veil, rows);
        for (int i = 0; i < facesOut.length; i++) {
            facesOut[i] = faces[Math.min(i, faces.length - 1)];
        }
        return tone;
    }

    /** Where row edge {@code edge} (0 to {@link #FACE_ROWS}) falls in the band's model slice. */
    private static float rowPosition(@NonNull BandGlass glass, int edge) {
        return glass.sliceStart + (glass.sliceEnd - glass.sliceStart) * edge / (float) FACE_ROWS;
    }

    /**
     * The wallpaper under each row of {@code rootRect}, remembered per band for that rect and the
     * cache's generation. A row that cannot be read yet stands in with the band's whole sample and
     * is asked again next time, as the band's own sample heals.
     */
    @NonNull
    private int[] rowWallpapers(@NonNull GlassBackdropCache.Band band, @NonNull Rect rootRect) {
        RowSamples rows = mRows.get(band);
        if (rows == null) {
            rows = new RowSamples();
            mRows.put(band, rows);
        }
        // Read off the frame the band is drawn at (noteBandBlur) where it said; until that frame
        // is resident, off the default one, and asked again next time.
        int radius = glassFor(band).blurRadiusDp;
        if (rows.sampled && rows.generation == mCache.generation() && rows.rect.equals(rootRect)
                && rows.blurRadiusDp == radius)
            return rows.wallpaper;
        int whole = mCache.wallpaperUnder(band, rootRect);
        boolean all = mCache.hasSample(band);
        boolean standIn = false;
        int height = rootRect.height();
        for (int i = 0; i < FACE_ROWS; i++) {
            mTmpRowRect.set(rootRect.left, rootRect.top + height * i / FACE_ROWS,
                rootRect.right, rootRect.top + height * (i + 1) / FACE_ROWS);
            int read = radius >= 0 ? mCache.sampleUncached(mTmpRowRect, radius)
                : GlassBackdropCache.UNREADABLE;
            if (radius >= 0 && Color.alpha(read) == 0) {
                all = false;
                standIn = true;
                read = mCache.sampleUncached(mTmpRowRect);
            } else if (radius < 0) {
                read = mCache.sampleUncached(mTmpRowRect);
            }
            if (Color.alpha(read) == 0) {
                rows.wallpaper[i] = whole;
                all = false;
            } else {
                rows.wallpaper[i] = read;
            }
        }
        rows.rect.set(rootRect);
        rows.generation = mCache.generation();
        rows.blurRadiusDp = radius;
        rows.sampled = all;
        rows.standIn = standIn;
        rows.reported = false;
        return rows.wallpaper;
    }

    /** {@link #faceUnder} for a rect already in root space. */
    @ColorInt
    private int flatFace(@NonNull GlassBackdropCache.Band band, @NonNull Rect rootRect) {
        BandGlass glass = glassFor(band);
        return WallpaperInk.faceOf(evened(band, mCache.wallpaperUnder(band, rootRect)),
            bandDim(band, rootRect), baseOf(glass),
            glass.opacity);
    }

    /**
     * The veil {@code band}'s pane is drawn with: its own base colour at an alpha, or
     * {@link Color#TRANSPARENT} when everything standing on it reads bare. Drawn over the light
     * model. A pane two bands share answers the same number to both of them.
     */
    @ColorInt
    int bandVeil(@NonNull GlassBackdropCache.Band band) {
        OnGlass.Resolution resolved = resolution(band);
        if (resolved == null) return Color.TRANSPARENT;
        // Derived here and now, not read from something {@link #onGlass} left behind. The surface
        // builder and the band's content run in an order neither of them controls, and a veil
        // handed from one to the other across a pass is a veil that is resolved every frame and
        // drawn in none — which is exactly what a mid-tone wallpaper produced: an ink toned for a
        // veiled band, over a band that was never veiled, at 1.7:1.
        return resolved.veil;
    }

    /**
     * Fills {@code out} with {@code band}'s own rect on screen, and says whether it could.
     *
     * <p>The companion to {@link #onGlass}, and the reason it is here rather than left to each
     * caller: a band is sampled and memoised <em>per rect</em>, so two views on the same band that
     * each pass a rect of their own — a widget passing its own bounds, the strip passing the
     * strip's — would take turns invalidating each other's sample and re-measure on every draw. The
     * content of a band asks the band where it is.</p>
     *
     * <p>Two bands that share a pane get that pane's rect, which is the point: what they are drawn
     * over is one wash of wallpaper, and asking about it twice from two rects would sample it
     * twice and let the two answers drift.</p>
     *
     * <p>False for a band whose view is not inflated or not laid out yet, and for a band the chrome
     * does not own a view for; that caller supplies its own rect and uses it consistently.</p>
     */
    public boolean bandRect(@NonNull GlassBackdropCache.Band band, @NonNull Rect out) {
        int viewId = bandViewId(band);
        if (viewId == 0) return false;
        View view = mSurfaces.findChromeView(viewId);
        if (view == null || view.getWidth() <= 0 || view.getHeight() <= 0) return false;
        view.getLocationOnScreen(mTmpLocation);
        out.set(mTmpLocation[0], mTmpLocation[1],
            mTmpLocation[0] + view.getWidth(), mTmpLocation[1] + view.getHeight());
        return true;
    }

    /** The view each band's glass is drawn by; 0 for a band whose owning phase holds its own. */
    private static int bandViewId(@NonNull GlassBackdropCache.Band band) {
        switch (paneOf(band)) {
            case WINDOW_BAR: return R.id.terminal_window_bar_background;
            default: return 0;
        }
    }

    /**
     * The pane a band's glass is really drawn on. Usually the band itself; where two bands stand on
     * one sheet of glass, the one that owns it.
     *
     * <p>{@link GlassBackdropCache.Band#STATUS_BAR} is the launcher's own status strip — the
     * CPU/RAM/weather widgets, the separator dots, the lens, the sessions chip — and every one of
     * them is laid out inside {@code terminal_window_bar_host}, whose glass is
     * {@code terminal_window_bar_background}. That is the same pane
     * {@link GlassBackdropCache.Band#WINDOW_BAR}'s chips stand on. The band this used to point at,
     * {@code terminal_status_bar_background}, carries no content at all: it is the continuation of
     * that pane's glass through the system status-bar inset. Measuring the strip and veiling the
     * strip put the whole veil where nothing stands and left the content on bare glass — a whitish
     * wash under the system status bar in light mode, a dark one in dark mode, and widgets still
     * under their ratio on the pane below it.</p>
     */
    @NonNull
    private static GlassBackdropCache.Band paneOf(@NonNull GlassBackdropCache.Band band) {
        return band == GlassBackdropCache.Band.STATUS_BAR
            ? GlassBackdropCache.Band.WINDOW_BAR
            : band;
    }

    // ------------------------------------------------------------------ root space

    /**
     * {@code screenRect} in the root container's untransformed space, written to {@code out}:
     * where the band would be on screen if {@code terminal_root_container} carried no scale and no
     * translation. That is the space the wallpaper frame is captured in and the wallpaper backdrop
     * is laid out in, and the backdrop is inside the root, so a scaled root scales its wallpaper
     * with it: the pixels under a band are the ones under its unscaled rect.
     *
     * <p>Identity — and free — while the root is untransformed, which is every moment outside the
     * editor, and whenever the root cannot be found (before inflation, in a test). Rotation is not
     * undone: nothing rotates the root.</p>
     */
    void toRootSpace(@NonNull Rect screenRect, @NonNull Rect out) {
        View root = mSurfaces.findChromeView(R.id.terminal_root_container);
        if (root == null || (root.getScaleX() == 1f && root.getScaleY() == 1f
                && root.getTranslationX() == 0f && root.getTranslationY() == 0f)) {
            out.set(screenRect);
            return;
        }
        GlassAnchor.layoutOriginOnScreen(root, mTmpRootLocation, mTmpRootScratch);
        mapIntoRoot(screenRect, mTmpRootLocation[0], mTmpRootLocation[1], root.getScaleX(),
            root.getScaleY(), root.getPivotX(), root.getPivotY(), root.getTranslationX(),
            root.getTranslationY(), out);
    }

    /**
     * The arithmetic of {@link #toRootSpace}: undoes a view's scale about its pivot and its
     * translation, for a rect measured on screen inside it.
     *
     * <p>A view at laid-out origin {@code O} on screen draws its own point {@code p} at
     * {@code O + pivot + scale * (p - pivot) + translation}. Solving for {@code p} and adding
     * {@code O} back gives the point where the same content sits with the transform gone. A zero
     * scale draws nothing and maps nothing: the rect comes back as it went in.</p>
     *
     * @param originX the root's laid-out left edge on screen, transforms ignored
     * @param originY its laid-out top edge
     */
    @VisibleForTesting
    public static void mapIntoRoot(@NonNull Rect screenRect, float originX, float originY,
                                   float scaleX, float scaleY, float pivotX, float pivotY,
                                   float translationX, float translationY, @NonNull Rect out) {
        if (scaleX == 0f || scaleY == 0f) {
            out.set(screenRect);
            return;
        }
        out.set(
            Math.round(originX + pivotX + (screenRect.left - originX - translationX - pivotX) / scaleX),
            Math.round(originY + pivotY + (screenRect.top - originY - translationY - pivotY) / scaleY),
            Math.round(originX + pivotX + (screenRect.right - originX - translationX - pivotX) / scaleX),
            Math.round(originY + pivotY + (screenRect.bottom - originY - translationY - pivotY) / scaleY));
    }

    // ------------------------------------------------------------------ lifecycle

    /**
     * Drops every sample and every resolution: the wallpaper, the palette or the mode moved. Wired
     * to the same events that clear {@link WallpaperBlurCache}. The polarity deliberately survives
     * — re-sampling the same wallpaper must not be able to flip the chrome.
     */
    public void invalidate() {
        invalidate(true);
    }

    /**
     * {@link #invalidate()}; {@code wallpaper} says why: the wallpaper (or its frames) changed, else
     * the mode did (the theme's colours, the dim, the level: light and dark with them). The glass
     * service's legibility corrections go stale for the same two reasons ({@link #attachLegibility}).
     */
    private void invalidate(boolean wallpaper) {
        if (mLegibility != null) {
            if (wallpaper) mLegibility.onWallpaperChanged();
            else mLegibility.onPaletteChanged();
        }
        mCache.invalidate();
        mVotes.clear();
        mPanes.clear();
        mWidgets.clear();
        mWindows.clear();
        mRaised.clear();
        for (Contract contract : mContracts.values()) {
            contract.veil = Color.TRANSPARENT;
            contract.fixedAnswer = null;
        }
        if (mOnWallpaperMoved != null) mOnWallpaperMoved.run();
    }

    /**
     * Told after every {@link #invalidate} and once a frame of the wallpaper is ready to read: a
     * wallpaper read before may read differently now.
     */
    @Nullable private Runnable mOnWallpaperMoved;

    /** {@code listener} may run inside a draw: it posts whatever it does. */
    public void setOnWallpaperMoved(@Nullable Runnable listener) {
        mOnWallpaperMoved = listener;
    }

    /**
     * Forgets everything that was decided from the chrome as it stood, so the next pass decides
     * from the chrome as it stands now, exactly as the first pass after a launch does. A Style
     * change moves every band, and {@link #invalidate} alone deliberately keeps the polarity: its
     * hysteresis would carry the Floating-era answer back into Docked, and a launch in Docked
     * would not have made it.
     */
    public void resetForRedress() {
        invalidate();
        for (Contract contract : mContracts.values()) contract.tone = 0;
        mPolarity = null;
        mHomeVotes.clear();
        mHomePolarity = null;
        mInkAnswers.clear();
    }

    /** The backing cache, for tests and for a caller that wants the raw backdrop. */
    @NonNull
    @VisibleForTesting
    public GlassBackdropCache backdrops() {
        return mCache;
    }

    // ------------------------------------------------------------------ internals

    /**
     * Re-reads the theme values the whole answer hangs on and invalidates if any moved. Done here,
     * on every call, rather than left to callers: four phases wire views into this and a palette or
     * light/dark change that nobody remembered to report would show as stale ink for a whole
     * session. Three int comparisons is the price.
     *
     * <p>The legibility level is read here for the same reason. A new level asks every band for a
     * new veil, and the targets it scales are part of every memo key, so the invalidate below is
     * only there to drop the veils recorded against the old one.</p>
     */
    /**
     * The ground under {@code rootRect} (page-chrome spec C): the wallpaper dim of whichever page,
     * or both with a seam between, the rect stands on. {@link ChromeRenderer.Surfaces#groundUnder}
     * answers it; {@link #mDimColor} stays the wall-wide dim for answers that have no rect.
     */
    /**
     * The dim a terminal pane's text stands on ({@link #paneStandsOnDim}): none while the panes
     * are glass slabs, whose frame covers the ground strip (ADR 0031 section 4: the Wallpaper dim
     * is everything around the panes, their Opacity is their own); the page's ground under the
     * pane while they have no slab and the strip shows through. One rule at rest and in a
     * crossing, so a pane's even-out does not jump at the landing.
     */
    @ColorInt
    private int paneDim(@NonNull Rect rootRect) {
        return paneStandsOnDim(mSurfaces.paneGlassSlabs(), windowDimUnder(rootRect));
    }

    /** {@link #paneDim}'s rule: a slab's frame hides the page's ground; without one it shows. */
    @ColorInt
    static int paneStandsOnDim(boolean glassSlabs, @ColorInt int pageGround) {
        return groundDim(glassSlabs, pageGround);
    }

    @ColorInt
    private int dimUnder(@NonNull Rect rootRect) {
        return mSurfaces.groundUnder(rootRect);
    }

    /** {@link #dimUnder} under {@code band}'s glass: none of a Workspace's on chrome ({@link #showsChromeGround}). */
    @ColorInt
    private int dimUnder(@NonNull GlassBackdropCache.Band band, @NonNull Rect rootRect) {
        // The band's glass blur: around a bare window, a blurrier frost lays none of its tint.
        int blur = groundBlurDp(band);
        boolean chrome = showsChromeGround(band, mSurfaces.barIsChromeHole(),
            mSurfaces.keyboardIsChromeHole(), mSurfaces.dockIsChromeHole());
        if (band == GlassBackdropCache.Band.KEYBOARD)
            return mSurfaces.keyboardGroundUnder(rootRect, blur, chrome);
        return chrome ? mSurfaces.chromeGroundUnder(rootRect, blur) : mSurfaces.groundUnder(rootRect, blur);
    }

    /**
     * The blur {@code band}'s frost is drawn at, as the ground under it is seen through: the blur
     * its glass noted ({@link #noteBandBlur}), else its surface's own, the bars' for the bands on
     * the bars, the Dock's for the bands on or off it; 0 for a band on no frost of the chrome's.
     */
    private int groundBlurDp(@NonNull GlassBackdropCache.Band band) {
        int noted = glassFor(band).blurRadiusDp;
        if (noted >= 0) return noted;
        switch (band) {
            case STATUS_BAR:
            case WINDOW_BAR:
            case SESSION_CHIP:
                return Math.max(0, mSurfaces.effectiveStatusBarBlurRadiusDp());
            case DOCK:
            case AZ_STRIP:
                return Math.max(0, mSurfaces.effectiveDockBlurRadiusDp());
            default:
                return 0;
        }
    }

    /**
     * Whether {@code band} stands on base chrome's glass that is a hole in the Workspaces' tint
     * ({@link WorkspaceGround#chromeAlpha}): the status bar's content and the window bar, while the
     * bar's glass is ({@code barHole}: the Floating style, its frost up), the keyboard while its
     * card is ({@code keyboardHole}) and the Dock while its card is ({@code dockHole}). Docked,
     * the joined frame shows it whole.
     */
    static boolean showsChromeGround(@NonNull GlassBackdropCache.Band band, boolean barHole,
                                     boolean keyboardHole, boolean dockHole) {
        if (band == GlassBackdropCache.Band.KEYBOARD) return keyboardHole;
        if (band == GlassBackdropCache.Band.DOCK) return dockHole;
        return barHole && (band == GlassBackdropCache.Band.STATUS_BAR
            || band == GlassBackdropCache.Band.WINDOW_BAR);
    }

    /**
     * {@link #dimUnder} as the ground strip draws it, the Workspace windows cut out of the
     * Wallpaper tint: for a pane's own floor and veil, and text straight on the wallpaper, none of
     * which stands on a glass that draws the tint whole.
     */
    @ColorInt
    private int windowDimUnder(@NonNull Rect rootRect) {
        return mSurfaces.windowGroundUnder(rootRect);
    }

    private void readMode() {
        int base = mSurfaces.glassBaseColor();
        int accent = mSurfaces.accentColor();
        int dim = mSurfaces.wallpaperDimColor();
        int hint = mSurfaces.wallpaperHintColor();
        LegibilityLevel level = mSurfaces.legibilityLevel();
        boolean adaptive = mSurfaces.adaptiveLegibility();
        if (mModeRead && base == mBaseColor && accent == mAccentColor && dim == mDimColor
                && hint == mHintColor && level == mLevel && adaptive == mAdaptive) {
            return;
        }
        boolean scopeMoved = mModeRead && adaptive != mAdaptive;
        boolean otherMoved = !mModeRead || base != mBaseColor || accent != mAccentColor
            || dim != mDimColor || hint != mHintColor || level != mLevel;
        // The picture's statistic is of the raw wallpaper: only the scheme (the frames may bake
        // its tint) re-measures it. The dim and the level are applied after it, and the dim may
        // move on a page change, which must cost no new read.
        boolean schemeMoved = !mModeRead || base != mBaseColor || accent != mAccentColor
            || hint != mHintColor;
        mAdaptive = adaptive;
        mBaseColor = base;
        mAccentColor = accent;
        mDimColor = dim;
        mHintColor = hint;
        mLevel = level;
        mModeRead = true;
        // Before anything is measured a band is answered with the wallpaper as the system
        // describes it, else with the mode's nominal glass, which is what the app drew before
        // this round: no flash, and no crash. Without the description, bare text over a light
        // wallpaper kept the dark theme's pale ink (editor-redesign §8).
        mCache.setFallbackWallpaper(WallpaperInk.fallbackWallpaper(base, hint));
        if (schemeMoved) mCache.forgetWholePicture();
        invalidate(!otherMoved);
        if (scopeMoved) {
            // The wallpaper every correction reads from changed (a rect or the whole picture):
            // the panes' and surfaces' answers are stale, and the palette is rebuilt from them.
            mEvenOutGeneration++;
            if (mOnPaneGroundChanged != null) mOnPaneGroundChanged.run();
            if (mOnVeilChanged != null) mOnVeilChanged.run();
        }
    }

    @NonNull
    private Contract contractFor(@NonNull GlassBackdropCache.Band band) {
        Contract contract = mContracts.get(band);
        if (contract == null) {
            contract = new Contract();
            mContracts.put(band, contract);
        }
        return contract;
    }

    private void vote(@NonNull GlassBackdropCache.Band band, @ColorInt int flatGlass) {
        // A probe measures a page that is not in front: its vote is its own, never counted.
        if (mProbing) {
            mProbeVotes.put(band, flatGlass);
            return;
        }
        // A crossing casts no vote: the polarity it began with is the one the page lands with.
        if (mLegibility != null && mLegibility.crossing()) return;
        if (mFrontHome != null && mFrontHome.getAsBoolean()) {
            mHomeVotes.put(band, flatGlass);
            Polarity home = decide(mHomePolarity, meanVote(mHomeVotes));
            if (home != mHomePolarity) {
                mHomePolarity = home;
                if (mOnWidgetPolarityChanged != null) mOnWidgetPolarityChanged.run();
            }
        }
        Integer previous = mVotes.put(band, flatGlass);
        if (previous != null && previous == flatGlass) return;
        // A new or moved vote can move the mean past the hysteresis band. Nothing is recomputed
        // here — polarity() reads the votes — but the chrome drawn before the change has to be
        // redrawn, and that is the same pass a veil change asks for.
        if (previous == null && mVotes.size() > 1) askApply("Ink.askApply.vote");
    }

    @ColorInt
    private static int meanVote(@NonNull Map<GlassBackdropCache.Band, Integer> votes) {
        long red = 0, green = 0, blue = 0;
        for (Integer vote : votes.values()) {
            red += Color.red(vote);
            green += Color.green(vote);
            blue += Color.blue(vote);
        }
        int count = Math.max(1, votes.size());
        return Color.rgb((int) (red / count), (int) (green / count), (int) (blue / count));
    }

    /** Keyed by the pane, not by the band: co-tenants are drawn by one surface and share its glass. */
    @NonNull
    private BandGlass glassFor(@NonNull GlassBackdropCache.Band band) {
        GlassBackdropCache.Band pane = paneOf(band);
        BandGlass glass = mGlass.get(pane);
        if (glass == null) {
            glass = new BandGlass();
            glass.groundDrawn = GlassGround.drawsGround(pane);
            mGlass.put(pane, glass);
        }
        return glass;
    }

    // ------------------------------------------------------------------ the sampler

    /**
     * Reads the wallpaper under a band off the shared pre-blurred frame
     * {@link WallpaperFrostPainter} already cuts the glass bands from, so the pixels are paid for
     * once for both jobs and nothing here ever starts a decode: a radius that is not already
     * resident answers {@link GlassBackdropCache#UNREADABLE} and the band heals itself on a later
     * frame, which is exactly what the cache's re-ask is for.
     *
     * <p>Two hazards the frame carries, both handled rather than hoped about:</p>
     * <ul>
     *   <li><b>{@link Bitmap.Config#HARDWARE}.</b> {@code getPixel} throws on one. A frame straight
     *       off a wallpaper decode can be hardware-backed (only the radius-0 path can return the
     *       captured bitmap untouched; every blurred frame is {@code ARGB_8888} out of
     *       {@code createScaledBitmap}). Copying a full-screen frame to software would cost ~10&nbsp;MB
     *       and a main-thread copy, so instead the band's region alone is drawn into a
     *       {@link GlassBackdropCache#SAMPLE_GRID}&sup2; software bitmap — 1&nbsp;KB — and averaged
     *       from that. The scale-down does the averaging in the process. Everything is wrapped so a
     *       config this misses still answers {@code UNREADABLE} instead of throwing.</li>
     *   <li><b>The frost filter.</b> The crop is drawn through
     *       {@link GlassFilters#frost()} — saturation 1.30, contrast 1.06, &minus;6 offset — so a
     *       sample taken from the bitmap is taken before it. Modelled here rather than ignored: it
     *       is one colour, not a bitmap, so the same matrix costs nine multiplies. Ignoring it would
     *       have biased every measurement, and in the direction that matters: on the reporting
     *       device's own mid-dark glass the filter darkens by a few RGB units, so an unmodelled
     *       sample would report the band as lighter than the user sees it.</li>
     * </ul>
     *
     * <p>{@code screenRect} arrives in root space ({@link #toRootSpace}), which is the space the
     * frame rect is captured in, so the crop below is the same with the root scaled or not.</p>
     */
    @ColorInt
    private int sampleWallpaper(@NonNull Rect screenRect, int blurRadiusDp) {
        if (mLegibility != null) mLegibility.noteSample();
        try {
            Bitmap frame = blurRadiusDp == DEFAULT_FRAME ? residentFrame()
                : residentFrame(blurRadiusDp);
            if (frame == null || frame.isRecycled()) return GlassBackdropCache.UNREADABLE;
            Rect frameRect = mBlurCache.frameRectRef();
            if (frameRect.isEmpty()) return GlassBackdropCache.UNREADABLE;
            LegibilityScope.frameRegion(screenRect, frameRect, frame.getWidth(), frame.getHeight(),
                mTmpSampleRect);
            int grid = LegibilityScope.gridFor(screenRect, frameRect);
            int raw = HardwareFrame.readable(frame) != null
                ? GlassBackdropCache.sampleBitmapRegion(frame, mTmpSampleRect, grid)
                : sampleThroughSoftwareCopy(frame, mTmpSampleRect, grid);
            if (Color.alpha(raw) == 0) return GlassBackdropCache.UNREADABLE;
            // The program colours the raw frame as it draws it (#321): measure what it shows.
            if (mBlurCache.glassColourOnDraw() && mBlurCache.radiusDpOf(frame) > 0) {
                raw = glassColour(raw);
            }
            return frostColor(raw);
        } catch (Throwable ignored) {
            // A Sampler never throws: a band that cannot be read is a band that keeps the mode's
            // nominal glass and asks again next frame.
            return GlassBackdropCache.UNREADABLE;
        }
    }

    /**
     * {@link #sampleWallpaper(Rect, int)}'s sibling for the even-out stage: the lightness
     * percentiles and mean colour of the same frame at the same rect, read before the frost
     * filter because the even-out matrix is composed ahead of it. Null when unreadable.
     */
    @Nullable
    private GlassBackdropCache.Lightness sampleWallpaperLightness(@NonNull Rect screenRect) {
        if (mLegibility != null) mLegibility.noteSample();
        try {
            Bitmap frame = residentFrame();
            if (frame == null || frame.isRecycled()) return null;
            Rect frameRect = mBlurCache.frameRectRef();
            if (frameRect.isEmpty()) return null;
            Rect region = mTmpLightnessRegion;
            LegibilityScope.frameRegion(screenRect, frameRect, frame.getWidth(), frame.getHeight(),
                region);
            int grid = LegibilityScope.gridFor(screenRect, frameRect);
            if (HardwareFrame.readable(frame) != null) {
                return GlassBackdropCache.sampleBitmapLightness(frame, region, grid);
            }
            int left = Math.max(0, region.left);
            int top = Math.max(0, region.top);
            int right = Math.min(frame.getWidth(), region.right);
            int bottom = Math.min(frame.getHeight(), region.bottom);
            if (right <= left || bottom <= top) return null;
            int width = Math.min(grid, right - left);
            int height = Math.min(grid, bottom - top);
            Bitmap scratch = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888);
            try {
                android.graphics.Canvas canvas = new android.graphics.Canvas(scratch);
                canvas.drawBitmap(frame, new Rect(left, top, right, bottom),
                    new Rect(0, 0, width, height),
                    new android.graphics.Paint(android.graphics.Paint.FILTER_BITMAP_FLAG));
                return GlassBackdropCache.sampleBitmapLightness(scratch,
                    new Rect(0, 0, width, height), grid);
            } finally {
                scratch.recycle();
            }
        } catch (Throwable ignored) {
            return null;
        }
    }

    /**
     * A pre-blurred frame already in the cache, or null. Never asks for one that is not resident:
     * a sample is worth no decode, and the band self-heals.
     */
    /** {@link #sampleWallpaper(Rect, int)}'s radius for the default frame ({@link #residentFrame()}). */
    private static final int DEFAULT_FRAME = -1;

    /** The glass's colour matrix as last built, and what it was built for; see {@link #glassColour}. */
    @NonNull private GlassColour mColour = GlassColour.NONE;

    /**
     * {@code color} through the colour the glass program applies (Vibrancy, the frame tint),
     * as the frame used to carry it baked. The matrix is rebuilt only when the colour moves.
     */
    @ColorInt
    private int glassColour(@ColorInt int color) {
        int vibrancy = mBlurCache.glassVibrancyPercent();
        int tint = mBlurCache.glassFrameTint();
        if (!mColour.is(vibrancy, tint)) mColour = GlassColour.of(vibrancy, tint);
        return GlassVibrancy.apply(mColour.matrix(), color);
    }

    /** The frame blurred at {@code blurRadiusDp} if it is resident, or null; never asks for one. */
    @Nullable
    private Bitmap residentFrame(int blurRadiusDp) {
        if (blurRadiusDp < 0 || !mBlurCache.hasRadius(blurRadiusDp)) return null;
        View wallpaperFrame = mSurfaces.findChromeView(R.id.activity_termux_root_view);
        if (wallpaperFrame == null) return null;
        return mBlurCache.obtain(blurRadiusDp, wallpaperFrame);
    }

    /** {@link #residentFrame(int)} at the status bar's radius, else the dock's, else the sharp frame. */
    @Nullable
    private Bitmap residentFrame() {
        View wallpaperFrame = mSurfaces.findChromeView(R.id.activity_termux_root_view);
        if (wallpaperFrame == null) return null;
        int statusRadius = mSurfaces.effectiveStatusBarBlurRadiusDp();
        int dockRadius = mSurfaces.effectiveDockBlurRadiusDp();
        for (int radius : new int[] {statusRadius, dockRadius, 0}) {
            if (radius >= 0 && mBlurCache.hasRadius(radius)) {
                return mBlurCache.obtain(radius, wallpaperFrame);
            }
        }
        return null;
    }

    /** True when {@code config} can be read with {@code getPixel}; {@code HARDWARE} cannot. */
    @VisibleForTesting
    public static boolean readableInSoftware(@Nullable Bitmap.Config config) {
        return config != null && config != Bitmap.Config.HARDWARE;
    }

    /**
     * The mean of {@code region} of a bitmap that cannot be read directly: the region is drawn,
     * scaled, into a small software bitmap and averaged from there.
     */
    @ColorInt
    private static int sampleThroughSoftwareCopy(@NonNull Bitmap source, @NonNull Rect region,
                                                 int grid) {
        int left = Math.max(0, region.left);
        int top = Math.max(0, region.top);
        int right = Math.min(source.getWidth(), region.right);
        int bottom = Math.min(source.getHeight(), region.bottom);
        if (right <= left || bottom <= top) return GlassBackdropCache.UNREADABLE;
        int width = Math.min(grid, right - left);
        int height = Math.min(grid, bottom - top);
        Bitmap scratch = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888);
        try {
            android.graphics.Canvas canvas = new android.graphics.Canvas(scratch);
            android.graphics.Paint paint = new android.graphics.Paint(
                android.graphics.Paint.FILTER_BITMAP_FLAG);
            canvas.drawBitmap(source, new Rect(left, top, right, bottom),
                new Rect(0, 0, width, height), paint);
            int[] pixels = new int[width * height];
            scratch.getPixels(pixels, 0, width, 0, 0, width, height);
            return GlassBackdropCache.averageColor(pixels, 0, pixels.length);
        } finally {
            scratch.recycle();
        }
    }

    /**
     * {@link GlassFilters#frost()} applied to a single colour: the same saturation boost and
     * contrast deepen the backdrop is drawn through, as arithmetic rather than as a
     * {@code ColorMatrixColorFilter}, so a measurement matches what is on screen.
     *
     * <p>{@code ColorMatrix.setSaturation} is the standard luminance-weighted matrix (0.213, 0.715,
     * 0.072) and the vibrancy pass that is {@code postConcat}ed onto it is diagonal, so the whole
     * filter is one saturation blend followed by {@code c * channel + t}.</p>
     */
    @ColorInt
    @VisibleForTesting
    public static int frostColor(@ColorInt int color) {
        final float saturation = 1.30f;
        final float contrast = 1.06f;
        final float offset = -6f;
        float red = Color.red(color);
        float green = Color.green(color);
        float blue = Color.blue(color);
        float luma = 0.213f * red + 0.715f * green + 0.072f * blue;
        float invSat = 1f - saturation;
        float outRed = luma * invSat + red * saturation;
        float outGreen = luma * invSat + green * saturation;
        float outBlue = luma * invSat + blue * saturation;
        return Color.rgb(
            clampChannel(outRed * contrast + offset),
            clampChannel(outGreen * contrast + offset),
            clampChannel(outBlue * contrast + offset));
    }

    private static int clampChannel(float value) {
        int rounded = Math.round(value);
        return rounded < 0 ? 0 : (rounded > 255 ? 255 : rounded);
    }
}
