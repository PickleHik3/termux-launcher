package com.termux.app.overview;

import android.annotation.SuppressLint;
import android.content.Context;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
import android.view.HapticFeedbackConstants;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.R;
import com.termux.app.haptics.Haptics;
import com.termux.app.surfaces.EditSurfaceLook;
import com.termux.app.tiling.StackAxis;

import java.util.ArrayList;
import java.util.List;

/**
 * The pinch pages view: the stack's pages as cards on one sheet over the scrim, Home's pages in a
 * row and the Workspaces in a row below it (one row beside it when the Workspaces stand Beside
 * Home). Drag a card along its row to reorder, tap + to add, tap a card to go in, hold it for its
 * kind, name and removal. A row longer than the sheet wraps onto the next line, and the sheet scrolls
 * up and down when it is taller than the pane, so the last card and the + stay in reach. It only
 * draws and reads touches; {@link PagesSheet} carries the answers out. The sheet wears the edit surfaces' glass through the shared {@link EditSurfaceLook.Dresser}.
 */
@SuppressLint("ViewConstructor")
final class PagesView extends FrameLayout {

    /** What a touch on the view asks for. */
    interface Listener {
        /** A card was tapped: go to it. */
        void onGo(@NonNull PagesModel.Item item);
        /** A card was held: its menu. */
        void onHold(@NonNull PagesModel.Item item, @NonNull View card);
        /** A card was let go on slot {@code to} of its row (Home pages from 0, Workspaces from 1). */
        void onMove(@NonNull PagesModel.Item item, int to);
        /** The + at the end of Home's row ({@code home}) or of the Workspaces' was tapped; {@code plus} is the +. */
        void onAdd(boolean home, @NonNull View plus);
        /** The scrim was tapped. */
        void onDismiss();
    }

    private static final int CARD_MIN_DP = 36;
    private static final int CARD_MAX_DP = 84;
    private static final int CARD_HEIGHT_DP = 96;
    private static final int GAP_DP = 8;
    private static final int SHEET_PAD_DP = 16;
    private static final int SHEET_RADIUS_DP = 28;
    private static final int CARD_RADIUS_DP = 14;
    private static final int LIFT_DP = 8;
    /** A dragged card within this far of the scroller's top or bottom edge scrolls it. */
    private static final int EDGE_DP = 56;
    /** The fastest the sheet scrolls under a dragged card at the very edge, in dp per second. */
    private static final int EDGE_SPEED_DP_PER_S = 600;
    private static final long EDGE_TICK_MS = 16L;

    @NonNull private final Listener mListener;
    @NonNull private final EditSurfaceLook.Dresser mDresser;
    @NonNull private final LinearLayout mSheet;
    @NonNull private final ScrollView mScroller;
    private final float mDensity;
    private final int mSlop;
    @NonNull private final int[] mAt = new int[2];
    @NonNull private final List<List<View>> mCards = new ArrayList<>();
    @NonNull private float[] mCentres = new float[8];
    @NonNull private float[] mMiddles = new float[8];
    @Nullable private PagesModel mModel;
    private boolean mOneRow;
    private boolean mHomeAdd = true;

