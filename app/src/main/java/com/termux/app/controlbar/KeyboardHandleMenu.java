package com.termux.app.controlbar;

import android.view.View;

import androidx.annotation.DrawableRes;
import androidx.annotation.NonNull;
import androidx.annotation.StringRes;

import com.termux.R;

/**
 * What floats off the keyboard's handle on a long press ({@link KeyboardHandle#popupActions}):
 * pills in one glass capsule ({@link PillCapsule}), styled as the window title bar's buttons (real popup glass, Live in
 * the launcher window's layer host, the solid card where there is no Live picture): <b>Close</b>
 * (the keyboard away for now) and the other style, <b>Floating</b> while docked, <b>Docked</b>
 * while floating. It stands above the handle (below it where there is no room above) and goes on a
 * tap anywhere else, Back, or once a pill is used.
 */
public final class KeyboardHandleMenu {

    /** What the pills ask of the keyboard. */
    public interface Host {
        /** Whether the keyboard is floating now: picks the other style's pill. */
        boolean floating();

        /** Whether the drawer's sheet is set on the keyboard now: only Close is offered. */
        default boolean sheetSet() { return false; }

        /** The pill's action; the popup is already gone. */
        void onAction(@NonNull KeyboardHandle.Action action);
    }

    @NonNull private final Host mHost;
    @NonNull private final PillCapsule mCapsule = new PillCapsule();

    public KeyboardHandleMenu(@NonNull Host host) {
        mHost = host;
    }

    public boolean isShowing() {
        return mCapsule.isShowing();
    }

    /** The pill's label. */
    @StringRes
    public static int labelOf(@NonNull KeyboardHandle.Action action) {
        switch (action) {
            case FLOATING: return R.string.keyboard_handle_floating;
            case DOCKED: return R.string.keyboard_handle_docked;
            case CLOSE:
            default: return R.string.keyboard_handle_close;
        }
    }

    @DrawableRes
    static int glyphOf(@NonNull KeyboardHandle.Action action) {
        switch (action) {
            case FLOATING: return R.drawable.ic_ed_kb_floating;
            case DOCKED: return R.drawable.ic_ed_kb_docked;
            case CLOSE:
            default: return R.drawable.ic_rl_close;
        }
    }

    /**
     * Shows the pills over the handle in {@code owner}'s top {@link KeyboardHandle#BAND_DP}, its
     * centre the capsule's. Opens once at a time; a second call replaces the first.
     */
    public void show(@NonNull View owner) {
        show(owner, Math.round(KeyboardHandle.BAND_DP
            * owner.getContext().getResources().getDisplayMetrics().density));
    }

    /** {@link #show(View)} for a handle whose row is {@code bandPx} tall, the row's real height. */
    public void show(@NonNull View owner, int bandPx) {
        java.util.List<PillCapsule.Pill> pills = new java.util.ArrayList<>();
        for (KeyboardHandle.Action action : KeyboardHandle.popupActions(mHost.floating(), mHost.sheetSet())) {
            pills.add(new PillCapsule.Pill(labelOf(action), glyphOf(action), () -> mHost.onAction(action)));
        }
        mCapsule.show(owner, 0, 0, owner.getWidth(), bandPx, pills);
    }

    public void dismiss() {
        mCapsule.dismiss();
    }
}
