package com.termux.app.controlbar.dock.editor;

import android.content.Context;
import android.content.res.Resources;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageButton;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.VisibleForTesting;

import com.termux.R;
import com.termux.app.controlbar.dock.DockItem;
import com.termux.app.controlbar.dock.DockLayoutKind;
import com.termux.app.controlbar.dock.editor.DockEditorController.Card;
import com.termux.app.controlbar.dock.editor.DockEditorController.Say;
import com.termux.app.controlbar.dock.editor.DockEditorGestures.Selection;
import com.termux.app.editmode.WidgetEditBar;
import com.termux.app.material.M3;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * The Dock editor's views, one frame in the window's EDITOR layer: the overlay over the live Dock,
 * and at the foot, directly above the Dock's card, the open card, widget editing's strip
 * ({@link WidgetEditBar}: + Button, the grid chip, Help, Undo, Revert, Done) and the context row.
 * No scrim and no top bar: the page behind stays visible and keeps its touches outside the Dock's
 * card and the editor's own panels.
 */
final class DockEditorView extends FrameLayout implements DockEditorController.Screen {

    /** The room between the foot's panels and between the foot and the Dock's card, dp. */
    private static final int GAP_DP = 8;

    @NonNull private final DockEditorController mController;
    @NonNull private final DockEditorApps mApps;
    /** The sheets' glass (the host's), or null for the solid sheet fill. */
    @Nullable private final com.termux.app.surfaces.EditSurfaceLook.Glass mGlass;
    @NonNull private final DockEditorOverlay mOverlay;
    @NonNull private final LinearLayout mFoot;
    @NonNull private final FrameLayout mCardHolder;
    @NonNull private final WidgetEditBar mBar;
    @NonNull private final LinearLayout mContext;
    @NonNull private final DockEditorSheet mSheet;
    /** How far the system keyboard reaches into this layer's foot, px. */
    private int mImeOverlap;

    // The context row with nothing selected.
    @NonNull private final TextView mHome;
    @NonNull private final TextView mTerminal;
    @NonNull private final TextView mLink;
    @NonNull private final TextView mLinux;
    @NonNull private final ImageButton mKeyboard;
    // The context row with something selected.
    @NonNull private final TextView mSize;
    @NonNull private final LinearLayout mPill;
    @NonNull private final TextView mGroup;
    @NonNull private final ImageButton mGear;
    @NonNull private final ImageButton mBin;
    @NonNull private final List<View> mNothingViews = new ArrayList<>();
    @NonNull private final List<View> mSelectedViews = new ArrayList<>();
    /** The one plain line the context row holds while the Dock is a rail. */
    @NonNull private final TextView mRailLine;

    /** Stands in {@link #mCardShows} while the "Your extra keys" card is up. */
    private static final Object EXTRA_KEYS_CARD = new Object();

    private final int[] mAt = new int[2];
    private int mInsetBottom;
    private int mInsetLeft;
    private int mInsetRight;
    /** What the open card was built from: a card is built again only when this changes. */
    @Nullable private Object mCardShows;
    private boolean mRefreshPosted;
    private final Runnable mPostedRefresh = () -> {
        mRefreshPosted = false;
        refresh();
    };

    DockEditorView(@NonNull Context context, @NonNull DockEditorController controller, @NonNull DockEditorApps apps) {
        super(context);
        mController = controller;
        mApps = apps;
        Resources res = context.getResources();
        int gap = DockEditorLook.dp(context, GAP_DP);

        mOverlay = new DockEditorOverlay(context, controller, apps.dockInk());
        addView(mOverlay, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));

