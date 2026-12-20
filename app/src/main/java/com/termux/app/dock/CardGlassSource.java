package com.termux.app.dock;

import android.graphics.Bitmap;
import android.graphics.ColorFilter;
import android.graphics.Rect;
import android.graphics.drawable.Drawable;
import android.view.View;
import android.widget.ImageView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.chrome.ChromeSpec;
import com.termux.app.chrome.GlassRefraction;
import com.termux.app.chrome.GroundUnderGlass;
import com.termux.app.chrome.SharedFrameDrawable;

/**
 * What only the activity owns that a card wearing the dock slab's glass reads or writes: the
 * Terminal's own host ({@link TerminalHostDress}), the foot ({@link FootDress}) and the backdrop
 * half they share ({@link GlassBackdropDress}).
 */
public interface CardGlassSource {
    /** A crossing is live: nothing is released or measured. */
    boolean crossing();
    /** The dock's blur is on for {@code state} (blur set, not standing down on a frame). */
    boolean blurWanted(@NonNull ChromeSpec state);
    /** Whether the card's backdrop shows a picture now, stored or live. */
    boolean pictureUp(@NonNull ImageView backdrop);
    /** The backdrop's live picture at {@code radiusDp}, registered with the glass service; null when not Live. */
    @Nullable Drawable attachLive(@NonNull ImageView backdrop, int radiusDp);
    /** Lets the backdrop's live picture go and drops its glass entry. */
    void releaseLive(@NonNull ImageView backdrop);
    /** The stored blur frame for the radius (null while one is in flight); its rect goes to {@code outRect}. */
    @Nullable Bitmap blurFrame(int radiusDp, @NonNull Rect outRect);
    /** The frost with the dock band's even-out measured under {@code surface}; null measures nothing. */
    @Nullable ColorFilter frostFilter(@Nullable View surface);
    /** The blur's source is the managed wallpaper. */
    boolean managedSource();
    /** A Frost drag is on: the frame up stays until its release. */
    boolean glassDragPreview();
    /** The Fancier Glass look, or null for the numbers the dock always ran with. */
    @Nullable GlassRefraction.Look fancierLook();
    /** The under-pill foot's height; above 0 the backdrop reaches down past the seam. */
    int footPx();
    /** The plate's glass, or null where a joined frame is the glass. */
    @Nullable Drawable plate(float barAlpha);
    /** The theme's outline colour, for the top edge's seam. */
    int outlineColor();
    /** The ground overlay of the page on {@code backdrop}, made once ({@code held} null); null while ground is off. */
    @Nullable GroundUnderGlass ground(@Nullable GroundUnderGlass held, @NonNull ImageView backdrop);
    /** Points {@code backdrop} at the live picture or the stored frame, whichever stands. */
    void installPicture(@NonNull ImageView backdrop, @Nullable SharedFrameDrawable installed,
                        @NonNull Bitmap frame, @NonNull Rect frameRect, int radiusDp,
                        @Nullable Drawable live);
}
