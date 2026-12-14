package com.termux.app.setup;

import android.content.Context;
import android.graphics.Color;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.R;

/** The flow's first step: the showcase video, filling the window. */
final class ShowcaseSection implements SetupSection {

    @Nullable private DemoClipView mClip;

    /** Whether the build carries the showcase; without it the flow starts on the layouts. */
    static boolean available(@NonNull Context context) {
        return DemoClipView.exists(context, DemoClipView.SHOWCASE);
    }

    @Override
    public int nameRes() {
        return R.string.first_launch_showcase_name;
    }

    @NonNull
    @Override
    public View createView(@NonNull Context context, @NonNull SetupState state) {
        FrameLayout ground = new FrameLayout(context);
        ground.setBackgroundColor(Color.BLACK);
        DemoClipView clip = new DemoClipView(context);
        clip.setClip(DemoClipView.SHOWCASE);
        clip.setPlayOnce(null);
        ground.addView(clip, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT));
        mClip = clip;
        return ground;
    }

    @Override
    public void onShown() {
        if (mClip != null) mClip.start();
    }

    @Override
    public void onHidden() {
        if (mClip != null) mClip.stop();
        mClip = null;
    }

    @Override
    public boolean fullScreen() {
        return true;
    }

    @Override
    public int continueRes() {
        return R.string.first_launch_showcase_continue;
    }
}
