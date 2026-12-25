package com.termux.app.setup;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.os.SystemClock;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewConfiguration;
import android.widget.FrameLayout;
import android.widget.ImageButton;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.graphics.ColorUtils;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;

import com.google.android.material.button.MaterialButton;
import com.termux.R;

/**
 * The first launch's frame, filling the window over the wallpaper: Back, what the terminal is doing
 * and how far along the flow is at the top, the page in the middle, and one main button at the foot
 * with at most one quiet button beside it. The launcher itself is not drawn while it is up.
 */
@SuppressLint("ViewConstructor")
final class SetupFlowView extends FrameLayout {

    /** What the frame's buttons do. */
    interface Callbacks {
        void onBack();
        void onSecondary();
        void onContinue();
        void onTerminalState();
    }

    /** One page as the frame shows it. */
    static final class Page {
        /** Says where the person is, to a screen reader. */
        @NonNull CharSequence announce = "";
        /** How far along the flow is ("2 / 5"); empty on a page opened from a step. */
        @NonNull CharSequence progress = "";
        @NonNull View body;
        boolean back;
        /** The wallpaper shows through the middle of the page. */
        boolean onWallpaper;
        @Nullable CharSequence secondary;
        @NonNull CharSequence primary = "";
        boolean primaryEnabled = true;

        Page(@NonNull View body) {
            this.body = body;
        }
    }

    /** A page is no wider than a phone held upright, however wide the window. */
    private static final int MAX_WIDTH_DP = 560;
    private static final int SIDE_DP = 20;
    private static final int HEADER_DP = 56;

    @NonNull private final LinearLayout mColumn;
    @NonNull private final ImageButton mBack;
    /** The app's name, where Back is on the pages after the first. */
    @NonNull private final TextView mName;
    @NonNull private final TextView mTerminal;
    @NonNull private final TextView mProgress;
    @NonNull private final ScrollView mScroll;
    @NonNull private final MaterialButton mSecondary;
    @NonNull private final MaterialButton mPrimary;
    @NonNull private final Drawable mOverWallpaper;
    @NonNull private final Drawable mPlain;
    @NonNull private Insets mInsets = Insets.NONE;
    /** When the page in view came up, on the uptime clock. */
    private long mShownAt;

