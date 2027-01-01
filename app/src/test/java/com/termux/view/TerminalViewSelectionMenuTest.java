package com.termux.view;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import android.graphics.Rect;
import android.os.SystemClock;
import android.view.ActionMode;
import android.view.Menu;
import android.view.MenuItem;
import android.view.MotionEvent;
import android.view.View;
import android.widget.FrameLayout;

import com.termux.terminal.TerminalEmulator;
import com.termux.terminal.TerminalSession;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

import java.lang.reflect.Proxy;
import java.nio.charset.StandardCharsets;

/**
 * Android puts the Copy menu beside the rect the selection reports, so that rect has to hold the word
 * a finger is on. With the text starting below a bar over the pane's top it did not, and the menu
 * covered the word.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
public class TerminalViewSelectionMenuTest {

    private static final int BAR_PX = 126;
    private static final int ROW = 1;
    private static final int LAST_COLUMN_OF_WORD = 4;

    private ActionMode.Callback mMenu;

    @Test public void theMenuStandsBesideTheHeldWordUnderATopBar() {
        TerminalView view = new TerminalView(RuntimeEnvironment.getApplication(), null);
        FrameLayout pane = new FrameLayout(view.getContext()) {
            @Override public ActionMode startActionModeForChild(View child, ActionMode.Callback callback, int type) {
                mMenu = callback;
                return null;
            }
        };
        pane.addView(view);
        view.setTerminalViewClient(silentClient());
        view.setTextSize(24);
        view.setFocusableInTouchMode(true);
        view.layout(0, 0, 400, 900);
        RunningSession session = new RunningSession();
        view.attachSession(session);
        view.setTextTopInsetPx(BAR_PX);
        byte[] text = "first\r\nfonts and more".getBytes(StandardCharsets.UTF_8);
        session.emulator.append(text, text.length);
        view.onScreenUpdated();

        int x = Math.round((view.getPointX(LAST_COLUMN_OF_WORD) + view.getPointX(LAST_COLUMN_OF_WORD + 1)) / 2f);
        int y = Math.round((view.getPointY(ROW) + view.getPointY(ROW + 1)) / 2f)
            + view.mRenderer.getFontLineSpacingAndAscent();
        long now = SystemClock.uptimeMillis();
        MotionEvent hold = MotionEvent.obtain(now, now, MotionEvent.ACTION_DOWN, x, y, 0);
        view.startTextSelectionMode(hold);
        hold.recycle();

        assertNotNull("a hold on a word opens the menu", mMenu);
        Rect beside = new Rect();
        ((ActionMode.Callback2) mMenu).onGetContentRect(null, view, beside);
        assertTrue("the finger at " + x + "," + y + " is on the word, the menu keeps clear of " + beside,
            beside.contains(x, y));
    }

    /**
     * A pane whose program reads the mouse can have its sideways swipes sent to it, or back; the
     * menu a hold opens offers it, and only where there is something to choose.
     */
    @Test public void theMenuOffersThePanesSwipesOnlyWhereThereIsAChoice() {
        CharSequence[] label = {null};
        TerminalView[] asked = {null};
        TerminalView view = new TerminalView(RuntimeEnvironment.getApplication(), null);
        FrameLayout pane = new FrameLayout(view.getContext()) {
            @Override public ActionMode startActionModeForChild(View child, ActionMode.Callback callback, int type) {
                mMenu = callback;
                return null;
            }
        };
        pane.addView(view);
        view.setTerminalViewClient((TerminalViewClient) Proxy.newProxyInstance(
            TerminalViewClient.class.getClassLoader(), new Class<?>[] {TerminalViewClient.class},
            (proxy, method, args) -> {
                if (method.getName().equals("swipesActionLabel")) return label[0];
                if (method.getName().equals("onSwipesAction")) asked[0] = (TerminalView) args[0];
                Class<?> type = method.getReturnType();
                if (type == boolean.class) return false;
                if (type == int.class) return 0;
                if (type == float.class) return 1f;
                return null;
            }));
        view.setTextSize(24);
        view.setFocusableInTouchMode(true);
        view.layout(0, 0, 400, 900);
        view.attachSession(new RunningSession());

        assertNull("nothing to choose, no item", itemNamed(menuOfAHold(view), "Send swipes to program"));

        label[0] = "Send swipes to program";
        MenuItem swipes = itemNamed(menuOfAHold(view), "Send swipes to program");
        assertNotNull(swipes);
        mMenu.onActionItemClicked(null, swipes);
        assertSame("the held pane's own swipes", view, asked[0]);
        assertFalse("the menu goes with the tap", view.isSelectingText());
    }

    /** The menu a selection opens, as Android fills it. */
    private Menu menuOfAHold(TerminalView view) {
        if (view.isSelectingText()) view.stopTextSelectionMode();
        mMenu = null;
        view.selectAllText();
        assertNotNull(mMenu);
        Menu menu = new android.widget.PopupMenu(view.getContext(), view).getMenu();
        mMenu.onCreateActionMode(null, menu);
        return menu;
    }

    private static MenuItem itemNamed(Menu menu, String title) {
        for (int i = 0; i < menu.size(); i++)
            if (title.contentEquals(menu.getItem(i).getTitle())) return menu.getItem(i);
        return null;
    }

    private static TerminalViewClient silentClient() {
        return (TerminalViewClient) Proxy.newProxyInstance(TerminalViewClient.class.getClassLoader(),
            new Class<?>[] {TerminalViewClient.class}, (proxy, method, args) -> {
                Class<?> type = method.getReturnType();
                if (type == boolean.class) return false;
                if (type == int.class) return 0;
                if (type == float.class) return 1f;
                return null;
            });
    }

    /** A session whose program runs, without a process. */
    private static final class RunningSession extends TerminalSession {
        final TerminalEmulator emulator = new TerminalEmulator(this, false, 80, 24, 10, 20, 2000, null);

        RunningSession() {
            super("/bin/sh", "/", new String[0], new String[0], 2000, null);
        }

        @Override public void onColorsChanged() {}

        @Override public TerminalEmulator getEmulator() {
            return emulator;
        }

        @Override public void updateSize(int columns, int rows, int cellWidth, int cellHeight) {
            emulator.resize(columns, rows, cellWidth, cellHeight);
        }
    }
}
