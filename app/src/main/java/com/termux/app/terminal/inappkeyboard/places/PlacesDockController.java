package com.termux.app.terminal.inappkeyboard.places;

import android.graphics.Rect;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.haptics.PlacesHaptics;
import com.termux.app.terminal.Motion;

/**
 * Puts the places dock up over the keyboard and takes it down again.
 *
 * <p>The dock stands in the keyboard's own view host with the keyboard's exact size, as the
 * clipboard panel does, so it never reaches outside the keyboard and a floating keyboard's card
 * carries it along. The model is built when the dock opens, from what the activity says the wall
 * and its windows are right now, with as many window cells as the panel is tall enough for.
 * A keyboard that is laid out again while the dock is up (a rotation, a height change) rebuilds
 * it once from the layout listener.
 *
 * <p>Opened by a held space bar, the finger that held it keeps the touch: the keyboard forwards
 * it here through {@link #handoffMove}, {@link #handoffUp} and {@link #handoffCancel}. Opened
 * from the command palette there is no such finger and the dock simply waits for taps.
 */
public final class PlacesDockController implements PlacesDockView.Listener {

    /** What the dock needs of the activity. */
    public interface Host {
        /** The keyboard's view host; null before inflation. */
        @Nullable FrameLayout keyboardViewHost();

        /** The keyboard view the dock takes the size of; null while there is no keyboard. */
        @Nullable View keyboardView();

        /** The space bar's rectangle on screen; false when the layout has none. */
        boolean spaceBarRectOnScreen(@NonNull Rect out);

        boolean isReducedMotionEnabled();

        /** The keyboard's glass and the places' colours. */
        @NonNull PlacesDockView.Palette palette();

        /** The wall and its windows now. The controller fills in {@code capacity}. */
        @NonNull PlacesDockModel.Input snapshot();

        boolean hapticsEnabled();

        /** A cell was chosen and the dock is already down: carry it out. */
        void choose(@NonNull PlacesDockModel.Cell cell);
    }

    private static final float ENTER_OFFSET_DP = 12f;
    private static final float BLUR_DP = 14f;

    @NonNull private final Host mHost;
    @Nullable private PlacesHaptics mHaptics;
    @Nullable private PlacesDockView mDock;
    @Nullable private View mFollowed;
    @Nullable private View.OnLayoutChangeListener mFollower;
    /** The keys while they are blurred under the dock, so the blur comes off the same view. */
    @Nullable private View mBlurred;
    private final int[] mAt = new int[2];
    private final Rect mSpace = new Rect();

    public PlacesDockController(@NonNull Host host) {
        mHost = host;
    }

    public boolean isShowing() {
        return mDock != null;
    }

    /** The haptics the dock and the space bar's fill share. Made on first use. */
    @NonNull
    public PlacesHaptics haptics(@NonNull android.content.Context context) {
        if (mHaptics == null) mHaptics = new PlacesHaptics(context, mHost::hapticsEnabled);
        return mHaptics;
    }

    /** Opens the dock over the keys; false when there is no keyboard to stand over. */
    public boolean show() {
        if (mDock != null) return true;
        FrameLayout host = mHost.keyboardViewHost();
        View keys = mHost.keyboardView();
        if (host == null || keys == null || keys.getHeight() <= 0) return false;
        boolean frosted = android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.S;
        PlacesDockView dock = new PlacesDockView(host.getContext(), mHost.palette(),
            mHost.isReducedMotionEnabled(), frosted, this);
        if (frosted) blur(keys);
        mDock = dock;
        haptics(host.getContext());
        host.addView(dock, params(keys.getHeight()));
        rebuild(dock, keys);
        follow(keys);

        boolean reduced = mHost.isReducedMotionEnabled();
        dock.animate().cancel();
        if (reduced) {
            dock.setAlpha(1f);
            dock.setTranslationY(0f);
            return true;
        }
        float offset = ENTER_OFFSET_DP * host.getResources().getDisplayMetrics().density;
        dock.setAlpha(0f);
        dock.setTranslationY(offset);
        dock.animate().alpha(1f).translationY(0f).setDuration(Motion.FLOAT_DEPTH_MS)
            .setInterpolator(Motion.settle()).start();
        return true;
    }

    /** Takes the dock down. */
    public void hide() {
        PlacesDockView dock = mDock;
        if (dock == null) return;
        mDock = null;
        unfollow();
        unblur();
        dock.handoffCancel();
        dock.animate().cancel();
        if (mHost.isReducedMotionEnabled()) {
            detach(dock);
            return;
        }
        float offset = ENTER_OFFSET_DP * dock.getResources().getDisplayMetrics().density;
        dock.setClickable(false);
        dock.animate().alpha(0f).translationY(offset).setDuration(Motion.FLOAT_DEPTH_MS / 2)
            .setInterpolator(Motion.settle()).withEndAction(() -> detach(dock)).start();
    }

