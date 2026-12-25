package com.termux.app.setup;

import android.content.Context;
import android.view.View;
import android.widget.LinearLayout;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

/** One {@link FlowScene} on its own page: its words over its {@link SceneStage}. */
final class SceneSection implements SetupSection {

    @NonNull private final FlowScene mScene;
    @Nullable private SceneStage mStage;

    SceneSection(@NonNull FlowScene scene) {
        mScene = scene;
    }

    @Override
    public int nameRes() {
        return mScene.title;
    }

    @NonNull
    @Override
    public View createView(@NonNull Context context, @NonNull SetupState state) {
        LinearLayout page = FlowRows.page(context);
        FlowRows.heading(page, mScene.title, 0);
        SetupUi.lead(page, context.getString(mScene.line));
        mStage = new SceneStage(context);
        mStage.show(mScene, false);
        page.addView(mStage, WelcomeSection.preview(context));
        return page;
    }

    @Override
    public void onHidden() {
        if (mStage != null) mStage.stop();
        mStage = null;
    }
}
