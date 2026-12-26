package com.termux.app.terminal.inappkeyboard;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;

import androidx.annotation.ColorInt;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.chrome.GroundBands;

/**
 * When the keyboard wears the colours of what it types into: a Linux app's window, wherever its
 * keys go to one. The window's picture is asked for as it takes the focus, so the keyboard rises in
 * its colours already, and followed as it changes only while the keyboard is up. A keyboard that is
 * up passes from one look to the next over {@link #FADE_MS}; one that is down changes at once.
 *
 * <p>The screen under the window comes up in the colour as the keyboard starts to rise, and gives it
 * back once the keyboard is down: while it moves, the window has not taken its new room yet, and
 * what it leaves free shows the window's colour, not the wallpaper.
 *
 * <p>A terminal, Home, the drawer and Overview leave the keyboard its own glass, and so does a
 * keyboard the user coloured themselves.
 */
public final class KeyboardColours {

    static final long FADE_MS = 200L;
    /** Windows whose last colours are kept, for a focus that comes back. */
    private static final int KEPT = 8;

    /** What the rule reads and where its answer goes. */
    public interface Host {
        /** The Linux window the keyboard types into now; 0 for none. */
        long typedWindow();

        /** The equipment the keyboard is part of now ({@code RetroCase}), whose colours it wears before a window's. */
        @Nullable default ScreenColours plastic() {
            return null;
        }

        boolean keyboardShown();

        /** Whether the keyboard stands under the window or is on its way there or back. */
        boolean keyboardStands();

        /** Whether the user gave the keyboard colours of its own, which stay. */
        boolean ownColours();

        /** The keyboard's theme, as stored ({@link ScreenColours#in}). */
        @Nullable String theme();

        boolean animates();

        /** Asks for a picture of window {@code id} (0: of none), and for each change while {@code live}. */
        void follow(long id, boolean live);

        /** The keys go to {@code colours} (null: their own); {@code fades} when {@link #show} steps follow. */
        void wear(@Nullable ScreenColours colours, boolean fades);

        /**
         * One step on the way there, {@code t} from 0 to 1, 1 the last: the card and the screen
         * under the window at {@code bed} and {@code edge}, {@code share} of the way from glass.
         */
        void show(@ColorInt int bed, @ColorInt int edge, float share, float t);

        /** {@link #under} moved. */
        void showUnder();
    }

    @NonNull private final Host mHost;
    @NonNull private final java.util.LinkedHashMap<Long, ScreenColours> mSeen =
        new java.util.LinkedHashMap<Long, ScreenColours>(KEPT, 0.75f, true) {
            @Override protected boolean removeEldestEntry(java.util.Map.Entry<Long, ScreenColours> eldest) {
                return size() > KEPT;
            }
        };
    @Nullable private ScreenColours mWorn;
    /** What is worn, or was last, is the equipment's plastic: it is the keyboard's own, and nothing of it shows under a window. */
    private boolean mPlastic;
    @Nullable private ValueAnimator mFade;
    /** What is on screen now, a fade's step included. */
    @ColorInt private int mBed;
    @ColorInt private int mEdge;
    private float mShare;
    /** {@link #underInk}: the bed at the nearer end of a fade. */
    @ColorInt private int mInk;
    /** How far the screen under the window has come up, and whether it is up or coming. */
    private float mUp;
    private boolean mStands;
    @Nullable private ValueAnimator mRise;

    public KeyboardColours(@NonNull Host host) {
        mHost = host;
    }

    /** The colours the keyboard wears or is on its way to; null for its own glass. */
    @Nullable
    public ScreenColours worn() {
        return mWorn;
    }

    /** How much of the bed's colour the screen under the window wears now, 0 to 1. */
    public float under() {
        return mPlastic ? 0f : mUp * mShare;
    }

    /** Whether the colour is there, on its way in or out: from the moment the keyboard starts up. */
    public boolean underShows() {
        return (mStands && mWorn != null && !mPlastic) || under() > 0f;
    }

    /**
     * The same where the window stood until it made room for the keyboard, and stands again once it
     * is down: whole at once, but for a colour that goes while the keyboard stays.
     */
    public float underLeft() {
        return mPlastic ? 0f : mWorn == null ? mShare : 1f;
    }

    /**
     * The colour what stands on the screen under the window takes its ink from; 0 while that is
     * still, or again, the glass there. It turns once in a fade, halfway.
     */
    @ColorInt
    public int underInk() {
        boolean stands = !mPlastic && mUp >= 0.5f && (mFade == null ? mWorn != null : mShare >= 0.5f);
        return stands ? mInk : 0;
    }

