package com.termux.app;

import android.content.Context;
import android.view.MotionEvent;
import android.view.View;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.R;
import com.termux.app.place.PlaceLayout;

/** The activity's half of the long-press popup's seam: its views, its doors, its place. */
final class SurfaceLongPressHost
        implements com.termux.app.surfaces.SurfaceLongPress.Host {
    @NonNull private final TermuxActivity mActivity;
    /** The keyboard as the popup meets it: its handles and the type it wears. */
    private final com.termux.app.surfaces.SurfaceLongPress.Keyboard mSurfaceKeyboard =
        new SurfaceKeyboard();

    SurfaceLongPressHost(@NonNull TermuxActivity activity) {
        mActivity = activity;
    }

    @NonNull @Override public Context context() {
        return mActivity;
    }

    @NonNull @Override public View root() {
        // In a window layer, so the card is one of the launcher's popups: Back closes it.
        View pages = com.termux.app.window.WindowLayers.host(mActivity::findViewById,
            com.termux.app.window.WindowLayer.PAGES);
        return pages != null ? pages : mActivity.getWindow().getDecorView();
    }

    @Nullable @Override public View findView(int id) {
        return mActivity.findViewById(id);
    }

    @Override public boolean pressBlocked(float rawX, float rawY) {
        com.termux.app.launcher.popup.LayerPopups popups = mActivity.layerPopups();
        return mActivity.mPicker.isOpen() || mActivity.isAppDrawerOpen()
            || (popups != null && popups.blocksPress(rawX, rawY));
    }

    @Override public void cancelViewStream(@NonNull MotionEvent cancel) {
        if (mActivity.mInAppKeyboard != null) mActivity.mInAppKeyboard.dropPresses();
        mActivity.dispatchTouchToViews(cancel);
    }

    @Override public void openCard(@NonNull com.termux.app.surfaces.EditorDoor door) {
        mActivity.openSurfaceEditor(door.route(mActivity.editorDoorPlace(), null));
    }

    @Override public void hideLetters() {
        mActivity.standHomeLettersAt(com.termux.app.controlbar.dock.AzEdgeMigration.OFF);
    }

    private final class SurfaceKeyboard implements com.termux.app.surfaces.SurfaceLongPress.Keyboard {
        @Override public void handleBoxes(
                @NonNull java.util.List<com.termux.app.surfaces.SurfaceLongPressRoute.Box> out) {
            com.termux.app.controlbar.KeyboardGrip grip = mActivity.mKeyboardGrip;
            if (grip != null && grip.shown()) {
                // The handle stands over the keys, which a camera at one side has the glass run on past.
                View glass = mActivity.findViewById(R.id.inapp_keyboard_view_host);
                com.termux.app.surfaces.SurfaceLongPressRoute.Box host = screenBoxOf(glass);
                if (host != null) out.add(com.termux.app.surfaces.SurfaceLongPressRoute.gripBox(
                    new com.termux.app.surfaces.SurfaceLongPressRoute.Box(host.left + glass.getPaddingLeft(),
                        host.top, host.right - glass.getPaddingRight(), host.bottom),
                    grip.bandPx(), mActivity.dpToPx(com.termux.app.controlbar.KeyboardHandle.TOUCH_WIDTH_DP)));
            }
            // The Floating card's handle band, over its top rim; the keyboard's container stands
            // in its content host.
            View container = mActivity.findViewById(R.id.inapp_keyboard_container);
            android.view.ViewParent contentHost = container == null ? null : container.getParent();
            android.view.ViewParent card = contentHost == null ? null : contentHost.getParent();
            if (card instanceof com.termux.app.terminal.inappkeyboard.FloatingKeyboardFrame) {
                com.termux.app.surfaces.SurfaceLongPressRoute.Box handle = screenBoxOf(
                    ((com.termux.app.terminal.inappkeyboard.FloatingKeyboardFrame) card).grabHandle());
                if (handle != null) out.add(handle);
            }
        }

        /** {@code view}'s box on the screen, or null while it is not shown. */
        @Nullable
        private com.termux.app.surfaces.SurfaceLongPressRoute.Box screenBoxOf(@Nullable View view) {
            if (view == null || !view.isShown() || view.getWidth() <= 0 || view.getHeight() <= 0)
                return null;
            view.getLocationOnScreen(mHandleBoxAt);
            return new com.termux.app.surfaces.SurfaceLongPressRoute.Box(mHandleBoxAt[0],
                mHandleBoxAt[1], mHandleBoxAt[0] + view.getWidth(), mHandleBoxAt[1] + view.getHeight());
        }

        private final int[] mHandleBoxAt = new int[2];

        // The segment reads and writes the layout the keyboard wears, as the handle's pills do.
        @NonNull @Override public PlaceLayout.KeyboardForm form() {
            return mActivity.keyboardFormForCurrentPlace();
        }

        @Override public void setForm(@NonNull PlaceLayout.KeyboardForm form) {
            mActivity.setKeyboardFormForCurrentPlace(form);
        }

        @Override public void hide() { mActivity.putKeyboardAwayByUser(); }
    }

    @Nullable @Override public com.termux.app.surfaces.SurfaceLongPress.Keyboard keyboard() {
        return mSurfaceKeyboard;
    }

}
