package com.termux.app.assistant;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import android.app.Application;
import android.content.Context;
import android.view.ContextThemeWrapper;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.TextView;

import androidx.test.core.app.ApplicationProvider;

import com.termux.R;
import com.termux.app.assistant.agent.Risk;
import com.termux.app.page.PageDock;

import androidx.annotation.NonNull;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;

import java.util.Collections;

/** The text field: what its one line holds in the Dock with buttons under it and without, and what opens over it. */
@RunWith(RobolectricTestRunner.class)
@Config(application = Application.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class AssistantComposerTest {

    private static final AssistantComposer.Listener LISTENER = new Heard();

    /** Notes nothing; a test overrides what it asks about. */
    private static class Heard implements AssistantComposer.Listener {
        @Override public void onSend(String text) { }
        @Override public void onStop() { }
        @Override public void onMic() { }
        @Override public void onCancelDictation() { }
        @Override public void onDoneDictation() { }
        @Override public void onFieldFocused(boolean focused) { }
    }

    private static Context themed() {
        return new ContextThemeWrapper(ApplicationProvider.getApplicationContext(),
            com.google.android.material.R.style.Theme_Material3_DayNight_NoActionBar);
    }

    /** On a page with nothing of the Dock round it. */
    private static AssistantComposer free() {
        AssistantComposer c = composer();
        c.setDocked(false);
        return c;
    }

    /** On the Dock's plate. */
    private static AssistantComposer composer() {
        Context c = themed();
        AssistantComposer composer = new AssistantComposer(c, AssistantUi.Palette.read(new View(c)));
        composer.setListener(LISTENER);
        composer.setDocked(true);
        composer.applyPalette(AssistantUi.Palette.read(new View(c)), null, AssistantGlass.Body.CLEAR);
        return composer;
    }

    private static void layout(View view, int widthPx) {
        view.measure(View.MeasureSpec.makeMeasureSpec(widthPx, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));
        view.layout(0, 0, view.getMeasuredWidth(), view.getMeasuredHeight());
    }

    private static View button(AssistantComposer composer, int description) {
        return find(composer, composer.getContext().getString(description));
    }

    /** What shows and is described so. */
    private static View find(View v, String description) {
        if (v.getVisibility() != View.VISIBLE) return null;
        if (description.contentEquals(v.getContentDescription() == null ? "" : v.getContentDescription())) return v;
        if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) {
                View r = find(g.getChildAt(i), description);
                if (r != null) return r;
            }
        }
        return null;
    }

    private static boolean shows(AssistantComposer composer, int description) {
        View view = button(composer, description);
        return view != null && view.getVisibility() == View.VISIBLE;
    }

    /** The line, and over it the row the folder is in. */
    private static final int REST_DP = 48 + 10 + 36;

    private static int dp(View v, float dp) {
        return AssistantUi.dp(v, dp);
    }

    @Test
    public void overTheDocksButtonsItIsTheFieldAndTheMicrophone() {
        AssistantComposer c = composer();
        c.setShares(true, Collections.emptyList());
        c.setModel("Fable 5.2", "", PageDock.Model.READY, 62);
        layout(c, dp(c, 358));
        assertEquals("as tall before its folder is known", REST_DP, Math.round(c.getHeight() / dp(c, 1)));
        c.setExtras(false, "~/.assistant/chats/42", true, Collections.emptyList());
        layout(c, dp(c, 358));
        View mic = button(c, R.string.assistant_dictate);
        assertEquals(dp(c, 48), mic.getWidth());
        assertEquals("one line, and the folder over it", dp(c, REST_DP), c.getHeight());
        assertTrue("one line", c.field().getRight() <= mic.getLeft());
        assertFalse("the Dock has its button", shows(c, R.string.assistant_add_title));
        assertNull("the Dock says the model", text(c, "Fable 5.2"));
    }

    /** While typing the Dock has no button: the line has what they would, and the model stands over it. */
    @Test
    public void aloneItAlsoSharesATerminalAndNamesTheModel() {
        AssistantComposer c = composer();
        c.setModel("Fable 5.2", "", PageDock.Model.READY, 62);
        c.setShares(true, Collections.emptyList());
        c.setAlone(true);
        layout(c, dp(c, 358));
        View share = button(c, R.string.assistant_add_title), model = text(c, "Fable 5.2");
        assertEquals(dp(c, 46), share.getWidth());
        assertNotNull(model);
        assertTrue(onScreenLeft(c, share) + share.getWidth() <= onScreenLeft(c, c.field()));
        assertTrue(onScreenTop(c, model) + model.getHeight() <= onScreenTop(c, c.field()));
        c.setText("hello");
        assertNotNull("it takes none of the words' room", text(c, "Fable 5.2"));
        assertTrue(shows(c, R.string.assistant_add_title));
        c.setText("");
        assertNotNull(text(c, "Fable 5.2"));
        c.setShares(false, Collections.emptyList());
        assertFalse("no model that could see it", shows(c, R.string.assistant_add_title));
    }

    @Test
    public void theRoundButtonSpeaksThenSendsThenStops() {
        AssistantComposer c = composer();
        String[] did = {""};
        c.setListener(new Heard() {
            @Override public void onSend(String text) { did[0] = "send " + text; }
            @Override public void onStop() { did[0] = "stop"; }
            @Override public void onMic() { did[0] = "mic"; }
        });
        button(c, R.string.assistant_dictate).performClick();
        assertEquals("mic", did[0]);
        c.setText("  ");
        assertTrue("blank is nothing to send", shows(c, R.string.assistant_dictate));
        c.setText(" hello ");
        button(c, R.string.assistant_send).performClick();
        assertEquals("send hello", did[0]);
        c.setGenerating(true);
        assertFalse("what is typed can go into the answer", shows(c, R.string.assistant_stop));
        button(c, R.string.assistant_send).performClick();
        assertEquals("send hello", did[0]);
        c.clearText();
        did[0] = "";
        c.submit();
        assertEquals("Enter on nothing neither sends nor stops", "", did[0]);
        button(c, R.string.assistant_stop).performClick();
        assertEquals("stop", did[0]);
    }

    /** Seen on a phone: between Send and Stop the button was the microphone for two frames, while the new chat was made. */
    @Test
    public void sendStaysUntilTheAnswerBegins() {
        AssistantComposer c = composer();
        StringBuilder did = new StringBuilder();
        c.setListener(new Heard() {
            @Override public void onSend(@NonNull String text) {
                did.append("send ");
                c.clearText();
                c.setSending(true);
            }

            @Override public void onStop() { did.append("stop "); }
            @Override public void onMic() { did.append("mic "); }
        });
        c.setText("hello");
        button(c, R.string.assistant_send).performClick();
        button(c, R.string.assistant_send).performClick();
        assertEquals("a second tap does nothing", "send ", did.toString());
        c.setGenerating(true);
        c.setSending(false);
        button(c, R.string.assistant_stop).performClick();
        c.setGenerating(false);
        c.setSending(true);
        c.setSending(false);
        assertTrue("it could not go out", shows(c, R.string.assistant_dictate));
        assertEquals("send stop ", did.toString());
    }

    @Test
    public void theFolderStaysOverTheFieldAndTheFilesGoOneByOne() {
        AssistantComposer c = composer();
        StringBuilder gone = new StringBuilder();
        c.setListener(new Heard() {
            @Override public void onSandboxOff() { gone.append("sandbox "); }
            @Override public void onFolder(View at) { gone.append("folder "); }
            @Override public void onFileOff(int index) { gone.append(index).append(' '); }
        });
        String plain = c.field().getHint().toString();
        c.setExtras(true, "~/site", true, java.util.Arrays.asList(new java.io.File("/p/a.png"), new java.io.File("/p/report.pdf")));
        layout(c, dp(c, 358));
        View folder = find(c, c.getContext().getString(R.string.assistant_folder_pill, "~/site"));
        assertTrue(onScreenTop(c, folder) < onScreenTop(c, c.field()));
        assertNotNull("a file has its name", text(c, "report.pdf"));
        assertNull("a picture is seen", text(c, "a.png"));
        assertNotNull(find(c, c.getContext().getString(R.string.assistant_picture)));
        assertEquals("the field asks the same", plain, c.field().getHint().toString());
        folder.performClick();
        find(c, c.getContext().getString(R.string.assistant_file_off, "report.pdf")).performClick();
        find(c, c.getContext().getString(R.string.assistant_sandbox_off)).performClick();
        assertEquals("folder 1 sandbox ", gone.toString());
        c.setExtras(false, "~/.assistant/chats/42", false, Collections.emptyList());
        assertNull(find(c, c.getContext().getString(R.string.assistant_file_off, "report.pdf")));
        View kept = find(c, c.getContext().getString(R.string.assistant_folder_pill, "~/.assistant/chats/42"));
        assertNotNull("where the chat works is always said", kept);
        assertFalse("an agent's folder stays", kept.isClickable());
        layout(c, dp(c, 358));
        assertEquals("one line again", dp(c, REST_DP), c.getHeight());
    }

    @Test
    public void aSharedTerminalStandsOverTheFieldAndIsTakenBackThere() {
        AssistantComposer c = composer();
        int[] taken = {-1};
        c.setListener(new Heard() {
            @Override public void onUnshare(int index) { taken[0] = index; }
        });
        String stop = c.getContext().getString(R.string.assistant_share_stop, "~/site");
        java.util.List<OpenTerminal> shared = Collections.singletonList(new OpenTerminal(
            new com.termux.terminal.TerminalSession("/bin/bash", "/", new String[0], new String[0], 10, null), "~/site", 2, null));
        c.setShares(false, shared);
        assertNull(find(c, stop));
        for (boolean alone : new boolean[] {false, true}) {
            c.setAlone(alone);
            c.setShares(true, shared);
            layout(c, dp(c, 358));
            assertTrue(onScreenTop(c, find(c, stop)) < onScreenTop(c, c.field()));
        }
        find(c, stop).performClick();
        assertEquals(0, taken[0]);
        c.setShares(true, Collections.emptyList());
        assertNull(find(c, stop));
    }

    private static int onScreenLeft(View root, View v) {
        int left = 0;
        for (View at = v; at != root; at = (View) at.getParent()) left += at.getLeft();
        return left;
    }

    private static int onScreenTop(View root, View v) {
        int top = 0;
        for (View at = v; at != root; at = (View) at.getParent()) top += at.getTop();
        return top;
    }

    private static View text(View v, String words) {
        if (v.getVisibility() != View.VISIBLE) return null;
        if (v instanceof TextView && words.contentEquals(((TextView) v).getText())) return v;
        if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) {
                View found = text(g.getChildAt(i), words);
                if (found != null) return found;
            }
        }
        return null;
    }

    private static AssistantNoticeView.Content notice(String title) {
        return new AssistantNoticeView.Content(title, "", -1, false, null, null, null, null, false);
    }

    /** What went wrong is said before what is offered, and a question before both. */
    @Test
    public void oneThingAtATimeOpensOverTheLine() {
        AssistantComposer c = composer();
        c.setOffer(notice("An offer"));
        assertNotNull(text(c, "An offer"));
        c.setNotice(notice("No answer"));
        assertNotNull(text(c, "No answer"));
        assertNull(text(c, "An offer"));
        c.setNotice(null);
        assertNotNull("it waited", text(c, "An offer"));
        c.setOffer(null);
        layout(c, dp(c, 358));
        assertEquals(View.GONE, c.notice().getVisibility());
        assertEquals("one line again", dp(c, REST_DP), c.getHeight());
    }

    private static AssistantAskView.Question question(String command) {
        AssistantJob job = AssistantJob.NONE.with(command, AssistantJob.State.ASKING, null, 0, false);
        return new AssistantAskView.Question(2, 0, job.steps.get(0), "Gemma");
    }

    /** The colour is for the eye, the words for the ear; what only looks has neither. */
    @Test
    public void aQuestionWearsWhatItsStepWouldDo() {
        AssistantComposer c = composer();
        String title = c.getContext().getString(R.string.assistant_job_ask_command), hard = c.getContext().getString(R.string.assistant_step_lose);
        int[] fills = new int[2];
        int n = 0;
        for (Risk risk : new Risk[] {Risk.DESTRUCTIVE, Risk.READ}) {
            AssistantJob job = AssistantJob.NONE.with("rm -r site", AssistantJob.State.ASKING, null, 0, false,
                AssistantJob.Kind.PROGRAM, risk, -1, false);
            c.setQuestion(new AssistantAskView.Question(2, n, job.steps.get(0), "Gemma"));
            layout(c, dp(c, 358));
            boolean loses = risk == Risk.DESTRUCTIVE;
            assertEquals((loses ? hard + ". " : "") + title + " rm -r site", text(c, "rm -r site").getContentDescription());
            assertNull("the buttons ask it", text(c, title));
            fills[n++] = ((com.google.android.material.button.MaterialButton) text(c, c.getContext().getString(R.string.assistant_job_run)))
                .getBackgroundTintList().getDefaultColor();
        }
        assertTrue("Run is not the button it always is", fills[0] != fills[1]);
    }

    /** A chat opens before it is known that an agent answers in it, and what it asks is there at once. */
    @Test
    public void aQuestionGetsTheNameOfItsAgentWhenThatIsKnown() {
        AssistantComposer c = composer();
        AssistantJob.Step asks = AssistantJob.NONE.with("rm -r site", AssistantJob.State.ASKING, null, 0, false,
            AssistantJob.Kind.PROGRAM, Risk.DESTRUCTIVE, -1, false).last();
        for (String agent : new String[] {null, "Claude Code \u00b7 cleaner"}) {
            c.setQuestion(new AssistantAskView.Question(2, 1, asks, "Gemma", agent));
            layout(c, dp(c, 358));
        }
        assertNotNull("the name of who asks", text(c, "Claude Code \u00b7 cleaner"));
    }

    private static boolean shownIn(View view, View in) {
        for (View v = view; v != in; v = (View) v.getParent()) if (v.getVisibility() != View.VISIBLE) return false;
        return true;
    }

    /** Whether an app may be used is asked with who gets to see it, and each time: there is no "always". */
    @Test
    public void aQuestionAboutAnAppSaysWhoSeesItAndHasTwoAnswers() {
        AssistantComposer c = composer();
        AssistantJob asks = AssistantJob.NONE.with("Tap \u201cSend\u201d\nThis may send something in Mail.", AssistantJob.State.ASKING, null, 0, false,
            AssistantJob.Kind.PHONE, Risk.ALWAYS, -1, false).lastAsks(true, null);
        c.setQuestion(new AssistantAskView.Question(2, 1, asks.last(), "Gemma"));
        layout(c, dp(c, 358));
        assertNotNull(text(c, "Tap \u201cSend\u201d\nThis may send something in Mail.\n" + c.getContext().getString(R.string.assistant_phone_sent, "Gemma")));
        assertNotNull(text(c, c.getContext().getString(R.string.assistant_phone_allow)));
        assertNotNull(text(c, c.getContext().getString(R.string.assistant_phone_refuse)));
        assertNull(text(c, c.getContext().getString(R.string.assistant_job_allow_chat)));
        java.util.ArrayList<View> stops = new java.util.ArrayList<>();
        c.ask().findViewsWithText(stops, c.getContext().getString(R.string.assistant_stop), View.FIND_VIEWS_WITH_CONTENT_DESCRIPTION);
        stops.removeIf(v -> !shownIn(v, c));
        assertEquals("and can be ended there, once", 1, stops.size());
        AssistantUi.Palette p = AssistantUi.Palette.read(c);
        for (Risk risk : new Risk[] {Risk.READ, Risk.ALWAYS}) {
            AssistantJob.Step step = AssistantJob.NONE.with("Tap", AssistantJob.State.DONE, null, 0, false, AssistantJob.Kind.PHONE, risk, -1, false).last();
            assertEquals("a tap is no look", R.drawable.ic_ms_touch_app, AssistantStepLook.of(step, p).icon);
        }
    }

    /** The developer: "i absolutely do not like wasted rows". A line stands over the command only to name a place. */
    @Test
    public void aShortQuestionIsItsCommandAndOneRowOfAnswers() {
        AssistantComposer c = composer();
        layout(c, dp(c, 358));
        int line = c.getHeight();
        c.setQuestion(new AssistantAskView.Question(2, 0, AssistantJob.NONE.with("rm -r site", AssistantJob.State.ASKING, null, 0, false,
            AssistantJob.Kind.PROGRAM, Risk.DESTRUCTIVE, -1, false).steps.get(0), "Gemma"));
        layout(c, dp(c, 358));
        assertTrue("it takes " + (c.getHeight() - line), c.getHeight() - line <= dp(c, 104));
        int top = -1;
        for (int word : new int[] {R.string.assistant_job_refuse, R.string.assistant_job_run, R.string.assistant_job_allow_chat}) {
            View button = text(c, c.getContext().getString(word));
            assertNotNull(button);
            assertTrue("in one row", top == -1 || top == onScreenTop(c, button));
            assertTrue("room for a finger", button.getHeight() >= dp(c, 48));
            top = onScreenTop(c, button);
        }
    }

    /** Seen on a phone: a script's lines filled the page, and "Run" was somewhere below with nothing to say so. */
    @Test
    public void aLongCommandGivesUpItsRoomToItsButtonsAndTheField() {
        AssistantComposer c = composer();
        StringBuilder command = new StringBuilder("rm -r site");
        for (int i = 0; i < 60; i++) command.append("\necho ").append(i);
        c.setOffer(notice("An offer"));
        c.setQuestion(question(command.toString()));
        for (boolean alone : new boolean[] {false, true, false}) {
            c.setAlone(alone);
            layout(c, dp(c, 358));
            assertTrue("it leaves room for the page", c.getHeight() < c.getResources().getDisplayMetrics().heightPixels * .7f);
            View run = text(c, c.getContext().getString(R.string.assistant_job_run));
            assertNotNull(run);
            assertTrue("its buttons are in it", onScreenTop(c, run) + run.getHeight() <= onScreenTop(c, c.field()));
            assertTrue(onScreenTop(c, c.field()) + c.field().getHeight() <= c.getHeight());
            assertTrue("the rest of the command is a scroll away", scrolls(c));
            assertNull(text(c, "An offer"));
        }
        c.setQuestion(null);
        assertNotNull(text(c, "An offer"));
    }

    private static boolean scrolls(View v) {
        if (v instanceof android.widget.ScrollView && v.canScrollVertically(1)) return true;
        if (v instanceof ViewGroup) for (int i = 0; i < ((ViewGroup) v).getChildCount(); i++) if (scrolls(((ViewGroup) v).getChildAt(i))) return true;
        return false;
    }

    /** It goes between the Dock and the page: the launcher's keyboard types into it before and after. */
    @Test
    public void whatIsTypedGoesOnThroughAMoveToAnotherParent() {
        android.app.Activity activity = org.robolectric.Robolectric.buildActivity(android.app.Activity.class).setup().get();
        activity.setTheme(com.google.android.material.R.style.Theme_Material3_DayNight_NoActionBar);
        FrameLayout root = new FrameLayout(activity), dock = new FrameLayout(activity), page = new FrameLayout(activity);
        root.addView(dock);
        root.addView(page);
        activity.setContentView(root);
        AssistantComposer c = new AssistantComposer(activity, AssistantUi.Palette.read(root));
        int[] told = {0};
        c.setListener(new Heard() {
            @Override public void onFieldFocused(boolean focused) { told[0]++; }
        });
        page.addView(c);
        c.setText("half a sen");
        assertTrue(c.field().requestFocus());
        assertEquals(1, told[0]);
        c.move(() -> {
            page.removeView(c);
            dock.addView(c);
        });
        assertSame(dock, c.getParent());
        assertTrue(c.field().hasFocus());
        assertEquals("half a sen", c.text());
        assertEquals("the user did nothing", 1, told[0]);
    }

    private static final String PLAN = "2/3 Run it\n\u2713\tWrite it\n\u25cf\tRun it\n\u25cb\tTidy up";

    private static AssistantComposer.Work work(String says, String plan) {
        return new AssistantComposer.Work(plan == null ? "" : "2 of 3", says, false, plan, System.currentTimeMillis() - 14_000L, "");
    }

    /** Under the step stands what its command printed last; how long it has been at it only until then. */
    @Test
    public void theJobSaysWhatItsCommandPrinted() {
        assertEquals("31 of 40 pass", AssistantPageController.lastLine("ok 30\n31 of 40 pass\n\n"));
        assertEquals("", AssistantPageController.lastLine("\n"));
        assertEquals("a meter", "42 %", AssistantPageController.lastLine("Downloading\n 0 %\r 41 %\r 42 %\r"));
        AssistantComposer c = free();
        c.setGenerating(true);
        c.setWork(new AssistantComposer.Work("4 of 5", "Run the tests", false, null, System.currentTimeMillis() - 14_000L, "31 of 40 pass"));
        layout(c, dp(c, 358));
        assertNotNull(shownText(c, "31 of 40 pass"));
        assertNull(shownText(c, "14 s"));
    }

    /** The folder's path is cut, by its beginning, for the model to stand in sight; not below its icon and end. */
    @Test
    public void theFolderGivesWayToTheModel() {
        android.app.Activity activity = org.robolectric.Robolectric.buildActivity(android.app.Activity.class).setup().get();
        android.widget.TextView folder = new android.widget.TextView(activity), model = new android.widget.TextView(activity);
        folder.setSingleLine(true);
        folder.setEllipsize(android.text.TextUtils.TruncateAt.START);
        folder.setMinWidth(0);
        folder.setText("~/.assistant/chats/60~/.assistant/chats/60");
        model.setMinWidth(300);
        AssistantChipRow row = new AssistantChipRow(activity, folder);
        row.addView(folder);
        row.addView(model);
        android.widget.HorizontalScrollView scroll = new android.widget.HorizontalScrollView(activity);
        scroll.addView(row, new android.widget.FrameLayout.LayoutParams(android.view.ViewGroup.LayoutParams.WRAP_CONTENT, android.view.ViewGroup.LayoutParams.WRAP_CONTENT));
        int high = android.view.View.MeasureSpec.makeMeasureSpec(400, android.view.View.MeasureSpec.AT_MOST);
        scroll.measure(android.view.View.MeasureSpec.makeMeasureSpec(100_000, android.view.View.MeasureSpec.EXACTLY), high);
        int whole = folder.getMeasuredWidth(), least = dp(row, 84);
        assertTrue(whole > least + 10);
        scroll.measure(android.view.View.MeasureSpec.makeMeasureSpec(whole + 300 - 10, android.view.View.MeasureSpec.EXACTLY), high);
        assertEquals("just as much as is needed", whole - 10, folder.getMeasuredWidth());
        assertEquals(whole + 300 - 10, row.getMeasuredWidth());
        scroll.measure(android.view.View.MeasureSpec.makeMeasureSpec(200, android.view.View.MeasureSpec.EXACTLY), high);
        assertEquals("the rest is scrolled to", least, folder.getMeasuredWidth());
        scroll.measure(android.view.View.MeasureSpec.makeMeasureSpec(100_000, android.view.View.MeasureSpec.EXACTLY), high);
        assertEquals("and it comes back", whole, folder.getMeasuredWidth());
    }

    /** ADR 0099: while an answer is written the capsule is the job, and its checklist opens over that. */
    @Test
    public void theCapsuleIsTheJobAndOpensItsChecklist() {
        AssistantComposer c = free();
        c.setModel("Fable 5.2", "", PageDock.Model.READY, 62);
        c.setShares(true, Collections.emptyList());
        c.setAlone(true);
        layout(c, dp(c, 358));
        int rest = c.getHeight();
        c.setGenerating(true);
        c.setWork(work("Run it", PLAN));
        layout(c, dp(c, 358));
        assertNotNull(shownText(c, "Run it"));
        assertNotNull(shownText(c, "2 of 3"));
        assertNotNull("whole seconds", shownText(c, "14 s"));
        assertNull("the pills are away", shownText(c, "Fable 5.2"));
        assertTrue("and no more room is taken", c.getHeight() <= rest);
        assertTrue(shows(c, R.string.assistant_stop));

        tap(text(c, "Run it"));
        layout(c, dp(c, 358));
        assertNotNull(shownText(c, "\u2713\tWrite it\n\u25cf\tRun it\n\u25cb\tTidy up"));

        c.setText("wait");
        assertNull("what the user writes is theirs alone", shownText(c, "2 of 3"));
        c.setText("");
        c.setWork(null);
        c.setGenerating(false);
        layout(c, dp(c, 358));
        assertNull(shownText(c, "Run it"));
        assertNotNull(shownText(c, "Fable 5.2"));
        assertEquals(rest, c.getHeight());
    }

    /** What the user is asked goes before the list they opened, and has the foot to itself. */
    @Test
    public void aQuestionTakesTheFootAndClosesTheChecklist() {
        AssistantComposer c = free();
        c.setAlone(true);
        c.setWork(work("Run it", PLAN));
        tap(text(c, "Run it"));
        AssistantJob.Step asks = AssistantJob.NONE.with("rm -r site", AssistantJob.State.ASKING, null, 0, false,
            AssistantJob.Kind.PROGRAM, Risk.DESTRUCTIVE, -1, false).last();
        c.setGenerating(true);
        c.setQuestion(new AssistantAskView.Question(2, 1, asks, "Gemma"));
        layout(c, dp(c, 358));
        assertNull(shownText(c, "\u2713\tWrite it\n\u25cf\tRun it\n\u25cb\tTidy up"));
        assertNotNull(shownText(c, R.string.assistant_job_refuse));
        assertFalse("no field under it", c.field().isShown());
        assertFalse(shows(c, R.string.assistant_chats_button));
        c.setQuestion(null);
        layout(c, dp(c, 358));
        assertTrue(shows(c, R.string.assistant_chats_button));
    }

    /** With no checklist to open, a tap on the job is that of a field. */
    @Test
    public void aTapOnTheJobWritesIntoTheAnswer() {
        String[] did = {""};
        AssistantComposer c = free();
        c.setListener(new Heard() {
            @Override public void onFieldTapped() { did[0] = "writes"; }
        });
        c.setWork(work("Thinking", null));
        tap(text(c, "Thinking"));
        assertEquals("writes", did[0]);
        assertNull("the caret stands before the field's own words", shownText(c, "Thinking"));
    }

    /** ADR 0099: under all the changes the field says what to change, and the button beside it leads back. */
    @Test
    public void underTheChangesItAsksWhatToChange() {
        AssistantComposer c = free();
        c.setModel("Fable 5.2", "", PageDock.Model.READY, 62);
        c.setShares(true, Collections.emptyList());
        c.setAlone(true);
        c.setFree(new PageDock.Free(true, 2, Collections.emptyList()));
        c.setReviewing(true);
        layout(c, dp(c, 358));
        assertEquals(c.getContext().getString(R.string.assistant_composer_hint_changes), String.valueOf(c.field().getHint()));
        assertTrue(shows(c, R.string.assistant_back_to_chat));
        assertNull("a number is that of the chats", shownText(c, "2"));
        assertNull(shownText(c, "Fable 5.2"));
        assertFalse(shows(c, R.string.assistant_add_title));
        c.setReviewing(false);
        layout(c, dp(c, 358));
        assertEquals(c.getContext().getString(R.string.assistant_composer_hint), String.valueOf(c.field().getHint()));
        assertNotNull(shownText(c, "2"));
        assertNotNull(shownText(c, "Fable 5.2"));
    }

    /** What goes to the field to be asked about stands before what is written there. */
    @Test
    public void aQuoteGoesBeforeWhatIsWritten() {
        AssistantComposer c = composer();
        c.setText("why?");
        c.quote(AssistantChatActions.quoted("One.\n\nTwo."));
        assertEquals("> One.\n> Two.\n\nwhy?", c.text());
        assertEquals(c.text().length(), c.field().getSelectionEnd());
        String cut = AssistantChatActions.quoted(String.join(" ", Collections.nCopies(200, "word")));
        assertTrue(cut, cut.length() < 300 && cut.endsWith("word\u2026\n\n"));
    }

    /** ADR 0092 §9: why it failed is a tap away, not a row. */
    @Test
    public void whatFailedIsOneLineUntilItIsTapped() {
        AssistantComposer c = composer();
        layout(c, dp(c, 358));
        int line = c.getHeight();
        int[] again = {0};
        c.setNotice(new AssistantNoticeView.Content("Server is down", "It said: 502 Bad Gateway", -1, true, null, null, "Try again",
            () -> again[0]++, false).closes(() -> { }));
        layout(c, dp(c, 358));
        assertTrue(c.getHeight() <= line + dp(c, 50));
        assertNull(text(c, "It said: 502 Bad Gateway"));
        text(c, "Server is down").performClick();
        layout(c, dp(c, 358));
        assertNotNull(text(c, "It said: 502 Bad Gateway"));
        text(c, "Try again").performClick();
        assertEquals(1, again[0]);
        text(c, "Server is down").performClick();
        assertNull(text(c, "It said: 502 Bad Gateway"));
    }

    @Test
    public void listeningKeepsTheLinesHeight() {
        AssistantComposer c = composer();
        layout(c, dp(c, 358));
        int before = c.getHeight();
        c.setListening(true);
        layout(c, dp(c, 358));
        assertEquals(before, c.getHeight());
        assertTrue(shows(c, R.string.assistant_cancel_dictation));
        c.setListening(false);
        assertTrue(shows(c, R.string.assistant_dictate));
    }

    /** ADR 0092 \u00a76: a row for each answer, and the field for any other. */
    @Test
    public void aChoiceIsItsQuestionAndARowForEachAnswer() {
        AssistantComposer c = composer();
        String[] did = {""};
        c.setListener(new Heard() {
            @Override public void onChoice(long messageId, int step, @NonNull String choice) { did[0] += messageId + " " + step + " " + choice; }
            @Override public void onStop() { did[0] += "stop"; }
            @Override public void onMic() { did[0] += "mic"; }
        });
        AssistantJob.Step which = AssistantJob.NONE.with("Which one?\nVim\tThe one you know\nNano", AssistantJob.State.RUNNING, null, 0, false,
            AssistantJob.Kind.CHOICE, Risk.READ, -1, false).lastAsks(true, null).last();
        c.setGenerating(true);
        c.setQuestion(new AssistantAskView.Question(2, 1, which, "Gemma"));
        layout(c, dp(c, 358));
        assertNotNull(text(c, "Which one?"));
        assertNull("nothing to refuse", shownText(c, R.string.assistant_job_refuse));
        View vim = find(c, "Vim. The one you know"), nano = find(c, "Nano");
        assertTrue(vim.getHeight() >= dp(c, 48) && nano.getHeight() >= dp(c, 48));
        assertEquals(c.getContext().getString(R.string.assistant_composer_hint_choice), String.valueOf(c.field().getHint()));
        // All of the stop takes a finger, over the round button of the field: what scrolls the answers reaches as far.
        View stop = button(c, R.string.assistant_stop);
        android.graphics.Rect seen = new android.graphics.Rect();
        assertTrue(stop.getGlobalVisibleRect(seen));
        assertEquals(stop.getWidth(), seen.width());
        assertTrue("the answers end before it", nano.getWidth() <= c.getWidth() - 2 * dp(c, 12));
        nano.performClick();
        assertEquals("not before it could be read", "", did[0]);
        org.robolectric.shadows.ShadowSystemClock.advanceBy(java.time.Duration.ofSeconds(2));
        nano.performClick();
        assertEquals("2 1 Nano", did[0]);
        did[0] = "";
        // The microphone is for an answer in their own words; the answer ends beside the question.
        button(c, R.string.assistant_dictate).performClick();
        button(c, R.string.assistant_stop).performClick();
        assertEquals("micstop", did[0]);

        c.setQuestion(new AssistantAskView.Question(2, 2, AssistantJob.NONE.with("rm -r site", AssistantJob.State.ASKING, null, 0, false,
            AssistantJob.Kind.PROGRAM, Risk.DESTRUCTIVE, -1, false).last(), "Gemma"));
        layout(c, dp(c, 358));
        assertNull("a command has nothing of the choice", shownText(c, "Which one?"));
        assertNotNull(shownText(c, R.string.assistant_job_refuse));
        c.setQuestion(null);
        assertEquals(c.getContext().getString(R.string.assistant_composer_hint), String.valueOf(c.field().getHint()));
    }

    /** What takes the tap on these words. */
    private static void tap(View words) {
        View at = words;
        while (!at.isClickable()) at = (View) at.getParent();
        at.performClick();
    }

    private static View shownText(AssistantComposer c, int words) {
        return shownText(c, c.getContext().getString(words));
    }

    private static View shownText(AssistantComposer c, String words) {
        View found = text(c, words);
        for (View v = found; v != null && v != c; v = (View) v.getParent()) if (v.getVisibility() != View.VISIBLE) return null;
        return found;
    }
}
