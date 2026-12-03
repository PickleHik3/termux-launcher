package com.termux.app.assistant;

import android.content.Context;
import android.graphics.drawable.GradientDrawable;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ScrollView;
import android.widget.ImageButton;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.termux.R;
import com.termux.app.assistant.face.FaceDirector;
import com.termux.app.assistant.face.FaceParams;
import com.termux.app.assistant.face.FaceView;

import java.util.List;

/**
 * The chat half of the page (sheet 01.0): the top bar, the thread with its empty state and Jump to
 * latest, the notice and the composer, top to bottom. The composer is pinned to the bottom; the
 * thread takes what is left and keeps its newest message at the bottom.
 */
final class AssistantChatView extends LinearLayout {

    interface Listener {
        void onChats();

        void onNewChat();

        void onChip();

        void onOpenRecent(long chatId);
    }

    /** The most Recent chats rows the empty state shows. */
    static final int MAX_RECENT = 3;

    /** A row of the empty state's Recent chats. */
    static final class Recent {
        final long id;
        @NonNull final String title;
        @NonNull final String when;

        Recent(long id, @NonNull String title, @NonNull String when) {
            this.id = id;
            this.title = title;
            this.when = when;
        }
    }

    private final ImageButton chatsButton;
    private final TextView title;
    private final TextView chip;
    private final ImageButton newChat;
    private final RecyclerView thread;
    private final LinearLayoutManager layout;
    private final AssistantThreadAdapter adapter;
    private final FrameLayout threadFrame;
    private final LinearLayout empty;
    private final TextView heading;
    private final TextView subline;
    private final TextView railLabel;
    private final LinearLayout recentRows;
    private final ScrollView emptyScroll;
    private final FaceView hero;
    private final FaceView headerMini;
    private boolean emptyWanted;
    private boolean headerMark;
    private boolean onDevice;
    private final ImageButton jump;
    private final AssistantOffersView offers;
    private final AssistantNoticeView notice;
    private final AssistantComposer composer;
    private final LinearLayout answerStatus;
    private final ProgressBar answerSpinner;
    private final TextView answerStatusText;
    private AssistantModelPresenter.Stage answerStage = AssistantModelPresenter.Stage.NONE;
    private String answerModelName = "";
    private AssistantUi.Palette palette;
    @Nullable private Listener listener;
    private AssistantModelPresenter.Chip chipState = AssistantModelPresenter.Chip.NO_MODEL;
    private String chipName = "";
    private List<Recent> recent = java.util.Collections.emptyList();

