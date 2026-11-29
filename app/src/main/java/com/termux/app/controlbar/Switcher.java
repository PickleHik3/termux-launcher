package com.termux.app.controlbar;

import android.app.Activity;
import android.graphics.Bitmap;
import android.graphics.drawable.Drawable;
import android.view.HapticFeedbackConstants;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.R;
import com.termux.app.haptics.Haptics;
import com.termux.app.overview.StackOverviewModel;
import com.termux.app.tiling.Place;
import com.termux.app.tiling.TilingStack;
import com.termux.app.tiling.TilingWindow;
import com.termux.app.tiling.TilingWorkspace;
import com.termux.app.window.WindowLayer;
import com.termux.app.window.WindowLayers;

import java.util.List;

/**
 * The Switcher (Terl spec B; it replaces the Workspace list): raised by a swipe up on the control
 * bar where the finger landed, by a mark dragged up (carry mode), or by the navigation button as a
 * joystick. It puts {@link SwitcherView} in the SHEETS layer, reads its chips from the stack each
 * time it opens, steps the pick with {@link SwitcherGesture} (a tick per step) and, on lift, goes
 * to the picked place and window through its {@link Host}. Lifting without a step, lifting back on
 * the bar, Back, Esc and a tap outside all close it without going.
 */
public final class Switcher {

    /** The tiling desktop and the launcher, as the Switcher reads and asks them. */
    public interface Host {
        /** A copy of the stack as it stands now. */
        @NonNull TilingStack stack();

        /** Goes to {@code place}. */
        boolean goTo(@NonNull Place place);

        /** Focuses window {@code windowId}, going to its place. */
        boolean focusWindow(long windowId);

        /** Window {@code windowId}'s shell title now; null for none. */
        @Nullable default String titleOf(long windowId) {
            return null;
        }

        /** The sheets' glass at {@code radiusPx} for {@code anchor}. */
        @Nullable Drawable glass(float radiusPx, @NonNull View anchor);

        float cornerRadiusPx();

        int ink();

        int accent();

        /** A Linux app's own icon by its app id; null for its kind's glyph. */
        @Nullable Drawable appIcon(@NonNull String appId);

        /** Window {@code windowId}'s picture from the store; null for its schematic card. */
        @Nullable default Bitmap picture(long windowId) {
            return null;
        }

        /** The Switcher opened: the windows on screen have their pictures taken, one per frame. */
        default void pictureVisible() {}

        /** The picked place, as a predicted landing (live window residency); null when none. */
        default void expectLanding(@Nullable Place place) {}
    }

    /** How the Switcher was opened. */
    private enum Mode { FINGER, CARRY, JOYSTICK, HELD }

    /** Where a carried window was let go. */
    public static final class Drop {
        @NonNull public final Place place;
        /** The window it lands after; {@link TilingStack#NO_WINDOW} for none. */
        public final long after;
        /** The window in the slot after {@link #after}; {@link TilingStack#NO_WINDOW} for none (the window goes last). */
        public final long before;

        Drop(@NonNull Place place, long after, long before) {
            this.place = place;
            this.after = after;
            this.before = before;
        }
    }

    @NonNull private final Activity mActivity;
    @NonNull private final Host mHost;
    @Nullable private SwitcherView mView;
    @Nullable private SwitcherGesture mGesture;
    @NonNull private List<SwitcherChips.Chip> mChips = java.util.Collections.emptyList();
    @NonNull private Mode mMode = Mode.FINGER;
    /** The bar's box on screen at the opening, for the cancel band. */
    /** The room's gutter at the screen's edges, and its gap from the bar, in dp. */
    private static final float FREE_GUTTER_DP = 16f;
    private static final float BAR_GAP_DP = 12f;

    private final int[] mBarAt = new int[2];
    private int mBarW;
    private int mBarH;
    private boolean mRail;
    private float mOriginRawY;
    private final int[] mViewAt = new int[2];
    @Nullable private StackOverviewModel.Card mCarried;

    public Switcher(@NonNull Activity activity, @NonNull Host host) {
        mActivity = activity;
        mHost = host;
    }

    public boolean isOpen() {
        return mView != null;
    }

    /** Runs when the Switcher goes up or comes down. */
    public void setOnOpenChanged(@Nullable Runnable onOpenChanged) {
        mOnOpenChanged = onOpenChanged;
    }

    @Nullable private Runnable mOnOpenChanged;

