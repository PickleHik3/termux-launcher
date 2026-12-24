package com.termux.app.launcher.home;

import android.content.Context;
import android.content.res.ColorStateList;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.Space;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.VisibleForTesting;
import androidx.coordinatorlayout.widget.CoordinatorLayout;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.core.widget.NestedScrollView;

import com.google.android.material.bottomsheet.BottomSheetBehavior;
import com.google.android.material.shape.CornerFamily;
import com.google.android.material.shape.MaterialShapeDrawable;
import com.google.android.material.shape.ShapeAppearanceModel;
import com.termux.R;
import com.termux.app.material.M3;
import com.termux.app.material.ModalSheetMotion;
import com.termux.app.material.ModalSheetSlide;

import java.util.List;
import java.util.function.Consumer;

/**
 * The bottom sheet the terminal's More menu stands in: a Material 3 modal bottom sheet that slides
 * up from the bottom of the screen over a dim, with a title, then its {@link ActionSheetRow}s in
 * two rounded groups of two-column rows ({@link TerminalActionsSheet} says which rows).
 *
 * <p>Like the widget picker it never takes a window of its own: it is a {@link BottomSheetBehavior}
 * card in a {@link CoordinatorLayout} the activity lays over everything, so the stock drag and
 * swipe-down-to-dismiss apply, and Back reaches it through the activity's overlay registry
 * rather than through a dialog. It opens and closes by {@link ModalSheetSlide} in
 * {@link ModalSheetMotion}'s time and curves, the same as the widget picker; the behavior stays
 * expanded and only the drag is its own. It wears the app's Material surface, never glass, so it follows the
 * app's light or dark theme. A tap on the dim, a swipe down or Back puts it away; a row puts it away
 * and is handed back to whoever opened the sheet.
 *
 * <p>The card runs down under the navigation bar and pads its rows above it, as the Appearance
 * editor's sheet and the drawer plane do. The activity hands it the window's insets ({@link
 * #applyInsets}): the shell's root fits the system windows and consumes them, so a dispatch never
 * reaches an overlay standing after it in the content frame.
 */
public final class ActionSheet extends CoordinatorLayout {

    /** Told as the sheet goes away. */
    public interface Listener {
        /** The sheet has settled away, by a row, the dim, a swipe down or Back. */
        default void onSheetClosed() { }

        /**
         * {@code row} was tapped and the sheet starts sliding away: what its action needs can start
         * loading now. The action itself follows when the row is handed back ({@link #open}).
         */
        default void onRowArmed(@NonNull ActionSheetRow row) { }

        /**
         * The sheet has gone and the tapped row's action, if any, has run: whatever an armed row
         * started loading and no action took is let go now.
         */
        default void onSheetGone() { }
    }

    /** The widest an M3 bottom sheet stands; wider screens centre it. */
    private static final float CARD_MAX_WIDTH_DP = 640f;

    @NonNull private final Listener listener;
    @NonNull private final View scrim;
    @NonNull private final LinearLayout card;
    @NonNull private final TextView titleView;
    @NonNull private final NestedScrollView scroll;
    @NonNull private final View firstGroup;
    @NonNull private final LinearLayout firstRows;
    @NonNull private final View secondGroup;
    @NonNull private final LinearLayout secondRows;
    @NonNull private BottomSheetBehavior<LinearLayout> behavior;
    @NonNull private final BottomSheetBehavior.BottomSheetCallback behaviorCallback;
    @NonNull private final ModalSheetSlide slide;
    @NonNull private final android.graphics.Rect cardBounds = new android.graphics.Rect();
    private final int cardPadLeft, cardPadRight, cardPadBottom;
    /** The band under the card's rows, from the last {@link #setBottomBandPx}. */
    private int bottomBandPx;
    private boolean open;
    @Nullable private Consumer<ActionSheetRow> onRowPicked;
    /** A tapped row's action waiting for the card to settle hidden; null when none waits. */
    @Nullable private Runnable afterHidden;
    /** Android's process-limit notice, over the rows while it stands. */
    @NonNull private final com.termux.app.processlimit.ProcessLimitNoticeView processLimitNotice;

