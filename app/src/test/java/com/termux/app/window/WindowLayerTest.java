package com.termux.app.window;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import android.app.Application;
import android.content.Context;
import android.os.Build;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;

import com.termux.R;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

import java.util.HashSet;
import java.util.Set;

/** The window's layer table (ADR 0028 section 6) and where a runtime view joins it. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.P, application = Application.class)
public class WindowLayerTest {

    @Test
    public void theTableRunsBackToFrontFromGroundToNotices() {
        WindowLayer[] table = WindowLayer.values();
        assertEquals(6, table.length);
        assertEquals(WindowLayer.GROUND, table[0]);
        assertEquals(WindowLayer.PAGES, table[1]);
        assertEquals(WindowLayer.CHROME, table[2]);
        assertEquals(WindowLayer.SHEETS, table[3]);
        assertEquals(WindowLayer.EDITOR, table[4]);
        assertEquals(WindowLayer.NOTICES, table[5]);
    }

    @Test
    public void theLayerNumberIsTheOnlyOrderBetweenLayers() {
        for (int i = 0; i < WindowLayer.values().length; i++) {
            assertEquals(i, WindowLayer.values()[i].number());
        }
        assertTrue(WindowLayer.EDITOR.isAbove(WindowLayer.SHEETS));
        assertTrue(WindowLayer.NOTICES.isAbove(WindowLayer.EDITOR));
        assertFalse(WindowLayer.GROUND.isAbove(WindowLayer.PAGES));
        assertFalse(WindowLayer.SHEETS.isAbove(WindowLayer.SHEETS));
    }

    @Test
    public void everyLayerHasItsOwnHost() {
        Set<Integer> ids = new HashSet<>();
        for (WindowLayer layer : WindowLayer.values()) assertTrue(ids.add(layer.hostId()));
    }

    @Test
    public void aRuntimeViewJoinsItsLayersHost() {
        Context context = RuntimeEnvironment.getApplication();
        FrameLayout root = windowRoot(context, true);
        View view = new View(context);
        assertTrue(WindowLayers.add(id -> root.findViewById(id), WindowLayer.EDITOR, view,
            new FrameLayout.LayoutParams(1, 1)));
        assertSame(root.findViewById(R.id.window_layer_editor), view.getParent());
    }

    @Test
    public void aMissingHostFallsBackToTheWindowRootSoTheViewIsStillShown() {
        Context context = RuntimeEnvironment.getApplication();
        FrameLayout root = windowRoot(context, false);
        View view = new View(context);
        ViewGroup host = WindowLayers.host(id -> root.findViewById(id), WindowLayer.NOTICES);
        assertSame(root, host);
        assertTrue(WindowLayers.add(id -> root.findViewById(id), WindowLayer.NOTICES, view,
            new FrameLayout.LayoutParams(1, 1)));
        assertSame(root, view.getParent());
    }

    @Test
    public void withNoHostAtAllNothingIsAddedAndNothingThrows() {
        Context context = RuntimeEnvironment.getApplication();
        View view = new View(context);
        assertFalse(WindowLayers.add(id -> null, WindowLayer.SHEETS, view,
            new FrameLayout.LayoutParams(1, 1)));
        assertEquals(null, view.getParent());
    }

    @Test
    public void raisingWithinALayerMovesTheViewLastAmongItsSiblings() {
        Context context = RuntimeEnvironment.getApplication();
        FrameLayout host = new FrameLayout(context);
        View a = new View(context);
        View b = new View(context);
        host.addView(a);
        host.addView(b);
        WindowLayers.raiseWithin(a);
        assertSame(a, host.getChildAt(1));
        WindowLayers.raiseWithin(a);
        assertSame(a, host.getChildAt(1));
        assertNotNull(b.getParent());
    }

    /** A float joins the pages layer and stays under the editor layer, raised or re-attached. */
    @Test
    public void aFloatAddedOrReattachedStaysBelowTheEditorLayer() {
        Context context = RuntimeEnvironment.getApplication();
        FrameLayout root = windowRoot(context, true);
        FrameLayout editorCard = new FrameLayout(context);
        assertTrue(WindowLayers.add(id -> root.findViewById(id), WindowLayer.EDITOR, editorCard,
            new FrameLayout.LayoutParams(1, 1)));
        View floatWindow = new View(context);
        floatWindow.setZ(100f);
        assertTrue(WindowLayers.add(id -> root.findViewById(id), WindowLayer.PAGES, floatWindow,
            new FrameLayout.LayoutParams(1, 1)));
        ViewGroup pages = (ViewGroup) floatWindow.getParent();
        pages.removeView(floatWindow);
        pages.addView(floatWindow);
        WindowLayers.raiseWithin(floatWindow);
        assertEquals(WindowLayer.PAGES, WindowLayers.layerOf(floatWindow));
        assertEquals(WindowLayer.EDITOR, WindowLayers.layerOf(editorCard));
        assertTrue(WindowLayer.EDITOR.isAbove(WindowLayers.layerOf(floatWindow)));
        assertTrue(root.indexOfChild(pages) < root.indexOfChild(root.findViewById(WindowLayer.EDITOR.hostId())));
    }

    @Test
    public void standAboveMovesAViewFromBelowTheAnchorInTheSameHostAndLeavesWhatStandsOverIt() {
        Context context = RuntimeEnvironment.getApplication();
        FrameLayout host = new FrameLayout(context);
        View view = new View(context);
        View anchor = new View(context);
        View dock = new View(context);
        host.addView(view);
        host.addView(anchor);
        host.addView(dock);

        assertFalse(WindowLayers.standsAbove(host, anchor, view));
        assertTrue(WindowLayers.standAbove(host, anchor, view, new ViewGroup.LayoutParams(5, 6)));

        assertTrue(WindowLayers.standsAbove(host, anchor, view));
        assertEquals(0, host.indexOfChild(anchor));
        assertEquals(1, host.indexOfChild(view));
        assertEquals(2, host.indexOfChild(dock));
    }

    @Test
    public void standAboveLeavesAViewThatAlreadyStandsThereUntouched() {
        Context context = RuntimeEnvironment.getApplication();
        FrameLayout host = new FrameLayout(context);
        View anchor = new View(context);
        View view = new View(context);
        host.addView(anchor);
        host.addView(view, new FrameLayout.LayoutParams(7, 8));
        host.layout(0, 0, 100, 100);
        ViewGroup.LayoutParams before = view.getLayoutParams();

        assertTrue(WindowLayers.standAbove(host, anchor, view, new ViewGroup.LayoutParams(1, 1)));

        assertSame("not replaced", before, view.getLayoutParams());
        assertEquals(7, view.getLayoutParams().width);
        assertEquals(1, host.indexOfChild(view));
        assertFalse("nothing asked for a layout", host.isLayoutRequested());
    }

    @Test
    public void standAboveRefusesAnAnchorOutsideTheHost() {
        Context context = RuntimeEnvironment.getApplication();
        FrameLayout host = new FrameLayout(context);
        View view = new View(context);
        assertFalse(WindowLayers.standAbove(host, new View(context), view,
            new ViewGroup.LayoutParams(1, 1)));
        assertNull(view.getParent());
    }

    private static FrameLayout windowRoot(Context context, boolean withHosts) {
        FrameLayout root = new FrameLayout(context);
        root.setId(R.id.window_layers_root);
        if (withHosts) {
            for (WindowLayer layer : WindowLayer.values()) {
                FrameLayout host = new FrameLayout(context);
                host.setId(layer.hostId());
                root.addView(host);
            }
        }
        return root;
    }
}
