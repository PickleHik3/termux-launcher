package com.termux.app.controlbar;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Rect;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.graphics.ColorUtils;

import com.termux.R;
import com.termux.app.tiling.WindowKind;
import com.termux.app.window.WindowLayer;
import com.termux.app.window.WindowLayers;

import java.util.List;

/**
 * A held mark's window menu on screen (#425): a glass card in the SHEETS layer standing over the
 * held mark (beside the rail), one row per {@link WindowMenu.Row}. A row that opens a list (Move to
 * Workspace, Tab with, Stack with) shows that list in the card's place with Back at its top. A
 * clear scrim takes a touch outside the card as "close"; Back closes it through the bar
 * ({@link ControlBar#closeSheet}).
 */
public final class WindowMenuView extends FrameLayout {

    static final float WIDTH_DP = 312f;

    /** The card's width in {@code roomPx}: wider with the font scale ({@link SheetWidth}). */
    int widthPx(int roomPx) {
        return SheetWidth.px(WIDTH_DP, mDensity, getResources().getConfiguration().fontScale, roomPx);
    }
    private static final float GAP_DP = 8f;
    /** The card's own padding: its sides and bottom, and the top its first line stands under. */
    private static final float CARD_SIDE_DP = 14f;
    private static final float CARD_TOP_DP = 16f;
    private static final float CARD_BOTTOM_DP = 8f;
    /** The space between the card's parts: label to tiles, divider to the first row. */
    private static final float SECTION_GAP_DP = 10f;
    /** A row's and a label's own side padding, inside the card's. */
    private static final float ROW_SIDE_DP = 6f;
    private static final float ROW_DP = 48f;
    private static final float ICON_DP = 20f;
    private static final float ICON_GAP_DP = 12f;
    private static final float TILE_DP = 76f;
    private static final float TILE_RADIUS_DP = 16f;
    private static final float TILE_GAP_DP = 6f;
    private static final float TILE_LABEL_GAP_DP = 8f;
    private static final float DIVIDER_DP = 1f;
    private static final float DIVIDER_ABOVE_DP = 14f;
    private static final int TILE_ON_ALPHA = 0x33;
    private static final int TILE_QUIET_ALPHA = 0x0D;
    private static final int DIVIDER_ALPHA = 0x1A;
    /** Marks what the card shows above its rows (a label, the divider), which is no row. */
    private static final Object HEADER = new Object();

    /** What the card asks of its owner. */
    public interface Listener {
        /** Row {@code row} was chosen; a list's row opens the list here and is not reported. */
        void onRow(@NonNull WindowMenu.Row row);

        /** A touch outside the card. */
        void onDismiss();
    }

    @NonNull private final ReadingCardView.Style mStyle;
    @NonNull private final Listener mListener;
    @NonNull private final ScrollView mScroll;
    @NonNull private final LinearLayout mRows;
    private final float mDensity;
    @Nullable private WindowMenu.Subject mSubject;
    @NonNull private String mWindowName = "";
    /** Whether the card is titled with the window's name: the menu of a held mark is, a pill's is not. */
    private boolean mNamed = true;

