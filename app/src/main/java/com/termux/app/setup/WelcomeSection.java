package com.termux.app.setup;

import android.content.Context;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.R;
import com.termux.shared.termux.settings.preferences.TermuxAppSharedPreferences;

/**
 * The flow's first page: Home as it will be, and the one swipe that leads to a Workspace, there to
 * try. Nothing has to be tried or watched to go on.
 */
final class WelcomeSection implements SetupSection {

    /** Kept across a rebuild of the page: someone who swiped stays where the swipe led. */
    @NonNull private FlowPreview.Place mPlace = FlowPreview.Place.HOME;

    @Override
    public int nameRes() {
        return R.string.first_launch_showcase_name;
    }

    @Override
    public boolean onWallpaper() {
        return true;
    }

    @NonNull
    @Override
    public View createView(@NonNull Context context, @NonNull SetupState state) {
        LinearLayout page = FlowRows.page(context);
        SetupUi.headline(page, R.string.flow_welcome_title, 42f);
        SetupUi.lead(page, context.getString(R.string.flow_welcome_line));
        FlowPreview preview = new FlowPreview(context, state, mPlace);
        page.addView(preview, preview(context));

        TextView hint = SetupUi.text(context, 14f, false, SetupUi.onSurface(page));
        hint.setGravity(Gravity.CENTER);
        hint.setPadding(SetupUi.dp(context, 16), SetupUi.dp(context, 8), SetupUi.dp(context, 16), SetupUi.dp(context, 8));
        hint.setMinHeight(SetupUi.dp(context, 48));
        GradientDrawable pill = new GradientDrawable();
        pill.setCornerRadius(SetupUi.dp(context, 24));
        pill.setColor(FlowRows.tonal(page));
        hint.setBackground(pill);
        hint.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        Runnable say = () -> {
            mPlace = preview.place();
            hint.setText(words(context, mPlace));
        };
        preview.setSwipes(say);
        // The tap that does the same, for a hand or a reader that cannot swipe.
        hint.setOnClickListener(view -> preview.show(preview.place() == FlowPreview.Place.HOME
            ? FlowPreview.Place.WORKSPACE : FlowPreview.Place.HOME));
        say.run();
        LinearLayout.LayoutParams at = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT,
            LinearLayout.LayoutParams.WRAP_CONTENT);
        at.gravity = Gravity.CENTER_HORIZONTAL;
        at.topMargin = SetupUi.dp(context, 10);
        page.addView(hint, at);

        SetupState.Actions actions = state.actions();
        if (actions == null) return page;
        LinearLayout more = new LinearLayout(context);
        more.setGravity(Gravity.CENTER);
        for (FlowScene scene : new FlowScene[] {FlowScene.ROOM_TO_WORK, FlowScene.LINUX_APPS}) {
            TextView link = SetupUi.text(context, 14f, false, SetupUi.accent(page));
            link.setText(scene.title);
            link.setGravity(Gravity.CENTER);
            link.setMinHeight(SetupUi.dp(context, 48));
            link.setOnClickListener(view -> actions.show(scene));
            more.addView(link, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        }
        page.addView(more, SetupUi.matchWrap(0));
        return page;
    }

    /** A preview takes the page's spare height, whatever that is. */
    @NonNull
    static LinearLayout.LayoutParams preview(@NonNull Context context) {
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f);
        params.topMargin = SetupUi.dp(context, 16);
        return params;
    }

    @NonNull
    private static String words(@NonNull Context context, @NonNull FlowPreview.Place place) {
        TermuxAppSharedPreferences prefs = TermuxAppSharedPreferences.build(context);
        boolean follows = prefs == null || prefs.isTrmxDockSwipeFollows();
        if (place == FlowPreview.Place.WORKSPACE)
            return context.getString(follows ? R.string.flow_welcome_back_down : R.string.flow_welcome_back_up);
        return context.getString(follows ? R.string.flow_welcome_swipe_up : R.string.flow_welcome_swipe_down);
    }

    @Nullable
    @Override
    public CharSequence primary(@NonNull Context context, @NonNull SetupState state) {
        return context.getString(R.string.first_launch_showcase_continue);
    }
}
