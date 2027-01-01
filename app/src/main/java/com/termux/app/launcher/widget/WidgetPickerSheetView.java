package com.termux.app.launcher.widget;

import android.content.Context;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.FocusFinder;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.coordinatorlayout.widget.CoordinatorLayout;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.google.android.material.bottomsheet.BottomSheetBehavior;
import com.google.android.material.bottomsheet.BottomSheetDragHandleView;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.textfield.TextInputEditText;
import com.google.android.material.textfield.TextInputLayout;
import com.termux.R;
import com.termux.app.material.M3;
import com.termux.app.material.ModalSheetMotion;
import com.termux.app.material.ModalSheetSlide;

import java.util.Collections;
import java.util.List;

/**
 * Modal child sheet that never creates a window of its own: a {@link BottomSheetBehavior} sheet in
 * a {@link CoordinatorLayout} that fills the widget pane, so the stock bottom-sheet drag, swipe
 * to dismiss and nested scroll apply without the sheet taking a window (and with it, the
 * keyboard). It opens and closes by {@link ModalSheetSlide} in {@link ModalSheetMotion}'s time and
 * curves, the same as the terminal's More sheet; the behavior stays expanded and only the drag is
 * its own.
 *
 * <p>It carries one text field, for searching the catalog, and it refuses to be the thing that
 * takes the keyboard: the field is not focusable until it is tapped, and when it is, the focus is
 * announced through {@link SearchFocusListener} so the activity can hand the system IME over the
 * way it does for a text input inside a widget. Closing the sheet gives that focus straight back.
 */
public final class WidgetPickerSheetView extends CoordinatorLayout {
    /** Told when the search field takes the keyboard, and told again — with null — when it lets go. */
    public interface SearchFocusListener { void onSearchFocusChanged(@Nullable View editor); }

    private final View scrim;
    private final LinearLayout sheet;
    private BottomSheetBehavior<LinearLayout> behavior;
    private final BottomSheetBehavior.BottomSheetCallback behaviorCallback;
    private final ModalSheetSlide slide;
    private final android.graphics.Rect cardBounds = new android.graphics.Rect();
    private final TextView title;
    private final MaterialButton closeButton;
    /** The close button's cross as the theme draws it. */
    @androidx.annotation.ColorInt private final int closeInk;
    private final EditText search;
    private final TextView notice;
    private final RecyclerView list;
    private final WidgetPickerAdapter adapter;
    private final int slop;
    /** A hint lasts as long as the pane's own notice does, then the sheet's standing notice returns. */
    private static final long HINT_MS = 3500L;
    private final Runnable expireHint = this::updateNotice;
    private boolean open;
    @Nullable private SearchFocusListener searchFocusListener;
    private boolean searchFocused;
    private boolean catalogEmpty;
    private boolean loading;
    /** The Add sheet drives the notice and the list itself; the widget catalogue's own rules stand down. */
    private boolean addMode;
    @Nullable private java.util.function.Consumer<String> queryListener;
    /** While something is carried out of the sheet, every touch of the gesture goes here. */
    @Nullable private java.util.function.Consumer<MotionEvent> carryForward;
    private final LinearLayout sectionBar;
    private float downX, downY;
    private boolean scrimCandidate;
    @Nullable private java.lang.ref.WeakReference<View> previousFocus;

    private final float sheetRadiusPx;
    @Nullable private com.termux.app.surfaces.EditSurfaceLook.Glass sheetGlass;

    /**
     * The sheets' glass the picker wears (EditSurfaceLook), asked again each time it opens so a
     * glass the host only has later (Trmx starting after the pane) is worn; null keeps the solid fill.
     */
    public void setSheetGlass(@Nullable com.termux.app.surfaces.EditSurfaceLook.Glass glass) {
        if (glass == sheetGlass) return;
        // The glass worn while open is let go by the glass that dressed it, not the new one: a
        // null swapped in first would leave the old registration held until the view detaches.
        if (open) undressSheet();
        sheetGlass = glass;
        // Worn only while open (a closed sheet holds no Live slot): the next open() dresses it.
        redress();
    }

