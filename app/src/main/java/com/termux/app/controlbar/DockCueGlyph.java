package com.termux.app.controlbar;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.PixelFormat;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

/**
 * A mode button's glyph: its icon, the one for on or for off, which a {@link DockCue} takes the place
 * of while it plays. The drawers draw it like any icon. It holds a cue's poses only while one plays.
 */
final class DockCueGlyph extends Drawable {

    /** The cue's picture, dp: its window as tall as the icon and wider, but never wider than its cell. */
    private static final float WIDTH_DP = 36f;
    private static final float HEIGHT_DP = 24f;
    /** The room left in the cell on each side of the picture, dp. */
    private static final float SIDE_DP = 2f;
    /** The share of a cue its icon takes to go, and to come back. */
    private static final float FADE = 0.1f;

    /** A cue being played; made when it starts and dropped when it ends. */
    private static final class Playing {
        @NonNull final DockScene scene;
        @NonNull final DockScene.Film film;
        @NonNull final DockScene.Pose pose = new DockScene.Pose();
        @NonNull final DockScenePainter painter;
        float t;

        Playing(@NonNull Context context, @NonNull DockScene scene, float density) {
            this.scene = scene;
            film = scene.film();
            painter = new DockScenePainter(context);
            painter.size(false, density);
        }
    }

    @NonNull private final Drawable mOn;
    @NonNull private final Drawable mOff;
    @NonNull private final RectF mBox = new RectF();
    private boolean mIsOn = true;
    @Nullable private Playing mPlaying;
    private float mDensity = 1f;
    private float mRoom;
    private int mInk = 0xFFFFFFFF;
    private int mAccent = 0xFFFFFFFF;

    /** {@code off} is the icon while the mode is off; the same one as {@code on} where the plate alone tells. */
    DockCueGlyph(@NonNull Drawable on, @NonNull Drawable off) {
        mOn = on;
        mOff = off;
    }

    /** Which of its two icons it rests on. */
    void setOn(boolean on) {
        mIsOn = on;
    }

    void play(@NonNull Context context, @NonNull DockScene scene, float density) {
        mDensity = density;
        mPlaying = new Playing(context, scene, density);
    }

    /** The cue is {@code t} (0 to 1) through, in a cell {@code roomPx} wide, in the Dock's colours. */
    void at(float t, float roomPx, int ink, int accent) {
        if (mPlaying != null) mPlaying.t = t;
        mRoom = roomPx;
        mInk = ink;
        mAccent = accent;
    }

    void rest() {
        mPlaying = null;
        icon().setAlpha(255);
    }

    boolean playing() {
        return mPlaying != null;
    }

    @NonNull
    private Drawable icon() {
        return mIsOn ? mOn : mOff;
    }

    @Override
    public void draw(@NonNull Canvas canvas) {
        Drawable icon = icon();
        icon.setBounds(getBounds());
        Playing playing = mPlaying;
        if (playing == null) {
            icon.draw(canvas);
            return;
        }
        float shown = Math.min(1f, Math.min(playing.t, 1f - playing.t) / FADE);
        if (shown < 1f) {
            icon.setAlpha(Math.round(255f * (1f - shown)));
            icon.draw(canvas);
            icon.setAlpha(255);
        }
        float half = Math.min(WIDTH_DP * mDensity, mRoom - 2f * SIDE_DP * mDensity) / 2f;
        float tall = half * HEIGHT_DP / WIDTH_DP;
        mBox.set(getBounds().exactCenterX() - half, getBounds().exactCenterY() - tall,
            getBounds().exactCenterX() + half, getBounds().exactCenterY() + tall);
        playing.film.at(playing.t, playing.pose);
        int save = canvas.save();
        canvas.clipRect(mBox);
        playing.painter.draw(canvas, playing.scene, playing.pose, mBox, mInk, mAccent, shown);
        canvas.restoreToCount(save);
    }

    /** The drawers ink every icon with its tint. */
    @Override
    public void setTint(int tint) {
        mOn.setTint(tint);
        if (mOff != mOn) mOff.setTint(tint);
    }

    @Override
    public void setAlpha(int alpha) {
    }

    @Override
    public void setColorFilter(@Nullable ColorFilter filter) {
    }

    @Override
    public int getOpacity() {
        return PixelFormat.TRANSLUCENT;
    }
}
