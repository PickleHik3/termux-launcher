package com.termux.app.setup;

import android.annotation.SuppressLint;
import android.content.Context;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;

import androidx.annotation.NonNull;

/**
 * A page with a picture: the words over it, the picture on whatever height is left, and what is chosen
 * or tapped under it. On a phone held sideways there is no height left, so the picture stands beside
 * the words instead. The screen turns without the page being built again, so it answers at each measure.
 */
@SuppressLint("ViewConstructor")
final class FlowPicturePage extends ViewGroup {

    /** A screen lower than this has no room for a picture between the words. */
    private static final int LOW_SCREEN_DP = 480;
    private static final int GAP_DP = 14;
    private static final int BESIDE_GAP_DP = 24;

    /** The words over the picture, and the choices under it. */
    @NonNull final LinearLayout head;
    @NonNull final LinearLayout foot;
    @NonNull private View mPicture;

    FlowPicturePage(@NonNull Context context, @NonNull View picture) {
        super(context);
        setClipChildren(false);
        head = FlowRows.page(context);
        foot = FlowRows.page(context);
        mPicture = picture;
        addView(head);
        addView(picture);
        addView(foot);
    }

    void setPicture(@NonNull View picture) {
        int at = indexOfChild(mPicture);
        removeView(mPicture);
        mPicture = picture;
        addView(picture, at);
    }

    private boolean isLow() {
        android.content.res.Configuration screen = getResources().getConfiguration();
        // Half of a split screen is low too, but upright it has no width for two columns.
        return screen.screenHeightDp < LOW_SCREEN_DP && screen.screenWidthDp > screen.screenHeightDp;
    }

    private int dp(int dp) {
        return SetupUi.dp(getContext(), dp);
    }

    @Override
    protected void onMeasure(int widthSpec, int heightSpec) {
        int width = MeasureSpec.getSize(widthSpec);
        int room = MeasureSpec.getMode(heightSpec) == MeasureSpec.UNSPECIFIED ? 0 : MeasureSpec.getSize(heightSpec);
        boolean low = isLow();
        int half = (width - dp(BESIDE_GAP_DP)) / 2;
        int words = low ? half : width;
        tall(head, words);
        tall(foot, words);
        int gap = dp(GAP_DP);
        int written = head.getMeasuredHeight() + gap + foot.getMeasuredHeight();
        tall(mPicture, words);
        int least = mPicture.getMeasuredHeight();
        int height = Math.max(room, low ? Math.max(written, least) : written + gap + least);
        mPicture.measure(exactly(words), exactly(low ? Math.max(room, least) : height - written - gap));
        setMeasuredDimension(width, height);
    }

    private static void tall(@NonNull View view, int width) {
        view.measure(exactly(width), MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED));
    }

    private static int exactly(int size) {
        return MeasureSpec.makeMeasureSpec(Math.max(0, size), MeasureSpec.EXACTLY);
    }

    @Override
    protected void onLayout(boolean changed, int left, int top, int right, int bottom) {
        int width = right - left;
        int gap = dp(GAP_DP);
        if (!isLow()) {
            int y = place(head, 0, 0) + gap;
            place(foot, 0, place(mPicture, 0, y) + gap);
            return;
        }
        boolean mirrored = getLayoutDirection() == LAYOUT_DIRECTION_RTL;
        int beside = width - head.getMeasuredWidth();
        place(mPicture, mirrored ? beside : 0, 0);
        place(foot, mirrored ? 0 : beside, place(head, mirrored ? 0 : beside, 0) + gap);
    }

    private static int place(@NonNull View view, int x, int y) {
        view.layout(x, y, x + view.getMeasuredWidth(), y + view.getMeasuredHeight());
        return y + view.getMeasuredHeight();
    }

    @Override
    public boolean shouldDelayChildPressedState() {
        return false;
    }
}