    /** The Look changed while the sheet is open: it asks for its glass again at the new numbers. */
    public void redress() {
        if (!open) return;
        dressSheet();
        inkSheet();
    }

    /** The colour {@code colors} gives a button that can be tapped: their default is a disabled one's. */
    @androidx.annotation.ColorInt
    public static int themeInk(@NonNull android.content.res.ColorStateList colors) {
        return colors.getColorForState(new int[] {android.R.attr.state_enabled}, colors.getDefaultColor());
    }

    @Nullable private Runnable onInked;

    /** Told when the sheet's words may read in other inks ({@link #ink}): what stands in it follows. */
    public void setOnInked(@Nullable Runnable listener) { onInked = listener; }

    /**
     * {@code themeInk} as words on the sheet's glass wear it. Asked over the picker's own frame, which the
     * sheet fills once it stands open: the sheet itself is on its way there while it slides.
     */
    @androidx.annotation.ColorInt
    public int ink(@androidx.annotation.ColorInt int themeInk) {
        return sheetGlass == null ? themeInk : sheetGlass.ink(this, themeInk);
    }

    /** The sheet's own words, and the rows', in the inks that read on its glass where it stands. */
    private void inkSheet() {
        int plain = M3.onSurfaceVariant(getContext());
        title.setTextColor(ink(M3.onSurface(getContext())));
        notice.setTextColor(ink(plain));
        closeButton.setIconTint(android.content.res.ColorStateList.valueOf(ink(closeInk)));
        adapter.setInks(ink(plain), ink(WidgetPickerAdapter.quiet(plain)));
        if (onInked != null) onInked.run();
    }

    @Override protected void onSizeChanged(int w, int h, int oldW, int oldH) {
        super.onSizeChanged(w, h, oldW, oldH);
        // The first opening is laid out only now, and a turned screen has another picture under the sheet.
        if (open) com.termux.app.window.FirstLayout.beforeNextDraw(this, this::inkSheet);
    }

    private void dressSheet() {
        com.termux.app.surfaces.EditSurfaceLook.sheet(sheet, sheetGlass, sheetRadiusPx, true);
    }

