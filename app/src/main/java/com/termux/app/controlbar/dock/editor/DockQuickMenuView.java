package com.termux.app.controlbar.dock.editor;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.drawable.Drawable;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import androidx.annotation.DrawableRes;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.VisibleForTesting;
import androidx.core.content.ContextCompat;

import com.termux.R;
import com.termux.app.chrome.surface.PhysicalSurface;
import com.termux.app.chrome.surface.PhysicalSurfaceViews;
import com.termux.app.controlbar.ControlBar;
import com.termux.app.controlbar.dock.DockAct;
import com.termux.app.controlbar.dock.DockBlock;
import com.termux.app.controlbar.dock.edit.DockPickerCatalogue;
import com.termux.app.controlbar.dock.edit.DockPickerCatalogue.Entry;
import com.termux.app.controlbar.dock.edit.DockPickerCatalogue.Page;
import com.termux.app.launcher.home.HomeHoldMenu;
import com.termux.app.window.WindowLayer;
import com.termux.app.window.WindowLayers;

import java.util.ArrayList;
import java.util.List;

/**
 * Quick add's menu (spec "Quick add"): a small card on the physical surface in the EDITOR layer,
 * anchored where it was opened (a held empty Dock cell, or the Dock card's Add), dressed as the Home
 * hold menu is. It shows the short list; Extra keys › and Custom… turn the same card to their page
 * with a Back row at its top. A pick closes the card and goes to the owner; a touch outside closes
 * it with nothing picked.
 */
@SuppressLint("ViewConstructor")
final class DockQuickMenuView extends FrameLayout {

    /** The surface's width, dp, as the Home hold menu's. */
    private static final float WIDTH_DP = 240f;
    private static final float GAP_DP = 8f;
    /** The tallest the card grows before its rows scroll (Extra keys is long), dp. */
    private static final float MAX_HEIGHT_DP = 420f;
    private static final float HEADER_SP = 12f;
    /** A group header's room above it (the menu's own padding) and below it. */
    private static final float HEADER_TOP_DP = PhysicalSurface.Menu.PAD_DP;
    private static final float HEADER_BOTTOM_DP = 4f;

    /** What the card tells its owner. */
    interface Listener {
        /** {@code entry} was picked; the card has closed. */
        void onPick(@NonNull Entry entry);

        /** The card closed with nothing picked. */
        void onDismiss();
    }

    @NonNull private final Listener mListener;
    @NonNull private final List<Entry> mEntries;
    @NonNull private final PhysicalSurface.Spec mSpec;
    @NonNull private final LinearLayout mCard;
    @NonNull private final ScrollView mScroll;
    @NonNull private final LinearLayout mRows;
    @NonNull private final int[] mInsets;
    private final float mDensity;
    @NonNull private Page mPage = Page.TOP;
    private float mRawX;
    private float mRawY;
    private boolean mPicked;

