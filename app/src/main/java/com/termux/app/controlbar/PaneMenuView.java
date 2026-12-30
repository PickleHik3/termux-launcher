package com.termux.app.controlbar;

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
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import androidx.annotation.DrawableRes;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;

import com.termux.R;
import com.termux.app.chrome.surface.PhysicalSurface;
import com.termux.app.chrome.surface.PhysicalSurfaceViews;
import com.termux.app.theme.SchemeTone;
import com.termux.app.tiling.PaneKind;
import com.termux.app.window.WindowLayer;
import com.termux.app.window.WindowLayers;

import java.util.ArrayList;
import java.util.List;

/**
 * A pane's card on screen (#496, {@link PaneMenu}): a raised physical surface in the SHEETS
 * layer, under the pill that opened it or beside the held mark. The pane's name with Rename and a
 * round Close, the four state tiles (the pane's own lit with the accent), the actions two to a
 * row, and Send to's chips. A clear scrim takes a touch outside the card as "close"; Back closes it
 * through the bar ({@link ControlBar#closeSheet}). Geometry is {@link PaneCardLayout}'s.
 */
public final class PaneMenuView extends FrameLayout {

    /** The card's width in {@code roomPx}: wider with the font scale ({@link SheetWidth}). */
    int widthPx(int roomPx) {
        return SheetWidth.px(PaneCardLayout.WIDTH_DP, mDensity, getResources().getConfiguration().fontScale, roomPx);
    }

    /** The card's distance from what opened it and from the screen's sides, in dp. */
    private static final float GAP_DP = 8f;
    /** The least room the card keeps below an anchor before it opens above it instead, in dp. */
    static final float BELOW_MIN_DP = 200f;

    /** What the card asks of its owner. */
    public interface Listener {
        /** Part {@code row} was chosen. */
        void onRow(@NonNull PaneMenu.Row row);

        /** A touch outside the card. */
        void onDismiss();
    }

    @NonNull private final ReadingCardView.Style mStyle;
    @NonNull private final Listener mListener;
    @NonNull private final ScrollView mScroll;
    @NonNull private final LinearLayout mCard;
    @NonNull private final PhysicalSurface.Spec mSpec;
    private final float mDensity;
    @NonNull private int[] mInsets;
    @Nullable private PaneMenu.Subject mSubject;
    @NonNull private String mPaneName = "";

    // The parts as drawn, for tests and a screen reader's first focus.
    @Nullable private TextView mTitle;
    @Nullable private TextView mSendLabel;
    @Nullable private View mChipScroll;
    @Nullable private View mRename;
    @Nullable private View mClose;
    @NonNull private final List<View> mStateViews = new ArrayList<>();
    @NonNull private final List<View> mActionViews = new ArrayList<>();
    @NonNull private final List<View> mChipViews = new ArrayList<>();

