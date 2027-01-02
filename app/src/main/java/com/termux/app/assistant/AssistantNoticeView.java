package com.termux.app.assistant;

import android.content.Context;
import android.content.res.ColorStateList;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.DrawableRes;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.graphics.ColorUtils;
import androidx.core.widget.ImageViewCompat;

import com.google.android.material.button.MaterialButton;
import com.google.android.material.progressindicator.LinearProgressIndicator;
import com.termux.R;
import com.termux.app.notice.NoticeButtons;

/**
 * What the page says over the text field ({@link AssistantComposer}): a missing or failed model, a download, an
 * answer that failed, the microphone's ask, one of the app's own offers. A line with its button and a × where
 * that is all of it; with more to say, the words over their buttons. It is told what to say and says nothing of
 * its own, and it has no ground: the field's plate is under it.
 */
final class AssistantNoticeView extends LinearLayout {

    /** What the notice says. Equal contents are not applied twice. */
    static final class Content {
        static final int UNKNOWN = -2;
        @NonNull final String title;
        @NonNull final String body;
        /** 0 to 100 for a determinate bar; -1 for none, {@link #UNKNOWN} for one that says only that it goes on. */
        final int progress;
        final boolean error;
        @Nullable final String secondaryLabel;
        @Nullable final String primaryLabel;
        @Nullable final Runnable secondary;
        @Nullable final Runnable primary;
        /** The primary button is the filled one (Download); otherwise the quieter. */
        final boolean primaryFilled;
        /** "Not now", as a × at the end of the first line; null for what goes by itself. */
        @Nullable Runnable close;
        @DrawableRes int icon;

        Content(@NonNull String title, @NonNull String body, int progress, boolean error,
                @Nullable String secondaryLabel, @Nullable Runnable secondary,
                @Nullable String primaryLabel, @Nullable Runnable primary, boolean primaryFilled) {
            this.title = title;
            this.body = body;
            this.progress = progress;
            this.error = error;
            this.secondaryLabel = secondaryLabel;
            this.secondary = secondary;
            this.primaryLabel = primaryLabel;
            this.primary = primary;
            this.primaryFilled = primaryFilled;
            icon = error ? R.drawable.ic_assistant_error : 0;
        }

        @NonNull
        Content closes(@NonNull Runnable close) {
            this.close = close;
            return this;
        }

        @NonNull
        Content withIcon(@DrawableRes int icon) {
            this.icon = icon;
            return this;
        }

        /** The words and shape, without the actions. */
        boolean sameFace(@Nullable Content o) {
            return o != null && title.equals(o.title) && body.equals(o.body) && progress == o.progress
                && error == o.error && primaryFilled == o.primaryFilled && icon == o.icon
                && (close == null) == (o.close == null)
                && java.util.Objects.equals(secondaryLabel, o.secondaryLabel)
                && java.util.Objects.equals(primaryLabel, o.primaryLabel);
        }

        /** Said and answered on one line. */
        boolean isLine() {
            return (body.isEmpty() || folds()) && progress == -1 && secondaryLabel == null;
        }

        /** What went wrong is said on one line, and why once that is tapped. */
        boolean folds() {
            return error && !body.isEmpty() && progress == -1 && secondaryLabel == null;
        }

        /** Its one button stands beside the title where that leaves the title enough ({@code wide}). */
        boolean answersBeside(boolean wide) {
            return secondaryLabel == null && (wide || isLine());
        }
    }

    private final LinearLayout line;
    private final ImageView icon;
    private final TextView title;
    private final TextView body;
    private final LinearProgressIndicator progress;
    private final NoticeButtons buttons;
    private final MaterialButton secondary;
    private final MaterialButton primary;
    private final MaterialButton beside;
    private final ImageButton close;
    @Nullable private Content shown;
    /** What is folded away of it was asked for. */
    private boolean open;
    private AssistantUi.Palette palette;