    DockQuickMenuView(@NonNull Context context, @NonNull List<Entry> entries, float cornerPx,
                      @NonNull Listener listener) {
        super(context);
        mListener = listener;
        mEntries = entries;
        mDensity = context.getResources().getDisplayMetrics().density;
        mSpec = PhysicalSurfaceViews.spec(context, PhysicalSurface.Level.RAISED);
        mCard = new LinearLayout(context);
        mCard.setOrientation(LinearLayout.VERTICAL);
        mCard.setClickable(true);
        mInsets = PhysicalSurfaceViews.dress(mCard, mSpec, cornerPx, px(PhysicalSurface.Menu.PAD_DP));
        mScroll = new ScrollView(context);
        mScroll.setVerticalScrollBarEnabled(false);
        mRows = new LinearLayout(context);
        mRows.setOrientation(LinearLayout.VERTICAL);
        mScroll.addView(mRows, new ScrollView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT));
        mCard.addView(mScroll, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT));
        addView(mCard, new LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
            ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP | Gravity.START));
        setContentDescription(context.getString(R.string.dock_quick_description));
        // A touch outside the card closes it and goes no further.
        setOnTouchListener((v, event) -> {
            if (event.getActionMasked() == MotionEvent.ACTION_DOWN) dismiss();
            return true;
        });
        setOnClickListener(v -> dismiss());
        fill();
    }

    /** Builds the rows of the page shown now. */
    private void fill() {
        Context context = getContext();
        mRows.removeAllViews();
        boolean first = true;
        if (mPage != Page.TOP) {
            TextView back = PhysicalSurfaceViews.menuRow(context, mSpec,
                context.getString(R.string.dock_quick_back), glyph(context, R.drawable.ic_rl_chevron_left));
            back.setOnClickListener(v -> turnTo(Page.TOP));
            mRows.addView(back, PhysicalSurfaceViews.menuRowParams(context, true));
            mRows.addView(PhysicalSurfaceViews.divider(context, mSpec));
            first = true;
        }
        DockPickerCatalogue.Group shownGroup = null;
        for (Entry entry : DockPickerCatalogue.onPage(mEntries, mPage)) {
            if (mPage == Page.KEYS && entry.group != shownGroup) {
                mRows.addView(header(context, entry.group));
                shownGroup = entry.group;
                first = true;
            }
            TextView row = PhysicalSurfaceViews.menuRow(context, mSpec, DockEditorCards.entryName(context, entry),
                glyphOf(context, entry));
            row.setOnClickListener(v -> choose(entry));
            mRows.addView(row, PhysicalSurfaceViews.menuRowParams(context, first));
            first = false;
        }
    }

    @NonNull
    private TextView header(@NonNull Context context, @NonNull DockPickerCatalogue.Group group) {
        TextView header = new TextView(context);
        int words = group == DockPickerCatalogue.Group.MODIFIERS ? R.string.add_dock_group_modifiers
            : group == DockPickerCatalogue.Group.ACTIONS ? R.string.add_dock_group_actions
            : R.string.add_dock_group_keys;
        header.setText(words);
        header.setTextColor(mSpec.ink);
        header.setAlpha(0.7f);
        header.setTextSize(TypedValue.COMPLEX_UNIT_SP, HEADER_SP);
        header.setPaddingRelative(px(PhysicalSurface.Menu.ROW_START_DP), px(HEADER_TOP_DP), 0, px(HEADER_BOTTOM_DP));
        header.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_YES);
        return header;
    }

    private void choose(@NonNull Entry entry) {
        Page opens = entry.opens();
        if (opens != null) {
            turnTo(opens);
            return;
        }
        mPicked = true;
        close();
        mListener.onPick(entry);
    }

    /** Turns the card to {@code page}, keeping it where it was opened. */
    private void turnTo(@NonNull Page page) {
        if (page == mPage) return;
        mPage = page;
        fill();
        mScroll.scrollTo(0, 0);
        if (isOpen()) place();
    }

    /** A quick add entry's glyph in the surface's ink; null for a key, which reads by its words. */
    @Nullable
    static Drawable glyphOf(@NonNull Context context, @NonNull Entry entry) {
        switch (entry.id) {
            case DockPickerCatalogue.PAGE_KEYS: return glyph(context, R.drawable.ic_ms_keyboard);
            case DockPickerCatalogue.PAGE_CUSTOM: return glyph(context, R.drawable.ic_rl_edit);
            case DockPickerCatalogue.FORM_MACRO: return glyph(context, R.drawable.ic_ms_keyboard_command_key);
            case DockPickerCatalogue.FORM_TEXT: return glyph(context, R.drawable.ic_ms_text_fields);
            case DockPickerCatalogue.FORM_APP: return glyph(context, R.drawable.ic_ms_apps);
            default: break;
        }
        if (entry.block == DockBlock.PINNED_APPS) return glyph(context, R.drawable.ic_rl_apps);
        if (entry.block != null) return glyph(context, R.drawable.ic_rl_home);
        if (entry.button != null && entry.button.tap().kind() == DockAct.Kind.ACTION) {
            Drawable tool = ControlBar.toolGlyph(context, entry.button.tap());
            return tool == null ? null : tool.mutate();
        }
        return null;
    }

    @Nullable
    private static Drawable glyph(@NonNull Context context, @DrawableRes int id) {
        Drawable drawable = ContextCompat.getDrawable(context, id);
        return drawable == null ? null : drawable.mutate();
    }

    /**
     * Opens the card in the EDITOR layer of {@code root}'s window, in front of the Dock editor's overlay and cards, its corner at ({@code rawX},
     * {@code rawY}), screen pixels. False when there is no editor layer.
     */
    boolean show(@NonNull View root, float rawX, float rawY) {
        ViewGroup host = editorHost(root);
        if (host == null || host.getWidth() <= 0 || host.getHeight() <= 0) return false;
        mRawX = rawX;
        mRawY = rawY;
        if (getParent() == null) {
            host.addView(this, new ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT));
        }
        place();
        return true;
    }

    @Nullable
    private ViewGroup editorHost(@NonNull View root) {
        if (getParent() instanceof ViewGroup) return (ViewGroup) getParent();
        return WindowLayers.host(id -> root.getRootView().findViewById(id), WindowLayer.EDITOR);
    }

    /** Places the card at the press, inside its host, as tall as its rows up to the cap. */
    private void place() {
        ViewGroup host = getParent() instanceof ViewGroup ? (ViewGroup) getParent() : null;
        if (host == null) return;
        int[] at = new int[2];
        host.getLocationOnScreen(at);
        int gap = px(GAP_DP);
        int width = Math.min(px(WIDTH_DP), Math.max(0, host.getWidth() - 2 * gap));
        int cardWidth = width + mInsets[0] + mInsets[2];
        int tallest = Math.max(0, Math.min(px(MAX_HEIGHT_DP), host.getHeight() - 2 * gap));
        mCard.measure(MeasureSpec.makeMeasureSpec(cardWidth, MeasureSpec.EXACTLY),
            MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED));
        int height = Math.min(tallest, Math.max(0, mCard.getMeasuredHeight() - mInsets[1] - mInsets[3]));
        int[] corner = HomeHoldMenu.place(mRawX - at[0], mRawY - at[1], width, height,
            host.getWidth(), host.getHeight(), gap);
        LayoutParams params = (LayoutParams) mCard.getLayoutParams();
        params.width = cardWidth;
        params.height = height + mInsets[1] + mInsets[3];
        params.leftMargin = corner[0] - mInsets[0];
        params.topMargin = corner[1] - mInsets[1];
        mCard.setLayoutParams(params);
    }

    boolean isOpen() {
        return getParent() != null;
    }

    /** Takes the card away with nothing picked; false when it was not up. */
    boolean dismiss() {
        if (!close()) return false;
        if (!mPicked) mListener.onDismiss();
        return true;
    }

    private boolean close() {
        ViewGroup parent = getParent() instanceof ViewGroup ? (ViewGroup) getParent() : null;
        if (parent == null) return false;
        parent.removeView(this);
        return true;
    }

    private int px(float dp) {
        return Math.round(dp * mDensity);
    }

    /** The rows' words on the page shown now, top to bottom (Back and headers included), for tests. */
    @VisibleForTesting
    @NonNull
    List<CharSequence> rowWords() {
        List<CharSequence> out = new ArrayList<>();
        for (int i = 0; i < mRows.getChildCount(); i++) {
            View child = mRows.getChildAt(i);
            if (child instanceof TextView) out.add(((TextView) child).getText());
        }
        return out;
    }

    /** Taps the row reading {@code words}, for tests; false when none does. */
    @VisibleForTesting
    boolean tapRow(@NonNull CharSequence words) {
        for (int i = 0; i < mRows.getChildCount(); i++) {
            View child = mRows.getChildAt(i);
            if (child instanceof TextView && words.toString().contentEquals(((TextView) child).getText())
                && child.isClickable()) {
                return child.performClick();
            }
        }
        return false;
    }

    @VisibleForTesting
    @NonNull
    Page page() {
        return mPage;
    }
}
