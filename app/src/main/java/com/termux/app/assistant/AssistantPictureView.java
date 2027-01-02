package com.termux.app.assistant;

import android.content.Context;
import android.graphics.Outline;
import android.graphics.drawable.Drawable;
import android.util.DisplayMetrics;
import android.view.View;
import android.view.ViewOutlineProvider;

import androidx.annotation.NonNull;

/** All of a picture, so high, or lower where its room is narrower than that makes it. It has its place before it is read. */
final class AssistantPictureView extends androidx.appcompat.widget.AppCompatImageView {
    /** As high as a thumb reaches over. */
    static final float HIGH_DP = 320f;
    static final float CORNER_DP = 12f;

    private final int full;
    private int high, most = Integer.MAX_VALUE;
    /** As wide as it is high; that of the picture shown last, which keeps its room while it is let go of. Until one is read it is taken for one of this screen. */
    private float across;

    AssistantPictureView(@NonNull Context context, float highDp) {
        super(context);
        high = full = AssistantUi.dp(context, highDp);
        setScaleType(ScaleType.FIT_XY);
        float corner = AssistantUi.dp(context, CORNER_DP);
        setOutlineProvider(new ViewOutlineProvider() {
            @Override public void getOutline(View v, Outline outline) { outline.setRoundRect(0, 0, v.getWidth(), v.getHeight(), corner); }
        });
        setClipToOutline(true);
    }

    /** What its picture is read for. */
    int highPx() {
        return full;
    }

    /** As high as this, and never higher than it is made for; whether that is another height. */
    boolean setHigh(int px) {
        int now = Math.min(full, px);
        if (now == high) return false;
        high = now;
        forceLayout();
        return true;
    }

    @Override
    public void setImageDrawable(@androidx.annotation.Nullable Drawable picture) {
        if (picture != null && picture.getIntrinsicHeight() > 0) across = picture.getIntrinsicWidth() / (float) picture.getIntrinsicHeight();
        super.setImageDrawable(picture);
    }

    /** Another picture comes, of another shape. */
    void forgetShape() {
        across = 0f;
    }

    /** How wide it may be where what it stands in scrolls sideways. */
    void setMost(int px) {
        if (px == most) return;
        most = px;
        requestLayout();
    }

    @Override
    protected void onMeasure(int widthSpec, int heightSpec) {
        int room = MeasureSpec.getMode(widthSpec) == MeasureSpec.UNSPECIFIED ? most : Math.min(most, MeasureSpec.getSize(widthSpec));
        DisplayMetrics screen = getResources().getDisplayMetrics();
        float across = this.across > 0f ? this.across : screen.widthPixels / (float) screen.heightPixels;
        int wide = Math.max(1, Math.min(room, Math.round(high * across)));
        setMeasuredDimension(wide, Math.max(1, Math.min(high, Math.round(wide / across))));
    }
}
