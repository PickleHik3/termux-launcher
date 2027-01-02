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
    static final float SIDE_DP = 20f;
    private static final float ROW_DP = 50f, ICON_DP = 22f, FOOT_DP = 40f;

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
        AssistantUi.typeWeight(title, 16.5f, 22f, 600, palette.onSurface);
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
        AssistantUi.rowSmall(note, palette.onSurfaceVariant);
        note.setText(words);
        int side = AssistantUi.dp(view, SIDE_DP);
        note.setPadding(side, 0, side, AssistantUi.dp(view, 8));
        view.addView(note, wide());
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
        LinearLayout row = add(icon, name, says, tap);
        if (end != 0) {
            end(row, end, end == R.drawable.ic_rl_check ? palette.primary : palette.onSurfaceVariant);
            row.setSelected(end == R.drawable.ic_rl_check);
        }
        return this;
    }

    @NonNull
    private LinearLayout add(@DrawableRes int icon, @NonNull String name, @Nullable String says, @Nullable Runnable tap) {
        int colour = tap == null ? palette.onSurfaceVariant : palette.onSurface;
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
        AssistantUi.row(title, colour);
        title.setSingleLine(true);
        // A path or a file's name is told by its end too.
        title.setEllipsize(TextUtils.TruncateAt.MIDDLE);
        title.setText(name);
        words.addView(title);
        if (says != null) {
            TextView second = AssistantUi.text(c);
            AssistantUi.rowSmall(second, palette.onSurfaceVariant);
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

    /** What the rows under it are, small. */
    @NonNull
    AssistantCardList head(@androidx.annotation.StringRes int words) {
        TextView head = AssistantUi.text(view.getContext());
        AssistantUi.rowSmall(head, palette.onSurfaceVariant);
        head.setText(words);
        int side = AssistantUi.dp(view, SIDE_DP);
        head.setPadding(side, AssistantUi.dp(view, 6), side, AssistantUi.dp(view, 4));
        ViewCompat.setAccessibilityHeading(head, true);
        view.addView(head, wide());
        return this;
    }

    /**
     * Something to pick, its words told whole, with what it is at the row's end as in the list of models.
     *
     * @param says a second line; null for none
     * @param gets a tap downloads it first
     */
    @NonNull
    AssistantCardList pick(@NonNull String name, @Nullable String says, @DrawableRes int glyph, boolean gets, @NonNull Runnable tap) {
        LinearLayout row = whole(name, palette.onSurface, says, palette.onSurfaceVariant, tap);
        if (gets) {
            end(row, R.drawable.ic_ms_download, palette.onSurfaceVariant);
            ViewCompat.replaceAccessibilityAction(row, androidx.core.view.accessibility.AccessibilityNodeInfoCompat.AccessibilityActionCompat.ACTION_CLICK,
                view.getContext().getString(R.string.assistant_download), null);
        }
        end(row, glyph, palette.onSurfaceVariant);
        return this;
    }

    /** Something to do, in the accent. {@code wrong}: what came of it the last time, "" for nothing. {@code tap}: null while it is being done. */
    @NonNull
    AssistantCardList does(@NonNull String name, @NonNull String wrong, @DrawableRes int glyph, @Nullable Runnable tap) {
        end(whole(name, tap == null ? palette.onSurfaceVariant : palette.primary, wrong.isEmpty() ? null : wrong, palette.error, tap), glyph, palette.onSurfaceVariant);
        return this;
    }

    /** As {@link #add}, with all of its words. */
    @NonNull
    private LinearLayout whole(@NonNull String name, int colour, @Nullable String says, int saysColour, @Nullable Runnable tap) {
        LinearLayout row = add(0, name, says, tap), words = (LinearLayout) row.getChildAt(0);
        TextView title = (TextView) words.getChildAt(0);
        title.setSingleLine(false);
        title.setEllipsize(null);
        title.setTextColor(colour);
        if (says != null) ((TextView) words.getChildAt(1)).setTextColor(saysColour);
        return row;
    }

    private void end(@NonNull LinearLayout row, @DrawableRes int glyph, int tint) {
        LinearLayout.LayoutParams lp = size();
        lp.setMarginStart(AssistantUi.dp(view, 12));
        row.addView(icon(glyph, tint), lp);
    }

    /** A row that is only words, told by their beginning. */
    @NonNull
    AssistantCardList words(@NonNull String said, @NonNull Runnable tap) {
        Context c = view.getContext();
        TextView row = AssistantUi.text(c);
        AssistantUi.row(row, palette.onSurface);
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
        line.setBackgroundColor(palette.hair());
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Math.max(1, AssistantUi.dp(view, 0.8f)));
        int side = AssistantUi.dp(view, SIDE_DP), over = AssistantUi.dp(view, 6);
        lp.setMargins(side, over, side, over);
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
