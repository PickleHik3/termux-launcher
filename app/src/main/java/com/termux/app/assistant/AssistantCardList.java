package com.termux.app.assistant;

import android.content.Context;
import android.content.res.ColorStateList;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.DrawableRes;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.view.ViewCompat;
import androidx.core.widget.ImageViewCompat;

import com.termux.R;

/** What stands in one of the page's cards ({@link AssistantPopupCard}): a title, a line on it, and rows with an icon to tap. */
final class AssistantCardList {
    private static final float SIDE_DP = 20f, ROW_DP = 48f, ICON_DP = 22f, FOOT_DP = 40f;

    @NonNull final LinearLayout view;
    @NonNull private final AssistantUi.Palette palette;

    AssistantCardList(@NonNull Context context, @NonNull AssistantUi.Palette palette) {
        this.palette = palette;
        view = new LinearLayout(context);
        view.setOrientation(LinearLayout.VERTICAL);
        view.setPadding(0, AssistantUi.dp(context, 8), 0, AssistantUi.dp(context, 8));
    }

    @NonNull
    AssistantCardList title(@NonNull String words) {
        TextView title = AssistantUi.text(view.getContext());
        AssistantUi.typeWeight(title, 16f, 22f, 600, palette.onSurface);
        title.setText(words);
        title.setSingleLine(true);
        // A path is told by its end.
        title.setEllipsize(TextUtils.TruncateAt.START);
        int side = AssistantUi.dp(view, SIDE_DP);
        title.setPadding(side, AssistantUi.dp(view, 10), side, AssistantUi.dp(view, 4));
        ViewCompat.setAccessibilityHeading(title, true);
        view.addView(title, wide());
        return this;
    }

    @NonNull
    AssistantCardList note(@NonNull String words) {
        TextView note = AssistantUi.text(view.getContext());
        AssistantUi.bodySmall(note, palette.onSurfaceVariant);
        note.setText(words);
        int side = AssistantUi.dp(view, SIDE_DP);
        note.setPadding(side, 0, side, AssistantUi.dp(view, 8));
        view.addView(note, wide());
        return this;
    }

    /** A row for a chat: its title, what it says in the accent under that, null for nothing, and small at its end. */
    @NonNull
    AssistantCardList chat(@NonNull String title, @Nullable String says, @NonNull String end, @NonNull Runnable tap) {
        LinearLayout row = add(0, title, says, palette.primary, tap);
        if (end.isEmpty()) return this;
        TextView last = AssistantUi.text(view.getContext());
        AssistantUi.type(last, 13f, 18f, false, palette.onSurfaceVariant);
        last.setSingleLine(true);
        last.setText(end);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMarginStart(AssistantUi.dp(view, 12));
        row.addView(last, lp);
        return this;
    }

    /**
     * @param icon 0 for none
     * @param says a second line; null for none
     * @param end an icon at the row's end; 0 for none
     * @param tap null for a row that can do nothing now: it is quiet, and its second line says why
     */
    @NonNull
    AssistantCardList row(@DrawableRes int icon, @NonNull String name, @Nullable String says, @DrawableRes int end, @Nullable Runnable tap) {
        LinearLayout row = add(icon, name, says, palette.onSurfaceVariant, tap);
        if (end != 0) {
            LinearLayout.LayoutParams ep = size();
            ep.setMarginStart(AssistantUi.dp(view, 12));
            row.addView(icon(end, end == R.drawable.ic_rl_check ? palette.primary : palette.onSurfaceVariant), ep);
            row.setSelected(end == R.drawable.ic_rl_check);
        }
        return this;
    }

    /** A row that begins something, in the accent. */
    @NonNull
    AssistantCardList accented(@DrawableRes int icon, @NonNull String name, @NonNull Runnable tap) {
        add(icon, name, null, 0, palette.primary, tap);
        return this;
    }

    @NonNull
    private LinearLayout add(@DrawableRes int icon, @NonNull String name, @Nullable String says, int saysColour, @Nullable Runnable tap) {
        return add(icon, name, says, saysColour, tap == null ? palette.onSurfaceVariant : palette.onSurface, tap);
    }

