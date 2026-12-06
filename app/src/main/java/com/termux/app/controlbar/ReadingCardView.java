package com.termux.app.controlbar;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Rect;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.AccelerateInterpolator;
import android.view.animation.DecelerateInterpolator;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.StringRes;
import androidx.core.graphics.ColorUtils;
import androidx.core.widget.TextViewCompat;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;

import com.termux.R;
import com.termux.app.chrome.surface.PhysicalSurface;
import com.termux.app.chrome.surface.PhysicalSurfaceViews;
import com.termux.app.statusbar.TopPaneFeed;
import com.termux.app.statusbar.TopPaneMediaState;
import com.termux.app.window.WindowLayer;
import com.termux.app.window.WindowLayers;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/**
 * The status popover (#494), which replaced the card a held reading slot opened (#428): a tab per
 * glyph of the status group (CPU, RAM, battery, weather), each with its two large readings, a short
 * line of its recent samples (the weather's: the hours ahead) and a few facts at the foot; and, last
 * and only while something plays, a Media tab ({@link StatusMediaPanel}). It wears the {@link
 * PhysicalSurface} at {@code RAISED}.
 * A sheet in the SHEETS layer: a clear scrim takes a touch outside as "close". It stands where
 * {@link StatusPopoverPlacement} says, opening in {@value StatusPopoverPlacement#OPEN_MS} ms and
 * closing in {@value StatusPopoverPlacement#CLOSE_MS} ms. It reads only what {@link ReadingSlot}
 * keeps ({@link ReadingDetails}): no source of its own.
 */
public final class ReadingCardView extends FrameLayout implements TopPaneFeed.Observer {

    /** The surface's width, its corners, its padding and the air between its parts, dp (the board). */
    static final float WIDTH_DP = 300f;
    private static final float RADIUS_DP = 24f;
    private static final float PAD_DP = 16f;
    private static final float GAP_DP = 14f;
    private static final float TAB_HEIGHT_DP = 30f;
    private static final float LINE_HEIGHT_DP = 72f;
    private static final float BIG_SP = 34f;
    private static final float SMALL_SP = 12f;
    private static final float FOOT_SP = 13f;
    private static final float TAB_SP = 11.5f;
    /** The smallest a tab label shrinks to when five of them share the card. */
    private static final float TAB_MIN_SP = 6f;
    /** How many facts a foot can hold. */
    private static final int FOOT_ROWS = 3;
    /** What a reading with no value shows. */
    private static final String DASH = "–";

    /**
     * What a sheet over the bar needs of it: its glass, its ink and its corner. The popover itself
     * wears the physical surface; the window menu still dresses by this.
     */
    public interface Style {
        @Nullable Drawable glass(float radiusPx, @NonNull View anchor);

        float cornerRadiusPx();

        int ink();

        /** The scheme's accent, for what is chosen; the ink where a card has none of its own. */
        default int accent() {
            return ink();
        }
    }

    /** What the popover asks of its owner. */
    public interface Listener {
        /** A touch outside the popover. */
        void onDismiss();
    }

    @NonNull private final Listener mListener;
    @NonNull private final PhysicalSurface.Spec mSpec;
    private final int mAccent;
    private final float mDensity;
    @NonNull private final FrameLayout mCard;
    @NonNull private final int[] mInsets;
    /** The row of tabs: the four glyphs, then what is playing. */
    private static final ReadingKind[] ROW = {ReadingKind.CPU, ReadingKind.RAM, ReadingKind.BATTERY,
        ReadingKind.WEATHER, StatusPopoverPage.MEDIA_TAB};

    @NonNull private final TextView[] mTabs = new TextView[ROW.length];
    /** The readings' part of the body; it keeps its room under the Media tab, so every tab is one height. */
    @NonNull private final LinearLayout mReadings;
    @NonNull private final LinearLayout mFirst;
    @NonNull private final LinearLayout mSecond;
    @NonNull private final SparklineView mLine;
    @NonNull private final TextView mLineStart;
    @NonNull private final TextView mLineEnd;
    @NonNull private final LinearLayout[] mFoot = new LinearLayout[FOOT_ROWS];
    @NonNull private final View mFootRule;
    @NonNull private final StatusMediaPanel mMedia;
    @Nullable private Drawable mMediaIcon;
    @Nullable private String mMediaIconPackage;

