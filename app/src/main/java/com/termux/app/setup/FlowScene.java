package com.termux.app.setup;

import android.content.Context;

import androidx.annotation.NonNull;
import androidx.annotation.StringRes;

import com.termux.R;

/**
 * The scenes the first launch can show, one slot each: an id that never changes, the picture's
 * shape, and its words. A scene stands on its own with a drawn still; a poster at {@link #poster}
 * takes the still's place, and a clip at {@link #clip} plays over either, at a tap only.
 */
enum FlowScene {
    HOME_TO_WORKSPACE("home-to-workspace", 9, 20, R.string.practice_places_title, R.string.flow_scene_home_line),
    ROOM_TO_WORK("room-to-work", 9, 16, R.string.flow_scene_room_title, R.string.flow_scene_room_line),
    LINUX_APPS("linux-apps", 9, 16, R.string.flow_scene_linux_title, R.string.flow_scene_linux_line),
    FISH_GUIDE("fish-guide", 4, 3, R.string.flow_scene_fish_title, R.string.flow_scene_fish_line),
    OVERVIEW("overview", 9, 20, R.string.practice_overview_title, R.string.practice_tap_number),
    LEADER("leader", 9, 20, R.string.practice_leader_title, R.string.practice_leader_done_key),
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