    /**
     * A finger slid up from {@code bar} and passed the slop at ({@code rawX}, {@code rawY}):
     * the chips rise above it. {@code unlocked} lets sideways pick at once
     * ({@link SwitcherGesture#opensUnlocked}).
     */
    public void raise(@NonNull View bar, boolean rail, float rawX, float rawY, boolean unlocked) {
        if (open(bar, rail, rawX, rawY, Mode.FINGER) && mGesture != null) {
            mGesture.begin(rawX, rawY, unlocked);
            show();
        }
    }

    /** A held mark of window {@code windowId} was carried up off {@code bar}: carry mode. */
    public void raiseToCarry(@NonNull View bar, boolean rail, float rawX, float rawY, long windowId) {
        if (!open(bar, rail, rawX, rawY, Mode.CARRY) || mGesture == null) return;
        mCarried = cardOf(windowId);
        mGesture.begin(rawX, rawY, false);
        show();
        trackCarry(rawX, rawY);
    }

    /** The navigation button was pressed and dragged: the chips open anchored on it, as a joystick. */
    public void raiseJoystick(@NonNull View bar, boolean rail, float centerRawX, float centerRawY) {
        if (open(bar, rail, centerRawX, centerRawY, Mode.JOYSTICK) && mGesture != null) {
            mGesture.begin(centerRawX, centerRawY, true);
            show();
        }
    }

    /** Opens with no finger (a tap on the place badge, the bar's accessibility action): it stays until dismissed. */
    public void openHeld(@NonNull View bar, boolean rail) {
        int[] at = new int[2];
        bar.getLocationOnScreen(at);
        if (!open(bar, rail, at[0] + bar.getWidth() / 2f, at[1], Mode.HELD)) return;
        show();
        SwitcherView view = mView;
        if (view != null) {
            view.holdOpen();
            view.announceForAccessibility(mActivity.getString(R.string.control_bar_switcher));
        }
    }

