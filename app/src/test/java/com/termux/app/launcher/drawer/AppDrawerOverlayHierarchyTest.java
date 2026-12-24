package com.termux.app.launcher.drawer;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import android.app.Application;
import android.os.Build;
import android.view.View;

import com.termux.R;
import com.termux.app.TermuxActivity;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.ConscryptMode;
import org.robolectric.util.ReflectionHelpers;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.P, application = Application.class)
@ConscryptMode(ConscryptMode.Mode.OFF)
public class AppDrawerOverlayHierarchyTest {

    @Test public void drawerHostRemainsASiblingOutsideTheKeyboardsContainer() {
        TermuxActivity activity = Robolectric.buildActivity(TermuxActivity.class).get();
        activity.setContentView(R.layout.activity_termux);
        View host = activity.findViewById(R.id.app_drawer_host);
        View keyboard = activity.findViewById(R.id.docked_keyboard_host);
        View contentRoot = activity.findViewById(R.id.activity_termux_root_relative_layout);
        // The drawer stands in the sheets layer, a sibling of the body that holds the keyboard.
        assertSame(activity.findViewById(R.id.window_layer_sheets), host.getParent());
        assertSame(((View) host.getParent()).getParent(), contentRoot.getParent());
        assertTrue(isDescendant(keyboard, contentRoot));
        assertFalse(isDescendant(host, keyboard));
        assertFalse(isDescendant(keyboard, host));
    }

    @Test public void pagerDotsAndCategoriesAreCreatedOnlyInsideThePlanesContentHost() {
        TermuxActivity activity = Robolectric.buildActivity(TermuxActivity.class).get();
        activity.setContentView(R.layout.activity_termux);
        AppDrawerController controller = activity.getAppDrawerController();
        assertTrue((Boolean) ReflectionHelpers.callInstanceMethod(controller, "bindViews"));
        AppDrawerPlaneView plane = ReflectionHelpers.getField(controller, "mPlane");
        AppDrawerContentView content = ReflectionHelpers.getField(controller, "mContent");
        assertSame(plane.getContentHost(), content.getParent());
        assertSame(content, content.getHorizontalPager().getParent());
        assertSame(content, content.getPageIndicator().getParent());
        assertSame(content, content.getCategoryView().getParent());
        assertSame(content.getCategoryView(), content.getCategoryView().getOverview().getParent());
        assertSame(content.getCategoryView(), content.getCategoryView().getDetailList().getParent());
        assertEquals(1, plane.getContentHost().getChildCount());
    }

    private static boolean isDescendant(View possibleChild, View possibleParent) {
        android.view.ViewParent parent = possibleChild.getParent();
        while (parent instanceof View) {
            if (parent == possibleParent) return true;
            parent = parent.getParent();
        }
        return false;
    }
}