    @NonNull private ReadingKind mTab = StatusPopoverPage.TABS[0];
    @Nullable private ReadingDetails mDetails;
    private boolean mFahrenheit;
    private boolean mClosing;
    /** How the forecast writes the hour being lived through, where the weather's line starts. */
    @NonNull private final SimpleDateFormat mHour = new SimpleDateFormat("yyyy-MM-dd'T'HH':00'", Locale.ROOT);

    @SuppressLint("ClickableViewAccessibility")
    public ReadingCardView(@NonNull Context context, @NonNull Listener listener) {
        super(context);
        mListener = listener;
        mDensity = context.getResources().getDisplayMetrics().density;
        mSpec = PhysicalSurfaceViews.spec(context, PhysicalSurface.Level.RAISED);
        mAccent = PhysicalSurfaceViews.palette(context).primary;
        setContentDescription(context.getString(R.string.status_popover));

        mCard = new FrameLayout(context);
        mInsets = PhysicalSurfaceViews.dress(mCard, mSpec, RADIUS_DP * mDensity, 0);
        // A touch on the popover is its own; only the scrim around it closes.
        mCard.setClickable(true);
        ScrollView scroll = new ScrollView(context);
        scroll.setVerticalScrollBarEnabled(false);
        scroll.setOverScrollMode(OVER_SCROLL_NEVER);
        LinearLayout body = new LinearLayout(context);
        body.setOrientation(LinearLayout.VERTICAL);
        int pad = px(PAD_DP);
        body.setPadding(pad, pad, pad, pad);
        scroll.addView(body, new ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT));
        mCard.addView(scroll, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT));

        body.addView(tabs(context), new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT));
        FrameLayout pages = new FrameLayout(context);
        body.addView(pages, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT));
        mReadings = new LinearLayout(context);
        mReadings.setOrientation(LinearLayout.VERTICAL);
        pages.addView(mReadings, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT));

        LinearLayout big = new LinearLayout(context);
        big.setOrientation(LinearLayout.HORIZONTAL);
        big.setGravity(Gravity.BOTTOM);
        mFirst = bigReading(context);
        mSecond = bigReading(context);
        big.addView(mFirst, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        LinearLayout.LayoutParams second = new LinearLayout.LayoutParams(0,
            ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        second.setMarginStart(px(24f));
        big.addView(mSecond, second);
        mReadings.addView(big, spaced(ViewGroup.LayoutParams.WRAP_CONTENT, GAP_DP));

        mLine = new SparklineView(context, mSpec.ink, mAccent);
        mReadings.addView(mLine, spaced(px(LINE_HEIGHT_DP), GAP_DP));
        LinearLayout ends = new LinearLayout(context);
        ends.setOrientation(LinearLayout.HORIZONTAL);
        ends.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
        mLineStart = text(context, SMALL_SP, dim());
        mLineEnd = text(context, SMALL_SP, dim());
        mLineEnd.setGravity(Gravity.END);
        ends.addView(mLineStart, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        ends.addView(mLineEnd, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        mReadings.addView(ends, spaced(ViewGroup.LayoutParams.WRAP_CONTENT, 6f));

        mFootRule = new View(context);
        mFootRule.setBackgroundColor(mSpec.divider);
        mFootRule.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        mReadings.addView(mFootRule, spaced(Math.max(1, px(1f)), 12f));
        for (int i = 0; i < FOOT_ROWS; i++) {
            mFoot[i] = footRow(context);
            mReadings.addView(mFoot[i], spaced(ViewGroup.LayoutParams.WRAP_CONTENT, i == 0 ? 10f : 6f));
        }

        // Concentric with the card: its corner less the padding the art stands in by.
        mMedia = new StatusMediaPanel(context, mSpec, dim(), px(RADIUS_DP - PAD_DP));
        mMedia.setVisibility(GONE);
        LayoutParams media = new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP);
        media.topMargin = px(GAP_DP);
        pages.addView(mMedia, media);

        addView(mCard, new LayoutParams(px(WIDTH_DP) + mInsets[0] + mInsets[2],
            ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP | Gravity.START));
        setOnTouchListener((v, event) -> {
            if (event.getActionMasked() == MotionEvent.ACTION_DOWN) mListener.onDismiss();
            return true;
        });
        select(mTab);
    }

    // ---- building --------------------------------------------------------------------------------

    /** The tab strip: one pill per reading, the chosen one in the accent. */
    @NonNull
    private View tabs(@NonNull Context context) {
        LinearLayout row = new LinearLayout(context);
        row.setOrientation(LinearLayout.HORIZONTAL);
        int inner = px(3f);
        row.setPadding(inner, inner, inner, inner);
        GradientDrawable track = new GradientDrawable();
        track.setCornerRadius(999f * mDensity);
        track.setColor(ColorUtils.setAlphaComponent(mSpec.ink, 18));
        row.setBackground(track);
        for (int i = 0; i < mTabs.length; i++) {
            ReadingKind kind = ROW[i];
            TextView tab = text(context, TAB_SP, mSpec.ink);
            tab.setText(nameOf(kind));
            tab.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
            tab.setGravity(Gravity.CENTER);
            // Five labels share the card: they shrink to fit one line (never wrap or ellipsize) at any font scale.
            tab.setMinWidth(0);
            tab.setMinimumWidth(0);
            TextViewCompat.setAutoSizeTextTypeUniformWithConfiguration(tab, (int) TAB_MIN_SP, (int) TAB_SP, 1,
                TypedValue.COMPLEX_UNIT_SP);
            tab.setFocusable(true);
            tab.setClickable(true);
            tab.setOnClickListener(v -> {
                select(kind);
                refresh();
            });
            if (kind == StatusPopoverPage.MEDIA_TAB) tab.setVisibility(GONE);
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(0, px(TAB_HEIGHT_DP), 1f);
            if (i > 0) params.setMarginStart(px(4f));
            row.addView(tab, params);
            mTabs[i] = tab;
        }
        return row;
    }

    /** One large reading: its name small and dim over its value. */
    @NonNull
    private LinearLayout bigReading(@NonNull Context context) {
        LinearLayout column = new LinearLayout(context);
        column.setOrientation(LinearLayout.VERTICAL);
        column.setFocusable(true);
        column.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_YES);
        TextView name = text(context, SMALL_SP, dim());
        name.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        TextView value = text(context, BIG_SP, mSpec.ink);
        value.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        value.setIncludeFontPadding(false);
        value.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        column.addView(name);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
            ViewGroup.LayoutParams.WRAP_CONTENT);
        params.topMargin = px(2f);
        column.addView(value, params);
        return column;
    }

    /** One fact at the foot: its name at the start, its value at the end. */
    @NonNull
    private LinearLayout footRow(@NonNull Context context) {
        LinearLayout row = new LinearLayout(context);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setFocusable(true);
        row.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_YES);
        TextView name = text(context, FOOT_SP, dim());
        name.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        TextView value = text(context, FOOT_SP, mSpec.ink);
        value.setGravity(Gravity.END);
        value.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        row.addView(name, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
            ViewGroup.LayoutParams.WRAP_CONTENT));
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(0,
            ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        params.setMarginStart(px(12f));
        row.addView(value, params);
        return row;
    }

    @NonNull
    private TextView text(@NonNull Context context, float sp, int color) {
        // AppCompat's text view: TextViewCompat autosizes only these before API 27.
        TextView text = new androidx.appcompat.widget.AppCompatTextView(context);
        text.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        text.setTextColor(color);
        text.setSingleLine(true);
        text.setEllipsize(TextUtils.TruncateAt.END);
        return text;
    }

    @NonNull
    private LinearLayout.LayoutParams spaced(int height, float topDp) {
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, height);
        params.topMargin = px(topDp);
        return params;
    }

    private int dim() {
        return ColorUtils.setAlphaComponent(mSpec.ink, 0xB8);
    }

    private int px(float dp) {
        return Math.round(dp * mDensity);
    }

    // ---- showing ---------------------------------------------------------------------------------

    /**
     * Opens the popover in the SHEETS layer at the status group's {@code cell} in {@code bar}, on
     * {@code tab}: upward from a bar at the bottom, downward from one at the top, clear of the
     * keyboard. False when there is no sheets layer (nothing shows).
     */
    public boolean show(@NonNull View bar, @NonNull Rect cell, @NonNull ReadingKind tab) {
        if (isOpen()) return true;
        if (mClosing) {
            // Reopened while it was leaving: it comes back from where it is.
            animate().cancel();
            finishClose();
        }
        ViewGroup host = WindowLayers.host(id -> bar.getRootView().findViewById(id), WindowLayer.SHEETS);
        if (host == null || host.getWidth() <= 0 || host.getHeight() <= 0) return false;
        select(StatusPopoverPage.settledTab(tab, TopPaneFeed.getMedia() != null));
        refresh();
        int[] bl = new int[2];
        int[] hl = new int[2];
        bar.getLocationOnScreen(bl);
        host.getLocationOnScreen(hl);
        StatusPopoverPlacement.Box anchor = new StatusPopoverPlacement.Box(bl[0] - hl[0] + cell.left,
            bl[1] - hl[1] + cell.top, bl[0] - hl[0] + cell.right, bl[1] - hl[1] + cell.bottom);
        boolean barOnTop = (anchor.top + anchor.bottom) / 2 < host.getHeight() / 2;

        int cardWidth = px(WIDTH_DP) + mInsets[0] + mInsets[2];
        mCard.measure(MeasureSpec.makeMeasureSpec(cardWidth, MeasureSpec.EXACTLY),
            MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED));
        int surfaceHeight = mCard.getMeasuredHeight() - mInsets[1] - mInsets[3];
        StatusPopoverPlacement.Result placed = StatusPopoverPlacement.place(anchor, safeArea(host, hl),
            keyboardTop(host, hl), px(WIDTH_DP), surfaceHeight, barOnTop,
            px(StatusPopoverPlacement.GAP_DP), px(StatusPopoverPlacement.MARGIN_DP));
        StatusPopoverPlacement.Box box = placed.box;
        LayoutParams params = (LayoutParams) mCard.getLayoutParams();
        params.width = box.width() + mInsets[0] + mInsets[2];
        params.height = box.height() < surfaceHeight
            ? box.height() + mInsets[1] + mInsets[3] : ViewGroup.LayoutParams.WRAP_CONTENT;
        // Pinned at its bar-side edge, so a later change of height (a tab, the media widget) grows
        // away from the bar, never over it.
        boolean up = placed.direction == StatusPopoverPlacement.Direction.UP;
        params.gravity = (up ? Gravity.BOTTOM : Gravity.TOP) | Gravity.START;
        params.leftMargin = box.left - mInsets[0];
        params.topMargin = up ? 0 : box.top - mInsets[1];
        params.bottomMargin = up ? host.getHeight() - box.bottom - mInsets[3] : 0;
        mCard.setLayoutParams(params);
        host.addView(this, new ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT));
        updateLive();

        // It grows out of the status group: from the anchor's end, at the side it opened from.
        mCard.setPivotX(Math.max(0, Math.min(params.width, anchor.right - params.leftMargin)));
        mCard.setPivotY(up ? mInsets[1] + box.height() : mInsets[1]);
        mCard.setAlpha(0f);
        mCard.setScaleX(StatusPopoverPlacement.START_SCALE);
        mCard.setScaleY(StatusPopoverPlacement.START_SCALE);
        mCard.animate().alpha(1f).scaleX(1f).scaleY(1f)
            .setDuration(StatusPopoverPlacement.OPEN_MS)
            .setInterpolator(new DecelerateInterpolator())
            .setListener(null)
            .start();
        return true;
    }

    /** The safe area in the host's coordinates: the window less its system bars and cutout. */
    @NonNull
    private static StatusPopoverPlacement.Box safeArea(@NonNull ViewGroup host, @NonNull int[] hl) {
        androidx.core.graphics.Insets bars = androidx.core.graphics.Insets.NONE;
        WindowInsetsCompat insets = ViewCompat.getRootWindowInsets(host);
        if (insets != null) {
            bars = insets.getInsets(WindowInsetsCompat.Type.systemBars()
                | WindowInsetsCompat.Type.displayCutout());
        }
        View root = host.getRootView();
        int[] rl = new int[2];
        root.getLocationOnScreen(rl);
        int left = Math.max(0, rl[0] + bars.left - hl[0]);
        int top = Math.max(0, rl[1] + bars.top - hl[1]);
        int right = Math.min(host.getWidth(), rl[0] + root.getWidth() - bars.right - hl[0]);
        int bottom = Math.min(host.getHeight(), rl[1] + root.getHeight() - bars.bottom - hl[1]);
        return new StatusPopoverPlacement.Box(left, top, Math.max(left, right), Math.max(top, bottom));
    }

    /**
     * The top of whatever keyboard stands now, in the host's coordinates: the system keyboard's
     * inset, the in-app keyboard and the extra-keys row; {@link StatusPopoverPlacement#NO_KEYBOARD}
     * with none.
     */
    private static int keyboardTop(@NonNull ViewGroup host, @NonNull int[] hl) {
        int top = StatusPopoverPlacement.NO_KEYBOARD;
        View root = host.getRootView();
        WindowInsetsCompat insets = ViewCompat.getRootWindowInsets(host);
        if (insets != null && insets.isVisible(WindowInsetsCompat.Type.ime())) {
            int ime = insets.getInsets(WindowInsetsCompat.Type.ime()).bottom;
            if (ime > 0) {
                int[] rl = new int[2];
                root.getLocationOnScreen(rl);
                top = rl[1] + root.getHeight() - ime - hl[1];
            }
        }
        int[] at = new int[2];
        for (int id : new int[] {R.id.inapp_keyboard_container, R.id.terminal_toolbar_host}) {
            View keys = root.findViewById(id);
            if (keys == null || !keys.isShown() || keys.getHeight() <= 0) continue;
            keys.getLocationOnScreen(at);
            top = Math.min(top, at[1] - hl[1]);
        }
        return top;
    }

    /** Whether the popover is on screen and not on its way out. */
    public boolean isOpen() {
        return getParent() != null && !mClosing;
    }

    /** The tab label at {@code index} of the row. */
    @androidx.annotation.VisibleForTesting
    @NonNull
    TextView tabAt(int index) {
        return mTabs[index];
    }

    /** Whether the Media panel holds playback or art. */
    @androidx.annotation.VisibleForTesting
    boolean mediaPanelHoldsPlayback() {
        return mMedia.holdsPlayback() || mMedia.holdsArt();
    }

    /** Takes the popover off the screen, shrinking back into the status group. */
    public void close() {
        if (!isOpen()) return;
        mClosing = true;
        updateLive();
        mCard.animate().alpha(0f)
            .scaleX(StatusPopoverPlacement.START_SCALE).scaleY(StatusPopoverPlacement.START_SCALE)
            .setDuration(StatusPopoverPlacement.CLOSE_MS)
            .setInterpolator(new AccelerateInterpolator())
            .setListener(new AnimatorListenerAdapter() {
                private boolean mCancelled;

                @Override public void onAnimationCancel(Animator animation) {
                    mCancelled = true;
                }

                @Override public void onAnimationEnd(Animator animation) {
                    mCard.animate().setListener(null);
                    if (!mCancelled) finishClose();
                }
            })
            .start();
    }

    private void finishClose() {
        mClosing = false;
        ViewGroup parent = getParent() instanceof ViewGroup ? (ViewGroup) getParent() : null;
        if (parent != null) parent.removeView(this);
    }

    // ---- what it shows ---------------------------------------------------------------------------

    /** The readings to show, read again on each change while the popover is open. */
    public void bind(@NonNull ReadingDetails details, boolean fahrenheit) {
        mDetails = details;
        mFahrenheit = fahrenheit;
        refresh();
    }

    /** The tab chosen now. */
    @NonNull
    ReadingKind tab() {
        return mTab;
    }

    private void select(@NonNull ReadingKind tab) {
        mTab = tab;
        boolean media = tab == StatusPopoverPage.MEDIA_TAB;
        mReadings.setVisibility(media ? INVISIBLE : VISIBLE);
        mMedia.setVisibility(media ? VISIBLE : GONE);
        updateLive();
        for (int i = 0; i < mTabs.length; i++) {
            boolean on = ROW[i] == tab;
            TextView view = mTabs[i];
            view.setSelected(on);
            view.setTextColor(on ? mSpec.fill : ColorUtils.setAlphaComponent(mSpec.ink, 0xD0));
            if (on) {
                GradientDrawable pill = new GradientDrawable();
                pill.setCornerRadius(999f * mDensity);
                pill.setColor(mAccent);
                view.setBackground(pill);
            } else {
                view.setBackground(PhysicalSurfaceViews.rowStateLayer(getContext(), mSpec));
            }
        }
    }

    private void refresh() {
        refreshReadings();
        refreshMedia();
    }

    private void refreshReadings() {
        ReadingDetails details = mDetails;
        if (details == null) details = new ReadingDetails();
        Context context = getContext();
        long now = android.os.SystemClock.uptimeMillis();
        String hour = mHour.format(new Date());
        StatusPopoverPage page = StatusPopoverPage.of(mTab, details, mFahrenheit, hour, now);
        bindBig(mFirst, page.first);
        bindBig(mSecond, page.second);
        mLine.setLine(page.line, page.lineCount, page.lineLow, page.lineHigh);
        if (page.span == StatusPopoverPage.Span.PAST) {
            long seconds = Math.round(page.spanMs / 1000.0);
            mLineStart.setText(page.lineCount < 2 ? "" : seconds >= 55
                ? context.getString(R.string.status_popover_minute_ago)
                : context.getString(R.string.status_popover_seconds_ago, (int) Math.max(1, seconds)));
            mLineEnd.setText(R.string.status_popover_line_now);
            mLine.setContentDescription(page.lineCount == 0
                ? context.getString(R.string.status_popover_line_empty)
                : context.getString(R.string.status_popover_line_past, context.getString(nameOf(mTab))));
        } else {
            mLineStart.setText(R.string.status_popover_line_now);
            mLineEnd.setText(page.lineCount < 2 ? ""
                : context.getString(R.string.status_popover_hours_ahead, page.lineCount - 1));
            mLine.setContentDescription(page.lineCount == 0
                ? context.getString(R.string.status_popover_line_empty)
                : context.getString(R.string.status_popover_line_forecast, Math.max(1, page.lineCount - 1)));
        }
        for (int i = 0; i < FOOT_ROWS; i++) {
            boolean shown = i < page.foot.length;
            // An unused row keeps its room, so every tab is the same height.
            mFoot[i].setVisibility(shown ? VISIBLE : INVISIBLE);
            if (shown) bindFoot(mFoot[i], page.foot[i]);
        }
        mFootRule.setVisibility(page.foot.length > 0 ? VISIBLE : GONE);
    }

    /**
     * The Media tab: in the row only while something plays; the popover falls back to the first tab
     * when playback ends under it.
     */
    private void refreshMedia() {
        TopPaneMediaState media = TopPaneFeed.getMedia();
        TextView tab = mTabs[ROW.length - 1];
        int shown = media != null ? VISIBLE : GONE;
        if (tab.getVisibility() != shown) tab.setVisibility(shown);
        ReadingKind settled = StatusPopoverPage.settledTab(mTab, media != null);
        if (settled != mTab) {
            select(settled);
            refreshReadings();
        }
        // The art is bound only while the Media page is in a window: not under another tab, and
        // not for a popover that never opened.
        if (media != null && mTab == StatusPopoverPage.MEDIA_TAB && getParent() != null) {
            mMedia.bind(media, ownerIcon(media.packageName));
        } else {
            mMedia.clear();
        }
        updateLive();
    }

    /** The Media tab is live (bars capturing, times moving) only while it is open, chosen and playing. */
    private void updateLive() {
        TopPaneMediaState media = TopPaneFeed.getMedia();
        mMedia.setLive(isOpen() && mTab == StatusPopoverPage.MEDIA_TAB && media != null && media.playing);
    }

    @Override
    public void onTopPaneFeedChanged() {
        if (getParent() != null) refreshMedia();
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        TopPaneFeed.addObserver(this);
        refreshMedia();
    }

    @Override
    protected void onDetachedFromWindow() {
        TopPaneFeed.removeObserver(this);
        // The card is kept between openings: it lets go of the art and the playback until shown again.
        mMedia.clear();
        super.onDetachedFromWindow();
    }

    private void bindBig(@NonNull LinearLayout column, @NonNull StatusPopoverPage.Stat stat) {
        TextView name = (TextView) column.getChildAt(0);
        TextView value = (TextView) column.getChildAt(1);
        String label = getContext().getString(labelOf(stat.label));
        name.setText(label);
        String shown = shownValue(stat);
        value.setText(shown);
        column.setContentDescription(spoken(label, stat, shown));
    }

    private void bindFoot(@NonNull LinearLayout row, @NonNull StatusPopoverPage.Stat stat) {
        TextView name = (TextView) row.getChildAt(0);
        TextView value = (TextView) row.getChildAt(1);
        String label = getContext().getString(labelOf(stat.label));
        name.setText(label);
        String shown = shownValue(stat);
        value.setText(shown);
        row.setContentDescription(spoken(label, stat, shown));
    }

    @NonNull
    private String shownValue(@NonNull StatusPopoverPage.Stat stat) {
        if (stat.value != null) return stat.value;
        if (stat.word != null) return getContext().getString(wordOf(stat.word));
        return DASH;
    }

    /** What a reading says aloud: its name and value, or for a dash, why there is none. */
    @NonNull
    private String spoken(@NonNull String label, @NonNull StatusPopoverPage.Stat stat, @NonNull String shown) {
        if (stat.missing == StatusPopoverPage.Missing.NOT_EXPOSED) {
            return getContext().getString(R.string.status_popover_not_exposed, label);
        }
        if (stat.missing == StatusPopoverPage.Missing.NOT_YET) {
            return getContext().getString(R.string.status_popover_not_yet, label);
        }
        return label + ", " + shown;
    }

    @Nullable
    private Drawable ownerIcon(@NonNull String packageName) {
        if (packageName.isEmpty()) return null;
        if (!packageName.equals(mMediaIconPackage)) {
            mMediaIconPackage = packageName;
            try {
                mMediaIcon = getContext().getPackageManager().getApplicationIcon(packageName);
            } catch (Exception e) {
                mMediaIcon = null;
            }
        }
        return mMediaIcon;
    }

    @StringRes
    static int labelOf(@NonNull StatusPopoverPage.Label label) {
        switch (label) {
            case IN_USE: return R.string.status_popover_in_use;
            case TEMPERATURE: return R.string.status_popover_temperature;
            case FREE: return R.string.status_popover_free;
            case CHARGE: return R.string.status_popover_charge;
            case NOW: return R.string.status_popover_now;
            case FEELS_LIKE: return R.string.status_popover_feels_like;
            case CORES: return R.string.status_popover_cores;
            case TOP_SPEED: return R.string.status_popover_top_speed;
            case USED: return R.string.status_popover_used;
            case TOTAL: return R.string.status_popover_total;
            case STATUS: return R.string.status_popover_status;
            case HUMIDITY: return R.string.status_popover_humidity;
            case PLACE:
            default: return R.string.status_popover_place;
        }
    }

    @StringRes
    static int wordOf(@NonNull StatusPopoverPage.Word word) {
        switch (word) {
            case CHARGING: return R.string.status_popover_charging;
            case FULL: return R.string.status_popover_full;
            case ON_BATTERY:
            default: return R.string.status_popover_on_battery;
        }
    }

    @StringRes
    static int nameOf(@NonNull ReadingKind kind) {
        switch (kind) {
            case CPU: return R.string.control_bar_reading_cpu;
            case RAM: return R.string.control_bar_reading_ram;
            case WEATHER: return R.string.control_bar_reading_weather;
            case MEDIA: return R.string.control_bar_reading_media;
            case BATTERY:
            default: return R.string.control_bar_reading_battery;
        }
    }
}
