package com.termux.app.assistant;

import android.content.Context;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.core.graphics.ColorUtils;

import com.termux.R;

import java.io.File;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** What an answer made, under its words: a row for each file, which opens it, and at its end the way to its folder (ADR 0092 §7). */
final class AssistantFilesView extends LinearLayout {

    interface Actions {
        void open(@NonNull File file);

        void openFolderOf(@NonNull File file);
    }

    /** Of more than these the rest is one row, until it is tapped. */
    private static final int MOST = 3;
    private static final int ROW_DP = 48, RADIUS_DP = 12, GAP_DP = 3, ICON_DP = 20, START_DP = 14, BESIDE_DP = 12;

    private final Actions actions;
    /** The answers of which all are shown. */
    private final Set<Long> open;

    AssistantFilesView(@NonNull Context context, @NonNull Set<Long> open, @NonNull Actions actions) {
        super(context);
        this.open = open;
        this.actions = actions;
        setOrientation(VERTICAL);
    }

    /** The files of {@code files} that were made and still open, with how many lines each has. Whether there is one. */
    boolean show(long messageId, @NonNull Map<String, Integer> files, @NonNull AssistantUi.Palette p) {
        removeAllViews();
        List<File> made = new ArrayList<>();
        for (Map.Entry<String, Integer> each : files.entrySet()) {
            File file = new File(each.getKey());
            if (each.getValue() >= 0 && AssistantFiles.opens(getContext(), file)) made.add(file);
        }
        Set<String> names = new HashSet<>(), twice = new HashSet<>();
        for (File each : made) if (!names.add(each.getName())) twice.add(each.getName());
        // A row that says that there is one more would take that one's place.
        int most = made.size() <= MOST + 1 || open.contains(messageId) ? made.size() : MOST;
        for (File each : made.subList(0, most)) {
            // Two of a name are told apart by their folders.
            String name = twice.contains(each.getName()) && each.getParentFile() != null ? each.getParentFile().getName() + "/" + each.getName() : each.getName();
            add(row(each, name, files.get(each.getPath()), p));
        }
        if (most < made.size()) add(more(messageId, files, made.size() - most, p));
        return !made.isEmpty();
    }

    private void add(@NonNull View row) {
        LayoutParams lp = new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = getChildCount() == 0 ? 0 : AssistantUi.dp(this, GAP_DP);
        addView(row, lp);
    }

    @NonNull
    private LinearLayout line(@NonNull AssistantUi.Palette p) {
        Context c = getContext();
        LinearLayout row = new LinearLayout(c);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setMinimumHeight(AssistantUi.dp(c, ROW_DP));
        row.setPaddingRelative(AssistantUi.dp(c, START_DP), 0, 0, 0);
        row.setBackground(new android.graphics.drawable.RippleDrawable(android.content.res.ColorStateList.valueOf(ColorUtils.setAlphaComponent(p.onSurface, 31)),
            AssistantUi.fill(ColorUtils.setAlphaComponent(p.onSurface, 15), AssistantUi.dp(c, RADIUS_DP)), null));
        return row;
    }

    @NonNull
    private View row(@NonNull File file, @NonNull String name, int lines, @NonNull AssistantUi.Palette p) {
        Context c = getContext();
        LinearLayout row = line(p);
        ImageView icon = new ImageView(c);
        icon.setImageResource(R.drawable.ic_ms_description);
        icon.setColorFilter(p.primary);
        icon.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        row.addView(icon, new LayoutParams(AssistantUi.dp(c, ICON_DP), AssistantUi.dp(c, ICON_DP)));
        TextView named = AssistantUi.mono(c, 14f);
        named.setIncludeFontPadding(false);
        named.setTextColor(p.onSurface);
        named.setSingleLine(true);
        named.setEllipsize(TextUtils.TruncateAt.MIDDLE);
        named.setText(name);
        // As wide as it is, and of one that is too long the name gives way: a weight takes from it what is missing.
        LinearLayout words = new LinearLayout(c);
        words.addView(named, new LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        TextView count = AssistantUi.text(c);
        AssistantUi.meta(count, p.onSurfaceVariant);
        count.setSingleLine(true);
        String has = c.getResources().getQuantityString(R.plurals.assistant_file_lines, lines, lines);
        count.setText(has);
        LayoutParams cp = new LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        cp.setMarginStart(AssistantUi.dp(c, BESIDE_DP));
        words.addView(count, cp);
        FrameLayout room = new FrameLayout(c);
        room.addView(words, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        LayoutParams rp = new LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        rp.setMarginStart(AssistantUi.dp(c, BESIDE_DP));
        row.addView(room, rp);
        ImageButton folder = AssistantUi.iconButton(c, R.drawable.ic_ms_terminal, R.string.assistant_file_folder, p.primary, 20f, ROW_DP);
        folder.setOnClickListener(v -> actions.openFolderOf(file));
        row.addView(folder, new LayoutParams(AssistantUi.dp(c, ROW_DP), AssistantUi.dp(c, ROW_DP)));
        row.setContentDescription(name + ", " + has);
        androidx.core.view.ViewCompat.replaceAccessibilityAction(row, androidx.core.view.accessibility.AccessibilityNodeInfoCompat.AccessibilityActionCompat.ACTION_CLICK,
            c.getString(R.string.action_hyperlink_open), null);
        row.setOnClickListener(v -> actions.open(file));
        return row;
    }

    @NonNull
    private View more(long messageId, @NonNull Map<String, Integer> files, int count, @NonNull AssistantUi.Palette p) {
        Context c = getContext();
        LinearLayout row = line(p);
        TextView says = AssistantUi.text(c);
        AssistantUi.bodySmall(says, p.onSurfaceVariant);
        says.setText(c.getResources().getQuantityString(R.plurals.assistant_files_more, count, count));
        LayoutParams lp = new LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        lp.setMarginStart(AssistantUi.dp(c, ICON_DP + BESIDE_DP));
        row.addView(says, lp);
        row.setOnClickListener(v -> {
            open.add(messageId);
            show(messageId, files, p);
        });
        return row;
    }
}
