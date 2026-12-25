package com.termux.app.setup;

import android.content.Context;

import androidx.annotation.NonNull;
import androidx.annotation.StringRes;

import com.termux.R;

/**
 * The scenes the first launch can show, one slot each: an id that never changes, the picture's
 * shape, and its words. A still at {@link #poster} stands for it, and a clip at {@link #clip}
 * plays over that, at a tap only.
 */
enum FlowScene {
    TILING("tiling", 9, 16, R.string.flow_feature_tiling, R.string.flow_feature_tiling_line),
    FLOATING("floating", 9, 16, R.string.flow_feature_floating, R.string.flow_feature_floating_line),
    SCREENS("screens", 9, 16, R.string.flow_feature_screens, R.string.flow_feature_screens_line),
    PICTURES("pictures", 9, 16, R.string.flow_feature_pictures, R.string.flow_feature_pictures_line),
    LINUX_APPS("linux-apps", 9, 16, R.string.flow_feature_linux, R.string.flow_feature_linux_line),
    ON_DEVICE("on-device", 9, 16, R.string.flow_feature_on_device, R.string.flow_feature_on_device_line),
    STORE("store", 4, 3, R.string.flow_scene_store_title, R.string.flow_scene_store_line);

    private static final String ROOT = "first-launch/scenes/";

    @NonNull final String id;
    final int ratioWidth;
    final int ratioHeight;
    @StringRes final int title;
    @StringRes final int line;

    FlowScene(@NonNull String id, int ratioWidth, int ratioHeight, @StringRes int title, @StringRes int line) {
        this.id = id;
        this.ratioWidth = ratioWidth;
        this.ratioHeight = ratioHeight;
        this.title = title;
        this.line = line;
    }

    /** The still's place in the assets. */
    @NonNull
    String poster() {
        return ROOT + id + ".webp";
    }

    /** The recording's place in the assets. */
    @NonNull
    String clip() {
        return ROOT + id + ".mp4";
    }

    boolean hasClip(@NonNull Context context) {
        return DemoClipView.exists(context, clip());
    }
}
