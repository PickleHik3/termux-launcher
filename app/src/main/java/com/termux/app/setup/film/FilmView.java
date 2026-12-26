package com.termux.app.setup.film;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Path;
import android.graphics.Typeface;
import android.view.View;
import android.view.animation.AnimationUtils;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.google.android.material.color.MaterialColors;
import com.termux.app.AnimationSpeed;
import com.termux.app.ReducedMotion;
import com.termux.shared.logger.Logger;

/**
 * Plays one {@link Film} in a rounded frame, as large as its room allows. It draws only while it is
 * told to play and is on screen; a phone that asks for calm gets one still picture.
 */
@SuppressLint("ViewConstructor")
public final class FilmView extends View {

    private static final String LOG_TAG = "FilmView";
    /** The few letters the films write, in the face the app comes with. */
    private static final String FACE = "fonts/sample/maple-mono.ttf";
    private static final float CORNER = 26f;
    private static final int LEAST_DP = 200;

    /** Hears which of the film's sentences belongs to what is on, and that it has run once through. */
    public interface Watcher {
        void onLine(int at);
        default void onEnd() { }
    }

    @NonNull private final FilmPen mPen;
    @NonNull private final Path mFrame = new Path();
    private final boolean mStill;
    private final boolean mUp;
    @NonNull private Film mFilm;
    @Nullable private Watcher mWatcher;
    private boolean mPlaying;
    /** When the film started, on the animation clock; 0 until its first picture. */
    private long mFrom;
    private int mLine;
    private boolean mEnded;

    /** @param up a finger goes up the screen to reach the terminals, down when the user turned it round */
    public FilmView(@NonNull Context context, @NonNull Film film, boolean up) {
        super(context);
        mFilm = film;
        mUp = up;
        mStill = isStill(context);
        mPen = new FilmPen(new FilmColours(MaterialColors.getColor(this,
            androidx.appcompat.R.attr.colorPrimary, 0xFFA6D9CF)), face(context));
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
    }

    /** Whether films show one picture and do not move. */
    public static boolean isStill(@NonNull Context context) {
        return ReducedMotion.isEnabled(context) || AnimationSpeed.OFF.equals(AnimationSpeed.get(context));
    }

    @Nullable
    private static Typeface face(@NonNull Context context) {
        try {
            return Typeface.createFromAsset(context.getAssets(), FACE);
        } catch (RuntimeException missing) {
            Logger.logStackTraceWithMessage(LOG_TAG, "The films' face could not be read", missing);
            return null;
        }
    }

    public void setWatcher(@Nullable Watcher watcher) {
        mWatcher = watcher;
    }

    /** Puts {@code film} on, from its start. */
    public void show(@NonNull Film film) {
        mFilm = film;
        restart();
    }

    /** Plays from the start, or from where it stopped with {@link #stop}. */
    public void play() {
        mPlaying = true;
        invalidate();
    }

    public void stop() {
        mPlaying = false;
        restart();
    }

    private void restart() {
        mFrom = 0L;
        mLine = 0;
        mEnded = false;
        invalidate();
    }

    @Override
    protected void onMeasure(int widthSpec, int heightSpec) {
        int width = MeasureSpec.getSize(widthSpec);
        int least = Math.round(LEAST_DP * getResources().getDisplayMetrics().density);
        setMeasuredDimension(width, resolveSize(least, heightSpec));
    }

    @Override
    protected void onDraw(@NonNull Canvas canvas) {
        float scale = Math.min(getWidth() / FilmPen.W, getHeight() / FilmPen.H);
        if (scale <= 0f) return;
        float t = now();
        canvas.save();
        canvas.translate((getWidth() - FilmPen.W * scale) / 2f, (getHeight() - FilmPen.H * scale) / 2f);
        canvas.scale(scale, scale);
        mFrame.rewind();
        mFrame.addRoundRect(0f, 0f, FilmPen.W, FilmPen.H, CORNER, CORNER, Path.Direction.CW);
        canvas.clipPath(mFrame);
        mPen.canvas = canvas;
        mPen.alpha = 1f;
        mFilm.scene.draw(mPen, t, mUp);
        mPen.canvas = null;
        canvas.restore();
        if (mPlaying && !mStill) postInvalidateOnAnimation();
    }

    /** The moment to draw, telling the watcher what it means. */
    private float now() {
        if (mStill) return mFilm.still;
        if (!mPlaying) return 0f;
        long clock = AnimationUtils.currentAnimationTimeMillis();
        if (mFrom == 0L) mFrom = clock;
        float run = (clock - mFrom) / 1000f, t = run % mFilm.length;
        Watcher watcher = mWatcher;
        if (watcher == null) return t;
        int line = mFilm.lineAt(t);
        if (line != mLine) {
            mLine = line;
            post(() -> watcher.onLine(line));
        }
        if (run >= mFilm.length && !mEnded) {
            mEnded = true;
            post(watcher::onEnd);
        }
        return t;
    }
}
