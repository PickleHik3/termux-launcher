package com.termux.app.assistant;

import android.content.Context;
import android.view.GestureDetector;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageButton;
import android.widget.LinearLayout;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.recyclerview.widget.RecyclerView;

import com.termux.R;
import com.termux.app.window.FramePipeline;
import com.termux.app.window.FrameStep;

import java.util.List;

/**
 * The chat half of the page: the thread with its empty state ({@link AssistantEmptyPage}) and Jump to latest, and, where
 * no Dock has room for it, the text field. What leads elsewhere (the chats, a new one, the model) stands with the field.
 * The thread takes what the field leaves and keeps its newest message at the bottom.
 */
final class AssistantChatView extends LinearLayout {

    interface Listener {
        /** Summarise, on the offer of the empty chat. */
        void onSumUp();

        /** The user reads on, down the chat, or does not any more: the Dock's rows make room meanwhile. */
        void onReads(boolean on);

        /** The questions of this chat, to go to one; asked for at {@code at}. */
        void onQuestions(@NonNull View at);

        /** What an answer changed is seen in the chat's place, or no longer. */
        void onReviews(boolean on);

        /** The chat is wanted on its page, from the Dock. */
        void onOpenPage();
    }

    /** What the chat asks of the Dock it is open in. */
    interface InDock {
        /** The tallest it may stand there now, px; {@code card}: with a card in it. */
        int mostPx(boolean card);
    }

    /** The chat's room at its sides, dp. */
    static final int SIDE_DP = 16;

    private final RecyclerView thread;
    private final AssistantThreadLayout layout;
    private final AssistantThreadAdapter adapter;
    private final FrameLayout threadFrame;
    private final AssistantEmptyPage empty;
    private final ImageButton jump;
    private final AssistantQuestionLine line;
    /** In the Dock, where the thread ends: the way to the page. */
    private final ImageButton corner;
    private final AssistantComposer composer;
    /** Where the field stands while no Dock holds it. */
    private final Foot foot;
    private AssistantThreadRide ride;
    /** Runs {@link #frame} before each frame the window draws. */
    @Nullable private FramePipeline frames;
    /** The rows were laid out since the last frame. */
    private boolean laidOut;
    /** There is something to read. */
    private boolean inChat;
    private AssistantUi.Palette palette;
    @Nullable private Listener listener;

