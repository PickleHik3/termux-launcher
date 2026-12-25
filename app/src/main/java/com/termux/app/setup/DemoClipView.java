package com.termux.app.setup;

import android.content.Context;
import android.content.res.AssetFileDescriptor;
import android.graphics.Outline;
import android.graphics.SurfaceTexture;
import android.media.MediaPlayer;
import android.view.Gravity;
import android.view.Surface;
import android.view.TextureView;
import android.view.View;
import android.view.ViewOutlineProvider;
import android.widget.FrameLayout;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.shared.logger.Logger;

import java.io.IOException;

/**
 * Plays one recorded clip from the app's assets, fitted inside its own bounds and centred: a
 * scene of the first launch, and the demos inside the setup cards' rows. Silent and looping unless told
 * otherwise. It holds a decoder only between {@link #start} and {@link #stop}; leaving the
 * window stops it, so a closed row or a closed flow keeps nothing, and so does leaving the app.
 */
final class DemoClipView extends FrameLayout implements TextureView.SurfaceTextureListener {

    /** Where the row demos live in the assets. */
    static final String DEMOS = "first-launch/demos/";

    private static final String LOG_TAG = "DemoClipView";

    @NonNull private final TextureView mTexture;
    @Nullable private String mAsset;
    @Nullable private MediaPlayer mPlayer;
    @Nullable private Surface mSurface;
    private boolean mWanted;
    private boolean mLoop = true;
    private boolean mSound;
    private float mRadiusPx;
    /** The clip's shape; a portrait phone until the file says. */
    private int mVideoWidth = 9, mVideoHeight = 20;
    @Nullable private Runnable mOnEnd;

    DemoClipView(@NonNull Context context) {
        super(context);
        mTexture = new TextureView(context);
        mTexture.setSurfaceTextureListener(this);
        mTexture.setOutlineProvider(new ViewOutlineProvider() {
            @Override public void getOutline(View view, Outline outline) {
                outline.setRoundRect(0, 0, view.getWidth(), view.getHeight(), mRadiusPx);
            }
        });
        addView(mTexture, new LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT,
            Gravity.CENTER));
    }

    /** Whether the build carries the clip at {@code asset}. */
    static boolean exists(@NonNull Context context, @NonNull String asset) {
        try (AssetFileDescriptor fd = context.getAssets().openFd(asset)) {
            return fd.getLength() > 0;
        } catch (IOException missing) {
            return false;
        }
    }

    /** The clip to play, as a path under assets. */
    void setClip(@NonNull String asset) {
        mAsset = asset;
    }

    /** Plays once and holds the last frame; {@code onEnd} runs when it gets there, or cannot play on. */
    void setPlayOnce(@Nullable Runnable onEnd) {
        mLoop = false;
        mOnEnd = onEnd;
    }

    /** Lets the clip's own sound play (Read aloud's demo). */
    void setSound(boolean sound) {
        mSound = sound;
    }

    void setCornerRadius(float px) {
        mRadiusPx = px;
        mTexture.setClipToOutline(px > 0f);
        mTexture.invalidateOutline();
    }

    /** Starts the clip from its beginning as soon as the view can draw. */
    void start() {
        mWanted = true;
        open();
    }

    /** Stops the clip and gives the decoder back. */
    void stop() {
        mWanted = false;
        release();
    }

    @Override
    protected void onDetachedFromWindow() {
        super.onDetachedFromWindow();
        stop();
    }

    /** The activity left the screen or came back: its texture outlives that, so the clip is let go here. */
    @Override
    protected void onWindowVisibilityChanged(int visibility) {
        super.onWindowVisibilityChanged(visibility);
        if (visibility == VISIBLE) open();
        else release();
    }

    @Override
    protected void onMeasure(int widthSpec, int heightSpec) {
        int width = MeasureSpec.getSize(widthSpec), height = MeasureSpec.getSize(heightSpec);
        int fitWidth = width, fitHeight = height;
        if (width > 0 && height > 0) {
            // The whole clip inside the bounds, its shape kept.
            if ((long) width * mVideoHeight > (long) height * mVideoWidth)
                fitWidth = Math.round(height * (float) mVideoWidth / mVideoHeight);
            else
                fitHeight = Math.round(width * (float) mVideoHeight / mVideoWidth);
        }
        LayoutParams params = (LayoutParams) mTexture.getLayoutParams();
        params.width = fitWidth;
        params.height = fitHeight;
        super.onMeasure(widthSpec, heightSpec);
    }

    private void open() {
        String asset = mAsset;
        SurfaceTexture texture = mTexture.getSurfaceTexture();
        if (!mWanted || asset == null || texture == null || mPlayer != null) return;
        MediaPlayer player = new MediaPlayer();
        try (AssetFileDescriptor fd = getContext().getAssets().openFd(asset)) {
            player.setDataSource(fd.getFileDescriptor(), fd.getStartOffset(), fd.getLength());
        } catch (IOException | RuntimeException unreadable) {
            Logger.logWarn(LOG_TAG, "The clip " + asset + " cannot be read: " + unreadable);
            player.release();
            ended();
            return;
        }
        Surface surface = new Surface(texture);
        mSurface = surface;
        mPlayer = player;
        player.setSurface(surface);
        player.setLooping(mLoop);
        float volume = mSound ? 1f : 0f;
        player.setVolume(volume, volume);
        player.setOnVideoSizeChangedListener((p, width, height) -> {
            if (width <= 0 || height <= 0 || (width == mVideoWidth && height == mVideoHeight))
                return;
            mVideoWidth = width;
            mVideoHeight = height;
            requestLayout();
        });
        player.setOnPreparedListener(p -> {
            if (mPlayer == p && mWanted) p.start();
        });
        player.setOnCompletionListener(p -> {
            if (mPlayer == p && !mLoop) ended();
        });
        player.setOnErrorListener((p, what, extra) -> {
            Logger.logWarn(LOG_TAG, "The clip " + asset + " stopped: " + what + "/" + extra);
            if (mPlayer == p) {
                release();
                ended();
            }
            return true;
        });
        try {
            player.prepareAsync();
        } catch (IllegalStateException failed) {
            release();
            ended();
        }
    }

    /** Played, or it cannot be: coming back to the app does not start it over. */
    private void ended() {
        if (mOnEnd == null) return;
        mWanted = false;
        mOnEnd.run();
    }

    private void release() {
        MediaPlayer player = mPlayer;
        mPlayer = null;
        if (player != null) {
            try {
                player.release();
            } catch (RuntimeException ignored) {
                // Already gone.
            }
        }
        Surface surface = mSurface;
        mSurface = null;
        if (surface != null) surface.release();
    }

    @Override
    public void onSurfaceTextureAvailable(@NonNull SurfaceTexture texture, int width, int height) {
        open();
    }

    @Override
    public void onSurfaceTextureSizeChanged(@NonNull SurfaceTexture texture, int width, int height) { }

    @Override
    public boolean onSurfaceTextureDestroyed(@NonNull SurfaceTexture texture) {
        release();
        return true;
    }

    @Override
    public void onSurfaceTextureUpdated(@NonNull SurfaceTexture texture) { }
}