    @SuppressLint("ClickableViewAccessibility")
    public PaneMenuView(@NonNull Context context, @NonNull ReadingCardView.Style style,
                          @NonNull Listener listener) {
        super(context);
        mStyle = style;
        mListener = listener;
        mDensity = context.getResources().getDisplayMetrics().density;
        mSpec = PhysicalSurfaceViews.spec(context, PhysicalSurface.Level.RAISED);
        mScroll = new ScrollView(context);
        mScroll.setClickable(true);
        mScroll.setVerticalScrollBarEnabled(false);
        mCard = new LinearLayout(context);
        mCard.setOrientation(LinearLayout.VERTICAL);
        mInsets = PhysicalSurfaceViews.dress(mCard, mSpec, style.cornerRadiusPx(), px(PaneCardLayout.PAD_DP));
        mScroll.addView(mCard, new ScrollView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT));
        addView(mScroll, new LayoutParams(widthPx(context.getResources().getDisplayMetrics().widthPixels),
            ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM | Gravity.START));
        setOnTouchListener((v, event) -> {
            if (event.getActionMasked() == MotionEvent.ACTION_DOWN) mListener.onDismiss();
            return true;
        });
    }

    /**
     * Opens the card for {@code subject} in the SHEETS layer above {@code bar}, at the held cell
     * {@code cell} (bar coordinates). False when there is no sheets layer (nothing shows).
     */
    public boolean show(@NonNull View bar, @NonNull Rect cell, boolean rail, @NonNull PaneMenu.Subject subject,
                        @NonNull String paneName) {
        bind(subject, paneName);
        // Open already (a screen reader can long-click another mark through the scrim): it moves
        // over the new mark.
        ViewGroup host = hostOf(bar);
        if (host == null) return false;
        int[] bl = new int[2];
        int[] hl = new int[2];
        bar.getLocationInWindow(bl);
        host.getLocationInWindow(hl);
        int left = bl[0] - hl[0] + cell.left;
        int right = bl[0] - hl[0] + cell.right;
        // A card at the bottom stands from the host's content bottom, inside its padding.
        int floor = host.getHeight() - host.getPaddingBottom();
        int gap = px(GAP_DP);
        int width = surfaceWidth(host, gap);
        LayoutParams params = (LayoutParams) mScroll.getLayoutParams();
        params.width = width + mInsets[0] + mInsets[2];
        if (rail) {
            // Beside the rail, as tall as it needs: level with the held cell where it can be,
            // slid up to stay on screen, scrolling only when the screen is shorter than it.
            int inner = host.getHeight() - host.getPaddingTop() - host.getPaddingBottom();
            int room = Math.max(0, inner - 2 * gap);
            int height = surfaceHeight(width, room);
            int cellTop = bl[1] - hl[1] + cell.top - host.getPaddingTop();
            params.gravity = Gravity.TOP | Gravity.START;
            params.leftMargin = PaneMenuPlace.railLeft(left, right, width, host.getWidth(), gap) - mInsets[0];
            params.topMargin = PaneMenuPlace.railTop(cellTop, height, inner, gap) - mInsets[1];
            params.bottomMargin = gap - mInsets[3];
        } else {
            // Above the whole bar (never over it), centred on the held mark, kept on screen.
            params.gravity = Gravity.BOTTOM | Gravity.START;
            params.leftMargin = PaneMenuPlace.left((left + right) / 2, width, host.getWidth(), gap) - mInsets[0];
            params.bottomMargin = Math.max(gap, floor - (bl[1] - hl[1]) + gap) - mInsets[3];
            params.topMargin = gap - mInsets[1];
        }
        return attach(host, params);
    }

    /**
     * Opens the card for {@code subject} in the SHEETS layer just below {@code screen}, a rect on
     * screen (the pane's pill), centred under it and kept on screen; above it where too little
     * room is left below. False when there is no sheets layer.
     */
    public boolean showBelow(@NonNull View anchor, @NonNull Rect screen, @NonNull PaneMenu.Subject subject,
                             @NonNull String paneName) {
        bind(subject, paneName);
        ViewGroup host = hostOf(anchor);
        if (host == null) return false;
        int[] hl = new int[2];
        host.getLocationOnScreen(hl);
        int centre = (screen.left + screen.right) / 2 - hl[0];
        int top = screen.top - hl[1] - host.getPaddingTop();
        int bottom = screen.bottom - hl[1] - host.getPaddingTop();
        int inner = host.getHeight() - host.getPaddingTop() - host.getPaddingBottom();
        int gap = px(GAP_DP);
        int width = surfaceWidth(host, gap);
        LayoutParams params = (LayoutParams) mScroll.getLayoutParams();
        params.width = width + mInsets[0] + mInsets[2];
        params.leftMargin = PaneMenuPlace.left(centre, width, host.getWidth(), gap) - mInsets[0];
        if (inner - bottom - gap >= px(BELOW_MIN_DP)) {
            params.gravity = Gravity.TOP | Gravity.START;
            params.topMargin = Math.max(gap, bottom + gap) - mInsets[1];
            params.bottomMargin = gap - mInsets[3];
        } else {
            params.gravity = Gravity.BOTTOM | Gravity.START;
            params.bottomMargin = Math.max(gap, inner - top + gap) - mInsets[3];
            params.topMargin = gap - mInsets[1];
        }
        return attach(host, params);
    }

    @Nullable
    private ViewGroup hostOf(@NonNull View anchor) {
        ViewGroup host = getParent() instanceof ViewGroup ? (ViewGroup) getParent()
            : WindowLayers.host(id -> anchor.getRootView().findViewById(id), WindowLayer.SHEETS);
        return host == null || host.getWidth() <= 0 || host.getHeight() <= 0 ? null : host;
    }

    /** The surface's width in {@code host}, {@code gap} clear of its sides. */
    private int surfaceWidth(@NonNull ViewGroup host, int gap) {
        int width = widthPx(host.getWidth() - 2 * gap);
        fitToWidth(width);
        return width;
    }

    /** The surface's height at {@code width}, at most {@code room} (the card scrolls past it). */
    private int surfaceHeight(int width, int room) {
        mScroll.measure(View.MeasureSpec.makeMeasureSpec(width + mInsets[0] + mInsets[2], View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));
        return Math.min(room, Math.max(0, mScroll.getMeasuredHeight() - mInsets[1] - mInsets[3]));
    }

    private boolean attach(@NonNull ViewGroup host, @NonNull LayoutParams params) {
        mScroll.setLayoutParams(params);
        mScroll.scrollTo(0, 0);
        if (getParent() == null) {
            host.addView(this, new ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT));
            // A screen reader hears the card open and starts on the pane's name.
            mCard.post(() -> {
                if (!isOpen()) return;
                mCard.sendAccessibilityEvent(android.view.accessibility.AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED);
                if (mTitle != null) mTitle.performAccessibilityAction(
                    android.view.accessibility.AccessibilityNodeInfo.ACTION_ACCESSIBILITY_FOCUS, null);
            });
        }
        return true;
    }

    /** What the card was drawn from; null while it is closed. */
    @Nullable
    public PaneMenu.Subject subject() {
        return mSubject;
    }

    /** The stack changed under the open card: its parts are drawn again from {@code subject}. */
    public void rebind(@NonNull PaneMenu.Subject subject) {
        bind(subject, mPaneName);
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

    // ---- the parts ------------------------------------------------------------------------------------

    private void bind(@NonNull PaneMenu.Subject subject, @NonNull String paneName) {
        mSubject = subject;
        mPaneName = paneName;
        setContentDescription(getContext().getString(R.string.window_menu_description, paneName));
        // Dressed at each opening: the bar's corners may have changed since the last.
        mInsets = PhysicalSurfaceViews.dress(mCard, mSpec, mStyle.cornerRadiusPx(), px(PaneCardLayout.PAD_DP));
        mCard.removeAllViews();
        mStateViews.clear();
        mActionViews.clear();
        mChipViews.clear();
        mCard.addView(header(subject, paneName));
        mCard.addView(states(subject), zoneParams());
        for (List<PaneMenu.Row> line : PaneCardLayout.actionRows(subject.actions)) {
            mCard.addView(actionRow(line), zoneParams());
        }
        mCard.addView(sendTo(subject), zoneParams());
        LayoutParams params = (LayoutParams) mScroll.getLayoutParams();
        if (params.width > 0) fitToWidth(params.width - mInsets[0] - mInsets[2]);
    }

    /** Sizes what depends on the card's width: the name's room and the chips' scroll. */
    private void fitToWidth(int surfaceWidth) {
        int inner = surfaceWidth - 2 * px(PaneCardLayout.PAD_DP);
        if (mTitle != null) mTitle.setMaxWidth(PaneCardLayout.nameRoomPx(inner, mDensity));
        View chips = mChipScroll;
        TextView label = mSendLabel;
        if (chips == null || label == null) return;
        int labelPx = Math.round(label.getPaint().measureText(label.getText().toString()));
        int room = PaneCardLayout.chipsRoomPx(mChipViews.size(), inner, labelPx, mDensity);
        // Chips shrink to fit the room before the row scrolls.
        int chipPx = PaneCardLayout.chipWidthPx(mChipViews.size(), room, mDensity);
        for (View chip : mChipViews) {
            ViewGroup.LayoutParams chipParams = chip.getLayoutParams();
            if (chipParams.width != chipPx) {
                chipParams.width = chipPx;
                chip.setLayoutParams(chipParams);
            }
        }
        room = Math.max(0, Math.min(PaneCardLayout.chipsWidthPx(mChipViews.size(), chipPx, mDensity), room));
        ViewGroup.LayoutParams params = chips.getLayoutParams();
        if (params.width != room) {
            params.width = room;
            chips.setLayoutParams(params);
        }
    }

    @NonNull
    private LinearLayout.LayoutParams zoneParams() {
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT);
        params.topMargin = px(PaneCardLayout.ZONE_GAP_DP);
        return params;
    }

    /** The pane's kind and name, Rename beside the name, and the round Close at the far end. */
    @NonNull
    private View header(@NonNull PaneMenu.Subject subject, @NonNull String paneName) {
        LinearLayout row = new LinearLayout(getContext());
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPaddingRelative(px(PaneCardLayout.HEADER_START_DP), 0, 0, 0);
        row.setMinimumHeight(px(PaneCardLayout.HEADER_DP));
        row.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
            px(PaneCardLayout.HEADER_DP)));
        int gap = px(PaneCardLayout.HEADER_GAP_DP);

        ImageView kind = glyphView(kindIcon(subject.kind), mSpec.ink, PaneCardLayout.KIND_ICON_DP);
        kind.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        row.addView(kind, new LinearLayout.LayoutParams(px(PaneCardLayout.KIND_ICON_DP),
            px(PaneCardLayout.KIND_ICON_DP)));

        TextView name = new TextView(getContext());
        name.setText(paneName);
        name.setTextColor(mSpec.ink);
        name.setTextSize(TypedValue.COMPLEX_UNIT_SP, PaneCardLayout.NAME_SP);
        name.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        name.setSingleLine(true);
        name.setEllipsize(TextUtils.TruncateAt.END);
        androidx.core.view.ViewCompat.setAccessibilityHeading(name, true);
        LinearLayout.LayoutParams nameParams = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
            ViewGroup.LayoutParams.WRAP_CONTENT);
        nameParams.setMarginStart(gap);
        row.addView(name, nameParams);
        mTitle = name;

        ImageView rename = glyphView(R.drawable.ic_ms_edit, quiet(mSpec.ink, 0.75f), PaneCardLayout.RENAME_ICON_DP);
        rename.setScaleType(ImageView.ScaleType.CENTER);
        rename.setBackground(PhysicalSurfaceViews.rowStateLayer(getContext(), mSpec));
        rename.setContentDescription(getContext().getString(R.string.window_menu_rename));
        rename.setOnClickListener(v -> choose(PaneMenu.Row.of(PaneMenu.Action.RENAME)));
        LinearLayout.LayoutParams renameParams = new LinearLayout.LayoutParams(px(PaneCardLayout.RENAME_DP),
            px(PaneCardLayout.RENAME_DP));
        renameParams.setMarginStart(gap);
        row.addView(rename, renameParams);
        mRename = rename;

        row.addView(new View(getContext()), new LinearLayout.LayoutParams(0, 1, 1f));

        int error = closeInk(mSpec.ink);
        ImageView close = glyphView(R.drawable.ic_rl_close, error, PaneCardLayout.CLOSE_ICON_DP);
        close.setScaleType(ImageView.ScaleType.CENTER);
        GradientDrawable round = new GradientDrawable();
        round.setShape(GradientDrawable.OVAL);
        round.setColor(SchemeTone.withAlpha(error, PaneCardLayout.CLOSE_GROUND_ALPHA));
        close.setBackground(new android.graphics.drawable.RippleDrawable(
            android.content.res.ColorStateList.valueOf(SchemeTone.withAlpha(error, 0.24f)), round, null));
        close.setContentDescription(getContext().getString(R.string.window_card_close));
        close.setOnClickListener(v -> choose(PaneMenu.Row.of(PaneMenu.Action.CLOSE)));
        LinearLayout.LayoutParams closeParams = new LinearLayout.LayoutParams(px(PaneCardLayout.CLOSE_DP),
            px(PaneCardLayout.CLOSE_DP));
        closeParams.setMarginStart(gap);
        row.addView(close, closeParams);
        mClose = close;
        return row;
    }

    /** The four state tiles in one row, the pane's own lit with the accent. */
    @NonNull
    private View states(@NonNull PaneMenu.Subject subject) {
        LinearLayout row = new LinearLayout(getContext());
        row.setOrientation(LinearLayout.HORIZONTAL);
        int accent = mStyle.accent();
        int onAccent = PaneCardLayout.onAccent(accent);
        for (int i = 0; i < subject.states.size(); i++) {
            PaneMenu.Row part = subject.states.get(i);
            int ink = part.lit ? onAccent : mSpec.ink;
            LinearLayout tile = new LinearLayout(getContext());
            tile.setOrientation(LinearLayout.VERTICAL);
            tile.setGravity(Gravity.CENTER);
            tile.setBackground(face(part.lit ? accent : SchemeTone.withAlpha(mSpec.ink, PaneCardLayout.QUIET_ALPHA),
                PaneCardLayout.STATE_RADIUS_DP));
            ImageView glyph = glyphView(stateIcon(part.state), ink, PaneCardLayout.STATE_ICON_DP);
            tile.addView(glyph, new LinearLayout.LayoutParams(px(PaneCardLayout.STATE_ICON_DP),
                px(PaneCardLayout.STATE_ICON_DP)));
            TextView words = new TextView(getContext());
            words.setText(label(getContext(), part, false));
            words.setTextColor(ink);
            words.setTextSize(TypedValue.COMPLEX_UNIT_SP, PaneCardLayout.STATE_SP);
            words.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
            words.setSingleLine(true);
            words.setEllipsize(TextUtils.TruncateAt.END);
            words.setGravity(Gravity.CENTER);
            LinearLayout.LayoutParams wordsParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            wordsParams.topMargin = px(PaneCardLayout.STATE_ICON_GAP_DP);
            tile.addView(words, wordsParams);
            tile.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_YES);
            for (int c = 0; c < tile.getChildCount(); c++)
                tile.getChildAt(c).setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
            tile.setContentDescription(label(getContext(), part, false));
            tile.setSelected(part.lit);
            act(tile, part);
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(0, px(PaneCardLayout.STATE_DP), 1f);
            if (i > 0) params.setMarginStart(px(PaneCardLayout.STATE_GAP_DP));
            row.addView(tile, params);
            mStateViews.add(tile);
        }
        return row;
    }

    /** One row of actions; a short last row keeps its action at a column's width, but Send swipes to program takes the row. */
    @NonNull
    private View actionRow(@NonNull List<PaneMenu.Row> parts) {
        LinearLayout row = new LinearLayout(getContext());
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setWeightSum(PaneCardLayout.ACTION_COLUMNS);
        int accent = mStyle.accent();
        for (int i = 0; i < parts.size(); i++) {
            PaneMenu.Row part = parts.get(i);
            int ink = part.lit ? PaneCardLayout.onAccent(accent) : mSpec.ink;
            TextView action = new TextView(getContext());
            String words = label(getContext(), part, false);
            action.setText(words);
            action.setTextColor(ink);
            action.setTextSize(TypedValue.COMPLEX_UNIT_SP, PaneCardLayout.ACTION_SP);
            action.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
            action.setSingleLine(true);
            action.setEllipsize(TextUtils.TruncateAt.END);
            action.setGravity(Gravity.CENTER_VERTICAL | Gravity.START);
            int pad = px(PaneCardLayout.ACTION_PAD_DP);
            action.setPaddingRelative(pad, 0, pad, 0);
            Drawable glyph = glyph(actionIcon(part.action), ink, PaneCardLayout.ACTION_ICON_DP);
            if (glyph != null) {
                action.setCompoundDrawablesRelative(glyph, null, null, null);
                action.setCompoundDrawablePadding(px(PaneCardLayout.ACTION_ICON_GAP_DP));
            }
            action.setBackground(face(part.lit ? accent : SchemeTone.withAlpha(mSpec.ink, PaneCardLayout.QUIET_ALPHA),
                PaneCardLayout.ACTION_RADIUS_DP));
            action.setContentDescription(label(getContext(), part, true));
            action.setSelected(part.lit);
            act(action, part);
            boolean wide = part.action == PaneMenu.Action.SWIPES_TO_PROGRAM
                || part.action == PaneMenu.Action.SWIPES_TO_WINDOWS;
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(0, px(PaneCardLayout.ACTION_DP),
                wide ? PaneCardLayout.ACTION_COLUMNS : 1f);
            if (i > 0) params.setMarginStart(px(PaneCardLayout.ACTION_GAP_DP));
            row.addView(action, params);
            mActionViews.add(action);
        }
        return row;
    }

    /** Send to: its label, then a chip per place, the pane's own dimmed, New's rim dashed. */
    @NonNull
    private View sendTo(@NonNull PaneMenu.Subject subject) {
        LinearLayout row = new LinearLayout(getContext());
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        int side = px(PaneCardLayout.SEND_SIDE_DP);
        row.setPaddingRelative(side, 0, side, 0);
        TextView label = new TextView(getContext());
        label.setText(R.string.window_card_send_to);
        label.setTextColor(quiet(mSpec.ink, 0.75f));
        label.setTextSize(TypedValue.COMPLEX_UNIT_SP, PaneCardLayout.SEND_SP);
        label.setSingleLine(true);
        label.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        row.addView(label, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        mSendLabel = label;

        HorizontalScrollView scroll = new HorizontalScrollView(getContext());
        scroll.setHorizontalScrollBarEnabled(false);
        LinearLayout chips = new LinearLayout(getContext());
        chips.setOrientation(LinearLayout.HORIZONTAL);
        for (int i = 0; i < subject.sendTo.size(); i++) {
            PaneMenu.Row part = subject.sendTo.get(i);
            View chip = chip(part);
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(px(PaneCardLayout.CHIP_WIDTH_DP),
                px(PaneCardLayout.CHIP_HEIGHT_DP));
            if (i > 0) params.setMarginStart(px(PaneCardLayout.CHIP_GAP_DP));
            chips.addView(chip, params);
            mChipViews.add(chip);
        }
        scroll.addView(chips, new HorizontalScrollView.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
            ViewGroup.LayoutParams.WRAP_CONTENT));
        LinearLayout.LayoutParams scrollParams = new LinearLayout.LayoutParams(
            PaneCardLayout.chipsWidthPx(subject.sendTo.size(), mDensity), ViewGroup.LayoutParams.WRAP_CONTENT);
        scrollParams.setMarginStart(px(PaneCardLayout.CHIP_GAP_DP));
        row.addView(scroll, scrollParams);
        mChipScroll = scroll;
        return row;
    }

    /** One Send to chip: a Workspace's number, Home's house, or New's plus. */
    @NonNull
    private View chip(@NonNull PaneMenu.Row part) {
        GradientDrawable face = new GradientDrawable();
        face.setCornerRadius(px(PaneCardLayout.CHIP_HEIGHT_DP) / 2f);
        int rim = Math.max(1, Math.round(PaneCardLayout.CHIP_RIM_DP * mDensity));
        int ink = part.here ? quiet(mSpec.ink, PaneCardLayout.HERE_INK_ALPHA) : mSpec.ink;
        if (part.here) {
            face.setColor(SchemeTone.withAlpha(mSpec.ink, PaneCardLayout.QUIET_ALPHA));
        } else if (part.newWorkspace) {
            face.setStroke(rim, SchemeTone.withAlpha(mSpec.ink, PaneCardLayout.RIM_ALPHA),
                px(PaneCardLayout.CHIP_DASH_DP), px(PaneCardLayout.CHIP_DASH_DP));
        } else {
            face.setStroke(rim, SchemeTone.withAlpha(mSpec.ink, PaneCardLayout.RIM_ALPHA));
        }
        View chip;
        boolean home = part.place != null && part.place.isHome();
        if (part.newWorkspace || home) {
            ImageView glyph = glyphView(home ? R.drawable.ic_ms_home : R.drawable.ic_assistant_add, ink,
                PaneCardLayout.CHIP_ICON_DP);
            glyph.setScaleType(ImageView.ScaleType.CENTER);
            chip = glyph;
        } else {
            TextView number = new TextView(getContext());
            number.setText(String.valueOf(part.place == null ? 0 : part.place.workspaceNumber()));
            number.setTextColor(ink);
            number.setTextSize(TypedValue.COMPLEX_UNIT_SP, PaneCardLayout.CHIP_SP);
            number.setTypeface(Typeface.DEFAULT_BOLD);
            number.setGravity(Gravity.CENTER);
            number.setSingleLine(true);
            chip = number;
        }
        chip.setBackground(new android.graphics.drawable.RippleDrawable(
            android.content.res.ColorStateList.valueOf(mSpec.pressed), face, null));
        chip.setContentDescription(label(getContext(), part, true));
        act(chip, part);
        return chip;
    }

    /** Wires {@code view} to {@code part}: a tap chooses it, or the part is quiet and takes none. */
    private void act(@NonNull View view, @NonNull PaneMenu.Row part) {
        view.setEnabled(part.enabled);
        view.setClickable(part.enabled);
        view.setFocusable(part.enabled);
        if (part.enabled) view.setOnClickListener(v -> choose(part));
        else if (!part.here) view.setAlpha(PaneCardLayout.DISABLED_ALPHA);
    }

    private void choose(@NonNull PaneMenu.Row row) {
        if (mSubject == null) return;
        mListener.onRow(row);
    }

    // ---- looks --------------------------------------------------------------------------------------

    @NonNull
    private Drawable face(int color, float radiusDp) {
        GradientDrawable face = new GradientDrawable();
        face.setCornerRadius(px(radiusDp));
        face.setColor(color);
        return new android.graphics.drawable.RippleDrawable(
            android.content.res.ColorStateList.valueOf(mSpec.pressed), face, null);
    }

    @NonNull
    private ImageView glyphView(@DrawableRes int icon, int tint, float sizeDp) {
        ImageView view = new ImageView(getContext());
        Drawable glyph = glyph(icon, tint, sizeDp);
        if (glyph != null) view.setImageDrawable(glyph);
        return view;
    }

    @Nullable
    private Drawable glyph(@DrawableRes int icon, int tint, float sizeDp) {
        if (icon == 0) return null;
        Drawable glyph = ContextCompat.getDrawable(getContext(), icon);
        if (glyph == null) return null;
        glyph = glyph.mutate();
        int size = px(sizeDp);
        glyph.setBounds(0, 0, size, size);
        glyph.setTint(tint);
        return glyph;
    }

    private static int quiet(int ink, float alpha) {
        return SchemeTone.withAlpha(ink, alpha);
    }

    /** Close reads as the one part that takes something away: the theme's error colour. */
    private int closeInk(int ink) {
        return com.google.android.material.color.MaterialColors.getColor(getContext(),
            androidx.appcompat.R.attr.colorError, ink);
    }

    @DrawableRes
    private static int kindIcon(@NonNull PaneKind kind) {
        switch (kind) {
            case LINUX_APP: return R.drawable.ic_distro_linux;
            case DISPLAY: return R.drawable.ic_ms_desktop_windows;
            case ASSISTANT: return R.drawable.ic_ms_auto_awesome;
            case SHELL:
            default: return R.drawable.ic_ms_terminal;
        }
    }

    @DrawableRes
    private static int stateIcon(@Nullable PaneMenu.State state) {
        if (state == null) return 0;
        switch (state) {
            case MAXIMISED: return R.drawable.ic_ms_open_in_full;
            case FLOATING: return R.drawable.ic_ms_layers;
            case FULL_SCREEN: return R.drawable.ic_ms_fullscreen;
            case TILED:
            default: return R.drawable.ic_ms_view_quilt;
        }
    }

    @DrawableRes
    private static int actionIcon(@NonNull PaneMenu.Action action) {
        switch (action) {
            case SPLIT_BESIDE: return R.drawable.ic_ms_vertical_split;
            case SPLIT_STACKED: return R.drawable.ic_ms_splitscreen;
            case MINIMISE: return R.drawable.ic_ms_vertical_align_bottom;
            case RESTORE: return R.drawable.ic_ms_visibility;
            case FLOAT_AND_PIN:
            case PIN:
            case UNPIN: return R.drawable.ic_ms_push_pin;
            case SCALE: return R.drawable.ic_ms_zoom_in;
            case SWIPES_TO_PROGRAM:
            case SWIPES_TO_WINDOWS: return R.drawable.ic_ms_swipe;
            default: return 0;
        }
    }

    // ---- words --------------------------------------------------------------------------------------

    /**
     * What part {@code row} reads: on the card a chip is its place alone; said in a screen reader's
     * list ({@code flat}) it says what it does ("Send to Workspace 2").
     */
    @NonNull
    static String label(@NonNull Context context, @NonNull PaneMenu.Row row, boolean flat) {
        switch (row.action) {
            case STATE: return stateName(context, row.state);
            case SPLIT_BESIDE: return context.getString(R.string.window_card_split_beside);
            case SPLIT_STACKED: return context.getString(R.string.window_card_split_below);
            case MINIMISE: return context.getString(R.string.window_menu_minimise);
            case RESTORE: return context.getString(R.string.window_menu_restore);
            case FLOAT_AND_PIN:
            case PIN:
            case UNPIN:
                return context.getString(flat ? R.string.window_card_pin_all_description : R.string.window_card_pin_all);
            case SCALE: return context.getString(R.string.window_menu_scale);
            case SWIPES_TO_PROGRAM:
            case SWIPES_TO_WINDOWS:
                if (!flat) return context.getString(R.string.window_card_swipes_to_program);
                return context.getString(row.action == PaneMenu.Action.SWIPES_TO_PROGRAM
                    ? R.string.window_card_swipes_to_program_description
                    : R.string.window_card_swipes_to_windows_description);
            case RENAME: return context.getString(R.string.window_menu_rename);
            case MOVE: {
                String place = placeName(context, row);
                if (row.here) return context.getString(R.string.window_card_here, place);
                return flat ? context.getString(R.string.window_card_send_to_place, place) : place;
            }
            case CLOSE:
            default:
                return context.getString(R.string.window_card_close);
        }
    }

    @NonNull
    private static String stateName(@NonNull Context context, @Nullable PaneMenu.State state) {
        if (state == null) return "";
        switch (state) {
            case MAXIMISED: return context.getString(R.string.window_card_state_maximised);
            case FLOATING: return context.getString(R.string.window_card_state_floating);
            case FULL_SCREEN: return context.getString(R.string.window_card_state_full_screen);
            case TILED:
            default: return context.getString(R.string.window_card_state_tiled);
        }
    }

    @NonNull
    private static String placeName(@NonNull Context context, @NonNull PaneMenu.Row row) {
        if (row.place == null || row.place.isHome()) return context.getString(R.string.window_menu_home);
        if (row.newWorkspace) return context.getString(R.string.window_menu_new_workspace);
        int number = row.shownNumber;
        return row.name == null || row.name.isEmpty()
            ? context.getString(R.string.window_menu_workspace, number)
            : context.getString(R.string.window_card_named_workspace, number, row.name);
    }

    /** A pane's name, or its kind's when it has none. */
    @NonNull
    static String paneName(@NonNull Context context, @Nullable String name, @Nullable PaneKind kind) {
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

    private int px(float dp) {
        return Math.round(dp * mDensity);
    }

    // ---- for tests ----------------------------------------------------------------------------------

    /** The pane's name on the header; null before the card was bound. */
    @Nullable
    CharSequence title() {
        return mTitle == null ? null : mTitle.getText();
    }

    /** The state tiles as "name:lit", in order. */
    @NonNull
    List<String> stateTiles() {
        List<String> out = new ArrayList<>();
        for (View tile : mStateViews) out.add(tile.getContentDescription() + ":" + tile.isSelected());
        return out;
    }

    /** The actions' words, in order. */
    @NonNull
    List<String> actionLabels() {
        List<String> out = new ArrayList<>();
        for (View action : mActionViews) out.add(((TextView) action).getText().toString());
        return out;
    }

    /** Which actions take a tap, in order. */
    @NonNull
    List<Boolean> actionsEnabled() {
        List<Boolean> out = new ArrayList<>();
        for (View action : mActionViews) out.add(action.isEnabled());
        return out;
    }

    /** The chips as a screen reader says them, in order. */
    @NonNull
    List<String> chipLabels() {
        List<String> out = new ArrayList<>();
        for (View chip : mChipViews) out.add(String.valueOf(chip.getContentDescription()));
        return out;
    }

    /** Which chips take a tap, in order. */
    @NonNull
    List<Boolean> chipsEnabled() {
        List<Boolean> out = new ArrayList<>();
        for (View chip : mChipViews) out.add(chip.isClickable());
        return out;
    }

    void clickState(int index) {
        mStateViews.get(index).performClick();
    }

    void clickAction(int index) {
        mActionViews.get(index).performClick();
    }

    void clickChip(int index) {
        mChipViews.get(index).performClick();
    }

    void clickRename() {
        if (mRename != null) mRename.performClick();
    }

    void clickClose() {
        if (mClose != null) mClose.performClick();
    }
}
