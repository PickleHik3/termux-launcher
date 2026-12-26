package com.termux.app.overview;

import android.annotation.SuppressLint;
import android.content.Context;
import android.content.res.Resources;
import android.graphics.Rect;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.graphics.ColorUtils;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.core.view.accessibility.AccessibilityViewCommand;

import com.termux.R;
import com.termux.app.chrome.ConcentricCorner;
import com.termux.app.tiling.Place;
import com.termux.app.tiling.TilingStack;
import com.termux.app.tiling.PaneKind;
import com.termux.app.wall.PageCardMenuPolicy;

import java.util.ArrayList;
import java.util.List;

/**
 * Overview's screen (#430): a glass sheet low on the screen (the sheets'
 * glass the Workspace list wears), "Overview" and an Edit pill along its top, then the rows of a
 * {@link StackOverviewModel} top to bottom, each place a rounded row (Home's pinned over the rest,
 * which scroll), then the Saved row. Each
 * pane is a small tile: its icon (its kind's glyph, a Linux app's own), its name (a terminal's
 * title) and, in its corner, its Workspace's layout with its own tile lit ({@link CardView}). A tap on a card or a row's title goes there; a touch held still on
 * a card lifts it, a copy then follows under the finger (the rows and a row's cards scroll when it
 * nears their edge), and letting go asks {@link Listener#onDrop}. TalkBack moves a card by its
 * "Move to" actions instead: there is no long-click to start a drag it could not finish. The
 * screen only applies the model and reports touches; what a drop does is the controller's
 * ({@link OverviewDropPolicy#stackDrop}).
 */
final class StackOverviewView extends FrameLayout {

    /** What the screen reports. */
    interface Listener {
        /** A tap on pane {@code paneId}'s card. */
        void onCard(long paneId);
        /** A tap on a row's title. */
        void onPlace(@NonNull Place place);
        /** The AI page's card was tapped. */
        default void onAiPage() {}
        /** The AI page's card was held: its menu (Hide) opens over {@code card}. */
        default void onAiPageHeld(@NonNull View card) {}
        /** "Hide" was chosen for the AI page (TalkBack's action on its card). */
        default void onHideAiPage() {}
        /**
         * A header glyph was placed: tapped ({@link PlaceGlyphs#DISPLAY_AT_END} for the Display
         * place) or let go over a row that takes it, the Display place's number by that row.
         */
        default void onPlaceGlyph(@NonNull PlaceGlyphs.Kind kind, int number) {}
        /** A finger came down on {@code place}'s row (null: it lifted or left): a predicted landing. */
        default void onPlaceTouched(@Nullable Place place) {}
        /** A tap on the empty room around the sheet, or Esc: Overview closes as Back closes it. */
        default void onDismiss() {}
        /** The Edit button was tapped (#442). */
        void onEdit();
        /** A saved Workspace's card was tapped. */
        void onSaved(@NonNull SavedCard saved);
        /** A saved Workspace's card was held: its menu opens over {@code card}. */
        void onSavedHeld(@NonNull SavedCard saved, @NonNull View card);
        /** A Home page's card was held: its menu opens over {@code card}. */
        default void onPageHeld(int page, @NonNull View card) {}
        /** The menu rows Home page {@code page} has, in order (TalkBack offers the same). */
        @NonNull default List<PageCardMenuPolicy.Action> pageActions(int page) {
            return java.util.Collections.emptyList();
        }
        /** Home page {@code page}'s menu row {@code action} was chosen. */
        default void onPageAction(int page, @NonNull PageCardMenuPolicy.Action action) {}
        /** Whether Workspace {@code place}'s row offers "Set as home" (Workspace 1, not home now). */
        default boolean offersHome(@NonNull Place place) { return false; }
        /** A Workspace's row, or the Display place's, was held: its menu opens over {@code row}. */
        default void onWorkspaceHeld(@NonNull Place place, @NonNull View row) {}
        /** "Remove" was chosen for the Display place (TalkBack's action on its row). */
        default void onRemoveDisplayPlace() {}
        /** "Rename" was chosen for Workspace {@code place} (TalkBack's action on its row). */
        default void onRenameWorkspace(@NonNull Place place) {}
        /** "Close" was chosen for Workspace {@code place} (TalkBack's action on its row). */
        default void onCloseWorkspace(@NonNull Place place) {}
        /**
         * The finger that held a Home page's card or a Workspace's row travels on to carry it: its
         * menu goes. False keeps the place where it is (Home's layout is locked).
         */
        default boolean onPlaceLifted(boolean homePage) { return true; }
        /** The card after Home's last page was tapped: a new page goes there. */
        default void onAddPage() {}
        /** Home page {@code from} was let go to stand at {@code to}, both from 0. */
        default void onMovePage(int from, int to) {}
        /** Workspace {@code from} was let go to stand at number {@code to}. */
        default void onMoveWorkspace(int from, int to) {}
        /** "Set as home" was chosen for {@code place} (TalkBack's action on the row). */
        default void onSetHome(@NonNull Place place) {}
        /**
         * Pane {@code paneId}'s card let go over row {@code row} (-1 for none) and over pane
         * {@code onCard}'s card ({@link TilingStack#NO_PANE} for none).
         */
        void onDrop(long paneId, int row, long onCard);
        /** What a drop there would do, for the mark under the finger. */
        @NonNull OverviewDropPolicy.StackDrop judge(long paneId, int row, long onCard);
        /**
         * The whole window holding pane {@code pane} (taken by its title bar) let go over row
         * {@code row} (-1 for none); TalkBack's "Move to" on a window's card asks the same.
         */
        default void onDropWindow(long pane, int row) {}
        /** What dropping the whole window holding {@code pane} on row {@code row} would do. */
        @NonNull default OverviewDropPolicy.StackDrop judgeWindow(long pane, int row) {
            return OverviewDropPolicy.StackDrop.NOTHING;
        }
        /** Pane {@code paneId}'s card (with {@code whole}, its window's) let go on the trash: close it. */
        default void onTrash(long paneId, boolean whole) {}
        /** A Linux app's own icon by its app id; null draws its kind's glyph. */
        @Nullable Drawable appIcon(@NonNull String appId);
        /** Pane {@code paneId}'s picture from the store; null shows its schematic card. */
        @Nullable default android.graphics.Bitmap picture(long paneId) { return null; }
        /**
         * The camera's keep-out on an edge where Android's cutout reaches {@code cutoutPx} in,
         * by the cutout settings (the control bar's rail reads the same).
         */
        int cutoutClearPx(int cutoutPx);
    }

    /** One row as it stands on screen. */
    private static final class RowViews {
        @NonNull final View block;
        @NonNull final List<View> cards = new ArrayList<>();
        /** The row's cards a key can select, in order: Home's pages, then its panes. */
        @NonNull final List<View> nav = new ArrayList<>();
        /** Home's card that adds a page, after its last; null on the other rows. */
        @Nullable View addPage;
        /** The index in {@link #nav} of the card in front; -1 for none. */
        int frontNav = -1;
        @NonNull final List<WindowCard> faces = new ArrayList<>();
        @NonNull final List<StackOverviewModel.Card> models = new ArrayList<>();
        /** The row's cards' scroller; null for a row with no cards. */
        @Nullable HorizontalScrollView scroller;
        /** The row's own face, worn again when a move's tint goes. */
        @Nullable Drawable face;
        /** Home's page cards, in order; empty for a Workspace. */
        @NonNull final List<View> pages = new ArrayList<>();

        RowViews(@NonNull View block) {
            this.block = block;
        }
    }

    /** Where the card that holds pane {@code paneId} stands, in window px; false while it is not in view. */
    boolean cardInWindow(long paneId, @NonNull android.graphics.Rect out) {
        for (RowViews views : mRows)
            for (int i = 0; i < views.cards.size() && i < views.models.size(); i++) {
                if (!views.models.get(i).holds(paneId)) continue;
                View card = views.cards.get(i);
                if (!card.isLaidOut() || !card.getGlobalVisibleRect(out)) return false;
                int[] at = new int[2];
                card.getLocationInWindow(at);
                out.set(at[0], at[1], at[0] + card.getWidth(), at[1] + card.getHeight());
                return true;
            }
        return false;
    }

    @NonNull private final OverviewLook mLook;
    @NonNull private final Listener mListener;
    @NonNull private final ScrollView mScroll;
    @NonNull private final LinearLayout mColumn;
    /** Home's row, over the scrolling rows. */
    @NonNull private final LinearLayout mPinned;
    /** The glass sheet: the header, then the rows' scroller. */
    @NonNull private final LinearLayout mSheet;
    /** A row's corner and a card's, px: concentric with the sheet's ({@link ConcentricCorner}). */
    private final float mRowCorner;
    private final float mCardCorner;
    @NonNull private final List<RowViews> mRows = new ArrayList<>();
    @Nullable private StackOverviewModel mModel;
    @NonNull private List<SavedCard> mSaved = new ArrayList<>();
    private final int mGutter;
    private boolean mScrolledToFront;
    /** The row in front, scrolled into the room on opening; -1 for none. */
    private int mFrontRow = -1;
    /** A finger touched the sheet or a key moved its selection: the scroll is the user's from then on. */
    private boolean mTouched;
    // The card a key has selected: its row and place in the row's nav list; -1 for none yet.
    private int mSelRow = -1;
    private int mSelCol = -1;
    @NonNull private int[] mSizes = new int[0];
    @NonNull private final int[] mStepped = new int[2];

    // The held card: the view the finger holds, the card it dims, and whether it carries a whole window.
    @Nullable private View mHeld;
    @Nullable private View mHeldItem;
    private long mHeldId = TilingStack.NO_PANE;
    private boolean mHeldWhole;
    @Nullable private View mGhost;
    private float mGrabX;
    private float mGrabY;
    private int mTargetRow = -1;
    private long mTargetCard = TilingStack.NO_PANE;
    @NonNull private OverviewDropPolicy.StackDrop.Type mTargetType = OverviewDropPolicy.StackDrop.Type.NONE;
    @NonNull private final int[] mAt = new int[2];
    // A touch on a card before its hold: where it went down, and the hold waiting for it.
    @Nullable private View mPressed;
    private long mPressedId = TilingStack.NO_PANE;
    private boolean mPressedWhole;
    /** The pane the last touch on a window's split went down on: its tap focuses that pane. */
    private long mTapPane = TilingStack.NO_PANE;
    private float mDownX;
    private float mDownY;
    private final int mTouchSlop;
    @NonNull private final Runnable mHold = this::holdPressed;
    // Scrolling while the held card's finger is near an edge: one step a tick, scroll only.
    private float mFingerX;
    private float mFingerY;
    private boolean mEdgePosted;
    @NonNull private final Runnable mEdgeScroll = this::edgeScroll;
    private final float mEdgeBand;
    private final float mEdgeStep;

    // The header's glyphs for the places not placed, and the one a finger is carrying.
    @NonNull private final LinearLayout mGlyphs;
    /** The wake lock's sign beside the title, for one that no pane on the rows holds. */
    private ImageView mAwake;
    private long mAwakePane = TilingStack.NO_PANE;
    /** The Edit pill, which the trash stands in for while a card is held. */
    @Nullable private View mEdit;
    /** Where a held card is let go to close it; shown only while one is held. */
    @Nullable private android.widget.ImageView mTrash;
    @Nullable private GradientDrawable mTrashFace;
    /** The held card's finger is over the trash. */
    private boolean mOverTrash;
    @NonNull private List<PlaceGlyphs.Kind> mGlyphKinds = new ArrayList<>();
    /** The place a finger is on, or carries; null for none. */
    @Nullable private Carried mCarried;
    private boolean mCarrying;
    /** The row the carried place would land by; -1 for none. */
    private int mCarryRow = -1;
    /** Where it would stand: a Workspace's or the Display place's number, or a Home page's index. */
    private int mCarryTo;
    /** The line marking where the carried place would stand; in this screen while one is carried. */
    @Nullable private View mDropLine;

    /** A place a finger carries: a header glyph's, a Home page or a Workspace. */
    private static final class Carried {
        /** The place a header glyph adds; null for one that stands already. */
        @Nullable final PlaceGlyphs.Kind glyph;
        /** A Home page's index; -1 for the others. */
        final int page;
        /** A Workspace's row; -1 for the others. */
        final int row;
        /** What takes the touch. */
        @NonNull final View source;
        /** What dims while its copy is under the finger. */
        @NonNull final View shown;
        /** Whether it can be carried; the only one of its kind has nowhere to go. */
        final boolean lifts;

        Carried(@Nullable PlaceGlyphs.Kind glyph, int page, int row, @NonNull View source, @NonNull View shown,
                boolean lifts) {
            this.glyph = glyph;
            this.page = page;
            this.row = row;
            this.source = source;
            this.shown = shown;
            this.lifts = lifts;
        }
    }