    SetupFlowView(@NonNull Context context, @NonNull Callbacks callbacks) {
        super(context);
        // Every touch stops here: nothing under the flow is in use.
        setClickable(true);
        // It holds the keys itself while a finger is in use and none of its buttons can.
        setFocusable(true);
        setFocusableInTouchMode(true);
        setDescendantFocusability(FOCUS_AFTER_DESCENDANTS);
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O) setDefaultFocusHighlightEnabled(false);
        setLayoutDirection(LAYOUT_DIRECTION_LOCALE);
        int surface = SetupUi.surface(this);
        mPlain = new ColorDrawable(ColorUtils.setAlphaComponent(surface, 242));
        GradientDrawable scrim = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[] {
            ColorUtils.setAlphaComponent(surface, 235), ColorUtils.setAlphaComponent(surface, 150),
            ColorUtils.setAlphaComponent(surface, 235)});
        mOverWallpaper = scrim;

        mColumn = new LinearLayout(context);
        mColumn.setOrientation(LinearLayout.VERTICAL);
        addView(mColumn, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT,
            Gravity.CENTER_HORIZONTAL));

        LinearLayout header = new LinearLayout(context);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setMinimumHeight(dp(HEADER_DP));
        mBack = new ImageButton(context);
        mBack.setImageResource(R.drawable.ic_symbol_arrow_back);
        mBack.setColorFilter(SetupUi.onSurface(this));
        mBack.setBackgroundResource(selectable(context));
        mBack.setContentDescription(context.getString(R.string.setup_back));
        mBack.setOnClickListener(view -> callbacks.onBack());
        FrameLayout start = new FrameLayout(context);
        mName = SetupUi.text(context, 17f, true, SetupUi.onSurface(this));
        mName.setText(R.string.flow_wordmark);
        start.addView(mName, new LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT,
            Gravity.CENTER_VERTICAL));
        start.addView(mBack, new LayoutParams(dp(48), dp(48), Gravity.CENTER_VERTICAL));
        header.addView(start, new LinearLayout.LayoutParams(LayoutParams.WRAP_CONTENT, dp(48)));
        FrameLayout middle = new FrameLayout(context);
        mTerminal = SetupUi.text(context, 13f, false, SetupUi.onSurface(this));
        mTerminal.setGravity(Gravity.CENTER);
        mTerminal.setMaxLines(1);
        mTerminal.setEllipsize(TextUtils.TruncateAt.END);
        mTerminal.setPadding(dp(14), dp(8), dp(14), dp(8));
        mTerminal.setMinHeight(dp(40));
        GradientDrawable pill = new GradientDrawable();
        pill.setCornerRadius(dp(20));
        pill.setColor(FlowRows.tonal(this));
        mTerminal.setBackground(pill);
        mTerminal.setOnClickListener(view -> callbacks.onTerminalState());
        ViewCompat.setAccessibilityLiveRegion(mTerminal, ViewCompat.ACCESSIBILITY_LIVE_REGION_POLITE);
        middle.addView(mTerminal, new LayoutParams(LayoutParams.WRAP_CONTENT,
            LayoutParams.WRAP_CONTENT, Gravity.CENTER));
        header.addView(middle, new LinearLayout.LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f));
        mProgress = SetupUi.text(context, 13f, false, SetupUi.onSurfaceVariant(this));
        mProgress.setGravity(Gravity.CENTER);
        // The page's own announcement says it in words.
        mProgress.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        LinearLayout.LayoutParams progress = new LinearLayout.LayoutParams(LayoutParams.WRAP_CONTENT, dp(48));
        mProgress.setMinWidth(dp(48));
        header.addView(mProgress, progress);
        mColumn.addView(header, SetupUi.matchWrap(0));

        mScroll = new ScrollView(context);
        mScroll.setFillViewport(true);
        mScroll.setVerticalScrollBarEnabled(false);
        // What scrolls away goes softly, into the wallpaper too; nothing fades on a page that fits.
        mScroll.setVerticalFadingEdgeEnabled(true);
        mScroll.setFadingEdgeLength(dp(24));
        mColumn.addView(mScroll, new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, 0, 1f));

        LinearLayout footer = new LinearLayout(context);
        footer.setGravity(Gravity.CENTER_VERTICAL);
        footer.setPadding(0, dp(10), 0, dp(14));
        mSecondary = new MaterialButton(context, null, android.R.attr.borderlessButtonStyle);
        mSecondary.setAllCaps(false);
        mSecondary.setTextColor(SetupUi.onSurface(this));
        mSecondary.setMinHeight(dp(52));
        mSecondary.setOnClickListener(view -> {
            if (takesTaps()) callbacks.onSecondary();
        });
        LinearLayout.LayoutParams quiet = new LinearLayout.LayoutParams(LayoutParams.WRAP_CONTENT,
            LayoutParams.WRAP_CONTENT);
        quiet.setMarginEnd(dp(8));
        footer.addView(mSecondary, quiet);
        mPrimary = new MaterialButton(context);
        mPrimary.setAllCaps(false);
        mPrimary.setTextSize(16f);
        mPrimary.setMinHeight(dp(56));
        mPrimary.setOnClickListener(view -> {
            if (takesTaps()) callbacks.onContinue();
        });
        footer.addView(mPrimary, new LinearLayout.LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f));
        mColumn.addView(footer, SetupUi.matchWrap(0));
    }

    /** Shows {@code page}; {@code keepPlace} when it is the page that was up, built again. */
    void bind(@NonNull Page page, boolean keepPlace) {
        int at = keepPlace ? mScroll.getScrollY() : 0;
        setBackground(page.onWallpaper ? mOverWallpaper : mPlain);
        mBack.setVisibility(page.back ? VISIBLE : INVISIBLE);
        mName.setVisibility(page.back ? GONE : VISIBLE);
        mProgress.setText(page.progress);
        mScroll.removeAllViews();
        mScroll.addView(page.body, new ScrollView.LayoutParams(LayoutParams.MATCH_PARENT,
            LayoutParams.WRAP_CONTENT));
        bindButtons(page.secondary, page.primary, page.primaryEnabled);
        // The new page is as tall as the old one only once it is laid out.
        mScroll.post(() -> mScroll.scrollTo(0, at));
        if (!keepPlace) {
            mShownAt = SystemClock.uptimeMillis();
            ViewCompat.setAccessibilityPaneTitle(this, page.announce);
            // A keyboard starts on the main button; a finger is not shown a focus it did not ask for.
            if (!isInTouchMode()) mPrimary.requestFocus();
        }
        holdFocus();
    }

    /**
     * The foot's buttons are the same views on every page, so the second tap of a double tap lands
     * on the next page's: it is not an answer to a page nobody has seen.
     */
    private boolean takesTaps() {
        return SystemClock.uptimeMillis() - mShownAt
            >= ViewConfiguration.getDoubleTapTimeout() + ViewConfiguration.getTapTimeout();
    }

    /** The focus is in here: with nothing focused the keys would go to the terminal behind. */
    void holdFocus() {
        if (findFocus() == null) requestFocus();
    }

    @Override
    public void onInitializeAccessibilityNodeInfo(@NonNull android.view.accessibility.AccessibilityNodeInfo info) {
        super.onInitializeAccessibilityNodeInfo(info);
        // Only the page's parts are stops for a screen reader, not the page itself.
        info.setClickable(false);
        info.setFocusable(false);
    }

    /** The buttons alone, for a page whose answer changed what they say. */
    void bindButtons(@Nullable CharSequence secondary, @NonNull CharSequence primary, boolean enabled) {
        mSecondary.setText(secondary);
        mSecondary.setVisibility(secondary == null ? GONE : VISIBLE);
        mPrimary.setText(primary);
        mPrimary.setEnabled(enabled);
    }

    /** What the terminal is doing; hidden once there is nothing to say. */
    void setTerminal(@NonNull TerminalState state) {
        mTerminal.setVisibility(state == TerminalState.READY ? GONE : VISIBLE);
        if (state == TerminalState.READY) return;
        boolean failed = state != TerminalState.PREPARING;
        mTerminal.setText(failed ? R.string.flow_terminal_failed : R.string.flow_terminal_preparing);
        mTerminal.setClickable(failed);
        mTerminal.setFocusable(failed);
    }

    /** What the system covers at each edge, px: the page keeps clear of it, the ground does not. */
    void setInsets(@NonNull Insets insets) {
        if (mInsets.equals(insets)) return;
        mInsets = insets;
        requestLayout();
    }

    @Override
    protected void onMeasure(int widthSpec, int heightSpec) {
        int width = MeasureSpec.getSize(widthSpec);
        int room = width - mInsets.left - mInsets.right;
        int spare = Math.max(0, room - dp(MAX_WIDTH_DP)) / 2;
        int side = Math.max(dp(SIDE_DP), spare);
        setPadding(mInsets.left + side, mInsets.top, mInsets.right + side, mInsets.bottom);
        super.onMeasure(widthSpec, heightSpec);
    }

    static int selectable(@NonNull Context context) {
        android.util.TypedValue value = new android.util.TypedValue();
        context.getTheme().resolveAttribute(androidx.appcompat.R.attr.selectableItemBackgroundBorderless, value, true);
        return value.resourceId;
    }

    private int dp(float dp) {
        return SetupUi.dp(getContext(), dp);
    }
}
