package com.termux.app.assistant;

import android.content.Context;
import android.view.ViewGroup;
import android.widget.FrameLayout;

import androidx.annotation.NonNull;
import androidx.annotation.StringRes;

import com.termux.R;

import java.util.function.Consumer;

/** Three things a new user may ask (ADR 0105): a tap puts one in the field, and sends nothing. */
final class AssistantTryCard extends FrameLayout {
    private static final int RADIUS_DP = 26;
    /** What takes tools, and what the phone's own model can do. */
    private static final int[] JOBS = {R.string.assistant_first_try_shortcut, R.string.assistant_first_try_space, R.string.assistant_first_try_workspace},
        WORDS = {R.string.assistant_first_try_text, R.string.assistant_first_try_split, R.string.assistant_first_try_wallpaper};

    final boolean jobs;
    private final Consumer<String> taken;

    /** {@code jobs}: who answers can work in files and terminals. */
    AssistantTryCard(@NonNull Context context, @NonNull AssistantUi.Palette palette, boolean jobs, @NonNull Consumer<String> taken) {
        super(context);
        this.jobs = jobs;
        this.taken = taken;
        setClipToOutline(true);
        applyPalette(palette);
    }

    void applyPalette(@NonNull AssistantUi.Palette p) {
        removeAllViews();
        setBackground(AssistantUi.fill(p.bubble, AssistantUi.dp(this, RADIUS_DP)));
        AssistantCardList list = new AssistantCardList(getContext(), p).head(R.string.assistant_first_try);
        for (@StringRes int each : jobs ? JOBS : WORDS) {
            String words = getContext().getString(each);
            list.pick(words, null, R.drawable.ic_assistant_send, false, () -> taken.accept(words));
        }
        addView(list.view, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
    }
}