    StackOverviewView(@NonNull Context context, @NonNull OverviewLook look, @NonNull Listener listener) {
        super(context);
        mLook = look;
        mListener = listener;
        mGutter = res(R.dimen.overview_gutter);
        mTouchSlop = ViewConfiguration.get(context).getScaledTouchSlop();
        float density = getResources().getDisplayMetrics().density;
        mEdgeBand = EDGE_BAND_DP * density;
        mEdgeStep = EDGE_STEP_DP * density;
        setClickable(true);
        // A tap on the room around the sheet (the sheet itself is clickable and spends its own) closes.
        setOnClickListener(v -> mListener.onDismiss());
        setFocusable(true);
        setFocusableInTouchMode(true);
        setContentDescription(context.getString(R.string.overview_title));
        mGlyphs = new LinearLayout(context);
        mGlyphs.setOrientation(LinearLayout.HORIZONTAL);
        mGlyphs.setGravity(Gravity.CENTER_VERTICAL);

        // The sheet stands on the bottom: the free room is above it, the rows toward the thumb.
        mSheet = new LinearLayout(context);
        mSheet.setOrientation(LinearLayout.VERTICAL);
        mSheet.setClickable(true);
        // The Look's Corners, as the other sheets wear them; with none handed, the sheet's own.
        final float corner = look.cornerRadiusPx >= 0f ? look.cornerRadiusPx
            : resF(R.dimen.overview_stack_sheet_corner);
        // Rows stand a row padding inside the sheet and cards a row padding inside their row: each
        // corner is the one around it less that gap, so the arcs share a centre.
        float inset = res(R.dimen.overview_stack_row_padding);
        mRowCorner = ConcentricCorner.radiusPx(corner, inset, Float.MAX_VALUE, density);
        mCardCorner = ConcentricCorner.radiusPx(mRowCorner, inset, Float.MAX_VALUE, density);
        mSheet.setBackground(look.ground);
        mSheet.setOutlineProvider(new android.view.ViewOutlineProvider() {
            @Override public void getOutline(View view, android.graphics.Outline outline) {
                outline.setRoundRect(0, 0, view.getWidth(), view.getHeight(), corner);
            }
        });
        mSheet.setClipToOutline(true);
        // The glass is cut for the sheet where it stands, once it has a size: after the pass, and
        // before the frame it ends in draws, so none shows the sheet without it.
        mSheet.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> {
            if (look.glass == null || mCuttingGlass || (r - l == or - ol && b - t == ob - ot && t == ot)) return;
            mCuttingGlass = true;
            com.termux.app.window.FirstLayout.beforeNextDraw(mSheet, () -> {
                mCuttingGlass = false;
                Drawable glass = look.glass.glass(corner, mSheet);
                if (glass != null) mSheet.setBackground(glass);
            });
        });
        mSheet.addView(buildHeader(), new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT));

        // Home's row stands pinned over the scrolling Workspaces: with the keyboard up the room is
        // short and the front Workspace scrolled into it pushed Home out of sight (round 4).
        mPinned = new LinearLayout(context);
        mPinned.setOrientation(LinearLayout.VERTICAL);
        mSheet.addView(mPinned, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT));

        mScroll = new ScrollView(context);
        mScroll.setVerticalScrollBarEnabled(false);
        mScroll.setOverScrollMode(OVER_SCROLL_NEVER);
        mColumn = new LinearLayout(context);
        mColumn.setOrientation(LinearLayout.VERTICAL);
        mScroll.addView(mColumn, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT));
        mSheet.addView(mScroll, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT));
        addView(mSheet, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM));
        pad(Insets.NONE);
        // Clear the system bars on every side, and the camera by the cutout settings: Automatic its
        // reported cutout and the room around it, Custom that room even where none is reported.
        ViewCompat.setOnApplyWindowInsetsListener(this, (v, insets) -> {
            Insets bars = insets.getInsets(WindowInsetsCompat.Type.systemBars());
            Insets cut = insets.getInsets(WindowInsetsCompat.Type.displayCutout());
            pad(Insets.of(Math.max(bars.left, mListener.cutoutClearPx(cut.left)),
                Math.max(bars.top, mListener.cutoutClearPx(cut.top)),
                Math.max(bars.right, mListener.cutoutClearPx(cut.right)),
                Math.max(bars.bottom, cut.bottom)));
            return insets;
        });
    }

    /** How near an edge a held card's finger scrolls, and how far a frame at most. */
    static final float EDGE_BAND_DP = 48f;
    static final float EDGE_STEP_DP = 14f;
    /** One scroll step a frame's time apart: a plain post, not a frame hook (those are the pipeline's). */
    static final long EDGE_TICK_MS = 16L;

    /** The sheet's glass is cut before the next draw. */
    private boolean mCuttingGlass;

    @Override protected void onDetachedFromWindow() {
        super.onDetachedFromWindow();
        com.termux.app.chrome.UnderGlass.gone(this);
    }

    @Override protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        com.termux.app.chrome.UnderGlass.over(this);
        // Added after the window's insets went out: read as they stand. Asking for them again
        // would hand them to the whole window, a pass over every surface in the sheet's first frame.
        WindowInsetsCompat insets = ViewCompat.getRootWindowInsets(this);
        if (insets != null) ViewCompat.dispatchApplyWindowInsets(this, insets);
        else ViewCompat.requestApplyInsets(this);
    }

    /** The sheet comes up from the bar's side, as {@code motion} brings a glass card in; null puts it there at once. */
    void arrive(@Nullable com.termux.app.chrome.GlassMotion motion) {
        if (motion == null) return;
        // Its size is known once it is laid out; until then nothing of it shows.
        mSheet.setAlpha(0f);
        com.termux.app.window.FirstLayout.beforeNextDraw(mSheet, () -> {
            if (mLeaving) return;
            standOnBar();
            com.termux.app.chrome.GlassMotionPlayer.enter(mSheet, motion, null);
        });
    }

    /** Whether the sheet is on its way out: no touch of it counts any more. */
    private boolean mLeaving;

    /**
     * The sheet goes as {@code motion} takes a glass card out, then this screen leaves its parent;
     * null at once.
     *
     * @return whether it plays that motion: false where the screen is gone already
     */
    boolean leave(@Nullable com.termux.app.chrome.GlassMotion motion) {
        mLeaving = true;
        clearFocus();
        setFocusable(false);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
        // Out of sight already (a Home press faded it with the rest): nothing to play.
        if (motion == null || getAlpha() <= 0f || !isAttachedToWindow() || !isLaidOut()) {
            removeFromParent();
            return false;
        }
        standOnBar();
        com.termux.app.chrome.GlassMotionPlayer.exit(mSheet, motion, this::removeFromParent);
        return true;
    }

    private void removeFromParent() {
        if (getParent() instanceof ViewGroup) ((ViewGroup) getParent()).removeView(this);
    }

    /** The sheet grows from, and shrinks to, the edge it stands on. */
    private void standOnBar() {
        mSheet.setPivotX(mSheet.getWidth() / 2f);
        mSheet.setPivotY(mSheet.getHeight());
    }

    /** Every card of one pane wears the pane's picture as it is now; a window of several keeps its split. */
    void refreshPictures() {
        for (RowViews views : mRows) {
            for (int c = 0; c < views.faces.size(); c++) {
                StackOverviewModel.Card card = views.models.get(c);
                if (card.paneId >= 0L && (card.window == null || card.window.ids.length < 2))
                    views.faces.get(c).setPicture(mListener.picture(card.paneId));
            }
        }
    }

    /** What the control bar takes of the screen's edges (left, right, bottom); the sheet stands clear. */
    @NonNull private final android.graphics.Rect mBarRoom = new android.graphics.Rect();
    @NonNull private Insets mInsets = Insets.NONE;

    /** The control bar's room on each edge ({@code room}'s left, right and bottom): the sheet stands clear. */
    void setBarRoom(@NonNull android.graphics.Rect room) {
        if (mBarRoom.equals(room)) return;
        mBarRoom.set(room);
        pad(mInsets);
        // Opened as the keyboard rose, the room shrank after the front row was scrolled into it:
        // it is scrolled in again for the new room until a finger takes the scroll.
        if (mScrolledToFront && !mTouched && mFrontRow >= 0) post(() -> {
            if (!mTouched && mFrontRow >= 0) showRow(mFrontRow);
        });
    }

    @Override public boolean dispatchTouchEvent(@NonNull android.view.MotionEvent event) {
        // On its way out the screen under it takes the touches.
        if (mLeaving) return false;
        if (event.getActionMasked() == android.view.MotionEvent.ACTION_DOWN) mTouched = true;
        return super.dispatchTouchEvent(event);
    }

    /**
     * The sheet's margins for {@code insets} (clear of the bars and the camera, with room above it,
     * and clear of the control bar) and the rows' padding inside it, each set only when it changed.
     */
    private void pad(@NonNull Insets insets) {
        mInsets = insets;
        int margin = res(R.dimen.overview_stack_sheet_margin);
        LayoutParams params = (LayoutParams) mSheet.getLayoutParams();
        int l = Math.max(insets.left, mBarRoom.left) + margin;
        int t = insets.top + res(R.dimen.overview_stack_sheet_top_room);
        int r = Math.max(insets.right, mBarRoom.right) + margin;
        int b = Math.max(insets.bottom, mBarRoom.bottom) + margin;
        if (params.leftMargin != l || params.topMargin != t || params.rightMargin != r
                || params.bottomMargin != b) {
            params.setMargins(l, t, r, b);
            mSheet.setLayoutParams(params);
        }
        int inner = res(R.dimen.overview_stack_row_padding);
        if (mColumn.getPaddingLeft() != inner || mColumn.getPaddingBottom() != inner) {
            mColumn.setPadding(inner, 0, inner, inner);
        }
        if (mPinned.getPaddingLeft() != inner) mPinned.setPadding(inner, 0, inner, 0);
    }

    /** The sheet's top: "Overview" and the Edit pill, as the prototype has them. */
    @NonNull
    private View buildHeader() {
        Context context = getContext();
        LinearLayout header = new LinearLayout(context);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        int pad = res(R.dimen.overview_stack_row_padding);
        header.setPadding(mGutter + pad, mGutter, mGutter, pad);
        // The wake lock, when no pane on the rows holds it: its pane closed, or the notification took it.
        // Before the title, as each row's glyph is, so that the title alone gives way in a narrow header.
        mAwake = new ImageView(context);
        mAwake.setImageResource(R.drawable.ic_ms_local_cafe);
        mAwake.setColorFilter(mLook.onSurfaceVariant);
        mAwake.setContentDescription(context.getString(R.string.overview_stack_awake));
        mAwake.setVisibility(GONE);
        int cup = Math.round(resF(R.dimen.overview_label_text) * 1.2f);
        LinearLayout.LayoutParams cupParams = new LinearLayout.LayoutParams(cup, cup);
        cupParams.setMarginEnd(res(R.dimen.overview_glyph_gap));
        header.addView(mAwake, cupParams);
        TextView title = new TextView(context);
        title.setText(R.string.overview_title);
        title.setAllCaps(true);
        title.setLetterSpacing(0.12f);
        title.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        title.setTextColor(mLook.onSurfaceVariant);
        title.setTextSize(TypedValue.COMPLEX_UNIT_PX, resF(R.dimen.overview_label_text));
        title.setSingleLine(true);
        title.setEllipsize(android.text.TextUtils.TruncateAt.END);
        title.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        LinearLayout.LayoutParams titleParams = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        titleParams.setMarginEnd(res(R.dimen.overview_glyph_gap));
        header.addView(title, titleParams);
        // The places not placed yet, beside Edit: each glyph is dragged to a row, or tapped.
        header.addView(mGlyphs, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
            res(R.dimen.overview_stack_edit_height)));
        mEdit = buildEditButton();
        header.addView(mEdit, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
            res(R.dimen.overview_stack_edit_height)));
        // While a card is held the trash stands where the glyphs and Edit were: the header stays
        // put as the rows scroll, a short way up from any card.
        mTrash = buildTrash();
        header.addView(mTrash, new LinearLayout.LayoutParams(
            res(R.dimen.overview_stack_edit_height) * 2, res(R.dimen.overview_stack_edit_height)));
        return header;
    }

    // ---- applying the model ----------------------------------------------------------------------

    /** Shows {@code model}'s rows, then the Saved row; a drag under way ends first. */
    void apply(@NonNull StackOverviewModel model) {
        cancelDrag();
        mModel = model;
        rebuild();
    }

    /** The wake lock is {@code held}, asked for by pane {@code pane}: that pane's card shows it, else the header. */
    void setWakeLock(boolean held, long pane) {
        mAwakePane = held ? pane : TilingStack.NO_PANE;
        boolean onCard = false;
        for (int r = 0; r < mRows.size(); r++) {
            RowViews views = mRows.get(r);
            String label = rowLabel(getContext(), mModel.rows().get(r));
            for (int c = 0; c < views.faces.size(); c++) {
                onCard |= showAwake(views.faces.get(c), views.cards.get(c), views.models.get(c), label);
            }
        }
        mAwake.setVisibility(held && !onCard ? VISIBLE : GONE);
    }

    /** Dresses one card, and what a screen reader says of it, for the wake lock; whether its pane holds it. */
    private boolean showAwake(@NonNull WindowCard tile, @Nullable View item,
                              @NonNull StackOverviewModel.Card card, @NonNull String rowLabel) {
        boolean awake = mAwakePane != TilingStack.NO_PANE && card.holds(mAwakePane);
        tile.setAwake(awake ? mAwakePane : TilingStack.NO_PANE);
        if (item == null) return awake;
        Context context = getContext();
        String label = context.getString(R.string.overview_stack_card, cardName(context, card), rowLabel);
        item.setContentDescription(awake ? label + ", " + context.getString(R.string.overview_stack_awake) : label);
        return awake;
    }

    /** The saved Workspaces arrived (#431), or changed. */
    void setSaved(@NonNull List<SavedCard> saved) {
        if (SavedCard.alike(saved, mSaved)) return;
        mSaved = new ArrayList<>(saved);
        if (mModel != null) rebuild();
    }

    private void rebuild() {
        StackOverviewModel model = mModel;
        if (model == null) return;
        int homeAcross = homeScroll();
        mColumn.removeAllViews();
        mPinned.removeAllViews();
        mRows.clear();
        mSelRow = -1;
        mSelCol = -1;
        int gap = res(R.dimen.overview_row_gap);
        // Each line as the stack stands (PlaceMap): one place a line, but Beside Home, where Home
        // and Workspace 1 share one, side by side in one scrolling line.
        boolean[] shared = new boolean[model.rows().size()];
        for (List<Integer> line : model.lines()) {
            if (line.size() > 1) for (int r : line) shared[r] = true;
        }
        for (int r = 0; r < model.rows().size(); r++) mRows.add(buildRow(model, r, shared[r]));
        boolean[] placed = new boolean[mRows.size()];
        for (List<Integer> line : model.lines()) {
            boolean pinned = false;
            for (int r : line) pinned |= model.rows().get(r).isHome();
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            params.bottomMargin = gap;
            View lineView;
            if (line.size() == 1) {
                lineView = mRows.get(line.get(0)).block;
            } else {
                lineView = buildSharedLine(line);
            }
            for (int r : line) placed[r] = true;
            (pinned ? mPinned : mColumn).addView(lineView, params);
        }
        for (int r = 0; r < mRows.size(); r++) {
            if (placed[r]) continue;
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            params.bottomMargin = gap;
            (model.rows().get(r).isHome() ? mPinned : mColumn).addView(mRows.get(r).block, params);
        }
        if (homeAcross > 0) scrollHomeTo(homeAcross);
        mColumn.addView(buildSavedRow(), new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        mSizes = new int[mRows.size()];
        for (int r = 0; r < mSizes.length; r++) mSizes[r] = mRows.get(r).nav.size();
        mFrontRow = model.frontRow();
        if (!mScrolledToFront) {
            mScrolledToFront = true;
            int front = mFrontRow;
            if (front >= 0) post(() -> showRow(front));
        }
    }

    /** How far Home's row is scrolled across; 0 for no such row. */
    private int homeScroll() {
        for (RowViews views : mRows) {
            if (!views.pages.isEmpty() && views.scroller != null) return views.scroller.getScrollX();
        }
        return 0;
    }

    /** Home's row, built again, stands scrolled as it was: a page moved or removed stays in sight. */
    private void scrollHomeTo(int x) {
        for (RowViews views : mRows) {
            HorizontalScrollView scroller = views.scroller;
            if (views.pages.isEmpty() || scroller == null) continue;
            scroller.addOnLayoutChangeListener(new OnLayoutChangeListener() {
                @Override public void onLayoutChange(View v, int l, int t, int r, int b, int ol, int ot, int or, int ob) {
                    v.removeOnLayoutChangeListener(this);
                    v.scrollTo(x, 0);
                }
            });
        }
    }

    /**
     * A key while Overview is up: Esc closes it, Enter opens the selected card, the arrows and Tab
     * move the selection (the first key selects the card in front). False for a key that is not
     * Overview's (Back, a modifier, a chord for the key bindings), which goes on.
     */
    boolean handleKey(int keyCode, boolean shift, boolean ctrl, boolean alt, boolean meta) {
        OverviewKeys.Action action = OverviewKeys.decide(keyCode, shift, ctrl, alt, meta);
        // A key that moves the selection takes the scroll as a touch does; a swallowed one (an
        // on-screen keyboard's letter) moves nothing.
        if (action != OverviewKeys.Action.PASS && action != OverviewKeys.Action.SWALLOW) mTouched = true;
        switch (action) {
            case PASS: return false;
            case SWALLOW: return true;
            case CLOSE: mListener.onDismiss(); return true;
            case OPEN:
                if (mSelRow < 0) selectFront();
                activateSelected();
                return true;
            default:
                if (mSelRow < 0) {
                    selectFront();
                } else if (OverviewKeys.step(mSizes, mSelRow, mSelCol, action, mStepped)) {
                    select(mStepped[0], mStepped[1]);
                }
                return true;
        }
    }

    /** Selects the card in front, else the first card there is. */
    private void selectFront() {
        for (int r = 0; r < mRows.size(); r++) {
            if (mRows.get(r).frontNav >= 0) {
                select(r, mRows.get(r).frontNav);
                return;
            }
        }
        for (int r = 0; r < mRows.size(); r++) {
            if (!mRows.get(r).nav.isEmpty()) {
                select(r, 0);
                return;
            }
        }
    }

    /** Rings the card at ({@code row}, {@code col}) and brings it into sight; the old one is put out. */
    private void select(int row, int col) {
        if (row == mSelRow && col == mSelCol) return;
        ringSelected(false);
        mSelRow = row;
        mSelCol = col;
        ringSelected(true);
        View card = selected();
        if (card != null) {
            android.graphics.Rect rect = new android.graphics.Rect(0, 0, card.getWidth(), card.getHeight());
            card.requestRectangleOnScreen(rect, false);
        }
    }

    @Nullable
    private View selected() {
        if (mSelRow < 0 || mSelRow >= mRows.size()) return null;
        List<View> nav = mRows.get(mSelRow).nav;
        return mSelCol >= 0 && mSelCol < nav.size() ? nav.get(mSelCol) : null;
    }

    /** The selection's ring: the accent stroke the card in front wears, laid over the card as a foreground. */
    private void ringSelected(boolean on) {
        View card = selected();
        if (card == null) return;
        if (!on) {
            card.setForeground(null);
            return;
        }
        GradientDrawable ring = new GradientDrawable();
        ring.setCornerRadius(mCardCorner);
        ring.setStroke(res(R.dimen.overview_ring), mLook.accent);
        card.setForeground(ring);
    }

    /** Opens the selected card as its tap does. */
    private void activateSelected() {
        View card = selected();
        if (card == null) return;
        if (!card.performClick() && card instanceof ViewGroup && ((ViewGroup) card).getChildCount() > 0) {
            ((ViewGroup) card).getChildAt(0).performClick();
        }
    }

    @Override public boolean onKeyDown(int keyCode, KeyEvent event) {
        // The sheet holds the focus, so a hardware keyboard's keys reach it, not the terminal behind.
        if (handleKey(keyCode, event.isShiftPressed(), event.isCtrlPressed(), event.isAltPressed(),
                event.isMetaPressed())) return true;
        return super.onKeyDown(keyCode, event);
    }

    /** Scrolls so row {@code index} stands at the bottom of the room, when the rows overflow it. */
    private void showRow(int index) {
        if (index >= mRows.size()) return;
        View block = lineOf(mRows.get(index).block);
        // Home's row is pinned in sight: nothing to scroll to.
        if (block.getParent() != mColumn) return;
        // Its top where the room is shorter than the row (sideways), never past it.
        int y = Math.min(block.getTop(), block.getBottom() + mColumn.getPaddingBottom() - mScroll.getHeight());
        int[] tops = new int[mRows.size()];
        for (int i = 0; i < tops.length; i++) {
            View other = lineOf(mRows.get(i).block);
            tops[i] = other.getParent() == mColumn ? other.getTop() : Integer.MAX_VALUE;
        }
        int max = Math.max(0, mColumn.getHeight() - mScroll.getHeight());
        mScroll.scrollTo(0, snapToRow(Math.max(0, y), tops, max));
    }

    /** The view standing in the column for {@code block}: its shared line, else the block itself. */
    @NonNull
    private View lineOf(@NonNull View block) {
        View view = block;
        while (view.getParent() instanceof View && view.getParent() != mColumn && view.getParent() != mPinned) {
            view = (View) view.getParent();
        }
        return view;
    }

    /**
     * Rows {@code line} side by side in one scrolling line (Beside Home: Home's pages, then
     * Workspace 1's windows), each its own rounded place with its title strip; the line's scroller is
     * each one's for a drag's edge scroll.
     */
    @NonNull
    private View buildSharedLine(@NonNull List<Integer> line) {
        Context context = getContext();
        HorizontalScrollView scroller = new HorizontalScrollView(context);
        scroller.setHorizontalScrollBarEnabled(false);
        scroller.setOverScrollMode(OVER_SCROLL_NEVER);
        LinearLayout places = new LinearLayout(context);
        places.setOrientation(LinearLayout.HORIZONTAL);
        int gap = res(R.dimen.overview_row_gap);
        for (int i = 0; i < line.size(); i++) {
            RowViews views = mRows.get(line.get(i));
            views.scroller = scroller;
            // As tall as each other: an empty place beside Home is a whole one.
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.MATCH_PARENT);
            if (i > 0) params.setMarginStart(gap);
            places.addView(views.block, params);
        }
        scroller.addView(places);
        return scroller;
    }

    /**
     * {@code y} moved down to the next row's top when that is within {@code max}, so the room's top
     * edge never cuts a row in half when a row boundary is as good; unchanged at {@code max} (the
     * rows end there) or when {@code y} already stands on a boundary. Showing less above only shows
     * more below, so the row {@code y} was chosen for stays in sight.
     */
    static int snapToRow(int y, @NonNull int[] rowTops, int max) {
        int best = Integer.MAX_VALUE;
        for (int top : rowTops) {
            if (top >= y && top < best) best = top;
        }
        return best != Integer.MAX_VALUE && best <= max ? best : y;
    }

    @NonNull
    private RowViews buildRow(@NonNull StackOverviewModel model, int index, boolean shared) {
        Context context = getContext();
        StackOverviewModel.Row row = model.rows().get(index);
        // The place's rounded block: a thin title strip along its top (as a pane's titlebar), its
        // cards under it, one for each of its windows (Home: the AI page and Home's pages first).
        LinearLayout block = new LinearLayout(context);
        block.setOrientation(LinearLayout.VERTICAL);
        RowViews views = new RowViews(block);
        views.face = rowFace(row.front);
        block.setBackground(views.face);
        block.setClipToOutline(true);
        int pad = res(R.dimen.overview_stack_row_padding);
        String label = rowLabel(context, row);
        // A Workspace's row, and the Display place's, is held for its menu; the finger going on carries it.
        boolean held = !row.waiting && !row.isHome();
        boolean offersHome = held && mListener.offersHome(row.place);
        Carried carried = held ? new Carried(null, -1, index, block, block, movable(model) > 1) : null;
        if (!row.waiting) {
            // The whole row goes to its place (round 3: only its label did); its cards keep their own.
            block.setClickable(true);
            block.setFocusable(true);
            block.setContentDescription(context.getString(R.string.overview_stack_go_to, label));
            block.setOnClickListener(v -> mListener.onPlace(row.place));
            block.setOnTouchListener((v, event) -> onPlaceTouch(v, carried, event) || touchedRow(row.place, event));
            if (held) {
                block.setOnLongClickListener(v -> {
                    holdPlace(v);
                    mListener.onWorkspaceHeld(row.place, v);
                    return true;
                });
                addMoves(block, row.place.workspaceNumber(), movable(model));
            }
            if (held && !row.display) {
                ViewCompat.addAccessibilityAction(block,
                    context.getString(pageActionLabel(PageCardMenuPolicy.Action.RENAME)),
                    (AccessibilityViewCommand) (v, arguments) -> {
                        mListener.onRenameWorkspace(row.place);
                        return true;
                    });
                ViewCompat.addAccessibilityAction(block, context.getString(R.string.overview_stack_close),
                    (AccessibilityViewCommand) (v, arguments) -> {
                        mListener.onCloseWorkspace(row.place);
                        return true;
                    });
            }
            if (row.display) {
                ViewCompat.addAccessibilityAction(block,
                    context.getString(pageActionLabel(PageCardMenuPolicy.Action.REMOVE)),
                    (AccessibilityViewCommand) (v, arguments) -> {
                        mListener.onRemoveDisplayPlace();
                        return true;
                    });
            }
            if (offersHome) {
                ViewCompat.addAccessibilityAction(block,
                    context.getString(pageActionLabel(PageCardMenuPolicy.Action.SET_HOME)),
                    (AccessibilityViewCommand) (v, arguments) -> {
                        mListener.onSetHome(row.place);
                        return true;
                    });
            }
        } else {
            block.setContentDescription(label);
        }
        block.addView(buildTitleStrip(row), new LinearLayout.LayoutParams(
            shared ? ViewGroup.LayoutParams.MATCH_PARENT : ViewGroup.LayoutParams.MATCH_PARENT, dp(TITLE_STRIP_DP)));

        LinearLayout cards = new LinearLayout(context);
        cards.setOrientation(LinearLayout.HORIZONTAL);
        cards.setPadding(pad, pad, pad - res(R.dimen.overview_card_gap), pad);
        int gap = res(R.dimen.overview_card_gap);
        // Home's row: the AI page, a card per Home page (a tap goes to it), then Home's Floats.
        if (row.isHome() && model.aiPage()) {
            View item = buildAiCard(model.aiFront());
            if (model.aiFront()) views.frontNav = views.nav.size();
            views.nav.add(item);
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                res(R.dimen.overview_stack_card_width), ViewGroup.LayoutParams.WRAP_CONTENT);
            params.setMarginEnd(gap);
            cards.addView(item, params);
        }
        for (int page = 0; page < row.homePages; page++) {
            boolean pageFront = row.front && !model.aiFront() && row.place.homePage() == page;
            View item = buildPageCard(page, row.homePages, pageFront,
                page < row.pageNames.size() ? row.pageNames.get(page) : null);
            if (pageFront) views.frontNav = views.nav.size();
            views.nav.add(item);
            views.pages.add(item);
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                res(R.dimen.overview_stack_card_width), ViewGroup.LayoutParams.WRAP_CONTENT);
            params.setMarginEnd(gap);
            cards.addView(item, params);
        }
        if (row.homePages > 0) {
            views.addPage = buildAddPageCard();
            views.nav.add(views.addPage);
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                res(R.dimen.overview_stack_card_width), res(R.dimen.overview_stack_picture_height));
            params.setMarginEnd(gap);
            cards.addView(views.addPage, params);
        }
        for (StackOverviewModel.Card card : row.cards) {
            View item = buildCard(model, row, label, card, views);
            if (card.front) views.frontNav = views.nav.size();
            views.nav.add(item);
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                res(R.dimen.overview_stack_card_width), ViewGroup.LayoutParams.WRAP_CONTENT);
            params.setMarginEnd(gap);
            cards.addView(item, params);
        }
        if (row.waiting) {
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, res(R.dimen.overview_stack_picture_height));
            params.setMarginEnd(gap);
            cards.addView(buildDropHere(), params);
        }
        if (!row.waiting) {
            cards.setOnClickListener(v -> mListener.onPlace(row.place));
            cards.setOnTouchListener((v, event) -> onPlaceTouch(v, carried, event) || touchedRow(row.place, event));
            // The whole row takes the hold, its room beside the cards too (else it reads as a tap).
            if (held) {
                cards.setOnLongClickListener(v -> {
                    holdPlace(v);
                    mListener.onWorkspaceHeld(row.place, block);
                    return true;
                });
            }
            cards.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        }
        if (shared) {
            // Its line scrolls the places together: the cards stand in the block as they are.
            // One with no cards (an empty Display) is still wide enough for its name.
            block.setMinimumWidth(res(R.dimen.overview_stack_card_width) * 3 / 2);
            block.addView(cards, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        } else {
            HorizontalScrollView scroller = new HorizontalScrollView(context);
            scroller.setHorizontalScrollBarEnabled(false);
            scroller.setOverScrollMode(OVER_SCROLL_NEVER);
            // The room beside the cards is the row's too: the scroller would eat its tap.
            if (!row.waiting) scroller.setFillViewport(true);
            scroller.addView(cards);
            block.addView(scroller, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
            views.scroller = scroller;
        }
        return views;
    }

    /** The saved Workspaces row's left column, as wide as a place's word. */
    private static final float SIDE_DP = 76f;

    /** The thin strip along a place's top that says what it is, as a pane's titlebar does. */
    static final float TITLE_STRIP_DP = 26f;

    private int dp(float value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    /**
     * A place's title strip: Home's glyph and word; a Workspace's number, the glyph of its window in
     * focus and its name when it has one; the Display place's glyph and name. Not read on its own:
     * the row says where it goes.
     */
    @NonNull
    private View buildTitleStrip(@NonNull StackOverviewModel.Row row) {
        Context context = getContext();
        LinearLayout head = new LinearLayout(context);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setGravity(Gravity.CENTER_VERTICAL);
        head.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
        int pad = res(R.dimen.overview_stack_row_padding);
        head.setPadding(pad, 0, pad, 0);
        GradientDrawable strip = new GradientDrawable();
        strip.setColor((mLook.onSurface & 0x00FFFFFF) | 0x12000000);
        head.setBackground(strip);
        int ink = row.front ? mLook.accent : mLook.onSurface;
        float text = resF(R.dimen.overview_label_text) * 0.9f;
        if (!row.isHome() && !row.display) {
            TextView number = new TextView(context);
            number.setText(String.valueOf(row.shownNumber));
            number.setTextColor(ink);
            number.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
            number.setTextSize(TypedValue.COMPLEX_UNIT_PX, text);
            number.setSingleLine(true);
            LinearLayout.LayoutParams numberParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            numberParams.setMarginEnd(dp(6f));
            head.addView(number, numberParams);
        }
        int glyphRes = row.isHome() ? R.drawable.ic_ms_home
            : row.display ? R.drawable.ic_ms_desktop_windows
            : row.frontKind != null ? kindIcon(row.frontKind) : 0;
        if (glyphRes != 0) {
            ImageView glyph = new ImageView(context);
            glyph.setImageResource(glyphRes);
            glyph.setColorFilter(ink);
            int size = dp(14f);
            LinearLayout.LayoutParams glyphParams = new LinearLayout.LayoutParams(size, size);
            glyphParams.setMarginEnd(dp(6f));
            head.addView(glyph, glyphParams);
        }
        String words = row.isHome() ? context.getString(R.string.overview_stack_home)
            : row.display ? context.getString(R.string.display_place_name) : row.name;
        if (words != null) {
            TextView word = new TextView(context);
            word.setText(words);
            word.setTextColor(row.isHome() || row.display ? ink : mLook.onSurfaceVariant);
            if (row.isHome() || row.display) word.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
            word.setTextSize(TypedValue.COMPLEX_UNIT_PX, text);
            word.setSingleLine(true);
            // A long name keeps its start and its end ("Build … server"): review P3-4.
            word.setEllipsize(android.text.TextUtils.TruncateAt.MIDDLE);
            word.setMinWidth(0);
            head.addView(word, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        }
        return head;
    }

    /** A row's face: a pane of the ink on the sheet, ringed in the accent for the place in front. */
    @NonNull
    private Drawable rowFace(boolean front) {
        GradientDrawable face = new GradientDrawable();
        face.setCornerRadius(mRowCorner);
        face.setColor((mLook.onSurface & 0x00FFFFFF) | 0x14000000);
        if (front) face.setStroke(res(R.dimen.overview_ring), mLook.accent);
        return face;
    }

    @NonNull
    static String rowLabel(@NonNull Context context, @NonNull StackOverviewModel.Row row) {
        if (row.isHome()) return context.getString(R.string.overview_stack_home);
        if (row.waiting) return context.getString(R.string.overview_stack_new_workspace);
        if (row.display) return context.getString(R.string.display_place_name);
        int number = row.shownNumber;
        return row.name != null
            ? context.getString(R.string.overview_stack_workspace_named, number, row.name)
            : context.getString(R.string.overview_stack_workspace, number);
    }

    @NonNull
    private TextView buildTitle(@NonNull String text, boolean front) {
        TextView title = new TextView(getContext());
        title.setText(text);
        title.setTextColor(front ? mLook.accent : mLook.onSurfaceVariant);
        title.setTextSize(TypedValue.COMPLEX_UNIT_PX, resF(R.dimen.overview_label_text));
        title.setSingleLine(true);
        title.setEllipsize(android.text.TextUtils.TruncateAt.END);
        title.setMinWidth(0);
        title.setGravity(Gravity.CENTER_VERTICAL);
        return title;
    }

    /** The waiting row's body: a card-high slot saying a pane dragged here starts a Workspace. */
    @NonNull
    private View buildDropHere() {
        TextView slot = new TextView(getContext());
        slot.setText(R.string.overview_stack_drop_here);
        slot.setTextColor(mLook.onSurfaceVariant);
        slot.setTextSize(TypedValue.COMPLEX_UNIT_PX, resF(R.dimen.overview_label_text));
        slot.setGravity(Gravity.CENTER);
        slot.setPadding(mGutter, 0, mGutter, 0);
        GradientDrawable face = new GradientDrawable();
        face.setCornerRadius(mCardCorner);
        face.setStroke(res(R.dimen.overview_pane_stroke), mLook.onSurfaceVariant, resF(R.dimen.overview_card_gap),
            resF(R.dimen.overview_card_gap) / 2f);
        slot.setBackground(face);
        return slot;
    }

    @SuppressLint("ClickableViewAccessibility")
    @NonNull
    private View buildCard(@NonNull StackOverviewModel model, @NonNull StackOverviewModel.Row row,
                           @NonNull String rowLabel, @NonNull StackOverviewModel.Card card,
                           @Nullable RowViews into) {
        Context context = getContext();
        LinearLayout item = new LinearLayout(context);
        item.setOrientation(LinearLayout.VERTICAL);
        String name = cardName(context, card);
        if (into != null) {
            item.setClickable(true);
            item.setFocusable(true);
            item.setOnClickListener(v -> mListener.onCard(card.paneId));
            if (card.window == null) {
                // The hold is the touch's own (no long-click), so TalkBack never starts a drag.
                item.setTag(card.paneId);
                item.setOnTouchListener(this::onCardTouch);
            }
            // TalkBack cannot drag: each other place that takes windows is an action of its own. A
            // window's card moves the whole window, and only to a Workspace.
            for (int r = 0; r < model.rows().size(); r++) {
                StackOverviewModel.Row to = model.rows().get(r);
                if (to == row || !to.takesPanes || (card.window != null && to.place.isHome())) continue;
                final int target = r;
                ViewCompat.addAccessibilityAction(item,
                    context.getString(R.string.overview_stack_move_to, rowLabel(context, to)),
                    (AccessibilityViewCommand) (v, arguments) -> {
                        if (card.window != null) mListener.onDropWindow(card.paneId, target);
                        else mListener.onDrop(card.paneId, target, TilingStack.NO_PANE);
                        return true;
                    });
            }
            // What the trash does by a drag: a window's card closes the whole window.
            ViewCompat.addAccessibilityAction(item, context.getString(R.string.overview_stack_close),
                (AccessibilityViewCommand) (v, arguments) -> {
                    mListener.onTrash(card.paneId, card.window != null);
                    return true;
                });
        }

        // The tile: one pane card, as the Switcher's (its picture once it has one).
        WindowCard tile = new WindowCard(context, mLook.onSurface, mLook.accent, false);
        tile.setCornerRadius(mCardCorner);
        Drawable own = card.appId != null && card.kind == PaneKind.LINUX_APP
            ? mListener.appIcon(card.appId) : null;
        tile.bind(card.kind, own, name, card.facts, card.front);
        if (card.window != null) {
            // A window: a title bar to take the whole window by, over its panes as its split stands
            // (each pane taken on its own), or its one pane's picture.
            View bar = tile.setTitleBar(name);
            if (card.window.ids.length > 1) {
                tile.setShape(card.window, card.paneId);
            } else {
                tile.setPicture(mListener.picture(card.paneId));
                tile.setMarkShown(false);
            }
            if (into != null) {
                bar.setTag(new WholeWindow(card.paneId));
                bar.setOnTouchListener(this::onCardTouch);
                bar.setOnClickListener(v -> mListener.onCard(card.paneId));
                tile.setTag(card.paneId);
                tile.setOnTouchListener(this::onCardTouch);
                tile.setOnClickListener(v -> mListener.onCard(
                    mTapPane != TilingStack.NO_PANE ? mTapPane : card.paneId));
            }
        } else {
            tile.setPicture(mListener.picture(card.paneId));
            tile.setMarkShown(true);
        }
        item.addView(tile, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
            res(R.dimen.overview_stack_picture_height)));
        showAwake(tile, into == null ? null : item, card, rowLabel);
        if (into != null) {
            into.cards.add(item);
            into.faces.add(tile);
            into.models.add(card);
        }
        return item;
    }

    /**
     * One of Home's pages as a card of Home's row: Home's glyph and "Page N", schematic as a
     * pane's card is; a tap goes to that page. Lit when it is the page in front.
     */
    @NonNull
    private View buildAiCard(boolean front) {
        Context context = getContext();
        String name = context.getString(R.string.switcher_ai_page);
        View item = placeTile(R.drawable.ic_ms_auto_awesome, name, front);
        View tile = ((ViewGroup) item).getChildAt(0);
        tile.setContentDescription(name);
        tile.setOnClickListener(v -> mListener.onAiPage());
        // A hold offers Hide: the page turns off and its glyph goes back to the header.
        tile.setOnLongClickListener(v -> {
            mListener.onAiPageHeld(v);
            return true;
        });
        ViewCompat.addAccessibilityAction(tile, context.getString(R.string.overview_ai_page_hide),
            (AccessibilityViewCommand) (v, arguments) -> {
                mListener.onHideAiPage();
                return true;
            });
        return item;
    }

    /** A place's tile (a Home page's, the AI page's): its glyph over its name, card-high. */
    @NonNull
    private View placeTile(int glyphRes, @NonNull String name, boolean front) {
        Context context = getContext();
        LinearLayout tile = new LinearLayout(context);
        tile.setOrientation(LinearLayout.VERTICAL);
        tile.setGravity(Gravity.CENTER);
        int inset = res(R.dimen.overview_caption_gap);
        tile.setPadding(inset, inset, inset, inset);
        GradientDrawable face = new GradientDrawable();
        face.setCornerRadius(mCardCorner);
        face.setColor(OverviewLook.cardFace(mLook.onSurface));
        if (front) face.setStroke(res(R.dimen.overview_ring), mLook.accent);
        tile.setBackground(face);
        tile.setClickable(true);
        tile.setFocusable(true);
        int glyph = res(R.dimen.overview_stack_tile_icon);
        ImageView icon = new ImageView(context);
        icon.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        icon.setImageResource(glyphRes);
        icon.setColorFilter(front ? mLook.accent : mLook.onSurface);
        tile.addView(icon, new LinearLayout.LayoutParams(glyph, glyph));
        TextView label = new TextView(context);
        label.setText(name);
        label.setTextColor(front ? mLook.accent : mLook.onSurface);
        label.setTextSize(TypedValue.COMPLEX_UNIT_PX, resF(R.dimen.overview_label_text) * 0.9f);
        label.setSingleLine(true);
        label.setEllipsize(android.text.TextUtils.TruncateAt.END);
        label.setGravity(Gravity.CENTER_HORIZONTAL);
        label.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        LinearLayout.LayoutParams nameParams = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        nameParams.topMargin = inset;
        tile.addView(label, nameParams);
        LinearLayout item = new LinearLayout(context);
        item.setOrientation(LinearLayout.VERTICAL);
        item.addView(tile, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
            res(R.dimen.overview_stack_picture_height)));
        return item;
    }

    @SuppressLint("ClickableViewAccessibility")
    @NonNull
    private View buildPageCard(int page, int pages, boolean front, @Nullable String own) {
        Context context = getContext();
        String name = pageName(page, own);
        View item = placeTile(R.drawable.ic_ms_home, name, front);
        View tile = ((ViewGroup) item).getChildAt(0);
        tile.setContentDescription(context.getString(R.string.overview_stack_card, name,
            context.getString(R.string.overview_stack_home)));
        tile.setOnClickListener(v -> mListener.onPlace(Place.home(page)));
        // Held, it opens its menu; the finger going on carries it to another place among Home's pages.
        Carried carried = new Carried(null, page, -1, tile, item, pages > 1);
        tile.setOnTouchListener((v, event) -> onPlaceTouch(v, carried, event));
        tile.setOnLongClickListener(v -> {
            holdPlace(v);
            mListener.onPageHeld(page, v);
            return true;
        });
        // The sheet is laid out left to right in every language.
        addMove(tile, R.string.window_move_left, page - 1, 0, pages - 1,
            to -> mListener.onMovePage(page, to));
        addMove(tile, R.string.window_move_right, page + 1, 0, pages - 1,
            to -> mListener.onMovePage(page, to));
        // TalkBack takes the menu's rows as actions, as a window card takes its moves.
        for (PageCardMenuPolicy.Action action : mListener.pageActions(page)) {
            ViewCompat.addAccessibilityAction(tile, context.getString(pageActionLabel(action)),
                (AccessibilityViewCommand) (v, arguments) -> {
                    mListener.onPageAction(page, action);
                    return true;
                });
        }
        return item;
    }

    /** The card after Home's last page: an outline the size of a page's tile, with a plus. */
    @NonNull
    private View buildAddPageCard() {
        ImageView add = new ImageView(getContext());
        add.setImageResource(R.drawable.ic_rl_add);
        add.setColorFilter(mLook.onSurfaceVariant);
        int across = (res(R.dimen.overview_stack_card_width) - res(R.dimen.overview_stack_tile_icon)) / 2;
        int down = (res(R.dimen.overview_stack_picture_height) - res(R.dimen.overview_stack_tile_icon)) / 2;
        add.setPadding(across, down, across, down);
        GradientDrawable outline = new GradientDrawable();
        outline.setCornerRadius(mCardCorner);
        outline.setStroke(res(R.dimen.overview_pane_stroke), OverviewLook.cardFace(mLook.onSurface));
        add.setBackground(outline);
        add.setContentDescription(getContext().getString(R.string.overview_add_home_page));
        add.setFocusable(true);
        add.setOnClickListener(v -> mListener.onAddPage());
        return add;
    }

    /** Brings Home's card that adds a page into sight, and with it the page just added before it. */
    void showAddPage() {
        for (RowViews views : mRows) {
            View add = views.addPage;
            if (add == null) continue;
            post(() -> add.requestRectangleOnScreen(new Rect(0, 0, add.getWidth(), add.getHeight()), false));
        }
    }

    /** A Home page's name as its card reads: its own, else "Page N". */
    @NonNull
    private String pageName(int page, @Nullable String own) {
        return own != null ? own : getContext().getString(R.string.overview_stack_home_page, page + 1);
    }

    /** How many places can be moved among the Workspaces, the Display place with them: all but the waiting one. */
    private static int movable(@NonNull StackOverviewModel model) {
        int count = 0;
        for (StackOverviewModel.Row row : model.rows()) if (!row.isHome() && !row.waiting) count++;
        return count;
    }

    /** TalkBack cannot drag: a Workspace's row moves up and down as actions of its own. */
    private void addMoves(@NonNull View block, int number, int count) {
        addMove(block, R.string.window_move_up, number - 1, 1, count, to -> mListener.onMoveWorkspace(number, to));
        addMove(block, R.string.window_move_down, number + 1, 1, count, to -> mListener.onMoveWorkspace(number, to));
    }

    /** The action {@code label} on {@code view}, moving its place to {@code to}; none past {@code first} or {@code last}. */
    private void addMove(@NonNull View view, int label, int to, int first, int last,
                         @NonNull java.util.function.IntConsumer move) {
        if (to < first || to > last) return;
        ViewCompat.addAccessibilityAction(view, getContext().getString(label),
            (AccessibilityViewCommand) (v, arguments) -> {
                move.accept(to);
                return true;
            });
    }

    /** The label of a Home page's menu row; set as home, rename or remove. */
    static int pageActionLabel(@NonNull PageCardMenuPolicy.Action action) {
        switch (action) {
            case SET_HOME: return R.string.page_overview_menu_set_home;
            case RENAME: return R.string.page_overview_menu_rename;
            default: return R.string.page_overview_menu_remove;
        }
    }

    @NonNull
    static String cardName(@NonNull Context context, @NonNull StackOverviewModel.Card card) {
        if (card.name != null) return card.name;
        switch (card.kind) {
            case LINUX_APP: return context.getString(R.string.control_bar_kind_linux_app);
            case DISPLAY: return context.getString(R.string.control_bar_kind_display);
            case ASSISTANT: return context.getString(R.string.control_bar_kind_assistant);
            case SHELL:
            default: return context.getString(R.string.control_bar_kind_terminal);
        }
    }

    private static int kindIcon(@NonNull PaneKind kind) {
        switch (kind) {
            case LINUX_APP: return R.drawable.ic_distro_linux;
            case DISPLAY: return R.drawable.ic_ms_desktop_windows;
            case ASSISTANT: return R.drawable.ic_ms_auto_awesome;
            case SHELL:
            default: return R.drawable.ic_ms_terminal;
        }
    }

    /** The Edit pill at the sheet's top, as the prototype has it: it leaves Overview for edit mode (#442). */
    @NonNull
    private View buildEditButton() {
        Context context = getContext();
        TextView edit = buildTitle(context.getString(R.string.overview_edit), false);
        edit.setTextColor(mLook.accent);
        edit.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        edit.setContentDescription(context.getString(R.string.overview_edit_description));
        edit.setMinHeight(res(R.dimen.overview_stack_edit_height));
        edit.setGravity(Gravity.CENTER);
        int side = mGutter;
        edit.setPadding(side, 0, side, 0);
        Drawable pencil = androidx.core.content.ContextCompat.getDrawable(context, R.drawable.ic_ms_edit);
        if (pencil != null) {
            pencil = pencil.mutate();
            int size = res(R.dimen.overview_glyph);
            pencil.setBounds(0, 0, size, size);
            pencil.setTint(mLook.accent);
            edit.setCompoundDrawablesRelative(pencil, null, null, null);
            edit.setCompoundDrawablePadding(res(R.dimen.overview_glyph_gap));
        }
        GradientDrawable pill = new GradientDrawable();
        pill.setCornerRadius(res(R.dimen.overview_stack_edit_height) / 2f);
        pill.setColor(OverviewLook.cardFace(mLook.accent));
        edit.setBackground(pill);
        edit.setClickable(true);
        edit.setFocusable(true);
        edit.setOnClickListener(v -> mListener.onEdit());
        return edit;
    }

    /** The trash a held card is let go on to close it: hidden until a card is held. */
    @NonNull
    private android.widget.ImageView buildTrash() {
        Context context = getContext();
        android.widget.ImageView trash = new android.widget.ImageView(context);
        trash.setImageResource(R.drawable.ic_rl_delete);
        trash.setScaleType(android.widget.ImageView.ScaleType.CENTER);
        trash.setImageTintList(android.content.res.ColorStateList.valueOf(mLook.onSurface));
        trash.setContentDescription(context.getString(R.string.overview_stack_trash_description));
        GradientDrawable face = new GradientDrawable();
        face.setCornerRadius(res(R.dimen.overview_stack_edit_height) / 2f);
        face.setColor(OverviewLook.cardFace(mLook.onSurface));
        trash.setBackground(face);
        mTrashFace = face;
        trash.setVisibility(GONE);
        return trash;
    }

    /** The trash stands in for the glyphs and Edit while a card is held, and goes when it is let go. */
    private void showTrash(boolean shown) {
        android.widget.ImageView trash = mTrash;
        if (trash == null) return;
        trash.setVisibility(shown ? VISIBLE : GONE);
        mGlyphs.setVisibility(shown ? GONE : VISIBLE);
        if (mEdit != null) mEdit.setVisibility(shown ? GONE : VISIBLE);
        if (!shown) litTrash(false);
    }

    /**
     * The trash lit red while the held card is over it: letting go there closes it. The card goes
     * into it (shrinks and fades) so the trash shows, and comes back when the finger leaves.
     */
    private void litTrash(boolean lit) {
        boolean changed = lit != mOverTrash;
        mOverTrash = lit;
        View ghost = mGhost;
        // Only while a card is held over a shown trash: a drag ending takes the card away as it is.
        if (changed && ghost != null && mTrash != null && mTrash.getVisibility() == VISIBLE) {
            float scale = lit ? GHOST_LIFT_SCALE * GHOST_IN_TRASH_SCALE : GHOST_LIFT_SCALE;
            ghost.animate().cancel();
            ghost.animate().alpha(lit ? 0f : 1f).scaleX(scale).scaleY(scale)
                .setDuration(GHOST_TRASH_MS).start();
        }
        android.widget.ImageView trash = mTrash;
        GradientDrawable face = mTrashFace;
        if (trash == null || face == null) return;
        int danger = com.google.android.material.color.MaterialColors.getColor(trash,
            androidx.appcompat.R.attr.colorError, 0xFFB3261E);
        int onDanger = com.google.android.material.color.MaterialColors.getColor(trash,
            com.google.android.material.R.attr.colorOnError, 0xFFFFFFFF);
        face.setColor(lit ? danger : OverviewLook.cardFace(mLook.onSurface));
        trash.setImageTintList(android.content.res.ColorStateList.valueOf(lit ? onDanger : mLook.onSurface));
    }

    /** Whether ({@code rawX}, {@code rawY}) is on the shown trash, or within a gutter of it. */
    private boolean overTrash(float rawX, float rawY) {
        View trash = mTrash;
        if (trash == null || trash.getVisibility() != VISIBLE || !trash.isLaidOut()) return false;
        trash.getLocationOnScreen(mAt);
        // A gutter's slop around it, except below: the first row starts there.
        float slop = mGutter;
        return rawX >= mAt[0] - slop && rawX < mAt[0] + trash.getWidth() + slop
            && rawY >= mAt[1] - slop && rawY < mAt[1] + trash.getHeight();
    }

    /** The Saved row: the saved Workspaces, or a line saying there are none. */
    @NonNull
    private View buildSavedRow() {
        Context context = getContext();
        // As the places' rows: "Saved" on the left, the saved Workspaces to its right (round 5).
        LinearLayout block = new LinearLayout(context);
        block.setOrientation(LinearLayout.HORIZONTAL);
        block.setBackground(rowFace(false));
        int pad = res(R.dimen.overview_stack_row_padding);
        block.setPadding(pad, pad, pad, pad);
        TextView title = buildTitle(context.getString(R.string.overview_saved_title), false);
        title.setTextColor(mLook.onSurface);
        title.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        title.setGravity(Gravity.TOP);
        block.addView(title, new LinearLayout.LayoutParams(dp(SIDE_DP),
            ViewGroup.LayoutParams.WRAP_CONTENT));
        if (mSaved.isEmpty()) {
            TextView none = new TextView(context);
            none.setText(R.string.overview_stack_saved_empty);
            none.setTextColor(mLook.onSurfaceVariant);
            none.setTextSize(TypedValue.COMPLEX_UNIT_PX, resF(R.dimen.overview_label_text));
            block.addView(none, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            return block;
        }
        LinearLayout cards = new LinearLayout(context);
        cards.setOrientation(LinearLayout.HORIZONTAL);
        int gap = res(R.dimen.overview_card_gap);
        for (SavedCard saved : mSaved) {
            LinearLayout item = new LinearLayout(context);
            item.setOrientation(LinearLayout.VERTICAL);
            item.setClickable(true);
            item.setFocusable(true);
            item.setContentDescription(saved.name);
            item.setOnClickListener(v -> mListener.onSaved(saved));
            item.setOnLongClickListener(v -> {
                mListener.onSavedHeld(saved, v);
                return true;
            });
            CardView picture = new CardView(context, mLook.onSurface, mLook.accent);
            picture.setFacts(saved.facts);
            GradientDrawable face = new GradientDrawable();
            face.setCornerRadius(mCardCorner);
            face.setColor(OverviewLook.cardFace(mLook.onSurface));
            picture.setBackground(face);
            item.addView(picture, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                res(R.dimen.overview_stack_picture_height)));
            TextView name = buildTitle(saved.name, false);
            name.setTextColor(mLook.onSurface);
            name.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
            item.addView(name, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
            // What it holds, as the prototype's card says it (round 3).
            if (saved.paneCount >= 0) {
                String count = context.getResources().getQuantityString(R.plurals.overview_saved_windows,
                    saved.paneCount, saved.paneCount);
                TextView panes = buildTitle(count, false);
                panes.setTextSize(TypedValue.COMPLEX_UNIT_PX, resF(R.dimen.overview_label_text) * 0.85f);
                panes.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
                item.addView(panes, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT));
                item.setContentDescription(saved.name + ", " + count);
            }
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                res(R.dimen.overview_stack_card_width), ViewGroup.LayoutParams.WRAP_CONTENT);
            params.setMarginEnd(gap);
            cards.addView(item, params);
        }
        HorizontalScrollView scroller = new HorizontalScrollView(context);
        scroller.setHorizontalScrollBarEnabled(false);
        scroller.setOverScrollMode(OVER_SCROLL_NEVER);
        scroller.addView(cards);
        block.addView(scroller, new LinearLayout.LayoutParams(0,
            ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        return block;
    }

    // ---- the header's place glyphs ------------------------------------------------------------

    /**
     * The glyphs the header shows for the places not placed ({@link PlaceGlyphs#shown}); built
     * again only when they changed.
     */
    void setPlaceGlyphs(@NonNull List<PlaceGlyphs.Kind> kinds) {
        if (kinds.equals(mGlyphKinds)) return;
        if (mCarried != null) cancelDrag();
        mGlyphKinds = new ArrayList<>(kinds);
        mGlyphs.removeAllViews();
        int size = res(R.dimen.overview_stack_edit_height);
        for (PlaceGlyphs.Kind kind : kinds) {
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(size, size);
            params.setMarginEnd(res(R.dimen.overview_glyph_gap));
            mGlyphs.addView(buildPlaceGlyph(kind), params);
        }
    }

    /** A place's glyph in the header: a round button its size, on the cards' face. */
    @SuppressLint("ClickableViewAccessibility")
    @NonNull
    private View buildPlaceGlyph(@NonNull PlaceGlyphs.Kind kind) {
        Context context = getContext();
        ImageView glyph = new ImageView(context);
        glyph.setImageResource(placeGlyphRes(kind));
        glyph.setColorFilter(mLook.onSurface);
        glyph.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
        int inset = (res(R.dimen.overview_stack_edit_height) - res(R.dimen.overview_glyph)) / 2;
        glyph.setPadding(inset, inset, inset, inset);
        GradientDrawable face = new GradientDrawable();
        face.setShape(GradientDrawable.OVAL);
        face.setColor(OverviewLook.cardFace(mLook.onSurface));
        glyph.setBackground(face);
        glyph.setClickable(true);
        glyph.setFocusable(true);
        glyph.setContentDescription(context.getString(kind == PlaceGlyphs.Kind.AI_PAGE
            ? R.string.overview_place_ai_page : R.string.overview_place_display));
        // A tap (and TalkBack's) places it where it goes by default; a drag where it is let go.
        glyph.setOnClickListener(v -> mListener.onPlaceGlyph(kind, PlaceGlyphs.DISPLAY_AT_END));
        glyph.setOnTouchListener((v, ev) -> onGlyphTouch(v, kind, ev));
        // Two round signs with no words under them: a hold says which is which.
        androidx.appcompat.widget.TooltipCompat.setTooltipText(glyph, glyph.getContentDescription());
        return glyph;
    }

    static int placeGlyphRes(@NonNull PlaceGlyphs.Kind kind) {
        return kind == PlaceGlyphs.Kind.AI_PAGE ? R.drawable.ic_ms_auto_awesome : R.drawable.ic_ms_desktop_windows;
    }

    /**
     * A touch on a header glyph: once the finger travels, the glyph's place card lifts out of the
     * header and follows it; a touch that stays put is the glyph's tap.
     */
    private boolean onGlyphTouch(@NonNull View v, @NonNull PlaceGlyphs.Kind kind, @NonNull MotionEvent ev) {
        if (ev.getActionMasked() == MotionEvent.ACTION_DOWN) {
            if (mGhost != null) return false;
            press(new Carried(kind, -1, -1, v, v, true), ev);
            mLiftable = true;
            return false;
        }
        return onCarriedTouch(v, ev);
    }

    /** The place under the finger may be carried as soon as the finger travels: a glyph's at once, another's once held. */
    private boolean mLiftable;

    /**
     * A touch on a Home page's card or a Workspace's row ({@code place}; null for a row that takes no
     * hold): held, its menu opens ({@link #holdPlace}), and the finger going on from there carries
     * it, unless it is the only one. Before the hold the touch is the tap's and the scrollers'.
     */
    private boolean onPlaceTouch(@NonNull View v, @Nullable Carried place, @NonNull MotionEvent ev) {
        if (ev.getActionMasked() == MotionEvent.ACTION_DOWN) {
            if (mGhost != null || place == null) return false;
            press(new Carried(null, place.page, place.row, v, place.shown, place.lifts), ev);
            return false;
        }
        return onCarriedTouch(v, ev);
    }

    private void press(@NonNull Carried place, @NonNull MotionEvent ev) {
        mCarried = place;
        mCarrying = false;
        mLiftable = false;
        mDownX = mFingerX = ev.getRawX();
        mDownY = mFingerY = ev.getRawY();
    }

    /** {@code v} was held: with the finger still down on it, travelling on from here carries its place. */
    private void holdPlace(@NonNull View v) {
        Carried place = mCarried;
        if (place == null || place.source != v || mCarrying || !place.lifts) return;
        mLiftable = true;
        mDownX = mFingerX;
        mDownY = mFingerY;
        // The rows' scrollers may not take the finger back from a held place.
        if (v.getParent() != null) v.getParent().requestDisallowInterceptTouchEvent(true);
    }

    /** The rest of a touch that went down on {@link #mCarried}. */
    private boolean onCarriedTouch(@NonNull View v, @NonNull MotionEvent ev) {
        Carried place = mCarried;
        if (place == null || place.source != v) return false;
        float x = ev.getRawX();
        float y = ev.getRawY();
        switch (ev.getActionMasked()) {
            case MotionEvent.ACTION_MOVE:
                if (!mCarrying) {
                    mFingerX = x;
                    mFingerY = y;
                    if (!mLiftable || Math.hypot(x - mDownX, y - mDownY) <= mTouchSlop) return false;
                    if (place.glyph == null && !mListener.onPlaceLifted(place.page >= 0)) {
                        mLiftable = false;
                        return false;
                    }
                    beginCarry(place);
                    // The place's own press and tap are spent: the touch is the carry's now.
                    v.setPressed(false);
                    v.cancelLongPress();
                }
                carry(x, y);
                return true;
            case MotionEvent.ACTION_UP: {
                if (!mCarrying) {
                    endCarry();
                    runOwedWhenFree();
                    return false;
                }
                carry(x, y);
                int row = mCarryRow;
                int to = mCarryTo;
                int number = place.row >= 0 ? mModel.rows().get(place.row).place.workspaceNumber() : 0;
                cancelDrag();
                if (row < 0) return true;
                if (place.glyph != null) mListener.onPlaceGlyph(place.glyph, to);
                else if (place.page >= 0) mListener.onMovePage(place.page, to);
                else mListener.onMoveWorkspace(number, to);
                return true;
            }
            case MotionEvent.ACTION_CANCEL:
                if (!mCarrying) {
                    // The scrollers took the finger: nothing had lifted.
                    endCarry();
                    runOwedWhenFree();
                    return false;
                }
                cancelDrag();
                return true;
            default:
                return mCarrying;
        }
    }

    /** The carried place's card lifts under the finger; what it was taken from dims. */
    private void beginCarry(@NonNull Carried place) {
        mCarrying = true;
        View source = place.source;
        if (source.getParent() != null) source.getParent().requestDisallowInterceptTouchEvent(true);
        // A held place ticked as its menu opened; the finger is no longer on its way there.
        if (place.glyph != null) source.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
        else mListener.onPlaceTouched(null);
        place.shown.setAlpha(0.35f);
        View ghost = carriedCard(place);
        // Lifted off the glass it is solid: the names it passes over would read through its own.
        ((GradientDrawable) ((ViewGroup) ghost).getChildAt(0).getBackground()).setColor(
            ColorUtils.compositeColors(OverviewLook.cardFace(mLook.onSurface),
                com.termux.app.material.M3.color(getContext(), com.termux.shared.R.attr.termuxColorSurfacePanelHigh,
                    R.color.termux_surface_panel_high)));
        ghost.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
        int w = res(R.dimen.overview_stack_card_width);
        int h = res(R.dimen.overview_stack_picture_height);
        ghost.setScaleX(GHOST_LIFT_SCALE);
        ghost.setScaleY(GHOST_LIFT_SCALE);
        mGrabX = w / 2f;
        mGrabY = h / 2f;
        if (place.page >= 0) {
            // Where on the card the finger took it, so the card does not jump under it.
            place.shown.getLocationOnScreen(mAt);
            mGrabX = mDownX - mAt[0];
            mGrabY = mDownY - mAt[1];
        }
        mGhost = ghost;
        View line = new View(getContext());
        GradientDrawable ink = new GradientDrawable();
        ink.setCornerRadius(res(R.dimen.overview_ring));
        ink.setColor(mLook.accent);
        line.setBackground(ink);
        line.setVisibility(GONE);
        line.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        // Under the carried card, which passes over it.
        addView(line, new LayoutParams(0, 0, Gravity.TOP | Gravity.START));
        mDropLine = line;
        addView(ghost, new LayoutParams(w, h, Gravity.TOP | Gravity.START));
    }

    /** The card a carried place travels as: its glyph over its name. */
    @NonNull
    private View carriedCard(@NonNull Carried place) {
        Context context = getContext();
        if (place.glyph != null) {
            return placeTile(placeGlyphRes(place.glyph), context.getString(place.glyph == PlaceGlyphs.Kind.AI_PAGE
                ? R.string.switcher_ai_page : R.string.display_place_name), false);
        }
        StackOverviewModel model = mModel;
        if (place.page >= 0) {
            String own = null;
            boolean front = false;
            for (StackOverviewModel.Row row : model.rows()) {
                if (!row.isHome()) continue;
                if (place.page < row.pageNames.size()) own = row.pageNames.get(place.page);
                front = row.front && !model.aiFront() && row.place.homePage() == place.page;
            }
            return placeTile(R.drawable.ic_ms_home, pageName(place.page, own), front);
        }
        StackOverviewModel.Row row = model.rows().get(place.row);
        int glyph = row.display ? R.drawable.ic_ms_desktop_windows
            : row.frontKind != null ? kindIcon(row.frontKind) : R.drawable.ic_ms_terminal;
        // As its row's strip names it, in one word: the card is narrow.
        return placeTile(glyph, row.display ? rowLabel(context, row)
            : row.name != null ? row.name : String.valueOf(row.shownNumber), row.front);
    }

    /**
     * The carried card follows the finger at ({@code rawX}, {@code rawY}); where it would land is
     * marked: Home's row lit for the AI page, a line between the places for the others.
     */
    private void carry(float rawX, float rawY) {
        View ghost = mGhost;
        Carried place = mCarried;
        StackOverviewModel model = mModel;
        if (ghost == null || place == null || model == null) return;
        mFingerX = rawX;
        mFingerY = rawY;
        if (!mEdgePosted) {
            mEdgePosted = true;
            postDelayed(mEdgeScroll, EDGE_TICK_MS);
        }
        getLocationOnScreen(mAt);
        ghost.setTranslationX(rawX - mAt[0] - mGrabX);
        ghost.setTranslationY(rawY - mAt[1] - mGrabY);
        int row = carryRow(place, model, rawX, rawY);
        if (place.glyph == PlaceGlyphs.Kind.AI_PAGE) {
            if (row != mCarryRow) {
                litRow(mCarryRow, false);
                litRow(row, true);
            }
            mCarryRow = row;
            return;
        }
        mCarryRow = row;
        if (row < 0) hideLine();
        else if (place.page >= 0) carryPage(place.page, mRows.get(row).pages, rawX);
        else carryPlace(place, model, row, rawX, rawY);
    }

    /** The row {@code place} would land by with the finger at ({@code rawX}, {@code rawY}); -1 for none. */
    private int carryRow(@NonNull Carried place, @NonNull StackOverviewModel model, float rawX, float rawY) {
        boolean inRows = contains(mScroll, rawX, rawY);
        boolean inPinned = contains(mPinned, rawX, rawY);
        if (!inRows && !inPinned) return -1;
        for (int r = 0; r < mRows.size(); r++) {
            RowViews views = mRows.get(r);
            boolean pinned = lineOf(views.block).getParent() == mPinned;
            if (pinned ? !inPinned : !inRows) continue;
            if (!contains(views.block, rawX, rawY)) continue;
            if (takes(place, model.rows().get(r))) return r;
            break;
        }
        // The gap between two rows is the nearer row's: a drop there was a dead zone.
        return nearestRow(place, model, rawY);
    }

    /** Whether {@code place} can land by {@code row}: a Home page and the AI page by Home's only. */
    private static boolean takes(@NonNull Carried place, @NonNull StackOverviewModel.Row row) {
        if (place.page >= 0) return row.isHome();
        return place.glyph == null || PlaceGlyphs.takes(place.glyph, row.isHome());
    }

    /**
     * A Home page carried over its row takes the place of the page the finger is nearest: the line
     * stands on that page's far side, seen from where it came.
     */
    private void carryPage(int from, @NonNull List<View> pages, float rawX) {
        int over = from;
        float nearest = Float.MAX_VALUE;
        for (int page = 0; page < pages.size(); page++) {
            pages.get(page).getLocationOnScreen(mAt);
            float away = Math.abs(rawX - (mAt[0] + pages.get(page).getWidth() / 2f));
            if (away < nearest) {
                nearest = away;
                over = page;
            }
        }
        mCarryTo = over;
        if (over == from) {
            mCarryRow = -1;
            hideLine();
            return;
        }
        placeLine(pages.get(over), true, over > from, res(R.dimen.overview_card_gap));
    }

    /**
     * A place carried over row {@code row}: the line stands on the side it would land. A Workspace
     * takes the place of the one it is over; a place new to the stack goes before or after it.
     */
    private void carryPlace(@NonNull Carried place, @NonNull StackOverviewModel model, int row, float rawX, float rawY) {
        StackOverviewModel.Row at = model.rows().get(row);
        View block = mRows.get(row).block;
        // A place sharing a line (Beside Home) is halved across; one alone, top over bottom.
        boolean across = block.getParent() instanceof LinearLayout
            && ((LinearLayout) block.getParent()).getOrientation() == LinearLayout.HORIZONTAL;
        boolean after;
        if (place.row >= 0) {
            int from = model.rows().get(place.row).place.workspaceNumber();
            // Over Home it stands first; over the Workspace waiting at the end, last before it.
            mCarryTo = at.isHome() ? 1 : at.place.workspaceNumber() - (at.waiting ? 1 : 0);
            if (mCarryTo == from) {
                mCarryRow = -1;
                hideLine();
                return;
            }
            after = at.isHome() || (mCarryTo > from && !at.waiting);
        } else {
            block.getLocationOnScreen(mAt);
            after = across ? rawX - mAt[0] >= block.getWidth() / 2f
                : rawY - mAt[1] >= block.getHeight() / 2f;
            // Nothing stands before Home or after the Workspace waiting at the end.
            after = at.isHome() || (after && !at.waiting);
            mCarryTo = PlaceGlyphs.displayNumber(at.isHome(), at.isHome() ? 0 : at.place.workspaceNumber(), after);
        }
        placeLine(block, across, after, res(R.dimen.overview_row_gap));
    }

    /**
     * The line in the {@code gap} beside {@code ref}: down its side ({@code across}) or along its
     * edge, on its far side ({@code end}: right or bottom) or its near one.
     */
    private void placeLine(@NonNull View ref, boolean across, boolean end, int gap) {
        View line = mDropLine;
        if (line == null) return;
        getLocationOnScreen(mAt);
        int hereX = mAt[0];
        int hereY = mAt[1];
        ref.getLocationOnScreen(mAt);
        int thick = res(R.dimen.overview_ring);
        int half = gap / 2;
        int w = across ? thick : ref.getWidth();
        int h = across ? ref.getHeight() : thick;
        float tx = across ? (end ? mAt[0] + ref.getWidth() + half : mAt[0] - half) - thick / 2f : mAt[0];
        float ty = across ? mAt[1] : (end ? mAt[1] + ref.getHeight() + half : mAt[1] - half) - thick / 2f;
        LayoutParams params = (LayoutParams) line.getLayoutParams();
        if (params.width != w || params.height != h) {
            params.width = w;
            params.height = h;
            line.setLayoutParams(params);
        }
        // A row or page half scrolled away has its far side out of sight: the line stays in the sheet.
        // Clear of its round corners too: the rows' own room below them.
        View room = scrolls(ref) ? mScroll : mPinned;
        int foot = room == mScroll ? mColumn.getPaddingBottom() : 0;
        room.getLocationOnScreen(mAt);
        tx = Math.max(mAt[0], Math.min(tx, mAt[0] + room.getWidth() - w));
        // The gap above the first row is between the scrolling rows and Home's.
        ty = Math.max(mAt[1] - half - thick / 2f, Math.min(ty, mAt[1] + room.getHeight() - foot - h));
        line.setTranslationX(tx - hereX);
        line.setTranslationY(ty - hereY);
        if (line.getVisibility() != VISIBLE) line.setVisibility(VISIBLE);
    }

    /** Whether {@code v} stands among the scrolling rows, not in Home's pinned one. */
    private boolean scrolls(@NonNull View v) {
        for (android.view.ViewParent up = v.getParent(); up != null; up = up.getParent()) {
            if (up == mScroll) return true;
        }
        return false;
    }

    /** The line that marks where a carried place would land, for a test; null while none shows. */
    @androidx.annotation.VisibleForTesting
    @Nullable
    View landingLine() {
        return mDropLine != null && mDropLine.getVisibility() == VISIBLE ? mDropLine : null;
    }

    private void hideLine() {
        if (mDropLine != null && mDropLine.getVisibility() != GONE) mDropLine.setVisibility(GONE);
    }

    /**
     * The row that takes {@code place} whose block stands within one row gap of {@code rawY} above
     * or below, the nearest first; -1 for none.
     */
    private int nearestRow(@NonNull Carried place, @NonNull StackOverviewModel model, float rawY) {
        int best = -1;
        float bestDistance = res(R.dimen.overview_row_gap);
        for (int r = 0; r < mRows.size(); r++) {
            View block = mRows.get(r).block;
            if (!block.isShown() || !takes(place, model.rows().get(r))) continue;
            block.getLocationOnScreen(mAt);
            float distance = rawY < mAt[1] ? mAt[1] - rawY : Math.max(0f, rawY - (mAt[1] + block.getHeight()));
            if (distance <= bestDistance) {
                best = r;
                bestDistance = distance;
            }
        }
        return best;
    }

    /** Lights (or puts out) row {@code row} with the accent, as a move's landing row is lit. */
    private void litRow(int row, boolean on) {
        if (row < 0 || row >= mRows.size()) return;
        View block = mRows.get(row).block;
        if (on) {
            GradientDrawable tint = new GradientDrawable();
            tint.setCornerRadius(mRowCorner);
            tint.setColor(OverviewLook.cardFace(mLook.accent));
            block.setBackground(tint);
        } else {
            block.setBackground(mRows.get(row).face);
        }
    }

    /** A carried place is put back: its card, the lit row and the line go. */
    private void endCarry() {
        Carried place = mCarried;
        if (place == null) return;
        if (place.glyph == PlaceGlyphs.Kind.AI_PAGE) litRow(mCarryRow, false);
        mCarryRow = -1;
        mCarryTo = 0;
        if (mCarrying) place.shown.setAlpha(1f);
        if (mDropLine != null) removeView(mDropLine);
        mDropLine = null;
        if (mCarrying && mGhost != null) {
            removeView(mGhost);
            mGhost = null;
        }
        mCarried = null;
        mCarrying = false;
        mLiftable = false;
    }

    // ---- the held card ---------------------------------------------------------------------------

    /** A hold on a card: it lifts, and a copy follows the finger until it lets go. */
    private boolean beginDrag(@NonNull View touched, long paneId, boolean whole) {
        StackOverviewModel model = mModel;
        StackOverviewModel.Card held = model == null ? null : model.card(paneId);
        if (held == null || mHeld != null) return false;
        int row = model.rowOf(paneId);
        View card = itemOf(touched);
        mHeld = touched;
        mHeldItem = card;
        mHeldId = paneId;
        mHeldWhole = whole;
        // Neither the rows' scrollers nor the column's may take the stream back from it now.
        if (touched.getParent() != null) touched.getParent().requestDisallowInterceptTouchEvent(true);
        touched.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
        card.setAlpha(0.35f);
        getLocationOnScreen(mAt);
        int hereX = mAt[0];
        int hereY = mAt[1];
        View ghost;
        if (!whole && touched instanceof WindowCard && ((WindowCard) touched).showsSplit()) {
            // One pane of a window's split: a small card of that pane, centred under the finger.
            WindowCard pane = new WindowCard(getContext(), mLook.onSurface, mLook.accent, false);
            pane.setCornerRadius(mCardCorner);
            pane.bind(held.kind, null, null, null, true);
            pane.setMarkShown(false);
            pane.setPicture(mListener.picture(paneId));
            int w = Math.round(touched.getWidth() * PANE_GHOST_SCALE);
            int h = Math.round(touched.getHeight() * PANE_GHOST_SCALE);
            addView(pane, new LayoutParams(w, h, Gravity.TOP | Gravity.START));
            mGrabX = w / 2f;
            mGrabY = h / 2f;
            pane.setTranslationX(mDownX - hereX - mGrabX);
            pane.setTranslationY(mDownY - hereY - mGrabY);
            ghost = pane;
        } else {
            // The copy stands in this screen, over every row, at the card's place and size.
            ghost = buildCard(model, model.rows().get(row), "", held, null);
            addView(ghost, new LayoutParams(card.getWidth(), card.getHeight(), Gravity.TOP | Gravity.START));
            card.getLocationOnScreen(mAt);
            ghost.setTranslationX(mAt[0] - hereX);
            ghost.setTranslationY(mAt[1] - hereY);
            mGrabX = -1f;
        }
        ghost.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
        ghost.setScaleX(GHOST_LIFT_SCALE);
        ghost.setScaleY(GHOST_LIFT_SCALE);
        mGhost = ghost;
        showTrash(true);
        return true;
    }

    /** A lifted card's size against the card it was taken from. */
    private static final float GHOST_LIFT_SCALE = 1.06f;
    /** Over the trash the lifted card shrinks to this share of its lifted size as it fades. */
    private static final float GHOST_IN_TRASH_SCALE = 0.4f;
    private static final long GHOST_TRASH_MS = 120L;

    /** A pane's lifted copy, against its window's card. */
    private static final float PANE_GHOST_SCALE = 0.6f;

    /** What a window's title bar carries: the whole window holding this pane. */
    private static final class WholeWindow {
        final long pane;

        WholeWindow(long pane) {
            this.pane = pane;
        }
    }

    /** The card (as a row holds it) that {@code view} is part of; the view itself when none is. */
    @NonNull
    private View itemOf(@NonNull View view) {
        View at = view;
        while (at != null) {
            for (RowViews views : mRows) if (views.cards.contains(at)) return at;
            at = at.getParent() instanceof View ? (View) at.getParent() : null;
        }
        return view;
    }

    private boolean onCardTouch(@NonNull View v, @NonNull MotionEvent ev) {
        float x = ev.getRawX();
        float y = ev.getRawY();
        if (mHeld != v) {
            // Before the hold: a still finger lifts the card; moving or letting go is the
            // scrollers' or the tap's.
            switch (ev.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    removeCallbacks(mHold);
                    mPressed = v;
                    Object tag = v.getTag();
                    mPressedWhole = tag instanceof WholeWindow;
                    if (mPressedWhole) {
                        mPressedId = ((WholeWindow) tag).pane;
                    } else if (v instanceof WindowCard && ((WindowCard) v).showsSplit()) {
                        // A pane of the window's split: the one under the finger (none past three panes).
                        mPressedId = ((WindowCard) v).paneAt(x, y);
                    } else {
                        mPressedId = tag instanceof Long ? (Long) tag : TilingStack.NO_PANE;
                    }
                    mTapPane = mPressedWhole ? TilingStack.NO_PANE : mPressedId;
                    mDownX = x;
                    mDownY = y;
                    if (mPressedId != TilingStack.NO_PANE) postDelayed(mHold, ViewConfiguration.getLongPressTimeout());
                    break;
                case MotionEvent.ACTION_MOVE:
                    if (mPressed == v && Math.hypot(x - mDownX, y - mDownY) > mTouchSlop) {
                        unpress();
                        runOwedWhenFree();
                    }
                    break;
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL:
                    if (mPressed == v) {
                        unpress();
                        runOwedWhenFree();
                    }
                    break;
                default:
                    break;
            }
            return false;
        }
        switch (ev.getActionMasked()) {
            case MotionEvent.ACTION_MOVE:
                follow(x, y);
                return true;
            case MotionEvent.ACTION_UP: {
                follow(x, y);
                long held = mHeldId;
                boolean whole = mHeldWhole;
                int row = mTargetRow;
                long onCard = mTargetCard;
                boolean trash = mOverTrash;
                cancelDrag();
                if (trash) mListener.onTrash(held, whole);
                else if (whole) mListener.onDropWindow(held, row);
                else mListener.onDrop(held, row, onCard);
                return true;
            }
            case MotionEvent.ACTION_CANCEL:
                cancelDrag();
                return true;
            default:
                return true;
        }
    }

    private void unpress() {
        removeCallbacks(mHold);
        mPressed = null;
        mPressedId = TilingStack.NO_PANE;
        mPressedWhole = false;
    }

    /** What {@link #whenFree} put off while a card or a place was pressed or held. */
    @Nullable private Runnable mOwedWhenFree;

    /**
     * Runs {@code run} now, or once no card is pressed or held: a read that comes in its own time
     * (a Linux app gone from the trash) must not drop the card under the finger.
     */
    void whenFree(@NonNull Runnable run) {
        if (mPressed == null && mGhost == null && mCarried == null) {
            run.run();
            return;
        }
        mOwedWhenFree = run;
    }

    private void runOwedWhenFree() {
        Runnable owed = mOwedWhenFree;
        if (owed == null || mPressed != null || mGhost != null || mCarried != null) return;
        mOwedWhenFree = null;
        // After the touch that freed it has been handled, its tap included (the click a lift
        // posts): the read rebuilds the rows it ran in.
        post(() -> post(owed));
    }

    /** The finger stayed still on a card: it lifts, and the tap that would follow is spent. */
    private void holdPressed() {
        View card = mPressed;
        long id = mPressedId;
        boolean whole = mPressedWhole;
        unpress();
        if (card == null || !beginDrag(card, id, whole)) return;
        card.setPressed(false);
        mFingerX = mDownX;
        mFingerY = mDownY;
    }

    /** The copy follows the finger at ({@code rawX}, {@code rawY}); the place it would land is marked. */
    private void follow(float rawX, float rawY) {
        View ghost = mGhost;
        if (ghost == null) return;
        mFingerX = rawX;
        mFingerY = rawY;
        if (!mEdgePosted) {
            mEdgePosted = true;
            postDelayed(mEdgeScroll, EDGE_TICK_MS);
        }
        getLocationOnScreen(mAt);
        if (mGrabX < 0f) {
            // Where on the card the finger took it, so the card does not jump under it.
            mGrabX = rawX - mAt[0] - ghost.getTranslationX();
            mGrabY = rawY - mAt[1] - ghost.getTranslationY();
        }
        ghost.setTranslationX(rawX - mAt[0] - mGrabX);
        ghost.setTranslationY(rawY - mAt[1] - mGrabY);
        int row = -1;
        long onCard = TilingStack.NO_PANE;
        // Over the trash the card lands nowhere: letting go there closes it.
        boolean trash = overTrash(rawX, rawY);
        if (trash != mOverTrash) {
            litTrash(trash);
            if (trash) performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
        }
        // Only what shows counts: a row scrolled under the sheet's header, or a card scrolled out
        // of its row, is not under the finger though its bounds are.
        boolean inRows = !trash && contains(mScroll, rawX, rawY);
        boolean inPinned = !trash && contains(mPinned, rawX, rawY);
        for (int r = 0; (inRows || inPinned) && r < mRows.size(); r++) {
            RowViews views = mRows.get(r);
            // Home's pinned line counts where it stands (Beside, Workspace 1's block shares it);
            // the others only inside the scroll's room.
            boolean pinned = lineOf(views.block).getParent() == mPinned;
            if (pinned ? !inPinned : !inRows) continue;
            if (!contains(views.block, rawX, rawY)) continue;
            row = r;
            boolean inCards = views.scroller == null || contains(views.scroller, rawX, rawY);
            // A whole window lands on a place, never on another window's card.
            for (int i = 0; inCards && !mHeldWhole && i < views.cards.size(); i++) {
                if (contains(views.cards.get(i), rawX, rawY)) onCard = views.models.get(i).paneId;
            }
            break;
        }
        if (row == mTargetRow && onCard == mTargetCard) return;
        mark(false);
        mTargetRow = row;
        mTargetCard = onCard;
        mTargetType = (mHeldWhole ? mListener.judgeWindow(mHeldId, row)
            : mListener.judge(mHeldId, row, onCard)).type;
        mark(true);
    }

    /**
     * One step of scrolling while the held card's finger is near an edge: the column toward the
     * rows above or below, the row under the finger toward its cards off either side; then the
     * place under the finger is read again. Stops once the finger is away from every edge.
     */
    private void edgeScroll() {
        mEdgePosted = false;
        if (mGhost == null) return;
        boolean carrying = mCarrying;
        mScroll.getLocationOnScreen(mAt);
        float dy = OverviewDropPolicy.edgeScrollPx(mFingerY, mAt[1], mAt[1] + mScroll.getHeight(),
            mEdgeBand, mEdgeStep);
        // Over the trash the rows hold still: the card's own row stays in reach to go back to. A Home
        // page never leaves Home's row, which is pinned.
        boolean still = mOverTrash || (carrying && mCarried.page >= 0);
        int stepY = dy == 0f || still || !mScroll.canScrollVertically(dy < 0f ? -1 : 1) ? 0 : Math.round(dy);
        int stepX = 0;
        HorizontalScrollView row = carrying ? carryScroller(mCarried)
            : mTargetRow >= 0 && mTargetRow < mRows.size() ? mRows.get(mTargetRow).scroller : null;
        if (row != null) {
            row.getLocationOnScreen(mAt);
            float dx = OverviewDropPolicy.edgeScrollPx(mFingerX, mAt[0], mAt[0] + row.getWidth(),
                mEdgeBand, mEdgeStep);
            stepX = dx == 0f || !row.canScrollHorizontally(dx < 0f ? -1 : 1) ? 0 : Math.round(dx);
            if (stepX != 0) row.scrollBy(stepX, 0);
        }
        if (stepY != 0) mScroll.scrollBy(0, stepY);
        if (stepX == 0 && stepY == 0) return;
        // The rows moved under a still finger: what it is over may have changed.
        if (carrying) carry(mFingerX, mFingerY);
        else follow(mFingerX, mFingerY);
    }

    /**
     * What scrolls sideways under a carried place: Home's row for a page of it, a line places share
     * (Beside Home) for the others; null for none.
     */
    @Nullable
    private HorizontalScrollView carryScroller(@NonNull Carried place) {
        for (RowViews views : mRows) {
            boolean over = place.page >= 0 ? !views.pages.isEmpty()
                : place.glyph != PlaceGlyphs.Kind.AI_PAGE && views.block.getParent() instanceof LinearLayout
                    && ((LinearLayout) views.block.getParent()).getOrientation() == LinearLayout.HORIZONTAL;
            if (over && views.scroller != null && contains(views.scroller, mFingerX, mFingerY)) return views.scroller;
        }
        return null;
    }

    /** Lights (or puts out) the card a tab would join, or the row a move would go to. */
    private void mark(boolean on) {
        if (mTargetType == OverviewDropPolicy.StackDrop.Type.TAB) {
            for (RowViews views : mRows) {
                for (int i = 0; i < views.models.size(); i++) {
                    if (views.models.get(i).paneId != mTargetCard) continue;
                    StackOverviewModel.Card card = views.models.get(i);
                    boolean ring = on || card.front;
                    views.faces.get(i).setLit(ring);
                }
            }
        } else if (mTargetType == OverviewDropPolicy.StackDrop.Type.MOVE) {
            litRow(mTargetRow, on);
        }
    }

    /** The drag ends with nothing done: the card is put back and the marks go. */
    private void cancelDrag() {
        showTrash(false);
        endCarry();
        removeCallbacks(mEdgeScroll);
        mEdgePosted = false;
        unpress();
        mark(false);
        mTargetRow = -1;
        mTargetCard = TilingStack.NO_PANE;
        mTargetType = OverviewDropPolicy.StackDrop.Type.NONE;
        if (mGhost != null) removeView(mGhost);
        mGhost = null;
        if (mHeldItem != null) mHeldItem.setAlpha(1f);
        mHeld = null;
        mHeldItem = null;
        mHeldId = TilingStack.NO_PANE;
        mHeldWhole = false;
        runOwedWhenFree();
    }

    private boolean contains(@NonNull View view, float rawX, float rawY) {
        view.getLocationOnScreen(mAt);
        return rawX >= mAt[0] && rawX < mAt[0] + view.getWidth()
            && rawY >= mAt[1] && rawY < mAt[1] + view.getHeight();
    }

    /** The screen goes: a drag under way ends. */
    void release() {
        cancelDrag();
    }

    private int res(int dimen) {
        Resources r = getResources();
        return r.getDimensionPixelSize(dimen);
    }

    private float resF(int dimen) {
        return getResources().getDimension(dimen);
    }

    /** A row under the finger is a predicted landing (live pane residency); the touch goes on as before. */
    private boolean touchedRow(@NonNull Place place, @NonNull MotionEvent event) {
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                mListener.onPlaceTouched(place);
                break;
            case MotionEvent.ACTION_CANCEL:
                mListener.onPlaceTouched(null);
                break;
            default:
                break;
        }
        return false;
    }
}
