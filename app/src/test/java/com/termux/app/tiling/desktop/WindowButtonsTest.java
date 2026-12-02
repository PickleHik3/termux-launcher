package com.termux.app.tiling.desktop;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.app.Application;
import android.os.Build;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;

import com.termux.R;
import com.termux.app.launcher.popup.LayerPopupWindow;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.ConscryptMode;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = {Build.VERSION_CODES.P}, qualifiers = "w411dp-h891dp-xxhdpi", application = Application.class)
@ConscryptMode(ConscryptMode.Mode.OFF)
public class WindowButtonsTest {

    @Test
    public void popupStaysAnchoredInRtl() {
        Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        FrameLayout root = new FrameLayout(activity);
        root.setId(R.id.window_layers_root);
        FrameLayout sheets = new FrameLayout(activity);
        sheets.setId(R.id.window_layer_sheets);
        View owner = new View(activity);
        owner.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        FrameLayout.LayoutParams at = new FrameLayout.LayoutParams(500, 200);
        at.leftMargin = 100;
        at.topMargin = 300;
        sheets.addView(owner, at);
        root.addView(sheets, new FrameLayout.LayoutParams(720, 1280));
        activity.setContentView(root, new ViewGroup.LayoutParams(720, 1280));
        org.robolectric.shadows.ShadowLooper.idleMainLooper();

        float density = activity.getResources().getDisplayMetrics().density;
        TitleBar.Box bar = new TitleBar.Box(0f, 0f, 500f, 24f * density);
        TitleBar.Box pill = new TitleBar.Box(400f, 2f, 490f, 22f * density);
        TitleBar.Box box = TitleBar.buttons(500f, bar, pill, density, false, 4);
        int w = Math.round(box.width());

        assertEquals("a physical left, not START", Gravity.LEFT,
            Gravity.getAbsoluteGravity(WindowButtons.POPUP_GRAVITY, View.LAYOUT_DIRECTION_RTL)
                & Gravity.HORIZONTAL_GRAVITY_MASK);

        int[] origin = new int[2];
        owner.getLocationInWindow(origin);
        int x = origin[0] + Math.round(box.left);
        View content = new View(activity);
        LayerPopupWindow popup = new LayerPopupWindow(owner, content, w, Math.round(box.height()));
        popup.setAnimationStyle(0);
        popup.showAtLocation(owner, WindowButtons.POPUP_GRAVITY, x, origin[1] + Math.round(box.top));
        org.robolectric.shadows.ShadowLooper.idleMainLooper();

        int[] sheetsAt = new int[2];
        sheets.getLocationInWindow(sheetsAt);
        View slab = (View) content.getParent();
        assertEquals("the slab stands at the computed x", x - sheetsAt[0], slab.getTranslationX(), 0.5f);
        float left = slab.getTranslationX() + sheetsAt[0];
        assertTrue("every action inside the viewport", left >= 0f && left + w <= 720f);
    }

    @Test
    public void externalDismissClearsPopupContent() throws Exception {
        Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        FrameLayout root = new FrameLayout(activity);
        View owner = new View(activity);
        root.addView(owner, new FrameLayout.LayoutParams(500, 200));
        activity.setContentView(root, new ViewGroup.LayoutParams(720, 1280));
        org.robolectric.shadows.ShadowLooper.idleMainLooper();
        float density = activity.getResources().getDisplayMetrics().density;
        TitleBar.Box bar = new TitleBar.Box(0f, 0f, 500f, 24f * density);
        TitleBar.Box pill = new TitleBar.Box(400f, 2f, 490f, 22f * density);
        TitleBar.Box box = TitleBar.buttons(500f, bar, pill, density, false, 4);
        WindowButtons buttons = new WindowButtons(owner);
        buttons.show(box, pill, new TilingTabStrip.Button[] {TilingTabStrip.Button.CLOSE}, false, b -> { });
        assertTrue(buttons.holdsContent());
        java.lang.reflect.Field f = WindowButtons.class.getDeclaredField("mPopup");
        f.setAccessible(true);
        android.widget.PopupWindow popup = (android.widget.PopupWindow) f.get(buttons);

        popup.dismiss();
        org.robolectric.shadows.ShadowLooper.idleMainLooper();

        org.junit.Assert.assertFalse("Back or an outside tap released the slab, row and grow", buttons.holdsContent());
    }
}
