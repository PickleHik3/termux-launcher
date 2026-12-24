package com.termux.app.chrome.wallpaper;

import android.content.Context;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;

import androidx.annotation.NonNull;

import com.termux.R;

/**
 * The wallpaper picker's own page: a bar with back and Done over the picker's content, for
 * {@link WallpaperPickerSurface}. Edit mode's card holds the content bare.
 */
public final class WallpaperSheet {

    @NonNull private final View mRoot;
    @NonNull private final View mBar;

    public WallpaperSheet(@NonNull Context context,
                          @NonNull PickerNavigator navigator,
                          @NonNull View content) {
        mRoot = LayoutInflater.from(context).inflate(R.layout.appearance_wallpaper_sheet, null,
            false);
        mBar = mRoot.findViewById(R.id.appearance_wallpaper_bar);
        mRoot.findViewById(R.id.appearance_wallpaper_back).setOnClickListener(v -> navigator.back());
        mRoot.findViewById(R.id.appearance_wallpaper_done).setOnClickListener(v -> navigator.done());
        FrameLayout region = mRoot.findViewById(R.id.appearance_wallpaper_content);
        if (content.getParent() instanceof ViewGroup)
            ((ViewGroup) content.getParent()).removeView(content);
        region.addView(content, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT));
    }

    @NonNull
    public View root() {
        return mRoot;
    }

}
