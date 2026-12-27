package com.termux.app.assistant;

import android.content.Context;
import android.content.res.Configuration;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.drawable.GradientDrawable;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageButton;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.R;

import java.util.Collections;
import java.util.List;

/**
 * The composer, laid out as the canvas draws it for each {@link Screen}: Idle has the field on top
 * and an accent Dictate under it; Composing has the field (two rows), a quiet Dictate and a round
 * accent Send in one row inside an accent border; Conversation has the field and one 48 button
 * (Send, or a quiet Stop while an answer streams). It grows to six lines (three in landscape) and
 * then scrolls inside. While dictating, the Listening row takes its place at the same height.
 * With a model that works in terminals a button at its start offers the user's, and the ones they
 * share stand as chips over the field.
 */
final class AssistantComposer extends FrameLayout {

    interface Listener {
        void onSend(@NonNull String text);

        void onStop();

        void onMic();

        void onCancelDictation();

        void onDoneDictation();

        /** The user wants to share a terminal with the chat. */
        default void onShareTerminal() { }

        /** They take the {@code index}th chip back. */
        default void onUnshare(int index) { }

        /** The field took (true) or lost (false) focus, or was tapped: the launcher's keyboard follows. */
        void onFieldFocused(boolean focused);

        /** The field was tapped: a focused field's keyboard comes back if it was lowered; focus itself is the listener's. */
        default void onFieldTapped() { }
    }

    /** Which screen's composer is drawn; set by the page, Idle until then. */
    public enum Screen { IDLE, COMPOSING, CONVERSATION }

    private static final int MAX_LINES = 6;
    private static final int MAX_LINES_LANDSCAPE = 3;
    private static final int CHIP_DP = 40;

    private final android.widget.HorizontalScrollView chipScroll;
    private final LinearLayout chips;
    private final LinearLayout column;
    private final LinearLayout idleRow;
    private final LinearLayout actions;
    private final LinearLayout listeningRow;
    private final EditText field;
    private final ImageButton share;
    private final ImageButton mic;
    private final ImageButton send;
    private final ImageButton cancel;
    private final LevelBars bars;
    private final TextView listeningText;
    private final TextView done;
    private final GradientDrawable shape = new GradientDrawable();
    private AssistantUi.Palette palette;
    private Screen screen = Screen.IDLE;
    private boolean generating;
    private boolean listening;
    private boolean applying;
    private boolean shares;
    @NonNull private List<OpenTerminal> shared = Collections.emptyList();
    @Nullable private Listener listener;