    AssistantChatView(@NonNull Context context, @NonNull AssistantUi.Palette palette,
                      @NonNull AssistantThreadAdapter.Actions actions) {
        super(context);
        this.palette = palette;
        setOrientation(VERTICAL);
        int size = AssistantUi.dp(context, 44);

        LinearLayout bar = new LinearLayout(context);
        bar.setOrientation(HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        int barPad = AssistantUi.dp(context, 6);
        bar.setPadding(barPad, 0, barPad, 0);
        int gap8 = AssistantUi.dp(context, 8);
        chatsButton = AssistantUi.iconButton(context, R.drawable.ic_assistant_chats, R.string.assistant_chats_button, 0, 22f, 44f);
        bar.addView(chatsButton, new LayoutParams(size, size));
        headerMini = new FaceView(context, FaceParams.MINI, 2f, 1f);
        headerMini.setVisibility(GONE);
        headerMini.setContentDescription(context.getString(R.string.assistant_face_ready));
        LayoutParams mp = new LayoutParams(AssistantUi.dp(context, 26), AssistantUi.dp(context, 20));
        mp.setMarginStart(gap8);
        bar.addView(headerMini, mp);
        title = AssistantUi.text(context);
        title.setSingleLine(true);
        title.setEllipsize(TextUtils.TruncateAt.END);
        LayoutParams tp = new LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        tp.setMargins(gap8, 0, gap8, 0);
        bar.addView(title, tp);
        FrameLayout chipTouch = new FrameLayout(context);
        chip = AssistantUi.text(context);
        chip.setGravity(Gravity.CENTER_VERTICAL);
        chip.setSingleLine(true);
        chip.setCompoundDrawablePadding(gap8);
        chip.setPaddingRelative(AssistantUi.dp(context, 12), 0, AssistantUi.dp(context, 12), 0);
        chip.setMinHeight(AssistantUi.dp(context, 36));
        chipTouch.addView(chip, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
            AssistantUi.dp(context, 36), Gravity.CENTER));
        chipTouch.setMinimumHeight(size);
        chipTouch.setClickable(true);
        bar.addView(chipTouch, new LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, size));
        newChat = AssistantUi.iconButton(context, R.drawable.ic_assistant_add, R.string.assistant_new_chat, 0, 22f, 44f);
        LayoutParams np = new LayoutParams(size, size);
        np.setMarginStart(gap8);
        bar.addView(newChat, np);
        addView(bar, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, AssistantUi.dp(context, 56)));

        threadFrame = new FrameLayout(context);
        adapter = new AssistantThreadAdapter(actions, palette);
        thread = new RecyclerView(context);
        layout = new LinearLayoutManager(context);
        layout.setStackFromEnd(true);
        thread.setLayoutManager(layout);
        thread.setAdapter(adapter);
        thread.setItemAnimator(null);
        thread.addItemDecoration(new AssistantThreadAdapter.Gap(AssistantUi.dp(context, 24)));
        thread.setClipToPadding(false);
        thread.setPadding(AssistantUi.dp(context, 16), AssistantUi.dp(context, 8), AssistantUi.dp(context, 16),
            AssistantUi.dp(context, 16));
        thread.setOverScrollMode(OVER_SCROLL_NEVER);
        threadFrame.addView(thread, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT));

        empty = new LinearLayout(context);
        empty.setOrientation(VERTICAL);
        empty.setGravity(Gravity.CENTER_HORIZONTAL);
        hero = new FaceView(context, FaceParams.HERO, 5f, 1.5f);
        hero.setContentDescription(context.getString(R.string.assistant_face_ready));
        LayoutParams fp = new LayoutParams(AssistantUi.dp(context, 109), AssistantUi.dp(context, 83));
        fp.topMargin = AssistantUi.dp(context, 22);
        fp.bottomMargin = AssistantUi.dp(context, 16);
        empty.addView(hero, fp);
        heading = AssistantUi.text(context);
        heading.setText(R.string.assistant_empty_heading);
        heading.setGravity(Gravity.CENTER_HORIZONTAL);
        int m16 = AssistantUi.dp(context, 16);
        LayoutParams hp = new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        hp.setMargins(m16, 0, m16, 0);
        empty.addView(heading, hp);
        subline = AssistantUi.text(context);
        subline.setText(R.string.assistant_idle_subline);
        subline.setGravity(Gravity.CENTER_HORIZONTAL);
        subline.setVisibility(GONE);
        LayoutParams sp0 = new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        sp0.setMargins(m16, AssistantUi.dp(context, 10), m16, 0);
        empty.addView(subline, sp0);
        railLabel = AssistantUi.text(context);
        railLabel.setText(R.string.assistant_recent_chats);
        railLabel.setSingleLine(true);
        railLabel.setEllipsize(TextUtils.TruncateAt.END);
        LayoutParams lp = new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMargins(m16 + AssistantUi.dp(context, 4), AssistantUi.dp(context, 20), m16 + AssistantUi.dp(context, 4),
            AssistantUi.dp(context, 8));
        empty.addView(railLabel, lp);
        recentRows = new LinearLayout(context);
        recentRows.setOrientation(VERTICAL);
        LayoutParams rp = new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        rp.setMargins(m16, 0, m16, 0);
        empty.addView(recentRows, rp);
        // The block scrolls when it does not fit (large font, a short room); it stays at the bottom otherwise.
        emptyScroll = new ScrollView(context);
        emptyScroll.setOverScrollMode(OVER_SCROLL_NEVER);
        emptyScroll.setVerticalScrollBarEnabled(false);
        emptyScroll.addView(empty, new ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT));
        FrameLayout.LayoutParams ep = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM);
        ep.bottomMargin = AssistantUi.dp(context, 16);
        threadFrame.addView(emptyScroll, ep);
        emptyScroll.setVisibility(GONE);

        jump = AssistantUi.iconButton(context, R.drawable.ic_assistant_down, R.string.assistant_jump_latest, 0, 24f);
        jump.setVisibility(GONE);
        FrameLayout.LayoutParams jp = new FrameLayout.LayoutParams(size, size, Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
        jp.bottomMargin = AssistantUi.dp(context, 8);
        threadFrame.addView(jump, jp);
        addView(threadFrame, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        int inset = AssistantUi.dp(context, 8);
        offers = new AssistantOffersView(context, palette);
        addView(offers, stripParams(inset));
        notice = new AssistantNoticeView(context, palette);
        addView(notice, stripParams(inset));
        answerStatus = new LinearLayout(context);
        answerStatus.setOrientation(LinearLayout.HORIZONTAL);
        answerStatus.setGravity(Gravity.CENTER_VERTICAL);
        answerSpinner = new ProgressBar(context);
        answerSpinner.setIndeterminate(true);
        int spin = AssistantUi.dp(context, 14);
        LinearLayout.LayoutParams sp = new LinearLayout.LayoutParams(spin, spin);
        sp.setMarginEnd(AssistantUi.dp(context, 8));
        answerStatus.addView(answerSpinner, sp);
        answerStatusText = AssistantUi.text(context);
        answerStatusText.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        answerStatus.addView(answerStatusText, new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        answerStatus.setVisibility(GONE);
        LayoutParams ap = new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        ap.setMargins(inset * 2, 0, inset * 2, AssistantUi.dp(context, 6));
        addView(answerStatus, ap);
        composer = new AssistantComposer(context, palette);
        LayoutParams cp = new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        cp.setMargins(inset, 0, inset, inset);
        addView(composer, cp);

        chatsButton.setOnClickListener(v -> {
            if (listener != null) listener.onChats();
        });
        newChat.setOnClickListener(v -> {
            if (listener != null) listener.onNewChat();
        });
        chipTouch.setOnClickListener(v -> {
            if (listener != null) listener.onChip();
        });
        jump.setOnClickListener(v -> {
            int last = adapter.getItemCount() - 1;
            if (last >= 0) thread.smoothScrollToPosition(last);
            AssistantUi.setVisible(jump, false);
        });
        thread.addOnScrollListener(new RecyclerView.OnScrollListener() {
            @Override public void onScrolled(@NonNull RecyclerView rv, int dx, int dy) {
                updateJump();
            }
        });
        applyPalette(palette);
    }

    void setListener(@Nullable Listener listener) {
        this.listener = listener;
    }

    /** The strips over the composer in the order they give way when the room is short. */
    @Nullable private View[] strips;
    private final int[] stripBottomMarginsPx = new int[3];
    private final int[] stripPx = new int[3];
    private final boolean[] stripShown = new boolean[3];

    /**
     * The composer keeps its full height in any room (landscape with the keyboard up, emulator
     * 12-03: squeezed to 10 px): the thread takes only what is left, and the strips that do not
     * fit stand at no height this measure ({@link AssistantFootFit}). Their params are written in
     * place, inside the measure that reads them, so no layout is asked for.
     */
    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        if (strips == null) {
            strips = new View[] {offers, notice, answerStatus};
            for (int i = 0; i < strips.length; i++)
                stripBottomMarginsPx[i] = ((LayoutParams) strips[i].getLayoutParams()).bottomMargin;
        }
        if (MeasureSpec.getMode(heightMeasureSpec) != MeasureSpec.UNSPECIFIED) {
            int width = MeasureSpec.getSize(widthMeasureSpec) - getPaddingLeft() - getPaddingRight();
            int fixed = getPaddingTop() + getPaddingBottom() + desiredPx(getChildAt(0), width, -1)
                + desiredPx(composer, width, -1);
            for (int i = 0; i < strips.length; i++)
                stripPx[i] = desiredPx(strips[i], width, stripBottomMarginsPx[i]);
            AssistantFootFit.fit(MeasureSpec.getSize(heightMeasureSpec), fixed, stripPx, stripShown);
        } else {
            java.util.Arrays.fill(stripShown, true);
        }
        for (int i = 0; i < strips.length; i++) {
            LayoutParams lp = (LayoutParams) strips[i].getLayoutParams();
            lp.height = stripShown[i] ? ViewGroup.LayoutParams.WRAP_CONTENT : 0;
            lp.bottomMargin = stripShown[i] ? stripBottomMarginsPx[i] : 0;
        }
        super.onMeasure(widthMeasureSpec, heightMeasureSpec);
    }

    /**
     * {@code child}'s height with its margins at {@code width}, as it asks for it: a strip
     * ({@code stripBottomPx} at least 0, its own bottom margin) at its content's height whatever
     * the last measure gave it, anything else at its own params; 0 when it is gone.
     */
    private static int desiredPx(@NonNull View child, int width, int stripBottomPx) {
        if (child.getVisibility() == GONE) return 0;
        LayoutParams lp = (LayoutParams) child.getLayoutParams();
        boolean strip = stripBottomPx >= 0;
        int heightSpec = !strip && lp.height > 0
            ? MeasureSpec.makeMeasureSpec(lp.height, MeasureSpec.EXACTLY)
            : MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED);
        child.measure(MeasureSpec.makeMeasureSpec(Math.max(0, width - lp.leftMargin - lp.rightMargin),
            MeasureSpec.EXACTLY), heightSpec);
        return child.getMeasuredHeight() + lp.topMargin + (strip ? stripBottomPx : lp.bottomMargin);
    }

    /** How far the foot (offers, notice, answer line, composer) is lifted over the thread, px. */
    private int footLiftPx;

    /**
     * Lifts the foot {@code px} above where it is laid out, over the thread's bottom, so it stays
     * on the pane's drawn bottom while the keyboard and the bar ride under it
     * ({@code PageKeyboardRide}); 0 puts it back. A translation only: nothing is laid out.
     */
    void setFootLiftPx(int px) {
        int lift = Math.max(0, px);
        if (lift == footLiftPx) return;
        footLiftPx = lift;
        // The top bar and the thread stay; every strip below the thread moves together.
        for (int i = indexOfChild(threadFrame) + 1; i < getChildCount(); i++) {
            getChildAt(i).setTranslationY(-lift);
        }
    }

    @NonNull AssistantThreadAdapter adapter() { return adapter; }

    @NonNull RecyclerView thread() { return thread; }

    @NonNull AssistantComposer composer() { return composer; }

    /** The place of a strip above the composer (the offers, the notice): full width, an inset each side and below. */
    @NonNull
    private static LayoutParams stripParams(int inset) {
        LayoutParams lp = new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMargins(inset, 0, inset, inset);
        return lp;
    }

    @NonNull AssistantNoticeView notice() { return notice; }

    /** The app's own offers, between the thread and the notice. */
    @NonNull AssistantOffersView offers() { return offers; }

    /** The one line above the composer naming the stage of an answer in progress; gone when there is none. */
    void setAnswerStatus(@NonNull AssistantModelPresenter.Stage stage, @NonNull String modelName) {
        boolean sameName = stage != AssistantModelPresenter.Stage.LOADING_MODEL || answerModelName.equals(modelName);
        if (stage == answerStage && sameName) return;
        answerStage = stage;
        answerModelName = modelName;
        if (stage == AssistantModelPresenter.Stage.NONE) {
            AssistantUi.setVisible(answerStatus, false);
            return;
        }
        Context c = getContext();
        String line;
        switch (stage) {
            case LOADING_MODEL: line = c.getString(R.string.assistant_status_loading, modelName); break;
            case WAITING: line = c.getString(R.string.assistant_status_waiting); break;
            case THINKING: line = c.getString(R.string.assistant_status_thinking); break;
            default: line = c.getString(R.string.assistant_status_responding); break;
        }
        AssistantUi.setText(answerStatusText, line);
        AssistantUi.setVisible(answerStatus, true);
    }

    void applyPalette(@NonNull AssistantUi.Palette p) {
        palette = p;
        AssistantUi.tint(chatsButton, p.onSurface);
        AssistantUi.tint(newChat, newChat.isEnabled() ? p.onSurface : AssistantUi.disabledInk(p));
        AssistantUi.typeWeight(title, 17f, 24f, 600, p.onSurface);
        AssistantUi.typeWeight(heading, 26f, 32f, 600, p.onSurface);
        heading.setLetterSpacing(-0.01f);
        AssistantUi.bodySmall(subline, p.onSurfaceVariant);
        AssistantUi.typeWeight(railLabel, 13f, 18f, 600, p.onSurfaceVariant);
        railLabel.setLetterSpacing(0.04f);
        AssistantUi.dressFace(hero, p);
        AssistantUi.dressFace(headerMini, p);
        GradientDrawable ring = new GradientDrawable();
        ring.setShape(GradientDrawable.OVAL);
        ring.setColor(p.surfaceHighest);
        AssistantUi.tint(jump, p.onSecondaryContainer);
        GradientDrawable disc = AssistantUi.disc(p.secondaryContainer);
        disc.setStroke(AssistantUi.dp(this, 1), p.outlineVariant);
        disc.setSize(AssistantUi.dp(this, 40), AssistantUi.dp(this, 40));
        jump.setBackground(new android.graphics.drawable.InsetDrawable(disc, AssistantUi.dp(this, 4)));
        adapter.setPalette(p);
        composer.applyPalette(p);
        notice.setPalette(p);
        offers.setPalette(p);
        AssistantUi.bodySmall(answerStatusText, p.onSurfaceVariant);
        answerSpinner.setIndeterminateTintList(android.content.res.ColorStateList.valueOf(p.primary));
        applyChip();
        setRecent(recent);
    }

    void setTitle(@NonNull String text) {
        AssistantUi.setText(title, text);
    }

    void setNewChatEnabled(boolean enabled) {
        newChat.setEnabled(enabled);
        AssistantUi.tint(newChat, enabled ? palette.onSurface : AssistantUi.disabledInk(palette));
    }

    void showEmpty(boolean show) {
        emptyWanted = show;
        applyEmptyState();
    }

    /** Binds the hero and the header mini (and the status row's mini) to the page's director. */
    void bindFace(@NonNull FaceDirector director) {
        hero.bind(director);
        headerMini.bind(director);
        adapter.bindFace(director);
    }

    /**
     * True while the keyboard is up (Composing): the header mini shows and the empty block
     * (hero included) steps aside; false (Idle): the hero shows when the thread is empty.
     */
    void showHeaderMark(boolean shown) {
        headerMark = shown;
        applyEmptyState();
    }

    /** Whether the chosen model runs on the phone: shows the Idle subline and the chip's suffix. */
    void setOnDevice(boolean onDevice) {
        this.onDevice = onDevice;
        applyEmptyState();
    }

    private boolean idle() {
        return emptyWanted && !headerMark;
    }

    private void applyEmptyState() {
        AssistantUi.setVisible(emptyScroll, idle());
        AssistantUi.setVisible(subline, onDevice);
        // Composing is the empty thread with the keyboard up; a conversation has no face in the header.
        AssistantUi.setVisible(headerMini, emptyWanted && headerMark);
        AssistantUi.setVisible(newChat, !(emptyWanted && headerMark));
        applyChip();
    }

    boolean isHeroShown() { return emptyScroll.getVisibility() == VISIBLE && hero.getVisibility() == VISIBLE; }

    boolean isHeaderMarkShown() { return headerMini.getVisibility() == VISIBLE; }

    boolean isSublineShown() { return emptyScroll.getVisibility() == VISIBLE && subline.getVisibility() == VISIBLE; }

    int recentRowCount() { return recentRows.getChildCount(); }

    @NonNull CharSequence chipText() { return chip.getText(); }

    // ------------------------------------------------------------------------------- chip

    void setChip(@NonNull AssistantModelPresenter.Chip state, @NonNull String name) {
        if (chipState == state && chipName.equals(name)) return;
        chipState = state;
        chipName = name;
        applyChip();
    }

    private void applyChip() {
        Context context = getContext();
        AssistantUi.type(chip, 14f, 20f, true, palette.onSurface);
        boolean none = chipState == AssistantModelPresenter.Chip.NO_MODEL;
        GradientDrawable bg = AssistantUi.fill(none ? 0 : palette.surfaceHighest, AssistantUi.dp(this, 18));
        if (none) bg.setStroke(AssistantUi.dp(this, 1), palette.outline);
        chip.setBackground(bg);
        CharSequence label = none ? context.getString(R.string.assistant_chip_no_model) : chipName;
        if (!none && idle() && onDevice) {
            android.text.SpannableStringBuilder sb = new android.text.SpannableStringBuilder(chipName);
            sb.append(' ');
            int from = sb.length();
            sb.append("\u00B7 ").append(context.getString(R.string.assistant_chip_on_phone));
            sb.setSpan(new android.text.style.TypefaceSpan("sans-serif"), from, sb.length(),
                android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            sb.setSpan(new android.text.style.ForegroundColorSpan(palette.onSurfaceVariant), from, sb.length(),
                android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            label = sb;
        }
        if (!chip.getText().toString().contentEquals(label) || label instanceof android.text.Spanned) chip.setText(label);
        chip.setTextColor(none ? palette.onSurfaceVariant : palette.onSurface);
        android.graphics.drawable.Drawable start = null;
        int d8 = AssistantUi.dp(this, 8);
        switch (chipState) {
            case READY: {
                GradientDrawable dot = AssistantUi.disc(palette.success);
                dot.setSize(d8, d8);
                start = dot;
                break;
            }
            case LOADING: {
                GradientDrawable r = new GradientDrawable();
                r.setShape(GradientDrawable.OVAL);
                r.setStroke(AssistantUi.dp(this, 2), palette.primary);
                r.setSize(AssistantUi.dp(this, 14), AssistantUi.dp(this, 14));
                start = r;
                break;
            }
            case NOT_LOADED: {
                GradientDrawable r = new GradientDrawable();
                r.setShape(GradientDrawable.OVAL);
                r.setStroke(Math.max(1, AssistantUi.dp(this, 1)), palette.onSurfaceVariant);
                r.setSize(d8, d8);
                start = r;
                break;
            }
            default:
                break;
        }
        android.graphics.drawable.Drawable chevron = none ? null
            : androidx.core.content.ContextCompat.getDrawable(context, R.drawable.ic_assistant_chevron);
        if (chevron != null) {
            chevron = chevron.mutate();
            androidx.core.graphics.drawable.DrawableCompat.setTint(chevron, palette.onSurfaceVariant);
            chevron.setBounds(0, 0, AssistantUi.dp(this, 14), AssistantUi.dp(this, 14));
        }
        chip.setCompoundDrawablesRelativeWithIntrinsicBounds(start, null, chevron, null);
        chip.setPaddingRelative(AssistantUi.dp(this, 12), 0, AssistantUi.dp(this, 12), 0);
        int descRes;
        switch (chipState) {
            case READY: descRes = R.string.assistant_chip_ready; break;
            case LOADING: descRes = R.string.assistant_chip_loading; break;
            case NOT_LOADED: descRes = R.string.assistant_chip_not_loaded; break;
            default: descRes = 0; break;
        }
        chip.setContentDescription(descRes == 0 ? context.getString(R.string.assistant_chip_none)
            : context.getString(descRes, chipName));
    }

    // ------------------------------------------------------------------------------ recent

    void setRecent(@NonNull List<Recent> cards) {
        recent = cards;
        Context context = getContext();
        recentRows.removeAllViews();
        int shown = Math.min(MAX_RECENT, cards.size());
        AssistantUi.setVisible(railLabel, shown > 0);
        AssistantUi.setVisible(recentRows, shown > 0);
        for (int i = 0; i < shown; i++) {
            Recent card = cards.get(i);
            LinearLayout row = new LinearLayout(context);
            row.setOrientation(HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            int pad = AssistantUi.dp(context, 14);
            row.setPadding(pad, AssistantUi.dp(context, 6), pad, AssistantUi.dp(context, 6));
            row.setMinimumHeight(AssistantUi.dp(context, 56));
            GradientDrawable bg = AssistantUi.fill(palette.surfaceHigh, AssistantUi.dp(context, 20));
            bg.setStroke(1, palette.outlineVariant);
            row.setBackground(bg);
            LinearLayout col = new LinearLayout(context);
            col.setOrientation(VERTICAL);
            TextView t = AssistantUi.text(context);
            AssistantUi.typeWeight(t, 15f, 20f, 500, palette.onSurface);
            t.setSingleLine(true);
            t.setEllipsize(TextUtils.TruncateAt.END);
            t.setText(card.title);
            TextView w = AssistantUi.text(context);
            AssistantUi.meta(w, palette.onSurfaceVariant);
            w.setSingleLine(true);
            w.setEllipsize(TextUtils.TruncateAt.END);
            w.setText(card.when);
            col.addView(t);
            LayoutParams wp = new LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            wp.topMargin = AssistantUi.dp(context, 2);
            col.addView(w, wp);
            row.addView(col, new LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            android.widget.ImageView chevron = new android.widget.ImageView(context);
            chevron.setImageResource(R.drawable.ic_assistant_chevron_end);
            androidx.core.widget.ImageViewCompat.setImageTintList(chevron,
                android.content.res.ColorStateList.valueOf(palette.onSurfaceVariant));
            chevron.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
            LayoutParams cp = new LayoutParams(AssistantUi.dp(context, 18), AssistantUi.dp(context, 18));
            cp.setMarginStart(AssistantUi.dp(context, 12));
            row.addView(chevron, cp);
            row.setContentDescription(card.title + ", " + card.when);
            row.setClickable(true);
            row.setOnClickListener(v -> {
                if (listener != null) listener.onOpenRecent(card.id);
            });
            LayoutParams bp = new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            if (i > 0) bp.topMargin = AssistantUi.dp(context, 8);
            recentRows.addView(row, bp);
        }
    }

    // ------------------------------------------------------------------------------ scroll

    /** Whether the thread is showing its newest message (or has nothing to scroll). */
    boolean atBottom() {
        return !thread.canScrollVertically(1);
    }

    void scrollToEnd() {
        int last = adapter.getItemCount() - 1;
        if (last >= 0) thread.scrollToPosition(last);
        AssistantUi.setVisible(jump, false);
    }

    /** Jump to latest shows once the newest message is more than a screen of thread below. */
    void updateJump() {
        int range = thread.computeVerticalScrollRange();
        int offset = thread.computeVerticalScrollOffset();
        int extent = thread.computeVerticalScrollExtent();
        AssistantUi.setVisible(jump, extent > 0 && range - offset - extent > extent);
    }
}
