package com.termux.app.statusbar;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import androidx.annotation.NonNull;

import com.termux.app.page.PageKind;
import com.termux.app.wall.pageswitch.MarkControls.Control;
import com.termux.app.wall.pageswitch.PageBarModel;

import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

public class WindowControlRouterTest {

    private final List<String> calls = new ArrayList<>();
    private final WindowControlRouter router = new WindowControlRouter(
        new WindowControlRouter.Actions() {
            @Override public void closeDisplay(int pageId) { calls.add("close display " + pageId); }
            @Override public void toggleMaximise(@NonNull PageBarModel.Target target) {
                calls.add("maximise " + target.pageId + ":" + target.index);
            }
        });

    /** Home 1, the Terminal page (2) with a terminal window and a Linux window, a Display page (3). */
    private static List<PageBarModel.Entry> entries() {
        PageBarModel.Input in = new PageBarModel.Input();
        in.pages = Arrays.asList(new PageBarModel.Page(1, PageKind.HOME, null),
            new PageBarModel.Page(2, PageKind.TERMINAL, null),
            new PageBarModel.Page(3, PageKind.DISPLAY, null));
        in.windowNames = Arrays.asList(null, "gimp");
        in.linuxWindows = new boolean[] {false, true};
        in.displayRunning = true;
        in.currentPageId = 1;
        return PageBarModel.build(in).entries();
    }

    private static PageBarModel.Entry of(PageKind kind) {
        for (PageBarModel.Entry e : entries()) if (e.kind == kind) return e;
        throw new AssertionError(kind);
    }

    @Test public void closeAndMaximiseReachTheDisplayPageAndMaximiseAnyRowWindow() {
        router.onWindowControl(of(PageKind.DISPLAY), Control.CLOSE, 0, 0, -1);
        router.onWindowControl(of(PageKind.DISPLAY), Control.MAXIMISE, 0, 0, -1);
        router.onWindowControl(of(PageKind.TERMINAL), Control.MAXIMISE, 0, 0, -1);
        router.onWindowControl(of(PageKind.LINUX), Control.MAXIMISE, 0, 0, -1);
        assertEquals(Arrays.asList("close display 3", "maximise 3:-1", "maximise 2:0",
            "maximise 2:1"), calls);
    }

    @Test public void everythingElseIsLeftToTrmxsOwnControls() {
        router.onWindowControl(of(PageKind.TERMINAL), Control.CLOSE, 0, 0, -1);
        router.onWindowControl(of(PageKind.LINUX), Control.MINIMISE, 0, 0, -1);
        router.onWindowControl(of(PageKind.LINUX), Control.MOVE, 10, 20, 3);
        router.onWindowControl(of(PageKind.LINUX), Control.SCALE, 0, 0, -1);
        router.onWindowControl(of(PageKind.DISPLAY), Control.MINIMISE, 0, 0, -1);
        router.onWindowControl(of(PageKind.HOME), Control.CLOSE, 0, 0, -1);
        assertTrue(calls.toString(), calls.isEmpty());
    }

    @Test public void closeAsksOnlyWhileAPaneRunsSomething() {
        assertFalse("every pane at its prompt",
            WindowControlRouter.asksBeforeClose(new Boolean[] {true, true}));
        assertFalse("unknown reads as idle",
            WindowControlRouter.asksBeforeClose(new Boolean[] {null, true}));
        assertFalse("no resolver", WindowControlRouter.asksBeforeClose(null));
        assertTrue("one pane busy",
            WindowControlRouter.asksBeforeClose(new Boolean[] {true, false}));
    }

    /** A pane's close question names its program, not the shell's title with its folder (pong 2026-12-12). */
    @Test
    public void aPanesCloseAsksAboutItsProgram() {
        assertEquals("sleep", WindowControlRouter.closeAskName("sleep", "sleep 600 ~"));
        assertEquals("htop", WindowControlRouter.closeAskName(null, "htop"));
        assertEquals("htop", WindowControlRouter.closeAskName("", "htop"));
        assertNull(WindowControlRouter.closeAskName(null, ""));
        assertNull(WindowControlRouter.closeAskName(null, null));
    }
}