    /** The focus, the keyboard or its theme changed: compares, and does nothing when nothing did. */
    public void sync() {
        rise();
        boolean own = mHost.ownColours();
        ScreenColours plastic = own ? null : mHost.plastic();
        if (plastic != null) {
            mPlastic = true;
            mHost.follow(0L, false);
            wear(plastic);
            return;
        }
        long id = own ? 0L : mHost.typedWindow();
        mHost.follow(id, id != 0L && mHost.keyboardShown());
        ScreenColours seen = id == 0L ? null : mSeen.get(id);
        // A window not seen yet: the keyboard waits as it is for the picture asked for just now.
        if (id != 0L && !mSeen.containsKey(id)) return;
        wear(seen == null ? null : seen.in(mHost.theme()));
    }

    /** Window {@code id}'s picture came; one with nothing in it for a window that cannot be read, whose keyboard keeps its glass. */
    public void pictureChanged(long id, int width, int height, @NonNull int[] argb) {
        ScreenColours before = mSeen.get(id);
        ScreenColours colours = ScreenColours.of(width, height, argb, before);
        if (colours == null ? before == null : !colours.looksLike(before)) mSeen.put(id, colours);
        if (id == mHost.typedWindow()) sync();
    }

    /** Window {@code id} is gone, and its colours with it: another may take its number. */
    public void forget(long id) {
        mSeen.remove(id);
    }

    private void rise() {
        boolean stands = mHost.keyboardStands();
        if (stands == mStands) return;
        mStands = stands;
        ValueAnimator running = mRise;
        mRise = null;
        if (running != null) running.cancel();
        float to = stands ? 1f : 0f;
        if (mShare == 0f || !mHost.animates()) {
            up(to);
            return;
        }
        ValueAnimator rise = ValueAnimator.ofFloat(mUp, to);
        rise.setDuration(FADE_MS);
        rise.addUpdateListener(a -> {
            if (mRise == a) up((float) a.getAnimatedValue());
        });
        mRise = rise;
        rise.start();
        mHost.showUnder();
    }

    private void up(float up) {
        mUp = up;
        mHost.showUnder();
    }

    private void wear(@Nullable ScreenColours next) {
        if (next == mWorn || (next != null && next.looksLike(mWorn))) return;
        mWorn = next;
        if (next != null) mPlastic = next.keyFootDp > 0f;
        ValueAnimator running = mFade;
        mFade = null;
        if (running != null) running.cancel();
        boolean fades = mHost.keyboardShown() && mHost.animates();
        mHost.wear(next, fades);
        float shareTo = next == null ? 0f : 1f;
        // From glass the bed comes in its own colour, and to glass it goes in the one it had.
        int bedTo = next == null ? mBed : next.bedLaid();
        int edgeTo = next == null ? mEdge : next.edge;
        float shareFrom = mShare;
        int bedFrom = shareFrom > 0f ? mBed : bedTo;
        int edgeFrom = shareFrom > 0f ? mEdge : edgeTo;
        int inkFrom = shareFrom > 0f ? mInk : bedTo;
        if (!fades) {
            mInk = bedTo;
            show(bedTo, edgeTo, shareTo, 1f);
            return;
        }
        ValueAnimator fade = ValueAnimator.ofFloat(0f, 1f);
        fade.setDuration(FADE_MS);
        fade.addUpdateListener(a -> {
            if (mFade != a) return;
            float t = (float) a.getAnimatedValue();
            mInk = t < 0.5f ? inkFrom : bedTo;
            if (t < 1f) show(GroundBands.lerp(bedFrom, bedTo, t), GroundBands.lerp(edgeFrom, edgeTo, t),
                shareFrom + (shareTo - shareFrom) * t, t);
        });
        fade.addListener(new AnimatorListenerAdapter() {
            @Override public void onAnimationEnd(Animator animation) {
                if (mFade != animation) return;
                mFade = null;
                mInk = bedTo;
                show(bedTo, edgeTo, shareTo, 1f);
            }
        });
        mFade = fade;
        fade.start();
    }

    private void show(@ColorInt int bed, @ColorInt int edge, float share, float t) {
        mBed = bed;
        mEdge = edge;
        mShare = share;
        mHost.show(bed, edge, share, t);
    }
}
