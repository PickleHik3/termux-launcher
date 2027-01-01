package com.termux.app.controlbar;

import android.animation.ValueAnimator;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.RenderNode;
import android.graphics.Shader;
import android.os.Build;
import android.text.TextDirectionHeuristics;
import android.text.TextPaint;
import android.view.View;
import android.view.ViewParent;
import android.view.animation.AnimationUtils;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.RequiresApi;
import androidx.core.graphics.ColorUtils;

import com.termux.app.ReducedMotion;
import com.termux.app.statusbar.TopPaneMediaState;
import com.termux.app.window.FrameBeat;

/**
 * Now playing on one line: the cover, a title that scrolls when it is longer than its room, and,
 * when asked for, the sound's bars behind both ({@link MediaTitleLayout}). The one thing in the bar
 * that moves on its own, which the developer allowed (2026-12-27), so it asks for as little as it can:
 *
 * <ul><li>it is drawn into a node of its own, so a frame records this item and nothing else of the bar;
 * <li>30 frames a second and none while the title rests; the sound's own beat is drawn with the
 * title's frame when there is one;
 * <li>nothing at all while it is out of sight, nothing plays, the title fits, in lazy mode, or with
 * Android's animations off.</ul>
 *
 * <p>While the card with the cover is open the cover and the bars leave and the title takes their room.
 */
final class MediaTitleItem {

    /** Draws the cover, or the note without one, in a circle's box. */
    interface Cover {
        void draw(@NonNull Canvas canvas, @NonNull RectF box, @NonNull TopPaneMediaState state);
    }

    /** The bars' opacity over the pill, of 255: 26%. */
    private static final int BARS_ALPHA = 66;
    /** How long the cover and the bars take to leave and come back, ms. */
    private static final long OPEN_MS = 200L;
    /** How long a title takes to give way to another, or to go back to its start, ms; and when it has gone. */
    private static final long SWAP_MS = 320L;
    private static final float SWAPPED_AT = 0.4f;
    /** The most characters of a title drawn: past this nobody waits for the rest. */
    private static final int MOST_CHARS = 300;

    @NonNull private final View mHost;
    @NonNull private final BarDrawKit mKit;
    @NonNull private final Cover mCover;
    @NonNull private final MediaTitleLayout mLayout = new MediaTitleLayout();
    @NonNull private final TextPaint mText = new TextPaint(Paint.ANTI_ALIAS_FLAG | Paint.SUBPIXEL_TEXT_FLAG);
    @NonNull private final Paint.FontMetrics mMetrics = new Paint.FontMetrics();
    @NonNull private final Paint mBar = new Paint(Paint.ANTI_ALIAS_FLAG);
    @NonNull private final RectF mScratch = new RectF();

    /** What the bar asked to be drawn, as last asked. */
    @NonNull private final RectF mPill = new RectF();
    @Nullable private TopPaneMediaState mState;
    private boolean mWantsBars;

    /** The title as drawn, how long it is and whether it reads from the right; and the one that takes its place. */
    @NonNull private String mTitle = "";
    private float mTitlePx;
    private boolean mFromRight;
    private float mMeasuredSize;
    /** When the title last came to rest at its start; the time while it does not go. */
    private long mRestedAt;
    /** Whether the title goes round, and where it was when it was stopped. */
    private boolean mGoing;
    private float mHeldAt;
    @NonNull private final Ramp mSwap = new Ramp(1f);
    @NonNull private String mNextTitle = "";

    @NonNull private final Ramp mOpen = new Ramp(0f);
    @NonNull private final Ramp mBars = new Ramp(0f);
    @NonNull private final float[] mLevels = new float[MediaBars.COUNT];

    /** The bar is on screen, and the phone lets things move. */
    private boolean mVisible;
    private boolean mStill;
    private boolean mCardOpen;
    /** Whether the bar's last draw held the item. */
    private boolean mStands;
    private boolean mAsked;
    private boolean mListening;

    /** The item's own node (Android 10 on), whether the bar's last draw used it, and whether it holds a drawing. */
    @Nullable private Object mNode;
    private boolean mNodeDrawn;
    @NonNull private final FrameBeat mBeat = new FrameBeat(this::onFrame);
    @NonNull private final SoundLevels.Listener mSound = this::onLevels;

