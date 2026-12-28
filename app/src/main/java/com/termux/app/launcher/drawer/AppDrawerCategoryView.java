package com.termux.app.launcher.drawer;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Color;
import android.graphics.Rect;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.SystemClock;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.TextUtils;
import android.text.style.ForegroundColorSpan;
import android.text.style.RelativeSizeSpan;
import android.text.style.StyleSpan;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.VelocityTracker;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
import android.view.ViewOutlineProvider;
import android.view.ViewParent;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.graphics.ColorUtils;
import androidx.recyclerview.widget.GridLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.termux.R;
import com.termux.app.Spring;
import com.termux.app.launcher.AppShelf;
import com.termux.app.launcher.model.LauncherAppEntry;
import com.termux.app.chrome.ChromeShade;
import com.termux.app.launcher.drawer.AppDrawerCategoryTouchRegions.Part;
import com.termux.app.launcher.drawer.AppDrawerTransitionGeometry.Frame;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** Category overview/detail container. It observes streams but never intercepts a child touch. */
public final class AppDrawerCategoryView extends ViewGroup
    implements AppDrawerCategoryTileView.ExpansionListener {

    /** Header-row geometry from the redesign mock. */
    private static final float CHEVRON_SIZE_DP = 30f;
    /** Inset of the drawn arrow inside its circle, so the icon reads at ~16dp in a 30dp ring. */
    private static final float CHEVRON_ICON_INSET_DP = 7f;
    private static final float HEADER_ITEM_GAP_DP = 10f;
    private static final float HEADER_SIDE_INSET_DP = 16f;

    private final RecyclerView overview;
    private final RecyclerView detailList;
    private final TextView detailHeader;
    @Nullable private java.util.function.BiConsumer<AppDrawerCategory, View> headerHoldListener;
    private final ImageView collapseChevron;
    private final TextView detailCount;
    private final TextView emptyState;
    private final AppDrawerCategoryMorphView morph;
    private final GridLayoutManager overviewLayout;
    private final GridLayoutManager detailLayout;
    private final AppDrawerCategoryTileAdapter tileAdapter;
    private final AppDrawerCategoryDetailAdapter detailAdapter;
    private final TileSpacingDecoration tileSpacing = new TileSpacingDecoration();
    private final AppDrawerCategoryExpansionModel expansion =
        new AppDrawerCategoryExpansionModel();
    private final AppDrawerCategoryGesturePolicy gesturePolicy =
        new AppDrawerCategoryGesturePolicy();
    /** The one house spring specified by B-5; there is no per-view frame callback. */
    private final Spring expansionSpring = new Spring(0f, 420f, 41f);
    /** Progress within ~5px of the end counts as arrived; see the snap in {@link #advance}. */
    private static final float SETTLE_SNAP_PROGRESS = 0.002f;
    /** Residual spring velocity (progress/s) slow enough to snap without a visible step. */
    private static final float SETTLE_SNAP_VELOCITY = 0.15f;
    private final ClickGate clickGate = new ClickGate();
    private final int touchSlop;

    /** Where the tapped card sat: the detail content grows out of it instead of fading in flat. */
    @Nullable private Frame expandSource;
    private final Rect morphClip = new Rect();
    @Nullable private AppDrawerCategoryGridMetrics metrics;
    @Nullable private Runnable frameRequestListener;
    @Nullable private Runnable popupDismissCallback;
    @NonNull private List<AppDrawerCategoryBucket> buckets = Collections.emptyList();
    /** {@link #setCatalogueLoaded}: false while the catalogue (re)loads. */
    private boolean catalogueLoaded = true;
    @Nullable private AppDrawerCategoryBucket selectedBucket;
    @NonNull private Part streamPart = Part.OUTSIDE;
    private boolean streamFinalized;
    private float downRawY;
    /** See {@link #setBottomInsetPx}; zero until the controller sets it. */
    private int bottomInset;
    /** The band at the top the floating chrome holds; see {@link #setTopInsetPx}. */
    private int topInset;
    /** The row above the cards, made the first time it has something to say; see {@link #setNotice}. */
    @Nullable private AppDrawerCategoryNoticeRow noticeRow;
    private boolean noticeShown;
    /** What the row and its gap take above the first cards, as list padding; 0 with no row. */
    private int noticeBand;
    private float collapseStartProgress = 1f;
    private float headerDownX;
    private float headerDownY;
    private boolean headerMoved;
    /** Raw-stream state for a pull that starts on the open folder's empty pane. */
    private boolean emptyPaneTracking;
    private float emptyPaneDownRawX;
    @Nullable private VelocityTracker emptyPaneVelocity;

    public AppDrawerCategoryView(@NonNull Context context,
                                 @Nullable AppShelf shelf) {
        super(context);
        // The whole category host starts below the fixed search pill. Keep its overview, detail and
        // morph frames inside that rectangle; the drawer's drag overlay is a sibling and remains
        // deliberately unconstrained.
        setClipChildren(true);
        setClipToPadding(true);
        setOutlineProvider(ViewOutlineProvider.BOUNDS);
        setClipToOutline(true);
        touchSlop = ViewConfiguration.get(context).getScaledTouchSlop();

        tileAdapter = new AppDrawerCategoryTileAdapter(shelf);
        tileAdapter.setExpansionListener(this);
        tileAdapter.setClickGate(clickGate);
        overviewLayout = new GridLayoutManager(context, 1);
        overview = new AppDrawerFadingList(context);
        overview.setLayoutManager(overviewLayout);
        overview.setAdapter(tileAdapter);
        overview.setHasFixedSize(true);
        // Prefetch on and the default view cache: a tile bind renders seven icons, resolves theme
        // colours and requests layout — with a zero cache every tile nudged one pixel off-screen
        // paid all of that again on the way back, on the scroll frame itself.
        overview.setItemAnimator(null);
        overview.setOverScrollMode(OVER_SCROLL_NEVER);
        overview.setClipToPadding(false);
        overview.setOutlineProvider(ViewOutlineProvider.BOUNDS);
        overview.setClipToOutline(true);
        overview.addItemDecoration(tileSpacing);
        overview.addOnScrollListener(popupDismissScrollListener());
        overview.addOnScrollListener(new RecyclerView.OnScrollListener() {
            @Override public void onScrolled(@NonNull RecyclerView recyclerView, int dx, int dy) {
                followOverview();
            }
        });
        overview.addOnItemTouchListener(new NoticeTap());
        addView(overview);

        detailAdapter = new AppDrawerCategoryDetailAdapter(shelf);
        detailAdapter.setClickGate(clickGate);
        detailLayout = new GridLayoutManager(context, AppDrawerGridMetrics.MIN_COLUMNS);
        AppDrawerFadingList detailFade = new AppDrawerFadingList(context);
        // The list starts under its own header: only the card's bottom edge dissolves rows.
        detailFade.setFadeEdges(false, true);
        detailList = detailFade;
        detailList.setLayoutManager(detailLayout);
        detailList.setAdapter(detailAdapter);
        detailList.setHasFixedSize(true);
        // Same rationale as the overview above: let prefetch and the view cache absorb rebinds.
        detailList.setItemAnimator(null);
        detailList.setOverScrollMode(OVER_SCROLL_NEVER);
        detailList.setClipToPadding(true);
        detailList.setOutlineProvider(ViewOutlineProvider.BOUNDS);
        detailList.setClipToOutline(true);
        detailList.setVisibility(INVISIBLE);
        detailList.addOnScrollListener(popupDismissScrollListener());
        addView(detailList);

        detailHeader = new TextView(context);
        detailHeader.setTextSize(TypedValue.COMPLEX_UNIT_SP, 17f);
        detailHeader.setTypeface(Typeface.create("sans-serif",
            Typeface.BOLD));
        detailHeader.setSingleLine(true);
        detailHeader.setEllipsize(TextUtils.TruncateAt.END);
        detailHeader.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
        detailHeader.setIncludeFontPadding(false);
        detailHeader.setTextColor(shelf == null ? Color.WHITE : shelf.drawerTextColor());
        detailHeader.setClickable(true);
        detailHeader.setVisibility(INVISIBLE);
        detailHeader.setOnClickListener(view -> {
            if (!headerMoved && !clickGate.suppressCellClick()) collapse();
        });
        // Holding an open category's name offers its own actions (rename, fill, delete).
        detailHeader.setOnLongClickListener(view -> {
            AppDrawerCategoryBucket bucket = selectedBucket;
            java.util.function.BiConsumer<AppDrawerCategory, View> listener = headerHoldListener;
            if (headerMoved || bucket == null || listener == null) return false;
            clickGate.suppress();
            listener.accept(bucket.category, view);
            return true;
        });
        detailHeader.setOnTouchListener((view, event) -> {
            switch (event.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    headerDownX = event.getX();
                    headerDownY = event.getY();
                    headerMoved = false;
                    break;
                case MotionEvent.ACTION_MOVE:
                    if (Math.abs(event.getX() - headerDownX) > touchSlop
                        || Math.abs(event.getY() - headerDownY) > touchSlop) {
                        headerMoved = true;
                        clickGate.suppress();
                    }
                    break;
                case MotionEvent.ACTION_CANCEL:
                    headerMoved = true;
                    break;
                default:
                    break;
            }
            return false;
        });
        addView(detailHeader);

        // The mock's back affordance: a 30dp circle with a hairline ring, one more collapse target
        // alongside the title itself. Same click gate, same collapse.
        //
        // A drawn icon, not a glyph. It used to be the "‹" character in a TextView, and a single
        // angle quotation mark is typeset small and high in its em box — so it sat above the row no
        // matter how the box was aligned, and it read as a quote mark rather than as Back.
        collapseChevron = new ImageView(context);
        collapseChevron.setImageResource(R.drawable.ic_category_back_arrow);
        collapseChevron.setScaleType(ImageView.ScaleType.FIT_CENTER);
        int chevronPadding = Math.round(CHEVRON_ICON_INSET_DP
            * getResources().getDisplayMetrics().density);
        collapseChevron.setPadding(chevronPadding, chevronPadding, chevronPadding, chevronPadding);
        collapseChevron.setColorFilter(shelf == null ? Color.WHITE : shelf.drawerTextColor());
        GradientDrawable ring =
            new GradientDrawable();
        ring.setShape(GradientDrawable.OVAL);
        ring.setColor(Color.TRANSPARENT);
        // The chevron's ring is the collapse target's only edge, so it follows what the drawer is
        // standing on rather than staying white light over a light band.
        ring.setStroke(Math.max(1, Math.round(
            getResources().getDisplayMetrics().density)), ChromeShade.rim(0x2EFFFFFF));
        collapseChevron.setBackground(ring);
        collapseChevron.setClickable(true);
        collapseChevron.setVisibility(INVISIBLE);
        collapseChevron.setOnClickListener(view -> {
            if (!clickGate.suppressCellClick()) collapse();
        });
        addView(collapseChevron);

        // Trailing "N APPS" count, mono and quiet, per the mock's header metadata style.
        detailCount = new TextView(context);
        detailCount.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10f);
        detailCount.setTypeface(Typeface.MONOSPACE);
        detailCount.setLetterSpacing(0.16f);
        detailCount.setSingleLine(true);
        detailCount.setIncludeFontPadding(false);
        detailCount.setGravity(Gravity.END | Gravity.CENTER_VERTICAL);
        detailCount.setTextColor(halfAlpha(shelf == null ? Color.WHITE
            : shelf.drawerTextColor()));
        detailCount.setClickable(false);
        detailCount.setVisibility(INVISIBLE);
        addView(detailCount);

        emptyState = new TextView(context);
        emptyState.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f);
        emptyState.setGravity(Gravity.CENTER);
        emptyState.setLineSpacing(0f, 1.25f);
        int emptyColor = shelf == null ? Color.WHITE : shelf.drawerTextColor();
        emptyState.setTextColor(emptyColor);
        emptyState.setText(emptyStateText(emptyColor));
        emptyState.setFocusable(false);
        emptyState.setClickable(false);
        addView(emptyState);

        morph = new AppDrawerCategoryMorphView(context);
        morph.setVisibility(INVISIBLE);
        addView(morph);
    }

    /**
     * Whether the catalogue behind the buckets has finished loading. While it (re)loads the
     * buckets may be empty for no reason the user should see, so "Nothing here yet" waits for it.
     */
    public void setCatalogueLoaded(boolean loaded) {
        if (catalogueLoaded == loaded) return;
        catalogueLoaded = loaded;
        applyEmptyState();
    }

    /** "Nothing here yet" only once the catalogue has loaded and holds nothing to show. */
    private void applyEmptyState() {
        emptyState.setVisibility(buckets.isEmpty() && catalogueLoaded ? VISIBLE : GONE);
    }

    @Nullable private AppShelf shelf;

    public void setShelf(@Nullable AppShelf shelf) {
        tileAdapter.setShelf(shelf);
        detailAdapter.setShelf(shelf);
        this.shelf = shelf;
        applyInk();
    }

    /** Colours the open category's header and the empty state; the tiles and apps as they are bound. */
    void applyInk() {
        int color = shelf == null ? Color.WHITE : shelf.drawerTextColor();
        detailHeader.setTextColor(color);
        collapseChevron.setColorFilter(color);
        detailCount.setTextColor(halfAlpha(color));
        emptyState.setTextColor(color);
        emptyState.setText(emptyStateText(color));
        if (noticeRow != null && noticeShown)
            noticeRow.bind(noticeRow.message.getText(), noticeAction(noticeRow), color);
    }

    @Nullable
    private static CharSequence noticeAction(@NonNull AppDrawerCategoryNoticeRow row) {
        return row.action.getVisibility() == VISIBLE ? row.action.getText() : null;
    }

    /**
     * Shows a row above the cards that scrolls away with them, or takes it down for a null
     * {@code text}. {@code action} names what the tap does; {@code onTap} null for a row that only
     * tells. The same words again change nothing.
     */
    public void setNotice(@Nullable CharSequence text, @Nullable CharSequence action, @Nullable Runnable onTap) {
        if (text == null) {
            if (!noticeShown) return;
            noticeShown = false;
            applyNoticeBand();
            return;
        }
        AppDrawerCategoryNoticeRow row = noticeRow;
        if (row == null) {
            row = new AppDrawerCategoryNoticeRow(getContext());
            noticeRow = row;
            addView(row, indexOfChild(overview) + 1);
        }
        row.setOnClickListener(onTap == null ? null : view -> {
            if (!clickGate.suppressCellClick() && !AppDrawerContentView.isEditingAround(this)) onTap.run();
        });
        row.setClickable(onTap != null);
        if (noticeShown && TextUtils.equals(row.message.getText(), text)
            && TextUtils.equals(noticeAction(row), action)) return;
        row.bind(text, action, detailHeader.getCurrentTextColor());
        noticeShown = true;
        applyNoticeBand();
    }

    /**
     * Gives the row its band above the first cards. The row is measured here, not in the layout
     * pass, so the list's padding is right before the list is laid out.
     */
    private void applyNoticeBand() {
        AppDrawerCategoryNoticeRow row = noticeRow;
        AppDrawerCategoryGridMetrics current = metrics;
        int band = 0;
        if (noticeShown && row != null && current != null) {
            row.setCard(current.radiusPx, current.innerPaddingPx);
            measureNotice(row, current);
            band = row.getMeasuredHeight() + Math.round(current.itemBottomGapPx);
        }
        // Read before the padding moves: a list at its first row stays there.
        boolean atStart = !overview.canScrollVertically(-1);
        if (band != noticeBand) {
            noticeBand = band;
            overview.setPadding(overview.getPaddingLeft(), overviewTopPaddingPx(),
                overview.getPaddingRight(), overview.getPaddingBottom());
            if (atStart) overview.scrollToPosition(0);
        }
        followOverview();
        requestLayout();
    }

    private static void measureNotice(@NonNull View row, @NonNull AppDrawerCategoryGridMetrics metrics) {
        float width = metrics.spanWidthPx * metrics.columns + metrics.itemGapPx * (metrics.columns - 1)
            - 2f * metrics.tileHorizontalInsetPx;
        row.measure(MeasureSpec.makeMeasureSpec(Math.max(0, Math.round(width)), MeasureSpec.EXACTLY),
            MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED));
    }

    private int overviewTopPaddingPx() {
        return topInset + noticeBand;
    }

    /**
     * Keeps the row where the list's first cards are: it moves, fades and hides with them. Draw
     * state only, so a scroll frame asks for no layout.
     */
    private void followOverview() {
        AppDrawerCategoryNoticeRow row = noticeRow;
        if (row == null) return;
        View first = overviewLayout.findViewByPosition(0);
        if (!noticeShown || first == null || overview.getVisibility() != VISIBLE) {
            row.setVisibility(INVISIBLE);
            return;
        }
        int scrolled = overviewLayout.getDecoratedTop(first) - overview.getPaddingTop();
        row.setVisibility(VISIBLE);
        row.setTranslationY(scrolled);
        float gone = row.getMeasuredHeight() == 0 ? 0f : -scrolled / (float) row.getMeasuredHeight();
        row.setAlpha(overview.getAlpha() * Math.max(0f, Math.min(1f, 1f - gone)));
    }

    /** Hears the row's tap from the list under it, which keeps every drag. */
    private final class NoticeTap extends RecyclerView.SimpleOnItemTouchListener {
        private boolean pressing;
        private float downX;
        private float downY;

        @Override public boolean onInterceptTouchEvent(@NonNull RecyclerView list, @NonNull MotionEvent event) {
            AppDrawerCategoryNoticeRow row = noticeRow;
            if (row == null) return false;
            float x = event.getX();
            float y = event.getY();
            switch (event.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    downX = x;
                    downY = y;
                    press(row, noticeShown && row.isClickable()
                        && list.getScrollState() == RecyclerView.SCROLL_STATE_IDLE
                        && contains(row, x, y - row.getTranslationY()));
                    break;
                case MotionEvent.ACTION_MOVE:
                    if (Math.abs(x - downX) > touchSlop || Math.abs(y - downY) > touchSlop) press(row, false);
                    break;
                case MotionEvent.ACTION_UP:
                    if (pressing) row.performClick();
                    press(row, false);
                    break;
                default:
                    press(row, false);
                    break;
            }
            return false;
        }

        private void press(@NonNull View row, boolean on) {
            pressing = on;
            row.setPressed(on);
        }
    }

    private static int halfAlpha(int color) {
        return ColorUtils.setAlphaComponent(color, 0x80);
    }

    /** "Nothing here yet" over a quieter one-line explanation, per the mock's empty states. */
    @NonNull
    private CharSequence emptyStateText(int color) {
        String title = getResources().getString(R.string.app_drawer_category_empty_title);
        String body = getResources().getString(R.string.app_drawer_category_empty_body);
        SpannableStringBuilder text =
            new SpannableStringBuilder(title + "\n" + body);
        int flags = Spanned.SPAN_EXCLUSIVE_EXCLUSIVE;
        text.setSpan(new StyleSpan(Typeface.BOLD),
            0, title.length(), flags);
        text.setSpan(new RelativeSizeSpan(0.85f),
            title.length() + 1, text.length(), flags);
        text.setSpan(new ForegroundColorSpan(
            ColorUtils.setAlphaComponent(color, 0x73)),
            title.length() + 1, text.length(), flags);
        return text;
    }

    public void setFrameRequestListener(@Nullable Runnable listener) {
        frameRequestListener = listener;
    }

    public void setPopupDismissCallback(@Nullable Runnable callback) {
        popupDismissCallback = callback;
    }

    /** Who hears a hold on the open category's name, with the name's view as the anchor. */
    public void setHeaderHoldListener(
            @Nullable java.util.function.BiConsumer<AppDrawerCategory, View> listener) {
        headerHoldListener = listener;
    }

    @NonNull
    private RecyclerView.OnScrollListener popupDismissScrollListener() {
        return new RecyclerView.OnScrollListener() {
            @Override public void onScrolled(@NonNull RecyclerView recyclerView, int dx, int dy) {
                Runnable callback = popupDismissCallback;
                if ((dx != 0 || dy != 0) && callback != null) callback.run();
            }
        };
    }

    /** Sizes the cards; false, and nothing is laid out, when they are that size already. */
    public boolean setMetrics(@NonNull AppDrawerCategoryGridMetrics metrics) {
        if (metrics.equals(this.metrics)) return false;
        this.metrics = metrics;
        overviewLayout.setSpanCount(Math.max(1, metrics.columns));
        detailLayout.setSpanCount(Math.max(1, metrics.expandedColumns));
        int horizontal = Math.max(0, Math.round(metrics.sidePaddingPx));
        // Bottom padding, not clipped: the last row used to sit flush against the plane's bottom
        // edge, so in landscape — where a second row only half fits — the tiles read as clipped by
        // the plane rather than as a list that scrolls. One row gap of overscroll says the
        // difference, and the tiles still paint into it while dragging.
        overview.setPadding(horizontal, overviewTopPaddingPx(), horizontal, overviewBottomPaddingPx());
        overview.setClipToPadding(false);
        tileSpacing.setMetrics(metrics);
        overview.invalidateItemDecorations();
        tileAdapter.setMetrics(metrics);
        detailAdapter.setMetrics(metrics);
        if (noticeShown) applyNoticeBand();
        requestLayout();
        return true;
    }

    /**
     * The band at the top the floating search chrome holds. The view spans the card; the overview
     * starts its rows below the band (as padding, not clipped, so scrolled tiles pass under the
     * capsule) and the opened category's header and list stand below it. Compared before it is
     * set; not per frame.
     */
    public int getTopInsetPx() {
        return topInset;
    }

    public void setTopInsetPx(int topInsetPx) {
        int inset = Math.max(0, topInsetPx);
        if (inset == topInset) return;
        topInset = inset;
        if (overview.getPaddingTop() != overviewTopPaddingPx()) {
            overview.setPadding(overview.getPaddingLeft(), overviewTopPaddingPx(), overview.getPaddingRight(),
                overview.getPaddingBottom());
        }
        requestLayout();
    }

    /**
     * Ends the last overview card and the opened category's last row {@code bottomInsetPx} above
     * the card's usable bottom. Each tile and row already carries its own trailing gap, which the
     * padding gives back. Not per frame.
     */
    public void setBottomInsetPx(int bottomInsetPx) {
        int inset = Math.max(0, bottomInsetPx);
        if (inset == bottomInset) return;
        bottomInset = inset;
        int detail = AppDrawerContentInsetPolicy.listBottomPaddingPx(inset,
            AppDrawerGridMetrics.rowBottomPx(getResources().getDisplayMetrics().density));
        if (detailList.getPaddingBottom() != detail) {
            detailList.setPadding(0, 0, 0, detail);
            detailList.setClipToPadding(false);
        }
        int overviewBottom = overviewBottomPaddingPx();
        if (overview.getPaddingBottom() != overviewBottom) {
            overview.setPadding(overview.getPaddingLeft(), overview.getPaddingTop(),
                overview.getPaddingRight(), overviewBottom);
        }
    }

    private int overviewBottomPaddingPx() {
        AppDrawerCategoryGridMetrics current = metrics;
        return AppDrawerContentInsetPolicy.listBottomPaddingPx(bottomInset,
            current == null ? 0f : current.itemBottomGapPx);
    }

    public void submitBuckets(@NonNull List<AppDrawerCategoryBucket> newBuckets) {
        // An open hands back the buckets the tiles already show: nothing to re-anchor or lay out.
        if (AppDrawerSameList.buckets(buckets, newBuckets) && tileAdapter.shows(newBuckets)) {
            applyEmptyState();
            return;
        }
        int firstOverview = overviewLayout.findFirstVisibleItemPosition();
        View firstOverviewView = firstOverview < 0 ? null : overviewLayout.findViewByPosition(firstOverview);
        String firstCategoryId = firstOverview >= 0 && firstOverview < buckets.size()
            ? buckets.get(firstOverview).category.slug : null;
        int firstOffset = firstOverviewView == null ? 0 : firstOverviewView.getTop();

        String selectedId = expansion.selectedId();
        String firstAppId = null;
        int firstAppOffset = 0;
        int firstDetail = detailLayout.findFirstVisibleItemPosition();
        if (firstDetail >= 0 && firstDetail < detailAdapter.entries().size()) {
            firstAppId = detailAdapter.entries().get(firstDetail).appRef.stableId();
            View anchor = detailLayout.findViewByPosition(firstDetail);
            firstAppOffset = anchor == null ? 0 : anchor.getTop();
        }

        buckets = Collections.unmodifiableList(new ArrayList<>(newBuckets));
        Set<String> ids = new HashSet<>();
        for (AppDrawerCategoryBucket bucket : buckets) ids.add(bucket.category.slug);
        boolean retained = expansion.reconcile(ids);
        selectedBucket = selectedId == null ? null : bucketForId(selectedId);
        if (!retained || selectedBucket == null && selectedId != null) {
            abortToOverview();
        } else if (selectedBucket != null && expansion.detailBound()) {
            detailAdapter.submit(selectedBucket.entries());
            bindDetailTitle(selectedBucket);
            bindDetailCount(selectedBucket);
            int anchorPosition = detailAdapter.positionOfStableId(firstAppId);
            detailLayout.scrollToPositionWithOffset(Math.max(0, anchorPosition), firstAppOffset);
        }
        tileAdapter.submit(buckets);
        if (firstCategoryId != null) {
            int position = positionOfCategory(firstCategoryId);
            if (position >= 0) overviewLayout.scrollToPositionWithOffset(position, firstOffset);
        }
        applyEmptyState();
        overview.setVisibility(buckets.isEmpty() ? GONE : VISIBLE);
        followOverview();
        requestLayout();
    }

    /** The open category's name: also rebound when it is renamed while open. */
    private void bindDetailTitle(@NonNull AppDrawerCategoryBucket bucket) {
        String label = bucket.category.label(getResources());
        detailHeader.setText(label);
        detailHeader.setContentDescription(getResources().getString(R.string.app_drawer_category_collapse, label));
        collapseChevron.setContentDescription(detailHeader.getContentDescription());
    }

    @Override
    public void onExpandRequested(@NonNull AppDrawerCategoryBucket bucket,
                                  @NonNull AppDrawerCategoryTileView source) {
        if (!expansion.expand(bucket.category.slug)) return;
        selectedBucket = bucket;
        Frame sourceFrame = tileAdapter.selectedTileBounds(overview, bucket.category.slug, this);
        if (sourceFrame == null)
            sourceFrame = new Frame(source.getLeft(), source.getTop(), source.getRight(), source.getBottom());
        expandSource = sourceFrame;
        Frame destination = new Frame(0f, 0f, getWidth(), getHeight());
        float radius = metrics == null ? 0f : metrics.radiusPx;
        morph.setFrames(sourceFrame, destination, radius, radius);
        morph.setVisibility(VISIBLE);
        morph.setClickable(true); // consumes transition-body touches without parent interception.
        bindDetailTitle(bucket);
        bindDetailCount(bucket);
        detailHeader.setVisibility(VISIBLE);
        collapseChevron.setVisibility(VISIBLE);
        detailCount.setVisibility(VISIBLE);
        detailList.setVisibility(VISIBLE);
        // selectedBucket determines the final bottom-up list height. Resolve that geometry once at
        // activation; animation frames only change draw state and never request another layout.
        requestLayout();
        expansionSpring.reset(0f);
        expansionSpring.target = 1f;
        applyExpansionProgress(0f);
        requestFrames();
    }

    public boolean collapse() {
        if (!expansion.collapse()) return false;
        clickGate.suppress();
        // finishAtExpanded() hides the overview after forward settle. Reverse staging fades it in
        // below 0.25, so it must participate in drawing again before the first reverse frame.
        overview.setVisibility(buckets.isEmpty() ? GONE : VISIBLE);
        followOverview();
        expansionSpring.value = expansion.progress();
        expansionSpring.target = 0f;
        requestFrames();
        return true;
    }

    public boolean collapseIfNeeded() {
        return expansion.state() != AppDrawerCategoryExpansionModel.State.OVERVIEW && collapse();
    }

    public boolean advance(float dt, boolean reducedMotion) {
        AppDrawerCategoryExpansionModel.State state = expansion.state();
        if (state == AppDrawerCategoryExpansionModel.State.OVERVIEW
            || state == AppDrawerCategoryExpansionModel.State.EXPANDED
            || state == AppDrawerCategoryExpansionModel.State.COLLAPSE_DRAGGING) return false;
        boolean moving = expansionSpring.tick(reducedMotion, Spring.clampDelta(dt));
        // Spring.SETTLE_EPSILON is sub-pixel (4e-4 of a full-screen travel), and this state machine
        // keeps eating every touch until the spring reports settled — so the invisible asymptotic
        // tail held the drawer input-dead for ~half a second after the collapse looked finished.
        // Anything within a few pixels of the end is the end.
        if (moving && Math.abs(expansionSpring.target - expansionSpring.value) < SETTLE_SNAP_PROGRESS
            && Math.abs(expansionSpring.vel) < SETTLE_SNAP_VELOCITY) {
            moving = false;
        }
        applyExpansionProgress(expansionSpring.value);
        if (!moving) {
            expansionSpring.value = expansionSpring.target;
            applyExpansionProgress(expansionSpring.target);
            expansion.settle();
            if (expansion.state() == AppDrawerCategoryExpansionModel.State.OVERVIEW)
                finishAtOverview();
            else finishAtExpanded();
        }
        return moving;
    }

    private void applyExpansionProgress(float progress) {
        int events = expansion.setProgress(progress);
        if ((events & AppDrawerCategoryExpansionModel.RELEASE_OVERVIEW) != 0)
            tileAdapter.releaseAttachedPreviews(overview);
        if ((events & AppDrawerCategoryExpansionModel.BIND_DETAIL) != 0 && selectedBucket != null)
            detailAdapter.submit(selectedBucket.entries());
        if ((events & AppDrawerCategoryExpansionModel.RELEASE_DETAIL) != 0)
            detailAdapter.releaseAttached(detailList);
        if ((events & AppDrawerCategoryExpansionModel.BIND_OVERVIEW) != 0)
            tileAdapter.rebindAttachedPreviews();
        float p = expansion.progress();
        float boundary = AppDrawerCategoryExpansionModel.STAGING_BOUNDARY;
        overview.setAlpha(1f - AppDrawerTransitionGeometry.ramp(p, 0f, boundary));
        followOverview();
        // The detail content fades in right where it becomes bound and finishes well before the
        // pane does, so the icons ride the expansion instead of arriving after it.
        float detailAlpha = AppDrawerTransitionGeometry.ramp(p, boundary, 0.55f);
        detailHeader.setAlpha(detailAlpha);
        collapseChevron.setAlpha(detailAlpha);
        detailCount.setAlpha(detailAlpha);
        detailList.setAlpha(detailAlpha);
        applyDetailMorphTransform(p);
        morph.setProgress(p);
    }

    /**
     * Maps the detail header row and grid into the morphing pane rectangle: at progress 0 they sit
     * scaled down inside the tapped card, at 1 they are at their laid-out size. Each view is clipped
     * to the part of the pane it covers, so nothing paints outside the growing glass.
     */
    private void applyDetailMorphTransform(float progress) {
        Frame source = expandSource;
        int width = getWidth();
        int height = getHeight();
        if (source == null || width <= 0 || height <= 0 || source.width() <= 0f) {
            resetDetailMorphTransform();
            return;
        }
        float startScale = AppDrawerTransitionGeometry.clamp01(source.width() / width);
        float scale = Math.max(0.05f, startScale + (1f - startScale) * progress);
        float left = source.left * (1f - progress);
        float top = source.top * (1f - progress);
        float frameWidth = source.width() + (width - source.width()) * progress;
        float frameHeight = source.height() + (height - source.height()) * progress;
        applyMorphChild(detailHeader, scale, left, top, frameWidth, frameHeight);
        applyMorphChild(collapseChevron, scale, left, top, frameWidth, frameHeight);
        applyMorphChild(detailCount, scale, left, top, frameWidth, frameHeight);
        applyMorphChild(detailList, scale, left, top, frameWidth, frameHeight);
    }

    private void applyMorphChild(@NonNull View view, float scale, float frameLeft, float frameTop,
                                 float frameWidth, float frameHeight) {
        view.setPivotX(0f);
        view.setPivotY(0f);
        view.setScaleX(scale);
        view.setScaleY(scale);
        // Pivoting at the view's own origin maps its laid-out point L to frameLeft + L * scale.
        view.setTranslationX(frameLeft - view.getLeft() * (1f - scale));
        view.setTranslationY(frameTop - view.getTop() * (1f - scale));
        int clipRight = Math.round(frameWidth / scale) - view.getLeft();
        int clipBottom = Math.round(frameHeight / scale) - view.getTop();
        if (clipRight >= view.getWidth() && clipBottom >= view.getHeight()) {
            view.setClipBounds(null);
            return;
        }
        morphClip.set(0, 0, Math.max(0, clipRight), Math.max(0, clipBottom));
        view.setClipBounds(morphClip);
    }

    private void resetDetailMorphTransform() {
        resetMorphChild(detailHeader);
        resetMorphChild(collapseChevron);
        resetMorphChild(detailCount);
        resetMorphChild(detailList);
    }

    private static void resetMorphChild(@NonNull View view) {
        view.setScaleX(1f);
        view.setScaleY(1f);
        view.setTranslationX(0f);
        view.setTranslationY(0f);
        view.setClipBounds(null);
    }

    private void bindDetailCount(@NonNull AppDrawerCategoryBucket bucket) {
        detailCount.setText(getResources().getQuantityString(
            R.plurals.app_drawer_category_app_count, bucket.size(), bucket.size()));
    }

    private void finishAtExpanded() {
        resetDetailMorphTransform();
        overview.setVisibility(INVISIBLE);
        followOverview();
        detailHeader.setVisibility(VISIBLE);
        collapseChevron.setVisibility(VISIBLE);
        detailCount.setVisibility(VISIBLE);
        detailList.setVisibility(VISIBLE);
        detailHeader.setAlpha(1f);
        collapseChevron.setAlpha(1f);
        detailCount.setAlpha(1f);
        detailList.setAlpha(1f);
        morph.setVisibility(INVISIBLE);
        morph.setClickable(false);
    }

    private void finishAtOverview() {
        resetDetailMorphTransform();
        expandSource = null;
        detailAdapter.releaseAttached(detailList);
        selectedBucket = null;
        detailHeader.setText(null);
        detailHeader.setContentDescription(null);
        detailHeader.setVisibility(INVISIBLE);
        collapseChevron.setContentDescription(null);
        collapseChevron.setVisibility(INVISIBLE);
        detailCount.setText(null);
        detailCount.setVisibility(INVISIBLE);
        detailList.setVisibility(INVISIBLE);
        morph.setVisibility(INVISIBLE);
        morph.setClickable(false);
        overview.setAlpha(1f);
        overview.setVisibility(buckets.isEmpty() ? GONE : VISIBLE);
        followOverview();
        applyEmptyState();
    }

    private void abortToOverview() {
        expansion.teardown();
        expansionSpring.reset(0f);
        tileAdapter.rebindAttachedPreviews();
        finishAtOverview();
        cancelGesture();
    }

    /**
     * Stops the category transition for a drawer on its way out and keeps the tiles: the card keeps
     * what it shows while it leaves and after it has gone, so the next open binds nothing.
     */
    public void stopForClose() {
        clickGate.suppress();
        expansion.teardown();
        expansionSpring.reset(0f);
        detailAdapter.releaseAttached(detailList);
        selectedBucket = null;
        finishAtOverview();
        cancelGesture();
    }

    /**
     * Puts the tiles back to their first row, for a drawer that has closed: the next open starts at
     * the top, as the app grid does. Tiles already at the top are left alone.
     */
    public void scrollOverviewToStart() {
        if (!overview.isLayoutRequested() && !overview.canScrollVertically(-1)) return;
        overview.scrollToPosition(0);
    }

    public void reset() {
        clickGate.suppress();
        expansion.teardown();
        expansionSpring.reset(0f);
        detailAdapter.releaseAttached(detailList);
        tileAdapter.releaseAttachedPreviews(overview);
        tileAdapter.submit(Collections.emptyList());
        buckets = Collections.emptyList();
        selectedBucket = null;
        finishAtOverview();
        cancelGesture();
    }

    public void cancelForSearch() {
        expansion.queryStarted();
        expansionSpring.reset(0f);
        detailAdapter.releaseAttached(detailList);
        selectedBucket = null;
        // The flat search grid is about to bind its own icons. A hidden overview retaining preview
        // drawables would make search the one path that violates the shared-cache staging budget.
        tileAdapter.releaseAttachedPreviews(overview);
        finishAtOverview();
        cancelGesture();
    }

    public void beginTouchStream(@NonNull Part part, float rawY, boolean atTop) {
        clickGate.beginStream();
        streamPart = part;
        streamFinalized = false;
        RecyclerView active = activeRecyclerView();
        boolean scrollable = active != null
            && (active.canScrollVertically(-1) || active.canScrollVertically(1));
        gesturePolicy.begin(new AppDrawerCategoryGesturePolicy.Down(part, atTop, scrollable, 0L),
            SystemClock.uptimeMillis());
        downRawY = rawY;
        collapseStartProgress = expansion.progress();
    }

    /** One-way detail decision. Overview is deliberately handled by the shipped close policy. */
    public boolean claimDetailPreScroll(@NonNull View target, int dy, float rawY) {
        if (streamPart != Part.DETAIL_LIST || target != detailList) return false;
        return claimDetailDrag(dy, rawY);
    }

    /** Shared by the grid's nested pre-scroll and the empty pane's raw stream. */
    private boolean claimDetailDrag(int dy, float rawY) {
        AppDrawerCategoryGesturePolicy.Claim before = gesturePolicy.claim();
        AppDrawerCategoryGesturePolicy.Claim claim = gesturePolicy.claimOnPreScroll(dy);
        if (claim == AppDrawerCategoryGesturePolicy.Claim.SCROLL) {
            if (gesturePolicy.suppressClick()) clickGate.suppress();
            return false;
        }
        if (claim == AppDrawerCategoryGesturePolicy.Claim.COLLAPSE_DRAG) {
            if (before != AppDrawerCategoryGesturePolicy.Claim.COLLAPSE_DRAG) {
                clickGate.suppress();
                expansion.beginCollapseDrag();
                collapseStartProgress = expansion.progress();
            }
            updateCollapseDrag(rawY);
            return true;
        }
        return false;
    }

    private void updateCollapseDrag(float rawY) {
        float travel = metrics == null ? 1f : metrics.collapseTravelPx;
        float p = collapseStartProgress - Math.max(0f, rawY - downRawY) / Math.max(1f, travel);
        expansionSpring.value = AppDrawerTransitionGeometry.clamp01(p);
        applyExpansionProgress(expansionSpring.value);
    }

    public boolean finishDetailGesture(float velocityPxPerSec, boolean cancelled) {
        if (streamFinalized) return false;
        streamFinalized = true;
        if (gesturePolicy.claim() != AppDrawerCategoryGesturePolicy.Claim.COLLAPSE_DRAG)
            return false;
        gesturePolicy.finishOnce();
        boolean commit = !cancelled && AppDrawerCommitPolicy.decide(expansion.progress(),
            velocityPxPerSec, AppDrawerCommitPolicy.Direction.CLOSING,
            getResources().getDisplayMetrics().density)
            == AppDrawerCommitPolicy.Decision.COMMIT_CLOSE;
        expansion.finishCollapseDrag(commit);
        expansionSpring.value = expansion.progress();
        expansionSpring.target = commit ? 0f : 1f;
        // The release velocity rides into the spring — p is (down - rawY)/travel away from where
        // the finger started, so dp/dt is -v/travel for a downward-positive velocity. Without
        // this, a hard flick decelerated to the spring's own from-rest ramp at the moment of
        // release, which read as the drawer hesitating. Clamped: an extreme fling velocity would
        // otherwise overshoot a critically damped spring visibly past its end.
        float travel = metrics == null ? 1f : Math.max(1f, metrics.collapseTravelPx);
        expansionSpring.vel = Math.max(-COLLAPSE_MAX_INJECTED_VELOCITY,
            Math.min(COLLAPSE_MAX_INJECTED_VELOCITY, -velocityPxPerSec / travel));
        requestFrames();
        return true;
    }

    /** Cap on the flick velocity carried into the expansion spring, in progress/s. */
    private static final float COLLAPSE_MAX_INJECTED_VELOCITY = 6f;

    public void suppressClicks() { clickGate.suppress(); }
    public void cancelGesture() {
        streamFinalized = true;
        streamPart = Part.OUTSIDE;
        gesturePolicy.cancel();
    }

    @NonNull public Part touchPart(float x, float y) {
        if (x < 0f || x >= getWidth() || y < 0f || y >= getHeight()) return Part.OUTSIDE;
        AppDrawerCategoryExpansionModel.State state = expansion.state();
        if (state == AppDrawerCategoryExpansionModel.State.EXPANDING
            || state == AppDrawerCategoryExpansionModel.State.COLLAPSING
            || state == AppDrawerCategoryExpansionModel.State.COLLAPSE_DRAGGING)
            return Part.TRANSITION_BODY;
        if (state == AppDrawerCategoryExpansionModel.State.EXPANDED) {
            // The band above the header is the floating chrome's, as it was when the view started
            // below it: a pull there closes the drawer.
            if (y < topInset) return Part.OUTSIDE;
            // The whole header band — chevron, title and count — is one collapse affordance.
            if (contains(detailHeader, x, y) || contains(collapseChevron, x, y)
                || contains(detailCount, x, y)) return Part.COLLAPSE_ACTION;
            if (contains(detailList, x, y)) return Part.DETAIL_LIST;
            // The rest of the open pane is still the folder. A short folder (Suggestions caps at
            // eight) sits at the bottom, so most of the screen is this band; handing it to the
            // plane made a pull there close the whole drawer instead of the folder.
            return Part.DETAIL_EMPTY;
        }
        if (buckets.isEmpty()) return Part.EMPTY_CHROME;
        for (int i = 0; i < overview.getChildCount(); i++) {
            View child = overview.getChildAt(i);
            if (!(child instanceof AppDrawerCategoryTileView)) continue;
            AppDrawerCategoryTileView tile = (AppDrawerCategoryTileView) child;
            if (containsDescendant(tile.expandTarget, x, y)
                || containsDescendant(tile.heading, x, y)) return Part.EXPAND_ACTION;
        }
        return contains(overview, x, y) ? Part.OVERVIEW_LIST : Part.EMPTY_CHROME;
    }

    /**
     * Drives a pull that starts on the open folder's empty pane. No scrolling child sits under
     * that band, so there is no nested pre-scroll to claim from; the raw stream feeds the same
     * one-way policy and the same collapse drag the grid's pull uses. The content view has
     * already begun the stream by the first MOVE, which is what {@link #streamPart} checks.
     */
    @SuppressLint("ClickableViewAccessibility")
    @Override public boolean onTouchEvent(MotionEvent event) {
        int action = event.getActionMasked();
        if (action == MotionEvent.ACTION_DOWN) {
            endEmptyPaneTracking();
            if (touchPart(event.getX(), event.getY()) != Part.DETAIL_EMPTY)
                return super.onTouchEvent(event);
            emptyPaneTracking = true;
            emptyPaneDownRawX = event.getRawX();
            emptyPaneVelocity = VelocityTracker.obtain();
            emptyPaneVelocity.addMovement(event);
            return true;
        }
        if (!emptyPaneTracking) return super.onTouchEvent(event);
        VelocityTracker tracker = emptyPaneVelocity;
        if (tracker != null) tracker.addMovement(event);
        switch (action) {
            case MotionEvent.ACTION_MOVE:
                if (streamPart == Part.DETAIL_EMPTY) claimEmptyPaneMove(event);
                return true;
            case MotionEvent.ACTION_UP:
                float velocity = 0f;
                if (tracker != null) {
                    tracker.computeCurrentVelocity(1000);
                    velocity = tracker.getYVelocity();
                }
                if (streamPart == Part.DETAIL_EMPTY) finishDetailGesture(velocity, false);
                endEmptyPaneTracking();
                return true;
            case MotionEvent.ACTION_CANCEL:
                if (streamPart == Part.DETAIL_EMPTY) finishDetailGesture(0f, true);
                endEmptyPaneTracking();
                return true;
            default:
                return true;
        }
    }

    private void claimEmptyPaneMove(@NonNull MotionEvent event) {
        float travel = event.getRawY() - downRawY;
        if (gesturePolicy.claim() == AppDrawerCategoryGesturePolicy.Claim.PENDING) {
            // The grid only reports a pre-scroll past touch slop; the raw stream holds the same
            // line, and a sideways drift is not a pull.
            float across = Math.abs(event.getRawX() - emptyPaneDownRawX);
            if (Math.abs(travel) <= touchSlop || Math.abs(travel) <= across) return;
        }
        // Nested-scroll sign: a finger moving down is a negative dy.
        if (claimDetailDrag(-Math.round(travel), event.getRawY())) {
            ViewParent parent = getParent();
            if (parent != null) parent.requestDisallowInterceptTouchEvent(true);
        }
    }

    private void endEmptyPaneTracking() {
        emptyPaneTracking = false;
        VelocityTracker tracker = emptyPaneVelocity;
        emptyPaneVelocity = null;
        if (tracker != null) tracker.recycle();
    }

    private boolean containsDescendant(@NonNull View child, float x, float y) {
        int[] childLocation = new int[2];
        int[] ownLocation = new int[2];
        child.getLocationOnScreen(childLocation);
        getLocationOnScreen(ownLocation);
        float left = childLocation[0] - ownLocation[0];
        float top = childLocation[1] - ownLocation[1];
        return x >= left && x < left + child.getWidth() && y >= top && y < top + child.getHeight();
    }

    private static boolean contains(@NonNull View view, float x, float y) {
        return view.getVisibility() == VISIBLE && x >= view.getLeft() && x < view.getRight()
            && y >= view.getTop() && y < view.getBottom();
    }

    @Nullable public RecyclerView activeRecyclerView() {
        if (expansion.state() == AppDrawerCategoryExpansionModel.State.EXPANDED) return detailList;
        if (expansion.state() == AppDrawerCategoryExpansionModel.State.OVERVIEW && !buckets.isEmpty())
            return overview;
        return null;
    }
    /**
     * The app a finger at this view's local ({@code x}, {@code y}) is on: a row of the open
     * category, or one of a tile's launch icons. Null anywhere else.
     */
    @Nullable public LauncherAppEntry appEntryAt(float x, float y) {
        RecyclerView active = activeRecyclerView();
        if (active == null || getVisibility() != VISIBLE) return null;
        float localX = x - active.getLeft();
        float localY = y - active.getTop();
        View child = active.findChildViewUnder(localX, localY);
        if (child == null) return null;
        if (active == detailList) {
            int position = active.getChildAdapterPosition(child);
            List<LauncherAppEntry> entries = detailAdapter.entries();
            return position >= 0 && position < entries.size() ? entries.get(position) : null;
        }
        if (!(child instanceof AppDrawerCategoryTileView)) return null;
        return ((AppDrawerCategoryTileView) child).launchEntryAt(
            localX - child.getLeft(), localY - child.getTop());
    }
    // ------------------------------------------------------------------ tile reorder

    /** Told once, on a drop that changes the order: {@code what} now sits in front of {@code before}. */
    public interface ReorderListener {
        void onReordered(@NonNull AppDrawerCategory what, @Nullable AppDrawerCategory before);
    }

    /** How large the carried tile grows. */
    private static final float REORDER_LIFT_SCALE = 1.04f;
    static final long REORDER_SETTLE_MS = 160L;
    /** Edge auto-scroll: the zone at the overview's top and bottom, and the fastest step per frame. */
    private static final float REORDER_EDGE_ZONE_DP = 64f;
    private static final float REORDER_EDGE_MAX_STEP_DP = 14f;

    private final AppDrawerCategoryReorderPolicy reorderPolicy = new AppDrawerCategoryReorderPolicy();
    @Nullable private ReorderListener reorderListener;
    private int reorderSource = -1;
    private int reorderCount;
    private int reorderColumns = 1;
    private float reorderPadLeft;
    private float reorderCellW;
    private float reorderCellH;
    private float reorderStartCx;
    private float reorderStartCy;
    private float reorderDownX;
    private float reorderDownY;
    private float reorderLastX;
    private float reorderLastY;
    private int reorderScrollAtLift;
    private float reorderCarryDx;
    private float reorderCarryDy;
    private boolean reorderDropping;
    private int reorderEdgeDirection;
    /** Per shown index: where its offset was when the target last changed and where it settles. */
    private float[] reorderFromX = new float[0];
    private float[] reorderFromY = new float[0];
    private float[] reorderToX = new float[0];
    private float[] reorderToY = new float[0];
    private float reorderT = 1f;
    @Nullable private android.animation.ValueAnimator reorderSettle;
    /** Drives the edge scroll only while the finger sits in the edge zone; cancelled otherwise. */
    @Nullable private android.animation.ValueAnimator reorderEdgeTicker;
    private int reorderLiftedChild = -1;
    /** Draws the lifted tile after its neighbours, with no Z involved. */
    private final RecyclerView.ChildDrawingOrderCallback reorderDrawOrder = this::reorderDrawIndex;

    private int reorderDrawIndex(int childCount, int i) {
        if (i == 0) {
            reorderLiftedChild = -1;
            if (reorderSource >= 0) {
                for (int c = 0; c < childCount; c++) {
                    if (overview.getChildAdapterPosition(overview.getChildAt(c)) == reorderSource) {
                        reorderLiftedChild = c;
                        break;
                    }
                }
            }
        }
        int lifted = reorderLiftedChild;
        if (lifted < 0) return i;
        if (i == childCount - 1) return lifted;
        return i >= lifted ? i + 1 : i;
    }

    private void stepReorderEdgeScroll() {
        {
            if (reorderSource < 0 || reorderDropping || reorderEdgeDirection == 0) {
                stopReorderEdgeScroll();
                return;
            }
            float density = getResources().getDisplayMetrics().density;
            float zone = REORDER_EDGE_ZONE_DP * density;
            float depth = reorderEdgeDirection < 0
                ? (zone - reorderLastY) / zone : (reorderLastY - (overview.getHeight() - zone)) / zone;
            int step = Math.round(Math.min(1f, Math.max(0f, depth))
                * REORDER_EDGE_MAX_STEP_DP * density) * reorderEdgeDirection;
            if (step == 0 || !overview.canScrollVertically(reorderEdgeDirection)) {
                reorderEdgeDirection = 0;
                stopReorderEdgeScroll();
                return;
            }
            overview.scrollBy(0, step);
            updateReorderCarry();
        }
    }

    private void startReorderEdgeScroll() {
        android.animation.ValueAnimator ticker = reorderEdgeTicker;
        if (ticker == null) {
            ticker = android.animation.ValueAnimator.ofFloat(0f, 1f);
            ticker.setDuration(1000L);
            ticker.setRepeatCount(android.animation.ValueAnimator.INFINITE);
            ticker.setInterpolator(new android.view.animation.LinearInterpolator());
            ticker.addUpdateListener(animator -> stepReorderEdgeScroll());
            reorderEdgeTicker = ticker;
        }
        if (!ticker.isRunning()) ticker.start();
    }

    private void stopReorderEdgeScroll() {
        android.animation.ValueAnimator ticker = reorderEdgeTicker;
        if (ticker != null && ticker.isRunning()) ticker.cancel();
    }

    /** The tile under a point of this view while the overview shows, or null. */
    @Nullable public AppDrawerCategoryTileView tileViewAt(float x, float y) {
        if (!isOverview() || getVisibility() != VISIBLE || overview.getVisibility() != VISIBLE)
            return null;
        View child = overview.findChildViewUnder(x - overview.getLeft(), y - overview.getTop());
        return child instanceof AppDrawerCategoryTileView ? (AppDrawerCategoryTileView) child : null;
    }

    /**
     * Lifts {@code tile}; the finger is at ({@code x}, {@code y}) in this view's coordinates.
     *
     * @return false when nothing could be lifted (not the overview, a lift already running)
     */
    public boolean beginReorder(@NonNull AppDrawerCategoryTileView tile, float x, float y,
                                @NonNull ReorderListener listener) {
        if (!isOverview() || reorderSource >= 0 || buckets.size() < 1) return false;
        int position = overview.getChildAdapterPosition(tile);
        if (position < 0 || position >= buckets.size()) return false;
        overview.stopScroll();
        reorderListener = listener;
        reorderSource = position;
        reorderDropping = false;
        reorderCount = buckets.size();
        reorderColumns = Math.max(1, overviewLayout.getSpanCount());
        reorderPadLeft = overview.getPaddingLeft();
        reorderCellW = Math.max(1f, (overview.getWidth() - overview.getPaddingLeft()
            - overview.getPaddingRight()) / (float) reorderColumns);
        reorderCellH = Math.max(1f, tile.getHeight());
        reorderScrollAtLift = overview.computeVerticalScrollOffset();
        reorderStartCx = slotX(position) + reorderCellW / 2f;
        reorderStartCy = slotY(position) + reorderCellH / 2f;
        reorderDownX = x - overview.getLeft();
        reorderDownY = y - overview.getTop();
        reorderLastX = reorderDownX;
        reorderLastY = reorderDownY;
        reorderPolicy.begin(reorderCount, reorderColumns, reorderPadLeft, 0f, reorderCellW,
            reorderCellH, 0f, 0f, position);
        if (reorderFromX.length < reorderCount) {
            reorderFromX = new float[reorderCount];
            reorderFromY = new float[reorderCount];
            reorderToX = new float[reorderCount];
            reorderToY = new float[reorderCount];
        }
        java.util.Arrays.fill(reorderFromX, 0, reorderCount, 0f);
        java.util.Arrays.fill(reorderFromY, 0, reorderCount, 0f);
        java.util.Arrays.fill(reorderToX, 0, reorderCount, 0f);
        java.util.Arrays.fill(reorderToY, 0, reorderCount, 0f);
        reorderT = 1f;
        reorderCarryDx = 0f;
        reorderCarryDy = 0f;
        overview.setChildDrawingOrderCallback(reorderDrawOrder);
        tile.setScaleX(REORDER_LIFT_SCALE);
        tile.setScaleY(REORDER_LIFT_SCALE);
        overview.addOnScrollListener(reorderScrollListener);
        applyReorderTransforms();
        return true;
    }

    public void moveReorder(float x, float y) {
        if (reorderSource < 0 || reorderDropping) return;
        reorderLastX = x - overview.getLeft();
        reorderLastY = y - overview.getTop();
        updateReorderCarry();
        updateReorderEdge();
    }

    /** The finger lifted: the tile settles into its place, then a changed order is reported once. */
    public void dropReorder(float x, float y) {
        if (reorderSource < 0 || reorderDropping) return;
        moveReorder(x, y);
        reorderDropping = true;
        reorderEdgeDirection = 0;
        stopReorderEdgeScroll();
        final boolean commit = !reorderPolicy.isNoOp();
        final int source = reorderSource;
        final int before = reorderPolicy.before();
        final int slot = AppDrawerCategoryReorderPolicy.slotOf(source, source, before, reorderCount);
        View tile = attachedTile(source);
        if (tile == null) {
            finishReorder(commit, source, before);
            return;
        }
        // The carried tile glides to the slot it will own; the others are already there.
        float tx = commit ? slotX(slot) - slotX(source) : 0f;
        float ty = commit ? slotY(slot) - slotY(source) : 0f;
        tile.animate().translationX(tx).translationY(ty).scaleX(1f).scaleY(1f)
            .setDuration(REORDER_SETTLE_MS)
            .withEndAction(() -> finishReorder(commit, source, before)).start();
    }

    /** The stream was taken away or edit mode ended: everything goes back, nothing is written. */
    public void cancelReorder() {
        if (reorderSource < 0) return;
        View tile = attachedTile(reorderSource);
        if (tile != null) tile.animate().cancel();
        finishReorder(false, reorderSource, AppDrawerCategoryReorderPolicy.END);
    }

    private void finishReorder(boolean commit, int source, int before) {
        if (reorderSource < 0) return;
        stopReorderEdgeScroll();
        overview.setChildDrawingOrderCallback(null);
        overview.removeOnScrollListener(reorderScrollListener);
        if (reorderSettle != null) reorderSettle.cancel();
        AppDrawerCategory what = source < buckets.size() ? buckets.get(source).category : null;
        AppDrawerCategory target = before == AppDrawerCategoryReorderPolicy.END
            || before >= buckets.size() ? null : buckets.get(before).category;
        reorderSource = -1;
        reorderDropping = false;
        reorderEdgeDirection = 0;
        for (int i = 0; i < overview.getChildCount(); i++) {
            View child = overview.getChildAt(i);
            child.animate().cancel();
            child.setTranslationX(0f);
            child.setTranslationY(0f);
            child.setScaleX(1f);
            child.setScaleY(1f);
        }
        ReorderListener listener = reorderListener;
        reorderListener = null;
        if (commit && what != null && listener != null) listener.onReordered(what, target);
    }

    private final RecyclerView.OnScrollListener reorderScrollListener =
        new RecyclerView.OnScrollListener() {
            @Override public void onScrolled(@NonNull RecyclerView recyclerView, int dx, int dy) {
                if (reorderSource >= 0 && !reorderDropping) applyReorderTransforms();
            }
        };

    private float slotX(int slot) {
        return reorderPadLeft + (slot % reorderColumns) * reorderCellW;
    }

    private float slotY(int slot) {
        return (slot / reorderColumns) * reorderCellH;
    }

    @Nullable private View attachedTile(int position) {
        for (int i = 0; i < overview.getChildCount(); i++) {
            View child = overview.getChildAt(i);
            if (overview.getChildAdapterPosition(child) == position) return child;
        }
        return null;
    }

    /** The carried tile's centre moved or the list scrolled under it: ask the policy again. */
    private void updateReorderCarry() {
        int scroll = overview.computeVerticalScrollOffset();
        reorderCarryDx = reorderLastX - reorderDownX;
        reorderCarryDy = reorderLastY - reorderDownY + (scroll - reorderScrollAtLift);
        if (reorderPolicy.hover(reorderStartCx + reorderCarryDx, reorderStartCy + reorderCarryDy))
            retargetReorder();
        applyReorderTransforms();
    }

    /** The target changed: every other tile glides to the slot it now has. */
    private void retargetReorder() {
        int before = reorderPolicy.before();
        for (int i = 0; i < reorderCount; i++) {
            reorderFromX[i] = reorderFromX[i] + (reorderToX[i] - reorderFromX[i]) * reorderT;
            reorderFromY[i] = reorderFromY[i] + (reorderToY[i] - reorderFromY[i]) * reorderT;
            int slot = AppDrawerCategoryReorderPolicy.slotOf(i, reorderSource, before, reorderCount);
            reorderToX[i] = i == reorderSource ? 0f : slotX(slot) - slotX(i);
            reorderToY[i] = i == reorderSource ? 0f : slotY(slot) - slotY(i);
        }
        reorderT = 0f;
        android.animation.ValueAnimator settle = reorderSettle;
        if (settle == null) {
            settle = android.animation.ValueAnimator.ofFloat(0f, 1f);
            settle.setDuration(REORDER_SETTLE_MS);
            settle.setInterpolator(new android.view.animation.DecelerateInterpolator());
            settle.addUpdateListener(animator -> {
                reorderT = (float) animator.getAnimatedValue();
                if (reorderSource >= 0) applyReorderTransforms();
            });
            reorderSettle = settle;
        }
        settle.cancel();
        settle.start();
    }

    /** Draw-time translations only: the carried tile follows the finger, the others hold their slot. */
    private void applyReorderTransforms() {
        for (int i = 0; i < overview.getChildCount(); i++) {
            View child = overview.getChildAt(i);
            int position = overview.getChildAdapterPosition(child);
            if (position < 0 || position >= reorderCount) continue;
            if (position == reorderSource) {
                if (!reorderDropping) {
                    child.setTranslationX(reorderCarryDx);
                    child.setTranslationY(reorderCarryDy);
                }
                continue;
            }
            child.setTranslationX(reorderFromX[position]
                + (reorderToX[position] - reorderFromX[position]) * reorderT);
            child.setTranslationY(reorderFromY[position]
                + (reorderToY[position] - reorderFromY[position]) * reorderT);
        }
    }

    /** Starts the edge scroll while the finger is in the top or bottom zone; it stops by itself. */
    private void updateReorderEdge() {
        float zone = REORDER_EDGE_ZONE_DP * getResources().getDisplayMetrics().density;
        int direction = reorderLastY < zone ? -1
            : reorderLastY > overview.getHeight() - zone ? 1 : 0;
        if (direction == reorderEdgeDirection) return;
        reorderEdgeDirection = direction;
        if (direction != 0) startReorderEdgeScroll();
        else stopReorderEdgeScroll();
    }

    public boolean isOverview() {
        return expansion.state() == AppDrawerCategoryExpansionModel.State.OVERVIEW;
    }
    @NonNull public AppDrawerCategoryExpansionModel.State expansionState() { return expansion.state(); }
    public float expansionProgress() { return expansion.progress(); }
    @NonNull public RecyclerView getOverview() { return overview; }
    @NonNull public RecyclerView getDetailList() { return detailList; }
    @NonNull public TextView getDetailHeader() { return detailHeader; }
    @NonNull public ImageView getCollapseChevron() { return collapseChevron; }
    @NonNull public TextView getDetailCount() { return detailCount; }
    @NonNull public TextView getEmptyState() { return emptyState; }
    @NonNull public AppDrawerCategoryMorphView getMorph() { return morph; }
    @NonNull public AppDrawerCategoryTileAdapter getTileAdapter() { return tileAdapter; }
    @NonNull public AppDrawerCategoryDetailAdapter getDetailAdapter() { return detailAdapter; }
    @Nullable AppDrawerCategoryGridMetrics getMetrics() { return metrics; }

    private int positionOfCategory(@NonNull String categoryId) {
        for (int i = 0; i < buckets.size(); i++)
            if (categoryId.equals(buckets.get(i).category.slug)) return i;
        return -1;
    }
    @Nullable private AppDrawerCategoryBucket bucketForId(@NonNull String id) {
        int position = positionOfCategory(id);
        return position < 0 ? null : buckets.get(position);
    }
    private void requestFrames() {
        Runnable listener = frameRequestListener;
        if (listener != null) listener.run();
    }

    @Override protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        int width = Math.max(0, MeasureSpec.getSize(widthMeasureSpec));
        int height = Math.max(0, MeasureSpec.getSize(heightMeasureSpec));
        overview.measure(MeasureSpec.makeMeasureSpec(width, MeasureSpec.EXACTLY),
            MeasureSpec.makeMeasureSpec(height, MeasureSpec.EXACTLY));
        if (noticeRow != null && metrics != null) measureNotice(noticeRow, metrics);
        emptyState.measure(MeasureSpec.makeMeasureSpec(width, MeasureSpec.EXACTLY),
            MeasureSpec.makeMeasureSpec(height, MeasureSpec.EXACTLY));
        morph.measure(MeasureSpec.makeMeasureSpec(width, MeasureSpec.EXACTLY),
            MeasureSpec.makeMeasureSpec(height, MeasureSpec.EXACTLY));
        int chevron = chevronSizePx();
        collapseChevron.measure(MeasureSpec.makeMeasureSpec(chevron, MeasureSpec.EXACTLY),
            MeasureSpec.makeMeasureSpec(chevron, MeasureSpec.EXACTLY));
        detailCount.measure(MeasureSpec.makeMeasureSpec(width, MeasureSpec.AT_MOST),
            MeasureSpec.makeMeasureSpec(height, MeasureSpec.AT_MOST));
        // The title is measured at the width it will actually be laid out at — what is left between
        // the chevron and the count. Measuring it against the full width let a long category name
        // compute its ellipsis for a box wider than the one it lands in, so it was clipped by the
        // count instead of ellipsized before it.
        HeaderRow header = headerRow(width);
        detailHeader.measure(MeasureSpec.makeMeasureSpec(header.titleWidth, MeasureSpec.EXACTLY),
            MeasureSpec.makeMeasureSpec(height, MeasureSpec.AT_MOST));
        AppDrawerCategoryGridMetrics current = metrics;
        float listHeight = 0f;
        if (current != null) {
            int count = selectedBucket == null ? detailAdapter.getItemCount() : selectedBucket.size();
            listHeight = solveDetail(current, count, height).listHeightPx
                + detailList.getPaddingBottom();
        }
        detailList.measure(MeasureSpec.makeMeasureSpec(width, MeasureSpec.EXACTLY),
            MeasureSpec.makeMeasureSpec(Math.max(0, Math.round(listHeight)), MeasureSpec.EXACTLY));
        setMeasuredDimension(resolveSize(width, widthMeasureSpec), resolveSize(height, heightMeasureSpec));
    }

    /**
     * The opened category stands clear of the floating search chrome, whichever edge that is at:
     * solved in what is left between the two. The list itself runs on to the card's bottom, the
     * band there its end padding, so scrolled rows pass under the bar.
     */
    @NonNull
    private AppDrawerCategoryGridMetrics.DetailLayout solveDetail(
        @NonNull AppDrawerCategoryGridMetrics current, int count, int height) {
        return current.resolveDetail(count,
            Math.max(0, height - topInset - detailList.getPaddingBottom()), headerBandPx());
    }

    private int chevronSizePx() {
        return Math.max(1, Math.round(CHEVRON_SIZE_DP
            * getResources().getDisplayMetrics().density));
    }

    /** Horizontal geometry of the header row, resolved identically by measure and layout. */
    private static final class HeaderRow {
        final int chevronLeft;
        final int chevronSize;
        final int titleLeft;
        final int titleWidth;
        final int countLeft;
        final int countWidth;

        HeaderRow(int chevronLeft, int chevronSize, int titleLeft, int titleWidth,
                  int countLeft, int countWidth) {
            this.chevronLeft = chevronLeft;
            this.chevronSize = chevronSize;
            this.titleLeft = titleLeft;
            this.titleWidth = titleWidth;
            this.countLeft = countLeft;
            this.countWidth = countWidth;
        }
    }

    @NonNull
    private HeaderRow headerRow(int width) {
        float density = getResources().getDisplayMetrics().density;
        int sideInset = Math.round(HEADER_SIDE_INSET_DP * density);
        int itemGap = Math.round(HEADER_ITEM_GAP_DP * density);
        int chevron = chevronSizePx();
        int countWidth = Math.min(detailCount.getMeasuredWidth(),
            Math.max(0, width - 2 * sideInset));
        // Tracked text carries one letter-space after its last glyph, and an END-gravity box aligns
        // that trailing space — not the glyph — to its right edge. Pushing the box out by exactly
        // that much lands the S of "APPS" on the same inset the chevron circle starts at.
        int trailingTrack = Math.round(detailCount.getLetterSpacing() * detailCount.getTextSize());
        int titleLeft = sideInset + chevron + itemGap;
        int countLeft = Math.max(titleLeft, width - sideInset - countWidth + trailingTrack);
        int titleWidth = Math.max(0, countLeft - itemGap - titleLeft);
        return new HeaderRow(sideInset, chevron, titleLeft, titleWidth, countLeft, countWidth);
    }

    /** The header row's band: tall enough for the chevron circle and the title, whichever wins. */
    private int headerBandPx() {
        return Math.max(detailHeader.getMeasuredHeight(), chevronSizePx());
    }

    @Override protected void onLayout(boolean changed, int l, int t, int r, int b) {
        int width = r - l;
        int height = b - t;
        overview.layout(0, 0, width, height);
        if (noticeRow != null && metrics != null) {
            int left = Math.round(metrics.sidePaddingPx + metrics.tileHorizontalInsetPx);
            noticeRow.layout(left, topInset, left + noticeRow.getMeasuredWidth(),
                topInset + noticeRow.getMeasuredHeight());
            followOverview();
        }
        emptyState.layout(0, 0, width, height);
        morph.layout(0, 0, width, height);
        AppDrawerCategoryGridMetrics current = metrics;
        if (current == null) {
            detailHeader.layout(0, height, width, height);
            collapseChevron.layout(0, height, 0, height);
            detailCount.layout(width, height, width, height);
            detailList.layout(0, height, width, height);
            return;
        }
        int count = selectedBucket == null ? detailAdapter.getItemCount() : selectedBucket.size();
        AppDrawerCategoryGridMetrics.DetailLayout layout = solveDetail(current, count, height);
        int headerTop = topInset + Math.round(layout.headerTopPx);
        int headerBottom = topInset + Math.round(layout.headerBottomPx);
        int listTop = topInset + Math.round(layout.listTopPx);
        // Header row: chevron circle at the leading inset, count at the trailing inset, title
        // between them. The circle is centred in the band because it is a shape, but the two runs
        // of text are placed on a shared baseline rather than each centred in its own box — a 17sp
        // title and a 10sp mono count centred separately sit at two different baselines, which is
        // exactly what reads as three things not on one row.
        HeaderRow header = headerRow(width);
        int band = Math.max(0, headerBottom - headerTop);
        // The title still spans the whole band: it is the one full-band collapse target the touch
        // regions and the tests read, and its own CENTER_VERTICAL gravity centres the text in it.
        detailHeader.layout(header.titleLeft, headerTop, header.titleLeft + header.titleWidth,
            headerBottom);

        // The arrow is centred on the title's *ink*, not on the band. A text box is centred by its
        // ascent-to-descent line box, and the descent below the baseline is empty for a title with
        // no descenders — so on a face with a generous descent the letters ride visibly above the
        // box's centre, and a circle centred on the band then sits low against them. Measuring the
        // cap height off the actual paint keeps this true whatever face the system supplies.
        int titleBaseline = detailHeader.getBaseline();
        int inkCentre = titleBaseline >= 0
            ? headerTop + titleBaseline - capHeightPx(detailHeader) / 2
            : headerTop + band / 2;
        int chevronTop = clampInt(inkCentre - header.chevronSize / 2,
            headerTop - header.chevronSize / 2, headerBottom - header.chevronSize / 2);
        collapseChevron.layout(header.chevronLeft, chevronTop,
            header.chevronLeft + header.chevronSize, chevronTop + header.chevronSize);

        int countHeight = detailCount.getMeasuredHeight();
        int countTop = headerTop + Math.max(0, (band - countHeight) / 2);
        // Read after the title is laid out: a TextView's baseline includes the offset its vertical
        // gravity puts it at inside the box it actually got.
        int countBaseline = detailCount.getBaseline();
        if (titleBaseline >= 0 && countBaseline >= 0) {
            countTop = clampInt(headerTop + titleBaseline - countBaseline,
                headerTop, Math.max(headerTop, headerBottom - countHeight));
        }
        detailCount.layout(header.countLeft, countTop, header.countLeft + header.countWidth,
            countTop + countHeight);
        detailList.layout(0, listTop, width, height);
    }

    /**
     * Cap height of the face the view is actually painting with, measured rather than assumed: the
     * ratio between cap height and text size is a property of the font, and this app ships a font
     * picker.
     */
    private static int capHeightPx(@NonNull TextView view) {
        Rect bounds = new Rect();
        view.getPaint().getTextBounds("H", 0, 1, bounds);
        return bounds.height() > 0 ? bounds.height() : Math.round(view.getTextSize() * 0.71f);
    }

    private static int clampInt(int value, int min, int max) {
        return value < min ? min : (value > max ? max : value);
    }

    private static final class TileSpacingDecoration extends RecyclerView.ItemDecoration {
        private int columns = 1;
        private int gapPx;

        void setMetrics(@NonNull AppDrawerCategoryGridMetrics metrics) {
            columns = Math.max(1, metrics.columns);
            gapPx = Math.max(0, Math.round(metrics.itemGapPx));
        }

        @Override public void getItemOffsets(@NonNull Rect outRect,
            @NonNull View view, @NonNull RecyclerView parent,
            @NonNull RecyclerView.State state) {
            int position = parent.getChildAdapterPosition(view);
            if (position == RecyclerView.NO_POSITION || gapPx == 0 || columns == 1) {
                outRect.set(0, 0, 0, 0);
                return;
            }
            int column = position % columns;
            int left = column * gapPx / columns;
            int right = gapPx - (column + 1) * gapPx / columns;
            outRect.set(left, 0, right, 0);
        }
    }

    /** Suppression is one-way for a stream and never cleared by mode/interactivity teardown. */
    public static final class ClickGate implements AppDrawerAppCellView.ClickGate {
        private boolean suppressed;
        void beginStream() { suppressed = false; }
        void suppress() { suppressed = true; }
        @Override public boolean suppressCellClick() { return suppressed; }
    }
}
