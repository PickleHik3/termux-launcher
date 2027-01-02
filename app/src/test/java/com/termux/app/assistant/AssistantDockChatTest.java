package com.termux.app.assistant;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.app.Application;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.FrameLayout;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.assistant.link.CodingAgent;
import com.termux.app.page.PageHost;
import com.termux.app.page.PlaceLine;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import org.robolectric.shadows.ShadowLooper;

import java.util.Collections;

/** The page's chat open in the Dock of another place: who has its view, and every way it is put away. */
@RunWith(RobolectricTestRunner.class)
@Config(application = Application.class, qualifiers = "w411dp-h891dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class AssistantDockChatTest {

    private Activity activity;
    private FrameLayout screen;
    private OtherAgentSettings agents;
    @Nullable private AssistantPageView page;
    @Nullable private Runnable wanted;
    private boolean away = true;
    private int opened, closed, wentToPage;
    private boolean typing;
    private final Dock dock = new Dock();
    private AssistantDockChat chat;

    /** The Dock's place for it, along the screen's foot. */
    private final class Dock implements PlaceLine {
        @Nullable View line;
        boolean whole;

        @Override
        public void setLine(@Nullable View next, boolean whole) {
            if (line != null) screen.removeView(line);
            line = next;
            this.whole = whole;
            if (next != null) screen.addView(next, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM));
        }

        @Override public void setSeat(@NonNull Seat seat) { }
    }

    @Before
    public void setUp() {
        activity = Robolectric.buildActivity(Activity.class).setup().get();
        activity.setTheme(com.google.android.material.R.style.Theme_Material3_DayNight_NoActionBar);
        screen = new FrameLayout(activity);
        activity.setContentView(screen, new ViewGroup.LayoutParams(1080, 2000));
        // One that reads files and terminals, with nothing to install or to sign in to.
        agents = new OtherAgentSettings(activity);
        agents.setOn(true);
        agents.setPicked(new AgentPick(CodingAgent.CLAUDE, null, null));
        page = new AssistantPageView(activity, new PageHost() {
            @Override public void fieldFocusChanged(boolean focused) { }
            @Override public boolean lowerKeyboard() { return true; }
            @Override public boolean keyboardUp() { return false; }
        });
        chat = new AssistantDockChat(activity, dock, new AssistantDockChat.Host() {
            @Override public AssistantPageView lend(@NonNull Runnable give) {
                if (page == null) return null;
                away = false;
                wanted = give;
                return page;
            }
            @Override public void takeBack() { away = true; }
            @Override public int roomPx() { return 1800; }
            @Override public boolean typing() { return typing; }
            @Override public void goToPage() { wentToPage++; }
            @Override public void changed(boolean open) {
                if (open) opened++;
                else {
                    closed++;
                    dock.setLine(null, false);
                }
            }
        });
    }

    @After
    public void tearDown() {
        chat.close();
        agents.setPicked(null);
        agents.setOn(false);
        for (OpenTerminal each : AssistantShells.shared().sharedWith(AssistantShells.NEW_CHAT))
            AssistantShells.shared().unshare(AssistantShells.NEW_CHAT, each.shell);
    }

    private void lay() {
        ShadowLooper.idleMainLooper();
        screen.measure(View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(2000, View.MeasureSpec.EXACTLY));
        screen.layout(0, 0, 1080, 2000);
    }

    private static MotionEvent touch(int action, long at, float x, float y) {
        return MotionEvent.obtain(0, at, action, x, y, 0);
    }

    /** As the window sees it: first who watches, then who is under the finger. */
    private void finger(int action, long at, float x, float y) {
        MotionEvent e = touch(action, at, x, y);
        chat.watch(e);
        screen.dispatchTouchEvent(e);
        e.recycle();
    }

    private static AssistantSeen sees(OpenTerminal... terminals) {
        return new AssistantSeen(java.util.Arrays.asList(terminals));
    }

    @Test
    public void lookedIntoItTakesTheRowsPlaceAndGivesTheViewBackWhole() {
        assertTrue(chat.lookIn(0L));
        assertTrue(chat.isOpen());
        assertFalse(chat.isCalled());
        assertFalse(away);
        assertTrue("in the place of the rows", dock.whole);
        assertSame(dock.line, page.getParent());
        lay();
        assertTrue("half of the room at most: " + dock.line.getHeight(), dock.line.getHeight() <= 900);
        chat.close();
        assertTrue(away);
        assertNull(page.getParent());
        assertEquals("1 1", opened + " " + closed);
        chat.close();
        assertEquals("once", 1, closed);
    }

    @Test
    public void withNoPageThereIsNothingToOpen() {
        page = null;
        assertFalse(chat.call(sees(), page -> { }));
        assertFalse(chat.lookIn(3L));
        assertNull(dock.line);
        assertFalse(chat.onBack());
        assertEquals(0, opened);
    }

    @Test
    public void aCallWithNothingWrittenGoesWithOneBackAndOneWithWordsKeepsThem() {
        assertTrue(chat.call(sees(), page -> { }));
        assertTrue(chat.isCalled());
        assertTrue(chat.onBack());
        assertFalse(chat.isOpen());

        assertTrue(chat.call(sees(), page -> { }));
        EditText field = page.controllerForTest() == null ? null : fieldIn(page);
        assertNotNull(field);
        field.setText("why did it fail");
        chat.close();
        assertEquals("what was typed stays", "why did it fail", field.getText().toString());
    }

    @Nullable
    private static EditText fieldIn(View view) {
        if (view instanceof EditText) return (EditText) view;
        if (!(view instanceof ViewGroup)) return null;
        for (int i = 0; i < ((ViewGroup) view).getChildCount(); i++) {
            EditText found = fieldIn(((ViewGroup) view).getChildAt(i));
            if (found != null) return found;
        }
        return null;
    }

    /** Seen on an emulator on 2027-01-02: the keyboard came up under a card with no field, and nothing said what it asked. */
    @Test
    public void aNewUserIsAskedWhoAnswersHereTooAndBackGoesFromTheKeyToThat() {
        AssistantFirstStart start = AssistantFirstStart.of(activity);
        AssistantFirstStart.Step was = start.step();
        agents.setPicked(null);
        start.to(AssistantFirstStart.Step.WHO);
        try {
            assertTrue(chat.call(sees(), AssistantPageView::write));
            page.controllerForTest().onShown();
            page.write();
            lay();
            assertFalse("no field to type in", page.isTyping());
            String asks = activity.getString(com.termux.R.string.assistant_first_provider);
            assertNotNull(text(page, activity.getString(com.termux.R.string.assistant_first_who)));
            View row = text(page, activity.getString(com.termux.R.string.assistant_first_api));
            while (!row.hasOnClickListeners()) row = (View) row.getParent();
            row.performClick();
            assertNull(text(page, asks));
            assertTrue(chat.onBack());
            assertTrue(chat.isOpen());
            assertNotNull(text(page, asks));
            assertTrue(chat.onBack());
            assertFalse(chat.isOpen());
        } finally {
            start.to(was);
        }
    }

    @Nullable
    private static View text(View in, String words) {
        if (in instanceof android.widget.TextView && words.contentEquals(((android.widget.TextView) in).getText())) return in;
        if (in instanceof ViewGroup) for (int i = 0; i < ((ViewGroup) in).getChildCount(); i++) {
            View found = text(((ViewGroup) in).getChildAt(i), words);
            if (found != null) return found;
        }
        return null;
    }

    @Test
    public void theTerminalsInSightAreSharedForTheCallAndTakenBackWhenNothingIsAsked() {
        PretendBash mine = new PretendBash(true, 0), theirs = new PretendBash(true, 0);
        OpenTerminal shared = new OpenTerminal(mine, "notes", 1, null), seen = new OpenTerminal(theirs, "build", 1, null);
        AssistantShells.shared().share(AssistantShells.NEW_CHAT, shared);
        chat.call(sees(shared, seen), page -> { });
        assertEquals(2, AssistantShells.shared().sharedWith(AssistantShells.NEW_CHAT).size());
        chat.close();
        assertEquals("the one the user shared stays", Collections.singletonList(mine), shells());
    }

    private static java.util.List<Object> shells() {
        java.util.List<Object> all = new java.util.ArrayList<>();
        for (OpenTerminal each : AssistantShells.shared().sharedWith(AssistantShells.NEW_CHAT)) all.add(each.shell);
        return all;
    }

    @Test
    public void aTapOverTheDockPutsItAwayAndADragThereDoesNot() {
        chat.lookIn(0L);
        lay();
        finger(MotionEvent.ACTION_DOWN, 0, 500, 300);
        finger(MotionEvent.ACTION_MOVE, 40, 500, 600);
        finger(MotionEvent.ACTION_UP, 80, 500, 600);
        lay();
        assertTrue("the terminal was scrolled", chat.isOpen());
        finger(MotionEvent.ACTION_DOWN, 0, 500, 1980);
        finger(MotionEvent.ACTION_UP, 40, 500, 1980);
        lay();
        assertTrue("a tap in it is its own", chat.isOpen());
        finger(MotionEvent.ACTION_DOWN, 0, 500, 300);
        finger(MotionEvent.ACTION_UP, 40, 500, 300);
        lay();
        assertFalse(chat.isOpen());
    }

    @Test
    public void aSwipeDownInItPutsItAwayAndNoneIsLeftToTheDock() {
        chat.lookIn(0L);
        lay();
        assertTrue("the Dock's own swipe", dock.line.canScrollVertically(1) && dock.line.canScrollVertically(-1));
        float top = 2000 - dock.line.getHeight() + 6;
        finger(MotionEvent.ACTION_DOWN, 0, 500, top);
        for (int i = 1; i <= 8; i++) finger(MotionEvent.ACTION_MOVE, i * 16, 500, top + i * 30);
        finger(MotionEvent.ACTION_UP, 160, 500, top + 240);
        lay();
        assertFalse(chat.isOpen());
    }

    /** One finger stays where it was put while another one comes and goes, or swipes. */
    @Test
    public void aSecondFingerNeitherTapsNorSwipesItAway() {
        chat.lookIn(0L);
        lay();
        int second = 1 << MotionEvent.ACTION_POINTER_INDEX_SHIFT;
        fingers(MotionEvent.ACTION_DOWN, 0, 500, 300);
        fingers(MotionEvent.ACTION_POINTER_DOWN | second, 10, 500, 300, 700, 300);
        fingers(MotionEvent.ACTION_POINTER_UP | second, 30, 500, 300, 700, 300);
        fingers(MotionEvent.ACTION_UP, 40, 500, 300);
        lay();
        assertTrue("two fingers are no tap", chat.isOpen());
        float top = 2000 - dock.line.getHeight() + 6;
        fingers(MotionEvent.ACTION_DOWN, 0, 300, top);
        fingers(MotionEvent.ACTION_POINTER_DOWN | second, 10, 300, top, 700, top);
        for (int i = 1; i <= 8; i++) fingers(MotionEvent.ACTION_MOVE, 10 + i * 16, 300, top, 700, top + i * 30);
        // The one that rested lifts: what the other one does after is nobody's.
        fingers(MotionEvent.ACTION_POINTER_UP, 160, 300, top, 700, top + 240);
        lay();
        assertTrue("the first one did not swipe", chat.isOpen());
    }

    private void fingers(int action, long at, float... xy) {
        MotionEvent.PointerProperties[] who = new MotionEvent.PointerProperties[xy.length / 2];
        MotionEvent.PointerCoords[] where = new MotionEvent.PointerCoords[who.length];
        for (int i = 0; i < who.length; i++) {
            who[i] = new MotionEvent.PointerProperties();
            who[i].id = i;
            where[i] = new MotionEvent.PointerCoords();
            where[i].x = xy[2 * i];
            where[i].y = xy[2 * i + 1];
        }
        MotionEvent e = MotionEvent.obtain(0, at, action, who.length, who, where, 0, 0, 1f, 1f, 0, 0, android.view.InputDevice.SOURCE_TOUCHSCREEN, 0);
        chat.watch(e);
        screen.dispatchTouchEvent(e);
        e.recycle();
    }

    @Test
    public void theWallTakesTheViewWhenItNeedsItAndTheCornerButtonGoesThere() {
        chat.lookIn(0L);
        wanted.run();
        assertFalse(chat.isOpen());
        assertTrue(away);
        assertEquals(0, wentToPage);
        chat.lookIn(0L);
        chat.openPage();
        assertFalse(chat.isOpen());
        assertEquals(1, wentToPage);
    }

    /** A time picked in "Later" took the chats out of the Dock while they counted as open, and the Chats button did nothing. */
    @Test
    public void aCardOverTheChatsLeavesThemThereWhenItGoesAndGoesWithThem() throws InterruptedException {
        chat.lookIn(0L);
        lay();
        AssistantPageController controller = page.controllerForTest();
        AssistantPopupCard over = org.robolectric.util.ReflectionHelpers.getField(controller, "popup");
        controller.openChats();
        for (int i = 0; i < 100 && !shows(page, AssistantChatsView.class); i++) {
            Thread.sleep(20L);
            ShadowLooper.idleMainLooper(40, java.util.concurrent.TimeUnit.MILLISECONDS);
        }
        assertTrue(shows(page, AssistantChatsView.class));
        later(over);
        over.dismiss();
        assertTrue("a time was picked", shows(page, AssistantChatsView.class));
        later(over);
        assertTrue(chat.onBack());
        assertFalse("Back closes the one on top", over.isShowing());
        assertTrue(shows(page, AssistantChatsView.class));
        later(over);
        controller.onChats(page);
        assertFalse("the Chats button goes to the chats", over.isShowing());
        assertTrue(shows(page, AssistantChatsView.class));
        later(over);
        controller.onFieldFocused(true);
        assertFalse("the list went, and what was over it", over.isShowing());
        assertFalse(shows(page, AssistantChatsView.class));
        assertFalse(shows(page, Later.class));
    }

    private static final class Later extends View {
        Later(Activity activity) { super(activity); }
    }

    private void later(AssistantPopupCard over) {
        over.show(new Later(activity), AssistantPopupCard.Anchor.of(page), 260f, "Later", AssistantUi.Palette.read(page), null);
        assertTrue(shows(page, Later.class));
        assertFalse("one place for both", shows(page, AssistantChatsView.class));
    }

    private static boolean shows(View in, Class<?> kind) {
        if (kind.isInstance(in)) return true;
        if (in instanceof ViewGroup) for (int i = 0; i < ((ViewGroup) in).getChildCount(); i++)
            if (shows(((ViewGroup) in).getChildAt(i), kind)) return true;
        return false;
    }

    @Test
    public void overTheKeyboardSomeOfThePlaceStaysInSight() {
        typing = false;
        assertEquals(900, chat.mostPx(false));
        assertTrue("a card has more to show at once", chat.mostPx(true) > 900);
        typing = true;
        assertEquals(1800 - AssistantUi.dp(activity, 104), chat.mostPx(false));
    }
}
