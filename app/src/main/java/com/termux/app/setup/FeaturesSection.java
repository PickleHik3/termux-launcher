package com.termux.app.setup;

import android.content.Context;
import android.graphics.drawable.GradientDrawable;
import android.text.SpannableStringBuilder;
import android.text.style.ForegroundColorSpan;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.VisibleForTesting;

import com.termux.R;

import java.util.ArrayList;
import java.util.List;

/**
 * What the app does, one thing at a time: a recording, a sentence, and the names to choose from.
 * Only what this phone can do is named, and nothing here has to be watched to go on.
 */
final class FeaturesSection implements SetupSection {

    /** Kept across a rebuild of the page. */
    @NonNull private FlowScene mPicked = FlowScene.TILING;
    @Nullable private SceneStage mStage;

    @Override
    public int nameRes() {
        return R.string.flow_features_name;
    }

    @Override
    public boolean onWallpaper() {
        return true;
    }

    /** The features this phone and edition have, in the order they are named. */
    @VisibleForTesting
    @NonNull
    static List<FlowScene> features(@NonNull FirstTimeSetupPlan.Facts facts) {
        List<FlowScene> features = new ArrayList<>();
        features.add(FlowScene.TILING);
        features.add(FlowScene.FLOATING);
        features.add(FlowScene.SCREENS);
        features.add(FlowScene.PICTURES);
        if (has(FirstTimeSetupPlan.RowId.GUI_APPS, facts)) features.add(FlowScene.LINUX_APPS);
        if (has(FirstTimeSetupPlan.RowId.VOICE, facts)) features.add(FlowScene.ON_DEVICE);
        return features;
    }

    private static boolean has(@NonNull FirstTimeSetupPlan.RowId row, @NonNull FirstTimeSetupPlan.Facts facts) {
        return FirstTimeSetupPlan.unavailable(row, facts) == FirstTimeSetupPlan.Unavailable.NONE;
    }

    @NonNull
    @Override
    public View createView(@NonNull Context context, @NonNull SetupState state) {
        List<FlowScene> features = features(FirstTimeSetupFacts.read(context, state.updater()));
        if (!features.contains(mPicked)) mPicked = features.get(0);

        SceneStage stage = new SceneStage(context);
        mStage = stage;
        FlowPicturePage page = new FlowPicturePage(context, stage);
        SetupUi.headline(page.head, R.string.flow_features_title, 38f);

        // Every sentence has its place at once, so the recording keeps its size from one to the next.
        FrameLayout lines = new FrameLayout(context);
        List<View> sentences = new ArrayList<>();
        for (FlowScene feature : features) {
            TextView line = sentence(context, page, state, feature);
            sentences.add(line);
            lines.addView(line, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        }
        page.foot.addView(lines, SetupUi.matchWrap(0));

        LinearLayout names = new LinearLayout(context);
        List<TextView> pills = new ArrayList<>();
        for (FlowScene feature : features) pills.add(pill(context, names, feature));
        HorizontalScrollView strip = new HorizontalScrollView(context);
        strip.setHorizontalScrollBarEnabled(false);
        strip.setHorizontalFadingEdgeEnabled(true);
        strip.setFadingEdgeLength(SetupUi.dp(context, 24));
        strip.addView(names);
        page.foot.addView(strip, SetupUi.matchWrap(SetupUi.dp(context, 8)));

        for (int i = 0; i < features.size(); i++) {
            FlowScene feature = features.get(i);
            pills.get(i).setOnClickListener(view -> {
                mPicked = feature;
                dress(features, pills, sentences);
                stage.show(feature, true);
                strip.smoothScrollTo(middle(strip, view), 0);
            });
        }
        dress(features, pills, sentences);
        stage.show(mPicked, false);
        // Back from Extras, the name picked before may stand past the edge.
        View picked = pills.get(features.indexOf(mPicked));
        strip.post(() -> strip.scrollTo(middle(strip, picked), 0));
        return page;
    }

    /** How far {@code strip} scrolls for {@code name} to stand in its middle. */
    private static int middle(@NonNull View strip, @NonNull View name) {
        return name.getLeft() - (strip.getWidth() - name.getWidth()) / 2;
    }

    @Override
    public void onHidden() {
        if (mStage != null) mStage.stop();
        mStage = null;
    }

    /** What {@code feature} does; one that has to be installed first leads to where that is chosen. */
    @NonNull
    private static TextView sentence(@NonNull Context context, @NonNull View ink, @NonNull SetupState state,
                                     @NonNull FlowScene feature) {
        TextView line = SetupUi.text(context, 15f, false, SetupUi.onSurface(ink));
        line.setMinHeight(SetupUi.dp(context, 48));
        SetupState.Actions actions = state.actions();
        if (actions == null || feature != FlowScene.LINUX_APPS && feature != FlowScene.ON_DEVICE) {
            line.setText(feature.line);
            return line;
        }
        SpannableStringBuilder words = new SpannableStringBuilder(context.getString(feature.line)).append(' ');
        int from = words.length();
        words.append(context.getString(R.string.flow_feature_add));
        words.setSpan(new ForegroundColorSpan(SetupUi.accent(ink)), from, words.length(), 0);
        line.setText(words);
        line.setOnClickListener(view -> actions.change(FirstTimeSetupSection.class));
        return line;
    }

    @NonNull
    private static TextView pill(@NonNull Context context, @NonNull LinearLayout names, @NonNull FlowScene feature) {
        TextView pill = SetupUi.text(context, 14f, false, SetupUi.onSurface(names));
        pill.setText(feature.title);
        pill.setGravity(Gravity.CENTER);
        pill.setSingleLine(true);
        pill.setMinHeight(SetupUi.dp(context, 48));
        int side = SetupUi.dp(context, 16);
        pill.setPadding(side, 0, side, 0);
        pill.setFocusable(true);
        LinearLayout.LayoutParams at = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
            ViewGroup.LayoutParams.WRAP_CONTENT);
        if (names.getChildCount() > 0) at.setMarginStart(SetupUi.dp(context, 8));
        names.addView(pill, at);
        return pill;
    }

    private void dress(@NonNull List<FlowScene> features, @NonNull List<TextView> pills,
                       @NonNull List<View> sentences) {
        for (int i = 0; i < features.size(); i++) {
            boolean picked = features.get(i) == mPicked;
            TextView pill = pills.get(i);
            int accent = SetupUi.accent(pill);
            GradientDrawable shape = new GradientDrawable();
            shape.setCornerRadius(SetupUi.dp(pill.getContext(), 24));
            shape.setColor(picked ? accent : FlowRows.tonal(pill));
            pill.setBackground(shape);
            pill.setTextColor(picked ? SetupUi.surface(pill) : SetupUi.onSurface(pill));
            SetupUi.asRadio(pill, picked);
            sentences.get(i).setVisibility(picked ? View.VISIBLE : View.INVISIBLE);
        }
    }
}
