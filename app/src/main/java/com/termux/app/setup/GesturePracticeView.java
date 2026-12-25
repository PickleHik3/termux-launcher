package com.termux.app.setup;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.DrawableRes;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.StringRes;
import androidx.core.graphics.ColorUtils;

import com.google.android.material.button.MaterialButton;
import com.termux.R;
import com.termux.app.ReducedMotion;
import com.termux.app.controlbar.ControlBarTool;
import com.termux.app.controlbar.ControlBarToolOrder;
import com.termux.app.controlbar.DockActionFace;
import com.termux.app.controlbar.DockSwipePolicy;
import com.termux.app.controlbar.JoystickSteps;
import com.termux.app.controlbar.dock.DockAct;
import com.termux.app.setup.GesturePractice.Exercise;
import com.termux.app.setup.GesturePractice.Move;
import com.termux.app.setup.GesturePractice.Place;
import com.termux.app.terminal.TerminalKeyBindingResolver;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * The practice launcher in the Getting around step: a drawn page over a Dock and keys of the size
 * the real ones have. {@link GesturePractice} says what each touch does; nothing here opens an
 * app, a shell or a window.
 */
@SuppressLint("ViewConstructor")
final class GesturePracticeView extends LinearLayout {

    private static final int SCENE_DP = 190;
    private static final int DOCK_DP = 60;
    private static final int KEY_DP = 48;
    private static final long TRACE_MS = 520L;
    /** The swipe up-right on Ctrl has to go this far each way, as a corner swipe does. */
    private static final float CORNER_DP = 12f;

    @NonNull private final GesturePractice mPractice;
    @NonNull private final String mPaneKey;
    @NonNull private final TextView mCount;
    @NonNull private final TextView mTitle;
    @NonNull private final TextView mHelp;
    @NonNull private final FrameLayout mSurface;
    @NonNull private final FrameLayout mScene;
    @NonNull private final DockView mDock;
    static final DockAct OVERVIEW = DockAct.action("overview.toggle");
    static final DockAct NEW_TERMINAL = DockAct.action(ControlBarToolOrder.id(ControlBarTool.NEW_TERMINAL));
    /** What a narrow phone's Dock has room for beside each other. */
    static final int MOST_BUTTONS = 6;

    /** The top bar, where the layout puts the Workspace number and the windows' marks there. */
    @NonNull private final LinearLayout mTop;
    private final boolean mStatusOnTop;
    @NonNull private final List<DockAct> mButtons;
    @NonNull private final LinearLayout mKeys;
    @NonNull private final View mFinger;
    @NonNull private final MaterialButton mShow;
    /** On to the next exercise, where the step's own button does not do that; null where it does. */
    @Nullable private final MaterialButton mNext;
    /** What each move is made on, for Show me's finger. */
    private final Map<Move, View> mTargets = new HashMap<>();
    @Nullable private Place mDrawnPlace;

