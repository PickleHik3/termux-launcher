package com.termux.app.assistant;

import android.content.Context;
import android.graphics.Typeface;
import android.text.method.LinkMovementMethod;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.HorizontalScrollView;
import android.widget.ImageButton;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.VisibleForTesting;

import com.termux.R;

import java.util.List;

/**
 * Draws an answer's markdown blocks as views in a column (sheet 01.6). The column's children are
 * reused block by block while an answer streams, so a new word costs a text update rather than a
 * rebuild. A line of code is a row with what can be done with it; longer code is its own view, which scrolls
 * sideways under a row that names its language.
 */
final class AssistantMarkdownViews {

    /** What can be done with a code block, and with a file the words name. */
    interface CodeActions extends AssistantMarkdown.Paths {
        void copy(@NonNull String code);

        /** Types {@code command} in a terminal of the user's; they press Enter. */
        default void toTerminal(@NonNull String command) {
        }

        @Nullable @Override default java.io.File file(@NonNull String said) {
            return null;
        }

        @Override default void open(@NonNull java.io.File file) {
        }

        /** The picture {@code said} names, null for none that is there. */
        @Nullable default java.io.File picture(@NonNull String said) {
            return null;
        }

        /** Puts the picture at {@code path} in {@code view}, its shorter side at least {@code leastPx} long where it has that much. */
        default void show(@NonNull android.widget.ImageView view, @NonNull String path, int leastPx) {
        }

        /** More words may come, and what they name be made. */
        default boolean isWriting() {
            return false;
        }
    }

    private static final int GAP_BLOCK_DP = 12;
    /** Between two items: more than between an item's own lines, less than between paragraphs. */
    private static final int GAP_ITEM_DP = 9;
    private static final int INDENT_DP = 24;
    /** How far a table, a row of pictures and a code block reach into the bubble's own margin. */
    private static final int TABLE_OUT_DP = 14, PICTURES_GAP_DP = 10, CODE_OUT_DP = 8;
    private static final int CODE_ICON_DP = 44;
    private static final long COPIED_MS = 2000L;

    private AssistantMarkdownViews() {
    }

    /** Typeface for code: Maple Mono if the launcher has loaded it, else the system monospace. */
    @NonNull
    static Typeface mono() {
        return Typeface.MONOSPACE;
    }

    /**
     * Shows {@code blocks} in {@code column}, reusing its children where the kinds line up; {@code quiet} is
     * for words that are not the answer, smaller and in the second colour.
     */
    static void bind(@NonNull LinearLayout column, @NonNull List<AssistantMarkdown.Block> blocks,
                     @NonNull AssistantUi.Palette palette, boolean quiet, @NonNull CodeActions code) {
        bind(column, blocks, palette, quiet, false, code);
    }

