package com.termux.app.controlbar.dock.editor;

import android.content.Context;
import android.content.res.ColorStateList;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.ViewGroup;
import android.view.View;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.coordinatorlayout.widget.CoordinatorLayout;

import com.google.android.material.bottomsheet.BottomSheetDragHandleView;
import com.google.android.material.bottomsheet.BottomSheetBehavior;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.chip.Chip;
import com.google.android.material.chip.ChipGroup;
import com.google.android.material.shape.MaterialShapeDrawable;
import com.google.android.material.shape.ShapeAppearanceModel;
import com.google.android.material.textfield.TextInputLayout;
import com.termux.R;
import com.termux.app.controlbar.dock.DockAct;
import com.termux.app.controlbar.dock.DockButton;
import com.termux.app.controlbar.dock.edit.DockPickerCatalogue;
import com.termux.app.material.M3;
import com.termux.app.material.ModalSheetMotion;
import com.termux.app.material.ModalSheetSlide;
import com.termux.app.controlbar.dock.DockBlock;
import com.termux.app.window.FirstLayout;

import java.util.List;

/**
 * The Dock editor's "Add button" sheet, dressed as widget editing's picker
 * ({@code WidgetPickerSheetView}): a scrim, a card from the foot with top corners, the grabber, a
 * title with ✕, the search field, one line saying what a tap does, and the groups: Keys (with the
 * modifiers), Text, Actions, Apps and blocks. A tap adds to the Dock at once, or, while the Button
 * card picks a tap or a swipe up, fills that. A long press on a chip picks it up: the card steps
 * aside and the finger carries it over the Dock ({@link DockEditorOverlay#setHold}) until it
 * lifts. The card follows a drag down from its grabber or header and settles open or closed on
 * the stock bottom-sheet behavior's thresholds, as the widget picker's does; the slide in and out
 * is {@link ModalSheetSlide}'s.
 */
final class DockEditorSheet extends CoordinatorLayout {

    /** The sheet's share of the screen's height at most. */
    private static final float MAX_SHARE = 0.6f;
    /** The dim behind the card at rest. */
    private static final float SCRIM_ALPHA = 0.32f;

    @NonNull private final DockEditorController mController;
    @NonNull private final DockEditorApps mApps;
    @NonNull private final DockEditorOverlay mOverlay;
    @NonNull private final View mScrim;
    @NonNull private final LinearLayout mSheet;
    @NonNull private final ModalSheetSlide mSlide;
    @NonNull private final BottomSheetBehavior.BottomSheetCallback mBehaviorCallback;
    @NonNull private BottomSheetBehavior<LinearLayout> mBehavior;
    @NonNull private final TextView mNothing;
    private boolean mOpen;
    @Nullable private final com.termux.app.surfaces.EditSurfaceLook.Glass mGlass;
    private final float mCorner;
    /** The keyboard is up with the search field focused: the card fills the room above the keyboard. */
    private boolean mFillRoom;
    /** The finger the card follows ({@link DockEditorHoldTouch#followed}): a hold follows that finger alone. */
    private int mPointerId;
    /** A chip is held over the Dock: the card is out of sight and this view owns the touch until it lifts. */
    private boolean mHolding;
    private boolean mCancelChild;
    @NonNull private CharSequence mHeldLabel = "";
    private float mTouchX;
    private float mTouchY;
    @NonNull private final TextView mTitle;
    @NonNull private final EditText mSearch;
    @NonNull private final TextView mLine;
    @NonNull private final LinearLayout mGroups;
    @NonNull private String mQuery = "";
    /** What the groups were built from; built again only when it changes. */
    @Nullable private Object mShown;

    DockEditorSheet(@NonNull Context context, @NonNull DockEditorController controller, @NonNull DockEditorApps apps,
                    @NonNull DockEditorOverlay overlay,
                    @Nullable com.termux.app.surfaces.EditSurfaceLook.Glass glass) {
        super(context);
        mController = controller;
        mApps = apps;
        mOverlay = overlay;
        mScrim = new View(context);
        mScrim.setBackgroundColor(com.termux.app.surfaces.EditSurfaceLook.scrim(context));
        mScrim.setAlpha(0f);
        mScrim.setContentDescription(context.getString(R.string.dock_editor_close));
        mScrim.setOnClickListener(v -> mController.closeSheet());
        addView(mScrim, new CoordinatorLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));

