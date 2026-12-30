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

        /** The user reads up or down in the chat. */
        void onThreadDragged();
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

    private final RecyclerView thread;
    private final LinearLayoutManager layout;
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
    private final AssistantComposer composer;
    /** Where the field stands while no Dock holds it. */
    private final Foot foot;
    private final LinearLayout answerStatus;
    private final ProgressBar answerSpinner;
    private final TextView answerStatusText;
    private AssistantModelPresenter.Stage answerStage = AssistantModelPresenter.Stage.NONE;
    private String answerModelName = "";
    private AssistantUi.Palette palette;
    @Nullable private Listener listener;
    private List<Recent> recent = java.util.Collections.emptyList();

    AssistantChatView(@NonNull Context context, @NonNull AssistantUi.Palette palette,
                      @NonNull AssistantThreadAdapter.Actions actions) {
        super(context);
        this.palette = palette;
        setOrientation(VERTICAL);
        int size = AssistantUi.dp(context, 44);

        density = context.getResources().getDisplayMetrics().density;
        // The band is 0 high until the first measure. The face it keeps room for is drawn by the sheet.
        band = new FrameLayout(context);
        band.setContentDescription(context.getString(R.string.assistant_face_ready));
        sheet = new DotSheetView(context);
        addView(band, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0));

        threadFrame = new FrameLayout(context);
        adapter = new AssistantThreadAdapter(actions, palette, (key, change, whole) -> {
            showsPlan = whole && followsEnd();
            keepInPlace(key, change);
        });
        // What scrolls out under the face or the composer fades into the sheet, the thread's own padding too.
        class Thread extends RecyclerView implements Covered {
            Thread(@NonNull Context context) {
                super(context);
            }

            @Override public int coveredPx() { return threadTopPx(); }

            /** What is under the window is not there to be touched. */
            @Override public boolean dispatchTouchEvent(android.view.MotionEvent ev) {
                if (ev.getActionMasked() == android.view.MotionEvent.ACTION_DOWN && ev.getY() < threadTopPx()) return false;
                return super.dispatchTouchEvent(ev);
            }

            @Override protected boolean isPaddingOffsetRequired() { return true; }
            // Lifted with the foot, it fades where its room starts, not at its own top above that.
            @Override protected int getTopPaddingOffset() { return footLiftPx + threadTopPx() - getPaddingTop(); }
            @Override protected int getBottomPaddingOffset() { return getPaddingBottom(); }
            // As strong as what is hidden there is tall: a message that is hardly cut is hardly faded.
            @Override protected float getTopFadingEdgeStrength() {
                View first = getChildAt(0);
                if (first == null) return 0f;
                return getChildAdapterPosition(first) > 0 ? 1f : hidden(footLiftPx + threadTopPx() - first.getTop());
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
        layout = new LinearLayoutManager(context) {
            @Override
            public void onLayoutCompleted(RecyclerView.State state) {
                super.onLayoutCompleted(state);
                placing = false;
                held = null;
            }
        };
        layout.setStackFromEnd(true);
        thread.setLayoutManager(layout);
        thread.setAdapter(adapter);
        thread.setItemAnimator(null);
        thread.addItemDecoration(new AssistantThreadAdapter.Gap());
        thread.setClipToPadding(false);
        thread.setPadding(AssistantUi.dp(context, 16), AssistantUi.dp(context, 8), AssistantUi.dp(context, 16),
            AssistantUi.dp(context, 16));
        thread.setOverScrollMode(OVER_SCROLL_NEVER);
        threadFrame.addView(thread, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT));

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
        jump.setVisibility(GONE);
        FrameLayout.LayoutParams jp = new FrameLayout.LayoutParams(size, size, Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
        jp.bottomMargin = AssistantUi.dp(context, 8);
        threadFrame.addView(jump, jp);
        addView(threadFrame, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        int inset = AssistantUi.dp(context, 8);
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
        ap.setMargins(inset * 2, 0, inset * 2, AssistantUi.dp(context, 14));
        addView(answerStatus, ap);
        composer = new AssistantComposer(context, palette);
        foot = new Foot(context);
        foot.setPadding(inset, 0, inset, inset);
        addView(foot, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        takeField();
        composer.setOnSized(this::fieldSized);

        jump.setOnClickListener(v -> {
            int last = adapter.getItemCount() - 1;
            View starts = layout.findViewByPosition(adapter.readFrom());
            if (adapter.readAtEnd() != null && (starts == null || starts.getTop() < 0)) {
                // First to its start; a command's buttons are the next step.
                scrollToEnd();
                return;
            }
            scrolledPast = adapter.readAtEnd();
            if (last >= 0) thread.smoothScrollToPosition(last);
            AssistantUi.setVisible(jump, false);
        });
        thread.addOnScrollListener(new RecyclerView.OnScrollListener() {
            @Override public void onScrolled(@NonNull RecyclerView rv, int dx, int dy) {
                if (dy < 0 || atBottom()) headsForEnd = false;
                updateJump();
            }

            @Override public void onScrollStateChanged(@NonNull RecyclerView rv, int state) {
                if (state == RecyclerView.SCROLL_STATE_DRAGGING) {
                    headsForEnd = false;
                    if (listener != null) listener.onThreadDragged();
                }
                if (state == RecyclerView.SCROLL_STATE_DRAGGING && layout.findViewByPosition(adapter.getItemCount() - 1) != null) {
                    scrolledPast = adapter.readAtEnd();
                }
            }
        });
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

    /** What gives way over the foot when the room is short. */
    @Nullable private View[] strips;
    private final int[] stripBottomMarginsPx = new int[1];
    private final int[] stripPx = new int[1];
    private final boolean[] stripShown = new boolean[1];
    /** Further than any thread is long: the list stops at its end, whose place it only guesses while it is not laid out. */
    private static final int PAST_THE_END_PX = 1 << 24;
    /** Whether the thread was read to its end when this pass began. */
    private boolean stoodAtEnd;
    /** The chat's room and what always stands in it at the last measure, px. */
    private int roomPx;
    private int fixedPx;
    /** How far short of its room a strip is gone while a keyboard rides, dp. */
    private static final int STRIP_FADE_DP = 48;

    /**
     * The field keeps its full height in any room (landscape with the keyboard up, emulator
     * 12-03: squeezed to 10 px): the thread takes only what is left, and the line over it that does not
     * fit stands at no height this measure ({@link AssistantFootFit}). Their params are written in
     * place, inside the measure that reads them, so no layout is asked for.
     */
    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        // Asked before the list has its new height; a second measure in the same pass is too late.
        if (layout.getHeight() == thread.getHeight()) stoodAtEnd = atBottom();
        if (strips == null) {
            strips = new View[] {answerStatus};
            for (int i = 0; i < strips.length; i++)
                stripBottomMarginsPx[i] = ((LayoutParams) strips[i].getLayoutParams()).bottomMargin;
        }
        if (MeasureSpec.getMode(heightMeasureSpec) != MeasureSpec.UNSPECIFIED) {
            int width = MeasureSpec.getSize(widthMeasureSpec) - getPaddingLeft() - getPaddingRight();
            applyBand(width, MeasureSpec.getSize(heightMeasureSpec));
            int fixed = getPaddingTop() + getPaddingBottom() + desiredPx(band, width, -1) + footPx;
            for (int i = 0; i < strips.length; i++)
                stripPx[i] = desiredPx(strips[i], width, stripBottomMarginsPx[i]);
            roomPx = MeasureSpec.getSize(heightMeasureSpec);
            fixedPx = fixed;
            AssistantFootFit.fit(roomPx, fixed, stripPx, stripShown);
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
    /**
     * An open window's room: this share of the page, and at least its header and about four lines of text, dp,
     * as long as this much stays under it.
     */
    private static final float WINDOW_SHARE = .5f, WINDOW_BAND_DP = 158f, UNDER_WINDOW_DP = 190f;
    private static final long WINDOW_ROOM_MS = 420L;
    /** How far the thread has made room for the window: 0 it reaches up to the face, 1 the window stands over its top. */
    private float windowRoom;
    @Nullable private android.animation.ValueAnimator windowEase;
    private final Runnable settleFace = () -> {
        stopSettling();
        standFace(small() ? 1f : 0f);
    };
    /** The {@link AssistantThreadAdapter#readAtEnd()} the user has scrolled. */
    @Nullable private String scrolledPast;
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
        footPx = desiredPx(foot, widthPx, -1);
        boolean was = drawnIn;
        // On the Dock's way back the thread keeps the room it has, which the face takes once it is there.
        drawnIn = needsDrawIn(room) || riding && drawnIn;
        ((LayoutParams) band.getLayoutParams()).height = Math.round((small() ? bandUp : bandDown).bandDp * density);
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
        if (facePx > 0 && !keyboardUp && needsDrawIn(roomPx) && !drawnIn) post(this::requestLayout);
    }

    /**
     * Tells the sheet its page and the face's places in it. When laid out, not when measured: one
     * pass may measure the page at two heights, and each new page makes the sheet's dots anew.
     */
    private void placeSheet() {
        if (facePx == 0) return;
        BotBand.Result down = bandDown, up = bandUp;
        sheet.setPage(getWidth(), facePx, faceYPx(down), down.cellDp * density, faceYPx(up), up.cellDp * density,
            0f, windowBandDp(down, facePx / density) * density, windowBandDp(up, upPageDp()) * density);
        sheet.standAt(faceUp);
    }

    /** The page's height over the keyboard. */
    private float upPageDp() {
        return (upHeightPx > 0 ? upHeightPx : (1f - FIRST_RIDE_FRACTION) * facePx) / density;
    }

    /** The room a window gets on a page {@code pageDp} high where the face has {@code face}'s; 0 on one too low for it. */
    private static float windowBandDp(@NonNull BotBand.Result face, float pageDp) {
        float most = pageDp - UNDER_WINDOW_DP;
        if (!face.visible() || most < WINDOW_BAND_DP) return 0f;
        return Math.min(most, Math.max(WINDOW_BAND_DP, WINDOW_SHARE * pageDp));
    }

    /**
     * The sheet's window opened or closed: the thread gives it the room over its top, or takes that back. It is cut there
     * and laid out no lower, so what is read stays where it is.
     */
    void onWindowChanged() {
        float to = sheet.isWindowOpen() ? 1f : 0f;
        if (windowEase != null) {
            windowEase.cancel();
            windowEase = null;
        }
        if (windowRoom == to) return;
        if (!isShown() || !android.animation.ValueAnimator.areAnimatorsEnabled()) {
            setWindowRoom(to);
            return;
        }
        android.animation.ValueAnimator a = android.animation.ValueAnimator.ofFloat(windowRoom, to).setDuration(WINDOW_ROOM_MS);
        a.setInterpolator(new android.view.animation.DecelerateInterpolator());
        a.addUpdateListener(v -> setWindowRoom((float) v.getAnimatedValue()));
        // Not over a window that is still seen.
        if (to == 0f) a.setStartDelay(DotSheetView.WINDOW_COVERED_MS);
        windowEase = a;
        a.start();
    }

    private void setWindowRoom(float room) {
        windowRoom = room;
        cutThread();
        // A question is measured for the room it is read in.
        if ((room == 0f || room == 1f) && adapter.readAtEnd() != null) thread.requestLayout();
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

    @Override
    protected void onDetachedFromWindow() {
        super.onDetachedFromWindow();
        stopSettling();
        easeEnd();
    }

    int bandHeightPx() { return ((LayoutParams) band.getLayoutParams()).height; }

    float botCellDp() { return (small() ? bandUp : bandDown).cellDp; }

    /** The page's ground: the sheet of dots with the face in it, for the page to put behind this view. */
    @NonNull DotSheetView sheet() { return sheet; }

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

    /** How far the foot (the answer's line and the field) is lifted over the thread, px. */
    private int footLiftPx;
    private final android.graphics.Rect threadShown = new android.graphics.Rect();

    /**
     * Lifts the foot {@code px} above where it is laid out, over the thread's bottom, so it stays
     * on the pane's drawn bottom while the keyboard and the bar ride under it
     * ({@code PageKeyboardRide}); 0 puts it back. The thread ends where the foot starts, so none of
     * it shows between the strips or under them. A translation and a cut: nothing is laid out.
     */
    void setFootLiftPx(int px) {
        int lift = Math.max(0, px);
        if (lift == footLiftPx) return;
        footLiftPx = lift;
        // The thread goes with the composer: it stands on its end, so the layout at the ride's landing
        // moves it as far. The top bar and the thread's room stay; every strip below moves together.
        thread.setTranslationY(-lift);
        jump.setTranslationY(-lift);
        for (int i = indexOfChild(threadFrame) + 1; i < getChildCount(); i++) {
            getChildAt(i).setTranslationY(-lift);
        }
        cutThread();
        fadeStrips();
    }

    /** Each strip as far as it has room above the lifted foot; whole at rest, where the measure decides. */
    private void fadeStrips() {
        if (strips == null) return;
        for (int i = 0; i < strips.length; i++) {
            strips[i].setAlpha(footLiftPx == 0 ? 1f
                : AssistantFootFit.shown(roomPx - footLiftPx, fixedPx, stripPx, i, STRIP_FADE_DP * density));
        }
    }

    /** The thread as far as the lifted foot; a layout under the lift moves its bottom. */
    private void cutThread() {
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

    /** How far below its room's top the thread starts: while the face is still larger than its band, and under a window, px. */
    private int threadTopPx() {
        if (density == 0f || bandDown == null) return 0;
        BotBand.Result down = bandDown, up = bandUp;
        float face = mix(down.bandDp, up.bandDp, faceUp);
        float window = windowRoom == 0f ? 0f : mix(windowBandDp(down, facePx / density), windowBandDp(up, upPageDp()), faceUp);
        float wanted = window > face ? mix(face, window, windowRoom) : face;
        return Math.max(0, Math.round((wanted - (small() ? up.bandDp : down.bandDp)) * density));
    }

    private static float mix(float a, float b, float t) {
        return a + (b - a) * t;
    }

    /** What stands over a thread's top. */
    private interface Covered {
        int coveredPx();
    }

    @Override
    protected void onLayout(boolean changed, int l, int t, int r, int b) {
        // The list keeps its place by a message that starts in the room it has left: with a short answer
        // that is the question, and the answer read to its end would go out of sight.
        int before = thread.getHeight();
        super.onLayout(changed, l, t, r, b);
        placeSheet();
        if (stoodAtEnd && thread.getHeight() < before && !atBottom()) thread.scrollBy(0, PAST_THE_END_PX);
        standAtItsTop();
        showPlan();
        cutThread();
        if (footLiftPx != 0) fadeStrips();
    }

    /**
     * A command is read before its buttons are reached, and what waits for the user before the apps'
     * lines: taller than the room, either stands at its top until the user scrolls.
     */
    private void standAtItsTop() {
        String reads = adapter.readAtEnd();
        if (reads == null || reads.equals(scrolledPast)) return;
        View ends = layout.findViewByPosition(adapter.getItemCount() - 1);
        if (ends == null) return;
        if (!readsFromTop()) {
            // With room for all of it, as after a turn upright, it stands at the end like any other.
            thread.scrollBy(0, PAST_THE_END_PX);
            return;
        }
        // The sentence over a long card is only laid out once the card's own top is in view.
        if (layout.findViewByPosition(adapter.readFrom()) == null) thread.scrollBy(0, ends.getTop() - readTopPx());
        View starts = layout.findViewByPosition(adapter.readFrom());
        if (starts != null) thread.scrollBy(0, starts.getTop() - readTopPx());
    }

    private int readTopPx() {
        return readTopPx(thread);
    }

    static int readTopPx(@NonNull RecyclerView thread) {
        return ((Covered) thread).coveredPx() + thread.getVerticalFadingEdgeLength() * 3 / 4;
    }

    /** How tall a row may be and still be seen whole, clear of the fade at the thread's top. */
    static int readRoomPx(@NonNull RecyclerView thread) {
        return thread.getHeight() - thread.getPaddingBottom() - readTopPx(thread);
    }

    /** Whether the thread's end is read from its top, is too tall for the room and was not scrolled yet. */
    private boolean readsFromTop() {
        String reads = adapter.readAtEnd();
        if (reads == null || reads.equals(scrolledPast)) return false;
        View ends = layout.findViewByPosition(adapter.getItemCount() - 1);
        if (ends == null) return false;
        View starts = layout.findViewByPosition(adapter.readFrom());
        return starts == null || ends.getBottom() - starts.getTop() > readRoomPx(thread);
    }

    @androidx.annotation.VisibleForTesting
    @NonNull AssistantThreadAdapter adapter() { return adapter; }

    @androidx.annotation.VisibleForTesting
    @NonNull RecyclerView thread() { return thread; }

    @androidx.annotation.VisibleForTesting
    @NonNull View answerStatus() { return answerStatus; }

    @NonNull AssistantComposer composer() { return composer; }

    /** The quiet line under the thread while an answer has no word or step yet to show; gone after that. */
    void setAnswerStatus(@NonNull AssistantModelPresenter.Stage stage, @NonNull String modelName) {
        boolean sameName = stage != AssistantModelPresenter.Stage.LOADING_MODEL || answerModelName.equals(modelName);
        if (stage == answerStage && sameName) return;
        answerStage = stage;
        answerModelName = modelName;
        Context c = getContext();
        String line;
        switch (stage) {
            case LOADING_MODEL: line = c.getString(R.string.assistant_status_loading, modelName); break;
            case WAITING: line = c.getString(R.string.assistant_status_waiting); break;
            case THINKING: line = c.getString(R.string.assistant_status_thinking); break;
            case SUMMING: line = c.getString(R.string.assistant_status_summing); break;
            // Its words, its steps and the field say the rest.
            default:
                AssistantUi.setVisible(answerStatus, false);
                return;
        }
        AssistantUi.setText(answerStatusText, line);
        AssistantUi.setVisible(answerStatus, true);
    }

    void applyPalette(@NonNull AssistantUi.Palette p) {
        palette = p;
        AssistantUi.typeWeight(heading, 26f, 32f, 600, p.onSurface);
        heading.setLetterSpacing(-0.01f);
        AssistantUi.bodySmall(subline, p.onSurfaceVariant);
        AssistantUi.meta(railLabel, p.onSurfaceVariant);
        // Light ink on a dark page shows at less than dark ink on a light one.
        boolean lightInk = androidx.core.graphics.ColorUtils.calculateLuminance(p.onSurface) > 0.5;
        sheet.setColors(androidx.core.graphics.ColorUtils.setAlphaComponent(p.onSurface, lightInk ? 26 : 33), p.primary);
        GradientDrawable ring = new GradientDrawable();
        ring.setShape(GradientDrawable.OVAL);
        ring.setColor(p.surfaceHighest);
        AssistantUi.tint(jump, p.onSecondaryContainer);
        GradientDrawable disc = AssistantUi.disc(p.secondaryContainer);
        disc.setStroke(AssistantUi.dp(this, 1), p.outlineVariant);
        disc.setSize(AssistantUi.dp(this, 40), AssistantUi.dp(this, 40));
        jump.setBackground(new android.graphics.drawable.InsetDrawable(disc, AssistantUi.dp(this, 4)));
        adapter.setPalette(p);
        AssistantUi.bodySmall(answerStatusText, p.onSurfaceVariant);
        answerSpinner.setIndeterminateTintList(android.content.res.ColorStateList.valueOf(p.primary));
        setRecent(recent);
        fillMissed();
    }

    void showEmpty(boolean show) {
        emptyWanted = show;
        applyEmptyState();
    }

    /** Binds the sheet's face to the page's director; null lets it go. */
    void bindBot(@Nullable BotDirector director) {
        sheet.bind(director);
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
        return !placing && (headsForEnd || atBottom() || readsFromTop());
    }

    /** {@link #followEnd} is on its way: what is below the thread's end now is no reason to offer the way there. */
    private boolean followsSoon;
    private final Runnable follow = this::followEnd;
    /** What a tapped line opened has no place yet: until it has, that the thread is at its end says nothing. */
    private boolean placing;

    /** {@link #followEnd} once the new rows are taken in. */
    void followSoon() {
        followsSoon = true;
        thread.post(follow);
    }

    /** To the end after new rows, unless what is there is still being read. */
    void followEnd() {
        followsSoon = false;
        if (readsFromTop()) updateJump();
        else scrollToEnd();
    }

    /**
     * Runs {@code change}, which gives or takes what is under a line of the row with {@code key}: that one stays where it
     * is, or goes up by the empty room a short chat has over its first message.
     */
    void keepInPlace(@NonNull String key, @NonNull Runnable change) {
        View row = layout.findViewByPosition(adapter.positionOf(key));
        int top = row == null ? 0 : layout.getDecoratedTop(row) - thread.getPaddingTop();
        headsForEnd = false;
        followsSoon = false;
        thread.removeCallbacks(follow);
        placing = true;
        held = row == null ? null : key;
        heldTop = top;
        change.run();
        placeHeld();
    }

    /** The row that keeps its place until that is laid out, and the place. */
    @Nullable private String held;
    private int heldTop;

    private void placeHeld() {
        int at = held == null ? -1 : adapter.positionOf(held);
        if (at >= 0) layout.scrollToPositionWithOffset(at, heldTop);
    }

    /** The checklist was opened at the thread's end, and is to be seen as far as there is room. */
    private boolean showsPlan;

    /** Goes on to the end, but no further than to where the open checklist is read from its top. */
    private void showPlan() {
        if (!showsPlan || placing) return;
        showsPlan = false;
        String plan = adapter.openPlan();
        View row = plan == null ? null : layout.findViewByPosition(adapter.positionOf(plan));
        if (row == null) return;
        View last = layout.findViewByPosition(adapter.getItemCount() - 1);
        int by = row.getTop() - readTopPx();
        if (last != null) by = Math.min(by, last.getBottom() + thread.getPaddingBottom() - thread.getHeight());
        if (by > 0) thread.scrollBy(0, by);
    }

    /**
     * Shows {@code rows}. The open checklist goes from row to row with the newest steps, and may be taller than all else:
     * unless the end is followed, what is first in view keeps its place, be it the checklist or something over it.
     */
    void submit(@NonNull List<AssistantRows.Row> rows) {
        String plan = adapter.openPlan();
        // Until the rows before these are laid out, what is on screen is not where the adapter has it.
        if (held == null && plan != null && !followsEnd() && !thread.hasPendingAdapterUpdates()) {
            int first = firstRead();
            if (first >= 0) {
                held = adapter.keyAt(first);
                heldTop = layout.getDecoratedTop(layout.findViewByPosition(first)) - thread.getPaddingTop();
            }
        }
        adapter.submit(rows);
        if (held == null) return;
        if (held.equals(plan)) held = adapter.openPlan();
        // The answer is done, and with it the list: on to what it says.
        if (held == null) scrollToEnd();
        else placeHeld();
    }

    /** The first row that shows clear of the face, or -1. */
    private int firstRead() {
        for (int i = Math.max(0, layout.findFirstVisibleItemPosition()); i < adapter.getItemCount(); i++) {
            View row = layout.findViewByPosition(i);
            if (row == null) return -1;
            if (row.getBottom() > readTopPx()) return i;
        }
        return -1;
    }

    void scrollToEnd() {
        int last = adapter.getItemCount() - 1;
        headsForEnd = last >= 0;
        if (last >= 0) thread.scrollToPosition(last);
        AssistantUi.setVisible(jump, false);
    }

    /** Jump to latest shows once the newest message is more than a screen of thread below. */
    void updateJump() {
        if (followsSoon) return;
        int range = thread.computeVerticalScrollRange();
        int offset = thread.computeVerticalScrollOffset();
        int extent = thread.computeVerticalScrollExtent();
        AssistantUi.setVisible(jump, extent > 0 && range - offset - extent > extent);
    }
}
