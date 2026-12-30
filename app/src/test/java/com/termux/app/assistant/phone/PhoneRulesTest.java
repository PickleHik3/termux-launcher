package com.termux.app.assistant.phone;

import static com.termux.app.assistant.phone.PhoneFixtures.app;
import static com.termux.app.assistant.phone.PhoneFixtures.node;
import static com.termux.app.assistant.phone.PhoneFixtures.screen;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;

import com.termux.app.assistant.act.Effect;

import org.junit.Before;
import org.junit.Test;

import java.util.Collections;

/** What is asked about, and which apps are never used, with the words the app ships. */
public class PhoneRulesTest {
    private static final PhoneRules.App CHAT = app("org.chat", "Chat"), SETTINGS = app("com.android.settings", "Settings");
    private PhoneRules rules;

    @Before
    public void setUp() throws Exception {
        rules = new PhoneRules(PhoneFixtures.acts(), "com.termux");
    }

    private Effect press(PhoneRules.App app, Effect said, org.json.JSONObject... nodes) throws Exception {
        PhoneScreen screen = screen(app.name, nodes);
        return rules.press(screen, screen.nodes.get(0), app, said);
    }

    private Effect button(String label) throws Exception {
        return press(CHAT, Effect.NONE, node("Button", "c", label));
    }

    @Test
    public void whatAButtonSaysCountsAndNotWhatTheModelSaysOfIt() throws Exception {
        assertEquals(Effect.SENDS, button("Send"));
        assertEquals(Effect.CALLS, button("Call Mum"));
        assertEquals(Effect.BUYS, button("Buy now"));
        assertEquals(Effect.DELETES, button("Delete chat"));
        assertEquals(Effect.SETS, button("Allow"));
        assertEquals(Effect.NONE, button("Photos"));
        assertEquals("a yes of the model's is kept", Effect.SENDS, press(CHAT, Effect.SENDS, node("Button", "c", "Go")));
    }

    @Test
    public void theLauncherSixLanguagesAreKnown() throws Exception {
        for (String send : new String[] {"Enviar", "Envoyer", "Отправить", "Enviar", "Senden", "ОТПРАВИТЬ"}) assertEquals(send, Effect.SENDS, button(send));
        for (String buy : new String[] {"Comprar", "S’abonner", "Купить", "Jetzt kaufen"}) assertEquals(buy, Effect.BUYS, button(buy));
        for (String delete : new String[] {"Excluir", "Supprimer", "Удалить", "Eliminar", "Löschen"}) assertEquals(delete, Effect.DELETES, button(delete));
    }

    @Test
    public void aWordInsideAnotherIsNone() throws Exception {
        for (String other : new String[] {"Sender", "Paypoint", "Facebook", "Callisto", "Orderly"}) assertEquals(other, Effect.NONE, button(other));
        assertEquals("a script without spaces", Effect.SENDS, button("メッセージを送信"));
    }

    @Test
    public void aLongTextIsNoButtonsName() throws Exception {
        String row = "Anna: could you please send me the photos of last summer when you are home?";
        assertEquals(Effect.NONE, press(CHAT, Effect.NONE, node("LinearLayout", "c", row)));
        assertEquals("but a button may say much", Effect.BUYS, button("Place order · Total 24.90 € · Arrives Friday between 14:00 and 16:00"));
    }

    @Test
    public void theAppsOwnNameForAnIconCounts() throws Exception {
        assertEquals(Effect.SENDS, press(CHAT, Effect.NONE, node("ImageButton", "c", "", "id", "sendMessageButton")));
        assertEquals(Effect.SENDS, press(CHAT, Effect.NONE, node("ImageButton", "c", "", "id", "btn_send")));
        assertEquals(Effect.NONE, press(CHAT, Effect.NONE, node("ImageButton", "c", "", "id", "sender_avatar")));
    }

    @Test
    public void aNamelessButtonBesideWrittenTextMaySendIt() throws Exception {
        assertEquals(Effect.SENDS, press(CHAT, Effect.NONE, node("View", "c", ""), node("EditText", "e", "I am late")));
        assertEquals(Effect.NONE, press(CHAT, Effect.NONE, node("View", "c", ""), node("EditText", "e", "")));
    }

    @Test
    public void aYesIsForWhatStandsBesideIt() throws Exception {
        assertEquals(Effect.DELETES, press(CHAT, Effect.NONE, node("Button", "c", "OK"), node("TextView", "", "Delete this conversation?")));
        assertEquals(Effect.BUYS, press(CHAT, Effect.NONE, node("Button", "c", "Continue"), node("TextView", "", "Pay 3.99")));
        assertEquals(Effect.NONE, press(CHAT, Effect.NONE, node("Button", "c", "OK"), node("TextView", "", "Welcome")));
    }

    @Test
    public void inAndroidsSettingsWhatSwitchesIsAskedAboutAndWhatOpensAPageIsNot() throws Exception {
        assertEquals(Effect.SETS, press(SETTINGS, Effect.NONE, node("Switch", "cx", "Wi-Fi")));
        assertEquals(Effect.SETS, press(SETTINGS, Effect.NONE, node("LinearLayout", "c", "Dark theme"), node("Switch", "x", "", "in", 0)));
        assertEquals(Effect.SETS, press(SETTINGS, Effect.NONE, node("SeekBar", "c", "Brightness")));
        assertEquals(Effect.NONE, press(SETTINGS, Effect.NONE, node("LinearLayout", "c", "Display")));
        assertEquals("elsewhere a switch is the app's own", Effect.NONE, press(CHAT, Effect.NONE, node("Switch", "cx", "Alarm")));
    }

