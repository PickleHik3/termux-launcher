package com.termux.app.assistant;

import android.content.Context;
import android.content.res.ColorStateList;
import android.text.Editable;
import android.text.InputType;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.text.style.ForegroundColorSpan;
import android.text.style.TypefaceSpan;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.DrawableRes;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.VisibleForTesting;
import androidx.core.graphics.ColorUtils;
import androidx.core.widget.ImageViewCompat;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.termux.R;

import java.io.File;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * The card at the field's folder, in which the chat gets another one to work in: a search over every folder in home, and
 * under it the chat's own folder, those used before and those the terminals are in, and home's, each written as its path.
 * A tap on a folder takes it; the arrow at its end shows what is in it.
 */
final class AssistantFolderCard {
    private static final float WIDTH_DP = 330f, SIDE_DP = 20f, ROW_DP = 50f, ICON_DP = 22f, MOST_DP = 424f;
    /** As many folders used before, or in a terminal, are offered. */
    private static final int FEW = 5;
    private static final int MOST_FOUND = 60;
    /** Between two looks at what the search has found so far, ms. */
    private static final long LOOK_MS = 150L;

    interface Host {
        /** The chat's folder of the user's; null for its own. */
        @Nullable String folder();

        /** The chat's own folder. */
        @NonNull String ownFolder();

        /** Folders chats worked in, the newest first. Off the main thread. */
        @NonNull List<String> usedFolders();

        /** The user's terminals: the folder one is in is likely meant too. */
        @NonNull List<OpenTerminal> terminals();

        /** The chat works there from now on; null for its own folder. */
        void setFolder(@Nullable String path);

        /** The search took or lost the focus, or was tapped again: the launcher's keyboard follows. */
        void searches(boolean focused);

        /** Whether the launcher's keyboard is at this point of the screen. */
        boolean onKeyboard(float rawX, float rawY);

        /** Runs {@code work} off the main thread, then {@code then} on it. */
        void away(@NonNull Runnable work, @NonNull Runnable then);
    }

    /** What stands in one row of the list. */
    @VisibleForTesting
    static final class Row {
        /** Null for a line between two groups, and for the words that there is none. */
        @Nullable final File folder;
        @NonNull final String name;
        /** The folder the chat works in; and its name's part that was looked for, from and to. */
        boolean chosen;
        int from, to;
        /** An arrow shows what is in it. */
        boolean opens;
        /** It is the folder that is looked into: a tap goes back. */
        boolean back;

        Row(@Nullable File folder, @NonNull String name) {
            this.folder = folder;
            this.name = name;
        }

        boolean isLine() {
            return folder == null && name.isEmpty();
        }
    }

    @NonNull private final AssistantPopupCard card;
    @NonNull private final Host host;
    @NonNull private final File home;
    @Nullable private LinearLayout content;
    @Nullable private EditText search;
    @Nullable private RecyclerView list;
    @Nullable private AssistantUi.Palette palette;
    @NonNull private List<Row> rows = Collections.emptyList();
    /** What stands there with nothing looked for. */
    @NonNull private List<Row> first = Collections.emptyList(), now = Collections.emptyList();
    /** Its walk ends when another takes its place, or the card is gone. */
    @Nullable private volatile FolderFinder finder;
    private boolean finding;
    private final Runnable look = this::find;

    AssistantFolderCard(@NonNull AssistantPopupCard card, @NonNull File home, @NonNull Host host) {
        this.card = card;
        this.home = home;
        this.host = host;
    }

    /** The search while it is typed into; null else. */
    @Nullable
    EditText typing() {
        return search != null && search.hasFocus() ? search : null;
    }