    private boolean open(@NonNull View bar, boolean rail, float rawX, float rawY, @NonNull Mode mode) {
        if (mView != null) return false;
        ViewGroup layer = WindowLayers.host(mActivity, WindowLayer.SHEETS);
        if (layer == null || layer.getWidth() <= 0 || layer.getHeight() <= 0) return false;
        TilingStack stack = mHost.stack();
        StackOverviewModel model = StackOverviewModel.of(stack, mHost::titleOf);
        float density = mActivity.getResources().getDisplayMetrics().density;
        bar.getLocationOnScreen(mBarAt);
        mBarW = bar.getWidth();
        mBarH = bar.getHeight();
        mRail = rail;
        mOriginRawY = rawY;
        layer.getLocationOnScreen(mViewAt);
        int[] keys = keysTop(layer);
        float barLeft = mBarAt[0] - mViewAt[0];
        float barTop = mBarAt[1] - mViewAt[1];
        android.graphics.Rect insets = new android.graphics.Rect();
        layer.getRootView().getWindowVisibleDisplayFrame(insets);
        float hostW = layer.getWidth();
        float hostH = layer.getHeight();
        float gutter = FREE_GUTTER_DP * density;
        float gap = BAR_GAP_DP * density;
        float freeTop = Math.max(0, insets.top - mViewAt[1]) + gutter;
        float floor = Math.min(hostH, keys[0]);
        float freeLeft = gutter;
        float freeRight = hostW - gutter;
        float freeBottom;
        if (rail) {
            boolean railOnRight = barLeft + mBarW / 2f > hostW / 2f;
            if (railOnRight) freeRight = Math.min(freeRight, barLeft - gap);
            else freeLeft = Math.max(freeLeft, barLeft + mBarW + gap);
            freeBottom = Math.min(floor, barTop + mBarH) - gutter;
        } else {
            freeBottom = Math.min(floor, barTop) - gap;
        }
        int focusedChip = 0;
        for (int i = 0; i < model.rows().size(); i++) {
            if (model.rows().get(i).front) focusedChip = i;
        }
        SwitcherAnchor.Layout layout = SwitcherAnchor.place(freeLeft, freeTop, freeRight, freeBottom,
            rawX - mViewAt[0], rawY - mViewAt[1], model.rows().size(), focusedChip,
            SwitcherView.CHIP_HEIGHT_DP * density, SwitcherView.CHIP_GAP_DP * density, density);
        SwitcherAnchor.Box box = layout.card;
        if (box.width <= 0f || box.height <= 0f) return false;
        float[] area = SwitcherView.cardArea(layout.chipWidth, density);
        mChips = SwitcherChips.of(model, area[0], area[1], SwitcherView.CARD_GAP_DP * density,
            SwitcherView.MIN_CARD_DP * density, SwitcherView.COUNT_DP * density, number -> focusedOf(stack, number));
        int start = 0;
        for (int i = 0; i < mChips.size(); i++) {
            if (mChips.get(i).row.front) start = i;
        }
        int[][] counts = SwitcherChips.counts(mChips);
        mGesture = new SwitcherGesture(SwitcherGesture.STEP_DP * density, counts[0], counts[1], start);
        mMode = mode;
        SwitcherView view = new SwitcherView(mActivity, new SwitcherView.Style() {
            @Nullable @Override public Drawable glass(float radiusPx, @NonNull View anchor) {
                return mHost.glass(radiusPx, anchor);
            }
            @Override public float cornerRadiusPx() { return mHost.cornerRadiusPx(); }
            @Override public int ink() { return mHost.ink(); }
            @Override public int accent() { return mHost.accent(); }
            @Nullable @Override public Drawable appIcon(@NonNull String appId) { return mHost.appIcon(appId); }
            @Nullable @Override public Bitmap picture(long windowId) { return mHost.picture(windowId); }
        }, new SwitcherView.Listener() {
            @Override public void onTap(int chip, int slot) { tapped(chip, slot); }
            @Override public void onDismiss() { close(); }
        });
        view.bind(layout, mChips);
        boolean added = WindowLayers.add(mActivity, WindowLayer.SHEETS, view,
            new ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT));
        if (!added) return false;
        mView = view;
        mHost.pictureVisible();
        if (mOnOpenChanged != null) mOnOpenChanged.run();
        return true;
    }

    /** The keyboards' and extra keys' top in {@code layer}, as the bar's other cards read it. */
    @NonNull
    private static int[] keysTop(@NonNull ViewGroup layer) {
        int top = layer.getHeight();
        View root = layer.getRootView();
        int[] hl = new int[2];
        int[] at = new int[2];
        layer.getLocationInWindow(hl);
        for (int id : new int[] {R.id.inapp_keyboard_container, R.id.terminal_toolbar_host}) {
            View keys = root.findViewById(id);
            if (keys == null || !keys.isShown() || keys.getHeight() <= 0) continue;
            keys.getLocationInWindow(at);
            top = Math.min(top, at[1] - hl[1]);
        }
        return new int[] {top};
    }

    private static long focusedOf(@NonNull TilingStack stack, int number) {
        TilingWorkspace workspace = stack.workspace(number);
        TilingWindow focused = workspace == null ? null : workspace.focusedWindow();
        return focused == null ? TilingStack.NO_WINDOW : focused.id();
    }

    @Nullable
    private StackOverviewModel.Card cardOf(long windowId) {
        for (SwitcherChips.Chip chip : mChips) {
            for (StackOverviewModel.Card card : chip.row.cards) {
                if (card.windowId == windowId) return card;
            }
        }
        return null;
    }

    /** Applies the gesture's pick to the view. */
    private void show() {
        SwitcherView view = mView;
        SwitcherGesture gesture = mGesture;
        if (view == null || gesture == null) return;
        view.pick(gesture.place(), gesture.window(), gesture.unlocked());
        mHost.expectLanding(gesture.place() < mChips.size() ? mChips.get(gesture.place()).row.place : null);
    }

    private void tick() {
        Haptics.tick(mView, HapticFeedbackConstants.CLOCK_TICK);
    }

    /** The finger is at ({@code rawX}, {@code rawY}) on screen. */
    public void track(float rawX, float rawY) {
        SwitcherGesture gesture = mGesture;
        if (mView == null || gesture == null || mMode == Mode.JOYSTICK || mMode == Mode.HELD) return;
        if (gesture.move(rawX, rawY)) {
            tick();
            show();
        } else if (gesture.unlocked()) {
            show();
        }
        if (mMode == Mode.CARRY) trackCarry(rawX, rawY);
    }

    private void trackCarry(float rawX, float rawY) {
        SwitcherView view = mView;
        if (view != null) view.carry(mCarried, rawX - mViewAt[0], rawY - mViewAt[1]);
    }

    /** The joystick took a step {@code dir}. */
    public void joystick(@NonNull JoystickSteps.Dir dir) {
        SwitcherGesture gesture = mGesture;
        if (mView == null || gesture == null) return;
        boolean changed;
        switch (dir) {
            case UP: changed = gesture.stepPlace(-1); break;
            case DOWN: changed = gesture.stepPlace(1); break;
            case LEFT: changed = gesture.stepWindow(-1); break;
            case RIGHT: changed = gesture.stepWindow(1); break;
            default: changed = false; break;
        }
        // A tick for every step taken, as the decision has it, even at the end of a row.
        tick();
        if (changed) show();
    }

    /** Whether lifting at ({@code rawX}, {@code rawY}) is back on the bar: a cancel. */
    private boolean overBar(float rawX, float rawY) {
        if (mRail) {
            return rawX >= mBarAt[0] && rawX <= mBarAt[0] + mBarW
                && rawY >= mBarAt[1] && rawY <= mBarAt[1] + mBarH;
        }
        // Opened inside the bar, the band starts half a step below where it opened.
        float step = SwitcherGesture.STEP_DP * mActivity.getResources().getDisplayMetrics().density;
        return SwitcherGesture.cancels(rawY, Math.max(mBarAt[1], mOriginRawY + step / 2f));
    }

    /**
     * The finger lifted at ({@code rawX}, {@code rawY}): goes to the pick, unless no step was taken
     * or it lifted back on the bar (the joystick, which starts on the bar, always goes).
     */
    public void release(float rawX, float rawY) {
        SwitcherGesture gesture = mGesture;
        if (mView == null || gesture == null || mMode == Mode.HELD) return;
        boolean go = gesture.moved() && (mMode == Mode.JOYSTICK || !overBar(rawX, rawY));
        int chip = gesture.place();
        int slot = gesture.window();
        close();
        if (go) goTo(chip, slot);
    }

    /** The finger lifted after a quick swipe from the place badge: it stays up for a tap. */
    public void settleOpen() {
        SwitcherView view = mView;
        if (view == null) return;
        mMode = Mode.HELD;
        view.holdOpen();
    }

    /**
     * The carried window was let go at ({@code rawX}, {@code rawY}): the Switcher goes, and where
     * the window lands is returned; null when lifted on the bar or with no step.
     */
    @Nullable
    public Drop drop(float rawX, float rawY) {
        SwitcherGesture gesture = mGesture;
        if (mView == null || gesture == null) return null;
        boolean go = gesture.moved() && !overBar(rawX, rawY);
        int chip = gesture.place();
        int slot = gesture.window();
        close();
        if (!go || chip < 0 || chip >= mChips.size()) return null;
        SwitcherChips.Chip picked = mChips.get(chip);
        long after = slot >= 0 && slot < picked.slots.size() ? picked.slots.get(slot).card.windowId
            : TilingStack.NO_WINDOW;
        long before = TilingStack.NO_WINDOW;
        List<StackOverviewModel.Card> cards = picked.row.cards;
        for (int i = 0; after != TilingStack.NO_WINDOW && i < cards.size() - 1; i++) {
            if (cards.get(i).windowId == after) {
                before = cards.get(i + 1).windowId;
                break;
            }
        }
        return new Drop(picked.row.place, after, before);
    }

    private void tapped(int chip, int slot) {
        close();
        goTo(chip, slot);
    }

    private void goTo(int chip, int slot) {
        if (chip < 0 || chip >= mChips.size()) return;
        SwitcherChips.Chip picked = mChips.get(chip);
        if (slot >= 0 && slot < picked.slots.size()
            && mHost.focusWindow(picked.slots.get(slot).card.windowId)) return;
        mHost.goTo(picked.row.place);
    }

    /** A picture arrived for window {@code windowId} while the Switcher is up. */
    public void pictureArrived(long windowId) {
        SwitcherView view = mView;
        if (view != null) view.pictureArrived(windowId, mHost.picture(windowId));
    }

    /** The finger was cancelled. */
    public void cancel() {
        if (mView != null && mMode != Mode.HELD) close();
    }

    /** Back or Esc: closes it; false when it was not up. */
    public boolean onBack() {
        if (mView == null) return false;
        close();
        return true;
    }

    /** Takes the Switcher off the screen. */
    public void close() {
        SwitcherView view = mView;
        if (view == null) return;
        mView = null;
        mGesture = null;
        mCarried = null;
        mHost.expectLanding(null);
        if (view.getParent() instanceof ViewGroup) ((ViewGroup) view.getParent()).removeView(view);
        if (mOnOpenChanged != null) mOnOpenChanged.run();
    }
}
