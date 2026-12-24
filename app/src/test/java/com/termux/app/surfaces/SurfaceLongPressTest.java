package com.termux.app.surfaces;

import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.app.Application;
import android.content.Context;
import android.os.Build;
import android.os.Looper;
import android.os.SystemClock;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.PopupWindow;
import android.widget.TextView;

import androidx.annotation.NonNull;

import com.termux.R;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.ConscryptMode;

import java.time.Duration;

/** The surface popup as a finger meets it. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.P, qualifiers = "w411dp-h891dp-xxhdpi", application = Application.class)
@ConscryptMode(ConscryptMode.Mode.OFF)
public class SurfaceLongPressTest {

    /** Hide used to write a layout nothing on Home reads: the Dock's own choice puts them away. */
    @Test
    public void hidePutsHomesSideLettersAway() {
        Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        activity.setTheme(R.style.Theme_TermuxActivity_DayNight_NoActionBar);
        FrameLayout root = new FrameLayout(activity);
        View letters = new View(activity);
        letters.setId(R.id.place_az_bar_host);
        root.addView(letters, new FrameLayout.LayoutParams(100, 1000));
        activity.setContentView(root);
        Shadows.shadowOf(Looper.getMainLooper()).idle();

        Host host = new Host(activity, root);
        SurfaceLongPress popup = new SurfaceLongPress(host);
        int[] at = new int[2];
        letters.getLocationOnScreen(at);
        long now = SystemClock.uptimeMillis();
        MotionEvent down = MotionEvent.obtain(now, now, MotionEvent.ACTION_DOWN, at[0] + 50, at[1] + 500, 0);
        popup.onWindowTouch(down);
        down.recycle();
        Shadows.shadowOf(Looper.getMainLooper())
            .idleFor(Duration.ofMillis(ViewConfiguration.getLongPressTimeout() + 50));
        PopupWindow card = Shadows.shadowOf(activity.getApplication()).getLatestPopupWindow();
        assertNotNull("the popup is up", card);
        View hide = find(card.getContentView(), activity.getString(R.string.surface_popup_hide));
        assertNotNull(hide);
        while (!hide.hasOnClickListeners()) hide = (View) hide.getParent();
        hide.performClick();
        Shadows.shadowOf(Looper.getMainLooper()).idle();

        assertTrue(host.lettersHidden);
    }

    private static View find(View view, String text) {
        if (view instanceof TextView && text.contentEquals(((TextView) view).getText())) return view;
        if (!(view instanceof ViewGroup)) return null;
        for (int i = 0; i < ((ViewGroup) view).getChildCount(); i++) {
            View found = find(((ViewGroup) view).getChildAt(i), text);
            if (found != null) return found;
        }
        return null;
    }

    private static final class Host implements SurfaceLongPress.Host {
        private final Activity mActivity;
        private final View mRoot;
        boolean lettersHidden;

        Host(Activity activity, View root) {
            mActivity = activity;
            mRoot = root;
        }

        @NonNull @Override public Context context() { return mActivity; }
        @NonNull @Override public View root() { return mRoot; }
        @Override public View findView(int id) { return mActivity.findViewById(id); }
        @Override public boolean pressBlocked(float rawX, float rawY) { return false; }
        @Override public void cancelViewStream(@NonNull MotionEvent cancel) { }
        @Override public void openCard(@NonNull EditorDoor door) { }
        @Override public void hideLetters() { lettersHidden = true; }
        @Override public SurfaceLongPress.Keyboard keyboard() { return null; }
    }
}