    AssistantNoticeView(@NonNull Context context, @NonNull AssistantUi.Palette palette) {
        super(context);
        this.palette = palette;
        setOrientation(VERTICAL);
        line = new LinearLayout(context);
        line.setGravity(Gravity.CENTER_VERTICAL);
        line.setMinimumHeight(AssistantUi.dp(context, 48));
        icon = new ImageView(context);
        icon.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        int size = AssistantUi.dp(context, 20);
        LayoutParams ip = new LayoutParams(size, size);
        ip.setMarginEnd(AssistantUi.dp(context, 10));
        line.addView(icon, ip);
        title = AssistantUi.text(context);
        title.setPadding(0, AssistantUi.dp(context, 6), 0, AssistantUi.dp(context, 6));
        line.addView(title, new LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        beside = small(context);
        LayoutParams bp = new LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        bp.setMarginStart(AssistantUi.dp(context, 8));
        line.addView(beside, bp);
        close = AssistantUi.iconButton(context, R.drawable.ic_assistant_close, R.string.assistant_not_now, 0, 20f, 40f);
        line.addView(close, new LayoutParams(AssistantUi.dp(context, 40), AssistantUi.dp(context, 48)));
        addView(line, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        body = AssistantUi.text(context);
        addView(body, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        progress = new LinearProgressIndicator(context);
        progress.setIndeterminate(false);
        progress.setMax(100);
        progress.setTrackThickness(AssistantUi.dp(context, 4));
        progress.setTrackCornerRadius(AssistantUi.dp(context, 2));
        LayoutParams progressParams = new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        progressParams.topMargin = AssistantUi.dp(context, 8);
        addView(progress, progressParams);
        buttons = new NoticeButtons(context);
        secondary = small(context);
        primary = small(context);
        buttons.addView(secondary, new LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        LayoutParams pp = new LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        pp.setMarginStart(AssistantUi.dp(context, 8));
        buttons.addView(primary, pp);
        LayoutParams buttonsParams = new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        buttonsParams.topMargin = AssistantUi.dp(context, 4);
        addView(buttons, buttonsParams);
        secondary.setOnClickListener(v -> run(shown == null ? null : shown.secondary));
        primary.setOnClickListener(v -> run(shown == null ? null : shown.primary));
        beside.setOnClickListener(v -> run(shown == null ? null : shown.primary));
        close.setOnClickListener(v -> run(shown == null ? null : shown.close));
        View.OnClickListener unfolds = v -> {
            open = !open;
            setPalette(this.palette);
        };
        title.setOnClickListener(unfolds);
        body.setOnClickListener(unfolds);
        title.setAccessibilityDelegate(new AccessibilityDelegate() {
            @Override public void onInitializeAccessibilityNodeInfo(@NonNull View host, @NonNull android.view.accessibility.AccessibilityNodeInfo info) {
                super.onInitializeAccessibilityNodeInfo(host, info);
                AssistantThreadAdapter.sayTap(host, info, open);
            }
        });
        setVisibility(GONE);
        setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
    }

    private static void run(@Nullable Runnable action) {
        if (action != null) action.run();
    }

    /** 34 dp to see, as tall as a finger to touch. */
    @NonNull
    private static MaterialButton small(@NonNull Context context) {
        MaterialButton b = AssistantUi.pill(context);
        int inset = AssistantUi.dp(context, 5), side = AssistantUi.dp(context, 14);
        b.setInsetTop(inset);
        b.setInsetBottom(inset);
        b.setPadding(side, 0, side, 0);
        return b;
    }

    void setPalette(@NonNull AssistantUi.Palette p) {
        palette = p;
        if (shown != null) draw(shown);
    }

    /** Shows {@code content}, or hides the notice for null. */
    void show(@Nullable Content content) {
        if (content == null) {
            shown = null;
            AssistantUi.setVisible(this, false);
            return;
        }
        boolean same = content.sameFace(shown) && getVisibility() == VISIBLE;
        if (!same && getVisibility() == VISIBLE && shown != null || getVisibility() != VISIBLE) open = false;
        // The actions are the newest's either way.
        shown = content;
        if (same) return;
        draw(content);
    }

    private void draw(@NonNull Content content) {
        boolean folds = content.folds(), isLine = content.isLine() && !(folds && open);
        title.setClickable(folds);
        body.setClickable(folds);
        int side = AssistantUi.dp(this, 14);
        setPaddingRelative(side, isLine ? 0 : AssistantUi.dp(this, 4), content.close != null ? AssistantUi.dp(this, 4) : side,
            isLine ? 0 : AssistantUi.dp(this, 8));
        int back = content.close != null ? AssistantUi.dp(this, 10) : 0;
        for (View v : new View[] {body, progress, buttons}) {
            LayoutParams p = (LayoutParams) v.getLayoutParams();
            p.setMarginEnd(back);
            // Given again, or the end it was resolved to stays.
            v.setLayoutParams(p);
        }
        if (isLine) AssistantUi.bodySmall(title, palette.onSurface);
        else AssistantUi.typeWeight(title, 15f, 20f, 600, palette.onSurface);
        AssistantUi.bodySmall(body, palette.onSurfaceVariant);
        // The type's leading would part a two-line title more than the title and the text under it.
        title.setLineSpacing(0f, 1f);
        body.setLineSpacing(0f, 1f);
        AssistantUi.setText(title, content.title);
        AssistantUi.setVisible(icon, content.icon != 0);
        if (content.icon != 0) icon.setImageResource(content.icon);
        ImageViewCompat.setImageTintList(icon, ColorStateList.valueOf(content.error ? palette.error : palette.onSurfaceVariant));
        AssistantUi.setVisible(close, content.close != null);
        AssistantUi.tint(close, palette.onSurfaceVariant);
        AssistantUi.setVisible(body, !content.body.isEmpty() && (!folds || open));
        AssistantUi.setText(body, content.body);
        boolean unknown = content.progress == Content.UNKNOWN;
        // It changes its kind only while it is out of sight.
        if (progress.isIndeterminate() != unknown) {
            AssistantUi.setVisible(progress, false);
            progress.setIndeterminate(unknown);
        }
        AssistantUi.setVisible(progress, content.progress != -1);
        if (unknown) {
            progress.setIndicatorColor(palette.primary);
            progress.setTrackColor(ColorUtils.setAlphaComponent(palette.primary, 61));
        } else if (content.progress >= 0) {
            progress.setIndicatorColor(palette.primary);
            progress.setTrackColor(ColorUtils.setAlphaComponent(palette.primary, 61));
            progress.setProgressCompat(content.progress, false);
        }
        boolean besides = content.answersBeside(wide);
        button(beside, besides ? content.primaryLabel : null, content.primaryFilled);
        // On a line of its own a second colour would shout: the words are enough.
        if (folds) {
            beside.setBackgroundTintList(ColorStateList.valueOf(0));
            beside.setTextColor(palette.primary);
        }
        button(primary, besides ? null : content.primaryLabel, content.primaryFilled);
        button(secondary, content.secondaryLabel, false);
        // Beside another, it is a word in the accent.
        secondary.setBackgroundTintList(ColorStateList.valueOf(0));
        secondary.setTextColor(palette.primary);
        AssistantUi.setVisible(buttons, !besides && (content.primaryLabel != null || content.secondaryLabel != null));
        AssistantUi.setVisible(this, true);
    }

    /** On its side the page is low and wide: what can stand beside goes there. */
    private boolean wide = isWide(getResources().getConfiguration());

    private static boolean isWide(@NonNull android.content.res.Configuration config) {
        return config.orientation == android.content.res.Configuration.ORIENTATION_LANDSCAPE;
    }

    @Override
    protected void onConfigurationChanged(android.content.res.Configuration config) {
        super.onConfigurationChanged(config);
        if (wide == isWide(config)) return;
        wide = !wide;
        setPalette(palette);
    }

    private void button(@NonNull MaterialButton button, @Nullable String label, boolean filled) {
        AssistantUi.setVisible(button, label != null);
        if (label == null) return;
        button.setText(label);
        if (filled) AssistantUi.filled(button, palette);
        else AssistantUi.tonal(button, palette);
        button.setTextSize(14f);
    }
}