    public ActionSheet(@NonNull Context context, @NonNull Listener listener) {
        super(context);
        this.listener = listener;
        LayoutInflater.from(context).inflate(R.layout.action_sheet, this, true);
        scrim = findViewById(R.id.action_sheet_scrim);
        card = findViewById(R.id.action_sheet_card);
        titleView = findViewById(R.id.action_sheet_title);
        scroll = findViewById(R.id.action_sheet_scroll);
        firstGroup = findViewById(R.id.action_sheet_first_group);
        firstRows = findViewById(R.id.action_sheet_first_group_rows);
        secondGroup = findViewById(R.id.action_sheet_second_group);
        secondRows = findViewById(R.id.action_sheet_second_group_rows);
        processLimitNotice = findViewById(R.id.action_sheet_process_limit);
        processLimitNotice.setHost(new com.termux.app.processlimit.ProcessLimitNoticeView.Host() {
            @Override public void onNoticeResized() {
                if (open) settleExpandedAfterLayout();
            }
            @Override public void onNoticeLeaving() {
                close();
            }
        });
        cardPadLeft = card.getPaddingLeft();
        cardPadRight = card.getPaddingRight();
        cardPadBottom = card.getPaddingBottom();

        scrim.setBackgroundColor(M3.scrim(context));
        scrim.setAlpha(0f);
        scrim.setOnClickListener(view -> close());

        float corner = dp(ModalSheetMotion.TOP_CORNER_DP);
        ShapeAppearanceModel topCorners = ShapeAppearanceModel.builder()
            .setTopLeftCorner(CornerFamily.ROUNDED, corner)
            .setTopRightCorner(CornerFamily.ROUNDED, corner)
            .build();
        MaterialShapeDrawable surface = new MaterialShapeDrawable(topCorners);
        surface.initializeElevationOverlay(context);
        surface.setFillColor(ColorStateList.valueOf(M3.surfaceContainerLow(context)));
        card.setBackground(surface);
        // The rows' ripples stay inside each group's rounded corners.
        firstGroup.setClipToOutline(true);
        secondGroup.setClipToOutline(true);
        ViewCompat.setAccessibilityHeading(titleView, true);

        behavior = BottomSheetBehavior.from(card);
        behavior.setHideable(true);
        behavior.setSkipCollapsed(true);
        behavior.setFitToContents(true);
        behavior.setDraggable(true);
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
        slide = new ModalSheetSlide(card, this::onSlideFrame);
        setVisibility(GONE);
    }

    /**
     * The band under the pill the sheets layer reaches through
     * ({@link com.termux.app.place.BottomInsets#sheetsBandPx}): the card's glass runs through it
     * and its rows stay above it.
     */
    public void setBottomBandPx(int bandPx) {
        int band = Math.max(0, bandPx);
        if (band == bottomBandPx) return;
        bottomBandPx = band;
        int bottom = cardPadBottom + band;
        if (card.getPaddingBottom() != bottom) {
            card.setPadding(card.getPaddingLeft(), card.getPaddingTop(),
                card.getPaddingRight(), bottom);
        }
    }

    /**
     * The window's insets: the card's rows stay clear of the bars at its sides (the bottom is
     * {@link #setBottomBandPx}'s). Called by the activity on every inset dispatch and read off the window
     * again on {@link #open}.
     */
    public void applyInsets(@NonNull WindowInsetsCompat insets) {
        Insets bars = insets.getInsets(WindowInsetsCompat.Type.systemBars()
            | WindowInsetsCompat.Type.displayCutout());
        int left = cardPadLeft + bars.left;
        int right = cardPadRight + bars.right;
        int bottom = cardPadBottom + bottomBandPx;
        if (card.getPaddingLeft() != left || card.getPaddingRight() != right
            || card.getPaddingBottom() != bottom) {
            card.setPadding(left, card.getPaddingTop(), right, bottom);
        }
    }

    /** Whether the sheet is up, or on its way up. */
    public boolean isOpen() {
        return open;
    }