    /** {@code followed}: something stands under them in the same bubble. */
    static void bind(@NonNull LinearLayout column, @NonNull List<AssistantMarkdown.Block> blocks,
                     @NonNull AssistantUi.Palette palette, boolean quiet, boolean followed, @NonNull CodeActions code) {
        Context context = column.getContext();
        if (!Boolean.valueOf(quiet).equals(column.getTag())) column.removeAllViews();
        column.setTag(quiet);
        column.setClipToPadding(false);
        AssistantMarkdown.Style style = new AssistantMarkdown.Style(palette.surfaceHighest, palette.onSurface,
            palette.primary, mono(), code);
        for (int i = 0; i < blocks.size(); i++) {
            AssistantMarkdown.Block block = blocks.get(i);
            View existing = i < column.getChildCount() ? column.getChildAt(i) : null;
            Object tag = existing == null ? null : existing.getTag(R.id.assistant_block_kind);
            String look = look(block);
            if (existing == null || !look.equals(tag)) {
                View made = make(context, block, palette, quiet);
                made.setTag(R.id.assistant_block_kind, look);
                if (existing != null) column.removeViewAt(i);
                LinearLayout.LayoutParams room = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                int out = block.kind == AssistantMarkdown.Kind.TABLE || block.kind == AssistantMarkdown.Kind.PICTURES ? TABLE_OUT_DP
                    : block.kind == AssistantMarkdown.Kind.CODE ? CODE_OUT_DP : 0;
                room.setMarginStart(-AssistantUi.dp(context, out));
                room.setMarginEnd(-AssistantUi.dp(context, out));
                column.addView(made, i, room);
                existing = made;
            }
            // A table that comes first or last goes to the bubble's own edge.
            boolean table = block.kind == AssistantMarkdown.Kind.TABLE, ends = i == blocks.size() - 1 && !followed;
            int gap = i == 0 ? table ? -column.getPaddingTop() : 0 : AssistantUi.dp(context,
                block.kind == AssistantMarkdown.Kind.LIST_ITEM
                    && blocks.get(i - 1).kind == AssistantMarkdown.Kind.LIST_ITEM ? GAP_ITEM_DP : GAP_BLOCK_DP);
            LinearLayout.LayoutParams params = (LinearLayout.LayoutParams) existing.getLayoutParams();
            int under = table && ends ? -column.getPaddingBottom() : 0;
            if (params.topMargin != gap || params.bottomMargin != under) {
                params.topMargin = gap;
                params.bottomMargin = under;
                existing.setLayoutParams(params);
            }
            if (existing instanceof AssistantTableView) {
                ((AssistantTableView) existing).show(block.rows(), i == 0, ends,
                    quiet ? palette.onSurfaceVariant : palette.onSurface, palette.outlineVariant, style);
                continue;
            }
            if (existing instanceof AssistantPicturesView) {
                ((AssistantPicturesView) existing).show(block.pictures(), palette.onSurfaceVariant, palette, code);
                continue;
            }
            update(existing, block, palette, quiet ? palette.onSurfaceVariant : palette.onSurface, style, code);
        }
        while (column.getChildCount() > blocks.size()) column.removeViewAt(column.getChildCount() - 1);
    }

    /** What {@code block}'s view is made for: the next text of a block with the same is shown by the view that stands. */
    @NonNull
    private static String look(@NonNull AssistantMarkdown.Block block) {
        switch (block.kind) {
            case CODE: return block.kind + (block.text.indexOf('\n') < 0 ? " row" : "") + (AssistantCodeInk.isShell(block.lang) ? " shell" : "");
            case HEADING: return block.kind + (block.level < 3 ? " large" : "");
            default: return block.kind.name();
        }
    }

    /** As wide as what it stands in, a text asks for no new layout while it keeps its height: its bubble would keep its width too. */
    private static void say(@NonNull TextView text, @NonNull CharSequence words) {
        boolean others = !words.toString().contentEquals(text.getText());
        text.setText(words);
        if (others) text.requestLayout();
    }

    @NonNull
    private static View make(@NonNull Context context, @NonNull AssistantMarkdown.Block block,
                             @NonNull AssistantUi.Palette p, boolean quiet) {
        switch (block.kind) {
            case LIST_ITEM: {
                LinearLayout row = new LinearLayout(context);
                row.setOrientation(LinearLayout.HORIZONTAL);
                TextView marker = AssistantUi.text(context);
                words(marker, p, quiet);
                marker.setGravity(Gravity.END);
                row.addView(marker, new LinearLayout.LayoutParams(AssistantUi.dp(context, 20),
                    ViewGroup.LayoutParams.WRAP_CONTENT));
                TextView text = AssistantUi.text(context);
                words(text, p, quiet);
                text.setMovementMethod(LinkMovementMethod.getInstance());
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
                lp.setMarginStart(AssistantUi.dp(context, 8));
                row.addView(text, lp);
                return row;
            }
            case CODE:
                return block.text.indexOf('\n') < 0 ? makeCodeRow(context, p, block) : makeCode(context, p, block);
            case TABLE:
                return new AssistantTableView(context);
            case PICTURES:
                return new AssistantPicturesView(context, TABLE_OUT_DP, PICTURES_GAP_DP);
            case RULE: {
                View line = new View(context);
                line.setMinimumHeight(Math.max(1, AssistantUi.dp(context, 1)));
                return line;
            }
            default: {
                TextView text = AssistantUi.text(context);
                boolean heading = block.kind == AssistantMarkdown.Kind.HEADING;
                if (heading && !quiet && block.level < 3) AssistantUi.type(text, 19f, 26f, true, p.onSurface);
                else if (heading && !quiet) AssistantUi.label(text, p.onSurface);
                else words(text, p, quiet);
                if (heading) androidx.core.view.ViewCompat.setAccessibilityHeading(text, true);
                if (block.kind == AssistantMarkdown.Kind.QUOTE) {
                    text.setPaddingRelative(AssistantUi.dp(context, 15), 0, 0, 0);
                    text.setBackground(new QuoteBar(AssistantUi.dp(context, 3)));
                }
                text.setMovementMethod(LinkMovementMethod.getInstance());
                return text;
            }
        }
    }