    public WidgetPickerSheetView(@NonNull Context context,
                                 @NonNull WidgetPickerAdapter.Listener listener) {
        super(context);
        setClipChildren(true); setClipToPadding(true); setFocusable(false);
        slop = ViewConfiguration.get(context).getScaledTouchSlop();
        scrim = new View(context); scrim.setBackgroundColor(com.termux.app.surfaces.EditSurfaceLook.scrim(context));
        scrim.setContentDescription(context.getString(R.string.widget_picker_close));
        scrim.setOnTouchListener(this::onScrimTouch);
        addView(scrim, new CoordinatorLayout.LayoutParams(
            CoordinatorLayout.LayoutParams.MATCH_PARENT, CoordinatorLayout.LayoutParams.MATCH_PARENT));
        sheet = new LinearLayout(context); sheet.setOrientation(LinearLayout.VERTICAL);
        sheet.setFocusable(false); sheet.setClickable(true);
        sheetRadiusPx = dp(ModalSheetMotion.TOP_CORNER_DP);
        dressSheet();
        sheet.addView(new BottomSheetDragHandleView(context), new LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));
        LinearLayout header = new LinearLayout(context); header.setGravity(Gravity.CENTER_VERTICAL);
        int pad = dp(SIDE_DP); header.setPadding(pad, 0, dp(8), 0);
        title = new TextView(context); title.setText(R.string.widget_picker_title);
        M3.textAppearance(title, com.google.android.material.R.attr.textAppearanceTitleLarge);
        title.setTextColor(M3.onSurface(context));
        header.addView(title, new LinearLayout.LayoutParams(0,
            LinearLayout.LayoutParams.WRAP_CONTENT, 1));
        closeButton = new MaterialButton(context, null,
            com.google.android.material.R.attr.materialIconButtonStyle);
        closeInk = themeInk(closeButton.getIconTint());
        closeButton.setIconResource(android.R.drawable.ic_menu_close_clear_cancel);
        closeButton.setContentDescription(context.getString(R.string.widget_picker_close));
        closeButton.setFocusable(true); closeButton.setFocusableInTouchMode(false);
        closeButton.setOnClickListener(view -> close());
        header.addView(closeButton, new LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT));
        sheet.addView(header);
        // The editor's one search bar: a pill, its hint inside, as the Layout tab's table has.
        TextInputLayout searchLayout = com.termux.app.editmode.add.SearchBar.box(context);
        search = buildSearchField(searchLayout);
        searchLayout.addView(search, new LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));
        LinearLayout.LayoutParams searchParams = new LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        searchParams.setMargins(pad, dp(4), pad, dp(4));
        sheet.addView(searchLayout, searchParams);
        sectionBar = new LinearLayout(context);
        sectionBar.setOrientation(LinearLayout.HORIZONTAL);
        sectionBar.setPadding(pad, 0, pad, dp(4));
        sectionBar.setVisibility(GONE);
        sheet.addView(sectionBar, new LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));
        notice = new TextView(context); notice.setTag("notice");
        notice.setPadding(pad, dp(4), pad, dp(8));
        M3.textAppearance(notice, com.google.android.material.R.attr.textAppearanceBodyMedium);
        notice.setTextColor(M3.onSurfaceVariant(context));
        notice.setAccessibilityLiveRegion(ACCESSIBILITY_LIVE_REGION_POLITE);
        notice.setVisibility(GONE); sheet.addView(notice);
        list = new RecyclerView(context); list.setLayoutManager(new LinearLayoutManager(context));
        list.setNestedScrollingEnabled(true); list.setFocusable(false);
        list.setDescendantFocusability(FOCUS_AFTER_DESCENDANTS);
        adapter = new WidgetPickerAdapter(listener); list.setAdapter(adapter);
        // The last row scrolls clear of the navigation handle, on every tab that shares this list.
        list.setClipToPadding(false);
        listBaseBottom = list.getPaddingBottom();
        // In the editor layer this sheet stands beside the root view, which consumes the insets, so
        // the listener alone may never fire: also read them from the window on attach and layout.
        androidx.core.view.ViewCompat.setOnApplyWindowInsetsListener(list, (view, insets) -> {
            applyListBottom(insets.getInsets(
                androidx.core.view.WindowInsetsCompat.Type.navigationBars()).bottom);
            return insets;
        });
        View.OnAttachStateChangeListener attach = new View.OnAttachStateChangeListener() {
            @Override public void onViewAttachedToWindow(View v) { applyListBottomFromWindow(); }
            @Override public void onViewDetachedFromWindow(View v) { }
        };
        list.addOnAttachStateChangeListener(attach);
        list.addOnLayoutChangeListener((v, l, t, r, bt, ol, ot, or, ob) -> applyListBottomFromWindow());
        sheet.addView(list, new LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, 0, 1));
        // Body-modal: the picker owns the pane's entire corrected body rectangle, including the
        // action strip beneath it. It never creates a focusable window or an InputConnection.
        CoordinatorLayout.LayoutParams sheetParams = new CoordinatorLayout.LayoutParams(
            CoordinatorLayout.LayoutParams.MATCH_PARENT, CoordinatorLayout.LayoutParams.MATCH_PARENT);
        behavior = new BottomSheetBehavior<>();
        behavior.setHideable(true); behavior.setSkipCollapsed(true);
        behavior.setFitToContents(false); behavior.setDraggable(true);
        behavior.setState(BottomSheetBehavior.STATE_HIDDEN);
        behaviorCallback = new BottomSheetBehavior.BottomSheetCallback() {
            @Override public void onStateChanged(@NonNull View bottomSheet, int newState) {
                if (newState == BottomSheetBehavior.STATE_HIDDEN) finishClosing();
            }
            @Override public void onSlide(@NonNull View bottomSheet, float slideOffset) {
                // A layout mid-slide reports the card's resting offset; the slide owns the dim.
                if (slide.isRunning()) return;
                scrim.setAlpha(Math.max(0f, Math.min(1f, 1f + slideOffset)));
            }
        };
        behavior.addBottomSheetCallback(behaviorCallback);
        slide = new ModalSheetSlide(sheet, this::onSlideFrame);
        sheetParams.setBehavior(behavior);
        addView(sheet, sheetParams);
        scrim.setAlpha(0f); setVisibility(GONE);
    }

    /**
     * The field is inert until it is touched: no focus, no keyboard, nothing taken from the
     * terminal by the picker merely being on screen. A tap makes it focusable and asks for focus,
     * and the focus change is what tells the host to hand over the system IME.
     */
    @NonNull private EditText buildSearchField(@NonNull TextInputLayout layout) {
        Context context = layout.getContext();
        EditText field = new TextInputEditText(context);
        field.setTag("search");
        field.setHint(R.string.widget_picker_search_hint);
        field.setContentDescription(context.getString(R.string.widget_picker_search_hint));
        field.setSingleLine(true);
        field.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        field.setImeOptions(EditorInfo.IME_ACTION_SEARCH | EditorInfo.IME_FLAG_NO_EXTRACT_UI);
        // Reachable by Tab/D-pad, never by touch alone: a tap still goes through the click below.
        field.setFocusable(true); field.setFocusableInTouchMode(false);
        field.setOnClickListener(view -> {
            field.setFocusableInTouchMode(true); field.requestFocus(); activateSearch();
        });
        // Landing on the field from the keyboard is not asking for the soft keyboard; Enter is.
        field.setOnKeyListener((view, keyCode, event) -> {
            if (searchFocused || event.getAction() != KeyEvent.ACTION_DOWN) return false;
            if (keyCode != KeyEvent.KEYCODE_ENTER && keyCode != KeyEvent.KEYCODE_DPAD_CENTER
                && keyCode != KeyEvent.KEYCODE_NUMPAD_ENTER) return false;
            activateSearch(); return true;
        });
        field.setOnFocusChangeListener((view, hasFocus) -> {
            if (!hasFocus) releaseSearchFocus();
        });
        field.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) { }
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) { }
            @Override public void afterTextChanged(Editable value) {
                adapter.setQuery(value.toString());
                if (queryListener != null) queryListener.accept(value.toString());
                updateNotice();
            }
        });
        return field;
    }

    /** The user asked for the field (tap or Enter): hand the system IME over through the host. */
    private void activateSearch() {
        if (searchFocused) return;
        searchFocused = true;
        if (searchFocusListener != null) searchFocusListener.onSearchFocusChanged(search);
    }

    /** Hands the keyboard back, whether the field lost focus on its own or the sheet closed. */
    private void releaseSearchFocus() {
        search.setFocusable(true); search.setFocusableInTouchMode(false);
        if (!searchFocused) return;
        searchFocused = false;
        if (searchFocusListener != null) searchFocusListener.onSearchFocusChanged(null);
    }

    public void setSearchFocusListener(@Nullable SearchFocusListener value) {
        searchFocusListener = value;
    }
    /** Kept for callers; the slide follows the system animator scale. */
    public void setReducedMotion(boolean value) { }
    public boolean isOpen() { return open; }

    private int listBaseBottom;
    private int listNavBottom;

    /**
     * The list's extra bottom padding: the navigation bar's height less the room between the
     * list's foot and the window's bottom (a keyboard the sheet ends above).
     */
    static int listExtraBottomPx(int navigationPx, int roomBelowPx) {
        return Math.max(0, Math.max(0, navigationPx) - Math.max(0, roomBelowPx));
    }

    private final int[] listInWindow = new int[2];

    /** The room between the list's foot and the window's bottom, where it is laid out now. */
    private int roomBelowList() {
        View root = list.getRootView();
        if (root == null || root == list || !list.isAttachedToWindow()) return getPaddingBottom();
        list.getLocationInWindow(listInWindow);
        return root.getHeight() - (listInWindow[1] + list.getHeight());
    }

    private void applyListBottomFromWindow() {
        androidx.core.view.WindowInsetsCompat root =
            androidx.core.view.ViewCompat.getRootWindowInsets(list);
        if (root == null) return;
        applyListBottom(root.getInsets(androidx.core.view.WindowInsetsCompat.Type.navigationBars()).bottom);
    }

    private void applyListBottom(int navigationPx) {
        listNavBottom = navigationPx;
        int bottom = listBaseBottom + listExtraBottomPx(listNavBottom, roomBelowList());
        if (list.getPaddingBottom() != bottom) {
            list.setPadding(list.getPaddingLeft(), list.getPaddingTop(), list.getPaddingRight(), bottom);
        }
    }
    /**
     * The Add sheet's use of this shell: a row of section chips under the search, its own title,
     * and the notice and the list left to it. Off again, the sheet is the widget catalogue's.
     */
    public void setAddMode(boolean value) {
        addMode = value;
        sectionBar.setVisibility(value ? VISIBLE : GONE);
        if (!value) sectionBar.removeAllViews();
    }

    @NonNull public ViewGroup sectionBar() { return sectionBar; }

    @androidx.annotation.VisibleForTesting
    @NonNull public CharSequence titleForTest() { return title.getText(); }

    @androidx.annotation.VisibleForTesting
    @NonNull public CharSequence noticeForTest() {
        return notice.getVisibility() == VISIBLE ? notice.getText() : "";
    }

    public void setTitleText(@NonNull CharSequence text) {
        if (!title.getText().toString().contentEquals(text)) title.setText(text);
    }

    /** Told each time the search text changes (the Add sheet filters its own entries). */
    public void setQueryListener(@Nullable java.util.function.Consumer<String> listener) {
        queryListener = listener;
    }

    /** Told when the sheet has closed, however it closed. */
    public void setOnCloseListener(@Nullable Runnable listener) { onClose = listener; }
    @Nullable private Runnable onClose;

    public void hideNotice() { notice.removeCallbacks(expireHint); notice.setVisibility(GONE); }

    /** As {@link #forwardCarryTo(View)}, for a carry the Add sheet steers itself (Dock entries, apps). */
    public void forwardCarryTo(@NonNull java.util.function.Consumer<MotionEvent> sink) {
        carryForward = sink;
        sheet.setAlpha(0f);
        scrim.setAlpha(0f);
        MotionEvent cancel = MotionEvent.obtain(0L, 0L, MotionEvent.ACTION_CANCEL, 0f, 0f, 0);
        super.dispatchTouchEvent(cancel);
        cancel.recycle();
    }

    @NonNull public WidgetPickerAdapter adapter() { return adapter; }
    /** The sheet's side inset, dp: the title, the search field, the chips and a table's caps start here. */
    public static final int SIDE_DP = 16;
    @NonNull public RecyclerView list() { return list; }
    @NonNull public EditText searchField() { return search; }

    /** The search field's hint and spoken name; set only when it changed. */
    public void setSearchHint(@NonNull CharSequence hint) {
        TextInputLayout box = searchBox();
        // A layout that floats its label carries the hint once the field is in it; the pill does not.
        if (box != null && box.isHintEnabled()) {
            if (!android.text.TextUtils.equals(box.getHint(), hint)) box.setHint(hint);
        } else if (!android.text.TextUtils.equals(search.getHint(), hint)) {
            search.setHint(hint);
        }
        if (!android.text.TextUtils.equals(search.getContentDescription(), hint))
            search.setContentDescription(hint);
    }

    /** Shows or hides the whole search box (a section with nothing to search has none). */
    public void setSearchShown(boolean shown) {
        TextInputLayout box = searchBox();
        View target = box != null ? box : search;
        int want = shown ? VISIBLE : GONE;
        if (target.getVisibility() != want) target.setVisibility(want);
    }

    @Nullable
    private TextInputLayout searchBox() {
        android.view.ViewParent parent = search.getParent();
        while (parent != null && !(parent instanceof TextInputLayout)) parent = parent.getParent();
        return (TextInputLayout) parent;
    }

    public void showLoading() {
        loading = true; catalogEmpty = false;
        // The Add sheet's own title (Add, or Replace with) stays while the widgets load.
        if (!addMode) title.setText(R.string.widget_picker_title);
        showNotice(getContext().getString(R.string.widget_picker_loading));
    }

    /** The app rows, before the widgets inside them are known; the loading notice stays up. */
    public void showSections(@NonNull List<WidgetAppGroup> sections) {
        if (!loading || sections.isEmpty()) return;
        adapter.submit(sections);
    }

    public void showCatalog(@NonNull List<WidgetAppGroup> groups) {
        loading = false; catalogEmpty = groups.isEmpty();
        adapter.submit(groups);
        updateNotice();
    }

    private void updateNotice() {
        notice.removeCallbacks(expireHint);
        if (addMode || loading) return;
        if (catalogEmpty) { title.setText(R.string.widget_picker_title); showNotice(getContext().getString(R.string.widget_picker_empty)); return; }
        if (adapter.searchFoundNothing()) {
            title.setText(R.string.widget_picker_title);
            showNotice(getContext().getString(R.string.widget_picker_no_matches));
            return;
        }
        if (!adapter.anyProviderFits()) {
            title.setText(R.string.widget_picker_grid_full_title);
            showNotice(getContext().getString(R.string.widget_picker_grid_full)); return;
        }
        title.setText(R.string.widget_picker_title); notice.setVisibility(GONE);
    }
    public void showNoSpace(int columns, int rows, WidgetGridDefinition grid) {
        showNotice(getContext().getString(R.string.widget_picker_no_space, columns, rows,
            grid.columns, grid.rows));
    }
    /**
     * The widget has no room on the page on screen, though it fits the grid: say how to put it on
     * another page. The sheet stays up, and the hint goes after a while.
     */
    public void showNoRoomOnPage() {
        showNotice(getContext().getString(R.string.widget_picker_no_room_on_page));
        notice.postDelayed(expireHint, HINT_MS);
    }
    public void showNotice(@NonNull String message) {
        notice.removeCallbacks(expireHint);
        notice.setText(message); notice.setContentDescription(message); notice.setVisibility(VISIBLE);
    }

    /**
     * While the picker is open it is the whole focus world: Tab and the D-pad wrap inside it rather
     * than escaping to the terminal or controls behind the overlay.
     */
    @Override public View focusSearch(View focused, int direction) {
        if (!open) return super.focusSearch(focused, direction);
        View next = FocusFinder.getInstance().findNextFocus(this, focused, direction);
        if (next == null && (direction == View.FOCUS_FORWARD || direction == View.FOCUS_BACKWARD)) {
            next = FocusFinder.getInstance().findNextFocus(this, null, direction);
        }
        return next;
    }

    /** Opening takes no focus; it only remembers who had it so closing can hand it back. */
    public void open() {
        if (open) return;
        dressSheet();
        View current = getRootView().findFocus();
        previousFocus = current != null && !isInside(current)
            ? new java.lang.ref.WeakReference<>(current) : null;
        open = true;
        inkSheet();
        behavior = ModalSheetSlide.armExpanded(sheet, behavior, behaviorCallback);
        setVisibility(VISIBLE); com.termux.app.window.WindowLayers.raiseWithin(this);
        if (slide.isRunning()) {
            slide.slideIn(null);
        } else {
            scrim.setAlpha(0f);
            com.termux.app.window.FirstLayout.beforeNextDraw(this, this::slideInOnFirstDraw);
        }
    }

    /** The sheet's first frame: it slides in unless it closed meanwhile. */
    private void slideInOnFirstDraw() {
        if (!open) return;
        slide.slideIn(null);
        scrim.setAlpha(slide.scrimAlpha());
    }
    public void close() {
        if (!open) return; open = false;
        boolean hadFocus = findFocus() != null;
        clearSearch();
        restoreFocus(hadFocus);
        // The rows go when the card is gone (finishClosing): emptied here, it slid away blank.
        slide.slideOut(this::finishClosing);
    }
    public void closeImmediate() {
        java.util.function.Consumer<MotionEvent> carrying = carryForward;
        carryForward = null; sheet.setAlpha(1f);
        if (carrying != null) {
            // The finger is still down on a carry: whoever took it lets it go, as on a cancel.
            MotionEvent cancel = MotionEvent.obtain(0L, 0L, MotionEvent.ACTION_CANCEL, 0f, 0f, 0);
            carrying.accept(cancel);
            cancel.recycle();
        }
        boolean hadFocus = open && findFocus() != null;
        open = false;
        clearSearch();
        restoreFocus(hadFocus);
        adapter.submit(Collections.emptyList());
        slide.reset();
        behavior.setState(BottomSheetBehavior.STATE_HIDDEN);
        scrim.setAlpha(0f); setVisibility(GONE);
        undressSheet();
        if (onClose != null) onClose.run();
    }

    /** The sheet has settled hidden, whether by {@link #close()} or by being dragged down. */
    private void finishClosing() {
        if (open) {
            open = false;
            boolean hadFocus = findFocus() != null;
            clearSearch();
            restoreFocus(hadFocus);
        }
        adapter.submit(Collections.emptyList());
        scrim.setAlpha(0f); setVisibility(GONE);
        slide.reset();
        undressSheet();
        if (onClose != null) onClose.run();
    }

    private void undressSheet() {
        com.termux.app.surfaces.EditSurfaceLook.closeSheet(sheet, sheetGlass, sheetRadiusPx, true);
    }

    private void onSlideFrame() { scrim.setAlpha(slide.scrimAlpha()); }

    /** A touch that lands on the card while it slides stops the slide, so a drag starts from rest. */
    @Override public boolean dispatchTouchEvent(MotionEvent event) {
        java.util.function.Consumer<MotionEvent> forward = carryForward;
        if (forward != null) {
            int action = event.getActionMasked();
            boolean done = action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL;
            forward.accept(event);
            if (done) {
                carryForward = null;
                sheet.setAlpha(1f);
                closeImmediate();
            }
            return true;
        }
        if (event.getActionMasked() == MotionEvent.ACTION_DOWN && slide.isRunning()) {
            sheet.getHitRect(cardBounds);
            cardBounds.offset(0, Math.round(sheet.getTranslationY()));
            if (cardBounds.contains(Math.round(event.getX()), Math.round(event.getY()))) slide.end();
        }
        return super.dispatchTouchEvent(event);
    }

    @androidx.annotation.VisibleForTesting
    BottomSheetBehavior<LinearLayout> behaviorForTest() { return behavior; }

    @androidx.annotation.VisibleForTesting
    float cardTranslationYForTest() { return sheet.getTranslationY(); }

    @androidx.annotation.VisibleForTesting
    View cardForTest() { return sheet; }

    private boolean isInside(@NonNull View view) {
        for (android.view.ViewParent p = view.getParent(); p != null; p = p.getParent()) {
            if (p == this) return true;
        }
        return false;
    }

    /**
     * Gives keyboard focus back to what had it before the picker opened, but only when the picker
     * itself held it at close: a picker closed from a touch never takes focus anywhere.
     */
    private void restoreFocus(boolean pickerHadFocus) {
        View target = previousFocus != null ? previousFocus.get() : null;
        previousFocus = null;
        if (!pickerHadFocus) return;
        if (target != null && target.isAttachedToWindow() && target.isShown()
            && target.requestFocus()) return;
        clearFocus();
    }

    /** A closing picker keeps nothing: not the query, and not the keyboard it borrowed. */
    private void clearSearch() {
        notice.removeCallbacks(expireHint);
        loading = false; catalogEmpty = false;
        if (search.getText().length() > 0) search.setText("");
        if (search.hasFocus()) search.clearFocus();
        releaseSearchFocus();
    }

    private boolean onScrimTouch(View view, MotionEvent event) {
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                downX = event.getX(); downY = event.getY(); scrimCandidate = true; return true;
            case MotionEvent.ACTION_MOVE:
                if (Math.hypot(event.getX() - downX, event.getY() - downY) > slop) scrimCandidate = false;
                return true;
            case MotionEvent.ACTION_UP:
                if (scrimCandidate) close(); scrimCandidate = false; return true;
            case MotionEvent.ACTION_CANCEL:
            case MotionEvent.ACTION_POINTER_DOWN:
                scrimCandidate = false; return true;
            default: return true;
        }
    }
    private int dp(int value) { return Math.round(value * getResources().getDisplayMetrics().density); }
    private float dp(float value) { return value * getResources().getDisplayMetrics().density; }
}
