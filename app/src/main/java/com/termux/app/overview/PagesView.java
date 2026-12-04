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
 * kind, name and removal. It only draws and reads touches; {@link PagesSheet} carries the answers
 * out. The sheet wears the edit surfaces' glass through the shared {@link EditSurfaceLook.Dresser}.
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
        /** The + at the end of Home's row ({@code home}) or of the Workspaces' was tapped. */
        void onAdd(boolean home);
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

    @NonNull private final Listener mListener;
    @NonNull private final EditSurfaceLook.Dresser mDresser;
    @NonNull private final LinearLayout mSheet;
    private final float mDensity;
    private final int mSlop;
    @NonNull private final int[] mAt = new int[2];
    @NonNull private final List<List<View>> mCards = new ArrayList<>();
    @NonNull private float[] mCentres = new float[8];
    @Nullable private PagesModel mModel;
    private boolean mOneRow;
    private boolean mHomeAdd = true;
    private int mBuiltWidth = -1;

    PagesView(@NonNull Context context, @NonNull EditSurfaceLook.Dresser dresser,
              @NonNull Listener listener) {
        super(context);
        mDresser = dresser;
        mListener = listener;
        mDensity = context.getResources().getDisplayMetrics().density;
        mSlop = ViewConfiguration.get(context).getScaledTouchSlop();
        setBackgroundColor(EditSurfaceLook.scrim(context));
        setClickable(true);
        setOnClickListener(v -> mListener.onDismiss());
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
        addView(mSheet, params);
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
        mBuiltWidth = -1;
        if (getWidth() > 0) rebuild();
        else requestLayout();
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        if (mModel != null && w > 0 && w != mBuiltWidth) rebuild();
    }

    private int dp(float value) {
        return Math.round(value * mDensity);
    }

    private void rebuild() {
        PagesModel model = mModel;
        if (model == null) return;
        mBuiltWidth = getWidth();
        mSheet.removeAllViews();
        mCards.clear();
        Context context = getContext();
        int inner = Math.max(0, getWidth() - 2 * dp(SHEET_PAD_DP) * 2);
        if (mOneRow) {
            int cells = model.homePages().size() + model.workspaces().size() + (mHomeAdd ? 1 : 0) + 1;
            int width = cardWidth(inner, cells, 1);
            LinearLayout row = newRow(context);
            addGroup(row, model, model.homePages(), mHomeAdd, true, width);
            addDivider(row);
            addGroup(row, model, model.workspaces(), true, false, width);
            mSheet.addView(row);
        } else {
            addSection(model, model.homePages(), mHomeAdd, true, inner, R.string.overview_stack_home);
            addSection(model, model.workspaces(), true, false, inner, R.string.pages_view_workspaces);
        }
        mDresser.sync(mSheet);
    }

    private void addSection(@NonNull PagesModel model, @NonNull List<PagesModel.Item> items, boolean add,
                            boolean home, int inner, int heading) {
        Context context = getContext();
        if (!home || mSheet.getChildCount() > 0) {
            // A gap between the sections, not a rule.
            mSheet.addView(new View(context), new LinearLayout.LayoutParams(1, dp(GAP_DP * 2)));
        }
        mSheet.addView(label(context, heading));
        LinearLayout row = newRow(context);
        int cells = items.size() + (add ? 1 : 0);
        addGroup(row, model, items, add, home, cardWidth(inner, cells, 0));
        mSheet.addView(row);
    }

    @NonNull
    private LinearLayout newRow(@NonNull Context context) {
        LinearLayout row = new LinearLayout(context);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        return row;
    }

    private void addGroup(@NonNull LinearLayout row, @NonNull PagesModel model,
                          @NonNull List<PagesModel.Item> items, boolean add, boolean home, int width) {
        Context context = getContext();
        List<View> views = new ArrayList<>(items.size());
        for (PagesModel.Item item : items) {
            View card = buildCard(context, model, item, width);
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(width, dp(CARD_HEIGHT_DP));
            params.setMarginEnd(dp(GAP_DP));
            row.addView(card, params);
            views.add(card);
        }
        mCards.add(views);
        if (add) {
            View plus = buildAdd(context, home);
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(width, dp(CARD_HEIGHT_DP));
            params.setMarginEnd(dp(GAP_DP));
            row.addView(plus, params);
        }
    }

    private void addDivider(@NonNull LinearLayout row) {
        row.addView(new View(getContext()), new LinearLayout.LayoutParams(dp(GAP_DP), 1));
    }

    /** One card's width: the cells share the row, within the least and the most a card can be. */
    private int cardWidth(int inner, int cells, int extraGaps) {
        int gaps = (cells + extraGaps) * dp(GAP_DP);
        int share = cells > 0 ? (inner - gaps) / cells : dp(CARD_MAX_DP);
        return Math.max(dp(CARD_MIN_DP), Math.min(dp(CARD_MAX_DP), share));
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
        plus.setOnClickListener(v -> mListener.onAdd(home));
        return plus;
    }

    @NonNull
    private View buildCard(@NonNull Context context, @NonNull PagesModel model,
                           @NonNull PagesModel.Item item, int width) {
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
        text.setText(item.home ? homeLabel(context, item) : workspaceLabel(context, item));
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
        return card;
    }

    @NonNull
    static String homeLabel(@NonNull Context context, @NonNull PagesModel.Item item) {
        return item.name != null ? item.name : context.getString(R.string.overview_stack_home_page, item.index + 1);
    }

    @NonNull
    static String workspaceLabel(@NonNull Context context, @NonNull PagesModel.Item item) {
        return item.name != null
            ? context.getString(R.string.overview_stack_workspace_named, item.index, item.name)
            : context.getString(R.string.overview_stack_workspace, item.index);
    }

    /** The row's slot centres along x, in screen px, for the cards of row {@code rowIndex}. */
    private int fillCentres(int rowIndex) {
        List<View> views = mCards.get(rowIndex);
        if (mCentres.length < views.size()) mCentres = new float[views.size()];
        for (int i = 0; i < views.size(); i++) {
            View v = views.get(i);
            v.getLocationOnScreen(mAt);
            mCentres[i] = mAt[0] - v.getTranslationX() + v.getWidth() / 2f;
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
        @Nullable private View mCard;
        private final Runnable mHold = this::onHold;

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
                    mDragging = false;
                    mHeld = false;
                    mTarget = -1;
                    mRow = rowOf(v);
                    mFrom = mRow < 0 ? -1 : mCards.get(mRow).indexOf(v);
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
                    v.setTranslationX(dx);
                    v.setTranslationY(Math.max(-dp(LIFT_DP), Math.min(dp(LIFT_DP), dy)));
                    int count = fillCentres(mRow);
                    int target = PagesModel.slotAt(mCentres, count, event.getRawX());
                    if (target != mTarget) {
                        mTarget = target;
                        ringTarget(mRow, mFrom, target);
                    }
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
                        mListener.onGo(mItem);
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

        /** A Home page's index counts from 0, a Workspace's number from 1. */
        private int slotIndex(int slot) {
            return mItem.home ? slot : slot + 1;
        }

        private void reset(@NonNull View v) {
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
}