    @SuppressLint("ClickableViewAccessibility")
    public WindowMenuView(@NonNull Context context, @NonNull ReadingCardView.Style style,
                          @NonNull Listener listener) {
        super(context);
        mStyle = style;
        mListener = listener;
        mDensity = context.getResources().getDisplayMetrics().density;
        mScroll = new ScrollView(context);
        mScroll.setClickable(true);
        mScroll.setVerticalScrollBarEnabled(false);
        mRows = new LinearLayout(context);
        mRows.setOrientation(LinearLayout.VERTICAL);
        int side = Math.round(CARD_SIDE_DP * mDensity);
        mRows.setPadding(side, Math.round(CARD_TOP_DP * mDensity), side, Math.round(CARD_BOTTOM_DP * mDensity));
        mScroll.addView(mRows, new ScrollView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT));
        addView(mScroll, new LayoutParams(widthPx(context.getResources().getDisplayMetrics().widthPixels),
            ViewGroup.LayoutParams.WRAP_CONTENT,
            Gravity.BOTTOM | Gravity.START));
        mScroll.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> {
            if (r - l != or - ol || b - t != ob - ot) v.post(this::dress);
        });
        setOnTouchListener((v, event) -> {
            if (event.getActionMasked() == MotionEvent.ACTION_DOWN) mListener.onDismiss();
            return true;
        });
    }

    /**
     * Opens the card for {@code subject} in the SHEETS layer above {@code bar}, at the held cell
     * {@code cell} (bar coordinates). False when there is no sheets layer (nothing shows).
     */
    public boolean show(@NonNull View bar, @NonNull Rect cell, boolean rail, @NonNull WindowMenu.Subject subject,
                        @NonNull String windowName) {
        mSubject = subject;
        mWindowName = windowName;
        mNamed = true;
        setContentDescription(getContext().getString(R.string.window_menu_description, windowName));
        showRows(subject.rows, false);
        // Open already (a screen reader can long-click another mark through the scrim): it moves
        // over the new mark.
        ViewGroup host = getParent() instanceof ViewGroup ? (ViewGroup) getParent()
            : WindowLayers.host(id -> bar.getRootView().findViewById(id), WindowLayer.SHEETS);
        if (host == null || host.getWidth() <= 0 || host.getHeight() <= 0) return false;
        int[] bl = new int[2];
        int[] hl = new int[2];
        bar.getLocationInWindow(bl);
        host.getLocationInWindow(hl);
        int left = bl[0] - hl[0] + cell.left;
        int right = bl[0] - hl[0] + cell.right;
        // A card at the bottom stands from the host's content bottom, inside its padding.
        int floor = host.getHeight() - host.getPaddingBottom();
        int gap = Math.round(GAP_DP * mDensity);
        int width = widthPx(host.getWidth() - 2 * gap);
        LayoutParams params = (LayoutParams) mScroll.getLayoutParams();
        params.width = width;
        params.gravity = Gravity.BOTTOM | Gravity.START;
        if (rail) {
            // Beside the rail, as tall as it needs: level with the held cell where it can be,
            // slid up to stay on screen, scrolling only when the screen is shorter than it.
            int inner = host.getHeight() - host.getPaddingTop() - host.getPaddingBottom();
            int room = Math.max(0, inner - 2 * gap);
            int withName = naturalHeight(width);
            if (mNamed && !mWindowName.isEmpty()) {
                // Too short for the name line on top: the card is shown without it.
                mNamed = false;
                showRows(subject.rows, false);
                int withoutName = naturalHeight(width);
                mNamed = WindowMenuPlace.showsName(withName, withoutName, room);
                if (mNamed) showRows(subject.rows, false);
            }
            mScroll.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(room, View.MeasureSpec.AT_MOST));
            int cellTop = bl[1] - hl[1] + cell.top - host.getPaddingTop();
            params.leftMargin = WindowMenuPlace.railLeft(left, right, width, host.getWidth(), gap);
            params.gravity = Gravity.TOP | Gravity.START;
            params.topMargin = WindowMenuPlace.railTop(cellTop, mScroll.getMeasuredHeight(), inner, gap);
            params.bottomMargin = gap;
        } else {
            // Above the whole bar (never over it), its start over the held mark's, kept on screen.
            int centre = (left + right) / 2;
            params.leftMargin = WindowMenuPlace.left(centre, width, host.getWidth(), gap);
            params.bottomMargin = Math.max(gap, floor - (bl[1] - hl[1]) + gap);
            params.topMargin = gap;
        }
        mScroll.setLayoutParams(params);
        if (getParent() == null) {
            host.addView(this, new ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT));
        }
        return true;
    }

    /** The card's height at {@code width} with all its rows, whatever room it has. */
    private int naturalHeight(int width) {
        mScroll.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));
        return mScroll.getMeasuredHeight();
    }

    /** The least room the card keeps below an anchor before it opens above it instead, in dp. */
    static final float BELOW_MIN_DP = 200f;

    /**
     * Opens the card for {@code subject} in the SHEETS layer just below {@code screen}, a rect on
     * screen (a window header's ⋯), centred under the anchor and kept on screen; above
     * the anchor where too little room is left below. False when there is no sheets layer.
     */
    public boolean showBelow(@NonNull View anchor, @NonNull Rect screen, @NonNull WindowMenu.Subject subject,
                             @NonNull String windowName) {
        mSubject = subject;
        mWindowName = windowName;
        mNamed = false;
        setContentDescription(getContext().getString(R.string.window_menu_description, windowName));
        showRows(subject.rows, false);
        ViewGroup host = getParent() instanceof ViewGroup ? (ViewGroup) getParent()
            : WindowLayers.host(id -> anchor.getRootView().findViewById(id), WindowLayer.SHEETS);
        if (host == null || host.getWidth() <= 0 || host.getHeight() <= 0) return false;
        int[] hl = new int[2];
        host.getLocationOnScreen(hl);
        int centre = (screen.left + screen.right) / 2 - hl[0];
        int top = screen.top - hl[1] - host.getPaddingTop();
        int bottom = screen.bottom - hl[1] - host.getPaddingTop();
        int inner = host.getHeight() - host.getPaddingTop() - host.getPaddingBottom();
        int gap = Math.round(GAP_DP * mDensity);
        int width = widthPx(host.getWidth() - 2 * gap);
        LayoutParams params = (LayoutParams) mScroll.getLayoutParams();
        params.width = width;
        params.leftMargin = WindowMenuPlace.left(centre, width, host.getWidth(), gap);
        if (inner - bottom - gap >= Math.round(BELOW_MIN_DP * mDensity)) {
            params.gravity = Gravity.TOP | Gravity.START;
            params.topMargin = Math.max(gap, bottom + gap);
            params.bottomMargin = gap;
        } else {
            params.gravity = Gravity.BOTTOM | Gravity.START;
            params.bottomMargin = Math.max(gap, inner - top + gap);
            params.topMargin = gap;
        }
        mScroll.setLayoutParams(params);
        if (getParent() == null) {
            host.addView(this, new ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT));
        }
        return true;
    }

    /** What the card was drawn from; null while it is closed. */
    @Nullable
    public WindowMenu.Subject subject() {
        return mSubject;
    }

    /** The stack changed under the open card: its rows are drawn again from {@code subject}, from the top. */
    public void rebind(@NonNull WindowMenu.Subject subject) {
        mSubject = subject;
        showRows(subject.rows, false);
    }

    /** Whether the card is on screen. */
    public boolean isOpen() {
        return getParent() != null;
    }

    /** Takes the card off the screen. */
    public void close() {
        mSubject = null;
        ViewGroup parent = getParent() instanceof ViewGroup ? (ViewGroup) getParent() : null;
        if (parent != null) parent.removeView(this);
    }

    /** The rows on the card now, for tests: their words in order (the Width row's choices joined). */
    @NonNull
    java.util.List<CharSequence> rowLabels() {
        java.util.List<CharSequence> labels = new java.util.ArrayList<>();
        for (View row : rowViews()) {
            if (row instanceof TextView) {
                labels.add(((TextView) row).getText());
            } else {
                StringBuilder joined = new StringBuilder();
                ViewGroup tiles = (ViewGroup) row;
                for (int i = 0; i < tiles.getChildCount(); i++) {
                    if (i > 0) joined.append(' ');
                    joined.append(((TextView) ((ViewGroup) tiles.getChildAt(i)).getChildAt(1)).getText());
                }
                labels.add(joined.toString());
            }
        }
        return labels;
    }

    /** Taps row {@code index} on the card, for tests. */
    void clickRow(int index) {
        rowViews().get(index).performClick();
    }

    /** The card's title, or null while a list shows. */
    @Nullable
    CharSequence title() {
        View first = mRows.getChildCount() == 0 ? null : mRows.getChildAt(0);
        return first != null && first.getTag() == HEADER ? ((TextView) first).getText() : null;
    }

    /** Row {@code index}'s icon, for tests; null for a row without one. */
    @Nullable
    Drawable rowIcon(int index) {
        View row = rowViews().get(index);
        return row instanceof TextView ? ((TextView) row).getCompoundDrawablesRelative()[0] : null;
    }

    /** Row {@code index}'s end glyph (a list's chevron), for tests; null for none. */
    @Nullable
    Drawable rowEnd(int index) {
        View row = rowViews().get(index);
        return row instanceof TextView ? ((TextView) row).getCompoundDrawablesRelative()[2] : null;
    }

    /** The size tiles' picked state in order and their spoken sizes, for tests: "name:selected". */
    @NonNull
    java.util.List<String> tileStates() {
        java.util.List<String> out = new java.util.ArrayList<>();
        for (View row : rowViews()) {
            if (!(row instanceof ViewGroup)) continue;
            ViewGroup tiles = (ViewGroup) row;
            for (int i = 0; i < tiles.getChildCount(); i++) {
                View tile = tiles.getChildAt(i);
                out.add(tile.getContentDescription() + ":" + tile.isSelected());
            }
        }
        return out;
    }

    /** Taps the Width row's choice {@code index}, for tests. */
    void clickWidth(int index) {
        for (View row : rowViews()) {
            if (row instanceof ViewGroup) {
                ((ViewGroup) row).getChildAt(index).performClick();
                return;
            }
        }
    }

    @NonNull
    private List<View> rowViews() {
        List<View> rows = new java.util.ArrayList<>();
        for (int i = 0; i < mRows.getChildCount(); i++) {
            View child = mRows.getChildAt(i);
            if (child.getTag() != HEADER) rows.add(child);
        }
        return rows;
    }

    private void showRows(@NonNull List<WindowMenu.Row> rows, boolean list) {
        mRows.removeAllViews();
        int ink = mStyle.ink();
        if (list) {
            mRows.addView(row(getContext().getString(R.string.window_menu_back), ink, true, 0,
                v -> {
                    WindowMenu.Subject subject = mSubject;
                    if (subject != null) showRows(subject.rows, false);
                }));
        } else if (mNamed && !mWindowName.isEmpty()) {
            mRows.addView(label(mWindowName, ink));
        }
        for (WindowMenu.Row row : rows) {
            if (row.action == WindowMenu.Action.WIDTH) {
                WindowMenu.Subject subject = mSubject;
                if (subject != null && !subject.widthRows.isEmpty()) {
                    mRows.addView(label(getContext().getString(R.string.window_menu_width), ink));
                    mRows.addView(widthTiles(subject.widthRows, subject.size, ink));
                    mRows.addView(divider(ink));
                }
                continue;
            }
            if (row.action == WindowMenu.Action.FLOAT || row.action == WindowMenu.Action.TILE) {
                mRows.addView(floatRow(row, ink));
                continue;
            }
            String label = label(getContext(), row, false);
            int rowInk = row.action == WindowMenu.Action.CLOSE ? closeInk(ink) : ink;
            TextView view = row(label, rowInk, false, iconOf(row.action), v -> choose(row));
            // Move to Workspace opens a list: a chevron at its end, as the prototype's.
            if (row.action == WindowMenu.Action.MOVE_LIST) addChevron(view, ink);
            mRows.addView(view);
        }
        mScroll.scrollTo(0, 0);
    }

    /** A small quiet label over the card's next part: the window's name, or Window size. */
    @NonNull
    private TextView label(@NonNull String words, int ink) {
        TextView text = new TextView(getContext());
        text.setTag(HEADER);
        text.setText(words);
        text.setAllCaps(true);
        text.setTextColor(ColorUtils.setAlphaComponent(ink, 170));
        text.setTextSize(11f);
        text.setLetterSpacing(0.08f);
        text.setSingleLine(true);
        text.setEllipsize(android.text.TextUtils.TruncateAt.END);
        text.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        int side = Math.round(ROW_SIDE_DP * mDensity);
        text.setPadding(side, 0, side, Math.round(SECTION_GAP_DP * mDensity));
        return text;
    }

    /** The hairline between the size tiles and the rows. */
    @NonNull
    private View divider(int ink) {
        View line = new View(getContext());
        line.setTag(HEADER);
        line.setBackgroundColor(ColorUtils.setAlphaComponent(ink, DIVIDER_ALPHA));
        line.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
            Math.max(1, Math.round(DIVIDER_DP * mDensity)));
        int side = Math.round(ROW_SIDE_DP * mDensity);
        params.setMargins(side, Math.round(DIVIDER_ABOVE_DP * mDensity), side,
            Math.round(SECTION_GAP_DP * mDensity));
        line.setLayoutParams(params);
        return line;
    }

    /**
     * Window size: a tile per column width, narrowest first, each a small diagram over its label.
     * The one the window stands at ({@code size}) is tinted with the accent; none is when it stands
     * at none.
     */
    @NonNull
    private View widthTiles(@NonNull List<WindowMenu.Row> widths, float size, int ink) {
        LinearLayout row = new LinearLayout(getContext());
        row.setOrientation(LinearLayout.HORIZONTAL);
        int accent = mStyle.accent();
        int gap = Math.round(TILE_GAP_DP * mDensity);
        for (int i = 0; i < widths.size(); i++) {
            WindowMenu.Row width = widths.get(i);
            boolean on = size != WindowMenu.NO_SIZE && Math.abs(width.width - size) < WindowMenu.SIZE_TOLERANCE;
            LinearLayout tile = new LinearLayout(getContext());
            tile.setOrientation(LinearLayout.VERTICAL);
            tile.setGravity(Gravity.CENTER);
            tile.setMinimumHeight(Math.round(TILE_DP * mDensity));
            tile.setContentDescription(label(getContext(), width, true));
            tile.setSelected(on);
            GradientDrawable face = new GradientDrawable();
            face.setCornerRadius(TILE_RADIUS_DP * mDensity);
            face.setColor(ColorUtils.setAlphaComponent(on ? accent : ink, on ? TILE_ON_ALPHA : TILE_QUIET_ALPHA));
            tile.setBackground(new android.graphics.drawable.RippleDrawable(
                android.content.res.ColorStateList.valueOf(ColorUtils.setAlphaComponent(ink, 0x33)), face, null));
            tile.setOnClickListener(v -> choose(width));
            tile.addView(new WindowSizeDiagram(getContext(), width.width, ink, accent),
                new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT));
            TextView words = new TextView(getContext());
            words.setText(label(getContext(), width, false));
            words.setTextColor(ink);
            words.setTextSize(13f);
            words.setSingleLine(true);
            words.setEllipsize(android.text.TextUtils.TruncateAt.END);
            words.setGravity(Gravity.CENTER);
            words.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
            LinearLayout.LayoutParams wordParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            wordParams.topMargin = Math.round(TILE_LABEL_GAP_DP * mDensity);
            tile.addView(words, wordParams);
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            if (i > 0) params.leftMargin = gap;
            row.addView(tile, params);
        }
        row.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT));
        return row;
    }

    /** Float above tiles: one row for both ways, its switch on while the window floats. */
    @NonNull
    private TextView floatRow(@NonNull WindowMenu.Row row, int ink) {
        boolean floating = row.action == WindowMenu.Action.TILE;
        TextView view = row(getContext().getString(R.string.window_menu_float), ink, false, R.drawable.ic_ms_layers,
            v -> choose(row));
        WindowMenuSwitch toggle = new WindowMenuSwitch(mDensity, floating, mStyle.accent(), ink);
        Drawable[] now = view.getCompoundDrawablesRelative();
        view.setCompoundDrawablesRelative(now[0], now[1], toggle, now[3]);
        view.setAccessibilityDelegate(new AccessibilityDelegate() {
            @Override public void onInitializeAccessibilityNodeInfo(View host,
                                                                     android.view.accessibility.AccessibilityNodeInfo info) {
                super.onInitializeAccessibilityNodeInfo(host, info);
                info.setClassName(android.widget.Switch.class.getName());
                info.setCheckable(true);
                info.setChecked(floating);
            }
        });
        return view;
    }

    /** Close reads as the one row that takes something away: the theme's error colour. */
    private int closeInk(int ink) {
        return com.google.android.material.color.MaterialColors.getColor(getContext(),
            androidx.appcompat.R.attr.colorError, ink);
    }

    /** Each row's icon, as the prototype's card has one; 0 for none. */
    private static int iconOf(@NonNull WindowMenu.Action action) {
        switch (action) {
            case FLOAT: return R.drawable.ic_ms_layers;
            case TILE: return R.drawable.ic_ms_view_quilt;
            case PIN:
            case UNPIN:
            case FLOAT_AND_PIN: return R.drawable.ic_ms_push_pin;
            case FULL_SCREEN: return R.drawable.ic_ms_fullscreen;
            case LEAVE_FULL_SCREEN: return R.drawable.ic_ms_fit_screen;
            case MINIMISE: return R.drawable.ic_ms_vertical_align_bottom;
            case RESTORE: return R.drawable.ic_ms_visibility;
            case MAXIMISE: return R.drawable.ic_ms_open_in_full;
            case UNMAXIMISE: return R.drawable.ic_ms_fit_screen;
            case SCALE: return R.drawable.ic_ms_zoom_in;
            case SPLIT_BESIDE: return R.drawable.ic_ms_vertical_split;
            case SPLIT_STACKED: return R.drawable.ic_ms_splitscreen;
            case RENAME: return R.drawable.ic_ms_edit;
            case MOVE_LIST: return R.drawable.ic_ms_swap_horiz;
            case TAB_LIST: return R.drawable.ic_ms_view_carousel;
            case STACK_LIST: return R.drawable.ic_ms_splitscreen;
            case SEPARATE: return R.drawable.ic_ms_link_off;
            case EDIT_LOOK: return R.drawable.ic_ms_brush;
            case CLOSE: return R.drawable.ic_rl_close;
            default: return 0;
        }
    }

    private void choose(@NonNull WindowMenu.Row row) {
        WindowMenu.Subject subject = mSubject;
        if (subject == null) return;
        if (row.action.opensList()) {
            showRows(subject.listOf(row.action), true);
            return;
        }
        mListener.onRow(row);
    }

    @NonNull
    private TextView row(@NonNull String label, int ink, boolean back, int icon, @NonNull OnClickListener click) {
        TextView text = new TextView(getContext());
        if (icon != 0) {
            Drawable glyph = androidx.core.content.ContextCompat.getDrawable(getContext(), icon);
            if (glyph != null) {
                glyph = glyph.mutate();
                int size = Math.round(ICON_DP * mDensity);
                glyph.setBounds(0, 0, size, size);
                glyph.setTint(ink);
                text.setCompoundDrawablesRelative(glyph, null, null, null);
                text.setCompoundDrawablePadding(Math.round(ICON_GAP_DP * mDensity));
            }
        }
        text.setText(back ? "‹  " + label : label);
        text.setContentDescription(label);
        text.setTextColor(back ? ColorUtils.setAlphaComponent(ink, 190) : ink);
        text.setTextSize(15f);
        text.setSingleLine(true);
        text.setEllipsize(android.text.TextUtils.TruncateAt.END);
        text.setGravity(Gravity.CENTER_VERTICAL | Gravity.START);
        int side = Math.round(ROW_SIDE_DP * mDensity);
        text.setPadding(side, 0, side, 0);
        text.setMinHeight(Math.round(ROW_DP * mDensity));
        text.setBackgroundResource(rippleBackground());
        text.setOnClickListener(click);
        text.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT));
        return text;
    }

    /** A small chevron at the row's end, in the ink at its quieter strength. */
    private void addChevron(@NonNull TextView row, int ink) {
        Drawable chevron = androidx.core.content.ContextCompat.getDrawable(getContext(), R.drawable.ic_editor_chevron_right);
        if (chevron == null) return;
        chevron = chevron.mutate();
        int size = Math.round(CHEVRON_DP * mDensity);
        chevron.setBounds(0, 0, size, size);
        chevron.setTint(ColorUtils.setAlphaComponent(ink, 170));
        Drawable[] now = row.getCompoundDrawablesRelative();
        row.setCompoundDrawablesRelative(now[0], now[1], chevron, now[3]);
    }

    /** The Move to Workspace row's chevron, in dp. */
    private static final float CHEVRON_DP = 16f;

    private int rippleBackground() {
        android.util.TypedValue value = new android.util.TypedValue();
        getContext().getTheme().resolveAttribute(android.R.attr.selectableItemBackground, value, true);
        return value.resourceId;
    }

    /**
     * What row {@code row} reads: in the card a list's row is the place or the window alone; in a
     * screen reader's flat list ({@code flat}) it says what it does ("Move to Workspace 2").
     */
    @NonNull
    static String label(@NonNull Context context, @NonNull WindowMenu.Row row, boolean flat) {
        switch (row.action) {
            case FLOAT: return context.getString(R.string.window_menu_float);
            case FLOAT_AND_PIN: return context.getString(R.string.window_menu_float_and_pin);
            case WIDTH: return context.getString(R.string.window_menu_width);
            case SET_WIDTH:
                return flat ? widthWords(context, row.width) : widthName(context, row.width);
            case TILE: return context.getString(R.string.window_menu_tile);
            case PIN: return context.getString(R.string.window_menu_pin);
            case UNPIN: return context.getString(R.string.window_menu_unpin);
            case FULL_SCREEN: return context.getString(R.string.window_menu_full_screen);
            case LEAVE_FULL_SCREEN: return context.getString(R.string.window_menu_leave_full_screen);
            case MINIMISE: return context.getString(R.string.window_menu_minimise);
            case RESTORE: return context.getString(R.string.window_menu_restore);
            case MAXIMISE: return context.getString(R.string.window_menu_maximise);
            case UNMAXIMISE: return context.getString(R.string.window_menu_unmaximise);
            case SCALE: return context.getString(R.string.window_menu_scale);
            case SPLIT_BESIDE: return context.getString(R.string.window_menu_split_beside);
            case SPLIT_STACKED: return context.getString(R.string.window_menu_split_stacked);
            case RENAME: return context.getString(R.string.window_menu_rename);
            case MOVE_LIST: return context.getString(R.string.window_menu_move_list);
            case TAB_LIST: return context.getString(R.string.window_menu_tab_list);
            case STACK_LIST: return context.getString(R.string.window_menu_stack_list);
            case SEPARATE:
                return context.getString(row.tabs ? R.string.window_menu_take_out_tabs
                    : R.string.window_menu_take_out_stack);
            case MOVE: {
                String place = placeName(context, row);
                return flat ? context.getString(R.string.window_menu_move_to, place) : place;
            }
            case TAB: {
                String name = joinName(context, row);
                return flat ? context.getString(R.string.window_menu_tab_with, name) : name;
            }
            case STACK: {
                String name = joinName(context, row);
                return flat ? context.getString(R.string.window_menu_stack_with, name) : name;
            }
            case EDIT_LOOK: return context.getString(R.string.window_menu_edit_look);
            case CLOSE:
            default:
                return context.getString(R.string.window_menu_close);
        }
    }

    /** A column width's name: Full, or the fraction (1/3, 1/2, 2/3). */
    @NonNull
    static String widthName(@NonNull Context context, float fraction) {
        if (Math.abs(fraction - 1f) < 0.01f) return context.getString(R.string.window_menu_width_full);
        if (Math.abs(fraction - 0.5f) < 0.01f) return context.getString(R.string.window_menu_width_half);
        if (Math.abs(fraction - 2f / 3f) < 0.01f) return context.getString(R.string.window_menu_width_two_thirds);
        return context.getString(R.string.window_menu_width_third);
    }

    /** A size tile said in words, for a screen reader: One third, Half, Two thirds, Full. */
    @NonNull
    static String widthWords(@NonNull Context context, float fraction) {
        if (Math.abs(fraction - 1f) < 0.01f) return context.getString(R.string.window_menu_width_full_words);
        if (Math.abs(fraction - 0.5f) < 0.01f) return context.getString(R.string.window_menu_width_half_words);
        if (Math.abs(fraction - 2f / 3f) < 0.01f) return context.getString(R.string.window_menu_width_two_thirds_words);
        return context.getString(R.string.window_menu_width_third_words);
    }

    @NonNull
    private static String placeName(@NonNull Context context, @NonNull WindowMenu.Row row) {
        if (row.place == null || row.place.isHome()) return context.getString(R.string.window_menu_home);
        if (row.newWorkspace) return context.getString(R.string.window_menu_new_workspace);
        int number = row.place.workspaceNumber();
        return row.name == null || row.name.isEmpty()
            ? context.getString(R.string.window_menu_workspace, number)
            : context.getString(R.string.window_menu_named_workspace, number, row.name);
    }

    /** A Tab with or Stack with row's window: its mark number and name, so each can be told apart. */
    @NonNull
    static String joinName(@NonNull Context context, @NonNull WindowMenu.Row row) {
        String name = windowName(context, row.name, row.kind);
        return row.mark > 0 ? context.getString(R.string.window_menu_window_mark, row.mark, name) : name;
    }

    /** A window's name, or its kind's when it has none. */
    @NonNull
    static String windowName(@NonNull Context context, @Nullable String name, @Nullable WindowKind kind) {
        if (name != null && !name.isEmpty()) return name;
        if (kind == null) return context.getString(R.string.control_bar_kind_terminal);
        switch (kind) {
            case LINUX_APP: return context.getString(R.string.control_bar_kind_linux_app);
            case DISPLAY: return context.getString(R.string.control_bar_kind_display);
            case ASSISTANT: return context.getString(R.string.control_bar_kind_assistant);
            case SHELL:
            default: return context.getString(R.string.control_bar_kind_terminal);
        }
    }

    /** The glass is cut for the card's size, never from inside the layout pass. */
    private void dress() {
        if (mScroll.getWidth() <= 0 || mScroll.getHeight() <= 0 || !isOpen()) return;
        float radius = mStyle.cornerRadiusPx();
        Drawable glass = mStyle.glass(radius, mScroll);
        if (glass == null) {
            GradientDrawable plain = new GradientDrawable();
            plain.setCornerRadius(radius);
            plain.setColor(ColorUtils.setAlphaComponent(0xFF1B1B1F, 0xE6));
            glass = plain;
        }
        mScroll.setBackground(glass);
        mScroll.setClipToOutline(true);
        mScroll.setOutlineProvider(new android.view.ViewOutlineProvider() {
            @Override public void getOutline(View view, android.graphics.Outline outline) {
                outline.setRoundRect(0, 0, view.getWidth(), view.getHeight(), radius);
            }
        });
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        mScroll.post(this::dress);
    }
}