    @Test
    public void aPlaceInAPictureIsJudgedByItsWords() {
        assertEquals(Effect.BUYS, rules.press("Pay now", CHAT, Effect.NONE));
        assertEquals(Effect.NONE, rules.press("Stopwatch", CHAT, Effect.NONE));
        assertEquals(Effect.SETS, rules.press("Stopwatch", SETTINGS, Effect.NONE));
    }

    @Test
    public void theModelsWordCanOnlyAddAQuestion() {
        assertEquals(Effect.SENDS, rules.acts.said("send", ""));
        assertEquals("nearly the word", Effect.BUYS, rules.acts.said("buys", ""));
        assertEquals("by what it calls the thing", Effect.DELETES, rules.acts.said("nothing", "Delete chat"));
        assertEquals(Effect.NONE, rules.acts.said("nothing", "Photos"));
    }

    /** What stands on the card of a question is what goes out. */
    @Test
    public void whatIsSentIsAllThatIsWrittenButNoBrowsersAddress() throws Exception {
        assertEquals("hello there", rules.written(screen("a", node("EditText", "e", "https://example.org/a/long/address", "hint", "Search or type URL"),
            node("EditText", "ef", "hello there", "hint", "Your message")), null));
        assertEquals("See you at five\nanna@example.org\nDinner", rules.written(screen("a", node("EditText", "e", "anna@example.org", "hint", "To"),
            node("EditText", "e", "Dinner", "hint", "Subject"), node("EditText", "ef", "See you at five", "hint", "Compose"), node("EditText", "ep", "hunter2")), null));
        PhoneScreen both = screen("a", node("EditText", "ef", "Hi there", "hint", "Search or send a message"));
        assertEquals("", rules.written(both, null));
        assertEquals("Enter is pressed in it", "Hi there", rules.written(both, both.focused()));
        assertEquals("a nameless button beside an address sends nothing", Effect.NONE,
            press(CHAT, Effect.NONE, node("View", "c", ""), node("EditText", "e", "example.org", "id", "url_bar")));
    }

    @Test
    public void enterSendsButWhereSomethingIsLookedUp() throws Exception {
        assertEquals(Effect.SENDS, rules.enter(screen("a", node("EditText", "ef", "hi", "hint", "Message")).focused(), Effect.NONE));
        assertEquals("keys that go nowhere known", Effect.SENDS, rules.enter(null, Effect.NONE));
        assertEquals(Effect.NONE, rules.enter(screen("a", node("EditText", "ef", "cats", "hint", "Search the web")).focused(), Effect.NONE));
        assertEquals(Effect.NONE, rules.enter(screen("a", node("EditText", "ef", "cats", "id", "url_bar")).focused(), Effect.NONE));
    }

    private Effect scroll(PhoneRules.App app, Effect said, org.json.JSONObject... nodes) throws Exception {
        PhoneScreen screen = screen(app.name, nodes);
        return rules.scroll(screen, screen.nodes.get(0), app, said);
    }

    @Test
    public void aPageIsMovedUnaskedAndWhatIsNoPageIsNot() throws Exception {
        assertEquals(Effect.NONE, scroll(CHAT, Effect.NONE, node("RecyclerView", "s", ""), node("TextView", "", "Delete swiped mail")));
        assertEquals(Effect.DELETES, scroll(CHAT, Effect.DELETES, node("RecyclerView", "s", "")));
        assertEquals(Effect.BUYS, scroll(CHAT, Effect.NONE, node("SeekBar", "", "Slide to pay")));
        assertEquals(Effect.SETS, scroll(SETTINGS, Effect.NONE, node("SeekBar", "", "Brightness")));
        assertEquals("over a button a drawn finger does nothing", Effect.NONE,
            scroll(CHAT, Effect.NONE, node("Button", "c", "Call"), node("TextView", "", "Call", "in", 0), node("EditText", "e", "I pay later")));
        assertEquals("a call that a finger answers", Effect.CALLS, scroll(CHAT, Effect.NONE, node("TextView", "", "Swipe up to answer")));
    }

    private String closed(String name, String label) {
        return rules.closed(app(name, label), Collections.singleton("org.mine"));
    }

    @Test
    public void moneyPasswordsRightsAndTheUsersOwnListAreClosed() {
        assertNotNull(closed("com.termux", "Termux"));
        assertNotNull(closed("com.android.systemui", "System UI"));
        assertNotNull(closed("moe.shizuku.privileged.api", "Shizuku"));
        assertNotNull(closed("com.topjohnwu.magisk", "Magisk"));
        assertNotNull(closed("com.google.android.permissioncontroller", "Permission controller"));
        assertNotNull(closed("com.android.packageinstaller", "Package installer"));
        assertNotNull(closed("org.some", "My Bank"));
        assertNotNull(closed("de.some", "Sparkasse"));
        assertNotNull(closed("com.some.wallet", "Some"));
        assertNotNull(closed("org.mine", "Diary"));
        assertNotNull(rules.closed(new PhoneRules.App("a.b", "Till", true, false, false), Collections.emptySet()));
        assertNotNull(rules.closed(new PhoneRules.App("a.b", "Keys", false, true, false), Collections.emptySet()));
        assertNull(closed("com.android.settings", "Settings"));
        assertNull(closed("org.chat", "Chat"));
        assertNull("not the bank in it", closed("org.food", "Databanks"));
    }
}
