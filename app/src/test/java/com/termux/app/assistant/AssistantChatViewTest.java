package com.termux.app.assistant;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.view.ContextThemeWrapper;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.test.core.app.ApplicationProvider;

import com.termux.app.assistant.agent.Risk;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.shadows.ShadowLooper;
import org.robolectric.annotation.GraphicsMode;

import java.util.concurrent.TimeUnit;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import android.app.Application;
import org.robolectric.annotation.Config;

/** The chat's views lay out and bind every row type without throwing. */
@RunWith(RobolectricTestRunner.class)
@Config(application = Application.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class AssistantChatViewTest {

    private static final AssistantThreadAdapter.Actions NO_ACTIONS = new AssistantThreadAdapter.Actions() {
        @Override public void copy(@NonNull String text) { }
        @Override public void retry(long messageId) { }
    };

    private static Context themed() {
        return new ContextThemeWrapper(ApplicationProvider.getApplicationContext(),
            com.google.android.material.R.style.Theme_Material3_DayNight_NoActionBar);
    }

    private static AssistantMessage user(long id, String text) {
        return new AssistantMessage(id, 1, AssistantMessage.ROLE_USER, text, AssistantMessage.STATE_COMPLETE, null, id);
    }

    private static AssistantMessage answer(long id, String text, String state, String error) {
        return new AssistantMessage(id, 1, AssistantMessage.ROLE_ASSISTANT, text, state, error, id);
    }

    private static void layout(View view, int widthPx, int heightPx) {
        view.forceLayout();
        view.measure(View.MeasureSpec.makeMeasureSpec(widthPx, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(heightPx, View.MeasureSpec.EXACTLY));
        view.layout(0, 0, widthPx, heightPx);
    }

    @Test
    public void everyRowTypeBindsAndTheMarkdownAnswerBecomesViews() {
        Context context = themed();
        AssistantUi.Palette palette = AssistantUi.Palette.read(new View(context));
        AssistantChatView chat = new AssistantChatView(context, palette, NO_ACTIONS);
        List<AssistantMessage> messages = new ArrayList<>(Arrays.asList(
            user(1, "How do I rename photos?"),
            answer(2, "Use **exiftool**:\n\n1. Install it\n- bullet\n```sh\nexiftool -d '%Y' .\n```\nDone.",
                AssistantMessage.STATE_COMPLETE, null),
            user(3, "And videos?"),
            answer(4, "It stopped half wa", AssistantMessage.STATE_STOPPED, null),
            user(5, "Again"),
            answer(6, "partial", AssistantMessage.STATE_ERROR, AssistantMessage.ERROR_RUNTIME_DIED),
            user(7, "held question"),
            answer(8, "", AssistantMessage.STATE_WAITING, null)));
        AssistantRows.Context rc = new AssistantRows.Context();
        rc.sending = Arrays.asList("just sent");
        List<AssistantRows.Row> rows = AssistantRows.build(messages, 2, rc);
        chat.adapter().submit(rows);
        chat.setRecent(Arrays.asList(new AssistantChatView.Recent(1, "A chat", "Today")));
        layout(chat, 1080, 2000);
        // Every row type is in the list the adapter holds, and the list laid out some of them.
        assertEquals(rows.size(), chat.adapter().getItemCount());
        assertTrue(chat.thread().getChildCount() > 0);
        chat.composer().setListening(true);
        chat.composer().setLevel(0.8f);
        chat.composer().setListening(false);
        chat.composer().insertDictation("hello there");
        assertEquals("hello there", chat.composer().text());
        chat.composer().insertDictation("again");
        assertEquals("hello there again", chat.composer().text());
    }

    @Test
    public void aLineOfCodeIsARowWithWhatCanBeDoneWithIt() {
        Context context = themed();
        AssistantUi.Palette palette = AssistantUi.Palette.read(new View(context));
        LinearLayout column = new LinearLayout(context);
        column.setOrientation(LinearLayout.VERTICAL);
        List<String> did = new ArrayList<>();
        AssistantMarkdownViews.CodeActions actions = new AssistantMarkdownViews.CodeActions() {
            @Override public void copy(@androidx.annotation.NonNull String code) { did.add("copy " + code); }
            @Override public void toTerminal(@androidx.annotation.NonNull String command) { did.add("type " + command); }
        };
        AssistantMarkdownViews.bind(column, AssistantMarkdown.parse("Intro\n\n- one\n- two\n```sh\n$ ls -l\n```"), palette, false, actions);
        assertEquals(4, column.getChildCount());
        View row = column.getChildAt(3);
        AssistantMarkdownViews.terminalButton(row).performClick();
        AssistantMarkdownViews.copyButton(row).performClick();
        assertEquals(Arrays.asList("type ls -l", "copy ls -l"), did);
        assertEquals("says that it did", context.getString(com.termux.R.string.assistant_copied),
            String.valueOf(AssistantMarkdownViews.copyButton(row).getContentDescription()));
        // Streaming more text reuses the same views; a second line of code needs the room of a block.
        View first = column.getChildAt(0);
        AssistantMarkdownViews.bind(column, AssistantMarkdown.parse("Intro more\n\n- one\n- two\n```sh\nls -l\ncd .."), palette, false, actions);
        assertTrue(first == column.getChildAt(0));
        assertEquals(4, column.getChildCount());
        View block = column.getChildAt(3);
        assertTrue(block != row);
        AssistantMarkdownViews.bind(column, AssistantMarkdown.parse("Intro more\n\n- one\n- two\n```sh\nls -l\ncd ..\npwd"), palette, false, actions);
        assertTrue(block == column.getChildAt(3));
        assertEquals("half a command is not typed", View.INVISIBLE, AssistantMarkdownViews.terminalButton(block).getVisibility());
        AssistantMarkdownViews.bind(column, AssistantMarkdown.parse("Intro more\n\n- one\n- two\n```sh\nls -l\ncd ..\npwd\n```"), palette, false, actions);
        assertTrue(block == column.getChildAt(3));
        assertEquals(View.VISIBLE, AssistantMarkdownViews.terminalButton(block).getVisibility());
        AssistantMarkdownViews.terminalButton(block).performClick();
        assertEquals("type ls -l\ncd ..\npwd", did.get(2));
        // What is no shell's goes to no terminal.
        AssistantMarkdownViews.bind(column, AssistantMarkdown.parse("```python\nprint(1)\n```"), palette, false, actions);
        assertTrue(AssistantMarkdownViews.terminalButton(column.getChildAt(0)) == null);
    }

    /** Two columns share the bubble; more than it has room for scroll, none narrower than its longest word. */
    @Test
    public void aTablesColumnsFitOrItScrolls() {
        assertEquals("[100, 230]", Arrays.toString(AssistantTableView.share(new int[]{100, 120}, new int[]{60, 60}, 330, 176)));
        int[] two = AssistantTableView.share(new int[]{100, 900}, new int[]{60, 90}, 330, 176);
        assertEquals(330, two[0] + two[1]);
        assertTrue(two[0] >= 60 && two[1] >= 90);
        assertEquals("[100, 176, 200]", Arrays.toString(AssistantTableView.share(new int[]{100, 400, 400}, new int[]{60, 90, 200}, 330, 176)));
        Context context = themed();
        AssistantUi.Palette palette = AssistantUi.Palette.read(new View(context));
        LinearLayout column = new LinearLayout(context);
        column.setOrientation(LinearLayout.VERTICAL);
        AssistantMarkdownViews.bind(column, AssistantMarkdown.parse("| a | b |\n|---|---|\n| 1 | 2 |"), palette, false, c -> { });
        AssistantTableView table = (AssistantTableView) column.getChildAt(0);
        android.view.ViewGroup grid = (android.view.ViewGroup) table.getChildAt(0);
        assertEquals(4, grid.getChildCount());
        View cell = grid.getChildAt(3);
        AssistantMarkdownViews.bind(column, AssistantMarkdown.parse("| a | b |\n|---|---|\n| 1 | 2 |\n| 3 | **4** |"), palette, false, c -> { });
        assertEquals(6, grid.getChildCount());
        assertTrue("a row that comes leaves those that stand", cell == grid.getChildAt(3));
        assertEquals("4", ((TextView) grid.getChildAt(5)).getText().toString());
    }

    /** Closed in the field, a failure stands in the thread with the way to ask again; an older one is only said. */
    @Test
    public void theNewestFailureInTheThreadCanBeTriedAgain() {
        AssistantChatView chat = newChat();
        AssistantMessage failed = answer(2, "", AssistantMessage.STATE_ERROR, AssistantMessage.ERROR_TIMEOUT);
        chat.adapter().submit(AssistantRows.build(Arrays.asList(user(1, "q"), failed), -1, new AssistantRows.Context()));
        layout(chat, 1080, 2000);
        String again = chat.getContext().getString(com.termux.R.string.assistant_try_again);
        assertEquals(1, described(chat.thread(), again));
        chat = newChat();
        chat.adapter().submit(AssistantRows.build(Arrays.asList(user(1, "q"), failed, user(3, "r"),
            answer(4, "", AssistantMessage.STATE_WAITING, null)), -1, new AssistantRows.Context()));
        layout(chat, 1080, 2000);
        assertEquals(0, described(chat.thread(), again));
    }

    /** Seen on an emulator: a chat shorter than its room stands low in it, and the way to its end stood over that. */
    @Test
    public void theWayBackGoesOnceTheEndIsInView() {
        AssistantChatView chat = attached();
        chat.showEmpty(false);
        String words = String.join("\n\n", java.util.Collections.nCopies(60, "A line of a long answer."));
        String back = chat.getContext().getString(com.termux.R.string.assistant_jump_latest);
        List<AssistantMessage> all = Arrays.asList(user(1, "q"), answer(2, words, AssistantMessage.STATE_COMPLETE, null));
        chat.submit(AssistantRows.build(all, -1, new AssistantRows.Context()));
        ShadowLooper.idleMainLooper(1, TimeUnit.SECONDS);
        chat.thread().scrollBy(0, -chat.getHeight());
        ShadowLooper.idleMainLooper(1, TimeUnit.SECONDS);
        assertEquals(1, described(chat, back));
        chat.adapter().submit(AssistantRows.build(Arrays.asList(user(1, "q"), answer(2, "Short.", AssistantMessage.STATE_COMPLETE, null)),
            -1, new AssistantRows.Context()));
        ShadowLooper.idleMainLooper(1, TimeUnit.SECONDS);
        assertEquals(0, described(chat, back));
    }

    private static int described(View view, String words) {
        if (view.getVisibility() != View.VISIBLE) return 0;
        int n = words.contentEquals(view.getContentDescription() == null ? "" : view.getContentDescription()) ? 1 : 0;
        if (view instanceof android.view.ViewGroup) {
            android.view.ViewGroup group = (android.view.ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) n += described(group.getChildAt(i), words);
        }
        return n;
    }

    private static AssistantChatView newChat() {
        Context context = themed();
        AssistantUi.Palette palette = AssistantUi.Palette.read(new View(context));
        return new AssistantChatView(context, palette, NO_ACTIONS);
    }

    /** On a window, so that what the view posts runs. */
    private static AssistantChatView attached() {
        AssistantChatView chat = newChat();
        org.robolectric.Robolectric.buildActivity(android.app.Activity.class).setup().get().setContentView(chat);
        com.termux.app.window.FramePipeline frames = new com.termux.app.window.FramePipeline();
        frames.attach(chat.getRootView());
        chat.setFrames(frames);
        ShadowLooper.idleMainLooper();
        return chat;
    }

    @Test
    public void idleShowsTheEmptyBlockAndComposingStepsItAside() {
        AssistantChatView chat = newChat();
        chat.showEmpty(true);
        chat.setComposing(false);
        assertTrue(chat.isEmptyShown());
        chat.setComposing(true);
        assertFalse(chat.isEmptyShown());
        chat.setComposing(false);
        assertTrue(chat.isEmptyShown());
        // A conversation has no empty block.
        chat.showEmpty(false);
        assertFalse(chat.isEmptyShown());
    }

    @Test
    public void theFaceStandsInTheRoomTheBandKeepsAboveTheThread() {
        AssistantChatView chat = newChat();
        chat.showEmpty(true);
        layout(chat, 1080, 1800);
        View band = chat.getChildAt(0);
        assertEquals("nothing stands over it", chat.getPaddingTop(), band.getTop());
        assertEquals(band.getBottom(), chat.getChildAt(1).getTop());
        assertEquals(chat.bandHeightPx(), band.getHeight());
        assertTrue(chat.bandHeightPx() > 0);
        assertEquals((band.getTop() + band.getBottom()) / 2f, chat.sheet().faceY(), 1f);
    }

    @Test
    public void keyboardUpGivesTheBandBotBandsUpSizeAndDownReversesIt() {
        AssistantChatView chat = attached();
        float d = chat.getResources().getDisplayMetrics().density;
        int w = Math.round(360 * d);
        int h = Math.round(760 * d);
        layout(chat, w, h);
        // The canvas frame's table (10-bot.md): 358 x 760 down gives a 248 band and a 7.75 pitch.
        com.termux.app.assistant.face.BotBand.Result down =
            com.termux.app.assistant.face.BotBand.compute(w / d, h / d, false);
        assertEquals(Math.round(down.bandDp * d), chat.bandHeightPx());
        assertEquals(down.cellDp, chat.botCellDp(), 0f);
        chat.setKeyboardUp(true);
        layout(chat, w, h);
        com.termux.app.assistant.face.BotBand.Result up =
            com.termux.app.assistant.face.BotBand.compute(w / d, h / d, true);
        assertEquals(Math.round(up.bandDp * d), chat.bandHeightPx());
        assertEquals(up.cellDp, chat.botCellDp(), 0f);
        assertTrue(up.cellDp < down.cellDp);
        // At rest with the keyboard up the page is shorter, and the band stays: the down height is remembered.
        layout(chat, w, h - Math.round(300 * d));
        assertEquals(up.cellDp, chat.botCellDp(), 0f);
        chat.setKeyboardUp(false);
        layout(chat, w, h);
        assertEquals(down.cellDp, chat.botCellDp(), 0f);
    }

    /** Android's keyboard going: one layout measured the page in two rooms, and the face jumped to its new size. */
    @Test
    public void aSecondMeasureInAnotherRoomLeavesTheFaceTheSizeItWasDrawn() {
        AssistantChatView chat = attached();
        float d = chat.getResources().getDisplayMetrics().density;
        int w = Math.round(360 * d);
        int h = Math.round(700 * d);
        layout(chat, w, h);
        chat.setKeyboardUp(true);
        layout(chat, w, h);
        chat.setRideCutPx(Math.round(300 * d));
        chat.setRideCutPx(0);
        float drawn = chat.botCellDp();
        assertEquals(drawn * d, chat.sheet().cellPx(), 0.01f);

        chat.setKeyboardUp(false);
        layout(chat, w, h - Math.round(200 * d));
        float first = chat.botCellDp();
        layout(chat, w, h);
        assertTrue("the rooms differ enough to change the face", first != chat.botCellDp());
        assertEquals(drawn * d, chat.sheet().cellPx(), 0.01f);
    }

    @Test
    public void aLandscapeRoomHasNoFace() {
        AssistantChatView chat = newChat();
        float d = chat.getResources().getDisplayMetrics().density;
        // A face would leave the thread three lines.
        layout(chat, Math.round(760 * d), Math.round(330 * d));
        assertEquals(0, chat.bandHeightPx());
        assertEquals(0f, chat.sheet().cellPx(), 0f);
    }

    @Test
    public void aThreadReadToItsEndStaysThereWhenTheKeyboardTakesItsRoom() {
        AssistantChatView chat = newChat();
        float d = chat.getResources().getDisplayMetrics().density;
        int w = Math.round(360 * d);
        chat.adapter().submit(AssistantRows.build(Arrays.asList(user(1, "fix the links"),
            answer(2, "A link in keys.md named a page that does not exist. I corrected it, and the site builds again.",
                AssistantMessage.STATE_COMPLETE, null)), -1, new AssistantRows.Context()));
        layout(chat, w, Math.round(500 * d));
        // A ride starts with a layout at the old height without the face's room, and ends with one over the keyboard.
        chat.setKeyboardUp(true);
        layout(chat, w, Math.round(500 * d));
        layout(chat, w, Math.round(210 * d));
        assertTrue(chat.atBottom());
    }

    @Test
    public void aShorterPhoneHasItsFaceWhileTheKeyboardIsDown() {
        AssistantChatView chat = attached();
        float d = chat.getResources().getDisplayMetrics().density;
        layout(chat, Math.round(360 * d), Math.round(390 * d));
        assertTrue(chat.botCellDp() > 0f);
        assertEquals(chat.botCellDp() * d, chat.sheet().cellPx(), 0.01f);
        // Half that size is too small to read: over the keyboard there is none, and no gap for one.
        chat.setKeyboardUp(true);
        layout(chat, Math.round(360 * d), Math.round(230 * d));
        ShadowLooper.idleMainLooper(1, TimeUnit.SECONDS);
        assertEquals(0, chat.bandHeightPx());
        assertEquals(0f, chat.sheet().cellPx(), 0f);
        chat.setKeyboardUp(false);
        layout(chat, Math.round(360 * d), Math.round(390 * d));
        ShadowLooper.idleMainLooper(1, TimeUnit.SECONDS);
        assertEquals(chat.botCellDp() * d, chat.sheet().cellPx(), 0.01f);
    }

    /** The phone was turned with the keyboard up, so no measure at rest has told the page's height yet. */
    @Test
    public void aRideDownTellsThePageItsHeightForTheNextRideUp() {
        AssistantChatView chat = attached();
        float d = chat.getResources().getDisplayMetrics().density;
        int w = Math.round(411 * d), tall = Math.round(700 * d), low = Math.round(400 * d);
        chat.setKeyboardUp(true);
        layout(chat, w, low);
        chat.setRideCutPx(tall - low);
        chat.setKeyboardUp(false);
        layout(chat, w, tall);
        float cell = chat.sheet().cellPx();
        chat.setRideCutPx(0);
        chat.setKeyboardUp(true);
        layout(chat, w, low);
        ShadowLooper.idleMainLooper(1, TimeUnit.SECONDS);
        assertEquals("half the face of the whole page", chat.botCellDp() * d, chat.sheet().cellPx(), 0.01f);
        assertTrue(cell + " " + chat.sheet().cellPx(), chat.sheet().cellPx() > 0.4f * cell);
    }

    private static void drag(View view, int px) {
        long t = android.os.SystemClock.uptimeMillis();
        float x = view.getWidth() / 2f, y = view.getHeight() * 0.8f;
        int[] actions = {android.view.MotionEvent.ACTION_DOWN, android.view.MotionEvent.ACTION_MOVE,
            android.view.MotionEvent.ACTION_MOVE, android.view.MotionEvent.ACTION_CANCEL};
        for (int i = 0; i < actions.length; i++) {
            android.view.MotionEvent e = android.view.MotionEvent.obtain(t, t + 20L * i, actions[i], x, y - px * Math.min(2, i) / 2f, 0);
            view.onTouchEvent(e);
            e.recycle();
        }
    }

    /** A question that is asked each time has no button for the whole chat: the two others share the row, with no hole. */
    @Test
    public void aButtonThatIsNotThereLeavesNoRoomForItself() {
        android.app.Activity activity = org.robolectric.Robolectric.buildActivity(android.app.Activity.class).setup().get();
        AssistantAnswerRow row = new AssistantAnswerRow(activity);
        for (String word : new String[] {"Run", "Always allow", "Don't run"}) {
            android.widget.TextView button = new android.widget.TextView(activity);
            button.setText(word);
            row.addView(button, new ViewGroup.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, 48));
        }
        row.getChildAt(1).setVisibility(View.GONE);
        for (int width : new int[] {1000, 40}) {
            row.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY), View.MeasureSpec.UNSPECIFIED);
            row.layout(0, 0, width, row.getMeasuredHeight());
            View run = row.getChildAt(0), dont = row.getChildAt(2);
            assertEquals("they end at the row's end", width, dont.getRight());
            assertEquals("and at its foot", row.getMeasuredHeight(), dont.getBottom());
            int gap = width == 1000 ? dont.getLeft() - run.getRight() : dont.getTop() - run.getBottom();
            assertEquals("one gap apart", AssistantUi.dp(activity, 2), gap);
        }
    }

    /** Seen on an emulator: what a program printed came in before the thread was laid out at its end, and stayed below it. */
    @Test
    public void theEndIsFollowedWhileItsLastRowStillGrows() {
        AssistantChatView chat = attached();
        float d = chat.getResources().getDisplayMetrics().density;
        int w = Math.round(360 * d), h = Math.round(420 * d);
        layout(chat, w, h);
        StringBuilder said = new StringBuilder("Let me see.");
        for (int i = 0; i < 40; i++) said.append("\n\nLine ").append(i);
        AssistantRows.Context context = new AssistantRows.Context();
        context.generatingId = 2;
        AssistantJob runs = AssistantJob.NONE.with("make", AssistantJob.State.RUNNING, null, 0, false, AssistantJob.Kind.PROGRAM, -1, false);
        for (String printed : new String[] {"", "one\ntwo\nthree\nfour"}) {
            context.job = runs.lastBecame(AssistantJob.State.RUNNING, null, printed);
            boolean follow = printed.isEmpty() || chat.followsEnd();
            chat.adapter().submit(AssistantRows.build(Arrays.asList(user(1, "build it"),
                answer(2, said.toString(), AssistantMessage.STATE_STREAMING, null)), -1, context));
            if (follow) chat.scrollToEnd();
        }
        layout(chat, w, h);
        assertTrue(chat.atBottom());
        for (int i = 0; i < 3; i++) drag(chat.thread(), -200);
        assertFalse("the user reads further up", chat.followsEnd());
    }

    private static List<TextView> seen(View view) {
        List<TextView> out = new ArrayList<>();
        if (view.getVisibility() != View.VISIBLE) return out;
        if (view instanceof TextView) out.add((TextView) view);
        else if (view instanceof android.view.ViewGroup) {
            for (int i = 0; i < ((android.view.ViewGroup) view).getChildCount(); i++) out.addAll(seen(((android.view.ViewGroup) view).getChildAt(i)));
        }
        return out;
    }

    /** Taps the line with {@code words}, and gives it; null where a tap there does nothing. */
    private static View tap(AssistantChatView chat, String words) {
        for (TextView view : seen(chat.thread())) {
            if (!view.getText().toString().equals(words)) continue;
            View line = view;
            while (!line.isClickable() && line != chat.thread()) line = (View) line.getParent();
            if (line == chat.thread()) return null;
            line.performClick();
            return line;
        }
        return null;
    }

    /** What the thread shows, in order; the line with {@code tapped} is tapped first, where one is named. */
    private static String said(AssistantChatView chat, String tapped) {
        if (tapped != null) tap(chat, tapped);
        layout(chat, chat.getWidth(), chat.getHeight());
        StringBuilder out = new StringBuilder();
        for (TextView view : seen(chat.thread())) out.append(out.length() == 0 ? "" : " | ").append(view.getText());
        return out.toString();
    }

    private AssistantChatView worked(AssistantJob job) {
        return worked(job, new AssistantRows.Context());
    }

    private AssistantChatView worked(AssistantJob job, AssistantRows.Context context) {
        List<AssistantMessage> messages = Arrays.asList(user(1, "build it"), new AssistantMessage(2, 1, AssistantMessage.ROLE_ASSISTANT,
            "Now.\n\nDone.", AssistantMessage.STATE_COMPLETE, null, 2, null, null, null, null, null, null, null, job.toJson()));
        AssistantChatView[] made = new AssistantChatView[1];
        Context themed = themed();
        context.opened = new java.util.HashMap<>();
        AssistantChatView chat = made[0] = new AssistantChatView(themed, AssistantUi.Palette.read(new View(themed)), new AssistantThreadAdapter.Actions() {
            @Override public void copy(@NonNull String text) { }
            @Override public void retry(long messageId) { }
            @Override public void swapEarlier(long messageId, int step) { swapped += messageId + " " + step; }
            @Override public void unfold(@NonNull AssistantRows.Row row, boolean unfold) {
                context.opened.put(row.key, unfold);
                made[0].adapter().submit(AssistantRows.build(messages, -1, context));
            }
        });
        org.robolectric.Robolectric.buildActivity(android.app.Activity.class).setup().get().setContentView(chat);
        chat.adapter().submit(AssistantRows.build(messages, -1, context));
        float d = chat.getResources().getDisplayMetrics().density;
        layout(chat, Math.round(360 * d), Math.round(700 * d));
        return chat;
    }

    /** The newest three are there to follow it by, and a tap on one opens the terminal. */
    @Test
    public void aWorkingAnswersStepsAreLinesThatOpenTheTerminal() {
        int[] opened = {0};
        Context context = themed();
        AssistantChatView chat = new AssistantChatView(context, AssistantUi.Palette.read(new View(context)), new AssistantThreadAdapter.Actions() {
            @Override public void copy(@NonNull String text) { }
            @Override public void retry(long messageId) { }
            @Override public void showTerminal() { opened[0]++; }
        });
        org.robolectric.Robolectric.buildActivity(android.app.Activity.class).setup().get().setContentView(chat);
        AssistantJob job = AssistantJob.NONE;
        for (String command : new String[] {"one", "two", "three"}) job = ran(job, AssistantJob.Kind.PROGRAM, command, AssistantJob.State.DONE, "printed");
        job = job.with("four", AssistantJob.State.RUNNING, null, 0, false, AssistantJob.Kind.PROGRAM, 4, false)
            .lastBecame(AssistantJob.State.RUNNING, null, "printing");
        AssistantRows.Context rc = new AssistantRows.Context();
        rc.generatingId = 2;
        rc.job = job;
        rc.terminalTakes = rc.terminalShows = true;
        List<AssistantMessage> messages = Arrays.asList(user(1, "build it"), answer(2, "Now.", AssistantMessage.STATE_STREAMING, null));
        chat.adapter().submit(AssistantRows.build(messages, -1, rc));
        float d = chat.getResources().getDisplayMetrics().density;
        layout(chat, Math.round(360 * d), Math.round(700 * d));
        String titled = "build it | Running 4 commands | two | three | four";
        assertEquals(titled, said(chat, null));
        assertEquals("one that ended opens in its place", "build it | Running 4 commands | two | printed | three | four", said(chat, "two"));
        assertEquals(titled, said(chat, "two"));
        assertEquals(0, opened[0]);
        assertEquals(titled, said(chat, "four"));
        assertEquals(1, opened[0]);
        // No terminal takes it: the chat shows the newest line of what it prints.
        rc.terminalTakes = rc.terminalShows = false;
        chat.adapter().submit(AssistantRows.build(messages, -1, rc));
        layout(chat, Math.round(360 * d), Math.round(700 * d));
        assertEquals(titled + " | printing", said(chat, null));
    }

    private static AssistantJob ran(AssistantJob job, AssistantJob.Kind kind, String command, AssistantJob.State state, String printed) {
        return job.with(command, AssistantJob.State.RUNNING, null, 0, false, kind, 4, false).lastBecame(state, state == AssistantJob.State.DONE ? 0 : null, printed);
    }

    /** One step before a word was said, which is all of its card. */
    private static AssistantJob alone(AssistantJob.Kind kind, String command, AssistantJob.State state, String printed) {
        return AssistantJob.NONE.with(command, AssistantJob.State.RUNNING, null, 0, false, kind, 0, false)
            .lastBecame(state, state == AssistantJob.State.DONE ? 0 : null, printed);
    }

    /** Its remark, its steps and what they printed, each a tap further in. */
    @Test
    public void aFinishedAnswersWorkIsItsTitleThatOpensToEachStep() {
        AssistantJob job = ran(AssistantJob.NONE, AssistantJob.Kind.PROGRAM, "cat <<E\nmore\nE", AssistantJob.State.DONE, "more");
        job = ran(job, AssistantJob.Kind.PROGRAM, "make", AssistantJob.State.REFUSED, "");
        AssistantChatView chat = worked(job);
        assertEquals("build it | Ran cat <<E … | Done.", said(chat, null));
        // One that was refused says so at once: its line would read as if it had run.
        String open = "build it | Ran cat <<E … | Now. | cat <<E … | make | Not run | Done.";
        assertEquals(open, said(chat, "Ran cat <<E …"));
        assertEquals("build it | Ran cat <<E … | Now. | cat <<E\nmore\nE | more | make | Not run | Done.", said(chat, "cat <<E …"));
        assertEquals("nothing more to see", said(chat, null), said(chat, "make"));
        assertEquals(open, said(chat, "cat <<E\nmore\nE"));
        assertEquals("build it | Ran cat <<E … | Done.", said(chat, "Ran cat <<E …"));
    }

    @Test
    public void aStepThatFailedSaysItsCodeAndTheTitleHowManyDid() {
        AssistantJob job = ran(AssistantJob.NONE, AssistantJob.Kind.PROGRAM, "ls", AssistantJob.State.DONE, "");
        job = job.with("make", AssistantJob.State.RUNNING, null, 0, false, AssistantJob.Kind.PROGRAM, 4, false).lastBecame(AssistantJob.State.DONE, 127, "no make");
        AssistantChatView chat = worked(job);
        assertEquals("build it | Ran 2 commands | 1 failed | Done.", said(chat, null));
        assertEquals("build it | Ran 2 commands | 1 failed | Now. | ls | make | code 127 | Done.", said(chat, "Ran 2 commands"));
    }

    /** What a change did is its lines: how many at once, and which once it is opened. */
    @Test
    public void aChangeSaysHowManyLinesItTouchedAndOpensToThem() {
        AssistantJob job = ran(AssistantJob.NONE, AssistantJob.Kind.FILE, "edit site/app.js\n- old\n+ new\n+ more", AssistantJob.State.DONE, "").lastCounts(2, 1);
        AssistantChatView chat = worked(ran(job, AssistantJob.Kind.LOOK, "ls", AssistantJob.State.DONE, ""));
        assertEquals("build it | Changed app.js | Done.", said(chat, null));
        assertEquals("build it | Changed app.js | Now. | edit site/app.js | +2 −1 | ls | Done.", said(chat, "Changed app.js"));
        assertEquals("build it | Changed app.js | Now. | edit site/app.js | +2 −1 | - old\n+ new\n+ more | ls | Done.", said(chat, "edit site/app.js"));
    }

    /** An opened change can be taken back, and brought again; its line says which it is. */
    @Test
    public void aChangeIsTakenBackFromItsStep() {
        for (boolean isBack : new boolean[] {false, true}) {
            AssistantJob job = alone(AssistantJob.Kind.FILE, "edit app.js\n- old\n+ new", AssistantJob.State.DONE, "").lastCounts(1, 1)
                .earlier(0, new AssistantJob.Earlier("/a/app.js", "7", "", isBack));
            AssistantChatView chat = worked(job);
            String line = "build it | edit app.js | " + (isBack ? "Undone" : "+1 −1");
            assertEquals(line + " | Now. | Done.", said(chat, null));
            assertTrue(said(chat, "edit app.js"), said(chat, null).startsWith(line + " | - old\n+ new | " + (isBack ? "Apply" : "Put back")));
            tap(chat, isBack ? "Apply" : "Put back");
            assertEquals("2 0", swapped);
            swapped = "";
        }
    }

    private String swapped = "";

    /** Seen on a phone: over a bright wallpaper a card that is an edge alone cannot be read. */
    @Test
    public void whatIsAnEdgeStandsOnSolidGroundToo() {
        AssistantRows.Context context = new AssistantRows.Context();
        AssistantChatView chat = worked(ran(AssistantJob.NONE, AssistantJob.Kind.PROGRAM, "rm -r x", AssistantJob.State.REFUSED, ""), context);
        said(chat, chat.getContext().getString(com.termux.R.string.assistant_job_refused));
        ArrayList<View> found = new ArrayList<>();
        chat.thread().findViewsWithText(found, "rm -r x", View.FIND_VIEWS_WITH_TEXT);
        View card = found.get(0);
        while (!(card.getBackground() instanceof AssistantGround)) card = (View) card.getParent();
        assertEquals(255, android.graphics.Color.alpha(((AssistantGround) card.getBackground()).fill()));

        context.queued = java.util.Collections.singletonList(new AssistantEngine.Sent("and this?", java.util.Collections.emptyList()));
        chat = worked(AssistantJob.NONE, context);
        found.clear();
        chat.thread().findViewsWithText(found, "and this?", View.FIND_VIEWS_WITH_TEXT);
        android.graphics.drawable.GradientDrawable bubble = (android.graphics.drawable.GradientDrawable) found.get(0).getBackground();
        assertEquals(255, android.graphics.Color.alpha(bubble.getColor().getDefaultColor()));
    }

    /** Seen in a review: only a step that printed something could be opened, and the way to the terminal is under it. */
    @Test
    public void theNewestStepLeadsToTheTerminalWhateverItWas() {
        AssistantRows.Context context = new AssistantRows.Context();
        context.terminalOpens = true;
        for (AssistantJob.State state : new AssistantJob.State[] {AssistantJob.State.DONE, AssistantJob.State.REFUSED}) {
            for (AssistantJob.Kind kind : new AssistantJob.Kind[] {AssistantJob.Kind.PROGRAM, AssistantJob.Kind.LOOK}) {
                AssistantChatView chat = worked(alone(kind, "mkdir x", state, ""), context);
                assertFalse(said(chat, null).contains("Open in Workspace"));
                assertTrue(state + " " + kind, said(chat, "mkdir x").contains("Open in Workspace"));
                // With a remark over it, it has a title, and that opens to it.
                chat = worked(ran(AssistantJob.NONE, kind, "mkdir x", state, ""), context);
                assertFalse(said(chat, null).contains("Open in Workspace"));
                assertTrue(state + " " + kind, said(chat, seen(chat.thread()).get(1).getText().toString()).contains("Open in Workspace"));
            }
        }
    }

    @Test
    public void aTappedLineKeepsTheFocusAndTheThreadStaysThoughMoreIsWritten() {
        AssistantChatView chat = longChat(new AssistantMessage(2, 1, AssistantMessage.ROLE_ASSISTANT, "Now.\n\nDone.",
            AssistantMessage.STATE_COMPLETE, null, 2, null, null, null, null, null, null, null,
            alone(AssistantJob.Kind.PROGRAM, "make", AssistantJob.State.DONE, "one\ntwo\nthree\nfour\nfive").toJson()));
        int top = topOf(chat, "make");
        chat.followEnd(false);
        View line = tap(chat, "make");
        assertTrue("a new view would have lost it", line.isAttachedToWindow());
        // What is written before the next layout finds the thread at its end still.
        assertFalse(chat.followsEnd());
        ShadowLooper.idleMainLooper();
        layout(chat, chat.getWidth(), chat.getHeight());
        assertEquals(top, topOf(chat, "make"));
    }

    /** Seen on a phone: who read further up while the answer was still written had the words go up under their eyes. */
    @Test
    public void whatIsReadFurtherUpStaysWhileTheAnswerGrows() {
        AssistantChatView chat = longChat(writing("one"));
        List<AssistantMessage> messages = new ArrayList<>();
        for (int i = 0; i < 20; i++) messages.add(user(10 + i, "and " + i));
        StringBuilder said = new StringBuilder("one");
        for (int i = 0; i < 40; i++) said.append("\nline ").append(i);
        List<AssistantMessage> now = new ArrayList<>(messages);
        now.add(writing(said.toString()));
        chat.submit(AssistantRows.build(now, -1, new AssistantRows.Context()));
        chat.scrollToEnd();
        layout(chat, chat.getWidth(), chat.getHeight());
        assertTrue(chat.atBottom());
        // Inside the answer, whose own top is out of view.
        drag(chat.thread(), -120);
        layout(chat, chat.getWidth(), chat.getHeight());
        assertFalse(chat.followsEnd());
        View answer = chat.thread().getLayoutManager().findViewByPosition(chat.adapter().getItemCount() - 1);
        int top = answer.getTop();
        for (int i = 0; i < 10; i++) {
            said.append("\nmore ").append(i);
            now.set(20, writing(said.toString()));
            chat.submit(AssistantRows.build(now, -1, new AssistantRows.Context()));
            layout(chat, chat.getWidth(), chat.getHeight());
            assertEquals("after " + i, top, chat.thread().getLayoutManager().findViewByPosition(chat.adapter().getItemCount() - 1).getTop());
        }
        // The end is followed again by who goes back to it.
        chat.scrollToEnd();
        layout(chat, chat.getWidth(), chat.getHeight());
        assertTrue(chat.followsEnd());
    }

    private static AssistantMessage writing(String said) {
        return new AssistantMessage(2, 1, AssistantMessage.ROLE_ASSISTANT, said, AssistantMessage.STATE_STREAMING, null, 2, null, null, null, null, null);
    }

    @Test
    public void whatAStepOpensComesUnderItAtTheEndOfTheThread() {
        AssistantJob job = alone(AssistantJob.Kind.PROGRAM, "make", AssistantJob.State.DONE, "one\ntwo\nthree\nfour\nfive");
        opensUnderItself("make", new AssistantMessage(2, 1, AssistantMessage.ROLE_ASSISTANT, "Now.\n\nDone.", AssistantMessage.STATE_COMPLETE,
            null, 2, null, null, null, null, null, null, null, job.toJson()));
    }

    /** The thread is laid out from its end: what a line of {@code last} opens there would push the line itself up. */
    private static void opensUnderItself(String line, AssistantMessage last) {
        AssistantChatView chat = longChat(last);
        int[] tops = new int[3];
        for (int i = 0; i < 3; i++) {
            String thread = said(chat, i == 0 ? null : line);
            assertEquals(i == 1, thread.contains("five"));
            tops[i] = topOf(chat, line);
        }
        assertEquals("opened", tops[0], tops[1]);
        assertEquals("closed", tops[0], tops[2]);
    }

    private static int topOf(AssistantChatView chat, String line) {
        android.graphics.Rect at = new android.graphics.Rect();
        for (TextView view : seen(chat.thread())) {
            if (view.getText().toString().equals(line)) chat.thread().offsetDescendantRectToMyCoords(view, at);
        }
        return at.top;
    }

    /** A chat that ends with {@code last}, longer than the room it has. */
    private static AssistantChatView longChat(AssistantMessage last) {
        AssistantChatView chat = attached();
        List<AssistantMessage> messages = new ArrayList<>();
        for (int i = 0; i < 20; i++) messages.add(user(10 + i, "and " + i));
        messages.add(last);
        chat.adapter().submit(AssistantRows.build(messages, -1, new AssistantRows.Context()));
        float d = chat.getResources().getDisplayMetrics().density;
        // The window lays it out as large as the test does.
        chat.setLayoutParams(new android.widget.FrameLayout.LayoutParams(Math.round(360 * d), Math.round(500 * d)));
        layout(chat, Math.round(360 * d), Math.round(500 * d));
        return chat;
    }

    /** What a title opens comes under it, which is what the user looks at. */
    @Test
    public void whatATitleOpensComesUnderIt() {
        AssistantChatView chat = attached();
        float d = chat.getResources().getDisplayMetrics().density;
        int w = Math.round(360 * d), h = Math.round(420 * d);
        AssistantJob job = AssistantJob.NONE;
        StringBuilder said = new StringBuilder();
        for (int i = 0; i < 12; i++) {
            said.append(i == 0 ? "" : "\n\n").append("Now part ").append(i);
            job = job.with("make", AssistantJob.State.DONE, null, 0, false, AssistantJob.Kind.PROGRAM, said.length(), false);
        }
        List<AssistantMessage> messages = Arrays.asList(user(11, "one"), user(12, "two"), user(13, "three"), user(14, "four"), user(1, "build it"), new AssistantMessage(2, 1, AssistantMessage.ROLE_ASSISTANT,
            said + "\n\nDone.", AssistantMessage.STATE_COMPLETE, null, 2, null, null, null, null, null, null, null, job.toJson()));
        AssistantRows.Context context = new AssistantRows.Context();
        chat.adapter().submit(AssistantRows.build(messages, -1, context));
        layout(chat, w, h);
        View line = chat.thread().getLayoutManager().findViewByPosition(5);
        int top = line.getTop();
        for (boolean open : new boolean[] {true, false}) {
            context.opened = java.util.Collections.singletonMap("j2", open);
            chat.keepInPlace("j2", () -> chat.adapter().submit(AssistantRows.build(messages, -1, context)));
            layout(chat, w, h);
            View card = chat.thread().getLayoutManager().findViewByPosition(5);
            assertEquals("height " + card.getHeight() / d, open, card.getHeight() > 300 * d);
            assertEquals("open " + open, top, card.getTop());
        }
    }

    /** A title's colour tells of it: that is said too. */
    @Test
    public void aTitleSaysThatTheWorkTouchedSomethingOfTheUsers() {
        for (Risk risk : new Risk[] {Risk.OVERWRITE, Risk.CHANGE}) {
            AssistantChatView chat = attached();
            float d = chat.getResources().getDisplayMetrics().density;
            AssistantJob job = AssistantJob.NONE;
            for (int i = 0; i < 5; i++) {
                job = job.with("edit", AssistantJob.State.DONE, null, 0, false, AssistantJob.Kind.PROGRAM, i == 2 ? risk : Risk.CHANGE, 4, false);
            }
            chat.adapter().submit(AssistantRows.build(Arrays.asList(user(1, "tidy"), new AssistantMessage(2, 1, AssistantMessage.ROLE_ASSISTANT,
                "So.\n\nDone.", AssistantMessage.STATE_COMPLETE, null, 2, null, null, null, null, null, null, null, job.toJson())), -1, new AssistantRows.Context()));
            layout(chat, Math.round(360 * d), Math.round(700 * d));
            String steps = chat.getResources().getQuantityString(com.termux.R.plurals.assistant_work_commands, 5, 5);
            ArrayList<View> found = new ArrayList<>();
            chat.thread().findViewsWithText(found, steps, View.FIND_VIEWS_WITH_TEXT);
            assertEquals(1, found.size());
            CharSequence said = found.get(0).getContentDescription();
            assertEquals(risk == Risk.CHANGE ? null : steps + ". " + chat.getContext().getString(com.termux.R.string.assistant_step_own), said == null ? null : said.toString());
        }
    }

    /** ADR 0092 §5: what is asked stands at the top and its answer comes in under it, a summary of eight apps too. */
    @Test
    public void anAnswerIsReadFromItsStart() {
        AssistantChatView chat = attached();
        float d = chat.getResources().getDisplayMetrics().density;
        int w = Math.round(360 * d), h = Math.round(420 * d);
        // The window lays it out as large as the test does.
        chat.setLayoutParams(new android.widget.FrameLayout.LayoutParams(w, h));
        List<AssistantMessage> now = new ArrayList<>();
        for (int i = 0; i < 8; i++) now.add(i % 2 == 0 ? user(10 + i, "and " + i) : answer(10 + i, "yes " + i, AssistantMessage.STATE_COMPLETE, null));
        read(chat, now, w, h);
        assertTrue("a chat that is opened stands at its end, where that is in view with its question", chat.atBottom());
        now.add(user(30, "And this?"));
        read(chat, now, w, h);
        int top = topOf(chat, "And this?");
        assertTrue("asked, it goes to the top: " + top, top < 30 * d);
        StringBuilder said = new StringBuilder("one");
        now.add(writing(said.toString()));
        for (int i = 0; i < 60; i++) {
            said.append("\n\nline ").append(i);
            now.set(9, writing(said.toString()));
            read(chat, now, w, h);
            assertEquals("after " + i, top, topOf(chat, "And this?"));
        }
        assertFalse("the end is not followed", chat.atBottom());
        for (int i = 0; i < 40 && !chat.atBottom(); i++) drag(chat.thread(), 200);
        assertTrue(chat.atBottom());
        said.append("\n\nmore");
        now.set(9, writing(said.toString()));
        read(chat, now, w, h);
        assertTrue("by who went there it is", chat.atBottom());
        now.set(9, writing("one"));
        read(chat, now, w, h);
        assertEquals("the room is there for a short one", top, topOf(chat, "And this?"));
        drag(chat.thread(), -100);
        int read = topOf(chat, "And this?");
        assertTrue("" + read, read > top);
        now.set(9, writing("one\n\ntwo"));
        read(chat, now, w, h);
        assertEquals("scrolled away it stays there", read, topOf(chat, "And this?"));
        assertEquals("there is nothing below to go to", 0,
            described(chat, chat.getContext().getString(com.termux.R.string.assistant_jump_latest)));
    }

    /** Seen on an emulator: read further up while it was written, a long answer had an empty page under its last line. */
    @Test
    public void aLongAnswerHasNoRoomUnderItsEndHoweverItCame() {
        StringBuilder lines = new StringBuilder("one");
        for (int i = 0; i < 60; i++) lines.append("\n\nline ").append(i);
        for (boolean longOne : new boolean[] {true, false}) {
            AssistantChatView chat = attached();
            float d = chat.getResources().getDisplayMetrics().density;
            int w = Math.round(360 * d), h = Math.round(420 * d);
            chat.setLayoutParams(new android.widget.FrameLayout.LayoutParams(w, h));
            List<AssistantMessage> now = new ArrayList<>();
            for (int i = 0; i < 12; i++) now.add(i % 2 == 0 ? user(10 + i, "and " + i) : answer(10 + i, lines.toString(), AssistantMessage.STATE_COMPLETE, null));
            read(chat, now, w, h);
            now.add(user(30, "And this?"));
            read(chat, now, w, h);
            // What Send does.
            chat.followEnd(true);
            layout(chat, w, h);
            int top = topOf(chat, "And this?");
            for (int i = 0; i < 12; i++) drag(chat.thread(), -300);
            assertFalse("it is out of sight", seen(chat.thread()).stream().anyMatch(view -> view.getText().toString().equals("And this?")));
            now.add(answer(31, longOne ? lines.toString() : "yes", AssistantMessage.STATE_COMPLETE, null));
            read(chat, now, w, h);
            for (int i = 0; i < 80; i++) drag(chat.thread(), 100);
            String last = longOne ? "line 59" : "yes";
            int foot = topOf(chat, last);
            if (longOne) assertTrue("its end is at the page's foot: " + foot, foot > h - 120 * d);
            else assertEquals("a short one has the room", top, topOf(chat, "And this?"));
            layout(chat, w, h);
            assertEquals("and stays there", foot, topOf(chat, last));
        }
    }

    /** The keyboard comes up for the next question: what is being answered stays where it is read. */
    @Test
    public void theKeyboardTakesNobodyToTheEndOfAnAnswerBeingWritten() {
        AssistantChatView chat = attached();
        float d = chat.getResources().getDisplayMetrics().density;
        int w = Math.round(360 * d), h = Math.round(420 * d), low = Math.round(180 * d);
        chat.setLayoutParams(new android.widget.FrameLayout.LayoutParams(w, h));
        List<AssistantMessage> now = new ArrayList<>(Arrays.asList(user(1, "first"), answer(2, "yes", AssistantMessage.STATE_COMPLETE, null)));
        read(chat, now, w, h);
        now.add(user(3, "And this?"));
        read(chat, now, w, h);
        int top = topOf(chat, "And this?");
        StringBuilder said = new StringBuilder("one\n\ntwo\n\nthree\n\nfour\n\nfive");
        now.add(writing(said.toString()));
        read(chat, now, w, h);
        for (int i = 0; i < 20; i++) {
            said.append("\n\nline ").append(i);
            now.set(3, writing(said.toString()));
            read(chat, now, w, i < 14 ? low : h);
            assertEquals("after " + i, top, topOf(chat, "And this?"));
        }
    }

    /** What is asked in two goes stands there as one; of a pasted log only the end does, or its answer were out of sight. */
    @Test
    public void whatIsAskedLeavesRoomForItsAnswer() {
        AssistantChatView chat = attached();
        float d = chat.getResources().getDisplayMetrics().density;
        int w = Math.round(360 * d), h = Math.round(420 * d);
        chat.setLayoutParams(new android.widget.FrameLayout.LayoutParams(w, h));
        List<AssistantMessage> now = new ArrayList<>();
        now.add(user(1, "first"));
        now.add(answer(2, "yes", AssistantMessage.STATE_COMPLETE, null));
        read(chat, now, w, h);
        now.add(user(3, "second"));
        read(chat, now, w, h);
        int top = topOf(chat, "second");
        now.add(user(4, "and that"));
        read(chat, now, w, h);
        assertEquals("the two stand together", top, topOf(chat, "second"));
        now.add(answer(5, "yes, both", AssistantMessage.STATE_COMPLETE, null));
        now.add(user(6, String.join("\n", java.util.Collections.nCopies(80, "E/Log: a line"))));
        read(chat, now, w, h);
        now.add(writing("It says"));
        read(chat, now, w, h);
        int answer = topOf(chat, "It says");
        assertTrue("" + answer, answer > 100 * d && answer < 260 * d);
    }

    /** Seen on an emulator: the way to the end was missing until the first touch; it came up while the chat was laid out. */
    @Test
    public void aChatWithALongLastAnswerOpensAtItsQuestion() {
        AssistantChatView chat = attached();
        float d = chat.getResources().getDisplayMetrics().density;
        int w = Math.round(360 * d), h = Math.round(420 * d);
        chat.setLayoutParams(new android.widget.FrameLayout.LayoutParams(w, h));
        layout(chat, w, h);
        StringBuilder said = new StringBuilder("one");
        for (int i = 0; i < 40; i++) said.append("\n\nline ").append(i);
        List<AssistantMessage> now = new ArrayList<>();
        for (int i = 0; i < 9; i++) now.add(i % 2 == 0 ? user(10 + i, "and " + i) : answer(10 + i, "yes " + i, AssistantMessage.STATE_COMPLETE, null));
        now.add(answer(30, said.toString(), AssistantMessage.STATE_COMPLETE, null));
        chat.submit(AssistantRows.build(now, -1, new AssistantRows.Context()));
        chat.followEnd(false);
        chat.showEmpty(false);
        layout(chat, w, h);
        assertTrue("" + topOf(chat, "and 8"), topOf(chat, "and 8") < 30 * d);
        java.util.ArrayList<View> down = new java.util.ArrayList<>();
        chat.findViewsWithText(down, chat.getContext().getString(com.termux.R.string.assistant_jump_latest),
            View.FIND_VIEWS_WITH_CONTENT_DESCRIPTION);
        assertTrue("the way to the end is there at once", down.get(0).isShown() && down.get(0).getWidth() > 0);
    }

    /** Seen on an emulator: the Dock's rows went, the page grew, and the text under the finger went down with its foot. */
    @Test
    public void whatIsReadStaysAsThePageGetsTallerAndShorter() {
        AssistantChatView chat = attached();
        float d = chat.getResources().getDisplayMetrics().density;
        int w = Math.round(360 * d), h = Math.round(420 * d), rows = Math.round(56 * d);
        chat.setLayoutParams(new android.widget.FrameLayout.LayoutParams(w, h));
        List<AssistantMessage> now = new ArrayList<>();
        for (int i = 0; i < 40; i++) now.add(user(10 + i, "and " + i));
        read(chat, now, w, h);
        for (int i = 0; i < 4; i++) drag(chat.thread(), -200);
        assertFalse(chat.atBottom());
        String said = "and " + chat.thread().getChildAdapterPosition(chat.thread().getChildAt(2));
        int read = topOf(chat, said);
        for (int tall : new int[] {h + rows, h, h - 3 * rows, h}) {
            layout(chat, w, tall);
            assertEquals("at " + tall, read, topOf(chat, said));
        }
        chat.scrollToEnd();
        for (int tall : new int[] {h, h + rows, h, h - 3 * rows, h}) {
            layout(chat, w, tall);
            assertTrue("its end stays in view at " + tall, chat.atBottom());
        }
    }

    private static void read(AssistantChatView chat, List<AssistantMessage> now, int w, int h) {
        boolean follows = chat.followsEnd();
        AssistantRows.Context context = new AssistantRows.Context();
        for (AssistantMessage each : now) if (AssistantMessage.STATE_STREAMING.equals(each.state)) context.generatingId = each.id;
        chat.submit(AssistantRows.build(now, -1, context));
        if (follows) chat.followEnd(false);
        chat.showEmpty(now.isEmpty());
        layout(chat, w, h);
        ShadowLooper.idleMainLooper();
        layout(chat, w, h);
    }

    private static AssistantAnswerBubble bubble(View in) {
        if (in instanceof AssistantAnswerBubble) return (AssistantAnswerBubble) in;
        for (int i = 0; in instanceof android.view.ViewGroup && i < ((android.view.ViewGroup) in).getChildCount(); i++) {
            AssistantAnswerBubble found = bubble(((android.view.ViewGroup) in).getChildAt(i));
            if (found != null) return found;
        }
        return null;
    }

    private static AssistantChatView answered(String words, AssistantThreadAdapter.Actions actions) {
        Context context = themed();
        AssistantChatView chat = new AssistantChatView(context, AssistantUi.Palette.read(new View(context)), actions);
        org.robolectric.Robolectric.buildActivity(android.app.Activity.class).setup().get().setContentView(chat);
        chat.submit(AssistantRows.build(Arrays.asList(user(1, "q"), new AssistantMessage(2, 1, AssistantMessage.ROLE_ASSISTANT, words,
            AssistantMessage.STATE_COMPLETE, null, 2, 3200L, 400L, 90)), -1, new AssistantRows.Context()));
        float d = chat.getResources().getDisplayMetrics().density;
        layout(chat, Math.round(360 * d), Math.round(700 * d));
        return chat;
    }

    /** ADR 0092 §1: no row under an answer. What it ends with stands beside its last words, or under what is as wide as the bubble. */
    @Test
    public void anAnswersEndStandsBesideItsLastWordsWhereTheyLeaveIt() {
        String full = String.join(" ", java.util.Collections.nCopies(40, "words"));
        Object[][] all = {
            {"Done.", true}, {"One.\n\nTwo.", true}, {"- one\n- two", true}, {full + " and.", null}, {"Run it:\n\n```sh\nls\n```", false},
            {"| a | b |\n|---|---|\n| 1 | 2 |", false}, {"One.\n\n---", false}, {"\u0645\u0631\u062d\u0628\u0627", false}};
        for (Object[] each : all) {
            AssistantAnswerBubble bubble = bubble(answered((String) each[0], NO_ACTIONS).thread());
            String of = String.valueOf(each[0]);
            if (each[1] != null) assertEquals(of, each[1], bubble.endsBeside());
            assertTrue(of, bubble.end.getRight() <= bubble.getWidth() && bubble.end.getLeft() >= 0);
            assertTrue(of + ": within the bubble, or over its edge by no more than a finger's reach",
                bubble.end.getBottom() <= bubble.getHeight() + AssistantUi.dp(bubble, 10));
            assertEquals(View.VISIBLE, bubble.copy.getVisibility());
            assertTrue(bubble.took.getText().toString().startsWith("3"));
        }
    }

    /** Where the end stands beside the last line it is over no letter of it. */
    @Test
    public void anAnswersEndCoversNoneOfItsWords() {
        for (int n = 1; n < 30; n++) {
            AssistantAnswerBubble bubble = bubble(answered(String.join(" ", java.util.Collections.nCopies(n, "word")), NO_ACTIONS).thread());
            TextView words = (TextView) bubble.column.getChildAt(0);
            android.text.Layout lines = words.getLayout();
            int last = lines.getLineCount() - 1;
            float ends = words.getLeft() + lines.getLineRight(last);
            if (bubble.endsBeside()) assertTrue(n + " words", bubble.end.getLeft() + bubble.took.getLeft() + bubble.took.getPaddingLeft() >= ends);
            else assertTrue(n + " words", bubble.end.getTop() >= words.getTop() + lines.getLineBaseline(last));
        }
    }

    /** Held anywhere, it says which of its blocks was held; what the dots open is about all of it. */
    @Test
    public void aHeldAnswerSaysWhichOfItsWordsAreHeld() {
        List<AssistantThreadAdapter.Held> held = new ArrayList<>();
        AssistantChatView chat = answered("One.\n\n- two\n- three", new AssistantThreadAdapter.Actions() {
            @Override public void copy(@NonNull String text) { }
            @Override public void retry(long messageId) { }
            @Override public void onAnswer(@NonNull AssistantThreadAdapter.Held each) { held.add(each); }
        });
        AssistantAnswerBubble bubble = bubble(chat.thread());
        View item = bubble.column.getChildAt(1);
        long now = android.os.SystemClock.uptimeMillis();
        float x = item.getLeft() + 20f, y = item.getTop() + item.getHeight() / 2f;
        bubble.dispatchTouchEvent(android.view.MotionEvent.obtain(now, now, android.view.MotionEvent.ACTION_DOWN, x, y, 0));
        ShadowLooper.idleMainLooper(1, TimeUnit.SECONDS);
        bubble.dispatchTouchEvent(android.view.MotionEvent.obtain(now, now + 1000, android.view.MotionEvent.ACTION_UP, x, y, 0));
        assertEquals(1, held.size());
        assertEquals("\u2022 two", held.get(0).words);
        assertEquals("One.\n\n- two\n- three", held.get(0).answer.text);
        // A finger that goes on is scrolling.
        bubble.dispatchTouchEvent(android.view.MotionEvent.obtain(now, now, android.view.MotionEvent.ACTION_DOWN, x, y, 0));
        bubble.dispatchTouchEvent(android.view.MotionEvent.obtain(now, now + 20, android.view.MotionEvent.ACTION_MOVE, x, y + 200f, 0));
        ShadowLooper.idleMainLooper(1, TimeUnit.SECONDS);
        assertEquals(1, held.size());
        bubble.more.performClick();
        assertEquals("", held.get(1).words);

        held.get(0).select.run();
        assertTrue(bubble.isSelecting());
        assertEquals(View.GONE, bubble.column.getVisibility());
        AssistantThreadAdapter.stopSelecting(chat.thread(), ((View) bubble.getParent()).getX() + bubble.getX() + 5f,
            ((View) bubble.getParent()).getY() + bubble.getY() + 5f);
        assertTrue("a tap in the words is the selection's", bubble.isSelecting());
        AssistantThreadAdapter.stopSelecting(chat.thread(), chat.thread().getWidth() - 1f, 1f);
        assertFalse(bubble.isSelecting());
        assertEquals(View.VISIBLE, bubble.column.getVisibility());
    }

    /** The thoughts have no row of their own until they are asked for; then they stand over the words, in the same bubble's column. */
    @Test
    public void whatAnAnswerThoughtShowsOnceAskedFor() {
        AssistantChatView chat = attached();
        float d = chat.getResources().getDisplayMetrics().density;
        List<AssistantMessage> messages = Arrays.asList(user(1, "q"), new AssistantMessage(2, 1, AssistantMessage.ROLE_ASSISTANT, "Yes.",
            AssistantMessage.STATE_COMPLETE, null, 2, 3200L, 400L, 90, "Let me see", 1600L));
        AssistantRows.Context context = new AssistantRows.Context();
        context.thoughts = chat.openThoughts();
        Runnable render = () -> chat.submit(AssistantRows.build(messages, -1, context));
        render.run();
        for (boolean open : new boolean[] {false, true, false}) {
            layout(chat, Math.round(360 * d), Math.round(700 * d));
            ShadowLooper.idleMainLooper();
            layout(chat, Math.round(360 * d), Math.round(700 * d));
            boolean says = false;
            for (TextView view : seen(chat.thread())) says |= view.getText().toString().equals("Let me see");
            assertEquals(open, says);
            chat.toggleThoughts(2L, new java.util.HashMap<>(), render);
        }
    }

    /** In a card that is folded to its title too, and one far above the end of its answer comes into view. */
    @Test
    public void whatAnAnswerThoughtBeforeItsStepsShowsOnceAskedFor() {
        AssistantChatView chat = attached();
        float d = chat.getResources().getDisplayMetrics().density;
        AssistantJob job = ran(ran(AssistantJob.NONE, AssistantJob.Kind.PROGRAM, "one", AssistantJob.State.DONE, ""),
            AssistantJob.Kind.PROGRAM, "two", AssistantJob.State.DONE, "");
        StringBuilder words = new StringBuilder("Now.\n\nDone.");
        for (int i = 0; i < 60; i++) words.append("\n\nAnd line ").append(i);
        for (String said : new String[] {"Now.\n\nDone.", words.toString()}) {
            List<AssistantMessage> messages = Arrays.asList(user(1, "q"), new AssistantMessage(2, 1, AssistantMessage.ROLE_ASSISTANT, said,
                AssistantMessage.STATE_COMPLETE, null, 2, 3200L, 400L, 90, "Let me see", 1600L, null, null, job.toJson()));
            AssistantRows.Context context = new AssistantRows.Context();
            context.thoughts = chat.openThoughts();
            chat.openThoughts().clear();
            java.util.Map<String, Boolean> opened = new java.util.HashMap<>();
            context.opened = opened;
            Runnable render = () -> chat.submit(AssistantRows.build(messages, -1, context));
            render.run();
            chat.scrollToEnd();
            for (boolean open : new boolean[] {false, true, false}) {
                layout(chat, Math.round(360 * d), Math.round(700 * d));
                ShadowLooper.idleMainLooper();
                layout(chat, Math.round(360 * d), Math.round(700 * d));
                boolean says = false;
                for (TextView view : seen(chat.thread())) says |= view.getText().toString().equals("Let me see");
                assertEquals(open, says);
                // The user folds the card over them: asked for again they come again.
                if (open) opened.put("j2", false);
                if (open) render.run();
                if (open) chat.toggleThoughts(2L, opened, render);
                chat.toggleThoughts(2L, opened, render);
            }
        }
    }

    /** ADR 0092 §2: the face is the page's while it is empty, and the field's as soon as there is something to read. */
    @Test
    public void theFaceGoesToTheFieldOnceThereIsSomethingToRead() {
        AssistantChatView chat = attached();
        float d = chat.getResources().getDisplayMetrics().density;
        for (boolean empty : new boolean[] {true, false, true}) {
            chat.showEmpty(empty);
            for (int i = 0; i < 20; i++) {
                layout(chat, Math.round(360 * d), Math.round(700 * d));
                ShadowLooper.idleMainLooper(100, TimeUnit.MILLISECONDS);
            }
            assertEquals(!empty, chat.face().isInField());
            assertFalse(chat.face().isOnItsWay());
            assertEquals(empty ? View.GONE : View.VISIBLE, chat.composer().face().getVisibility());
        }
    }

    @Test
    public void aKeyboardThatDoesNotRideMovesTheFaceThoughTheAnswerKeepsGrowing() {
        AssistantChatView chat = attached();
        float d = chat.getResources().getDisplayMetrics().density;
        int w = Math.round(411 * d), h = Math.round(700 * d);
        layout(chat, w, h);
        chat.setKeyboardUp(true);
        for (int i = 0; i < 12; i++) {
            layout(chat, w, h);
            ShadowLooper.idleMainLooper(100, TimeUnit.MILLISECONDS);
        }
        layout(chat, w, h);
        assertTrue(chat.botCellDp() > 0f);
        assertEquals(chat.botCellDp() * d, chat.sheet().cellPx(), 0.01f);
    }

    @Test
    public void recentChatsShowAtMostThreeRowsAndNoneWithoutChats() {
        AssistantChatView chat = newChat();
        chat.setRecent(Arrays.asList(
            new AssistantChatView.Recent(1, "A", "Today"), new AssistantChatView.Recent(2, "B", "Today"),
            new AssistantChatView.Recent(3, "C", "Today"), new AssistantChatView.Recent(4, "D", "Today")));
        assertEquals(3, chat.recentRowCount());
        chat.setRecent(new ArrayList<>());
        assertEquals(0, chat.recentRowCount());
    }

    @Test
    public void theLineAboutThisPhoneShowsOnlyForAModelOnIt() {
        AssistantChatView chat = newChat();
        chat.showEmpty(true);
        assertFalse(chat.isSublineShown());
        chat.setOnDevice(true);
        assertTrue(chat.isSublineShown());
    }

    private static String visibleText(View root, String wanted) {
        if (root.getVisibility() != View.VISIBLE) return null;
        if (root instanceof TextView && wanted.contentEquals(((TextView) root).getText())) return wanted;
        if (root instanceof android.view.ViewGroup) {
            android.view.ViewGroup g = (android.view.ViewGroup) root;
            for (int i = 0; i < g.getChildCount(); i++) {
                String r = visibleText(g.getChildAt(i), wanted);
                if (r != null) return r;
            }
        }
        return null;
    }

    /** ADR 0092 \u00a77: what the answer made stands in its bubble; what it only changed, or is gone, does not. */
    @Test
    public void whatAnAnswerMadeStandsUnderItsWords() throws Exception {
        java.io.File dir = home();
        List<String> did = new ArrayList<>();
        AssistantThreadAdapter.Actions actions = new AssistantThreadAdapter.Actions() {
            @Override public void copy(@NonNull String text) { }
            @Override public void retry(long messageId) { }
            @Override public void openFile(@NonNull java.io.File file) { did.add("open " + file.getName()); }
            @Override public void openFolderOf(@NonNull java.io.File file) { did.add("go " + file.getName()); }
            @Override public java.io.File fileNamed(@NonNull String said, @NonNull java.util.Collection<String> made) {
                return AssistantFiles.named(said, made, path -> null);
            }
        };
        AssistantJob job = AssistantJob.NONE;
        String[] names = {"site/index.html", "docs/index.html", "a.css", "b.js", "c.md", "gone.txt", "changed.txt"};
        for (String name : names) {
            java.io.File file = new java.io.File(dir, name);
            file.getParentFile().mkdirs();
            if (!name.startsWith("gone")) assertTrue(file.createNewFile());
            boolean edits = name.startsWith("changed");
            job = job.with((edits ? "edit " : "write ") + name + (edits ? "\n- x\n+ y" : ""), AssistantJob.State.RUNNING, null, 0, false,
                AssistantJob.Kind.FILE, 0, false).lastIn(file.getPath()).lastCounts(edits ? 1 : 4, edits ? 1 : 0).lastBecame(AssistantJob.State.DONE, 0, "");
        }
        AssistantChatView chat = new AssistantChatView(themed(), AssistantUi.Palette.read(new View(themed())), actions);
        org.robolectric.Robolectric.buildActivity(android.app.Activity.class).setup().get().setContentView(chat);
        AssistantMessage answer = new AssistantMessage(2, 1, AssistantMessage.ROLE_ASSISTANT, "It is in `c.md`.", AssistantMessage.STATE_COMPLETE, null, 2,
            null, null, null, null, null, null, null, job.toJson());
        float d = chat.getResources().getDisplayMetrics().density;
        chat.adapter().submit(AssistantRows.build(Arrays.asList(user(1, "go"), answer), -1, new AssistantRows.Context()));
        layout(chat, Math.round(360 * d), Math.round(900 * d));
        AssistantAnswerBubble bubble = bubble(chat.thread());
        AssistantFilesView made = bubble.made;
        assertEquals("three, and that there are more", 4, made.getChildCount());
        assertEquals("site/index.html, 4 lines", made.getChildAt(0).getContentDescription());
        assertEquals("docs/index.html, 4 lines", made.getChildAt(1).getContentDescription());
        assertEquals("a.css, 4 lines", made.getChildAt(2).getContentDescription());
        assertTrue("within the bubble", made.getLeft() > 0 && made.getRight() < bubble.getWidth() && made.getBottom() < bubble.getHeight());
        assertTrue("under what the answer ends with", made.getTop() >= bubble.end.getBottom() - AssistantUi.dp(made, 10));
        made.getChildAt(2).performClick();
        ((ViewGroup) made.getChildAt(2)).getChildAt(2).performClick();
        TextView words = (TextView) bubble.column.getChildAt(0);
        ((android.text.Spanned) words.getText()).getSpans(0, words.length(), AssistantMarkdown.FileSpan.class)[0].onClick(words);
        assertEquals(Arrays.asList("open a.css", "go a.css", "open c.md"), did);
        made.getChildAt(3).performClick();
        assertEquals("all but the one that is gone and the one that was there", 5, made.getChildCount());
        layout(chat, Math.round(360 * d), Math.round(900 * d));
        assertTrue(made.getBottom() < bubble.getHeight());
    }

    /** What the user was to choose and what they said to it are one: they stand at the top together, and a tap was no question. */
    @Test
    public void aChoiceStandsWithItsAnswerAndIsNoQuestionOfTheUsers() {
        AssistantJob job = AssistantJob.NONE.with("Which one?\nVim\nNano", AssistantJob.State.RUNNING, null, 0, false, AssistantJob.Kind.CHOICE, 4, false)
            .lastBecame(AssistantJob.State.DONE, 0, "Nano");
        AssistantThreadAdapter adapter = worked(ran(job, AssistantJob.Kind.PROGRAM, "make", AssistantJob.State.DONE, "")).adapter();
        int chose = adapter.asked() + 1;
        assertTrue("the question leads in", adapter.leadsIn(chose - 1));
        assertTrue(adapter.isQuestion(chose));
        assertEquals("of the question it answers", 0, adapter.askedBy(chose));
        assertEquals(java.util.Collections.singletonList("build it"), new ArrayList<>(adapter.questions(themed()).values()));
    }

    /** From where other apps are given files. */
    static java.io.File home() {
        // Its folders are looked up once, and each test has others.
        org.robolectric.util.ReflectionHelpers.<java.util.Map<?, ?>>getStaticField(androidx.core.content.FileProvider.class, "sCache").clear();
        java.io.File home = new java.io.File(ApplicationProvider.getApplicationContext().getFilesDir(), "home");
        home.mkdirs();
        return home;
    }

    /** What a step wrote opens from the step too, beside the way back. */
    @Test
    public void aStepsFileOpensFromIt() throws Exception {
        java.io.File file = java.io.File.createTempFile("app", ".js", home());
        AssistantJob job = alone(AssistantJob.Kind.FILE, "edit app.js\n- old\n+ new", AssistantJob.State.DONE, "").lastCounts(1, 1).lastIn(file.getPath());
        assertTrue(said(worked(job), "edit app.js").contains(" | - old\n+ new | Open"));
        assertTrue(file.delete());
        assertFalse(said(worked(job), "edit app.js").contains("Open"));
    }
}
