package com.termux.app.assistant;

import android.content.Context;
import android.content.res.ColorStateList;
import android.content.res.Configuration;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.drawable.GradientDrawable;
import android.text.Editable;
import android.text.InputType;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageButton;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.graphics.ColorUtils;

import com.termux.app.ReducedMotion;
import com.termux.R;
import com.termux.app.assistant.face.FieldFaceView;
import com.termux.app.chrome.RetroCase;
import com.termux.app.chrome.RetroCaseSkin;
import com.termux.app.page.ModelMark;
import com.termux.app.page.PageDock;

import java.util.Collections;
import java.util.List;

/**
 * The page's text field, which its Dock holds over its buttons ({@link PageDock}): one line that grows to six
 * (three in landscape) and then scrolls inside, with one round button at its end: the microphone, Send once
 * there is text, Stop while an answer is written. What needs the user stands over the line, and the Dock grows
 * upward by it: a question of the agent's ({@link AssistantAskView}), else what the page has to say
 * ({@link AssistantNoticeView}); and always the folder the chat works in, then the files that go with the next
 * question and the terminals shared with the chat. In a chat the face stands at its start
 * ({@link AssistantChatFace}), and while an answer is written the empty field says what that is at and for how long
 * ({@link Work}); its checklist opens over the line ({@link AssistantPlanView}). Alone in the Dock, as while typing,
 * the field also has what the buttons would: Attach and the model's name, until something is written.
 * While dictating, the Listening row takes the line's place at the same height.
 */
final class AssistantComposer extends FrameLayout {

    interface Listener {
        void onSend(@NonNull String text);

        void onStop();

        void onMic();

        void onCancelDictation();

        void onDoneDictation();

        /** The user wants to attach something to the chat; {@code at} is the button. */
        default void onAdd(@NonNull View at) { }

        /** The user wants another folder for the chat; {@code at} says the one it has. */
        default void onFolder(@NonNull View at) { }

        /** They take the chat out of the sandbox. */
        default void onSandboxOff() { }

        /** The {@code index}th file goes. */
        default void onFileOff(int index) { }

        /** Puts the picture at {@code path} in {@code view}. */
        default void showPicture(@NonNull android.widget.ImageView view, @NonNull String path) { }

        /** What the answer being written thinks is to be seen in the chat, or no more. */
        default void onThoughts() { }

        /** The model's name was tapped. */
        default void onModel(@NonNull View at) { }

        /** They take the {@code index}th chip back. */
        default void onUnshare(int index) { }

        /** What they say to a step the agent asks about. */
        default void onAnswer(long messageId, int step, @NonNull AssistantApprovals.Answer answer) { }

        /** What they chose where a step has them choose. */
        default void onChoice(long messageId, int step, @NonNull String choice) { }

        /** The field took (true) or lost (false) focus, or was tapped: the launcher's keyboard follows. */
        void onFieldFocused(boolean focused);

        /** The field was tapped: a focused field's keyboard comes back if it was lowered; focus itself is the listener's. */
        default void onFieldTapped() { }
    }

    private static final int MAX_LINES = 6;
    private static final int MAX_LINES_LANDSCAPE = 3;
    private static final int CHIP_DP = 36;
    /** One line's height, and the round button's in it. */
    private static final int LINE_DP = 48, DISC_DP = 40;
    /** Over the row of what the chat has, where that stands over the line. */
    private static final int CHIPS_TOP_DP = 8;
    /** The most of the screen's height the field and what stands over it take: at rest, and with a keyboard under them. */
    private static final float MOST_REST = .62f, MOST_TYPING = .36f;

    private final LinearLayout column;
    private final AssistantAskView ask;
    private final AssistantNoticeView notice;
    private final View rule;
    private final HorizontalScrollView chipScroll;
    private final LinearLayout chips;
    /** The folder the chat works in, first in the row and always there: its path, and a tap to choose another. */
    private final LinearLayout pill;
    private final TextView path;
    /** The sandbox and the files the next question goes with, before the terminals. */
    private final LinearLayout extras;
    private final LinearLayout chipRow;
    private final Line line;
    private final LinearLayout listeningRow;
    private final FieldFaceView face;
    /** The field, and in its place what an answer is at while nothing is written. */
    private final FrameLayout words;
    private final EditText field;
    private final TextView at, took;
    private final AssistantPlanView plan;
    private final ImageButton share;
    private final TextView model;
    private final ImageButton button;
    private final ImageButton cancel;
    private final LevelBars bars;
    private final TextView listeningText;
    private final TextView done;
    private AssistantUi.Palette palette;
    /** It stands in the Dock, on the Dock's plate; else it has a ground of its own. */
    private boolean docked;
    /** No button of the Dock is under it. */
    private boolean alone;
    private boolean generating;
    /** What was sent is on its way: the button does nothing more until it is there. */
    private boolean sending;
    private boolean listening;
    private boolean shares;
    /** Between two parents: the focus it loses and takes there is none of the user's. */
    private boolean moving;
    @NonNull private String modelName = "", modelLevel = "";
    @NonNull private PageDock.Model modelState = PageDock.Model.NONE;
    private int modelPercent = ModelMark.NO_RING;
    @Nullable private AssistantNoticeView.Content says, offers;
    @NonNull private List<OpenTerminal> shared = Collections.emptyList();
    @Nullable private Listener listener;

