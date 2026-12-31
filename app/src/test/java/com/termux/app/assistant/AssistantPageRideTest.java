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
        // The field's place at the foot of the page, where it stands with no Dock to lend it to.
        View composer = (View) chat.composer().getParent();
        int top = composer.getTop();

        view.setKeyboardRidePx(300);
        assertEquals("the composer stands on the cut", -300f, composer.getTranslationY(), 0f);
        assertEquals("nothing was laid out", top, composer.getTop());
        assertEquals("the thread goes with it", -300f, chat.thread().getTranslationY(), 0f);
        View room = (View) chat.thread().getParent();
        assertEquals("and ends where the lifted foot starts, so none of it shows under the composer",
            room.getHeight() - 300, room.getClipBounds().bottom);

        view.setKeyboardRidePx(0);
        assertEquals(0f, composer.getTranslationY(), 0f);
        assertNull(room.getClipBounds());
    }

    private static void relayout(@NonNull AssistantPageView view) {
        relayout(view, 1800);
    }

    private static void relayout(@NonNull AssistantPageView view, int height) {
        view.requestLayout();
        view.measure(View.MeasureSpec.makeMeasureSpec(WIDTH, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY));
        view.layout(0, 0, WIDTH, height);
    }

    @Test public void aShortRoomKeepsTheFieldWhole() {
        AssistantPageView view = page();
        AssistantChatView chat = first(view, AssistantChatView.class);
        assertNotNull(chat);
        relayout(view);
        int tall = chat.composer().getHeight();
        // Landscape with the keyboard up: little more than the field fits.
        relayout(view, tall + 100);
        assertEquals("the field keeps its height", tall, chat.composer().getHeight());
        relayout(view);
        assertEquals(tall, chat.composer().getHeight());
    }

    /** The chat moves with what the window's frames bring: without them its rows would stand still over a keyboard that comes. */
    @Test public void thePageGivesTheChatTheWindowsFrames() {
        Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        activity.setTheme(com.google.android.material.R.style.Theme_Material3_DayNight_NoActionBar);
        com.termux.app.window.FramePipeline frames = new com.termux.app.window.FramePipeline();
        AssistantPageView view = new AssistantPageView(activity, new PageHost() {
            @Override public void fieldFocusChanged(boolean focused) { }
            @Override public com.termux.app.window.FramePipeline frames() { return frames; }
        });
        AssistantChatView chat = first(view, AssistantChatView.class);
        assertNotNull(chat);
        assertEquals(frames, chat.framesForTest());
    }
}
