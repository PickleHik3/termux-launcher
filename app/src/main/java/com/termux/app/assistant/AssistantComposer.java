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
import com.termux.app.assistant.cursor.CursorView;
import com.termux.app.controlbar.DockAssistant;
import com.termux.app.chrome.RetroCase;
import com.termux.app.chrome.RetroCaseSkin;
import com.termux.app.page.ModelMark;
import com.termux.app.page.PageDock;

import java.util.Collections;
import java.util.List;
import java.util.function.Supplier;

/**
 * The foot of the Assistant's page (ADR 0099): over it the pills of what the chat has (the folder it works in, the model,
 * the user's own Dock buttons, then the files that go with the next question and the terminals shared with the chat);
 * under them the way to the chats, and the capsule. That is the text field, one line that grows to six (three in
 * landscape) and then scrolls inside, with Attach at its start and one round button at its end: the microphone, Send once
 * there is text, Stop while an answer is written. While one is, the capsule says what that is at and how far
 * ({@link Work}) until the user writes; a tap opens its checklist over the line ({@link AssistantPlanView}). A question of
 * the agent's ({@link AssistantAskView}) takes the whole foot; what the page has to say ({@link AssistantNoticeView})
 * stands over the line. While dictating, the Listening row takes the line's place at the same height.
 *
 * <p>It stands free on the page, each piece on glass of its own, or over the rows of a Dock that has items of its own to
 * draw, on that one's plate ({@link PageDock.Seat#free}).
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

        /** The question is not about what is on the screen. */
        default void onScreenOff() { }

        /** They take the chat out of the sandbox. */
        default void onSandboxOff() { }

        /** The {@code index}th file goes. */
        default void onFileOff(int index) { }

        /** Puts the picture at {@code path} in {@code view}. */
        default void showPicture(@NonNull android.widget.ImageView view, @NonNull String path) { }

        /** The model's name was tapped. */
        default void onModel(@NonNull View at) { }

        /** The chats are wanted; {@code at} is the button. */
        default void onChats(@NonNull View at) { }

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
    /** One line's height on a Dock's plate and on a phone on its side, and free on the page; and the round button's in it. */
    private static final int LOW_DP = 48, LINE_DP = 58;
    private static final int LOW_DISC_DP = 40, DISC_DP = 44;
    /** Between the pills and what is under them, and between the round button and the capsule. */
    private static final int PILLS_GAP_DP = 10, GAP_DP = 8;
    private static final int CARD_RADIUS_DP = 32, DOCK_CARD_RADIUS_DP = 24;
    /** The most of the screen's height the field and what stands over it take: at rest, with a keyboard under them, and as the card that asks who answers. */
    private static final float MOST_REST = .62f, MOST_TYPING = .36f, MOST_FIRST = .86f;

    private final LinearLayout column;
    /** The way to the chats beside the capsule. */
    private final LinearLayout foot;
    private final FrameLayout chatsHold;
    private final ImageButton chats;
    private final TextView waits;
    /** The capsule, and the card it is while something stands over its line. */
    private final LinearLayout capsule;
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
    /** The user's own Dock buttons, while the field stands free. */
    private final LinearLayout own;
    private final LinearLayout chipRow;
    /** The chip of what was on the screen as the Assistant was called; and the room before the model, in the Dock. */
    private final LinearLayout seen;
    private final View spring;
    private final LinearLayout line;
    private final LinearLayout listeningRow;
    private final EditText field;
    /** What an answer is at, in the line's place: the turning cursor, the step, how long and how far. */
    private final LinearLayout job;
    private final CursorView turns;
    private final TextView at, took, count;
    private final ImageButton stop;
    private final FrameLayout rows;
    private final AssistantPlanView plan;
    private final ImageButton share;
    private final TextView model;
    private final ImageButton button;
    private final ImageButton cancel;
    private final LevelBars bars;
    private final TextView listeningText;
    private final TextView done;
    private AssistantUi.Palette palette;
    /** It stands free on the page, and what it has of its Dock; null on the Dock's plate. */
    @Nullable private PageDock.Free free;
    /** What its pieces are made of there: null for glass of {@link #body}. */
    @Nullable private Supplier<android.graphics.drawable.Drawable> plate;
    @NonNull private AssistantGlass.Body body = AssistantGlass.Body.CLEAR;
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
        foot = new LinearLayout(context);
        foot.setGravity(Gravity.BOTTOM);
        chatsHold = new FrameLayout(context);
        chats = AssistantUi.iconButton(context, R.drawable.ic_assistant_chats, R.string.assistant_chats_button, 0, 24f);
        chats.setTooltipText(context.getString(R.string.assistant_chats_button));
        chats.setOnClickListener(v -> {
            if (listener != null) listener.onChats(chats);
        });
        chatsHold.addView(chats, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        waits = AssistantUi.text(context);
        waits.setGravity(Gravity.CENTER);
        waits.setMinWidth(AssistantUi.dp(context, WAITS_DP));
        waits.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        waits.setVisibility(GONE);
        chatsHold.addView(waits, new LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, AssistantUi.dp(context, WAITS_DP), Gravity.TOP | Gravity.END));
        foot.addView(chatsHold);
        capsule = new LinearLayout(context);
        capsule.setOrientation(LinearLayout.VERTICAL);
        foot.addView(capsule, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        column.addView(foot, wide());

        ask = new AssistantAskView(context, new AssistantAskView.Answers() {
            @Override public void answer(long messageId, int step, @NonNull AssistantApprovals.Answer answer) {
                if (listener != null) listener.onAnswer(messageId, step, answer);
            }

            @Override public void choose(long messageId, int step, @NonNull String choice) {
                if (listener != null) listener.onChoice(messageId, step, choice);
            }
        }, true);
        ask.setOnStop(() -> {
            if (listener != null) listener.onStop();
        });
        capsule.addView(ask, wide());
        notice = new AssistantNoticeView(context, palette);
        capsule.addView(notice, wide());
        rule = new View(context);
        rule.setVisibility(GONE);
        plan = new AssistantPlanView(context);
        plan.setOnClickListener(v -> openPlan(false));
        capsule.addView(plan, wide());
        capsule.addView(rule, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Math.max(1, AssistantUi.dp(context, 0.8f))));

        chips = new LinearLayout(context);
        extras = new LinearLayout(context);
        pill = new LinearLayout(context);
        pill.setGravity(Gravity.CENTER_VERTICAL);
        pill.setMinimumHeight(AssistantUi.dp(context, CHIP_DP));
        path = AssistantUi.mono(context, 13.5f);
        path.setSingleLine(true);
        // As much of a path at any size of text, within the row on a phone held upright.
        android.util.DisplayMetrics screen = getResources().getDisplayMetrics();
        // Asked for the text's own size: Android makes large ones grow by less.
        float larger = android.util.TypedValue.applyDimension(android.util.TypedValue.COMPLEX_UNIT_SP, 14, screen) / (14 * screen.density);
        int row = Math.min(screen.widthPixels, screen.heightPixels) - AssistantUi.dp(context, 120);
        path.setMaxWidth(Math.min(AssistantUi.dp(context, 220 * larger), row));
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
        model = AssistantUi.text(context);
        model.setGravity(Gravity.CENTER_VERTICAL);
        model.setSingleLine(true);
        model.setEllipsize(TextUtils.TruncateAt.END);
        model.setMaxWidth(Math.min(AssistantUi.dp(context, MODEL_MOST_DP * larger), row));
        model.setMinHeight(AssistantUi.dp(context, CHIP_DP));
        model.setCompoundDrawablePadding(AssistantUi.dp(context, 8));
        model.setVisibility(GONE);
        own = new LinearLayout(context);
        chipRow = new AssistantChipRow(context, pill);
        pill.setLayoutParams(chipGap());
        model.setLayoutParams(chipGap());
        seen = new LinearLayout(context);
        spring = new View(context);
        spring.setLayoutParams(new LinearLayout.LayoutParams(0, 0, 1f));
        chipScroll = new HorizontalScrollView(context) {
            @Override protected void onMeasure(int widthSpec, int heightSpec) {
                // Beside the capsule it leaves that at least as much as it takes.
                super.onMeasure(getParent() != foot ? widthSpec : MeasureSpec.makeMeasureSpec(
                    MeasureSpec.getSize(widthSpec) / 2, MeasureSpec.AT_MOST), heightSpec);
            }
        };
        orderPills();
        chipScroll.setHorizontalScrollBarEnabled(false);
        chipScroll.setHorizontalFadingEdgeEnabled(true);
        chipScroll.setFadingEdgeLength(AssistantUi.dp(context, 28));
        chipScroll.addView(chipRow, new android.widget.FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
            ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER_VERTICAL));

        rows = new FrameLayout(context);
        capsule.addView(rows, wide());
        line = new LinearLayout(context);
        line.setGravity(Gravity.BOTTOM);
        rows.addView(line, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        int high = AssistantUi.dp(context, LINE_DP);
        share = AssistantUi.iconButton(context, R.drawable.ic_assistant_add, R.string.assistant_add_title, 0, 24f);
        share.setTooltipText(context.getString(R.string.assistant_add_title));
        share.setBackground(pressedDisc());
        line.addView(share, new LinearLayout.LayoutParams(AssistantUi.dp(context, 46), high));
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
        line.addView(field, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        button = AssistantUi.iconButton(context, R.drawable.ic_assistant_mic, R.string.assistant_dictate, 0, 22f);
        line.addView(button, new LinearLayout.LayoutParams(high, high));

        job = new LinearLayout(context);
        job.setGravity(Gravity.CENTER_VERTICAL);
        job.setPaddingRelative(AssistantUi.dp(context, 15), 0, 0, 0);
        job.setVisibility(GONE);
        turns = new CursorView(context, 27f);
        job.addView(turns);
        LinearLayout says = new LinearLayout(context);
        says.setOrientation(LinearLayout.VERTICAL);
        at = AssistantUi.text(context);
        at.setSingleLine(true);
        at.setEllipsize(TextUtils.TruncateAt.END);
        at.setAccessibilityLiveRegion(ACCESSIBILITY_LIVE_REGION_POLITE);
        says.addView(at, wide());
        took = AssistantUi.text(context);
        took.setSingleLine(true);
        took.setEllipsize(TextUtils.TruncateAt.END);
        took.setFontFeatureSettings("tnum");
        says.addView(took, wide());
        LinearLayout.LayoutParams sp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        sp.setMarginStart(AssistantUi.dp(context, 12));
        job.addView(says, sp);
        count = AssistantUi.text(context);
        count.setSingleLine(true);
        count.setFontFeatureSettings("tnum");
        LinearLayout.LayoutParams np = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        np.setMarginStart(AssistantUi.dp(context, 10));
        np.setMarginEnd(AssistantUi.dp(context, 4));
        job.addView(count, np);
        stop = AssistantUi.iconButton(context, R.drawable.ic_assistant_stop, R.string.assistant_stop, 0, 22f);
        stop.setOnClickListener(v -> {
            if (listener != null) listener.onStop();
        });
        job.addView(stop, new LinearLayout.LayoutParams(high, high));
        rows.addView(job, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        listeningRow = new LinearLayout(context);
        listeningRow.setOrientation(LinearLayout.HORIZONTAL);
        listeningRow.setGravity(Gravity.CENTER_VERTICAL);
        listeningRow.setVisibility(GONE);
        cancel = AssistantUi.iconButton(context, R.drawable.ic_assistant_close, R.string.assistant_cancel_dictation, 0, 22f);
        listeningRow.addView(cancel, new LinearLayout.LayoutParams(AssistantUi.dp(context, LOW_DP), AssistantUi.dp(context, LOW_DP)));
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
            AssistantUi.dp(context, LOW_DISC_DP));
        dp.setMarginEnd(AssistantUi.dp(context, 8));
        listeningRow.addView(done, dp);
        rows.addView(listeningRow, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        field.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) { }
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) { }
            @Override public void afterTextChanged(Editable s) {
                refreshLine();
            }
        });
        field.setOnFocusChangeListener((v, hasFocus) -> {
            if (moving || com.termux.app.window.AtOnce.on()) return;
            // They write now: what was over the line goes, and the field's own words are back while it is empty.
            if (hasFocus && work != null) writes = true;
            if (hasFocus) openPlan(false);
            if (!hasFocus) writes = false;
            refreshLine();
            if (ask.showsPictures()) requestLayout();
            if (listener != null) listener.onFieldFocused(hasFocus);
        });
        field.setOnClickListener(v -> type());
        job.setOnClickListener(v -> tapWork());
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
        applyPalette(palette, null, AssistantGlass.Body.CLEAR);
    }

    private static LinearLayout.LayoutParams wide() {
        return new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
    }

    // ------------------------------------------------------------------------------- place

    /**
     * It stands free on its page with what its Dock would have, or (null) on the Dock's plate. The next dress shows what
     * it is made of.
     */
    void setFree(@Nullable PageDock.Free free) {
        boolean other = free == null || this.free == null || free.own != this.free.own;
        this.free = free;
        if (other) fillOwn();
        dressChats();
        sizeLine();
        refreshLine();
    }

    /** On the page with nothing of the Dock round it. */
    boolean standsFree() {
        return free != null;
    }

    /** It stands in the glass of a place's Dock, under the chat that is open there: its pieces are washes of the ink. */
    private boolean inDock;

    void setInDock(boolean inDock) {
        if (this.inDock == inDock) return;
        this.inDock = inDock;
        if (first != null) first.setTitled(inDock);
        orderPills();
        sizeLine();
        refreshLine();
    }

    /** In the Dock what the question goes with stands first, and the model at the row's end. */
    private void orderPills() {
        chipRow.removeAllViews();
        for (View each : inDock ? new View[] {seen, extras, chips, pill, spring, model} : new View[] {pill, model, own, extras, chips}) chipRow.addView(each);
        chipScroll.setFillViewport(inDock);
    }

    /** The row the user types in, with the way to the chats: a card stands over it, or in its place. */
    @NonNull View foot() { return foot; }

    @NonNull View capsule() { return capsule; }

    @NonNull View folderPill() { return pill; }

    /** A card is over the page: the pills over the line are out of its way, and with {@code all} so is the line, which it stands in the place of. */
    void setUnderCard(boolean under, boolean all) {
        // In the Dock the card stands over the line, not on it.
        if (inDock) under = all = false;
        fade(foot, under && all);
        if (chipScroll.getParent() == column) fade(chipScroll, under);
    }

    private static void fade(@NonNull View view, boolean away) {
        view.animate().cancel();
        view.animate().alpha(away ? 0f : 1f).setDuration(LINE_MS).start();
    }

    /** The card with what can be added is open: the + is the × that closes it. */
    void setAttaching(boolean open) {
        share.animate().cancel();
        if (ReducedMotion.isEnabled(getContext())) share.setRotation(open ? 45f : 0f);
        else share.animate().rotation(open ? 45f : 0f).setDuration(200L).setInterpolator(AssistantThreadRide.CURVE).start();
    }

    /** Free of any plate: the pieces' glass is their own. */
    private boolean isFree() {
        return free != null || !docked;
    }

    /** The Dock holds it, on its plate or free over it. */
    private boolean docked;

    void setDocked(boolean docked) {
        if (this.docked == docked) return;
        this.docked = docked;
        sizeLine();
    }

    /** Whether the Dock has no button under it, as while typing: it then has what they would. */
    void setAlone(boolean alone) {
        if (this.alone == alone) return;
        this.alone = alone;
        boolean shared = share.getVisibility() == VISIBLE, named = model.getVisibility() == VISIBLE;
        refreshLine();
        if (!isShown() || !isLaidOut() || ReducedMotion.isEnabled(getContext())) return;
        if (share.getVisibility() == VISIBLE && !shared) comeIn(share);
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

    /** A long command gives up what does not fit: the question's buttons and the line stay in view. */
    @Override
    protected void onMeasure(int widthSpec, int heightSpec) {
        if (ask.takeAll()) relay();
        if (first != null) {
            first.setMost(Integer.MAX_VALUE);
            super.onMeasure(widthSpec, MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED));
            int over = column.getMeasuredHeight() - mostPx(heightSpec, MOST_FIRST);
            if (over <= 0) return;
            first.setMost(Math.max(0, first.getMeasuredHeight() - over));
            super.onMeasure(widthSpec, MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED));
            return;
        }
        if (ask.getVisibility() != VISIBLE) {
            super.onMeasure(widthSpec, heightSpec);
            return;
        }
        // At its full height first: in a room too low the command would take the buttons' place.
        int free = MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED);
        super.onMeasure(widthSpec, free);
        int most = mostPx(heightSpec, alone && (isTyping() || !ask.showsPictures()) ? MOST_TYPING : MOST_REST);
        // Lower pictures are narrower, and the words under them may take another line: once more, then the rest is scrolled to.
        for (int i = 0; i < ROUNDS; i++) {
            int over = column.getMeasuredHeight() - most;
            if (over <= 0 || !ask.giveUp(over)) return;
            relay();
            super.onMeasure(widthSpec, free);
        }
    }

    private static final int ROUNDS = 4;

    private void relay() {
        capsule.forceLayout();
        foot.forceLayout();
        column.forceLayout();
        forceLayout();
    }

    /** On its side the page is low and wide: what the chat has stands beside the capsule, not over it. */
    private boolean chipsInLine() {
        return getResources().getConfiguration().orientation == Configuration.ORIENTATION_LANDSCAPE;
    }

    private void placeChips() {
        boolean inLine = chipsInLine();
        ViewGroup wanted = inLine ? foot : column;
        if (chipScroll.getParent() == wanted) return;
        if (chipScroll.getParent() instanceof ViewGroup) ((ViewGroup) chipScroll.getParent()).removeView(chipScroll);
        LinearLayout.LayoutParams lp = inLine ? new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, AssistantUi.dp(this, LOW_DP)) : wide();
        if (!inLine) lp.bottomMargin = AssistantUi.dp(this, PILLS_GAP_DP);
        wanted.addView(chipScroll, inLine ? 1 : 0, lp);
        sizeLine();
    }

    private int linePx() {
        return AssistantUi.dp(this, isFree() && !inDock && !chipsInLine() ? LINE_DP : LOW_DP);
    }

    private int discPx() {
        return AssistantUi.dp(this, isFree() && !inDock && !chipsInLine() ? DISC_DP : LOW_DISC_DP);
    }

    /** The line is lower on a plate and on a phone on its side: everything in it and beside it goes with that. */
    private void sizeLine() {
        int high = linePx(), round = capsuleRadiusPx();
        if (sizedFor == high) return;
        sizedFor = high;
        line.setMinimumHeight(high);
        field.setMinHeight(high);
        for (View each : new View[] {share, button, stop}) {
            ViewGroup.LayoutParams lp = each.getLayoutParams();
            lp.height = high;
            if (each != share) lp.width = high;
            each.setLayoutParams(lp);
        }
        LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(high, high);
        cp.setMarginEnd(AssistantUi.dp(this, GAP_DP));
        chatsHold.setLayoutParams(cp);
        int in = (high - AssistantUi.dp(this, 24)) / 2;
        chats.setPadding(in, in, in, in);
        chats.setMinimumWidth(0);
        chats.setMinimumHeight(0);
        buttonDoes = 0;
        if (palette != null && round > 0) dressPieces();
        refreshLine();
    }

    private int sizedFor;

    private int mostPx(int heightSpec, float ofScreen) {
        int most = Math.round(getResources().getDisplayMetrics().heightPixels * ofScreen);
        return MeasureSpec.getMode(heightSpec) == MeasureSpec.UNSPECIFIED ? most : Math.min(most, MeasureSpec.getSize(heightSpec));
    }

    /** Its corners are its line's; with more in it than that it is a card. */
    private int capsuleRadiusPx() {
        return isCard() && isFree() ? AssistantUi.dp(this, inDock ? DOCK_CARD_RADIUS_DP : CARD_RADIUS_DP) : linePx() / 2;
    }

    /** For what the Dock's pieces are filled with: asked as each is made, the button beside the line first. */
    int pieceRadiusPx() {
        return capsuleRadiusPx();
    }

    private boolean isCard() {
        return ask.asks() || first != null || planOpen || notice.getVisibility() == VISIBLE;
    }

    @Override
    protected void onConfigurationChanged(Configuration newConfig) {
        super.onConfigurationChanged(newConfig);
        applyLineCap(newConfig);
        placeChips();
        sizeLine();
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

    /** What a new user is asked before there is anyone to type to; it stands in the field's place. Null for nothing. */
    @Nullable private AssistantFirstCard first;

    void setFirst(@Nullable AssistantFirstCard card) {
        if (first == card) return;
        if (first != null) capsule.removeView(first);
        first = card;
        if (card != null) {
            card.setTitled(inDock);
            capsule.addView(card, 0, wide());
        }
        refreshPanel();
        refreshLine();
    }

    /** It asks a new user who is to answer, and has no field. */
    boolean asksWho() {
        return first != null;
    }

    /** Whether the field asks the user about a step. */
    boolean isAsking() {
        return ask.asks();
    }

    /** What the empty field is for. */
    private void dressHint() {
        field.setHint(ask.asksToChoose() ? R.string.assistant_composer_hint_choice
            : reviewing ? R.string.assistant_composer_hint_changes : R.string.assistant_composer_hint);
    }

    /** All that an answer changed stands over the field: the button beside it goes back to the chat, and the field says what to change. */
    private boolean reviewing;

    void setReviewing(boolean reviewing) {
        if (this.reviewing == reviewing) return;
        this.reviewing = reviewing;
        dressHint();
        dressChats();
        refreshLine();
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
        notice.show(asks || planOpen || first != null ? null : says != null ? says : offers);
        AssistantUi.setVisible(rule, asks && ask.asksToChoose() || planOpen || notice.getVisibility() == VISIBLE);
        int side = AssistantUi.dp(this, asks && isFree() ? 2 : 0);
        ask.setTranslationX(0f);
        if (((LinearLayout.LayoutParams) ask.getLayoutParams()).leftMargin != side) {
            LinearLayout.LayoutParams lp = wide();
            lp.setMargins(side, 2 * side, side, side);
            ask.setLayoutParams(lp);
        }
        dressCapsule();
    }

    /** A question needs the whole foot; one the user may answer in their own words keeps the line. */
    private boolean takesFoot() {
        return ask.asks() || first != null;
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

    private boolean seesScreen;

    /** The next question is about what is on the screen: a chip says so, and its × leaves that out. */
    void setScreen(boolean sees) {
        if (seesScreen == sees) return;
        seesScreen = sees;
        fillScreen();
    }

    private void fillScreen() {
        seen.removeAllViews();
        if (!seesScreen) return;
        LinearLayout chip = chip(chipIcon(R.drawable.ic_ms_terminal), 18f, () -> {
            if (listener != null) listener.onScreenOff();
        });
        TextView words = (TextView) chip.getChildAt(1);
        words.setTextColor(palette.onSurface);
        words.setText(R.string.assistant_sees_screen);
        chip.getChildAt(2).setContentDescription(getContext().getString(R.string.assistant_sees_screen_off));
        seen.addView(chip, chipGap());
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
        pill.setBackground(pillGround(folderChanges));
        // After the background, which sets one of its own.
        pill.setPaddingRelative(AssistantUi.dp(c, 13), 0, AssistantUi.dp(c, 13), 0);
        path.setTextColor(palette.onSurface);
        path.setCompoundDrawablesRelative(small(R.drawable.ic_symbol_folder, 18, palette.onSurface), null, null, null);
        AssistantUi.setText(path, folder);
        pill.setContentDescription(c.getString(R.string.assistant_folder_pill, folder));
        pill.setClickable(folderChanges);
        pill.setFocusable(folderChanges);
        int seen = folder.isEmpty() ? INVISIBLE : VISIBLE;
        if (pill.getVisibility() != seen) pill.setVisibility(seen);
    }

    /** What a pill stands on: glass on the page, a wash of the ink on a plate. */
    @NonNull
    private android.graphics.drawable.Drawable pillGround(boolean taps) {
        float corner = CHIP_DP / 2f;
        if (inDock && taps) return new android.graphics.drawable.RippleDrawable(ColorStateList.valueOf(ColorUtils.setAlphaComponent(palette.onSurface, 41)), null,
            AssistantUi.fill(android.graphics.Color.WHITE, AssistantUi.dp(this, corner)));
        // In a case it is what the field is: a wash of the ink alone left it on the bare wallpaper.
        android.graphics.drawable.Drawable ground = isFree() && !inDock && plate != null ? plate.get()
            : isFree() && plate == null ? new AssistantGlass(palette, body, corner, getResources().getDisplayMetrics().density)
            : AssistantUi.fill(ColorUtils.setAlphaComponent(palette.onSurface, 26), AssistantUi.dp(this, corner));
        return !taps ? ground : new android.graphics.drawable.RippleDrawable(
            ColorStateList.valueOf(ColorUtils.setAlphaComponent(palette.onSurface, 51)), ground,
            AssistantUi.fill(android.graphics.Color.WHITE, AssistantUi.dp(this, corner)));
    }

    /** The user's own Dock buttons, after the model. */
    private void fillOwn() {
        own.removeAllViews();
        if (free == null) return;
        for (PageDock.Own each : free.own) own.addView(ownPill(each), chipGap());
    }

    @NonNull
    private View ownPill(@NonNull PageDock.Own each) {
        Context c = getContext();
        android.graphics.drawable.Drawable icon = each.icon();
        AssistantOwnPill v = new AssistantOwnPill(c, each);
        v.setMinHeight(AssistantUi.dp(c, CHIP_DP));
        v.setBackground(pillGround(true));
        int side = AssistantUi.dp(c, 13);
        v.setPaddingRelative(side, 0, side, 0);
        AssistantUi.type(v, 14f, 20f, false, palette.onSurface);
        if (icon == null) v.setText(each.words());
        else {
            if (each.takesInk()) icon.setTint(palette.onSurface);
            int size = AssistantUi.dp(c, each.takesInk() ? 20 : 24);
            icon.setBounds(0, 0, size, size);
            v.setCompoundDrawablesRelative(icon, null, null, null);
        }
        return v;
    }

    private static final int WAITS_DP = 20;

    private void dressChats() {
        int waiting = free == null || reviewing ? 0 : free.waiting;
        chats.setImageResource(reviewing ? R.drawable.ic_assistant_back : R.drawable.ic_assistant_chats);
        chats.setTooltipText(getContext().getString(reviewing ? R.string.assistant_back_to_chat : R.string.assistant_chats_button));
        AssistantUi.setVisible(waits, waiting > 0);
        waits.setText(waiting > 9 ? "9+" : String.format(java.util.Locale.getDefault(), "%d", waiting));
        chats.setContentDescription(waiting > 0
            ? getResources().getQuantityString(R.plurals.assistant_chats_button_asks, waiting, waiting)
            : getContext().getString(reviewing ? R.string.assistant_back_to_chat : R.string.assistant_chats_button));
    }

    /** The capsule and the round button beside it. */
    private void dressPieces() {
        dressCapsule();
        chats.setBackground(rippled(piece(linePx() / 2), linePx() / 2));
        int in = (linePx() - AssistantUi.dp(this, 24)) / 2;
        // After the background, which sets one of its own.
        chats.setPadding(in, in, in, in);
        AssistantUi.tint(chats, palette.onSurface);
        AssistantUi.type(waits, 12f, 16f, true, palette.onStepLose);
        waits.setBackground(AssistantUi.fill(palette.stepOwnInk, AssistantUi.dp(this, WAITS_DP / 2f)));
        waits.setTextColor(ColorUtils.calculateLuminance(palette.stepOwnInk) > .4 ? 0xFF2B1D02 : 0xFFFFFFFF);
        waits.setPadding(AssistantUi.dp(this, 5), 0, AssistantUi.dp(this, 5), 0);
    }

    private void dressCapsule() {
        if (palette == null) return;
        int round = capsuleRadiusPx();
        boolean card = isCard();
        // Never a plate on a plate.
        capsule.setBackground(isFree() ? card && plate == null
            ? new AssistantGlass(palette, body == AssistantGlass.Body.SOLID ? body : AssistantGlass.Body.CARD, CARD_RADIUS_DP, getResources().getDisplayMetrics().density)
            : piece(round) : null);
        capsule.setPadding(0, 0, 0, 0);
    }

    /** A piece of what the foot is made of, free on the page. */
    @NonNull
    private android.graphics.drawable.Drawable piece(int radiusPx) {
        if (!isFree()) return AssistantUi.fill(ColorUtils.setAlphaComponent(palette.onSurface, 26), radiusPx);
        if (plate != null) return plate.get();
        float density = getResources().getDisplayMetrics().density;
        return new AssistantGlass(palette, body, radiusPx / density, density);
    }

    @NonNull
    private android.graphics.drawable.Drawable rippled(@NonNull android.graphics.drawable.Drawable ground, int radiusPx) {
        return new android.graphics.drawable.RippleDrawable(ColorStateList.valueOf(ColorUtils.setAlphaComponent(palette.onSurface, 41)),
            ground, AssistantUi.fill(android.graphics.Color.WHITE, radiusPx));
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
        lp.setMarginEnd(AssistantUi.dp(this, 8));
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
        chip.setBackground(pillGround(false));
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

    // ------------------------------------------------------------------------------- what an answer is at

    /** What the answer being written is at. */
    static final class Work {
        /** Which step of its checklist, "2 of 4", or empty; what that is, or what it waits for; and the list, or null. */
        @NonNull final String count, says;
        /** The words are a command. */
        final boolean typed;
        @Nullable final String plan;
        /** When it began, 0 for a time that says nothing. */
        final long sinceMs;
        /** The last line its command printed, or empty: how long it has been at it stands there then. */
        @NonNull final String prints;

        Work(@NonNull String count, @NonNull String says, boolean typed, @Nullable String plan, long sinceMs, @NonNull String prints) {
            this.prints = prints;
            this.count = count;
            this.says = says;
            this.plan = plan;
            this.typed = typed;
            this.sinceMs = sinceMs;
        }

        boolean same(@Nullable Work o) {
            return o != null && count.equals(o.count) && says.equals(o.says) && java.util.Objects.equals(plan, o.plan)
                && typed == o.typed && sinceMs == o.sinceMs && prints.equals(o.prints);
        }
    }

    @Nullable private Work work;
    private boolean planOpen;
    /** The user is about to write into the answer: the empty field says what it is for, not what the answer is at. */
    private boolean writes;
    private final Runnable tick = this::tellTime;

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
        return work != null && !writes && !planOpen && !hasText() && !ask.asks() && !listening && !work.says.isEmpty();
    }

    /** The field takes the keys, and the keyboard comes. */
    void write() {
        type();
    }

    /** What it is at was tapped: its checklist opens over the line, and the user can write into the answer either way. */
    private void tapWork() {
        if (work != null && work.plan != null) openPlan(true);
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
        boolean says = saysWork(), came = says && job.getVisibility() != VISIBLE;
        AssistantUi.setVisible(job, says);
        // Its room is kept, and a finger there is the job's.
        if (!listening) line.setVisibility(says ? INVISIBLE : takesFoot() && !(ask.asks() && ask.asksToChoose()) ? GONE : VISIBLE);
        if (says) {
            AssistantUi.setText(at, work.says);
            at.setTypeface(work.typed ? android.graphics.Typeface.MONOSPACE : android.graphics.Typeface.create("sans-serif-medium", android.graphics.Typeface.NORMAL));
            at.setTextDirection(work.typed ? TEXT_DIRECTION_LTR : TEXT_DIRECTION_FIRST_STRONG);
            AssistantUi.setText(count, work.count);
            AssistantUi.setVisible(count, !work.count.isEmpty());
            if (came) {
                turns.show(DockAssistant.State.WORKS, palette.primary);
                if (isShown() && isLaidOut() && !ReducedMotion.isEnabled(getContext())) comeIn(job);
            }
        }
        tellTime();
    }

    /** What its command printed last; before that, how long it has been at it, told again each second. */
    private void tellTime() {
        removeCallbacks(tick);
        if (work != null && !work.prints.isEmpty() && saysWork()) {
            AssistantUi.setText(took, work.prints);
            AssistantUi.setVisible(took, true);
            return;
        }
        long ms = work == null || work.sinceMs == 0L ? 0L : System.currentTimeMillis() - work.sinceMs;
        boolean tells = ms >= 1000L && saysWork();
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

    /** Room for a name and the level after it, at the usual size of text. */
    private static final int MODEL_MOST_DP = 250;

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
        AssistantUi.type(model, 14f, 20f, false, none ? palette.onSurfaceVariant : palette.onSurface);
        model.setBackground(pillGround(true));
        model.setPaddingRelative(AssistantUi.dp(c, 14), 0, AssistantUi.dp(c, 12), 0);
        android.text.SpannableStringBuilder words = new android.text.SpannableStringBuilder(none ? c.getString(R.string.assistant_chip_no_model) : modelName);
        if (!none && !modelLevel.isEmpty()) {
            int from = words.length();
            words.append(" ").append(modelLevel);
            words.setSpan(new android.text.style.ForegroundColorSpan(palette.onSurfaceVariant), from, words.length(), android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        }
        model.setText(words);
        ModelMark mark = none ? null : new ModelMark(c);
        if (mark != null) {
            mark.set(modelState, modelPercent, palette.onSurface, palette.primary);
            mark.setBounds(0, 0, mark.getIntrinsicWidth(), mark.getIntrinsicHeight());
        }
        model.setCompoundDrawablesRelative(null, null, mark, null);
        model.setContentDescription(com.termux.app.controlbar.DockModel.spoken(c, modelName, modelLevel, modelState, modelPercent));
    }

    /** What stands in the line for what is written, and what the round button does. */
    private void refreshLine() {
        boolean text = hasText(), says = saysWork(), asks = takesFoot();
        AssistantUi.setVisible(share, alone && shares && !reviewing);
        AssistantUi.setVisible(model, alone);
        AssistantUi.setVisible(chatsHold, alone && (reviewing || isFree() && (free == null || free.chats)) && !asks);
        // Over a Dock's rows they keep their room: its edge would move with every answer.
        AssistantUi.setVisible(chipScroll, !isFree() || (inDock || !says) && !asks && !reviewing);
        dressWork();
        int over = Math.max(0, (linePx() - field.getLineHeight()) / 2);
        int in = AssistantUi.dp(this, share.getVisibility() == VISIBLE ? 4 : 18);
        if (field.getPaddingStart() != in || field.getPaddingTop() != over) field.setPaddingRelative(in, over, AssistantUi.dp(this, 4), over);
        // One button: what is typed can be sent while an answer is written, and with nothing typed it stops that.
        boolean stops = stops() && !text, sends = text || sending && !generating;
        int does = stops ? 1 : sends ? 2 : 3;
        // Asked at every letter, and it changes at the first.
        if (does == buttonDoes) return;
        buttonDoes = does;
        // Stop is quiet; what goes on from here is the accent's.
        int fill = stops ? ColorUtils.setAlphaComponent(palette.onSurface, 41) : palette.primary;
        int round = (linePx() - discPx()) / 2;
        button.setBackground(new android.graphics.drawable.InsetDrawable(new android.graphics.drawable.RippleDrawable(
            ColorStateList.valueOf(ColorUtils.setAlphaComponent(stops ? palette.onSurface : palette.onPrimary, 51)),
            discFill(fill), null), round));
        // After the background, which sets one of its own.
        int pad = (linePx() - AssistantUi.dp(this, 22)) / 2;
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
        GradientDrawable disc = AssistantUi.fill(colour, square ? AssistantUi.dp(this, RetroCaseSkin.TFT_CORNER_DP) : discPx() / 2f);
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
            ((android.graphics.drawable.RippleDrawable) pressed).setRadius(AssistantUi.dp(this, LOW_DISC_DP / 2f));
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

    /**
     * Everything on it is made of the ink and the accent, so it reads on the Dock's plate in any theme. Free on the page
     * its pieces are glass of {@code body}, or {@code plate}'s, the Dock's own, where that wears a case.
     */
    void applyPalette(@NonNull AssistantUi.Palette p, @Nullable Supplier<android.graphics.drawable.Drawable> plate, @NonNull AssistantGlass.Body body) {
        palette = p;
        this.plate = plate;
        this.body = body;
        sizeLine();
        dressPieces();
        AssistantUi.type(field, 17f, 24f, false, p.onSurface);
        field.setHintTextColor(p.onSurfaceVariant);
        AssistantUi.type(at, 16f, 20f, true, p.onSurface);
        at.setText("");
        AssistantUi.type(took, 13.5f, 18f, false, p.onSurfaceVariant);
        AssistantUi.type(count, 14.5f, 20f, false, p.onSurfaceVariant);
        AssistantUi.tint(stop, p.onSurface);
        int quiet = (linePx() - AssistantUi.dp(this, 42)) / 2, in = (linePx() - AssistantUi.dp(this, 22)) / 2;
        stop.setBackground(new android.graphics.drawable.InsetDrawable(new android.graphics.drawable.RippleDrawable(
            ColorStateList.valueOf(ColorUtils.setAlphaComponent(p.onSurface, 51)), AssistantUi.disc(ColorUtils.setAlphaComponent(p.onSurface, 38)), null), quiet));
        stop.setPadding(in, in, in, in);
        if (job.getVisibility() == VISIBLE) turns.show(DockAssistant.State.WORKS, p.primary);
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
        if (first != null) first.applyPalette(p);
        notice.setPalette(p);
        dressFolder();
        fillOwn();
        fillScreen();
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
        line.setVisibility(INVISIBLE);
        refreshLine();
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