    AssistantComposer(@NonNull Context context, @NonNull AssistantUi.Palette palette) {
        super(context);
        this.palette = palette;
        column = new LinearLayout(context);
        column.setOrientation(LinearLayout.VERTICAL);
        addView(column, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        ask = new AssistantAskView(context, new AssistantAskView.Answers() {
            @Override public void answer(long messageId, int step, @NonNull AssistantApprovals.Answer answer) {
                if (listener != null) listener.onAnswer(messageId, step, answer);
            }

            @Override public void choose(long messageId, int step, @NonNull String choice) {
                if (listener != null) listener.onChoice(messageId, step, choice);
            }
        });
        ask.setOnStop(() -> {
            if (listener != null) listener.onStop();
        });
        column.addView(ask, wide());
        notice = new AssistantNoticeView(context, palette);
        column.addView(notice, wide());
        rule = new View(context);
        rule.setVisibility(GONE);
        plan = new AssistantPlanView(context);
        plan.setOnClickListener(v -> openPlan(false));
        column.addView(plan, wide());
        column.addView(rule, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Math.max(1, AssistantUi.dp(context, 0.8f))));

        chips = new LinearLayout(context);
        extras = new LinearLayout(context);
        pill = new LinearLayout(context);
        pill.setGravity(Gravity.CENTER_VERTICAL);
        pill.setMinimumHeight(AssistantUi.dp(context, CHIP_DP));
        path = AssistantUi.text(context);
        path.setSingleLine(true);
        // As much of a path at any size of text, within the row on a phone held upright.
        android.util.DisplayMetrics screen = getResources().getDisplayMetrics();
        // Asked for the text's own size: Android makes large ones grow by less.
        float larger = android.util.TypedValue.applyDimension(android.util.TypedValue.COMPLEX_UNIT_SP, 14, screen) / (14 * screen.density);
        path.setMaxWidth(Math.min(AssistantUi.dp(context, 220 * larger), Math.min(screen.widthPixels, screen.heightPixels) - AssistantUi.dp(context, 120)));
        // A path is told by its end.
        path.setEllipsize(TextUtils.TruncateAt.START);
        path.setCompoundDrawablePadding(AssistantUi.dp(context, 8));
        path.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        pill.addView(path);
        // Its room is there before its folder is known, so the Dock is as tall from the start.
        pill.setVisibility(INVISIBLE);
        pill.setOnClickListener(v -> {
            if (listener != null) listener.onFolder(pill);
        });
        chipRow = new LinearLayout(context);
        chipRow.addView(pill, chipGap());
        chipRow.addView(extras);
        chipRow.addView(chips);
        chipScroll = new HorizontalScrollView(context) {
            @Override protected void onMeasure(int widthSpec, int heightSpec) {
                // In the field's line it leaves the field at least as much as it takes.
                super.onMeasure(getParent() != line ? widthSpec : MeasureSpec.makeMeasureSpec(
                    MeasureSpec.getSize(widthSpec) / 2, MeasureSpec.AT_MOST), heightSpec);
            }
        };
        chipScroll.setHorizontalScrollBarEnabled(false);
        chipScroll.setHorizontalFadingEdgeEnabled(true);
        chipScroll.setFadingEdgeLength(AssistantUi.dp(context, 28));
        chipScroll.addView(chipRow, new android.widget.FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
            ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER_VERTICAL));

        FrameLayout rows = new FrameLayout(context);
        column.addView(rows, wide());
        line = new Line(context);
        line.setGravity(Gravity.BOTTOM);
        line.setMinimumHeight(AssistantUi.dp(context, LINE_DP));
        rows.addView(line, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        int high = AssistantUi.dp(context, LINE_DP);
        face = new FieldFaceView(context);
        face.setVisibility(GONE);
        // As far in from its end as the round button is from the other.
        line.addView(face, new LinearLayout.LayoutParams(high, high));
        words = new FrameLayout(context);
        line.addView(words, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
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
        field.setMinHeight(high);
        words.addView(field, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        at = AssistantUi.text(context);
        at.setGravity(Gravity.CENTER_VERTICAL);
        at.setSingleLine(true);
        at.setEllipsize(TextUtils.TruncateAt.END);
        at.setCompoundDrawablePadding(AssistantUi.dp(context, 2));
        at.setPaddingRelative(AssistantUi.dp(context, 2), 0, AssistantUi.dp(context, 4), 0);
        at.setVisibility(GONE);
        at.setAccessibilityLiveRegion(ACCESSIBILITY_LIVE_REGION_POLITE);
        words.addView(at, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, high, Gravity.BOTTOM | Gravity.START));
        took = AssistantUi.text(context);
        took.setGravity(Gravity.CENTER_VERTICAL);
        took.setSingleLine(true);
        took.setFontFeatureSettings("tnum");
        took.setPaddingRelative(AssistantUi.dp(context, 8), 0, AssistantUi.dp(context, 8), 0);
        took.setVisibility(GONE);
        line.addView(took, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, high));
        share = AssistantUi.iconButton(context, R.drawable.ic_assistant_attach, R.string.assistant_add_title, 0, 22f);
        share.setBackground(pressedDisc());
        line.addView(share, new LinearLayout.LayoutParams(AssistantUi.dp(context, 44), high));
        model = AssistantUi.text(context);
        model.setGravity(Gravity.CENTER_VERTICAL);
        model.setSingleLine(true);
        model.setEllipsize(TextUtils.TruncateAt.END);
        model.setMaxWidth(AssistantUi.dp(context, MODEL_MOST_DP));
        model.setCompoundDrawablePadding(AssistantUi.dp(context, 4));
        model.setPaddingRelative(AssistantUi.dp(context, 8), 0, AssistantUi.dp(context, 8), 0);
        model.setBackground(AssistantUi.lineRipple(context, 20));
        model.setVisibility(GONE);
        line.addView(model, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, high));
        button = AssistantUi.iconButton(context, R.drawable.ic_assistant_mic, R.string.assistant_dictate, 0, 22f);
        line.addView(button, new LinearLayout.LayoutParams(high, high));