    private static void words(@NonNull TextView text, @NonNull AssistantUi.Palette p, boolean quiet) {
        if (quiet) AssistantUi.bodySmall(text, p.onSurfaceVariant);
        else AssistantUi.body(text, p.onSurface);
    }

    /** All of {@code blocks} as one text, about as they stand in a column, to select in; {@code starts} gets where each begins, and the end. */
    @NonNull
    static CharSequence whole(@NonNull Context context, @NonNull List<AssistantMarkdown.Block> blocks, @NonNull AssistantUi.Palette p, @NonNull int[] starts) {
        AssistantMarkdown.Style style = new AssistantMarkdown.Style(p.surfaceHighest, p.onSurface, p.primary, mono());
        android.text.SpannableStringBuilder out = new android.text.SpannableStringBuilder();
        int all = android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE;
        for (int i = 0; i < blocks.size(); i++) {
            AssistantMarkdown.Block block = blocks.get(i);
            if (i > 0) {
                boolean list = block.kind == AssistantMarkdown.Kind.LIST_ITEM && blocks.get(i - 1).kind == AssistantMarkdown.Kind.LIST_ITEM;
                out.append('\n');
                // The room between two of them is a line as low as that.
                int gap = out.length();
                out.append('\n');
                out.setSpan(new android.text.style.AbsoluteSizeSpan(list ? 2 : 5, true), gap, out.length(), all);
            }
            int from = starts[i] = out.length();
            switch (block.kind) {
                case CODE:
                    out.append(AssistantCodeInk.on(p.surfaceHighest, p.onSurfaceVariant).paint(block.text, block.lang));
                    out.setSpan(new android.text.style.TypefaceSpan("monospace"), from, out.length(), all);
                    out.setSpan(new android.text.style.RelativeSizeSpan(13f / 16f), from, out.length(), all);
                    break;
                case TABLE:
                    for (List<String> row : block.rows()) {
                        if (out.length() > from) out.append('\n');
                        for (int c = 0; c < row.size(); c++) out.append(c == 0 ? "" : "  |  ").append(AssistantMarkdown.inline(row.get(c), style));
                    }
                    break;
                case PICTURES:
                    for (AssistantMarkdown.Picture each : block.pictures())
                        out.append(out.length() > from ? "\n" : "").append(each.words.isEmpty() ? each.file : each.words);
                    break;
                case RULE:
                    out.append("\u2013\u2013\u2013");
                    break;
                case LIST_ITEM:
                    out.append(block.marker).append(' ').append(AssistantMarkdown.inline(block.text, style));
                    out.setSpan(new android.text.style.LeadingMarginSpan.Standard(AssistantUi.dp(context, INDENT_DP * block.level + 8),
                        AssistantUi.dp(context, INDENT_DP * block.level + 28)), from, out.length(), all);
                    break;
                default:
                    out.append(AssistantMarkdown.inline(block.text, style));
                    if (block.kind != AssistantMarkdown.Kind.HEADING || out.length() == from) break;
                    out.setSpan(new android.text.style.TypefaceSpan("sans-serif-medium"), from, out.length(), all);
                    if (block.level < 3) out.setSpan(new android.text.style.RelativeSizeSpan(19f / 16f), from, out.length(), all);
            }
        }
        starts[blocks.size()] = out.length();
        return out;
    }

    private static void update(@NonNull View view, @NonNull AssistantMarkdown.Block block,
                               @NonNull AssistantUi.Palette p, int color, @NonNull AssistantMarkdown.Style style,
                               @NonNull CodeActions code) {
        switch (block.kind) {
            case RULE:
                view.setBackgroundColor(p.outlineVariant);
                break;
            case LIST_ITEM: {
                LinearLayout row = (LinearLayout) view;
                int indent = AssistantUi.dp(view, INDENT_DP * block.level);
                if (row.getPaddingStart() != indent) row.setPaddingRelative(indent, 0, 0, 0);
                TextView marker = (TextView) row.getChildAt(0);
                marker.setTextColor(p.onSurfaceVariant);
                AssistantUi.setText(marker, block.marker);
                TextView text = (TextView) row.getChildAt(1);
                text.setTextColor(color);
                say(text, AssistantMarkdown.inline(block.text, style));
                break;
            }
            case CODE:
                updateCode(view, block, p, code);
                break;
            default: {
                TextView text = (TextView) view;
                boolean quote = block.kind == AssistantMarkdown.Kind.QUOTE;
                text.setTextColor(quote ? p.onSurfaceVariant : color);
                if (quote) text.getBackground().setTint(p.primary);
                say(text, AssistantMarkdown.inline(block.text, style));
                break;
            }
        }
    }

