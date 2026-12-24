package com.termux.app.launcher.home;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.drawable.Drawable;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.R;
import com.termux.app.chrome.surface.PhysicalSurface;
import com.termux.app.chrome.surface.PhysicalSurfaceViews;
import com.termux.app.window.WindowLayer;
import com.termux.app.window.WindowLayers;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * The Home hold menu on screen ({@link HomeHoldMenu}): a small card on the
 * {@linkplain PhysicalSurface physical surface} in the SHEETS layer, anchored at the press: solid,
 * lit along its top edge and shadowed, so the widgets and clock under it never read through
 * (#484). Rows are 48 dp with the accent state layer on press, in two groups split by a divider.
 * A clear scrim takes a touch outside the card as "close"; Back closes it through the sheets' Back.
 */
public final class HomeHoldMenuView extends FrameLayout {

    /** The surface's width, dp (the card is wider by its shadow's margin). */
    static final float WIDTH_DP = 240f;
    private static final float GAP_DP = 8f;

    /** How the card is dressed: the corners it shares with the bar. */
    public interface Style {
        float cornerRadiusPx();
    }

    /** What the card asks of its owner. */
    public interface Listener {
        /** {@code row} was chosen; the card has closed. */
        void onRow(@NonNull HomeHoldMenu.Row row);
    }

    @NonNull private final Style mStyle;
    @NonNull private final Listener mListener;
    @NonNull private final LinearLayout mCard;
    @NonNull private final PhysicalSurface.Spec mSpec;
    @NonNull private final int[] mInsets;
    private final float mDensity;
    @NonNull private final List<TextView> mRows = new ArrayList<>();
    /** The rows on the card now; none before the first opening. */
    @NonNull private List<HomeHoldMenu.Row> mShown = Collections.emptyList();

    @SuppressLint("ClickableViewAccessibility")
    public HomeHoldMenuView(@NonNull Context context, @NonNull Style style,
                            @NonNull Listener listener) {
        super(context);
        mStyle = style;
        mListener = listener;
        mDensity = context.getResources().getDisplayMetrics().density;
        mSpec = PhysicalSurfaceViews.spec(context, PhysicalSurface.Level.RAISED);
        mCard = new LinearLayout(context);
        mCard.setOrientation(LinearLayout.VERTICAL);
        mCard.setClickable(true);
        mInsets = PhysicalSurfaceViews.dress(mCard, mSpec, style.cornerRadiusPx(),
            px(PhysicalSurface.Menu.PAD_DP));
        addView(mCard, new LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
            ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP | Gravity.START));
        setContentDescription(context.getString(R.string.home_hold_menu_description));
        // A touch outside the card closes it, and goes no further; a screen reader's click on the
        // scrim closes it too.
        setOnTouchListener((v, event) -> {
            if (event.getActionMasked() == MotionEvent.ACTION_DOWN) close();
            return true;
        });
        setOnClickListener(v -> close());
    }

    /** Puts {@code rows} on the card; nothing to do when they are the ones on it. */
    private void fill(@NonNull List<HomeHoldMenu.Row> rows) {
        if (rows.equals(mShown)) return;
        mShown = rows;
        mRows.clear();
        mCard.removeAllViews();
        Context context = getContext();
        boolean first = true;
        for (HomeHoldMenu.Row row : rows) {
            if (!first && HomeHoldMenu.startsGroup(row)) {
                mCard.addView(PhysicalSurfaceViews.divider(context, mSpec));
            }
            TextView view = row(context, row);
            mRows.add(view);
            mCard.addView(view, PhysicalSurfaceViews.menuRowParams(context,
                first || HomeHoldMenu.startsGroup(row)));
            first = false;
        }
    }

    @NonNull
    private TextView row(@NonNull Context context, @NonNull HomeHoldMenu.Row row) {
        TextView view = PhysicalSurfaceViews.menuRow(context, mSpec, labelOf(row), iconOf(row));
        view.setOnClickListener(v -> {
            close();
            mListener.onRow(row);
        });
        return view;
    }

    /** A row's words. */
    static int labelOf(@NonNull HomeHoldMenu.Row row) {
        switch (row) {
            case EDIT: return R.string.home_hold_menu_edit;
            case ADD_WIDGET: return R.string.home_hold_menu_add_widget;
            case UNLOCK_LAYOUT: return R.string.home_hold_menu_unlock;
            case FLOAT_TERMINAL: return R.string.home_hold_menu_float_terminal;
            case WALLPAPER: return R.string.home_hold_menu_wallpaper;
            default: return R.string.home_hold_menu_settings;
        }
    }

    private static int iconOf(@NonNull HomeHoldMenu.Row row) {
        switch (row) {
            case EDIT: return R.drawable.ic_symbol_palette;
            case ADD_WIDGET: return R.drawable.ic_home_menu_add_widget;
            case UNLOCK_LAYOUT: return R.drawable.ic_home_menu_unlock;
            case FLOAT_TERMINAL: return R.drawable.ic_home_menu_terminal;
            case WALLPAPER: return R.drawable.ic_home_menu_wallpaper;
            default: return R.drawable.ic_home_menu_settings;
        }
    }

    /**
     * Opens the card in the SHEETS layer of {@code root}'s window, its corner at the press
     * ({@code rawX}, {@code rawY}, screen pixels), with the rows for a Home whose layout is
     * {@code locked} or not. False when there is no sheets layer.
     */
    public boolean show(@NonNull View root, float rawX, float rawY, boolean locked) {
        ViewGroup host = getParent() instanceof ViewGroup ? (ViewGroup) getParent()
            : WindowLayers.host(id -> root.getRootView().findViewById(id), WindowLayer.SHEETS);
        if (host == null || host.getWidth() <= 0 || host.getHeight() <= 0) return false;
        fill(HomeHoldMenu.rows(locked));
        int[] at = new int[2];
        host.getLocationOnScreen(at);
        // Dressed at each opening: the bar's corners may have changed since the last.
        PhysicalSurfaceViews.dress(mCard, mSpec, mStyle.cornerRadiusPx(), px(PhysicalSurface.Menu.PAD_DP));
        // Placed by its surface; the card is wider and taller by the shadow's margin round it.
        int width = Math.min(px(WIDTH_DP), Math.max(0, host.getWidth() - 2 * px(GAP_DP)));
        int cardWidth = width + mInsets[0] + mInsets[2];
        mCard.measure(MeasureSpec.makeMeasureSpec(cardWidth, MeasureSpec.EXACTLY),
            MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED));
        int height = Math.max(0, mCard.getMeasuredHeight() - mInsets[1] - mInsets[3]);
        int[] place = HomeHoldMenu.place(rawX - at[0], rawY - at[1], width, height,
            host.getWidth(), host.getHeight(), px(GAP_DP));
        LayoutParams params = (LayoutParams) mCard.getLayoutParams();
        params.width = cardWidth;
        params.leftMargin = place[0] - mInsets[0];
        params.topMargin = place[1] - mInsets[1];
        mCard.setLayoutParams(params);
        if (getParent() == null) {
            host.addView(this, new ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT));
        }
        // A screen reader hears the menu open and starts on its first row.
        mCard.post(() -> {
            if (!isOpen()) return;
            mCard.sendAccessibilityEvent(android.view.accessibility.AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED);
            if (!mRows.isEmpty()) {
                mRows.get(0).performAccessibilityAction(
                    android.view.accessibility.AccessibilityNodeInfo.ACTION_ACCESSIBILITY_FOCUS, null);
            }
        });
        return true;
    }

    /** Whether the card is on screen. */
    public boolean isOpen() {
        return getParent() != null;
    }

    /** Takes the card off the screen; false when it was not on it. */
    public boolean close() {
        ViewGroup parent = getParent() instanceof ViewGroup ? (ViewGroup) getParent() : null;
        if (parent == null) return false;
        parent.removeView(this);
        return true;
    }

    /** The card, for tests: where it stands in its host. */
    @NonNull
    View card() {
        return mCard;
    }

    /** The rows' words in order, for tests. */
    @NonNull
    List<CharSequence> rowLabels() {
        List<CharSequence> labels = new ArrayList<>();
        for (TextView row : mRows) labels.add(row.getText());
        return labels;
    }

    /** Taps row {@code index}, for tests. */
    void clickRow(int index) {
        mRows.get(index).performClick();
    }

    private int px(float dp) {
        return Math.round(dp * mDensity);
    }

    /** The card's surface now, for tests: its background. */
    @Nullable
    Drawable surface() {
        return mCard.getBackground();
    }

    /** Where the surface's top-left corner stands in the host, for tests. */
    @NonNull
    int[] surfaceCorner() {
        return new int[] {mCard.getLeft() + mInsets[0], mCard.getTop() + mInsets[1]};
    }

    /** The views on the card, top to bottom (rows and dividers), for tests. */
    @NonNull
    List<View> cardChildren() {
        List<View> children = new ArrayList<>();
        for (int i = 0; i < mCard.getChildCount(); i++) children.add(mCard.getChildAt(i));
        return children;
    }
}