    /** The fades at the title's ends, a shader for each step the start's comes in by, and what they were made for. */
    @NonNull private final Shader[] mFades = new Shader[MediaTitleLayout.FADE_STEPS + 1];
    private float mFadeFrom;
    private float mFadeTo;
    private int mFadeInk;
    private boolean mFadeFromRight;

    MediaTitleItem(@NonNull View host, @NonNull BarDrawKit kit, @NonNull Cover cover) {
        mHost = host;
        mKit = kit;
        mCover = cover;
    }

    // ---- what the bar tells it --------------------------------------------------------------------

    /** The bar came on screen or left it: what may move is read again, and nothing moves while it is gone. */
    void setVisible(boolean visible) {
        mVisible = visible;
        if (visible) {
            mStill = !ValueAnimator.areAnimatorsEnabled() || ReducedMotion.isEnabled(mHost.getContext())
                || StatusMediaPanel.lazyMode(mHost.getContext());
        } else {
            // Whatever was on its way has arrived by the time anyone sees it.
            mOpen.land();
            mBars.land();
            mSwap.land();
            if (!mNextTitle.isEmpty()) show(mNextTitle);
        }
        settle();
        if (visible && mStands) mHost.invalidate();
    }

    /** The card with the cover, the title and the bars opened or closed. */
    void setCardOpen(boolean open) {
        if (mCardOpen == open) return;
        mCardOpen = open;
        long now = AnimationUtils.currentAnimationTimeMillis();
        mOpen.to(open ? 1f : 0f, now, moves() ? OPEN_MS : 0L);
        if (!mStands) return;
        settle();
        redraw();
    }

    /** The bar starts a draw; {@link #endDraw} then knows whether the item was in it. */
    void beginDraw() {
        mAsked = false;
    }

