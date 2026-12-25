package com.termux.app.setup;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Outline;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewOutlineProvider;
import android.widget.FrameLayout;
import android.widget.ImageView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.graphics.ColorUtils;

import com.termux.R;
import com.termux.shared.logger.Logger;

import java.io.IOException;
import java.io.InputStream;

/**
 * Shows one {@link FlowScene} in its own shape, as large as its room allows, never cut and never
 * stretched: the still, and the recording over it once it is tapped. It keeps the pixels of the
 * scene shown and no other.
 */
final class SceneStage extends ViewGroup {

    /** A poster is decoded no wider than this: what a phone's page can show of it. */
    private static final int POSTER_MAX_PX = 1080;
    private static final float CORNER_DP = 18f;
    private static final float PLAY_DP = 56f;
    private static final float LEAST_DP = 200f;

    @NonNull private final FrameLayout mPicture;
    @NonNull private final ImageView mStill;
    @NonNull private final ImageView mPlay;
    @Nullable private FlowScene mScene;
    @Nullable private DemoClipView mClip;

    SceneStage(@NonNull Context context) {
        super(context);
        setMinimumHeight(SetupUi.dp(context, LEAST_DP));
        mPicture = new FrameLayout(context);
        mPicture.setClipToOutline(true);
        mPicture.setOutlineProvider(new ViewOutlineProvider() {
            @Override public void getOutline(View view, Outline outline) {
                outline.setRoundRect(0, 0, view.getWidth(), view.getHeight(), SetupUi.dp(context, CORNER_DP));
            }
        });
        mStill = new ImageView(context);
        mStill.setScaleType(ImageView.ScaleType.FIT_XY);
        mStill.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        mPicture.addView(mStill, fill());
        mPlay = new ImageView(context);
        mPlay.setImageResource(R.drawable.ic_ms_play_arrow);
        int pad = SetupUi.dp(context, 16);
        mPlay.setPadding(pad, pad, pad, pad);
        android.graphics.drawable.GradientDrawable round = new android.graphics.drawable.GradientDrawable();
        round.setShape(android.graphics.drawable.GradientDrawable.OVAL);
        round.setColor(ColorUtils.setAlphaComponent(android.graphics.Color.BLACK, 140));
        mPlay.setBackground(round);
        mPlay.setColorFilter(android.graphics.Color.WHITE);
        mPlay.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        int size = SetupUi.dp(context, PLAY_DP);
        mPicture.addView(mPlay, new FrameLayout.LayoutParams(size, size, android.view.Gravity.CENTER));
        addView(mPicture);
    }

    /** Shows {@code scene}'s still, and its recording too when {@code play}. */
    void show(@NonNull FlowScene scene, boolean play) {
        stop();
        boolean clip = scene.hasClip(getContext());
        if (scene != mScene) {
            mScene = scene;
            mStill.setImageBitmap(poster(scene));
            requestLayout();
        }
        mPlay.setVisibility(clip ? View.VISIBLE : View.GONE);
        if (clip) {
            mPicture.setContentDescription(getContext().getString(R.string.flow_scene_play_named,
                getContext().getString(scene.title)));
            mPicture.setOnClickListener(view -> play());
        } else {
            mPicture.setOnClickListener(null);
            mPicture.setClickable(false);
            mPicture.setContentDescription(null);
        }
        if (play && clip) play();
    }

    private void play() {
        FlowScene scene = mScene;
        if (scene == null) return;
        stop();
        DemoClipView clip = new DemoClipView(getContext());
        clip.setClip(scene.clip());
        clip.setSound(scene == FlowScene.ON_DEVICE);
        clip.setPlayOnce(() -> mPlay.setVisibility(View.VISIBLE));
        mClip = clip;
        // Under the play mark, which comes back at the end over the last frame.
        mPicture.addView(clip, mPicture.indexOfChild(mPlay), fill());
        mPlay.setVisibility(View.GONE);
        clip.start();
    }

    /** Stops the recording and gives its decoder back. */
    void stop() {
        if (mClip == null) return;
        mClip.stop();
        mPicture.removeView(mClip);
        mClip = null;
    }

    @Override
    protected void onMeasure(int widthSpec, int heightSpec) {
        int width = MeasureSpec.getSize(widthSpec);
        int height = MeasureSpec.getMode(heightSpec) == MeasureSpec.EXACTLY
            ? MeasureSpec.getSize(heightSpec) : getSuggestedMinimumHeight();
        int across = width, down = height;
        if (mScene != null) {
            down = Math.min(height, Math.round(width * (float) mScene.ratioHeight / mScene.ratioWidth));
            across = Math.round(down * (float) mScene.ratioWidth / mScene.ratioHeight);
        }
        mPicture.measure(MeasureSpec.makeMeasureSpec(across, MeasureSpec.EXACTLY),
            MeasureSpec.makeMeasureSpec(down, MeasureSpec.EXACTLY));
        setMeasuredDimension(width, height);
    }

    @Override
    protected void onLayout(boolean changed, int left, int top, int right, int bottom) {
        int x = (right - left - mPicture.getMeasuredWidth()) / 2;
        int y = (bottom - top - mPicture.getMeasuredHeight()) / 2;
        mPicture.layout(x, y, x + mPicture.getMeasuredWidth(), y + mPicture.getMeasuredHeight());
    }

    @Nullable
    private Bitmap poster(@NonNull FlowScene scene) {
        Context context = getContext();
        try (InputStream size = context.getAssets().open(scene.poster());
             InputStream pixels = context.getAssets().open(scene.poster())) {
            BitmapFactory.Options options = new BitmapFactory.Options();
            options.inJustDecodeBounds = true;
            BitmapFactory.decodeStream(size, null, options);
            options.inSampleSize = 1;
            while (options.outWidth / options.inSampleSize > POSTER_MAX_PX) options.inSampleSize *= 2;
            options.inJustDecodeBounds = false;
            return BitmapFactory.decodeStream(pixels, null, options);
        } catch (IOException none) {
            return null;
        } catch (RuntimeException unreadable) {
            Logger.logStackTraceWithMessage("SceneStage", "No poster of " + scene.id, unreadable);
            return null;
        }
    }

    @NonNull
    private static FrameLayout.LayoutParams fill() {
        return new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT);
    }
}