    /** The line at the start of a quote. */
    private static final class QuoteBar extends android.graphics.drawable.Drawable {
        private final android.graphics.Paint paint = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
        private final int width;

        QuoteBar(int width) {
            this.width = width;
        }

        @Override
        public void draw(@NonNull android.graphics.Canvas canvas) {
            android.graphics.Rect b = getBounds();
            float x = getLayoutDirection() == View.LAYOUT_DIRECTION_RTL ? b.right - width : b.left;
            canvas.drawRoundRect(x, b.top, x + width, b.bottom, width / 2f, width / 2f, paint);
        }

        @Override
        public void setTintList(@Nullable android.content.res.ColorStateList tint) {
            if (tint != null) paint.setColor(tint.getDefaultColor());
            invalidateSelf();
        }

        @Override
        public void setAlpha(int alpha) {
            paint.setAlpha(alpha);
        }

        @Override
        public void setColorFilter(@Nullable android.graphics.ColorFilter filter) {
            paint.setColorFilter(filter);
        }

        @Override
        public int getOpacity() {
            return android.graphics.PixelFormat.TRANSLUCENT;
        }
    }

    // ---------------------------------------------------------------------------- code block

    /** The parts of a code block's view, and what they show. */
    private static final class CodeState {
        TextView code;
        /** Null in a row of one line. */
        @Nullable TextView lang;
        /** Null where the code is no shell's. */
        @Nullable ImageButton terminal;
        ImageButton copy;
        String said = "", language = "";
        @Nullable AssistantCodeInk ink;
        CodeActions actions;
        Runnable restore;
    }