    AssistantChatView(@NonNull Context context, @NonNull AssistantUi.Palette palette,
                      @NonNull AssistantThreadAdapter.Actions actions) {
        super(context);
        this.palette = palette;
        setOrientation(VERTICAL);
        density = context.getResources().getDisplayMetrics().density;
        empty = new AssistantEmptyPage(context, palette);
        threadFrame = new FrameLayout(context) {
            @Override protected void onLayout(boolean changed, int l, int t, int r, int b) {
                super.onLayout(changed, l, t, r, b);
                int room = b - t - (tries == null ? 0 : tries.getHeight() + 2 * AssistantUi.dp(getContext(), FOOT_DP));
                empty.offsetTopAndBottom(empty.place(room) - empty.getTop());
            }

            @Override protected void onMeasure(int widthSpec, int heightSpec) {
                super.onMeasure(widthSpec, heightSpec);
                if (tries == null || empty.getVisibility() != VISIBLE) return;
                empty.measure(MeasureSpec.makeMeasureSpec(getMeasuredWidth(), MeasureSpec.EXACTLY),
                    MeasureSpec.makeMeasureSpec(Math.max(0, getMeasuredHeight() - tries.getMeasuredHeight() - 2 * AssistantUi.dp(getContext(), FOOT_DP)), MeasureSpec.AT_MOST));
            }
        };
        adapter = new AssistantThreadAdapter(actions, palette, this::keepInPlace);
        // What scrolls out at the top or under the field fades into the page, the thread's own padding too.
        class Thread extends RecyclerView {
            Thread(@NonNull Context context) {
                super(context);
            }

            @Override protected boolean isPaddingOffsetRequired() { return true; }
            // Lifted with the foot, it fades where its room starts, not at its own top above that.
            @Override protected int getTopPaddingOffset() { return carriedPx() - getPaddingTop(); }
            @Override protected int getBottomPaddingOffset() { return getPaddingBottom() + carriedPx() - footLiftPx - overEdgePx; }
            // As strong as what is hidden there is tall: a message that is hardly cut is hardly faded.
            @Override protected float getTopFadingEdgeStrength() {
                int top = carriedPx();
                for (int i = 0; i < getChildCount(); i++) {
                    View row = getChildAt(i);
                    // Under the question's line it is cut.
                    if (row.getBottom() > top) return line.fade() * hidden(top - row.getTop());
                }
                return 0f;
            }
            @Override protected float getBottomFadingEdgeStrength() {
                View last = getChildAt(getChildCount() - 1);
                if (last == null) return 0f;
                return getChildAdapterPosition(last) < adapter.getItemCount() - 1 ? 1f : hidden(last.getBottom() - getHeight());
            }
            private float hidden(int px) {
                return Math.max(0f, Math.min(1f, px / (float) getVerticalFadingEdgeLength()));
            }
        }
        thread = new Thread(context);
        // Focused by a hardware keyboard it would be lit from edge to edge.
        thread.setDefaultFocusHighlightEnabled(false);
        thread.setVerticalFadingEdgeEnabled(true);
        thread.setFadingEdgeLength(AssistantUi.dp(context, 32));
        layout = new AssistantThreadLayout(thread, adapter) {
            @Override
            public void onLayoutCompleted(RecyclerView.State state) {
                super.onLayoutCompleted(state);
                placing = false;
                held = null;
                laidOut = true;
            }

            @Override
            protected void calculateExtraLayoutSpace(@NonNull RecyclerView.State state, @NonNull int[] extra) {
                super.calculateExtraLayoutSpace(state, extra);
                if (ride == null || !ride.reaches()) return;
                extra[0] = Math.max(extra[0], getHeight());
                extra[1] = Math.max(extra[1], getHeight());
            }
        };
        thread.setLayoutManager(layout);
        thread.setAdapter(adapter);
        thread.setItemAnimator(null);
        thread.addItemDecoration(new AssistantThreadAdapter.Gap());
        ride = new AssistantThreadRide(thread, () -> thread.getHeight() - footLiftPx - overEdgePx + carriedPx());
        thread.addItemDecoration(ride);
        thread.setClipToPadding(false);
        thread.setPadding(AssistantUi.dp(context, SIDE_DP), AssistantUi.dp(context, 8), AssistantUi.dp(context, SIDE_DP),
            AssistantUi.dp(context, 16));
        thread.setOverScrollMode(OVER_SCROLL_NEVER);
        threadFrame.addView(thread, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT));
        line = new AssistantQuestionLine(context);
        threadFrame.addView(line, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        threadFrame.addView(empty, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        empty.setVisibility(GONE);

        jump = AssistantUi.iconButton(context, R.drawable.ic_assistant_down, R.string.assistant_jump_latest, 0, 24f);
        jump.setVisibility(INVISIBLE);
        int size = AssistantUi.dp(context, JUMP_DP);
        FrameLayout.LayoutParams jp = new FrameLayout.LayoutParams(size, size, Gravity.BOTTOM | Gravity.END);
        jp.bottomMargin = AssistantUi.dp(context, 8);
        jp.setMarginEnd(AssistantUi.dp(context, 12));
        threadFrame.addView(jump, jp);
        addView(threadFrame, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        corner = AssistantUi.iconButton(context, R.drawable.ic_ms_open_in_full, R.string.assistant_open_page, 0, 21f, AssistantThreadAdapter.CORNER_DP + 4);
        corner.setTooltipText(context.getString(R.string.assistant_open_page));
        corner.setVisibility(GONE);
        corner.setOnClickListener(v -> {
            if (listener != null) listener.onOpenPage();
        });
        FrameLayout.LayoutParams op = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM | Gravity.END);
        op.setMarginEnd(AssistantUi.dp(context, SIDE_DP - 11));
        // On the line of what can be done with an answer.
        op.bottomMargin = AssistantUi.dp(context, 5);
        threadFrame.addView(corner, op);

        int inset = AssistantUi.dp(context, FOOT_DP);
        composer = new AssistantComposer(context, palette);
        foot = new Foot(context);
        foot.setPadding(inset, 0, inset, inset);
        addView(foot, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        takeField();

        jump.setOnClickListener(v -> {
            int last = adapter.getItemCount() - 1;
            if (last >= 0) thread.smoothScrollToPosition(last);
            showJump(false);
        });
        androidx.core.view.ViewCompat.replaceAccessibilityAction(jump,
            androidx.core.view.accessibility.AccessibilityNodeInfoCompat.AccessibilityActionCompat.ACTION_LONG_CLICK,
            context.getString(R.string.assistant_questions), null);
        jump.setOnLongClickListener(v -> {
            if (listener != null) listener.onQuestions(v);
            return listener != null;
        });
        line.setOnClickListener(v -> {
            if (lineAt >= 0 && lineAt < adapter.getItemCount()) goTo(lineAt);
        });
        // A tap anywhere else ends the selecting in an answer; a scroll does not, it may be for more of the words.
        GestureDetector beside = new GestureDetector(context, new GestureDetector.SimpleOnGestureListener() {
            @Override public boolean onSingleTapUp(@NonNull MotionEvent e) {
                AssistantThreadAdapter.stopSelecting(thread, e.getX(), e.getY());
                return false;
            }
        });
        thread.addOnItemTouchListener(new RecyclerView.SimpleOnItemTouchListener() {
            @Override public boolean onInterceptTouchEvent(@NonNull RecyclerView rv, @NonNull MotionEvent e) {
                beside.onTouchEvent(e);
                return false;
            }
        });
        thread.addOnScrollListener(new RecyclerView.OnScrollListener() {
            @Override public void onScrolled(@NonNull RecyclerView rv, int dx, int dy) {
                if (dy < 0 || atBottom()) headsForEnd = false;
                updateJump();
                placeLine();
                reads(dy);
            }

            @Override public void onScrollStateChanged(@NonNull RecyclerView rv, int state) {
                if (state == RecyclerView.SCROLL_STATE_DRAGGING) headsForEnd = false;
                if (state != RecyclerView.SCROLL_STATE_SETTLING) byHand = state == RecyclerView.SCROLL_STATE_DRAGGING;
            }
        });
        applyPalette(palette);
    }

    void setListener(@Nullable Listener listener) {
        this.listener = listener;
    }

    /** From the field at the page's own foot to the page's edges, dp. */
    private static final int FOOT_DP = 12;

    /** Holds the field no taller than the page has room for. */
    private static final class Foot extends FrameLayout {
        int most = Integer.MAX_VALUE;

        Foot(@NonNull Context context) {
            super(context);
        }

        @Override
        protected void onMeasure(int widthSpec, int heightSpec) {
            int room = MeasureSpec.getMode(heightSpec) == MeasureSpec.UNSPECIFIED ? most : Math.min(most, MeasureSpec.getSize(heightSpec));
            super.onMeasure(widthSpec, MeasureSpec.makeMeasureSpec(Math.min(room, (1 << 30) - 1), MeasureSpec.AT_MOST));
        }
    }

    /** Stands the field at the page's foot: no Dock takes it. */
    void takeField() {
        if (composer.getParent() == foot) return;
        foot.addView(composer, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        AssistantUi.setVisible(foot, true);
    }

    /** The Dock takes it. */
    void giveUpField() {
        foot.removeView(composer);
        AssistantUi.setVisible(foot, false);
    }

    /** Further than any thread is long: the list stops at its end, whose place it only guesses while it is not laid out. */
    private static final int PAST_THE_END_PX = 1 << 24;
    /** Whether the thread was read to its end when this pass began. */
    private boolean stoodAtEnd;
    /** The chat's room at the last measure, px. */
    private int roomPx;

    /**
     * The field keeps its full height in any room (landscape with the keyboard up, emulator
     * 12-03: squeezed to 10 px): the thread takes only what is left.
     */
    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        // Asked before the list has its new height; a second measure in the same pass is too late.
        if (layout.getHeight() == thread.getHeight()) stoodAtEnd = atBottom();
        if (inDock != null) {
            measureInDock(widthMeasureSpec);
            return;
        }
        if (MeasureSpec.getMode(heightMeasureSpec) != MeasureSpec.UNSPECIFIED) {
            roomPx = MeasureSpec.getSize(heightMeasureSpec);
            foot.most = Math.max(0, roomPx - getPaddingTop() - getPaddingBottom());
        }
        super.onMeasure(widthMeasureSpec, heightMeasureSpec);
    }

    // ------------------------------------------------------------------------------ in the Dock

    /** The Dock it is open in; null on its page. */
    @Nullable private InDock inDock;
    private final AssistantDockFit fit = new AssistantDockFit();
    /** A card of the chat's, in the thread's place; null for none. And how tall that may be, px. */
    @Nullable private View card;
    private int cardMost;
    /** So much more at once while an answer is written: about three lines. */
    private static final int GROWS_DP = 72;
    /** Less room than this for the thread, and it has none: a question of the agent's may take the most of it. */
    private static final int LEAST_DP = 56;

    /** It is open in the Dock, as a text on that one's glass and as tall as what there is to read, or (null) on its page again. */
    void setInDock(@Nullable InDock dock) {
        if (inDock == dock) return;
        if ((inDock == null) == (dock == null)) {
            inDock = dock;
            return;
        }
        inDock = dock;
        composer.setInDock(dock != null);
        fit.startOver();
        setOverEdgePx(0);
        setFootLiftPx(0);
        int side = AssistantUi.dp(this, dock != null ? DOCK_SIDE_DP : SIDE_DP), inset = AssistantUi.dp(this, dock != null ? 2 : FOOT_DP);
        thread.setPadding(side, AssistantUi.dp(this, dock != null ? 14 : 8), side, AssistantUi.dp(this, dock != null ? 6 : 16));
        foot.setPadding(inset, 0, inset, inset);
        AssistantUi.setVisible(corner, dock != null);
        // On the page a chat stands at its end, or at the last question where what came after it fills the page.
        opens = true;
        followEnd(false);
        requestLayout();
    }

    private static final int DOCK_SIDE_DP = 14;

    /** {@code view} stands where the thread does, {@code covers}: in the field's place too; null: the thread again. */
    void setCard(@Nullable View view, boolean covers, int mostPx) {
        if (card == view) return;
        if (card != null) {
            card.setTranslationY(0f);
            card.setClipBounds(null);
            removeView(card);
        }
        card = view;
        cardMost = mostPx;
        if (view != null) addView(view, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        AssistantUi.setVisible(foot, view == null || !covers);
        threadFrame.setVisibility(view == null ? VISIBLE : INVISIBLE);
        requestLayout();
    }

    /** What there is to read, px: the thread less the room that is empty over and under it. */
    private int readPx() {
        if (!inChat || adapter.getItemCount() == 0) return 0;
        if (changes != null) return changes.wholePx();
        View first = thread.getChildCount() == 0 ? null : thread.getChildAt(0);
        if (first == null || thread.getHeight() == 0) return fit.stands();
        int over = thread.getChildLayoutPosition(first) == 0 ? Math.max(0, layout.getDecoratedTop(first) - thread.getPaddingTop()) : 0;
        return thread.getHeight() - layout.roomPx() - over;
    }

    private void measureInDock(int widthSpec) {
        int wide = MeasureSpec.getSize(widthSpec), most = Math.max(1, inDock.mostPx(card != null || composer.asksWho()));
        int exact = MeasureSpec.makeMeasureSpec(wide, MeasureSpec.EXACTLY);
        foot.most = most;
        if (foot.getVisibility() != GONE) foot.measure(exact, MeasureSpec.makeMeasureSpec(most, MeasureSpec.AT_MOST));
        int under = foot.getVisibility() == GONE ? 0 : foot.getMeasuredHeight(), room = Math.max(0, most - under);
        // The thread is laid out for all the room there is; how much of that shows is no layout of its own.
        threadFrame.measure(exact, MeasureSpec.makeMeasureSpec(room, MeasureSpec.EXACTLY));
        int shown;
        if (card != null) {
            card.measure(exact, MeasureSpec.makeMeasureSpec(Math.min(room, cardMost), MeasureSpec.AT_MOST));
            shown = card.getMeasuredHeight();
        } else {
            shown = room < LEAST_DP * density ? 0 : fit.next(readPx(), room, Math.round(GROWS_DP * density), writes);
        }
        setMeasuredDimension(wide, shown + under);
    }

    private void layOutInDock(int wide, int tall) {
        int under = foot.getVisibility() == GONE ? 0 : foot.getMeasuredHeight(), shown = tall - under, room = threadFrame.getMeasuredHeight();
        threadFrame.layout(0, 0, wide, room);
        foot.layout(0, room, wide, room + under);
        if (card != null) card.layout(0, 0, wide, shown);
        cutCard();
        // It ends where the foot is lifted to.
        footLiftPx = -1;
        setFootLiftPx(room - shown);
    }

    /** After a layout of the thread: what there is to read may be taller now, or lower. */
    private void fitDock() {
        if (inDock == null || card != null || thread.hasPendingAdapterUpdates()) return;
        int stood = fit.stands(), room = threadFrame.getHeight();
        if (room < LEAST_DP * density) return;
        if (fit.next(readPx(), room, Math.round(GROWS_DP * density), writes) != stood) requestLayout();
    }

    private final float density;
    /** Sent to its end and not laid out there yet: a row that grows meanwhile must not leave it behind. */
    private boolean headsForEnd;
    /** What the terminal's row shows. */
    void setTerminal(@NonNull AssistantTerminalWindow terminal) {
        adapter.setTerminal(terminal);
    }

    private void frame() {
        long time = ride.clock(android.view.animation.AnimationUtils.currentAnimationTimeMillis());
        ride.frame(time);
        eachFrame.run();
        if (!laidOut) return;
        laidOut = false;
        fitDock();
        updateJump();
        placeLine();
    }

    private Runnable eachFrame = () -> { };

    /** {@code follow} runs with each frame of the page, for what stands over the field. */
    void setEachFrame(@NonNull Runnable follow) { eachFrame = follow; }

    /** The window's frames, which what moves here goes with. */
    void setFrames(@NonNull FramePipeline pipeline) {
        frames = pipeline;
        pipeline.bind(FrameStep.ASSISTANT_THREAD, this::frame);
        pipeline.arm(FrameStep.ASSISTANT_THREAD, isAttachedToWindow());
    }

    @androidx.annotation.VisibleForTesting
    @Nullable
    FramePipeline framesForTest() { return frames; }

    /** What is shown next is another chat. */
    void startOver() {
        ride.startOver();
        fit.startOver();
        layout.letGo();
        opens = true;
        setReading(false);
    }

    /** The field asks about a step of the answer {@code messageId}, which leaves that for the thread. */
    void setAsked(long messageId) {
        ride.setAsked(AssistantThreadAdapter.workOf(messageId));
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        if (frames != null) frames.arm(FrameStep.ASSISTANT_THREAD, true);
    }

    @Override
    protected void onDetachedFromWindow() {
        super.onDetachedFromWindow();
        if (frames != null) frames.arm(FrameStep.ASSISTANT_THREAD, false);
    }

    /** How far the foot (the field) is lifted over the thread, px. */
    private int footLiftPx;
    private final android.graphics.Rect threadShown = new android.graphics.Rect();

    /**
     * Lifts the foot {@code px} above where it is laid out, over the thread's bottom, so it stays
     * on the pane's drawn bottom while the keyboard and the bar ride under it
     * ({@code PageKeyboardRide}); 0 puts it back. The thread ends where the foot starts, so none of
     * it shows under that. A translation and a cut: nothing is laid out.
     */
    void setFootLiftPx(int px) {
        int lift = Math.max(0, px);
        if (lift == footLiftPx) return;
        footLiftPx = lift;
        if (!slackKnown) slackPx = atBottom() && !waitsAtQuestion() ? layout.roomPx() : Integer.MAX_VALUE;
        jump.setTranslationY(-lift);
        corner.setTranslationY(-lift);
        // Where the page it lands on has it.
        empty.setTranslationY(-lift * AssistantEmptyPage.OVER);
        foot.setTranslationY(-lift);
        cutThread();
    }

    /**
     * How much of the foot's lift leaves the thread where it is: the room under its end, or all of it for a chat that is
     * read further up, which keeps its place in the layout the ride lands on too.
     */
    private int slackPx;
    /** The page was laid out taller, for a foot that comes down on it: that says how much. */
    private boolean slackKnown;

    private int carriedPx() {
        // In the Dock as much shows as there is to read: nothing of it is under the foot.
        return inDock != null ? 0 : Math.max(0, footLiftPx - slackPx);
    }

    private int overEdgePx;

    /** So much of the Dock's card is not there yet: what is read stands at its edge and comes up with that, from under the foot. */
    void setOverEdgePx(int px) {
        int over = inDock == null ? 0 : px;
        if (over == overEdgePx) return;
        overEdgePx = over;
        threadFrame.setTranslationY(over);
        cutCard();
        cutThread();
    }

    private void cutCard() {
        if (card == null) return;
        card.setTranslationY(overEdgePx);
        card.setClipBounds(overEdgePx == 0 ? null : new android.graphics.Rect(0, 0, card.getWidth(), Math.max(0, card.getHeight() - overEdgePx)));
    }

    /** The thread as far as the lifted foot; a layout under the lift moves its bottom. */
    private void cutThread() {
        if (footLiftPx == 0) slackKnown = false;
        thread.setTranslationY(-carriedPx());
        placeLine();
        if (footLiftPx + overEdgePx == 0) {
            threadFrame.setClipBounds(null);
        } else {
            threadShown.set(0, 0, threadFrame.getWidth(), Math.max(0, threadFrame.getHeight() - footLiftPx - overEdgePx));
            threadFrame.setClipBounds(threadShown);
        }
        // The thread fades at the edges it is cut at.
        thread.invalidate();
    }

    @Override
    protected void onLayout(boolean changed, int l, int t, int r, int b) {
        // The list keeps its place by a message that starts in the room it has left: with a short answer
        // that is the question, and the answer read to its end would go out of sight.
        int before = thread.getHeight();
        View mark = thread.getChildCount() == 0 ? null : thread.getChildAt(thread.getChildCount() - 1);
        int position = mark == null ? -1 : thread.getChildLayoutPosition(mark), top = mark == null ? 0 : mark.getTop();
        if (inDock != null) layOutInDock(r - l, b - t);
        else super.onLayout(changed, l, t, r, b);
        if (stoodAtEnd && thread.getHeight() < before && !atBottom() && !waitsAtQuestion()) thread.scrollBy(0, PAST_THE_END_PX);
        View now = thread.getHeight() <= before || position < 0 ? null : layout.findViewByPosition(position);
        if (now != null) {
            slackKnown = true;
            slackPx = Math.max(0, thread.getHeight() - before - now.getTop() + top);
        }
        cutThread();
    }

    @androidx.annotation.VisibleForTesting
    @NonNull AssistantThreadAdapter adapter() { return adapter; }

    @androidx.annotation.VisibleForTesting
    @NonNull RecyclerView thread() { return thread; }

    @NonNull AssistantComposer composer() { return composer; }

    void applyPalette(@NonNull AssistantUi.Palette p) {
        palette = p;
        empty.applyPalette(p);
        line.applyPalette(p);
        AssistantUi.tint(jump, p.onSurface);
        AssistantUi.tint(corner, p.onSurface);
        // It stands over words.
        jump.setBackground(new AssistantGlass(p, AssistantGlass.Body.CARD, JUMP_DP / 2f, density));
        adapter.setPalette(p);
        refreshChanges();
    }

    void showEmpty(boolean show) {
        if (inChat == show) {
            inChat = !show;
            placeLine();
            requestLayout();
        }
        // In the Dock there is the field alone, for a question about the place over it.
        AssistantUi.setVisible(empty, show && inDock == null);
    }

    // ------------------------------------------------------------------------------ what was changed

    private static final long TURN_MS = 180L;
    /** All an answer changed; null while the chat is seen. */
    @Nullable private AssistantChangesView changes;

    boolean isReviewing() { return changes != null; }

    /** All that the answer {@code messageId} changed, in the chat's place, from the file at {@code path} on. */
    void showChanges(long messageId, @NonNull String path, @NonNull AssistantChangesView.Listener does) {
        List<AssistantJob.Change> all = adapter.changesOf(messageId);
        if (all.isEmpty() || changes != null) return;
        changes = new AssistantChangesView(getContext(), does);
        changes.setPadding(thread.getPaddingLeft(), thread.getPaddingTop(), thread.getPaddingRight(), thread.getPaddingBottom());
        threadFrame.addView(changes, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        changes.show(messageId, all, path, palette);
        turn(changes, 0f, 1f, null);
        turn(thread, 1f, 0f, () -> thread.setVisibility(INVISIBLE));
        placeLine();
        updateJump();
        if (listener != null) listener.onReviews(true);
    }

    /** The chat again, where it was read. */
    void closeChanges() {
        AssistantChangesView gone = changes;
        if (gone == null) return;
        changes = null;
        thread.setVisibility(VISIBLE);
        turn(thread, 0f, 1f, null);
        turn(gone, 1f, 0f, () -> threadFrame.removeView(gone));
        if (inDock != null) requestLayout();
        placeLine();
        updateJump();
        if (listener != null) listener.onReviews(false);
    }

    private static void turn(@NonNull View view, float from, float to, @Nullable Runnable then) {
        view.animate().cancel();
        view.setAlpha(from);
        view.animate().alpha(to).setDuration(TURN_MS).withEndAction(then).start();
    }

    /** The rows are new: an answer that is there no more has no changes to see. */
    private void refreshChanges() {
        if (changes == null) return;
        List<AssistantJob.Change> all = adapter.changesOf(changes.messageId());
        if (all.isEmpty()) closeChanges();
        else changes.show(changes.messageId(), all, null, palette);
    }

    /** The empty chat asks who is to answer. */
    void setAsksWho(boolean asks) {
        empty.setAsksWho(asks, tries != null);
    }

    /** What a new user may try, over the field of the empty chat; null for nothing. */
    @Nullable private View tries;

    void setTries(@Nullable View view) {
        if (tries == view) return;
        if (tries != null) threadFrame.removeView(tries);
        tries = view;
        if (view == null) return;
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM);
        int side = AssistantUi.dp(getContext(), FOOT_DP);
        lp.setMargins(side, 0, side, side);
        threadFrame.addView(view, lp);
    }

    /** Whether the chosen model runs on the phone: the empty chat says so. */
    void setOnDevice(boolean onDevice) {
        empty.setOnDevice(onDevice);
    }

    /** There is nothing to read, on the page or in the Dock. */
    boolean isEmpty() { return !inChat; }

    boolean isEmptyShown() { return empty.getVisibility() == VISIBLE; }

    @androidx.annotation.VisibleForTesting
    boolean isSublineShown() { return isEmptyShown() && empty.saysOnDevice(); }

    /** The offer to sum up the new notifications: how many and since when, both empty for none. */
    void setMissed(@NonNull String title, @NonNull String since) {
        empty.setOffer(title, since, () -> {
            if (listener != null) listener.onSumUp();
        });
    }

    // ------------------------------------------------------------------------------ scroll

    /** Whether the thread is showing its newest message (or has nothing to scroll). */
    boolean atBottom() {
        return !thread.canScrollVertically(1);
    }

    /** Whether new rows are followed: the thread is at its end, or stands at the top of what is read there. */
    boolean followsEnd() {
        return !placing && (headsForEnd || atBottom());
    }

    /** What a tapped line opened has no place yet: until it has, that the thread is at its end says nothing. */
    private boolean placing;

    /** How many questions the chat had at the last {@link #submit}; and whether that had a new one, or was the first of a chat. */
    private int said;
    private boolean asks, opens = true;
    /** An answer is being written. */
    private boolean writes;

    /** It stands at a question whose answer still comes in: at the end of that it would run out at the top with every word. */
    private boolean waitsAtQuestion() {
        return writes && layout.stands();
    }

    /**
     * After new rows: a new question stands at the top, with the page for its answer, and so does the last one of a chat
     * that was opened, if what came after it fills the page. Else the end is followed, by a thread that stands at no
     * question; {@code goes}: by any, what the user did is seen there.
     */
    void followEnd(boolean goes) {
        if (!opens && !asks) {
            if (goes || !layout.stands()) scrollToEnd();
            return;
        }
        headsForEnd = false;
        // In the Dock what was asked last and its answer are all there is to see, until the user scrolls up.
        layout.stand(asks || inDock != null);
        opens = asks = false;
        setReading(false);
        showJump(false);
    }

    /** The last question is answered again: from its top, as the first time. */
    void readAgain() {
        ride.before(true);
        headsForEnd = false;
        layout.stand(true);
        setReading(false);
    }

    /** What was asked in this chat, by the keys {@link #goTo} takes, the newest first. */
    @NonNull
    java.util.Map<String, String> questions() {
        return adapter.questions(getContext());
    }

    /** Goes to the question with {@code key}. */
    void goTo(@NonNull String key) {
        int at = adapter.positionOf(key);
        if (at >= 0) goTo(at);
    }

    private void goTo(int position) {
        setReading(false);
        layout.glideTo(position);
    }

    // ---- reading on

    /** What is dragged this far one way is read that way; and the least of the chat that is still below, dp. */
    private static final int READS_DP = 24, READS_LEAST_DP = 160;
    /** A finger moved the thread last. */
    private boolean byHand;
    /** How far the thread was moved in one direction, px; below 0 for up. */
    private int way;
    private boolean reading;

    private void reads(int dy) {
        if (atBottom()) setReading(false);
        if (!byHand || dy == 0) return;
        way = dy > 0 == way > 0 ? way + dy : dy;
        if (way < -READS_DP * density) setReading(false);
        else if (way > READS_DP * density && belowPx() > READS_LEAST_DP * density) setReading(true);
    }

    /** The Dock's rows are needed, or the thread stands somewhere else. */
    void setReading(boolean on) {
        if (!on) way = 0;
        if (reading == on) return;
        reading = on;
        if (listener != null) listener.onReads(on);
    }

    /** The question whose line stands at the top, or -1. */
    private int lineAt = -1;

    /** The line of the question what is read there answers: in place of the question as that goes out of sight. */
    private void placeLine() {
        if (thread.hasPendingAdapterUpdates()) return;
        int high = line.getHeight(), at = -1, shown = 0;
        View first = inChat && changes == null && high > 0 ? thread.getChildAt(0) : null;
        int from = first == null ? -1 : thread.getChildLayoutPosition(first);
        if (from >= 0) {
            at = adapter.questionBefore(from);
            shown = high;
            for (int i = 0; i < thread.getChildCount() && from + i < adapter.getItemCount(); i++) {
                int position = from + i;
                if (!adapter.isQuestion(position) && !adapter.leadsIn(position)) continue;
                View row = thread.getChildAt(i);
                int bottom = row.getBottom() - carriedPx();
                // One that stands where a thread begins is read there, however low it is.
                if (bottom >= high || row.getTop() - carriedPx() >= thread.getPaddingTop()) {
                    shown = Math.min(shown, Math.max(0, row.getTop() - carriedPx()
                        - Math.max(thread.getPaddingTop(), AssistantUi.dp(this, AssistantThreadAdapter.ASKED_GAP_DP))));
                    break;
                }
                if (!adapter.isQuestion(position)) continue;
                at = position;
                shown = high - Math.max(0, bottom);
            }
        }
        at = adapter.askedBy(at);
        if (at < 0) shown = 0;
        lineAt = at;
        line.show(at < 0 ? "" : adapter.questionAt(getContext(), at), shown);
        if (shown == 0) {
            if (thread.getClipBounds() != null) thread.setClipBounds(null);
            return;
        }
        threadUnder.set(0, shown + carriedPx(), thread.getWidth(), thread.getHeight());
        if (!threadUnder.equals(thread.getClipBounds())) thread.setClipBounds(threadUnder);
    }

    private final android.graphics.Rect threadUnder = new android.graphics.Rect();

    /**
     * Runs {@code change}, which gives or takes what is under a line of the row with {@code key}: that one stays where it
     * is, or goes up by the empty room a short chat has over its first message.
     */
    void keepInPlace(@NonNull String key, @NonNull Runnable change) {
        keepInPlace(key, false, change);
    }

    /** {@code comes}: the upper end of the row is what they want to see, so it comes into view where it is not. */
    private void keepInPlace(@NonNull String key, boolean comes, @NonNull Runnable change) {
        View row = layout.findViewByPosition(adapter.positionOf(key));
        int top = row == null ? 0 : layout.getDecoratedTop(row) - thread.getPaddingTop();
        // Clear of the question's line.
        if (comes) top = Math.max(top, line.getHeight() - thread.getPaddingTop());
        ride.before(true);
        headsForEnd = false;
        layout.letGo();
        placing = true;
        held = row == null && !comes ? null : key;
        heldTop = top;
        change.run();
        placeHeld();
    }

    /** The answers whose thinking is seen. */
    @NonNull java.util.Set<Long> openThoughts() {
        return adapter.openThoughts();
    }

    /**
     * Shows what the answer {@code messageId} thought, or no more; {@code render} draws the rows then. {@code opened}: the
     * cards the user opened, among which the one that has them comes.
     */
    void toggleThoughts(long messageId, @NonNull java.util.Map<String, Boolean> opened, @NonNull Runnable render) {
        AssistantRows.Row row = adapter.toggleThoughts(messageId);
        if (row != null && row.foldsThoughts()) opened.put(row.key, true);
        boolean open = openThoughts().contains(messageId);
        if (row != null) {
            keepInPlace(row.key, open, render);
            return;
        }
        render.run();
        if (open && !(layout.stands() && atBottom())) scrollToEnd();
    }

    /** The row that keeps its place until that is laid out, and the place. */
    @Nullable private String held;
    private int heldTop;

    private void placeHeld() {
        int at = held == null ? -1 : adapter.positionOf(held);
        if (at >= 0) layout.scrollToPositionWithOffset(at, heldTop);
    }

    /**
     * Shows {@code rows}. Unless the end is followed, what is first in view keeps its place: by itself the list would hold
     * the lower end of an answer that grows.
     */
    void submit(@NonNull List<AssistantRows.Row> rows) {
        if (adapter.getItemCount() == 0 && !rows.isEmpty()) {
            // A question that is on its way out has this key until it is kept.
            if (rows.get(0).key.equals("s0")) {
                ride.begin();
                opens = false;
            } else {
                startOver();
            }
        }
        int questions = 0;
        writes = !rows.isEmpty() && rows.get(rows.size() - 1).type == AssistantRows.Type.USER;
        for (AssistantRows.Row row : rows) {
            if (row.type == AssistantRows.Type.USER) questions++;
            writes |= row.streaming || row.jobLive;
        }
        asks = !opens && questions > said;
        said = questions;
        // Another question is not to pull away who still reads the answer before it.
        if (asks && !followsEnd()) layout.letGo();
        ride.before(adapter.loses(rows));
        // Until the rows before these are laid out, what is on screen is not where the adapter has it.
        if (held == null && !layout.stands() && !followsEnd() && !thread.hasPendingAdapterUpdates()) {
            int first = firstRead();
            if (first >= 0) {
                held = adapter.keyAt(first);
                heldTop = layout.getDecoratedTop(layout.findViewByPosition(first)) - thread.getPaddingTop();
            }
        }
        adapter.submit(rows);
        // The last row has room under it there, and is another one now.
        if (inDock != null) thread.invalidateItemDecorations();
        // Nothing is laid out again for this.
        if (!thread.hasPendingAdapterUpdates()) held = null;
        placeHeld();
        refreshChanges();
    }

    /** The first row that shows clear of the thread's fade, or -1. */
    private int firstRead() {
        for (int i = Math.max(0, layout.findFirstVisibleItemPosition()); i < adapter.getItemCount(); i++) {
            View row = layout.findViewByPosition(i);
            if (row == null) return -1;
            if (row.getBottom() > thread.getPaddingTop()) return i;
        }
        return -1;
    }

    void scrollToEnd() {
        int last = adapter.getItemCount() - 1;
        layout.letGo();
        headsForEnd = last >= 0;
        if (last >= 0) thread.scrollToPosition(last);
        showJump(false);
    }

    /** The way back to the newest, dp. */
    private static final int JUMP_DP = 44;
    /** It shows once this much of the thread is below, dp. */
    private static final int JUMP_FROM_DP = 96;

    void updateJump() {
        showJump(belowPx() > JUMP_FROM_DP * density);
    }

    /** It has its place all the time: come into sight in the middle of a layout it would not get one. */
    private void showJump(boolean shown) {
        jump.setVisibility(shown && changes == null ? VISIBLE : INVISIBLE);
        if (inDock != null) corner.setVisibility(jump.getVisibility() == VISIBLE || changes != null ? INVISIBLE : VISIBLE);
    }

    /** About how much of the chat is below what is seen. */
    private int belowPx() {
        int range = thread.computeVerticalScrollRange();
        // A chat shorter than its room stands at the lower end of it: that is less than nothing scrolled.
        int offset = Math.max(0, thread.computeVerticalScrollOffset());
        int extent = thread.computeVerticalScrollExtent();
        // What stands in the room under the last answer is seen.
        return extent > 0 ? range - offset - extent - layout.roomPx() : 0;
    }
}