    /**
     * Fill the two groups with {@code rows} (by {@link ActionSheetRow#group}) under {@code title}
     * and slide the sheet up; a tap puts it away and hands the row to {@code onPicked}.
     */
    public void open(@NonNull CharSequence title, @NonNull List<ActionSheetRow> rows,
                     @NonNull Consumer<ActionSheetRow> onPicked) {
        dropAfterHidden();
        onRowPicked = onPicked;
        setTitle(title);
        fill(firstGroup, firstRows, rows, 0);
        fill(secondGroup, secondRows, rows, 1);
        scroll.scrollTo(0, 0);
        processLimitNotice.refreshIfShown();
        boolean wasOpen = open;
        open = true;
        if (!wasOpen) behavior = ModalSheetSlide.armExpanded(card, behavior, behaviorCallback);
        setVisibility(VISIBLE);
        com.termux.app.window.WindowLayers.raiseWithin(this);
        WindowInsetsCompat insets = ViewCompat.getRootWindowInsets(this);
        if (insets != null) applyInsets(insets);
        if (wasOpen) return;
        slideInAfterLayout();
    }

    private void setTitle(@NonNull CharSequence title) {
        if (!title.toString().contentEquals(titleView.getText())) titleView.setText(title);
        ViewCompat.setAccessibilityPaneTitle(card, title);
    }

    /** Each step of the slide: the dim follows the card. */
    private void onSlideFrame() {
        scrim.setAlpha(slide.scrimAlpha());
    }

    /**
     * The card has the expanded offset by its first layout; on that frame, before it draws, it is
     * put off the bottom and slides up, so it never shows in place first. A slide that is still
     * taking the card away is taken over from where it stands.
     */
    private void slideInAfterLayout() {
        if (slide.isRunning()) {
            slide.slideIn(null);
            return;
        }
        scrim.setAlpha(0f);
        com.termux.app.window.FirstLayout.beforeNextDraw(this, this::slideInOnFirstDraw);
    }

    /** The card's first frame: it slides in unless the sheet closed meanwhile. */
    private void slideInOnFirstDraw() {
        if (!open) return;
        slide.slideIn(null);
        onSlideFrame();
    }

    /**
     * When the notice changes height in an open card, expanding again on the first frame after
     * layout leaves it at the new height's offset rather than the old one's.
     */
    private void settleExpandedAfterLayout() {
        com.termux.app.window.FirstLayout.beforeNextDraw(this, () -> {
            if (open) behavior.setState(BottomSheetBehavior.STATE_EXPANDED);
        });
    }

    /** Slide the sheet away. */
    public void close() {
        if (!open) return;
        open = false;
        slide.slideOut(this::finishClosing);
    }

    /**
     * Drop the sheet with no slide: the activity is leaving, turning, or going home. A row's
     * action still waiting for the slide is dropped with it: the person has gone elsewhere.
     */
    public void closeImmediately() {
        dropAfterHidden();
        open = false;
        slide.reset();
        behavior.setState(BottomSheetBehavior.STATE_HIDDEN);
        finishClosing();
    }

    /** The sheet has settled hidden, by {@link #close()} or by being dragged down. */
    private void finishClosing() {
        boolean wasShown = getVisibility() == VISIBLE;
        open = false;
        scrim.setAlpha(0f);
        setVisibility(GONE);
        slide.reset();
        if (wasShown) listener.onSheetClosed();
        Runnable action = afterHidden;
        if (action != null) {
            dropAfterHidden();
            action.run();
        }
        listener.onSheetGone();
    }

    /**
     * Slides the sheet away and runs {@code action}: at once, or, for a row that opens a surface
     * over the whole screen ({@code waits}), once the card has settled hidden. A card that is
     * already hidden (it was never laid out, or the slide ended within the tap) has no slide to
     * wait for. The card cannot be dragged back up while the action waits, so the slide always
     * ends hidden.
     */
    private void closeThen(boolean waits, @NonNull Runnable action) {
        close();
        boolean settledHidden = behavior.getState() == BottomSheetBehavior.STATE_HIDDEN
            || getVisibility() != VISIBLE;
        if (!waits || settledHidden) {
            action.run();
            return;
        }
        afterHidden = action;
        behavior.setDraggable(false);
    }