    void endDraw() {
        if (mAsked == mStands) return;
        mStands = mAsked;
        if (!mStands) {
            mState = null;
            mTitle = "";
            mNextTitle = "";
            mSwap.land();
            mNodeDrawn = false;
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && mNode != null) Node.clear(mNode);
        }
        settle();
    }

    // ---- drawing ----------------------------------------------------------------------------------

    /**
     * Draws the item in {@code pill} as part of the bar's own draw.
     * {@code apart}: into its node, which it then redraws alone; else straight into {@code canvas}.
     */
    void draw(@NonNull Canvas canvas, @NonNull RectF pill, @NonNull TopPaneMediaState state, boolean bars,
              boolean apart) {
        long now = AnimationUtils.currentAnimationTimeMillis();
        mAsked = true;
        mPill.set(pill);
        mWantsBars = bars;
        boolean plays = mState != null && mState.playing;
        mState = state.withoutArt();
        String title = titleOf(state);
        float size = mKit.sp(BarType.READING_SP);
        if (size != mMeasuredSize || mText.getTypeface() != mKit.readingFace) {
            mMeasuredSize = size;
            mText.setTypeface(mKit.readingFace);
            mText.setTextSize(size);
            mTitlePx = mText.measureText(mTitle);
        }
        if (mTitle.isEmpty() || !moves()) {
            mSwap.land();
            mNextTitle = "";
            if (!title.equals(mTitle)) show(title);
        } else if (!title.equals(mNextTitle.isEmpty() ? mTitle : mNextTitle)) {
            swapTo(title, now);
        } else if (plays && !state.playing && mGoing && goneAt(now) > 0f) {
            // Paused halfway: the title stops there, and its start comes back to be read.
            swapTo(title, now);
        }
        mStands = true;
        settle();
        boolean node = apart && Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && canvas.isHardwareAccelerated();
        mNodeDrawn = node;
        if (node) {
            if (mNode == null) mNode = Node.make();
            Node.record(mNode, this, now);
            Node.draw(mNode, canvas);
        } else {
            paint(canvas, now);
        }
    }

    /** The item as the bar last drew it, straight into {@code canvas}; nothing when the bar held none. */
    void drawAgain(@NonNull Canvas canvas) {
        if (mStands) paint(canvas, AnimationUtils.currentAnimationTimeMillis());
    }

    /** The item as a picture of itself: the cover and the title at its start, with nothing kept. */
    static void drawStill(@NonNull Canvas canvas, @NonNull RectF pill, @NonNull TopPaneMediaState state,
                          @NonNull BarDrawKit kit, @NonNull View host, @NonNull Cover cover) {
        MediaTitleItem still = new MediaTitleItem(host, kit, cover);
        still.mPill.set(pill);
        still.mState = state;
        still.mText.setTypeface(kit.readingFace);
        still.mText.setTextSize(kit.sp(BarType.READING_SP));
        still.show(titleOf(state));
        still.paint(canvas, 0L);
    }

    /** "Title · Artist", or whichever of them there is, or the app's name. */
    @NonNull
    static String titleOf(@NonNull TopPaneMediaState state) {
        String title = state.title.trim();
        String artist = state.artist.trim();
        String whole = title.isEmpty() ? artist.isEmpty() ? state.appLabel : artist
            : artist.isEmpty() ? title : title + " \u00B7 " + artist;
        whole = whole.replace('\n', ' ').replace('\r', ' ');
        if (whole.length() <= MOST_CHARS) return whole;
        int end = Character.isHighSurrogate(whole.charAt(MOST_CHARS - 1)) ? MOST_CHARS - 1 : MOST_CHARS;
        return whole.substring(0, end);
    }

    private void paint(@NonNull Canvas canvas, long now) {
        TopPaneMediaState state = mState;
        if (state == null) return;
        float open = mOpen.at(now);
        mLayout.place(mPill, mKit.density, open);
        boolean alone = mLayout.title.isEmpty();
        float seen = alone ? 1f : 1f - open;
        float bars = mBars.at(now) * (1f - open);
        if (bars > 0f) paintBars(canvas, bars);
        if (seen >= 1f) {
            mCover.draw(canvas, mLayout.art, state);
        } else if (seen > 0f) {
            RectF art = mLayout.art;
            int layer = canvas.saveLayerAlpha(art.left - 1f, art.top - 1f, art.right + 1f, art.bottom + 1f,
                Math.round(255f * seen));
            mCover.draw(canvas, art, state);
            canvas.restoreToCount(layer);
        }
        if (!alone) paintTitle(canvas, now);
    }

    private void paintBars(@NonNull Canvas canvas, float seen) {
        RectF room = mLayout.bars;
        float rest = Math.min(room.height(), MediaTitleLayout.BAR_REST_DP * mKit.density);
        mBar.setColor(ColorUtils.setAlphaComponent(mKit.ink, Math.round(BARS_ALPHA * seen)));
        float x = room.left;
        for (int i = 0; i < mLayout.barCount; i++) {
            float level = MediaTitleLayout.barLevel(mLevels, i, mLayout.barCount);
            float half = (rest + (room.height() - rest) * level) / 2f;
            float radius = Math.min(mLayout.barWidth / 2f, half);
            mScratch.set(x, room.centerY() - half, x + mLayout.barWidth, room.centerY() + half);
            canvas.drawRoundRect(mScratch, radius, radius, mBar);
            x += mLayout.barStep;
        }
    }

    private void paintTitle(@NonNull Canvas canvas, long now) {
        if (mTitle.isEmpty()) return;
        RectF room = mLayout.title;
        float density = mKit.screenDensity;
        float round = MediaTitleLayout.roundPx(mTitlePx, density);
        boolean longer = mTitlePx > room.width();
        float gone = longer ? goneAt(now) : 0f;
        float swap = mSwap.at(now);
        float seen = swap >= 1f ? 1f : swap < SWAPPED_AT ? 1f - swap / SWAPPED_AT : (swap - SWAPPED_AT) / (1f - SWAPPED_AT);
        mText.setColor(mKit.ink);
        mText.setShader(longer ? fade(room, MediaTitleLayout.fadeStep(gone, round, density)) : null);
        mText.setAlpha(Math.round(255f * seen));
        mText.getFontMetrics(mMetrics);
        float base = room.centerY() - (mMetrics.ascent + mMetrics.descent) / 2f;
        int saved = canvas.save();
        canvas.clipRect(room);
        float x = mFromRight ? room.right - mTitlePx + gone : room.left - gone;
        canvas.drawText(mTitle, x, base, mText);
        // Its start comes in behind its end.
        if (gone > 0f && round - gone < room.width()) canvas.drawText(mTitle, mFromRight ? x - round : x + round, base, mText);
        canvas.restoreToCount(saved);
        mText.setShader(null);
    }

    /** The fades over {@code room}'s ends with the one at the title's start {@code step} in, kept for the next pass. */
    @NonNull
    private Shader fade(@NonNull RectF room, int step) {
        int ink = ColorUtils.setAlphaComponent(mKit.ink, 255);
        if (mFadeFrom != room.left || mFadeTo != room.right || mFadeInk != ink || mFadeFromRight != mFromRight) {
            java.util.Arrays.fill(mFades, null);
            mFadeFrom = room.left;
            mFadeTo = room.right;
            mFadeInk = ink;
            mFadeFromRight = mFromRight;
        }
        Shader fade = mFades[step];
        if (fade == null) {
            float edge = Math.min(0.3f, MediaTitleLayout.FADE_DP * mKit.screenDensity / Math.max(1f, room.width()));
            int out = ColorUtils.setAlphaComponent(ink, 0);
            int start = ColorUtils.setAlphaComponent(ink, 255 - 255 * step / MediaTitleLayout.FADE_STEPS);
            fade = mFades[step] = new LinearGradient(room.left, 0f, room.right, 0f,
                new int[] {mFromRight ? out : start, ink, ink, mFromRight ? start : out},
                new float[] {0f, edge, 1f - edge, 1f}, Shader.TileMode.CLAMP);
        }
        return fade;
    }

    // ---- the title --------------------------------------------------------------------------------

    private void show(@NonNull String title) {
        mTitle = title;
        mNextTitle = "";
        mTitlePx = mText.measureText(title);
        mFromRight = TextDirectionHeuristics.FIRSTSTRONG_LTR.isRtl(title, 0, title.length());
        mRestedAt = AnimationUtils.currentAnimationTimeMillis();
        mHeldAt = 0f;
    }

    /** The title fades out where it stands and {@code next} comes in at its start; the same one does too. */
    private void swapTo(@NonNull String next, long now) {
        float gone = goneAt(now);
        mNextTitle = next;
        // Already past the halfway mark of another: that one is shown, and goes the same way.
        if (!mSwap.moving(now) || mSwap.at(now) >= SWAPPED_AT) {
            mHeldAt = gone;
            mSwap.from(0f);
            mSwap.to(1f, now, SWAP_MS);
        }
    }

    /** How far the title has gone round, px. */
    private float goneAt(long now) {
        if (mSwap.moving(now) && mSwap.at(now) < SWAPPED_AT) return mHeldAt;
        if (!mGoing) return 0f;
        return MediaTitleLayout.gonePx(now - mRestedAt, MediaTitleLayout.roundPx(mTitlePx, mKit.screenDensity),
            mKit.screenDensity);
    }

    // ---- moving -----------------------------------------------------------------------------------

    private boolean moves() {
        return mVisible && !mStill;
    }

    private void onLevels(@NonNull float[] levels) {
        System.arraycopy(levels, 0, mLevels, 0, mLevels.length);
        // With the title going its next frame draws them; else they ask for one.
        if (!mBeat.isBooked() || resting(AnimationUtils.currentAnimationTimeMillis())) redraw();
    }

    private boolean resting(long now) {
        return !mGoing || (goneAt(now) == 0f && !mSwap.moving(now) && !mOpen.moving(now) && !mBars.moving(now));
    }

    /** Works out what should move now, and books, listens or stops accordingly. */
    private void settle() {
        long now = AnimationUtils.currentAnimationTimeMillis();
        TopPaneMediaState state = mState;
        boolean live = moves() && mStands && state != null && state.playing;
        boolean sounds = live && mWantsBars && !mCardOpen && SoundLevels.allowed(mHost.getContext());
        mBars.to(sounds ? 1f : 0f, now, moves() ? OPEN_MS : 0L);
        if (sounds != mListening) {
            mListening = sounds;
            if (sounds) SoundLevels.listen(mHost.getContext(), mSound, false);
            else SoundLevels.stop(mSound);
        }
        mLayout.place(mPill, mKit.density, mCardOpen ? 1f : 0f);
        boolean going = live && !mLayout.title.isEmpty() && mTitlePx > mLayout.title.width();
        if (going != mGoing) {
            mGoing = going;
            mRestedAt = now;
        }
        book(now);
    }

    /** Books the next frame that differs from this one; none when nothing moves. */
    private void book(long now) {
        long in;
        if (!moves() || !mStands) in = -1L;
        else if (mSwap.moving(now) || mOpen.moving(now) || mBars.moving(now)) in = 0L;
        else if (mGoing) {
            in = MediaTitleLayout.nextMs(now - mRestedAt,
                MediaTitleLayout.roundPx(mTitlePx, mKit.screenDensity), mKit.screenDensity);
        } else in = -1L;
        if (in < 0L) mBeat.cancel();
        else mBeat.book(now, in);
    }

    private void onFrame(long now) {
        if (mSwap.at(now) >= SWAPPED_AT && !mNextTitle.isEmpty()) {
            show(mNextTitle);
            settle();
        }
        redraw();
        book(now);
    }

    /** Draws the item again: its node alone, or its part of the bar where it has none. */
    private void redraw() {
        if (!mStands) return;
        ViewParent parent = mHost.getParent();
        if (mNodeDrawn && parent != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            Node.record(mNode, this, AnimationUtils.currentAnimationTimeMillis());
            // A frame for the node alone: the bar's own drawing stands as it was recorded.
            parent.onDescendantInvalidated(mHost, mHost);
        } else {
            mHost.invalidate();
        }
    }

    /** The bar left its window: nothing is booked or heard, and the drawing goes. */
    void release() {
        mVisible = false;
        mStands = false;
        mState = null;
        settle();
        mNodeDrawn = false;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && mNode != null) Node.clear(mNode);
    }

    @androidx.annotation.VisibleForTesting
    boolean booked() {
        return mBeat.isBooked();
    }

    /** A value on its way from one place to another in a straight line. */
    private static final class Ramp {
        private float mFrom;
        private float mTo;
        private long mStart;
        private long mLasts;

        Ramp(float at) {
            mFrom = mTo = at;
        }

        void from(float at) {
            mFrom = mTo = at;
            mLasts = 0L;
        }

        void to(float to, long now, long lasts) {
            if (to == mTo) return;
            mFrom = at(now);
            mTo = to;
            mStart = now;
            mLasts = lasts;
        }

        float at(long now) {
            return moving(now) ? mFrom + (mTo - mFrom) * Math.max(0f, (now - mStart) / (float) mLasts) : mTo;
        }

        boolean moving(long now) {
            return mLasts > 0L && now - mStart < mLasts;
        }

        /** Arrives at once. */
        void land() {
            mFrom = mTo;
            mLasts = 0L;
        }
    }

    /** The item's node, kept out of the class older Androids load. */
    @RequiresApi(Build.VERSION_CODES.Q)
    private static final class Node {

        @NonNull
        static Object make() {
            return new RenderNode("NowPlayingTitle");
        }

        static void record(@Nullable Object held, @NonNull MediaTitleItem item, long now) {
            RenderNode node = (RenderNode) held;
            if (node == null) return;
            int left = (int) Math.floor(item.mPill.left);
            int top = (int) Math.floor(item.mPill.top);
            int right = (int) Math.ceil(item.mPill.right);
            int bottom = (int) Math.ceil(item.mPill.bottom);
            if (right <= left || bottom <= top) return;
            node.setPosition(left, top, right, bottom);
            Canvas canvas = node.beginRecording(right - left, bottom - top);
            try {
                canvas.translate(-left, -top);
                item.paint(canvas, now);
            } finally {
                node.endRecording();
            }
        }

        static void draw(@Nullable Object held, @NonNull Canvas canvas) {
            RenderNode node = (RenderNode) held;
            if (node != null && node.hasDisplayList()) canvas.drawRenderNode(node);
        }

        static void clear(@NonNull Object held) {
            ((RenderNode) held).discardDisplayList();
        }
    }
}
