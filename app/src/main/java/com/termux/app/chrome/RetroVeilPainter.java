package com.termux.app.chrome;

import android.graphics.Bitmap;
import android.graphics.BitmapShader;
import android.graphics.BlendMode;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RuntimeShader;
import android.graphics.Shader;
import android.os.Build;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.RequiresApi;

import com.termux.app.terminal.PaneRetroStyle;
import com.termux.app.terminal.RetroVeil;
import com.termux.shared.logger.Logger;

import java.util.Arrays;

/**
 * Draws the terminal effect's screen-wide layer ({@link RetroVeil}) over a rect: for the Workspace
 * ({@link RetroVeilView}) and for the edit card's samples of it. The programs are compiled at the
 * first draw and kept.
 */
public final class RetroVeilPainter {

    private static final String LOG_TAG = "RetroVeilPainter";

    /** The stored wallpaper under the window's clear pixels, {@link #setBehind}; null for none. */
    @Nullable private Bitmap mFrame;
    @NonNull private final float[] mAim = {1f, 1f, 0f, 0f};
    /** Rects in the canvas's px where something other than the wallpaper stands behind. */
    @NonNull private float[] mOther = new float[0];
    private int mOtherCount;

    /**
     * What stands behind the window: {@code frame}, a stored copy of the wallpaper aimed by
     * {@code aim} ({@link SharedFrameDrawable#aim}), but for the first {@code count} rects of
     * {@code other} (left, top, right, bottom), where a surface does. Null for not known, which
     * lets go of the frame at once: a veil out of sight draws no more to do it.
     */
    void setBehind(@Nullable Bitmap frame, @NonNull float[] aim, @NonNull float[] other, int count) {
        mFrame = frame;
        System.arraycopy(aim, 0, mAim, 0, 4);
        if (mOther.length < count * 4) mOther = new float[count * 4];
        System.arraycopy(other, 0, mOther, 0, count * 4);
        mOtherCount = count;
        if (frame == null && mPrograms != null
            && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) ((Api33) mPrograms).forget();
    }

    /** The programs ({@code Api33}), kept as Object off API 33; null until first drawn. */
    @Nullable private Object mPrograms;
    private boolean mFailed;

    /** Whether the programs would not run here: from then on nothing is drawn. */
    public boolean failed() {
        return mFailed;
    }