        mFoot = new LinearLayout(context);
        mFoot.setOrientation(LinearLayout.VERTICAL);
        LayoutParams footParams = new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT, Gravity.BOTTOM);
        addView(mFoot, footParams);

        mCardHolder = new FrameLayout(context);
        LinearLayout.LayoutParams cardParams = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT);
        cardParams.bottomMargin = gap;
        mFoot.addView(mCardHolder, cardParams);
        mCardHolder.setVisibility(GONE);

        mGlass = apps.sheetGlass();
        mBar = new WidgetEditBar(context, new WidgetEditBar.Actions() {
            @Override public void onAddWidget() { mController.openSheet(); }
            @Override public void onGridSize(@NonNull View chip) {
                if (mController.card() == Card.GRID) mController.closeCard();
                else mController.openCard(Card.GRID);
            }
            @Override public void onHelp() { mController.openCard(Card.HELP); }
            @Override public void onUndo() { mController.undo(); }
            @Override public void onRevert() { mController.revert(); }
            @Override public void onDone() { mController.close(); }
        }, mGlass);
        mBar.setWords(context.getString(R.string.dock_editor_add_chip), context.getString(R.string.dock_editor_add_label),
            context.getString(R.string.dock_editor_help_label));
        mFoot.addView(mBar, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT));

        mContext = new LinearLayout(context);
        mContext.setOrientation(LinearLayout.HORIZONTAL);
        mContext.setGravity(Gravity.CENTER_VERTICAL);
        com.termux.app.surfaces.EditSurfaceLook.sheet(mContext, mGlass,
            DockEditorLook.dp(context, DockEditorLook.CONTEXT_ROW_DP) / 2f);
        mContext.setClickable(true);
        mContext.setPadding(DockEditorLook.dp(context, 4), 0, DockEditorLook.dp(context, 4), 0);
        LinearLayout.LayoutParams contextParams = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT,
            DockEditorLook.dp(context, DockEditorLook.CONTEXT_ROW_DP));
        contextParams.topMargin = DockEditorLook.dp(context, 4);
        mFoot.addView(mContext, contextParams);

        mHome = contextChip(R.string.dock_editor_home, 0, v -> mController.chooseKind(DockLayoutKind.HOME));
        mTerminal = contextChip(R.string.dock_editor_terminal, 0, v -> mController.chooseKind(DockLayoutKind.TERMINAL));
        mLink = contextChip(R.string.dock_editor_linked, R.drawable.ic_rl_link, v -> mController.tapLink());
        mLinux = contextChip(R.string.dock_editor_linux_apps, 0, v -> mController.chooseKind(DockLayoutKind.LINUX_APPS));
        mNothingViews.add(mHome);
        mNothingViews.add(mTerminal);
        mNothingViews.add(mLink);
        mNothingViews.add(mLinux);
        View spacerA = spacer();
        mNothingViews.add(spacerA);
        int ink = DockEditorLook.ink(context);
        mKeyboard = DockEditorLook.glyphButton(context, R.drawable.ic_rl_keyboard,
            context.getString(R.string.dock_editor_show_typing), ink);
        mKeyboard.setOnClickListener(v -> mController.toggleTyping());
        mContext.addView(mKeyboard, new LinearLayout.LayoutParams(DockEditorLook.dp(context, DockEditorLook.TOUCH_DP),
            DockEditorLook.dp(context, DockEditorLook.TOUCH_DP)));
        mNothingViews.add(mKeyboard);

        mSize = contextChip(0, 0, null);
        mSize.setClickable(false);
        mSelectedViews.add(mSize);
        View spacerB = spacer();
        mSelectedViews.add(spacerB);
        mPill = new LinearLayout(context);
        mPill.setOrientation(LinearLayout.HORIZONTAL);
        mPill.setGravity(Gravity.CENTER_VERTICAL);
        // A raised pill, flat: a Physical surface's shadow pads the view by its reach, which left
        // the 44 dp row no room for the pill's own height.
        mPill.setBackground(com.termux.app.surfaces.EditSurfaceLook.raisedPill(context, false,
            DockEditorLook.dp(context, 36) / 2f));
        mGroup = DockEditorLook.text(context, "", 13);
        mGroup.setGravity(Gravity.CENTER);
        mGroup.setPadding(DockEditorLook.dp(context, 10), 0, DockEditorLook.dp(context, 6), 0);
        mGroup.setOnClickListener(v -> mController.groupOrUngroup());
        mPill.addView(mGroup, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT,
            DockEditorLook.dp(context, 36)));
        mGear = DockEditorLook.glyphButton(context, R.drawable.ic_rl_settings,
            context.getString(R.string.dock_editor_settings), ink);
        mGear.setOnClickListener(v -> mController.openCard(
            mController.selection().row >= 0 ? Card.ROW : Card.BUTTON));
        mPill.addView(mGear, new LinearLayout.LayoutParams(DockEditorLook.dp(context, 36), DockEditorLook.dp(context, 36)));
        mBin = DockEditorLook.glyphButton(context, R.drawable.ic_rl_delete,
            context.getString(R.string.dock_editor_remove), M3.error(context));
        mBin.setOnClickListener(v -> mController.removeSelected());
        mPill.addView(mBin, new LinearLayout.LayoutParams(DockEditorLook.dp(context, 36), DockEditorLook.dp(context, 36)));
        mContext.addView(mPill, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT,
            DockEditorLook.dp(context, 36)));
        mSelectedViews.add(mPill);

        mRailLine = DockEditorLook.text(context, context.getString(R.string.dock_editor_rail), 13);
        mRailLine.setGravity(Gravity.CENTER);
        mRailLine.setSingleLine(true);
        mRailLine.setEllipsize(android.text.TextUtils.TruncateAt.END);
        mRailLine.setVisibility(GONE);
        mContext.addView(mRailLine, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        mSheet = new DockEditorSheet(context, controller, apps, mOverlay, mGlass);
        addView(mSheet, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));
        mSheet.setVisibility(GONE);

        androidx.core.view.ViewCompat.setOnApplyWindowInsetsListener(this, (view, insets) -> {
            androidx.core.graphics.Insets bars = insets.getInsets(
                androidx.core.view.WindowInsetsCompat.Type.systemBars());
            mInsetBottom = bars.bottom;
            mInsetLeft = bars.left;
            mInsetRight = bars.right;
            applyIme(insets);
            refresh();
            return insets;
        });
    }

    /** The system keyboard's reach into the sheet: its card stands above the keyboard, the results between. */
    private void applyIme(@Nullable androidx.core.view.WindowInsetsCompat insets) {
        if (insets == null) return;
        getLocationInWindow(mAt);
        // Only a keyboard the launcher asked for (its system-ime Hold) moves the editor; another app's does not.
        int overlap = DockEditorSheet.imeOverlapPx(
            insets.isVisible(androidx.core.view.WindowInsetsCompat.Type.ime()) && mApps.systemImeOwned(),
            insets.getInsets(androidx.core.view.WindowInsetsCompat.Type.ime()).bottom,
            getRootView().getHeight(), mAt[1] + getHeight());
        // The sheet's area and the foot are the one mechanism: both stand above the keyboard.
        if (overlap == mImeOverlap) return;
        mImeOverlap = overlap;
        mSheet.setImeOverlap(overlap);
        placeFoot();
    }

    /** Insets are not always dispatched to this layer when the keyboard comes: read the window's own. */
    private final android.view.ViewTreeObserver.OnGlobalLayoutListener mImeWatch = () ->
        applyIme(androidx.core.view.ViewCompat.getRootWindowInsets(this));

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        getViewTreeObserver().addOnGlobalLayoutListener(mImeWatch);
    }

    @Override
    protected void onDetachedFromWindow() {
        getViewTreeObserver().removeOnGlobalLayoutListener(mImeWatch);
        super.onDetachedFromWindow();
    }

    @NonNull
    private TextView contextChip(int words, int glyph, @Nullable View.OnClickListener click) {
        TextView chip = DockEditorLook.stripChip(getContext(), glyph);
        if (words != 0) chip.setText(words);
        if (click != null) chip.setOnClickListener(click);
        mContext.addView(chip, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT,
            DockEditorLook.dp(getContext(), DockEditorLook.TOUCH_DP)));
        return chip;
    }

    @NonNull
    private View spacer() {
        View spacer = new View(getContext());
        mContext.addView(spacer, new LinearLayout.LayoutParams(0, 1, 1f));
        return spacer;
    }

    // ------------------------------------------------------------------------------ Screen

    @Override
    public void refresh() {
        if (isInLayout()) {
            if (!mRefreshPosted) {
                mRefreshPosted = true;
                post(mPostedRefresh);
            }
            return;
        }
        Context context = getContext();
        mOverlay.update();
        placeFoot();
        // The strip.
        int rows = mController.rowsShown();
        int cells = mController.layout().cells();
        mBar.setGridWords(context.getString(R.string.widget_grid_size_tab, cells, rows),
            context.getString(R.string.dock_editor_grid_label, cells, rows));
        mBar.setChanges(mController.badge(), mController.canUndo(), mController.canRevert());
        // The context row.
        Selection selection = mController.selection();
        boolean railed = mController.railed();
        boolean nothing = selection.isEmpty();
        // A rail has nothing to arrange: the strip offers only Done and the row holds one line.
        show(mBar.addChip(), !railed);
        show(mBar.gridChip(), !railed);
        show(mBar.helpButton(), !railed);
        show(mBar.undoButton(), !railed);
        show(mBar.revertButton(), !railed);
        show(mRailLine, railed);
        for (View view : mNothingViews) show(view, nothing && !railed);
        for (View view : mSelectedViews) show(view, !nothing && !railed);
        if (nothing) {
            DockLayoutKind kind = mController.kind();
            DockEditorLook.dressStripChip(mHome, kind == DockLayoutKind.HOME);
            DockEditorLook.dressStripChip(mTerminal, kind == DockLayoutKind.TERMINAL);
            DockEditorLook.dressStripChip(mLinux, kind == DockLayoutKind.LINUX_APPS);
            boolean linked = mController.linked();
            setText(mLink, context.getString(linked ? R.string.dock_editor_linked : R.string.dock_editor_link));
            mLink.setContentDescription(context.getString(linked
                ? R.string.dock_editor_linked_label : R.string.dock_editor_unlinked_label));
            boolean typing = mController.typing();
            Object glyph = mKeyboard.getTag();
            if (!(glyph instanceof Boolean) || (Boolean) glyph != typing) {
                mKeyboard.setTag(typing);
                mKeyboard.setImageResource(typing ? R.drawable.ic_rl_keyboard : R.drawable.ic_rl_keyboard_hide);
                mKeyboard.setContentDescription(context.getString(typing
                    ? R.string.dock_editor_show_down : R.string.dock_editor_show_typing));
            }
        } else if (selection.row >= 0) {
            setText(mSize, context.getString(R.string.dock_editor_row));
            show(mGroup, false);
            show(mGear, true);
        } else if (selection.items.size() == 1) {
            DockItem item = mController.itemAt(selection.single());
            int width = item == null ? 1 : item.width();
            setText(mSize, context.getResources().getQuantityString(R.plurals.dock_editor_cells, width, width));
            show(mGroup, false);
            show(mGear, item != null && !item.isBlock());
        } else {
            int count = selection.items.size();
            setText(mSize, context.getResources().getQuantityString(R.plurals.dock_editor_selected, count, count));
            setText(mGroup, context.getString(mController.selectionIsOnePill()
                ? R.string.dock_editor_ungroup : R.string.dock_editor_group));
            // Group is offered only while it can work; Ungroup while the selection is one pill.
            show(mGroup, mController.selectionIsOnePill() || mController.canGroupSelection());
            show(mGear, false);
        }
        // An open card follows what it shows.
        Card card = mController.card();
        if (card != null) {
            Object shows = DockEditorCards.shows(card, mController);
            if (!Objects.equals(shows, mCardShows)) buildCard(card);
        } else if (mController.extraKeysCardShown()) {
            // No other card or sheet is open: the extra keys are offered in the card's place.
            if (mCardShows != EXTRA_KEYS_CARD) {
                mCardHolder.removeAllViews();
                DockEditorCards.extraKeys(mCardHolder, mController);
                dressCard();
                mCardShows = EXTRA_KEYS_CARD;
                show(mCardHolder, true);
            }
        } else if (mCardShows == EXTRA_KEYS_CARD) {
            closeCard();
        }
        if (mSheet.isOpen()) mSheet.refresh();
    }

    /** The foot stands directly above the Dock's card, or at the screen's foot while there is none. */
    private void placeFoot() {
        DockEditorStage.Geometry geometry = mController.geometry();
        int gap = DockEditorLook.dp(getContext(), GAP_DP);
        int bottom = geometry.isEmpty() || getHeight() == 0
            ? mInsetBottom + gap : Math.max(gap, getHeight() - geometry.card.top + gap);
        // A card holding a focused field stands above the system keyboard.
        if (mImeOverlap > 0) bottom = Math.max(bottom, mImeOverlap + gap);
        LayoutParams params = (LayoutParams) mFoot.getLayoutParams();
        int left = mInsetLeft + gap;
        int right = mInsetRight + gap;
        if (params.bottomMargin != bottom || params.leftMargin != left || params.rightMargin != right) {
            params.bottomMargin = bottom;
            params.leftMargin = left;
            params.rightMargin = right;
            mFoot.setLayoutParams(params);
        }
    }

    private static void show(@NonNull View view, boolean shown) {
        int visibility = shown ? VISIBLE : GONE;
        if (view.getVisibility() != visibility) view.setVisibility(visibility);
    }

    private static void setText(@NonNull TextView view, @NonNull CharSequence text) {
        if (!android.text.TextUtils.equals(view.getText(), text)) view.setText(text);
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        refresh();
    }

    @Override
    public void notice(@NonNull String message) {
        com.termux.app.notice.AppNotice.show(getContext(), message);
    }

    @Override
    public void say(@NonNull Say what) {
        int words;
        switch (what) {
            case COPIED: words = R.string.dock_editor_copied; break;
            case NO_EMPTY_ROW: words = R.string.dock_editor_no_empty_row; break;
            case BUTTON_GONE: words = R.string.dock_editor_button_gone; break;
            case NOT_ALLOWED: words = R.string.dock_editor_not_allowed; break;
            case NO_ROW_SHOWS: words = R.string.dock_editor_no_row_shows; break;
            case NO_ROW_FOR_PAGE:
            default: words = R.string.dock_editor_no_turning_row; break;
        }
        com.termux.app.notice.AppNotice.show(getContext(), getContext().getString(words));
    }

    @Override
    public void showCard(@NonNull Card card) {
        buildCard(card);
    }

    /** The card just built wears the sheet look: the glass of the sheets, else the solid fill. */
    private void dressCard() {
        View card = mCardHolder.getChildAt(0);
        if (card == null) return;
        com.termux.app.surfaces.EditSurfaceLook.sheet(card, mGlass,
            DockEditorLook.dp(getContext(), DockEditorLook.CARD_RADIUS_DP));
    }

    private void buildCard(@NonNull Card card) {
        mCardHolder.removeAllViews();
        DockEditorCards.build(card, mCardHolder, mController, mApps);
        dressCard();
        mCardShows = DockEditorCards.shows(card, mController);
        show(mCardHolder, true);
    }

    @Override
    public void closeCard() {
        mCardHolder.removeAllViews();
        mCardShows = null;
        show(mCardHolder, false);
    }

    @Override
    public void showSheet() {
        mSheet.open();
    }

    @Override
    public void closeSheet() {
        mSheet.close();
    }

    @Override
    public void dispose() {
        removeCallbacks(mPostedRefresh);
        mSheet.closeImmediate();
        if (getParent() instanceof ViewGroup) ((ViewGroup) getParent()).removeView(this);
    }

    @VisibleForTesting @NonNull WidgetEditBar bar() { return mBar; }
    @VisibleForTesting @NonNull DockEditorOverlay overlay() { return mOverlay; }
    @VisibleForTesting @NonNull DockEditorSheet sheet() { return mSheet; }
    @VisibleForTesting @NonNull View pill() { return mPill; }
    @VisibleForTesting @NonNull View gear() { return mGear; }
    @VisibleForTesting @NonNull View bin() { return mBin; }
    @VisibleForTesting @NonNull View contextRow() { return mContext; }
}