    void show(@NonNull Context c, @NonNull AssistantPopupCard.Anchor at, @NonNull AssistantUi.Palette p) {
        List<OpenTerminal> open = host.terminals();
        String folder = host.folder();
        List<String> likely = new ArrayList<>();
        List<File> homes = new ArrayList<>();
        host.away(() -> {
            List<String> in = new ArrayList<>();
            for (OpenTerminal terminal : open) {
                String cwd = terminal.shell.getCwd();
                if (cwd != null) in.add(cwd.length() > 1 && cwd.endsWith("/") ? cwd.substring(0, cwd.length() - 1) : cwd);
            }
            likely.addAll(likely(folder, host.usedFolders(), in));
            homes.addAll(FolderFinder.foldersIn(home));
        }, () -> {
            // It may have been changed meanwhile.
            first = rows(host.ownFolder(), host.folder(), likely, homes);
            open(c, at, p);
        });
    }

    /** The rows it opens with. */
    @VisibleForTesting
    @NonNull
    List<Row> rows(@NonNull String own, @Nullable String folder, @NonNull List<String> likely, @NonNull List<File> homes) {
        List<Row> out = new ArrayList<>();
        Row its = new Row(new File(own), shown(own, home));
        its.chosen = folder == null || folder.equals(own);
        out.add(its);
        for (String path : likely) {
            if (path.equals(own)) continue;
            Row row = new Row(new File(path), shown(path, home));
            row.chosen = path.equals(folder);
            out.add(row);
        }
        List<Row> more = new ArrayList<>();
        for (File each : homes) if (!likely.contains(each.getPath())) more.add(opens(each, shown(each.getPath(), home), folder));
        if (!more.isEmpty()) out.add(new Row(null, ""));
        out.addAll(more);
        return out;
    }

    @NonNull
    private static Row opens(@NonNull File folder, @NonNull String name, @Nullable String chosen) {
        Row row = new Row(folder, name);
        row.chosen = folder.getPath().equals(chosen);
        row.opens = true;
        return row;
    }

    /** The folder in use, those used last, those a terminal is in, and older ones; home is no project. */
    @VisibleForTesting
    @NonNull
    List<String> likely(@Nullable String now, @NonNull List<String> used, @NonNull List<String> open) {
        Set<String> out = new LinkedHashSet<>();
        if (now != null) out.add(now);
        List<String> offered = new ArrayList<>(used.subList(0, Math.min(2, used.size())));
        offered.addAll(open);
        offered.addAll(used);
        for (String path : offered) {
            if (out.size() >= FEW) break;
            if (!path.equals(home.getPath()) && !path.equals("/") && !AssistantSandbox.isIn(home, path) && new File(path).isDirectory()) out.add(path);
        }
        return new ArrayList<>(out);
    }

    /** {@code path} as a prompt writes it, with ~ for home. */
    @NonNull
    static String shown(@NonNull String path, @NonNull File home) {
        String at = home.getPath();
        return path.equals(at) ? "~" : path.startsWith(at + "/") ? "~" + path.substring(at.length()) : path;
    }

    // ------------------------------------------------------------------------------- the card

