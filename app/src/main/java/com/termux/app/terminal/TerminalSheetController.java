package com.termux.app.terminal;

import android.content.Context;
import android.graphics.PointF;
import android.graphics.Rect;
import android.graphics.drawable.Drawable;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.PathInterpolator;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.R;
import com.termux.app.notice.TerminalDress;
import com.termux.app.terminal.inappkeyboard.FieldIntake;
import com.termux.app.terminal.inappkeyboard.TerminalKeyEventHandler;

import java.util.ArrayList;
import java.util.List;

import juloo.keyboard2.KeyValue;

/**
 * The one in-app surface every terminal prompt is shown on, in place of {@code AlertDialog} and
 * {@code PopupMenu}.
 *
 * <p>A dialog or a popup opens a window of its own, and a window that takes focus pulls the
 * {@code InputConnection} off {@code TerminalView} and summons the system IME. That is the swap the
 * in-app keyboard exists to avoid — the session browser used to collapse the keyboard and resize the
 * terminal twice just to type three letters into its search box. This plane is a view inside the
 * activity, exactly like {@link TerminalCommandPaletteController} and the rename chip: focus never
 * moves, nothing here is an {@code EditText}, and typing arrives through the same three channels a
 * focusless overlay has to serve — the in-app keyboard's interceptor, hardware key events, and text
 * a system IME commits.
 *
 * <p>Sheets stack rather than replace: the workspace picker opens a delete confirmation on top of
 * itself, and popping that has to leave the picker where it was.
 */
