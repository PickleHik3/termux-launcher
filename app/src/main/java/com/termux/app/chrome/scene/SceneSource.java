package com.termux.app.chrome.scene;

import android.content.Context;
import android.graphics.Bitmap;
import android.os.Build;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.WorkerThread;

import java.io.File;

/**
 * What the stored wallpaper choice plays: the one place that turns a {@link WallpaperMotion} into
 * the files, the layer identity and the still. {@link SceneController} runs {@link #spec} and
 * {@link SceneStill#renderActive} puts {@link #still} on the phone's wallpaper, so the two cannot
 * disagree. Resolving touches the disk only for a video (which file is playable); a shader's meta
 * is passed in, as the controller already caches it.
 */
final class SceneSource {

    @NonNull private final String mKey;
    private final int mRateHz;
    @NonNull private final File mFile;
    @Nullable private final File mChannel0;
    @Nullable private final File mChannel1;
    @Nullable private final File mChannel2;
    @NonNull private final SceneLayerView.Spec mSpec;
    private final boolean mVideo;
    /** The video's framing (ADR 0047), or null for a shader and for a video set before it existed. */
    @Nullable private final VideoFramingStore.Active mFraming;
    @Nullable private final Context mContext;
    /** The shader's knobs; the default for a video. */
    @NonNull private final ShaderKnobs mKnobs;

    private SceneSource(@NonNull String key, int rateHz, @NonNull File file, @Nullable File channel0,
                        @Nullable File channel1, @NonNull SceneLayerView.Spec spec, boolean video,
                        @Nullable VideoFramingStore.Active framing, @Nullable Context context,
                        @NonNull ShaderKnobs knobs) {
        mKnobs = knobs;
        mFraming = framing;
        mContext = context;
        mKey = key;
        mRateHz = rateHz;
        mFile = file;
        mChannel0 = channel0;
        mChannel1 = channel1;
        mChannel2 = spec.channel2;
        mSpec = spec;
        mVideo = video;
    }

    /**
     * The source of {@code motion}, or null for a photo, a video whose file is missing, or a shader
     * without its {@code meta}. {@code videoRateHz} is the chosen video rate; {@code meta} is the
     * shader's, as read by the caller.
     */
    @Nullable
    static SceneSource resolve(@NonNull Context context, @NonNull WallpaperMotion motion, int videoRateHz,
                               @Nullable ShaderStore.Meta meta) {
        if (motion.id == null) return null;
        if (motion.kind == WallpaperMotion.Kind.VIDEO) {
            File video = VideoVariants.playable(context, videoRateHz);
            // An import from before frame-rate versions is the file named after the choice.
            if (video == null) video = VideoImport.file(context, motion.id);
            if (!video.isFile()) return null;
            // The file name is in the key: a version finishing swaps the layer to it.
            VideoFramingStore.Active framing = VideoFramingStore.read(context);
            // A framing is part of the layer's identity: a different one is a different layer.
            String key = motion.format() + "@" + video.getName()
                + (framing == null ? "" : "#" + framing.key());
            return new SceneSource(key, videoRateHz, video, null, null,
                new SceneLayerView.Spec(key, video, false, framing == null ? null : framing.home), true,
                framing, context.getApplicationContext(), ShaderKnobs.DEFAULT);
        }
        if (motion.kind == WallpaperMotion.Kind.SHADER && meta != null) {
            File source = ShaderStore.sourceFile(context, motion.id);
            File channel0 = ShaderStore.textureFile(context, motion.id, meta);
            File channel1 = ShaderStore.depthFile(context, motion.id, meta);
            // A framed photo's home view is part of the layer's identity, as a video's framing is.
            float[] photoHome = ShaderStore.photoHome(channel0);
            // A photo taken from a Layered photo gives the shader its subject mask (ADR 0044).
            ShaderLayeredLink link = ShaderLayeredLink.read(context, motion.id, meta.texture);
            File mask = ShaderLayeredLink.maskFile(context, link);
            // The mask's file and time are in the key: a matte made or changed since (a photo
            // brought up to date, a front changed in edit mode) is a new layer, with its new front.
            String key = motion.format()
                + (photoHome == null ? "" : "#" + java.util.Arrays.hashCode(photoHome))
                + (link == null ? "" : "@" + link.layeredId
                    + (mask == null ? "" : "+" + mask.getName() + ":" + mask.lastModified()));
            return new SceneSource(key, meta.rateHz, source, channel0, channel1,
                new SceneLayerView.Spec(key, source, channel0, channel1, mask,
                    link == null ? null : link.layeredId, meta.quality, false, photoHome), false,
                null, null, meta.knobs);
        }
        return null;
    }

    /** True when {@link #still} is the video's framed picture, which has a record of its own. */
    boolean framed() {
        return mFraming != null;
    }

    /** The layer's identity: a different key is a different layer. */
    @NonNull
    String key() {
        return mKey;
    }

    /** The frame rate the choice asks for: the chosen video rate, or the shader's own. */
    int rateHz() {
        return mRateHz;
    }

    @NonNull
    SceneLayerView.Spec spec() {
        return mSpec;
    }

    /**
     * A frame to set as the phone's wallpaper: a video frame (API 29+), or a shader at
     * {@code iTime = 0} with {@code look} (null leaves the colours 0). Null when the device cannot,
     * the shader source cannot be read, or the shader does not build.
     *
     * @throws IllegalStateException when the GPU could not draw it
     */
    @WorkerThread
    @Nullable
    Bitmap still(int widthPx, int heightPx, @Nullable ShaderLook look) {
        if (mVideo) {
            // A framed video's still is its framed picture: the home view with its reach, whose
            // record the caller keeps beside it ({@link VideoFramingStore#carryRecord}).
            if (mFraming != null && mContext != null) {
                Bitmap framed = VideoFramingStore.stillBitmap(mContext);
                if (framed != null) return framed;
            }
            return Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q
                ? VideoStill.render(mFile, widthPx, heightPx) : null;
        }
        String text = ShaderStore.readText(mFile);
        return text == null ? null : SceneStill.render(text, mChannel0, mChannel1, mChannel2, mSpec.photoHome, widthPx, heightPx, look,
            mKnobs);
    }
}