        listeningRow = new LinearLayout(context);
        listeningRow.setOrientation(LinearLayout.HORIZONTAL);
        listeningRow.setGravity(Gravity.CENTER_VERTICAL);
        listeningRow.setVisibility(GONE);
        cancel = AssistantUi.iconButton(context, R.drawable.ic_assistant_close, R.string.assistant_cancel_dictation, 0, 22f);
        listeningRow.addView(cancel, new LinearLayout.LayoutParams(high, high));
        bars = new LevelBars(context);
        LinearLayout.LayoutParams bp = new LinearLayout.LayoutParams(AssistantUi.dp(context, 27),
            AssistantUi.dp(context, 24));
        bp.setMarginEnd(AssistantUi.dp(context, 12));
        listeningRow.addView(bars, bp);
        listeningText = AssistantUi.text(context);
        listeningText.setSingleLine(true);
        listeningText.setEllipsize(TextUtils.TruncateAt.START);
        listeningRow.addView(listeningText, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        done = AssistantUi.text(context);
        done.setText(R.string.assistant_done);
        done.setGravity(Gravity.CENTER);
        done.setPadding(AssistantUi.dp(context, 16), 0, AssistantUi.dp(context, 16), 0);
        done.setContentDescription(context.getString(R.string.assistant_done_description));
        done.setClickable(true);
        LinearLayout.LayoutParams dp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
            AssistantUi.dp(context, DISC_DP));
        dp.setMarginEnd(AssistantUi.dp(context, 4));
        listeningRow.addView(done, dp);
        rows.addView(listeningRow, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, high, Gravity.BOTTOM));

        field.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) { }
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) { }
            @Override public void afterTextChanged(Editable s) {
                refreshLine();
            }
        });
        field.setOnFocusChangeListener((v, hasFocus) -> {
            if (moving) return;
            // They write now: what was over the line goes, and the field's own words are back while it is empty.
            if (hasFocus && work != null) writes = true;
            if (hasFocus) openPlan(false);
            if (!hasFocus) writes = false;
            refreshLine();
            if (listener != null) listener.onFieldFocused(hasFocus);
        });
        field.setOnClickListener(v -> type());
        at.setOnClickListener(v -> tapWork());
        face.setOnClickListener(v -> tapWork());
        button.setOnClickListener(v -> {
            if (listener == null) return;
            if (hasText()) submit();
            else if (stops()) listener.onStop();
            else if (!sending) listener.onMic();
        });
        share.setOnClickListener(v -> {
            if (listener != null) listener.onAdd(share);
        });
        model.setOnClickListener(v -> {
            if (listener != null) listener.onModel(model);
        });
        cancel.setOnClickListener(v -> {
            if (listener != null) listener.onCancelDictation();
        });
        done.setOnClickListener(v -> {
            if (listener != null) listener.onDoneDictation();
        });
        placeChips();
        applyLineCap(context.getResources().getConfiguration());
        applyPalette(palette, false, null);
    }

    private static LinearLayout.LayoutParams wide() {
        return new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
    }

    // ------------------------------------------------------------------------------- place

    /** Whether the Dock has no button under it, as while typing: it then has what they would. */
    void setAlone(boolean alone) {
        if (this.alone == alone) return;
        this.alone = alone;
        boolean shared = share.getVisibility() == VISIBLE, named = model.getVisibility() == VISIBLE;
        refreshLine();
        if (!isShown() || !isLaidOut() || ReducedMotion.isEnabled(getContext())) return;
        boolean shares = share.getVisibility() == VISIBLE;
        if (shares && !shared) comeIn(share);
        if (model.getVisibility() == VISIBLE && !named) comeIn(model);
    }

    private static void comeIn(@NonNull View view) {
        view.setAlpha(0f);
        view.animate().alpha(1f).setDuration(LINE_MS).start();
    }

    private static final long LINE_MS = 160L;

    /** Runs {@code reparent}, which moves this view to another parent; what is typed goes on through it. */
    void move(@NonNull Runnable reparent) {
        boolean typed = field.hasFocus();
        moving = true;
        try {
            reparent.run();
            if (typed) field.requestFocus();
        } finally {
            moving = false;
        }
        if (typed && !field.hasFocus() && listener != null) listener.onFieldFocused(false);
    }

    /** Its height with nothing written and nothing said over it: the one line, and in portrait the row of what the chat has. */
    private int restPx() {
        return AssistantUi.dp(this, LINE_DP) + (chipsInLine() ? 0 : AssistantUi.dp(this, CHIPS_TOP_DP) + Math.max(AssistantUi.dp(this, CHIP_DP), pill.getMeasuredHeight()));
    }

    /** When it was last taller than at rest; 0 for not yet. */
    private long grewAt;
    private static final long GREW_MS = 600L;

    /** Whether it is taller than at rest in the Dock, or was a moment ago: the page is, or is about to be, shorter by that. */
    boolean grew() {
        return docked && grewAt != 0L && android.os.SystemClock.uptimeMillis() - grewAt < GREW_MS
            || docked && getMeasuredHeight() > restPx();
    }

    /** How much taller than at rest it is, px. */
    int grownPx() {
        return Math.max(0, getHeight() - restPx());
    }

    @Nullable private Runnable onSized;

    /** {@code sized} runs when it takes another height. */
    void setOnSized(@Nullable Runnable sized) {
        onSized = sized;
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        if (h != oldh && onSized != null) onSized.run();
    }

    /** A long command gives up what does not fit: the question's buttons and the line stay in view. */
    @Override
    protected void onMeasure(int widthSpec, int heightSpec) {
        // What it is now, before this measure's.
        if (getMeasuredHeight() > restPx()) grewAt = android.os.SystemClock.uptimeMillis();
        if (ask.takeAll()) relay();
        if (ask.getVisibility() != VISIBLE) {
            super.onMeasure(widthSpec, heightSpec);
            return;
        }
        // At its full height first: in a room too low the command would take the buttons' place.
        int free = MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED);
        super.onMeasure(widthSpec, free);
        int most = Math.round(getResources().getDisplayMetrics().heightPixels * (alone ? MOST_TYPING : MOST_REST));
        if (MeasureSpec.getMode(heightSpec) != MeasureSpec.UNSPECIFIED) most = Math.min(most, MeasureSpec.getSize(heightSpec));
        int over = column.getMeasuredHeight() - most;
        if (over <= 0 || !ask.giveUp(over)) return;
        relay();
        super.onMeasure(widthSpec, free);
    }

    private void relay() {
        column.forceLayout();
        forceLayout();
    }

    /** On its side the page is low and wide: what the chat has stands in the field's line, not over it. */
    private boolean chipsInLine() {
        return getResources().getConfiguration().orientation == Configuration.ORIENTATION_LANDSCAPE;
    }

    private void placeChips() {
        boolean inLine = chipsInLine();
        ViewGroup wanted = inLine ? line : column;
        if (chipScroll.getParent() == wanted) return;
        if (chipScroll.getParent() instanceof ViewGroup) ((ViewGroup) chipScroll.getParent()).removeView(chipScroll);
        int start = AssistantUi.dp(this, inLine ? 4 : 10);
        chipRow.setPaddingRelative(start, inLine ? 0 : AssistantUi.dp(this, CHIPS_TOP_DP), 0, 0);
        if (inLine) line.addView(chipScroll, line.indexOfChild(face) + 1, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, AssistantUi.dp(this, LINE_DP)));
        else column.addView(chipScroll, column.indexOfChild(rule) + 1, wide());
    }

    @Override
    protected void onConfigurationChanged(Configuration newConfig) {
        super.onConfigurationChanged(newConfig);
        applyLineCap(newConfig);
        placeChips();
    }

    private void applyLineCap(@NonNull Configuration config) {
        field.setMaxLines(config.orientation == Configuration.ORIENTATION_LANDSCAPE
            ? MAX_LINES_LANDSCAPE : MAX_LINES);
    }

    // ------------------------------------------------------------------------------- over the line

    /** The step the user is asked about; null for none. */
    void setQuestion(@Nullable AssistantAskView.Question question) {
        if (!ask.ask(question)) return;
        refreshPanel();
        dressHint();
        refreshLine();
    }

    /** What the empty field is for. */
    private void dressHint() {
        field.setHint(ask.asksToChoose() ? R.string.assistant_composer_hint_choice : R.string.assistant_composer_hint);
    }

    /** Whether the round button ends the answer, with nothing typed: the user who is to choose may say it there instead. */
    private boolean stops() {
        return generating && !ask.asksToChoose();
    }

    /** What the page has to say, before any offer; null for nothing. */
    void setNotice(@Nullable AssistantNoticeView.Content content) {
        says = content;
        refreshPanel();
    }

    /** What the app offers while there is nothing to say; null for nothing. */
    void setOffer(@Nullable AssistantNoticeView.Content content) {
        offers = content;
        refreshPanel();
    }

    private void refreshPanel() {
        boolean asks = ask.asks();
        // What the user is asked goes before all else, and what they opened before what is said.
        if (asks) planOpen = false;
        AssistantUi.setVisible(ask, asks);
        AssistantUi.setVisible(plan, planOpen);
        notice.show(asks || planOpen ? null : says != null ? says : offers);
        // A question on a ground of its own is apart from the field already.
        AssistantUi.setVisible(rule, asks ? !ask.hasGround() : planOpen || notice.getVisibility() == VISIBLE);
    }

    @androidx.annotation.VisibleForTesting
    @NonNull AssistantNoticeView notice() { return notice; }

    @androidx.annotation.VisibleForTesting
    @NonNull AssistantAskView ask() { return ask; }

    // ------------------------------------------------------------------------------- shared terminals

    /**
     * Whether the user's terminals can be shared with this chat's model, and those that are. Nothing is
     * laid out for what already shows.
     */
    void setShares(boolean offered, @NonNull List<OpenTerminal> terminals) {
        List<OpenTerminal> now = offered ? terminals : Collections.emptyList();
        boolean moves = offered != shares, differs = !now.equals(shared);
        boolean same = now.size() == shared.size();
        for (int i = 0; same && i < now.size(); i++) same = now.get(i).shell == shared.get(i).shell;
        shares = offered;
        shared = now;
        if (moves) refreshLine();
        if (!differs) return;
        // A program may give its terminal another title many times a second: the × under a finger stays.
        if (same) for (int i = 0; i < now.size(); i++) name((ViewGroup) chips.getChildAt(i), now.get(i));
        else fillChips();
    }

    private void fillChips() {
        chips.removeAllViews();
        for (int i = 0; i < shared.size(); i++) {
            int index = i;
            LinearLayout chip = chip(chipIcon(R.drawable.ic_ms_terminal), 18f, () -> {
                if (listener != null) listener.onUnshare(index);
            });
            name(chip, shared.get(i));
            chips.addView(chip, chipGap());
        }
    }

    private boolean sandbox;
    @NonNull private String folder = "";
    private boolean folderChanges;
    @NonNull private List<java.io.File> files = Collections.emptyList();

    /**
     * The folder the chat works in, as its path is written, "" while that is not known; {@code folderChanges}: another can
     * be chosen. And the files the next question goes with.
     */
    void setExtras(boolean sandbox, @NonNull String folder, boolean folderChanges, @NonNull List<java.io.File> files) {
        if (!folder.equals(this.folder) || folderChanges != this.folderChanges) {
            this.folder = folder;
            this.folderChanges = folderChanges;
            dressFolder();
        }
        if (sandbox == this.sandbox && files.equals(this.files)) return;
        this.sandbox = sandbox;
        this.files = new java.util.ArrayList<>(files);
        fillExtras();
    }

    private void dressFolder() {
        Context c = getContext();
        float corner = AssistantUi.dp(c, 16);
        android.graphics.drawable.Drawable ground = AssistantUi.fill(ColorUtils.setAlphaComponent(palette.onSurface, 26), corner);
        if (folderChanges) ground = new android.graphics.drawable.RippleDrawable(
            ColorStateList.valueOf(ColorUtils.setAlphaComponent(palette.onSurface, 51)), ground, null);
        int inset = AssistantUi.dp(c, 2);
        pill.setBackground(new android.graphics.drawable.InsetDrawable(ground, 0, inset, 0, inset));
        // After the background, which sets one of its own.
        pill.setPaddingRelative(AssistantUi.dp(c, 12), 0, AssistantUi.dp(c, folderChanges ? 10 : 14), 0);
        AssistantUi.type(path, 14f, 20f, false, palette.onSurface);
        path.setCompoundDrawablesRelative(small(R.drawable.ic_symbol_folder, 18, palette.primary), null,
            folderChanges ? small(R.drawable.ic_assistant_chevron, 16, palette.onSurfaceVariant) : null, null);
        AssistantUi.setText(path, folder);
        pill.setContentDescription(c.getString(R.string.assistant_folder_pill, folder));
        pill.setClickable(folderChanges);
        pill.setFocusable(folderChanges);
        int seen = folder.isEmpty() ? INVISIBLE : VISIBLE;
        if (pill.getVisibility() != seen) pill.setVisibility(seen);
    }

    @Nullable
    private android.graphics.drawable.Drawable small(int icon, float dp, int tint) {
        android.graphics.drawable.Drawable mark = androidx.core.content.ContextCompat.getDrawable(getContext(), icon);
        if (mark == null) return null;
        mark = mark.mutate();
        mark.setTint(tint);
        mark.setBounds(0, 0, AssistantUi.dp(this, dp), AssistantUi.dp(this, dp));
        return mark;
    }

    private void fillExtras() {
        Context c = getContext();
        extras.removeAllViews();
        if (sandbox) {
            LinearLayout chip = chip(chipIcon(R.drawable.ic_ms_deployed_code), 18f, () -> {
                if (listener != null) listener.onSandboxOff();
            });
            TextView words = (TextView) chip.getChildAt(1);
            words.setTextColor(palette.onSurface);
            words.setText(R.string.assistant_sandbox_title);
            chip.getChildAt(2).setContentDescription(c.getString(R.string.assistant_sandbox_off));
            extras.addView(chip, chipGap());
        }
        for (int i = 0; i < files.size(); i++) {
            int index = i;
            java.io.File file = files.get(i);
            boolean picture = AssistantAttachments.isPicture(file.getPath());
            android.widget.ImageView mark = picture ? AssistantAttachments.thumb(c, 8f) : chipIcon(R.drawable.ic_rl_file);
            LinearLayout chip = chip(mark, picture ? 26f : 18f, () -> {
                if (listener != null) listener.onFileOff(index);
            });
            TextView words = (TextView) chip.getChildAt(1);
            if (picture) {
                mark.setContentDescription(c.getString(R.string.assistant_picture));
                // Its place while it is on its way.
                mark.setBackgroundColor(ColorUtils.setAlphaComponent(palette.onSurface, 40));
                chip.setPadding(AssistantUi.dp(c, 6), 0, 0, 0);
                words.setVisibility(GONE);
            } else {
                words.setTextColor(palette.onSurface);
                words.setMaxWidth(AssistantUi.dp(c, 180));
                AssistantAttachments.name(words, file.getPath());
            }
            chip.getChildAt(2).setContentDescription(c.getString(R.string.assistant_file_off, file.getName()));
            extras.addView(chip, chipGap());
            if (picture && listener != null) listener.showPicture(mark, file.getPath());
        }
    }

    @NonNull
    private LinearLayout.LayoutParams chipGap() {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMarginEnd(AssistantUi.dp(this, 6));
        return lp;
    }

    @NonNull
    private android.widget.ImageView chipIcon(int icon) {
        android.widget.ImageView v = new android.widget.ImageView(getContext());
        v.setImageResource(icon);
        androidx.core.widget.ImageViewCompat.setImageTintList(v, android.content.res.ColorStateList.valueOf(palette.primary));
        return v;
    }

    /** What the chat was given: {@code mark}, its words, and an × that takes it back. */
    @NonNull
    private LinearLayout chip(@NonNull android.widget.ImageView mark, float markDp, @NonNull Runnable remove) {
        Context c = getContext();
        LinearLayout chip = new LinearLayout(c);
        chip.setGravity(Gravity.CENTER_VERTICAL);
        chip.setMinimumHeight(AssistantUi.dp(c, CHIP_DP));
        int inset = AssistantUi.dp(c, 2);
        chip.setBackground(new android.graphics.drawable.InsetDrawable(
            AssistantUi.fill(ColorUtils.setAlphaComponent(palette.onSurface, 26), AssistantUi.dp(c, 16)), 0, inset, 0, inset));
        // After the background, which sets one of its own.
        chip.setPadding(AssistantUi.dp(c, 12), 0, 0, 0);
        chip.addView(mark, new LinearLayout.LayoutParams(AssistantUi.dp(c, markDp), AssistantUi.dp(c, markDp)));
        TextView words = AssistantUi.text(c);
        AssistantUi.type(words, 14f, 20f, false, palette.onSurfaceVariant);
        words.setSingleLine(true);
        words.setMaxWidth(AssistantUi.dp(c, 220));
        words.setEllipsize(android.text.TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams wp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
            ViewGroup.LayoutParams.WRAP_CONTENT);
        wp.setMarginStart(AssistantUi.dp(c, 8));
        chip.addView(words, wp);
        ImageButton off = AssistantUi.iconButton(c, R.drawable.ic_assistant_close, R.string.assistant_cancel,
            palette.onSurfaceVariant, 18f, CHIP_DP);
        off.setOnClickListener(v -> remove.run());
        chip.addView(off, new LinearLayout.LayoutParams(AssistantUi.dp(c, 40), AssistantUi.dp(c, CHIP_DP)));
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

    // ------------------------------------------------------------------------------- the face, and what an answer is at

    /** What the answer being written is at. */
    static final class Work {
        /** Which step of its checklist, "2 of 4", or empty; what that is, or what it waits for; and the list, or null. */
        @NonNull final String count, says;
        @Nullable final String plan;
        /** It has thought something: a tap shows it where there is no list. */
        final boolean thinks;
        /** When it began, 0 for a time that says nothing. */
        final long sinceMs;

        Work(@NonNull String count, @NonNull String says, @Nullable String plan, boolean thinks, long sinceMs) {
            this.count = count;
            this.says = says;
            this.plan = plan;
            this.thinks = thinks;
            this.sinceMs = sinceMs;
        }

        boolean same(@Nullable Work o) {
            return o != null && count.equals(o.count) && says.equals(o.says) && java.util.Objects.equals(plan, o.plan)
                && thinks == o.thinks && sinceMs == o.sinceMs;
        }
    }

    @Nullable private Work work;
    private boolean planOpen;
    /** The user is about to write into the answer: the empty field says what it is for, not what the answer is at. */
    private boolean writes;
    private final Runnable tick = this::tellTime;

    @NonNull FieldFaceView face() { return face; }

    /** Whether the face stands in the field. */
    void setFace(boolean is) {
        AssistantUi.setVisible(face, is);
        refreshLine();
    }

    /** What the answer being written is at, in the empty field's place; null for none. */
    void setWork(@Nullable Work next) {
        if (next == null ? work == null : next.same(work)) return;
        work = next;
        if (next == null) writes = false;
        if (next == null || next.plan == null) openPlan(false);
        else if (planOpen) plan.show(next.plan, palette);
        refreshLine();
    }

    /** Whether the empty field says what the answer is at. */
    private boolean saysWork() {
        return work != null && !writes && !planOpen && !hasText() && !(work.count + work.says).isEmpty();
    }

    /** What it is at was tapped, or the face: the checklist opens over the line, or what it thinks in the chat; else they want to write. */
    private void tapWork() {
        if (planOpen) openPlan(false);
        else if (work != null && work.plan != null && !ask.asks()) openPlan(true);
        else if (work != null && work.thinks && listener != null) listener.onThoughts();
        else type();
    }

    private void type() {
        writes = work != null;
        openPlan(false);
        refreshLine();
        if (!field.hasFocus()) field.requestFocus();
        if (listener != null) listener.onFieldTapped();
    }

    private void openPlan(boolean open) {
        if (open == planOpen || open && (work == null || work.plan == null)) return;
        planOpen = open;
        if (open) {
            plan.show(work.plan, palette);
            plan.scrollTo(0, 0);
        }
        refreshPanel();
        refreshLine();
    }

    private void dressWork() {
        boolean says = saysWork();
        AssistantUi.setVisible(at, says);
        // Read by its hint, the field is what it always was.
        field.setHintTextColor(says ? 0 : palette.onSurfaceVariant);
        field.setCursorVisible(!says);
        if (says) {
            android.text.SpannableStringBuilder out = new android.text.SpannableStringBuilder(work.count);
            if (!work.count.isEmpty()) {
                out.setSpan(new android.text.style.ForegroundColorSpan(palette.onSurface), 0, out.length(), android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                out.setSpan(new android.text.style.TypefaceSpan("sans-serif-medium"), 0, out.length(), android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                out.append("  ");
            }
            out.append(work.says);
            AssistantUi.setText(at, out);
            boolean opens = work.plan != null || work.thinks;
            android.graphics.drawable.Drawable up = opens ? androidx.core.content.ContextCompat.getDrawable(getContext(), R.drawable.ic_assistant_up) : null;
            if (up != null) {
                up = up.mutate();
                up.setTint(palette.onSurfaceVariant);
                up.setBounds(0, 0, AssistantUi.dp(this, 18), AssistantUi.dp(this, 18));
            }
            at.setCompoundDrawablesRelative(null, null, up, null);
        }
        tellTime();
    }

    /** How long it has been at it, told again each second. */
    private void tellTime() {
        removeCallbacks(tick);
        long ms = work == null || work.sinceMs == 0L ? 0L : System.currentTimeMillis() - work.sinceMs;
        boolean tells = ms >= 1000L && !hasText() && !ask.asks();
        AssistantUi.setVisible(took, tells);
        if (tells) {
            long whole = ms / 1000L * 1000L;
            String time = AssistantSpeed.timeWithUnit(whole, getContext().getString(R.string.assistant_speed_seconds));
            // Whole seconds: a tenth is no news while it goes on.
            if (whole < 9950L) time = getContext().getString(R.string.assistant_speed_seconds, String.format(java.util.Locale.getDefault(), "%d", whole / 1000L));
            AssistantUi.setText(took, time);
        }
        if (work != null && work.sinceMs != 0L && isShown()) postDelayed(tick, 1000L - Math.floorMod(ms, 1000L));
    }

    @Override
    public void onVisibilityAggregated(boolean isVisible) {
        super.onVisibilityAggregated(isVisible);
        if (isVisible && work != null) tellTime();
        else removeCallbacks(tick);
    }

    /** The field's line. The model's name takes what the field's own words leave of it, so those stay on one line. */
    private final class Line extends LinearLayout {
        Line(@NonNull Context context) {
            super(context);
        }

        @Override
        protected void onMeasure(int widthSpec, int heightSpec) {
            if (model.getVisibility() == VISIBLE && MeasureSpec.getMode(widthSpec) != MeasureSpec.UNSPECIFIED) {
                float left = MeasureSpec.getSize(widthSpec) - AssistantUi.dp(this, LINE_DP)
                    - ((LayoutParams) words.getLayoutParams()).getMarginStart() - field.getPaddingStart() - field.getPaddingEnd()
                    - field.getPaint().measureText(field.getHint().toString()) - 1f;
                if (face.getVisibility() == VISIBLE) left -= AssistantUi.dp(this, LINE_DP);
                if (share.getVisibility() == VISIBLE) left -= AssistantUi.dp(this, 44);
                int most = Math.min(AssistantUi.dp(this, MODEL_MOST_DP), (int) left);
                // Of less than its mark, five letters and the arrow no name can be read.
                float least = AssistantUi.dp(this, MODEL_MARKS_DP) + model.getPaint().measureText("Fable");
                model.setMaxWidth(most < least ? 0 : most);
            }
            super.onMeasure(widthSpec, heightSpec);
        }
    }

    private static final int MODEL_MOST_DP = 170, MODEL_MARKS_DP = 58;

    // ------------------------------------------------------------------------------- the line

    /** The model's readable name, how hard it is told to think ("" for its own choice) and how far on it is, for the end of the empty field. */
    void setModel(@NonNull String name, @NonNull String level, @NonNull PageDock.Model state, int percent) {
        if (name.equals(modelName) && level.equals(modelLevel) && state == modelState && percent == modelPercent) return;
        modelName = name;
        modelLevel = level;
        modelState = state;
        modelPercent = percent;
        dressModel();
        refreshLine();
    }

    private void dressModel() {
        Context c = getContext();
        boolean none = modelState == PageDock.Model.NONE;
        AssistantUi.type(model, 14f, 20f, true, none ? palette.onSurfaceVariant : palette.onSurface);
        android.text.SpannableStringBuilder words = new android.text.SpannableStringBuilder(none ? c.getString(R.string.assistant_chip_no_model) : modelName);
        if (!none && !modelLevel.isEmpty()) {
            int from = words.length();
            words.append(" ").append(modelLevel);
            words.setSpan(new android.text.style.ForegroundColorSpan(palette.onSurfaceVariant), from, words.length(), android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            words.setSpan(new android.text.style.TypefaceSpan("sans-serif"), from, words.length(), android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        }
        model.setText(words);
        ModelMark mark = none ? null : new ModelMark(c);
        if (mark != null) {
            mark.set(modelState, modelPercent, palette.onSurface, palette.primary);
            mark.setBounds(0, 0, mark.getIntrinsicWidth(), mark.getIntrinsicHeight());
        }
        model.setCompoundDrawablesRelative(mark, null, small(R.drawable.ic_assistant_chevron, 16, palette.onSurfaceVariant), null);
        model.setContentDescription(com.termux.app.controlbar.DockModel.spoken(c, modelName, modelLevel, modelState, modelPercent));
    }

    /** What stands in the line for what is written, and what the round button does. */
    private void refreshLine() {
        boolean text = hasText(), says = saysWork();
        AssistantUi.setVisible(share, alone && shares && !says);
        AssistantUi.setVisible(model, alone && !text && work == null);
        dressWork();
        int over = Math.max(0, (AssistantUi.dp(this, LINE_DP) - field.getLineHeight()) / 2);
        int by = AssistantUi.dp(this, 2);
        // The inset is a margin, not a padding: the text then moves in the layout that gives the face its room.
        LinearLayout.LayoutParams inset = (LinearLayout.LayoutParams) words.getLayoutParams();
        int in = face.getVisibility() == VISIBLE ? 0 : AssistantUi.dp(this, 12);
        if (inset.getMarginStart() != in) {
            inset.setMarginStart(in);
            words.setLayoutParams(inset);
        }
        if (field.getPaddingStart() != by || field.getPaddingTop() != over) field.setPaddingRelative(by, over, AssistantUi.dp(this, 4), over);
        // One button: what is typed can be sent while an answer is written, and with nothing typed it stops that.
        boolean stops = stops() && !text, sends = text || sending && !generating;
        int does = stops ? 1 : sends ? 2 : 3;
        // Asked at every letter, and it changes at the first.
        if (does == buttonDoes) return;
        buttonDoes = does;
        // Stop is quiet; what goes on from here is the accent's.
        int fill = stops ? ColorUtils.setAlphaComponent(palette.onSurface, 41) : palette.primary;
        int round = AssistantUi.dp(this, (LINE_DP - DISC_DP) / 2f);
        button.setBackground(new android.graphics.drawable.InsetDrawable(new android.graphics.drawable.RippleDrawable(
            ColorStateList.valueOf(ColorUtils.setAlphaComponent(stops ? palette.onSurface : palette.onPrimary, 51)),
            discFill(fill), null), round));
        // After the background, which sets one of its own.
        int pad = AssistantUi.dp(this, (LINE_DP - 22) / 2f);
        button.setPadding(pad, pad, pad, pad);
        AssistantUi.tint(button, stops ? palette.onSurface : palette.onPrimary);
        button.setImageResource(stops ? R.drawable.ic_assistant_stop : sends ? R.drawable.ic_assistant_send : R.drawable.ic_assistant_mic);
        button.setContentDescription(getContext().getString(stops ? R.string.assistant_stop : sends ? R.string.assistant_send
            : R.string.assistant_dictate));
    }

    @Nullable private RetroCase worn;

    /** Its filled buttons are lit as the lit pieces of {@code worn} beside it are; null on glass. The next dress shows it. */
    void setCase(@Nullable RetroCase worn) {
        this.worn = worn;
    }

    /** A filled button in {@code colour}: square in a TFT's case, and in the light's two colours where a case has two. */
    @NonNull
    private GradientDrawable discFill(int colour) {
        boolean square = worn != null && worn.finish == RetroCase.Finish.TFT;
        GradientDrawable disc = AssistantUi.fill(colour, AssistantUi.dp(this, square ? RetroCaseSkin.TFT_CORNER_DP : DISC_DP / 2f));
        if (worn != null && worn.litTo != worn.lit && colour == worn.lit) {
            disc.setOrientation(GradientDrawable.Orientation.TL_BR);
            disc.setColors(new int[] {worn.lit, worn.litTo});
        }
        return disc;
    }

    /** What a button shows when it is pressed: a disc no wider than itself. */
    @NonNull
    private android.graphics.drawable.Drawable pressedDisc() {
        android.graphics.drawable.Drawable pressed = AssistantUi.rippleBackground(getContext());
        if (pressed instanceof android.graphics.drawable.RippleDrawable) {
            ((android.graphics.drawable.RippleDrawable) pressed).setRadius(AssistantUi.dp(this, DISC_DP / 2f));
        }
        return pressed;
    }

    /** Sends the field's text when it is not blank: what Send does, and Enter. */
    void submit() {
        if (listener == null) return;
        String text = text();
        if (!text.trim().isEmpty()) listener.onSend(text.trim());
    }

    /** What the round button is dressed for: 1 Stop, 2 Send, 3 the microphone; 0 for a dress to come. */
    private int buttonDoes;

    private boolean hasText() {
        return !text().trim().isEmpty();
    }

    /** Whether the field holds the focus, which is when the launcher's keyboard types into it. */
    boolean isTyping() {
        return field.hasFocus();
    }

    void setListener(@Nullable Listener listener) {
        this.listener = listener;
    }

    /** Everything on it is made of the ink and the accent, so it reads on the Dock's plate ({@code docked}) in any theme. */
    void applyPalette(@NonNull AssistantUi.Palette p, boolean docked, @Nullable android.graphics.drawable.Drawable plate) {
        palette = p;
        this.docked = docked;
        // Never glass on glass: over the page's pane it is a fill, the Dock's own or one of the page's.
        setBackground(docked ? null : plate != null ? plate : AssistantUi.fill(p.surfaceHigh, AssistantUi.dp(this, LINE_DP / 2f)));
        AssistantUi.body(field, p.onSurface);
        AssistantUi.body(at, p.onSurfaceVariant);
        // Made anew, in these colours.
        at.setText("");
        AssistantUi.type(took, 13f, 18f, false, p.onSurfaceVariant);
        face.setColour(p.primary);
        if (planOpen) plan.show(work.plan, p);
        field.setHighlightColor(ColorUtils.setAlphaComponent(p.primary, 90));
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.Q && field.getTextCursorDrawable() != null) {
            android.graphics.drawable.Drawable caret = field.getTextCursorDrawable().mutate();
            caret.setTint(p.primary);
            field.setTextCursorDrawable(caret);
        }
        rule.setBackgroundColor(ColorUtils.setAlphaComponent(p.onSurface, 31));
        AssistantUi.tint(share, p.onSurface);
        ask.setPalette(p);
        notice.setPalette(p);
        dressFolder();
        fillExtras();
        fillChips();
        AssistantUi.tint(cancel, p.onSurface);
        AssistantUi.body(listeningText, p.onSurfaceVariant);
        AssistantUi.labelSmall(done, p.onPrimary);
        done.setBackground(discFill(p.primary));
        bars.setColor(p.primary);
        dressModel();
        buttonDoes = 0;
        refreshLine();
    }

    boolean isDocked() { return docked; }

    /** An answer is written: the round button stops it while the field is empty. */
    void setGenerating(boolean generating) {
        if (this.generating == generating) return;
        this.generating = generating;
        refreshLine();
    }

    /** A question went out and its answer has not begun: the button stays what was pressed, and is Stop next. */
    void setSending(boolean sending) {
        if (this.sending == sending) return;
        this.sending = sending;
        refreshLine();
    }

    @NonNull
    String text() {
        return field.getText().toString();
    }

    void clearText() {
        writes = false;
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

    /** {@code quote} goes before what is written, and the user writes on after that. */
    void quote(@NonNull String quote) {
        field.getText().insert(0, quote);
        field.setSelection(field.getText().length());
        type();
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
        // Kept in its place, so nothing moves under the thread.
        line.setVisibility(on ? INVISIBLE : VISIBLE);
        listeningRow.setVisibility(on ? VISIBLE : GONE);
        if (on) {
            listeningText.setText(R.string.assistant_listening);
            bars.setLevel(0f);
        }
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