    private void open(@NonNull Context c, @NonNull AssistantPopupCard.Anchor at, @NonNull AssistantUi.Palette p) {
        palette = p;
        LinearLayout content = new LinearLayout(c);
        content.setOrientation(LinearLayout.VERTICAL);
        // The card's focus is its own to begin with: a search nobody tapped would bring the keyboard over the list.
        content.setFocusableInTouchMode(true);
        content.addView(searchBox(c, p));
        View line = new View(c);
        line.setBackgroundColor(p.hair());
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Math.max(1, AssistantUi.dp(c, 1)));
        int side = AssistantUi.dp(c, SIDE_DP);
        lp.setMargins(side, 0, side, AssistantUi.dp(c, 4));
        content.addView(line, lp);
        RecyclerView list = (RecyclerView) LayoutInflater.from(c).inflate(R.layout.assistant_model_list, content, false);
        list.setLayoutManager(new LinearLayoutManager(c));
        list.setItemAnimator(null);
        list.setAdapter(new Rows());
        content.addView(list);
        EditText field = search;
        rows = now = first;
        card.show(new AssistantPopupCard.Card(content, at, WIDTH_DP, c.getString(R.string.assistant_add_folder), p).types(host::onKeyboard).gone(() -> {
            if (this.content != content) return;
            content.removeCallbacks(look);
            this.content = null;
            this.list = null;
            if (search == field) search = null;
            finder = null;
        }));
        this.content = content;
        this.list = list;
        search = field;
    }

    @NonNull
    private View searchBox(@NonNull Context c, @NonNull AssistantUi.Palette p) {
        LinearLayout box = new LinearLayout(c);
        box.setGravity(Gravity.CENTER_VERTICAL);
        int high = AssistantUi.dp(c, 54);
        box.setPaddingRelative(AssistantUi.dp(c, SIDE_DP + 1), 0, AssistantUi.dp(c, 6), 0);
        ImageView mark = new ImageView(c);
        mark.setImageResource(R.drawable.ic_assistant_search);
        mark.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        ImageViewCompat.setImageTintList(mark, ColorStateList.valueOf(p.onSurfaceVariant));
        box.addView(mark, new LinearLayout.LayoutParams(AssistantUi.dp(c, 20), AssistantUi.dp(c, 20)));
        EditText field = new EditText(c);
        field.setBackground(null);
        AssistantUi.row(field, p.onSurface);
        field.setHint(R.string.assistant_folder_search);
        field.setHintTextColor(p.onSurfaceVariant);
        field.setSingleLine(true);
        // The launcher's own keyboard types into it (AssistantFieldKeys).
        field.setShowSoftInputOnFocus(false);
        field.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        field.setImeOptions(android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH | android.view.inputmethod.EditorInfo.IME_FLAG_NO_EXTRACT_UI);
        field.setPaddingRelative(AssistantUi.dp(c, 17), 0, 0, 0);
        box.addView(field, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f));
        ImageButton clear = AssistantUi.iconButton(c, R.drawable.ic_assistant_close, R.string.assistant_search_clear, p.onSurfaceVariant, 20f);
        clear.setVisibility(View.GONE);
        clear.setOnClickListener(v -> field.setText(""));
        box.addView(clear, new LinearLayout.LayoutParams(high, high));
        field.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) { }
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) { }
            @Override public void afterTextChanged(Editable s) {
                AssistantUi.setVisible(clear, s.length() > 0);
                find();
            }
        });
        field.setOnFocusChangeListener((v, focused) -> {
            if (focused) grow(AssistantUi.dp(c, MOST_DP));
            host.searches(focused);
        });
        field.setOnClickListener(v -> host.searches(true));
        search = field;
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, high);
        lp.topMargin = AssistantUi.dp(c, 5);
        box.setLayoutParams(lp);
        return box;
    }

    /** From now on it is so tall: what is typed changes the list, and the field stays where it is. */
    private void grow(int px) {
        if (content == null || content.getMinimumHeight() >= px) return;
        content.setMinimumHeight(px);
        card.refit();
    }

    private void set(@NonNull List<Row> next) {
        rows = next;
        if (list == null || content == null) return;
        if (list.getAdapter() != null) list.getAdapter().notifyDataSetChanged();
        list.scrollToPosition(0);
        grow(content.getHeight());
        card.refit();
    }

    // ------------------------------------------------------------------------------- looking for one

    private void find() {
        LinearLayout content = this.content;
        if (content == null || search == null) return;
        content.removeCallbacks(look);
        String words = search.getText().toString().trim();
        if (words.isEmpty()) {
            if (rows != now) set(now);
            return;
        }
        if (finder == null) {
            FolderFinder begun = finder = new FolderFinder(home);
            finding = true;
            host.away(() -> begun.walk(() -> finder == begun), () -> {
                if (finder != begun) return;
                finding = false;
                find();
            });
        }
        List<Row> found = found(finder.find(words, MOST_FOUND), words, host.folder());
        if (found.isEmpty() && !finding) found.add(new Row(null, content.getContext().getString(R.string.assistant_folder_none)));
        // Asked again as more are seen: a row under a finger stays.
        if (!same(found, rows)) set(found);
        if (finding) content.postDelayed(look, LOOK_MS);
    }

    @VisibleForTesting
    @NonNull
    List<Row> found(@NonNull List<File> folders, @NonNull String words, @Nullable String chosen) {
        List<Row> out = new ArrayList<>();
        for (File each : folders) {
            Row row = new Row(each, shown(each.getPath(), home));
            row.chosen = each.getPath().equals(chosen);
            int start = words.indexOf('/') >= 0 ? 0 : row.name.length() - each.getName().length();
            int at = FolderFinder.indexOf(row.name.substring(start), words);
            if (at >= 0) {
                row.from = start + at;
                row.to = row.from + words.length();
            }
            out.add(row);
        }
        return out;
    }

    private static boolean same(@NonNull List<Row> one, @NonNull List<Row> other) {
        if (one.size() != other.size()) return false;
        for (int i = 0; i < one.size(); i++) {
            Row a = one.get(i), b = other.get(i);
            if (!a.name.equals(b.name) || a.from != b.from || a.to != b.to || a.back != b.back) return false;
        }
        return true;
    }

    // ------------------------------------------------------------------------------- going through them

    /** What is in {@code folder}, in the place of the list; home's is the one it opened with. */
    private void browse(@NonNull File folder) {
        LinearLayout shown = content;
        List<File> inside = new ArrayList<>();
        host.away(() -> inside.addAll(FolderFinder.foldersIn(folder)), () -> {
            if (content != shown || shown == null || search == null) return;
            String chosen = host.folder();
            List<Row> next = new ArrayList<>();
            Row back = new Row(folder, shown(folder.getPath(), home));
            back.back = true;
            next.add(back);
            for (File each : inside) next.add(opens(each, each.getName(), chosen));
            if (inside.isEmpty()) next.add(new Row(null, shown.getContext().getString(R.string.assistant_folder_none)));
            now = next;
            if (search.length() > 0) search.setText("");
            set(now);
        });
    }

    private void leave(@NonNull File folder) {
        File up = folder.getParentFile();
        if (up == null || up.equals(home)) {
            now = first;
            set(now);
        } else {
            browse(up);
        }
    }

    private void pick(@NonNull File folder) {
        String path = folder.getPath();
        card.dismiss();
        host.setFolder(path.equals(host.ownFolder()) ? null : path);
    }

    private final class Rows extends RecyclerView.Adapter<Line> {
        @NonNull
        @Override
        public Line onCreateViewHolder(@NonNull ViewGroup parent, int type) {
            return new Line(parent.getContext());
        }

        @Override
        public void onBindViewHolder(@NonNull Line line, int position) {
            line.show(rows.get(position));
        }

        @Override
        public int getItemCount() {
            return rows.size();
        }
    }

    /** The view of a row: a folder, the way back, a line between two groups, or that there is none. */
    private final class Line extends RecyclerView.ViewHolder {
        private final LinearLayout folder;
        private final ImageView icon, check;
        private final TextView name;
        private final ImageButton inside;
        private final View rule;

        Line(@NonNull Context c) {
            super(new LinearLayout(c));
            LinearLayout whole = (LinearLayout) itemView;
            whole.setOrientation(LinearLayout.VERTICAL);
            whole.setLayoutParams(new RecyclerView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            LinearLayout row = new LinearLayout(c);
            whole.addView(row, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            folder = new LinearLayout(c);
            folder.setGravity(Gravity.CENTER_VERTICAL);
            folder.setMinimumHeight(AssistantUi.dp(c, ROW_DP));
            row.addView(folder, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            int size = AssistantUi.dp(c, ICON_DP);
            icon = image(c);
            folder.addView(icon, new LinearLayout.LayoutParams(size, size));
            name = AssistantUi.text(c);
            name.setSingleLine(true);
            LinearLayout.LayoutParams np = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            np.setMarginStart(AssistantUi.dp(c, 16));
            folder.addView(name, np);
            check = image(c);
            check.setImageResource(R.drawable.ic_rl_check);
            LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(size, size);
            cp.setMarginStart(AssistantUi.dp(c, 12));
            folder.addView(check, cp);
            inside = AssistantUi.iconButton(c, R.drawable.ic_assistant_arrow_end, R.string.assistant_folder_inside, 0, ICON_DP);
            row.addView(inside, new LinearLayout.LayoutParams(AssistantUi.dp(c, 56), AssistantUi.dp(c, ROW_DP)));
            rule = new View(c);
            LinearLayout.LayoutParams rp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Math.max(1, AssistantUi.dp(c, 0.8f)));
            int at = AssistantUi.dp(c, SIDE_DP), over = AssistantUi.dp(c, 6);
            rp.setMargins(at, over, at, over);
            whole.addView(rule, rp);
        }

        @NonNull
        private ImageView image(@NonNull Context c) {
            ImageView view = new ImageView(c);
            view.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            return view;
        }

        void show(@NonNull Row row) {
            AssistantUi.Palette p = palette;
            if (p == null) return;
            Context c = itemView.getContext();
            AssistantUi.setVisible(rule, row.isLine());
            rule.setBackgroundColor(p.hair());
            AssistantUi.setVisible((View) folder.getParent(), !row.isLine());
            if (row.isLine()) return;
            boolean none = row.folder == null;
            AssistantUi.setVisible(icon, !none);
            @DrawableRes int mark = row.back ? R.drawable.ic_assistant_back : R.drawable.ic_symbol_folder;
            icon.setImageResource(mark);
            ImageViewCompat.setImageTintList(icon, ColorStateList.valueOf(p.onSurface));
            ImageViewCompat.setImageTintList(check, ColorStateList.valueOf(p.success));
            AssistantUi.setVisible(check, row.chosen);
            AssistantUi.type(name, none ? 14f : 15f, 22f, false, none ? p.onSurfaceVariant : p.onSurface);
            // What is typed in a terminal looks as it does there.
            if (!none) name.setTypeface(android.graphics.Typeface.MONOSPACE);
            // A path is told by its end.
            name.setEllipsize(TextUtils.TruncateAt.START);
            name.setText(marked(row, p));
            int side = AssistantUi.dp(c, SIDE_DP);
            folder.setPaddingRelative(side, 0, row.opens ? 0 : side, 0);
            folder.setSelected(row.chosen);
            folder.setBackground(none ? null : androidx.appcompat.content.res.AppCompatResources.getDrawable(c, AssistantUi.selectable(c)));
            folder.setOnClickListener(none ? null : v -> {
                if (row.back) leave(row.folder);
                else pick(row.folder);
            });
            folder.setClickable(!none);
            folder.setContentDescription(row.back ? c.getString(R.string.assistant_back) + ", " + row.name : null);
            AssistantUi.setVisible(inside, row.opens);
            if (!row.opens) return;
            AssistantUi.tint(inside, p.onSurfaceVariant);
            inside.setContentDescription(c.getString(R.string.assistant_folder_inside, row.name));
            inside.setOnClickListener(v -> browse(row.folder));
        }

        @NonNull
        private CharSequence marked(@NonNull Row row, @NonNull AssistantUi.Palette p) {
            if (row.to <= row.from) return row.name;
            SpannableString out = new SpannableString(row.name);
            out.setSpan(new ForegroundColorSpan(p.primary), row.from, row.to, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            out.setSpan(new android.text.style.StyleSpan(android.graphics.Typeface.BOLD), row.from, row.to, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            return out;
        }
    }
}