    /** Takes the dock down at once, for a keyboard that is being replaced or put away. */
    public void drop() {
        PlacesDockView dock = mDock;
        if (dock == null) return;
        mDock = null;
        unfollow();
        unblur();
        dock.animate().cancel();
        detach(dock);
    }

    /**
     * Frosts the keys under the panel: blurred, they read as colour and never as letters. The
     * whole keyboard view takes the effect, the space row with it.
     */
    @androidx.annotation.RequiresApi(android.os.Build.VERSION_CODES.S)
    private void blur(@NonNull View keys) {
        float radius = BLUR_DP * keys.getResources().getDisplayMetrics().density;
        keys.setRenderEffect(android.graphics.RenderEffect.createBlurEffect(radius, radius,
            android.graphics.Shader.TileMode.CLAMP));
        mBlurred = keys;
    }

    private void unblur() {
        View keys = mBlurred;
        mBlurred = null;
        if (keys != null && android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.S)
            keys.setRenderEffect(null);
    }

    /**
     * Whether a touch landing at this screen point is off the dock's own view, which covers the
     * keyboard: a tap on the terminal above it. The activity puts the dock away on it and lets the
     * tap through; a tap on the keys is the dock view's own to take.
     */
    public boolean isOutside(float rawX, float rawY) {
        PlacesDockView dock = mDock;
        if (dock == null) return false;
        dock.getLocationOnScreen(mAt);
        return rawX < mAt[0] || rawX >= mAt[0] + dock.getWidth()
            || rawY < mAt[1] || rawY >= mAt[1] + dock.getHeight();
    }

    // ---- the held-space finger ---------------------------------------------------------------

    /** The finger that held the space bar moved, in screen pixels. */
    public void handoffMove(float rawX, float rawY) {
        PlacesDockView dock = mDock;
        if (dock == null) return;
        dock.getLocationOnScreen(mAt);
        dock.handoffMove(rawX - mAt[0], rawY - mAt[1]);
    }

    /** That finger came up, in screen pixels. */
    public void handoffUp(float rawX, float rawY) {
        PlacesDockView dock = mDock;
        if (dock == null) return;
        dock.getLocationOnScreen(mAt);
        dock.handoffUp(rawX - mAt[0], rawY - mAt[1]);
    }

    /** The system took that finger's touch away. */
    public void handoffCancel() {
        PlacesDockView dock = mDock;
        if (dock != null) dock.handoffCancel();
    }

    // ---- the dock's own events ----------------------------------------------------------------

    @Override public void onCellEntered(@Nullable PlacesDockModel.Cell cell) {
        if (cell != null && mHaptics != null) mHaptics.crossed();
    }

    @Override public void onCellChosen(@NonNull PlacesDockModel.Cell cell) {
        if (mHaptics != null) mHaptics.committed();
        hide();
        if (cell.target.action != PlacesDockModel.Action.CLOSE) mHost.choose(cell);
    }

    @Override public void onDismissRequested() {
        hide();
    }

    // ---- building -----------------------------------------------------------------------------

    private void rebuild(@NonNull PlacesDockView dock, @NonNull View keys) {
        keys.getLocationOnScreen(mAt);
        int keysTop = mAt[1];
        int spaceTop = keys.getHeight() / 2;
        if (mHost.spaceBarRectOnScreen(mSpace)) spaceTop = mSpace.top - keysTop;
        dock.setSpaceTop(Math.max(0, Math.min(keys.getHeight(), spaceTop)));
        PlacesDockModel.Input input = mHost.snapshot();
        input.capacity = PlacesDockLayout.capacity(dock.panelHeightPx(), dock.cellHeightPx(),
            dock.paddingPx());
        dock.setModel(PlacesDockModel.build(input));
    }

    private static FrameLayout.LayoutParams params(int keyboardHeightPx) {
        return new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
            keyboardHeightPx, Gravity.TOP);
    }

    private static void detach(@NonNull View dock) {
        if (dock.getParent() instanceof ViewGroup)
            ((ViewGroup) dock.getParent()).removeView(dock);
    }

    private void follow(@NonNull View keys) {
        unfollow();
        mFollowed = keys;
        mFollower = (v, l, t, r, b, ol, ot, or, ob) -> {
            PlacesDockView dock = mDock;
            if (dock == null) return;
            int height = b - t;
            ViewGroup.LayoutParams current = dock.getLayoutParams();
            if (current != null && current.height == height && (r - l) == (or - ol)
                && (b - t) == (ob - ot)) return;
            dock.setLayoutParams(params(height));
            dock.post(() -> {
                if (mDock == dock) rebuild(dock, keys);
            });
        };
        keys.addOnLayoutChangeListener(mFollower);
    }

    private void unfollow() {
        if (mFollowed != null && mFollower != null)
            mFollowed.removeOnLayoutChangeListener(mFollower);
        mFollowed = null;
        mFollower = null;
    }
}