    @NonNull
    private LinearLayout add(@DrawableRes int icon, @NonNull String name, @Nullable String says, int saysColour, int colour, @Nullable Runnable tap) {
        Context c = view.getContext();
        LinearLayout row = new LinearLayout(c);
        row.setGravity(Gravity.CENTER_VERTICAL);
        int side = AssistantUi.dp(c, SIDE_DP), over = AssistantUi.dp(c, 6);
        row.setPadding(side, over, side, over);
        row.setMinimumHeight(AssistantUi.dp(c, ROW_DP));
        if (icon != 0) row.addView(icon(icon, colour), size());
        LinearLayout words = new LinearLayout(c);
        words.setOrientation(LinearLayout.VERTICAL);
        TextView title = AssistantUi.text(c);
        AssistantUi.body(title, colour);
        title.setSingleLine(true);
        // A chat's title is read from its start; a path or a file's name is told by its end too.
        title.setEllipsize(icon == 0 ? TextUtils.TruncateAt.END : TextUtils.TruncateAt.MIDDLE);
        title.setText(name);
        words.addView(title);
        if (says != null) {
            TextView second = AssistantUi.text(c);
            AssistantUi.bodySmall(second, saysColour);
            second.setText(says);
            words.addView(second);
        }
        LinearLayout.LayoutParams wp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        if (icon != 0) wp.setMarginStart(AssistantUi.dp(c, 16));
        row.addView(words, wp);
        if (tap != null) {
            row.setBackground(androidx.appcompat.content.res.AppCompatResources.getDrawable(c, AssistantUi.selectable(c)));
            row.setOnClickListener(v -> tap.run());
        } else {
            row.setEnabled(false);
        }
        view.addView(row, wide());
        return row;
    }

    /** A row that is only words, told by their beginning. */
    @NonNull
    AssistantCardList words(@NonNull String said, @NonNull Runnable tap) {
        Context c = view.getContext();
        TextView row = AssistantUi.text(c);
        AssistantUi.body(row, palette.onSurface);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setSingleLine(true);
        row.setEllipsize(TextUtils.TruncateAt.END);
        row.setText(said);
        int side = AssistantUi.dp(c, SIDE_DP), over = AssistantUi.dp(c, 6);
        row.setPadding(side, over, side, over);
        row.setMinHeight(AssistantUi.dp(c, ROW_DP));
        row.setBackground(androidx.appcompat.content.res.AppCompatResources.getDrawable(c, AssistantUi.selectable(c)));
        row.setOnClickListener(v -> tap.run());
        view.addView(row, wide());
        return this;
    }

    /** Between two groups of rows. */
    @NonNull
    AssistantCardList rule() {
        View line = new View(view.getContext());
        line.setBackgroundColor(palette.outlineVariant);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Math.max(1, AssistantUi.dp(view, 0.8f)));
        lp.topMargin = lp.bottomMargin = AssistantUi.dp(view, 4);
        view.addView(line, lp);
        return this;
    }

    /** What is said at the card's foot, small: at its start, with what a tap on that does or null, and at its end. */
    @NonNull
    AssistantCardList foot(@NonNull String start, @Nullable Runnable tap, @NonNull String end) {
        Context c = view.getContext();
        LinearLayout row = new LinearLayout(c);
        int side = AssistantUi.dp(c, SIDE_DP), high = AssistantUi.dp(c, FOOT_DP);
        TextView first = AssistantUi.text(c), last = AssistantUi.text(c);
        AssistantUi.type(first, 13f, 18f, false, palette.onSurfaceVariant);
        AssistantUi.type(last, 13f, 18f, false, palette.onSurfaceVariant);
        first.setGravity(Gravity.CENTER_VERTICAL);
        last.setGravity(Gravity.CENTER_VERTICAL | Gravity.END);
        first.setMinHeight(high);
        last.setMinHeight(high);
        first.setPaddingRelative(side, 0, AssistantUi.dp(c, 8), 0);
        last.setPaddingRelative(AssistantUi.dp(c, 8), 0, side, 0);
        first.setText(start);
        last.setText(end);
        if (tap != null) {
            first.setBackground(androidx.appcompat.content.res.AppCompatResources.getDrawable(c, AssistantUi.selectable(c)));
            first.setOnClickListener(v -> tap.run());
        }
        row.addView(first, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        row.addView(last, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        view.addView(row, wide());
        return this;
    }

    @NonNull
    private ImageView icon(@DrawableRes int icon, int tint) {
        ImageView v = new ImageView(view.getContext());
        v.setImageResource(icon);
        v.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        ImageViewCompat.setImageTintList(v, ColorStateList.valueOf(tint));
        return v;
    }

    @NonNull
    private LinearLayout.LayoutParams size() {
        int size = AssistantUi.dp(view, ICON_DP);
        return new LinearLayout.LayoutParams(size, size);
    }

    private static LinearLayout.LayoutParams wide() {
        return new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
    }
}