    private void dropAfterHidden() {
        if (afterHidden == null) return;
        afterHidden = null;
        behavior.setDraggable(true);
    }

    /** A touch that lands on the card while it slides stops the slide, so a drag starts from rest. */
    @Override
    public boolean dispatchTouchEvent(android.view.MotionEvent event) {
        if (event.getActionMasked() == android.view.MotionEvent.ACTION_DOWN && slide.isRunning()) {
            card.getHitRect(cardBounds);
            cardBounds.offset(0, Math.round(card.getTranslationY()));
            if (cardBounds.contains(Math.round(event.getX()), Math.round(event.getY()))) slide.end();
        }
        return super.dispatchTouchEvent(event);
    }

    @VisibleForTesting
    BottomSheetBehavior<LinearLayout> behaviorForTest() {
        return behavior;
    }

    @VisibleForTesting
    float cardTranslationYForTest() {
        return card.getTranslationY();
    }

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        // Wider than an M3 sheet may stand, the card keeps that width and its gravity centres it.
        int maxWidth = Math.round(dp(CARD_MAX_WIDTH_DP));
        int width = MeasureSpec.getSize(widthMeasureSpec);
        ViewGroup.LayoutParams params = card.getLayoutParams();
        params.width = width > maxWidth ? maxWidth : ViewGroup.LayoutParams.MATCH_PARENT;
        super.onMeasure(widthMeasureSpec, heightMeasureSpec);
    }

    /** One group: its rows two to a line, the last line half empty for an odd count. */
    private void fill(@NonNull View group, @NonNull LinearLayout rows,
                      @NonNull List<ActionSheetRow> all, int groupIndex) {
        List<ActionSheetRow> mine = new java.util.ArrayList<>();
        for (ActionSheetRow row : all) if (row.group == groupIndex) mine.add(row);
        rows.removeAllViews();
        group.setVisibility(mine.isEmpty() ? GONE : VISIBLE);
        LayoutInflater inflater = LayoutInflater.from(getContext());
        for (int i = 0; i < mine.size(); i += 2) {
            LinearLayout lineView = new LinearLayout(getContext());
            lineView.setOrientation(LinearLayout.HORIZONTAL);
            for (int column = 0; column < 2; column++) {
                if (i + column < mine.size()) {
                    lineView.addView(row(inflater, lineView, mine.get(i + column)));
                } else {
                    // A Space takes no height of its own, so the row beside it sets the line's.
                    lineView.addView(new Space(getContext()),
                        new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f));
                }
            }
            rows.addView(lineView, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        }
    }

    @NonNull
    private View row(@NonNull LayoutInflater inflater, @NonNull ViewGroup line,
                     @NonNull ActionSheetRow item) {
        View row = inflater.inflate(R.layout.action_sheet_row, line, false);
        ImageView icon = row.findViewById(R.id.action_sheet_row_icon);
        icon.setImageResource(item.icon);
        icon.setImageTintList(ColorStateList.valueOf(M3.onSurfaceVariant(getContext())));
        TextView label = row.findViewById(R.id.action_sheet_row_label);
        label.setText(item.label);
        row.setContentDescription(item.label);
        row.setTag(item.token);
        row.setOnClickListener(view -> {
            if (!open) return;
            Consumer<ActionSheetRow> picked = onRowPicked;
            if (picked == null) {
                close();
                return;
            }
            listener.onRowArmed(item);
            closeThen(item.afterClose, () -> picked.accept(item));
        });
        return row;
    }

    /** The row standing for {@code token} ({@link ActionSheetRow#token}) while the sheet is up, or null. */
    @VisibleForTesting
    View rowFor(@NonNull Object token) {
        return findViewWithTag(token);
    }

    private float dp(float value) {
        return value * getResources().getDisplayMetrics().density;
    }
}
