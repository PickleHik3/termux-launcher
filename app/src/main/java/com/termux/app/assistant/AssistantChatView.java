package com.termux.app.assistant;

import android.content.Context;
import android.graphics.drawable.GradientDrawable;
import android.text.TextUtils;
import android.view.GestureDetector;
import android.view.Gravity;
import android.view.MotionEvent;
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
import androidx.recyclerview.widget.RecyclerView;

import com.termux.R;
import com.termux.app.window.FramePipeline;
import com.termux.app.window.FrameStep;
import com.termux.app.assistant.face.BotBand;
import com.termux.app.assistant.face.BotDirector;
import com.termux.app.assistant.face.DotSheetView;

import java.util.List;

/**
 * The chat half of the page: the bot's band, the thread with its empty state and Jump to latest, a quiet line
 * for an answer that has no word yet, and, where no Dock has room for it, the text field, top to bottom. What
 * leads elsewhere (the chats, a new one, the model) is in the page's Dock. The thread takes what the rest
 * leaves and keeps its newest message at the bottom. The band
 * never scrolls and only keeps the face's room: the face itself is part of the sheet of dots behind
 * the whole page ({@link #sheet}). The band's height and the face's pitch are {@link BotBand}'s
 * answer, written in this view's measure when it changes.
 */
final class AssistantChatView extends LinearLayout {

    interface Listener {
        void onOpenRecent(long chatId);

        /** Summarise, on the offer over the recent chats. */
        void onSumUp();

        /** The user reads on, down the chat, or does not any more: the Dock's rows make room meanwhile. */
        void onReads(boolean on);

        /** The questions of this chat, to go to one; asked for at {@code at}. */
        void onQuestions(@NonNull View at);
    }

    /** The most Recent chats rows the empty state shows. */
    static final int MAX_RECENT = 3;

    /** The chat's room at its sides, dp. */
    static final int SIDE_DP = 16;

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

    private final RecyclerView thread;
    private final AssistantThreadLayout layout;
    private final AssistantThreadAdapter adapter;
    private final FrameLayout threadFrame;
    private final LinearLayout empty;
    private final TextView heading;
    private final TextView subline;
    private final TextView railLabel;
    private final AssistantRail recentRows;
    private final FrameLayout missedOffer;
    private String missedTitle = "", missedSince = "";
    private final ScrollView emptyScroll;
    private final FrameLayout band;
    private final DotSheetView sheet;
    private boolean emptyWanted;
    private boolean composing;
    private boolean onDevice;
    private final ImageButton jump;
    private final AssistantQuestionLine line;
    private final AssistantComposer composer;
    /** Where the field stands while no Dock holds it. */
    private final Foot foot;
    private final AssistantChatFace face;
    private AssistantThreadRide ride;
    /** Runs {@link #frame} before each frame the window draws. */
    @Nullable private FramePipeline frames;
    /** The rows were laid out since the last frame. */
    private boolean laidOut;
    /** There is something to read: the thread has the whole page, and the face goes to the field. */
    private boolean inChat;
    private AssistantUi.Palette palette;
    @Nullable private Listener listener;
    private List<Recent> recent = java.util.Collections.emptyList();

    AssistantChatView(@NonNull Context context, @NonNull AssistantUi.Palette palette,
                      @NonNull AssistantThreadAdapter.Actions actions) {
        super(context);
        this.palette = palette;
        setOrientation(VERTICAL);
        density = context.getResources().getDisplayMetrics().density;
        // The band is 0 high until the first measure. The face it keeps room for is drawn by the sheet.
        band = new FrameLayout(context);
        band.setContentDescription(context.getString(R.string.assistant_face_ready));
        sheet = new DotSheetView(context);
        addView(band, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0));

        threadFrame = new FrameLayout(context);
        adapter = new AssistantThreadAdapter(actions, palette, this::keepInPlace);
        // What scrolls out under the face or the composer fades into the sheet, the thread's own padding too.
        class Thread extends RecyclerView {
            Thread(@NonNull Context context) {
                super(context);
            }

