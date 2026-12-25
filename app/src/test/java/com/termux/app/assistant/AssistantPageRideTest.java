package com.termux.app.assistant;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.robolectric.Shadows.shadowOf;

import android.app.Activity;
import android.app.Application;
import android.os.Looper;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.page.PageHost;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;

import java.time.Duration;

/** The Assistant page's foot riding the keyboard, and the Chats list sliding over the chat. */
@RunWith(RobolectricTestRunner.class)
@Config(application = Application.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class AssistantPageRideTest {

    private static final int WIDTH = 1080;

    private AssistantPageView page() {
        Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        activity.setTheme(com.google.android.material.R.style.Theme_Material3_DayNight_NoActionBar);
        AssistantPageView view = new AssistantPageView(activity, PageHost.NONE);
        activity.setContentView(view, new ViewGroup.LayoutParams(WIDTH, 1800));
        view.measure(View.MeasureSpec.makeMeasureSpec(WIDTH, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(1800, View.MeasureSpec.EXACTLY));
        view.layout(0, 0, WIDTH, 1800);
        return view;
    }

    @Nullable
    private static <T extends View> T first(@NonNull View view, @NonNull Class<T> type) {
        if (type.isInstance(view)) return type.cast(view);
        if (!(view instanceof ViewGroup)) return null;
        ViewGroup group = (ViewGroup) view;
        for (int i = 0; i < group.getChildCount(); i++) {
            T found = first(group.getChildAt(i), type);
            if (found != null) return found;
        }
        return null;
    }

    @Test public void theRideLiftsTheComposerByTheCutAndTheRestPutsItBack() {
        AssistantPageView view = page();
        AssistantChatView chat = first(view, AssistantChatView.class);
        assertNotNull(chat);
        AssistantComposer composer = chat.composer();
        int top = composer.getTop();

        view.setKeyboardRidePx(300);
        assertEquals("the composer stands on the cut", -300f, composer.getTranslationY(), 0f);
        assertEquals("nothing was laid out", top, composer.getTop());
        assertEquals("the thread stays", 0f, chat.thread().getTranslationY(), 0f);
        View room = (View) chat.thread().getParent();
        assertEquals("and ends where the lifted foot starts, so none of it shows under the composer",
            room.getHeight() - 300, room.getClipBounds().bottom);

        view.setKeyboardRidePx(0);
        assertEquals(0f, composer.getTranslationY(), 0f);
        assertNull(room.getClipBounds());
    }

    @Test public void theBandChangesOncePerRideAndNeverOnAFrameOfIt() {
        final boolean[] keyboard = new boolean[1];
        Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        activity.setTheme(com.google.android.material.R.style.Theme_Material3_DayNight_NoActionBar);
        AssistantPageView view = new AssistantPageView(activity, new PageHost() {
            @Override public void fieldFocusChanged(boolean focused) { }
            @Override public boolean keyboardUp() { return keyboard[0]; }
        });
        activity.setContentView(view, new ViewGroup.LayoutParams(WIDTH, 1800));
        AssistantChatView chat = first(view, AssistantChatView.class);
        assertNotNull(chat);
        relayout(view);
        int tall = chat.bandHeightPx();
        float cellDown = chat.botCellDp();
        assertEquals("rest, keyboard down: no step", 1f, chat.botScale(), 0f);

        // The ride's start: the first frame's cut asks the chat once for a layout with the keyboard
        // up (the page itself stays where it was), and the face is at its new pitch from it.
        keyboard[0] = true;
        view.setKeyboardRidePx(0);
        shadowOf(Looper.getMainLooper()).idle();
        relayout(view);
        // Android's keyboard moves some frames later: until it does, the face keeps its old size.
        view.setKeyboardRidePx(0);
        assertEquals(cellDown / 2f, chat.botCellDp(), 0.25f);
        assertEquals(true, chat.bandHeightPx() < tall);
        float small = chat.bandHeightPx();
        float from = chat.botScale();
        assertEquals("the face starts at the old size", cellDown / chat.botCellDp(), from, 0.001f);
        // A first ride has no span: it lands at once. A longer one then runs by the scale alone.
        view.setKeyboardRidePx(600);
        view.setKeyboardRidePx(300);
        float mid = chat.botScale();
        assertEquals(true, mid > 1f && mid < from);
        for (int cut = 0; cut <= 600; cut += 50) {
            view.setKeyboardRidePx(cut == 0 ? 1 : cut);
            assertEquals("no frame of the ride lays the bot out", false, chat.botView().isLayoutRequested());
            assertEquals(small, chat.bandHeightPx(), 0f);
        }
        // The landing: the page is laid out at its rest and the cut is 0; the scale is 1.
        view.setKeyboardRidePx(0);
        assertEquals(1f, chat.botScale(), 0f);
        assertEquals(small, chat.bandHeightPx(), 0f);
    }

    private static void relayout(@NonNull AssistantPageView view) {
        view.requestLayout();
        view.measure(View.MeasureSpec.makeMeasureSpec(WIDTH, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(1800, View.MeasureSpec.EXACTLY));
        view.layout(0, 0, WIDTH, 1800);
    }

    @Test public void aStripWithNoRoomOverTheKeyboardComesAndGoesWithTheRide() {
        AssistantPageView view = page();
        AssistantChatView chat = first(view, AssistantChatView.class);
        assertNotNull(chat);
        chat.notice().setVisibility(View.VISIBLE);
        chat.notice().setMinimumHeight(290);
        relayout(view);
        int spare = chat.thread().getHeight();

        view.setKeyboardRidePx(spare);
        assertEquals("it has room as far as the face", 1f, chat.notice().getAlpha(), 0f);
        view.setKeyboardRidePx(spare + 290);
        assertEquals("not over the face", 0f, chat.notice().getAlpha(), 0f);
        assertEquals("the composer always stands", 1f, chat.composer().getAlpha(), 0f);
        view.setKeyboardRidePx(0);
        assertEquals(1f, chat.notice().getAlpha(), 0f);
    }

    @Test public void aShortRoomKeepsTheComposerWholeAndTheStripsGiveWay() {
        AssistantPageView view = page();
        AssistantChatView chat = first(view, AssistantChatView.class);
        assertNotNull(chat);
        // The notice stands over the composer, as it does with no model.
        chat.notice().setVisibility(View.VISIBLE);
        chat.notice().setMinimumHeight(290);
        view.measure(View.MeasureSpec.makeMeasureSpec(2000, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(1800, View.MeasureSpec.EXACTLY));
        view.layout(0, 0, 2000, 1800);
        int tall = chat.composer().getHeight();
        // Landscape with the keyboard up (emulator 12-03): the top bar and the composer fit, the notice does not.
        int room = chat.getChildAt(0).getHeight() + tall + 100;
        view.measure(View.MeasureSpec.makeMeasureSpec(2000, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(room, View.MeasureSpec.EXACTLY));
        view.layout(0, 0, 2000, room);
        assertEquals("the composer keeps its height", tall, chat.composer().getHeight());
        assertEquals("the notice gave way", 0, chat.notice().getHeight());
        // The room grows back: the notice returns.
        view.measure(View.MeasureSpec.makeMeasureSpec(2000, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(1800, View.MeasureSpec.EXACTLY));
        view.layout(0, 0, 2000, 1800);
        assertEquals(tall, chat.composer().getHeight());
        org.junit.Assert.assertTrue("the notice is back", chat.notice().getHeight() >= 290);
    }

    @Test public void theChatMovesOutAsTheChatsListMovesInAndBack() {
        AssistantPageView view = page();
        AssistantChatView chat = first(view, AssistantChatView.class);
        AssistantChatsView chats = first(view, AssistantChatsView.class);
        assertNotNull(chat);
        assertNotNull(chats);
        // The header's first button opens the Chats list.
        View chatsButton = ((ViewGroup) chat.getChildAt(0)).getChildAt(0);
        chatsButton.performClick();
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(AssistantPageController.CHATS_SLIDE_MS + 50));
        assertEquals("the chat moved out a page's width", WIDTH, chat.getTranslationX(), 0.5f);
        assertEquals("the list stands in its place", 0f, chats.getTranslationX(), 0.5f);

        view.onBack();
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(AssistantPageController.CHATS_SLIDE_MS + 50));
        assertEquals("the chat is back", 0f, chat.getTranslationX(), 0.5f);
        assertEquals(-WIDTH, chats.getTranslationX(), 0.5f);
    }
}