    PagesView(@NonNull Context context, @NonNull EditSurfaceLook.Dresser dresser,
              @NonNull Listener listener) {
        super(context);
        mDresser = dresser;
        mListener = listener;
        mDensity = context.getResources().getDisplayMetrics().density;
        mSlop = ViewConfiguration.get(context).getScaledTouchSlop();
        setBackgroundColor(EditSurfaceLook.scrim(context));
        // The scroller fills the view; the space around the sheet inside it is the scrim's tap.
        ScrollView scroller = new ScrollView(context);
        mScroller = scroller;
        scroller.setFillViewport(true);
        scroller.setVerticalScrollBarEnabled(false);
        FrameLayout space = new FrameLayout(context);
        space.setClickable(true);
        space.setOnClickListener(v -> mListener.onDismiss());
        scroller.addView(space, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT));
        addView(scroller, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT));
        mSheet = new LinearLayout(context);
        mSheet.setOrientation(LinearLayout.VERTICAL);
        int pad = dp(SHEET_PAD_DP);
        mSheet.setPadding(pad, pad, pad, pad);
        // The sheet swallows taps so only the scrim around it dismisses.
        mSheet.setClickable(true);
        FrameLayout.LayoutParams params = new FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER);
        int margin = dp(SHEET_PAD_DP);
        params.setMargins(margin, margin, margin, margin);
        space.addView(mSheet, params);
        mDresser.track(mSheet, dp(SHEET_RADIUS_DP));
        setFocusable(false);
    }

    /** The sheet's glass is let go as the view leaves. */
    void release() {
        mDresser.forget(mSheet);
    }

    /** Shows {@code model}: Home's row with its + when {@code homeAdd}, the Workspaces' with theirs. */
    void apply(@NonNull PagesModel model, boolean homeAdd, @NonNull StackAxis axis) {
        mModel = model;
        mHomeAdd = homeAdd;
        mOneRow = PagesModel.oneRow(axis);
        rebuild();
    }

    private int dp(float value) {
        return Math.round(value * mDensity);
    }

    private void rebuild() {
        PagesModel model = mModel;
        if (model == null) return;
        mSheet.removeAllViews();
        mCards.clear();
        Context context = getContext();
        if (mOneRow) {
            WrapRow row = new WrapRow(context);
            addGroup(row, model, model.homePages(), mHomeAdd, true);
            addDivider(row);
            addGroup(row, model, model.workspaces(), true, false);
            mSheet.addView(row);
        } else {
            addSection(model, model.homePages(), mHomeAdd, true, R.string.overview_stack_home);
            addSection(model, model.workspaces(), true, false, R.string.pages_view_workspaces);
        }
        mDresser.sync(mSheet);
    }

    private void addSection(@NonNull PagesModel model, @NonNull List<PagesModel.Item> items, boolean add,
                            boolean home, int heading) {
        Context context = getContext();
        if (!home || mSheet.getChildCount() > 0) {
            // A gap between the sections, not a rule.
            mSheet.addView(new View(context), new LinearLayout.LayoutParams(1, dp(GAP_DP * 2)));
        }
        mSheet.addView(label(context, heading));
        WrapRow row = new WrapRow(context);
        addGroup(row, model, items, add, home);
        mSheet.addView(row);
    }

    private void addGroup(@NonNull WrapRow row, @NonNull PagesModel model,
                          @NonNull List<PagesModel.Item> items, boolean add, boolean home) {
        Context context = getContext();
        List<View> views = new ArrayList<>(items.size());
        for (PagesModel.Item item : items) {
            View card = buildCard(context, model, item);
            row.addView(card, cell(WrapRow.SHARE));
            views.add(card);
        }
        mCards.add(views);
        if (add) {
            View plus = buildAdd(context, home);
            row.addView(plus, cell(WrapRow.SHARE));
        }
    }

    @NonNull
    private MarginLayoutParams cell(int width) {
        MarginLayoutParams params = new MarginLayoutParams(width, dp(CARD_HEIGHT_DP));
        params.setMarginEnd(dp(GAP_DP));
        params.bottomMargin = dp(GAP_DP);
        return params;
    }

    private void addDivider(@NonNull WrapRow row) {
        row.addView(new View(getContext()), cell(0));
    }

    @NonNull
    private TextView label(@NonNull Context context, int text) {
        TextView label = new TextView(context);
        label.setText(text);
        label.setTextColor(EditSurfaceLook.withAlpha(EditSurfaceLook.ink(context), 0xB0));
        label.setTextSize(12f);
        label.setSingleLine(true);
        label.setPadding(0, 0, 0, dp(4));
        return label;
    }

    @NonNull
    private View buildAdd(@NonNull Context context, boolean home) {
        TextView plus = new TextView(context);
        plus.setText("+");
        plus.setTextSize(24f);
        plus.setGravity(Gravity.CENTER);
        plus.setTextColor(EditSurfaceLook.ink(context));
        plus.setBackground(EditSurfaceLook.ring(context, false, dp(CARD_RADIUS_DP)));
        plus.setContentDescription(context.getString(home ? R.string.pages_view_add_home_page
            : R.string.pages_view_add_workspace));
        plus.setOnClickListener(v -> mListener.onAdd(home, v));
        return plus;
    }

    @NonNull
    private View buildCard(@NonNull Context context, @NonNull PagesModel model,
                           @NonNull PagesModel.Item item) {
        FrameLayout card = new FrameLayout(context);
        float radius = dp(CARD_RADIUS_DP);
        card.setBackground(EditSurfaceLook.raisedPill(context, false, radius));
        card.setForeground(item.front ? EditSurfaceLook.ring(context, true, radius) : null);
        card.setTag(item);
        int ink = EditSurfaceLook.ink(context);
        if (item.facts != null) {
            CardView picture = new CardView(context, ink, EditSurfaceLook.accent(context));
            picture.setFacts(item.facts);
            FrameLayout.LayoutParams p = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(CARD_HEIGHT_DP) / 2, Gravity.TOP);
            p.setMargins(dp(6), dp(6), dp(6), 0);
            card.addView(picture, p);
        }
        TextView text = new TextView(context);
        text.setText(label(context, item));
        text.setTextColor(ink);
        text.setTextSize(12f);
        text.setGravity(Gravity.CENTER);
        text.setSingleLine(true);
        text.setEllipsize(android.text.TextUtils.TruncateAt.MIDDLE);
        FrameLayout.LayoutParams textParams = new FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT,
            item.facts != null ? Gravity.BOTTOM : Gravity.CENTER);
        textParams.setMargins(dp(4), 0, dp(4), item.facts != null ? dp(8) : 0);
        card.addView(text, textParams);
        card.setContentDescription(text.getText());
        card.setOnTouchListener(new CardTouch(item, model.canMove(item)));
        // A tap and a hold are the card's click and long click, so accessibility services offer both.
        card.setOnClickListener(v -> mListener.onGo(item));
        card.setOnLongClickListener(v -> {
            mListener.onHold(item, v);
            return true;
        });
        return card;
    }

    /** A card's name: a Home page's, the Display's, or a Workspace's. */
    @NonNull
    static String label(@NonNull Context context, @NonNull PagesModel.Item item) {
        return item.home ? homeLabel(context, item) : workspaceLabel(context, item);
    }

    @NonNull
    static String homeLabel(@NonNull Context context, @NonNull PagesModel.Item item) {
        return item.name != null ? item.name : context.getString(R.string.overview_stack_home_page, item.index + 1);
    }

    @NonNull
    static String workspaceLabel(@NonNull Context context, @NonNull PagesModel.Item item) {
        if (item.display) return context.getString(R.string.display_place_name);
        return item.name != null
            ? context.getString(R.string.overview_stack_workspace_named, item.shownNumber, item.name)
            : context.getString(R.string.overview_stack_workspace, item.shownNumber);
    }

    /** The slot centres, in screen px, of the cards of row {@code rowIndex} (x and y; a row wraps). */
    private int fillCentres(int rowIndex) {
        List<View> views = mCards.get(rowIndex);
        if (mCentres.length < views.size()) {
            mCentres = new float[views.size()];
            mMiddles = new float[views.size()];
        }
        for (int i = 0; i < views.size(); i++) {
            View v = views.get(i);
            v.getLocationOnScreen(mAt);
            mCentres[i] = mAt[0] - v.getTranslationX() + v.getWidth() / 2f;
            mMiddles[i] = mAt[1] - v.getTranslationY() + v.getHeight() / 2f;
        }
        return views.size();
    }

    /** One card's gesture: a tap goes in, a hold asks its menu, a drag along the row reorders. */
    private final class CardTouch implements OnTouchListener {
        @NonNull private final PagesModel.Item mItem;
        private final boolean mMovable;
        private float mDownX;
        private float mDownY;
        private boolean mDragging;
        private boolean mHeld;
        private int mRow;
        private int mFrom;
        private int mTarget = -1;
        private float mLastX;
        private float mLastY;
        private int mScrollAtDown;
        private long mLastEdgeMs;
        private boolean mEdgePosted;
        @Nullable private View mCard;
        private final Runnable mHold = this::onHold;
        private final Runnable mEdge = () -> {
            mEdgePosted = false;
            if (mDragging) edgeScroll();
        };

        CardTouch(@NonNull PagesModel.Item item, boolean movable) {
            mItem = item;
            mMovable = movable;
        }

        private void onHold() {
            View card = mCard;
            if (card == null || mDragging) return;
            mHeld = true;
            Haptics.tick(card, HapticFeedbackConstants.LONG_PRESS);
            mListener.onHold(mItem, card);
        }

        @Override
        public boolean onTouch(@NonNull View v, @NonNull MotionEvent event) {
            switch (event.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    mCard = v;
                    mDownX = event.getRawX();
                    mDownY = event.getRawY();
                    mScrollAtDown = mScroller.getScrollY();
                    mDragging = false;
                    mHeld = false;
                    mTarget = -1;
                    mRow = rowOf(v);
                    mFrom = mRow < 0 ? -1 : mCards.get(mRow).indexOf(v);
                    // A card that can move keeps its drag from the scrolling sheet; the space around
                    // the cards still scrolls it.
                    if (mMovable) v.getParent().requestDisallowInterceptTouchEvent(true);
                    v.postDelayed(mHold, ViewConfiguration.getLongPressTimeout());
                    return true;
                case MotionEvent.ACTION_MOVE: {
                    if (mHeld) return true;
                    float dx = event.getRawX() - mDownX;
                    float dy = event.getRawY() - mDownY;
                    if (!mDragging) {
                        if (dx * dx + dy * dy <= (float) mSlop * mSlop) return true;
                        v.removeCallbacks(mHold);
                        if (!mMovable || mRow < 0) {
                            mHeld = true;
                            return true;
                        }
                        mDragging = true;
                        v.getParent().requestDisallowInterceptTouchEvent(true);
                        v.setScaleX(1.06f);
                        v.setScaleY(1.06f);
                        Haptics.tick(v, HapticFeedbackConstants.CLOCK_TICK);
                    }
                    mLastX = event.getRawX();
                    mLastY = event.getRawY();
                    applyDrag();
                    edgeScroll();
                    return true;
                }
                case MotionEvent.ACTION_UP: {
                    v.removeCallbacks(mHold);
                    boolean dragged = mDragging;
                    int target = mTarget;
                    reset(v);
                    if (dragged) {
                        if (target >= 0 && target != mFrom) mListener.onMove(mItem, slotIndex(target));
                    } else if (!mHeld) {
                        v.performClick();
                    }
                    return true;
                }
                case MotionEvent.ACTION_CANCEL:
                    v.removeCallbacks(mHold);
                    reset(v);
                    return true;
                default:
                    return true;
            }
        }

        /**
         * The card follows the finger, and the slot under it is ringed. A wrapped row lets it follow to
         * another line, and the sheet's scroll since the touch began is added so the card stays under
         * the finger while the cards move beneath it.
         */
        private void applyDrag() {
            View v = mCard;
            if (v == null) return;
            v.setTranslationX(mLastX - mDownX);
            boolean wrapped = v.getParent() instanceof WrapRow && ((WrapRow) v.getParent()).lines() > 1;
            float dy = mLastY - mDownY;
            v.setTranslationY(wrapped ? dy + (mScroller.getScrollY() - mScrollAtDown)
                : Math.max(-dp(LIFT_DP), Math.min(dp(LIFT_DP), dy)));
            int count = fillCentres(mRow);
            int target = PagesModel.slotAt(mCentres, mMiddles, count, mLastX, wrapped ? mLastY : Float.NaN);
            if (target != mTarget) {
                mTarget = target;
                ringTarget(mRow, mFrom, target);
            }
        }

        /**
         * A card held near the scroller's top or bottom edge scrolls the sheet that way, faster the
         * nearer the edge, so a slot beyond the visible lines can be reached; it goes on while the
         * finger rests there (one timer tick at a time, only during such a drag).
         */
        private void edgeScroll() {
            View v = mCard;
            if (v == null || !(v.getParent() instanceof WrapRow) || ((WrapRow) v.getParent()).lines() < 2) return;
            mScroller.getLocationOnScreen(mAt);
            float band = dp(EDGE_DP);
            float top = mAt[1];
            float bottom = mAt[1] + mScroller.getHeight();
            float depth = mLastY < top + band ? (top + band - mLastY) / band
                : mLastY > bottom - band ? -(mLastY - (bottom - band)) / band : 0f;
            if (depth == 0f) {
                mLastEdgeMs = 0L;
                return;
            }
            long now = android.os.SystemClock.uptimeMillis();
            long elapsed = mLastEdgeMs == 0L ? 16L : Math.max(1L, Math.min(48L, now - mLastEdgeMs));
            mLastEdgeMs = now;
            float speed = Math.min(1f, Math.abs(depth)) * dp(EDGE_SPEED_DP_PER_S) * elapsed / 1000f;
            int step = Math.max(1, Math.round(speed)) * (depth > 0f ? -1 : 1);
            int before = mScroller.getScrollY();
            mScroller.scrollBy(0, step);
            if (mScroller.getScrollY() == before) {
                // At the sheet's limit nothing can change: the ticks stop until the finger moves again.
                mLastEdgeMs = 0L;
                return;
            }
            applyDrag();
            if (!mEdgePosted) {
                mEdgePosted = true;
                v.postDelayed(mEdge, EDGE_TICK_MS);
            }
        }

        /** A Home page's index counts from 0, a Workspace's number from 1. */
        private int slotIndex(int slot) {
            return mItem.home ? slot : slot + 1;
        }

        private void reset(@NonNull View v) {
            v.removeCallbacks(mEdge);
            mEdgePosted = false;
            mLastEdgeMs = 0L;
            v.setTranslationX(0f);
            v.setTranslationY(0f);
            v.setScaleX(1f);
            v.setScaleY(1f);
            ringTarget(mRow, mFrom, -1);
            mDragging = false;
        }
    }

    private int rowOf(@NonNull View card) {
        for (int i = 0; i < mCards.size(); i++) if (mCards.get(i).contains(card)) return i;
        return -1;
    }

    /** The slot a drag would land on is ringed; none when {@code target} is -1 or the card's own. */
    private void ringTarget(int row, int from, int target) {
        if (row < 0 || row >= mCards.size()) return;
        List<View> views = mCards.get(row);
        float radius = dp(CARD_RADIUS_DP);
        for (int i = 0; i < views.size(); i++) {
            View v = views.get(i);
            if (!(v instanceof FrameLayout)) continue;
            // The place in front keeps its ring; the slot a drag would land on takes one too.
            boolean ringed = (i == target && i != from)
                || (v.getTag() instanceof PagesModel.Item && ((PagesModel.Item) v.getTag()).front);
            ((FrameLayout) v).setForeground(ringed ? EditSurfaceLook.ring(getContext(), true, radius) : null);
        }
    }

    /**
     * A row of cards that goes on to the next line when the next card would pass its width. A
     * {@link #SHARE} child takes an even share of the row, within the least and the most a card can
     * be; the others keep the width they ask. The end and bottom margins are the gaps.
     */
    static final class WrapRow extends ViewGroup {
        /** A cell's width: its share of the row. */
        static final int SHARE = LayoutParams.MATCH_PARENT;

        private int mLines;

        WrapRow(@NonNull Context context) {
            super(context);
        }

        /** What each {@link #SHARE} child gets of {@code available}. */
        private int share(int available) {
            int cells = 0;
            for (int i = 0; i < getChildCount(); i++) {
                MarginLayoutParams p = (MarginLayoutParams) getChildAt(i).getLayoutParams();
                available -= p.getMarginStart() + p.getMarginEnd();
                if (p.width == SHARE) cells++;
                else available -= p.width;
            }
            float density = getResources().getDisplayMetrics().density;
            int most = Math.round(CARD_MAX_DP * density);
            int share = cells > 0 ? available / cells : most;
            return Math.max(Math.round(CARD_MIN_DP * density), Math.min(most, share));
        }

        /** How many lines the last layout took. */
        int lines() {
            return mLines;
        }

        @Override
        protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
            int mode = MeasureSpec.getMode(widthMeasureSpec);
            int available = mode == MeasureSpec.UNSPECIFIED ? Integer.MAX_VALUE
                : MeasureSpec.getSize(widthMeasureSpec) - getPaddingLeft() - getPaddingRight();
            int share = share(available);
            int x = 0;
            int y = 0;
            int lineHeight = 0;
            int widest = 0;
            int lines = 0;
            for (int i = 0; i < getChildCount(); i++) {
                View child = getChildAt(i);
                MarginLayoutParams p = (MarginLayoutParams) child.getLayoutParams();
                int width = p.width == SHARE ? share : p.width;
                child.measure(MeasureSpec.makeMeasureSpec(width, MeasureSpec.EXACTLY),
                    MeasureSpec.makeMeasureSpec(p.height, MeasureSpec.EXACTLY));
                int w = width + p.getMarginStart() + p.getMarginEnd();
                int h = p.height + p.topMargin + p.bottomMargin;
                if (x > 0 && x + width + p.getMarginStart() > available) {
                    y += lineHeight;
                    x = 0;
                    lineHeight = 0;
                }
                if (x == 0) lines++;
                x += w;
                lineHeight = Math.max(lineHeight, h);
                widest = Math.max(widest, x);
            }
            mLines = lines;
            int across = mode == MeasureSpec.EXACTLY ? MeasureSpec.getSize(widthMeasureSpec)
                : Math.min(widest, available) + getPaddingLeft() + getPaddingRight();
            setMeasuredDimension(across, y + lineHeight + getPaddingTop() + getPaddingBottom());
        }

        @Override
        protected void onLayout(boolean changed, int l, int t, int r, int b) {
            int available = r - l - getPaddingLeft() - getPaddingRight();
            boolean rtl = getLayoutDirection() == LAYOUT_DIRECTION_RTL;
            int x = 0;
            int y = getPaddingTop();
            int lineHeight = 0;
            for (int i = 0; i < getChildCount(); i++) {
                View child = getChildAt(i);
                MarginLayoutParams p = (MarginLayoutParams) child.getLayoutParams();
                int width = child.getMeasuredWidth();
                int w = width + p.getMarginStart() + p.getMarginEnd();
                if (x > 0 && x + width + p.getMarginStart() > available) {
                    y += lineHeight;
                    x = 0;
                    lineHeight = 0;
                }
                int start = x + p.getMarginStart();
                int left = rtl ? r - l - getPaddingRight() - start - width : getPaddingLeft() + start;
                int top = y + p.topMargin;
                child.layout(left, top, left + width, top + p.height);
                x += w;
                lineHeight = Math.max(lineHeight, p.height + p.topMargin + p.bottomMargin);
            }
        }
    }
}