    /** One line of code, all of it to be read, with what can be done with it at its end. */
    @NonNull
    private static View makeCodeRow(@NonNull Context context, @NonNull AssistantUi.Palette p, @NonNull AssistantMarkdown.Block block) {
        CodeState state = new CodeState();
        LinearLayout row = new LinearLayout(context);
        row.setOrientation(LinearLayout.HORIZONTAL);
        // As its code reads, in every language.
        row.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setMinimumHeight(AssistantUi.dp(context, CODE_ICON_DP));
        row.setPaddingRelative(AssistantUi.dp(context, 12), 0, 0, 0);
        row.setTag(R.id.assistant_code_state, state);
        state.code = codeText(context, p, 19f);
        state.code.setPadding(0, AssistantUi.dp(context, 9), 0, AssistantUi.dp(context, 9));
        row.addView(state.code, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        addButtons(row, state, p, AssistantCodeInk.isShell(block.lang));
        return row;
    }

    @NonNull
    private static View makeCode(@NonNull Context context, @NonNull AssistantUi.Palette p, @NonNull AssistantMarkdown.Block block) {
        CodeState state = new CodeState();
        LinearLayout box = new LinearLayout(context);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setTag(R.id.assistant_code_state, state);

        LinearLayout header = new LinearLayout(context);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setPaddingRelative(AssistantUi.dp(context, 12), 0, 0, 0);
        state.lang = AssistantUi.text(context);
        AssistantUi.meta(state.lang, p.onSurfaceVariant);
        state.lang.setSingleLine(true);
        header.addView(state.lang, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        addButtons(header, state, p, AssistantCodeInk.isShell(block.lang));
        box.addView(header, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
            AssistantUi.dp(context, 40)));

        HorizontalScrollView scroll = new HorizontalScrollView(context);
        scroll.setHorizontalScrollBarEnabled(false);
        scroll.setHorizontalFadingEdgeEnabled(true);
        scroll.setFadingEdgeLength(AssistantUi.dp(context, 28));
        scroll.setOverScrollMode(View.OVER_SCROLL_NEVER);
        state.code = codeText(context, p, 20f);
        state.code.setHorizontallyScrolling(true);
        state.code.setPadding(AssistantUi.dp(context, 12), 0, AssistantUi.dp(context, 12), AssistantUi.dp(context, 14));
        scroll.addView(state.code, new ViewGroup.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
            ViewGroup.LayoutParams.WRAP_CONTENT));
        box.addView(scroll, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT));
        return box;
    }

    /** Code reads from left to right in every language. */
    @NonNull
    private static TextView codeText(@NonNull Context context, @NonNull AssistantUi.Palette p, float lineSp) {
        TextView code = AssistantUi.text(context);
        AssistantUi.type(code, 13f, lineSp, false, p.onSurface);
        code.setTypeface(mono());
        code.setTextDirection(View.TEXT_DIRECTION_LTR);
        return code;
    }

    private static void addButtons(@NonNull LinearLayout row, @NonNull CodeState state, @NonNull AssistantUi.Palette p, boolean shell) {
        Context context = row.getContext();
        int side = AssistantUi.dp(context, CODE_ICON_DP);
        if (shell) {
            state.terminal = AssistantUi.iconButton(context, R.drawable.ic_ms_terminal, R.string.assistant_code_to_terminal,
                p.primary, 20f, CODE_ICON_DP);
            state.terminal.setOnClickListener(v -> state.actions.toTerminal(AssistantCommand.typed(state.said)));
            row.addView(state.terminal, new LinearLayout.LayoutParams(side, side));
        }
        state.copy = AssistantUi.iconButton(context, R.drawable.ic_assistant_copy, R.string.assistant_copy,
            p.onSurfaceVariant, 20f, CODE_ICON_DP);
        state.copy.setOnClickListener(v -> {
            state.actions.copy(state.terminal == null ? state.said : AssistantCommand.copied(state.said));
            state.copy.setImageResource(R.drawable.ic_rl_check);
            state.copy.setContentDescription(context.getString(R.string.assistant_copied));
            if (state.restore != null) state.copy.removeCallbacks(state.restore);
            state.restore = () -> {
                state.copy.setImageResource(R.drawable.ic_assistant_copy);
                state.copy.setContentDescription(context.getString(R.string.assistant_copy));
            };
            state.copy.postDelayed(state.restore, COPIED_MS);
        });
        row.addView(state.copy, new LinearLayout.LayoutParams(side, side));
    }

    private static void updateCode(@NonNull View box, @NonNull AssistantMarkdown.Block block,
                                   @NonNull AssistantUi.Palette p, @NonNull CodeActions actions) {
        CodeState state = (CodeState) box.getTag(R.id.assistant_code_state);
        Context context = box.getContext();
        state.actions = actions;
        box.setBackground(AssistantUi.fill(p.surfaceHighest, AssistantUi.dp(context, 12)));
        if (state.lang != null) {
            state.lang.setTextColor(p.onSurfaceVariant);
            AssistantUi.setText(state.lang, block.lang.isEmpty() ? context.getString(R.string.assistant_code) : block.lang);
        }
        if (state.terminal != null) {
            AssistantUi.tint(state.terminal, p.primary);
            // The start of a command can be another command: it is typed once all of it is there.
            state.terminal.setVisibility(block.open ? View.INVISIBLE : View.VISIBLE);
        }
        AssistantUi.tint(state.copy, p.onSurfaceVariant);
        state.code.setTextColor(p.onSurface);
        AssistantCodeInk ink = AssistantCodeInk.on(p.surfaceHighest, p.onSurfaceVariant);
        if (state.said.equals(block.text) && state.language.equals(block.lang) && ink.equals(state.ink)) return;
        state.said = block.text;
        state.language = block.lang;
        state.ink = ink;
        say(state.code, ink.paint(block.text, block.lang));
    }

    /** The button of a code block that copies it. */
    @VisibleForTesting
    @Nullable
    static ImageButton copyButton(@NonNull View codeBlock) {
        Object state = codeBlock.getTag(R.id.assistant_code_state);
        return state == null ? null : ((CodeState) state).copy;
    }

    /** The button that types a code block in a terminal, null where it is no shell's. */
    @VisibleForTesting
    @Nullable
    static ImageButton terminalButton(@NonNull View codeBlock) {
        Object state = codeBlock.getTag(R.id.assistant_code_state);
        return state == null ? null : ((CodeState) state).terminal;
    }
}