    /**
     * @param paneKey New pane's key after the leader, as the bindings spell it
     * @param statusOnTop the Workspace number and the marks stand in the top bar, not on the Dock
     * @param dockButtons the actions on the Workspace's Dock, drawn as they stand there
     * @param ownNext     the practice carries its own Next move button
     */
    GesturePracticeView(@NonNull Context context, @NonNull GesturePractice practice,
                        @NonNull String paneKey, boolean statusOnTop,
                        @NonNull List<DockAct> dockButtons, boolean ownNext) {
        super(context);
        mPractice = practice;
        mPaneKey = paneKey;
        mStatusOnTop = statusOnTop;
        mButtons = dockButtons;
        setOrientation(VERTICAL);
        mCount = SetupUi.text(context, 13f, false, SetupUi.accent(this));
        addView(mCount, SetupUi.matchWrap(0));
        mTitle = SetupUi.text(context, ownNext ? 20f : 34f, false, SetupUi.onSurface(this));
        mTitle.setTypeface(Typeface.create("serif", Typeface.NORMAL));
        androidx.core.view.ViewCompat.setAccessibilityHeading(mTitle, true);
        addView(mTitle, SetupUi.matchWrap(dp(2)));
        mHelp = SetupUi.text(context, ownNext ? 14f : 16f, false, SetupUi.onSurface(this));
        mHelp.setMinLines(2);
        mHelp.setAccessibilityLiveRegion(ACCESSIBILITY_LIVE_REGION_POLITE);
        addView(mHelp, SetupUi.matchWrap(dp(4)));

        mSurface = new FrameLayout(context);
        // In the guide it is one thing among rows; in the flow the wallpaper is its ground.
        if (ownNext) {
            mSurface.setBackground(round(ColorUtils.blendARGB(SetupUi.surface(this),
                SetupUi.accent(this), 0.14f), 24));
            mSurface.setClipToOutline(true);
        }
        LinearLayout launcher = new LinearLayout(context);
        launcher.setOrientation(VERTICAL);
        mTop = new LinearLayout(context);
        mTop.setPadding(dp(8), dp(4), dp(8), 0);
        launcher.addView(mTop, SetupUi.matchWrap(0));
        mScene = new FrameLayout(context);
        mScene.setMinimumHeight(dp(SCENE_DP));
        launcher.addView(mScene, ownNext ? new LayoutParams(LayoutParams.MATCH_PARENT, dp(SCENE_DP))
            : new LayoutParams(LayoutParams.MATCH_PARENT, 0, 1f));
        mKeys = new LinearLayout(context);
        mDock = new DockView(context);
        launcher.addView(mDock, new LayoutParams(LayoutParams.MATCH_PARENT, dp(DOCK_DP)));
        mKeys.setPadding(dp(6), dp(6), dp(6), dp(8));
        launcher.addView(mKeys, SetupUi.matchWrap(0));
        mSurface.addView(launcher, new FrameLayout.LayoutParams(LayoutParams.MATCH_PARENT,
            ownNext ? LayoutParams.WRAP_CONTENT : LayoutParams.MATCH_PARENT));
        mFinger = new View(context);
        GradientDrawable dot = new GradientDrawable();
        dot.setShape(GradientDrawable.OVAL);
        dot.setColor(ColorUtils.setAlphaComponent(SetupUi.accent(this), 150));
        mFinger.setBackground(dot);
        mFinger.setVisibility(INVISIBLE);
        mSurface.addView(mFinger, new FrameLayout.LayoutParams(dp(32), dp(32)));
        LayoutParams surface = SetupUi.matchWrap(dp(12));
        if (!ownNext) {
            surface.height = 0;
            surface.weight = 1f;
        }
        addView(mSurface, surface);

        mShow = new MaterialButton(context, null,
            com.google.android.material.R.attr.materialButtonOutlinedStyle);
        mShow.setAllCaps(false);
        mShow.setOnClickListener(v -> {
            if (mPractice.passed()) {
                mPractice.restart();
                refresh();
            } else {
                showMove();
            }
        });
        LinearLayout buttons = new LinearLayout(context);
        buttons.addView(mShow, new LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT));
        if (ownNext) {
            mNext = new MaterialButton(context, null,
                android.R.attr.borderlessButtonStyle);
            mNext.setAllCaps(false);
            mNext.setTextColor(SetupUi.accent(this));
            mNext.setText(R.string.practice_next);
            mNext.setOnClickListener(v -> next());
            LayoutParams next = new LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT);
            next.leftMargin = dp(8);
            buttons.addView(mNext, next);
        } else {
            mNext = null;
        }
        addView(buttons, SetupUi.matchWrap(dp(8)));
        refresh();
    }

    boolean isLast() {
        return mPractice.isLast();
    }

    /** The next exercise; false on the last. */
    boolean next() {
        if (!mPractice.next()) return false;
        mDrawnPlace = null;
        refresh();
        // The step may be scrolled past the exercise's name; the next one starts from its name.
        post(() -> requestRectangleOnScreen(new android.graphics.Rect(0, 0, getWidth(), dp(48))));
        return true;
    }

    /** A hardware stroke; true when the exercise took it. */
    boolean stroke(@Nullable String stroke) {
        return after(mPractice.hardware(stroke, mPaneKey));
    }

    /** Whatever Show me was tracing stops where it is. */
    void stop() {
        mFinger.animate().cancel();
        mFinger.setVisibility(INVISIBLE);
        mScene.animate().cancel();
        restScene();
    }

    private boolean after(boolean moved) {
        if (!moved) return false;
        performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
        refresh();
        return true;
    }

    // ------------------------------------------------------------------------------- drawing

    private void refresh() {
        stop();
        mShow.setEnabled(true);
        mTargets.clear();
        mCount.setText(getContext().getString(R.string.practice_count, mPractice.at() + 1,
            mPractice.exercises().size()));
        mTitle.setText(title(mPractice.exercise()));
        mHelp.setText(help());
        mShow.setText(mPractice.passed() ? R.string.practice_again : R.string.practice_show_me);
        if (mNext != null) mNext.setVisibility(mPractice.isLast() ? GONE : VISIBLE);
        drawScene();
        mTop.removeAllViews();
        boolean top = mStatusOnTop && mPractice.place() != Place.HOME;
        mTop.setVisibility(top ? VISIBLE : GONE);
        if (top) drawStatus(mTop);
        mDock.draw();
        drawKeys();
    }

    @StringRes
    private int title(@NonNull Exercise exercise) {
        switch (exercise) {
            case PLACES: return R.string.practice_places_title;
            case OVERVIEW: return R.string.practice_overview_title;
            default: return mPractice.leaderKeys().isEmpty() ? R.string.practice_leader_title
                : R.string.practice_leader_title_keys;
        }
    }

    @NonNull
    private CharSequence help() {
        Context context = getContext();
        String key = TerminalKeyBindingResolver.displaySequence(mPaneKey);
        switch (mPractice.move()) {
            case SWIPE_UP: return context.getString(R.string.practice_swipe_up);
            case SWIPE_DOWN: return context.getString(R.string.practice_swipe_down);
            case SWIPE_LEFT: return context.getString(R.string.practice_swipe_left);
            case SWIPE_RIGHT: return context.getString(R.string.practice_swipe_right);
            case TAP_NUMBER: return context.getString(mButtons.contains(OVERVIEW)
                ? R.string.practice_tap_overview : R.string.practice_tap_number);
            case TAP_WINDOW: return context.getString(R.string.practice_tap_window);
            case LEADER:
                return mPractice.leaderKeys().isEmpty()
                    ? context.getString(R.string.practice_leader_trmx, key)
                    : context.getString(R.string.practice_leader_keys, leaderName(), key);
            case KEY: return context.getString(R.string.practice_leader_key, key);
            default: break;
        }
        switch (mPractice.exercise()) {
            case PLACES: return context.getString(R.string.practice_places_done);
            case OVERVIEW: return context.getString(mButtons.contains(OVERVIEW)
                ? R.string.practice_overview_done_button : R.string.practice_overview_done);
            default: return context.getString(mButtons.contains(NEW_TERMINAL) ? R.string.practice_leader_done
                : R.string.practice_leader_done_key);
        }
    }

    @NonNull
    private String leaderName() {
        return TerminalKeyBindingResolver.displaySequence(String.join("+", mPractice.leaderKeys()));
    }

    private void drawScene() {
        mScene.removeAllViews();
        Place place = mPractice.place();
        if (mPractice.overviewOpen()) {
            mScene.addView(overview(), fill());
        } else if (place == Place.HOME) {
            mScene.addView(clock(), fill());
        } else {
            LinearLayout window = new LinearLayout(getContext());
            window.setOrientation(VERTICAL);
            window.setPadding(dp(10), dp(10), dp(10), dp(4));
            window.addView(pane(place == Place.FIRST, !mPractice.split()), weighted(0));
            if (mPractice.split()) window.addView(pane(true, true), weighted(dp(6)));
            mScene.addView(window, fill());
        }
        Place before = mDrawnPlace;
        mDrawnPlace = place;
        if (before == null || before == place || mPractice.overviewOpen()
            || ReducedMotion.isEnabled(getContext())) return;
        // As the launcher moves: Workspaces stand under Home, windows beside each other.
        boolean vertical = before == Place.HOME || place == Place.HOME;
        float sign = place.ordinal() > before.ordinal() ? 1f : -1f;
        mScene.setTranslationX(vertical ? 0f : sign * dp(120));
        mScene.setTranslationY(vertical ? sign * dp(80) : 0f);
        mScene.setAlpha(0f);
        mScene.animate().translationX(0f).translationY(0f).alpha(1f).setDuration(220L)
            .withEndAction(this::restScene).start();
    }

    private void restScene() {
        mScene.setTranslationX(0f);
        mScene.setTranslationY(0f);
        mScene.setAlpha(1f);
    }

    /** A window's pane: a prompt, or the clock app beside it; the focused one wears the accent. */
    @NonNull
    private View pane(boolean terminal, boolean focused) {
        FrameLayout pane = new FrameLayout(getContext());
        GradientDrawable ground = round(SetupUi.surface(this), 16);
        ground.setStroke(dp(focused ? 2 : 1), focused ? SetupUi.accent(this)
            : ColorUtils.setAlphaComponent(SetupUi.onSurface(this), 60));
        pane.setBackground(ground);
        pane.setPadding(dp(14), dp(10), dp(14), dp(10));
        if (terminal) {
            TextView prompt = SetupUi.text(getContext(), 14f, false, SetupUi.onSurface(this));
            prompt.setTypeface(Typeface.MONOSPACE);
            prompt.setText("~ $ ▏");
            pane.addView(prompt);
            pane.setContentDescription(getContext().getString(R.string.practice_terminal));
        } else {
            pane.addView(clock(), fill());
            pane.setContentDescription(getContext().getString(R.string.practice_clock));
        }
        return pane;
    }

    @NonNull
    private View clock() {
        TextView clock = SetupUi.text(getContext(), 44f, false, SetupUi.onSurface(this));
        clock.setGravity(Gravity.CENTER);
        clock.setText(android.text.format.DateFormat.getTimeFormat(getContext())
            .format(new java.util.Date()));
        return clock;
    }

    @NonNull
    private View overview() {
        LinearLayout rows = new LinearLayout(getContext());
        rows.setOrientation(VERTICAL);
        rows.setPadding(dp(14), dp(8), dp(14), dp(4));
        if (mPractice.hasHome()) {
            LinearLayout home = overviewRow(rows, getContext().getString(R.string.practice_home));
            home.addView(card(R.string.practice_home, Place.HOME), weightedAcross(0));
            home.addView(new View(getContext()), weightedAcross(dp(8)));
        }
        LinearLayout windows = overviewRow(rows,
            getContext().getString(R.string.practice_workspace));
        windows.addView(card(R.string.practice_terminal, Place.FIRST), weightedAcross(0));
        View second = card(R.string.practice_clock, Place.SECOND);
        windows.addView(second, weightedAcross(dp(8)));
        mTargets.put(Move.TAP_WINDOW, second);
        return rows;
    }

    @NonNull
    private LinearLayout overviewRow(@NonNull LinearLayout rows, @NonNull String name) {
        TextView label = SetupUi.text(getContext(), 12f, false, SetupUi.onSurfaceVariant(this));
        label.setText(name);
        rows.addView(label, SetupUi.matchWrap(dp(4)));
        LinearLayout row = new LinearLayout(getContext());
        LayoutParams params = weighted(dp(4));
        rows.addView(row, params);
        return row;
    }

    @NonNull
    private View card(@StringRes int name, @NonNull Place place) {
        TextView card = SetupUi.text(getContext(), 14f, false, SetupUi.onSurface(this));
        card.setText(name);
        card.setGravity(Gravity.CENTER);
        card.setMinHeight(dp(48));
        card.setBackground(round(SetupUi.surface(this), 12));
        tappable(card, () -> mPractice.tapCard(place));
        return card;
    }

    private void drawKeys() {
        mKeys.removeAllViews();
        boolean shown = mPractice.exercise() == Exercise.LEADER;
        mKeys.setVisibility(shown ? VISIBLE : GONE);
        if (!shown) return;
        java.util.List<String> leader = mPractice.leaderKeys();
        if (leader.isEmpty()) {
            TextView ctrl = key("ctrl", mPractice.armed() || mPractice.isTapped("ctrl"));
            ctrl.setText(ctrl.getText() + " ↗");
            tappable(ctrl, () -> mPractice.tapKey("ctrl"));
            swipeUpRight(ctrl);
            mKeys.addView(ctrl, keyParams(false));
            TextView alt = key("alt", mPractice.isTapped("alt"));
            tappable(alt, () -> mPractice.tapKey("alt"));
            mKeys.addView(alt, keyParams(false));
            mTargets.put(Move.LEADER, ctrl);
        } else {
            for (String name : leader) {
                TextView key = key(name, mPractice.isTapped(name));
                tappable(key, () -> mPractice.tapKey(name));
                mKeys.addView(key, keyParams(false));
                if (!mTargets.containsKey(Move.LEADER)) mTargets.put(Move.LEADER, key);
            }
        }
        TextView pane = key(mPaneKey, false);
        tappable(pane, mPractice::pressPaneKey);
        mKeys.addView(pane, keyParams(true));
        mTargets.put(Move.KEY, pane);
    }

    @NonNull
    private TextView key(@NonNull String name, boolean lit) {
        TextView key = SetupUi.text(getContext(), 14f, false,
            lit ? SetupUi.surface(this) : SetupUi.onSurface(this));
        key.setText(TerminalKeyBindingResolver.displaySequence(name));
        key.setGravity(Gravity.CENTER);
        key.setSingleLine(true);
        key.setSelected(lit);
        key.setBackground(round(lit ? SetupUi.accent(this) : SetupUi.surface(this), 10));
        return key;
    }

    /** The Trmx key's own swipe; a touch that goes nowhere stays a tap on Ctrl. */
    private void swipeUpRight(@NonNull View ctrl) {
        float[] down = new float[2];
        ctrl.setOnTouchListener((view, event) -> {
            switch (event.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    view.getParent().requestDisallowInterceptTouchEvent(true);
                    down[0] = event.getX();
                    down[1] = event.getY();
                    return true;
                case MotionEvent.ACTION_UP:
                    if (event.getX() - down[0] >= dp(CORNER_DP) && down[1] - event.getY() >= dp(CORNER_DP))
                        after(mPractice.swipeCtrl());
                    else if (Math.hypot(event.getX() - down[0], event.getY() - down[1]) < dp(CORNER_DP))
                        view.performClick();
                    return true;
                default:
                    return true;
            }
        });
    }

    // ------------------------------------------------------------------------------- show me

    /** A finger makes the next move where it is made, then the move happens. */
    private void showMove() {
        Move move = mPractice.move();
        View target = mTargets.get(move);
        Runnable then = () -> {
            mFinger.setVisibility(INVISIBLE);
            mPractice.doMove();
            refresh();
        };
        if (target == null || ReducedMotion.isEnabled(getContext())) {
            then.run();
            return;
        }
        android.graphics.Rect at = new android.graphics.Rect(0, 0, target.getWidth(), target.getHeight());
        mSurface.offsetDescendantRectToMyCoords(target, at);
        float dx = 0f;
        float dy = 0f;
        switch (move) {
            case SWIPE_UP: dy = -dp(44); break;
            case SWIPE_DOWN: dy = dp(24); break;
            case SWIPE_LEFT: dx = -dp(72); break;
            case SWIPE_RIGHT: dx = dp(72); break;
            case LEADER:
                if (mPractice.leaderKeys().isEmpty()) {
                    dx = dp(28);
                    dy = -dp(28);
                }
                break;
            default: break;
        }
        mShow.setEnabled(false);
        mFinger.setTranslationX(at.exactCenterX() - dp(16) - dx / 2f);
        mFinger.setTranslationY(at.exactCenterY() - dp(16));
        mFinger.setAlpha(1f);
        mFinger.setVisibility(VISIBLE);
        mFinger.animate().translationXBy(dx).translationYBy(dy).alpha(0.5f).setStartDelay(120L)
            .setDuration(TRACE_MS).withEndAction(then).start();
    }

    // ------------------------------------------------------------------------------- the Dock

    /** The practice Dock: a swipe past the real Dock's distance is a move, anything less a tap. */
    private final class DockView extends LinearLayout {
        private float mDownX;
        private float mDownY;
        private boolean mFired;

        DockView(@NonNull Context context) {
            super(context);
            setGravity(Gravity.CENTER_VERTICAL);
            setPadding(dp(8), dp(4), dp(8), dp(4));
            setBackground(round(ColorUtils.setAlphaComponent(SetupUi.surface(this), 200), 20));
        }

        void draw() {
            removeAllViews();
            View room = new View(getContext());
            if (mPractice.place() == Place.HOME) {
                View terminal = glyph(R.drawable.ic_symbol_terminal, R.string.practice_terminal, true);
                tappable(terminal, () -> mPractice.tapPlace(Place.FIRST));
                addView(terminal, square());
                addView(room, across());
                addView(glyph(R.drawable.ic_symbol_search, 0, false), square());
            } else {
                if (!mStatusOnTop) drawStatus(this);
                for (DockAct act : mButtons) addView(button(act), across());
                // With no button to swipe over, the bare Dock is what the finger is shown on.
                if (mButtons.isEmpty()) addView(room, across());
                else room = this;
            }
            for (Move swipe : new Move[] {Move.SWIPE_UP, Move.SWIPE_DOWN, Move.SWIPE_LEFT, Move.SWIPE_RIGHT})
                mTargets.put(swipe, room);
        }

        @Override
        public boolean onInterceptTouchEvent(MotionEvent event) {
            return track(event);
        }

        @SuppressLint("ClickableViewAccessibility")
        @Override
        public boolean onTouchEvent(MotionEvent event) {
            track(event);
            return true;
        }

        /** True once the finger has made its swipe, which ends whatever tap it began. */
        private boolean track(@NonNull MotionEvent event) {
            switch (event.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    // The card scrolls: a finger that lands here is the Dock's.
                    getParent().requestDisallowInterceptTouchEvent(true);
                    mDownX = event.getX();
                    mDownY = event.getY();
                    mFired = false;
                    return false;
                case MotionEvent.ACTION_MOVE:
                    if (mFired) return true;
                    JoystickSteps.Dir way = DockSwipePolicy.wayOf(event.getX() - mDownX,
                        event.getY() - mDownY, dp(DockSwipePolicy.FIRE_DP));
                    if (way == JoystickSteps.Dir.NONE) return false;
                    mFired = true;
                    // The Dock is drawn again by a move: not while its own touch is on the way.
                    post(() -> after(mPractice.swipe(way)));
                    return true;
                default:
                    return mFired;
            }
        }
    }

    // ------------------------------------------------------------------------------- pieces

    /** A button of the Workspace's Dock. New terminal and Overview answer; the rest are looked at. */
    @NonNull
    private View button(@NonNull DockAct act) {
        boolean overview = act.equals(OVERVIEW);
        boolean terminal = act.equals(NEW_TERMINAL);
        View button = glyph(DockActionFace.icon(act), overview ? R.string.overview_title
            : terminal ? R.string.practice_new_terminal : 0, overview && mPractice.move() == Move.TAP_NUMBER);
        if (overview) {
            tappable(button, mPractice::tapNumber);
            mTargets.put(Move.TAP_NUMBER, button);
        } else if (terminal) {
            tappable(button, mPractice::openPane);
        }
        return button;
    }

    /** The Workspace's number, then a mark for each window. */
    private void drawStatus(@NonNull LinearLayout bar) {
        TextView number = SetupUi.text(getContext(), 16f, true, SetupUi.onSurface(this));
        number.setText("1");
        number.setGravity(Gravity.CENTER);
        number.setBackground(round(ColorUtils.setAlphaComponent(SetupUi.accent(this), 60), 14));
        number.setContentDescription(getContext().getString(R.string.practice_workspace));
        tappable(number, mPractice::tapNumber);
        bar.addView(number, square());
        mTargets.putIfAbsent(Move.TAP_NUMBER, number);
        Place at = mPractice.place();
        View first = glyph(R.drawable.ic_symbol_terminal, R.string.practice_terminal, at == Place.FIRST);
        tappable(first, () -> mPractice.tapPlace(Place.FIRST));
        bar.addView(first, square());
        View second = glyph(R.drawable.ic_clock_sheet_alarm, R.string.practice_clock, at == Place.SECOND);
        tappable(second, () -> mPractice.tapPlace(Place.SECOND));
        bar.addView(second, square());
    }

    @NonNull
    private View glyph(@DrawableRes int drawable, @StringRes int name, boolean lit) {
        ImageView glyph = new ImageView(getContext());
        glyph.setImageResource(drawable);
        glyph.setScaleType(ImageView.ScaleType.CENTER);
        glyph.setColorFilter(lit ? SetupUi.accent(this) : SetupUi.onSurface(this));
        if (name != 0) glyph.setContentDescription(getContext().getString(name));
        else glyph.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        return glyph;
    }

    @NonNull
    private LayoutParams square() {
        LayoutParams params = new LayoutParams(dp(48), dp(48));
        params.rightMargin = dp(4);
        return params;
    }

    @NonNull
    private LayoutParams across() {
        return new LayoutParams(0, LayoutParams.MATCH_PARENT, 1f);
    }

    private interface Tap {
        boolean run();
    }

    private void tappable(@NonNull View view, @NonNull Tap tap) {
        view.setOnClickListener(v -> after(tap.run()));
    }

    @NonNull
    private GradientDrawable round(int color, int radiusDp) {
        GradientDrawable shape = new GradientDrawable();
        shape.setColor(color);
        shape.setCornerRadius(dp(radiusDp));
        return shape;
    }

    @NonNull
    private static FrameLayout.LayoutParams fill() {
        return new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT);
    }

    @NonNull
    private static LayoutParams weighted(int topMarginPx) {
        LayoutParams params = new LayoutParams(LayoutParams.MATCH_PARENT, 0, 1f);
        params.topMargin = topMarginPx;
        return params;
    }

    @NonNull
    private static LayoutParams weightedAcross(int leftMarginPx) {
        LayoutParams params = new LayoutParams(0, LayoutParams.MATCH_PARENT, 1f);
        params.leftMargin = leftMarginPx;
        return params;
    }

    @NonNull
    private LayoutParams keyParams(boolean last) {
        LayoutParams params = new LayoutParams(0, dp(KEY_DP), last ? 1.6f : 1f);
        params.leftMargin = params.rightMargin = dp(3);
        return params;
    }

    private int dp(float dp) {
        return SetupUi.dp(getContext(), dp);
    }
}