        mSheet = new LinearLayout(context) {
            @Override
            protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
                int most = Math.round(getResources().getDisplayMetrics().heightPixels * MAX_SHARE);
                int room = MeasureSpec.getSize(heightMeasureSpec);
                if (room > 0) most = Math.min(most, room);
                // The keyboard is up on the search field: the card takes all the room above it.
                if (mFillRoom && room > 0) {
                    super.onMeasure(widthMeasureSpec, MeasureSpec.makeMeasureSpec(room, MeasureSpec.EXACTLY));
                    return;
                }
                super.onMeasure(widthMeasureSpec, MeasureSpec.makeMeasureSpec(most, MeasureSpec.AT_MOST));
            }
        };
        mSheet.setOrientation(LinearLayout.VERTICAL);
        mSheet.setClickable(true);
        mGlass = glass;
        mCorner = DockEditorLook.dp(context, ModalSheetMotion.TOP_CORNER_DP);
        // Closed, the sheet wears no glass (a Live slot); it takes it as it opens.
        com.termux.app.surfaces.EditSurfaceLook.closeSheet(mSheet, null, mCorner, true);
        mSheet.addView(new BottomSheetDragHandleView(context), new LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));
        LinearLayout header = new LinearLayout(context);
        header.setGravity(Gravity.CENTER_VERTICAL);
        int pad = DockEditorLook.dp(context, 16);
        header.setPadding(pad, 0, DockEditorLook.dp(context, 8), 0);
        mTitle = new TextView(context);
        M3.textAppearance(mTitle, com.google.android.material.R.attr.textAppearanceTitleLarge);
        mTitle.setTextColor(M3.onSurface(context));
        mTitle.setSingleLine(true);
        mTitle.setEllipsize(android.text.TextUtils.TruncateAt.END);
        header.addView(mTitle, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1));
        MaterialButton close = new MaterialButton(context, null,
            com.google.android.material.R.attr.materialIconButtonStyle);
        close.setIconResource(R.drawable.ic_rl_close);
        close.setContentDescription(context.getString(R.string.dock_editor_close));
        close.setOnClickListener(v -> mController.closeSheet());
        header.addView(close, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT,
            LinearLayout.LayoutParams.WRAP_CONTENT));
        mSheet.addView(header);

        TextInputLayout searchLayout = new TextInputLayout(context, null,
            com.google.android.material.R.attr.textInputFilledStyle);
        // A plain hint: shown while empty, gone while there is text, back when cleared. No floating label.
        searchLayout.setHintEnabled(false);
        mSearch = new com.google.android.material.textfield.TextInputEditText(searchLayout.getContext());
        mSearch.setSingleLine(true);
        mSearch.setHint(R.string.dock_editor_search);
        mSearch.setImeOptions(android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH);
        // Inert until touched, as the widget picker's: being on screen takes no focus and no keyboard.
        mSearch.setFocusable(false);
        mSearch.setOnClickListener(v -> {
            if (mSearch.isFocusable()) return;
            mApps.onSystemImeRequested();
            mSearch.setFocusableInTouchMode(true);
            mSearch.setFocusable(true);
            mSearch.requestFocus();
            android.view.inputmethod.InputMethodManager imm = (android.view.inputmethod.InputMethodManager)
                context.getSystemService(Context.INPUT_METHOD_SERVICE);
            if (imm != null) imm.showSoftInput(mSearch, 0);
        });
        mSearch.setOnFocusChangeListener((v, focused) -> {
            if (focused) mApps.onSystemImeRequested();
            updateFill();
        });
        mSearch.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) { }
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) { }
            @Override public void afterTextChanged(Editable value) {
                mQuery = DockEditorSearch.query(value);
                refresh();
            }
        });
        searchLayout.addView(mSearch, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT));
        LinearLayout.LayoutParams searchParams = new LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        searchParams.setMargins(pad, DockEditorLook.dp(context, 4), pad, DockEditorLook.dp(context, 4));
        mSheet.addView(searchLayout, searchParams);

        mLine = new TextView(context);
        mLine.setText(R.string.dock_editor_sheet_line);
        M3.textAppearance(mLine, com.google.android.material.R.attr.textAppearanceBodyMedium);
        mLine.setTextColor(M3.onSurfaceVariant(context));
        mLine.setPadding(pad, DockEditorLook.dp(context, 4), pad, DockEditorLook.dp(context, 8));
        mSheet.addView(mLine);

        ScrollView scroll = new ScrollView(context);
        mGroups = new LinearLayout(context);
        mGroups.setOrientation(LinearLayout.VERTICAL);
        mGroups.setPadding(pad, 0, pad, pad);
        scroll.addView(mGroups);
        mSheet.addView(scroll, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));
        mNothing = new TextView(context);
        mNothing.setText(R.string.dock_editor_nothing_matches);
        M3.textAppearance(mNothing, com.google.android.material.R.attr.textAppearanceBodyMedium);
        mNothing.setTextColor(M3.onSurfaceVariant(context));
        mNothing.setPadding(0, DockEditorLook.dp(context, 16), 0, DockEditorLook.dp(context, 16));
        // The same drag, thresholds and settle as the widget picker's sheet: the stock behavior's.
        CoordinatorLayout.LayoutParams sheetParams = new CoordinatorLayout.LayoutParams(
            CoordinatorLayout.LayoutParams.MATCH_PARENT, CoordinatorLayout.LayoutParams.WRAP_CONTENT);
        mBehavior = new BottomSheetBehavior<>();
        mBehavior.setHideable(true);
        mBehavior.setSkipCollapsed(true);
        mBehavior.setFitToContents(true);
        mBehavior.setDraggable(true);
        mBehavior.setState(BottomSheetBehavior.STATE_HIDDEN);
        mBehaviorCallback = new BottomSheetBehavior.BottomSheetCallback() {
            @Override public void onStateChanged(@NonNull View bottomSheet, int newState) {
                if (newState != BottomSheetBehavior.STATE_HIDDEN) return;
                boolean dragged = mOpen;
                finishClosing();
                if (dragged) mController.closeSheet();
            }
            @Override public void onSlide(@NonNull View bottomSheet, float slideOffset) {
                // A layout mid-slide reports the card's resting offset; the slide owns the dim.
                if (mSlide.isRunning() || mHolding) return;
                mScrim.setAlpha(SCRIM_ALPHA * Math.max(0f, Math.min(1f, 1f + slideOffset)));
            }
        };
        mBehavior.addBottomSheetCallback(mBehaviorCallback);
        mSlide = new ModalSheetSlide(mSheet, this::onSlideFrame);
        sheetParams.setBehavior(mBehavior);
        addView(mSheet, sheetParams);
        setVisibility(GONE);
    }

    private void onSlideFrame() {
        mScrim.setAlpha(SCRIM_ALPHA * mSlide.scrimAlpha());
    }

    boolean isOpen() {
        return mOpen;
    }

    /**
     * How much of this area's foot the system keyboard covers: its reach up from the window's bottom
     * less the band of the window below the area's own bottom (0 when the window was already
     * resized for it, or it is not up).
     */
    static int imeOverlapPx(boolean imeVisible, int imeBottomPx, int windowHeightPx, int areaBottomInWindowPx) {
        if (!imeVisible || imeBottomPx <= 0) return 0;
        return Math.max(0, imeBottomPx - Math.max(0, windowHeightPx - areaBottomInWindowPx));
    }

    /**
     * The sheet stands above the keyboard: this view's foot is raised by {@code overlapPx}, so the
     * results stay between the search field and the keyboard.
     */
    void setImeOverlap(int overlapPx) {
        int bottom = Math.max(0, overlapPx);
        ViewGroup.LayoutParams raw = getLayoutParams();
        if (!(raw instanceof ViewGroup.MarginLayoutParams)) return;
        ViewGroup.MarginLayoutParams params = (ViewGroup.MarginLayoutParams) raw;
        if (params.bottomMargin != bottom) {
            params.bottomMargin = bottom;
            setLayoutParams(params);
        }
        updateFill();
    }

    /** The card fills the room only while the keyboard is up on the search field. */
    private void updateFill() {
        boolean fill = imeOverlap() > 0 && mSearch.hasFocus();
        if (fill == mFillRoom) return;
        mFillRoom = fill;
        mSheet.requestLayout();
    }

    @androidx.annotation.VisibleForTesting
    @NonNull EditText search() { return mSearch; }

    @androidx.annotation.VisibleForTesting
    @NonNull View card() { return mSheet; }

    @androidx.annotation.VisibleForTesting
    int imeOverlap() {
        ViewGroup.LayoutParams raw = getLayoutParams();
        return raw instanceof ViewGroup.MarginLayoutParams ? ((ViewGroup.MarginLayoutParams) raw).bottomMargin : 0;
    }

    void open() {
        mShown = null;
        refresh();
        if (mOpen) return;
        mOpen = true;
        mHolding = false;
        com.termux.app.surfaces.EditSurfaceLook.sheet(mSheet, mGlass, mCorner, true);
        mBehavior = ModalSheetSlide.armExpanded(mSheet, mBehavior, mBehaviorCallback);
        setVisibility(VISIBLE);
        mSheet.setVisibility(VISIBLE);
        if (mSlide.isRunning()) {
            mSlide.slideIn(null);
        } else {
            mScrim.setAlpha(0f);
            FirstLayout.beforeNextDraw(this, this::slideInOnFirstDraw);
        }
    }

    /** The first frame: the card slides in unless it closed meanwhile. */
    private void slideInOnFirstDraw() {
        if (!mOpen) return;
        mSlide.slideIn(null);
        mScrim.setAlpha(SCRIM_ALPHA * mSlide.scrimAlpha());
    }

    void close() {
        if (!mOpen) return;
        mOpen = false;
        leaveSearch();
        if (mHolding) {
            // Placed (or the editor closed) from the held touch: the card has nothing left to show.
            finishClosing();
            return;
        }
        mSlide.slideOut(this::finishClosing);
    }

    /** Gone at once, for the editor closing. */
    void closeImmediate() {
        mOpen = false;
        leaveSearch();
        mSlide.cancel();
        finishClosing();
    }

    /** The card has settled out of sight, by a slide or a drag. */
    private void finishClosing() {
        mOpen = false;
        mHolding = false;
        mOverlay.clearHold();
        leaveSearch();
        mSheet.setVisibility(VISIBLE);
        mScrim.setAlpha(0f);
        setVisibility(GONE);
        mSlide.reset();
        com.termux.app.surfaces.EditSurfaceLook.closeSheet(mSheet, mGlass, mCorner, true);
    }

    /** The keyboard goes with the sheet, and the field is inert again with nothing typed. */
    private void leaveSearch() {
        if (mSearch.hasFocus()) {
            android.view.inputmethod.InputMethodManager imm = (android.view.inputmethod.InputMethodManager)
                getContext().getSystemService(Context.INPUT_METHOD_SERVICE);
            if (imm != null) imm.hideSoftInputFromWindow(mSearch.getWindowToken(), 0);
            mSearch.clearFocus();
        }
        mSearch.setFocusable(false);
        if (mSearch.length() > 0) mSearch.setText("");
    }

    // ------------------------------------------------------------------------------ hold to place

    /** A chip was long-pressed: it is picked up when the controller allows it. */
    private boolean startHold(@NonNull CharSequence label, @Nullable DockButton button, @Nullable DockBlock block) {
        if (mHolding || !mController.beginHold(button, block)) return false;
        mHolding = true;
        mCancelChild = true;
        mHeldLabel = label;
        mSheet.setVisibility(INVISIBLE);
        mScrim.setAlpha(0f);
        mOverlay.setHold(mHeldLabel, mTouchX, mTouchY, mController.holdAt(mTouchX, mTouchY));
        return true;
    }

    /** The held touch ended without a place: the card comes back. */
    private void endHold() {
        mHolding = false;
        mOverlay.clearHold();
        mSheet.setVisibility(VISIBLE);
        mScrim.setAlpha(SCRIM_ALPHA);
    }

    @Override
    public boolean dispatchTouchEvent(MotionEvent event) {
        int action = event.getActionMasked();
        if (!mHolding) {
            int acting = event.getActionIndex();
            int other = event.getPointerCount() > 1 ? event.getPointerId(acting == 0 ? 1 : 0)
                : event.getPointerId(acting);
            mPointerId = DockEditorHoldTouch.followed(action, mPointerId, event.getPointerId(acting), other);
            if (action == MotionEvent.ACTION_DOWN || action == MotionEvent.ACTION_MOVE
                || action == MotionEvent.ACTION_POINTER_UP) {
                // Where the followed finger is: a chip picked up starts from there.
                int index = event.findPointerIndex(mPointerId);
                if (index >= 0) {
                    mTouchX = event.getX(index);
                    mTouchY = event.getY(index);
                }
            }
            // A touch that lands on the card while it slides stops the slide, so a drag starts from rest.
            if (action == MotionEvent.ACTION_DOWN && mSlide.isRunning()) mSlide.end();
            return super.dispatchTouchEvent(event);
        }
        if (mCancelChild) {
            // The chip that was pressed gets its cancel once, and the touch is ours from here.
            mCancelChild = false;
            MotionEvent cancel = MotionEvent.obtain(event);
            cancel.setAction(MotionEvent.ACTION_CANCEL);
            super.dispatchTouchEvent(cancel);
            cancel.recycle();
        }
        int index = event.findPointerIndex(mPointerId);
        switch (DockEditorHoldTouch.of(action, mPointerId, event.getPointerId(event.getActionIndex()), index)) {
            case MOVE: {
                float x = event.getX(index);
                float y = event.getY(index);
                mOverlay.setHold(mHeldLabel, x, y, mController.holdAt(x, y));
                break;
            }
            case RELEASE:
                if (!mController.holdRelease(event.getX(index), event.getY(index)) && mHolding) endHold();
                break;
            case CANCEL:
                mController.holdCancel();
                endHold();
                break;
            default:
                break;
        }
        return true;
    }

    /** The groups again, when the layout, the pick or the search changed. */
    void refresh() {
        DockEditorController.Slot pick = mController.picking();
        Object shown = java.util.Arrays.asList(mController.layouts(), mController.kind(), pick, mQuery);
        if (shown.equals(mShown)) return;
        mShown = shown;
        Context context = getContext();
        mTitle.setText(pick == null ? R.string.dock_editor_sheet_title
            : pick == DockEditorController.Slot.TAP ? R.string.dock_editor_sheet_tap_title
            : R.string.dock_editor_sheet_up_title);
        mLine.setVisibility(pick == null ? VISIBLE : GONE);
        mGroups.removeAllViews();
        List<DockPickerCatalogue.Entry> entries = DockEditorSearch.filter(mController.entries(), mQuery,
            entry -> DockEditorCards.entryName(context, entry));

        ChipGroup keys = group(R.string.dock_editor_group_keys);
        for (DockPickerCatalogue.Entry entry : entries) {
            if (entry.group == DockPickerCatalogue.Group.KEYS || entry.group == DockPickerCatalogue.Group.MODIFIERS) {
                entryChip(keys, entry);
            }
        }
        ChipGroup text = group(R.string.dock_editor_group_text);
        for (DockButton own : mController.layouts().buttons().values()) {
            DockAct.Kind kind = own.tap().kind();
            if (kind != DockAct.Kind.TEXT && kind != DockAct.Kind.KEYS) continue;
            DockButton copy = DockButton.of(own.tap()).withUp(own.up()).withLabel(own.label());
            chip(text, DockEditorCards.buttonName(context, own), null, v -> mController.placeButton(copy), copy, null);
        }
        for (DockPickerCatalogue.Entry entry : entries) {
            if (DockPickerCatalogue.FORM_TEXT.equals(entry.id)) entryChip(text, entry);
        }
        chip(text, context.getString(R.string.dock_editor_combination), null, v -> mController.openCombination(), null, null);
        ChipGroup actions = group(R.string.dock_editor_group_actions);
        for (DockPickerCatalogue.Entry entry : entries) {
            if (entry.group != DockPickerCatalogue.Group.ACTIONS) continue;
            // An action that runs one of the bar's tools shows the glyph the Dock draws for it.
            android.graphics.drawable.Drawable glyph = entry.button == null ? null
                : com.termux.app.controlbar.ControlBar.toolGlyph(context, entry.button.tap());
            if (glyph == null) {
                entryChip(actions, entry);
            } else {
                chipImpl(actions, DockEditorCards.entryName(context, entry), glyph, true, true,
                    v -> mController.picked(entry), entry.button, entry.block);
            }
        }
        ChipGroup apps = group(R.string.dock_editor_group_apps);
        for (DockEditorApps.App app : mApps.pinnedApps()) {
            DockButton open = DockButton.of(DockAct.app(app.packageName, app.activity));
            chip(apps, app.label, mApps.iconOf(app), v -> mController.placeButton(open), open, null);
        }
        for (DockPickerCatalogue.Entry entry : entries) {
            if (DockPickerCatalogue.FORM_APP.equals(entry.id)) entryChip(apps, entry);
        }
        if (pick == null) {
            for (DockPickerCatalogue.Entry entry : entries) {
                if (entry.group == DockPickerCatalogue.Group.BLOCKS) entryChip(apps, entry);
            }
        }
        // A group the search left empty goes, with its title.
        for (int i = mGroups.getChildCount() - 1; i >= 1; i -= 2) {
            View body = mGroups.getChildAt(i);
            if (body instanceof ChipGroup && ((ChipGroup) body).getChildCount() == 0) {
                mGroups.removeViewAt(i);
                mGroups.removeViewAt(i - 1);
            }
        }
        if (mGroups.getChildCount() == 0 && !mQuery.isEmpty()) mGroups.addView(mNothing);
    }

    @NonNull
    private ChipGroup group(int title) {
        Context context = getContext();
        TextView head = new TextView(context);
        head.setText(title);
        M3.textAppearance(head, com.google.android.material.R.attr.textAppearanceTitleSmall);
        head.setTextColor(M3.onSurfaceVariant(context));
        head.setPadding(0, DockEditorLook.dp(context, 12), 0, DockEditorLook.dp(context, 4));
        mGroups.addView(head);
        ChipGroup chips = new ChipGroup(context);
        chips.setChipSpacingHorizontal(DockEditorLook.dp(context, 6));
        mGroups.addView(chips, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT));
        return chips;
    }

    private void entryChip(@NonNull ChipGroup group, @NonNull DockPickerCatalogue.Entry entry) {
        chipImpl(group, DockEditorCards.entryName(getContext(), entry), null, false, true,
            v -> mController.picked(entry), entry.button, entry.block);
    }

    private void chip(@NonNull ChipGroup group, @NonNull CharSequence label,
                      @Nullable android.graphics.drawable.Drawable icon, @NonNull View.OnClickListener click,
                      @Nullable DockButton button, @Nullable DockBlock block) {
        chipImpl(group, label, icon, false, false, click, button, block);
    }

    /** A chip ({@code prefiltered}: the search has kept it already); with {@code glyphOnly} it shows {@code icon} alone and {@code label} is its spoken name. */
    private void chipImpl(@NonNull ChipGroup group, @NonNull CharSequence label,
                          @Nullable android.graphics.drawable.Drawable icon, boolean glyphOnly,
                          boolean prefiltered, @NonNull View.OnClickListener click,
                          @Nullable DockButton button, @Nullable DockBlock block) {
        // Entries were filtered by legend and id already; the others (own text, apps, forms) by their label.
        if (!prefiltered && !DockEditorSearch.matches(mQuery, label)) return;
        Chip chip = new Chip(getContext());
        chip.setText(glyphOnly ? "" : label);
        chip.setContentDescription(label);
        if (glyphOnly) {
            chip.setTextStartPadding(0f);
            chip.setTextEndPadding(0f);
            chip.setChipIconTint(android.content.res.ColorStateList.valueOf(DockEditorLook.ink(getContext())));
        }
        chip.setSingleLine(true);
        chip.setEllipsize(android.text.TextUtils.TruncateAt.END);
        chip.setMaxWidth(DockEditorLook.dp(getContext(), 200));
        if (icon != null) {
            chip.setChipIcon(icon.getConstantState() != null ? icon.getConstantState().newDrawable().mutate() : icon);
            chip.setChipIconVisible(true);
        }
        chip.setOnClickListener(click);
        if (button != null || block != null) {
            // Held, a chip is picked up to be set down on a cell of the Dock; not while it picks an act.
            chip.setOnLongClickListener(v -> mController.picking() == null && startHold(label, button, block));
        }
        group.addView(chip);
    }
}
