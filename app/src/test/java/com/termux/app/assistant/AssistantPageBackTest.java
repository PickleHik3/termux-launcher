package com.termux.app.assistant;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.app.Application;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;

import androidx.annotation.Nullable;

import com.termux.app.page.PageHost;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;

/** The Assistant page's Back: Chats first, then the field's focus and the keyboard, then the chain. */
@RunWith(RobolectricTestRunner.class)
@Config(application = Application.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class AssistantPageBackTest {

    private int lowered;
    private boolean keyboardUp;

    private AssistantPageView page() {
        Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        activity.setTheme(com.google.android.material.R.style.Theme_Material3_DayNight_NoActionBar);
        PageHost host = new PageHost() {
            @Override public void fieldFocusChanged(boolean focused) { }
            @Override public boolean lowerKeyboard() { lowered++; return true; }
            @Override public boolean keyboardUp() { return keyboardUp; }
        };
        AssistantPageView view = new AssistantPageView(activity, host);
        activity.setContentView(view, new ViewGroup.LayoutParams(1080, 1800));
        view.measure(View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(1800, View.MeasureSpec.EXACTLY));
        view.layout(0, 0, 1080, 1800);
        return view;
    }

    @Nullable
    private static EditText firstField(View view) {
        if (view instanceof EditText) return (EditText) view;
        if (!(view instanceof ViewGroup)) return null;
        ViewGroup group = (ViewGroup) view;
        for (int i = 0; i < group.getChildCount(); i++) {
            EditText found = firstField(group.getChildAt(i));
            if (found != null) return found;
        }
        return null;
    }

    @Test public void backWithTheFieldFocusedDropsItAndLowersTheKeyboardThenFallsThrough() {
        AssistantPageView view = page();
        EditText field = firstField(view);
        assertNotNull(field);
        field.setFocusableInTouchMode(true);
        assertTrue(field.requestFocus());
        assertTrue(view.isTyping());

        assertTrue("the first Back is spent on the field", view.onBack());

        assertFalse("the field lost focus", field.hasFocus());
        assertEquals("the keyboard was asked to go down", 1, lowered);
        assertFalse("nothing left: the chain goes Home", view.onBack());
        assertEquals(1, lowered);
    }

    /** Seen on an emulator on 2026-12-30: a page that is built with an agent picked before drew itself too early, and the launcher did not start. */
    @Test public void aPageIsBuiltAndShownWithTheAgentThatWasPicked() {
        OtherAgentSettings agents = new OtherAgentSettings(androidx.test.core.app.ApplicationProvider.getApplicationContext());
        agents.setOn(true);
        agents.setPicked(new AgentPick(com.termux.app.assistant.link.CodingAgent.CLAUDE, null, null));
        AssistantPageView view = page();
        view.controllerForTest().onShown();
        assertTrue(says(view, "Claude Code"));
        view.controllerForTest().onHidden();
        agents.setOn(false);
        view = page();
        view.controllerForTest().onShown();
        assertFalse("switched off", says(view, "Claude Code"));
        view.controllerForTest().onHidden();
    }

    @Test public void aModelPickedAfterAnAgentHasTheAssistantAnswerAgain() {
        OtherAgentSettings agents = new OtherAgentSettings(androidx.test.core.app.ApplicationProvider.getApplicationContext());
        agents.setOn(true);
        AssistantPageView view = page();
        view.controllerForTest().onShown();
        view.controllerForTest().chooseAgent(new AgentPick(com.termux.app.assistant.link.CodingAgent.CODEX, null, null));
        assertEquals(new AgentPick(com.termux.app.assistant.link.CodingAgent.CODEX, null, null), agents.picked());
        assertTrue(says(view, "Codex"));
        view.controllerForTest().chooseAgent(new AgentPick(com.termux.app.assistant.link.CodingAgent.CODEX, "gpt-6.3-astra", null));
        view.controllerForTest().setThinking("xhigh");
        assertEquals("xhigh", agents.picked().effort);
        assertFalse(says(view, "Codex"));
        assertTrue("the model with how hard it thinks", says(view, "Extra high"));
        view.controllerForTest().chooseOnline("some-model");
        assertEquals(null, agents.picked());
        assertFalse(says(view, "Codex"));
        view.controllerForTest().onHidden();
        agents.setOn(false);
    }

    @Test public void aLevelInAnOlderChatIsNotTheNewOnes() throws Exception {
        android.content.Context app = androidx.test.core.app.ApplicationProvider.getApplicationContext();
        OtherAgentSettings agents = new OtherAgentSettings(app);
        agents.setOn(true);
        com.termux.app.assistant.link.CodingAgent codex = com.termux.app.assistant.link.CodingAgent.CODEX;
        StartedAgent older = AssistantChatStore.getInstance(app).startAgent(new AgentPick(codex, "gpt-6.3-astra", null), "", 0L, null, 1L);
        AssistantPageView view = page();
        view.controllerForTest().onShown();
        AgentPick[] now = {null, new AgentPick(codex, "gpt-6.1-terra", "low"), new AgentPick(codex, "gpt-6.3-astra", "low")};
        String[] levels = {"high", "medium", "xhigh"}, seen = {"High", "Medium", "Extra high"};
        for (int i = 0; i < now.length; i++) {
            agents.setPicked(now[i]);
            view.controllerForTest().showChat(older.chatId);
            for (int waits = 0; waits < 200 && !says(view, "Astra"); waits++) {
                org.robolectric.shadows.ShadowLooper.idleMainLooper();
                Thread.sleep(10L);
            }
            view.controllerForTest().setThinking(levels[i]);
            assertTrue(seen[i], says(view, seen[i]));
            AgentPick then = i == 2 ? new AgentPick(codex, "gpt-6.3-astra", "xhigh") : now[i];
            assertEquals(i == 2 ? "it is what new ones have too" : "what new ones have stays", then, agents.picked());
        }
        view.controllerForTest().onHidden();
        agents.setPicked(null);
        agents.setOn(false);
    }

    private static boolean says(View view, String words) {
        if (view instanceof android.widget.TextView && words.contentEquals(((android.widget.TextView) view).getText())) return true;
        if (view.getContentDescription() != null && view.getContentDescription().toString().contains(words)) return true;
        if (!(view instanceof ViewGroup)) return false;
        for (int i = 0; i < ((ViewGroup) view).getChildCount(); i++) if (says(((ViewGroup) view).getChildAt(i), words)) return true;
        return false;
    }

    @Test public void backWithNothingRaisedIsNotHandled() {
        AssistantPageView view = page();
        assertFalse(view.onBack());
        assertEquals(0, lowered);
    }

    private void assertTyping(AssistantPageView view, EditText field) {
        assertTrue(field.hasFocus());
        assertEquals(AssistantScreen.Screen.COMPOSING, view.controllerForTest().screenForTest());
        assertFalse(view.chatForTest().isEmptyShown());
    }

    private void assertIdle(AssistantPageView view, EditText field) {
        assertFalse("the field lost focus", field.hasFocus());
        assertEquals(AssistantScreen.Screen.IDLE, view.controllerForTest().screenForTest());
        assertTrue(view.chatForTest().isEmptyShown());
    }

    @Test public void theKeyboardGoingDownThroughBackOrAloneReturnsTheIdlePageAndFocusCanComeBack() {
        AssistantPageView view = page();
        EditText field = firstField(view);
        field.setFocusableInTouchMode(true);
        for (int round = 0; round < 2; round++) {
            keyboardUp = true;
            assertTrue(field.requestFocus());
            view.setKeyboardRidePx(0);
            org.robolectric.shadows.ShadowLooper.idleMainLooper();
            assertTyping(view, field);
            field.setText("hello");
            if (round == 0) {
                // The path Back takes through the page.
                assertTrue(view.onBack());
            } else {
                // The keyboard goes down on a path the page is never asked about.
                keyboardUp = false;
                view.setKeyboardRidePx(0);
                org.robolectric.shadows.ShadowLooper.idleMainLooper();
            }
            keyboardUp = false;
            assertIdle(view, field);
            assertEquals("typed text stays", "hello", field.getText().toString());
        }
    }

    @Test public void aLayoutBeforeTheKeyboardRisesLeavesTheFocusedFieldAlone() {
        AssistantPageView view = page();
        EditText field = firstField(view);
        field.setFocusableInTouchMode(true);
        assertTrue(field.requestFocus());
        view.setKeyboardRidePx(0);
        org.robolectric.shadows.ShadowLooper.idleMainLooper();
        assertTrue(field.hasFocus());
    }

    /** Seen on a phone: a card closed over the list, and the keyboard rose for a search nobody had touched. */
    @Test public void focusWithNowhereToGoStaysWithTheListAndTheSearchLosesItWithItsKeyboard() {
        AssistantPageView view = page();
        view.showChat(AssistantEntry.CHATS);
        org.robolectric.shadows.ShadowLooper.idleMainLooper();
        AssistantChatsView chats = null;
        for (int i = 0; i < view.getChildCount(); i++) if (view.getChildAt(i) instanceof AssistantChatsView) chats = (AssistantChatsView) view.getChildAt(i);
        assertNotNull(chats);
        assertTrue(chats.requestFocus());
        assertFalse(chats.search().hasFocus());

        assertTrue(chats.search().requestFocus());
        view.setKeyboardRidePx(0);
        org.robolectric.shadows.ShadowLooper.idleMainLooper();
        assertTrue("its keyboard is still to come", chats.search().hasFocus());
        keyboardUp = true;
        view.setKeyboardRidePx(0);
        org.robolectric.shadows.ShadowLooper.idleMainLooper();
        keyboardUp = false;
        view.setKeyboardRidePx(0);
        org.robolectric.shadows.ShadowLooper.idleMainLooper();
        assertFalse(chats.search().hasFocus());
        assertTrue(view.controllerForTest().chatsOpen());
    }

    @Test public void openingChatsDropsTheComposersFocusAndLowersTheKeyboard() {
        AssistantPageView view = page();
        EditText field = firstField(view);
        field.setFocusableInTouchMode(true);
        keyboardUp = true;
        assertTrue(field.requestFocus());

        view.showChat(AssistantEntry.CHATS);

        assertFalse("the composer let go of focus", field.hasFocus());
        assertEquals("the keyboard was asked to go down", 1, lowered);
        assertTrue("the first Back then closes the list", view.onBack());
        assertEquals(1, lowered);
    }

    /** What another app shares waits in the field, after what the user had written there, and the Chats list makes room for it. */
    @Test public void whatIsSharedStandsInTheField() {
        AssistantPageView view = page();
        view.showChat(AssistantEntry.CHATS);
        view.share(new AssistantEntry.Shared("https://example.org", java.util.Collections.emptyList()));
        assertFalse(view.controllerForTest().chatsOpen());
        EditText field = firstField(view);
        assertEquals("https://example.org", field.getText().toString());
        view.share(new AssistantEntry.Shared("two", java.util.Collections.emptyList()));
        assertEquals("https://example.org\ntwo", field.getText().toString());
    }

    @Test public void openingChatsWithNothingFocusedLeavesTheKeyboardAlone() {
        AssistantPageView view = page();
        view.showChat(AssistantEntry.CHATS);
        assertEquals(0, lowered);
    }

    @Test public void backInAConversationWithTheKeyboardDownGoesHomeInOnePress() {
        AssistantPageView view = page();
        EditText field = firstField(view);
        field.setFocusableInTouchMode(true);
        view.controllerForTest().conversationShownForTest();
        keyboardUp = false;
        assertTrue(field.requestFocus());

        assertFalse("nothing to lower: the chain goes Home", view.onBack());

        assertFalse("and the focus did not stay behind", field.hasFocus());
        assertEquals(0, lowered);
    }
}
