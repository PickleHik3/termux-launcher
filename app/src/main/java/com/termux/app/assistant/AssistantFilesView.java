package com.termux.app.assistant;

import android.annotation.SuppressLint;
import android.content.Context;
import android.content.res.ColorStateList;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.TextUtils;
import android.text.style.ForegroundColorSpan;
import android.view.View;
import android.view.ViewGroup;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;

import com.termux.R;

import java.io.File;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** What an answer made and changed, under its words: a tile for each file, pushed sideways, with what came and went in it (ADR 0099). */
@SuppressLint("ViewConstructor")
final class AssistantFilesView extends HorizontalScrollView {

    interface Actions {
        /** All the changes, from {@code path} on. */
        void show(@NonNull String path);

        void held(@NonNull View at, @NonNull File file);
    }

    private static final int WIDE_DP = 136, HIGH_DP = 88, RADIUS_DP = 20, GAP_DP = 7, SIDE_DP = 14, ICON_DP = 22;

    private final Actions actions;
    private final LinearLayout row;
    private List<AssistantJob.Change> shown = Collections.emptyList();

    AssistantFilesView(@NonNull Context context, @NonNull Actions actions) {
        super(context);
        this.actions = actions;
        setHorizontalScrollBarEnabled(false);
        setOverScrollMode(OVER_SCROLL_NEVER);
        setClipToPadding(false);
        row = new LinearLayout(context);
        addView(row, new LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
    }

    void show(@NonNull List<AssistantJob.Change> changes, @NonNull AssistantUi.Palette p) {
        if (!changes.equals(shown)) scrollTo(0, 0);
        shown = changes;
        row.removeAllViews();
        setFillViewport(p.plain);
        if (p.plain) {
            row.addView(together(changes, p), new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            return;
        }
        for (AssistantJob.Change each : changes) {
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(AssistantUi.dp(this, WIDE_DP), ViewGroup.LayoutParams.WRAP_CONTENT);
            if (row.getChildCount() > 0) lp.setMarginStart(AssistantUi.dp(this, GAP_DP));
            View tile = tile(each, name(each, changes), p);
            // Taller where its words are large.
            tile.setMinimumHeight(AssistantUi.dp(this, HIGH_DP));
            row.addView(tile, lp);
        }
    }

    /** The name of the file; two of a name are told apart by their folders. */
    @NonNull
    static String name(@NonNull AssistantJob.Change change, @NonNull List<AssistantJob.Change> among) {
        File file = new File(change.path);
        Set<String> others = new HashSet<>();
        for (AssistantJob.Change each : among) if (each != change) others.add(new File(each.path).getName());
        return others.contains(file.getName()) && file.getParentFile() != null ? file.getParentFile().getName() + "/" + file.getName() : file.getName();
    }

    /** "+2 −1", each in its colour; or that it was put back. */
    @NonNull
    static CharSequence count(@NonNull Context c, @NonNull AssistantJob.Change change, @NonNull AssistantUi.Palette p) {
        return change.isUndone() ? c.getString(R.string.assistant_card_undone) : came(change.plus, change.minus, p);
    }

    @NonNull
    private static CharSequence came(int plus, int minus, @NonNull AssistantUi.Palette p) {
        SpannableStringBuilder out = new SpannableStringBuilder();
        if (plus > 0) {
            out.append("+").append(String.valueOf(plus));
            out.setSpan(new ForegroundColorSpan(p.success), 0, out.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        }
        if (minus > 0) {
            int from = out.length() == 0 ? 0 : out.append(" ").length();
            out.append("−").append(String.valueOf(minus));
            out.setSpan(new ForegroundColorSpan(p.stepLoseInk), from, out.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        }
        return out;
    }

    /** In the Dock: all of them on one line, which opens the changes. */
    @NonNull
    private View together(@NonNull List<AssistantJob.Change> changes, @NonNull AssistantUi.Palette p) {
        Context c = getContext();
        int plus = 0, minus = 0;
        boolean undone = true;
        for (AssistantJob.Change each : changes) {
            undone &= each.isUndone();
            if (each.isUndone()) continue;
            plus += each.plus;
            minus += each.minus;
        }
        LinearLayout line = new LinearLayout(c);
        line.setGravity(android.view.Gravity.CENTER_VERTICAL);
        line.setMinimumHeight(AssistantUi.dp(c, 48));
        int hair = Math.max(1, AssistantUi.dp(c, 1));
        line.setBackground(new android.graphics.drawable.LayerDrawable(new android.graphics.drawable.Drawable[] {
            AssistantUi.fill(p.hair(), 0), AssistantUi.fill(p.hair(), 0), new android.graphics.drawable.RippleDrawable(ColorStateList.valueOf(p.fillStrong()), null, AssistantUi.fill(android.graphics.Color.WHITE, 0))}) {{
            setLayerGravity(0, android.view.Gravity.TOP);
            setLayerHeight(0, hair);
            setLayerGravity(1, android.view.Gravity.BOTTOM);
            setLayerHeight(1, hair);
        }});
        TextView named = AssistantUi.text(c), count = AssistantUi.text(c);
        AssistantUi.type(named, 15f, 20f, false, p.onSurface);
        named.setSingleLine(true);
        named.setEllipsize(TextUtils.TruncateAt.MIDDLE);
        named.setText(changes.size() == 1 ? name(changes.get(0), changes)
            : c.getResources().getQuantityString(R.plurals.assistant_files_changed, changes.size(), changes.size()));
        line.addView(named, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        AssistantUi.type(count, 14f, 20f, false, p.onSurfaceVariant);
        count.setText(undone ? c.getString(R.string.assistant_card_undone) : came(plus, minus, p));
        line.addView(count);
        ImageView more = new ImageView(c);
        more.setImageResource(R.drawable.ic_assistant_arrow_end);
        more.setColorFilter(p.onSurfaceVariant);
        more.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        LinearLayout.LayoutParams mp = new LinearLayout.LayoutParams(AssistantUi.dp(c, 20), AssistantUi.dp(c, 20));
        mp.setMarginStart(AssistantUi.dp(c, 6));
        line.addView(more, mp);
        line.setContentDescription(named.getText() + ", " + count.getText());
        line.setOnClickListener(v -> actions.show(changes.get(0).path));
        return line;
    }

    @NonNull
    private View tile(@NonNull AssistantJob.Change change, @NonNull String name, @NonNull AssistantUi.Palette p) {
        Context c = getContext();
        LinearLayout tile = new LinearLayout(c);
        tile.setOrientation(LinearLayout.VERTICAL);
        int side = AssistantUi.dp(c, SIDE_DP), radius = AssistantUi.dp(c, RADIUS_DP);
        tile.setPadding(side, AssistantUi.dp(c, 12), side, AssistantUi.dp(c, 10));
        tile.setBackground(new android.graphics.drawable.RippleDrawable(ColorStateList.valueOf(p.fillStrong()), AssistantUi.fill(p.stepLook, radius), null));
        ImageView icon = new ImageView(c);
        icon.setImageResource(R.drawable.ic_ms_description);
        icon.setColorFilter(p.onSurface);
        icon.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        tile.addView(icon, new LinearLayout.LayoutParams(AssistantUi.dp(c, ICON_DP), AssistantUi.dp(c, ICON_DP)));
        tile.addView(new View(c), new LinearLayout.LayoutParams(0, 0, 1f));
        TextView named = AssistantUi.text(c), count = AssistantUi.text(c);
        AssistantUi.type(named, 14.5f, 19f, false, p.onSurface);
        named.setSingleLine(true);
        named.setEllipsize(TextUtils.TruncateAt.MIDDLE);
        named.setText(name);
        tile.addView(named);
        AssistantUi.type(count, 13f, 18f, false, p.onSurfaceVariant);
        count.setSingleLine(true);
        count.setText(count(c, change, p));
        tile.addView(count);
        tile.setContentDescription(name + ", " + count.getText());
        tile.setOnClickListener(v -> actions.show(change.path));
        tile.setOnLongClickListener(v -> {
            actions.held(tile, new File(change.path));
            return true;
        });
        return tile;
    }
}