public final class TerminalSheetController
    implements TerminalKeyEventHandler.KeyValueInterceptor {

    /** What the plane needs from the activity: its views, the keyboard it is typed with, its glass. */
    public interface Host extends com.termux.app.chrome.PanelBackdrop.GlassBlur {
        @NonNull Context context();

        @Nullable <T extends View> T findView(int viewId);

        /**
         * Two full-screen glass planes must never stack, and a sheet is the modal one: the FULL
         * status pane and the drawer yield, the same handoff the palette makes.
         */
        void yieldCompetingPlanes();

        /**
         * Makes a keyboard available for typing into the sheet, if the in-app keyboard is on: one
         * it raises is the sheet's (the keyboard owner's {@code ENTRY}).
         */
        void ensureInAppTypingKeyboard();

        /**
         * Claims (or releases) the in-app keyboard's single interceptor slot for the plane. The
         * release is the last sheet closing: a keyboard {@link #ensureInAppTypingKeyboard()} raised
         * goes down with it, unless you claimed it meanwhile (the keyboard owner's
         * {@code ENTRY_CLOSED}).
         */
        void setSheetInterceptorActive(boolean active);

        /** Whether a raw screen point lands on the in-app keyboard — the keys the sheet is typed with. */
        boolean isPointOnInAppKeyboard(float rawX, float rawY);

        /** The in-app keyboard's rectangle on screen; false when no keyboard is up. */
        boolean inAppKeyboardBoundsOnScreen(@NonNull Rect out);

        /** Wallpaper frost for the plane's glass; true when the live blur should rest. */
        boolean applyWallpaperFrost(@NonNull ImageView frost);

        /** Glass for a sheet card, in the same kit as the dock and the rename chip. */
        @NonNull Drawable sheetSurface();

        /**
         * The terminal's own frame on screen — the rectangle its border is drawn around, insets
         * included — for a card that belongs inside the terminal window rather than over it. False
         * when there is no terminal laid out.
         */
        boolean terminalFrameOnScreen(@NonNull Rect out);

        /** The terminal frame's corner radius, so a card sitting in its corners can match them. */
        float terminalCornerRadiusPx();

        /**
         * What the terminal is wearing, for a card that borrows its material rather than floating
         * over it in glass of its own. Null on a screen with no terminal, where the dress reads
         * stored preferences instead.
         */
        @Nullable TerminalDress.Source terminalDressSource();

        boolean isReducedMotionEnabled();

        /** How glass cards arrive and leave: the look's motion profile, classic unless it says. */
        @NonNull
        default com.termux.app.chrome.GlassMotion glassMotion() {
            return com.termux.app.chrome.GlassMotion.CLASSIC;
        }

        /**
         * Whether the plane's glass may light under a finger on a centred card's rows: Fancier
         * Glass on, and nothing stopping its motions (lazy mode, battery saver). The system's
         * animation setting and reduced motion are the light's own to ask. Off unless the host says.
         */
        default boolean glassTouchLightAllowed() {
            return false;
        }
    }

    /** The plane's live blur, when the backdrop is not a wallpaper frost. */
    @Nullable private com.termux.app.chrome.PanelBackdrop mBackdrop;

    /**
     * The light a finger on a centred card's row casts into the plane's frost, built on the first
     * such card; one serves every card, since one finger rests on one row at a time.
     */
    @Nullable private com.termux.app.chrome.GlassTouchLight mTouchLight;

    /** The foot panel's rise and sink; a centred card's own timings are {@code GlassMotion}'s. */
    private static final long ENTER_DURATION_MS = 170L;
    private static final long EXIT_DURATION_MS = 110L;
    /**
     * A drawer travels its own width rather than a card's few dp, so it takes longer to arrive and
     * is slowed hard at the end — the emphasized-decelerate shape, which is what makes a panel this
     * big read as having been pulled out rather than as having appeared.
     */
    private static final long DRAWER_ENTER_DURATION_MS = 260L;
    private static final long DRAWER_EXIT_DURATION_MS = 200L;
    private static final PathInterpolator EMPHASIZED_DECELERATE =
        new PathInterpolator(0.05f, 0.7f, 0.1f, 1f);
    /** A drawer spends less on its own edges than a dialog: its rows are the whole panel. */
    private static final float DRAWER_SIDE_PADDING_DP = 12f;
    private static final float DRAWER_VERTICAL_PADDING_DP = 10f;
    /** Side inset of a card, and the vertical inset of a full-height one. */
    private static final float SIDE_INSET_DP = 14f;
    private static final float VERTICAL_INSET_DP = 28f;
    /** An anchored card is a menu, not a page: it takes the width its rows need and no more. */
    private static final float ANCHORED_MAX_WIDTH_DP = 260f;
    /** A strip is one row of actions; its buttons carry their own touch padding. */
    private static final float STRIP_MAX_WIDTH_DP = 420f;
    private static final float STRIP_PADDING_DP = 2f;
    /** Half the strip's ~44dp height: a full pill, the Material shape for a floating action row. */
    private static final float STRIP_CORNER_RADIUS_DP = 22f;
    private static final float STRIP_ELEVATION_DP = 3f;
    /** How far a page key moves a list selection, in rows. */
    private static final int PAGE_ARROW_ROWS = 5;
    private static final float CARD_PADDING_DP = 18f;
    /** The least plane a card may be left with when the keyboard is inset out of it. */
    private static final float MIN_CARD_SPACE_DP = 140f;
    /**
     * A foot panel is a strip across the terminal, not a card floating in the middle of it: it
     * spends less on padding than a dialog would, in both directions.
     */
    private static final float FOOT_PADDING_DP = 10f;
    private static final float FOOT_SIDE_PADDING_DP = 14f;

    /** Where a sheet's typing goes. A sheet without one swallows keystrokes rather than leaking. */
    public interface TextSink {

        void onText(@NonNull String text);

        void onBackspace();

        /** ⏎ while this sheet is on top. @return true when the stroke was spent here. */
        boolean onCommit();

        /**
         * An arrow or page key aimed at this sheet: -1 is up, +1 is down, and a page key multiplies.
         *
         * <p>Default no-op, because most sheets are a field and some buttons. A sheet with a list
         * overrides it and moves its selection, which is the only way to walk that list from the
         * in-app keyboard, an extra-keys row or a hardware arrow — none of which can tap a row.
         *
         * @return true when the stroke was spent here.
         */
        default boolean onArrow(int delta) {
            return false;
        }

        /** A cursor swipe or arrow along this sheet's field: negative for left. Nothing by default. */
        default void onCursor(int delta) {}
    }

    /** Where a card sits on the plane. */
    public static final class Placement {
        private static final Placement CENTERED =
            new Placement(null, false, false, false, false);

        @Nullable final PointF anchor;
        /** No plane backdrop: the surface behind this card stays exactly as it was. */
        final boolean bare;
        /** A thin one-line card whose bottom edge sits at the anchor instead of its top. */
        final boolean strip;
        /** A panel rising from the terminal's own bottom edge, inside its frame. */
        final boolean foot;
        /** A drawer sliding out of the terminal's leading edge, spanning its whole height. */
        final boolean leading;

        private Placement(@Nullable PointF anchor, boolean bare, boolean strip, boolean foot,
                          boolean leading) {
            this.anchor = anchor;
            this.bare = bare;
            this.strip = strip;
            this.foot = foot;
            this.leading = leading;
        }

        /** The default: a centred card with side and vertical insets. */
        @NonNull
        public static Placement centered() {
            return CENTERED;
        }

        /**
         * A thin strip whose bottom edge lands at the touch point, with no backdrop.
         *
         * <p>For a card that is <em>about</em> the text under the finger — the tapped hyperlink's
         * strip must not cover the link it names, and frosting the transcript would take away the
         * very line being asked about.
         */
        @NonNull
        public static Placement stripAbove(@Nullable PointF screenPoint) {
            return screenPoint == null ? CENTERED
                : new Placement(screenPoint, true, true, false, false);
        }

        /**
         * A panel that rises from the terminal's bottom edge and sinks back into it.
         *
         * <p>The shape the keybind hints already use, the other way up: inside the terminal's frame,
         * edge to edge, wearing the terminal's own corner radius where it sits in its bottom corners
         * — part of the terminal window rather than a card floating over one. It is anchored to the
         * terminal and not to the dock, so it lands on the same edge whether the dock, the A–Z row
         * and the extra keys are all there or none of them is.
         *
         * <p>Bare, because everything these panels are about is behind them: the transcript a search
         * is searching, the session the prompt is about to save.
         */
        @NonNull
        public static Placement terminalFoot() {
            return new Placement(null, true, false, true, false);
        }

        /**
         * A drawer that slides out of the terminal's leading edge and spans the whole terminal area.
         *
         * <p>The area, not a pane: with the window split there is no single pane the sessions list
         * could belong to, and a panel that stopped at the first seam would read as one pane's menu
         * rather than as the terminal's own. It wears the terminal's dress — the leading corners are
         * the arc the terminal is already drawing on that edge, the trailing pair the same radius
         * capped for a tall narrow card — and it dims the rest of the area behind it rather than the
         * whole screen, so the dock and the status row stay lit and reachable.
         *
         * <p>Bare: the drawer carries its own material, and a plane-wide frost would put glass over
         * the dock as well.
         */
        @NonNull
        public static Placement terminalLeading() {
            return new Placement(null, true, false, false, true);
        }
    }

    /**
     * A one-line label typed from the key channel — the replacement for every {@code EditText} the
     * migrated prompts used to carry. Renders the draft with a caret, or the hint while empty.
     */
    public static final class TextField implements TextSink {

        /** Where the next keystroke lands. Shown on an empty field too, ahead of the hint. */
        private static final String CARET = "▏";
        /** The system's own cursor cadence, so this reads as a text cursor and not as a warning. */
        private static final long BLINK_MS = 500L;

        public interface OnChanged {
            void onChanged(@NonNull String value);
        }

        @NonNull private final TextView mView;
        @NonNull private final String mHint;
        @Nullable private final OnChanged mOnChanged;
        @Nullable private final Runnable mOnCommit;
        @NonNull private String mValue = "";
        /** Where the next keystroke lands, in chars; always on a code point boundary. */
        private int mCaret;
        /** The blink's phase. The glyph is always in the text; only its colour comes and goes. */
        private boolean mCaretVisible = true;
        /**
         * Its own handler rather than {@code View.postDelayed}: a view that is not attached to a
         * window queues those in its run queue instead of on a looper, and the field is built
         * before its card reaches the plane.
         */
        private final android.os.Handler mBlinkHandler =
            new android.os.Handler(android.os.Looper.getMainLooper());
        private final Runnable mBlink = new Runnable() {
            @Override public void run() {
                // The card is taken off the plane when the prompt closes, and a self-reposting
                // blink that outlived it would tick for the rest of the session.
                if (mView.getParent() == null) return;
                mCaretVisible = !mCaretVisible;
                render(false);
                mBlinkHandler.postDelayed(this, BLINK_MS);
            }
        };

        public TextField(@NonNull TextView view, @NonNull String hint,
                         @Nullable OnChanged onChanged) {
            this(view, hint, onChanged, null);
        }

        public TextField(@NonNull TextView view, @NonNull String hint,
                         @Nullable OnChanged onChanged, @Nullable Runnable onCommit) {
            mView = view;
            mHint = hint;
            mOnChanged = onChanged;
            mOnCommit = onCommit;
            restartBlink();
        }

        /**
         * Puts the caret back on and starts the phase again.
         *
         * <p>Called on every keystroke as well as on attach, which is what a text cursor does: it
         * stays solid while the user is typing and only blinks once they stop, so the blink never
         * hides the character just entered.
         */
        private void restartBlink() {
            mBlinkHandler.removeCallbacks(mBlink);
            mCaretVisible = true;
            render(false);
            // A cursor that blinks is an animation like any other; with animations turned off it
            // stays solid rather than ticking away in the corner of the eye.
            if (com.termux.app.ReducedMotion.isEnabled(mView.getContext())) return;
            mBlinkHandler.postDelayed(mBlink, BLINK_MS);
        }

        @NonNull
        public String value() {
            return mValue;
        }

        @Override
        public void onText(@NonNull String text) {
            if (text.isEmpty()) return;
            mValue = mValue.substring(0, mCaret) + text + mValue.substring(mCaret);
            mCaret += text.length();
            render(true);
            restartBlink();
        }

        @Override
        public void onBackspace() {
            if (mCaret == 0) return;
            // By code point, not by char: a name can carry an emoji, and halving a surrogate pair
            // would leave the field holding an unpaired one.
            int start = mValue.offsetByCodePoints(mCaret, -1);
            mValue = mValue.substring(0, start) + mValue.substring(mCaret);
            mCaret = start;
            render(true);
            restartBlink();
        }

        @Override
        public void onCursor(int delta) {
            int moved = mCaret;
            for (int i = Math.abs(delta); i > 0; i--) {
                if (delta < 0 ? moved == 0 : moved == mValue.length()) break;
                moved = mValue.offsetByCodePoints(moved, delta < 0 ? -1 : 1);
            }
            if (moved == mCaret) return;
            mCaret = moved;
            render(false);
            restartBlink();
        }

        @Override
        public boolean onCommit() {
            if (mOnCommit == null) return false;
            mOnCommit.run();
            return true;
        }

        /**
         * Draws the draft, its caret and — on an empty field — the hint behind the caret.
         *
         * <p>The caret glyph is in the text whatever the blink is doing, and only its colour is
         * turned on and off: dropping the character instead would shuffle everything left and right
         * twice a second, and on an empty field the hint would jump with it.
         */
        private void render(boolean notify) {
            mView.setAlpha(1f);
            int color = mView.getCurrentTextColor();
            int caretStart = mCaret;
            android.text.SpannableStringBuilder text =
                new android.text.SpannableStringBuilder(mValue).insert(caretStart, CARET);
            if (!mCaretVisible) {
                text.setSpan(new android.text.style.ForegroundColorSpan(
                        androidx.core.graphics.ColorUtils.setAlphaComponent(color, 0)),
                    caretStart, caretStart + CARET.length(),
                    android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            }
            if (mValue.isEmpty()) {
                // The hint follows the caret rather than replacing it: without one the prompt read
                // as a label, and nothing on screen said the keys would land here.
                int hintStart = text.length();
                text.append(mHint);
                text.setSpan(new android.text.style.ForegroundColorSpan(
                        androidx.core.graphics.ColorUtils.setAlphaComponent(color, 128)),
                    hintStart, text.length(), android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            }
            mView.setText(text);
            if (notify && mOnChanged != null) mOnChanged.onChanged(mValue);
        }
    }

    /** One card on the plane, with whatever the caller wants to be told when it goes away. */
    private static final class Sheet {
        @NonNull final View card;
        @Nullable final TextSink sink;
        @Nullable final Runnable onDismiss;
        /** True while this card hides the one under it; see {@link #show}'s {@code coverPrevious}. */
        final boolean coversPrevious;
        /** True for a card that asked for no backdrop; see {@link Placement#aboveDockBare()}. */
        final boolean bare;
        /** True for a card that rose from the terminal's foot, and has to sink back into it. */
        final boolean foot;
        /** True for a drawer on the terminal's leading edge; see {@link Placement#terminalLeading()}. */
        final boolean leading;
        /** A drawer's dimming of the terminal behind it, which leaves and arrives with it. */
        @Nullable final View scrim;

        Sheet(@NonNull View card, @Nullable TextSink sink, @Nullable Runnable onDismiss,
              boolean coversPrevious, boolean bare, boolean foot, boolean leading,
              @Nullable View scrim) {
            this.card = card;
            this.sink = sink;
            this.onDismiss = onDismiss;
            this.coversPrevious = coversPrevious;
            this.bare = bare;
            this.foot = foot;
            this.leading = leading;
            this.scrim = scrim;
        }
    }

    @NonNull private final Host mHost;
    @NonNull private final List<Sheet> mStack = new ArrayList<>();
    private final float mDensity;

    @Nullable private FrameLayout mPlane;
    @Nullable private FrameLayout mStackHost;
    /** Set by {@link #show} for the card it is about to build; read once by {@link #buildCard}. */
    @NonNull private Placement mPendingPlacement = Placement.centered();
    /** How much of the plane's bottom is inset away, so a layout pass that changes nothing no-ops. */
    private int mPlaneBottomInset;
    /** How far above its rest the Dock was last drawn ({@link #rideFoot}). */
    private float mFootUpPx;
    /** Foot cards on the plane, including one still sinking back into the terminal. */
    private int mFootCards;
    /** Drawers on the plane, including one still sliding back out of the terminal. */
    private int mLeadingCards;
    private final Rect mKeyboardBounds = new Rect();
    private final Rect mTerminalBounds = new Rect();
    private final Rect mSlideClip = new Rect();
    /** The terminal area in plane coordinates, recomputed rather than reallocated per pass. */
    private final Rect mAreaBounds = new Rect();
    private final int[] mPlaneOnScreen = new int[2];

    public TerminalSheetController(@NonNull Host host) {
        mHost = host;
        mDensity = host.context().getResources().getDisplayMetrics().density;
        mKeys = new FieldIntake(new Keys(), ClipboardText.forContext(host.context()));
    }

    @NonNull private final FieldIntake mKeys;

    /**
     * The edit keys on the top sheet (FieldKeys' rule). A sheet's text lives in its own view, out
     * of reach, so only paste acts; the other edits do nothing.
     */
    private final com.termux.app.terminal.inappkeyboard.FieldEditor.Field mSheetField =
        new com.termux.app.terminal.inappkeyboard.FieldEditor.Field() {
            @Nullable @Override public String fieldText() { return null; }
            @Override public void replaceFieldText(@NonNull String text) {}
            @Override public void insertFieldText(@NonNull String text) { text(text); }
        };

    public boolean isOpen() {
        return !mStack.isEmpty();
    }

    /** How many cards are stacked; what the stacking tests read. */
    public int depth() {
        return mStack.size();
    }

    /** A wrap-height sheet: prompts, confirmations and menus. */
    public boolean show(@NonNull CharSequence title, @NonNull View content) {
        return show(title, content, false, null, null);
    }

    /**
     * @param fillHeight true for content that lays itself out against a known height — the session
     *                   browser's weighted list is unmeasurable inside a wrapping card.
     * @return false when the plane is not in the layout yet, so a caller that subscribed something
     *         to the sheet's lifetime can unwind rather than leak it.
     */
    public boolean show(@NonNull CharSequence title, @NonNull View content, boolean fillHeight,
                        @Nullable TextSink sink, @Nullable Runnable onDismiss) {
        return show(title, content, fillHeight, sink, onDismiss, false);
    }

    /**
     * @param coverPrevious hides the card underneath while this one is up. A submenu replaces the
     *                      menu it came from — two translucent cards on top of each other read as
     *                      one card with both sets of rows bleeding through, and expose both to
     *                      accessibility. A confirmation over a picker passes false: seeing what
     *                      the confirmation is about is the point.
     */
    public boolean show(@NonNull CharSequence title, @NonNull View content, boolean fillHeight,
                        @Nullable TextSink sink, @Nullable Runnable onDismiss,
                        boolean coverPrevious) {
        return show(title, content, fillHeight, sink, onDismiss, coverPrevious,
            Placement.centered());
    }

    /**
     * @param anchor screen coordinates the card should appear at, or null for a centred card. An
     *               anchored card is compact: it wraps its rows, is capped at
     *               {@link #ANCHORED_MAX_WIDTH_DP}, and is clamped inside the plane, so a menu opens
     *               under the finger that asked for it instead of taking over the screen.
     */
    public boolean show(@NonNull CharSequence title, @NonNull View content, boolean fillHeight,
                        @Nullable TextSink sink, @Nullable Runnable onDismiss,
                        boolean coverPrevious, @NonNull Placement placement) {
        if (!bindViews()) return false;
        mPendingPlacement = placement;
        if (mStack.isEmpty()) mHost.yieldCompetingPlanes();
        boolean bare = placement.bare;
        View scrim = placement.leading ? buildScrim() : null;
        View card = buildCard(title, content, fillHeight);
        if (coverPrevious && !mStack.isEmpty())
            mStack.get(mStack.size() - 1).card.setVisibility(View.GONE);
        // Under the card, so the drawer is the one thing in the area the scrim does not dim.
        if (scrim != null) mStackHost.addView(scrim);
        com.termux.app.chrome.UnderGlass.whileAttached(card);
        mStackHost.addView(card);
        if (placement.foot) mFootCards++;
        if (placement.leading) mLeadingCards++;
        mStack.add(new Sheet(card, sink, onDismiss, coverPrevious, bare, placement.foot,
            placement.leading, scrim));
        mPlane.setVisibility(View.VISIBLE);
        applyBackdropMaterial();
        // Frozen while the card arrives (a Snapshot taken as it opens); animateIn retakes it once the
        // card has landed. The glass itself never moves.
        if (mBackdrop != null) mBackdrop.setMoving(true);
        // Only a sheet with somewhere for typing to land is worth summoning a keyboard for; a
        // confirmation is all buttons and would just push the terminal around. A drawer is a list
        // first and a field only once a row asks to be renamed, so it summons the keys itself
        // through requestTypingKeyboard() rather than pushing the terminal on every open.
        if (sink != null && !placement.leading) mHost.ensureInAppTypingKeyboard();
        mHost.setSheetInterceptorActive(true);
        applyPlaneInsets();
        animateIn(card, placement.foot, placement.leading);
        return true;
    }

    /** Pops the top sheet. The stacking rule in one line: back and an outside tap both land here. */
    public void dismiss() {
        if (mStack.isEmpty()) return;
        Sheet top = mStack.remove(mStack.size() - 1);
        animateOut(top.card, top.foot, top.leading, top.scrim);
        if (top.coversPrevious && !mStack.isEmpty())
            mStack.get(mStack.size() - 1).card.setVisibility(View.VISIBLE);
        if (top.onDismiss != null) top.onDismiss.run();
        if (mStack.isEmpty()) onEmptied();
        // A bare card leaving can uncover one that does want the backdrop, and the other way round.
        else applyBackdropMaterial();
    }

    /**
     * Closes one specific card, wherever it sits. On top it is {@link #dismiss()}; under another
     * card it is removed and the cards above stay open and showing. Its onDismiss runs once. Does
     * nothing when the card is not in the stack, so a caller holding a card that already closed
     * cannot take down another.
     *
     * @return whether the card was in the stack
     */
    public boolean dismiss(@Nullable View card) {
        if (card == null) return false;
        int index = -1;
        for (int i = 0; i < mStack.size(); i++) {
            if (mStack.get(i).card == card) { index = i; break; }
        }
        if (index < 0) return false;
        if (index == mStack.size() - 1) {
            dismiss();
            return true;
        }
        Sheet sheet = mStack.remove(index);
        animateOut(sheet.card, sheet.foot, sheet.leading, sheet.scrim);
        // A card is hidden only while the one above it covers it; recount without the removed one.
        for (int i = 0; i < mStack.size() - 1; i++)
            mStack.get(i).card.setVisibility(mStack.get(i + 1).coversPrevious ? View.GONE : View.VISIBLE);
        if (sheet.onDismiss != null) sheet.onDismiss.run();
        applyBackdropMaterial();
        return true;
    }

    /** Pops everything, for an action that has left the surfaces behind the stack meaningless. */
    public void dismissAll() {
        while (!mStack.isEmpty()) dismiss();
    }

    /** The plane for the Home exit while a sheet is up, else null. */
    @Nullable
    public View exitView() {
        return isOpen() ? mPlane : null;
    }

    /** Drops the plane without animating, for pause, configuration change and destroy. */
    public void dismissImmediately() {
        for (Sheet sheet : mStack) {
            if (mStackHost != null) {
                mStackHost.removeView(sheet.card);
                if (sheet.scrim != null) mStackHost.removeView(sheet.scrim);
            }
            if (sheet.onDismiss != null) sheet.onDismiss.run();
        }
        mStack.clear();
        mFootCards = 0;
        mLeadingCards = 0;
        applyPlaneInsets();
        onEmptied();
    }

    /**
     * Back aimed at the plane. Closes one card, never the whole stack: a confirmation opened over
     * the workspace picker has to give the picker back rather than dropping the user on the
     * terminal.
     */
    public boolean onBackPressed() {
        if (mStack.isEmpty()) return false;
        dismiss();
        return true;
    }

    private void onEmptied() {
        // The sheets' typing ended: the host lowers what they raised with the slot.
        mHost.setSheetInterceptorActive(false);
        if (mPlane != null) mPlane.setVisibility(View.INVISIBLE);
        if (mBackdrop != null) mBackdrop.close();
        // The plane is shut: no light lingers on a frost about to be dropped.
        if (mTouchLight != null) mTouchLight.reset();
        ImageView frost = mHost.findView(R.id.terminal_sheet_wallpaper_backdrop);
        if (frost != null) {
            // Drop the full-screen frost bitmap while shut; the next show() rebuilds it.
            frost.setImageDrawable(null);
            frost.setVisibility(View.GONE);
        }
    }

    private boolean bindViews() {
        if (mStackHost != null) return true;
        FrameLayout host = mHost.findView(R.id.terminal_sheet_host);
        FrameLayout stack = mHost.findView(R.id.terminal_sheet_stack);
        if (host == null || stack == null) return false;
        // The plane must never take focus itself; the whole point of it is that TerminalView keeps
        // the InputConnection while a sheet is up.
        host.setFocusable(false);
        host.setOnTouchListener((view, event) -> {
            switch (event.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    // Taps on the in-app keyboard are not "outside": the host covers the whole
                    // activity, keyboard included, and those keys are how the sheet is typed into.
                    // They must fall through unconsumed or the first keystroke closes the sheet.
                    return !mHost.isPointOnInAppKeyboard(event.getRawX(), event.getRawY());
                case MotionEvent.ACTION_UP:
                    // Dismissed on the finished tap, not on DOWN: a gesture-nav back swipe delivers
                    // its DOWN to the app before the system claims the gesture with ACTION_CANCEL,
                    // and dismissing on DOWN would turn every Back into two dismissals.
                    dismiss();
                    return true;
                default:
                    return true;
            }
        });
        mPlane = host;
        mStackHost = stack;
        // The plane lets its children out of their bounds, for a card's shadow; the glass is cut at its own edge, or
        // the frost, which keeps the plane's full height, goes on over the keyboard.
        View glass = mHost.findView(R.id.terminal_sheet_glass);
        if (glass != null) {
            glass.setOutlineProvider(android.view.ViewOutlineProvider.BOUNDS);
            glass.setClipToOutline(true);
        }
        // The keyboard lays out after the sheet asks for it, and it can also be raised or dropped
        // while a sheet is up, so the inset is recomputed on every pass rather than only on show().
        com.termux.app.window.LayoutWatch.follow(host, this::applyPlaneInsets);
        stack.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> placeFoot());
        applyPlaneInsets();
        return true;
    }

    /**
     * Where the plane's bottom edge stops, and whether it clips there.
     *
     * <p>Two reasons it cannot simply be the screen's bottom. The keyboard: the plane fills the
     * activity, keys included, and its glass is a frost over a live blur — with the keys behind it
     * the Save-workspace prompt asked for a name over a keyboard the user could not see. Touches
     * already fell through to those keys, so the keyboard was working the whole time; it was only
     * ever covered. And the terminal's foot: a panel that rises out of the terminal's bottom edge
     * has to be cut off by that edge, both while it rises and while it sinks back, or it slides
     * across the dock and the keyboard on its way in and out.
     *
     * <p>The terminal's edge is always the higher of the two, so a foot panel simply takes over the
     * inset while it is on the plane — and the card it clips is the same one the inset was cut for.
     */
    private void applyPlaneInsets() {
        if (mPlane == null || mStackHost == null) return;
        boolean foot = mFootCards > 0;
        // A foot panel is clipped by the plane's own edge, which is the terminal's; a drawer is
        // clipped so the width it travels is spent off the plane rather than across the dock.
        // Nothing else is clipped, because a card's shadow is drawn outside it.
        mStackHost.setClipChildren(foot || mLeadingCards > 0);
        // The terminal area moves under an open drawer — the keyboard rises, a split lands, the
        // dock lifts — and the drawer is laid out against that area rather than against the plane.
        if (mLeadingCards > 0) placeLeadingCards();
        if (foot) placeFootCards();
        int inset = foot ? terminalFootInsetPx() : keyboardInsetPx();
        // The frost is one pre-blurred frame of the wallpaper stretched over the whole plane, so
        // shortening its container would rescale it and slide the wallpaper out of register with
        // the real one behind — the seam that appeared across the keyboard's top edge. It keeps the
        // plane's full height whatever the glass around it is cut to, and is cropped by it.
        View frost = mHost.findView(R.id.terminal_sheet_wallpaper_backdrop);
        if (frost != null && frost.getLayoutParams() instanceof FrameLayout.LayoutParams) {
            FrameLayout.LayoutParams params = (FrameLayout.LayoutParams) frost.getLayoutParams();
            int height = inset > 0 ? mPlane.getHeight() : ViewGroup.LayoutParams.MATCH_PARENT;
            if (params.height != height || params.gravity != Gravity.TOP) {
                params.height = height;
                params.gravity = Gravity.TOP;
                frost.setLayoutParams(params);
            }
        }
        if (inset == mPlaneBottomInset) return;
        mPlaneBottomInset = inset;
        setBottomInset(mHost.findView(R.id.terminal_sheet_glass), inset);
        setBottomInset(mStackHost, inset);
        placeFoot();
    }

    /**
     * The Dock is drawn {@code upPx} above its rest, on Android's keyboard: a panel at the terminal's
     * foot stands on the Dock and moves with it.
     */
    public void rideFoot(float upPx) {
        mFootUpPx = upPx;
        placeFoot();
    }

    /** An inset is asked for as a pass ends and laid out in the next: the frame between is drawn at it too. */
    private void placeFoot() {
        if (mStackHost == null) return;
        int owed = mPlane == null || mStackHost.getHeight() <= 0 ? 0
            : mPlaneBottomInset - (mPlane.getHeight() - mStackHost.getBottom());
        float ty = mFootCards > 0 ? -mFootUpPx - owed : 0f;
        if (mStackHost.getTranslationY() != ty) mStackHost.setTranslationY(ty);
    }

    /**
     * Re-lays every open foot panel across the terminal as it is now: a Dock on the side can take
     * more or less room as the keyboard comes or goes.
     */
    private void placeFootCards() {
        for (Sheet sheet : mStack) {
            if (!sheet.foot) continue;
            ViewGroup.LayoutParams existing = sheet.card.getLayoutParams();
            if (!(existing instanceof FrameLayout.LayoutParams)) continue;
            FrameLayout.LayoutParams now = (FrameLayout.LayoutParams) existing;
            FrameLayout.LayoutParams wanted =
                terminalFootParams(now.height == ViewGroup.LayoutParams.MATCH_PARENT);
            if (now.width != wanted.width || now.leftMargin != wanted.leftMargin
                || now.topMargin != wanted.topMargin) sheet.card.setLayoutParams(wanted);
        }
    }

    /** Re-lays every open drawer against the terminal area as it is now. */
    private void placeLeadingCards() {
        for (Sheet sheet : mStack) {
            if (!sheet.leading) continue;
            applyLeadingParams(sheet.card, leadingBounds());
            if (sheet.scrim != null) applyScrimParams(sheet.scrim);
        }
    }

    /**
     * Summons the typing keyboard for a field that unfolded after its card opened — a drawer's
     * inline rename, which did not exist when the drawer arrived.
     */
    public void requestTypingKeyboard() {
        mHost.ensureInAppTypingKeyboard();
    }

    /** What the terminal is wearing, for content that has to match the card it is drawn on. */
    @NonNull
    public TerminalDress dress() {
        return TerminalDress.resolve(mHost.context(), mHost.terminalDressSource());
    }

    /** True when the layout runs right to left, which is the only thing "leading" depends on. */
    private boolean isRtl() {
        return mHost.context().getResources().getConfiguration().getLayoutDirection()
            == View.LAYOUT_DIRECTION_RTL;
    }

    /**
     * The terminal area in plane coordinates — everything the terminal owns, across every pane —
     * falling back to the whole plane before there is a terminal laid out.
     */
    private void terminalAreaInPlane(@NonNull Rect out) {
        int planeWidth = mStackHost == null ? 0 : mStackHost.getWidth();
        int planeHeight = mStackHost == null ? 0 : mStackHost.getHeight();
        if (mStackHost == null || !mHost.terminalFrameOnScreen(mTerminalBounds)
            || mTerminalBounds.width() <= 0) {
            out.set(0, 0, planeWidth, planeHeight);
            return;
        }
        mStackHost.getLocationOnScreen(mPlaneOnScreen);
        out.set(mTerminalBounds.left - mPlaneOnScreen[0], mTerminalBounds.top - mPlaneOnScreen[1],
            mTerminalBounds.right - mPlaneOnScreen[0], mTerminalBounds.bottom - mPlaneOnScreen[1]);
    }

    /** The drawer's own rectangle: the leading slice of that area. */
    @NonNull
    private TerminalDrawerMetrics.Bounds leadingBounds() {
        terminalAreaInPlane(mAreaBounds);
        return TerminalDrawerMetrics.place(mAreaBounds.left, mAreaBounds.top, mAreaBounds.width(),
            mAreaBounds.height(), isRtl(), mDensity,
            mHost.context().getResources().getConfiguration().fontScale);
    }

    /** How much of the plane's bottom the in-app keyboard is taking. */
    private int keyboardInsetPx() {
        if (mPlane == null || mPlane.getHeight() <= 0
            || !mHost.inAppKeyboardBoundsOnScreen(mKeyboardBounds)) return 0;
        mPlane.getLocationOnScreen(mPlaneOnScreen);
        return clampInset(mPlaneOnScreen[1] + mPlane.getHeight() - mKeyboardBounds.top);
    }

    /** The same, measured to the terminal's own bottom edge. Falls back to the keys. */
    private int terminalFootInsetPx() {
        if (mPlane == null || mPlane.getHeight() <= 0
            || !mHost.terminalFrameOnScreen(mTerminalBounds)) return keyboardInsetPx();
        mPlane.getLocationOnScreen(mPlaneOnScreen);
        return clampInset(mPlaneOnScreen[1] + mPlane.getHeight() - mTerminalBounds.bottom);
    }

    /** A card still needs somewhere to be, whatever is claiming the bottom of the screen. */
    private int clampInset(int inset) {
        if (mPlane == null) return 0;
        return Math.max(0, Math.min(inset,
            Math.max(0, mPlane.getHeight() - dp(MIN_CARD_SPACE_DP))));
    }

    private static void setBottomInset(@Nullable View view, int inset) {
        if (view == null || !(view.getLayoutParams() instanceof ViewGroup.MarginLayoutParams)) return;
        ViewGroup.MarginLayoutParams params = (ViewGroup.MarginLayoutParams) view.getLayoutParams();
        if (params.bottomMargin == inset) return;
        params.bottomMargin = inset;
        view.setLayoutParams(params);
    }

    /**
     * Picks the glass backdrop for this open: over the system wallpaper a pre-blurred wallpaper
     * frost (a recording there holds no wallpaper and renders grey mud, and below Android 12 nothing
     * can be recorded), otherwise the layered glass every surface wears
     * ({@link com.termux.app.chrome.PanelBackdrop}).
     */
    private void applyBackdropMaterial() {
        ImageView frost = mHost.findView(R.id.terminal_sheet_wallpaper_backdrop);
        View blur = mHost.findView(R.id.terminal_sheet_blur);
        if (mBackdrop == null && blur instanceof ImageView) {
            mBackdrop = new com.termux.app.chrome.PanelBackdrop((ImageView) blur, blur);
        }
        if (allBare()) {
            // Every open card asked for no backdrop, so the plane draws nothing of its own and what
            // is behind it — the transcript a search is searching — stays exactly as it was.
            if (frost != null) {
                frost.setImageDrawable(null);
                frost.setVisibility(View.GONE);
            }
            if (blur != null) blur.setVisibility(View.GONE);
            if (mBackdrop != null) mBackdrop.close();
            return;
        }
        boolean frosted = frost != null && mHost.applyWallpaperFrost(frost);
        if (blur == null) return;
        if (!frosted) blur.setVisibility(View.VISIBLE);
        // A sheet stacked on a sheet keeps the picture the plane already has.
        // Not Live: the entry stays, so a policy event that grants Live puts the layers up; the
        // surface draws nothing over the stored frame until then.
        if (!frosted && mBackdrop != null) {
            if (!mBackdrop.isOpen()) {
                mBackdrop.open(com.termux.shared.view.ViewUtils.dpToPx(blur.getContext(),
                    Math.max(0, mHost.glassBlurDp())));
            }
        } else {
            if (mBackdrop != null) mBackdrop.close();
            blur.setVisibility(View.GONE);
        }
    }

    /** True when nothing on the plane wants a backdrop; one card that does brings it back. */
    private boolean allBare() {
        if (mStack.isEmpty()) return false;
        for (Sheet sheet : mStack) {
            if (!sheet.bare) return false;
        }
        return true;
    }

    @NonNull
    private View buildCard(@NonNull CharSequence title, @NonNull View content,
                           boolean fillHeight) {
        Context context = mStackHost.getContext();
        boolean rtl = isRtl();
        LinearLayout card = mPendingPlacement.leading
            ? new SwipeAwayCard(context, rtl, this::dismiss) : new LinearLayout(context);
        card.setOrientation(LinearLayout.VERTICAL);
        if (mPendingPlacement.leading) {
            applyLeadingDress(card, rtl);
            card.addOnLayoutChangeListener((view, l, t, r, b, ol, ot, or, ob) -> {
                if (r - l != or - ol || b - t != ob - ot) applyLeadingDress(card, rtl);
            });
            int padH = dp(DRAWER_SIDE_PADDING_DP);
            int padV = dp(DRAWER_VERTICAL_PADDING_DP);
            card.setPadding(padH, padV, padH, padV);
        } else if (mPendingPlacement.foot) {
            // The keybind hints' dress, the other way up: this panel sits in the terminal's bottom
            // corners, so it takes the terminal's radius there and its own where it leaves the edge.
            applyFootDress(card);
            card.addOnLayoutChangeListener((view, l, t, r, b, ol, ot, or, ob) -> {
                if (b - t != ob - ot) applyFootDress(card);
            });
            int padH = dp(FOOT_SIDE_PADDING_DP);
            int padV = dp(FOOT_PADDING_DP);
            card.setPadding(padH, padV, padH, padV);
        } else if (mPendingPlacement.strip) {
            // A strip is one row of actions on a flat opaque surface: the glass sheet material and
            // the page padding would both spend more screen than the strip's content does.
            card.setBackground(buildStripSurface(context));
            // Separation comes from the shadow, not a border: the pill background provides the
            // rounded outline the shadow is cast from.
            card.setElevation(dp(STRIP_ELEVATION_DP));
            int pad = dp(STRIP_PADDING_DP);
            card.setPadding(pad, pad, pad, pad);
        } else {
            card.setBackground(mHost.sheetSurface());
            int padding = dp(CARD_PADDING_DP);
            card.setPadding(padding, padding, padding, padding);
        }
        // A card swallows the taps that land on it, so the host's listener only ever sees the ones
        // that fell outside every sheet.
        card.setClickable(true);
        // Nothing inside a sheet may become the focused view. Rows and buttons still work — a click
        // needs no focus — but no descendant can ever raise an InputConnection of its own.
        card.setDescendantFocusability(ViewGroup.FOCUS_BLOCK_DESCENDANTS);
        card.setFocusable(false);

        // An empty title means the card carries no heading at all: the long-press menu is read as a
        // list of actions, and a word above it ("Terminal") only spends a row saying where you
        // already are. Prompts and confirmations still title themselves.
        if (title.length() > 0) addHeading(card, context, title);
        // Only the centred card is glass a finger presses into: its rows and buttons take the
        // motion's press feedback (none under classic). The placements are read before finishCard
        // resets them.
        boolean centred = !mPendingPlacement.leading && !mPendingPlacement.foot
            && !mPendingPlacement.strip && mPendingPlacement.anchor == null;
        View built = finishCard(card, content, fillHeight);
        if (centred) {
            // The rows also light the plane's frost under the finger (Fancier Glass only; the
            // frost's program draws it). The frost is the plane-wide wallpaper ImageView behind
            // every card, so the finger's position is carried into its coordinates.
            ImageView frost = mHost.findView(R.id.terminal_sheet_wallpaper_backdrop);
            if (frost != null) {
                com.termux.app.chrome.GlassPress.attachClickables(card, mHost::glassMotion,
                    touchLight(frost), frost);
            } else {
                com.termux.app.chrome.GlassPress.attachClickables(card, mHost::glassMotion);
            }
        }
        return built;
    }

    /** The plane's one touch light, onto {@code frost}'s shared frame. */
    @NonNull
    private com.termux.app.chrome.GlassTouchLight touchLight(@NonNull ImageView frost) {
        if (mTouchLight == null) {
            mTouchLight = new com.termux.app.chrome.GlassTouchLight(frost.getContext(),
                com.termux.app.chrome.GlassTouchLight.frostSink(frost),
                mHost::glassTouchLightAllowed);
        }
        return mTouchLight;
    }

    /** The strip's flat material: an opaque borderless pill, no glass and no blur. */
    @NonNull
    private android.graphics.drawable.Drawable buildStripSurface(@NonNull Context context) {
        android.graphics.drawable.GradientDrawable surface =
            new android.graphics.drawable.GradientDrawable();
        surface.setColor(com.google.android.material.color.MaterialColors.getColor(context,
            com.google.android.material.R.attr.colorSurfaceContainerHigh,
            com.google.android.material.color.MaterialColors.getColor(context,
                com.termux.shared.R.attr.termuxColorSurfacePanelHigh,
                androidx.core.content.ContextCompat.getColor(context,
                    R.color.termux_surface_panel_high))));
        surface.setCornerRadius(dp(STRIP_CORNER_RADIUS_DP));
        return surface;
    }

    private void addHeading(@NonNull LinearLayout card, @NonNull Context context,
                            @NonNull CharSequence title) {
        TextView heading = new TextView(context);
        heading.setText(title);
        heading.setTextSize(TerminalSheetViews.HEADING_TEXT_SIZE_SP);
        heading.setSingleLine(true);
        heading.setEllipsize(android.text.TextUtils.TruncateAt.MIDDLE);
        heading.setTypeface(null, android.graphics.Typeface.BOLD);
        LinearLayout.LayoutParams headingParams = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        headingParams.bottomMargin = dp(6f);
        card.addView(heading, headingParams);
    }

    @NonNull
    private View finishCard(@NonNull LinearLayout card, @NonNull View content, boolean fillHeight) {

        card.addView(content, new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            fillHeight ? 0 : ViewGroup.LayoutParams.WRAP_CONTENT,
            fillHeight ? 1f : 0f));

        Placement placement = mPendingPlacement;
        mPendingPlacement = Placement.centered();
        if (placement.leading) {
            applyLeadingParams(card, leadingBounds());
            return card;
        }
        if (placement.foot) {
            card.setLayoutParams(terminalFootParams(fillHeight));
            return card;
        }
        if (placement.anchor != null) {
            card.setLayoutParams(anchoredParams(card, placement));
            return card;
        }
        FrameLayout.LayoutParams params = new FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            fillHeight ? ViewGroup.LayoutParams.MATCH_PARENT : ViewGroup.LayoutParams.WRAP_CONTENT,
            Gravity.CENTER);
        params.leftMargin = dp(SIDE_INSET_DP);
        params.rightMargin = dp(SIDE_INSET_DP);
        params.topMargin = dp(VERTICAL_INSET_DP);
        params.bottomMargin = dp(VERTICAL_INSET_DP);
        card.setLayoutParams(params);
        return card;
    }

    /**
     * The drawer's material: the terminal's own fill and hairline, its radius on the leading edge it
     * sits on, and that radius capped on the trailing pair — a drawer is tall and narrow, and an
     * uncapped corner there would bow the free edge into a lozenge.
     */
    private void applyLeadingDress(@NonNull View card, boolean rtl) {
        TerminalDress dress = dress();
        float leading = dress.terminalRadiusPx;
        float trailing = TerminalDrawerMetrics.trailingRadiusPx(leading,
            card.getWidth(), card.getHeight());
        android.graphics.drawable.GradientDrawable shape =
            new android.graphics.drawable.GradientDrawable();
        shape.setColor(dress.fillColor);
        shape.setStroke(Math.round(dress.strokeWidthPx), dress.strokeColor);
        shape.setCornerRadii(TerminalDrawerMetrics.cornerRadii(leading, trailing, rtl));
        card.setBackground(shape);
    }

    /**
     * The dimming behind a drawer, over the terminal area and nothing else.
     *
     * <p>A full-screen scrim would put the dock, the status row and the keys behind glass as well,
     * and none of them is what the drawer is covering. Tapping it closes, like tapping anywhere
     * else outside the card does.
     *
     * <p>It wears the terminal's own corners: a square scrim over a rounded frame darkens the
     * wallpaper in the four notches outside the frame's arcs, so its corners poke past the outline.
     * The radius is set with the bounds in {@link #applyScrimParams}, which runs again whenever the
     * area moves.
     */
    @NonNull
    private View buildScrim() {
        View scrim = new View(mStackHost.getContext());
        android.graphics.drawable.GradientDrawable shape =
            new android.graphics.drawable.GradientDrawable();
        shape.setColor(androidx.core.graphics.ColorUtils.setAlphaComponent(
            android.graphics.Color.BLACK, Math.round(mHost.glassMotion().backdropDim * 255f)));
        scrim.setBackground(shape);
        scrim.setClickable(true);
        scrim.setOnClickListener(view -> dismiss());
        applyScrimParams(scrim);
        return scrim;
    }

    /**
     * The whole area, drawer included: the card is opaque and drawn over it, and cutting the scrim
     * to the strip beside the drawer would leave a seam travelling with the card.
     */
    private void applyScrimParams(@NonNull View scrim) {
        terminalAreaInPlane(mAreaBounds);
        setFrameBounds(scrim, mAreaBounds.left, mAreaBounds.top,
            mAreaBounds.width(), mAreaBounds.height());
        if (scrim.getBackground() instanceof android.graphics.drawable.GradientDrawable) {
            android.graphics.drawable.GradientDrawable shape =
                (android.graphics.drawable.GradientDrawable) scrim.getBackground();
            float radius = TerminalDrawerMetrics.scrimRadiusPx(mHost.terminalCornerRadiusPx(),
                mAreaBounds.width(), mAreaBounds.height());
            // Compared first: this runs from the plane's layout listener, and a redundant set
            // would invalidate the scrim on every pass.
            if (shape.getCornerRadius() != radius) shape.setCornerRadius(radius);
        }
    }

    private void applyLeadingParams(@NonNull View card,
                                    @NonNull TerminalDrawerMetrics.Bounds bounds) {
        setFrameBounds(card, bounds.leftMargin, bounds.topMargin, bounds.width, bounds.height);
    }

    /**
     * Positions a plane child absolutely, and only when something actually moved.
     *
     * <p>The check is not an optimisation. Every drawer is re-placed from the plane's own layout
     * listener, and {@code setLayoutParams} asks for another layout — so writing the same numbers
     * back unconditionally would lay the plane out again on every frame for as long as the drawer
     * was open.
     *
     * <p>Absolute {@code LEFT}, not {@code START}: the plane follows the locale's direction so the
     * cards' contents mirror, and a {@code START} child of a right-to-left frame is placed from
     * the right edge with its left margin ignored.
     */
    private static void setFrameBounds(@NonNull View view, int left, int top, int width,
                                       int height) {
        ViewGroup.LayoutParams existing = view.getLayoutParams();
        FrameLayout.LayoutParams params = existing instanceof FrameLayout.LayoutParams
            ? (FrameLayout.LayoutParams) existing
            : new FrameLayout.LayoutParams(width, height);
        if (existing == params && params.leftMargin == left && params.topMargin == top
            && params.width == width && params.height == height
            && params.gravity == (Gravity.TOP | Gravity.LEFT)) return;
        params.width = width;
        params.height = height;
        params.leftMargin = left;
        params.topMargin = top;
        params.gravity = Gravity.TOP | Gravity.LEFT;
        view.setLayoutParams(params);
    }

    private void applyFootDress(@NonNull View card) {
        Context context = card.getContext();
        float radius = mHost.terminalCornerRadiusPx();
        card.setBackground(TerminalHintSurface.footBackground(context, radius,
            TerminalHintSurface.freeCornerRadiusPx(context, radius, card.getHeight())));
    }

    /**
     * Places a panel across the terminal's foot, inside its frame.
     *
     * <p>Bottom gravity with no bottom margin puts it on the plane's own bottom edge, which
     * {@link #applyPlaneInsets()} has already moved to the terminal's; the top margin is the rest of
     * the terminal, and it is what stops a long list rather than where the panel sits — a
     * wrap-height child of a {@code FrameLayout} measures against the parent less its margins, so
     * that margin is how the terminal's ceiling reaches the list inside.
     *
     * @param fillHeight the browser's weighted list, which has no height of its own to wrap: the
     *     panel takes the whole terminal so the list has a measured frame to divide.
     */
    @NonNull
    private FrameLayout.LayoutParams terminalFootParams(boolean fillHeight) {
        int planeWidth = mPlane.getWidth();
        Rect terminal = new Rect();
        int[] planeOnScreen = new int[2];
        // The plane's own, which stays put while the panels ride on the Dock.
        mPlane.getLocationOnScreen(planeOnScreen);
        boolean haveTerminal = mHost.terminalFrameOnScreen(terminal) && terminal.width() > 0;

        int inset = dp(SIDE_INSET_DP);
        int width = haveTerminal ? terminal.width() : Math.max(0, planeWidth - 2 * inset);
        if (planeWidth > 0) width = Math.min(width, planeWidth);
        int left = haveTerminal ? terminal.left - planeOnScreen[0] : inset;
        if (planeWidth > 0) left = Math.max(0, Math.min(left, Math.max(0, planeWidth - width)));
        int top = haveTerminal ? terminal.top - planeOnScreen[1] : inset;

        FrameLayout.LayoutParams params = new FrameLayout.LayoutParams(width,
            fillHeight ? ViewGroup.LayoutParams.MATCH_PARENT : ViewGroup.LayoutParams.WRAP_CONTENT,
            Gravity.BOTTOM | Gravity.LEFT);
        params.leftMargin = left;
        params.topMargin = Math.max(0, top);
        return params;
    }

    /**
     * Places a compact card at the touch point.
     *
     * <p>The card measures itself once against the plane so it can be clamped by its real size: a
     * menu opened near the bottom edge has to move up by its own height, and one opened near the
     * right edge by its own width, or the rows the user came for end up off screen. Both margins are
     * absolute, so nothing here depends on the plane's own gravity.
     */
    @NonNull
    private FrameLayout.LayoutParams anchoredParams(@NonNull View card,
                                                    @NonNull Placement placement) {
        PointF anchor = placement.anchor;
        int planeWidth = mStackHost.getWidth();
        int planeHeight = mStackHost.getHeight();
        int maxWidth = Math.min(dp(placement.strip ? STRIP_MAX_WIDTH_DP : ANCHORED_MAX_WIDTH_DP),
            Math.max(dp(160f), planeWidth - 2 * dp(SIDE_INSET_DP)));
        card.measure(
            View.MeasureSpec.makeMeasureSpec(maxWidth, View.MeasureSpec.AT_MOST),
            View.MeasureSpec.makeMeasureSpec(Math.max(0, planeHeight - 2 * dp(SIDE_INSET_DP)),
                View.MeasureSpec.AT_MOST));
        // A strip is exactly its actions wide; the menu minimum would pad it with dead surface.
        int minWidth = placement.strip ? dp(48f) : dp(160f);
        int width = Math.min(maxWidth, Math.max(card.getMeasuredWidth(), minWidth));
        int height = card.getMeasuredHeight();

        int[] planeOnScreen = new int[2];
        mStackHost.getLocationOnScreen(planeOnScreen);
        int inset = dp(SIDE_INSET_DP);
        int left = Math.round(anchor.x) - planeOnScreen[0] - width / 2;
        // A strip hangs from its anchor rather than growing down from it, so the tapped line —
        // the thing the strip is about — stays visible below it.
        int top = Math.round(anchor.y) - planeOnScreen[1] - (placement.strip ? height : 0);
        if (planeWidth > 0)
            left = Math.max(inset, Math.min(left, planeWidth - width - inset));
        if (planeHeight > 0 && height > 0)
            top = Math.max(inset, Math.min(top, planeHeight - height - inset));

        FrameLayout.LayoutParams params = new FrameLayout.LayoutParams(width,
            ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP | Gravity.LEFT);
        params.leftMargin = Math.max(0, left);
        params.topMargin = Math.max(0, top);
        return params;
    }

    private void animateIn(@NonNull View card, boolean foot, boolean leading) {
        card.animate().cancel();
        if (mHost.isReducedMotionEnabled()) {
            card.setAlpha(1f);
            card.setScaleX(1f);
            card.setScaleY(1f);
            card.setTranslationY(0f);
            card.setTranslationX(0f);
            restLiveBlur();
            return;
        }
        if (leading) {
            // Travel is the card's own width, which is only known once it has been laid out, so
            // the drawer waits a frame rather than guessing at it.
            card.setAlpha(1f);
            com.termux.app.window.FirstLayout.beforeNextDraw(card, () -> {
                card.setTranslationX(TerminalDrawerMetrics.enterTranslationX(
                    card.getWidth(), isRtl()));
                clipSlidingDrawer(card);
                card.animate().translationX(0f).setDuration(DRAWER_ENTER_DURATION_MS)
                    .setInterpolator(EMPHASIZED_DECELERATE)
                    .setUpdateListener(animation -> clipSlidingDrawer(card))
                    .withEndAction(() -> {
                        card.animate().setUpdateListener(null);
                        card.setClipBounds(null);
                        restLiveBlur();
                    })
                    .start();
            });
            return;
        }
        if (foot) {
            // A foot panel peeks out of the terminal's bottom edge, so it rises rather than
            // appears: the travel is its own height, which is only known once it has been laid out.
            card.setAlpha(0f);
            com.termux.app.window.FirstLayout.beforeNextDraw(card, () -> {
                card.setAlpha(1f);
                card.setTranslationY(card.getHeight());
                card.animate().translationY(0f).setDuration(ENTER_DURATION_MS)
                    .setInterpolator(new PathInterpolator(0.2f, 0.8f, 0.2f, 1f))
                    .withEndAction(this::restLiveBlur)
                    .start();
            });
            return;
        }
        com.termux.app.chrome.GlassMotionPlayer.enter(card, mHost.glassMotion(),
            this::restLiveBlur);
    }

    /** The card has landed: the picture of what is behind the plane is retaken once and rests. */
    private void restLiveBlur() {
        if (mBackdrop != null && !mStack.isEmpty()) mBackdrop.setMoving(false);
    }

    private void animateOut(@NonNull View card, boolean foot, boolean leading,
                            @Nullable View scrim) {
        FrameLayout stack = mStackHost;
        if (stack == null) return;
        card.animate().cancel();
        if (mHost.isReducedMotionEnabled()) {
            stack.removeView(card);
            if (scrim != null) stack.removeView(scrim);
            onCardRemoved(foot, leading);
            return;
        }
        if (leading) {
            if (scrim != null) {
                scrim.animate().cancel();
                scrim.animate().alpha(0f).setDuration(DRAWER_EXIT_DURATION_MS)
                    .withEndAction(() -> stack.removeView(scrim)).start();
            }
            card.animate()
                .translationX(TerminalDrawerMetrics.enterTranslationX(card.getWidth(), isRtl()))
                .setDuration(DRAWER_EXIT_DURATION_MS)
                .setInterpolator(EMPHASIZED_DECELERATE)
                .setUpdateListener(animation -> clipSlidingDrawer(card))
                .withEndAction(() -> {
                    card.animate().setUpdateListener(null);
                    stack.removeView(card);
                    onCardRemoved(false, true);
                })
                .start();
            return;
        }
        if (foot) {
            // The plane keeps its foot inset until the panel has finished sinking: that inset is
            // the terminal's bottom edge, and it is what cuts the panel off as it goes.
            card.animate().translationY(card.getHeight()).setDuration(EXIT_DURATION_MS)
                .withEndAction(() -> {
                    stack.removeView(card);
                    onCardRemoved(true, false);
                })
                .start();
            return;
        }
        com.termux.app.chrome.GlassMotionPlayer.exit(card, mHost.glassMotion(),
            () -> stack.removeView(card));
    }

    /**
     * Cuts a sliding drawer off at the terminal's leading edge rather than the screen's.
     *
     * <p>The plane clips at its own bounds, which with a side gap set are wider than the terminal,
     * so an unclipped drawer would surface in the gap and slide the rest of the way in. Clip bounds
     * travel with the view, so this runs on every frame of the slide; see
     * {@link TerminalDrawerMetrics#slideClip}.
     */
    private void clipSlidingDrawer(@NonNull View card) {
        boolean clipped = TerminalDrawerMetrics.slideClip(card.getWidth(), card.getHeight(),
            card.getTranslationX(), isRtl(), mSlideClip);
        card.setClipBounds(clipped ? mSlideClip : null);
    }

    /** A card has actually left the plane, so the insets it was holding can be given back. */
    private void onCardRemoved(boolean foot, boolean leading) {
        if (foot && mFootCards > 0) mFootCards--;
        if (leading && mLeadingCards > 0) mLeadingCards--;
        applyPlaneInsets();
    }

    // ------------------------------------------------------------------ input

    /**
     * The in-app keyboard. Every branch returns true while a sheet is up: the plane is modal, so
     * nothing typed at it may reach the shell behind it.
     */
    @Override
    public boolean interceptKeyValue(@NonNull KeyValue value, boolean ctrl, boolean alt,
                                     boolean shift) {
        return mKeys.interceptKeyValue(value, ctrl, alt, shift);
    }

    /** Hardware and external-keyboard strokes, claimed before the terminal writes them. */
    public boolean handleHardwareKey(int keyCode, @NonNull KeyEvent event) {
        return mKeys.handleKeyDown(keyCode, event);
    }

    /**
     * Text committed by a system IME. Third-party keyboards send no key events at all for ordinary
     * characters, so without this a sheet looks dead on most people's keyboards.
     */
    public boolean handleSoftKeyboardCodePoint(int codePoint, boolean ctrlDown) {
        return mKeys.handleCodePoint(codePoint, ctrlDown);
    }

    /** The keys aimed at the top sheet. While a sheet is up the plane is modal: all are spent. */
    private final class Keys implements FieldIntake.Editor {
        @Override public boolean isActive() { return !mStack.isEmpty(); }

        @Nullable
        @Override
        public com.termux.app.terminal.inappkeyboard.FieldEditor.Field editableField() {
            return mSheetField;
        }

        @Override public void onText(@NonNull String text, boolean ctrl, boolean alt) { text(text); }
        @Override public void onBackspace() { backspace(); }
        @Override public void onCommit() { commit(); }
        @Override public void onCursor(int delta) { cursor(delta); }
        @Override public void onLine(int delta) { arrow(delta); }
        @Override public boolean onKeyCode(int keyCode) { return handleKeyCode(keyCode); }
    }

    private boolean handleKeyCode(int keyCode) {
        switch (keyCode) {
            case KeyEvent.KEYCODE_DPAD_UP: return arrow(-1);
            case KeyEvent.KEYCODE_DPAD_DOWN: return arrow(1);
            case KeyEvent.KEYCODE_PAGE_UP: return arrow(-PAGE_ARROW_ROWS);
            case KeyEvent.KEYCODE_PAGE_DOWN: return arrow(PAGE_ARROW_ROWS);
            case KeyEvent.KEYCODE_DPAD_LEFT: cursor(-1); return true;
            case KeyEvent.KEYCODE_DPAD_RIGHT: cursor(1); return true;
            case KeyEvent.KEYCODE_DEL: backspace(); return true;
            case KeyEvent.KEYCODE_ENTER:
            case KeyEvent.KEYCODE_NUMPAD_ENTER: commit(); return true;
            case KeyEvent.KEYCODE_ESCAPE:
            case KeyEvent.KEYCODE_BACK: dismiss(); return true;
            default: return false;
        }
    }

    private void text(@NonNull String value) {
        TextSink sink = topSink();
        if (sink != null) sink.onText(value);
    }

    private void backspace() {
        TextSink sink = topSink();
        if (sink != null) sink.onBackspace();
    }

    private void cursor(int delta) {
        TextSink sink = topSink();
        if (sink != null) sink.onCursor(delta);
    }

    /**
     * An arrow aimed at the top sheet. Unclaimed arrows return false so they keep falling through
     * {@link #handleKeyCode}'s other cases rather than being silently eaten by a sheet that has no
     * list to walk — but the caller still swallows them, because the plane is modal.
     */
    private boolean arrow(int delta) {
        TextSink sink = topSink();
        return sink != null && sink.onArrow(delta);
    }

    /** ⏎ a sheet does not claim is spent on nothing; it must never fall through to the shell. */
    private void commit() {
        TextSink sink = topSink();
        if (sink != null) sink.onCommit();
    }

    @Nullable
    private TextSink topSink() {
        return mStack.isEmpty() ? null : mStack.get(mStack.size() - 1).sink;
    }

    /** The card a keystroke or an outside tap is currently aimed at. */
    @Nullable
    public View topCard() {
        return mStack.isEmpty() ? null : mStack.get(mStack.size() - 1).card;
    }

    private int dp(float value) {
        return Math.round(value * mDensity);
    }

    /**
     * A drawer that a drag toward the leading edge sends back where it came from.
     *
     * <p>Intercepted rather than listened for, because the drawer is a list: without the intercept
     * the rows would claim the gesture and the only way out would be the scrim. A drag has to be
     * more horizontal than vertical to count, so scrolling the list never closes it.
     */
    private static final class SwipeAwayCard extends LinearLayout {
        private final boolean mRtl;
        @NonNull private final Runnable mOnSwipedAway;
        private final int mSlop;
        private float mDownX;
        private float mDownY;

        SwipeAwayCard(@NonNull Context context, boolean rtl, @NonNull Runnable onSwipedAway) {
            super(context);
            mRtl = rtl;
            mOnSwipedAway = onSwipedAway;
            mSlop = android.view.ViewConfiguration.get(context).getScaledTouchSlop();
        }

        /** How far this gesture has travelled toward the edge the drawer came out of. */
        private float towardLeadingEdge(@NonNull MotionEvent event) {
            float dx = event.getX() - mDownX;
            return mRtl ? dx : -dx;
        }

        @Override
        public boolean onInterceptTouchEvent(MotionEvent event) {
            switch (event.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    mDownX = event.getX();
                    mDownY = event.getY();
                    break;
                case MotionEvent.ACTION_MOVE:
                    if (towardLeadingEdge(event) > mSlop
                        && towardLeadingEdge(event) > Math.abs(event.getY() - mDownY)) return true;
                    break;
                default:
                    break;
            }
            return super.onInterceptTouchEvent(event);
        }

        @Override
        public boolean onTouchEvent(MotionEvent event) {
            if (event.getActionMasked() == MotionEvent.ACTION_MOVE
                && towardLeadingEdge(event) > mSlop) {
                mOnSwipedAway.run();
                return true;
            }
            // A card swallows every touch that lands on it, or the plane's own listener would read
            // it as a tap outside and close.
            return true;
        }
    }

    /**
     * Corner radius of a sheet card, so the activity's glass builder and the plane agree: Global's
     * Corners, as the drawer and the palette wear them.
     */
    public static float cornerRadiusDp(@Nullable com.termux.shared.termux.settings.preferences.TermuxAppSharedPreferences preferences) {
        return com.termux.app.chrome.SheetLook.sheets(preferences).cornersDp;
    }
}