    /** The layer for {@code style} at {@code amount}, let in by {@code share}, over the rect. */
    public void draw(@NonNull Canvas canvas, float left, float top, float right, float bottom,
                     @NonNull PaneRetroStyle style, float density, float amount, float share) {
        if (mFailed || Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return;
        // A software canvas refuses the programs: a capture goes without, and the screen keeps them.
        if (!canvas.isHardwareAccelerated()) return;
        try {
            if (mPrograms == null) mPrograms = new Api33();
            ((Api33) mPrograms).draw(canvas, left, top, right, bottom, style,
                RetroVeil.periodPx(style, density), amount, share, this);
        } catch (RuntimeException e) {
            mFailed = true;
            Logger.logError(LOG_TAG, "screen veil failed, not drawn: " + e);
        }
    }

    @RequiresApi(Build.VERSION_CODES.TIRAMISU)
    private static final class Api33 {
        @NonNull private final RuntimeShader mBehind = new RuntimeShader(RetroVeil.BEHIND_AGSL);
        @NonNull private final RuntimeShader mVeil = new RuntimeShader(RetroVeil.VEIL_AGSL);
        @NonNull private final Paint mBehindPaint = new Paint();
        @NonNull private final Paint mVeilPaint = new Paint();
        @NonNull private final Shader mTone = new LinearGradient(0f, 0f, 1f, 0f,
            tone(), tone(), Shader.TileMode.CLAMP);
        /** What the tiles were made for ({@link #retile}): a style's id and colour, and the sizes. */
        @Nullable private PaneRetroStyle mTileStyle;
        @NonNull private float[] mTileTint = new float[0];
        private int mTilePeriod;
        private float mTileAmount;
        @Nullable private Bitmap mShown;
        @Nullable private Shader mPicture;

        Api33() {
            mBehindPaint.setBlendMode(BlendMode.DST_OVER);
            mVeilPaint.setBlendMode(BlendMode.MODULATE);
        }

        void draw(@NonNull Canvas canvas, float left, float top, float right, float bottom,
                  @NonNull PaneRetroStyle style, float period, float amount, float share,
                  @NonNull RetroVeilPainter behind) {
            Bitmap frame = behind.mFrame;
            if (frame != null && frame.isRecycled()) frame = null;
            if (frame != mShown) {
                mShown = frame;
                mPicture = frame == null ? null
                    : new BitmapShader(frame, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);
            }
            retile(style, Math.round(period), amount);
            int save = canvas.save();
            for (int i = 0; mPicture != null && i < behind.mOtherCount; i++) {
                canvas.clipOutRect(behind.mOther[4 * i], behind.mOther[4 * i + 1],
                    behind.mOther[4 * i + 2], behind.mOther[4 * i + 3]);
            }
            aim(mPicture, behind.mAim);
            lay(mBehind, mBehindPaint, canvas, left, top, right, bottom, share);
            canvas.restoreToCount(save);
            if (mPicture != null && behind.mOtherCount > 0) {
                aim(null, behind.mAim);
                for (int i = 0; i < behind.mOtherCount; i++) {
                    lay(mBehind, mBehindPaint, canvas, Math.max(left, behind.mOther[4 * i]),
                        Math.max(top, behind.mOther[4 * i + 1]),
                        Math.min(right, behind.mOther[4 * i + 2]),
                        Math.min(bottom, behind.mOther[4 * i + 3]), share);
                }
            }
            lay(mVeil, mVeilPaint, canvas, left, top, right, bottom, share);
        }

        /** The pattern's tiles, made again only for another look: a few dozen pixels each. */
        private void retile(@NonNull PaneRetroStyle style, int period, float amount) {
            // Material's phosphor moves with the theme under one style.
            float[] tint = style.tint();
            if (style == mTileStyle && period == mTilePeriod && amount == mTileAmount
                && Arrays.equals(tint, mTileTint)) return;
            mTileStyle = style;
            mTileTint = tint;
            mTilePeriod = period;
            mTileAmount = amount;
            mVeil.setInputBuffer("uTile", tile(style, period, amount, false));
            mBehind.setInputBuffer("uTile", tile(style, period, amount, true));
            mBehind.setFloatUniform("uScreenTint", tint[0], tint[1], tint[2],
                RetroVeil.tintAmount(style));
        }

        /** Smooth, so a shell scaled by the editor keeps even lines; at its own size exact. */
        @NonNull
        private static BitmapShader tile(@NonNull PaneRetroStyle style, int period, float amount,
                                         boolean gapsOnly) {
            Bitmap pixels = Bitmap.createBitmap(RetroVeil.tile(style, period, amount, gapsOnly),
                period, period, Bitmap.Config.ARGB_8888);
            BitmapShader tile = new BitmapShader(pixels, Shader.TileMode.REPEAT, Shader.TileMode.REPEAT);
            tile.setFilterMode(BitmapShader.FILTER_MODE_LINEAR);
            return tile;
        }

        void forget() {
            mShown = null;
            mPicture = null;
            mBehind.setInputShader("uWallpaper", mTone);
        }

        private static int tone() {
            int tone = Math.round(RetroVeil.BEHIND_TONE * 255f);
            return Color.rgb(tone, tone, tone);
        }

        private void aim(@Nullable Shader picture, @NonNull float[] aim) {
            mBehind.setInputShader("uWallpaper", picture == null ? mTone : picture);
            mBehind.setFloatUniform("uAim", aim[0], aim[1], aim[2], aim[3]);
            mBehind.setFloatUniform("uKnown", picture == null ? 0f : 1f);
        }

        private static void lay(@NonNull RuntimeShader shader, @NonNull Paint paint,
                                @NonNull Canvas canvas, float left, float top, float right,
                                float bottom, float share) {
            shader.setFloatUniform("uShare", share);
            paint.setShader(shader);
            canvas.drawRect(left, top, right, bottom, paint);
        }
    }
}
