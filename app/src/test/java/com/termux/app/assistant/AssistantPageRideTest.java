package com.termux.app.assistant;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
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

        view.setKeyboardRidePx(0);
        assertEquals(0f, composer.getTranslationY(), 0f);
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