            @Override protected boolean isPaddingOffsetRequired() { return true; }
            // Lifted with the foot, it fades where its room starts, not at its own top above that.
            @Override protected int getTopPaddingOffset() { return carriedPx() - getPaddingTop(); }
            @Override protected int getBottomPaddingOffset() { return getPaddingBottom() + carriedPx() - footLiftPx; }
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
        ride = new AssistantThreadRide(thread, () -> thread.getHeight() - footLiftPx + carriedPx());
        thread.addItemDecoration(ride);
        thread.setClipToPadding(false);
        thread.setPadding(AssistantUi.dp(context, SIDE_DP), AssistantUi.dp(context, 8), AssistantUi.dp(context, SIDE_DP),
            AssistantUi.dp(context, 16));
        thread.setOverScrollMode(OVER_SCROLL_NEVER);
        threadFrame.addView(thread, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT));
        line = new AssistantQuestionLine(context);
        threadFrame.addView(line, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        empty = new LinearLayout(context);
        empty.setOrientation(VERTICAL);
        empty.setGravity(Gravity.CENTER_HORIZONTAL);
        heading = AssistantUi.text(context);
        heading.setText(R.string.assistant_empty_heading);
        heading.setGravity(Gravity.CENTER_HORIZONTAL);
        int m16 = AssistantUi.dp(context, 16);
        LayoutParams hp = new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        hp.setMargins(m16, AssistantUi.dp(context, 14), m16, 0);
        empty.addView(heading, hp);
        subline = AssistantUi.text(context);
        subline.setText(R.string.assistant_idle_subline);
        subline.setGravity(Gravity.CENTER_HORIZONTAL);
        subline.setVisibility(GONE);
        LayoutParams sp0 = new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        sp0.setMargins(m16, AssistantUi.dp(context, 10), m16, 0);
        empty.addView(subline, sp0);
        missedOffer = new FrameLayout(context);
        missedOffer.setVisibility(GONE);
        LayoutParams op = new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        op.setMargins(m16, AssistantUi.dp(context, 20), m16, 0);
        empty.addView(missedOffer, op);
        railLabel = AssistantUi.text(context);
        railLabel.setText(R.string.assistant_recent_chats);
        railLabel.setSingleLine(true);
        railLabel.setEllipsize(TextUtils.TruncateAt.END);
        LayoutParams lp = new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        // Over the words of the lines under it, as "7 steps" stands over an answer's steps.
        lp.setMarginStart(m16 + AssistantUi.dp(context, AssistantRail.WORDS_DP));
        lp.setMarginEnd(m16);
        // The block centres what it holds, which moves a child whose two margins differ.
        lp.gravity = Gravity.START;
        lp.topMargin = AssistantUi.dp(context, 16);
        lp.bottomMargin = AssistantUi.dp(context, 8);
        empty.addView(railLabel, lp);
        recentRows = new AssistantRail(context);
        LayoutParams rp = new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        rp.setMargins(m16, 0, m16, 0);
        empty.addView(recentRows, rp);
        // The block scrolls when it does not fit (large font, a short room); it stays at the bottom otherwise.
        emptyScroll = new ScrollView(context) {
            @Override protected void dispatchDraw(@NonNull android.graphics.Canvas canvas) {
                // On its side over the keyboard not even the heading fits: nothing then, rather than half of it.
                if (getHeight() >= heading.getBottom()) super.dispatchDraw(canvas);
            }
        };
        emptyScroll.setOverScrollMode(OVER_SCROLL_NEVER);
        emptyScroll.setVerticalScrollBarEnabled(false);
        // Cut off, it fades there as the thread does.
        emptyScroll.setVerticalFadingEdgeEnabled(true);
        emptyScroll.setFadingEdgeLength(AssistantUi.dp(context, 32));
        emptyScroll.addView(empty, new ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT));
        FrameLayout.LayoutParams ep = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM);
        ep.bottomMargin = AssistantUi.dp(context, 16);
        threadFrame.addView(emptyScroll, ep);
        emptyScroll.setVisibility(GONE);

        jump = AssistantUi.iconButton(context, R.drawable.ic_assistant_down, R.string.assistant_jump_latest, 0, 24f);
        jump.setVisibility(INVISIBLE);
        int size = AssistantUi.dp(context, JUMP_DP);
        FrameLayout.LayoutParams jp = new FrameLayout.LayoutParams(size, size, Gravity.BOTTOM | Gravity.END);
        jp.bottomMargin = AssistantUi.dp(context, 8);
        jp.setMarginEnd(AssistantUi.dp(context, 12));
        threadFrame.addView(jump, jp);
        addView(threadFrame, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        int inset = AssistantUi.dp(context, 8);
        composer = new AssistantComposer(context, palette);
        foot = new Foot(context);
        foot.setPadding(inset, 0, inset, inset);
        addView(foot, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        takeField();
        composer.setOnSized(this::fieldSized);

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
        face = new AssistantChatFace(this, composer, sheet);
        applyPalette(palette);
    }

    void setListener(@Nullable Listener listener) {
        this.listener = listener;
    }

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
     * 12-03: squeezed to 10 px): the thread takes only what is left. The band's params are written in
     * place, inside the measure that reads them, so no layout is asked for.
     */
    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        // Asked before the list has its new height; a second measure in the same pass is too late.
        if (layout.getHeight() == thread.getHeight()) stoodAtEnd = atBottom();
        if (MeasureSpec.getMode(heightMeasureSpec) != MeasureSpec.UNSPECIFIED) {
            roomPx = MeasureSpec.getSize(heightMeasureSpec);
            applyBand(MeasureSpec.getSize(widthMeasureSpec) - getPaddingLeft() - getPaddingRight(), roomPx);
        }
        super.onMeasure(widthMeasureSpec, heightMeasureSpec);
    }

    private final float density;
    /** The face's band with the keyboard down and up. */
    private final BotBand.Result bandDown = new BotBand.Result();
    private final BotBand.Result bandUp = new BotBand.Result();
    private boolean keyboardUp;
    /** The field took so much of the page that the face stands in its smaller place, as over a keyboard. */
    private boolean drawnIn;
    /** The least the face leaves of the page between itself and the field, dp. */
    private static final int LEAST_THREAD_DP = 72;
    /** The foot's height at this measure, with its margins, px. */
    private int footPx;
    /** The chat's height at rest with the keyboard down, as last measured, and its width then, px (0 unknown). */
    private int downHeightPx;
    private int downWidthPx;
    /** The height the face's two places are worked out for, px. */
    private int facePx;
    /** Where the face stands between its two places: 0 the keyboard-down one, 1 the keyboard-up one. */
    private float faceUp;
    private boolean facePlaced;
    /** Whether the keyboard carries the page's foot now, and the page's height at rest over it, px (0 unknown). */
    private boolean riding;
    private int upHeightPx;
    /** The share of the page's height a keyboard is taken to cover before one was seen. */
    private static final float FIRST_RIDE_FRACTION = 0.42f;
    private final Runnable settleFace = () -> {
        stopSettling();
        standFace(small() ? 1f : 0f);
    };
    /** Sent to its end and not laid out there yet: a row that grows meanwhile must not leave it behind. */
    private boolean headsForEnd;
    /** Whether {@link #settleFace} waits: an answer that keeps growing measures often, and must not put it off. */
    private boolean settling;

    /** How long the face waits for the keyboard's ride, or the news that it is gone, before it goes by itself. */
    private static final long FACE_SETTLE_MS = 900L;
    private static final long FACE_EASE_MS = 220L;
    @Nullable private android.animation.ValueAnimator ease;

    /**
     * Whether the keyboard is up, as the page's host says; read by the next measure, which is the
     * caller's to make (the page's own, just after this): nothing is laid out here.
     */
    void setKeyboardUp(boolean up) {
        keyboardUp = up;
    }

    /** Whether the face's smaller place is its rest. */
    private boolean small() {
        return keyboardUp || drawnIn;
    }

    /**
     * Writes the band's height and the bot's pitch when {@link BotBand}'s answer for this room
     * differs from the last one written; params in place and the pitch before the children
     * measure, so no second pass is asked for. The keyboard-down height is the one last measured at
     * rest: a ride may lay the page out taller (a Dock row that is hidden while typing), which must
     * not move the face, and a field that grew in the Dock takes its height from the page for a while. Before
     * there is one it is this room's.
     */
    private void applyBand(int widthPx, int heightPx) {
        if (downWidthPx != widthPx) {
            downHeightPx = 0;
            upHeightPx = 0;
            downWidthPx = widthPx;
        }
        if (!keyboardUp && !riding && (heightPx >= downHeightPx || !composer.grew())) downHeightPx = heightPx;
        facePx = downHeightPx > 0 ? downHeightPx : heightPx;
        int downPx = facePx;
        BotBand.compute(widthPx / density, downPx / density, false, bandDown);
        BotBand.compute(widthPx / density, downPx / density, true, bandUp);
        int room = heightPx - getPaddingTop() - getPaddingBottom();
        foot.most = Math.max(0, room - Math.round(bandUp.bandDp * density));
        footPx = desiredPx(foot, widthPx);
        boolean was = drawnIn;
        // On the Dock's way back the thread keeps the room it has, which the face takes once it is there.
        drawnIn = !inChat && (needsDrawIn(room) || riding && drawnIn);
        ((LayoutParams) band.getLayoutParams()).height = inChat ? 0 : Math.round((small() ? bandUp : bandDown).bandDp * density);
        // In the Dock the field takes the page's room with the Dock's edge, which carries the face.
        if (was != drawnIn && facePlaced && !riding && isShown() && !composer.isDocked()) {
            float from = faceUp;
            stopSettling();
            standFace(small() ? 1f : 0f);
            if (from != faceUp) easeFace(from);
        } else if (riding || (ease != null && ease.isRunning())) standFace(faceUp);
        else settleFace(heightPx);
    }

    /** Whether a page of {@code room} px has too little left for the thread, now or once the Dock is as tall as its field. */
    private boolean needsDrawIn(int room) {
        int left = composer.isDocked() && !keyboardUp ? Math.min(room, facePx - composer.grownPx()) : room;
        return left - footPx - bandDown.bandDp * density < LEAST_THREAD_DP * density;
    }

    /** The field in the Dock is as tall as it asks now; the page follows with the Dock's edge. */
    private void fieldSized() {
        if (facePx > 0 && !inChat && !keyboardUp && needsDrawIn(roomPx) && !drawnIn) post(this::requestLayout);
    }

    /**
     * Tells the sheet its page and the face's places in it. When laid out, not when measured: one
     * pass may measure the page at two heights, and each new page makes the sheet's dots anew.
     */
    private void placeSheet() {
        if (facePx == 0) return;
        BotBand.Result down = bandDown, up = bandUp;
        sheet.setPage(getWidth(), facePx, faceYPx(down), down.cellDp * density, faceYPx(up), up.cellDp * density);
        sheet.standAt(faceUp);
    }

    private float faceYPx(@NonNull BotBand.Result r) {
        return r.bandDp / 2f * density;
    }

    /**
     * At rest the face stands at the keyboard's place. While the two disagree the keyboard is about
     * to ride, or has landed and the page has yet to hear that it is gone: the face waits for that.
     */
    private void settleFace(int heightPx) {
        float rest = small() ? 1f : 0f;
        if (!facePlaced || Math.abs(faceUp - rest) < 0.5f || !android.animation.ValueAnimator.areAnimatorsEnabled()) {
            facePlaced = true;
            stopSettling();
            if (keyboardUp && heightPx < 0.9f * facePx) upHeightPx = heightPx;
            standFace(rest);
            return;
        }
        standFace(faceUp);
        if (settling) return;
        settling = true;
        postDelayed(settleFace, FACE_SETTLE_MS);
    }

    /**
     * The first ride only guesses how far the keyboard comes, so it may land with the face short of its
     * place: it goes the rest of the way from {@code from}, not in one frame.
     */
    private void easeFace(float from) {
        easeEnd();
        if (!android.animation.ValueAnimator.areAnimatorsEnabled()) return;
        android.animation.ValueAnimator a = android.animation.ValueAnimator.ofFloat(from, faceUp).setDuration(FACE_EASE_MS);
        a.setInterpolator(new android.view.animation.DecelerateInterpolator());
        a.addUpdateListener(v -> standFace((float) v.getAnimatedValue()));
        ease = a;
        a.start();
    }

    private void easeEnd() {
        if (ease != null) ease.cancel();
        ease = null;
    }

    private void stopSettling() {
        settling = false;
        removeCallbacks(settleFace);
    }

    /** Draws the face there, and the thread's top as far down as the face still needs its room. */
    private void standFace(float up) {
        faceUp = up;
        sheet.standAt(up);
        cutThread();
    }

    /**
     * The keyboard ride's cut, px (0 at rest and on landing): the face stands between its two
     * places as far as the keyboard covers the page, up and down alike, so the dots draw together
     * and spread with the keyboard and no frame lays out.
     */
    void setRideCutPx(int cutPx) {
        if (cutPx <= 0) {
            if (!riding) return;
            riding = false;
            // A phone turned with the keyboard up has no height at rest yet, and nothing may measure it before the next ride.
            if (!keyboardUp && downHeightPx == 0) downHeightPx = roomPx;
            float landed = faceUp;
            settleFace(roomPx);
            if (faceUp != landed) easeFace(landed);
            // What it kept on the way.
            if (drawnIn && !needsDrawIn(roomPx)) requestLayout();
            return;
        }
        riding = true;
        stopSettling();
        easeEnd();
        int down = facePx;
        float span = upHeightPx > 0 && upHeightPx < down ? down - upHeightPx : FIRST_RIDE_FRACTION * down;
        standFace(drawnIn && !composer.isDocked() ? 1f : Math.max(0f, Math.min(1f, (down - roomPx + cutPx) / span)));
    }

    /** What the terminal's row shows. */
    void setTerminal(@NonNull AssistantTerminalWindow terminal) {
        adapter.setTerminal(terminal);
    }

    private void frame() {
        long time = ride.clock(android.view.animation.AnimationUtils.currentAnimationTimeMillis());
        ride.frame(time);
        face.frame(time);
        if (!laidOut) return;
        laidOut = false;
        updateJump();
        placeLine();
    }

    /** The window's frames, which what moves here goes with. */
    void setFrames(@NonNull FramePipeline pipeline) {
        frames = pipeline;
        pipeline.bind(FrameStep.ASSISTANT_THREAD, this::frame);
        pipeline.arm(FrameStep.ASSISTANT_THREAD, isAttachedToWindow());
    }

    /** What is shown next is another chat. */
    void startOver() {
        ride.startOver();
        face.startOver();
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
        face.startOver();
        stopSettling();
        easeEnd();
    }

    int bandHeightPx() { return ((LayoutParams) band.getLayoutParams()).height; }

    float botCellDp() { return (small() ? bandUp : bandDown).cellDp; }

    /** The page's ground: the sheet of dots with the face in it, for the page to put behind this view. */
    @NonNull DotSheetView sheet() { return sheet; }

    /** {@code child}'s height with its margins at {@code width}, as it asks for it; 0 when it is gone. */
    private static int desiredPx(@NonNull View child, int width) {
        if (child.getVisibility() == GONE) return 0;
        LayoutParams lp = (LayoutParams) child.getLayoutParams();
        child.measure(MeasureSpec.makeMeasureSpec(Math.max(0, width - lp.leftMargin - lp.rightMargin), MeasureSpec.EXACTLY),
            MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED));
        return child.getMeasuredHeight() + lp.topMargin + lp.bottomMargin;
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
        return Math.max(0, footLiftPx - slackPx);
    }

    /** The thread as far as the lifted foot; a layout under the lift moves its bottom. */
    private void cutThread() {
        if (footLiftPx == 0) slackKnown = false;
        thread.setTranslationY(-carriedPx());
        placeLine();
        int top = threadTopPx();
        if (footLiftPx == 0 && top == 0) {
            threadFrame.setClipBounds(null);
        } else {
            threadShown.set(0, top, threadFrame.getWidth(), Math.max(top, threadFrame.getHeight() - footLiftPx));
            threadFrame.setClipBounds(threadShown);
        }
        // The thread fades at the edges it is cut at.
        thread.invalidate();
    }

    /** How far below its room's top the empty page's words start while the face is still larger than its band, px. */
    private int threadTopPx() {
        if (density == 0f || bandDown == null || inChat) return 0;
        BotBand.Result down = bandDown, up = bandUp;
        return Math.max(0, Math.round((mix(down.bandDp, up.bandDp, faceUp) - (small() ? up.bandDp : down.bandDp)) * density));
    }

    private static float mix(float a, float b, float t) {
        return a + (b - a) * t;
    }

    @Override
    protected void onLayout(boolean changed, int l, int t, int r, int b) {
        // The list keeps its place by a message that starts in the room it has left: with a short answer
        // that is the question, and the answer read to its end would go out of sight.
        int before = thread.getHeight();
        View mark = thread.getChildCount() == 0 ? null : thread.getChildAt(thread.getChildCount() - 1);
        int position = mark == null ? -1 : thread.getChildLayoutPosition(mark), top = mark == null ? 0 : mark.getTop();
        super.onLayout(changed, l, t, r, b);
        placeSheet();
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

    @androidx.annotation.VisibleForTesting
    @NonNull AssistantChatFace face() { return face; }

    @NonNull AssistantComposer composer() { return composer; }

    void applyPalette(@NonNull AssistantUi.Palette p) {
        palette = p;
        AssistantUi.typeWeight(heading, 26f, 32f, 600, p.onSurface);
        heading.setLetterSpacing(-0.01f);
        AssistantUi.bodySmall(subline, p.onSurfaceVariant);
        AssistantUi.meta(railLabel, p.onSurfaceVariant);
        // Light ink on a dark page shows at less than dark ink on a light one.
        boolean lightInk = androidx.core.graphics.ColorUtils.calculateLuminance(p.onSurface) > 0.5;
        sheet.setColors(androidx.core.graphics.ColorUtils.setAlphaComponent(p.onSurface, lightInk ? 26 : 33), p.primary);
        face.setColour(p.primary);
        line.applyPalette(p);
        AssistantUi.tint(jump, p.onSecondaryContainer);
        GradientDrawable disc = AssistantUi.disc(p.secondaryContainer);
        disc.setStroke(AssistantUi.dp(this, 1), p.outlineVariant);
        jump.setBackground(disc);
        adapter.setPalette(p);
        setRecent(recent);
        fillMissed();
    }

    void showEmpty(boolean show) {
        emptyWanted = show;
        if (inChat == show) {
            inChat = !show;
            face.setInChat(inChat);
            sheet.setBare(inChat);
            placeLine();
            requestLayout();
        }
        applyEmptyState();
    }

    /** Has the page's director move the face; null lets it go. */
    void bindBot(@Nullable BotDirector director) {
        face.bind(director);
    }

    /**
     * True on the Composing screen (empty thread, typing or dictating): the empty block steps
     * aside; false (Idle): the block shows when the thread is empty.
     */
    void setComposing(boolean composing) {
        this.composing = composing;
        applyEmptyState();
    }

    /** Whether the chosen model runs on the phone: the empty chat says so. */
    void setOnDevice(boolean onDevice) {
        this.onDevice = onDevice;
        applyEmptyState();
    }

    private boolean idle() {
        return emptyWanted && !composing;
    }

    private void applyEmptyState() {
        AssistantUi.setVisible(emptyScroll, idle());
        AssistantUi.setVisible(subline, onDevice);
    }

    boolean isEmptyShown() { return emptyScroll.getVisibility() == VISIBLE; }

    boolean isSublineShown() { return emptyScroll.getVisibility() == VISIBLE && subline.getVisibility() == VISIBLE; }

    int recentRowCount() { return recentRows.getChildCount(); }

    // ------------------------------------------------------------------------------ recent

    void setRecent(@NonNull List<Recent> cards) {
        recent = cards;
        Context context = getContext();
        recentRows.removeAllViews();
        recentRows.dress(true, true, palette);
        int shown = Math.min(MAX_RECENT, cards.size());
        AssistantUi.setVisible(railLabel, shown > 0);
        AssistantUi.setVisible(recentRows, shown > 0);
        for (int i = 0; i < shown; i++) {
            Recent card = cards.get(i);
            LinearLayout row = idleLine(card.title, "", () -> {
                if (listener != null) listener.onOpenRecent(card.id);
            });
            TextView when = AssistantUi.text(context);
            AssistantUi.meta(when, palette.onSurfaceVariant);
            when.setSingleLine(true);
            when.setEllipsize(TextUtils.TruncateAt.END);
            when.setMaxWidth(AssistantUi.dp(context, 160));
            when.setText(card.when);
            row.addView(when, atEnd());
            row.setContentDescription(card.title + ", " + card.when);
            recentRows.addView(row, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        }
    }

    /** A line of the empty chat, with no box, as an answer's steps have none; {@code under} is small below it, or empty. */
    @NonNull
    private LinearLayout idleLine(@NonNull String words, @NonNull String under, @NonNull Runnable tapped) {
        Context context = getContext();
        LinearLayout row = new LinearLayout(context);
        row.setOrientation(HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        int inset = AssistantUi.dp(context, AssistantRail.TEXT_INSET_DP), over = AssistantUi.dp(context, 4);
        row.setPaddingRelative(inset, over, inset, over);
        row.setMinimumHeight(AssistantUi.dp(context, 44));
        row.setBackground(AssistantUi.lineRipple(context));
        TextView title = AssistantUi.text(context);
        AssistantUi.bodySmall(title, palette.onSurface);
        title.setSingleLine(true);
        title.setEllipsize(TextUtils.TruncateAt.END);
        title.setText(words);
        LinearLayout column = new LinearLayout(context);
        column.setOrientation(VERTICAL);
        column.addView(title);
        if (!under.isEmpty()) {
            TextView small = AssistantUi.text(context);
            AssistantUi.meta(small, palette.onSurfaceVariant);
            small.setSingleLine(true);
            small.setEllipsize(TextUtils.TruncateAt.END);
            small.setText(under);
            column.addView(small);
        }
        row.addView(column, new LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        row.setOnClickListener(v -> tapped.run());
        return row;
    }

    @NonNull
    private LayoutParams atEnd() {
        LayoutParams p = new LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        p.setMarginStart(AssistantUi.dp(getContext(), 12));
        return p;
    }

    /** The offer to sum up the new notifications: how many and since when, both empty for none. */
    void setMissed(@NonNull String title, @NonNull String since) {
        if (title.equals(missedTitle) && since.equals(missedSince)) return;
        missedTitle = title;
        missedSince = since;
        fillMissed();
    }

    private void fillMissed() {
        Context context = getContext();
        missedOffer.removeAllViews();
        AssistantUi.setVisible(missedOffer, !missedTitle.isEmpty());
        if (missedTitle.isEmpty()) return;
        LinearLayout row = idleLine(missedTitle, missedSince, () -> {
            if (listener != null) listener.onSumUp();
        });
        // It stands alone, with an icon as a lone step has one, where the other lines have their circle.
        android.widget.ImageView bell = new android.widget.ImageView(context);
        bell.setImageResource(R.drawable.ic_ms_notifications);
        bell.setColorFilter(palette.onSurfaceVariant);
        bell.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        int size = AssistantUi.dp(context, AssistantRail.ICON_DP);
        LayoutParams bp = new LayoutParams(size, size);
        bp.setMarginEnd(AssistantUi.dp(context, AssistantRail.WORDS_DP - AssistantRail.ICON_ON_RULE_DP - AssistantRail.ICON_DP));
        row.addView(bell, 0, bp);
        row.setPaddingRelative(AssistantUi.dp(context, AssistantRail.ICON_ON_RULE_DP), row.getPaddingTop(), row.getPaddingEnd(), row.getPaddingBottom());
        TextView sums = AssistantUi.text(context);
        AssistantUi.labelSmall(sums, palette.primary);
        sums.setSingleLine(true);
        sums.setText(R.string.assistant_missed_offer);
        row.addView(sums, atEnd());
        missedOffer.addView(row, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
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
        layout.stand(asks);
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
        View first = inChat && high > 0 ? thread.getChildAt(0) : null;
        int from = first == null ? -1 : thread.getChildLayoutPosition(first);
        if (from >= 0) {
            at = adapter.questionBefore(from);
            shown = high;
            for (int i = 0; i < thread.getChildCount() && from + i < adapter.getItemCount(); i++) {
                int position = from + i;
                if (!adapter.isQuestion(position) && !adapter.leadsIn(position)) continue;
                View row = thread.getChildAt(i);
                int bottom = row.getBottom() - carriedPx();
                if (bottom >= high) {
                    shown = Math.min(shown, Math.max(0, row.getTop() - carriedPx() - AssistantUi.dp(this, AssistantThreadAdapter.ASKED_GAP_DP)));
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
        // Nothing is laid out again for this.
        if (!thread.hasPendingAdapterUpdates()) held = null;
        placeHeld();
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
        jump.setVisibility(shown ? VISIBLE : INVISIBLE);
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
