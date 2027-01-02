package com.termux.app;

import androidx.annotation.Nullable;

/** A photo pick out when the window saved its state: its slot and where the page was. */
final class WallpaperPhotoTrip {
    @Nullable final com.termux.app.chrome.wallpaper.WallpaperSlots.Slot slot;
    @Nullable final com.termux.app.chrome.wallpaper.WallpaperPickerPage.ReturnState back;

    WallpaperPhotoTrip(@Nullable com.termux.app.chrome.wallpaper.WallpaperSlots.Slot slot,
                       @Nullable com.termux.app.chrome.wallpaper.WallpaperPickerPage.ReturnState back) {
        this.slot = slot;
        this.back = back;
    }
}