    AssistantComposer(@NonNull Context context, @NonNull AssistantUi.Palette palette) {
        super(context);
        this.palette = palette;
        setMinimumHeight(AssistantUi.dp(context, 56));
        setBackground(shape);
        setClipToOutline(false);
        int pad = AssistantUi.dp(context, 4);
        setPadding(pad, pad, pad, pad);

        idleRow = new LinearLayout(context);
        actions = new LinearLayout(context);
        actions.setOrientation(LinearLayout.HORIZONTAL);
        actions.setGravity(Gravity.END | Gravity.CENTER_VERTICAL);
        int size = AssistantUi.dp(context, 48);

        field = new EditText(context);
        field.setBackground(null);
        field.setHint(R.string.assistant_composer_hint);
        field.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE
            | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        // The launcher's own keyboard types into the field (AssistantFieldKeys); the phone's
        // never opens for it. The caret, selection handles and long-press stay the field's own.
        field.setShowSoftInputOnFocus(false);
        field.setGravity(Gravity.CENTER_VERTICAL | Gravity.START);
        field.setVerticalScrollBarEnabled(true);
        field.setScrollBarStyle(View.SCROLLBARS_INSIDE_OVERLAY);
        field.setHorizontallyScrolling(false);

        mic = AssistantUi.iconButton(context, R.drawable.ic_assistant_mic, R.string.assistant_dictate, 0, 24f);
        send = AssistantUi.iconButton(context, R.drawable.ic_assistant_send, R.string.assistant_send, 0, 24f);
        send.setBackground(null);
        share = AssistantUi.iconButton(context, R.drawable.ic_ms_terminal, R.string.assistant_share_terminal, 0, 24f, 44f);
        share.setBackground(quietDisc());
        share.setOnClickListener(v -> {
            if (listener != null) listener.onShareTerminal();
        });
        chips = new LinearLayout(context);
        chipScroll = new android.widget.HorizontalScrollView(context) {
            @Override protected void onMeasure(int widthSpec, int heightSpec) {
                // In the field's row it leaves the field at least as much as it takes.
                super.onMeasure(getParent() != idleRow ? widthSpec : MeasureSpec.makeMeasureSpec(
                    MeasureSpec.getSize(widthSpec) / 2, MeasureSpec.AT_MOST), heightSpec);
            }
        };
        chipScroll.setHorizontalScrollBarEnabled(false);
        chipScroll.setHorizontalFadingEdgeEnabled(true);
        chipScroll.setFadingEdgeLength(AssistantUi.dp(context, 28));
        chipScroll.addView(chips);
        chipScroll.setVisibility(GONE);
        column = new LinearLayout(context);
        column.setOrientation(LinearLayout.VERTICAL);
        column.addView(chipScroll, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT));
        FrameLayout rows = new FrameLayout(context);
        column.addView(rows, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT));
        addView(column, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT));
        rows.addView(idleRow, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT));

        listeningRow = new LinearLayout(context);
        listeningRow.setOrientation(LinearLayout.HORIZONTAL);
        listeningRow.setGravity(Gravity.CENTER_VERTICAL);
        listeningRow.setVisibility(GONE);
        cancel = AssistantUi.iconButton(context, R.drawable.ic_assistant_close, R.string.assistant_cancel_dictation, 0, 24f);
        listeningRow.addView(cancel, new LinearLayout.LayoutParams(size, size));
        bars = new LevelBars(context);
        LinearLayout.LayoutParams bp = new LinearLayout.LayoutParams(AssistantUi.dp(context, 27),
            AssistantUi.dp(context, 24));
        bp.setMarginEnd(AssistantUi.dp(context, 12));
        listeningRow.addView(bars, bp);
        listeningText = AssistantUi.text(context);
        listeningText.setSingleLine(true);
        listeningText.setEllipsize(android.text.TextUtils.TruncateAt.START);
        listeningRow.addView(listeningText, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        done = AssistantUi.text(context);
        done.setText(R.string.assistant_done);
        done.setGravity(Gravity.CENTER);
        done.setMinHeight(AssistantUi.dp(context, 40));
        done.setPadding(AssistantUi.dp(context, 16), 0, AssistantUi.dp(context, 16), 0);
        done.setContentDescription(context.getString(R.string.assistant_done_description));
        done.setClickable(true);
        LinearLayout.LayoutParams dp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
            AssistantUi.dp(context, 40));
        dp.setMarginEnd(AssistantUi.dp(context, 4));
        listeningRow.addView(done, dp);
        rows.addView(listeningRow, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, size));

        field.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) { }
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) { }
            @Override public void afterTextChanged(Editable s) {
                refreshSend();
            }
        });
        field.setOnFocusChangeListener((v, hasFocus) -> {
            refreshShape(hasFocus);
            if (listener != null) listener.onFieldFocused(hasFocus);
        });
        field.setOnClickListener(v -> {
            if (!field.hasFocus()) field.requestFocus();
            if (listener != null) listener.onFieldTapped();
        });
        send.setOnClickListener(v -> {
            if (listener == null) return;
            if (generating) {
                listener.onStop();
                return;
            }
            submit();
        });
        mic.setOnClickListener(v -> {
            if (listener != null) listener.onMic();
        });
        cancel.setOnClickListener(v -> {
            if (listener != null) listener.onCancelDictation();
        });
        done.setOnClickListener(v -> {
            if (listener != null) listener.onDoneDictation();
        });
        layoutScreen();
        applyPalette(palette);
        applyLineCap(context.getResources().getConfiguration());
    }

    /** The screen whose composer is drawn. A screen already shown changes nothing and lays nothing out. */
    public void setScreen(@NonNull Screen screen) {
        if (this.screen == screen || applying) return;
        // The target is recorded first and re-entrant calls are ignored: a focus change fired
        // while the layout is applied may ask the page for a screen again.
        applying = true;
        try {
            this.screen = screen;
            layoutScreen();
            applyPalette(palette);
        } finally {
            applying = false;
        }
    }

    @NonNull
    Screen screen() {
        return screen;
    }

    /** The empty chat's field has its buttons under it; with a terminal over it all stand in one row, no higher than before. */
    private boolean stacked() {
        return screen == Screen.IDLE && shared.isEmpty();
    }

    /** On its side the page is low and wide: what is shared stands in the field's row, not over it. */
    private boolean chipsInRow() {
        return getResources().getConfiguration().orientation == Configuration.ORIENTATION_LANDSCAPE && !shared.isEmpty();
    }

    /** Places the field and buttons for the current screen (sizes from the canvas); not on a measure pass. */
    private void layoutScreen() {
        Context c = getContext();
        boolean idle = stacked();
        boolean composing = screen == Screen.COMPOSING;
        // The field stays in the row for the composer's whole life, so it keeps its focus
        // across screens; only what is around it moves.
        if (share.getParent() instanceof ViewGroup) ((ViewGroup) share.getParent()).removeView(share);
        boolean chipsInRow = chipsInRow();
        if (chipScroll.getParent() == idleRow) idleRow.removeView(chipScroll);
        if (chipsInRow) column.removeView(chipScroll);
        else if (chipScroll.getParent() == null) {
            column.addView(chipScroll, 0, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        }
        if (field.getParent() != idleRow) {
            idleRow.addView(field, 0, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        }
        while (idleRow.getChildCount() > 1) idleRow.removeViewAt(1);
        actions.removeAllViews();
        idleRow.setOrientation(idle ? LinearLayout.VERTICAL : LinearLayout.HORIZONTAL);
        idleRow.setGravity(composing ? Gravity.BOTTOM : Gravity.CENTER_VERTICAL);
        // Padding in dp as the canvas gives it (left, top, right, bottom).
        setPadding(AssistantUi.dp(c, shares ? 6 : idle || composing ? 16 : 8), AssistantUi.dp(c, idle ? 12 : composing ? 8 : 6),
            AssistantUi.dp(c, idle ? 12 : composing ? 8 : 6), AssistantUi.dp(c, idle ? 10 : composing ? 8 : 6));
        int v = AssistantUi.dp(c, 6);
        int h = idle || composing && !shares ? 0 : AssistantUi.dp(c, 4);
        // The button's icon stands where the words over it begin.
        field.setPadding(shares && idle ? AssistantUi.dp(c, 10) : h, v, h, v);
        chips.setPadding(AssistantUi.dp(c, chipsInRow ? 4 : 6), 0, 0, chipsInRow ? 0 : AssistantUi.dp(c, 2));
        field.setMinLines(composing ? 2 : 1);
        int gap = AssistantUi.dp(c, composing ? 6 : 4);
        if (idle) {
            field.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
            LinearLayout.LayoutParams ap = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
            ap.topMargin = AssistantUi.dp(c, 6);
            if (shares) {
                actions.addView(share, new LinearLayout.LayoutParams(AssistantUi.dp(c, 44), AssistantUi.dp(c, 44)));
                actions.addView(new View(c), new LinearLayout.LayoutParams(0, 0, 1f));
            }
            actions.addView(mic, new LinearLayout.LayoutParams(AssistantUi.dp(c, 48), AssistantUi.dp(c, 48)));
            idleRow.addView(actions, ap);
            send.setVisibility(GONE);
        } else {
            field.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            int micSize = AssistantUi.dp(c, 44), sendSize = AssistantUi.dp(c, 48);
            // At the foot of the row, level with the two lines the field begins with; the last has no gap under it.
            int least = composing ? 2 * (field.getLineHeight() + v) - Math.round(field.getLineSpacingExtra()) : 0;
            LinearLayout.LayoutParams hp = new LinearLayout.LayoutParams(micSize, micSize);
            hp.bottomMargin = Math.max(0, (least - micSize) / 2);
            if (chipsInRow) {
                int chipHeight = AssistantUi.dp(c, CHIP_DP);
                LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, chipHeight);
                cp.bottomMargin = Math.max(0, (least - chipHeight) / 2);
                cp.setMarginEnd(AssistantUi.dp(c, 4));
                idleRow.addView(chipScroll, 0, cp);
            }
            if (shares) idleRow.addView(share, 0, hp);
            LinearLayout.LayoutParams mp = new LinearLayout.LayoutParams(micSize, micSize);
            mp.setMarginStart(gap);
            mp.bottomMargin = hp.bottomMargin;
            idleRow.addView(mic, mp);
            LinearLayout.LayoutParams sp = new LinearLayout.LayoutParams(sendSize, sendSize);
            sp.setMarginStart(gap);
            sp.bottomMargin = Math.max(0, (least - sendSize) / 2);
            idleRow.addView(send, sp);
            send.setVisibility(VISIBLE);
        }
        requestLayout();
    }

    /**
     * Whether the user's terminals can be shared with this chat's model, and those that are. Nothing is
     * laid out for what already shows.
     */
    void setShares(boolean offered, @NonNull List<OpenTerminal> terminals) {
        List<OpenTerminal> now = offered ? terminals : Collections.emptyList();
        boolean moves = offered != shares || now.isEmpty() != shared.isEmpty(), differs = !now.equals(shared);
        boolean same = now.size() == shared.size();
        for (int i = 0; same && i < now.size(); i++) same = now.get(i).shell == shared.get(i).shell;
        shares = offered;
        shared = now;
        if (moves) {
            layoutScreen();
            refreshMic();
        }
        if (!differs) return;
        // A program may give its terminal another title many times a second: the × under a finger stays.
        if (same) for (int i = 0; i < now.size(); i++) name((ViewGroup) chips.getChildAt(i), now.get(i));
        else fillChips();
    }

    private void fillChips() {
        chips.removeAllViews();
        for (int i = 0; i < shared.size(); i++) {
            int index = i;
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.setMarginEnd(AssistantUi.dp(this, 6));
            chips.addView(chip(shared.get(i), () -> {
                if (listener != null) listener.onUnshare(index);
            }), lp);
        }
        AssistantUi.setVisible(chipScroll, !shared.isEmpty());
    }

    /** A shared terminal: its name and place, and an × that takes it back. */
    @NonNull
    private View chip(@NonNull OpenTerminal terminal, @NonNull Runnable remove) {
        Context c = getContext();
        LinearLayout chip = new LinearLayout(c);
        chip.setGravity(Gravity.CENTER_VERTICAL);
        chip.setMinimumHeight(AssistantUi.dp(c, CHIP_DP));
        int inset = AssistantUi.dp(c, 3);
        chip.setBackground(new android.graphics.drawable.InsetDrawable(
            AssistantUi.fill(palette.surfaceHighest, AssistantUi.dp(c, 17)), 0, inset, 0, inset));
        // After the background, which sets one of its own.
        chip.setPadding(AssistantUi.dp(c, 12), 0, 0, 0);
        android.widget.ImageView icon = new android.widget.ImageView(c);
        icon.setImageResource(R.drawable.ic_ms_terminal);
        androidx.core.widget.ImageViewCompat.setImageTintList(icon, android.content.res.ColorStateList.valueOf(palette.primary));
        chip.addView(icon, new LinearLayout.LayoutParams(AssistantUi.dp(c, 18), AssistantUi.dp(c, 18)));
        TextView words = AssistantUi.text(c);
        AssistantUi.type(words, 14f, 20f, false, palette.onSurfaceVariant);
        words.setSingleLine(true);
        words.setMaxWidth(AssistantUi.dp(c, 220));
        words.setEllipsize(android.text.TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams wp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
            ViewGroup.LayoutParams.WRAP_CONTENT);
        wp.setMarginStart(AssistantUi.dp(c, 8));
        chip.addView(words, wp);
        ImageButton off = AssistantUi.iconButton(c, R.drawable.ic_assistant_close, R.string.assistant_share_terminal,
            palette.onSurfaceVariant, 18f, 40f);
        off.setOnClickListener(v -> remove.run());
        chip.addView(off, new LinearLayout.LayoutParams(AssistantUi.dp(c, 40), AssistantUi.dp(c, 40)));
        name(chip, terminal);
        return chip;
    }

    /** Puts the terminal's name and place on its chip. */
    private void name(@NonNull ViewGroup chip, @NonNull OpenTerminal terminal) {
        Context c = getContext();
        android.text.SpannableString said = new android.text.SpannableString(
            c.getString(R.string.assistant_share_chip, terminal.name, AssistantSharePicker.placeOf(c, terminal)));
        int from = said.toString().indexOf(terminal.name);
        if (from >= 0) said.setSpan(new android.text.style.ForegroundColorSpan(palette.onSurface), from,
            from + terminal.name.length(), android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        ((TextView) chip.getChildAt(1)).setText(said);
        chip.getChildAt(2).setContentDescription(c.getString(R.string.assistant_share_stop, terminal.name));
    }

    /** Sends the field's text when it is not blank and no answer streams: what Send does, and Enter. */
    void submit() {
        if (listener == null || generating) return;
        String text = text();
        if (!text.trim().isEmpty()) listener.onSend(text.trim());
    }

    /** Whether the field holds the focus, which is when the launcher's keyboard types into it. */
    boolean isTyping() {
        return field.hasFocus();
    }

    void setListener(@Nullable Listener listener) {
        this.listener = listener;
    }

    void applyPalette(@NonNull AssistantUi.Palette p) {
        palette = p;
        AssistantUi.body(field, p.onSurface);
        field.setHintTextColor(p.onSurfaceVariant);
        field.setHighlightColor(androidx.core.graphics.ColorUtils.setAlphaComponent(p.primary, 90));
        refreshMic();
        AssistantUi.tint(share, p.onSurface);
        fillChips();
        AssistantUi.tint(cancel, p.onSurface);
        AssistantUi.body(listeningText, p.onSurfaceVariant);
        AssistantUi.labelSmall(done, p.onSecondaryContainer);
        done.setBackground(AssistantUi.fill(p.secondaryContainer, AssistantUi.dp(this, 20)));
        bars.setColor(p.primary);
        refreshShape(field.hasFocus());
        refreshSend();
    }

    @Override
    protected void onConfigurationChanged(Configuration newConfig) {
        super.onConfigurationChanged(newConfig);
        applyLineCap(newConfig);
        if (!shared.isEmpty()) layoutScreen();
    }

    private void applyLineCap(@NonNull Configuration config) {
        field.setMaxLines(config.orientation == Configuration.ORIENTATION_LANDSCAPE
            ? MAX_LINES_LANDSCAPE : MAX_LINES);
    }

    /**
     * Corner 28. The accent border (1.5) shows while Composing has the focus; otherwise a hairline in
     * the page's outline. The border is the shape's own stroke, so nothing shifts.
     */
    private void refreshShape(boolean focused) {
        shape.setColor(palette.surfaceHigh);
        shape.setCornerRadius(AssistantUi.dp(this, 28));
        if (screen == Screen.COMPOSING && focused) {
            shape.setStroke(AssistantUi.dp(this, 1.5f), palette.primary);
        } else {
            shape.setStroke(AssistantUi.dp(this, 1), palette.outlineVariant);
        }
    }

    /** Idle's Dictate is a 48 accent disc; elsewhere it is a quiet 44 target, gone while Stop shows. */
    private void refreshMic() {
        boolean idle = stacked();
        int touch = AssistantUi.dp(this, idle ? 48 : 44);
        int pad = (touch - AssistantUi.dp(this, idle ? 22 : 24)) / 2;
        mic.setPadding(pad, pad, pad, pad);
        if (idle) {
            mic.setBackground(AssistantUi.disc(palette.primary));
            AssistantUi.tint(mic, palette.onPrimary);
        } else {
            mic.setBackground(quietDisc());
            AssistantUi.tint(mic, palette.onSurface);
        }
        mic.setVisibility(generating && screen == Screen.CONVERSATION ? GONE : VISIBLE);
    }

    /** What a 44 button shows when it is pressed: a disc no wider than itself, whole at the box's edge. */
    @NonNull
    private android.graphics.drawable.Drawable quietDisc() {
        android.graphics.drawable.Drawable pressed = AssistantUi.rippleBackground(getContext());
        if (pressed instanceof android.graphics.drawable.RippleDrawable) {
            ((android.graphics.drawable.RippleDrawable) pressed).setRadius(AssistantUi.dp(this, 22));
        }
        return pressed;
    }

    private void refreshSend() {
        boolean active = generating || !text().trim().isEmpty();
        send.setEnabled(active);
        // Stop is the quiet 16% disc the canvas draws; Send is the accent disc with its up arrow.
        int fill = generating ? androidx.core.graphics.ColorUtils.setAlphaComponent(palette.onSurface, 41)
            : active ? palette.primary : AssistantUi.disabledFill(palette);
        int ink = generating ? palette.onSurface : active ? palette.onPrimary : AssistantUi.disabledInk(palette);
        send.setBackground(AssistantUi.disc(fill));
        AssistantUi.tint(send, ink);
        send.setImageResource(generating ? R.drawable.ic_assistant_stop : R.drawable.ic_assistant_send);
        send.setContentDescription(getContext().getString(generating ? R.string.assistant_stop
            : R.string.assistant_send));
    }

    /** Send becomes Stop while an answer streams. */
    void setGenerating(boolean generating) {
        if (this.generating == generating) return;
        this.generating = generating;
        refreshSend();
        refreshMic();
    }

    @NonNull
    String text() {
        return field.getText().toString();
    }

    void clearText() {
        field.setText("");
    }

    void setText(@NonNull String text) {
        field.setText(text);
        field.setSelection(field.getText().length());
    }

    @NonNull
    EditText field() {
        return field;
    }

    /** Dictated text goes in at the caret, or after the text with one space; the caret ends after it. */
    void insertDictation(@NonNull String dictated) {
        String text = dictated.trim();
        if (text.isEmpty()) return;
        Editable current = field.getText();
        int start = Math.max(0, field.getSelectionStart());
        int end = Math.max(start, field.getSelectionEnd());
        boolean atEnd = start >= current.length();
        if (current.length() > 0 && atEnd && !Character.isWhitespace(current.charAt(current.length() - 1))) {
            text = " " + text;
        }
        current.replace(start, end, text);
        field.setSelection(Math.min(current.length(), start + text.length()));
        field.requestFocus();
    }

    // -------------------------------------------------------------------------- listening

    void setListening(boolean on) {
        if (listening == on) return;
        listening = on;
        idleRow.setVisibility(on ? INVISIBLE : VISIBLE);
        listeningRow.setVisibility(on ? VISIBLE : GONE);
        if (on) {
            listeningText.setText(R.string.assistant_listening);
            bars.setLevel(0f);
        }
        // Same height both ways, so nothing moves under the thread.
        if (on) setMinimumHeight(Math.max(getMinimumHeight(), AssistantUi.dp(this, 56)));
    }

    void setListeningText(@NonNull String text) {
        listeningText.setText(text.isEmpty() ? getContext().getString(R.string.assistant_listening) : text);
    }

    /** The microphone level in [0, 1]; bars are redrawn only when their heights change. */
    void setLevel(float level) {
        bars.setLevel(level);
    }

    // ------------------------------------------------------------------------- level bars

    /** Five bars, 3 wide with 3 between, 4 to 24 tall, following the level. No idle motion. */
    private static final class LevelBars extends View {
        private static final int COUNT = 5;
        private static final float[] SHAPE = {0.6f, 0.85f, 1f, 0.8f, 0.55f};
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF rect = new RectF();
        private final int[] heights = new int[COUNT];
        private float smoothed;
        private final float density;

        LevelBars(Context context) {
            super(context);
            density = context.getResources().getDisplayMetrics().density;
            setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
            for (int i = 0; i < COUNT; i++) heights[i] = Math.round(4 * density);
        }

        void setColor(int color) {
            paint.setColor(color);
            invalidate();
        }

        void setLevel(float level) {
            float target = Math.max(0f, Math.min(1f, level));
            // Rises quickly and settles slowly, so speech reads as movement and silence as rest.
            smoothed = target > smoothed ? smoothed + (target - smoothed) * 0.6f : smoothed + (target - smoothed) * 0.25f;
            boolean changed = false;
            for (int i = 0; i < COUNT; i++) {
                int h = Math.round((4f + 20f * smoothed * SHAPE[i]) * density);
                if (h != heights[i]) {
                    heights[i] = h;
                    changed = true;
                }
            }
            if (changed) invalidate();
        }

        @Override
        protected void onDraw(Canvas canvas) {
            float barW = 3 * density;
            float gap = 3 * density;
            float total = COUNT * barW + (COUNT - 1) * gap;
            float x = (getWidth() - total) / 2f;
            float mid = getHeight() / 2f;
            for (int i = 0; i < COUNT; i++) {
                float h = heights[i];
                rect.set(x, mid - h / 2f, x + barW, mid + h / 2f);
                canvas.drawRoundRect(rect, barW / 2f, barW / 2f, paint);
                x += barW + gap;
            }
        }
    }
}
