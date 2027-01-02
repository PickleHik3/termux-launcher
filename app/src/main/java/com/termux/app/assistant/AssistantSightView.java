package com.termux.app.assistant;

import android.content.Context;
import android.graphics.Outline;
import android.view.View;
import android.view.ViewOutlineProvider;
import android.widget.LinearLayout;

import androidx.annotation.NonNull;

/** The picture a step took of the launcher, under its line: all of it, as high as a thumb reaches over. */
final class AssistantSightView extends androidx.appcompat.widget.AppCompatImageView {
    private static final float HIGH_DP = 320f, CORNER_DP = 12f;

    private AssistantSightView(@NonNull Context context) {
        super(context);
        setAdjustViewBounds(true);
        setScaleType(ScaleType.FIT_START);
        float corner = AssistantUi.dp(context, CORNER_DP);
        setOutlineProvider(new ViewOutlineProvider() {
            @Override public void getOutline(View v, Outline outline) { outline.setRoundRect(0, 0, v.getWidth(), v.getHeight(), corner); }
        });
        setClipToOutline(true);
    }

    /** One of a phone held sideways is as high as its width leaves it. */
    @Override
    protected void onMeasure(int widthSpec, int heightSpec) {
        super.onMeasure(widthSpec, heightSpec);
        android.graphics.drawable.Drawable picture = getDrawable();
        if (picture == null || picture.getIntrinsicWidth() <= 0) return;
        int high = Math.round(getMeasuredWidth() * (float) picture.getIntrinsicHeight() / picture.getIntrinsicWidth());
        if (high < getMeasuredHeight()) setMeasuredDimension(getMeasuredWidth(), high);
    }

    @NonNull
    static AssistantSightView of(@NonNull Context context) {
        return new AssistantSightView(context);
    }

    @NonNull
    static LinearLayout.LayoutParams place(@NonNull Context context, float startDp) {
        LinearLayout.LayoutParams at = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, AssistantUi.dp(context, HIGH_DP));
        at.setMarginStart(AssistantUi.dp(context, startDp));
        at.topMargin = AssistantUi.dp(context, 2);
        at.bottomMargin = AssistantUi.dp(context, 12);
        return at;
    }

    void show(@NonNull AssistantJob.Step step, @NonNull AssistantThreadAdapter.Actions actions, @NonNull AssistantUi.Palette p) {
        String path = step.path;
        if (path == null) return;
        setBackgroundColor(p.surfaceHigh);
        setContentDescription(step.command);
        if (!path.equals(getTag())) actions.showPicture(this, path);
        setOnClickListener(v -> actions.openFile(new java.io.File(path)));
    }
}
